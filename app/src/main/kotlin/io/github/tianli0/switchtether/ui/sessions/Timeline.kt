package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.coui17.patterns.SegmentPosition
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * One row of the session timeline. Consecutive agent steps (tool calls, sub-agents, thinking
 * between them) of a turn fold into a collapsible "N steps" block: a [Steps] header followed —
 * only when expanded — by its member [Event] rows drawn as segments of one card. Every row is its
 * own lazy item with a stable key, so streaming updates recompose only the rows that changed.
 */
sealed interface TimelineRow {
    val key: String

    data class Event(val item: RenderItem, val segment: SegmentPosition = SegmentPosition.None) : TimelineRow {
        override val key: String get() = item.key
    }

    /** Optimistic bubble of a message sent from this phone, until the desktop echoes it. */
    data class Outgoing(val message: OutgoingMessage) : TimelineRow {
        override val key: String get() = "out:${message.commandId}"
    }

    /** "正在回复…" placeholder until the agent's first output arrives. */
    data object Typing : TimelineRow {
        override val key: String get() = "typing"
    }

    data class Steps(
        val groupId: String,
        val steps: Int,
        val running: Boolean,
        val failed: Int,
        val expanded: Boolean,
        val latestTitle: String?,
    ) : TimelineRow {
        override val key: String get() = "steps:$groupId"
    }
}

/** Statuses that are not counted as tool failures. */
private val NON_FAILED_STATUSES = setOf("denied", "interrupted")

/** Statuses that keep a sub-agent spawn call visible in the timeline. */
private val VISIBLE_SPAWN_STATUSES = setOf("failed", "denied", "interrupted")

/** Token fields checked to filter zero-token usage rows. */
private val USAGE_TOKEN_KEYS = listOf("inputTokens", "outputTokens", "cacheReadTokens", "cacheWriteTokens")

/** Kinds that are part of an agent's "work" between messages. */
private val STEP_KINDS = setOf(EventKinds.TOOL_CALL, EventKinds.TOOL_RESULT, EventKinds.SUBAGENT, EventKinds.REASONING)

/** Kinds that must never be hidden inside a collapsed block (the user has to see/act on them). */
private val PROMINENT_KINDS = setOf(EventKinds.APPROVAL_REQUEST, EventKinds.QUESTION, EventKinds.ERROR, EventKinds.FILE_CHANGE, EventKinds.PLAN)

internal fun isStep(item: RenderItem): Boolean {
    val kind = item.event.kind
    if (kind in PROMINENT_KINDS) return false
    return kind in STEP_KINDS || item.depth > 0
}

private fun isCountedStep(item: RenderItem) = item.event.kind == EventKinds.TOOL_CALL || item.event.kind == EventKinds.SUBAGENT

/** Minimum number of tool calls / sub-agents in a run before it is folded into a block. */
const val MIN_GROUP_STEPS = 2

fun buildTimeline(items: List<RenderItem>, expandedGroups: Set<String>): ImmutableList<TimelineRow> {
    val out = ArrayList<TimelineRow>(items.size)
    var i = 0
    while (i < items.size) {
        if (!isStep(items[i])) {
            out += TimelineRow.Event(items[i], SegmentPosition.None)
            i++
            continue
        }
        var j = i
        while (j < items.size && isStep(items[j])) j++
        val run = items.subList(i, j)
        val counted = run.count(::isCountedStep)
        if (counted < MIN_GROUP_STEPS) {
            run.forEach { out += TimelineRow.Event(it, if (isCountedStep(it) || it.event.kind == EventKinds.TOOL_RESULT) SegmentPosition.Single else SegmentPosition.None) }
        } else {
            val id = run.first().key
            val expanded = id in expandedGroups
            out += TimelineRow.Steps(
                groupId = id,
                steps = counted,
                running = run.any { isRunning(it) },
                failed = run.count { it.event.kind == EventKinds.TOOL_CALL && it.event.data.str("status") !in NON_FAILED_STATUSES && (it.event.data.str("status") == "failed" || it.attachedResult?.data?.bool("isError") == true) },
                expanded = expanded,
                latestTitle = run.lastOrNull(::isCountedStep)?.let(::stepTitle),
            )
            if (expanded) {
                run.forEachIndexed { k, it -> out += TimelineRow.Event(it, if (k == run.lastIndex) SegmentPosition.Last else SegmentPosition.Middle) }
            }
        }
        i = j
    }
    return out.toImmutableList()
}

private fun isRunning(item: RenderItem): Boolean {
    val st = item.event.data.str("status")
    return when (item.event.kind) {
        // A background shell has its "started" result already and keeps running until its notification.
        EventKinds.TOOL_CALL -> (st == "running" || st == "pending") && (item.attachedResult == null || item.event.data.bool("background") == true)
        EventKinds.SUBAGENT -> st == "running"
        else -> false
    }
}

fun stepTitle(item: RenderItem): String {
    val d = item.event.data
    // Claude Code asks the model for a one-line description of every shell command ("Show working
    // tree status"): that reads better than the command, which the expanded row still shows in full.
    if (d.str("category") == "shell") {
        (d["input"] as? kotlinx.serialization.json.JsonObject)?.str("description")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    if (d.str("category") == "shell") io.github.tianli0.switchtether.remote.session.ToolCommands.raw(d)?.let {
        val preview = io.github.tianli0.switchtether.remote.session.ToolCommands.preview(it)
        val title = d.str("title")
        if (preview != it.trim() || title.isNullOrBlank() || it.startsWith(title.trimEnd('…'))) return preview
    }
    // A file tool's title is the whole path: the name says which file, the row opens the rest.
    io.github.tianli0.switchtether.remote.session.ToolFiles.path(d)?.let { path ->
        val title = d.str("title")
        if (title.isNullOrBlank() || path.startsWith(title.trimEnd('…'))) {
            return io.github.tianli0.switchtether.remote.session.ToolFiles.name(path)
        }
    }
    return d.str("title")?.takeIf { it.isNotBlank() } ?: d.str("description")?.takeIf { it.isNotBlank() } ?: d.str("name").orEmpty()
}

/** Kinds raised inside a sub-agent that still belong in the conversation: the user has to answer them. */
private val ACTIONABLE_KINDS = setOf(EventKinds.APPROVAL_REQUEST, EventKinds.QUESTION)

/** Tool calls that start a sub-agent (Claude Code, Codex, OpenCode, DeepSeek Harness). */
private val SPAWN_TOOLS = setOf("agent", "task", "spawn_agent")

/** Whether [e] is a call that starts a sub-agent, before (or without) the sub-agent's own row. */
fun startsSubagentCall(e: AgentEvent): Boolean {
    if (e.kind != EventKinds.TOOL_CALL) return false
    val name = e.data.str("name")?.lowercase() ?: return false
    return name in SPAWN_TOOLS || name.startsWith("subagent") && name != "subagenthandback" ||
        (e.data.str("category") == "task" && (e.data["input"] as? kotlinx.serialization.json.JsonObject)?.get("prompt") != null)
}

/**
 * Claude Code 2.1.33x delivers a sub-agent's report to its caller as a message
 * (`<agent-message from="…">[Subagent hand-back] …`); older desktops pass it on as a user message.
 */
fun isSubagentHandback(e: AgentEvent): Boolean =
    e.kind == EventKinds.USER_MESSAGE && e.data.str("text")?.trimStart()?.startsWith("<agent-message") == true

/**
 * The conversation without its sub-agents: a sub-agent's row and everything that ran inside it
 * (rows nested under it or under the call that started it) are left out; they are read on the
 * sub-agent's own page (the capsule over the conversation → Agent map → sub-agent). A permission
 * request or question raised inside a sub-agent stays, at the top level, since it waits for the user.
 * The call that starts a sub-agent is left out from the moment it appears (its row follows), and so
 * is the report it hands back.
 */
fun withoutSubagentRows(items: List<RenderItem>, events: List<AgentEvent>): List<RenderItem> {
    // A sub-agent is known by its event id, its parent (the call that started it) and that call's id.
    val roots = HashSet<String>()
    events.forEach { e ->
        if (e.kind == EventKinds.SUBAGENT) {
            roots += e.id
            e.parentId?.let(roots::add)
            e.data.str("callId")?.let(roots::add)
        } else if (startsSubagentCall(e)) {
            roots += e.id
            e.data.str("callId")?.let(roots::add)
        }
    }
    if (roots.isEmpty() && items.none { isSubagentHandback(it.event) }) return items
    val byId = HashMap<String, AgentEvent>(events.size)
    val byCallId = HashMap<String, AgentEvent>()
    events.forEach { e ->
        byId[e.id] = e
        if (e.kind == EventKinds.TOOL_CALL) e.data.str("callId")?.let { byCallId[it] = e }
    }
    fun insideSubagent(e: AgentEvent): Boolean {
        var parent = e.parentId
        var hops = 0
        while (parent != null && hops++ < 64) {
            if (parent in roots) return true
            val p = byId[parent] ?: byCallId[parent] ?: return false
            if (p.id in roots || p.data.str("callId")?.let { it in roots } == true) return true
            parent = p.parentId
        }
        return false
    }
    // The call that started a sub-agent is its row in another form; it stays only when it went wrong.
    fun startsSubagent(e: AgentEvent): Boolean =
        e.kind == EventKinds.TOOL_CALL && (e.id in roots || e.data.str("callId")?.let { it in roots } == true) &&
            e.data.str("status") !in VISIBLE_SPAWN_STATUSES
    return items.mapNotNull { item ->
        when {
            item.event.kind == EventKinds.SUBAGENT -> null
            startsSubagent(item.event) -> null
            isSubagentHandback(item.event) -> null
            // Whatever its depth: a page of events can start inside a sub-agent whose call is not loaded.
            insideSubagent(item.event) -> if (item.event.kind in ACTIONABLE_KINDS) item.copy(depth = 0) else null
            else -> item
        }
    }
}

/**
 * Rows that only repeat what is already on screen: "agent process started" for the same model again
 * (Claude Code reports it at every turn, also the turns a sub-agent's hand-back starts) and token
 * lines of turns that used no tokens.
 */
fun withoutRepeatedNotices(items: List<RenderItem>): List<RenderItem> {
    var lastInit: String? = null
    return items.filter { item ->
        val e = item.event
        when {
            e.kind == EventKinds.SYSTEM && e.data.str("subtype") == "init" -> {
                val key = e.data.str("model") ?: e.data.str("text").orEmpty()
                (key != lastInit).also { lastInit = key }
            }
            e.kind == EventKinds.USAGE -> USAGE_TOKEN_KEYS.any { (e.data.long(it) ?: 0L) > 0L }
            else -> true
        }
    }
}

/** Approval requests / questions still waiting for an answer, oldest first (keys of their rows). */
fun pendingRequestKeys(items: List<RenderItem>): List<String> = items.filter {
    (it.event.kind == EventKinds.APPROVAL_REQUEST || it.event.kind == EventKinds.QUESTION) &&
        it.event.data.bool("resolved") != true && it.resolution == null
}.map { it.key }
