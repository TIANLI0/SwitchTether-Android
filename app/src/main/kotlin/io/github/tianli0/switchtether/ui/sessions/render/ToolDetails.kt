package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.session.ToolFiles
import io.github.tianli0.switchtether.remote.session.ToolView
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.tianli0.switchtether.ui.markdown.MarkdownView
import io.github.tianli0.switchtether.ui.theme.DevType
import io.github.tianli0.switchtether.ui.theme.LocalDevColors

/** Rows of a list shown before "show N more". */
private const val LIST_PREVIEW = 8

/** Characters of a long text (a sub-agent prompt, a fetched page) shown before "show all". */
private const val TEXT_PREVIEW = 1_200

/**
 * A tool call's input as labelled fields (docs/ANDROID_UI.md): the search pattern, where, the
 * query, the page, the prompt — what was asked, in words, not as JSON.
 */
@Composable
internal fun ToolInputFields(fields: List<ToolView.Field>, ctx: RenderContext, modifier: Modifier = Modifier) {
    if (fields.isEmpty()) return
    val dev = LocalDevColors.current
    Column(
        modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(dev.codeBackground).padding(horizontal = 12.dp, vertical = 10.dp).testTag("tool-fields"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        fields.forEach { f -> FieldRow(f, ctx) }
    }
}

@Composable
private fun FieldRow(f: ToolView.Field, ctx: RenderContext) {
    val label = labelText(f)
    val v = f.value
    // Short values sit beside their label, as in a details list; long ones go under it.
    val inline = v is ToolView.Value.Text && !v.text.contains('\n') && v.text.length <= 48 ||
        v is ToolView.Value.Mode || v is ToolView.Value.Path
    if (inline) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            FieldLabel(label, Modifier.widthIn(min = 64.dp, max = 96.dp).padding(top = 1.dp))
            Spacer(Modifier.size(12.dp))
            Box(Modifier.weight(1f)) { FieldValue(v, ctx) }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FieldLabel(label)
            FieldValue(v, ctx)
        }
    }
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = modifier, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun labelText(f: ToolView.Field): String = when (f.label) {
    ToolView.Label.ACTION -> stringResource(R.string.tool_label_action)
    ToolView.Label.STATUS -> stringResource(R.string.tool_label_status)
    ToolView.Label.LOG -> stringResource(R.string.tool_label_log)
    ToolView.Label.PATTERN -> stringResource(R.string.tool_label_pattern)
    ToolView.Label.PATH -> stringResource(R.string.tool_label_path)
    ToolView.Label.FILE_FILTER -> stringResource(R.string.tool_label_file_filter)
    ToolView.Label.FILE_TYPE -> stringResource(R.string.tool_label_file_type)
    ToolView.Label.OUTPUT_MODE -> stringResource(R.string.tool_label_output_mode)
    ToolView.Label.OPTIONS -> stringResource(R.string.tool_label_options)
    ToolView.Label.QUERY -> stringResource(R.string.tool_label_query)
    ToolView.Label.URL -> stringResource(R.string.tool_label_url)
    ToolView.Label.PROMPT -> stringResource(R.string.tool_label_prompt)
    ToolView.Label.DESCRIPTION -> stringResource(R.string.tool_label_description)
    ToolView.Label.AGENT_TYPE -> stringResource(R.string.tool_label_agent_type)
    ToolView.Label.MODEL -> stringResource(R.string.tool_label_model)
    ToolView.Label.MESSAGE -> stringResource(R.string.tool_label_message)
    ToolView.Label.RECIPIENT -> stringResource(R.string.tool_label_recipient)
    ToolView.Label.SKILL -> stringResource(R.string.tool_label_skill)
    ToolView.Label.ARGUMENTS -> stringResource(R.string.tool_label_arguments)
    ToolView.Label.TOOLS -> stringResource(R.string.tool_label_tools)
    ToolView.Label.ALLOWED_DOMAINS -> stringResource(R.string.tool_label_allowed_domains)
    ToolView.Label.BLOCKED_DOMAINS -> stringResource(R.string.tool_label_blocked_domains)
    ToolView.Label.NAME -> stringResource(R.string.tool_label_name)
    ToolView.Label.TASK -> stringResource(R.string.tool_label_task)
    ToolView.Label.TODOS -> stringResource(R.string.tool_label_todos)
    ToolView.Label.CONTENT -> stringResource(R.string.tool_label_content)
    ToolView.Label.SERVER -> stringResource(R.string.tool_label_server)
    ToolView.Label.URI -> stringResource(R.string.tool_label_uri)
    ToolView.Label.OTHER -> f.key?.let { ToolView.humanize(it).replaceFirstChar { c -> c.uppercase() } }.orEmpty()
}

@Composable
private fun FieldValue(v: ToolView.Value, ctx: RenderContext) {
    val onSurface = COUITheme.colorScheme.onSurface
    when (v) {
        is ToolView.Value.TaskAction -> Text(taskActionText(v.action), style = COUITheme.textStyles.body2, color = onSurface)
        is ToolView.Value.TaskStatus -> Text(
            when (v.status.uppercase()) {
                "RUNNING", "STARTING" -> stringResource(R.string.step_running)
                "PENDING" -> stringResource(R.string.step_pending)
                "DONE", "COMPLETED", "FINISHED", "SUCCESS" -> stringResource(R.string.step_completed)
                "FAILED", "ERROR" -> stringResource(R.string.step_failed)
                "CANCELLED", "CANCELED", "KILLED", "STOPPED", "INTERRUPTED" -> stringResource(R.string.step_interrupted)
                "EMPTY" -> stringResource(R.string.tool_tasks_empty)
                else -> v.status
            },
            style = COUITheme.textStyles.body2,
            color = onSurface,
        )
        is ToolView.Value.Text -> SelectionContainer {
            if (v.mono) {
                Text(v.text, style = DevType.code, color = LocalDevColors.current.codeText)
            } else {
                Text(v.text, style = COUITheme.textStyles.body2, color = onSurface)
            }
        }
        is ToolView.Value.Markdown -> LongMarkdown(v.text, ctx)
        is ToolView.Value.Link -> Text(
            v.url,
            style = COUITheme.textStyles.body2,
            color = COUITheme.colorScheme.primary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(role = Role.Button) { ctx.onLink(v.url) },
        )
        // The name says which file or folder; where it is goes under it, cut from the start.
        is ToolView.Value.Path -> {
            val name = ToolFiles.name(v.path)
            val folder = ToolFiles.folder(v.path)
            if (name.isEmpty() || folder.isEmpty()) {
                SelectionContainer { Text(v.path, style = DevType.code, color = LocalDevColors.current.codeText) }
            } else {
                Column {
                    Text(name, style = COUITheme.textStyles.body2, color = onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(folder, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
            }
        }
        is ToolView.Value.Chips -> Chips(v.items)
        is ToolView.Value.Options -> Chips(v.items.map { (o, n) -> optionText(o, n) })
        is ToolView.Value.Mode -> Text(
            stringResource(
                when (v.mode) {
                    ToolView.OutputMode.CONTENT -> R.string.tool_mode_content
                    ToolView.OutputMode.FILES -> R.string.tool_mode_files
                    ToolView.OutputMode.COUNT -> R.string.tool_mode_count
                },
            ),
            style = COUITheme.textStyles.body2,
            color = onSurface,
        )
        is ToolView.Value.Todos -> Todos(v.items)
    }
}

@Composable
internal fun taskActionText(action: String): String = when (action.lowercase()) {
    "list" -> stringResource(R.string.tool_task_list)
    "status" -> stringResource(R.string.tool_task_status)
    "kill" -> stringResource(R.string.tool_task_kill)
    "send_input" -> stringResource(R.string.tool_task_input)
    else -> action
}

@Composable
private fun optionText(o: ToolView.Opt, n: Long?): String {
    val k = (n ?: 0L).toInt()
    return when (o) {
        ToolView.Opt.IGNORE_CASE -> stringResource(R.string.tool_opt_ignore_case)
        ToolView.Opt.LINE_NUMBERS -> stringResource(R.string.tool_opt_line_numbers)
        ToolView.Opt.MULTILINE -> stringResource(R.string.tool_opt_multiline)
        ToolView.Opt.CONTEXT -> stringResource(R.string.tool_opt_context, k)
        ToolView.Opt.BEFORE -> stringResource(R.string.tool_opt_before, k)
        ToolView.Opt.AFTER -> stringResource(R.string.tool_opt_after, k)
        ToolView.Opt.HEAD_LIMIT -> stringResource(R.string.tool_opt_head_limit, k)
        ToolView.Opt.OFFSET -> stringResource(R.string.tool_opt_offset, k)
    }
}

@Composable
private fun Chips(items: List<String>) {
    val accent = COUITheme.colorScheme.primary
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach {
            Text(
                it,
                style = COUITheme.textStyles.footnote1,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(SquircleShape(8.dp)).background(accent.copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun Todos(items: List<ToolView.Todo>) {
    val dev = LocalDevColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { t ->
            val done = t.status == "completed"
            val active = t.status == "in_progress" || t.status == "inProgress"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    when {
                        done -> Box(Modifier.size(14.dp).clip(CircleShape).background(dev.ok), contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Done, contentDescription = stringResource(R.string.step_completed), tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(10.dp))
                        }
                        active -> Box(Modifier.size(10.dp).clip(CircleShape).background(COUITheme.colorScheme.primary))
                        else -> Box(Modifier.size(10.dp).clip(CircleShape).background(COUITheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)))
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    t.text,
                    style = COUITheme.textStyles.body2,
                    color = if (done) COUITheme.colorScheme.onSurfaceVariantSummary else COUITheme.colorScheme.onSurface,
                    fontWeight = if (active) FontWeight.Medium else null,
                )
            }
        }
    }
}

/** Markdown that folds after [TEXT_PREVIEW] characters (a long prompt or page stays one tap away). */
@Composable
private fun LongMarkdown(text: String, ctx: RenderContext) {
    var all by rememberSaveable(text.hashCode()) { mutableStateOf(false) }
    val long = text.length > TEXT_PREVIEW
    val shown = if (all || !long) text else text.take(TEXT_PREVIEW).substringBeforeLast('\n', text.take(TEXT_PREVIEW)) + " …"
    Column {
        // Card text size, not the conversation's: it is a detail of a step.
        androidx.compose.runtime.CompositionLocalProvider(io.github.tianli0.switchtether.ui.markdown.LocalMarkdownBodyStyle provides COUITheme.textStyles.body2) {
            MarkdownView(shown, onLinkClick = ctx.onLink)
        }
        if (long) LinkButton(stringResource(if (all) R.string.tool_show_less else R.string.render_show_all), { all = !all })
    }
}

/**
 * A tool's output in its own shape: search results as links, found files as rows that open them,
 * grep matches by file with line numbers, a JSON answer as fields. False: nothing special, the
 * caller shows the text as it is.
 */
@Composable
internal fun ToolOutputView(out: ToolView.Output, ctx: RenderContext) {
    when (out) {
        is ToolView.Output.Links -> LinksOutput(out, ctx)
        is ToolView.Output.Files -> FilesOutput(out, ctx)
        is ToolView.Output.Matches -> MatchesOutput(out, ctx)
        is ToolView.Output.Counts -> CountsOutput(out, ctx)
        is ToolView.Output.ToolsLoaded -> Row(verticalAlignment = Alignment.CenterVertically) {
            FieldLabel(stringResource(R.string.tool_out_tools_loaded))
            Spacer(Modifier.size(8.dp))
            Chips(out.names)
        }
        is ToolView.Output.Markdown -> Box(Modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(LocalDevColors.current.codeBackground).padding(horizontal = 12.dp, vertical = 8.dp)) {
            LongMarkdown(out.text, ctx)
        }
        is ToolView.Output.Fields -> ToolInputFields(out.fields, ctx)
    }
}

@Composable
internal fun toolOutputSummary(out: ToolView.Output?): String? {
    val (label, count) = when (out) {
        is ToolView.Output.Links -> R.plurals.tool_out_links to out.links.size
        is ToolView.Output.Files -> R.plurals.tool_out_files to out.paths.size
        is ToolView.Output.Matches -> R.plurals.tool_out_matches to out.groups.sumOf { group -> group.lines.count { !it.context } }
        is ToolView.Output.Counts -> R.plurals.tool_out_matches to out.rows.sumOf { it.second }.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        else -> return null
    }
    return if (count == 0) stringResource(R.string.tool_out_no_results) else pluralStringResource(label, count, count)
}

@Composable
private fun OutputHeader(text: String, note: String?) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FieldLabel(text)
        if (note != null) {
            Spacer(Modifier.size(6.dp))
            Text("· $note", style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun <T> FoldedList(items: List<T>, key: String, row: @Composable (T) -> Unit) {
    var all by rememberSaveable(key) { mutableStateOf(false) }
    val shown = if (all) items else items.take(LIST_PREVIEW)
    shown.forEach { row(it) }
    if (items.size > LIST_PREVIEW) {
        LinkButton(
            if (all) stringResource(R.string.tool_show_less) else pluralStringResource(R.plurals.tool_show_more, items.size - LIST_PREVIEW, items.size - LIST_PREVIEW),
            { all = !all },
        )
    }
}

@Composable
private fun LinksOutput(out: ToolView.Output.Links, ctx: RenderContext) {
    Column(Modifier.fillMaxWidth()) {
        OutputHeader(pluralStringResource(R.plurals.tool_out_links, out.links.size, out.links.size), null)
        Column(Modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(LocalDevColors.current.codeBackground).padding(vertical = 4.dp)) {
            FoldedList(out.links, "links:${out.links.firstOrNull()?.url}") { l ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { ctx.onLink(l.url) }.heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 6.dp).testTag("tool-link"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AppIcons.Web, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.title ?: hostOf(l.url), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(displayUrl(l.url), style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        out.text?.let {
            Spacer(Modifier.size(8.dp))
            Box(Modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(LocalDevColors.current.codeBackground).padding(horizontal = 12.dp, vertical = 8.dp)) {
                LongMarkdown(it, ctx)
            }
        }
    }
}

private fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').removePrefix("www.")

private fun displayUrl(url: String): String = url.substringAfter("://").removePrefix("www.").trimEnd('/')

@Composable
private fun FileRow(path: String, ctx: RenderContext, trailing: String? = null) {
    val open = ctx.onOpenFile
    val name = ToolFiles.name(path).ifEmpty { path }
    val folder = ToolFiles.folder(path)
    Row(
        Modifier.fillMaxWidth()
            .then(if (open != null) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.render_open_file)) { open(path) } else Modifier)
            .heightIn(min = 40.dp).padding(horizontal = 12.dp, vertical = 5.dp).testTag("tool-file-row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.File, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (folder.isNotEmpty()) Text(folder, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        }
        if (trailing != null) {
            Spacer(Modifier.size(8.dp))
            Text(trailing, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
private fun FilesOutput(out: ToolView.Output.Files, ctx: RenderContext) {
    Column(Modifier.fillMaxWidth()) {
        if (out.paths.isEmpty()) {
            OutputHeader(stringResource(R.string.tool_out_no_results), out.note)
            return@Column
        }
        OutputHeader(pluralStringResource(R.plurals.tool_out_files, out.paths.size, out.paths.size), out.note)
        Column(Modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(LocalDevColors.current.codeBackground).padding(vertical = 4.dp)) {
            FoldedList(out.paths, "files:${out.paths.first()}:${out.paths.size}") { FileRow(it, ctx) }
        }
    }
}

@Composable
private fun CountsOutput(out: ToolView.Output.Counts, ctx: RenderContext) {
    Column(Modifier.fillMaxWidth()) {
        val total = out.rows.sumOf { it.second }.toInt()
        OutputHeader(pluralStringResource(R.plurals.tool_out_matches, total, total), out.note)
        Column(Modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(LocalDevColors.current.codeBackground).padding(vertical = 4.dp)) {
            FoldedList(out.rows, "counts:${out.rows.first().first}") { (p, n) -> FileRow(p, ctx, trailing = n.toString()) }
        }
    }
}

@Composable
private fun MatchesOutput(out: ToolView.Output.Matches, ctx: RenderContext) {
    val dev = LocalDevColors.current
    val total = out.groups.sumOf { g -> g.lines.count { !it.context } }
    Column(Modifier.fillMaxWidth()) {
        OutputHeader(pluralStringResource(R.plurals.tool_out_matches, total, total), out.note)
        Column(Modifier.fillMaxWidth().clip(SquircleShape(10.dp)).background(dev.codeBackground).padding(vertical = 4.dp)) {
            FoldedList(out.groups, "matches:${out.groups.first().path}:${out.groups.size}") { g ->
                g.path?.let { FileRow(it, ctx) }
                val numberWidth = (g.lines.maxOfOrNull { it.line ?: 0L } ?: 0L).toString().length
                Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 6.dp)) {
                    SelectionContainer {
                        Column {
                            g.lines.take(60).forEach { l ->
                                Row {
                                    Text(
                                        (l.line?.toString() ?: "").padStart(numberWidth),
                                        style = DevType.codeSmall,
                                        color = COUITheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (l.context) 0.6f else 1f),
                                        softWrap = false,
                                    )
                                    Spacer(Modifier.size(10.dp))
                                    Text(
                                        l.text,
                                        style = DevType.codeSmall,
                                        color = if (l.context) dev.codeText.copy(alpha = 0.6f) else dev.codeText,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
