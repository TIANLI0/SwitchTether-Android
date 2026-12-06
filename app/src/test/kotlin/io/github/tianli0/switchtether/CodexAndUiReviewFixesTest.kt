package io.github.tianli0.switchtether

import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.ImageInput
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.remote.session.SubagentInternals
import io.github.tianli0.switchtether.remote.session.ToolView
import io.github.tianli0.switchtether.remote.session.TurnFiles
import io.github.tianli0.switchtether.ui.sessions.OutgoingMessage
import io.github.tianli0.switchtether.ui.sessions.OutgoingStatus
import io.github.tianli0.switchtether.ui.sessions.SessionListRow
import io.github.tianli0.switchtether.ui.sessions.SessionScope
import io.github.tianli0.switchtether.ui.sessions.reconcileOutgoing
import io.github.tianli0.switchtether.ui.sessions.sessionListRows
import io.github.tianli0.switchtether.ui.sessions.stepTitle
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodexAndUiReviewFixesTest {
    private fun ev(id: String, seq: Long, kind: String, json: String): AgentEvent = AgentEvent(
        id = id,
        sessionId = "s1",
        seq = seq,
        ts = "2026-12-06T12:00:00Z",
        kind = kind,
        data = ProtocolJson.parseToJsonElement(json) as JsonObject,
    )

    @Test
    fun sessionListRowsSplitsLiveSessionsIntoAttentionRunningAndIdleLikeHome() {
        val waiting = summary(id = "s-wait", status = "waiting", live = true).copy(waitingFor = "approval")
        val busy = summary(id = "s-busy", status = "busy", live = true)
        val idle = summary(id = "s-idle", status = "idle", live = true)
        val rows = sessionListRows(listOf(waiting, busy, idle), SessionScope.LIVE, emptySet())
        val sections = rows.filterIsInstance<SessionListRow.Section>()
        assertEquals(
            listOf(
                SessionListRow.Section("attention", 1),
                SessionListRow.Section("running", 1),
                SessionListRow.Section("idle", 1),
            ),
            sections,
        )
    }

    @Test
    fun codexToolsAndTurnFilesHandleSpawnAgentSearchPreviewAndFailedPatches() {
        val spawn = ev("t1", 1, EventKinds.TOOL_CALL, """{"name":"spawnAgent","category":"task","input":{"prompt":"check tests"}}""")
        assertTrue(SubagentInternals.startsSubagent(spawn))

        val searchCmd = ev(
            "t2",
            2,
            EventKinds.TOOL_CALL,
            """{"name":"shell","category":"search","title":"pwsh -Command rg foo","input":{"command":"pwsh.exe -Command 'rg foo src/'"}}""",
        )
        assertEquals("rg foo src/", stepTitle(RenderItem(searchCmd, depth = 0, attachedResult = null, resolution = null, hasChildren = false)))

        val wsInput = ProtocolJson.parseToJsonElement("""{"query":"kotlin","status":"completed"}""") as JsonObject
        val wsFields = ToolView.inputFields("webSearch", "web", wsInput)
        assertTrue(wsFields.none { it.key == "status" })

        val failedFc = ev("fc1", 3, EventKinds.FILE_CHANGE, """{"path":"src/a.kt","change":"modify","status":"failed"}""")
        val okFc = ev("fc2", 4, EventKinds.FILE_CHANGE, """{"path":"src/b.kt","change":"modify","status":"completed"}""")
        assertTrue(TurnFiles.filesOf(failedFc).isEmpty())
        assertEquals(listOf("src/b.kt"), TurnFiles.filesOf(okFc))
    }

    @Test
    fun outgoingImageOnlyMessageReconcilesWithCodexEmptyTextImageEcho() {
        val out = OutgoingMessage(
            commandId = "cmd-1",
            text = "[image]",
            status = OutgoingStatus.DELIVERED,
            afterSeq = 1L,
            inlinePhotos = listOf(ImageInput("image/png", "AAAA")),
        )
        val log = AgentEventLog.of(
            listOf(
                ev("u1", 2, EventKinds.USER_MESSAGE, """{"text":"","images":1,"source":"phone"}"""),
            ),
        )
        assertTrue(reconcileOutgoing(listOf(out), log).isEmpty())
    }
}
