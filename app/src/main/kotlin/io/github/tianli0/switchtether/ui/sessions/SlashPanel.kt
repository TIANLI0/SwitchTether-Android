package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.FormDialog
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.coui17.patterns.InputPillState
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.coui17.patterns.TextInput
import io.github.tianli0.coui17.patterns.glassSurface
import io.github.tianli0.switchtether.ui.common.NoticeVisibility
import io.github.tianli0.switchtether.ui.common.rememberLast
import io.github.tianli0.switchtether.R

/** Corner radius of the "/" panel; its first and last rows follow it. */
private val SlashPanelRadius = 20.dp

/** The description to show: the desktop's own, else the phone's text for a built-in command. */
@Composable
fun SlashEntry.descriptionText(): String = description.ifBlank { descriptionRes?.let { stringResource(it) }.orEmpty() }

private fun slashRowShape(index: Int, count: Int): Shape {
    val r = SlashPanelRadius
    return when {
        count == 1 -> SquircleShape(r)
        index == 0 -> SquircleShape(topStart = r, topEnd = r, bottomEnd = 0.dp, bottomStart = 0.dp)
        index == count - 1 -> SquircleShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = r, bottomStart = r)
        else -> androidx.compose.ui.graphics.RectangleShape
    }
}

/**
 * The commands matching the "/…" being typed, floating directly above the input row as the same
 * glass as the composer. It grows out of the input row and fades in; at most about 240dp, then it
 * scrolls. The gap to the input row is part of it, so nothing is left behind when it is gone.
 */
@Composable
fun SlashSuggestionPanel(suggestions: List<SlashEntry>, onPick: (SlashEntry) -> Unit, modifier: Modifier = Modifier) {
    // The rows stay while the panel shrinks away (the list is already empty by then).
    val visible = suggestions.isNotEmpty()
    val rows = rememberLast(suggestions.takeIf { visible }).orEmpty()
    NoticeVisibility(visible, modifier, anchor = Alignment.Bottom) {
        val shape = SquircleShape(SlashPanelRadius)
        val scroll = rememberScrollState()
        // A narrower or different match list starts at its best match again.
        LaunchedEffect(rows.firstOrNull()?.name, rows.size) { scroll.scrollTo(0) }
        Column(
            Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .glassSurface(shape, halo = true)
                .clip(shape)
                .verticalScroll(scroll)
                .testTag("slash-panel"),
        ) {
            rows.forEachIndexed { i, entry ->
                SlashRow(entry, slashRowShape(i, rows.size), visible, onPick)
            }
        }
    }
}

@Composable
private fun SlashRow(entry: SlashEntry, shape: Shape, enabled: Boolean, onPick: (SlashEntry) -> Unit) {
    val description = entry.descriptionText()
    BasicComponent(
        modifier = Modifier.clip(shape).testTag("slash-${entry.name}"),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        enabled = enabled,
        role = Role.Button,
        onClick = { onPick(entry) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("/${entry.name}", style = COUITheme.textStyles.body1, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurface, maxLines = 1)
            if (entry.argumentHint.isNotBlank()) {
                Spacer(Modifier.size(6.dp))
                Text(entry.argumentHint, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (description.isNotBlank()) {
            Text(description, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "/help": every command this session offers, in a half-screen panel; a row does what the "/" panel does. */
@Composable
fun SlashHelpSheet(show: Boolean, commands: List<SlashEntry>, onPick: (SlashEntry) -> Unit, onDismiss: () -> Unit) {
    PanelSheet(show = show, title = stringResource(R.string.slash_help_title), onDismissRequest = onDismiss, imePadding = false) {
        // The list itself is what "/help" shows: it is not a row of its own list.
        val rows = commands.filter { slashActionFor(it) != SlashAction.HELP }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp).testTag("slash-help")) {
            GroupCard {
                rows.forEachIndexed { i, entry ->
                    BasicComponent(
                        title = listOf("/${entry.name}", entry.argumentHint).filter { it.isNotBlank() }.joinToString(" "),
                        summary = entry.descriptionText().ifBlank { null },
                        onClick = { onPick(entry) },
                        cardListPosition = cardListPositionOf(i, rows.size),
                    )
                }
            }
            Text(
                stringResource(R.string.slash_help_note),
                style = COUITheme.textStyles.footnote2,
                color = COUITheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = PageDefaults.TextGutter),
            )
        }
    }
}

/** "/rename": asks for the new title (Claude Code's own rename, the same call as on the tools page). */
@Composable
fun SlashRenameDialog(show: Boolean, current: String, onRename: (String, (String?) -> Unit) -> Unit, onDismiss: () -> Unit) {
    var title by rememberSaveable(show, current) { mutableStateOf(current) }
    var saving by remember(show) { mutableStateOf(false) }
    var error by remember(show) { mutableStateOf<String?>(null) }
    val valid = title.isNotBlank() && title.trim() != current && title.trim().length <= 200
    FormDialog(
        show = show,
        title = stringResource(R.string.tools_rename),
        confirmText = stringResource(R.string.tools_rename_save),
        confirmEnabled = valid && !saving,
        onConfirm = {
            saving = true
            error = null
            onRename(title) { failure ->
                saving = false
                if (failure == null) onDismiss() else error = failure
            }
        },
        onDismiss = onDismiss,
    ) {
        TextInput(
            value = title,
            onValueChange = { title = it },
            label = stringResource(R.string.tools_rename_field),
            enabled = !saving,
            modifier = Modifier.fillMaxWidth().testTag("slash-rename-field"),
        )
        error?.let { Text(it, style = COUITheme.textStyles.footnote2, color = io.github.tianli0.switchtether.ui.theme.LocalDevColors.current.danger) }
    }
}

/**
 * The composer as one floating glass card, after ColorOS 17's floating toolbars: the field on top
 * and, under it, one row with the keys that belong to it, instead of separate glass discs and
 * capsules scattered around the field. [tools] (attach, run settings) sit on the left; on the
 * right the stop key shows while a turn runs ([stop] non-null), next to the send key that fills
 * with the accent when there is something to send.
 *
 * A draft changed from outside the keyboard (a slash command picked from the panel, a failed
 * message put back for editing) leaves the caret at its end: the field is state-based, so a plain
 * string would leave the caret in the middle of the inserted "/name ".
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ComposerCard(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    sendLabel: String,
    onSend: () -> Unit,
    state: InputPillState,
    sendIcon: ImageVector,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    sendModifier: Modifier = Modifier,
    maxLines: Int = 6,
    /** Rich content (keyboard images / GIFs, pasted pictures, drops onto the field); null = text only. */
    receiveContent: androidx.compose.foundation.content.ReceiveContentListener? = null,
    /** Stops the running turn; null hides the stop key. */
    stop: StopKey? = null,
    /** Run settings shown as plain text right before stop / send (the model and effort). */
    model: (@Composable () -> Unit)? = null,
    tools: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    val scheme = COUITheme.colorScheme
    // A state-based field: only it supports `Modifier.contentReceiver` (keyboard commits, paste).
    val fieldState = androidx.compose.foundation.text.input.rememberTextFieldState(value)
    val echo = remember { DraftEcho() }
    // The draft was replaced from outside when it changed and is not what was just typed here.
    // (A draft that merely has not caught up with the keyboard yet is left alone.)
    val seen = remember { arrayOf(value) }
    if (value != seen[0]) {
        seen[0] = value
        if (echo.isOutside(value, fieldState.text.toString())) {
            SideEffect { if (fieldState.text.toString() != value) fieldState.setTextAndPlaceCursorAtEnd(value) }
        }
    }
    val currentValue by androidx.compose.runtime.rememberUpdatedState(value)
    val emit by androidx.compose.runtime.rememberUpdatedState(onValueChange)
    LaunchedEffect(fieldState) {
        androidx.compose.runtime.snapshotFlow { fieldState.text.toString() }.collect { t ->
            if (t != currentValue) {
                echo.sent(t)
                emit(t)
            }
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .glassSurface(ComposerCardShape)
            .animateContentSize(androidx.compose.animation.core.tween(220, easing = io.github.suqi8.coui.kmp.anim.COUIEase)),
    ) {
        Box(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 4.dp), contentAlignment = Alignment.CenterStart) {
            if (fieldState.text.isEmpty()) {
                Text(placeholder, style = COUITheme.textStyles.body1, color = scheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                state = fieldState,
                textStyle = COUITheme.textStyles.body1.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine(1, maxLines),
                modifier = fieldModifier
                    .then(if (receiveContent != null) Modifier.contentReceiver(receiveContent) else Modifier)
                    .fillMaxWidth()
                    .semantics { contentDescription = placeholder },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ComposerToolGap),
        ) {
            // One line, as a ColorOS 17 floating toolbar (Files): the tools are bare icons and text with
            // no disc of their own (a wash shows only while pressed); only send / stop are filled.
            // Background-less tools sit close: each has its own 36dp touch area, so the icons read apart.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = tools)
            model?.invoke()
            val canSend = state.sendEnabled && !state.busy
            // One key: while a turn runs and nothing is typed or attached it is stop; as soon as
            // there is something to send it is send again (a message can be queued mid-turn).
            val hasDraft = state.sendEnabled || fieldState.text.isNotEmpty()
            val lastStop = remember { arrayOfNulls<StopKey>(1) }
            if (stop != null) lastStop[0] = stop
            androidx.compose.animation.AnimatedContent(
                targetState = stop != null && !hasDraft,
                transitionSpec = {
                    (androidx.compose.animation.fadeIn(spring(stiffness = 600f)) + androidx.compose.animation.scaleIn(spring(dampingRatio = 0.7f, stiffness = 500f), initialScale = 0.6f)) togetherWith
                        (androidx.compose.animation.fadeOut(spring(stiffness = 900f)) + androidx.compose.animation.scaleOut(spring(stiffness = 900f), targetScale = 0.6f))
                },
                label = "send-or-stop",
            ) { stopHere ->
                val s = lastStop[0]
                if (stopHere && s != null) {
                    StopToolKey(s)
                } else {
                    val ready by animateFloatAsState(if (canSend) 1f else 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f), label = "send-ready")
                    val idleFill = composerToolFill()
                    ComposerToolKey(label = sendLabel, onClick = onSend, enabled = canSend, container = lerp(idleFill, scheme.primary, ready), modifier = sendModifier) {
                        if (state.busy) {
                            RotatingProgressIndicator(color = scheme.onSurfaceSecondary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp)
                        } else {
                            Icon(sendIcon, contentDescription = null, tint = lerp(scheme.onSurfaceVariantSummary, scheme.onPrimary, ready), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/** The stop key: a red square on a red wash. */
@Composable
private fun StopToolKey(s: StopKey) {
    val danger = io.github.tianli0.switchtether.ui.theme.LocalDevColors.current.danger
    ComposerToolKey(label = s.label, onClick = s.onClick, container = danger.copy(alpha = 0.14f), modifier = s.modifier) {
        Box(Modifier.size(12.dp).clip(SquircleShape(3.dp)).background(danger))
    }
}

/** The stop key of a [ComposerCard]. */
class StopKey(val label: String, val onClick: () -> Unit, val modifier: Modifier = Modifier)

/** Continuous corners of the composer card (a floating panel, not a 20dp capsule). */
val ComposerCardShape = SquircleShape(26.dp)

/** A key of the composer card's tool row; the row's keys are this tall. */
val ComposerToolSize = 36.dp

/** The gap between the keys of the composer card's tool row. */
val ComposerToolGap = 4.dp

/** The light wash under a tool key on the card's glass (no glass on glass). */
@Composable
fun composerToolFill(): Color {
    val dark = COUITheme.colorScheme.background.luminance() < 0.5f
    return if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
}

/** A round key of the composer card's tool row: a wash disc that gives under the finger. */
@Composable
fun ComposerToolKey(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = Color.Transparent,
    content: @Composable BoxScope.() -> Unit,
) {
    ComposerToolSurface(onClick, container, enabled, modifier.size(ComposerToolSize).semantics { contentDescription = label }, label) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center, content = content)
    }
}

/** A capsule of the composer card's tool row (model, permission mode): wash, label and a disclosure chevron. */
@Composable
fun ComposerToolChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = Color.Transparent,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    ComposerToolSurface(onClick, container, true, modifier, null) {
        Row(Modifier.heightIn(min = ComposerToolSize).padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun ComposerToolSurface(
    onClick: () -> Unit,
    container: Color,
    enabled: Boolean,
    modifier: Modifier,
    label: String?,
    content: @Composable BoxScope.() -> Unit,
) {
    // COUI press: the key gives a little under the finger and springs back, and a bare tool shows
    // the wash only while pressed (ColorOS toolbar items have no resting background).
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = if (pressed) 1f else 0.6f, stiffness = 600f),
        label = "tool-press",
    )
    val press by animateFloatAsState(if (pressed) 1f else 0f, animationSpec = spring(dampingRatio = 1f, stiffness = 1500f), label = "tool-wash")
    val wash = composerToolFill()
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(container)
            .drawBehind { if (press > 0f) drawRect(wash.copy(alpha = wash.alpha * press)) }
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, indication = null, interactionSource = interaction, onClick = onClick),
        content = content,
    )
}

/**
 * Tells a draft replaced from outside (a picked slash command, a message put back for editing, the
 * draft cleared by send) from one that only has not caught up with what the field reported yet:
 * the view model's drafts arrive in the order the field sent them, possibly skipping some.
 */
class DraftEcho {
    private val pending = ArrayDeque<String>()

    /** The field reported [text] to the view model. */
    fun sent(text: String) {
        pending.addLast(text)
        while (pending.size > 64) pending.removeFirst()
    }

    /** The view model's draft became [value]: true when it is not an echo of the field (replace the field's text). */
    fun isOutside(value: String, fieldText: String): Boolean {
        val i = pending.indexOf(value)
        if (i >= 0) {
            repeat(i + 1) { pending.removeFirst() }
            return false
        }
        pending.clear()
        return value != fieldText
    }
}
