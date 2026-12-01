package app.retrolauncher.club

import app.retrolauncher.ui.periodLabel
import app.retrolauncher.ui.type
import app.retrolauncher.ui.typeName
import app.retrolauncher.ui.consoleLine
import app.retrolauncher.ui.detailLine
import app.retrolauncher.ui.showsHackTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Instant

/** The club's API as it was on 2026-12-01, trimmed to a few entries. */
object ClubFixture {
    private fun next(label: String, starts: String, vote: String?) =
        """{"label": "$label", "starts": "$starts", "vote": ${vote ?: "null"}}"""

    fun vote(status: String, ballot: Int = 0, winner: String = "null") =
        """{"opens": "2026-12-29T00:00:00Z", "closes": "2026-12-31T23:59:00Z", "status": "$status", "ballot_size": $ballot, "winner": $winner}"""

    fun playing(
        event: String, name: String, label: String, starts: String, ends: String, title: String, console: String, raId: Int,
        next: String = "null", rating: String = "null", beaten: Int = 0, hundred: Int = 0, mastered: Int = 0,
        hours: String = "null", guide: String = "null",
    ) = """
        {"event": "$event", "event_name": "$name", "period": "x", "label": "$label",
         "starts": "$starts", "ends": "$ends", "title": "$title", "is_hack": false,
         "console_short": "$console", "retroachievements_id": $raId,
         "retroachievements_url": "https://retroachievements.org/game/$raId", "hltb_hours": $hours,
         "guide_url": $guide, "beaten": $beaten, "hundred_percent": $hundred, "mastered": $mastered,
         "rating": $rating, "ratings": 16, "page": "https://www.playretrogamesclub.com/games/$raId/",
         "cover": "https://www.playretrogamesclub.com/img/$raId.png", "next": $next, "some_new_field": [1, 2]}
    """

    fun current(vararg entries: String) = """{"version": 1, "playing": [${entries.joinToString(",")}]}"""

    val week = playing(
        "gotw", "Game of the Week", "Nov 29 to Dec 5, 2026", "2026-11-29T00:00:00Z", "2026-12-06T00:00:00Z",
        "Super Punch-Out!!", "SNES", 539, next = next("Dec 6 to 12, 2026", "2026-12-06T00:00:00Z", null),
        rating = "6.2", beaten = 18, hundred = 2, hours = "3.1", guide = "\"https://gamefaqs.gamespot.com/x/faqs\"",
    )
    val season = playing(
        "gots", "Game of the Season", "October to December 2026", "2026-10-01T00:00:00Z", "2027-01-01T00:00:00Z",
        "Paper Mario", "N64", 10154, next = next("January to March 2027", "2027-01-01T00:00:00Z", vote("not_open", ballot = 14)),
        rating = "8.5", beaten = 22, hundred = 1, hours = "23",
    )
    val christmas = playing(
        "christmas", "Christmas Special", "2026", "2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z",
        "Tim Burton's The Nightmare Before Christmas: The Pumpkin King", "GBA", 5080,
    )
    val currentJson = current(week, season, christmas)

    private fun pick(event: String, name: String, label: String, starts: String, ends: String) =
        """{"event": "$event", "event_name": "$name", "period": "x", "label": "$label", "starts": "$starts", "ends": "$ends"}"""

    fun game(title: String, console: String, raId: Int, beaten: Int, rating: String, vararg picks: String) = """
        {"title": "$title", "is_hack": false, "console": "x", "console_short": "$console", "release_year": "2005",
         "genre": "x", "developer": "x", "publisher": "x", "retroachievements_id": $raId,
         "retroachievements_url": "https://retroachievements.org/game/$raId", "hltb_hours": 5.6, "guide_url": null,
         "beaten": $beaten, "rating": $rating, "page": "https://www.playretrogamesclub.com/games/$raId/",
         "cover": "https://www.playretrogamesclub.com/img/$raId.png", "picks": [${picks.joinToString(",")}]}
    """

    val gamesJson = """{"version": 1, "games": [
        ${game("Alien Hominid", "GBA", 5068, 48, "6.8", pick("gotw", "Game of the Week", "Nov 15 to 21, 2026", "2026-11-15T00:00:00Z", "2026-11-22T00:00:00Z"))},
        ${game("Michael Jackson's Moonwalker", "MD", 263, 31, "6.0", pick("gotw", "Game of the Week", "Sep 27 to Oct 3, 2026", "2026-09-27T00:00:00Z", "2026-10-04T00:00:00Z"))},
        ${game("Super Ghouls 'n Ghosts", "SNES", 4817, 24, "6.5", pick("halloween", "Halloween Special", "2026", "2026-10-01T00:00:00Z", "2026-11-01T00:00:00Z"))},
        ${game("Kingdom Hearts", "PS2", 32650, 23, "8.1", pick("gots", "Game of the Season", "July to September 2026", "2026-07-01T00:00:00Z", "2026-10-01T00:00:00Z"))},
        ${game("Pokémon Renegade Platinum", "NDS", 22341, 0, "null",
            pick("rhotm", "Romhack of the Month", "March 2026", "2026-03-01T00:00:00Z", "2026-04-01T00:00:00Z"),
            pick("rhotm", "Romhack of the Month", "August 2024", "2024-08-01T00:00:00Z", "2024-09-01T00:00:00Z"))},
        ${game("Castlevania: Symphony of the Night", "PS1", 11240, 0, "null", pick("gots", "Game of the Season", "April to June 2026", "2026-04-01T00:00:00Z", "2026-07-01T00:00:00Z"))},
        {"title": "No picks", "console_short": "GBA", "picks": []}
    ]}"""
}

class ClubApiTest {
    @Test
    fun `current picks read like the club's cards`() {
        val current = ClubApi.parseCurrent(ClubFixture.currentJson)!!
        val picks = current.picks
        assertEquals(3, picks.size)
        val p = picks[0]
        assertEquals("Super Punch-Out!! (SNES)", p.title)
        assertEquals("Super Punch-Out!!", p.displayTitle)
        assertEquals("Game of the Week November 29 - December 5, 2026", p.event)
        assertEquals("New week starts December 6, 2026", p.next)
        assertEquals("https://www.playretrogamesclub.com/img/539.png", p.imageUrl)
        assertEquals("https://retroachievements.org/game/539", p.raUrl)
        assertEquals("https://gamefaqs.gamespot.com/x/faqs", p.guideUrl)
        assertEquals("https://www.playretrogamesclub.com/games/539/", p.pageUrl)
        assertEquals(539, p.gameId)
        assertEquals(RaConsoles.SUPER_NINTENDO, p.console?.id)
        assertEquals(Instant.parse("2026-11-29T00:00:00Z"), p.startsAt)
        assertEquals(Instant.parse("2026-12-06T00:00:00Z"), p.endsAt)
        assertEquals(
            listOf(
                ClubStat("Rating", "6.2/10"),
                ClubStat("Beaten", "18"),
                ClubStat("Completed", "2"),
                ClubStat("Time to beat", "~3.1 hrs"),
            ),
            p.stats,
        )
        assertEquals("Game of the Season Q4 2026 (Oct 1 - Dec 31)", picks[1].event)
        assertEquals("Voting for January to March 2027 opens December 29, 2026 · 14 games on the ballot", picks[1].next)
        assertEquals(ClubStat("Time to beat", "~23 hrs"), picks[1].stats.last())
        // A special is dated by its month; with nothing coming next it has no next line or stats.
        assertEquals("Christmas Special December 2026", picks[2].event)
        assertEquals(app.retrolauncher.ui.PickType.SPECIAL, picks[2].type)
        assertEquals("", picks[2].next)
        assertEquals(emptyList<ClubStat>(), picks[2].stats)
        assertEquals("", picks[2].guideUrl)
    }

    @Test
    fun `any event that isn't one of the four is a special, whatever it's called`() {
        val summer = ClubApi.parseCurrent(
            ClubFixture.current(ClubFixture.playing(
                "summer", "Summer Event", "2027", "2027-07-01T00:00:00Z", "2027-08-01T00:00:00Z", "Ecco the Dolphin", "MD", 2,
            )),
        )!!.picks.single()
        assertEquals("Summer Event July 2027", summer.event)
        assertEquals(app.retrolauncher.ui.PickType.SPECIAL, summer.type)
        assertEquals("Summer Event", summer.typeName)
        assertEquals("July 2027", summer.periodLabel)
        // The four regular events keep their own types.
        assertEquals(app.retrolauncher.ui.PickType.WEEK, ClubApi.parseCurrent(ClubFixture.currentJson)!!.picks[0].type)
        // A test pick without an API event name isn't a special unless it says so.
        assertNull(ClubPick("Test pick", "", "X (GBA)", "", "", "", "", emptyList()).type)
    }

    @Test
    fun `votes say where they are`() {
        fun next(vote: String) = ClubApi.parseCurrent(
            ClubFixture.current(ClubFixture.playing(
                "gotm", "Game of the Month", "December 2026", "2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z", "X", "PS2", 1,
                next = """{"label": "January 2027", "starts": "2027-01-01T00:00:00Z", "vote": $vote}""",
            )),
        )!!.picks.single().next
        assertEquals("Voting for January 2027 opens December 29, 2026", next(ClubFixture.vote("not_open")))
        assertEquals("Voting for January 2027 is open until December 31, 2026 · 8 games on the ballot", next(ClubFixture.vote("open", ballot = 8)))
        assertEquals("Voting for January 2027 has closed", next(ClubFixture.vote("closed")))
        assertEquals("Next: Ico, from January 1, 2027", next(ClubFixture.vote("closed", winner = "\"Ico\"")))
        assertEquals(
            "Next: Ico (PS2), from January 1, 2027",
            next(ClubFixture.vote("closed", winner = """{"title": "Ico", "console_short": "PS2"}""")),
        )
    }

    @Test
    fun `the next change is the first announced time after the fetch`() {
        val changes = ClubApi.parseCurrent(ClubFixture.currentJson)!!.changes
        assertEquals(Instant.parse("2026-12-06T00:00:00Z"), ClubApi.nextChange(changes, Instant.parse("2026-12-01T12:00:00Z")))
        // Then the vote opening, then its close (plus a little, for the winner to be written).
        assertEquals(Instant.parse("2026-12-29T00:00:00Z"), ClubApi.nextChange(changes, Instant.parse("2026-12-06T00:00:00Z")))
        assertEquals(Instant.parse("2027-01-01T00:00:00Z"), ClubApi.nextChange(changes, Instant.parse("2026-12-29T00:00:00Z")))
        assertEquals(Instant.parse("2027-01-01T00:01:00Z"), ClubApi.nextChange(changes, Instant.parse("2027-01-01T00:00:00Z")))
        assertNull(ClubApi.nextChange(changes, Instant.parse("2027-02-01T00:00:00Z")))
    }

    @Test
    fun `anything that isn't the API finds nothing`() {
        assertNull(ClubApi.parseCurrent("<html>not json</html>"))
        assertNull(ClubApi.parseCurrent("""{"version": 1}"""))
        assertEquals(emptyList<ClubPick>(), ClubApi.parseCurrent(ClubFixture.current())!!.picks)
        assertEquals(emptyList<ClubPick>(), ClubApi.parseGames("""{"version": 1}"""))
        assertEquals(emptyList<ClubPick>(), ClubApi.parseGames("[]"))
    }

    @Test
    fun `cache freshness`() {
        val fetched = Instant.parse("2026-11-16T12:00:00Z")
        val next = Instant.parse("2026-11-16T20:00:00Z")
        assertTrue(ClubPage.cacheIsFresh(fetched.plusSeconds(3600), fetched, next))
        assertFalse(ClubPage.cacheIsFresh(fetched.plusSeconds(6 * 3600), fetched, null)) // 6-hour cap
        assertFalse(ClubPage.cacheIsFresh(Instant.parse("2026-11-16T15:00:00Z"), fetched, Instant.parse("2026-11-16T14:00:00Z")))
        assertFalse(ClubPage.cacheIsFresh(fetched.minusSeconds(60), fetched, null)) // clock went backwards
    }
}

class ClubRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class FakeSite : ClubHttp {
        var body = ClubFixture.currentJson
        var etag = "\"v1\""
        var pastBody = ClubFixture.gamesJson
        var pastEtag = "\"p1\""
        var offline = false
        var pastOffline = false
        val requests = mutableListOf<String?>() // the ETag sent with each request for current.json
        val pastRequests = mutableListOf<String?>() // and for games.json

        override fun get(url: String, etag: String?): ClubHttp.Response {
            val past = url == ClubApi.GAMES_URL
            (if (past) pastRequests else requests) += etag
            if (offline || (past && pastOffline)) throw IOException("offline")
            val (body, current) = if (past) pastBody to pastEtag else body to this.etag
            return if (etag != null && etag == current) ClubHttp.Response(true, "", etag) else ClubHttp.Response(false, body, current)
        }
    }

    private val site = FakeSite()
    private var now = Instant.parse("2026-12-01T12:00:00Z")
    private fun repo() = ClubRepository(tmp.root, site) { now }

    @Test
    fun `fresh picks are used without the network`() {
        assertEquals(3, (repo().load() as ClubResult.Ok).picks.size)
        assertEquals(listOf<String?>(null), site.requests)
        now = now.plusSeconds(3600)
        assertEquals(3, (repo().load() as ClubResult.Ok).picks.size)
        assertEquals(1, site.requests.size)
    }

    @Test
    fun `the next announced change makes saved picks stale`() {
        now = Instant.parse("2026-12-05T22:00:00Z")
        repo().load()
        now = Instant.parse("2026-12-06T00:00:01Z") // a new week, well within 6 hours
        repo().load()
        assertEquals(listOf(null, "\"v1\""), site.requests)
    }

    @Test
    fun `stale or forced loads revalidate with the etag`() {
        repo().load()
        now = now.plusSeconds(7 * 3600)
        val r = repo().load() as ClubResult.Ok
        assertEquals(listOf(null, "\"v1\""), site.requests)
        assertFalse(r.fromCache)
        assertEquals(now, r.fetchedAt)
        repo().load(force = true)
        assertEquals(3, site.requests.size)
    }

    @Test
    fun `offline falls back to the saved picks`() {
        repo().load()
        site.offline = true
        val r = repo().load(force = true) as ClubResult.Ok
        assertTrue(r.fromCache)
        assertTrue(ClubRepository(tmp.newFolder(), site).load() is ClubResult.NetworkError)
    }

    @Test
    fun `a file that doesn't parse isn't saved`() {
        repo().load()
        site.body = "<html>down for maintenance</html>"
        site.etag = "\"v2\""
        assertEquals(ClubResult.ParseError, repo().load(force = true))
        site.offline = true
        assertEquals(3, (repo().load(force = true) as ClubResult.Ok).picks.size) // old file still there
    }

    @Test
    fun `pages saved before the API are cleared`() {
        java.io.File(tmp.root, "club.html").writeText("<html></html>")
        java.io.File(tmp.root, "games.html").writeText("<html></html>")
        repo().load()
        assertFalse(java.io.File(tmp.root, "club.html").exists())
        assertFalse(java.io.File(tmp.root, "games.html").exists())
    }

    @Test
    fun `past picks come from games json, saved and revalidated beside the current picks`() {
        assertEquals(6, (repo().load() as ClubResult.Ok).past.size)
        assertEquals(listOf<String?>(null), site.pastRequests)
        now = now.plusSeconds(3600)
        assertEquals(6, (repo().load() as ClubResult.Ok).past.size) // fresh: from disk
        assertEquals(1, site.pastRequests.size)
        repo().load(force = true)
        assertEquals(listOf(null, "\"p1\""), site.pastRequests)
        site.offline = true
        assertEquals(6, (repo().load(force = true) as ClubResult.Ok).past.size)
    }

    @Test
    fun `a games file that fails or changes keeps the saved past picks`() {
        repo().load()
        site.pastOffline = true
        val r = repo().load(force = true) as ClubResult.Ok
        assertEquals(3, r.picks.size)
        assertEquals(6, r.past.size)
        site.pastOffline = false
        site.pastBody = "<html>redesigned</html>"
        site.pastEtag = "\"p2\""
        assertEquals(6, (repo().load(force = true) as ClubResult.Ok).past.size)
        // With nothing saved, a missing games file means no past picks, not a failed load.
        site.pastOffline = true
        val fresh = ClubRepository(tmp.newFolder(), site) { now }.load() as ClubResult.Ok
        assertEquals(3, fresh.picks.size)
        assertEquals(emptyList<ClubPick>(), fresh.past)
    }
}

class RaConsolesTest {
    @Test
    fun `labels map to consoles`() {
        assertEquals(RaConsoles.NINTENDO_64, RaConsoles.fromTitle("Paper Mario (N64)")?.id)
        assertEquals(RaConsoles.SUPER_NINTENDO, RaConsoles.fromTitle("Donkey Kong Country (SNES)")?.id)
        assertEquals(RaConsoles.ARCADE, RaConsoles.fromTitle("Neo Turf Masters (Arcade)")?.id)
        assertEquals(RaConsoles.SUPER_NINTENDO, RaConsoles.fromTitle("Something (sfc)")?.id)
        assertEquals(RaConsoles.PLAYSTATION, RaConsoles.fromTitle("Spyro (PS1)")?.id)
        assertNull(RaConsoles.fromTitle("Mystery (Zork Machine)"))
        assertNull(RaConsoles.fromTitle("No label"))
        assertEquals("Zork Machine", RaConsoles.labelOf("Mystery (Zork Machine)"))
        assertEquals("Super Metroid: GBA Edition", RaConsoles.titleWithoutLabel("Super Metroid: GBA Edition (GBA)"))
        assertEquals(10056, RaConsoles.gameIdFromUrl("https://retroachievements.org/game/10056"))
        assertEquals(0, RaConsoles.gameIdFromUrl(""))
    }
}

/** Opt-in: parses real saved copies of the API's current.json (`-PclubCurrent=...`) and games.json (`-PclubGames=...`). */
class SavedClubApiTest {
    @Test
    fun `real saved files parse`() {
        val path = System.getProperty("club.current").orEmpty()
        org.junit.Assume.assumeTrue("no saved file given", path.isNotEmpty())
        val current = ClubApi.parseCurrent(java.io.File(path).readText())!!
        for (p in current.picks) println("${p.event} | ${p.next} | ${p.title} | console=${p.console?.fullName} game=${p.gameId} | ${p.stats}")
        val pastPath = System.getProperty("club.games").orEmpty()
        val past = if (pastPath.isEmpty()) emptyList() else ClubApi.parseGames(java.io.File(pastPath).readText())
        println("past picks: ${past.size}; first: ${past.firstOrNull()?.let { it.event + " | " + it.title }}; unknown consoles: ${past.filter { it.console == null }.map { it.title }}")
        if (pastPath.isNotEmpty()) assertTrue(past.isNotEmpty() && past.all { it.console != null && it.gameId > 0 && it.type != null })
        println("next change after now: ${ClubApi.nextChange(current.changes, Instant.now())}")
        assertTrue(current.picks.isNotEmpty())
        assertTrue(current.picks.all { it.console != null && it.gameId > 0 && it.type != null && it.endsAt != null })
    }
}

class PlatformConsolesTest {
    private val catalogue = app.retrolauncher.catalogue.Catalogue.parse(
        """{"format":1,"platforms":[
          {"id":"nes","name":"NES","retroAchievementsConsoleIds":[7]},
          {"id":"fds","name":"Famicom Disk System","retroAchievementsConsoleIds":[7]},
          {"id":"wii","name":"Wii","retroAchievementsConsoleIds":[19,20]},
          {"id":"wiiu","name":"Wii U","retroAchievementsConsoleIds":[20,19]}
        ]}"""
    )

    private fun holding(consoleId: Int) =
        catalogue.platforms.filter { PlatformConsoles.holds(it, consoleId) }.map { it.id }

    @Test
    fun `catalogue mistags are corrected`() {
        assertEquals(listOf("fds"), holding(RaConsoles.FAMICOM_DISK_SYSTEM)) // the catalogue says 7
        assertEquals(listOf("nes"), holding(RaConsoles.NINTENDO)) // fds no longer searched for NES picks
        assertEquals(listOf("wii"), holding(RaConsoles.WII))
        assertEquals(listOf("wiiu"), holding(RaConsoles.WII_U))
    }
}

class HomeCardsTest {
    private fun row(event: String, title: String) =
        app.retrolauncher.ui.PickRow(ClubPick(event, "", title, "", "", "https://retroachievements.org/game/1", "", emptyList()))

    @Test
    fun `four types in order, then specials, then test picks`() {
        val week = row("Game of the Week November 15 - 21, 2026", "A (GBA)")
        val season = row("Game of the Season Q4 2026 (Oct 1 - Dec 31)", "B (N64)")
        val special = row("Halloween Special October 2026", "C (PS1)")
        val secondMonth = row("Game of the Month November 2026", "D (SNES)")
        val month = row("Game of the Month November 2026", "E (SNES)")
        val test = row(app.retrolauncher.ui.DEBUG_EVENT, "F (PS1)")
        val cards = app.retrolauncher.ui.homeCards(listOf(test, special, month, week, season, secondMonth))
        assertEquals(
            listOf(
                "Game of the Week" to "A (GBA)",
                "Game of the Month" to "E (SNES)",
                "Romhack of the Month" to null, // no current romhack
                "Game of the Season" to "B (N64)",
                "Halloween Special October 2026" to "C (PS1)",
                "Game of the Month November 2026" to "D (SNES)", // a second pick of a type is kept
                "Test pick" to "F (PS1)",
            ),
            cards.map { it.label to it.row?.pick?.title },
        )
    }
}

class StatsOrderTest {
    @Test
    fun `stats read rating, beaten, completed, mastered, time to beat`() {
        val pick = ClubPick("e", "", "X (GBA)", "", "", "", "", listOf(
            ClubStat("Time to beat", "~2 hrs"), ClubStat("Mastered", "3"), ClubStat("Players", "40"),
            ClubStat("Beaten", "24"), ClubStat("Completed", "5"), ClubStat("Rating", "7.2/10"),
        ))
        assertEquals(listOf("Rating", "Beaten", "Completed", "Mastered", "Time to beat", "Players"), pick.statsInOrder.map { it.key })
    }
}

class PastPicksParseTest {
    private val past = ClubApi.parseGames(ClubFixture.gamesJson)

    @Test
    fun `past games parse newest first, specials included`() {
        assertEquals(
            listOf(
                "Game of the Week November 15 - 21, 2026" to "Alien Hominid (GBA)",
                "Game of the Week September 27 - October 3, 2026" to "Michael Jackson's Moonwalker (MD)",
                "Halloween Special October 2026" to "Super Ghouls 'n Ghosts (SNES)",
                "Game of the Season Q3 2026 (Jul 1 - Sep 30)" to "Kingdom Hearts (PS2)",
                "Romhack of the Month March 2026" to "Pokémon Renegade Platinum (NDS)",
                "Game of the Season Q2 2026 (Apr 1 - Jun 30)" to "Castlevania: Symphony of the Night (PS1)",
            ),
            past.map { it.event to it.title },
        )
        // Before the club counted, "0 beaten" means no data, so there's no Beaten stat.
        assertEquals(listOf(ClubStat("Time to beat", "~5.6 hrs")), past.last().stats)
        assertEquals(listOf(ClubStat("Rating", "8.1/10"), ClubStat("Beaten", "23"), ClubStat("Time to beat", "~5.6 hrs")), past[3].stats)
        val alien = past[0]
        assertEquals(5068, alien.gameId)
        assertEquals("https://retroachievements.org/game/5068", alien.raUrl)
        assertEquals(RaConsoles.GAMEBOY_ADVANCE, alien.console?.id)
        assertEquals("Alien Hominid", alien.displayTitle)
        assertEquals("https://www.playretrogamesclub.com/img/5068.png", alien.imageUrl)
        assertEquals(Instant.parse("2026-11-22T00:00:00Z"), alien.endsAt)
        assertEquals(RaConsoles.MEGA_DRIVE, past[1].console?.id)
        assertEquals("2026-09-27", ClubPage.periodStart(past[1].event.removePrefix("Game of the Week").trim()).toString())
    }

    @Test
    fun `a repeat pick counts its picks and seasons show without their days`() {
        assertEquals(listOf(1, 1, 1, 1, 2, 1), past.map { it.timesPicked })
        assertEquals("Romhack of the Month March 2026", past[4].eventLabel)
        assertEquals("Game of the Season Q3 2026", past[3].eventLabel)
        assertEquals("March 2026 and 1 more", past[4].periodLabel)
        assertEquals("Q3 2026", past[3].periodLabel)
    }

    @Test
    fun `specials are one type, named for their occasion, dated by their start`() {
        val special = past[2]
        assertEquals(app.retrolauncher.ui.PickType.SPECIAL, special.type)
        assertEquals("October 2026", special.periodLabel)
        assertEquals("2026-10-01", ClubPage.periodStart("October 2026").toString())
        assertEquals("Christmas Special", ClubPage.specialName("Christmas Special December 2026"))
        assertNull(ClubPage.specialName("Game of the Month December 2026"))
        // Without a matching start date, the year is all there is.
        assertEquals("2025", ClubPage.specialPeriod("2025", "2026-10-01T00:00:00Z"))
        assertEquals("2026", ClubPage.specialPeriod("2026", ""))
        assertEquals("December 2026", ClubPage.specialPeriod("2026", "2026-12-01T00:00:00Z"))
    }

    @Test
    fun `every console the club uses is known`() {
        for (sys in listOf("Arcade", "DC", "GB", "GBA", "GBC", "GC", "MD", "N64", "NDS", "NES", "PCE", "PS1", "PS2", "PSP", "SMS", "SNES", "Wii")) {
            assertTrue(sys, RaConsoles.fromTitle("Game ($sys)") != null)
        }
    }

    @Test
    fun `API period labels read in the app's wording`() {
        assertEquals("November 15 - 21, 2026", ClubPage.pastPeriod("Nov 15 to 21, 2026"))
        assertEquals("August 30 - September 5, 2026", ClubPage.pastPeriod("Aug 30 to Sep 5, 2026"))
        assertEquals("December 28 - January 3, 2027", ClubPage.pastPeriod("Dec 28 to Jan 3, 2027"))
        assertEquals("July 2024", ClubPage.pastPeriod("July 2024"))
        assertEquals("March 2026", ClubPage.pastPeriod("March 2026 and 1 more"))
        assertEquals("Q1 2027 (Jan 1 - Mar 31)", ClubPage.pastPeriod("January to March 2027"))
        assertEquals("Q4 2026 (Oct 1 - Dec 31)", ClubPage.pastPeriod("October to December 2026"))
        assertEquals("2026", ClubPage.pastPeriod("2026"))
    }

}

class PeriodStartTest {
    @Test
    fun `weeks, months and seasons start on their first day`() {
        fun d(text: String) = ClubPage.periodStart(text)?.toString()
        assertEquals("2026-11-08", d("November 8 - 14, 2026"))
        assertEquals("2026-08-30", d("August 30 - September 5, 2026"))
        assertEquals("2026-12-28", d("December 28 - January 3, 2027"))
        assertEquals("2024-08-01", d("August 2024"))
        assertEquals("2026-10-01", d("Q4 2026 (Oct 1 - Dec 31)"))
        assertEquals("2025-04-01", d("Q2 2025 (Apr 1 - Jun 30)"))
        assertNull(d("Halloween Special"))
    }
}

class PastFilterTest {
    private fun row(event: String, title: String, state: app.retrolauncher.ui.PickState = app.retrolauncher.ui.PickState.CHECKING) =
        app.retrolauncher.ui.PickRow(ClubPick(event, "", title, "", "", "https://retroachievements.org/game/1", "", emptyList()), state)

    private val week = row("Game of the Week November 8 - 14, 2026", "A (GBA)", app.retrolauncher.ui.PickState.MISSING)
    private val month = row("Game of the Month October 2026", "B (SNES)", app.retrolauncher.ui.PickState.READY)
    private val romhack = row("Romhack of the Month October 2026", "C (SNES)")
    private val season = row("Game of the Season Q3 2026 (Jul 1 - Sep 30)", "D (N64)", app.retrolauncher.ui.PickState.UNKNOWN)
    private val oldWeek = row("Game of the Week October 4 - 10, 2026", "E (NES)", app.retrolauncher.ui.PickState.MISSING)
    private val special = row("Halloween Special October 2026", "F (SNES)", app.retrolauncher.ui.PickState.MISSING)
    private val all = listOf(season, oldWeek, romhack, special, week, month)

    private fun titles(filter: app.retrolauncher.ui.PastFilter) =
        app.retrolauncher.ui.applyPastFilter(all, filter).map { it.pick.title.first() }.joinToString("")

    @Test
    fun `merged newest first, oldest first reverses`() {
        // On the same start date, month before romhack before special.
        assertEquals("AEBCFD", titles(app.retrolauncher.ui.PastFilter()))
        assertEquals("DFCBEA", titles(app.retrolauncher.ui.PastFilter(sort = app.retrolauncher.ui.PastSort.OLDEST)))
    }

    @Test
    fun `filters by type and by ROM`() {
        val weeks = app.retrolauncher.ui.PastFilter(types = setOf(app.retrolauncher.ui.PickType.WEEK))
        assertEquals("AE", titles(weeks))
        assertEquals("B", titles(app.retrolauncher.ui.PastFilter(rom = app.retrolauncher.ui.RomFilter.HAVE)))
        // Still checking (C) shows under neither; an unsupported console counts as missing.
        assertEquals("AEFD", titles(app.retrolauncher.ui.PastFilter(rom = app.retrolauncher.ui.RomFilter.MISSING)))
        assertEquals("F", titles(app.retrolauncher.ui.PastFilter(types = setOf(app.retrolauncher.ui.PickType.SPECIAL))))
        // From Any, a type shows only that type; turning off the last one goes back to Any.
        assertEquals(weeks, app.retrolauncher.ui.PastFilter().toggle(app.retrolauncher.ui.PickType.WEEK))
        assertEquals(app.retrolauncher.ui.PastFilter(), weeks.toggle(app.retrolauncher.ui.PickType.WEEK))
    }
}

class PastSortMoreTest {
    private fun row(event: String, title: String, beaten: String?) = app.retrolauncher.ui.PickRow(
        ClubPick(event, "", title, "", "", "https://retroachievements.org/game/1", "", listOfNotNull(beaten?.let { ClubStat("Beaten", it) })),
    )
    private val a = row("Game of the Week November 8 - 14, 2026", "zelda (SNES)", "43")
    private val b = row("Game of the Week November 1 - 7, 2026", "Alien Hominid (GBA)", "51")
    private val c = row("Game of the Month October 2026", "Metroid (SNES)", null)
    private val all = listOf(c, a, b)

    private fun titles(filter: app.retrolauncher.ui.PastFilter) =
        app.retrolauncher.ui.applyPastFilter(all, filter).map { it.pick.displayTitle.first().uppercaseChar() }.joinToString("")

    @Test
    fun `most beaten, title and console`() {
        assertEquals("AZM", titles(app.retrolauncher.ui.PastFilter(sort = app.retrolauncher.ui.PastSort.MOST_BEATEN)))
        assertEquals("AMZ", titles(app.retrolauncher.ui.PastFilter(sort = app.retrolauncher.ui.PastSort.TITLE)))
        assertEquals("ZAM", titles(app.retrolauncher.ui.PastFilter(sort = app.retrolauncher.ui.PastSort.LEAST_BEATEN)))
        assertEquals("ZM", titles(app.retrolauncher.ui.PastFilter(console = RaConsoles.SUPER_NINTENDO)))
        assertEquals(
            listOf("GBA" to 1, "SNES" to 2),
            app.retrolauncher.ui.pastConsoles(all).map { it.second to it.third },
        )
    }
}

class PastFilterSaveAndSurpriseTest {
    @Test
    fun `filters save and load, and bad text falls back to defaults`() {
        val filter = app.retrolauncher.ui.PastFilter(
            sort = app.retrolauncher.ui.PastSort.LEAST_BEATEN,
            types = setOf(app.retrolauncher.ui.PickType.MONTH, app.retrolauncher.ui.PickType.WEEK),
            rom = app.retrolauncher.ui.RomFilter.HAVE,
            console = RaConsoles.SUPER_NINTENDO,
        )
        assertEquals(filter, app.retrolauncher.ui.PastFilter.decode(filter.encode()))
        assertEquals(app.retrolauncher.ui.PastFilter(), app.retrolauncher.ui.PastFilter.decode(null))
        assertEquals(app.retrolauncher.ui.PastFilter(), app.retrolauncher.ui.PastFilter.decode("sort=WHATEVER;types=;junk"))
        // "Any", saved before specials had a type, still means every type.
        assertEquals(app.retrolauncher.ui.PastFilter(), app.retrolauncher.ui.PastFilter.decode("types=WEEK,MONTH,ROMHACK,SEASON"))
    }

    @Test
    fun `surprise prefers ready picks, then found ROMs`() {
        fun row(title: String, state: app.retrolauncher.ui.PickState) =
            app.retrolauncher.ui.PickRow(ClubPick("Game of the Week November 8 - 14, 2026", "", title, "", "", "", "", emptyList()), state)
        val ready = row("A (GBA)", app.retrolauncher.ui.PickState.READY)
        val noEmu = row("B (GBA)", app.retrolauncher.ui.PickState.NO_EMULATOR)
        val missing = row("C (GBA)", app.retrolauncher.ui.PickState.MISSING)
        repeat(20) {
            assertEquals(ready, app.retrolauncher.ui.surprisePick(listOf(missing, ready, noEmu)))
            assertEquals(noEmu, app.retrolauncher.ui.surprisePick(listOf(missing, noEmu)))
        }
        assertEquals(missing, app.retrolauncher.ui.surprisePick(listOf(missing)))
        assertNull(app.retrolauncher.ui.surprisePick(emptyList()))
    }
}

class RomLinksUnverifiedTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `a file used anyway stays marked unverified after reloading`() {
        val file = java.io.File(tmp.root, "links.json")
        val game = app.retrolauncher.library.Game("k1", "snes", "Game (Europe).sfc", "Game", "/roms/Game (Europe).sfc", null, 10, 20)
        RomLinks(file).save(42, game, unverified = true)
        RomLinks(file).save(7, game.copy(key = "k2"))
        val reloaded = RomLinks(file)
        assertTrue(reloaded.get(42)!!.unverified)
        assertFalse(reloaded.get(7)!!.unverified)
    }
}

class PlainNoticesTest {
    @Test
    fun `notices read as plain text`() {
        val md = "# Third-party notices\n\n```\nMIT License\n```\n\n| Library | Licence |\n|---|---|\n| [jsoup](https://jsoup.org/) | MIT |\n\nUses `RaHash.kt`."
        assertEquals(
            "Third-party notices\n\nMIT License\n\nLibrary — Licence\njsoup (https://jsoup.org/) — MIT\n\nUses RaHash.kt.",
            app.retrolauncher.ui.plainNotices(md),
        )
    }
}

class TimeLeftTest {
    private fun pick(event: String, next: String = "") = ClubPick(event, next, "X (GBA)", "", "", "", "", emptyList())
    private fun utc(text: String) = Instant.parse(text)

    @Test
    fun `a pick ends when the API says, else at its period's end`() {
        assertEquals(utc("2026-11-22T00:00:00Z"), ClubPage.endsAt(pick("Game of the Week November 15 - 21, 2026")))
        assertEquals(utc("2026-12-01T00:00:00Z"), ClubPage.endsAt(pick("Romhack of the Month November 2026")))
        assertEquals(utc("2027-01-01T00:00:00Z"), ClubPage.endsAt(pick("Game of the Season Q4 2026 (Oct 1 - Dec 31)")))
        assertNull(ClubPage.endsAt(pick("Halloween Special")))
        // The API's end wins, even over a next line about a vote's date.
        val api = ClubApi.parseCurrent(ClubFixture.currentJson)!!.picks
        assertEquals(utc("2027-01-01T00:00:00Z"), ClubPage.endsAt(api[1]))
        assertEquals(utc("2027-01-01T00:00:00Z"), ClubPage.endsAt(api[2])) // a special too
    }

    @Test
    fun `days left round up, with the final day called out`() {
        val end = utc("2026-11-22T00:00:00Z")
        assertEquals("3 days left", app.retrolauncher.ui.timeLeftLabel(end, utc("2026-11-19T00:00:00Z")))
        assertEquals("2 days left", app.retrolauncher.ui.timeLeftLabel(end, utc("2026-11-20T09:00:00Z")))
        assertEquals("Last day", app.retrolauncher.ui.timeLeftLabel(end, utc("2026-11-21T03:00:00Z")))
        assertNull(app.retrolauncher.ui.timeLeftLabel(end, utc("2026-11-22T00:00:01Z")))
        assertNull(app.retrolauncher.ui.timeLeftLabel(null, end))
    }
}

class GameDetailsTest {
    private fun game(title: String, genre: String?, year: String?, hack: Boolean = false, event: String = "gotw") = """
        {"title": "$title", "is_hack": $hack, "console_short": "SNES", "release_year": ${year?.let { "\"$it\"" } ?: "null"},
         "genre": ${genre?.let { "\"$it\"" } ?: "null"}, "retroachievements_id": ${title.length},
         "picks": [{"event": "$event", "event_name": "${if (event == "rhotm") "Romhack of the Month" else "Game of the Week"}",
                    "label": "Nov 15 to 21, 2026", "starts": "2026-11-15T00:00:00Z", "ends": "2026-11-22T00:00:00Z"}]}
    """

    private val games = ClubApi.parseGames(
        """{"version": 1, "games": [${listOf(
            game("Metroid", "Action", "1986"),
            game("Zelda", "Adventure", "c. 1991"),
            game("Alien", null, null),
            game("Banjo Hack", "Platformer", "2023", hack = true),
            game("Rogue Dawn", "Action", "2017", hack = true, event = "rhotm"),
        ).joinToString(",")}]}""",
    )

    @Test
    fun `genre, release year and romhacks come from games json`() {
        val metroid = games[0]
        assertEquals("Action", metroid.genre)
        assertEquals(1986, metroid.releaseYear)
        assertEquals(1991, games[1].releaseYear) // the year inside the text
        assertEquals("", games[2].genre)
        assertNull(games[2].releaseYear)
        assertFalse(metroid.isHack)
        assertTrue(games[3].isHack)
        // "Romhack" beside the console, unless the pick's type already says so.
        assertEquals("Super Nintendo · Romhack · Platformer · 2023", games[3].detailLine())
        assertEquals("SNES · Romhack", games[3].consoleLine())
        assertFalse(games[4].showsHackTag)
    }

    @Test
    fun `current picks borrow genre and year from games json, and count their ratings`() {
        val current = ClubApi.parseCurrent(ClubFixture.currentJson)!!.picks
        assertEquals(16, current[0].ratings)
        assertNull(current[2].ratings) // no rating, so no count
        assertEquals("", current[0].genre)
        val past = listOf(ClubPick("e", "", "Super Punch-Out!! (SNES)", "", "", "https://retroachievements.org/game/539", "", emptyList(), genre = "Sports", releaseYear = 1994))
        val detailed = ClubApi.withDetails(current, past)
        assertEquals("Sports", detailed[0].genre)
        assertEquals(1994, detailed[0].releaseYear)
        assertEquals(current[1], detailed[1]) // no match, unchanged
    }

    @Test
    fun `history sorts by genre and by release year`() {
        val rows = games.map { app.retrolauncher.ui.PickRow(it) }
        fun titles(sort: app.retrolauncher.ui.PastSort) =
            app.retrolauncher.ui.applyPastFilter(rows, app.retrolauncher.ui.PastFilter(sort = sort)).map { it.pick.displayTitle }
        assertEquals(listOf("Metroid", "Rogue Dawn", "Zelda", "Banjo Hack", "Alien"), titles(app.retrolauncher.ui.PastSort.GENRE))
        assertEquals(listOf("Banjo Hack", "Rogue Dawn", "Zelda", "Metroid", "Alien"), titles(app.retrolauncher.ui.PastSort.RELEASE_NEWEST))
        assertEquals(listOf("Metroid", "Zelda", "Rogue Dawn", "Banjo Hack", "Alien"), titles(app.retrolauncher.ui.PastSort.RELEASE_OLDEST))
    }
}
