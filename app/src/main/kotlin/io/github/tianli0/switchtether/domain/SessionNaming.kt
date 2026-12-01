package io.github.tianli0.switchtether.domain

import io.github.tianli0.switchtether.remote.protocol.SessionSummary

/**
 * How a session is named in the UI.
 *
 *  - **Title** = what the user is doing: the agent's own conversation title (`/rename`, else the
 *    generated one). Never replaced by the project name; a session without a title is shown as
 *    "unnamed" so the project (shown separately) is not mistaken for the task.
 *  - **Project** = which codebase: the working directory's folder, except agent worktrees
 *    (`<project>/.claude/worktrees/<name>`), which belong to the project that contains them.
 *
 * Sub-agent work is part of its parent session (events nested under the tool call) and never a
 * session of its own, so it has neither a title nor a project here.
 */
object SessionNaming {
    /** Registry slugs such as "myapp-3f" that older desktops sent as titles. */
    private val SLUG = Regex("^[a-z0-9][a-z0-9._]*-[0-9a-f]{1,4}$")

    fun title(s: SessionSummary): String? {
        val raw = s.title?.let { io.github.tianli0.switchtether.remote.session.InjectedText.clean(it).text }
        val t = raw?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() && !it.startsWith("<task-notification>") } ?: return null
        val project = projectName(s)
        // Older desktop builds sent the auto-generated "<project>-<hex>" registry name as the title.
        if (project != null && SLUG.matches(t) && t.startsWith(project.lowercase() + "-")) return null
        return t
    }

    /**
     * The project a session belongs to, or null for a conversation outside any workspace (home or
     * temporary directory, Codex Desktop chat, …: [isNonProjectDir]). The rule is applied to `cwd`
     * here too, because older desktops sent the folder name ("tmp6Zp2pU") as the project.
     */
    fun projectName(s: SessionSummary): String? {
        val cwd = s.cwd?.takeIf { it.isNotBlank() }
        if (cwd != null) return if (isNonProjectDir(cwd)) null else fromCwd(cwd) ?: s.project?.trim()?.takeIf { it.isNotEmpty() }
        return s.project?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * Mirrors `SessionSummary::is_non_project_dir` in the Remote Core (cases shared in
     * protocol/fixtures/non_project_dirs.json): a drive / file-system root, a home directory, a
     * temporary directory or Codex Desktop's per-chat folder `<Documents>/Codex/<YYYY-MM-DD>/<slug>`.
     */
    fun isNonProjectDir(cwd: String): Boolean {
        val parts = cwd.split('/', '\\').filter { it.isNotEmpty() }.map { it.lowercase(java.util.Locale.ROOT) }
        val rest = if (parts.firstOrNull()?.let { it.length == 2 && it.endsWith(':') } == true) parts.drop(1) else parts
        val first = rest.getOrNull(0)
        val second = rest.getOrNull(1)
        when {
            rest.isEmpty() -> return true
            rest.size == 1 && (first == "~" || first == "root") -> return true
            rest.size == 2 && (first == "users" || first == "home") -> return true
            first == "tmp" || first == "temp" -> return true
            first == "var" && (second == "tmp" || second == "folders") -> return true
            first == "private" && (second == "tmp" || second == "var") -> return true
            first == "windows" && second == "temp" -> return true
        }
        if (rest.windowed(3).any { it == listOf("appdata", "local", "temp") }) return true
        val n = rest.size
        return n >= 4 && rest[n - 4] == "documents" && rest[n - 3] == "codex" && ISO_DATE.matches(rest[n - 2])
    }

    private val ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    /** Mirrors `SessionSummary::project_from_cwd` in the Remote Core. */
    fun fromCwd(cwd: String): String? {
        val parts = cwd.split('/', '\\').filter { it.isNotEmpty() }
        val wt = (0 until parts.size - 1).firstOrNull {
            parts[it] in setOf(".claude", ".codex", ".cursor") && parts[it + 1] == "worktrees"
        }
        val name = when {
            wt != null && wt > 0 -> parts[wt - 1]
            else -> parts.indexOf(".worktrees").takeIf { it > 0 }?.let { parts[it - 1] } ?: parts.lastOrNull()
        }
        return name?.trimEnd(':')?.takeIf { it.isNotEmpty() }
    }

    /**
     * A title for a list row: at most about two lines on a phone. Wide (CJK, emoji) characters count
     * twice; longer titles are cut at [maxUnits] with "…". The full title stays on the session page.
     */
    fun rowTitle(title: String, maxUnits: Int = 64): String {
        var units = 0
        var i = 0
        while (i < title.length) {
            val cp = title.codePointAt(i)
            units += if (cp >= 0x1100) 2 else 1
            if (units > maxUnits) return title.substring(0, i).trimEnd() + "…"
            i += Character.charCount(cp)
        }
        return title
    }
}
