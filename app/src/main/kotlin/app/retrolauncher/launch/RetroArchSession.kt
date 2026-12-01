package app.retrolauncher.launch

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings as AndroidSettings
import android.util.Log

/**
 * Whether RetroArch is running, so the launcher never hands it a game while one is open.
 *
 * RetroArch can't switch games cleanly. Handed a game it compares with the last request it got:
 * if they differ it exits on the spot, without writing the open game's auto save state, so
 * progress since its last save is lost. The last request isn't necessarily this app's: opening
 * RetroArch from its icon replaces it with one naming no game, and Cocoon or RetroArch's own menu
 * can open another game. So the launcher doesn't track which game is open. If RetroArch is
 * running it asks first, and resumes with a request naming no game, which RetroArch always
 * treats as the same and just brings back; only a closed RetroArch is handed a game.
 *
 * Android doesn't show other apps' processes, but with Usage Access it does show their activity
 * events. Pressing Home mid-game leaves ACTIVITY_PAUSED then ACTIVITY_STOPPED; quitting, or
 * RetroArch exiting, leaves ACTIVITY_STOPPED alone, as the process is gone before it pauses.
 * One blind spot: Android ending a backgrounded RetroArch to free memory leaves no event, so it
 * still looks open.
 *
 * docs/RETROARCH.md has the details, and the ways to make RetroArch save first that don't work.
 */
class RetroArchSession(private val context: Context) {

    /**
     * RetroArch, which [intent] would start, may have a game open. [certain] is false without Usage
     * Access, when the launcher can't tell and assumes it's open.
     */
    data class Conflict(val intent: Intent, val certain: Boolean)

    /** A conflict if RetroArch may have a game open, or null if it's closed. */
    fun openGame(intent: Intent): Conflict? {
        val component = intent.component ?: return null
        return when (isRunning(component.packageName, component.className)) {
            false -> null
            true -> Conflict(intent, certain = true)
            null -> Conflict(intent, certain = false)
        }
    }

    /**
     * Brings RetroArch back as it is: its game screen with no game in the request, which it treats
     * as the game it has open. Opens RetroArch's menu if it turns out to be closed.
     */
    fun resumeIntent(conflict: Conflict): Intent =
        Intent().setComponent(conflict.intent.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * True or false from RetroArch's game screen's events over the last few days, or null without
     * Usage Access. Only [gameScreen]'s events count: RetroArch's launcher screen (MainMenuActivity)
     * interleaves its own.
     */
    private fun isRunning(pkg: String, gameScreen: String): Boolean? {
        if (!hasUsageAccess()) return null
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - LOOKBACK_MS, now)
        val event = UsageEvents.Event()
        var last: Int? = null
        var beforeLast: Int? = null
        while (events.getNextEvent(event)) {
            if (event.packageName != pkg || event.className != gameScreen) continue
            val type = event.eventType
            if (type != UsageEvents.Event.ACTIVITY_RESUMED && type != UsageEvents.Event.ACTIVITY_PAUSED &&
                type != UsageEvents.Event.ACTIVITY_STOPPED
            ) continue
            beforeLast = last
            last = type
        }
        Log.i(TAG, "$pkg game screen's last events: …$beforeLast, $last")
        return when (last) {
            null -> false // not used lately
            UsageEvents.Event.ACTIVITY_STOPPED -> beforeLast == UsageEvents.Event.ACTIVITY_PAUSED
            else -> true // paused or still resumed
        }
    }

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Android's Usage Access settings, where the player can let this app see RetroArch's events:
     * this app's own page where Settings supports it (Android 10+), else the list of apps.
     */
    fun usageAccessIntent(): Intent {
        val perApp = Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
        val intent = if (perApp.resolveActivity(context.packageManager) != null) perApp
        else Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private companion object {
        const val TAG = "RetroArchSession"
        /** How far back to look for RetroArch's events; Android keeps them for about this long. */
        const val LOOKBACK_MS = 3L * 24 * 60 * 60 * 1000
    }
}
