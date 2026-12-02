package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.coui17.patterns.glassSurface
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.ModelOptions
import io.github.tianli0.switchtether.ui.common.AgentBadge
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.common.NoticeVisibility
import io.github.tianli0.switchtether.ui.common.rememberLast
import io.github.tianli0.switchtether.ui.icons.AppIcons

/** What the composer needs for "@agent" (null where the page offers none). */
class DelegationActions(
    val onPickAgent: (String) -> Unit,
    val onEdit: () -> Unit,
    val onClear: () -> Unit,
)

/**
 * The agents the "@…" being typed can mean, floating above the composer like the "/" panel: the
 * agent's mark, its name and what picking it does.
 */
@Composable
fun MentionSuggestionPanel(agents: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val visible = agents.isNotEmpty()
    val rows = rememberLast(agents.takeIf { visible }).orEmpty()
    NoticeVisibility(visible, modifier, anchor = Alignment.Bottom) {
        val shape = SquircleShape(20.dp)
        Column(
            Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .glassSurface(shape, halo = true)
                .clip(shape)
                .verticalScroll(rememberScrollState())
                .testTag("mention-panel"),
        ) {
            rows.forEach { agent ->
                val label = Formatters.agentLabel(agent)
                BasicComponent(
                    modifier = Modifier.testTag("mention-$agent"),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    enabled = visible,
                    role = Role.Button,
                    onClick = { onPick(agent) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AgentBadge(agent, size = 28.dp)
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("@$label", style = COUITheme.textStyles.body1, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurface, maxLines = 1)
                            Text(
                                stringResource(R.string.delegate_mention_summary, label),
                                style = COUITheme.textStyles.footnote1,
                                color = COUITheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "模型 · 强度" of a delegate chip, or the agent's default. */
@Composable
fun delegateRunSummary(target: DelegateTarget): String = modelEffortSummary(target.model.ifBlank { null }, target.effort.ifBlank { null })

/**
 * The composer's delegate chip, above the card: the agent the next send goes to and how it runs.
 * A tap opens its settings; the cross turns the composer back into an ordinary message box.
 */
@Composable
fun DelegateTargetBar(
    target: DelegateTarget,
    onEdit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    /** The task is being sent: the chip says so and cannot be changed or removed meanwhile. */
    sending: Boolean = false,
) {
    val label = Formatters.agentLabel(target.agent)
    Row(
        modifier
            .padding(bottom = 8.dp)
            .glassSurface(SquircleShape(18.dp))
            .clip(SquircleShape(18.dp))
            .clickable(enabled = !sending, role = Role.Button, onClickLabel = stringResource(R.string.delegate_settings), onClick = onEdit)
            .padding(start = 8.dp, end = 2.dp)
            .heightIn(min = 40.dp)
            .testTag("delegate-chip"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AgentBadge(target.agent, size = 22.dp)
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(if (sending) R.string.delegate_sending else R.string.delegate_to, label),
            style = COUITheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = COUITheme.colorScheme.primary,
            maxLines = 1,
        )
        Text(
            " · " + delegateRunSummary(target),
            style = COUITheme.textStyles.body2,
            color = COUITheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (sending) {
            io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator(
                color = COUITheme.colorScheme.primary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp,
                modifier = Modifier.padding(horizontal = 9.dp).testTag("delegate-sending"),
            )
        } else {
            Icon(AppIcons.ChevronDown, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 2.dp).size(16.dp))
            ComposerToolKey(label = stringResource(R.string.delegate_clear), onClick = onClear, modifier = Modifier.testTag("delegate-clear")) {
                Icon(AppIcons.Close, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * How the delegated task runs: model and effort (the agent's own lists), permission mode, what
 * this session hands over as context, and whether the answer comes back by itself.
 */
@Composable
fun DelegateSheet(
    show: Boolean,
    target: DelegateTarget?,
    options: ModelOptions?,
    optionsLoading: Boolean,
    optionsFailed: Boolean,
    onRetryOptions: () -> Unit,
    parentAgent: String,
    onChange: (DelegateTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = rememberLast(target) ?: return
    val label = Formatters.agentLabel(t.agent)
    PanelSheet(show = show && target != null, title = stringResource(R.string.delegate_sheet_title, label), onDismissRequest = onDismiss, imePadding = false) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp).testTag("delegate-sheet")) {
            if (t.agent != "dsh") {
                ModelEffortChooser(
                    agent = t.agent,
                    options = options,
                    model = t.model,
                    effort = t.effort,
                    onModel = { onChange(t.copy(model = it)) },
                    onEffort = { onChange(t.copy(effort = it)) },
                    optionsLoading = optionsLoading,
                    optionsFailed = optionsFailed,
                    onRetryOptions = onRetryOptions,
                )
            }
            val modes = options?.permissionModes.orEmpty()
            if (modes.isNotEmpty()) {
                SmallTitle(stringResource(R.string.tools_permission))
                PermissionModeOptions(
                    current = t.permissionMode.ifBlank { "default" },
                    pending = null,
                    enabled = true,
                    onSelect = { onChange(t.copy(permissionMode = it)) },
                    modes = modes,
                    agent = t.agent,
                )
            }
            SmallTitle(stringResource(R.string.delegate_context))
            GroupCard {
                RECENT_TURN_CHOICES.forEachIndexed { i, n ->
                    RadioButtonPreference(
                        title = if (n == 0) stringResource(R.string.delegate_recent_none) else pluralStringResource(R.plurals.delegate_recent_turns, n, n),
                        selected = t.recentTurns == n,
                        onClick = { onChange(t.copy(recentTurns = n)) },
                        cardListPosition = cardListPositionOf(i, RECENT_TURN_CHOICES.size),
                        modifier = Modifier.testTag("delegate-turns-$n"),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            GroupCard {
                SwitchPreference(
                    checked = t.turnDiff,
                    onCheckedChange = { onChange(t.copy(turnDiff = it)) },
                    title = stringResource(R.string.delegate_turn_diff),
                    summary = stringResource(R.string.delegate_turn_diff_summary),
                    cardListPosition = cardListPositionOf(0, 3),
                    modifier = Modifier.testTag("delegate-turn-diff"),
                )
                SwitchPreference(
                    checked = t.uncommitted,
                    onCheckedChange = { onChange(t.copy(uncommitted = it)) },
                    title = stringResource(R.string.delegate_uncommitted),
                    summary = stringResource(R.string.delegate_uncommitted_summary),
                    cardListPosition = cardListPositionOf(1, 3),
                )
                SwitchPreference(
                    checked = t.autoReturn,
                    onCheckedChange = { onChange(t.copy(autoReturn = it)) },
                    title = stringResource(R.string.delegate_auto_return),
                    summary = stringResource(R.string.delegate_auto_return_summary, Formatters.agentLabel(parentAgent)),
                    cardListPosition = cardListPositionOf(2, 3),
                    modifier = Modifier.testTag("delegate-auto-return"),
                )
            }
            Text(
                stringResource(R.string.delegate_note, label),
                style = COUITheme.textStyles.footnote2,
                color = COUITheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = PageDefaults.TextGutter, vertical = 8.dp),
            )
        }
    }
}

/** A delegation's state in a few words. */
@Composable
fun delegationStatusLabel(status: String): String = stringResource(
    when (status) {
        "starting" -> R.string.delegation_status_starting
        "running" -> R.string.delegation_status_running
        "waiting" -> R.string.delegation_status_waiting
        "completed" -> R.string.delegation_status_completed
        "failed" -> R.string.delegation_status_failed
        else -> R.string.delegation_status_interrupted
    },
)
