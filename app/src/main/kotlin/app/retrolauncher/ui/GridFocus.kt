package app.retrolauncher.ui

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * D-pad up/down for a two-column card grid. The lazy grid's own focus search lays out
 * off-screen cards one at a time and takes the first one below, which is the left column's,
 * so pressing down on the right column could jump left. This moves to the card in the same
 * column instead (or the last card, if the row below is shorter), then scrolls it to the
 * middle of the grid, so it's never left cut off at an edge and the rows either side peek in.
 * At the first and last rows the grid can't scroll that far, so they sit at its ends, padding
 * showing.
 */
class GridRows internal constructor(
    private val grid: LazyGridState,
    private val scope: CoroutineScope,
    private val rowStep: Float,
) {
    /**
     * Moves focus from card [from] a row [down] or up, among [requesters] (one per card).
     * Returns false at the top (focus goes on up to the header) and at the bottom.
     */
    fun move(from: Int, down: Boolean, requesters: List<FocusRequester>): Boolean {
        val last = requesters.lastIndex
        val target = when {
            down && from + 2 <= last -> from + 2
            down && from / 2 < last / 2 -> last
            !down && from - 2 >= 0 -> from - 2
            else -> return false
        }
        scope.launch {
            // Off-screen cards aren't composed, so there'd be nothing to focus yet.
            if (grid.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                grid.scrollBy(if (down) rowStep else -rowStep)
                withFrameNanos { }
            }
            runCatching { requesters[target].requestFocus() }
            withFrameNanos { }
            centre(target)
        }
        return true
    }

    private suspend fun centre(index: Int) {
        val info = grid.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
        grid.animateScrollBy(item.offset.y + item.size.height / 2f - middle)
    }
}

/** [GridRows] for [grid], whose rows are [rowHeight] apart (card height plus spacing). */
@Composable
fun rememberGridRows(grid: LazyGridState, rowHeight: Dp): GridRows {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { rowHeight.toPx() }
    return remember(grid, scope, step) { GridRows(grid, scope, step) }
}

/** Sends D-pad up/down on card [index] to [rows] (see [GridRows.move]). */
fun Modifier.gridRowKeys(rows: GridRows, index: Int, requesters: List<FocusRequester>): Modifier =
    onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key) {
            Key.DirectionDown -> rows.move(index, down = true, requesters)
            Key.DirectionUp -> rows.move(index, down = false, requesters)
            else -> false
        }
    }
