package io.github.tianli0.switchtether

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import io.github.tianli0.switchtether.ui.sessions.Composer
import io.github.tianli0.switchtether.ui.sessions.SessionDetailState
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.remote.protocol.SessionDetail
import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.ui.sessions.CodexGoalSheet
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w360dp-h800dp-xxhdpi")
class CodexGoalTest {
    @get:Rule val rule = createComposeRule()
    private val goal = ProtocolJson.parseToJsonElement("""{"objective":"Ship the fix","status":"paused","tokensUsed":250,"tokenBudget":1000,"timeUsedSeconds":65}""").jsonObject

    @Test
    fun composerPinsGoalAboveInputAndLeavesExplicitStatusRepliesInTheTimeline() {
        val detail = SessionDetail(summary(agent = "codex", control = "full"), caps(send = "VERIFIED"), emptyList(), codexGoal = goal)
        val data = ProtocolJson.parseToJsonElement("""{"subtype":"goal","goal":$goal}""").jsonObject
        val root = AgentEvent("goal:current", kind = "system", data = data)
        val status = root.copy(id = "reply", data = ProtocolJson.parseToJsonElement("""{"subtype":"goal_status","goal":$goal}""").jsonObject)
        val log = AgentEventLog.of(listOf(root, status))
        assertEquals(listOf("reply"), log.renderItems().map { it.event.id })
        val st = SessionDetailState(sessionId = "s1", detail = Loadable.Ready(detail), connection = ONLINE).derive(log = log)
        var command = ""
        var opened = false
        rule.setContent {
            SwitchTetherTheme { Composer(st, null, {}, {}, {}, {}, onOpenGoal = { opened = true }, onGoalCommand = { command = it }) }
        }
        val strip = rule.onNodeWithTag("composer-goal")
        strip.assertIsDisplayed()
        assertTrue(strip.fetchSemanticsNode().boundsInRoot.bottom <= rule.onNodeWithTag("composer-card").fetchSemanticsNode().boundsInRoot.top)
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertDoesNotExist()
        rule.onNodeWithText("Ship the fix").performClick()
        assertTrue(opened)
        rule.onNodeWithContentDescription("Resume").performClick()
        assertEquals("/goal resume", command)
    }

    @Test
    fun desktopQueueExpandsAboveTheGoalAndComposer() {
        val data = ProtocolJson.parseToJsonElement("""{"subtype":"desktop_queue","entries":[{"text":"Check notes","attachments":1}]}""").jsonObject
        val queue = AgentEvent("cx-desktop-queue", kind = "system", data = data)
        val detail = SessionDetail(summary(agent = "codex", control = "full"), caps(send = "VERIFIED"), emptyList(), codexGoal = goal, codexQueue = queue)
        val state = SessionDetailState(sessionId = "s1", detail = Loadable.Ready(detail), connection = ONLINE)
        rule.setContent { SwitchTetherTheme { Composer(state, null, {}, {}, {}, {}) } }
        rule.onNodeWithText("Desktop queue · 1").performClick()
        val entry = rule.onNodeWithText("1. Check notes · Attachments · 1")
        entry.assertIsDisplayed()
        assertTrue(entry.fetchSemanticsNode().boundsInRoot.bottom <= rule.onNodeWithTag("composer-goal").fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    fun predictionCopiesIntoTheDraftOnTap() {
        val data = ProtocolJson.parseToJsonElement("""{"subtype":"prediction","text":"Check the result"}""").jsonObject
        val item = AgentEventLog.of(listOf(AgentEvent("suggestion", kind = "system", data = data))).renderItems().single()
        var draft = ""
        rule.setContent { SwitchTetherTheme { io.github.tianli0.switchtether.ui.sessions.render.CodexActivity(item) { draft = it } } }
        assertEquals("", draft)
        rule.onNodeWithText("Add to draft").performClick()
        assertEquals("Check the result", draft)
    }

    @Test
    fun pausedGoalShowsAccountingAndResumesThroughTheComposerCommand() {
        val sent = mutableListOf<String>()
        rule.setContent { SwitchTetherTheme { CodexGoalSheet(true, goal, true, { sent += it }, {}) } }
        rule.onNodeWithText("Goal paused").assertIsDisplayed()
        rule.onNodeWithText("Token usage · 250 / 1,000", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Resume").performClick()
        assertEquals(listOf("/goal resume"), sent)
    }

    @Test
    fun observedGoalKeepsItsObjectiveWithoutMutationControls() {
        rule.setContent { SwitchTetherTheme { CodexGoalSheet(true, goal, false, { error("read only") }, {}) } }
        rule.onNodeWithText("Ship the fix").assertIsDisplayed()
        rule.onNodeWithText("Resume").assertDoesNotExist()
        rule.onNodeWithText("Edit goal").assertDoesNotExist()
        rule.onNodeWithText("Clear goal").assertDoesNotExist()
    }
}
