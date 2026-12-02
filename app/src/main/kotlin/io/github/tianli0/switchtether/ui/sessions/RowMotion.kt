package io.github.tianli0.switchtether.ui.sessions

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * The same motion as `ExpandBody` (coui-patterns): COUI's expand curve (0.3, 0, 0.1, 1) in 300ms,
 * alpha equal to the shown fraction of the height.
 */
internal const val ROW_EXPAND_MS = 300
internal val RowExpandEasing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)

/**
 * Rows that appear or leave because the user opened or closed something that spans several lazy
 * items (a "N steps" group, a sub-agent's own steps). Each of those rows is its own lazy item, so
 * `animateItem` alone faded them in at full height in one frame and moved the rows below on a
 * separate spring; the card's edge and the rows under it jumped. Here the rows grow out of the row
 * above them and fold back into it like an `ExpandBody`, and the rows below simply follow:
 * - [arm] is called by the toggle; the next change of the rows is then diffed ([toggleDiff]);
 * - rows that came in start at height 0 and grow ([entering]);
 * - rows that went away stay in the list as ghosts at their old place while they fold
 *   ([leavingKeys], [withGhosts]) and are dropped after [ROW_EXPAND_MS].
 * Any other change (streaming, a new page) is not armed and keeps the list's own fade.
 */
@Stable
class RowToggleMotion(private val now: () -> Long = SystemClock::uptimeMillis) {
    private var armedAt = Long.MIN_VALUE / 2
    private var armed = false
    private var previous: List<TimelineRow>? = null
    private val ghosts = LinkedHashMap<String, Ghost>()

    /** Keys of rows that came in with the last toggle; read once when such a row is first composed. */
    internal var entering: Set<String> = emptySet()
        private set

    /**
     * Whether the row [key] is composed as part of the last toggle, so it grows in. Only during
     * that toggle's motion: a row of an opened group that is composed later — scrolled into view
     * further down — is simply there. (It used to grow from nothing whenever it came into view, so
     * the rows below kept being pushed while the finger moved: scrolling through opened steps felt
     * sticky.)
     */
    internal fun isEntering(key: String): Boolean =
        key in entering && now() - armedAt < ROW_EXPAND_MS

    /** Keys of the ghosts still folding away. */
    internal var leavingKeys by mutableStateOf(emptySet<String>())
        private set

    /** Bumped whenever ghosts are dropped, so the list is rebuilt without them. */
    internal var generation by mutableIntStateOf(0)
        private set

    /** The user opened or closed a group: animate the rows this changes. */
    fun arm() {
        armedAt = now()
        armed = true
    }

    /** True while a toggle's rows are still moving: the list must not jump to its end meanwhile. */
    fun settling(): Boolean = now() - armedAt < ROW_EXPAND_MS + SETTLE_MARGIN_MS

    /** Feeds the rows of this composition; returns them with the ghosts of closed rows in place. */
    internal fun onRows(rows: List<TimelineRow>): List<TimelineRow> {
        val old = previous
        previous = rows
        val at = now()
        if (old != null && old !== rows && armed && at - armedAt < ARM_WINDOW_MS) {
            armed = false
            armedAt = at
            val diff = toggleDiff(old, rows)
            entering = diff.entering
            val live = rows.mapTo(HashSet()) { it.key }
            ghosts.keys.retainAll { it !in live }
            diff.leaving.forEach { (anchor, row) -> ghosts[row.key] = Ghost(row, anchor) }
        } else {
            val live = rows.mapTo(HashSet()) { it.key }
            ghosts.keys.retainAll { it !in live }
        }
        val keys = ghosts.keys.toSet()
        if (keys != leavingKeys) leavingKeys = keys
        return withGhosts(rows, ghosts.values)
    }

    /** Drops the ghosts once they have folded away. */
    internal fun expire() {
        if (ghosts.isEmpty()) return
        ghosts.clear()
        leavingKeys = emptySet()
        generation++
    }

    internal data class Ghost(val row: TimelineRow, val anchor: String?)

    private companion object {
        /** A toggle's rows arrive with the next state of the view model: well within this. */
        const val ARM_WINDOW_MS = 1_000L
        const val SETTLE_MARGIN_MS = 120L
    }
}

internal data class ToggleDiff(val entering: Set<String>, val leaving: List<Pair<String?, TimelineRow>>)

/**
 * What a toggle changed: rows that are new, and rows that went away with the key of the nearest
 * surviving row above each (null: they were at the top).
 */
internal fun toggleDiff(old: List<TimelineRow>, new: List<TimelineRow>): ToggleDiff {
    val oldKeys = old.mapTo(HashSet()) { it.key }
    val newKeys = new.mapTo(HashSet()) { it.key }
    val entering = new.asSequence().map { it.key }.filter { it !in oldKeys }.toSet()
    val leaving = ArrayList<Pair<String?, TimelineRow>>()
    var anchor: String? = null
    for (r in old) {
        if (r.key in newKeys) anchor = r.key else leaving += anchor to r
    }
    return ToggleDiff(entering, leaving)
}

/** [rows] with each ghost put back right under its anchor row (ghosts whose anchor is gone are dropped). */
internal fun withGhosts(rows: List<TimelineRow>, ghosts: Collection<RowToggleMotion.Ghost>): List<TimelineRow> {
    if (ghosts.isEmpty()) return rows
    val byAnchor = ghosts.groupBy { it.anchor }
    val out = ArrayList<TimelineRow>(rows.size + ghosts.size)
    byAnchor[null]?.forEach { out += it.row }
    for (r in rows) {
        out += r
        byAnchor[r.key]?.forEach { out += it.row }
    }
    return out
}

/** Drops the ghosts [ROW_EXPAND_MS] after the last toggle that made some. */
@Composable
internal fun RowToggleMotion.ExpireGhosts() {
    val leaving = leavingKeys
    LaunchedEffect(leaving) {
        if (leaving.isEmpty()) return@LaunchedEffect
        delay(ROW_EXPAND_MS.toLong() + 16)
        expire()
    }
}

/**
 * The shown fraction (0..1) of a timeline row: 1 for ordinary rows, growing from 0 for a row a
 * toggle brought in, falling to 0 for a ghost. Use with [revealHeight].
 */
@Composable
internal fun rememberRowReveal(key: String, motion: RowToggleMotion): Animatable<Float, *> {
    val reveal = remember { Animatable(if (motion.isEntering(key)) 0f else 1f) }
    val target = if (key in motion.leavingKeys) 0f else 1f
    LaunchedEffect(target) {
        if (reveal.value != target) reveal.animateTo(target, tween(ROW_EXPAND_MS, easing = RowExpandEasing))
    }
    return reveal
}

/**
 * Lays the row out at [reveal]'s fraction of its height (top kept, bottom cut) and fades it with
 * the same fraction, as `ExpandBody` does. Reads the fraction only in layout and draw.
 */
internal fun Modifier.revealHeight(reveal: Animatable<Float, *>): Modifier =
    graphicsLayer {
        val f = reveal.value
        if (f < 1f) {
            alpha = f
            clip = true
        }
    }.layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        val f = reveal.value.coerceIn(0f, 1f)
        val h = if (f >= 1f) p.height else (p.height * f).roundToInt()
        layout(p.width, h) { p.place(0, 0) }
    }
