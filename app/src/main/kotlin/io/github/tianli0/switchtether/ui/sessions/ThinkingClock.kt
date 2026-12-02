package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.runtime.mutableStateMapOf
import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.EventKinds

/**
 * Which reasoning blocks the agent is still in, and how long finished ones took, as this phone saw
 * them happen. The event log alone cannot say: Claude Code streams a thinking block as `reasoning`
 * events marked `streaming`, and when the thinking is kept private (an empty block) no final,
 * non-streaming copy follows, so the row would stay "streaming" for good. Here a block is thinking
 * from its first streaming event until the session moves on (any other event of the conversation,
 * or the same block arriving complete); the time in between is its duration. Record timestamps are
 * not used: they say when a block was written, not how long it took.
 *
 * Snapshot state: rows reading [isThinking] / [durationMs] update when a block ends.
 */
class ThinkingClock(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val open = mutableStateMapOf<String, Long>()
    private val durations = mutableStateMapOf<String, Long>()

    /** True while the reasoning block [eventId] is still going on. */
    fun isThinking(eventId: String): Boolean = eventId in open

    /** How long the finished block [eventId] took; null when it was not seen from its start. */
    fun durationMs(eventId: String): Long? = durations[eventId]

    /** Live events of the conversation (sub-agents' own events already left out), in arrival order. */
    fun observe(events: List<AgentEvent>) {
        if (events.isEmpty()) return
        val t = now()
        events.forEach { e ->
            if (e.kind == EventKinds.REASONING && e.streaming) {
                // Another block starting ends the one before it.
                endAllBut(e.id, t)
                if (e.id !in open && e.id !in durations) open[e.id] = t
            } else if (isProgress(e)) {
                endAllBut(null, t)
            }
        }
    }

    /**
     * A page read from the desktop: a streaming block at its very end is still going on while the
     * session works (its start was not seen, so it gets no duration); any other is over.
     */
    fun seed(events: List<AgentEvent>, sessionWorking: Boolean) {
        val last = events.lastOrNull { isProgress(it) || it.kind == EventKinds.REASONING }
        open.keys.toList().forEach { id -> if (id != last?.id || !sessionWorking) open.remove(id) }
        if (sessionWorking && last != null && last.kind == EventKinds.REASONING && last.streaming && last.id !in open) {
            open[last.id] = UNKNOWN_START
        }
    }

    private fun endAllBut(keep: String?, t: Long) {
        if (open.isEmpty()) return
        open.entries.toList().forEach { (id, start) ->
            if (id == keep) return@forEach
            open.remove(id)
            if (start != UNKNOWN_START) durations[id] = (t - start).coerceAtLeast(0)
        }
    }

    /** Events that mean the agent moved on from thinking (not bookkeeping such as token counts). */
    private fun isProgress(e: AgentEvent): Boolean = e.kind != EventKinds.USAGE && e.kind != EventKinds.STATUS

    private companion object {
        const val UNKNOWN_START = Long.MIN_VALUE
    }
}
