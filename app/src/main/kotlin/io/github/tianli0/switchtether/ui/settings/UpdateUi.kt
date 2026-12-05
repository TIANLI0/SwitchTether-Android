package io.github.tianli0.switchtether.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.switchtether.ui.common.rememberLast
import io.github.tianli0.coui17.patterns.SheetButtons
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.update.ReleaseInfo
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.markdown.MarkdownView
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import io.github.tianli0.switchtether.update.UpdateState

/** One-line summary for the Settings row. */
@Composable
fun updateSummary(state: UpdateState, current: String): String = when (state) {
    // The version is the row right above it on About: say what the row does instead.
    UpdateState.Idle -> stringResource(R.string.update_idle)
    UpdateState.Checking -> stringResource(R.string.update_checking)
    is UpdateState.UpToDate -> stringResource(R.string.update_up_to_date, current)
    UpdateState.NoReleases -> stringResource(R.string.update_no_releases)
    is UpdateState.Available -> stringResource(R.string.update_available_body, state.release.version.toString())
    is UpdateState.Downloading -> stringResource(R.string.update_downloading)
    is UpdateState.Verifying -> stringResource(R.string.update_verifying)
    is UpdateState.NeedsInstallPermission, is UpdateState.ReadyToInstall -> stringResource(R.string.update_ready)
    is UpdateState.Installing -> stringResource(R.string.update_installing)
    is UpdateState.Failed -> failureText(state)
}

@Composable
private fun failureText(f: UpdateState.Failed): String = stringResource(
    when (f.reason) {
        UpdateState.Reason.NETWORK -> R.string.update_err_network
        UpdateState.Reason.NO_APK_ASSET -> R.string.update_err_no_apk
        UpdateState.Reason.NO_CHECKSUM -> R.string.update_err_no_checksum
        UpdateState.Reason.CHECKSUM_MISMATCH -> R.string.update_err_checksum
        UpdateState.Reason.SIGNATURE_MISMATCH -> R.string.update_err_signature
        UpdateState.Reason.NOT_AN_APK -> R.string.update_err_not_apk
        UpdateState.Reason.INSTALL_FAILED -> R.string.update_err_install
    },
)

internal fun UpdateState.release(): ReleaseInfo? = when (this) {
    is UpdateState.Available -> release
    is UpdateState.Downloading -> release
    is UpdateState.Verifying -> release
    is UpdateState.NeedsInstallPermission -> release
    is UpdateState.ReadyToInstall -> release
    is UpdateState.Installing -> release
    is UpdateState.Failed -> release
    else -> null
}

/**
 * The "new version" sheet: release notes (Markdown), download progress, the two checks, and the
 * install / grant-permission actions. Never offers installing an APK that failed a check.
 */
@Composable
fun UpdateSheet(
    show: Boolean,
    state: UpdateState,
    onDownload: (ReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onRetry: (ReleaseInfo) -> Unit,
    onGrant: () -> Unit,
    onDismiss: () -> Unit,
) {
    val visible = show && state.release() != null
    val displayedState = rememberLast(state.takeIf { visible }) ?: state
    val release = displayedState.release()
    PanelSheet(
        show = visible,
        title = release?.let { stringResource(R.string.update_sheet_title, it.version.toString()) },
        onDismissRequest = onDismiss,
    ) {
        val r = release ?: return@PanelSheet
        val dev = LocalDevColors.current
        val (label, action) = when (displayedState) {
            is UpdateState.Available -> stringResource(R.string.update_download) to { onDownload(r) }
            is UpdateState.Downloading -> stringResource(R.string.action_cancel) to onCancelDownload
            is UpdateState.ReadyToInstall -> stringResource(R.string.update_install) to onInstall
            is UpdateState.NeedsInstallPermission -> stringResource(R.string.update_grant) to onGrant
            is UpdateState.Failed -> if (displayedState.reason == UpdateState.Reason.NETWORK || displayedState.reason == UpdateState.Reason.INSTALL_FAILED) {
                stringResource(R.string.update_retry) to { onRetry(r) }
            } else {
                null to null
            }
            else -> null to null
        }
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = PageDefaults.TextGutter).padding(bottom = 12.dp),
            ) {
                val chinese = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "zh"
                val notes = remember(r.notes, chinese) { io.github.tianli0.switchtether.update.ReleaseNotes.forDisplay(r.notes, chinese) }
                MarkdownView(notes.ifBlank { stringResource(R.string.update_no_notes) })
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = PageDefaults.TextGutter),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (displayedState) {
                    is UpdateState.Downloading -> {
                        if (displayedState.done > 0L && displayedState.total > 0L) {
                            LinearProgressIndicator(
                                progress = androidx.compose.animation.core.animateFloatAsState(
                                    (displayedState.done.toFloat() / displayedState.total).coerceIn(0f, 1f),
                                    label = "download",
                                ).value,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                stringResource(R.string.update_progress, Formatters.bytes(displayedState.done), Formatters.bytes(displayedState.total)),
                                style = COUITheme.textStyles.body2,
                                color = COUITheme.colorScheme.onSurface,
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RotatingProgressIndicator(color = COUITheme.colorScheme.primary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp)
                                Spacer(Modifier.size(10.dp))
                                Text(stringResource(R.string.update_downloading), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                            }
                        }
                    }
                    is UpdateState.Verifying -> Row(verticalAlignment = Alignment.CenterVertically) {
                        RotatingProgressIndicator(color = COUITheme.colorScheme.primary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text(stringResource(R.string.update_verifying), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                    }
                    is UpdateState.Installing -> Row(verticalAlignment = Alignment.CenterVertically) {
                        RotatingProgressIndicator(color = COUITheme.colorScheme.primary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text(stringResource(R.string.update_installing), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                    }
                    is UpdateState.Failed -> {
                        Text(failureText(displayedState), style = COUITheme.textStyles.body2, fontWeight = FontWeight.Medium, color = dev.danger)
                        displayedState.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                            Text(detail, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    is UpdateState.NeedsInstallPermission -> Text(stringResource(R.string.update_grant_hint), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                    else -> Unit
                }
            }
            if (label != null && action != null) {
                SheetButtons(primary = DialogButtonBarAction(text = label, onClick = action), modifier = Modifier.testTag("update-action"))
            } else {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/**
 * Hosts the update sheet for whichever window is currently resumed (MainActivity or PageActivity):
 * opened from Settings → About → 检查更新 or from the "new version" notification; re-checks the
 * install permission on resume and launches PackageInstaller's user-confirmation intent from the
 * foreground Activity (avoiding Android 14+ background-activity-launch blocks).
 */
@Composable
fun UpdateHost() {
    val container = io.github.tianli0.switchtether.ui.appContainer()
    val updates = container.updates
    val state by updates.state.collectAsStateWithLifecycle()
    val show by container.showUpdateRequest.collectAsStateWithLifecycle()
    val confirm by updates.confirmIntent.collectAsStateWithLifecycle()
    var windowResumed by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LifecycleResumeEffect(Unit) {
        windowResumed = true
        updates.refreshPermission()
        onPauseOrDispose { windowResumed = false }
    }
    LaunchedEffect(show, windowResumed) {
        if (show && windowResumed && state.release() == null) {
            val r = updates.check()
            if (r !is UpdateState.Available) container.showUpdateRequest.value = false
        }
    }
    LaunchedEffect(confirm, windowResumed) {
        if (confirm != null && windowResumed) {
            val intent = updates.consumeConfirmIntent() ?: return@LaunchedEffect
            runCatching { context.startActivity(intent) }.onFailure { err ->
                updates.onInstallResult(
                    android.content.pm.PackageInstaller.STATUS_FAILURE,
                    err.message ?: err.javaClass.simpleName,
                )
            }
        }
    }
    UpdateSheet(
        show = show && windowResumed,
        state = state,
        onDownload = { r -> updates.startDownload(r) },
        onCancelDownload = { updates.cancelDownload() },
        onInstall = {
            val s = updates.state.value
            if (s is UpdateState.ReadyToInstall) updates.install(s.release, s.apk)
        },
        onRetry = { r -> updates.retry(r) },
        onGrant = { runCatching { context.startActivity(updates.installPermissionIntent()) } },
        onDismiss = { container.showUpdateRequest.value = false },
    )
}
