@file:OptIn(io.github.suqi8.coui.kmp.core.ExperimentalCOUIApi::class)

package io.github.tianli0.switchtether.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.suqi8.coui.kmp.layout.AlertDialogStyle
import io.github.suqi8.coui.kmp.layout.AlertDialogButton
import io.github.suqi8.coui.kmp.window.WindowAlertDialog
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.command.CommandStatus

/**
 * COUI confirmation whose confirming action is a filled capsule: the accent, or red when it
 * [destructive]ly ends or deletes something (a red label alone read as text, not as the button).
 */
@Composable
fun ConfirmDialog(
    show: Boolean,
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelText: String = stringResource(R.string.action_cancel),
    destructive: Boolean = false,
    content: (@Composable () -> Unit)? = null,
) {
    WindowAlertDialog(
        show = show,
        onConfirm = onConfirm,
        onCancel = onDismiss,
        title = title,
        summary = message,
        confirmText = confirmText,
        cancelText = cancelText,
        style = AlertDialogStyle.Bottom,
        recommendedButton = AlertDialogButton.Positive,
        dangerButton = if (destructive) AlertDialogButton.Positive else null,
        filledDangerButton = true,
        content = content,
    )
}

/**
 * Explains a command that did not simply succeed (§5). Retry is offered only when allowed and only
 * runs on an explicit tap; "Check status" queries `GET /v1/commands/{id}`.
 */
@Composable
fun CommandPromptDialog(prompt: CommandPrompt?, onCheckStatus: () -> Unit, onRetry: () -> Unit, onDismiss: () -> Unit) {
    // Keep one resident WindowAlertDialog and remember the last non-null prompt so the exit
    // animation plays with the dialog's content intact instead of snapping away on dismiss.
    var lastPrompt by remember { mutableStateOf(prompt) }
    if (prompt != null) lastPrompt = prompt
    val shown = prompt ?: lastPrompt
    val title = shown?.let { p ->
        when (p.kind) {
            CommandPrompt.Kind.UNKNOWN -> stringResource(R.string.cmd_unknown_title, p.label)
            CommandPrompt.Kind.NOT_SENT -> stringResource(R.string.cmd_not_sent_title, p.label)
            CommandPrompt.Kind.IN_PROGRESS -> stringResource(R.string.cmd_in_progress_title, p.label)
            CommandPrompt.Kind.REJECTED -> stringResource(R.string.cmd_rejected_title, p.label)
            CommandPrompt.Kind.BLOCKED -> stringResource(R.string.cmd_blocked_title, p.label)
            CommandPrompt.Kind.STEP_UP_REQUIRED -> stringResource(R.string.cmd_step_up_title, p.label)
        }
    }
    val statusLine = shown?.status?.let { s ->
        when (s) {
            is CommandStatus.Succeeded -> stringResource(R.string.cmd_status_succeeded)
            is CommandStatus.Failed -> stringResource(R.string.cmd_status_failed)
            is CommandStatus.Pending -> stringResource(R.string.cmd_status_pending)
            is CommandStatus.Interrupted -> stringResource(R.string.cmd_status_interrupted)
            CommandStatus.NotFound -> stringResource(R.string.cmd_status_not_found)
            is CommandStatus.Unreachable -> stringResource(R.string.cmd_status_unreachable)
        }
    }
    val body = shown?.let { p ->
        buildString {
            append(
                when (p.kind) {
                    CommandPrompt.Kind.UNKNOWN -> stringResource(R.string.cmd_unknown_body)
                    CommandPrompt.Kind.NOT_SENT -> stringResource(R.string.cmd_not_sent_body)
                    CommandPrompt.Kind.IN_PROGRESS -> stringResource(R.string.cmd_in_progress_body)
                    CommandPrompt.Kind.REJECTED -> stringResource(R.string.cmd_rejected_body)
                    CommandPrompt.Kind.BLOCKED -> stringResource(R.string.cmd_blocked_body)
                    CommandPrompt.Kind.STEP_UP_REQUIRED -> stringResource(R.string.cmd_step_up_body)
                },
            )
            statusLine?.let { append("\n\n").append(it) }
            p.detail?.takeIf { it.isNotBlank() }?.let { append("\n\n").append(it) }
        }
    }
    val (confirmText, onConfirm) = when {
        shown == null -> stringResource(R.string.action_ok) to onDismiss
        shown.busy -> stringResource(R.string.cmd_checking) to {}
        shown.canCheckStatus -> stringResource(R.string.cmd_check_status) to onCheckStatus
        shown.retryId != null -> stringResource(R.string.action_retry) to onRetry
        else -> stringResource(R.string.action_ok) to onDismiss
    }
    WindowAlertDialog(
        show = prompt != null,
        onConfirm = onConfirm,
        onCancel = onDismiss,
        title = title,
        summary = body,
        confirmText = confirmText,
        cancelText = stringResource(R.string.action_close),
        style = AlertDialogStyle.Bottom,
        recommendedButton = AlertDialogButton.Positive,
    )
}
