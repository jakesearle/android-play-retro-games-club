package app.retrolauncher.club

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

data class ClubStat(val key: String, val value: String)

/** One card from the club's current picks grid. */
data class ClubPick(
    /** "Game of the Week November 15 - 21, 2026" */
    val event: String,
    /** "New week starts November 22, 2026", may be empty. */
    val next: String,
    /** "Paper Mario (N64)", including the console label. */
    val title: String,
    val description: String,
    val imageUrl: String,
    val raUrl: String,
    val guideUrl: String,
    val stats: List<ClubStat>,
    /** How many times the club has picked this game; the past list shows a repeat pick once. */
    val timesPicked: Int = 1,
    /** When the pick's period started, from the API; null for test picks. */
    val startsAt: Instant? = null,
    /** When it ends (the moment the next one begins), from the API; null for test picks. */
    val endsAt: Instant? = null,
    /** The game's page on the club's site. */
    val pageUrl: String = "",
    /**
     * The event's name as the API gives it ("Game of the Week", "Christmas Special"), the start
     * of [event]; empty for test picks.
     */
    val eventName: String = "",
    /** "Metroidvania", from the API's games list; empty if unknown. */
    val genre: String = "",
    val releaseYear: Int? = null,
    /** A romhack rather than an official release (the API's `is_hack`). */
    val isHack: Boolean = false,
    /** How many members rated it, behind the Rating stat; null if unknown. */
    val ratings: Int? = null,
) {
    /** [event] without a trailing "(Oct 1 - Dec 31)", for showing. */
    val eventLabel: String get() = event.replace(TRAILING_PARENS, "")

    val gameId: Int get() = RaConsoles.gameIdFromUrl(raUrl)
    val console: RaConsoles.Console? get() = RaConsoles.fromTitle(title)
    val displayTitle: String get() = RaConsoles.titleWithoutLabel(title)

    /**
     * The stats in reading order: rating, then the awards from easiest to hardest (beaten, then
     * completed in softcore, then mastered in hardcore), then time to beat. Stats this list
     * doesn't know keep the page's order, after the known ones.
     */
    val statsInOrder: List<ClubStat>
        get() = stats.sortedBy { stat ->
            STAT_ORDER.indexOfFirst { it.equals(stat.key, ignoreCase = true) }.let { if (it < 0) STAT_ORDER.size else it }
        }
}

private val TRAILING_PARENS = Regex("""\s*\([^()]*\)$""")

private val STAT_ORDER = listOf("Rating", "Beaten", "Completed", "Mastered", "Time to beat")

/**
 * How the app words and dates club picks. The picks themselves come from the club's API
 * ([ClubApi]); this keeps the wording the app used when it read the club's web pages, which the
 * cards, sorting and filters are built on.
 */
object ClubPage {
    /** Saved API files are trusted at most this long, so member counts stay current. */
    const val MAX_CACHE_AGE_MS = 6 * 60 * 60 * 1000L

    /**
     * The special's name at the start of [event] ("Halloween Special" in "Halloween Special
     * October 2026"), or null if it isn't a special. The club names each special for its
     * occasion, so any "… Special" counts.
     */
    fun specialName(event: String): String? = SPECIAL_NAME.find(event.trim())?.value

    private val SPECIAL_NAME = Regex("""^\S.*?\bSpecial\b""")

    /**
     * The first day of a pick's period, for sorting: "November 8 - 14, 2026" (a week, which may
     * run into the next month or year), "November 2026" (a month) or "Q4 2026 (Oct 1 - Dec 31)"
     * (a season). Null if the text isn't one of those.
     */
    fun periodStart(period: String): LocalDate? {
        val p = period.trim()
        fun month(name: String) = MONTHS.indexOfFirst { it.equals(name, ignoreCase = true) }.takeIf { it >= 0 }?.plus(1)
        return runCatching {
            QUARTER.find(p)?.let { m ->
                val (q, year) = m.destructured
                return@runCatching LocalDate.of(year.toInt(), (q.toInt() - 1) * 3 + 1, 1)
            }
            WEEK.find(p)?.let { m ->
                val (startMonth, day, endMonth, _, year) = m.destructured
                val start = month(startMonth) ?: return@runCatching null
                val end = if (endMonth.isEmpty()) start else month(endMonth) ?: return@runCatching null
                // The year belongs to the last day: "December 28 - January 3, 2027" starts in 2026.
                return@runCatching LocalDate.of(year.toInt() - if (end < start) 1 else 0, start, day.toInt())
            }
            MONTH.find(p)?.let { m ->
                val (name, year) = m.destructured
                return@runCatching LocalDate.of(year.toInt(), month(name) ?: return@runCatching null, 1)
            }
            null
        }.getOrNull()
    }

    private val QUARTER = Regex("""^Q([1-4])\s+(\d{4})""")
    private val WEEK = Regex("""^([A-Za-z]+)\s+(\d{1,2})\s*-\s*(?:([A-Za-z]+)\s+)?(\d{1,2}),\s*(\d{4})""")
    private val MONTH = Regex("""^([A-Za-z]+)\s+(\d{4})$""")

    /**
     * A special's period: the API labels it with only its year ("2026"), so the month comes from
     * when it started ([latest], ISO 8601), making it read and sort like a month: "October 2026".
     * The year alone if that date is missing or from another year.
     */
    internal fun specialPeriod(period: String, latest: String): String {
        val year = period.toIntOrNull() ?: return period
        val date = runCatching { OffsetDateTime.parse(latest.trim()) }.getOrNull() ?: return period
        return if (date.year == year) "${MONTHS[date.monthValue - 1]} $year" else period
    }

    /** "March 2026 and 1 more": a game picked more than once. */
    private val MORE = Regex("""\s+and\s+(\d+)\s+more$""")

    /**
     * An API period label in the app's wording, so it reads, sorts and ends the same:
     * "Nov 15 to 21, 2026" → "November 15 - 21, 2026", "Sep 27 to Oct 3, 2026" →
     * "September 27 - October 3, 2026", "October to December 2026" → "Q4 2026 (Oct 1 - Dec 31)".
     * Months ("July 2024") are already the same. A trailing "and 1 more" is dropped.
     */
    internal fun pastPeriod(text: String): String {
        val p = text.trim().replace(MORE, "")
        fun month(abbr: String) = MONTHS.firstOrNull { it.startsWith(abbr.take(3), ignoreCase = true) }
        PAST_WEEK.find(p)?.let { m ->
            val (startMonth, startDay, endMonth, endDay, year) = m.destructured
            val start = month(startMonth) ?: return p
            val end = if (endMonth.isEmpty()) "" else (month(endMonth) ?: return p) + " "
            return "$start $startDay - $end$endDay, $year"
        }
        PAST_SEASON.find(p)?.let { m ->
            val (first, year) = m.destructured
            val q = listOf("January", "April", "July", "October").indexOfFirst { it.equals(first, ignoreCase = true) }
            return "Q${q + 1} $year (${QUARTER_DAYS[q]})"
        }
        return p
    }

    private val PAST_WEEK = Regex("""^([A-Za-z]+)\s+(\d{1,2})\s+to\s+(?:([A-Za-z]+)\s+)?(\d{1,2}),\s*(\d{4})$""")
    private val PAST_SEASON = Regex("""^(January|April|July|October)\s+to\s+(?:March|June|September|December)\s+(\d{4})$""", RegexOption.IGNORE_CASE)
    private val QUARTER_DAYS = listOf("Jan 1 - Mar 31", "Apr 1 - Jun 30", "Jul 1 - Sep 30", "Oct 1 - Dec 31")

    /**
     * The club started counting who beat each pick around here: the first week with a count is
     * June 28 – July 4, 2026, and the months and seasons before July 2026 all say 0. Picks that
     * started earlier show no Beaten stat rather than a misleading 0.
     */
    val BEATEN_COUNTED_FROM: LocalDate = LocalDate.of(2026, 6, 28)

    private val MONTHS = listOf(
        "January", "February", "March", "April", "May", "June", "July",
        "August", "September", "October", "November", "December",
    )
    /**
     * When a current pick ends: the API's end time, else the end of its period (a week, month or
     * quarter after it started), midnight UTC as the club's times run. Null for a special with
     * neither.
     */
    fun endsAt(pick: ClubPick): Instant? {
        pick.endsAt?.let { return it }
        val event = pick.event
        val (type, length) = PERIODS.entries.firstOrNull { event.startsWith(it.key) }?.let { it.key to it.value } ?: return null
        val start = periodStart(event.removePrefix(type).trim()) ?: return null
        return length(start).atStartOfDay().toInstant(ZoneOffset.UTC)
    }

    private val PERIODS: Map<String, (LocalDate) -> LocalDate> = mapOf(
        "Game of the Week" to { d -> d.plusWeeks(1) },
        "Game of the Month" to { d -> d.plusMonths(1) },
        "Romhack of the Month" to { d -> d.plusMonths(1) },
        "Game of the Season" to { d -> d.plusMonths(3) },
    )

    /** Whether a file fetched at [fetched] can be used at [now] without asking the site. */
    fun cacheIsFresh(now: Instant, fetched: Instant, nextChange: Instant?): Boolean {
        if (fetched.toEpochMilli() <= 0 || now.isBefore(fetched)) return false // clock went backwards
        if (now.toEpochMilli() - fetched.toEpochMilli() >= MAX_CACHE_AGE_MS) return false
        return nextChange == null || now.isBefore(nextChange)
    }
}
