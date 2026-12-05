package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.ChatBubble
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.coui17.patterns.StatusDot
import io.github.tianli0.coui17.patterns.shimmer
import io.github.tianli0.coui17.patterns.SmallButton
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.DelegationOrigin
import io.github.tianli0.switchtether.remote.protocol.DelegationResult
import io.github.tianli0.switchtether.remote.protocol.DelegationView
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.common.AgentBadge
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.tianli0.switchtether.ui.markdown.MarkdownView
import io.github.tianli0.switchtether.ui.sessions.delegationStatusLabel
import io.github.tianli0.switchtether.ui.sessions.modelEffortSummary
import io.github.tianli0.switchtether.ui.theme.LocalDevColors

/** Lines of an answer shown before "show all". */
private const val RESULT_PREVIEW_LINES = 8

private fun clockOf(ms: Long?): String? = ms?.takeIf { it > 0 }?.let {
    java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()))
}

/**
 * A task this session handed to another agent (`delegation`, §7.16): the agent, the task, where
 * it stands, and once it is done its answer with "return to <this agent>". The row follows the
 * other session live; "open" goes there (it is an ordinary conversation).
 */
@Composable
fun DelegationCard(item: RenderItem, ctx: RenderContext) {
    val v = remember(item.event.data) { DelegationView.of(item.event.data) } ?: return GenericEventCard(item)
    val dev = LocalDevColors.current
    val scheme = COUITheme.colorScheme
    val agent = Formatters.agentLabel(v.agent)
    val statusColor = when (v.status) {
        "completed" -> dev.ok
        "failed" -> dev.danger
        "waiting" -> dev.warn
        "interrupted" -> dev.neutral
        else -> dev.info
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(SquircleShape(18.dp))
            .background(scheme.onSurface.copy(alpha = 0.04f))
            .animateContentSize()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("delegation-${v.delegationId}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentBadge(v.agent, size = 28.dp)
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                // While the other agent works the title shimmers (the app's one work-in-progress motion).
                Text(
                    stringResource(R.string.delegation_card_title, agent),
                    style = COUITheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.shimmer(v.status == "starting" || v.status == "running"),
                )
                val meta = listOfNotNull(
                    modelEffortSummary(v.model, v.effort),
                    clockOf(v.createdAtMs),
                ).joinToString(" · ")
                Text(meta, style = COUITheme.textStyles.footnote2, color = scheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(statusColor, size = 8.dp)
                Spacer(Modifier.size(6.dp))
                Text(delegationStatusLabel(v.status), style = COUITheme.textStyles.footnote1, color = statusColor, maxLines = 1)
            }
        }
        // The task, as asked.
        var taskOpen by rememberSaveable(item.key + ":task") { mutableStateOf(false) }
        Text(
            v.task,
            style = COUITheme.textStyles.body2,
            color = scheme.onSurfaceSecondary,
            maxLines = if (taskOpen) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp).clickable(role = Role.Button) { taskOpen = !taskOpen },
        )
        if (v.context.isNotEmpty()) {
            Text(
                stringResource(R.string.delegation_context_files, v.context.joinToString(", ")),
                style = COUITheme.textStyles.footnote2,
                color = scheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        v.error?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = COUITheme.textStyles.footnote1, color = if (v.status == "failed") dev.danger else scheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 6.dp))
        }
        val result = v.result?.takeIf { it.isNotBlank() }
        if (result != null) {
            ResultBlock(result, v.resultTruncated, item.key, ctx)
        }
        // What can be done with it: open the other session, return the answer here, or stop it.
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val returned = clockOf(v.returnedAtMs)
            val note = when {
                v.returnError != null && v.returnedAtMs == null -> stringResource(R.string.delegation_return_failed, v.returnError.orEmpty())
                returned != null -> stringResource(R.string.delegation_returned_at, returned)
                v.returnMode == DelegationView.RETURN_AUTO && v.active -> stringResource(R.string.delegation_auto)
                else -> null
            }
            if (note != null) {
                Text(
                    note,
                    style = COUITheme.textStyles.footnote2,
                    color = if (v.returnError != null && v.returnedAtMs == null) dev.danger else scheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            ctx.onOpenSession?.let { open ->
                LinkButton(stringResource(R.string.delegation_open), { open(v.childSessionId) }, modifier = Modifier.testTag("delegation-open"))
            }
            if (v.active && ctx.onCancelDelegation != null) {
                SmallButton(
                    stringResource(R.string.delegation_stop),
                    onClick = { ctx.onCancelDelegation.invoke(v.delegationId) },
                    enabled = ctx.online && !ctx.requestBusy,
                    tone = ActionTone.Danger,
                    modifier = Modifier.testTag("delegation-stop"),
                )
            }
            if (result != null && !v.active && ctx.onReturnDelegation != null) {
                SmallButton(
                    if (v.returned) stringResource(R.string.delegation_return_again) else stringResource(R.string.delegation_return, ctx.agentLabel),
                    onClick = { ctx.onReturnDelegation.invoke(v.delegationId) },
                    enabled = ctx.online && !ctx.requestBusy,
                    tone = if (v.returned) ActionTone.Default else ActionTone.Primary,
                    modifier = Modifier.testTag("delegation-return"),
                )
            }
        }
    }
}

@Composable
private fun ResultBlock(result: String, truncated: Boolean, key: String, ctx: RenderContext) {
    val lines = remember(result) { result.lines() }
    val long = lines.size > RESULT_PREVIEW_LINES || result.length > 900
    var all by rememberSaveable("$key:result") { mutableStateOf(false) }
    val shown = if (all || !long) result else lines.take(RESULT_PREVIEW_LINES).joinToString("\n").take(900).trimEnd() + "…"
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(SquircleShape(12.dp))
            .background(COUITheme.colorScheme.surface.copy(alpha = 0.7f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(stringResource(R.string.delegation_result), style = COUITheme.textStyles.footnote2, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurfaceVariantSummary)
        Spacer(Modifier.size(4.dp))
        SelectionContainer { MarkdownView(shown, onLinkClick = ctx.onLink) }
        if (long && !all) LinkButton(stringResource(R.string.render_show_all), { all = true })
        if (truncated) {
            Text(stringResource(R.string.delegation_truncated), style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/**
 * An answer returned from a delegated session (`user_message.data.delegationResult`): drawn as
 * what it is — the other agent's answer handed to this one — instead of a long message bubble.
 */
@Composable
fun DelegationResultBubble(r: DelegationResult, item: RenderItem, ctx: RenderContext) {
    val agent = Formatters.agentLabel(r.agent)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("delegation-result"), horizontalAlignment = Alignment.End) {
        ChatBubble {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AgentBadge(r.agent, size = 20.dp)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        stringResource(R.string.delegation_returned_title, agent),
                        style = COUITheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                r.task?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = COUITheme.textStyles.footnote1, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
                }
                val body = r.result?.takeIf { it.isNotBlank() }
                if (body != null) {
                    var all by rememberSaveable(item.key + ":returned") { mutableStateOf(false) }
                    val lines = remember(body) { body.lines() }
                    val long = lines.size > RESULT_PREVIEW_LINES || body.length > 900
                    MarkdownView(if (all || !long) body else lines.take(RESULT_PREVIEW_LINES).joinToString("\n").take(900).trimEnd() + "…", onLinkClick = ctx.onLink)
                    if (long && !all) {
                        Text(
                            stringResource(R.string.render_show_all),
                            style = COUITheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable(role = Role.Button) { all = true }.padding(vertical = 4.dp),
                        )
                    }
                }
            }
        }
        val time = io.github.tianli0.switchtether.ui.common.shortClock(item.event.ts)
        if (time.isNotEmpty()) {
            Text(time, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 3.dp, end = 4.dp))
        }
    }
}

/** Above the first message of a delegated session: where the task came from (opens that session). */
@Composable
fun DelegationOriginLine(origin: DelegationOrigin, ctx: RenderContext) {
    val open = ctx.onOpenSession
    Row(
        Modifier
            .padding(bottom = 3.dp)
            .clip(SquircleShape(10.dp))
            .then(if (open != null) Modifier.clickable(role = Role.Button) { open(origin.fromSessionId) } else Modifier)
            .heightIn(min = 28.dp)
            .padding(horizontal = 6.dp)
            .testTag("delegation-origin"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.SubAgent, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(4.dp))
        Text(stringResource(R.string.delegation_from_parent), style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.primary, maxLines = 1)
        if (open != null) Icon(AppIcons.ChevronRight, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(14.dp))
    }
}
