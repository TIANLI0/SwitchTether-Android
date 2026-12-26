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
import io.github.tianli0.switchtether.files.FileTypes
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

private val prettyJson = Json(ProtocolJson) { prettyPrint = true }
internal const val PREVIEW_CHARS = 4_000

fun prettyJson(e: JsonElement?): String = if (e == null) "" else runCatching { prettyJson.encodeToString(JsonElement.serializer(), e) }.getOrDefault(e.toString())

// ---------------------------------------------------------------------------------------------
// Shared building blocks
// ---------------------------------------------------------------------------------------------

/** Glyph per tool category (Material Icons via [AppIcons]). */
fun categoryIcon(category: String?): ImageVector = when (category) {
    "shell" -> AppIcons.Terminal
    "edit" -> AppIcons.Edit
    "write" -> AppIcons.Edit
    "read" -> AppIcons.File
    "search" -> AppIcons.Search
    "web" -> AppIcons.Web
    "mcp" -> AppIcons.Mcp
    "task" -> AppIcons.SubAgent
    "todo", "plan" -> AppIcons.Plan
    "question" -> AppIcons.Question
    else -> AppIcons.Tool
}

@Composable
internal fun SubtleMeta(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    Text(text, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = modifier, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = COUITheme.textStyles.footnote2, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

/** Monospace output with truncation and on-demand loading of the full payload. */
@Composable
internal fun OutputBlock(eventId: String, text: String, truncated: Boolean, isError: Boolean, bytes: Long?, ctx: RenderContext) {
    val dev = LocalDevColors.current
    val payload = ctx.payloadOf(eventId)
    val shown = payload?.text?.takeIf { it.length > text.length } ?: text
    var showAll by rememberSaveable(eventId) { mutableStateOf(false) }
    val display = if (showAll || shown.length <= PREVIEW_CHARS) shown else shown.take(PREVIEW_CHARS)
    Column(Modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(dev.codeBackground)) {
        SelectionContainer {
            Box(Modifier.horizontalScroll(rememberScrollState()).padding(10.dp)) {
                Text(display.ifEmpty { stringResource(R.string.render_empty_output) }, style = DevType.codeSmall, color = if (isError) dev.danger else dev.codeText, softWrap = false)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            if (!showAll && shown.length > PREVIEW_CHARS) {
                LinkButton(stringResource(R.string.render_show_all), { showAll = true })
            }
            val serverTruncated = truncated && payload?.complete != true
            if (serverTruncated) {
                LinkButton(
                    text = when {
                        payload?.loading == true -> stringResource(R.string.state_loading)
                        else -> stringResource(R.string.render_load_full, bytes?.let(Formatters::bytes) ?: "")
                    },
                    onClick = { ctx.onLoadPayload(eventId) },
                    enabled = ctx.online && payload?.loading != true,
                )
            }
            payload?.error?.let { Text(it, style = DevType.label, color = dev.danger, maxLines = 2) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Messages
// ---------------------------------------------------------------------------------------------

@Composable
fun UserMessage(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    // An answer returned from a delegated session (§7.16) is drawn as that, not as a long bubble.
    val returned = remember(item.event) { io.github.tianli0.switchtether.remote.protocol.DelegationResult.of(d) }
    if (returned != null) return DelegationResultBubble(returned, item, ctx)
    // The first message of a delegated session says where the task came from.
    val origin = remember(item.event) { io.github.tianli0.switchtether.remote.protocol.DelegationOrigin.of(d) }
    val imageItems = remember(item.event) { d["imageItems"].arr().orEmpty().mapNotNull { it.obj() } }
    val cleaned = remember(item.event) { InjectedText.clean(d.str("text").orEmpty()) }
    val text = cleaned.text
    // IDE context (opened file / selected lines): desktop-provided, else recovered from old events.
    val context = remember(item.event) {
        d["context"].arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { c ->
            c.str("path")?.let { InjectedText.Context(c.str("kind") ?: "file", it, c.str("lines")) }
        }.ifEmpty { cleaned.context }
    }
    // Files sent from the phone: the desktop moves the path block out of the text into this list.
    // Photos among them are shown as pictures (read from the computer), the rest as file rows.
    val attached = remember(item.event) { d["attachments"].arr().orEmpty().mapNotNull { it.obj() } }
    val photoItems = remember(attached) {
        attached.filter { a -> a.str("name")?.let { io.github.tianli0.switchtether.files.FileTypes.kindOf(it) } == io.github.tianli0.switchtether.files.FileKind.IMAGE && a.str("path") != null }
            .map { a -> kotlinx.serialization.json.buildJsonObject { put("kind", kotlinx.serialization.json.JsonPrimitive("local")); put("path", a["path"]!!) } }
    }
    val files = remember(attached) { attached.filter { a -> photoItems.none { it["path"] == a["path"] } }.mapNotNull { a -> a.str("name")?.let { it to a.str("path") } } }
    val pictures = remember(imageItems, photoItems, ctx.cwd) { uniqueImages(imageItems + photoItems, ctx.cwd) }
    val imageCtx = remember(ctx, item.key) { ctx.forEventImages(item.key) }
    val shownPictures = deduplicateUploadedImages(imageItems, photoItems, pictures, imageCtx)
    val images = d.long("images")?.toInt() ?: imageItems.size
    val imagesOnlyPlaceholder = text.isBlank() && pictures.isEmpty() && files.isEmpty() && images > 0
    if (text.isBlank() && pictures.isEmpty() && files.isEmpty() && images <= 0) return
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.End) {
        if (origin != null) DelegationOriginLine(origin, ctx)
        if (context.isNotEmpty()) {
            SubtleMeta(
                context.distinctBy { it.path to it.lines }.joinToString("  ·  ") { c ->
                    c.fileName + (c.lines?.let { " L$it" } ?: "")
                },
                Modifier.padding(bottom = 3.dp, end = 4.dp),
            )
        }
        ChatBubble {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (shownPictures.isNotEmpty()) ImageStrip(shownPictures, imageCtx)
                if (imagesOnlyPlaceholder) SubtleMeta(stringResource(R.string.render_images, images))
                if (files.isNotEmpty()) AttachmentNames(files, onOpen = { path -> ctx.onLink(path) })
                if (text.isNotBlank()) MessageMarkdown(text, pictures, imageCtx)
            }
        }
        // Under the bubble, one line: the time, then the message's actions. Re-using an earlier
        // prompt is common, so one tap copies it (replies have the same button).
        val rewind = ctx.onRewindFiles?.takeIf { io.github.tianli0.switchtether.remote.session.ClaudeTools.canRewindTo(item.event) }
        val meta = listOfNotNull(
            if (d.bool("voice") == true) stringResource(R.string.render_codex_voice) else null,
            if (images > 0 && pictures.isEmpty() && !imagesOnlyPlaceholder) stringResource(R.string.render_images, images) else null,
            shortClock(item.event.ts).ifEmpty { null },
        ).joinToString(" · ")
        val actions = text.isNotBlank() || rewind != null
        if (actions || meta.isNotEmpty()) {
            Row(Modifier.padding(top = if (actions) 0.dp else 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (meta.isNotEmpty()) SubtleMeta(meta, Modifier.padding(end = 4.dp))
                if (rewind != null) RewindFilesButton(enabled = ctx.online) { rewind(item.event.id) }
                // The copy glyph (not its 36dp touch area) ends at the bubble's edge.
                if (text.isNotBlank()) io.github.tianli0.switchtether.ui.code.CopyButton(text, stringResource(R.string.message_copy_mine), Modifier.offset(x = 10.dp))
            }
        }
    }
}

/** Claude Code session tools: restore files to before this message (the conversation stays). */
@Composable
private fun RewindFilesButton(enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.rewind_action)
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag("rewind-files"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.Rewind, contentDescription = null, tint = LocalDevColors.current.gutter, modifier = Modifier.size(16.dp))
    }
}

/** "Run in background" for a running foreground Bash / Agent call (Ctrl+B in Claude Code's IDE extension). */
@Composable
internal fun RunInBackgroundAction(item: RenderItem, ctx: RenderContext, modifier: Modifier = Modifier) {
    val onRun = ctx.onRunInBackground ?: return
    val callId = io.github.tianli0.switchtether.remote.session.ClaudeTools.backgroundableCallId(item.event) ?: return
    val busy = ctx.isBackgrounding(callId)
    SmallButton(
        text = stringResource(if (busy) R.string.tools_run_background_busy else R.string.tools_run_background),
        onClick = { if (!busy) onRun(callId) },
        enabled = ctx.online && !busy,
        modifier = modifier.testTag("run-in-background"),
    )
}

/** Files attached to a user message, one line each (icon by type, name); a tap opens the file. */
@Composable
fun AttachmentNames(files: List<Pair<String, String?>>, onOpen: ((String) -> Unit)? = null) {
    val label = stringResource(R.string.render_attachments)
    Column(Modifier.semantics { contentDescription = label + ": " + files.joinToString { it.first } }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        files.forEach { (n, path) ->
            val image = io.github.tianli0.switchtether.files.FileTypes.kindOf(n) == io.github.tianli0.switchtether.files.FileKind.IMAGE
            val open = path?.let { p -> onOpen?.let { { it(p) } } }
            Row(
                Modifier.clip(SquircleShape(8.dp)).then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier).padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (image) AppIcons.Image else AppIcons.File, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(n, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun AssistantMessage(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    if (d.bool("hidden") == true) {
        SubtleMeta(stringResource(R.string.render_codex_hidden), Modifier.padding(vertical = 8.dp))
        return
    }
    if (d.bool("imageLimitReached") == true) {
        SubtleMeta(stringResource(R.string.render_codex_image_limit), Modifier.padding(vertical = 8.dp))
        return
    }
    val text = remember(d, ctx.agent, item.event.streaming) {
        val raw = d.str("text").orEmpty()
        if (ctx.agent == "codex") InjectedText.withoutCodexMemoryCitation(raw, item.event.streaming) else raw
    }
    val sourceImages = remember(d) { d["imageItems"].arr().orEmpty().mapNotNull { it.obj() } }
    val imageItems = remember(sourceImages, ctx.cwd) { uniqueImages(sourceImages, ctx.cwd) }
    val imageCtx = remember(ctx, item.key) { ctx.forEventImages(item.key) }
    val legacyView = sourceImages.singleOrNull()?.takeIf { it.str("kind") == "local" }?.str("path")
    if (ctx.agent == "codex" && legacyView != null && d.str("text") == "Viewed image: `$legacyView`") {
        val path = imageItems.singleOrNull()?.str("path")
        val tool = buildJsonObject {
            put("name", "view_image")
            put("category", "read")
            put("status", "completed")
            if (path != null) {
                put("title", path)
                put("files", JsonArray(listOf(buildJsonObject { put("path", path) })))
            }
        }
        ToolCall(item.copy(event = item.event.copy(data = tool)), ctx)
        return
    }
    val phase = d.str("phase")
    val proposedPlan = d.bool("proposedPlan") == true
    val questions = remember(d) { InjectedText.prompts(d) }
    val repeatsQuestions = remember(text, questions) { InjectedText.repeatsPrompts(text, questions) }
    if (phase == "commentary" && !proposedPlan && imageItems.isEmpty() && d.bool("imageGenerationPending") != true && questions.isEmpty()) {
        if (text.isBlank()) return
        val ruleColor = COUITheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.28f)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 12.dp, top = 4.dp, bottom = 2.dp)
                .drawBehind {
                    drawRect(ruleColor, size = androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height))
                }
                .padding(start = 12.dp, top = 2.dp, bottom = 2.dp)
                .testTag("codex-commentary"),
        ) {
            MessageMarkdown(
                text,
                imageItems,
                imageCtx,
                streaming = item.event.streaming,
                earlierPaths = if ("![" in text) imageCtx.earlierImagePaths(item.key) else emptySet(),
            )
        }
        return
    }
    if (proposedPlan) {
        val copyable = !item.event.streaming && text.isNotBlank()
        TimelineCard(
            border = COUITheme.colorScheme.primary.copy(alpha = 0.25f),
            modifier = Modifier.padding(top = 6.dp).testTag("proposed-plan"),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.Plan, contentDescription = null, tint = COUITheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(R.string.render_proposed_plan),
                    style = COUITheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = COUITheme.colorScheme.primary,
                    modifier = if (item.event.streaming) Modifier.shimmer(true) else Modifier,
                )
                Spacer(Modifier.size(6.dp))
                SubtleMeta(shortClock(item.event.ts), Modifier.weight(1f))
                if (copyable) {
                    io.github.tianli0.switchtether.ui.code.CopyButton(text, stringResource(R.string.message_copy))
                }
            }
            if (text.isNotBlank()) {
                Box(Modifier.padding(top = 8.dp)) {
                    MessageMarkdown(
                        text,
                        imageItems,
                        imageCtx,
                        streaming = item.event.streaming,
                        earlierPaths = if ("![" in text) imageCtx.earlierImagePaths(item.key) else emptySet(),
                    )
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            io.github.tianli0.switchtether.ui.common.AgentBadge(ctx.agent, size = 24.dp)
            Spacer(Modifier.size(8.dp))
            val streamingLabel = stringResource(R.string.render_streaming)
            Text(
                ctx.agentLabel,
                style = COUITheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = COUITheme.colorScheme.onSurface,
                // While the reply is still being written its author's name shimmers.
                modifier = if (item.event.streaming) Modifier.shimmer(true).semantics { stateDescription = streamingLabel } else Modifier,
            )
            Spacer(Modifier.size(6.dp))
            // Time first: on a narrow row the model id is what gets cut, not the time.
            val copyable = !item.event.streaming && text.isNotBlank()
            val voice = if (d.bool("voice") == true) stringResource(R.string.render_codex_voice) else null
            SubtleMeta(listOfNotNull(shortClock(item.event.ts).ifEmpty { null }, voice, d.str("model")).joinToString(" · "), Modifier.weight(1f, fill = copyable))
            if (item.event.streaming) {
                // The agent's name shimmers while the reply is written (see the label above).
            } else if (copyable) {
                // Selecting text inside a scrolling list is fiddly on a phone: one tap copies the whole reply.
                // The glyph (not the 36dp touch area) ends at the page's content edge.
                io.github.tianli0.switchtether.ui.code.CopyButton(text, stringResource(R.string.message_copy), Modifier.offset(x = 10.dp))
            }
        }
        Column(Modifier.padding(start = 32.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (d.bool("imageGenerationPending") == true) {
                Box(
                    Modifier.size(120.dp).clip(SquircleShape(10.dp))
                        .background(LocalDevColors.current.codeBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.shimmer(ctx.online),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(AppIcons.Image, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary)
                        SubtleMeta(stringResource(R.string.render_generating_image))
                    }
                }
            }
            if (imageItems.isNotEmpty()) ImageStrip(imageItems, imageCtx)
            if (!repeatsQuestions && text.isNotBlank()) {
                MessageMarkdown(
                    text,
                    imageItems,
                    imageCtx,
                    streaming = item.event.streaming,
                    earlierPaths = if ("![" in text) imageCtx.earlierImagePaths(item.key) else emptySet(),
                )
            }
            if (questions.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(SquircleShape(12.dp))
                        .background(COUITheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    questions.forEach { q ->
                        val prompt = q.title
                        if (prompt.isNotBlank()) {
                            Text(prompt, style = COUITheme.textStyles.body2, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurface)
                        }
                        q.options.forEach { option ->
                            Text("•  $option", style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
            }
        }
    }
}

private fun inlineImageKey(url: String): String? =
    url.takeIf { it.startsWith("data:image/") && ";base64," in it }?.substringAfter("base64,")

private fun imageKey(image: JsonObject): Pair<String, String>? = when (image.str("kind")) {
    "base64" -> image.str("data")?.let { "inline" to it }
    "local" -> image.str("path")?.let { "file" to it }
    "url" -> image.str("url")?.let { url -> inlineImageKey(url)?.let { "inline" to it } ?: ("url" to url) }
    else -> null
}

private fun uniqueImages(items: List<JsonObject>, cwd: String?): List<JsonObject> = items.mapNotNull { img ->
    if (img.str("kind") != "local") img
    else img.str("path")?.let { FileTypes.resolveChatImagePath(it, cwd) }?.let { path ->
        JsonObject(img + ("path" to JsonPrimitive(path)))
    }
}.distinctBy { imageKey(it) ?: it }

/** Phone uploads can be echoed both as inline model input and as a file attachment. */
@Composable
private fun deduplicateUploadedImages(
    original: List<JsonObject>,
    attachments: List<JsonObject>,
    pictures: List<JsonObject>,
    ctx: RenderContext,
): List<JsonObject> {
    val inline = remember(original) { original.mapNotNull(::imageKey).filter { it.first == "inline" }.map { it.second } }
    if (inline.isEmpty() || attachments.isEmpty() || ctx.onLoadImageBytes == null) return pictures
    val candidates = remember(original, attachments, ctx.cwd) {
        val alreadyListed = uniqueImages(original, ctx.cwd).mapNotNull(::imageKey).toSet()
        uniqueImages(attachments, ctx.cwd).mapNotNull(::imageKey).filterNot { it in alreadyListed }.toSet()
    }
    if (candidates.isEmpty()) return pictures
    val load by androidx.compose.runtime.rememberUpdatedState(ctx.onLoadImageBytes)
    val resolved by androidx.compose.runtime.produceState<Set<Pair<String, String>>>(emptySet(), candidates, inline, ctx.online) {
        val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            inline.mapNotNull(io.github.tianli0.switchtether.ui.common.Thumbnails::decodeBase64)
        }
        value = candidates.filterTo(mutableSetOf()) { (_, path) ->
            val file = load(path)
            file == null || raw.none { it.contentEquals(file) }
        }
    }
    return pictures.filter { val key = imageKey(it); key !in candidates || key in resolved }
}

@Composable
private fun MessageMarkdown(
    text: String,
    images: List<JsonObject>,
    ctx: RenderContext,
    streaming: Boolean = false,
    earlierPaths: Set<String> = emptySet(),
) {
    val showImage = remember(images, ctx.cwd, earlierPaths) {
        val localPaths = earlierPaths + images.mapNotNull { it.str("path") }
        val known = images.mapNotNull(::imageKey).toSet() +
            localPaths.mapNotNull { FileTypes.resolveChatImagePath(it, ctx.cwd)?.let { path -> "file" to path } }
        val keep: (String) -> Boolean = { url ->
            val key = inlineImageKey(url)?.let { "inline" to it }
                ?: FileTypes.resolveChatImagePath(url, ctx.cwd, markdown = true)?.let { "file" to it }
                ?: ("url" to url)
            key !in known
        }
        keep
    }
    MarkdownView(
        text,
        onLinkClick = ctx.onLink,
        onImageClick = { alt, url ->
            val path = FileTypes.resolveChatImagePath(url, ctx.cwd, markdown = true)
            if (path != null) ctx.onViewImage?.invoke(ImagePreview(alt = alt, path = path))
            else if (url.startsWith("https://") || url.startsWith("http://")) ctx.onLink(url)
        },
        imageContent = { alt, url -> MarkdownImageBlock(alt, url, ctx) },
        streaming = streaming,
        showImage = showImage,
    )
}

@Composable
private fun ImageStrip(items: List<JsonObject>, ctx: RenderContext) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Decode inline base64 images once off the main thread; both the thumbnails and the
        // lightbox gallery share the decoded ByteArrays instead of decoding twice on the UI thread.
        val decoded by androidx.compose.runtime.produceState<Map<Int, ByteArray>>(emptyMap(), items) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                buildMap {
                    items.forEachIndexed { idx, img ->
                        val b64 = when (img.str("kind")) {
                            "base64" -> img.str("data").orEmpty()
                            "url" -> img.str("url")?.takeIf { it.startsWith("data:image/") }?.substringAfter("base64,", "")
                            else -> null
                        } ?: return@forEachIndexed
                        io.github.tianli0.switchtether.ui.common.Thumbnails.decodeBase64(b64)?.let { put(idx, it) }
                    }
                }
            }
        }
        // One origin per thumbnail: swiping to another picture and closing lands on that one.
        val origins = remember(items) { List(items.size) { io.github.tianli0.switchtether.ui.files.ImageOrigin() } }
        val gallery = remember(items, decoded) {
            items.mapIndexedNotNull { idx, img ->
                when (img.str("kind")) {
                    "base64" -> decoded[idx]?.let { ImagePreview(bytes = it) }
                    "local" -> img.str("path")?.takeIf { it.isNotBlank() }?.let { ImagePreview(alt = it, path = it) }
                    "url" -> img.str("url")?.takeIf { it.startsWith("data:image/") }?.let { decoded[idx]?.let { b -> ImagePreview(bytes = b) } }
                    else -> null
                }?.copy(origin = origins[idx])
            }
        }
        var galleryIndex = 0
        fun open(p: ImagePreview, at: Int) = ctx.onViewImage?.invoke(p.copy(gallery = gallery, index = at))
        items.forEachIndexed { idx, img ->
            val kind = img.str("kind")
            val at = galleryIndex
            when (kind) {
                "base64" -> {
                    val bytes = decoded[idx]
                    if (bytes != null) galleryIndex++
                    ImageThumb(bytes = bytes, label = null, origin = origins[idx], onClick = { if (bytes != null) open(ImagePreview(bytes = bytes, origin = origins[idx]), at) })
                }
                "local" -> {
                    if (!img.str("path").isNullOrBlank()) galleryIndex++
                    val path = img.str("path").orEmpty()
                    DesktopImageThumb(path, FileTypes.fileName(path), ctx, origins[idx]) { open(it, at) }
                }
                "url" -> {
                    val url = img.str("url").orEmpty()
                    if (url.startsWith("data:image/")) {
                        val bytes = decoded[idx]
                        if (bytes != null) galleryIndex++
                        ImageThumb(bytes = bytes, label = null, origin = origins[idx], onClick = { if (bytes != null) open(ImagePreview(bytes = bytes, origin = origins[idx]), at) })
                    } else {
                        MarkdownImageBlock("", url, ctx)
                    }
                }
                else -> SubtleMeta(stringResource(R.string.render_images, 1))
            }
        }
    }
}

@Composable
private fun MarkdownImageBlock(alt: String, url: String, ctx: RenderContext) {
    val path = FileTypes.resolveChatImagePath(url, ctx.cwd, markdown = true)
    val b64 = inlineImageKey(url)
    val web = url.startsWith("http://") || url.startsWith("https://")
    when {
        b64 != null -> {
            val bytes by androidx.compose.runtime.produceState<ByteArray?>(null, b64) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    io.github.tianli0.switchtether.ui.common.Thumbnails.decodeBase64(b64)
                }
            }
            val origin = remember { io.github.tianli0.switchtether.ui.files.ImageOrigin() }
            ImageThumb(bytes = bytes, label = alt.ifBlank { stringResource(R.string.render_image_preview) }, origin = origin, onClick = { if (bytes != null) ctx.onViewImage?.invoke(ImagePreview(alt = alt, bytes = bytes, origin = origin)) })
        }
        path != null -> DesktopImageThumb(path, alt.ifBlank { FileTypes.fileName(path) }, ctx)
        web -> LinkButton(text = alt.ifBlank { stringResource(R.string.render_image_preview) }, onClick = { ctx.onLink(url) })
        else -> SubtleMeta(alt.ifBlank { stringResource(R.string.tool_image_unavailable) })
    }
}

@Composable
internal fun DesktopImageThumb(
    path: String,
    label: String,
    ctx: RenderContext,
    origin: io.github.tianli0.switchtether.ui.files.ImageOrigin = remember(path) { io.github.tianli0.switchtether.ui.files.ImageOrigin() },
    onOpen: (ImagePreview) -> Unit = { ctx.onViewImage?.invoke(it) },
) {
    var bytes by remember(path) { mutableStateOf<ByteArray?>(null) }
    var loading by remember(path) { mutableStateOf(true) }
    val load by androidx.compose.runtime.rememberUpdatedState(ctx.onLoadImageBytes)
    androidx.compose.runtime.LaunchedEffect(path, ctx.online) {
        if (bytes == null) {
            loading = true
            bytes = load?.invoke(path)
            loading = false
        }
    }
    ImageThumb(
        bytes, label, origin = origin,
        placeholder = stringResource(if (loading) R.string.state_loading else R.string.tool_image_unavailable),
        onClick = { onOpen(ImagePreview(alt = label, bytes = bytes, path = path, origin = origin)) },
    )
}

@Composable
internal fun ImageThumb(bytes: ByteArray?, label: String?, onClick: () -> Unit, origin: io.github.tianli0.switchtether.ui.files.ImageOrigin? = null, placeholder: String? = null) {
    val thumb = io.github.tianli0.switchtether.ui.common.rememberThumbnail(bytes, 120.dp).value
    origin?.thumbnail = (thumb as? io.github.tianli0.switchtether.ui.common.Thumb.Ready)?.bitmap
    if (thumb is io.github.tianli0.switchtether.ui.common.Thumb.Decoding) {
        // Keeps the slot while decoding off the main thread, so the conversation does not jump.
        Box(Modifier.size(120.dp).clip(SquircleShape(10.dp)).background(LocalDevColors.current.codeBackground))
    } else if (thumb is io.github.tianli0.switchtether.ui.common.Thumb.Ready) {
        androidx.compose.foundation.Image(
            bitmap = thumb.bitmap,
            contentDescription = label ?: stringResource(R.string.render_image_preview),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier
                .size(120.dp)
                .then(if (origin != null) Modifier.trackLightboxOrigin(origin, 10.dp) else Modifier)
                .clip(SquircleShape(10.dp))
                .border(1.dp, COUITheme.colorScheme.dividerLine, SquircleShape(10.dp))
                .clickable(role = Role.Image, onClick = onClick),
        )
    } else if (label != null) {
        Box(
            Modifier
                .clip(SquircleShape(10.dp))
                .background(LocalDevColors.current.codeBackground)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            SubtleMeta(placeholder ?: "[image: $label]")
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Rows
// ---------------------------------------------------------------------------------------------

@Composable
private fun durationLabel(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(1)
    return if (s < 60) stringResource(R.string.duration_seconds, s.toInt())
    else stringResource(R.string.duration_minutes, (s / 60).toInt(), (s % 60).toInt())
}

/**
 * A sub-agent launched by the Agent/Task tool. Background agents start `running` and are updated
 * in place when their task notification arrives (status, summary, result, tool uses, duration).
 * The arrow opens the result; nested steps, when the desktop sends any, have their own toggle.
 */
@Composable
fun Subagent(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    val dev = LocalDevColors.current
    val status = StepStatus.parse(d.str("status"))
    // Without the bookkeeping Claude Code adds for the model (usage, "agentId: … use SendMessage").
    val result = d.str("result")?.let { io.github.tianli0.switchtether.remote.session.ToolView.cleanAgentResult(it) }?.takeIf { it.isNotBlank() }
    val summary = (d.str("summary") ?: d.str("message"))?.takeIf { it.isNotBlank() }
    val running = status == StepStatus.Running || status == StepStatus.Pending
    val hasBody = result != null || summary != null || running
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    val subtitle = listOfNotNull(
        d.str("agentType")?.takeIf { it.isNotBlank() } ?: stringResource(R.string.render_subagent),
        if (d.bool("background") == true) stringResource(R.string.subagent_background) else null,
        d.long("toolUses")?.takeIf { it > 0 }?.let { stringResource(R.string.subagent_tool_uses, it.toInt()) },
        d.long("durationMs")?.takeIf { it > 0 }?.let { durationLabel(it) },
        shortClock(item.event.ts).ifEmpty { null },
    ).joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        CollapsibleRow(
            icon = AppIcons.SubAgent,
            iconTint = if (status == StepStatus.Failed) dev.danger else COUITheme.colorScheme.primary,
            title = d.str("description")?.takeIf { it.isNotBlank() } ?: stringResource(R.string.render_subagent),
            subtitle = subtitle,
            expanded = open,
            onToggle = { if (hasBody) open = !open },
            toggleLabel = stringResource(R.string.render_toggle),
            titleMaxLines = if (open) 4 else 2,
            modifier = Modifier.animateContentSize(HeaderResize),
            showArrow = hasBody,
        ) {
            if (status != StepStatus.Unknown) StepStatusIndicator(status, stepStatusLabel(status))
            if (item.hasChildren) {
                io.github.tianli0.switchtether.ui.components.SubStepsToggle(
                    text = if (ctx.isCollapsed(item.key)) stringResource(R.string.render_expand_sub) else stringResource(R.string.render_collapse_sub),
                    onClick = { ctx.onToggleCollapse(item.key) },
                )
            }
        }
        ExpandBody(open && hasBody) {
            Column(Modifier.padding(start = 50.dp, end = 12.dp, bottom = 10.dp)) {
                if (summary != null && summary != result) {
                    SectionLabel(stringResource(R.string.subagent_summary))
                    Text(summary, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceSecondary)
                }
                if (result != null) {
                    SectionLabel(stringResource(R.string.subagent_result))
                    SelectionContainer { MarkdownView(result, onLinkClick = ctx.onLink) }
                    if (d.bool("resultTruncated") == true) SubtleMeta(stringResource(R.string.subagent_result_truncated), Modifier.padding(top = 4.dp))
                } else if (running) {
                    Text(stringResource(R.string.subagent_waiting_result), style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.size(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    RunInBackgroundAction(item, ctx, Modifier.padding(top = 6.dp))
                }
            }
        }
        ExpandBody(!open && summary != null && !running) {
            Text(
                summary.orEmpty(),
                style = COUITheme.textStyles.footnote2,
                color = if (status == StepStatus.Failed) dev.danger else COUITheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 50.dp, end = 12.dp, bottom = 8.dp),
            )
        }
        // Claude Code keeps every sub-agent's own transcript: show its branch (latest steps while
        // it runs) and open the whole process, like expanding a Task in Claude Code.
        val agentId = d.str("agentId")?.takeIf { it.isNotBlank() }
        if (agentId != null && ctx.agent in io.github.tianli0.switchtether.ui.sessions.SUBAGENT_AGENTS) {
            SubagentBranchPreview(agentId, running, d.str("description"), ctx)
        }
    }
}

@Composable
fun statusStateLabel(state: String?): String = when (state) {
    "running", "busy" -> stringResource(R.string.render_status_running)
    "waiting_approval" -> stringResource(R.string.render_status_waiting_approval)
    "waiting_input" -> stringResource(R.string.render_status_waiting_input)
    "completed" -> stringResource(R.string.render_status_completed)
    "error" -> stringResource(R.string.render_status_error)
    "idle" -> stringResource(R.string.render_status_idle)
    "interrupted" -> stringResource(R.string.step_interrupted)
    null -> ""
    else -> state
}

@Composable
fun StatusRow(item: RenderItem) {
    val d = item.event.data
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        // Claude Code's "[Request interrupted by user…]" marker is a sentence of its own, not a detail to quote.
        val byUser = d.str("state") == "interrupted" && d.str("detail")?.startsWith("[Request interrupted by user") == true
        val head = if (byUser) stringResource(R.string.render_status_user_interrupted) else statusStateLabel(d.str("state"))
        SubtleMeta(listOfNotNull(head.ifEmpty { null }, d.str("detail").takeUnless { byUser }, shortClock(item.event.ts).ifEmpty { null }).joinToString(" · "), align = TextAlign.Center)
    }
}

/** Stack-trace frames, Python tracebacks, exception names or a JSON body: shown in the code face. */
private val ERROR_CODE_HINT = Regex("""(?m)^\s+at |Traceback|Exception:|^\s*\{""")

@Composable
fun ErrorRow(item: RenderItem) {
    val dev = LocalDevColors.current
    TimelineCard(border = dev.danger.copy(alpha = 0.6f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Info, contentDescription = null, tint = dev.danger, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.render_error), style = COUITheme.textStyles.footnote1, fontWeight = FontWeight.Medium, color = dev.danger, modifier = Modifier.weight(1f))
            SubtleMeta(shortClock(item.event.ts))
        }
        val message = item.event.data.str("message", "text").orEmpty()
        // A sentence reads as text; only output that looks like a log or a trace keeps the code face.
        val looksLikeCode = message.lines().size > 2 || ERROR_CODE_HINT.containsMatchIn(message)
        SelectionContainer {
            Text(
                message,
                style = if (looksLikeCode) DevType.code else COUITheme.textStyles.body2,
                color = if (looksLikeCode) dev.danger else COUITheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun CodexTurnDiff(item: RenderItem) {
    val d = item.event.data
    val diff = d.str("diff").orEmpty()
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    TimelineCard(modifier = Modifier.padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.render_codex_diff), style = COUITheme.textStyles.footnote1, modifier = Modifier.weight(1f))
            Text("+${d.long("additions") ?: 0}", color = LocalDevColors.current.ok, style = DevType.codeSmall)
            Spacer(Modifier.size(8.dp))
            Text("−${d.long("deletions") ?: 0}", color = LocalDevColors.current.danger, style = DevType.codeSmall)
            Spacer(Modifier.size(8.dp))
            ExpandArrow(expanded = open, durationMillis = io.github.tianli0.switchtether.ui.sessions.ROW_EXPAND_MS)
        }
        ExpandBody(open) {
            Column {
                val moreFmt = stringResource(R.string.render_show_more_lines)
                DiffView(diff, showMoreLabel = { n -> moreFmt.format(n) })
                if (d.bool("truncated") == true) SubtleMeta(stringResource(R.string.render_diff_truncated))
            }
        }
    }
}

@Composable
fun SystemRow(item: RenderItem) {
    val d = item.event.data
    val dev = LocalDevColors.current
    val subtype = d.str("subtype")
    val rawText = d.str("text").orEmpty()
    if (subtype == "turn_diff") return CodexTurnDiff(item)
    // Command output (e.g. Codex /status, /mcp) can be multi-line: show in a clean selectable card instead of truncating at 4 lines.
    if (subtype == "command" && rawText.isNotBlank()) {
        TimelineCard(modifier = Modifier.padding(vertical = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.Terminal, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.render_command_output), style = COUITheme.textStyles.footnote1, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.weight(1f))
                SubtleMeta(shortClock(item.event.ts))
            }
            SelectionContainer {
                Text(
                    rawText,
                    style = DevType.codeSmall,
                    color = COUITheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        return
    }
    val autoReviewRunning = subtype == "auto_review" && (d.str("status") == "inProgress" || item.event.streaming)
    val label = when (subtype) {
        // Known desktop notices are shown in the app language instead of the server's English.
        "codex_sleep" -> stringResource(
            when (d.str("status")) {
                "running" -> R.string.render_codex_sleep
                "interrupted" -> R.string.render_codex_sleep_cancelled
                else -> R.string.render_codex_slept
            },
            d.long("durationMs") ?: 0L,
        )
        "codex_delivery" -> stringResource(if (d.str("deliveryKind") == "automation") R.string.render_codex_automation else R.string.render_codex_delegation, rawText)
        "terminal_input" -> stringResource(R.string.render_codex_terminal_input)
        "strict_review" -> stringResource(R.string.render_codex_strict_review)
        "auth_recovery" -> stringResource(if (d.str("status") == "running") R.string.render_codex_auth else R.string.render_codex_auth_done)
        "safety_buffering" -> stringResource(if (d.str("status") == "running") R.string.render_codex_check else R.string.render_codex_check_done)
        "mcp_status" -> stringResource(if (d.str("status") == "authenticated") R.string.render_codex_mcp_ready else R.string.render_codex_mcp_failed, rawText)
        "environment" -> stringResource(if (d.bool("connected") == true) R.string.render_codex_connected else R.string.render_codex_disconnected)
        "reverted" -> stringResource(R.string.render_codex_reverted)
        "archive" -> stringResource(if (d.bool("archived") == true) R.string.render_codex_archived else R.string.render_codex_restored)
        "queue_changed" -> stringResource(R.string.render_codex_queue)
        "attachment_changed" -> stringResource(if (d.bool("removed") == true) R.string.render_codex_detached else R.string.render_codex_attached)
        "suggestion" -> stringResource(R.string.render_codex_suggestion, rawText)
        "realtime" -> stringResource(
            when (d.str("status")) {
                "started" -> R.string.render_codex_voice_started
                "error" -> R.string.render_codex_voice_error
                else -> R.string.render_codex_voice_ended
            },
        )
        "continued" -> stringResource(R.string.render_system_continued)
        "turn_stopped" -> stringResource(R.string.render_system_turn_stopped)
        "task_notification" -> stringResource(R.string.render_system_task, rawText)
        "init" -> {
            val detail = d.str("model")?.takeIf { it.isNotBlank() }
                ?: rawText.substringAfter(" · ", "").takeIf { it.isNotBlank() }
            stringResource(R.string.render_system_init) + (detail?.let { " · $it" } ?: "")
        }
        "compacted" -> stringResource(R.string.render_system_compacted)
        "review" -> {
            val detail = rawText.removePrefix("Review started:").trim()
            if (detail.isNotEmpty() && detail != "Code review started") stringResource(R.string.render_system_review_detail, detail)
            else stringResource(R.string.render_system_review)
        }
        "goal" -> {
            val goal = d["goal"].obj()
            val objective = goal?.str("objective")?.takeIf { it.isNotBlank() }
            val goalStatus = goal?.str("status")
            when {
                objective == null || rawText.equals("Goal cleared", ignoreCase = true) -> stringResource(R.string.render_system_goal_cleared)
                goalStatus == "paused" -> stringResource(R.string.render_system_goal_paused, objective)
                goalStatus == "complete" -> stringResource(R.string.render_system_goal_complete, objective)
                goalStatus == "blocked" -> stringResource(R.string.render_system_goal_blocked, objective)
                goalStatus == "usageLimited" -> stringResource(R.string.render_system_goal_usage_limited, objective)
                goalStatus == "budgetLimited" -> stringResource(R.string.render_system_goal_budget_limited, objective)
                else -> stringResource(R.string.render_system_goal, objective)
            }
        }
        "auto_review" -> {
            val rationale = (d.str("rationale") ?: rawText).takeIf { it.isNotBlank() }
            val base = when (d.str("status")) {
                "inProgress" -> stringResource(R.string.render_system_auto_review_running)
                "approved" -> stringResource(R.string.render_system_auto_review_approved)
                "denied", "rejected" -> stringResource(R.string.render_system_auto_review_denied)
                "failed" -> stringResource(R.string.render_system_auto_review_failed)
                else -> rawText.ifBlank { stringResource(R.string.render_system_auto_review_running) }
            }
            if (rationale != null && rationale != base) "$base · $rationale" else base
        }
        "model_rerouted" -> {
            val detail = rawText.removePrefix("Model rerouted:").trim()
            if (detail.isNotEmpty()) stringResource(R.string.render_system_model_rerouted, detail) else rawText
        }
        "warning" -> rawText
        "retry" -> rawText.ifBlank { stringResource(R.string.render_system_retry) }
        "hook" -> {
            val eventName = d.str("eventName")?.takeIf { it.isNotBlank() }
            val body = listOfNotNull(eventName, rawText.takeIf { it.isNotBlank() }).joinToString(": ")
            if (body.isNotEmpty()) stringResource(R.string.render_system_hook, body) else stringResource(R.string.render_system_hook, "")
        }
        "info", "agent_message" -> rawText.ifBlank { stringResource(R.string.render_system, subtype.orEmpty()) }
        else -> stringResource(R.string.render_system, listOfNotNull(subtype, rawText.takeIf { it.isNotBlank() }).joinToString(": "))
    }
    val tint = when {
        subtype == "warning" -> dev.warn
        subtype == "auto_review" && d.str("status") in setOf("denied", "rejected") -> dev.warn
        subtype == "auto_review" && d.str("status") == "failed" -> dev.danger
        else -> COUITheme.colorScheme.onSurfaceVariantSummary
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = COUITheme.textStyles.footnote2,
            color = tint,
            textAlign = TextAlign.Center,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
            modifier = if (autoReviewRunning) Modifier.shimmer(true) else Modifier,
        )
    }
}

/**
 * What a turn used, once, under its reply (aligned with the reply's text): what the turn cost, its
 * tokens in and out, what came from the prompt cache and how long it ran — `¥0.42 · ↑20 ↓3.1K ·
 * 缓存 3.19M · 1 分 12 秒`. The turn's sums come from [RenderContext.turnUsageOf] (the conversation
 * keeps only a turn's last usage row); the cost is what the turn added, not Claude Code's running
 * total. A tap opens the cost sheet. Parts that are zero or unknown are left out.
 */
@Composable
fun UsageRow(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    val turn = ctx.turnUsageOf(item.key)
    val cacheRead = turn?.cacheReadTokens ?: d.long("cacheReadTokens") ?: 0L
    val rawInput = d.long("inputTokens") ?: 0L
    val input = turn?.inputTokens ?: if (ctx.agent == "codex") (rawInput - cacheRead).coerceAtLeast(0L) else rawInput
    val output = turn?.outputTokens ?: d.long("outputTokens") ?: 0L
    // Without the turn's sums there is no turn cost: the event's own `costUsd` is a running total.
    val cost = turn?.costUsd?.takeIf { it.isFinite() && it > 0 }
    val duration = (turn?.durationMs ?: d.long("durationMs"))?.takeIf { it >= 1_000 }
    val money = io.github.tianli0.switchtether.domain.LocalMoney.current
    val muted = COUITheme.colorScheme.onSurfaceVariantSummary
    val costText = cost?.let { Formatters.usd(it, money) }
    val tokens = stringResource(R.string.render_turn_tokens, Formatters.tokens(input), Formatters.tokens(output))
    val cache = cacheRead.takeIf { it > 0 }?.let { stringResource(R.string.render_turn_cache, Formatters.tokens(it)) }
    val time = duration?.let { io.github.tianli0.switchtether.ui.sessions.durationText(it) }
    val described = stringResource(
        R.string.render_turn_a11y,
        listOfNotNull(costText, stringResource(R.string.render_turn_tokens_a11y, Formatters.tokens(input), Formatters.tokens(output)), cache, time).joinToString("，"),
    )
    val line = androidx.compose.ui.text.buildAnnotatedString {
        costText?.let {
            withStyle(androidx.compose.ui.text.SpanStyle(color = COUITheme.colorScheme.onSurfaceSecondary, fontWeight = FontWeight.Medium)) { append(it) }
            append(USAGE_SEPARATOR)
        }
        append(listOfNotNull(tokens, cache, time).joinToString(USAGE_SEPARATOR))
    }
    val open = ctx.onOpenUsage
    Row(
        Modifier
            .padding(start = 26.dp, top = 2.dp)
            .clip(SquircleShape(10.dp))
            .then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier)
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .clearAndSetSemantics { contentDescription = described }
            .testTag("turn-usage"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(line, style = COUITheme.textStyles.footnote2, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * How long a step has been running ("12 秒"), counting up every second while it shows (frame-gated:
 * nothing while the page is covered). From the step's own timestamp; nothing when it has none.
 */
@Composable
internal fun RunningFor(ts: String) {
    val start = remember(ts) { io.github.tianli0.switchtether.ui.sessions.rfcMs(ts) } ?: return
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis(), start) {
        while (true) {
            kotlinx.coroutines.delay(1_000)
            androidx.compose.runtime.withFrameMillis { }
            value = System.currentTimeMillis()
        }
    }
    val elapsed = (now - start).coerceAtLeast(0)
    if (elapsed < 1_000) return
    Text(
        io.github.tianli0.switchtether.ui.sessions.durationText(elapsed),
        style = COUITheme.textStyles.footnote2,
        color = COUITheme.colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
        modifier = Modifier.padding(end = 6.dp),
    )
}

/** Between the parts of a usage line. */
private const val USAGE_SEPARATOR = "  ·  "

@Composable
fun UiComponent(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    val name = d.str("component").orEmpty()
    val props = d["props"].obj() ?: JsonObject(emptyMap())
    val renderer = UiComponentRegistry.components[name] ?: BuiltinUiComponents.components[name]
    if (renderer != null) {
        TimelineCard { renderer(props, (d.long("version") ?: 1).toInt()) }
    } else {
        TimelineCard {
            SubtleMeta(stringResource(R.string.render_ui_unsupported, name))
            CodeBlockView(remember(props) { prettyJson(props).take(PREVIEW_CHARS) }, "json")
        }
    }
}

/** Generic fallback for unknown kinds: kind + structured JSON (never crashes, never hides data). */
@Composable
fun GenericEventCard(item: RenderItem) {
    TimelineCard {
        SubtleMeta(stringResource(R.string.render_unknown_kind, item.event.kind))
        CodeBlockView(remember(item.event.data) { prettyJson(item.event.data).take(PREVIEW_CHARS) }, "json")
    }
}

/** Small built-in `ui` components (namespace `core`). */
object BuiltinUiComponents {
    val components: Map<String, @Composable (JsonObject, Int) -> Unit> = mapOf(
        "core.progress" to { p, _ ->
            Column(Modifier.fillMaxWidth()) {
                Text(p.str("label").orEmpty(), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                LinearProgressIndicator(progress = (p.double("value") ?: 0.0).toFloat().coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        },
        "core.keyValue" to { p, _ ->
            Column(Modifier.fillMaxWidth()) {
                (p["rows"] as? JsonArray).orEmpty().mapNotNull { it.obj() }.forEach { r ->
                    Row {
                        Text(r.str("key").orEmpty(), style = DevType.codeSmall, color = LocalDevColors.current.gutter, modifier = Modifier.widthIn(min = 96.dp))
                        Text((r["value"] as? JsonPrimitive)?.content ?: prettyJson(r["value"]), style = DevType.codeSmall, color = COUITheme.colorScheme.onSurface)
                    }
                }
            }
        },
    )
}

/** Saves a [androidx.compose.runtime.snapshots.SnapshotStateMap] whose values are bundle-able (String, Boolean, Set<String>). */
internal fun <V : Any> stateMapSaver(): androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.snapshots.SnapshotStateMap<String, V>, Any> =
    androidx.compose.runtime.saveable.Saver(
        save = { m -> HashMap(m.mapValues { (_, v) -> if (v is Set<*>) ArrayList(v) else v }) },
        restore = { saved ->
            @Suppress("UNCHECKED_CAST")
            val m = saved as Map<String, Any>
            androidx.compose.runtime.mutableStateMapOf<String, V>().apply {
                m.forEach { (k, v) -> put(k, (if (v is List<*>) v.toSet() else v) as V) }
            }
        },
    )

/** A collapsible row's own height change (a line more or less) runs with its body's expand motion. */
internal val HeaderResize = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntSize>(
    io.github.tianli0.switchtether.ui.sessions.ROW_EXPAND_MS,
    easing = io.github.tianli0.switchtether.ui.sessions.RowExpandEasing,
)
