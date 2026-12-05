package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.CollapsibleRow
import io.github.tianli0.coui17.patterns.ExpandBody
import io.github.tianli0.coui17.patterns.TimelineCard
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.diff.DiffView
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.tianli0.switchtether.ui.sessions.GoalSummary

@Composable
internal fun CodexActivity(item: RenderItem, onDraft: ((String) -> Unit)? = null) {
    val d = item.event.data
    val subtype = d.str("subtype")
    when (subtype) {
        "goal", "goal_status" -> {
            val goal = d["goal"].obj()
            if (goal == null) ActivityNote(stringResource(if (subtype == "goal") R.string.goal_cleared else R.string.goal_none))
            else TimelineCard { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { GoalSummary(goal) } }
        }
        "voice_transcript" -> TimelineCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(if (d.str("role") == "user") R.string.cx_voice_user else R.string.cx_voice_codex),
                    style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary)
                Text(d.str("text").orEmpty(), style = COUITheme.textStyles.body2)
            }
        }
        "desktop_queue" -> io.github.tianli0.switchtether.ui.sessions.CodexQueueCard(d)
        "prediction" -> TimelineCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                ActivityNote(stringResource(R.string.cx_prediction))
                Text(d.str("text").orEmpty(), style = COUITheme.textStyles.body2)
                if (onDraft != null) io.github.tianli0.coui17.patterns.SmallButton(stringResource(R.string.cx_use_suggestion),
                    { onDraft(d.str("text").orEmpty()) })
            }
        }
        "realtime_state" -> {
            val parts = listOfNotNull(stringResource(if (d.bool("active") == true) R.string.cx_voice_start else R.string.cx_voice_end),
                d.str("version"), d.str("reason"), if (d.bool("negotiated") == true) stringResource(R.string.cx_voice_connected) else null,
                d.long("audioMs")?.takeIf { it > 0 }?.let { stringResource(R.string.cx_audio_seconds, it / 1000.0) })
            ActivityNote(parts.joinToString(" · "))
        }
        "host_activity" -> CodexHostActivity(d)
        "raw_output" -> {
            val more = d.long("images")?.takeIf { it > 0 }?.let { stringResource(R.string.cx_queue_media, it) }
            val lines = listOfNotNull(d.str("detail")?.takeIf(String::isNotBlank), more,
                if (d.bool("truncated") == true) stringResource(R.string.cx_truncated) else null).joinToString("\n")
            CodexDetails(stringResource(R.string.cx_tool_output, d.str("name").orEmpty()), lines)
        }
        "model_buffering" -> ActivityNote(stringResource(R.string.cx_buffering, d.str("model").orEmpty()))
        "model_verification" -> ActivityNote(stringResource(if (d.bool("verified") == true) R.string.cx_trusted_verification else R.string.cx_model_verification))
        "revert_refresh_failed" -> ActivityNote(stringResource(R.string.cx_revert_refresh_failed))
        "moderation" -> ActivityNote(stringResource(R.string.cx_moderation))
        "thread_state" -> {
            val v = d["value"].obj() ?: return
            val label = when (d.str("field")) {
                "attachment" -> if (v.str("operation") == "deleted") R.string.cx_attachment_deleted else R.string.cx_attachment_created
                "environment" -> if (v.bool("connected") == true) R.string.cx_env_connected else R.string.cx_env_disconnected
                "project" -> R.string.cx_project
                "section" -> R.string.cx_section
                "read_state" -> if (v.bool("unread") == true) R.string.cx_unread else R.string.cx_read
                "closed" -> R.string.cx_closed
                "archive" -> when (v.str("state")) {
                    "deleted" -> R.string.cx_deleted
                    "archived" -> R.string.cx_archived
                    else -> R.string.cx_unarchived
                }
                else -> return
            }
            ActivityNote(listOfNotNull(stringResource(label), v.str("type"), v.str("id"), d.str("target")).joinToString(" · "))
        }
        "auth_recovery" -> {
            val label = stringResource(if (d.str("status") == "completed") R.string.cx_auth_recovered else R.string.cx_auth_recovering, d.str("provider").orEmpty())
            ActivityNote(listOf(label, d.str("text").orEmpty()).filter(String::isNotBlank).joinToString("\n"))
        }
        "strict_review" -> ActivityNote(stringResource(R.string.cx_strict_review))
        "terminal_input" -> ActivityNote(stringResource(R.string.cx_terminal_input))
        "compacted" -> ActivityNote(stringResource(R.string.cx_compacted))
        "retry" -> ActivityNote(stringResource(R.string.cx_retry, d.str("text").orEmpty()))
        "auto_review", "hook_run", "turn_diff" -> {
            val diff = subtype == "turn_diff"
            val detail = d.str(if (diff) "diff" else "detail") ?: d.str("text").orEmpty()
            if (diff && detail.isBlank()) return
            val status = d.str("status").orEmpty()
            val statusLabel = when (status) {
                "running", "inProgress" -> stringResource(R.string.cx_running)
                "completed" -> stringResource(R.string.cx_completed)
                "failed" -> stringResource(R.string.cx_failed)
                "blocked" -> stringResource(R.string.cx_blocked)
                "stopped", "aborted" -> stringResource(R.string.cx_stopped)
                "timedOut" -> stringResource(R.string.cx_timed_out)
                "approved" -> stringResource(R.string.cx_approved)
                "denied" -> stringResource(R.string.cx_denied)
                else -> status
            }
            val title = when (subtype) {
                "turn_diff" -> stringResource(R.string.cx_turn_diff, d.long("additions") ?: 0, d.long("deletions") ?: 0)
                "hook_run" -> stringResource(R.string.cx_hook, d.str("name").orEmpty(), statusLabel)
                else -> stringResource(R.string.cx_auto_review, statusLabel)
            }
            if (detail.isBlank()) { ActivityNote(title); return }
            var open by rememberSaveable(item.key) { mutableStateOf(false) }
            TimelineCard(padding = 0.dp) {
                CollapsibleRow(if (diff) AppIcons.Edit else AppIcons.Terminal, title, open, { open = !open }, stringResource(R.string.render_toggle))
                ExpandBody(open) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        if (diff) {
                            val format = stringResource(R.string.render_show_more_lines)
                            DiffView(detail, showFileHeaders = true, showMoreLabel = { n -> format.format(n) })
                        } else Text(detail, style = COUITheme.textStyles.body2)
                        if (d.bool("truncated") == true) Text(stringResource(R.string.cx_truncated), style = COUITheme.textStyles.footnote2)
                    }
                }
            }
        }
        else -> SystemRow(item)
    }
}

@Composable
private fun ActivityNote(text: String) {
    Text(text, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
}
