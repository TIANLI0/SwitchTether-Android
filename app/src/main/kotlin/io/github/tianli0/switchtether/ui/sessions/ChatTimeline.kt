package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.ui.sessions.render.RenderContext

/** How many rows before the oldest loaded one the list already asks for the page before it. */
private const val PREFETCH_ROWS = 8

/**
 * Index of the first timeline row in the list: the "start of conversation" / retry row sits above
 * the rows only once there is nothing older to load or loading it failed.
 */
internal fun timelineRowOffset(hasMoreBefore: Boolean, olderFailed: Boolean): Int = if (!hasMoreBefore || olderFailed) 1 else 0

/**
 * The conversation list shared by the session page and a sub-agent's page: chat rows, "N steps"
 * blocks, steps that grow and fold, stick-to-bottom, and older pages loaded by themselves while
 * the user scrolls up — as in a messenger, there is no "load older" button to tap. It opens at the
 * newest row.
 *
 * While older pages exist no row sits above the first loaded one: the list keeps its place by
 * the first visible row's key, so a page prepended while the user is at the very top appears
 * above what they were reading instead of pushing it down. A spinner floats over the top instead.
 */
@Composable
internal fun TimelineList(
    /** Identifies the conversation (the initial jump to the newest row happens once per key). */
    listKey: String,
    rows: List<TimelineRow>,
    ctx: RenderContext,
    listState: LazyListState,
    follow: FollowState,
    hasMoreBefore: Boolean,
    loadingOlder: Boolean,
    olderFailed: Boolean,
    onLoadOlder: () -> Unit,
    onToggleSteps: (String) -> Unit,
    emptyText: String,
    sendTick: Int = 0,
    /** Height of what floats over the list's bottom edge (the composer). */
    bottomInset: Dp = 0.dp,
    /** Height of the title bar, notices and capsules floating over the list's top. */
    topInset: Dp = 0.dp,
    requestKey: String? = null,
    onRequestLocated: () -> Unit = {},
    outgoing: @Composable (OutgoingMessage) -> Unit = {},
) {
    // Opening / closing a steps group grows and folds its rows (RowMotion.kt).
    val motion = remember(listKey) { RowToggleMotion() }
    motion.ExpireGhosts()
    val shown = remember(rows, motion.generation) { motion.onRows(rows) }
    val rowCtx = remember(ctx, motion) { ctx.copy(onToggleCollapse = { key -> motion.arm(); ctx.onToggleCollapse(key) }) }
    val toggleSteps: (String) -> Unit = remember(motion, onToggleSteps) { { id -> motion.arm(); onToggleSteps(id) } }
    // Opening lands at the newest row; only then may being near the top load older pages.
    // Saveable: coming back from another page keeps the reading position instead of jumping down.
    var initialScrollDone by rememberSaveable(listKey) { mutableStateOf(false) }
    LaunchedEffect(rows.isNotEmpty()) {
        if (rows.isNotEmpty() && !initialScrollDone) {
            listState.scrollToEnd()
            initialScrollDone = true
        }
    }
    FollowBottomEffects(listState, follow, rows, sendTick, settling = motion::settling)
    // Locate by key in the rows actually on screen (including rows animating out and the paging header).
    // A direct jump leaves the chosen card below the header even across a long conversation.
    LaunchedEffect(requestKey, initialScrollDone) {
        if (requestKey == null || !initialScrollDone) return@LaunchedEffect
        val index = shown.indexOfFirst { it.key == requestKey }
        if (index >= 0) {
            follow.following = false
            listState.requestScrollToItem(index + timelineRowOffset(hasMoreBefore, olderFailed))
        }
        onRequestLocated()
    }
    // Messenger-style paging: a few rows before the oldest loaded one the page before it is read.
    // Re-evaluated when a load finishes, so a short page that leaves the user near the top again
    // simply loads the next one. A failed page waits for the retry row instead of looping.
    val hasMore by rememberUpdatedState(hasMoreBefore)
    val loading by rememberUpdatedState(loadingOlder)
    val failed by rememberUpdatedState(olderFailed)
    val loadOlder by rememberUpdatedState(onLoadOlder)
    LaunchedEffect(listState) {
        snapshotFlow { initialScrollDone && hasMore && !loading && !failed && listState.firstVisibleItemIndex < PREFETCH_ROWS }
            .collect { if (it) loadOlder() }
    }
    if (rows.isEmpty()) {
        Text(emptyText, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp + topInset, bottom = 24.dp))
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A readable measure in landscape / on tablets: the conversation keeps at most ~720dp of
        // width, centred. The list itself stays full width, so it still scrolls from anywhere.
        val side = ((maxWidth - MAX_READING_WIDTH) / 2).coerceAtLeast(0.dp)
        val drag = rememberFollowDragConnection(follow, rows)
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().nestedScroll(drag).testTag("event-list"), contentPadding = PaddingValues(start = side, end = side, top = topInset + 4.dp, bottom = bottomInset + 8.dp)) {
            if (!hasMoreBefore || olderFailed) {
                item(key = "older") {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        if (olderFailed) {
                            LinkButton(stringResource(R.string.session_load_older_failed), onLoadOlder, modifier = Modifier.testTag("load-older-retry"))
                        } else {
                            Text(stringResource(R.string.session_start), style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            items(shown, key = { it.key }, contentType = {
                when (it) {
                    is TimelineRow.Event -> it.item.event.kind
                    is TimelineRow.Steps -> "steps"
                    is TimelineRow.Outgoing -> "outgoing"
                    TimelineRow.Typing -> "typing"
                }
            }) { row ->
                // New rows (a message, the reply replacing "replying…") fade in. Rows a toggle
                // brings or takes away grow and fold instead (revealHeight). No placement spring:
                // it re-aimed every frame while a row above grew or shrank (an ExpandBody, a
                // folding group), so the rows below trailed behind and slid over its edge.
                val reveal = rememberRowReveal(row.key, motion)
                Box(
                    Modifier.animateItem(
                        fadeInSpec = if (motion.isEntering(row.key)) null else androidx.compose.animation.core.tween(220),
                        placementSpec = null,
                        fadeOutSpec = androidx.compose.animation.core.tween(150),
                    ).revealHeight(reveal),
                ) {
                    when (row) {
                        is TimelineRow.Event -> TimelineEventRow(row.item, row.segment, rowCtx)
                        is TimelineRow.Steps -> StepsHeader(row, toggleSteps)
                        is TimelineRow.Outgoing -> outgoing(row.message)
                        TimelineRow.Typing -> TypingRow(rowCtx)
                    }
                }
            }
        }
        if (loadingOlder) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = topInset + 12.dp).testTag("loading-older")) {
                RotatingProgressIndicator(color = COUITheme.colorScheme.primary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp)
            }
        }
    }
}
