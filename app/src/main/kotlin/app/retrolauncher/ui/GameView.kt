package app.retrolauncher.ui

import android.view.KeyEvent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.retrolauncher.launch.RetroArchCores
import kotlinx.coroutines.launch

/** A button in the game view: what it says, and what A does. */
private data class Action(val label: String, val icon: ImageVector, val primary: Boolean = false, val run: () -> Unit)

/**
 * One pick in detail: box art, dates, stats, description, which file and emulator it uses (or
 * why it can't be played), and buttons for what can be done. A presses the focused button,
 * X plays, B goes back.
 */
@Composable
fun GameView(
    row: PickRow,
    vm: ClubViewModel,
    ra: RaState,
    /** Your own mark on this game, if any. */
    mark: PickMark?,
    /** L1/R1: the previous or next game in the list the game view was opened from. */
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    revision: Int,
    hasSources: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onChooseFile: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenLink: (link: String, fallbackUrl: String) -> Unit,
    showMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pick = row.pick
    // Signed in: this game's achievements and your progress, for the summary and "next" line.
    LaunchedEffect(pick.gameId, ra.user) { vm.loadRaGame(pick.gameId) }
    // A missing game: which versions RetroAchievements supports, so you know what to look for.
    LaunchedEffect(pick.gameId, ra.user, row.state) { if (row.state == PickState.MISSING) vm.loadSupported(pick) }
    val raGame = ra.games[pick.gameId]
    val raProgress = raGame?.progress ?: ra.progress[pick.gameId]
    val art by rememberBoxArt(pick.imageUrl)
    var pickerOpen by remember { mutableStateOf(false) }
    var markOpen by remember { mutableStateOf(false) }
    /** While a hack is being made: what's happening ("Downloading the patch…"). */
    var hackStatus by remember { mutableStateOf<String?>(null) }
    var copiesOpen by remember { mutableStateOf(false) }
    var getEmulatorOpen by remember { mutableStateOf(false) }
    var helpOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val help = remember(row, revision) { helpTopics(row, vm) }

    val actions = buildList {
        // No emulator for this game (or its console): getting one comes first.
        if (vm.needsEmulator(row)) add(Action("Get emulator", Icons.Filled.AddCircle) { getEmulatorOpen = true })
        when (row.state) {
            // With a working emulator, changing it is in the ⋮ menu.
            PickState.READY -> add(Action("Play", Icons.Filled.PlayArrow, primary = true) { onPlay() })
            PickState.NO_EMULATOR -> add(Action("Emulator", Icons.Filled.Build) { pickerOpen = true })
            PickState.CHOOSE_COPY -> add(Action("Choose copy", Icons.AutoMirrored.Filled.List) { copiesOpen = true })
            PickState.MISSING -> {
                if (row.patchBase != null) {
                    add(Action(if (hackStatus != null) "Making…" else "Make hack", Icons.Filled.Create, primary = true) {
                        if (hackStatus == null) {
                            hackStatus = "Starting…"
                            vm.makeHack(row, status = { hackStatus = it }, done = { message -> hackStatus = null; showMessage(message) })
                        }
                    })
                }
                add(Action("Choose ROM file", Icons.Filled.Search) { onChooseFile() })
                add(Action("Add ROM folder", Icons.Filled.Add) { onAddFolder() })
                add(Action("Search again", Icons.Filled.Refresh) { vm.checkPicks() })
            }
            PickState.UNKNOWN -> add(Action("Add ROM folder", Icons.Filled.Add) { onAddFolder() })
            PickState.NOT_CHECKED -> add(Action("Search again", Icons.Filled.Refresh) { vm.checkPicks() })
            PickState.CHECKING -> Unit
        }
        if (pick.raUrl.isNotEmpty()) add(Action("RetroAchievements", Icons.Filled.Star) { onOpenUrl(pick.raUrl) })
        if (pick.guideUrl.isNotEmpty()) add(Action("Guide", Icons.Filled.Info) { onOpenUrl(pick.guideUrl) })
    }
    // The ⋮ menu: less-used things to do with the game.
    val player = if (row.state == PickState.READY) row.game?.let(vm::playerFor) else null
    val menu = buildList {
        if (row.state == PickState.READY) {
            add(MenuItem("Emulator…", player?.let { "Plays in ${it.label}" }) { pickerOpen = true })
        }
        if (pick.gameId > 0) add(MenuItem("Mark as…", mark?.let { "Marked: ${it.label}" }) { markOpen = true })
        if (pick.pageUrl.isNotEmpty()) add(MenuItem("Club page", "The game on the club's site") { onOpenUrl(pick.pageUrl) })
    }
    val firstButton = remember { FocusRequester() }
    // The page below the header scrolls as one, box art, buttons and text together.
    val page = rememberScrollState()

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onPad { pad ->
                when (pad) {
                    Pad.X -> { onPlay(); true }
                    Pad.START -> if (menu.isNotEmpty()) { menuOpen = true; true } else false
                    Pad.B -> { onBack(); true }
                    Pad.L1 -> onPrevious?.let { it(); true } ?: false
                    Pad.R1 -> onNext?.let { it(); true } ?: false
                    else -> false
                }
            },
    ) {
        Header(status = null, title = pick.eventLabel, onHelp = if (help.isNotEmpty()) ({ helpOpen = true }) else null,
            onMenu = if (menu.isNotEmpty()) ({ menuOpen = true }) else null,
        )
        Row(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(page)
                .padding(horizontal = 24.dp, vertical = 4.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(160.dp)) {
                Box(
                    Modifier
                        .size(160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    art?.let { Image(it, contentDescription = "Box art", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                }
                Spacer(Modifier.height(10.dp))
                GameStatus(row.state)
            }
            Column(Modifier.weight(1f).padding(start = 20.dp)) {
                Text(pick.displayTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(pick.detailLine(), fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                if (pick.next.isNotEmpty()) {
                    Text(pick.next, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                }
                if (pick.timesPicked > 1) {
                    Text("Picked ${pick.timesPicked} times", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                }
                if (pick.stats.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (stat in pick.statsInOrder) {
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stat.value, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                val label = if (stat.key == "Rating" && pick.ratings != null) {
                                    "from ${pick.ratings} rating${if (pick.ratings == 1) "" else "s"}"
                                } else {
                                    stat.key
                                }
                                Text(" $label", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
                if (ra.user != null) {
                    Spacer(Modifier.height(6.dp))
                    RaSummary(raProgress, raGame?.players ?: ra.players[pick.gameId], loaded = raGame != null)
                }
                if (mark != null) {
                    Spacer(Modifier.height(4.dp))
                    Text("Marked: ${mark.label}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    actions.forEachIndexed { i, action ->
                        ActionButton(
                            action.label,
                            action.icon,
                            primary = action.primary,
                            onClick = action.run,
                            modifier = if (i == 0) Modifier.focusRequester(firstButton) else Modifier,
                        )
                    }
                }
                hackStatus?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(10.dp))
                // The game's summary, then which file and emulator it uses (or what's missing).
                Description(
                    pick.description,
                    statusLine(row, vm, revision, hasSources),
                    page,
                    next = raGame?.nextToBeat()?.let { "Next towards beating it: ${it.title}. ${it.description}".trim() },
                    supported = supportedText(row, ra),
                )
            }
        }
        Footer(start = {
            if (menu.isNotEmpty()) PadHint("Start", "Menu")
            if (onPrevious != null || onNext != null) PadHint("L1/R1", "Previous/next")
        }) {
            PadHint("X", "Play")
            PadHint("B", "Back")
            PadHint("A", "Select")
        }
    }

    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val view = LocalView.current
    LaunchedEffect(row.state, windowFocused) { if (windowFocused) takeControllerFocus(view, firstButton) }

    if (pickerOpen) row.game?.let { game -> EmulatorPicker(vm, game, pick.displayTitle, onDismiss = { pickerOpen = false }) }
    if (helpOpen) HelpDialog(help, onDismiss = { helpOpen = false })
    if (menuOpen) GameMenuDialog(pick.displayTitle, menu, onDismiss = { menuOpen = false })
    if (markOpen) MarkDialog(pick.displayTitle, mark, onMark = { vm.setMark(pick.gameId, it); markOpen = false }, onDismiss = { markOpen = false })
    if (getEmulatorOpen) GetEmulatorDialog(vm, row, onOpenLink, onDismiss = { getEmulatorOpen = false })
    if (copiesOpen) {
        ChooseCopyDialog(row, onChoose = { game -> copiesOpen = false; vm.chooseCopy(row, game)?.let(showMessage) }, onDismiss = { copiesOpen = false })
    }
}

/**
 * Troubleshooting for this game's emulator, for the ? button: only what applies (so far, a
 * RetroArch core that may be missing, since the app can't see RetroArch's cores). Empty means
 * no ? button.
 */
private fun helpTopics(row: PickRow, vm: ClubViewModel): List<HelpTopic> {
    val game = row.game ?: return emptyList()
    if (row.state != PickState.READY) return emptyList()
    return listOfNotNull(
        vm.retroArchCore(game)?.let { core ->
            HelpTopic(
                "RetroArch launches with a black screen",
                "RetroArch is probably missing the $core core this game plays with. " +
                    "Get it in ${RetroArchCores.HOW_TO_GET}, then play again. " +
                    "Or choose another emulator or core with the Emulator button.",
            )
        },
    )
}

/** What A on Play would do, or why it can't. */
private fun statusLine(row: PickRow, vm: ClubViewModel, @Suppress("UNUSED_PARAMETER") revision: Int, hasSources: Boolean): String =
    when (row.state) {
        PickState.READY -> {
            val game = row.game!!
            val player = vm.playerFor(game)
            val via = when (vm.choiceSource(game)) {
                ChoiceScope.GAME -> " (chosen for this game)"
                ChoiceScope.PLATFORM -> " (${vm.platformName(game)} default)"
                null -> ""
            }
            "${game.fileName}\n" + (player?.let { "Plays in ${it.label}$via" } ?: "No emulator installed") + noAchievements(row, vm)
        }
        PickState.NO_EMULATOR -> "${row.game?.fileName.orEmpty()}\n${row.message.orEmpty()}" + noAchievements(row, vm)
        PickState.CHOOSE_COPY -> "${row.copies.size} copies match. Choose which to play; it's remembered."
        PickState.CHECKING -> "Looking for this game in your ROM folders…"
        PickState.NOT_CHECKED -> "The search was stopped before this game was checked. Search again to finish; ROMs already read aren't read again."
        PickState.MISSING, PickState.UNKNOWN ->
            (row.message ?: "Not found.") + (if (!hasSources) "\nNo ROM folders added yet." else "") +
                (row.patchBase?.let { "\nYou have ${it.fileName}. Make hack patches it into this hack with RetroAchievements' patch, and keeps it only if it's the version RetroAchievements supports." } ?: "")
    }

/**
 * Your RetroAchievements progress in the game view: unlocked count (hardcore, or softcore when
 * that's all you have), your award, and how many people play the game on RetroAchievements.
 */
@Composable
private fun RaSummary(progress: app.retrolauncher.ra.RaProgress?, players: Int?, loaded: Boolean) {
    val dim = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
    val parts = buildList {
        when {
            progress != null && progress.total > 0 ->
                add("${progress.shown} of ${progress.total} achievements" + if (progress.softcore) " (softcore)" else "")
            progress != null || loaded -> add("Not started")
            else -> add("Loading your progress…")
        }
        progress?.award?.let { add(it.label) }
        players?.let { add("%,d players on RetroAchievements".format(it)) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (progress?.beaten == true) {
            val gold = progress.award == app.retrolauncher.ra.RaAward.MASTERED || progress.award == app.retrolauncher.ra.RaAward.COMPLETED
            Icon(AppIcons.Trophy, contentDescription = null, tint = if (gold) Color(0xFFE8C15A) else dim, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(parts.joinToString(" · "), fontSize = 13.sp, color = dim)
    }
}

/**
 * For a missing game, the file names RetroAchievements supports, like its "Supported Game Files"
 * list; for a romhack, the patched files and the base game's ROMs it's made from.
 */
private fun supportedText(row: PickRow, ra: RaState): String? {
    if (row.state != PickState.MISSING) return null
    if (ra.user == null) return "Sign in to RetroAchievements (Settings › RetroAchievements) to see which versions of this game it supports."
    val files = ra.supported[row.pick.gameId] ?: return "Loading the versions RetroAchievements supports…"
    fun list(names: List<String>) = if (names.isEmpty()) "• (none listed)" else names.joinToString("\n") { "• $it" }
    return if (files.baseTitle != null) {
        "Patched files RetroAchievements supports:\n" + list(files.names) +
            "\n\nMade from ${files.baseTitle}, supported as:\n" + list(files.baseNames)
    } else {
        "Versions RetroAchievements supports:\n" + list(files.names)
    }
}

/** A note when the file was used anyway, though RetroAchievements doesn't recognise it. */
private fun noAchievements(row: PickRow, vm: ClubViewModel): String =
    if (vm.playsWithoutAchievements(row)) "\nRetroAchievements doesn't recognize this version, so achievements won't unlock." else ""

/** A game view button: an icon and a label. Play, the main action, is the largest. */
@Composable
private fun ActionButton(label: String, icon: ImageVector, primary: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val content = if (focused) colors.onPrimary else colors.onSurface
    val background = when {
        focused -> colors.primary
        primary -> colors.primary.copy(alpha = 0.22f)
        else -> colors.surfaceVariant
    }
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(2.dp, if (primary && !focused) colors.primary else Color.Transparent, RoundedCornerShape(50))
            .onFocusChanged { focused = it.isFocused }
            .onPad { pad -> if (pad == Pad.A) { onClick(); true } else false }
            .clickable(onClick = onClick)
            .padding(horizontal = if (primary) 26.dp else 18.dp, vertical = if (primary) 13.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(if (primary) 28.dp else 20.dp))
        Text(
            label,
            fontSize = if (primary) 21.sp else 16.sp,
            fontWeight = if (primary) FontWeight.Bold else FontWeight.SemiBold,
            color = content,
            modifier = Modifier.padding(start = if (primary) 8.dp else 6.dp),
        )
    }
}

/** The status under the box art: spelled out when the ROM is matched, otherwise the status pill. */
@Composable
private fun GameStatus(state: PickState) {
    if (state == PickState.READY) {
        val grey = Color(0xFF9AA0AA)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = grey, modifier = Modifier.size(22.dp))
            Text("ROM matched", color = grey, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
        }
    } else {
        StatusChip(state)
    }
}

/**
 * The game's summary, then a second paragraph on its file and emulator. When the page is too
 * long for the screen, D-pad down from the buttons focuses it, then up/down scroll the [page].
 */
@Composable
private fun Description(summary: String, details: String, page: ScrollState, next: String? = null, supported: String? = null) {
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val scrollable = page.maxValue > 0
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(2.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (page.value < page.maxValue) scope.launch { page.animateScrollBy(160f, tween(150)) }
                        true // at the bottom there's nothing below to move to
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> if (page.value > 0) {
                        scope.launch { page.animateScrollBy(-160f, tween(150)) }; true
                    } else false // at the top: let focus go back up to the buttons
                    else -> false
                }
            }
            .then(if (scrollable) Modifier.focusable() else Modifier)
            .padding(6.dp),
    ) {
        Column {
            if (summary.isNotEmpty()) {
                Text(summary, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(10.dp))
            }
            if (next != null) {
                Text(next, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(10.dp))
            }
            Text(details, fontSize = 14.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
            if (supported != null) {
                Spacer(Modifier.height(10.dp))
                Text(supported, fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
            }
        }
    }
}
