package io.github.tianli0.switchtether

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.suqi8.coui.kmp.blur.LocalBlurEnabled
import io.github.suqi8.coui.kmp.layout.SheetActionCapsule
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SheetBackdropTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun lightPanelSamplesLiveHost() = verifyHostSampling(ThemeMode.LIGHT)

    @Test fun darkPanelSamplesLiveHost() = verifyHostSampling(ThemeMode.DARK)

    @Test
    fun fullHeightEntranceSettlesWithoutJumpingToTheStatusBar() {
        val shown = mutableStateOf(true)
        rule.setContent {
            SwitchTetherTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalBlurEnabled provides false) {
                    PanelSheet(show = shown.value, title = "Panel", onDismissRequest = {}, fullHeight = true) {
                        Box(Modifier.fillMaxSize().testTag("panel-body"))
                    }
                }
            }
        }
        val body = rule.onNodeWithTag("panel-body")
        val expandedTop = body.fetchSemanticsNode().boundsInRoot.top
        rule.runOnIdle { shown.value = false }
        body.assertDoesNotExist()

        rule.mainClock.autoAdvance = false
        rule.runOnIdle { shown.value = true }
        val remaining = (1..72).mapNotNull {
            rule.mainClock.advanceTimeByFrame()
            rule.onAllNodesWithTag("panel-body").fetchSemanticsNodes(atLeastOneRootRequired = false)
                .singleOrNull()?.boundsInRoot?.takeUnless { it.isEmpty }?.let { it.top - expandedTop }
        }
        assertEquals(0f, remaining.last(), 1f)
        val lastVisibleOffset = remaining.last { it > 0f }
        assertTrue("Panel jumped the last $lastVisibleOffset px to the expanded position", lastVisibleOffset <= 2f)
        assertTrue("Panel reversed during entrance: $remaining", remaining.zipWithNext().all { (before, after) -> after <= before })
    }

    @Test
    fun exitCanReverseBeforeThePanelIsRemoved() {
        val shown = mutableStateOf(true)
        showMotionPanel(shown)
        val body = rule.onNodeWithTag("panel-body")
        val expandedTop = body.fetchSemanticsNode().boundsInRoot.top

        rule.mainClock.autoAdvance = false
        rule.runOnIdle { shown.value = false }
        rule.mainClock.advanceTimeBy(112)
        val closingTop = body.fetchSemanticsNode().boundsInRoot.top
        assertTrue("Expanded top $expandedTop, closing top $closingTop", closingTop > expandedTop)

        rule.runOnIdle { shown.value = true }
        rule.mainClock.advanceTimeBy(160)
        assertTrue("Expected the panel to move up again", body.fetchSemanticsNode().boundsInRoot.top < closingTop)
        rule.mainClock.autoAdvance = true
        assertEquals(expandedTop, body.fetchSemanticsNode().boundsInRoot.top, 1f)

        rule.runOnIdle { shown.value = false }
        body.assertDoesNotExist()
    }

    @Test
    fun shortDragReturnsAndLongDragDismisses() {
        val shown = mutableStateOf(true)
        showMotionPanel(shown)
        val body = rule.onNodeWithTag("panel-body")
        val expandedTop = body.fetchSemanticsNode().boundsInRoot.top

        body.performTouchInput { swipeDown(startY = height * 0.25f, endY = height * 0.40f, durationMillis = 900) }
        assertEquals(expandedTop, body.fetchSemanticsNode().boundsInRoot.top, 1f)

        body.performTouchInput { swipeDown(startY = height * 0.10f, endY = height * 0.95f, durationMillis = 550) }
        body.assertDoesNotExist()
    }

    private fun showMotionPanel(shown: androidx.compose.runtime.MutableState<Boolean>) {
        rule.setContent {
            SwitchTetherTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalBlurEnabled provides false) {
                    PanelSheet(show = shown.value, title = "Panel", onDismissRequest = { shown.value = false }) {
                        Box(Modifier.fillMaxWidth().height(320.dp).testTag("panel-body"))
                    }
                }
            }
        }
    }

    private fun verifyHostSampling(mode: ThemeMode) {
        val hostColor = mutableStateOf(Color.Red)
        rule.setContent {
            SwitchTetherTheme(mode) {
                CompositionLocalProvider(LocalBlurEnabled provides true) {
                    Box(Modifier.fillMaxSize().background(hostColor.value)) {
                        PanelSheet(
                            show = true,
                            title = "Panel",
                            onDismissRequest = {},
                            endAction = {
                                SheetActionCapsule("Start", onClick = {}, modifier = Modifier.testTag("glass-action"))
                            },
                        ) {
                            Box(Modifier.fillMaxWidth().height(260.dp))
                        }
                    }
                }
            }
        }

        fun hasHostTint(red: Boolean): Boolean {
            val bounds = rule.onNodeWithTag("glass-action").fetchSemanticsNode().boundsInRoot
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val image = checkNotNull(automation.takeScreenshot())
            val density = rule.activity.resources.displayMetrics.density
            return try {
                val panelY = image.height - (115 * density).toInt()
                val buttonX = (bounds.left + 8 * density).toInt()
                val buttonY = bounds.center.y.toInt()
                if (bounds.width <= 0f || buttonX !in 0 until image.width || buttonY !in 0 until image.height) {
                    false
                } else {
                    val panel = image.getPixel(image.width / 2, panelY)
                    val button = image.getPixel(buttonX, buttonY)
                    fun difference(color: Int) = AndroidColor.red(color) - AndroidColor.blue(color)
                    if (red) {
                        difference(panel) > 5 && difference(button) > 2 && AndroidColor.blue(panel) > 5
                    } else {
                        difference(panel) < -5 && difference(button) < -2 && AndroidColor.red(panel) > 5
                    }
                }
            } finally {
                image.recycle()
            }
        }

        rule.waitUntil(5_000) { hasHostTint(red = true) }
        rule.runOnIdle { hostColor.value = Color.Blue }
        rule.waitUntil(5_000) { hasHostTint(red = false) }
    }
}
