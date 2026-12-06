package io.github.tianli0.switchtether

import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.protocol.SessionCapabilities
import io.github.tianli0.switchtether.remote.protocol.SessionDetail
import io.github.tianli0.switchtether.remote.protocol.SessionSummary
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.sessions.CODEX_GOAL_ID
import io.github.tianli0.switchtether.ui.sessions.CodexGoalSheet
import io.github.tianli0.switchtether.ui.sessions.SessionDetailContent
import io.github.tianli0.switchtether.ui.sessions.SessionDetailState
import io.github.tianli0.switchtether.ui.sessions.render.RenderContext
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the docked Goal + Plan composer deck (collapsed & expanded) and the Codex Goal bottom
 * sheet in light and dark mode into `build/outputs/screenshots/deck-*.png`.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class ComposerDeckScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val codex = SessionSummary(
        id = "codex:goal-preview",
        agent = "codex",
        origin = "managed",
        nativeId = "019a2b3c-4d5e-6f70-8192-a3b4c5d6e7f8",
        title = "适配 Codex Goal 与输入框停靠栏",
        cwd = "D:\\develop\\SwitchTether",
        project = "SwitchTether",
        liveness = "live",
        status = "busy",
        control = "full",
        managed = true,
        model = "gpt-5.4",
        effort = "high",
        lastActiveAtMs = 1_794_600_000_000,
    )

    private val caps = SessionCapabilities(
        readHistory = "VERIFIED",
        liveEvents = "VERIFIED",
        sendMessage = "VERIFIED",
        approve = "VERIFIED",
        answerQuestion = "VERIFIED",
        interrupt = "VERIFIED",
        continueSession = null,
        reason = null,
    )

    private fun sampleState(status: String = "busy"): SessionDetailState = SessionDetailState(
        sessionId = codex.id,
        detail = Loadable.Ready(SessionDetail(codex.copy(status = status), caps, emptyList())),
        events = Loadable.Ready(Unit),
        connection = ONLINE,
    ).derive(
        log = AgentEventLog.of(
            listOf(
                event(
                    "u1",
                    1,
                    EventKinds.USER_MESSAGE,
                    """{"text":"把 Codex 的 Goal 适配好，顺便把 Plan 和 Goal 放到输入框上面展示","source":"phone"}""",
                    session = codex.id,
                ),
                event(
                    "a1",
                    2,
                    EventKinds.ASSISTANT_MESSAGE,
                    """{"text":"好的，我已经完成桌面端 `thread/goal/get` 与 `thread/goal/set` 协议适配，正在把移动端输入框上方的毛玻璃停靠卡片接进会话页并补齐单元测试。"}""",
                    session = codex.id,
                ),
                event(
                    CODEX_GOAL_ID,
                    3,
                    EventKinds.SYSTEM,
                    """{"subtype":"goal","text":"完成 Codex Goal 全链路适配并通过桌面端与 Android 全部测试","goal":{"objective":"完成 Codex Goal 全链路适配并通过桌面端与 Android 全部测试","status":"active","tokenBudget":120000,"tokensUsed":42800,"timeUsedSeconds":318}}""",
                    session = codex.id,
                ),
                event(
                    "p1",
                    4,
                    EventKinds.PLAN,
                    """{"explanation":"按协议层 → 停靠 UI → 单测校验的顺序推进","items":[{"text":"桌面端接入 thread/goal/get/set/clear 与 rollout 解析","status":"completed"},{"text":"设计输入框上方毛玻璃 ComposerDeck 合并卡片","status":"completed"},{"text":"接入 CodexGoalSheet 面板与 /goal 快捷命令","status":"in_progress"},{"text":"运行 Rust clippy/test 与 Android Gradle 全量校验","status":"pending"}]}""",
                    session = codex.id,
                ),
            ),
        ),
    )

    private val ctx = RenderContext(
        agent = "codex",
        agentLabel = "Codex",
        approve = CapStatus.VERIFIED,
        answer = CapStatus.VERIFIED,
        capabilityReason = null,
        online = true,
        onApprove = { _, _, _ -> },
        onAnswer = { _, _ -> },
        onLoadPayload = {},
        payloadOf = { null },
        onToggleCollapse = {},
        isCollapsed = { false },
        onLink = {},
    )

    private fun shot(name: String) {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(600)
        val roots = rootViews()
        val base = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread {
            val canvas = android.graphics.Canvas(bitmap)
            roots.forEach { v ->
                val loc = IntArray(2).also(v::getLocationOnScreen)
                canvas.save()
                canvas.translate(loc[0].toFloat(), loc[1].toFloat())
                v.draw(canvas)
                canvas.restore()
            }
        }
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun rootViews(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = global.getMethod("getInstance").invoke(null)
        val field = global.getDeclaredField("mViews").apply { isAccessible = true }
        return (field.get(instance) as List<View>).toList()
    }

    private fun renderDeck(mode: ThemeMode, prefix: String) {
        val st = sampleState(status = "busy")
        rule.setContent {
            SwitchTetherTheme(mode) {
                SessionDetailContent(
                    state = st,
                    initialTitle = codex.title,
                    ctx = ctx,
                    busy = null,
                    onBack = {},
                    onReload = {},
                    onLoadOlder = {},
                    onToggleSteps = {},
                    onDraft = {},
                    onSend = {},
                    onInterrupt = {},
                    onContinue = {},
                    onRetryConnection = {},
                    onGoalClick = {},
                    onGoalCommand = {},
                )
            }
        }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("composer-deck").assertIsDisplayed()
        rule.onNodeWithTag("dock-goal").assertIsDisplayed()
        rule.onNodeWithTag("dock-plan").assertIsDisplayed()
        shot("$prefix-collapsed")

        // Expand docked plan in-place above the composer.
        rule.onNodeWithTag("dock-plan").performClick()
        rule.mainClock.advanceTimeBy(600)
        shot("$prefix-plan-expanded")
        rule.mainClock.autoAdvance = true
    }

    private fun renderGoalSheet(mode: ThemeMode, name: String) {
        val st = sampleState(status = "idle")
        var clickedCmd by mutableStateOf<String?>(null)
        rule.setContent {
            SwitchTetherTheme(mode) {
                SessionDetailContent(
                    state = st,
                    initialTitle = codex.title,
                    ctx = ctx,
                    busy = null,
                    onBack = {},
                    onReload = {},
                    onLoadOlder = {},
                    onToggleSteps = {},
                    onDraft = {},
                    onSend = {},
                    onInterrupt = {},
                    onContinue = {},
                    onRetryConnection = {},
                    onGoalClick = {},
                    onGoalCommand = {},
                )
                CodexGoalSheet(
                    show = true,
                    goal = st.codexGoal,
                    canControl = true,
                    onCommand = { clickedCmd = it },
                    onDismiss = {},
                )
            }
        }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1200)
        rule.onNodeWithTag("goal-sheet-toggle").assertIsDisplayed()
        rule.onNodeWithTag("goal-sheet-edit").assertIsDisplayed()
        rule.onNodeWithTag("goal-sheet-clear").assertIsDisplayed()
        shot(name)
        rule.onNodeWithTag("goal-sheet-toggle").performClick()
        org.junit.Assert.assertEquals("/goal pause", clickedCmd)
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun lightModeDeck() {
        renderDeck(ThemeMode.LIGHT, "deck-light")
    }

    @Test
    fun darkModeDeck() {
        renderDeck(ThemeMode.DARK, "deck-dark")
    }

    @Test
    fun lightModeGoalSheet() {
        renderGoalSheet(ThemeMode.LIGHT, "deck-light-goal-sheet")
    }

    @Test
    fun darkModeGoalSheet() {
        renderGoalSheet(ThemeMode.DARK, "deck-dark-goal-sheet")
    }
}
