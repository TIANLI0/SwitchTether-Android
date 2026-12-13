package io.github.tianli0.switchtether.remote.session

import io.github.tianli0.switchtether.remote.protocol.arr
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Harness / IDE blocks that Claude Code adds to a user turn (`<ide_opened_file>`, `<system-reminder>`…).
 *
 * Current desktops strip them and send what they said as `data.context`; this is the same cleanup for
 * events from older desktop builds, so a chat bubble never shows raw tags.
 */
object InjectedText {
    data class Context(val kind: String, val path: String, val lines: String? = null) {
        val fileName: String get() = path.substringAfterLast('/').substringAfterLast('\\')
    }

    data class Cleaned(val text: String, val context: List<Context>)

    private val TAGS = listOf("system-reminder", "ide_opened_file", "ide_selection", "ide_diagnostics", "browser_instruction")
    private val OPENED = Regex("""opened the file (.+?) in the IDE""")
    private val SELECTED = Regex("""the lines (\d+) to (\d+) from ([^\n]+?):?\s*(\n|$)""")

    /** Codex appends its internal memory citations after the assistant's answer. */
    fun withoutCodexMemoryCitation(text: String, streaming: Boolean): String {
        val open = "<oai-mem-citation>"
        val close = "</oai-mem-citation>"
        val entries = "<citation_entries>"
        val start = text.lastIndexOf(open)
        if (start < 0 || (start > 0 && text[start - 1] != '\n')) return text
        val footer = text.substring(start + open.length).trim()
        val complete = footer.startsWith(entries) && "</citation_entries>" in footer && footer.endsWith(close)
        val pending = streaming && !footer.contains(close) &&
            (entries.startsWith(footer) || footer.startsWith(entries))
        return if (complete || pending) text.substring(0, start).trimEnd() else text
    }

    data class Prompt(val title: String, val options: List<String>)

    /** Async Codex messages include both a Markdown fallback and structured choices. */
    fun prompts(data: JsonObject): List<Prompt> = data["questions"].arr().orEmpty().mapNotNull { entry ->
        val question = entry.obj() ?: return@mapNotNull null
        val title = question.str("title", "question", "prompt", "text").orEmpty()
        val options = question["options"].arr().orEmpty().mapNotNull {
            it.obj()?.str("label") ?: (it as? JsonPrimitive)?.contentOrNull
        }
        Prompt(title, options).takeIf { title.isNotBlank() || options.isNotEmpty() }
    }

    fun repeatsPrompts(text: String, prompts: List<Prompt>): Boolean =
        prompts.isNotEmpty() && text.trim().replace("\r\n", "\n") == prompts.joinToString("\n\n") { prompt ->
            prompt.title + prompt.options.joinToString("") { "\n- $it" }
        }

    fun clean(raw: String): Cleaned {
        if ('<' !in raw) return Cleaned(raw.trim(), emptyList())
        var text = raw
        val context = ArrayList<Context>()
        for (tag in TAGS) {
            val open = "<$tag>"
            val close = "</$tag>"
            while (true) {
                val start = text.indexOf(open)
                if (start < 0) break
                val end = text.indexOf(close, start + open.length)
                val inner = if (end < 0) text.substring(start + open.length) else text.substring(start + open.length, end)
                when (tag) {
                    "ide_opened_file" -> OPENED.find(inner)?.let { context += Context("file", it.groupValues[1].trim()) }
                    "ide_selection" -> SELECTED.find(inner)?.let {
                        context += Context("selection", it.groupValues[3].trim(), "${it.groupValues[1]}-${it.groupValues[2]}")
                    }
                }
                text = text.substring(0, start) + if (end < 0) "" else text.substring(end + close.length)
            }
        }
        return Cleaned(text.trim(), context)
    }
}
