package io.github.tianli0.switchtether.remote.session

import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.str
import kotlinx.serialization.json.JsonObject

/**
 * The steps a sub-agent took belong on its own page, not in the conversation (docs/ANDROID_UI.md):
 * the conversation keeps the sub-agent's row and the call that started it, and never holds the
 * steps that ran inside it — with several agents working those were most of the stream, and the
 * page slowed down. A desktop that understands `scope=main` leaves them out of a page already
 * (PROTOCOL.md §10); this also covers older desktops and the live stream, which carries them all.
 */
object SubagentInternals {
    /** Tool calls that start a sub-agent (Claude Code, Codex, OpenCode, DeepSeek Harness). */
    private val SPAWN_TOOLS = setOf("agent", "task", "spawn_agent", "spawnagent")

    /** Raised inside a sub-agent but waiting for the user: these stay. */
    private val ACTIONABLE = setOf(EventKinds.APPROVAL_REQUEST, EventKinds.QUESTION)

    fun startsSubagent(e: AgentEvent): Boolean {
        if (e.kind != EventKinds.TOOL_CALL) return false
        val name = e.data.str("name")?.lowercase() ?: return false
        return name in SPAWN_TOOLS || (name.startsWith("subagent") && name != "subagenthandback") ||
            (e.data.str("category") == "task" && (e.data["input"] as? JsonObject)?.get("prompt") != null)
    }

    /**
     * [incoming] without the events that ran inside a sub-agent, judged with what is already
     * loaded ([known]): a parent chain that reaches a sub-agent's row, the call that started it, or
     * that call's id.
     */
    fun drop(incoming: List<AgentEvent>, known: List<AgentEvent> = emptyList()): List<AgentEvent> {
        if (incoming.none { it.parentId != null }) return incoming
        val roots = HashSet<String>()
        val byId = HashMap<String, AgentEvent>(known.size + incoming.size)
        val byCallId = HashMap<String, AgentEvent>()
        fun index(e: AgentEvent) {
            byId[e.id] = e
            if (e.kind == EventKinds.TOOL_CALL) e.data.str("callId")?.let { byCallId[it] = e }
            if (e.kind == EventKinds.SUBAGENT) {
                roots += e.id
                e.parentId?.let(roots::add)
                e.data.str("callId")?.let(roots::add)
            } else if (startsSubagent(e)) {
                roots += e.id
                e.data.str("callId")?.let(roots::add)
            }
        }
        known.forEach(::index)
        incoming.forEach(::index)
        if (roots.isEmpty()) return incoming
        fun inside(e: AgentEvent): Boolean {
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
        return incoming.filter { e ->
            e.kind == EventKinds.SUBAGENT || startsSubagent(e) || e.kind in ACTIONABLE || !inside(e)
        }
    }
}
