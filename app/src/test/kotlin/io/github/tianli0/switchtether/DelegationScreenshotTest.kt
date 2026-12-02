package io.github.tianli0.switchtether

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.sessions.DelegateTarget
import io.github.tianli0.switchtether.ui.sessions.DelegateTargetBar
import io.github.tianli0.switchtether.ui.sessions.MentionSuggestionPanel
import io.github.tianli0.switchtether.ui.sessions.render.AgentEventRegistry
import io.github.tianli0.switchtether.ui.sessions.render.RenderContext
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Delegation on the phone (docs/ANDROID_UI.md §45): the parent's rows (running, done with its
 * answer, returned, failed), the returned answer, the delegated session's first message, the "@"
 * panel and the composer chip, light and dark. Images go to build/outputs/screenshots/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w411dp-h1400dp-xxhdpi")
class DelegationScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val opened = mutableListOf<String>()
    private val returned = mutableListOf<String>()

    private val ctx = RenderContext(
        agent = "claude_code", agentLabel = "Claude Code", approve = CapStatus.VERIFIED, answer = CapStatus.VERIFIED, capabilityReason = null, online = true,
        onApprove = { _, _, _ -> }, onAnswer = { _, _ -> }, onLoadPayload = {}, payloadOf = { null }, onToggleCollapse = {}, isCollapsed = { false }, onLink = {},
        onOpenSession = { opened += it }, onReturnDelegation = { returned += it }, onCancelDelegation = {},
    )

    private fun row(id: String, status: String, extra: String = "", agent: String = "codex", model: String = "\"gpt-5.5\"", effort: String = "\"high\"") =
        event(
            "dlg:$id", 10, "delegation",
            """{"delegationId":"$id","parentSessionId":"claude:p","childSessionId":"codex:$id","agent":"$agent","model":$model,"effort":$effort,
                "task":"审查这一轮的改动，重点看错误处理和重试逻辑。","context":["conversation.md","turn.diff"],"returnMode":"manual",
                "status":"$status","createdAtMs":1764669600000$extra}""",
        )

    private val answer = "发现两个问题：\\n\\n1. `parse()` 吞掉了 I/O 错误，调用方拿不到失败原因。\\n2. 重试循环没有上限，网络断开时会一直重试。\\n\\n建议给重试加上最多 3 次和指数退避。"

    private fun items() = listOf(
        row("d1", "running"),
        row("d2", "completed", ""","result":"$answer","finishedAtMs":1764669700000"""),
        row("d3", "completed", ""","result":"已补充 4 个测试用例，全部通过。","finishedAtMs":1764669700000,"returnedAtMs":1764669760000""", agent = "opencode", model = "\"opencode/deepseek-v4.1-flash-free\"", effort = "null"),
        row("d4", "failed", ""","error":"The agent reported an error: rate limited.","finishedAtMs":1764669700000""", agent = "claude_code", model = "\"haiku\"", effort = "null"),
        event(
            "u9", 11, "user_message",
            """{"text":"The user asked another coding agent (Codex) to do this:","delegationResult":{"delegationId":"d2","agent":"codex","model":"gpt-5.5","effort":"high",
                "task":"审查这一轮的改动，重点看错误处理和重试逻辑。","result":"$answer"}}""",
        ),
        event(
            "u1", 1, "user_message",
            """{"text":"审查这一轮的改动，重点看错误处理和重试逻辑。","delegation":{"delegationId":"d2","fromSessionId":"claude:p"},
                "attachments":[{"name":"conversation.md","path":"D:/data/attachments/2025-12-02/dlg-x/conversation.md"},{"name":"turn.diff","path":"D:/data/attachments/2025-12-02/dlg-x/turn.diff"}]}""",
            session = "codex:d2",
        ),
    ).map { RenderItem(it, 0, null, null, false) }

    @Composable
    private fun Timeline() {
        Column(Modifier.background(io.github.tianli0.coui17.patterns.pageContainerColor()).padding(12.dp)) {
            items().forEach { AgentEventRegistry.rendererFor(it.event.kind)(it, ctx) }
        }
    }

    @Composable
    private fun ComposerPieces() {
        Column(Modifier.background(io.github.tianli0.coui17.patterns.pageContainerColor()).padding(12.dp)) {
            MentionSuggestionPanel(listOf("codex", "opencode", "dsh"), onPick = {})
            DelegateTargetBar(DelegateTarget("codex", model = "gpt-5.5", effort = "high"), onEdit = {}, onClear = {})
            DelegateTargetBar(DelegateTarget("codex", model = "gpt-5.5", effort = "high"), onEdit = {}, onClear = {}, sending = true)
        }
    }

    private fun shot(name: String) {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(800)
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun timelineLight() {
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) { Timeline() } }
        shot("delegation-light")
    }

    @Test
    fun timelineDark() {
        rule.setContent { SwitchTetherTheme(ThemeMode.DARK) { Timeline() } }
        shot("delegation-dark")
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h700dp-xxhdpi")
    fun composerLightAndDark() {
        rule.setContent {
            Column {
                SwitchTetherTheme(ThemeMode.LIGHT) { ComposerPieces() }
                SwitchTetherTheme(ThemeMode.DARK) { ComposerPieces() }
            }
        }
        // The panel grows in: let it finish.
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1500)
        shot("delegation-composer")
    }

    @Test
    fun actionsReachTheCallbacks() {
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) { Timeline() } }
        rule.onNodeWithTag("delegation-d2").assertExists()
        rule.onNodeWithText("回传给 Claude Code").performClick()
        assertEquals(listOf("d2"), returned)
        rule.onNodeWithText("再次回传").assertExists()
        rule.onNodeWithText("Codex 的结果").assertExists()
        rule.onNodeWithText("来自另一会话的委派").performClick()
        assertEquals(listOf("claude:p"), opened)
        rule.onNodeWithText("rate limited", substring = true).assertExists()
    }
}
