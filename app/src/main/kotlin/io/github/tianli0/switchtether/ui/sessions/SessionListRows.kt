package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.domain.SessionGroup
import io.github.tianli0.switchtether.domain.SessionGrouping
import io.github.tianli0.switchtether.domain.SessionNaming
import io.github.tianli0.switchtether.remote.protocol.SessionSummary

/** Project filter value for "no project" (conversations outside any workspace). */
const val NO_PROJECT = "\u0000no-project"

/** The project filter / group key of a session: its project name, or [NO_PROJECT]. */
fun projectKeyOf(s: SessionSummary): String = SessionNaming.projectName(s) ?: NO_PROJECT

/** Conversations shown per project before its "N more" row (all of them once it is opened). */
const val PROJECT_PREVIEW = 3

/** One row of the session list. */
sealed interface SessionListRow {
    val key: String

    /** "运行中 · 2" / "空闲 · 1" / "历史". */
    data class Section(val section: String, val count: Int) : SessionListRow {
        override val key get() = "h-$section"
    }

    /** A project inside the history ([project] null = no project), with its conversation count. */
    data class Project(val project: String?, val count: Int) : SessionListRow {
        override val key get() = "p-" + (project ?: NO_PROJECT)
    }

    /** A conversation, or one of the folded sessions of an opened conversation. */
    data class Session(val session: SessionSummary, val group: SessionGroup, val inProject: Boolean) : SessionListRow {
        override val key get() = "session/" + session.id
    }

    /** "N related sessions" under a conversation that collapsed several sessions. */
    data class Related(val group: SessionGroup) : SessionListRow {
        override val key get() = "fold/" + group.primary.id
    }

    /** "N more conversations" at the end of a project's preview. */
    data class More(val project: String, val hidden: Int, val open: Boolean) : SessionListRow {
        override val key get() = "more/$project"
    }
}

/**
 * The rows of the session list, in order. Running and idle sessions come first as they are (what
 * needs the user is not spread over projects). The history is grouped by project the way the
 * agents on the computer organise their conversations: projects by their latest activity, each
 * with its newest [PROJECT_PREVIEW] conversations and a row for the rest, conversations outside
 * any workspace last under "no project". With a [projectFilter] the list is that project alone and
 * the history stays one flat section.
 *
 * Rows group into cards: a card runs from one header to the next.
 */
fun sessionListRows(
    visible: List<SessionSummary>,
    scope: SessionScope,
    expanded: Set<String>,
    openProjects: Set<String> = emptySet(),
    projectFilter: String? = null,
): List<SessionListRow> {
    val (live, past) = visible.partition { it.isLive }
    val (attention, notWaiting) = live.partition { it.status == "waiting" || it.waitingFor != null }
    val (idle, working) = notWaiting.partition { it.isIdle() }
    val sections = when (scope) {
        SessionScope.HISTORY -> listOf("history" to past)
        SessionScope.LIVE -> listOf("attention" to attention, "running" to working, "idle" to idle)
        SessionScope.ALL -> listOf("attention" to attention, "running" to working, "idle" to idle, "history" to past)
    }
    val byProject = projectFilter == null && scope != SessionScope.LIVE
    val showHeaders = sections.count { it.second.isNotEmpty() } > 1 || scope != SessionScope.HISTORY
    val rows = ArrayList<SessionListRow>()
    fun addConversations(groups: List<SessionGroup>, inProject: Boolean) {
        groups.forEach { group ->
            rows += SessionListRow.Session(group.primary, group, inProject)
            if (group.others.isNotEmpty()) {
                rows += SessionListRow.Related(group)
                if (group.primary.id in expanded) group.others.forEach { rows += SessionListRow.Session(it, group, inProject) }
            }
        }
    }
    sections.forEach { (section, list) ->
        if (list.isEmpty()) return@forEach
        if (section == "history" && byProject) {
            projectGroups(list).forEach { (project, groups) ->
                val key = project ?: NO_PROJECT
                rows += SessionListRow.Project(project, groups.size)
                val open = key in openProjects
                val hidden = groups.size - PROJECT_PREVIEW
                addConversations(if (open || hidden <= 0) groups else groups.take(PROJECT_PREVIEW), inProject = true)
                if (hidden > 0) rows += SessionListRow.More(key, hidden, open)
            }
        } else {
            if (showHeaders) rows += SessionListRow.Section(section, list.size)
            addConversations(SessionGrouping.group(list), inProject = false)
        }
    }
    return rows
}

/**
 * Conversations of the history by project: projects by their newest conversation, ties by name,
 * "no project" (null) last.
 */
fun projectGroups(past: List<SessionSummary>): List<Pair<String?, List<SessionGroup>>> =
    past.groupBy { SessionNaming.projectName(it) }
        .map { (project, list) -> project to SessionGrouping.group(list) }
        .sortedWith(
            compareBy<Pair<String?, List<SessionGroup>>> { it.first == null }
                .thenByDescending { (_, groups) -> groups.maxOf { it.primary.lastActiveAtMs ?: 0L } }
                .thenBy { it.first?.lowercase() },
        )
