package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.tianli0.coui17.patterns.glassSurface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.tianli0.switchtether.ui.icons.AppIcons
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.FormDialog
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.coui17.patterns.SmallButton
import io.github.tianli0.coui17.patterns.TextInput
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import kotlinx.serialization.json.JsonObject

internal val SessionDetailState.currentCodexGoal: JsonObject?
    get() {
        val detail = detail.valueOrNull ?: return null
        if (detail.summary.agent != "codex") return null
        val event = log["goal:current"] ?: return detail.codexGoal
        val snapshotTime = detail.codexGoalTs
        if (snapshotTime != null && snapshotTime != event.ts &&
            (rfcMs(snapshotTime) ?: 0) > (rfcMs(event.ts) ?: 0)) return detail.codexGoal
        return event.data["goal"].obj()
    }

@Composable
internal fun codexGoalLabel(goal: JsonObject): String = when (val status = goal.str("status")) {
    "active" -> stringResource(R.string.goal_active)
    "paused" -> stringResource(R.string.goal_paused)
    "blocked" -> stringResource(R.string.goal_blocked)
    "budgetLimited" -> stringResource(R.string.goal_budget_limited)
    "usageLimited" -> stringResource(R.string.goal_usage_limited)
    "complete" -> stringResource(R.string.goal_complete)
    else -> listOfNotNull(stringResource(R.string.goal_title), status).joinToString(" · ")
}

private fun goalToggle(status: String?): String? = when (status) {
    "active" -> "/goal pause"
    "paused", "blocked", "budgetLimited", "usageLimited" -> "/goal resume"
    else -> null
}

@Composable
internal fun CodexGoalStrip(goal: JsonObject, onOpen: (() -> Unit)?, onCommand: ((String) -> Unit)?) {
    val colors = COUITheme.colorScheme
    val style = COUITheme.textStyles.footnote1
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { android.icu.text.CompactDecimalFormat.getInstance(locale, android.icu.text.CompactDecimalFormat.CompactStyle.SHORT) }
    val used = goal.long("tokensUsed")
    val budget = goal.long("tokenBudget")
    val accounting = if (used != null && budget != null) {
        "${formatter.format(used)} / ${formatter.format(budget)}"
    } else goal.long("timeUsedSeconds")?.takeIf { it > 0 }?.let { durationText(it * 1000) }

    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).glassSurface(RoundedCornerShape(18.dp)).testTag("composer-goal").padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier)
            .heightIn(min = 44.dp).padding(start = 10.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(codexGoalLabel(goal), style = style, color = colors.onSurface, maxLines = 1)
            Text(goal.str("objective").orEmpty(), style = style, color = colors.onSurfaceVariantSummary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (accounting != null) Text(accounting, style = COUITheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary, maxLines = 1)
        }
        val toggle = goalToggle(goal.str("status"))
        if (onCommand != null && toggle != null) {
            val pause = toggle == "/goal pause"
            Box(Modifier.size(44.dp).clickable(role = Role.Button) { onCommand(toggle) }, contentAlignment = Alignment.Center) {
                Icon(if (pause) AppIcons.GoalPause else AppIcons.GoalResume,
                    contentDescription = stringResource(if (pause) R.string.goal_pause else R.string.goal_resume),
                    tint = colors.onSurfaceVariantSummary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun GoalSummary(goal: JsonObject) {
    val theme = COUITheme.colorScheme
    Text(codexGoalLabel(goal), style = COUITheme.textStyles.footnote1, color = theme.primary)
    Text(goal.str("objective").orEmpty(), style = COUITheme.textStyles.body1, color = theme.onSurface)
    val used = goal.long("tokensUsed")
    val budget = goal.long("tokenBudget")
    val tokens = when {
        used != null && budget != null -> stringResource(R.string.goal_tokens_budget, used, budget)
        used != null -> stringResource(R.string.goal_tokens, used)
        else -> null
    }
    val elapsed = goal.long("timeUsedSeconds")?.let { durationText(it * 1000) }
    val usage = listOfNotNull(tokens, elapsed).joinToString(" · ")
    if (usage.isNotEmpty()) Text(usage, style = COUITheme.textStyles.footnote2, color = theme.onSurfaceVariantSummary)
}

@Composable
internal fun CodexGoalSheet(show: Boolean, goal: JsonObject?, canControl: Boolean, onCommand: (String) -> Unit, onDismiss: () -> Unit) {
    val current = goal?.str("objective").orEmpty()
    val limit = goal?.long("tokenBudget")?.toString().orEmpty()
    var editing by rememberSaveable(show, current) { mutableStateOf(false) }
    var confirmingClear by rememberSaveable(show, current) { mutableStateOf(false) }
    var objective by rememberSaveable(show, current) { mutableStateOf(current) }
    var budget by rememberSaveable(show, limit) { mutableStateOf(limit) }
    val submit: (String) -> Unit = { command ->
        onCommand(command)
        onDismiss()
    }
    PanelSheet(show, stringResource(R.string.goal_title), onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (goal != null) GoalSummary(goal)
            else Text(stringResource(R.string.goal_none), style = COUITheme.textStyles.body2)
            if (canControl) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    goalToggle(goal?.str("status"))?.let { command ->
                        SmallButton(stringResource(if (command == "/goal pause") R.string.goal_pause else R.string.goal_resume), { submit(command) })
                    }
                    SmallButton(stringResource(if (goal == null) R.string.goal_create else R.string.goal_edit), { editing = true })
                    if (goal != null) SmallButton(stringResource(R.string.goal_clear), { confirmingClear = true }, tone = ActionTone.Danger)
                }
            }
        }
    }
    FormDialog(
        show = show && editing && canControl,
        title = stringResource(if (goal == null) R.string.goal_create else R.string.goal_edit),
        confirmText = stringResource(R.string.tools_rename_save),
        confirmEnabled = objective.isNotBlank() && objective.trim().codePointCount(0, objective.trim().length) <= 4000 &&
            (budget.isEmpty() || (budget.toLongOrNull() ?: 0) > 0) && (objective.trim() != current || budget != limit),
        onConfirm = {
            // A budget-only edit leaves the objective and lifecycle untouched.
            val suffix = if (objective.trim() == current) "" else " " + objective.trim()
            submit("/goal --budget " + budget.ifEmpty { "off" } + suffix)
        },
        onDismiss = { editing = false; objective = current; budget = limit },
    ) {
        TextInput(objective, { objective = it }, stringResource(R.string.goal_objective), singleLine = false)
        TextInput(budget, { budget = it }, stringResource(R.string.goal_budget), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    FormDialog(
        show = show && confirmingClear && canControl && goal != null,
        title = stringResource(R.string.goal_clear),
        confirmText = stringResource(R.string.goal_clear),
        onConfirm = { submit("/goal clear") },
        onDismiss = { confirmingClear = false },
    ) { Text(current, style = COUITheme.textStyles.body2) }
}
