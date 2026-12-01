# RetroArch on Android: launching and switching games

How RetroArch for Android responds when another app starts a game in it, why the launcher
asks before starting a RetroArch game while RetroArch is running, and what we tried to avoid
that.

**Tested November 2026** on a Retroid Pocket 5 (Android 13) with RetroArch 1.22.2_GIT
(`com.retroarch.aarch64`). We read its behaviour from its compiled `RetroActivityFuture` and
checked it with adb. Upstream source:
[`RetroActivityFuture.java`](https://github.com/libretro/RetroArch/blob/master/pkg/android/phoenix/src/com/retroarch/browser/retroactivity/RetroActivityFuture.java).

## How RetroArch handles a game request

RetroArch's game screen, `RetroActivityFuture`, is `singleInstance`. A launcher starts a game
by sending it an intent with `ROM` (the game's path) and `LIBRETRO` (the core) as extras.

- **RetroArch not running:** it starts and loads the game. With Auto Load State on, it
  resumes from the game's auto save state.
- **RetroArch running:** the intent arrives in `onNewIntent`, which compares its `ROM` and
  `LIBRETRO` with the *last intent RetroArch received*:
  - **Both match, or the new intent names no game:** RetroArch keeps what it has open and
    comes back to the front.
  - **Either differs:** it calls `finish()` and `System.exit(0)` on the spot. The open game
    isn't closed properly, so **its auto save state isn't written**, and progress since its
    last save is lost. This build doesn't start the new game either, so it has to be launched
    again. (Upstream builds since then restart into the new game, but still don't save.)

**"The last intent RetroArch received" isn't necessarily the launcher's:**

- Opening RetroArch from its **icon** goes through `MainMenuActivity`, which sends the game
  screen an intent naming **no game**. The game stays open, but RetroArch now holds a request
  with no `ROM`. Any later request that names a game, even the same one, makes it exit.
- **Cocoon** or another launcher may have sent its own game since.
- Loading a game from **RetroArch's own menu** doesn't change the stored request at all.

So the launcher can't know which game RetroArch has open, and should never hand a running
RetroArch a game.

## Don't clear RetroArch's task

The Cocoon catalogue launches RetroArch with `--activity-clear-task --activity-clear-top`.
If RetroArch is still running (after the player pressed Home), Android then destroys its
activity and recreates it inside the same process. The old activity never finishes shutting
down (logcat: `Activity destroy timeout`), and RetroArch hangs or crashes. `GameLauncher`
drops both flags for RetroArch, so requests reach `onNewIntent` instead.

## What the launcher does

`RetroArchSession` checks whether RetroArch's game screen is running:

- **Running:** the launcher asks first. **Resume** sends `RetroActivityFuture` an intent
  with no extras, which RetroArch always treats as "same game" and just brings back,
  whatever it has open. **Start anyway** sends the game, and loses unsaved progress.
- **Closed:** the game is started directly.

It can tell from Usage Access (`PACKAGE_USAGE_STATS`), which shows other apps' activity
events. Only the game screen's events count, since `MainMenuActivity` interleaves its own:

| Last events for `RetroActivityFuture` | Meaning |
|---|---|
| `ACTIVITY_PAUSED`, then `ACTIVITY_STOPPED` | Home was pressed: still running |
| `ACTIVITY_STOPPED` alone | Quit, or it exited: the process was gone before it could pause |
| `ACTIVITY_RESUMED` or `ACTIVITY_PAUSED` | Running |
| Nothing in the last 3 days | Not running |

Without Usage Access the launcher can't tell, so it assumes RetroArch is open and always
asks. Its one blind spot: Android ending a backgrounded RetroArch to free memory logs no
event, so RetroArch still looks open. Resume then opens RetroArch's menu with no game.

## Ways to make RetroArch save and quit: none work

We looked for a way for the launcher to close RetroArch's game properly, which would write
its auto save state, before starting another game. None exists on this build:

- **Intent extras.** The game screen reads only startup settings (`ROM`, `LIBRETRO`,
  `CONFIGFILE`, `IME`, `DATADIR`, `SDCARD`, `EXTERNAL`, `DOWNLOADS`, `SCREENSHOTS`, `APK`,
  `REFRESH`, `ORIENTATION`, `QUITFOCUS`). None saves or closes the game.
- **`QUITFOCUS`.** It makes RetroArch call `System.exit(0)` in `onStop`, as soon as its screen
  is hidden. That skips the save too, and would lose progress every time the player pressed
  Home.
- **A setting to save when backgrounded.** There isn't one. Auto Save State
  (`savestate_auto_save`) only saves when a game is closed properly; the SaveRAM interval
  (`autosave_interval`) only covers the game's own battery saves.
- **Network commands.** On desktop RetroArch, `network_cmd_enable` makes it listen on UDP
  55355 for commands such as `CLOSE_CONTENT` and `GET_STATUS`. The Android build has the
  setting, but with it on, RetroArch never opened the port, and the command names aren't in
  its native library. The command listener isn't built into this version.
- **Killing RetroArch.** `ActivityManager.killBackgroundProcesses` is refused for other apps'
  processes ("Invalid packageName") when the caller targets API 34 or later, as this app
  does. Killing wouldn't save either.

Even with network commands, the launcher couldn't have turned them on for the player:
RetroArch's config is in its own `Android/data` folder, which other apps can't write to on
Android 11 and later, even with all-files access.

**How Cocoon handles it:** Cocoon runs a helper as root through the vendor's `PServerBinder`
service, found on Retroid, AYN and Ayaneo handhelds. It uses it to see RetroArch's tasks
exactly and to force-stop it. That doesn't save either: Cocoon also offers to resume the
suspended game or close it, and warns that unsaved data will be lost.

**To keep progress when switching games, quit the game from RetroArch's menu.** That closes
it properly and writes its auto save state.

## Worth rechecking

These are RetroArch behaviours, so recheck them when RetroArch updates:

- If a future Android build includes the network command listener, the launcher could send
  `CLOSE_CONTENT` before starting another game. It still couldn't enable the setting itself.
- If `onNewIntent` ever closes the open game properly before switching, the launcher would
  no longer need to ask.
