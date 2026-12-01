package app.retrolauncher.club

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The club's JSON API (https://www.playretrogamesclub.com/api/): read-only, no key, rebuilt
 * within a minute of any change. Everything under v1 keeps its shape (fields are only ever
 * added), so unknown fields are ignored and a missing value is null.
 *
 * Picks are turned into the same [ClubPick]s the app used when it read the club's web pages,
 * with their periods in that wording ("November 29 - December 5, 2026", "December 2026",
 * "Q4 2026 (Oct 1 - Dec 31)", a special as its month), so sorting, filtering and the cards work
 * as before. The API's exact start and end times ride along in [ClubPick.startsAt] and
 * [ClubPick.endsAt].
 */
object ClubApi {
    const val BASE = "https://www.playretrogamesclub.com/api/v1/"

    /** What the club is playing now in each event, with its next period and vote dates. */
    const val CURRENT_URL = BASE + "current.json"

    /** Every revealed club game, newest first, with each time it was picked. */
    const val GAMES_URL = BASE + "games.json"

    private const val MAX_PICKS = 12

    /** The four regular events by their API code. Any other code is a special ("christmas"). */
    private val REGULAR = mapOf(
        "gotw" to "Game of the Week",
        "gotm" to "Game of the Month",
        "rhotm" to "Romhack of the Month",
        "gots" to "Game of the Season",
    )

    /**
     * current.json, read.
     * @param changes every announced moment after which the file will say something new: a
     *   period ending, the next one starting, a vote opening or closing.
     */
    data class Current(val picks: List<ClubPick>, val changes: List<Instant>)

    private val json = Json { ignoreUnknownKeys = true }

    /** Null if [text] isn't the API's current.json (no `playing` list). */
    fun parseCurrent(text: String): Current? {
        val playing = root(text)?.get("playing") as? JsonArray ?: return null
        val changes = mutableListOf<Instant>()
        val picks = playing.mapNotNull { (it as? JsonObject)?.let { e -> currentPick(e, changes) } }.take(MAX_PICKS)
        return Current(picks, changes)
    }

    /**
     * games.json: one pick per game for its latest pick, newest first, counting how often the
     * club picked it ([ClubPick.timesPicked]). Empty if [text] isn't games.json.
     */
    fun parseGames(text: String): List<ClubPick> {
        val games = root(text)?.get("games") as? JsonArray ?: return emptyList()
        return games.mapNotNull { (it as? JsonObject)?.let(::pastPick) }
    }

    /** The first of [changes] after [fetched]: until then a saved current.json is still right. */
    fun nextChange(changes: List<Instant>, fetched: Instant): Instant? = changes.filter { it.isAfter(fetched) }.minOrNull()

    private fun currentPick(e: JsonObject, changes: MutableList<Instant>): ClubPick? {
        val pick = basePick(e, e) ?: return null
        val ends = e.instant("ends")
        val next = e["next"] as? JsonObject
        ends?.let(changes::add)
        next?.instant("starts")?.let(changes::add)
        (next?.get("vote") as? JsonObject)?.let { vote ->
            vote.instant("opens")?.let(changes::add)
            // The winner is filled in when the vote closes; the file is rebuilt a minute later.
            vote.instant("closes")?.let { changes += it.plusSeconds(120) }
        }
        val stats = listOfNotNull(
            e.double("rating")?.let(::ratingStat),
            e.int("beaten")?.takeIf { it > 0 }?.let { ClubStat("Beaten", it.toString()) },
            // The site's cards call everyone with every achievement "completed"; mastered is how
            // many of them did it in hardcore.
            e.int("hundred_percent")?.takeIf { it > 0 }?.let { ClubStat("Completed", it.toString()) },
            e.int("mastered")?.takeIf { it > 0 }?.let { ClubStat("Mastered", it.toString()) },
            e.double("hltb_hours")?.let(::hoursStat),
        )
        return pick.copy(
            next = nextText(e.str("event"), next),
            stats = stats,
            endsAt = ends,
            ratings = e.int("ratings")?.takeIf { it > 0 && e.double("rating") != null },
        )
    }

    private fun pastPick(game: JsonObject): ClubPick? {
        val picks = (game["picks"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val latest = picks.firstOrNull() ?: return null
        val pick = basePick(game, latest) ?: return null
        val startsOn = pick.startsAt?.atZone(ZoneOffset.UTC)?.toLocalDate()
        val beaten = game.int("beaten")
            // Before the club counted, the API says 0 beaten; that's no data, not nobody.
            ?.takeUnless { it == 0 && startsOn?.isBefore(ClubPage.BEATEN_COUNTED_FROM) == true }
        val stats = listOfNotNull(
            game.double("rating")?.let(::ratingStat),
            beaten?.let { ClubStat("Beaten", it.toString()) },
            game.double("hltb_hours")?.let(::hoursStat),
        )
        return pick.copy(stats = stats, timesPicked = picks.size, endsAt = latest.instant("ends"))
    }

    /** What a current and a past pick share; [period] holds the event and its dates. */
    private fun basePick(game: JsonObject, period: JsonObject): ClubPick? {
        val name = game.str("title")?.trim()?.ifEmpty { null } ?: return null
        val console = game.str("console_short")?.trim().orEmpty()
        val raUrl = game.str("retroachievements_url")
            ?: game.int("retroachievements_id")?.let { "https://retroachievements.org/game/$it" }
        return ClubPick(
            event = eventText(period),
            eventName = eventName(period),
            next = "",
            title = if (console.isEmpty()) name else "$name ($console)",
            description = "",
            imageUrl = game.str("cover").orEmpty(),
            raUrl = raUrl.orEmpty(),
            guideUrl = game.str("guide_url").orEmpty(),
            stats = emptyList(),
            startsAt = period.instant("starts"),
            pageUrl = game.str("page").orEmpty(),
            genre = game.str("genre")?.trim().orEmpty(),
            releaseYear = game.str("release_year")?.let { YEAR.find(it)?.value?.toIntOrNull() } ?: game.int("release_year"),
            isHack = (game["is_hack"] as? JsonPrimitive)?.booleanOrNull ?: false,
        )
    }

    private val YEAR = Regex("""\b(1[89]|20)\d{2}\b""")

    /**
     * [current] with what only games.json knows (genre, release year) filled in from the same
     * game in [past], matched by RetroAchievements ID.
     */
    fun withDetails(current: List<ClubPick>, past: List<ClubPick>): List<ClubPick> {
        val byId = past.filter { it.gameId > 0 }.associateBy { it.gameId }
        return current.map { pick ->
            val game = byId[pick.gameId] ?: return@map pick
            pick.copy(genre = pick.genre.ifEmpty { game.genre }, releaseYear = pick.releaseYear ?: game.releaseYear)
        }
    }

    /**
     * "Game of the Week November 29 - December 5, 2026": the event's name and its label in the
     * app's wording ([ClubPage.pastPeriod]). A special's label is only its year, so it is dated by
     * the month it starts in ("Christmas Special December 2026").
     */
    private fun eventText(p: JsonObject): String {
        val code = p.str("event").orEmpty()
        val name = eventName(p)
        val label = ClubPage.pastPeriod(p.str("label").orEmpty())
        val period = if (code in REGULAR) label else ClubPage.specialPeriod(label, p.str("starts").orEmpty())
        return "$name $period".trim()
    }

    private fun eventName(p: JsonObject): String =
        p.str("event_name") ?: p.str("event").orEmpty().let { REGULAR[it] ?: it }

    /**
     * The line under a current pick about what comes next: when the next week starts, or where its
     * vote is ("Voting for January 2027 opens December 29, 2026"), or the winner once it's in.
     */
    internal fun nextText(event: String?, next: JsonObject?): String {
        next ?: return ""
        val starts = next.instant("starts")
        val vote = next["vote"] as? JsonObject
            ?: return starts?.let { (if (event == "gotw") "New week starts " else "Next pick starts ") + day(it) }.orEmpty()
        val what = next.str("label")?.let { " for $it" }.orEmpty()
        val ballot = vote.int("ballot_size")?.takeIf { it > 0 }?.let { " · $it games on the ballot" }.orEmpty()
        return when (vote.str("status")) {
            "open" -> vote.instant("closes")?.let { "Voting$what is open until ${day(it)}$ballot" } ?: "Voting$what is open$ballot"
            "closed" -> winner(vote["winner"])?.let { w -> "Next: $w" + starts?.let { ", from ${day(it)}" }.orEmpty() }
                ?: "Voting$what has closed"
            else -> vote.instant("opens")?.let { "Voting$what opens ${day(it)}$ballot" }.orEmpty()
        }
    }

    /** A closed vote's winner: the docs don't show its shape, so a title string or a game object. */
    private fun winner(e: JsonElement?): String? = when (e) {
        is JsonPrimitive -> e.takeIf { it.isString }?.content?.trim()?.ifEmpty { null }
        is JsonObject -> e.str("title")?.let { t -> e.str("console_short")?.let { "$t ($it)" } ?: t }
        else -> null
    }

    private fun ratingStat(rating: Double) = ClubStat("Rating", String.format(Locale.US, "%.1f/10", rating))

    private fun hoursStat(hours: Double): ClubStat {
        val n = BigDecimal.valueOf(hours).stripTrailingZeros().toPlainString()
        return ClubStat("Time to beat", "~$n ${if (hours == 1.0) "hr" else "hrs"}")
    }

    /** "December 29, 2026", in UTC as the club's times are. */
    private fun day(at: Instant): String = DAY.format(at)

    private val DAY = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US).withZone(ZoneOffset.UTC)

    private fun root(text: String): JsonObject? = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    private fun JsonObject.instant(key: String): Instant? = str(key)?.let { runCatching { Instant.parse(it) }.getOrNull() }
}
