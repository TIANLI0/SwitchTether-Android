package io.github.tianli0.switchtether.ui.markdown

/*
 * A pragmatic CommonMark-ish block parser for agent output, rendered natively with Compose
 * (no WebView). Supported: ATX headings, paragraphs, fenced code (``` / ~~~ with language),
 * indented code, block quotes, ordered/unordered/task lists (nested by indentation), pipe tables,
 * thematic breaks. Inline syntax is handled by [InlineParser].
 */

enum class AlertKind { NOTE, TIP, IMPORTANT, WARNING, CAUTION }

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Code(val language: String?, val code: String) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class Alert(val kind: AlertKind, val blocks: List<MdBlock>) : MdBlock
    data class Math(val latex: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<ListItem>) : MdBlock
    data class Table(val header: List<String>, val align: List<Align>, val rows: List<List<String>>) : MdBlock
    data class Image(val alt: String, val url: String) : MdBlock
    data object Rule : MdBlock
}

data class ListItem(val checked: Boolean?, val blocks: List<MdBlock>)

enum class Align { START, CENTER, END }

object MarkdownParser {
    private val heading = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?(?:[ \\t]+#+)?[ \\t]*$")
    private val setext = Regex("^ {0,3}(=+|-+)[ \\t]*$")
    private val fence = Regex("^( {0,3})(`{3,}|~{3,})\\s*([^`\\s]*)?.*$")
    private val mathFence = Regex("^ {0,3}\\$\\$(.*)$")
    private val alertTag = Regex("^\\s*\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)](?:\\s+(.*))?$", RegexOption.IGNORE_CASE)
    private val rule = Regex("^ {0,3}((\\*[ \\t]*){3,}|(-[ \\t]*){3,}|(_[ \\t]*){3,})$")
    private val imageLine = Regex("^ {0,3}!\\[([^\\]]*)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)[ \\t]*$")
    private val bullet = Regex("^( *)([-*+])[ \\t]+(.*)$")
    private val ordered = Regex("^( *)(\\d{1,9})[.)][ \\t]+(.*)$")
    private val task = Regex("^\\[([ xX])][ \\t]+(.*)$")
    private val tableSep = Regex("^\\s*\\|?\\s*:?-{1,}:?\\s*(\\|\\s*:?-{1,}:?\\s*)*\\|?\\s*$")

    fun parse(markdown: String): List<MdBlock> = parseLines(normalize(markdown).split('\n'))

    internal fun normalize(markdown: String): String =
        if ('\r' in markdown) markdown.replace("\r\n", "\n").replace('\r', '\n') else markdown

    /**
     * Finds the last index inside [text] right after a blank line (`\n\n`) that is outside any
     * fenced code block or display math block, and whose following line starts at column 0 (so
     * it cannot lazily continue a list item before the blank line). Returns 0 if no safe split exists.
     */
    internal fun findStableSplit(text: String): Int {
        var fenceChar = '\u0000'
        var fenceLen = 0
        var inMath = false
        var pos = 0
        var prevBlankEnd = -1
        var lastSafeSplit = 0
        while (pos <= text.length) {
            val nl = text.indexOf('\n', pos)
            val end = if (nl < 0) text.length else nl
            val line = text.substring(pos, end)
            val nextPos = if (nl < 0) text.length + 1 else nl + 1

            if (prevBlankEnd >= 0 && line.isNotBlank()) {
                // Next non-blank line after a blank line outside fences/math: safe if not indented.
                if (fenceChar == '\u0000' && !inMath && !line.startsWith(' ') && !line.startsWith('\t')) {
                    lastSafeSplit = prevBlankEnd
                }
                prevBlankEnd = -1
            }

            if (fenceChar != '\u0000') {
                val t = line.trim()
                if (t.length >= fenceLen && t.all { it == fenceChar }) {
                    fenceChar = '\u0000'
                    fenceLen = 0
                }
            } else if (inMath) {
                if (line.trim().endsWith("$$")) inMath = false
            } else {
                val fm = fence.matchEntire(line)
                if (fm != null) {
                    val m = fm.groupValues[2]
                    fenceChar = m[0]
                    fenceLen = m.length
                } else {
                    val mm = mathFence.matchEntire(line)
                    if (mm != null) {
                        val rest = mm.groupValues[1].trim()
                        val singleLine = rest.endsWith("$$") && rest.length >= 2
                        if (!singleLine) inMath = true
                    } else if (line.isBlank()) {
                        prevBlankEnd = if (nl < 0) text.length else nl + 1
                    }
                }
            }
            pos = nextPos
        }
        return lastSafeSplit
    }

    private fun parseLines(lines: List<String>): List<MdBlock> {
        val out = ArrayList<MdBlock>()
        var i = 0
        val para = StringBuilder()
        fun flush() {
            if (para.isNotBlank()) out += MdBlock.Paragraph(para.toString().trim())
            para.clear()
        }
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                flush(); i++; continue
            }
            val fm = fence.matchEntire(line)
            if (fm != null) {
                flush()
                val marker = fm.groupValues[2]
                val indent = fm.groupValues[1].length
                val lang = fm.groupValues[3].takeIf { it.isNotBlank() }
                val code = StringBuilder()
                i++
                while (i < lines.size) {
                    val l = lines[i]
                    val t = l.trim()
                    if (t.length >= marker.length && t.all { it == marker[0] }) {
                        i++
                        break
                    }
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(l.dropLeadingSpaces(indent))
                    i++
                }
                out += MdBlock.Code(lang, code.toString())
                continue
            }

            val mm = mathFence.matchEntire(line)
            if (mm != null) {
                flush()
                val rest = mm.groupValues[1].trim()
                if (rest.endsWith("$$") && rest.length >= 2) {
                    val body = rest.dropLast(2).trim()
                    if (body.isNotEmpty()) out += MdBlock.Math(body)
                    i++
                    continue
                }
                val body = StringBuilder()
                if (rest.isNotEmpty()) body.append(rest)
                i++
                while (i < lines.size) {
                    val l = lines[i]
                    val t = l.trim()
                    if (t == "$$") {
                        i++
                        break
                    }
                    if (t.endsWith("$$") && !t.endsWith("\\$$")) {
                        val before = t.dropLast(2).trimEnd()
                        if (before.isNotEmpty()) {
                            if (body.isNotEmpty()) body.append('\n')
                            body.append(before)
                        }
                        i++
                        break
                    }
                    if (body.isNotEmpty()) body.append('\n')
                    body.append(l)
                    i++
                }
                val latex = body.toString().trim()
                if (latex.isNotEmpty()) out += MdBlock.Math(latex)
                continue
            }

            val hm = heading.matchEntire(line)
            if (hm != null) {
                flush()
                out += MdBlock.Heading(hm.groupValues[1].length, hm.groupValues[2].trim())
                i++
                continue
            }

            if (para.isNotEmpty() && setext.matches(line)) {
                val level = if (line.trimStart().startsWith('=')) 1 else 2
                val text = para.toString().trim()
                para.clear()
                out += MdBlock.Heading(level, text)
                i++
                continue
            }

            if (rule.matches(line)) {
                flush(); out += MdBlock.Rule; i++; continue
            }

            val im = imageLine.matchEntire(line)
            if (im != null) {
                flush()
                out += MdBlock.Image(im.groupValues[1], im.groupValues[2].removePrefix("<").removeSuffix(">"))
                i++
                continue
            }

            if (line.trimStart().startsWith(">")) {
                flush()
                val inner = ArrayList<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    inner += lines[i].trimStart().removePrefix(">").removePrefix(" ")
                    i++
                }
                val am = inner.firstOrNull()?.let { alertTag.matchEntire(it) }
                if (am != null) {
                    val kind = AlertKind.valueOf(am.groupValues[1].uppercase())
                    val firstRemainder = am.groupValues[2].trim()
                    val bodyLines = if (firstRemainder.isNotEmpty()) listOf(firstRemainder) + inner.drop(1) else inner.drop(1)
                    out += MdBlock.Alert(kind, parseLines(bodyLines))
                } else {
                    out += MdBlock.Quote(parseLines(inner))
                }
                continue
            }

            if (line.contains('|') && i + 1 < lines.size && tableSep.matches(lines[i + 1]) && lines[i + 1].contains('-')) {
                flush()
                val header = splitRow(line)
                val align = splitRow(lines[i + 1]).map {
                    val t = it.trim()
                    when {
                        t.startsWith(":") && t.endsWith(":") -> Align.CENTER
                        t.endsWith(":") -> Align.END
                        else -> Align.START
                    }
                }
                i += 2
                val rows = ArrayList<List<String>>()
                while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                    rows += splitRow(lines[i]); i++
                }
                out += MdBlock.Table(header, align, rows)
                continue
            }

            val b = bullet.matchEntire(line)
            val o = ordered.matchEntire(line)
            if ((b != null || o != null) && (para.isEmpty() || line.startsWith(" ").not())) {
                flush()
                val (block, next) = parseList(lines, i)
                out += block
                i = next
                continue
            }

            if (line.startsWith("    ") && para.isEmpty()) {
                val code = StringBuilder()
                while (i < lines.size && (lines[i].startsWith("    ") || lines[i].isBlank())) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i].drop(4))
                    i++
                }
                out += MdBlock.Code(null, code.toString().trimEnd())
                continue
            }

            if (para.isNotEmpty()) para.append('\n')
            para.append(line.trim())
            i++
        }
        flush()
        return out
    }

    private fun parseList(lines: List<String>, startIndex: Int): Pair<MdBlock.ListBlock, Int> {
        val first = lines[startIndex]
        val orderedMatch = ordered.matchEntire(first)
        val isOrdered = orderedMatch != null
        val baseIndent = (orderedMatch ?: bullet.matchEntire(first))!!.groupValues[1].length
        val start = orderedMatch?.groupValues?.get(2)?.toIntOrNull() ?: 1
        val items = ArrayList<ListItem>()
        var i = startIndex
        while (i < lines.size) {
            val line = lines[i]
            val m = (if (isOrdered) ordered else bullet).matchEntire(line)
            if (m == null || m.groupValues[1].length != baseIndent) break
            val content = ArrayList<String>()
            content += m.groupValues[3]
            val contentIndent = baseIndent + m.groupValues[2].length + 1
            i++
            while (i < lines.size) {
                val l = lines[i]
                if (l.isBlank()) {
                    // blank line: continues the item only if the next line is indented further
                    val next = lines.getOrNull(i + 1)
                    if (next != null && next.leadingSpaces() > baseIndent && !next.isBlank()) {
                        content += ""; i++; continue
                    }
                    break
                }
                val ind = l.leadingSpaces()
                val isSibling = ind == baseIndent && ((if (isOrdered) ordered else bullet).matches(l))
                if (isSibling || (ind <= baseIndent && (bullet.matches(l) || ordered.matches(l)))) break
                if (ind < contentIndent && ind <= baseIndent) {
                    // lazy continuation of a paragraph
                    content += l.trim()
                } else {
                    content += l.dropLeadingSpaces(minOf(ind, contentIndent))
                }
                i++
            }
            var checked: Boolean? = null
            val firstLine = content.first()
            task.matchEntire(firstLine)?.let {
                checked = it.groupValues[1] != " "
                content[0] = it.groupValues[2]
            }
            items += ListItem(checked, parseLines(content))
        }
        return MdBlock.ListBlock(isOrdered, start, items) to i
    }

    private fun splitRow(row: String): List<String> {
        var r = row.trim()
        if (r.startsWith("|")) r = r.drop(1)
        if (r.endsWith("|") && !r.endsWith("\\|")) r = r.dropLast(1)
        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var k = 0
        while (k < r.length) {
            val c = r[k]
            if (c == '\\' && k + 1 < r.length && r[k + 1] == '|') {
                cur.append('|'); k += 2; continue
            }
            if (c == '|') {
                cells += cur.toString().trim(); cur.clear()
            } else {
                cur.append(c)
            }
            k++
        }
        cells += cur.toString().trim()
        return cells
    }

    private fun String.leadingSpaces(): Int {
        var n = 0
        for (c in this) if (c == ' ') n++ else if (c == '\t') n += 4 else break
        return n
    }

    private fun String.dropLeadingSpaces(max: Int): String {
        var k = 0
        while (k < length && k < max && this[k] == ' ') k++
        return substring(k)
    }
}

/**
 * Streaming-friendly memoizing cache for [MarkdownParser]. While an assistant message is growing,
 * blocks before the last top-level safe split point are parsed once and reused verbatim, so each
 * token only re-parses the trailing active block.
 */
class IncrementalMarkdownCache {
    private var lastNormalized: String = ""
    private var stablePrefix: String = ""
    private var stableBlocks: List<MdBlock> = emptyList()
    private var lastResult: List<MdBlock> = emptyList()

    fun parse(markdown: String): List<MdBlock> {
        val norm = MarkdownParser.normalize(markdown)
        if (norm == lastNormalized) return lastResult

        if (stablePrefix.isNotEmpty() && norm.startsWith(stablePrefix)) {
            val tail = norm.substring(stablePrefix.length)
            val tailSplit = MarkdownParser.findStableSplit(tail)
            if (tailSplit > 0) {
                val newlyStable = tail.substring(0, tailSplit)
                stablePrefix += newlyStable
                stableBlocks = stableBlocks + MarkdownParser.parse(newlyStable)
                val rem = tail.substring(tailSplit)
                lastNormalized = norm
                lastResult = if (rem.isBlank()) stableBlocks else stableBlocks + MarkdownParser.parse(rem)
                return lastResult
            }
            lastNormalized = norm
            lastResult = if (tail.isBlank()) stableBlocks else stableBlocks + MarkdownParser.parse(tail)
            return lastResult
        }

        val split = MarkdownParser.findStableSplit(norm)
        if (split > 0) {
            stablePrefix = norm.substring(0, split)
            stableBlocks = MarkdownParser.parse(stablePrefix)
            val tail = norm.substring(split)
            lastNormalized = norm
            lastResult = if (tail.isBlank()) stableBlocks else stableBlocks + MarkdownParser.parse(tail)
        } else {
            stablePrefix = ""
            stableBlocks = emptyList()
            lastNormalized = norm
            lastResult = MarkdownParser.parse(norm)
        }
        return lastResult
    }
}
