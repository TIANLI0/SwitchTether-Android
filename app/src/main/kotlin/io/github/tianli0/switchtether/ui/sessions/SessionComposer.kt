package io.github.tianli0.switchtether.ui.sessions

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


@Suppress("UnusedParameter")
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun Composer(
    state: SessionDetailState,
    busy: String?,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    onInterrupt: () -> Unit,
    onContinue: () -> Unit,
    onPickImage: () -> Unit = {},
    onRemoveImage: (Int) -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onModelClick: () -> Unit = {},
    onPermissionClick: (() -> Unit)? = null,
    permissionMenu: @Composable () -> Unit = {},
    onViewImage: (io.github.tianli0.switchtether.ui.sessions.render.ImagePreview) -> Unit = {},
    onSlashCommand: ((SlashEntry) -> Unit)? = null,
    onSlashPanelHeight: (Int) -> Unit = {},
    delegation: DelegationActions? = null,
    onMentionPanelHeight: (Int) -> Unit = {},
    onPickFileMention: ((FileMentionSuggestion) -> Unit)? = null,
    onFilePanelHeight: (Int) -> Unit = {},
    onIntake: ((DropPayload, Boolean) -> Unit)? = null,
    onDropHover: (Boolean) -> Unit = {},
    draftFlow: kotlinx.coroutines.flow.StateFlow<String>? = null,
    onGoalClick: (() -> Unit)? = null,
    onGoalCommand: ((String) -> Unit)? = null,
) {
    val draft = draftFlow?.collectAsStateWithLifecycle()?.value ?: state.draft
    val s = state.detail.valueOrNull?.summary
    val sessionBusy = s?.isLive == true && s.status == "busy"
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
    ) {
        // Full control (managed, or the user's own process attached via the wrapper) keeps the normal
        // composer; only observe/history sessions get the read-only bar.
        val blocked = state.online && !state.detailFromCache && !state.canSend && state.detail is Loadable.Ready &&
            s?.controlLevel != io.github.tianli0.switchtether.remote.protocol.ControlLevel.FULL
        if (blocked) {
            ComposerDeck(
                goal = state.codexGoal,
                plan = state.dockedPlan,
                visible = true,
                sessionBusy = sessionBusy,
                canControlGoal = false,
                onOpenGoal = { onGoalClick?.invoke() },
                onGoalCommand = {},
            )
            // Read-only: say so plainly instead of showing a dead input field.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).glassSurface(SquircleShape(22.dp)).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Lock, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(if (s != null && !s.managed && s.origin != "managed") R.string.composer_readonly else R.string.composer_send_unavailable),
                    style = COUITheme.textStyles.body2,
                    color = COUITheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.canOfferContinue) {
                    // COUI tinted text button (theme-coloured label on a light theme wash): an action
                    // inside the bar, not a second primary button competing with the page.
                    SmallButton(
                        text = stringResource(R.string.continue_action),
                        onClick = onContinue,
                        tone = ActionTone.Primary,
                        modifier = Modifier.padding(end = 6.dp).testTag("continue"),
                    )
                }
            }
            return@Column
        }
        val offlineNoteText = stringResource(
            when {
                state.canQueue -> R.string.composer_queue_hint
                state.snapshotAtMs != null -> R.string.composer_offline_snapshot
                else -> R.string.composer_offline
            },
        )
        io.github.tianli0.switchtether.ui.common.NoticeVisibility(!state.online, anchor = Alignment.Bottom) {
            ComposerNote(offlineNoteText, LocalDevColors.current.warn)
        }
        val shownImages = io.github.tianli0.switchtether.ui.common.rememberLast(state.attachedImages.takeIf { it.isNotEmpty() }).orEmpty()
        io.github.tianli0.switchtether.ui.common.NoticeVisibility(state.attachedImages.isNotEmpty(), anchor = Alignment.Bottom) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                shownImages.forEachIndexed { idx, img ->
                    val bytes = remember(img.dataBase64) {
                        runCatching { android.util.Base64.decode(img.dataBase64, android.util.Base64.DEFAULT) }.getOrNull()
                    }
                    val thumb = io.github.tianli0.switchtether.ui.common.rememberThumbnail(bytes, 56.dp).value
                    Box(Modifier.size(56.dp)) {
                        if (thumb is io.github.tianli0.switchtether.ui.common.Thumb.Ready) {
                            androidx.compose.foundation.Image(
                                bitmap = thumb.bitmap,
                                contentDescription = img.name ?: stringResource(R.string.render_image_preview),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(SquircleShape(8.dp)),
                            )
                        }
                        // A 20dp mark in a 36dp touch area (the thumbnail's top-end corner).
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(36.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) { onRemoveImage(idx) },
                            contentAlignment = Alignment.TopEnd,
                        ) {
                            Box(
                                Modifier.size(20.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(COUITheme.colorScheme.surface.copy(alpha = 0.85f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(AppIcons.Delete, contentDescription = stringResource(R.string.attach_remove), tint = COUITheme.colorScheme.onSurface, modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }
            }
        }
        val shownAttachments = io.github.tianli0.switchtether.ui.common.rememberLast(state.draftAttachments.takeIf { it.isNotEmpty() }).orEmpty()
        io.github.tianli0.switchtether.ui.common.NoticeVisibility(state.draftAttachments.isNotEmpty(), anchor = Alignment.Bottom) {
            // Photos as thumbnails (tap to look at the whole picture), other files as chips.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                shownAttachments.forEach { a ->
                    if (a.isImage && a.localUri != null) {
                        DraftImageTile(a, onRemove = { onRemoveAttachment(a.localId) }, onPreview = onViewImage)
                    } else {
                        DraftAttachmentChip(a, onRemove = { onRemoveAttachment(a.localId) })
                    }
                }
            }
        }
        val showPermission = state.hasPermissionModes && onPermissionClick != null
        val showModel = s != null && (state.canChangeModel || showPermission || ((!state.online || state.detailFromCache) && (s.model != null || s.effort != null || state.modelOptions != null)))
        val showInterrupt = state.canInterrupt && s != null && s.isLive && s.status != "idle"
        io.github.tianli0.switchtether.ui.common.NoticeVisibility(state.resumesOnSend && !showModel && !showInterrupt, anchor = Alignment.Bottom) {
            ComposerNote(stringResource(R.string.composer_resume_hint), COUITheme.colorScheme.onSurfaceSecondary)
        }
        // Slash commands matching the "/…" being typed, directly above the card.
        val slashSuggestions = if (onSlashCommand != null) {
            remember(draft, state.desktopSlashCommands, state.detail, state.connection) {
                state.slashSuggestionsFor(draft)
            }
        } else {
            emptyList()
        }
        if (onSlashCommand != null) {
            SlashSuggestionPanel(slashSuggestions, onSlashCommand, Modifier.onSizeChanged { onSlashPanelHeight(it.height) })
        }
        // "@…": the agents a task can be handed to; once picked, the chip says where the next send goes.
        val target = state.delegateTarget
        val mentions = if (delegation != null) {
            remember(draft, state.delegationAgents, target, state.canDelegate) { state.mentionSuggestionsFor(draft) }
        } else {
            emptyList()
        }
        if (delegation != null) {
            MentionSuggestionPanel(mentions, delegation.onPickAgent, Modifier.onSizeChanged { onMentionPanelHeight(it.height) })
            val shownTarget = io.github.tianli0.switchtether.ui.common.rememberLast(target)
            io.github.tianli0.switchtether.ui.common.NoticeVisibility(target != null, anchor = Alignment.Bottom) {
                shownTarget?.let { DelegateTargetBar(it, delegation.onEdit, delegation.onClear, sending = state.delegating) }
            }
        }
        // "#…" / mid-message "@…": project files in the session's working directory.
        val filePanelOpen = onPickFileMention != null && mentions.isEmpty() && (state.fileSuggestions.isNotEmpty() || state.fileSuggestionsLoading)
        if (onPickFileMention != null && mentions.isEmpty()) {
            FileSuggestionPanel(
                suggestions = state.fileSuggestions,
                loading = state.fileSuggestionsLoading,
                onPick = onPickFileMention,
                modifier = Modifier.onSizeChanged { onFilePanelHeight(it.height) },
            )
        } else {
            LaunchedEffect(Unit) { onFilePanelHeight(0) }
        }
        val anyPanelOpen = slashSuggestions.isNotEmpty() || mentions.isNotEmpty() || filePanelOpen
        ComposerDeck(
            goal = state.codexGoal,
            plan = state.dockedPlan,
            visible = !anyPanelOpen,
            sessionBusy = sessionBusy,
            canControlGoal = state.canSend && onGoalCommand != null,
            onOpenGoal = { onGoalClick?.invoke() },
            onGoalCommand = { onGoalCommand?.invoke(it) },
        )
        val delegating = target != null && delegation != null
        // One floating card, as ColorOS 17 groups a floating toolbar: the field, and under it the
        // keys that act on it (attach, run settings, stop, send) in a single row.
        // Files are uploaded right away, so attaching needs the connection (sending can still queue).
        val supportsAttachments = (state.canSend || state.canQueue) && s?.terminalId == null
        val sendEnabled = if (delegating) {
            !state.delegating && state.canDelegate && draft.isNotBlank() && state.attachedImages.isEmpty() && state.draftAttachments.all { it.ready }
        } else {
            (state.canSend || state.canQueue) &&
                (draft.isNotBlank() || state.attachedImages.isNotEmpty() || state.draftAttachments.isNotEmpty()) &&
                state.draftAttachments.all { it.ready }
        }
        val receiver = remember(onIntake) {
            onIntake?.let { intake -> composerContentListener(onHover = onDropHover, onFiles = { intake(it, true) }) }
        }
        val stopLabel = stringResource(R.string.session_interrupt)
        ComposerCard(
            value = draft,
            onValueChange = onDraft,
            placeholder = when {
                delegating -> stringResource(R.string.delegate_hint, Formatters.agentLabel(target!!.agent))
                state.canSend || state.canQueue -> stringResource(R.string.composer_hint)
                state.online && state.detailFromCache -> stringResource(R.string.state_loading)
                state.online -> stringResource(R.string.composer_send_unavailable)
                else -> stringResource(R.string.composer_draft_hint)
            },
            sendLabel = stringResource(if (delegating) R.string.delegate_send else R.string.session_send),
            sendIcon = AppIcons.Send,
            onSend = onSend,
            // Sending never blocks the field: the bubble shows the message's own progress.
            state = InputPillState(
                enabled = state.canSend || state.canQueue,
                sendEnabled = sendEnabled,
                // Sending never blocks the field; a delegation in flight shows on its chip (the
                // words sweep) and the key takes no second tap.
                busy = false,
            ),
            // Hardware keyboard: Ctrl+Enter sends; Enter and Shift+Enter stay a new line (§35).
            fieldModifier = Modifier.testTag("composer").onPreviewKeyEvent { ev ->
                if (ev.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (io.github.tianli0.switchtether.ui.keys.KeyShortcuts.composer(ev.chord()) != io.github.tianli0.switchtether.ui.keys.ShortcutAction.SEND) return@onPreviewKeyEvent false
                if (sendEnabled) onSend()
                true
            },
            sendModifier = Modifier.testTag("send"),
            receiveContent = receiver,
            stop = if (showInterrupt) remember(onInterrupt, stopLabel) { StopKey(stopLabel, onInterrupt, Modifier.testTag("interrupt")) } else null,
            // Model and effort as plain text beside send, one tap from the picker (as Codex's
            // composer does): no capsule, icon or chevron to crowd the row.
            model = if (showModel && s != null) {
                {
                    ChipVisibility(!delegating) {
                        val model = s.model?.takeIf { it.isNotBlank() && it != "default" }?.let(::shortModelName) ?: stringResource(R.string.model_default)
                        val effort = s.effort?.takeIf { it.isNotBlank() && it != "default" }?.let { effortLabel(it) }
                        val described = listOfNotNull(model, effort?.let { stringResource(R.string.effort_short, it) }).joinToString(" · ")
                        ComposerToolChip(onClick = onModelClick, modifier = Modifier.testTag("model-chip").semantics(mergeDescendants = true) { contentDescription = described }) {
                            Text(
                                listOfNotNull(model, effort).joinToString(" "),
                                style = COUITheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = COUITheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else null,
        ) {
            if (supportsAttachments) {
                val canAttach = state.online && state.draftAttachments.size < MAX_ATTACHMENTS
                ComposerToolKey(
                    label = stringResource(R.string.composer_attach),
                    onClick = onPickImage,
                    enabled = canAttach,
                    modifier = Modifier.testTag("attach"),
                ) {
                    Icon(AppIcons.Add, contentDescription = null, tint = COUITheme.colorScheme.onSurface.copy(alpha = if (canAttach) 1f else 0.4f), modifier = Modifier.size(22.dp))
                }
            }
            // The permission mode as one bare icon (one per mode, the menu shows the same ones);
            // a mode that skips every approval shows the warning sign in the warning colour.
            val mode = state.detail.valueOrNull?.permissionMode
            ChipVisibility(s != null && !delegating && (showPermission || (mode != null && mode != "default"))) {
                if (s != null) {
                    val dangerous = mode != null && isDangerousPermissionMode(mode, state.permissionModes)
                    ComposerToolKey(
                        label = stringResource(R.string.composer_permission_mode, permissionModeLabel(mode, s.agent)),
                        onClick = onPermissionClick ?: onModelClick,
                        modifier = Modifier.testTag("permission-key"),
                    ) {
                        Icon(
                            permissionModeIcon(mode, dangerous),
                            contentDescription = null,
                            tint = if (dangerous) LocalDevColors.current.warn else COUITheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(22.dp),
                        )
                        Box(Modifier.matchParentSize()) { permissionMenu() }
                    }
                }
            }
        }
    }
}

/** A line the composer says about itself (offline, resumes on send): a small glass capsule over the conversation. */
@Composable
private fun ComposerNote(text: String, color: Color) {
    Box(Modifier.padding(bottom = 8.dp).glassSurface(SquircleShape(16.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(text, style = COUITheme.textStyles.footnote2, color = color)
    }
}

/** Photos or any file: both go to the computer and reach the agent as file paths. */
@Composable
internal fun AttachSheet(show: Boolean, onImages: () -> Unit, onFiles: () -> Unit, onDismiss: () -> Unit) {
    PanelSheet(show = show, title = stringResource(R.string.composer_attach), onDismissRequest = onDismiss, imePadding = false) {
        GroupCard {
            BasicComponent(
                title = stringResource(R.string.attach_photos),
                startAction = { Icon(AppIcons.Image, contentDescription = null, tint = COUITheme.colorScheme.onSurface, modifier = Modifier.size(22.dp)) },
                onClick = onImages,
                cardListPosition = io.github.suqi8.coui.kmp.basic.CardListPosition.Head,
            )
            BasicComponent(
                title = stringResource(R.string.attach_files),
                startAction = { Icon(AppIcons.File, contentDescription = null, tint = COUITheme.colorScheme.onSurface, modifier = Modifier.size(22.dp)) },
                onClick = onFiles,
                cardListPosition = io.github.suqi8.coui.kmp.basic.CardListPosition.Tail,
            )
        }
    }
}

/**
 * A picked photo in the composer: its thumbnail (decoded small from the phone's copy), the upload
 * progress or failure on top, a remove button, and a tap that shows the whole picture.
 */
@Composable
internal fun DraftImageTile(a: DraftAttachment, onRemove: (() -> Unit)? = null, onPreview: (io.github.tianli0.switchtether.ui.sessions.render.ImagePreview) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val dev = LocalDevColors.current
    val uri = a.localUri ?: return
    val thumb by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { decodeThumbnail(context, android.net.Uri.parse(uri), 256) }
    }
    val scope = rememberCoroutineScope()
    val origin = remember(uri) { io.github.tianli0.switchtether.ui.files.ImageOrigin() }
    origin.thumbnail = thumb
    Box(
        Modifier.size(64.dp).trackLightboxOrigin(origin, 12.dp)
            .clip(SquircleShape(12.dp)).background(COUITheme.colorScheme.surfaceContainer)
            .clickable(role = androidx.compose.ui.semantics.Role.Image, onClickLabel = stringResource(R.string.render_image_preview)) {
                scope.launch {
                    val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { it.readBytes() }
                        }.getOrNull()
                    }
                    if (bytes != null) onPreview(io.github.tianli0.switchtether.ui.sessions.render.ImagePreview(alt = a.name, bytes = bytes, origin = origin))
                }
            }
            .testTag("draft-image"),
        contentAlignment = Alignment.Center,
    ) {
        thumb?.let {
            androidx.compose.foundation.Image(
                bitmap = it,
                contentDescription = a.name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } ?: Icon(AppIcons.Image, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(22.dp))
        when {
            a.failure != null -> Box(Modifier.fillMaxSize().background(dev.danger.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(AppIcons.Info, contentDescription = stringResource(R.string.attach_failed), tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(20.dp))
            }
            a.uploading -> Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                RotatingProgressIndicator(color = androidx.compose.ui.graphics.Color.White, size = 20.dp, ringDiameter = 16.dp, strokeWidth = 2.dp)
            }
        }
        // A 20dp mark in a 36dp touch area (the thumbnail's top-end corner).
        if (onRemove != null) Box(
            Modifier.align(Alignment.TopEnd).size(36.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onRemove),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                Modifier.padding(3.dp).size(20.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Close, contentDescription = stringResource(R.string.attach_remove), tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(11.dp))
            }
        }
    }
}

/** A small bitmap of a picked photo (at most [maxPx] on its long side), or null. */
private fun decodeThumbnail(context: android.content.Context, uri: android.net.Uri, maxPx: Int): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val r = context.contentResolver
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    r.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    val sample = io.github.tianli0.switchtether.ui.common.Thumbnails.sampleSize(bounds.outWidth, bounds.outHeight, maxPx)
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    r.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }?.asImageBitmap()
}.getOrNull()

/** A picked file in the composer: name, upload progress or what went wrong, and remove. */
@Composable
private fun DraftAttachmentChip(a: DraftAttachment, onRemove: () -> Unit) {
    val dev = LocalDevColors.current
    val status = when (a.failure) {
        AttachmentFailure.TOO_LARGE -> stringResource(R.string.attach_too_large)
        AttachmentFailure.EMPTY -> stringResource(R.string.attach_empty)
        AttachmentFailure.OLD_DESKTOP -> stringResource(R.string.attach_old_desktop)
        AttachmentFailure.FAILED -> stringResource(R.string.attach_failed)
        null -> if (a.ready) Formatters.bytes(a.size) else "${(a.sent * 100 / a.size.coerceAtLeast(1)).toInt()}%"
    }
    Row(
        Modifier.heightIn(min = 40.dp).widthIn(max = 240.dp).clip(SquircleShape(12.dp))
            .background(if (a.failure != null) dev.danger.copy(alpha = 0.10f) else COUITheme.colorScheme.surfaceContainer)
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (a.uploading) {
            RotatingProgressIndicator(color = COUITheme.colorScheme.primary, size = 16.dp, ringDiameter = 12.8.dp, strokeWidth = 2.dp)
        } else {
            Icon(if (a.isImage) AppIcons.Image else AppIcons.File, contentDescription = null, tint = if (a.failure != null) dev.danger else COUITheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.size(6.dp))
        Column(Modifier.weight(1f, fill = false).padding(vertical = 4.dp)) {
            Text(a.name, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, style = COUITheme.textStyles.footnote2, color = if (a.failure != null) dev.danger else COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1)
        }
        Box(
            Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Close, contentDescription = stringResource(R.string.attach_remove), tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(14.dp))
        }
    }
}

/** Display name, size and type of a picked document or photo. */
internal fun pickedFileInfo(context: android.content.Context, uri: android.net.Uri): Triple<String, Long, String?> {
    val resolver = context.contentResolver
    var name: String? = null
    var size = -1L
    runCatching {
        resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0)
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
    }
    val mime = resolver.getType(uri)
    val extension = mime?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
    val label = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "file"
    val attachmentName = if (extension != null && io.github.tianli0.switchtether.files.FileTypes.extension(label).isEmpty()) "$label.$extension" else label
    return Triple(attachmentName, size, mime)
}

