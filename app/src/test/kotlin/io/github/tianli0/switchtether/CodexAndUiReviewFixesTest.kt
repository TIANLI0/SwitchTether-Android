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
import io.github.tianli0.switchtether.ui.sessions.CODEX_GOAL_ID
import io.github.tianli0.switchtether.ui.sessions.CodexGoalState
import io.github.tianli0.switchtether.ui.sessions.OutgoingMessage
import io.github.tianli0.switchtether.ui.sessions.OutgoingStatus
import io.github.tianli0.switchtether.ui.sessions.SessionDetailState
import io.github.tianli0.switchtether.ui.sessions.SessionListRow
import io.github.tianli0.switchtether.ui.sessions.SessionScope
import io.github.tianli0.switchtether.ui.sessions.buildGoalUpdateCommand
import io.github.tianli0.switchtether.ui.sessions.extractCodexGoal
import io.github.tianli0.switchtether.ui.sessions.extractDockedPlan
import io.github.tianli0.switchtether.ui.sessions.reconcileOutgoing
import io.github.tianli0.switchtether.ui.sessions.sessionListRows
import io.github.tianli0.switchtether.ui.sessions.stepTitle
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun codexGoalExtractionNormalizationClearingAndQuickActions() {
        val activeLog = AgentEventLog.of(
            listOf(
                ev(
                    CODEX_GOAL_ID,
                    1,
                    EventKinds.SYSTEM,
                    """{"subtype":"goal","text":"Ship v2","goal":{"objective":"Ship v2","status":"budget_limited","tokenBudget":50000,"tokensUsed":51200,"timeUsedSeconds":125}}""",
                ),
            ),
        )
        val goal = extractCodexGoal(activeLog)
        assertNotNull(goal)
        assertEquals("Ship v2", goal!!.objective)
        assertEquals("budgetLimited", goal.status)
        assertEquals(50000L, goal.tokenBudget)
        assertEquals(51200L, goal.tokensUsed)
        assertEquals(125L, goal.timeUsedSeconds)
        assertEquals("/goal resume", goal.quickToggleCommand())

        assertEquals("/goal pause", CodexGoalState("x", "active").quickToggleCommand())
        assertEquals("/goal resume", CodexGoalState("x", "paused").quickToggleCommand())
        assertEquals("/goal resume", CodexGoalState("x", "blocked").quickToggleCommand())
        assertEquals("/goal resume", CodexGoalState("x", "usageLimited").quickToggleCommand())
        assertNull(CodexGoalState("x", "complete").quickToggleCommand())

        val clearedLog = AgentEventLog.of(
            listOf(
                ev(CODEX_GOAL_ID, 2, EventKinds.SYSTEM, """{"subtype":"goal","text":"Thread goal cleared","goal":null}"""),
            ),
        )
        assertNull(extractCodexGoal(clearedLog))
    }

    @Test
    fun dockedPlanPersistsWhileIncompleteAndClearsAfterNextTurnOnceDone() {
        val inProgressLog = AgentEventLog.of(
            listOf(
                ev("u1", 1, EventKinds.USER_MESSAGE, """{"text":"build it"}"""),
                ev(
                    "p1",
                    2,
                    EventKinds.PLAN,
                    """{"explanation":"Working on it","items":[{"text":"Parse","status":"completed"},{"text":"Render","status":"in_progress"}]}""",
                ),
                ev("u2", 3, EventKinds.USER_MESSAGE, """{"text":"keep going"}"""),
            ),
        )
        val active = extractDockedPlan(inProgressLog)
        assertNotNull(active)
        assertFalse(active!!.allDone)
        assertEquals(1, active.doneCount)
        assertEquals(2, active.totalCount)
        assertEquals("Render", active.activeStep?.text)

        val finishedSameTurn = AgentEventLog.of(
            listOf(
                ev("u1", 1, EventKinds.USER_MESSAGE, """{"text":"build it"}"""),
                ev(
                    "p1",
                    2,
                    EventKinds.PLAN,
                    """{"items":[{"text":"Parse","status":"completed"},{"text":"Render","status":"completed"}]}""",
                ),
            ),
        )
        val doneSameTurn = extractDockedPlan(finishedSameTurn)
        assertNotNull(doneSameTurn)
        assertTrue(doneSameTurn!!.allDone)

        val finishedPreviousTurn = AgentEventLog.of(
            listOf(
                ev("u1", 1, EventKinds.USER_MESSAGE, """{"text":"build it"}"""),
                ev(
                    "p1",
                    2,
                    EventKinds.PLAN,
                    """{"items":[{"text":"Parse","status":"completed"},{"text":"Render","status":"completed"}]}""",
                ),
                ev("u2", 3, EventKinds.USER_MESSAGE, """{"text":"new topic"}"""),
            ),
        )
        assertNull(extractDockedPlan(finishedPreviousTurn))
    }

    @Test
    fun deriveFiltersRollingGoalFromTimelineAndPopulatesDeckState() {
        val log = AgentEventLog.of(
            listOf(
                ev("u1", 1, EventKinds.USER_MESSAGE, """{"text":"start"}"""),
                ev(
                    CODEX_GOAL_ID,
                    2,
                    EventKinds.SYSTEM,
                    """{"subtype":"goal","text":"Fix tests","goal":{"objective":"Fix tests","status":"active"}}""",
                ),
                ev(
                    "p1",
                    3,
                    EventKinds.PLAN,
                    """{"items":[{"text":"Run tests","status":"in_progress"}]}""",
                ),
            ),
        )
        val derived = SessionDetailState(sessionId = "s1").derive(log = log)
        assertEquals("Fix tests", derived.codexGoal?.objective)
        assertEquals(1, derived.dockedPlan?.totalCount)
        assertTrue(derived.items.none { it.event.id == CODEX_GOAL_ID })
    }

    @Test
    fun buildGoalUpdateCommandFormatsObjectiveAndBudgetChanges() {
        assertEquals("/goal Ship v2", buildGoalUpdateCommand("Ship v2", "", "", ""))
        assertEquals("/goal --budget 50000 Ship v2", buildGoalUpdateCommand("Ship v2", "", "50000", ""))
        assertEquals("/goal --budget 80000", buildGoalUpdateCommand("Ship v2", "Ship v2", "80000", "50000"))
        assertEquals("/goal --budget off", buildGoalUpdateCommand("Ship v2", "Ship v2", "", "50000"))
        assertEquals("/goal Ship v3", buildGoalUpdateCommand("Ship v3", "Ship v2", "50000", "50000"))
    }
}
