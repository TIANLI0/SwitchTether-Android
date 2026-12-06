package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.ExpandArrow
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.ExpandBody
import io.github.tianli0.coui17.patterns.FormDialog
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.coui17.patterns.SmallButton
import io.github.tianli0.coui17.patterns.StatusPill
import io.github.tianli0.coui17.patterns.TextInput
import io.github.tianli0.coui17.patterns.glassSurface
import io.github.tianli0.coui17.patterns.shimmer
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.arr
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.ui.common.ConfirmDialog
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.common.NoticeVisibility
import io.github.tianli0.switchtether.ui.common.rememberLast
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.tianli0.switchtether.ui.theme.LocalDevColors

/** Rolling Codex thread goal event id (updated in place by the desktop, shown docked over the composer). */
const val CODEX_GOAL_ID = "goal:current"

@Immutable
data class CodexGoalState(
    val objective: String,
    val status: String,
    val tokenBudget: Long? = null,
    val tokensUsed: Long? = null,
    val timeUsedSeconds: Long? = null,
) {
    /** Quick action command for the dock button: pause when active, resume when paused/limited, null when complete. */
    fun quickToggleCommand(): String? = when (status) {
        "active" -> "/goal pause"
        "paused", "blocked", "budgetLimited", "usageLimited" -> "/goal resume"
        else -> null
    }
}

@Immutable
data class DockedPlanStep(val text: String, val status: String) {
    val isDone: Boolean get() = status == "completed"
    val isInProgress: Boolean get() = status == "in_progress" || status == "inProgress"
}

@Immutable
data class DockedPlanState(
    val eventId: String,
    val items: List<DockedPlanStep>,
    val explanation: String? = null,
) {
    val doneCount: Int get() = items.count { it.isDone }
    val totalCount: Int get() = items.size
    val allDone: Boolean get() = totalCount > 0 && doneCount == totalCount
    val activeStep: DockedPlanStep?
        get() = items.firstOrNull { it.isInProgress } ?: items.firstOrNull { !it.isDone }
}

/** Extracts the active Codex thread goal from the rolling [CODEX_GOAL_ID] event (null if unset or cleared). */
fun extractCodexGoal(log: AgentEventLog): CodexGoalState? {
    val ev = log[CODEX_GOAL_ID] ?: return null
    val g = ev.data["goal"].obj() ?: return null
    val objective = g.str("objective")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val status = when (val raw = g.str("status") ?: "active") {
        "budget_limited" -> "budgetLimited"
        "usage_limited" -> "usageLimited"
        else -> raw
    }
    return CodexGoalState(
        objective = objective,
        status = status,
        tokenBudget = g.long("tokenBudget", "token_budget"),
        tokensUsed = g.long("tokensUsed", "tokens_used"),
        timeUsedSeconds = g.long("timeUsedSeconds", "time_used_seconds"),
    )
}

/**
 * Extracts the latest active plan to dock above the composer (Codex `turn/plan/updated` &
 * `update_plan`, Claude Code `TodoWrite`, Antigravity/OpenCode plans).
 *
 * Incomplete plans stay docked across messages until finished or replaced. Completed plans remain
 * visible for the turn that finished them so the user can verify completion, and automatically clear
 * once a subsequent user message begins a new turn without a new plan.
 */
fun extractDockedPlan(log: AgentEventLog): DockedPlanState? {
    val events = log.events
    val planIdx = events.indexOfLast { it.kind == EventKinds.PLAN }
    if (planIdx < 0) return null
    val ev = events[planIdx]
    val steps = ev.data["items"].arr().orEmpty().mapNotNull { el ->
        val o = el.obj() ?: return@mapNotNull null
        val text = o.str("text", "content", "step")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        DockedPlanStep(text = text, status = o.str("status") ?: "pending")
    }
    if (steps.isEmpty()) return null
    val state = DockedPlanState(
        eventId = ev.id,
        items = steps,
        explanation = ev.data.str("explanation")?.trim()?.takeIf { it.isNotEmpty() },
    )
    if (!state.allDone) return state
    val lastUserIdx = events.indexOfLast { it.kind == EventKinds.USER_MESSAGE }
    return if (planIdx > lastUserIdx) state else null
}

/** Builds the `/goal` slash command for creating or updating objective and optional token budget. */
fun buildGoalUpdateCommand(
    objective: String,
    previousObjective: String,
    budgetText: String,
    previousBudgetText: String,
): String {
    val trimmedObj = objective.trim()
    val trimmedBudget = budgetText.trim()
    val budgetChanged = trimmedBudget != previousBudgetText.trim()
    val objChanged = trimmedObj != previousObjective.trim()
    if (!budgetChanged) return "/goal $trimmedObj"
    val budgetArg = trimmedBudget.ifEmpty { "off" }
    val suffix = if (objChanged || previousObjective.isBlank()) " $trimmedObj" else ""
    return "/goal --budget $budgetArg$suffix"
}

@Composable
fun codexGoalStatusLabel(status: String): String = when (status) {
    "active" -> stringResource(R.string.goal_status_active)
    "paused" -> stringResource(R.string.goal_status_paused)
    "blocked" -> stringResource(R.string.goal_status_blocked)
    "usageLimited" -> stringResource(R.string.goal_status_usage_limited)
    "budgetLimited" -> stringResource(R.string.goal_status_budget_limited)
    "complete" -> stringResource(R.string.goal_status_complete)
    else -> status
}

@Composable
private fun codexGoalColor(status: String): Color {
    val dev = LocalDevColors.current
    return when (status) {
        "active" -> COUITheme.colorScheme.primary
        "complete" -> dev.ok
        "paused" -> dev.warn
        "blocked", "budgetLimited", "usageLimited" -> dev.danger
        else -> COUITheme.colorScheme.onSurfaceSecondary
    }
}

private val ComposerDeckShape = SquircleShape(20.dp)

/**
 * ColorOS 17 floating status deck attached directly above [ComposerCard]: merges the active Codex
 * Goal and the active Plan into one frosted glass surface (sharing the composer's [GlassGroup]) so
 * progress stays glanceable without stealing conversation height. Automatically hides while slash,
 * mention, or file autocomplete panels are open.
 */
@Composable
internal fun ComposerDeck(
    goal: CodexGoalState?,
    plan: DockedPlanState?,
    visible: Boolean,
    sessionBusy: Boolean,
    canControlGoal: Boolean,
    onOpenGoal: () -> Unit,
    onGoalCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dismissedPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    val activePlan = plan?.takeUnless { it.allDone && it.eventId == dismissedPlanId }
    val show = visible && (goal != null || activePlan != null)
    val shownDeck = rememberLast(if (show) (goal to activePlan) else null)
    val shownGoal = shownDeck?.first
    val shownPlan = shownDeck?.second
    var planExpanded by rememberSaveable(activePlan?.eventId) { mutableStateOf(false) }

    NoticeVisibility(show, modifier, anchor = Alignment.Bottom) {
        Column(
            Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .glassSurface(ComposerDeckShape)
                .clip(ComposerDeckShape)
                .animateContentSize(androidx.compose.animation.core.tween(220, easing = io.github.suqi8.coui.kmp.anim.COUIEase))
                .testTag("composer-deck"),
        ) {
            if (shownGoal != null) {
                DockedGoalRow(
                    goal = shownGoal,
                    sessionBusy = sessionBusy,
                    canControl = canControlGoal,
                    onClick = onOpenGoal,
                    onCommand = onGoalCommand,
                )
            }
            if (shownGoal != null && shownPlan != null) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
            }
            if (shownPlan != null) {
                DockedPlanRow(
                    plan = shownPlan,
                    expanded = planExpanded,
                    onToggle = { planExpanded = !planExpanded },
                    onDismiss = if (shownPlan.allDone) {
                        {
                            planExpanded = false
                            dismissedPlanId = shownPlan.eventId
                        }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun DockedGoalRow(
    goal: CodexGoalState,
    sessionBusy: Boolean,
    canControl: Boolean,
    onClick: () -> Unit,
    onCommand: (String) -> Unit,
) {
    val scheme = COUITheme.colorScheme
    val tint = codexGoalColor(goal.status)
    val statusText = codexGoalStatusLabel(goal.status)
    val tokenMeta = when {
        goal.tokensUsed != null && goal.tokenBudget != null ->
            stringResource(R.string.goal_tokens_budget, Formatters.tokens(goal.tokensUsed), Formatters.tokens(goal.tokenBudget))
        goal.tokensUsed != null && goal.tokensUsed > 0 ->
            stringResource(R.string.goal_tokens, Formatters.tokens(goal.tokensUsed))
        else -> null
    }
    val subLine = listOfNotNull(
        statusText,
        tokenMeta,
        goal.timeUsedSeconds?.takeIf { it > 0 }?.let { durationText(it * 1000) },
    ).joinToString(" · ")
    val toggleCmd = goal.quickToggleCommand()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.goal_title), onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp)
            .testTag("dock-goal"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(26.dp).clip(SquircleShape(8.dp)).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Goal, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                goal.objective,
                style = COUITheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.shimmer(goal.status == "active" && sessionBusy),
            )
            Text(
                subLine,
                style = COUITheme.textStyles.footnote2,
                color = if (goal.status in setOf("blocked", "budgetLimited", "usageLimited")) tint else scheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (canControl && toggleCmd != null) {
            val isPause = toggleCmd == "/goal pause"
            ComposerToolKey(
                label = stringResource(if (isPause) R.string.goal_pause else R.string.goal_resume),
                onClick = { onCommand(toggleCmd) },
                modifier = Modifier.testTag("dock-goal-toggle"),
            ) {
                Icon(
                    if (isPause) AppIcons.GoalPause else AppIcons.GoalResume,
                    contentDescription = null,
                    tint = scheme.onSurfaceSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            Icon(
                AppIcons.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(end = 6.dp).size(16.dp),
            )
        }
    }
}

@Composable
private fun DockedPlanRow(
    plan: DockedPlanState,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDismiss: (() -> Unit)?,
) {
    val scheme = COUITheme.colorScheme
    val dev = LocalDevColors.current
    val accent = if (plan.allDone) dev.ok else scheme.primary
    val active = plan.activeStep
    val headline = active?.text ?: stringResource(R.string.plan_dock_done)
    val stateText = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)

    Column(Modifier.fillMaxWidth().testTag("dock-plan")) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.render_plan_title), onClick = onToggle)
                .semantics { stateDescription = stateText }
                .heightIn(min = 44.dp)
                .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(26.dp).clip(SquircleShape(8.dp)).background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (plan.allDone) AppIcons.Done else AppIcons.Plan,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.size(10.dp))
            Text(
                headline,
                style = COUITheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = if (plan.allDone) scheme.onSurfaceSecondary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).shimmer(active?.isInProgress == true),
            )
            Spacer(Modifier.size(8.dp))
            Box(
                Modifier
                    .clip(SquircleShape(8.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    "${plan.doneCount}/${plan.totalCount}",
                    style = COUITheme.textStyles.footnote2,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.size(4.dp))
            ExpandArrow(expanded = expanded, durationMillis = 240, modifier = Modifier.padding(end = if (onDismiss != null) 2.dp else 8.dp))
            if (onDismiss != null) {
                ComposerToolKey(
                    label = stringResource(R.string.plan_dock_dismiss),
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dock-plan-dismiss"),
                ) {
                    Icon(AppIcons.Close, contentDescription = null, tint = scheme.onSurfaceVariantSummary, modifier = Modifier.size(15.dp))
                }
            }
        }
        ExpandBody(expanded) {
            val progress by animateFloatAsState(
                targetValue = if (plan.totalCount > 0) plan.doneCount.toFloat() / plan.totalCount else 0f,
                label = "dock-plan-progress",
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                if (!plan.explanation.isNullOrBlank()) {
                    Text(
                        plan.explanation,
                        style = COUITheme.textStyles.footnote1,
                        color = scheme.onSurfaceVariantSummary,
                    )
                }
                plan.items.forEach { step ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = 2.dp).size(18.dp), contentAlignment = Alignment.Center) {
                            when {
                                step.isDone -> Box(Modifier.size(16.dp).clip(CircleShape).background(dev.ok), contentAlignment = Alignment.Center) {
                                    Icon(AppIcons.Done, contentDescription = stringResource(R.string.step_completed), tint = Color.White, modifier = Modifier.size(11.dp))
                                }
                                step.isInProgress -> {
                                    val runningDesc = stringResource(R.string.step_running)
                                    Box(
                                        Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .border(1.5.dp, scheme.primary, CircleShape)
                                            .semantics { contentDescription = runningDesc },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(scheme.primary))
                                    }
                                }
                                else -> Box(
                                    Modifier.size(14.dp).clip(CircleShape).border(1.5.dp, scheme.onSurfaceVariantSummary.copy(alpha = 0.55f), CircleShape),
                                )
                            }
                        }
                        Spacer(Modifier.size(10.dp))
                        Text(
                            step.text,
                            style = COUITheme.textStyles.body2,
                            color = if (step.isDone) scheme.onSurfaceVariantSummary else scheme.onSurface,
                            fontWeight = if (step.isInProgress) FontWeight.Medium else null,
                            modifier = Modifier.weight(1f).shimmer(step.isInProgress),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Bottom sheet for viewing, creating, pausing, editing, budgeting, or clearing a Codex thread goal.
 * Uses native ColorOS 17 [PanelSheet], [GroupCard], [FormDialog], and [ConfirmDialog].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CodexGoalSheet(
    show: Boolean,
    goal: CodexGoalState?,
    canControl: Boolean,
    onCommand: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val currentObj = goal?.objective.orEmpty()
    val currentBudget = goal?.tokenBudget?.toString().orEmpty()
    var editing by rememberSaveable(show, currentObj, currentBudget) { mutableStateOf(false) }
    var confirmingClear by rememberSaveable(show, currentObj) { mutableStateOf(false) }
    var objective by rememberSaveable(show, currentObj) { mutableStateOf(currentObj) }
    var budget by rememberSaveable(show, currentBudget) { mutableStateOf(currentBudget) }
    val submit: (String) -> Unit = { cmd ->
        onCommand(cmd)
        onDismiss()
    }
    PanelSheet(
        show = show,
        title = stringResource(R.string.goal_title),
        onDismissRequest = onDismiss,
        imePadding = false,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (goal != null) {
                val statusColor = codexGoalColor(goal.status)
                GroupCard(bottom = 0.dp) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StatusPill(codexGoalStatusLabel(goal.status), statusColor)
                        SelectionContainer {
                            Text(
                                goal.objective,
                                style = COUITheme.textStyles.body1,
                                color = COUITheme.colorScheme.onSurface,
                            )
                        }
                        if (goal.tokenBudget != null && goal.tokenBudget > 0) {
                            val used = (goal.tokensUsed ?: 0L).coerceAtLeast(0L)
                            val frac = (used.toFloat() / goal.tokenBudget.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(progress = frac, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                val metrics = buildList {
                    val budgetVal = when {
                        goal.tokensUsed != null && goal.tokenBudget != null ->
                            stringResource(R.string.goal_tokens_budget, Formatters.tokens(goal.tokensUsed), Formatters.tokens(goal.tokenBudget))
                        goal.tokenBudget != null -> Formatters.tokens(goal.tokenBudget)
                        goal.tokensUsed != null -> stringResource(R.string.goal_tokens, Formatters.tokens(goal.tokensUsed))
                        else -> stringResource(R.string.goal_budget_unlimited)
                    }
                    add(stringResource(R.string.goal_budget_label) to budgetVal)
                    goal.timeUsedSeconds?.takeIf { it > 0 }?.let {
                        add(stringResource(R.string.goal_elapsed_label) to durationText(it * 1000))
                    }
                }
                if (metrics.isNotEmpty()) {
                    GroupCard(bottom = 0.dp) {
                        metrics.forEachIndexed { idx, (k, v) ->
                            BasicComponent(
                                title = k,
                                summary = v,
                                cardListPosition = cardListPositionOf(idx, metrics.size),
                            )
                        }
                    }
                }
            } else {
                Text(
                    stringResource(R.string.goal_none),
                    style = COUITheme.textStyles.body2,
                    color = COUITheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = PageDefaults.TextGutter),
                )
            }
            if (canControl) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = PageDefaults.CardGutter),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    goal?.quickToggleCommand()?.let { cmd ->
                        val isPause = cmd == "/goal pause"
                        SmallButton(
                            text = stringResource(if (isPause) R.string.goal_pause else R.string.goal_resume),
                            onClick = { submit(cmd) },
                            tone = if (isPause) ActionTone.Default else ActionTone.Primary,
                            modifier = Modifier.testTag("goal-sheet-toggle"),
                        )
                    }
                    SmallButton(
                        text = stringResource(if (goal == null) R.string.goal_create else R.string.goal_edit),
                        onClick = { editing = true },
                        tone = if (goal == null) ActionTone.Primary else ActionTone.Default,
                        modifier = Modifier.testTag("goal-sheet-edit"),
                    )
                    if (goal != null) {
                        SmallButton(
                            text = stringResource(R.string.goal_clear),
                            onClick = { confirmingClear = true },
                            tone = ActionTone.Danger,
                            modifier = Modifier.testTag("goal-sheet-clear"),
                        )
                    }
                }
            }
        }
    }
    val validBudget = budget.isBlank() || (budget.trim().toLongOrNull() ?: 0L) > 0L
    val changed = objective.trim() != currentObj || budget.trim() != currentBudget
    FormDialog(
        show = show && editing && canControl,
        title = stringResource(if (goal == null) R.string.goal_create else R.string.goal_edit),
        confirmText = stringResource(R.string.tools_rename_save),
        confirmEnabled = objective.isNotBlank() && objective.trim().codePointCount(0, objective.trim().length) <= 4000 && validBudget && changed,
        onConfirm = {
            editing = false
            submit(buildGoalUpdateCommand(objective, currentObj, budget, currentBudget))
        },
        onDismiss = {
            editing = false
            objective = currentObj
            budget = currentBudget
        },
    ) {
        TextInput(
            value = objective,
            onValueChange = { objective = it },
            label = stringResource(R.string.goal_objective),
            singleLine = false,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth().testTag("goal-objective-field"),
        )
        TextInput(
            value = budget,
            onValueChange = { budget = it.filter { ch -> ch.isDigit() } },
            label = stringResource(R.string.goal_budget),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("goal-budget-field"),
        )
    }
    ConfirmDialog(
        show = show && confirmingClear && canControl && goal != null,
        title = stringResource(R.string.goal_clear),
        message = stringResource(R.string.goal_clear_confirm),
        confirmText = stringResource(R.string.goal_clear),
        destructive = true,
        onConfirm = {
            confirmingClear = false
            submit("/goal clear")
        },
        onDismiss = { confirmingClear = false },
    )
}
