package io.github.tianli0.switchtether

import io.github.tianli0.switchtether.data.SessionCache
import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.FsEntry
import io.github.tianli0.switchtether.remote.protocol.SessionSummary
import io.github.tianli0.switchtether.remote.protocol.ShellInfo
import io.github.tianli0.switchtether.remote.protocol.TerminalInfo
import io.github.tianli0.switchtether.ui.sessions.RowToggleMotion
import io.github.tianli0.switchtether.ui.sessions.ThinkingClock
import io.github.tianli0.switchtether.ui.sessions.TimelineRow
import io.github.tianli0.switchtether.ui.sessions.canEndFromList
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-02 polish (ANDROID_UI.md §44): opened steps that scroll into view, the thinking clock,
 * ending a session from a list and the Workspace snapshot.
 */
class PolishTest {
    private fun steps(id: String): TimelineRow = TimelineRow.Steps(id, 2, running = false, failed = 0, expanded = false, latestTitle = null)

    @Test
    fun rowsOfAnOpenedGroupThatScrollIntoViewLaterDoNotGrowAgain() {
        var t = 10_000L
        val motion = RowToggleMotion { t }
        motion.onRows(listOf(steps("a"), steps("h"), steps("z")))
        motion.arm()
        motion.onRows(listOf(steps("a"), steps("h"), steps("m1"), steps("m2"), steps("z")))
        // Composed with the toggle: grows out of the row above.
        assertTrue(motion.isEntering("steps:m1"))
        // Composed when the finger brings it into view, seconds later: simply there. (It used to
        // grow from nothing each time, pushing the rows below while the list was being dragged.)
        t += 2_000
        assertFalse(motion.isEntering("steps:m2"))
        assertFalse(motion.isEntering("steps:a"))
    }

    private fun ev(id: String, kind: String, streaming: Boolean = false, text: String = "") = AgentEvent(
        id = id,
        kind = kind,
        streaming = streaming,
        data = kotlinx.serialization.json.buildJsonObject { put("text", kotlinx.serialization.json.JsonPrimitive(text)) },
    )

    @Test
    fun privateThinkingEndsWhenTheAgentMovesOnAndKnowsHowLongItTook() {
        var t = 0L
        val clock = ThinkingClock { t }
        // Claude keeps the thinking to itself: an empty block that only ever streams.
        clock.observe(listOf(ev("r1", EventKinds.REASONING, streaming = true)))
        assertTrue(clock.isThinking("r1"))
        t = 4_000
        clock.observe(listOf(ev("r1", EventKinds.REASONING, streaming = true), ev("u", EventKinds.USAGE)))
        assertTrue("token counts are not progress", clock.isThinking("r1"))
        t = 12_000
        clock.observe(listOf(ev("c1", EventKinds.TOOL_CALL)))
        assertFalse(clock.isThinking("r1"))
        assertEquals(12_000L, clock.durationMs("r1"))
    }

    @Test
    fun aSecondThinkingBlockEndsTheFirstAndACompleteOneEndsItself() {
        var t = 0L
        val clock = ThinkingClock { t }
        clock.observe(listOf(ev("r1", EventKinds.REASONING, streaming = true)))
        t = 3_000
        clock.observe(listOf(ev("r2", EventKinds.REASONING, streaming = true, text = "a")))
        assertEquals(3_000L, clock.durationMs("r1"))
        assertTrue(clock.isThinking("r2"))
        t = 5_000
        clock.observe(listOf(ev("r2", EventKinds.REASONING, streaming = false, text = "ab")))
        assertFalse(clock.isThinking("r2"))
        assertEquals(2_000L, clock.durationMs("r2"))
    }

    @Test
    fun aPageEndingInThinkingIsStillThinkingOnlyWhileTheSessionWorks() {
        val events = listOf(ev("m", EventKinds.USER_MESSAGE), ev("r1", EventKinds.REASONING, streaming = true))
        val working = ThinkingClock { 0L }
        working.seed(events, sessionWorking = true)
        assertTrue(working.isThinking("r1"))
        // Its start was not seen: no duration is made up when it ends.
        working.observe(listOf(ev("a", EventKinds.ASSISTANT_MESSAGE)))
        assertFalse(working.isThinking("r1"))
        assertNull(working.durationMs("r1"))

        val idle = ThinkingClock { 0L }
        idle.seed(events, sessionWorking = false)
        assertFalse(idle.isThinking("r1"))
        // A streaming block in the middle of a page is over whatever the session does.
        val middle = ThinkingClock { 0L }
        middle.seed(listOf(ev("r1", EventKinds.REASONING, streaming = true), ev("c", EventKinds.TOOL_CALL)), sessionWorking = true)
        assertFalse(middle.isThinking("r1"))
    }

    private fun usage(id: String, input: Long, output: Long, cost: Double? = null, durationMs: Long? = null) = AgentEvent(
        id = id,
        kind = EventKinds.USAGE,
        data = kotlinx.serialization.json.buildJsonObject {
            put("inputTokens", kotlinx.serialization.json.JsonPrimitive(input))
            put("outputTokens", kotlinx.serialization.json.JsonPrimitive(output))
            cost?.let { put("costUsd", kotlinx.serialization.json.JsonPrimitive(it)) }
            durationMs?.let { put("durationMs", kotlinx.serialization.json.JsonPrimitive(it)) }
        },
    )

    @Test
    fun eachTurnShowsOneUsageLineWithWhatTheTurnAddedToTheRunningTotal() {
        val events = listOf(
            ev("u1", EventKinds.USER_MESSAGE, text = "first"),
            ev("a1", EventKinds.ASSISTANT_MESSAGE, text = "one"),
            usage("x1", 10, 100, cost = 0.30, durationMs = 4_000),
            ev("u2", EventKinds.USER_MESSAGE, text = "second"),
            ev("a2", EventKinds.ASSISTANT_MESSAGE, text = "two"),
            // A per-message count (no cost) of the same turn: not a line of its own.
            usage("m2", 5, 50),
            usage("x2", 20, 300, cost = 0.75, durationMs = 9_000),
        ).mapIndexed { i, e -> e.copy(seq = i + 1L) }
        val state = io.github.tianli0.switchtether.ui.sessions.SessionDetailState(sessionId = "s")
            .derive(log = io.github.tianli0.switchtether.remote.session.AgentEventLog.of(events))
        val lines = state.items.filter { it.event.kind == EventKinds.USAGE }.map { it.event.id }
        assertEquals(listOf("x1", "x2"), lines)
        val second = state.turnUsage.getValue("x2")
        // Claude Code reports a running total: the second turn added 0.45, not 0.75.
        assertEquals(0.45, second.costUsd!!, 1e-9)
        assertEquals(300L, second.outputTokens)
        assertEquals(9_000L, second.durationMs)
    }

    private fun session(live: Boolean, managed: Boolean, origin: String = if (managed) "managed" else "external") =
        SessionSummary(id = "claude:x", agent = "claude", status = if (live) "busy" else "completed", liveness = if (live) "live" else "ended", managed = managed, origin = origin)

    @Test
    fun onlyALiveSessionSwitchTetherStartedCanBeEndedFromAList() {
        assertTrue(canEndFromList(session(live = true, managed = true), online = true))
        assertFalse("not while the computer is away", canEndFromList(session(live = true, managed = true), online = false))
        assertFalse("a session started on the computer is only observed", canEndFromList(session(live = true, managed = false), online = true))
        assertFalse(canEndFromList(session(live = false, managed = true), online = true))
    }

    @Test
    fun theWorkspaceSnapshotIsSealedPerComputerAndSurvivesARestart() {
        val dir = Files.createTempDirectory("ws-cache").toFile()
        try {
            val cipher = TestCipher()
            val cache = SessionCache(dir, cipher, now = { 7_000L })
            cache.updateWorkspace("srv") {
                it.copy(
                    terminals = listOf(TerminalInfo(id = "t1", shell = "pwsh", cwd = "D:/develop/private-project")),
                    shells = listOf(ShellInfo("pwsh", "PowerShell", "pwsh.exe")),
                )
            }
            cache.updateWorkspace("srv") { it.copy(roots = listOf(FsEntry(name = "Home", path = "C:/Users/me")), repo = "D:/develop/private-project") }
            // A fresh start reads it back from disk, both parts merged.
            val cold = SessionCache(dir, cipher).loadWorkspace("srv")!!
            assertEquals(listOf("t1"), cold.terminals.map { it.id })
            assertEquals("PowerShell", cold.shells.single().name)
            assertEquals("C:/Users/me", cold.roots.single().path)
            assertEquals("D:/develop/private-project", cold.repo)
            assertEquals(7_000L, cold.savedAtMs)
            // Sealed: no path is readable in the file.
            val bytes = java.io.File(dir, SessionCache.safe("srv") + "/workspace.bin").readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(bytes.contains("private-project"))
            // Another computer sees nothing of it; forgetting the computer drops it.
            assertNull(SessionCache(dir, cipher).loadWorkspace("other"))
            SessionCache(dir, cipher).forget("srv")
            assertNull(SessionCache(dir, cipher).loadWorkspace("srv"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
