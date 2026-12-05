package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.ui.icons.CategoryRowIcon
import io.github.tianli0.switchtether.ui.icons.RowCategory

import io.github.suqi8.coui.kmp.basic.AppBarBlurOverlay
import io.github.tianli0.coui17.patterns.glassSurface
import io.github.tianli0.coui17.patterns.LocalGlassBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.ui.graphics.Color
import io.github.tianli0.coui17.patterns.shimmer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.CompositionLocalProvider
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.tianli0.coui17.patterns.SheetButtons
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.SmallButton
import io.github.tianli0.coui17.patterns.LinkButton

import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.tianli0.switchtether.ui.files.trackLightboxOrigin

import androidx.compose.foundation.background
import io.github.suqi8.coui.kmp.squircle.squircleClip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import io.github.tianli0.switchtether.remote.protocol.arr
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.double
import io.github.tianli0.coui17.patterns.StatFigure
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import io.github.tianli0.switchtether.ui.keys.chord
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.TopTips
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.Capability
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.SessionDetail
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.appContainer
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.switchtether.ui.common.CommandPromptDialog
import io.github.tianli0.switchtether.ui.common.ConfirmDialog
import io.github.tianli0.switchtether.ui.common.ConnectionBanner
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.Page
import io.github.tianli0.coui17.patterns.ToolbarIcon
import io.github.tianli0.switchtether.ui.common.capStatusLabel
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.ui.common.controlColor
import io.github.tianli0.switchtether.ui.common.controlLabel
import io.github.tianli0.switchtether.ui.common.originLabel
import io.github.tianli0.coui17.patterns.pageContainerColor
import io.github.tianli0.switchtether.ui.common.relativeTime
import io.github.tianli0.switchtether.ui.common.sessionStatusColor
import io.github.tianli0.switchtether.ui.common.title
import io.github.tianli0.switchtether.ui.common.waitingLabel
import io.github.tianli0.coui17.patterns.CollapsibleRow
import io.github.tianli0.coui17.patterns.ErrorState
import io.github.tianli0.coui17.patterns.InfoChip
import io.github.tianli0.coui17.patterns.InputPillState
import io.github.tianli0.coui17.patterns.LoadingState
import io.github.tianli0.coui17.patterns.RoundIconButton
import io.github.tianli0.coui17.patterns.SegmentPosition
import io.github.tianli0.coui17.patterns.StatusDot
import io.github.tianli0.coui17.patterns.StatusPill
import io.github.tianli0.coui17.patterns.segment
import io.github.tianli0.switchtether.ui.containerViewModel
import io.github.tianli0.switchtether.ui.sessions.render.AgentEventRegistry
import io.github.tianli0.switchtether.ui.sessions.render.RenderContext
import io.github.tianli0.switchtether.ui.sessions.render.statusStateLabel
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull


@Composable
internal fun requestTypeLabel(item: RenderItem): String =
    stringResource(if (item.event.kind == EventKinds.QUESTION) R.string.waiting_for_answer else R.string.waiting_for_approval)

/** Pick a card by its question or requested operation. Decisions stay with the full context in the conversation. */
@Composable
internal fun PendingRequestsSheet(show: Boolean, requests: List<RenderItem>, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    PanelSheet(show = show, title = stringResource(R.string.pending_requests), onDismissRequest = onDismiss, imePadding = false) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            GroupCard {
                requests.forEachIndexed { index, item ->
                    val data = item.event.data
                    val type = requestTypeLabel(item)
                    val preview = if (item.event.kind == EventKinds.QUESTION) {
                        data["questions"].arr()?.firstOrNull()?.obj()?.str("question") ?: data.str("message")
                    } else {
                        data.str("title") ?: data.str("toolName") ?: data.str("command")
                    }?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
                    BasicComponent(
                        title = preview ?: type,
                        titleMaxLines = 2,
                        summary = type.takeIf { preview != null },
                        endActions = { Icon(AppIcons.ChevronRight, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(16.dp)) },
                        cardListPosition = cardListPositionOf(index, requests.size),
                        modifier = Modifier.testTag("pending-request-${item.key}"),
                        onClick = { onSelect(item.key) },
                    )
                }
            }
        }
    }
}

/** Bottom sheet with everything about the session that does not fit the chip row. */
@Composable
internal fun SessionInfoSheet(
    show: Boolean,
    detail: SessionDetail?,
    activity: String?,
    onDismiss: () -> Unit,
    onEndSession: (() -> Unit)? = null,
    statusText: String,
    replyNote: String?,
    /** Cost (or tokens) of the loaded turns; null = no turn reported usage. */
    costLabel: String? = null,
    onOpenCost: () -> Unit = {},
) {
    PanelSheet(show = show, title = stringResource(R.string.session_info), onDismissRequest = onDismiss, imePadding = false) {
        val d = detail ?: return@PanelSheet
        val s = d.summary
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            val rows = listOfNotNull(
                stringResource(R.string.session_info_agent) to Formatters.agentLabel(s.agent),
                s.model?.let { stringResource(R.string.session_info_model) to it },
                stringResource(R.string.session_info_status) to statusText,
                activity?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.session_info_activity) to it },
                stringResource(R.string.session_info_control) to listOfNotNull(controlLabel(s.controlLevel), replyNote).joinToString("\n"),
                stringResource(R.string.session_info_origin) to (if (s.isAttached) io.github.tianli0.switchtether.ui.common.attachedLabel(s) else originLabel(s.origin, s.managed)),
                s.project?.let { stringResource(R.string.session_info_project) to it },
                s.gitBranch?.let { stringResource(R.string.session_info_branch) to it },
                s.cwd?.let { stringResource(R.string.session_info_cwd) to it },
                stringResource(R.string.session_info_last_active) to relativeTime(s.lastActiveAtMs),
            )
            // "claude:<uuid>" is only the agent's own id with a prefix: show that id once, copyable.
            val sessionId = s.nativeId.takeIf { it.isNotBlank() && (s.id == it || s.id.endsWith(":$it")) } ?: s.id
            val copyLabel = stringResource(R.string.action_copy)
            GroupCard {
                rows.forEachIndexed { i, (k, v) -> BasicComponent(title = k, summary = v, cardListPosition = cardListPositionOf(i, rows.size + 1)) }
                BasicComponent(
                    title = stringResource(R.string.session_info_id),
                    summary = sessionId,
                    endActions = { io.github.tianli0.switchtether.ui.code.CopyButton(sessionId, copyLabel) },
                    cardListPosition = cardListPositionOf(rows.size, rows.size + 1),
                )
            }
            // Cost of the loaded turns (it used to be a capsule over the conversation).
            costLabel?.let { label ->
                Spacer(Modifier.size(8.dp))
                GroupCard {
                    io.github.suqi8.coui.kmp.preference.ArrowPreference(
                        title = stringResource(R.string.session_info_cost),
                        summary = label,
                        startAction = { CategoryRowIcon(RowCategory.Usage) },
                        onClick = onOpenCost,
                        cardListPosition = io.github.suqi8.coui.kmp.basic.CardListPosition.Full,
                        modifier = Modifier.testTag("info-cost"),
                    )
                }
            }
            // Only for a live session SwitchTether started: its process is ours to end.
            if (onEndSession != null) {
                val endLabel = stringResource(R.string.session_end)
                Spacer(Modifier.size(8.dp))
                GroupCard {
                    BasicComponent(
                        title = endLabel,
                        summary = stringResource(R.string.session_end_summary),
                        endActions = { SmallButton(endLabel, onEndSession, tone = ActionTone.Danger, modifier = Modifier.testTag("info-end-session")) },
                        cardListPosition = io.github.suqi8.coui.kmp.basic.CardListPosition.Full,
                    )
                }
            }
        }
    }
}

/** Confirm sheet for "continue on phone" (fork into a managed session with the same context). */
@Composable
internal fun ContinueSheet(show: Boolean, agentLabel: String, originalBusy: Boolean, canFork: Boolean, enabled: Boolean, busy: Boolean, onConfirm: (fork: Boolean) -> Unit, onDismiss: () -> Unit) {
    PanelSheet(show = show, title = stringResource(R.string.continue_title), onDismissRequest = onDismiss, imePadding = false) {
        // Scrolls so the continue / fork buttons stay reachable in landscape or with large text.
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(horizontal = PageDefaults.TextGutter).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    stringResource(R.string.continue_point_context, agentLabel),
                    stringResource(R.string.continue_point_window),
                ).forEach { line ->
                    Row(verticalAlignment = Alignment.Top) {
                        StatusDot(COUITheme.colorScheme.primary, Modifier.padding(top = 7.dp), size = 6.dp)
                        Spacer(Modifier.size(10.dp))
                        Text(line, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                    }
                }
                if (originalBusy) {
                    Text(stringResource(R.string.continue_busy), style = COUITheme.textStyles.footnote1, color = LocalDevColors.current.warn, fontWeight = FontWeight.Medium)
                }
            }
            // Resuming the same conversation is the normal path (filled); a copy is the exception.
            val usable = enabled && !originalBusy && !busy
            SheetButtons(
                primary = DialogButtonBarAction(
                    text = stringResource(if (busy) R.string.state_loading else R.string.continue_confirm),
                    enabled = usable,
                    onClick = { onConfirm(false) },
                ),
                secondary = if (canFork) DialogButtonBarAction(text = stringResource(R.string.continue_fork), enabled = usable, onClick = { onConfirm(true) }) else null,
                modifier = Modifier.testTag("continue-actions"),
            )
        }
    }
}

/** Dialog confirming one approval decision, showing what is being approved. */
@Composable
internal fun ApprovalSheet(
    pending: Triple<String, String, String>?,
    request: io.github.tianli0.switchtether.remote.protocol.AgentEvent?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dev = LocalDevColors.current
    // Hide the keyboard first so the dialog is not pushed over the approval card.
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(pending) {
        if (pending != null) {
            focus.clearFocus()
            keyboard?.hide()
        }
    }
    val decision = pending?.second.orEmpty()
    val danger = decision == "deny" || decision == "abort"
    ConfirmDialog(
        show = pending != null,
        title = stringResource(R.string.approval_confirm_title),
        message = stringResource(R.string.approval_confirm_body, pending?.third.orEmpty()),
        confirmText = pending?.third.orEmpty(),
        cancelText = stringResource(R.string.action_cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    ) {
        val d = request?.data
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            d?.str("title")?.let { Text(it, style = COUITheme.textStyles.body1, color = if (danger) dev.danger else COUITheme.colorScheme.onSurface) }
            d?.str("toolName")?.let { Text(stringResource(R.string.render_tool, it), style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary) }
            d?.str("command")?.let { io.github.tianli0.switchtether.ui.code.CodeBlockView(it, "bash", maxLines = 8) }
        }
    }
}

@Composable
internal fun ImageViewerDialog(
    preview: io.github.tianli0.switchtether.ui.sessions.render.ImagePreview,
    onLoadBytes: suspend (String) -> ByteArray?,
    onDismiss: () -> Unit,
) {
    // The lightbox (ui/files/ImageLightbox.kt): zoom, swipe through the message's pictures, pull down to close.
    val images = remember(preview) {
        val all = preview.gallery.ifEmpty { listOf(preview) }
        all.map { p ->
            io.github.tianli0.switchtether.ui.files.LightboxImage(
                name = p.path?.let(io.github.tianli0.switchtether.files.FileTypes::fileName)?.takeIf { it.isNotBlank() }
                    ?: p.alt?.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') && it.contains('.') }
                    ?: io.github.tianli0.switchtether.ui.files.imageNameFor(p.bytes),
                bytes = if (p.path != null && p.path == preview.path) preview.bytes ?: p.bytes else p.bytes,
                path = p.path,
                origin = p.origin,
            )
        }
    }
    io.github.tianli0.switchtether.ui.files.ImageLightbox(images, startIndex = if (preview.gallery.isEmpty()) 0 else preview.index, onDismiss = onDismiss, loadBytes = onLoadBytes)
}

/**
 * Fades the capsules out over the last 24dp on a side that can still scroll, so a row cut by the
 * screen edge reads as "more this way" instead of a capsule sliced in half. Only the capsules'
 * own alpha changes; no material is added behind them.
 */
internal fun Modifier.edgeFade(scroll: androidx.compose.foundation.ScrollState): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = 24.dp.toPx().coerceAtMost(size.width / 2)
            if (scroll.value > 0) {
                drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = w),
                    size = androidx.compose.ui.geometry.Size(w, size.height),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
            if (scroll.value < scroll.maxValue) {
                drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - w, endX = size.width),
                    topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f),
                    size = androidx.compose.ui.geometry.Size(w, size.height),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
        }

