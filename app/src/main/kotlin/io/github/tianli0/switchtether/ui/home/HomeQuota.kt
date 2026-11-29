package io.github.tianli0.switchtether.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.ListPopupColumn
import io.github.suqi8.coui.kmp.basic.ListPopupDefaults
import io.github.suqi8.coui.kmp.basic.PopupPositionProvider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.window.WindowListPopup
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.QuotaTier
import io.github.tianli0.switchtether.remote.protocol.QuotaView
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.common.MinuteClock
import io.github.tianli0.switchtether.ui.common.agentMark
import io.github.tianli0.switchtether.ui.manage.quotaTierLabel
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Remaining subscription quota at a glance on Home, one dial per agent side by side: the agent's
 * mark filling the middle on no background, held between two arcs — the longer upper one is the short window
 * (5 hours), the shorter lower one the long window (the week). Each arc fills from its left end with what is LEFT and
 * turns amber / red as it runs low, so three agents take one row.
 *
 * Tap a dial to open the Usage page. Long-press it to read it: the arc under the finger swells
 * and the other one fades, the middle shows that arc's percentage, and a bubble above the finger
 * lists both windows (upper arc on top, lower arc below, the held one emphasised) with when each
 * resets; slide up or down to switch arcs, lift to dismiss.
 */
@Composable
fun QuotaGlance(quotas: List<QuotaView>, onOpen: () -> Unit) {
    // On the page itself, at the top of Home: no title and no card around the dials.
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PageDefaults.CardGutter).padding(top = 4.dp, bottom = 16.dp).testTag("home-quota"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        quotas.chunked(DIALS_PER_ROW).forEachIndexed { row, chunk ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                chunk.forEachIndexed { i, q ->
                    QuotaDialCell(q, row * DIALS_PER_ROW + i, onOpen)
                }
            }
        }
    }
}

/**
 * Which arc of a dial: the upper one holds the short window, the lower one the long window. When the
 * plan also has a per-model weekly window (Claude's Fable), the lower arc splits at 6 o'clock: the
 * week on the left ([Bottom]), the model's week on the right ([BottomEnd]).
 */
internal enum class DialArc { Top, Bottom, BottomEnd }

/** The windows a dial shows; any may be missing. */
internal data class DialTiers(val top: QuotaTier?, val bottom: QuotaTier?, val bottomEnd: QuotaTier? = null) {
    fun of(arc: DialArc): QuotaTier? = when (arc) {
        DialArc.Top -> top
        DialArc.Bottom -> bottom
        DialArc.BottomEnd -> bottomEnd
    }

    /** The lower arc is split in two (a per-model weekly window is shown). */
    val split: Boolean get() = bottomEnd != null

    /** The arcs that have a window, in dial order (upper, lower left, lower right). */
    val arcs: List<DialArc> get() = DialArc.entries.filter { of(it) != null }
}

/**
 * The upper arc is the 5-hour window, the lower one the weekly window, and the weekly Fable window
 * (Claude) takes the right half of the lower arc. A plan without the 5-hour or weekly window gives its
 * place to its next window (other per-model weekly, monthly, credits), in the server's order.
 * Windows left off Home ([HOME_HIDDEN_TIERS]) are never picked.
 */
internal fun dialTiers(q: QuotaView): DialTiers {
    val tiers = q.tiers.filter { it.name !in HOME_HIDDEN_TIERS }
    val short = tiers.firstOrNull { it.name in SHORT_WINDOWS }
    val long = tiers.firstOrNull { it.name in LONG_WINDOWS }
    var model = tiers.firstOrNull { it.name in MODEL_WEEKLY_WINDOWS }
    val rest = tiers.filter { it !== short && it !== long && it !== model }.iterator()
    val top = short ?: rest.nextOrNull()
    var bottom = long ?: rest.nextOrNull()
    // No weekly window to share the lower arc with: the model's week takes all of it.
    if (bottom == null) {
        bottom = model
        model = null
    }
    return DialTiers(top, bottom, model)
}

private fun <T> Iterator<T>.nextOrNull(): T? = if (hasNext()) next() else null

private val SHORT_WINDOWS = setOf("five_hour", "agy_gemini_five_hour")
private val LONG_WINDOWS = setOf("seven_day", "weekly_limit", "agy_gemini_weekly")

/** Per-model weekly windows with an arc of their own (the right half of the lower arc). */
private val MODEL_WEEKLY_WINDOWS = setOf("seven_day_fable")

/**
 * Windows left off Home: Antigravity's Claude / GPT allowance. Its Gemini windows are what the
 * glance is for; the Usage page still lists every window.
 */
internal val HOME_HIDDEN_TIERS = setOf("agy_third_party_five_hour", "agy_third_party_weekly")

/** Percent LEFT of a window (0–100), or null when the server did not say. */
internal fun QuotaTier.leftPercent(): Double? = utilizationPercent?.let { (100.0 - it).coerceIn(0.0, 100.0) }

private const val DIALS_PER_ROW = 4
private val CellWidth = 80.dp
private val DialSize = 68.dp

/** Radius of the arcs' centre line at rest. */
private val ArcRadius = 26.dp
private val ArcStroke = 5.dp
private val ArcStrokeHeld = 8.dp

/** A held arc thickens outward only: its centre line moves out by half the extra width. */
private val ArcGrow = (ArcStrokeHeld - ArcStroke) / 2

/**
 * How far below 3 and 9 o'clock the two gaps sit, in degrees. The split is low on purpose: the upper
 * arc (the 5-hour window) wraps about two thirds of the ring, the lower one (the week) the rest, so
 * the two read as different windows rather than mirrored halves.
 */
private const val SPLIT_DROP_DEG = 24f

/** Half of each gap between the arcs, in degrees (before the round caps). */
private const val GAP_HALF_DEG = 12f

/** The agent's mark in the middle, on no background, filling most of the ring's inside. */
private val MarkSize = 30.dp

/**
 * Start angle and signed sweep of an arc (Compose angles: 0° at 3 o'clock, clockwise). Every arc
 * runs left to right: the upper one clockwise over the top, the lower ones counter-clockwise under
 * the bottom. With [split], a third gap at 6 o'clock halves the lower arc.
 */
private fun arcSpan(arc: DialArc, split: Boolean): Pair<Float, Float> {
    val leftGap = 180f - SPLIT_DROP_DEG
    val lower = 180f - 2f * SPLIT_DROP_DEG
    return when (arc) {
        DialArc.Top -> (leftGap + GAP_HALF_DEG) to (180f + 2f * SPLIT_DROP_DEG - 2f * GAP_HALF_DEG)
        DialArc.Bottom -> (leftGap - GAP_HALF_DEG) to -(if (split) lower / 2f - 2f * GAP_HALF_DEG else lower - 2f * GAP_HALF_DEG)
        DialArc.BottomEnd -> (90f - GAP_HALF_DEG) to -(lower / 2f - 2f * GAP_HALF_DEG)
    }
}

@Composable
private fun leftColor(left: Double?): Color {
    val dev = LocalDevColors.current
    return when {
        left == null -> COUITheme.colorScheme.onSurfaceVariantSummary
        left <= 10 -> dev.danger
        left <= 30 -> dev.warn
        else -> COUITheme.colorScheme.primary
    }
}

@Composable
private fun QuotaDialCell(q: QuotaView, index: Int, onOpen: () -> Unit) {
    val tiers = remember(q) { dialTiers(q) }
    // The arc under the finger while it is down; the menu shows only while it is.
    var held by remember { mutableStateOf<DialArc?>(null) }
    var pressing by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    // Where the gaps are: above it is the upper arc, below it the lower one.
    val splitY = with(LocalDensity.current) {
        DialSize.toPx() / 2f + ArcRadius.toPx() * kotlin.math.sin(Math.toRadians(SPLIT_DROP_DEG.toDouble())).toFloat()
    }
    val open by rememberUpdatedState(onOpen)

    // The arc under the finger (the lower half split left / right when the dial has three arcs),
    // or the nearest one that has a window.
    fun arcAt(p: Offset, width: Int): DialArc? {
        val wanted = when {
            p.y < splitY -> DialArc.Top
            tiers.split && p.x > width / 2f -> DialArc.BottomEnd
            else -> DialArc.Bottom
        }
        val order = when (wanted) {
            DialArc.Top -> listOf(DialArc.Top, DialArc.Bottom, DialArc.BottomEnd)
            DialArc.Bottom -> listOf(DialArc.Bottom, DialArc.BottomEnd, DialArc.Top)
            DialArc.BottomEnd -> listOf(DialArc.BottomEnd, DialArc.Bottom, DialArc.Top)
        }
        return order.firstOrNull { tiers.of(it) != null }
    }

    val focus = held
    val description = dialDescription(q, tiers)
    val scale by animateFloatAsState(
        if (pressing && focus == null) 0.94f else 1f,
        spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "dial-press",
    )
    Box(
        Modifier
            .width(CellWidth)
            .testTag("home-quota-dial-${q.tool}")
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
                onClick { open(); true }
            }
            .pointerInput(tiers) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    pressing = true
                    try {
                        // A tap opens the Usage page; a drag that the list takes is a scroll.
                        val longPressed = try {
                            withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                waitForUpOrCancellation()?.let { it.consume(); open() }
                            }
                            false
                        } catch (_: PointerEventTimeoutCancellationException) {
                            true
                        }
                        if (!longPressed) return@awaitEachGesture
                        val first = arcAt(down.position, size.width) ?: return@awaitEachGesture
                        held = first
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        // Held: follow the finger between the arcs (the menu follows), keep the list still.
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            if (change.positionChange() != Offset.Zero) change.consume()
                            val arc = arcAt(change.position, size.width)
                            if (arc != null && arc != held) {
                                held = arc
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    } finally {
                        // Lifting the finger closes the menu and lets the arc settle back.
                        held = null
                        pressing = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(DialSize).graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            contentAlignment = Alignment.Center,
        ) {
            QuotaDial(tiers, focus, index)
            DialCenter(q.tool, tiers, focus)
            QuotaDialMenu(tiers = tiers, focus = held, onDismiss = { held = null })
        }
    }
}

/** The arcs: grey tracks with what is left drawn over them, swept in on first show. */
@Composable
private fun QuotaDial(tiers: DialTiers, held: DialArc?, index: Int) {
    val targets = DialArc.entries.map { ((tiers.of(it)?.leftPercent() ?: 0.0) / 100.0).toFloat() }
    val fills = remember { DialArc.entries.map { Animatable(0f) } }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(targets) {
        // First show: sweep in, one dial after another and one arc after another; later updates
        // glide to the new value.
        val first = !shown
        if (first) delay(120L + index * 90L)
        val spec = tween<Float>(if (first) 1000 else 600, easing = FastOutSlowInEasing)
        shown = true
        fills.forEachIndexed { i, fill ->
            launch {
                if (first) delay(i * 80L)
                fill.animateTo(targets[i], spec)
            }
        }
    }
    // A held arc swells with a little overshoot; the others step back.
    val emphasis = spring<Float>(dampingRatio = 0.55f, stiffness = 520f)
    val grows = DialArc.entries.map { a -> animateFloatAsState(if (held == a) 1f else 0f, emphasis, label = "dial-grow-$a").value }
    val alphas = DialArc.entries.map { a ->
        animateFloatAsState(if (held != null && held != a) 0.32f else 1f, tween(180), label = "dial-alpha-$a").value
    }

    val surface = COUITheme.colorScheme.onSurface
    val surfaceAlpha = if (LocalDevColors.current.isDark) 0.14f else 0.08f
    val colors = DialArc.entries.map { leftColor(tiers.of(it)?.leftPercent()) }
    val arcs = tiers.arcs
    Box(Modifier.size(DialSize)) {
        // The grey tracks. The middle has no disc of its own: the mark stands on the page, as large
        // as the ring allows, so nothing competes with the arcs. A missing window keeps its track.
        Canvas(Modifier.matchParentSize()) {
            val track = surface.copy(alpha = surfaceAlpha)
            DialArc.entries.forEach { a ->
                if (a != DialArc.BottomEnd || tiers.split) drawDialArc(a, tiers.split, 1f, grows[a.ordinal], track, 1f)
            }
        }
        // What is left, on top of the tracks; the arcs not held step back.
        Canvas(Modifier.matchParentSize()) {
            arcs.forEach { a ->
                if (tiers.of(a)?.leftPercent() != null) {
                    drawDialArc(a, tiers.split, fills[a.ordinal].value, grows[a.ordinal], colors[a.ordinal], alphas[a.ordinal])
                }
            }
        }
    }
}

/**
 * One arc ([arcSpan]) from its left end over [fill] of its length: the upper arc runs clockwise
 * over the top, the lower one counter-clockwise under the bottom, so both read left to right.
 * [grow] (0..1, may overshoot) thickens it outward; its inner edge stays on the middle disc.
 */
private fun DrawScope.drawDialArc(arc: DialArc, split: Boolean, fill: Float, grow: Float, color: Color, alpha: Float) {
    if (fill <= 0.004f) return
    val radius = ArcRadius.toPx() + ArcGrow.toPx() * grow
    val stroke = Stroke(width = ArcStroke.toPx() + (ArcStrokeHeld - ArcStroke).toPx() * grow, cap = StrokeCap.Round)
    val (start, sweep) = arcSpan(arc, split)
    drawArc(
        color.copy(alpha = color.alpha * alpha), start, sweep * fill.coerceIn(0f, 1f), false,
        Offset(center.x - radius, center.y - radius), Size(radius * 2f, radius * 2f), style = stroke,
    )
}

/** The agent's mark; while an arc is held, that arc's percentage left in its colour instead. */
@Composable
private fun DialCenter(tool: String, tiers: DialTiers, held: DialArc?) {
    AnimatedContent(
        targetState = held,
        transitionSpec = {
            (fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 500f), initialScale = 0.6f)) togetherWith
                (fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.6f))
        },
        contentAlignment = Alignment.Center,
        label = "dial-center",
    ) { arc ->
        val tier = arc?.let { tiers.of(it) }
        if (tier == null) {
            val (mark, tint) = agentMark(dialAgent(tool))
            Icon(mark, contentDescription = null, tint = tint, modifier = Modifier.size(MarkSize))
        } else {
            val left = tier.leftPercent()
            Text(
                if (left == null) {
                    buildAnnotatedString { append("—") }
                } else {
                    buildAnnotatedString {
                        append(left.roundToInt().toString())
                        withStyle(SpanStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium)) { append("%") }
                    }
                },
                style = COUITheme.textStyles.body2.copy(fontSize = 17.sp, fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = leftColor(left),
                maxLines = 1,
            )
        }
    }
}

/**
 * The details of a long-pressed dial in a ColorOS popup menu: COUI17's `WindowListPopup` and
 * `ListPopupColumn` (the composer's permission menu), so the blur, shadow, corners and motion are
 * COUI's own. One row per arc, upper over lower as on the dial. The menu opens above the dial so the
 * finger does not cover it, and shows only while the finger is down: lifting it closes the menu.
 */
@Composable
private fun QuotaDialMenu(tiers: DialTiers, focus: DialArc?, onDismiss: () -> Unit) {
    // Kept while the menu closes, so its highlight does not jump during the exit animation.
    var shown by remember { mutableStateOf(DialArc.Top) }
    if (focus != null) shown = focus
    WindowListPopup(
        show = focus != null,
        popupPositionProvider = AboveAnchorProvider,
        onDismissRequest = onDismiss,
    ) {
        // COUI clamps a popup list to its max width unless the parent asks for more (as the
        // permission menu does): the name, the reset time and the percentage need about 312dp.
        Box(Modifier.widthIn(min = QuotaMenuWidth), propagateMinConstraints = true) {
            ListPopupColumn { QuotaMenuRows(tiers, shown) }
        }
    }
}

/**
 * The menu's rows, on COUI's popup row metrics (20dp sides, 8dp + 8dp vertical padding, 15sp title,
 * 12sp description, a 24dp icon with 12dp after it): the dial in miniature with this arc coloured,
 * the window's name over "3 小时后重置 · 今天 05:57", and the percentage left large at the end, so
 * the menu is as wide as its content. Rows follow the dial: upper, lower left, lower right. No check: the row of the arc under the finger is lit instead,
 * and the light follows the finger. Also rendered on their own by the screenshot test.
 */
@Composable
internal fun QuotaMenuRows(tiers: DialTiers, focus: DialArc) {
    Column(Modifier.width(IntrinsicSize.Max).padding(vertical = 4.dp)) {
        tiers.arcs.forEach { arc ->
            tiers.of(arc)?.let { QuotaMenuRow(it, arc, tiers.split, arc == focus) }
        }
    }
}

@Composable
private fun QuotaMenuRow(t: QuotaTier, arc: DialArc, split: Boolean, focused: Boolean) {
    val left = t.leftPercent()
    val color = leftColor(left)
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "quota-menu-row")
    val light = COUITheme.colorScheme.onSurface.copy(alpha = if (LocalDevColors.current.isDark) 0.10f else 0.05f)
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(light.copy(alpha = light.alpha * lit)) }
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("home-quota-menu-${arc.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArcGlyph(arc, split, color, Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                quotaTierLabel(t.name),
                style = COUITheme.textStyles.body1,
                fontSize = 15.sp,
                color = COUITheme.colorScheme.onSurfaceContainer,
                maxLines = 1,
            )
            shortResetText(t.resetsAt)?.let {
                Text(it, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceSecondary, maxLines = 1)
            }
        }
        // A fixed gap, then the slack; the percentage sits right-aligned in a column of its own so the
        // rows line up whatever the width of their text.
        Spacer(Modifier.width(20.dp))
        Spacer(Modifier.weight(1f))
        Text(
            if (left == null) {
                buildAnnotatedString { append("—") }
            } else {
                buildAnnotatedString {
                    append(left.roundToInt().toString())
                    withStyle(SpanStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)) { append("%") }
                }
            },
            style = COUITheme.textStyles.body1.copy(fontSize = 22.sp, fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 60.dp),
        )
    }
}

/** Wide enough for the arc glyph, "每周额度 · Fable" over "5 天后重置 · 12月4日 06:14" and "100%". */
internal val QuotaMenuWidth = 312.dp

/**
 * Centres the menu over the dial, above it with COUI's 12dp gap so the finger never covers it,
 * kept inside the window; below the dial only when there is no room above.
 */
private val AboveAnchorProvider = object : PopupPositionProvider {
    private val margins = PaddingValues(horizontal = ListPopupDefaults.HorizontalBarrier, vertical = 12.dp)

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowBounds: IntRect,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
        popupMargin: IntRect,
        alignment: PopupPositionProvider.Align,
    ): IntOffset {
        val minX = windowBounds.left + popupMargin.left
        val maxX = (windowBounds.right - popupContentSize.width - popupMargin.right).coerceAtLeast(minX)
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(minX, maxX)
        val above = anchorBounds.top - popupMargin.bottom - popupContentSize.height
        val y = if (above >= windowBounds.top + popupMargin.top) above else anchorBounds.bottom + popupMargin.top
        return IntOffset(x, y)
    }

    override fun getMargins(): PaddingValues = margins
}

/**
 * "3 小时后重置 · 今天 05:57": how long until the window resets, then when, short enough that COUI's
 * 248dp text column leaves room for the percentage at the row's end. Null when unknown.
 */
@Composable
private fun shortResetText(raw: String?): String? {
    val at = Formatters.parseInstant(raw) ?: return null
    val now = java.time.Instant.ofEpochMilli(MinuteClock.now.longValue)
    val left = java.time.Duration.between(now, at)
    if (left.isNegative || left.isZero) return stringResource(R.string.quota_reset_due)
    val mins = left.toMinutes().coerceAtLeast(1)
    val relative = when {
        mins < 60 -> stringResource(R.string.home_reset_minutes, mins.toInt())
        mins < 48 * 60 -> stringResource(R.string.home_reset_hours, ((mins + 30) / 60).toInt())
        else -> stringResource(R.string.home_reset_days, ((mins + 720) / 1440).toInt())
    }
    val (days, clock) = Formatters.localDayAndTime(at, now)
    val absolute = when (days) {
        0 -> stringResource(R.string.quota_day_today, clock)
        1 -> stringResource(R.string.quota_day_tomorrow, clock)
        else -> clock
    }
    return "$relative · $absolute"
}

/**
 * The dial in miniature, the bubble's key to which arc a row is: the row's arc in its colour, the
 * other one as a faint track.
 */
@Composable
private fun ArcGlyph(arc: DialArc, split: Boolean, color: Color, modifier: Modifier) {
    val track = COUITheme.colorScheme.onSurface.copy(alpha = if (LocalDevColors.current.isDark) 0.18f else 0.10f)
    Canvas(modifier) {
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
        val r = size.minDimension / 2f - stroke.width / 2f
        val topLeft = Offset(center.x - r, center.y - r)
        val ring = Size(r * 2f, r * 2f)
        DialArc.entries.filter { it != DialArc.BottomEnd || split }.forEach { a ->
            val (start, sweep) = arcSpan(a, split)
            drawArc(if (a == arc) color else track, start, sweep, false, topLeft, ring, style = stroke)
        }
    }
}

/** The quota tool as the agent [agentMark] knows ("claude" → Claude Code's mark). */
private fun dialAgent(tool: String): String = if (tool == "claude") "claude_code" else tool

/** What a screen reader says for a dial: the agent, then each window with what is left. */
@Composable
private fun dialDescription(q: QuotaView, tiers: DialTiers): String {
    val parts = tiers.arcs.mapNotNull { tiers.of(it) }.map { t ->
        quotaTierLabel(t.name) + " " +
            (t.leftPercent()?.let { stringResource(R.string.home_quota_left, it.roundToInt()) } ?: stringResource(R.string.home_quota_no_data))
    }
    return (listOf(Formatters.agentLabel(q.tool)) + parts).joinToString(", ")
}
