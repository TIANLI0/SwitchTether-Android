package io.github.tianli0.switchtether

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.data.PairedDesktop
import io.github.tianli0.switchtether.remote.api.Endpoint
import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.SessionCapabilities
import io.github.tianli0.switchtether.remote.protocol.SessionDetail
import io.github.tianli0.switchtether.remote.protocol.SessionSummary
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.sessions.SessionDetailContent
import io.github.tianli0.switchtether.ui.sessions.SessionDetailState
import io.github.tianli0.switchtether.ui.sessions.render.RenderContext
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PendingRequestsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun event(id: String, seq: Long, kind: String, data: String) = AgentEvent(
        id = id, seq = seq, sessionId = "review", ts = "2026-12-05T01:32:00Z", kind = kind,
        data = ProtocolJson.parseToJsonElement(data).jsonObject,
    )

    @Test
    fun picksTheRightCardAndKeepsTheHeaderAtTheSameHeight() {
        val summary = SessionSummary(id = "review", nativeId = "review", agent = "codex", origin = "managed",
            title = "检查会话的交互细节", project = "SwitchTether", gitBranch = "main", liveness = "live", status = "idle", control = "full")
        val caps = SessionCapabilities(sendMessage = "VERIFIED", approve = "VERIFIED", answerQuestion = "VERIFIED")
        val desktop = PairedDesktop("desktop", "Desktop", "ab".repeat(32), listOf("localhost"), "localhost", 47615, "phone", "test", null, false, 0L)
        val approval = event("approval", 1, "approval_request",
            """{"requestId":"run","title":"运行界面测试","command":"./gradlew testDebugUnitTest","options":[{"id":"allow"},{"id":"deny"}]}""")
        val question = event("question", 2, "question",
            """{"requestId":"theme","questions":[{"id":"theme","question":"要先看哪种主题？","options":[{"label":"浅色"},{"label":"深色"}]}]}""")
        val messages = (3L..25).map { seq ->
            event("m$seq", seq, "assistant_message", """{"text":"已检查第 $seq 项。"}""")
        }
        val state = mutableStateOf(SessionDetailState(
            sessionId = summary.id, detail = Loadable.Ready(SessionDetail(summary, caps, emptyList())),
            events = Loadable.Ready(Unit), connection = ConnectionState.Online(desktop, Endpoint("localhost", 47615), null),
        ).derive(log = AgentEventLog.of(messages)))
        val decisions = mutableListOf<Pair<String, String>>()
        val ctx = RenderContext(
            agent = "codex", agentLabel = "Codex", approve = CapStatus.VERIFIED, answer = CapStatus.VERIFIED,
            capabilityReason = null, online = true,
            onApprove = { id, decision, _ -> decisions += id to decision }, onAnswer = { _, _ -> error("Unexpected answer") },
            onLoadPayload = {}, payloadOf = { null }, onToggleCollapse = {}, isCollapsed = { false }, onLink = {},
        )
        rule.setContent {
            SwitchTetherTheme {
                SessionDetailContent(
                    state.value, null, ctx, null, onBack = {}, onReload = {}, onLoadOlder = {}, onToggleSteps = {},
                    onDraft = {}, onSend = {}, onInterrupt = {}, onContinue = {}, onRetryConnection = {},
                    onOpenTools = {}, onOpenChanges = {},
                )
            }
        }
        // Read the labels as the user sees them, independently of the app’s generated resource IDs.
        val chinese = rule.activity.resources.configuration.locales[0].language == "zh"
        val chip = rule.onNodeWithTag("chip-status")
        val originalBottom = chip.fetchSemanticsNode().boundsInRoot.bottom
        rule.runOnIdle { state.value = state.value.derive(log = state.value.log.upsert(listOf(approval, question))) }
        chip.assertTextEquals(if (chinese) "待处理 · 2" else "2 pending")
        assertEquals(originalBottom, chip.fetchSemanticsNode().boundsInRoot.bottom, 1f)
        chip.performClick()
        rule.onNodeWithTag("pending-request-approval").assertIsDisplayed()
        capture("pending-list")
        rule.onNodeWithTag("pending-request-question").performClick()
        rule.onNodeWithText("要先看哪种主题？").assertIsDisplayed()
        assertTrue(rule.onNodeWithText("要先看哪种主题？").fetchSemanticsNode().boundsInRoot.top >= originalBottom)

        chip.performClick()
        // The other device answers while the picker is open. Only the remaining request is selectable.
        rule.runOnIdle {
            val answered = question.copy(data = kotlinx.serialization.json.buildJsonObject {
                question.data.forEach { (key, value) -> put(key, value) }
                put("resolved", kotlinx.serialization.json.JsonPrimitive(true))
                put("answers", ProtocolJson.parseToJsonElement("""{"theme":"浅色"}"""))
            })
            state.value = state.value.derive(log = state.value.log.upsert(answered))
        }
        rule.onNodeWithTag("pending-request-question").assertDoesNotExist()
        rule.onNodeWithTag("pending-request-approval").performClick()
        chip.assertTextEquals(if (chinese) "待确认" else "Needs approval").performClick()
        rule.onNodeWithText("运行界面测试").assertIsDisplayed()
        assertTrue(decisions.isEmpty())
        capture("pending-approval")
        rule.onNodeWithText(if (chinese) "拒绝" else "Deny").assertIsDisplayed()
        rule.onNodeWithText(if (chinese) "允许" else "Allow").performClick()
        assertEquals(listOf("run" to "allow"), decisions)
        rule.runOnIdle {
            val resolved = event("resolution", 26, "approval_resolved", """{"requestId":"run","decision":"allow"}""")
            state.value = state.value.derive(log = state.value.log.upsert(resolved))
        }
        chip.assertTextEquals(if (chinese) "空闲" else "idle")
        assertEquals(originalBottom, chip.fetchSemanticsNode().boundsInRoot.bottom, 1f)
    }

    private fun capture(name: String) {
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        val bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        rule.activity.cacheDir.resolve("$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
