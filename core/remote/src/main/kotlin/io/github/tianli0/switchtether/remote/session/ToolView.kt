package io.github.tianli0.switchtether.remote.session

import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.arr
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * How a tool call reads on the phone: its input as labelled fields and its output as links, file
 * lists or text — never a JSON dump. Covers the tools of Claude Code, Codex, OpenCode, DeepSeek
 * Harness and Antigravity by their names, and any other tool (MCP, new built-ins) by its keys.
 * Pure: the UI maps [Label] / [Opt] / [OutputMode] to strings.
 */
object ToolView {
    fun exitCode(call: JsonObject, result: JsonObject? = null): Long? =
        result?.long("exitCode", "exit_code") ?: call.long("exitCode", "exit_code")

    fun failedResult(result: JsonObject): Boolean =
        result.bool("isError") == true || exitCode(result)?.let { it != 0L } == true

    /** A partial result is output progress. Only the final result can settle the call. */
    fun status(item: RenderItem): String? =
        status(item.event.data, item.attachedResult?.takeUnless { it.streaming }?.data)

    fun status(call: JsonObject, result: JsonObject? = null): String? {
        val reported = call.str("status")
        return when {
            reported == "denied" || reported == "interrupted" -> reported
            result?.let(::failedResult) == true || exitCode(call, result)?.let { it != 0L } == true -> "failed"
            result == null || call.bool("background") == true -> reported
            reported == "completed" || reported == "failed" -> reported
            else -> "completed"
        }
    }

    enum class Label {
        PATTERN, PATH, FILE_FILTER, FILE_TYPE, OUTPUT_MODE, OPTIONS, QUERY, URL, PROMPT, DESCRIPTION,
        AGENT_TYPE, MODEL, MESSAGE, RECIPIENT, SKILL, ARGUMENTS, TOOLS, ALLOWED_DOMAINS, BLOCKED_DOMAINS,
        NAME, TASK, TODOS, CONTENT, SERVER, URI, ACTION, STATUS, LOG, OTHER,
    }

    /** Search options shown as chips (Grep flags and their OpenCode / dsh equivalents). */
    enum class Opt { IGNORE_CASE, LINE_NUMBERS, MULTILINE, CONTEXT, BEFORE, AFTER, HEAD_LIMIT, OFFSET }

    enum class OutputMode { CONTENT, FILES, COUNT }

    sealed interface Value {
        data class Text(val text: String, val mono: Boolean = false) : Value
        data class Markdown(val text: String) : Value
        data class Link(val url: String) : Value
        data class Path(val path: String) : Value
        data class Chips(val items: List<String>) : Value
        data class Options(val items: List<Pair<Opt, Long?>>) : Value
        data class Mode(val mode: OutputMode) : Value
        data class Todos(val items: List<Todo>) : Value
        data class TaskAction(val action: String) : Value
        data class TaskStatus(val status: String) : Value
    }

    data class Todo(val text: String, val status: String?)

    /** [key] is the input's own key (shown for [Label.OTHER]). */
    data class Field(val label: Label, val value: Value, val key: String? = null)

    data class LinkItem(val title: String?, val url: String)

    data class MatchLine(val line: Long?, val text: String, val context: Boolean = false)

    data class MatchGroup(val path: String?, val lines: List<MatchLine>)

    sealed interface Output {
        /** Web search: the query line, the result links, and what the agent was told about them. */
        data class Links(val links: List<LinkItem>, val text: String?) : Output
        data class Files(val paths: List<String>, val note: String?) : Output
        data class Matches(val groups: List<MatchGroup>, val note: String?) : Output
        data class Counts(val rows: List<Pair<String, Long>>, val note: String?) : Output
        data class ToolsLoaded(val names: List<String>) : Output
        data class Markdown(val text: String) : Output
        data class Fields(val fields: List<Field>) : Output
    }

    // ---------------------------------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------------------------------

    /** Keys the card already shows elsewhere (title, command block, file row) or that mean nothing to a reader. */
    private val HIDDEN_KEYS = setOf("run_in_background", "timeout", "dangerouslyDisableSandbox", "callId", "call_id")

    private fun toolName(name: String?): String = when (val lower = name.orEmpty().lowercase()) {
        "grep_search" -> "grep"
        "find_by_name" -> "glob"
        "list_dir" -> "ls"
        "search_web", "web_search" -> "websearch"
        "read_url_content", "web_fetch" -> "webfetch"
        "invoke_subagent" -> "spawn_agent"
        else -> lower
    }

    fun categoryFor(name: String?, category: String?): String? =
        categoryOf(name)?.takeIf { category == null || category == "other" || it == "web" } ?: category

    /**
     * Labelled fields of a tool call's input, in reading order. Known keys get their own label and
     * shape; unknown keys keep their name. Empty input → empty list.
     */
    fun inputFields(name: String?, reportedCategory: String?, input: JsonObject?): List<Field> {
        if (input == null || input.isEmpty()) return emptyList()
        val lower = toolName(name)
        val category = categoryFor(name, reportedCategory)
        val out = ArrayList<Field>()
        val used = HashSet<String>()
        fun take(vararg keys: String): Pair<String, JsonElement>? {
            for (k in keys) {
                val v = input[k] ?: continue
                if (v is JsonNull) continue
                used += k
                return k to v
            }
            return null
        }
        fun text(vararg keys: String): String? = take(*keys)?.second?.let { scalar(it) }?.takeIf { it.isNotBlank() }
        fun add(label: Label, value: Value?) {
            if (value != null) out += Field(label, value)
        }

        when {
            lower == "manage_task" -> {
                add(Label.ACTION, text("Action", "action")?.let { Value.TaskAction(AgyTaskView.decode(it).lowercase()) })
                add(Label.TASK, text("TaskId", "taskId", "task_id")?.let { Value.Text(AgyTaskView.decode(it), mono = true) })
                add(Label.CONTENT, (take("Input", "input")?.second as? JsonPrimitive)?.contentOrNull?.let {
                    Value.Text(AgyTaskView.decode(it), mono = true)
                })
            }
            lower == "toolsearch" -> {
                val q = text("query").orEmpty()
                if (q.startsWith("select:")) {
                    add(Label.TOOLS, Value.Chips(q.removePrefix("select:").split(',').map { it.trim() }.filter { it.isNotEmpty() }))
                } else if (q.isNotBlank()) {
                    add(Label.QUERY, Value.Text(q))
                }
                take("max_results")
            }
            lower == "subagenthandback" -> add(Label.MESSAGE, text("message")?.let { Value.Markdown(it) })
            lower in setOf("skill") -> {
                add(Label.SKILL, text("skill", "name", "command")?.let { Value.Text(it, mono = true) })
                add(Label.ARGUMENTS, text("args", "arguments")?.let { Value.Text(it) })
            }
            lower == "sendmessage" || lower == "send_input" || lower == "sendinput" || lower == "send_message" -> {
                add(Label.RECIPIENT, text("to", "id", "agent_id", "target")?.let { Value.Text(it, mono = true) })
                add(Label.MESSAGE, text("message", "content", "summary", "prompt")?.let { Value.Markdown(it) })
            }
            lower == "todowrite" || lower == "update_plan" || lower == "todo_write" || lower == "todo" || lower == "todowrite_tool" -> {
                val items = (take("todos", "plan", "items")?.second as? JsonArray)?.mapNotNull { e ->
                    val o = e.obj() ?: return@mapNotNull null
                    val t = o.str("content", "step", "text", "title", "activeForm") ?: return@mapNotNull null
                    Todo(t, o.str("status"))
                }.orEmpty()
                if (items.isNotEmpty()) add(Label.TODOS, Value.Todos(items))
                take("explanation")?.let { (_, v) -> scalar(v)?.takeIf { it.isNotBlank() }?.let { add(Label.DESCRIPTION, Value.Markdown(it)) } }
            }
            lower in setOf("agent", "task", "spawn_agent", "spawnagent") || (category == "task" && input["prompt"] != null) -> {
                add(Label.DESCRIPTION, text("description", "task_name")?.let { Value.Text(it) })
                add(Label.AGENT_TYPE, text("subagent_type", "subagentType", "agent_type")?.let { Value.Text(it) })
                add(Label.MODEL, text("model")?.let { Value.Text(it) })
                add(Label.PROMPT, text("prompt", "Prompt", "message")?.let { Value.Markdown(it) })
            }
            lower in setOf("websearch", "web_search", "codesearch") || (category == "web" && input["query"] != null) -> {
                val action = take("action")?.second.obj()
                val query = text("query", "Query") ?: action?.str("query")
                add(Label.QUERY, query?.let { Value.Text(it) })
                val queries = take("queries")?.second ?: action?.get("queries")
                val additional = queries?.let { list(it) }.orEmpty().filter { it != query }.distinct()
                if (additional.isNotEmpty()) add(Label.QUERY, Value.Chips(additional))
                add(Label.URL, (text("url", "Url") ?: action?.str("url"))?.let { Value.Link(it) })
                add(Label.PATTERN, (text("pattern") ?: action?.str("pattern"))?.let { Value.Text(it, mono = true) })
                text("id")
                take("allowed_domains")?.let { (_, v) -> list(v)?.takeIf { it.isNotEmpty() }?.let { add(Label.ALLOWED_DOMAINS, Value.Chips(it)) } }
                take("blocked_domains")?.let { (_, v) -> list(v)?.takeIf { it.isNotEmpty() }?.let { add(Label.BLOCKED_DOMAINS, Value.Chips(it)) } }
                take("mode", "type", "numResults", "tokensNum", "status")
            }
            lower in setOf("webfetch", "web_fetch") -> {
                add(Label.URL, text("url", "Url", "URL")?.let { Value.Link(it) })
                add(Label.PROMPT, text("prompt")?.let { Value.Markdown(it) })
                take("format")
            }
            lower in setOf("grep", "glob", "ls", "list", "find", "search_files") || category == "search" -> {
                add(Label.PATTERN, text("pattern", "query", "regex", "Query", "Pattern")?.let { Value.Text(it, mono = true) })
                add(Label.PATH, text("path", "dir", "directory", "cwd", "SearchPath", "Directory", "Path")?.let { Value.Path(it) })
                add(Label.FILE_FILTER, take("glob", "include", "includes", "Includes", "Extensions")?.second?.let { filter ->
                    scalar(filter)?.let { Value.Text(it, mono = true) } ?: list(filter)?.let { Value.Chips(it) }
                })
                add(Label.FILE_TYPE, text("type")?.let { Value.Text(it, mono = true) })
                text("output_mode")?.let { m ->
                    when (m) {
                        "content" -> OutputMode.CONTENT
                        "files_with_matches" -> OutputMode.FILES
                        "count" -> OutputMode.COUNT
                        else -> null
                    }?.let { add(Label.OUTPUT_MODE, Value.Mode(it)) } ?: add(Label.OUTPUT_MODE, Value.Text(m))
                }
                val opts = ArrayList<Pair<Opt, Long?>>()
                fun flag(opt: Opt, vararg keys: String) {
                    take(*keys)?.second?.let { v ->
                        val p = v as? JsonPrimitive ?: return@let
                        when {
                            p.booleanOrNull == true -> opts += opt to null
                            p.booleanOrNull == false -> Unit
                            else -> p.contentOrNull?.toLongOrNull()?.takeIf { it > 0 }?.let { opts += opt to it }
                        }
                    }
                }
                flag(Opt.IGNORE_CASE, "-i", "ignore_case", "case_insensitive", "CaseInsensitive")
                flag(Opt.LINE_NUMBERS, "-n", "line_numbers")
                flag(Opt.MULTILINE, "multiline")
                flag(Opt.CONTEXT, "-C", "context")
                flag(Opt.BEFORE, "-B")
                flag(Opt.AFTER, "-A")
                flag(Opt.HEAD_LIMIT, "head_limit", "limit", "max_results")
                flag(Opt.OFFSET, "offset")
                if (opts.isNotEmpty()) add(Label.OPTIONS, Value.Options(opts))
                take("ignore")?.let { (_, v) -> list(v)?.takeIf { it.isNotEmpty() }?.let { out += Field(Label.OTHER, Value.Chips(it), key = "ignore") } }
            }
            category in setOf("read", "edit", "write") -> {
                // The file and the part read are on the card's file row.
                take("file_path", "path", "notebook_path", "file", "filePath")
                take("offset", "limit", "pages")
                for (k in listOf("old_string", "oldString", "new_string", "newString", "content", "new_source")) {
                    take(k)?.let { (key, v) -> scalar(v)?.takeIf { it.isNotEmpty() }?.let { out += Field(Label.OTHER, Value.Text(it, mono = true), key = key) } }
                }
            }
            lower.startsWith("listmcpresources") || lower.startsWith("readmcpresource") -> {
                add(Label.SERVER, text("server")?.let { Value.Text(it, mono = true) })
                add(Label.URI, text("uri")?.let { Value.Text(it, mono = true) })
            }
        }
        // Whatever is left (MCP tools, tools this table does not know): by key, in input order.
        for ((k, v) in input) {
            if (k in used || k in HIDDEN_KEYS || v is JsonNull) continue
            val value = generic(v) ?: continue
            out += Field(Label.OTHER, value, key = k)
        }
        return out
    }

    /** Category of a tool known only by name (approval requests carry no category). */
    fun categoryOf(name: String?): String? {
        val n = name ?: return null
        if (n.startsWith("mcp__")) return "mcp"
        return when (toolName(n)) {
            "grep", "glob", "ls", "list", "toolsearch", "codesearch" -> "search"
            "webfetch", "websearch" -> "web"
            "read", "read_file", "view_file", "view_image" -> "read"
            "edit", "multiedit", "notebookedit" -> "edit"
            "write" -> "write"
            "agent", "task", "spawn_agent", "spawnagent", "manage_task" -> "task"
            else -> null
        }
    }

    /** A value of an unknown key: text, a list of short items, or nested `key: value` lines. */
    private fun generic(v: JsonElement): Value? = when (v) {
        is JsonPrimitive -> v.contentOrNull?.takeIf { it.isNotBlank() }?.let { s ->
            when {
                s.startsWith("http://") || s.startsWith("https://") -> Value.Link(s)
                '\n' in s || s.length > 120 -> Value.Markdown(s)
                else -> Value.Text(s)
            }
        }
        is JsonArray -> if (v.isEmpty()) {
            null
        } else {
            list(v)?.let { Value.Chips(it) } ?: Value.Text(v.joinToString("\n") { e -> e.obj()?.let { inline(it) } ?: scalar(e).orEmpty() })
        }
        is JsonObject -> if (v.isEmpty()) null else Value.Text(inline(v))
    }

    /** `a: 1 · b: two` for a small nested object (deeper levels as their own text). */
    private fun inline(o: JsonObject): String = o.entries.filter { it.value !is JsonNull }.joinToString(" · ") { (k, e) ->
        val s = when (e) {
            is JsonPrimitive -> e.contentOrNull.orEmpty()
            is JsonArray -> list(e)?.joinToString(", ") ?: "[${e.size}]"
            is JsonObject -> "{${e.size}}"
        }
        "${humanize(k)}: $s"
    }

    /** A list of scalars as strings; null when it holds objects or arrays. */
    private fun list(v: JsonElement): List<String>? {
        val a = v as? JsonArray ?: return (v as? JsonPrimitive)?.contentOrNull?.let { listOf(it) }
        if (a.any { it !is JsonPrimitive }) return null
        return a.mapNotNull { (it as JsonPrimitive).contentOrNull?.takeIf { s -> s.isNotBlank() } }
    }

    private fun scalar(v: JsonElement): String? = (v as? JsonPrimitive)?.contentOrNull

    /** `output_mode` / `maxResults` → `output mode` / `max results`. */
    fun humanize(key: String): String = key.trim('-', '_')
        .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .replace('_', ' ')
        .lowercase()
        .ifEmpty { key }

    // ---------------------------------------------------------------------------------------------
    // Output
    // ---------------------------------------------------------------------------------------------

    /**
     * A tool's output in the shape it has: web search links, a file list, grep matches, loaded
     * tools, a JSON answer as fields, or text. Null: show it as it is (monospace).
     */
    fun output(name: String?, category: String?, input: JsonObject?, text: String?): Output? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        val lower = toolName(name)
        if (lower == "manage_task") return AgyTaskView.output(t)
        parseJson(t)?.let { json ->
            if (lower == "websearch") {
                val results = json.obj()?.let { it["results"] ?: it["links"] }
                val parsed = results?.let { jsonOutput(it) } as? Output.Links
                if (parsed != null) return parsed.copy(text = json.obj()?.str("text", "summary"))
            }
            jsonOutput(json)?.let { return it }
        }
        if (lower in setOf("websearch", "web_search") || t.startsWith("Web search results for query:")) {
            return webSearch(t) ?: Output.Markdown(t)
        }
        if (lower in setOf("webfetch", "web_fetch")) return Output.Markdown(t)
        if (lower == "glob" || lower == "ls" || lower == "list") return fileList(t)
        // Newer desktops name the loaded tools one per line (the `tool_reference` blocks).
        if (lower == "toolsearch") {
            val names = t.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (names.isNotEmpty() && names.all { TOOL_NAME.matches(it) }) return Output.ToolsLoaded(names)
        }
        if (lower == "grep") groupedMatches(t)?.let { return it }
        if (lower == "grep" || (category == "search" && (input?.str("pattern") != null || looksLikeMatches(t)))) {
            return when (input?.str("output_mode")) {
                "content" -> matches(t, input.str("path"))
                "count" -> counts(t)
                else -> if (looksLikeMatches(t)) matches(t, input?.str("path"))
                else if (input?.str("output_mode") == "files_with_matches" || name == "Grep" || COUNT_NOTE.matches(t.lineSequence().first())) fileList(t) else null
            }
        }
        if (category == "search" && looksLikeFileList(t)) return fileList(t)
        if (lower == "skill" || lower == "sendmessage" || lower == "todowrite" || lower == "subagenthandback") return Output.Markdown(t)
        return null
    }

    private fun parseJson(t: String): JsonElement? {
        if (!(t.startsWith("{") && t.endsWith("}")) && !(t.startsWith("[") && t.endsWith("]"))) return null
        return runCatching { ProtocolJson.parseToJsonElement(t) }.getOrNull()
    }

    private fun jsonOutput(json: JsonElement): Output? {
        if (json is JsonArray) {
            val tools = json.mapNotNull { it.obj()?.takeIf { o -> o.str("type") == "tool_reference" }?.str("tool_name") }
            if (tools.isNotEmpty() && tools.size == json.size) return Output.ToolsLoaded(tools)
            val texts = json.mapNotNull { it.obj()?.takeIf { o -> o.str("type") == "text" }?.str("text") }
            if (texts.isNotEmpty() && texts.size == json.size) return Output.Markdown(texts.joinToString("\n\n"))
            val links = json.mapNotNull { it.obj()?.let { o -> o.str("url")?.let { u -> LinkItem(o.str("title"), u) } } }
            if (links.isNotEmpty() && links.size == json.size) return Output.Links(links, null)
            return null
        }
        val o = json.obj() ?: return null
        // `{success, message}`-style answers: the message is the answer.
        val message = o.str("message", "result", "text", "output")
        if (message != null && o.keys.all { it in setOf("success", "ok", "message", "result", "text", "output", "status") }) {
            return Output.Markdown(message)
        }
        val fields = o.entries.mapNotNull { (k, v) -> generic(v)?.let { Field(Label.OTHER, it, key = k) } }
        return if (fields.isEmpty()) null else Output.Fields(fields)
    }

    /**
     * Claude Code's WebSearch result: `Web search results for query: "…"`, one or more
     * `Links: [{"title","url"}]` lines, then what the search returned in prose (and a reminder to
     * cite sources, meant for the model).
     */
    fun webSearch(t: String): Output.Links? {
        val links = ArrayList<LinkItem>()
        val rest = StringBuilder()
        for (line in t.lines()) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("Web search results for query:") -> Unit
                trimmed.startsWith("Links:") -> {
                    val arr = runCatching { ProtocolJson.parseToJsonElement(trimmed.removePrefix("Links:").trim()) }.getOrNull() as? JsonArray
                    if (arr == null) {
                        rest.appendLine(line)
                    } else {
                        arr.forEach { e -> e.obj()?.let { o -> o.str("url")?.let { u -> links += LinkItem(o.str("title")?.takeIf { it.isNotBlank() }, u) } } }
                    }
                }
                trimmed.startsWith("REMINDER:") -> Unit
                else -> rest.appendLine(line)
            }
        }
        if (links.isEmpty()) return null
        val text = rest.toString().trim().ifEmpty { null }
        return Output.Links(links.distinctBy { it.url }, text)
    }

    private val TOOL_NAME = Regex("""[A-Za-z][A-Za-z0-9_\-]{0,80}""")

    /** Notes that only repeat the count the card already shows. */
    private val COUNT_NOTE = Regex("""^Found \d+ (files?|total occurrences?.*)\.?$""", RegexOption.IGNORE_CASE)

    private fun notes(list: List<String>): String? = list.filterNot { COUNT_NOTE.matches(it) }.joinToString(" ").ifEmpty { null }

    private val NOTE = Regex("""^(Found \d+ (files?|total occurrences?.*)|No (files|matches) found|\(Results are truncated.*\)|.*\d+ (more )?(files|results) (truncated|omitted).*)\.?$""", RegexOption.IGNORE_CASE)

    private fun looksLikeFileList(t: String): Boolean {
        val lines = t.lines().map { it.trim() }.filter { it.isNotEmpty() && !NOTE.matches(it) }
        if (lines.isEmpty()) return false
        return lines.take(20).all { line ->
            ('\t' !in line) && !line.startsWith("total ") && (
                '/' in line || '\\' in line || FILE_EXT_LINE.matches(line)
                ) && line.length <= 240
        }
    }

    private val FILE_EXT_LINE = Regex("""^[^\s:]+\.[A-Za-z0-9]{1,10}$""")

    private fun fileList(t: String): Output.Files {
        val notes = ArrayList<String>()
        val paths = t.lines().map { it.trim() }.filter { it.isNotEmpty() }.filter { line ->
            if (NOTE.matches(line)) {
                notes += line
                false
            } else {
                true
            }
        }
        return Output.Files(paths, notes(notes))
    }

    private val GROUPED_HEADER = Regex("""Found \d+ matches?(?: in \d+ files?)?(?: \(showing first \d+\))?:?""")
    private val GROUPED_LINE = Regex("""\s*Line (\d+): ?(.*)""")

    /** OpenCode groups grep output under a file heading and indents each numbered match. */
    private fun groupedMatches(text: String): Output.Matches? {
        val lines = text.lineSequence().filter { it.isNotBlank() }.iterator()
        if (!lines.hasNext()) return null
        val header = lines.next().trim()
        if (!GROUPED_HEADER.matches(header)) return null
        val notes = mutableListOf<String>()
        if ("(showing first " in header) notes += header
        val groups = linkedMapOf<String, MutableList<MatchLine>>()
        var path: String? = null
        while (lines.hasNext()) {
            val line = lines.next()
            if (NOTE.matches(line.trim())) {
                notes += line.trim()
                continue
            }
            val match = GROUPED_LINE.matchEntire(line)
            if (match == null) {
                if (line.first().isWhitespace() || path?.let { groups[it].isNullOrEmpty() } == true) return null
                path = line.trim().removeSuffix(":")
            } else {
                val file = path ?: return null
                groups.getOrPut(file) { mutableListOf() } += MatchLine(match.groupValues[1].toLongOrNull(), match.groupValues[2])
            }
        }
        if (groups.isEmpty() || path !in groups) return null
        return Output.Matches(groups.map { (file, matches) -> MatchGroup(file, matches) }, notes(notes))
    }

    private val WITH_FILE = Regex("""^(.+?)([:-])(\d+)\2(.*)$""")
    private val LINE_ONLY = Regex("""^(\d+)([:-])(.*)$""")

    private fun looksLikeMatches(t: String): Boolean =
        t.lines().take(5).any { WITH_FILE.matches(it) || LINE_ONLY.matches(it) }

    /** Grep `content` output: `path:12:text` (or `12:text` for one file); context lines use `-`. */
    fun matches(t: String, singlePath: String?): Output? {
        val groups = LinkedHashMap<String?, ArrayList<MatchLine>>()
        val notes = ArrayList<String>()
        var parsed = 0
        var total = 0
        for (raw in t.lines()) {
            val line = raw.trimEnd()
            if (line.isBlank() || line == "--") continue
            if (NOTE.matches(line.trim())) {
                notes += line.trim()
                continue
            }
            total++
            val lm = LINE_ONLY.matchEntire(line)
            val fm = WITH_FILE.matchEntire(line)
            when {
                lm != null -> {
                    groups.getOrPut(singlePath) { ArrayList() } += MatchLine(lm.groupValues[1].toLongOrNull(), lm.groupValues[3], context = lm.groupValues[2] == "-")
                    parsed++
                }
                fm != null -> {
                    groups.getOrPut(fm.groupValues[1]) { ArrayList() } += MatchLine(fm.groupValues[3].toLongOrNull(), fm.groupValues[4], context = fm.groupValues[2] == "-")
                    parsed++
                }
                // `path:text` without line numbers (-n false), or a plain line.
                else -> {
                    val idx = line.indexOf(':', startIndex = if (line.length > 2 && line[1] == ':') 2 else 0)
                    if (idx > 0 && singlePath == null) {
                        groups.getOrPut(line.substring(0, idx)) { ArrayList() } += MatchLine(null, line.substring(idx + 1))
                    } else {
                        groups.getOrPut(singlePath) { ArrayList() } += MatchLine(null, line)
                    }
                }
            }
        }
        if (total == 0 || parsed * 2 < total) return null
        return Output.Matches(groups.map { (p, l) -> MatchGroup(p, l) }, notes(notes))
    }

    private val COUNT_LINE = Regex("""^(.+):(\d+)$""")

    private fun counts(t: String): Output? {
        val rows = ArrayList<Pair<String, Long>>()
        val notes = ArrayList<String>()
        for (line in t.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val m = COUNT_LINE.matchEntire(line)
            if (m != null) rows += m.groupValues[1] to (m.groupValues[2].toLongOrNull() ?: 0) else notes += line
        }
        if (rows.isEmpty()) return null
        return Output.Counts(rows, notes(notes))
    }

    /** Agent tool results carry bookkeeping for the model; the phone shows the report alone. */
    fun cleanAgentResult(text: String): String {
        var t = text.replace(Regex("""<usage>[\s\S]*?</usage>"""), "")
        t = t.lines().filterNot { l ->
            val s = l.trim()
            (s.startsWith("agentId:") && "SendMessage" in s) ||
                // Claude Code 2.1.33x: the report went to the caller as a message (SubagentHandback);
                // the tool result only says so. Older desktops pass that sentence on as the result.
                (s.startsWith("This agent's report was delivered to you as a message")) ||
                s.startsWith("Async agent launched successfully")
        }.joinToString("\n")
        return t.trim()
    }
}
