package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import io.github.tianli0.coui17.patterns.ExpandBody
import io.github.tianli0.switchtether.ui.files.trackLightboxOrigin
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.offset
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.coui17.patterns.SmallButton
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.suqi8.coui.kmp.squircle.SquircleShape

import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import kotlinx.serialization.json.contentOrNull
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.ExpandArrow
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.RadioButton
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.tianli0.coui17.patterns.shimmer
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.arr
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.double
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.InjectedText
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.code.CodeBlockView
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.common.capColor
import io.github.tianli0.switchtether.ui.common.capStatusLabel
import io.github.tianli0.switchtether.ui.common.resolutionLabel
import io.github.tianli0.switchtether.ui.common.shortClock
import io.github.tianli0.switchtether.ui.common.stepStatusLabel
import io.github.tianli0.coui17.patterns.AttentionCard
import io.github.tianli0.coui17.patterns.ChatBubble
import io.github.tianli0.coui17.patterns.CollapsibleRow
import io.github.tianli0.coui17.patterns.StatusPill
import io.github.tianli0.switchtether.ui.components.StepStatus
import io.github.tianli0.switchtether.ui.components.StepStatusIndicator
import io.github.tianli0.coui17.patterns.TimelineCard
import io.github.tianli0.switchtether.ui.diff.DiffView
import io.github.tianli0.switchtether.ui.markdown.MarkdownView
import io.github.tianli0.switchtether.ui.theme.DevType
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A `reasoning` row, after Vercel AI Elements' `Reasoning`: while the agent thinks the title reads
 * "思考中…" with a band sweeping over it, and thinking that comes with text opens by itself so it can
 * be read as it is written, then folds 1 s after it ends (unless the user opened or closed it
 * meanwhile). Once done the title says how long it took when the phone saw it ([thoughtMs]),
 * "思考了片刻" otherwise. Claude often keeps its thinking to itself (an empty block): nothing to open.
 */
@Composable
fun Reasoning(item: RenderItem, thoughtMs: Long? = null, thinking: Boolean = item.event.streaming) {
    val d = item.event.data
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    // Opened by the row itself while thinking (folds again when done); a tap takes over.
    var autoOpened by rememberSaveable(item.key) { mutableStateOf(false) }
    val text = d.str("text").orEmpty()
    val secondary = COUITheme.colorScheme.onSurfaceVariantSummary
    val hasText = text.isNotBlank()
    androidx.compose.runtime.LaunchedEffect(thinking, hasText) {
        if (thinking && hasText && !open && !autoOpened) {
            open = true
            autoOpened = true
        } else if (!thinking && autoOpened) {
            kotlinx.coroutines.delay(REASONING_AUTO_CLOSE_MS)
            if (autoOpened) open = false
            autoOpened = false
        }
    }
    val title = when {
        thinking -> stringResource(R.string.render_thinking_now)
        d.bool("summary") == true -> stringResource(R.string.render_reasoning_summary)
        thoughtMs != null && thoughtMs >= 1_000 -> stringResource(R.string.render_thought_for, io.github.tianli0.switchtether.ui.sessions.durationText(thoughtMs))
        hasText -> stringResource(R.string.render_thinking)
        else -> stringResource(R.string.render_thought)
    }
    Column(Modifier.fillMaxWidth()) {
        CollapsibleRow(
            icon = AppIcons.Thinking,
            title = title,
            titleModifier = Modifier.shimmer(thinking),
            subtitle = if (open) null else text.lineSequence().firstOrNull { it.isNotBlank() }?.trim(),
            expanded = open,
            // The preview line goes when it opens: the row shrinks with the body's motion, not in one frame.
            modifier = Modifier.animateContentSize(HeaderResize),
            // Some agents only report that they thought (redacted text): nothing to expand then.
            onToggle = {
                if (hasText) {
                    open = !open
                    autoOpened = false
                }
            },
            toggleLabel = stringResource(R.string.render_toggle),
            titleColor = secondary,
            iconTint = secondary,
            showArrow = text.isNotBlank(),
        )
        ExpandBody(open && hasText) {
            // A quiet rule the full height of the thought, under the row's icon.
            val rule = secondary.copy(alpha = 0.25f)
            Box(
                Modifier.fillMaxWidth().padding(start = 25.dp, end = 12.dp, bottom = 8.dp).drawBehind {
                    drawRect(rule, size = androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height))
                }.padding(start = 14.dp),
            ) {
                SelectionContainer {
                    Text(text, style = COUITheme.textStyles.body2, color = secondary)
                }
            }
        }
    }
}

/** A thought that opened by itself folds this long after it ends (AI Elements' `AUTO_CLOSE_DELAY`). */
private const val REASONING_AUTO_CLOSE_MS = 1_000L

// ---------------------------------------------------------------------------------------------
// Tools
// ---------------------------------------------------------------------------------------------

/** Effective step status: a failed result marks the call failed even if the call event lags. */
fun toolStatus(item: RenderItem): StepStatus {
    val st = StepStatus.parse(item.event.data.str("status"))
    val res = item.attachedResult?.data ?: return st
    return when {
        // The desktop already told a refusal or an interrupt apart from a failure: keep that.
        st == StepStatus.Denied || st == StepStatus.Interrupted -> st
        res.bool("isError") == true -> StepStatus.Failed
        // Background shell (`run_in_background`): the result only says it started; the call's own
        // status follows the task until its notification.
        item.event.data.bool("background") == true -> st
        st == StepStatus.Running || st == StepStatus.Pending || st == StepStatus.Unknown -> StepStatus.Completed
        else -> st
    }
}

@Composable
fun ToolCall(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    val dev = LocalDevColors.current
    val status = toolStatus(item)
    val result = item.attachedResult
    val category = io.github.tianli0.switchtether.remote.session.ToolView.categoryFor(d.str("name"), d.str("category"))
    val command = io.github.tianli0.switchtether.remote.session.ToolCommands.raw(d)
    // Read / Edit / Write (or a Codex command that reads files): the files are shown by name and opened from the card.
    val files = remember(item.event) { io.github.tianli0.switchtether.remote.session.ToolFiles.files(d) }
    val filePath = files.singleOrNull()?.path
    val fileRange = files.singleOrNull()?.range
    val isRead = category == "read"
    val isFileWrite = category == "edit" || category == "write"
    val failedOrStopped = status == StepStatus.Failed || status == StepStatus.Denied || status == StepStatus.Interrupted
    // Direct file reads (and fallback writes without a file_change diff) don't need an expandable
    // tool-call card with raw tool names, JSON input, or raw output: show a clean file row that
    // opens the file directly in the viewer. Failed/denied calls and shell commands keep the full card.
    if ((isRead || isFileWrite) && command == null && files.isNotEmpty() && !failedOrStopped && !item.hasChildren) {
        CompactFileStep(item, files, isRead, status, ctx)
        return
    }
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        CollapsibleRow(
            icon = categoryIcon(category),
            iconTint = if (status == StepStatus.Failed) dev.danger else COUITheme.colorScheme.primary,
            title = if (d.str("name") == "manage_task") {
                val taskInput = d["input"].obj()
                val action = io.github.tianli0.switchtether.remote.session.AgyTaskView.decode(taskInput?.str("Action", "action").orEmpty())
                val taskId = taskInput?.str("TaskId", "taskId", "task_id")?.let {
                    io.github.tianli0.switchtether.remote.session.AgyTaskView.decode(it).substringAfterLast('/')
                }
                listOfNotNull(taskActionText(action).takeIf { it.isNotBlank() }, taskId)
                    .joinToString(": ").ifBlank { io.github.tianli0.switchtether.ui.sessions.stepTitle(item) }
            } else io.github.tianli0.switchtether.ui.sessions.stepTitle(item),
            // A step at work: a pale band wipes through its title (Happy's busy title).
            titleModifier = Modifier.shimmer(status == StepStatus.Running || status == StepStatus.Pending),
            subtitle = listOfNotNull(
                d.str("name"),
                fileRange,
                d.str("server")?.let { "@$it" },
                if (d.bool("background") == true) stringResource(R.string.subagent_background) else null,
                shortClock(item.event.ts).ifEmpty { null },
            ).joinToString(" · "),
            expanded = open,
            onToggle = { open = !open },
            toggleLabel = stringResource(R.string.render_toggle),
            titleMaxLines = if (open) 4 else 2,
            modifier = Modifier.animateContentSize(HeaderResize),
        ) {
            // While it runs: how long so far (Happy's tool header), where the check comes once done.
            if (status == StepStatus.Running || status == StepStatus.Pending) RunningFor(item.event.ts)
            StepStatusIndicator(status, stepStatusLabel(status))
            if (item.hasChildren) {
                io.github.tianli0.switchtether.ui.components.SubStepsToggle(
                    text = if (ctx.isCollapsed(item.key)) stringResource(R.string.render_expand_sub) else stringResource(R.string.render_collapse_sub),
                    onClick = { ctx.onToggleCollapse(item.key) },
                )
            }
        }
        ExpandBody(open) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                val input = d["input"]
                if (files.isNotEmpty()) {
                    SectionLabel(stringResource(if (files.size > 1) R.string.render_files else R.string.render_file))
                    files.forEachIndexed { i, f ->
                        if (i > 0) Spacer(Modifier.size(6.dp))
                        FileTarget(f.path, f.range, ctx)
                    }
                }
                // A Read tool's input is only the path (and the range) the row above already shows;
                // a command that read the file is still shown.
                if (command != null && input != null) {
                    SectionLabel(stringResource(R.string.render_input))
                    // Wrap / copy are small icons in the block's own header, not buttons above it.
                    SelectionContainer { CodeBlockView(command, "bash", softWrap = true, wrapToggle = true) }
                    input.obj()?.str("cwd")?.let { cwd ->
                        SectionLabel(stringResource(R.string.command_directory))
                        SelectionContainer { CodeBlockView(cwd, null, softWrap = true) }
                    }
                } else if (input != null && !(filePath != null && isRead)) {
                    // What was asked, as labelled fields (pattern, where, query, page, prompt), never JSON.
                    val fields = remember(input, category, d.str("name")) { io.github.tianli0.switchtether.remote.session.ToolView.inputFields(d.str("name"), category, input.obj()) }
                    if (fields.isNotEmpty()) {
                        SectionLabel(stringResource(R.string.render_input))
                        ToolInputFields(fields, ctx)
                    }
                }
                d.str("backgroundSummary")?.let { summary ->
                    SectionLabel(stringResource(R.string.render_background_task))
                    Text(summary, style = COUITheme.textStyles.body2, color = if (status == StepStatus.Failed) dev.danger else COUITheme.colorScheme.onSurface)
                }
                val readImage = filePath != null && isRead && result?.data?.bool("isError") != true &&
                    io.github.tianli0.switchtether.files.FileTypes.kindOf(filePath) == io.github.tianli0.switchtether.files.FileKind.IMAGE
                if (readImage && ctx.onLoadImageBytes != null) {
                    // The agent looked at a picture: show the picture, not the "[image]" placeholder.
                    Spacer(Modifier.size(8.dp))
                    ReadImage(filePath!!, ctx)
                } else if (result != null) {
                    SectionLabel(stringResource(if (filePath != null && isRead) R.string.render_file_content else R.string.render_output))
                    ToolResultBody(d, result.id, result.data, ctx)
                } else if (status == StepStatus.Running || status == StepStatus.Pending) {
                    Spacer(Modifier.size(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    RunInBackgroundAction(item, ctx, Modifier.padding(top = 6.dp))
                }
            }
        }
        // Collapsed, a failed step still says why in one line.
        // It folds away as the body opens (it used to vanish in one frame, the row jumping).
        ExpandBody(!open && result?.data?.bool("isError") == true && status == StepStatus.Failed) {
            Text(
                result?.data?.str("text").orEmpty().lineSequence().firstOrNull().orEmpty(),
                style = DevType.codeSmall,
                color = dev.danger,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 50.dp, end = 12.dp, bottom = 8.dp),
            )
        }
    }
}

/**
 * Compact row for a direct file read (or a write without a diff card): shows the file name, folder,
 * line range and time without raw tool names, JSON input, or raw output. Tapping opens the file
 * directly in the file viewer; a read image shows its thumbnail inline.
 */
@Composable
private fun CompactFileStep(
    item: RenderItem,
    files: List<io.github.tianli0.switchtether.remote.session.ToolFiles.FileRef>,
    isRead: Boolean,
    status: StepStatus,
    ctx: RenderContext,
) {
    val open = ctx.onOpenFile
    val openLabel = stringResource(R.string.render_open_file)
    val clock = shortClock(item.event.ts).ifEmpty { null }
    val running = status == StepStatus.Running || status == StepStatus.Pending
    Column(Modifier.fillMaxWidth()) {
        files.forEachIndexed { idx, f ->
            val name = io.github.tianli0.switchtether.remote.session.ToolFiles.name(f.path).ifEmpty { f.path }
            val folder = io.github.tianli0.switchtether.remote.session.ToolFiles.folder(f.path)
            val isImage = io.github.tianli0.switchtether.files.FileTypes.kindOf(name) == io.github.tianli0.switchtether.files.FileKind.IMAGE
            val icon = when {
                !isRead -> AppIcons.Edit
                isImage -> AppIcons.Image
                else -> AppIcons.File
            }
            val sub = listOfNotNull(
                folder.ifEmpty { null },
                f.range,
                if (idx == 0) clock else null,
            ).joinToString(" · ")
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (open != null) Modifier.clickable(role = Role.Button, onClickLabel = openLabel) { open(f.path) } else Modifier)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("tool-file"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(28.dp).clip(SquircleShape(8.dp)).background(COUITheme.colorScheme.primary.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = COUITheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = COUITheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = COUITheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (sub.isNotEmpty()) {
                        Text(
                            sub,
                            style = COUITheme.textStyles.footnote2,
                            color = COUITheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.StartEllipsis,
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                if (running) {
                    StepStatusIndicator(status, stepStatusLabel(status))
                } else if (open != null) {
                    Icon(AppIcons.ChevronRight, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(16.dp))
                } else {
                    StepStatusIndicator(status, stepStatusLabel(status))
                }
            }
            if (isRead && isImage && ctx.onLoadImageBytes != null) {
                Box(Modifier.padding(start = 50.dp, end = 12.dp, bottom = 8.dp)) {
                    ReadImage(f.path, ctx)
                }
            }
        }
    }
}

/** The file a step read or changed: name, folder and the part read. A tap opens it in the file viewer. */
@Composable
private fun FileTarget(path: String, range: String?, ctx: RenderContext) {
    val name = io.github.tianli0.switchtether.remote.session.ToolFiles.name(path)
    val folder = io.github.tianli0.switchtether.remote.session.ToolFiles.folder(path)
    val open = ctx.onOpenFile
    val openLabel = stringResource(R.string.render_open_file)
    val image = io.github.tianli0.switchtether.files.FileTypes.kindOf(name) == io.github.tianli0.switchtether.files.FileKind.IMAGE
    Row(
        Modifier
            .fillMaxWidth()
            .clip(SquircleShape(10.dp))
            .background(LocalDevColors.current.codeBackground)
            .then(if (open != null) Modifier.clickable(role = Role.Button, onClickLabel = openLabel) { open(path) } else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("tool-file"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (image) AppIcons.Image else AppIcons.File, contentDescription = null, tint = COUITheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name.ifEmpty { path } + (range?.let { "  ·  $it" } ?: ""),
                style = COUITheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = COUITheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The end of a long folder says more than its start.
            if (folder.isNotEmpty()) Text(folder, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        }
        if (open != null) {
            Spacer(Modifier.size(8.dp))
            Text(openLabel, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.primary)
            Icon(AppIcons.ChevronRight, contentDescription = null, tint = COUITheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
    }
}

/** A picture the agent read, loaded from the computer; a tap opens it full screen. */
@Composable
private fun ReadImage(path: String, ctx: RenderContext) {
    var bytes by remember(path) { mutableStateOf<ByteArray?>(null) }
    androidx.compose.runtime.LaunchedEffect(path, ctx.online) {
        if (bytes == null) bytes = ctx.onLoadImageBytes?.invoke(path)
    }
    val origin = remember(path) { io.github.tianli0.switchtether.ui.files.ImageOrigin() }
    ImageThumb(bytes = bytes, label = io.github.tianli0.switchtether.remote.session.ToolFiles.name(path), origin = origin, onClick = {
        ctx.onViewImage?.invoke(ImagePreview(alt = path, bytes = bytes, path = path, origin = origin))
    })
}

@Composable
private fun ResultBody(eventId: String, d: JsonObject, ctx: RenderContext) {
    val dev = LocalDevColors.current
    val exit = d.long("exitCode")
    if (exit != null && exit != 0L) {
        Text(stringResource(R.string.render_exit_code, exit.toInt()), style = COUITheme.textStyles.footnote2, color = dev.danger, modifier = Modifier.padding(bottom = 4.dp))
    }
    OutputBlock(eventId, d.str("text").orEmpty(), d.bool("truncated") == true, d.bool("isError") == true, d.long("bytes"), ctx)
}

/**
 * A tool's output in its own shape when it has one (search links, file lists, grep matches, a JSON
 * answer), else as text. A cut preview keeps the "load full output" action under it.
 */
@Composable
private fun ToolResultBody(call: JsonObject, eventId: String, d: JsonObject, ctx: RenderContext) {
    val payload = ctx.payloadOf(eventId)
    val text = payload?.text?.takeIf { it.length > d.str("text").orEmpty().length } ?: d.str("text")
    val failed = d.bool("isError") == true || (d.long("exitCode")?.let { it != 0L } == true)
    val shaped = remember(call, text, failed) {
        if (failed) null else io.github.tianli0.switchtether.remote.session.ToolView.output(call.str("name"), call.str("category"), call["input"].obj(), text)
    }
    if (shaped == null) {
        ResultBody(eventId, d, ctx)
        return
    }
    Column(Modifier.fillMaxWidth()) {
        ToolOutputView(shaped, ctx)
        if (d.bool("truncated") == true && payload?.complete != true) {
            LinkButton(
                text = if (payload?.loading == true) stringResource(R.string.state_loading) else stringResource(R.string.render_load_full, d.long("bytes")?.let(Formatters::bytes) ?: ""),
                onClick = { ctx.onLoadPayload(eventId) },
                enabled = ctx.online && payload?.loading != true,
            )
        }
    }
}

@Composable
fun ToolResultStandalone(item: RenderItem, ctx: RenderContext) {
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    val isError = item.event.data.bool("isError") == true
    Column(Modifier.fillMaxWidth()) {
        CollapsibleRow(
            icon = AppIcons.File,
            iconTint = if (isError) LocalDevColors.current.danger else COUITheme.colorScheme.onSurfaceSecondary,
            title = stringResource(R.string.render_tool_result),
            subtitle = item.event.data.str("text")?.lineSequence()?.firstOrNull { it.isNotBlank() },
            expanded = open,
            onToggle = { open = !open },
            toggleLabel = stringResource(R.string.render_toggle),
        )
        ExpandBody(open) { Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) { ResultBody(item.event.id, item.event.data, ctx) } }
    }
}

@Composable
fun FileChange(item: RenderItem, ctx: RenderContext? = null) {
    val d = item.event.data
    val dev = LocalDevColors.current
    var open by rememberSaveable(item.key) { mutableStateOf(true) }
    val path = d.str("path").orEmpty()
    val name = path.substringAfterLast('/').substringAfterLast('\\')
    val dir = path.dropLast(name.length).trimEnd('/', '\\')
    val change = d.str("change") ?: "modify"
    val oldPath = d.str("oldPath")?.takeIf { change == "rename" && it.isNotBlank() }
    val title = oldPath?.let { "${it.substringAfterLast('/').substringAfterLast('\\')} → $name" }
        ?: name.ifEmpty { path }
    val detail = oldPath?.let { "$it → $path" } ?: dir
    TimelineCard(padding = 0.dp) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = stringResource(R.string.render_toggle)) { open = !open }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp).clip(SquircleShape(8.dp)).background(COUITheme.colorScheme.primary.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                Icon(if (change == "add") AppIcons.File else AppIcons.Edit, contentDescription = null, tint = COUITheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = COUITheme.textStyles.body2, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // The end of a long folder says more than its start.
                if (detail.isNotEmpty()) Text(detail, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            Spacer(Modifier.size(8.dp))
            Text("+${d.long("additions") ?: 0}", style = DevType.label, fontWeight = FontWeight.SemiBold, color = dev.addedText)
            Spacer(Modifier.size(4.dp))
            Text("−${d.long("deletions") ?: 0}", style = DevType.label, fontWeight = FontWeight.SemiBold, color = dev.removedText)
            Spacer(Modifier.size(6.dp))
            StatusPill(
                stringResource(
                    when (change) {
                        "add" -> R.string.render_file_add
                        "delete" -> R.string.render_file_delete
                        "rename" -> R.string.render_file_rename
                        else -> R.string.render_file_modify
                    },
                ),
                when (change) { "add" -> dev.ok; "delete" -> dev.danger; else -> dev.info },
            )
            // Open the file as it is now: a key in the header, usable folded or not. It was a
            // "查看 ›" link on a line of its own above the diff, which read as a stray row.
            val openFile = ctx?.onOpenFile
            if (openFile != null && change != "delete" && path.isNotBlank()) {
                io.github.suqi8.coui.kmp.basic.IconButton(
                    onClick = { openFile(path) },
                    minWidth = 36.dp,
                    minHeight = 36.dp,
                    modifier = Modifier.testTag("tool-file"),
                ) {
                    Icon(AppIcons.File, contentDescription = stringResource(R.string.render_open_file), tint = COUITheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            } else {
                Spacer(Modifier.size(4.dp))
            }
            ExpandArrow(expanded = open, durationMillis = io.github.tianli0.switchtether.ui.sessions.ROW_EXPAND_MS)
        }
        ExpandBody(open) {
            val diff = d.str("diff").orEmpty()
            Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                if (diff.isNotBlank()) {
                    val moreFmt = stringResource(R.string.render_show_more_lines)
                    DiffView(diff, showMoreLabel = { n -> moreFmt.format(n) })
                }
                if (d.bool("truncated") == true) Text(stringResource(R.string.render_diff_truncated), style = COUITheme.textStyles.footnote2, color = dev.warn, modifier = Modifier.padding(4.dp))
            }
        }
    }
}

@Composable
fun Plan(item: RenderItem) {
    val dev = LocalDevColors.current
    val items = item.event.data["items"].arr().orEmpty().mapNotNull { it.obj() }
    val done = items.count { it.str("status") == "completed" }
    val accent = COUITheme.colorScheme.primary
    TimelineCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Plan, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.render_plan_title), style = COUITheme.textStyles.body1, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            SubtleMeta(stringResource(R.string.render_plan_progress, done, items.size))
        }
        if (items.isNotEmpty()) {
            LinearProgressIndicator(progress = androidx.compose.animation.core.animateFloatAsState(done.toFloat() / items.size, label = "plan-progress").value, modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp))
        }
        items.forEach {
            val st = it.str("status")
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    when (st) {
                        "completed" -> Box(Modifier.size(18.dp).clip(CircleShape).background(dev.ok), contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Done, contentDescription = stringResource(R.string.step_completed), tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        "in_progress", "inProgress" -> {
                            val runningLabel = stringResource(R.string.step_running)
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, accent, CircleShape)
                                    .semantics { contentDescription = runningLabel },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
                            }
                        }
                        else -> Box(Modifier.size(16.dp).clip(CircleShape).border(1.5.dp, COUITheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f), CircleShape))
                    }
                }
                Spacer(Modifier.size(10.dp))
                val inProgress = st == "in_progress" || st == "inProgress"
                Text(
                    it.str("text", "content").orEmpty(),
                    style = COUITheme.textStyles.body2,
                    color = if (st == "completed") COUITheme.colorScheme.onSurfaceVariantSummary else COUITheme.colorScheme.onSurface,
                    fontWeight = if (inProgress) FontWeight.Medium else null,
                    modifier = Modifier.shimmer(inProgress),
                )
            }
        }
    }
}

