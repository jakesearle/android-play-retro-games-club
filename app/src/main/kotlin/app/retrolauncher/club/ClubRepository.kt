package app.retrolauncher.club

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.time.Instant

/** HTTP GET with an optional ETag, so tests can swap in a fake. */
fun interface ClubHttp {
    data class Response(val notModified: Boolean, val body: String, val etag: String?)

    @Throws(IOException::class)
    fun get(url: String, etag: String?): Response
}

class UrlConnectionClubHttp : ClubHttp {
    override fun get(url: String, etag: String?): ClubHttp.Response {
        // Wi-Fi is often still waking when the launcher opens: retry a timeout once.
        return try {
            request(url, etag)
        } catch (_: SocketTimeoutException) {
            request(url, etag)
        }
    }

    private fun request(url: String, etag: String?): ClubHttp.Response {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "PRGC-Launcher (Android)")
            if (!etag.isNullOrEmpty()) {
                if (etag.startsWith(LAST_MODIFIED)) c.setRequestProperty("If-Modified-Since", etag.removePrefix(LAST_MODIFIED))
                else c.setRequestProperty("If-None-Match", etag)
            }
            return when (val code = c.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> ClubHttp.Response(true, "", validator(c) ?: etag)
                in 200..299 -> ClubHttp.Response(false, c.inputStream.use { it.readBytes().decodeToString() }, validator(c))
                else -> throw IOException("HTTP $code for $url")
            }
        } finally {
            c.disconnect()
        }
    }

    /**
     * What to send next time to skip an unchanged file: the ETag, or, as the club's API sends
     * none, its Last-Modified date marked with [LAST_MODIFIED] (sent back as If-Modified-Since).
     */
    private fun validator(c: HttpURLConnection): String? =
        c.getHeaderField("ETag") ?: c.getHeaderField("Last-Modified")?.let { LAST_MODIFIED + it }

    private companion object {
        const val LAST_MODIFIED = "lm:"
    }
}

sealed interface ClubResult {
    /**
     * @param fromCache the site couldn't be reached and this is the saved copy.
     * @param fetchedAt when the site last confirmed the current picks.
     * @param past the club's earlier picks, from games.json ([ClubApi.parseGames]); empty if it
     *   couldn't be loaded and none was saved.
     */
    data class Ok(
        val picks: List<ClubPick>,
        val fromCache: Boolean,
        val fetchedAt: Instant,
        val past: List<ClubPick> = emptyList(),
    ) : ClubResult
    data class NetworkError(val error: Throwable) : ClubResult
    /** Downloaded, but no picks were found: the API's shape changed. */
    data object ParseError : ClubResult
}

/**
 * Loads the club's picks from its API ([ClubApi]): from the saved current.json while it is fresh
 * (under 6 hours old and before the next announced change: a period ending, a vote opening or
 * closing), otherwise from the site, sending the saved file's ETag so an unchanged file costs a
 * tiny "not modified". Falls back to the saved file when offline. Only files that parse are saved.
 *
 * The earlier picks are in games.json, fetched whenever current.json is and saved beside it the
 * same way. It can't fail a load: without it there are no past picks.
 */
class ClubRepository(
    private val dir: File,
    private val http: ClubHttp = UrlConnectionClubHttp(),
    private val clock: () -> Instant = Instant::now,
) {
    private val currentFile get() = File(dir, "current.json")
    private val currentMetaFile get() = File(dir, "current.meta")
    private val gamesFile get() = File(dir, "games.json")
    private val gamesMetaFile get() = File(dir, "games.meta")

    private data class Meta(val fetched: Instant, val etag: String?)

    /** Blocking; call from a background thread. [force] always asks the site (Refresh). */
    fun load(force: Boolean = false): ClubResult {
        val now = clock()
        val meta = readMeta(currentMetaFile)
        val saved = readSaved()?.takeIf { it.picks.isNotEmpty() }

        if (!force && meta != null && saved != null) {
            if (ClubPage.cacheIsFresh(now, meta.fetched, ClubApi.nextChange(saved.changes, meta.fetched))) {
                return ok(saved.picks, fromCache = false, fetchedAt = meta.fetched, past = savedPast())
            }
        }

        return try {
            var response = http.get(ClubApi.CURRENT_URL, if (saved != null) meta?.etag else null)
            if (response.notModified) {
                if (saved != null) {
                    writeMeta(currentMetaFile, Meta(now, response.etag ?: meta?.etag))
                    return ok(saved.picks, fromCache = false, fetchedAt = now, past = fetchPast(now))
                }
                response = http.get(ClubApi.CURRENT_URL, null)
            }
            val current = ClubApi.parseCurrent(response.body)
            if (current == null || current.picks.isEmpty()) {
                ClubResult.ParseError
            } else {
                dir.mkdirs()
                atomicWrite(currentFile, response.body)
                writeMeta(currentMetaFile, Meta(now, response.etag))
                forgetScrapedPages()
                ok(current.picks, fromCache = false, fetchedAt = now, past = fetchPast(now))
            }
        } catch (e: IOException) {
            if (saved != null) {
                ok(
                    saved.picks,
                    fromCache = true,
                    fetchedAt = meta?.fetched ?: Instant.ofEpochMilli(currentFile.lastModified()),
                    past = savedPast(),
                )
            } else {
                ClubResult.NetworkError(e)
            }
        }
    }

    /** A loaded result, the current picks given the details only games.json has. */
    private fun ok(picks: List<ClubPick>, fromCache: Boolean, fetchedAt: Instant, past: List<ClubPick>) =
        ClubResult.Ok(ClubApi.withDetails(picks, past), fromCache, fetchedAt, past)

    /** games.json from the site (revalidated with its ETag), else the saved one. */
    private fun fetchPast(now: Instant): List<ClubPick> {
        val saved = savedPast()
        return try {
            val etag = readMeta(gamesMetaFile)?.etag?.takeIf { saved.isNotEmpty() }
            var response = http.get(ClubApi.GAMES_URL, etag)
            if (response.notModified) {
                if (saved.isNotEmpty()) {
                    writeMeta(gamesMetaFile, Meta(now, response.etag ?: etag))
                    return saved
                }
                response = http.get(ClubApi.GAMES_URL, null)
            }
            val past = ClubApi.parseGames(response.body)
            if (past.isEmpty()) return saved
            dir.mkdirs()
            atomicWrite(gamesFile, response.body)
            writeMeta(gamesMetaFile, Meta(now, response.etag))
            past
        } catch (_: IOException) {
            saved
        }
    }

    /** The web pages saved before the club had an API, no longer read. */
    private fun forgetScrapedPages() {
        for (name in listOf("club.html", "club.meta", "games.html")) File(dir, name).delete()
    }

    private fun savedPast(): List<ClubPick> = try {
        gamesFile.takeIf { it.exists() }?.readText()?.let(ClubApi::parseGames).orEmpty()
    } catch (_: Exception) {
        emptyList()
    }

    private fun readSaved(): ClubApi.Current? = try {
        currentFile.takeIf { it.exists() }?.readText()?.let(ClubApi::parseCurrent)
    } catch (_: Exception) {
        null
    }

    private fun readMeta(file: File): Meta? = try {
        val lines = file.readLines().associate { it.substringBefore(' ') to it.substringAfter(' ', "") }
        val fetched = lines["fetched"]?.toLongOrNull() ?: return null
        Meta(Instant.ofEpochMilli(fetched), lines["etag"]?.takeIf { it.isNotEmpty() })
    } catch (_: Exception) {
        null
    }

    private fun writeMeta(file: File, meta: Meta) {
        dir.mkdirs()
        atomicWrite(file, "fetched ${meta.fetched.toEpochMilli()}\netag ${meta.etag.orEmpty()}\n")
    }

    private fun atomicWrite(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }
}
