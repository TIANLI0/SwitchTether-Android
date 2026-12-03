package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.ui.common.ConfirmDialog
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.coui17.patterns.SmallButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.input.couiLongPressSelection
import io.github.suqi8.coui.kmp.input.couiLongPressSelectionItem
import io.github.suqi8.coui.kmp.input.rememberCOUILongPressSelectionState
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.connection.ConnectionManager
import io.github.tianli0.switchtether.connection.NotConnectedException
import io.github.tianli0.switchtether.domain.SessionRepository
import io.github.tianli0.switchtether.remote.command.CommandOutcome
import io.github.tianli0.switchtether.remote.protocol.PermissionModeOption
import io.github.tianli0.switchtether.remote.session.ClaudeTools
import io.github.tianli0.switchtether.remote.session.ContextUsage
import io.github.tianli0.switchtether.remote.session.ExportedConversation
import io.github.tianli0.switchtether.remote.session.McpServerStatus
import io.github.tianli0.switchtether.remote.session.PlanView
import io.github.tianli0.switchtether.remote.session.RewindResult
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.LoadableContent
import io.github.tianli0.switchtether.ui.common.Page
import io.github.tianli0.coui17.patterns.TextInput
import io.github.tianli0.switchtether.ui.common.UiError
import io.github.tianli0.coui17.patterns.pageListPadding
import io.github.tianli0.coui17.patterns.pageScroll
import io.github.tianli0.switchtether.ui.common.rememberPageListState
import io.github.tianli0.coui17.patterns.StatusDot
import io.github.tianli0.switchtether.ui.containerViewModel
import io.github.tianli0.switchtether.ui.markdown.MarkdownView
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Short name of a permission mode; the ids are the same for every agent, the words follow the agent. */
@Composable
fun permissionModeLabel(mode: String?, agent: String? = null): String = when (mode) {
    "acceptEdits" -> stringResource(R.string.perm_accept_edits_short)
    "plan" -> stringResource(R.string.perm_plan_short)
    "auto" -> stringResource(if (isCodex(agent)) R.string.perm_codex_auto_short else R.string.perm_auto_short)
    "dontAsk" -> stringResource(R.string.perm_dont_ask_short)
    "bypassPermissions" -> stringResource(if (isCodex(agent)) R.string.perm_full_access_short else R.string.perm_bypass_short)
    "readOnly" -> stringResource(R.string.perm_read_only_short)
    "untrusted" -> stringResource(R.string.perm_untrusted_short)
    "default", null -> stringResource(R.string.perm_default_short)
    else -> stringResource(R.string.perm_unknown, mode)
}

private fun isCodex(agent: String?) = agent == "codex"

/**
 * The icon of a permission mode, so the composer can show the mode as one key: the same icons
 * sit beside the modes in the picker. Every mode that skips approvals gets the warning shield.
 */
fun permissionModeIcon(mode: String?, dangerous: Boolean): androidx.compose.ui.graphics.vector.ImageVector {
    val icons = io.github.tianli0.switchtether.ui.icons.AppIcons
    return if (dangerous) icons.Warning else when (mode) {
        // Asks for each approval: a raised hand.
        "default", null -> icons.PermissionAsk
        "acceptEdits" -> icons.Edit
        "plan" -> icons.Plan
        // Checks each request itself: a shield with a check.
        "auto" -> icons.PermissionAuto
        "dontAsk" -> icons.PermissionDeny
        "readOnly" -> icons.Lock
        "untrusted" -> icons.PermissionStrict
        else -> icons.PermissionUnknown
    }
}

@Composable
private fun permissionModeSummary(mode: String, agent: String?, fallback: String?): String = when {
    isCodex(agent) -> when (mode) {
        "plan" -> stringResource(R.string.perm_codex_plan)
        "auto" -> stringResource(R.string.perm_codex_auto)
        "bypassPermissions" -> stringResource(R.string.perm_full_access)
        "readOnly" -> stringResource(R.string.perm_read_only)
        "untrusted" -> stringResource(R.string.perm_untrusted)
        "default" -> stringResource(R.string.perm_codex_default)
        else -> fallback ?: mode
    }
    else -> when (mode) {
        "acceptEdits" -> stringResource(R.string.perm_accept_edits)
        "plan" -> stringResource(R.string.perm_plan)
        "auto" -> stringResource(R.string.perm_auto)
        "dontAsk" -> stringResource(R.string.perm_dont_ask)
        "bypassPermissions" -> stringResource(R.string.perm_bypass)
        "default" -> stringResource(R.string.perm_default)
        else -> fallback ?: mode
    }
}

/** A mode that runs without asking: confirmed first, and the desktop wants the terminal step-up. */
fun isDangerousPermissionMode(mode: String, modes: List<PermissionModeOption>): Boolean =
    mode == "bypassPermissions" || modes.any { it.id == mode && it.dangerous }

/**
 * The modes the desktop offers for this session ([modes]; an older desktop sends none: Claude Code's
 * list), the current one selected; a switch in flight shows a spinner. A dangerous mode asks first.
 */
@Composable
fun PermissionModeOptions(
    current: String?,
    pending: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modes: List<PermissionModeOption> = emptyList(),
    agent: String? = null,
) {
    val ids = modes.map { it.id }.ifEmpty { ClaudeTools.PERMISSION_MODES }
    var confirm by remember { mutableStateOf<String?>(null) }
    val selection = rememberCOUILongPressSelectionState()
    GroupCard(Modifier.couiLongPressSelection(selection)) {
        ids.forEachIndexed { i, mode ->
            val choose = {
                if (enabled && pending == null && mode != (current ?: "default")) {
                    if (isDangerousPermissionMode(mode, modes)) confirm = mode else onSelect(mode)
                }
            }
            io.github.suqi8.coui.kmp.preference.RadioButtonPreference(
                title = permissionModeLabel(mode, agent),
                summary = permissionModeSummary(mode, agent, modes.firstOrNull { it.id == mode }?.description),
                selected = (selection.previewKey ?: (current ?: "default")) == mode,
                onClick = choose,
                enabled = enabled && pending == null,
                startAction = if (pending == mode) {
                    { RotatingProgressIndicator(color = COUITheme.colorScheme.primary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp, modifier = Modifier.padding(end = 10.dp)) }
                } else {
                    {
                        // The icon the composer's permission key shows for this mode.
                        val dangerous = isDangerousPermissionMode(mode, modes)
                        io.github.suqi8.coui.kmp.basic.Icon(
                            permissionModeIcon(mode, dangerous),
                            contentDescription = null,
                            tint = if (dangerous) io.github.tianli0.switchtether.ui.theme.LocalDevColors.current.warn else COUITheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 12.dp).size(22.dp),
                        )
                    }
                },
                cardListPosition = cardListPositionOf(i, ids.size),
                modifier = Modifier.testTag("perm-$mode")
                    .couiLongPressSelectionItem(selection, mode, enabled && pending == null, choose),
            )
        }
    }
    DangerousModeDialog(confirm, onConfirm = { m -> confirm = null; onSelect(m) }, onDismiss = { confirm = null })
}

/**
 * The permission modes as a ColorOS popup menu anchored to the composer's permission key: each
 * mode with its icon, name and one-line description, the current one checked. A dangerous mode
 * shows the warning sign in the warning colour and still asks first; a switch in flight is
 * checked with a spinner. Place it in the key's box.
 */
@Composable
fun PermissionModeMenu(
    show: Boolean,
    current: String?,
    pending: String?,
    error: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    modes: List<PermissionModeOption> = emptyList(),
    agent: String? = null,
) {
    val ids = modes.map { it.id }.ifEmpty { ClaudeTools.PERMISSION_MODES }
    var confirm by remember { mutableStateOf<String?>(null) }
    val warn = LocalDevColors.current.warn
    val accent = COUITheme.colorScheme.onSurface
    val labels = ids.map { permissionModeLabel(it, agent) }
    val summaries = ids.map { permissionModeSummary(it, agent, modes.firstOrNull { m -> m.id == it }?.description) }
    io.github.suqi8.coui.kmp.window.WindowListPopup(
        show = show,
        onDismissRequest = onDismiss,
    ) {
        // Rows with an icon and a two-line description need more than coui's 256dp popup width,
        // or the check at the row's end is squeezed away: a minimum width widens the list.
        androidx.compose.foundation.layout.Box(Modifier.widthIn(min = PermissionMenuWidth), propagateMinConstraints = true) {
        io.github.suqi8.coui.kmp.basic.ListPopupColumn {
            val rows = ids.size + if (error != null) 1 else 0
            ids.forEachIndexed { i, mode ->
                val dangerous = isDangerousPermissionMode(mode, modes)
                val item = remember(mode, labels[i], summaries[i], enabled, pending, dangerous) {
                    io.github.suqi8.coui.kmp.basic.DropdownItem(
                        text = labels[i],
                        summary = summaries[i],
                        enabled = enabled && pending == null,
                        icon = { m ->
                            if (pending == mode) {
                                RotatingProgressIndicator(color = accent, size = 22.dp, ringDiameter = 17.dp, strokeWidth = 2.dp, modifier = m)
                            } else {
                                io.github.suqi8.coui.kmp.basic.Icon(permissionModeIcon(mode, dangerous), contentDescription = null, tint = if (dangerous) warn else accent, modifier = m.size(24.dp))
                            }
                        },
                    )
                }
                io.github.suqi8.coui.kmp.basic.DropdownImpl(
                    item = item,
                    optionSize = rows,
                    isSelected = (current ?: "default") == mode,
                    index = i,
                    modifier = Modifier.testTag("perm-$mode"),
                    groupKey = PermissionMenuGroup,
                    onSelectedIndexChange = {
                        if (mode != (current ?: "default")) {
                            if (dangerous) confirm = mode else onSelect(mode)
                        }
                        if (!dangerous) onDismiss()
                    },
                )
            }
            if (error != null) {
                io.github.suqi8.coui.kmp.basic.DropdownImpl(
                    item = io.github.suqi8.coui.kmp.basic.DropdownItem(text = stringResource(R.string.tools_permission_failed, error), enabled = false, alert = true),
                    optionSize = rows,
                    isSelected = false,
                    index = ids.size,
                    groupKey = PermissionMenuGroup,
                    onSelectedIndexChange = {},
                )
            }
        }
        }
    }
    DangerousModeDialog(confirm, onConfirm = { m -> confirm = null; onSelect(m); onDismiss() }, onDismiss = { confirm = null })
}

private object PermissionMenuGroup

/** Icon, title / description (at most coui's 248dp text width) and the check, with the row padding. */
private val PermissionMenuWidth = 320.dp

/** "Run without asking?" before a mode that skips every approval. */
@Composable
fun DangerousModeDialog(mode: String?, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        show = mode != null,
        title = stringResource(R.string.perm_dangerous_title),
        message = stringResource(R.string.perm_dangerous_body),
        confirmText = stringResource(R.string.perm_dangerous_confirm),
        cancelText = stringResource(R.string.action_cancel),
        onConfirm = { mode?.let(onConfirm) },
        onDismiss = onDismiss,
    )
}

