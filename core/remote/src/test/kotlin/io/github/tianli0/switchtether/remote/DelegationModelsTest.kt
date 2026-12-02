package io.github.tianli0.switchtether.remote

import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.DelegateBody
import io.github.tianli0.switchtether.remote.protocol.DelegatedFrom
import io.github.tianli0.switchtether.remote.protocol.DelegationContext
import io.github.tianli0.switchtether.remote.protocol.DelegationOrigin
import io.github.tianli0.switchtether.remote.protocol.DelegationResult
import io.github.tianli0.switchtether.remote.protocol.DelegationView
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.SessionSummary
import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Delegation (§7.16) against the shared fixture `protocol/fixtures/delegation.json`. */
class DelegationModelsTest {
    private val fx: JsonObject by lazy {
        val dir = System.getProperty("switchtether.fixtures") ?: "../../protocol/fixtures"
        val f = File(dir, "delegation.json")
        assertTrue("fixture missing: ${f.absolutePath}", f.isFile)
        ProtocolJson.parseToJsonElement(f.readText()).jsonObject
    }

    @Test
    fun requestBodyEncodesLikeTheFixture() {
        val body = DelegateBody(
            commandId = "7d1f0c2a-5b6e-4a8f-9c3d-2e1f0a9b8c7d",
            agent = "codex",
            task = "Review the changes of this turn. Focus on error handling.",
            model = "gpt-5.5",
            effort = "high",
            permissionMode = "readOnly",
            context = DelegationContext(recentTurns = 3, turnDiff = true, uncommitted = false),
        )
        assertEquals(fx["request"], ProtocolJson.encodeToJsonElement(DelegateBody.serializer(), body))
    }

    @Test
    fun viewEventAndSummaryParse() {
        val view = DelegationView.of(fx["view"]!!.jsonObject)!!
        assertEquals("codex", view.agent)
        assertTrue(view.completed && !view.active && !view.returned)
        assertEquals(listOf("conversation.md", "turn.diff"), view.context)
        assertEquals("codex:0199a1b2-0000-7000-8000-000000000002", view.childSessionId)
        assertTrue(view.result!!.startsWith("Two issues"))

        val event = ProtocolJson.decodeFromJsonElement(AgentEvent.serializer(), fx["event"]!!)
        assertEquals(EventKinds.DELEGATION, event.kind)
        assertTrue(EventKinds.DELEGATION in EventKinds.ALL)
        val running = DelegationView.of(event.data)!!
        assertTrue(running.active)
        assertNull(running.result)

        val summary = ProtocolJson.decodeFromString(
            SessionSummary.serializer(),
            """{"id":"codex:c","agent":"codex","delegatedFrom":${fx["summaryDelegatedFrom"]}}""",
        )
        assertEquals(DelegatedFrom("claude:3b43bbe3-222c-477a-87b5-41932274465b", "35c119cc-e7ea-4503-93ed-061134ffd4c2"), summary.delegatedFrom)
        assertNull(ProtocolJson.decodeFromString(SessionSummary.serializer(), """{"id":"x"}""").delegatedFrom)
    }

    @Test
    fun messagesOfBothSidesParse() {
        val task = fx["childTaskData"]!!.jsonObject
        val origin = DelegationOrigin.of(task)!!
        assertEquals("claude:3b43bbe3-222c-477a-87b5-41932274465b", origin.fromSessionId)
        assertNull(DelegationResult.of(task))

        val returned = fx["returnedData"]!!.jsonObject
        val r = DelegationResult.of(returned)!!
        assertEquals("codex", r.agent)
        assertEquals("gpt-5.5", r.model)
        assertEquals("Review the changes of this turn. Focus on error handling.", r.task)
        assertTrue(r.result!!.startsWith("Two issues"))
        assertNull(DelegationOrigin.of(returned))
        assertFalse(DelegationView.of(JsonObject(emptyMap())) != null)
    }
}
