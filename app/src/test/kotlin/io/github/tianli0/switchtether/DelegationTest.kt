package io.github.tianli0.switchtether

import io.github.tianli0.switchtether.domain.SessionRepository
import io.github.tianli0.switchtether.remote.api.CommandResponse
import io.github.tianli0.switchtether.remote.command.CommandOutcome
import io.github.tianli0.switchtether.remote.protocol.DelegateBody
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.ModelOptions
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.SessionDetail
import io.github.tianli0.switchtether.ui.sessions.DelegateTarget
import io.github.tianli0.switchtether.ui.sessions.SessionDetailViewModel
import io.github.tianli0.switchtether.ui.sessions.mentionMatches
import io.github.tianli0.switchtether.ui.sessions.mentionQuery
import io.github.tianli0.switchtether.ui.sessions.parseMention
import io.github.tianli0.switchtether.ui.sessions.withoutMention
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A desktop with delegation (§7.16) that records what the phone asked. */
private class DelegationRepo(
    val base: FakeSessionRepository,
    var features: Set<String> = setOf("managed_sessions", "managed_opencode", "delegation"),
) : SessionRepository by base {
    val delegated = mutableListOf<Pair<String, DelegateBody>>()
    val returned = mutableListOf<String>()
    val cancelled = mutableListOf<String>()
    var optionsFor = mutableListOf<String>()

    override suspend fun features(): Set<String> = features
    override suspend fun modelOptions(agent: String, sessionId: String?): ModelOptions {
        optionsFor += agent
        return base.modelOptions(agent, sessionId)
    }

    /** When set, a delegation waits for it (still in flight). */
    var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    /** When set, the desktop refuses the delegation with it. */
    var refuse: CommandOutcome? = null

    override suspend fun delegate(parentId: String, body: DelegateBody, commandId: String): CommandOutcome {
        delegated += parentId to body.copy(commandId = commandId)
        gate?.await()
        refuse?.let { return it }
        val view = """{"delegationId":"d1","parentSessionId":"$parentId","childSessionId":"codex:c","agent":"${body.agent}",
            "task":${kotlinx.serialization.json.JsonPrimitive(body.task)},"status":"starting","createdAtMs":1764669600000}"""
        return CommandOutcome.Succeeded(commandId, CommandResponse(ProtocolJson.parseToJsonElement(view), false))
    }

    override suspend fun returnDelegation(delegationId: String, commandId: String): CommandOutcome {
        returned += delegationId
        return CommandOutcome.Succeeded(commandId, CommandResponse(JsonObject(emptyMap()), false))
    }

    override suspend fun cancelDelegation(delegationId: String, commandId: String): CommandOutcome {
        cancelled += delegationId
        return CommandOutcome.Succeeded(commandId, CommandResponse(JsonObject(emptyMap()), false))
    }
}

private fun parentSession(cwd: String? = "D:/proj/app", send: String = "VERIFIED") = FakeSessionRepository().apply {
    detail = SessionDetail(
        summary(control = "full", agent = "claude_code").copy(managed = true, origin = "managed", cwd = cwd),
        caps(send = send),
        emptyList(),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class DelegationTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val agents = listOf("claude_code", "codex", "dsh", "opencode")

    @Test
    fun mentionRules() {
        assertEquals("", mentionQuery("@"))
        assertEquals("co", mentionQuery("@co"))
        assertNull(mentionQuery("@codex review"))
        assertNull(mentionQuery("hello @codex"))
        assertEquals(agents, mentionMatches("", agents))
        assertEquals(listOf("claude_code", "codex"), mentionMatches("c", agents))
        assertEquals(listOf("codex"), mentionMatches("CO", agents))
        assertEquals(listOf("dsh"), mentionMatches("deep", agents))
        assertEquals(listOf("opencode"), mentionMatches("oc", agents))
        assertTrue("agy is not offered here", mentionMatches("gemini", agents).isEmpty())

        assertEquals("codex" to "review this\nplease", parseMention("@codex review this\nplease", agents))
        assertEquals("claude_code" to "x", parseMention("@Claude x", agents))
        assertNull(parseMention("@codex", agents))
        assertNull(parseMention("@codex   ", agents))
        assertNull(parseMention("@someone hi", agents))
        assertNull(parseMention("mail me@codex hi", agents))

        assertEquals("", withoutMention("@co"))
        assertEquals("fix it", withoutMention("@codex fix it"))
        assertEquals("plain", withoutMention("plain"))
    }

    @Test
    fun theTargetBecomesTheRequestBody() {
        val body = DelegateTarget("codex", model = "gpt-5.5", effort = "high", permissionMode = "default", recentTurns = 12, turnDiff = false, uncommitted = true, autoReturn = true)
            .body("Review", listOf("att-1"))
        assertEquals("codex", body.agent)
        assertEquals("gpt-5.5", body.model)
        assertNull("the default mode is not sent", body.permissionMode)
        assertEquals(10, body.context.recentTurns)
        assertTrue(body.context.uncommitted && !body.context.turnDiff)
        assertEquals(listOf("att-1"), body.attachments)
        assertEquals("auto", body.returnMode)
        val plain = DelegateTarget("dsh", model = "default").body("x", emptyList())
        assertNull(plain.model)
        assertEquals("manual", plain.returnMode)
        assertEquals(3, plain.context.recentTurns)
    }

    @Test
    fun pickingAnAgentAndSendingDelegatesInsteadOfSending() = runTest(dispatcher) {
        val repo = DelegationRepo(parentSession())
        val vm = SessionDetailViewModel("s1", FakeConnection(), repo, FakeDrafts())
        advanceUntilIdle()
        assertEquals(listOf("claude_code", "codex", "dsh", "opencode"), vm.state.value.delegationAgents)
        assertTrue(vm.state.value.canDelegate)

        vm.setDraft("@co")
        assertEquals(listOf("codex"), vm.state.value.mentionSuggestionsFor(vm.draft.value))
        vm.pickDelegateAgent("codex")
        advanceUntilIdle()
        assertEquals("", vm.draft.value)
        assertEquals("codex", vm.state.value.delegateTarget?.agent)
        assertEquals(listOf("codex"), repo.optionsFor)
        assertTrue("no second panel while the chip is there", vm.state.value.mentionSuggestionsFor("@").isEmpty())

        vm.updateDelegateTarget(vm.state.value.delegateTarget!!.copy(model = "gpt-5.5", effort = "high"))
        vm.setDraft("Review this turn")
        vm.sendOrDelegate("委派任务")
        advanceUntilIdle()
        assertEquals(1, repo.delegated.size)
        val (parent, body) = repo.delegated.single()
        assertEquals("s1", parent)
        assertEquals("Review this turn", body.task)
        assertEquals("gpt-5.5", body.model)
        assertTrue("nothing was sent to this session's agent", repo.base.sent.isEmpty())
        // The composer is an ordinary message box again; the row shows at once.
        assertNull(vm.state.value.delegateTarget)
        assertEquals("", vm.draft.value)
        val row = vm.state.value.log["dlg:d1"]!!
        assertEquals(EventKinds.DELEGATION, row.kind)
        assertTrue(vm.state.value.items.any { it.event.id == "dlg:d1" })

        // Typed in full: the agent's last settings are used.
        vm.setDraft("@codex and the tests too")
        vm.sendOrDelegate("委派任务")
        advanceUntilIdle()
        val second = repo.delegated.last().second
        assertEquals("and the tests too", second.task)
        assertEquals("gpt-5.5", second.model)

        // An ordinary message still goes to this session.
        vm.setDraft("hello @codex")
        vm.sendOrDelegate("委派任务")
        advanceUntilIdle()
        assertEquals(2, repo.delegated.size)
        assertEquals("hello @codex", repo.base.sent.single().second)

        vm.returnDelegation("回传", "d1")
        vm.cancelDelegation("停止", "d1")
        advanceUntilIdle()
        assertEquals(listOf("d1"), repo.returned)
        assertEquals(listOf("d1"), repo.cancelled)
    }

    @Test
    fun nothingIsOfferedWithoutTheFeatureOrAFolder() = runTest(dispatcher) {
        val older = DelegationRepo(parentSession(), features = setOf("managed_sessions"))
        val vm = SessionDetailViewModel("s1", FakeConnection(), older, FakeDrafts())
        advanceUntilIdle()
        assertTrue(vm.state.value.delegationAgents.isEmpty())
        vm.setDraft("@")
        assertTrue(vm.state.value.mentionSuggestionsFor(vm.draft.value).isEmpty())
        vm.setDraft("@codex do it")
        vm.sendOrDelegate("委派任务")
        advanceUntilIdle()
        assertTrue(older.delegated.isEmpty())
        assertEquals("@codex do it", older.base.sent.single().second)

        val noFolder = DelegationRepo(parentSession(cwd = null))
        val vm2 = SessionDetailViewModel("s1", FakeConnection(), noFolder, FakeDrafts())
        advanceUntilIdle()
        assertTrue(!vm2.state.value.canDelegate)
        vm2.setDraft("@")
        assertTrue(vm2.state.value.mentionSuggestionsFor(vm2.draft.value).isEmpty())
    }

    @Test
    fun aDelegationInFlightTakesNoSecondTap() = runTest(dispatcher) {
        val repo = DelegationRepo(parentSession())
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        repo.gate = gate
        val vm = SessionDetailViewModel("s1", FakeConnection(), repo, FakeDrafts())
        advanceUntilIdle()
        vm.pickDelegateAgent("opencode")
        vm.setDraft("Write the tests")
        vm.sendOrDelegate("委派任务")
        advanceUntilIdle()
        assertTrue("busy while the desktop has not answered", vm.state.value.delegating)
        // Tapped again (and again) while it spins: nothing more is sent.
        vm.sendOrDelegate("委派任务")
        vm.delegate("委派任务")
        advanceUntilIdle()
        assertEquals(1, repo.delegated.size)
        assertTrue(repo.base.sent.isEmpty())
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(!vm.state.value.delegating)
        assertNull(vm.state.value.delegateTarget)
        assertEquals("", vm.draft.value)

        // Refused: the spinner stops, the chip and the task stay for another try.
        repo.gate = null
        repo.refuse = CommandOutcome.NotSent("c2", java.io.IOException("offline"))
        vm.pickDelegateAgent("codex")
        vm.setDraft("Review")
        vm.sendOrDelegate("委派任务")
        advanceUntilIdle()
        assertEquals(2, repo.delegated.size)
        assertTrue(!vm.state.value.delegating)
        assertEquals("codex", vm.state.value.delegateTarget?.agent)
        assertEquals("Review", vm.draft.value)
    }
}
