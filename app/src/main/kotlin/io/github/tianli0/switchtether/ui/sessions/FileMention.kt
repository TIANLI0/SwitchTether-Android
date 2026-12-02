package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.remote.protocol.FsEntry
import io.github.tianli0.switchtether.remote.protocol.SearchHit

/**
 * File reference autocomplete in the composer (`#path` anywhere, `@path` after whitespace, or
 * `@path` at the start when it matches no delegation agent): pure rules, unit-tested directly.
 */

/** An active file-mention token at the end of the composer draft. */
data class FileMentionToken(
    val trigger: Char,
    val startIndex: Int,
    val query: String,
)

/** One file or folder offered by the composer's file-reference popup. */
data class FileMentionSuggestion(
    val name: String,
    val relativePath: String,
    val fullPath: String,
    val isDir: Boolean,
)

/**
 * Extracts a trailing `#query` or `@query` token from [draft], or null when the cursor is not
 * completing a file reference.
 *
 * - `#…` works at the start of the draft or after any whitespace.
 * - `@…` works after any whitespace (mid-message, never conflicting with leading `@agent` delegation),
 *   and at index 0 only when [allowLeadingAt] is true (e.g. `@README` matches no delegation agent
 *   or delegation is not offered here).
 * - Never triggers inside an identifier or email address (`user@host`).
 */
fun fileMentionToken(draft: String, allowLeadingAt: Boolean = false): FileMentionToken? {
    if (draft.isEmpty()) return null
    if (draft.last().isWhitespace()) return null
    val ws = draft.indexOfLast { it.isWhitespace() }
    val tokenStart = ws + 1
    val trigger = draft[tokenStart]
    if (trigger != '#' && trigger != '@') return null
    val query = draft.substring(tokenStart + 1)
    if (trigger == '@' && tokenStart == 0) {
        if (!allowLeadingAt || query.isEmpty()) return null
    }
    return FileMentionToken(trigger = trigger, startIndex = tokenStart, query = query)
}

/** Normalises [fullPath] to a `/`-separated path relative to [cwd] when it sits inside [cwd]. */
fun relativeToCwd(fullPath: String, cwd: String?): String {
    val normFull = fullPath.replace('\\', '/').trimEnd('/')
    val normCwd = cwd?.replace('\\', '/')?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return normFull
    if (normFull.equals(normCwd, ignoreCase = true)) return "."
    val prefix = "$normCwd/"
    return if (normFull.startsWith(prefix, ignoreCase = true)) {
        normFull.substring(prefix.length)
    } else {
        normFull
    }
}

/** Parent folder of a relative path ("" for top-level files). */
fun fileMentionFolder(relativePath: String): String {
    val idx = relativePath.lastIndexOf('/')
    return if (idx <= 0) "" else relativePath.substring(0, idx)
}

/** Replaces the trailing [token] in [draft] with the chosen file's relative path plus a trailing space. */
fun applyFileMention(draft: String, token: FileMentionToken, suggestion: FileMentionSuggestion): String {
    val start = token.startIndex.coerceIn(0, draft.length)
    val raw = suggestion.relativePath.ifBlank { suggestion.name }
    val ref = if (raw.any { it.isWhitespace() }) "`$raw`" else raw
    return draft.substring(0, start) + ref + " "
}

/** Converts desktop `GET /v1/fs/search` hits into composer suggestions. */
fun searchHitsToFileMentions(hits: List<SearchHit>, cwd: String): List<FileMentionSuggestion> =
    hits.asSequence()
        .filter { it.path.isNotBlank() }
        .map { hit ->
            val rel = relativeToCwd(hit.path, cwd)
            val name = hit.name.ifBlank { rel.substringAfterLast('/') }
            val isDir = hit.path.endsWith("/") || hit.path.endsWith("\\")
            FileMentionSuggestion(name = name, relativePath = rel, fullPath = hit.path, isDir = isDir)
        }
        .distinctBy { it.relativePath }
        .toList()

/** Converts `GET /v1/fs/list` root entries into initial suggestions when the query is empty. */
fun listingToFileMentions(entries: List<FsEntry>, cwd: String, limit: Int = 15): List<FileMentionSuggestion> =
    entries.asSequence()
        .filter { !it.hidden && !it.sensitive && it.name.isNotBlank() }
        .sortedWith(compareBy<FsEntry>({ !it.isDir }, { it.name.lowercase() }))
        .take(limit)
        .map { e ->
            val rel = relativeToCwd(e.path, cwd).ifBlank { e.name }
            FileMentionSuggestion(name = e.name, relativePath = rel, fullPath = e.path, isDir = e.isDir)
        }
        .toList()
