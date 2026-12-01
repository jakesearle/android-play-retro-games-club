package app.retrolauncher.launch

import android.content.Context
import androidx.core.content.edit
import app.retrolauncher.club.RaConsoles
import app.retrolauncher.library.Game
import app.retrolauncher.library.RomSource

/** ROM folders and emulator choices, kept in SharedPreferences. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    var sources: List<RomSource>
        get() = prefs.getStringSet(SOURCES, emptySet()).orEmpty().mapNotNull(RomSource::fromKey).sortedBy { it.label }
        set(value) = prefs.edit { putStringSet(SOURCES, value.map { it.key }.toSet()) }

    fun choices(game: Game) = Choices(
        platformDefault = prefs.getString(platformKey(game.platformId), null),
        gameOverride = prefs.getString(gameKey(game), null),
    )

    fun platformDefault(platformId: String): String? = prefs.getString(platformKey(platformId), null)

    fun setPlatformDefault(platformId: String, playerId: String?) =
        prefs.edit { if (playerId == null) remove(platformKey(platformId)) else putString(platformKey(platformId), playerId) }

    fun setGameOverride(game: Game, playerId: String?) =
        prefs.edit { if (playerId == null) remove(gameKey(game)) else putString(gameKey(game), playerId) }

    private fun platformKey(id: String) = "platform/$id"
    private fun gameKey(game: Game) = "game/${game.key}"

    /** Whether the first-run setup has been finished or skipped. */
    var setupDone: Boolean
        get() = prefs.getBoolean(SETUP_DONE, false)
        set(value) = prefs.edit { putBoolean(SETUP_DONE, value) }

    /** How History is sorted and filtered, as the page encodes it (`PastFilter.encode`). */
    var pastFilter: String?
        get() = prefs.getString(PAST_FILTER, null)
        set(value) = prefs.edit { putString(PAST_FILTER, value) }

    /** The one-time tip about Cocoon's sub-folder setting has been shown. */
    var cocoonTipShown: Boolean
        get() = prefs.getBoolean(COCOON_TIP, false)
        set(value) = prefs.edit { putBoolean(COCOON_TIP, value) }

    /** Whose names consoles go by ("Genesis" or "Mega Drive"). Null follows the device's region. */
    var consoleRegion: RaConsoles.Region?
        get() = prefs.getString(CONSOLE_REGION, null)?.let { name -> RaConsoles.Region.entries.firstOrNull { it.name == name } }
        set(value) = prefs.edit { if (value == null) remove(CONSOLE_REGION) else putString(CONSOLE_REGION, value.name) }

    /** Which of the club's community links About shows: its Discord (the default) or its forum. */
    var communityLink: CommunityLink
        get() = prefs.getString(COMMUNITY_LINK, null)?.let { name -> CommunityLink.entries.firstOrNull { it.name == name } }
            ?: CommunityLink.DISCORD
        set(value) = prefs.edit { putString(COMMUNITY_LINK, value.name) }

    /** Your marks on games, by RA game ID: the mark's name ("DNF", "COMPLETED_ELSEWHERE"). */
    fun marks(): Map<Int, String> = prefs.all.mapNotNull { (k, v) ->
        if (!k.startsWith(MARK)) return@mapNotNull null
        val id = k.removePrefix(MARK).toIntOrNull() ?: return@mapNotNull null
        (v as? String)?.let { id to it }
    }.toMap()

    fun setMark(gameId: Int, mark: String?) =
        prefs.edit { if (mark == null) remove("$MARK$gameId") else putString("$MARK$gameId", mark) }

    /** Debug builds only: extra test picks, as "title|RetroAchievements URL" lines. */
    var debugPicks: List<String>
        get() = prefs.getString(DEBUG_PICKS, null)?.lines()?.filter { it.isNotBlank() }.orEmpty()
        set(value) = prefs.edit { putString(DEBUG_PICKS, value.joinToString("\n")) }

    private companion object {
        const val SOURCES = "sources"
        const val DEBUG_PICKS = "debug_picks"
        const val SETUP_DONE = "setup_done"
        const val PAST_FILTER = "past_filter"
        const val MARK = "mark/"
        const val COCOON_TIP = "cocoon_tip_shown"
        const val CONSOLE_REGION = "console_region"
        const val COMMUNITY_LINK = "community_link"
    }
}

/** Where the club talks: the links come from the API's index.json (`links`). */
enum class CommunityLink(val label: String, val title: String, val url: String, val about: String) {
    DISCORD("Discord", "Club Discord", "https://joeysrh.link/discord", "Chat about the picks with the club."),
    FORUM("Forum", "Club forum", "https://forum.joeysretrohandhelds.com", "Talk about the picks on the Joey's Retro Handhelds forum."),
}
