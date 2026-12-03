package io.github.tianli0.switchtether

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.coui17.patterns.pageContainerColor
import io.github.tianli0.switchtether.remote.protocol.QuotaTier
import io.github.tianli0.switchtether.remote.protocol.QuotaView
import io.github.tianli0.switchtether.ui.home.DialArc
import io.github.tianli0.switchtether.ui.home.QuotaMenuRows
import io.github.tianli0.switchtether.ui.home.QuotaMenuWidth
import androidx.compose.foundation.layout.widthIn
import io.github.suqi8.coui.kmp.basic.ListPopupColumn
import io.github.suqi8.coui.kmp.theme.COUITheme
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.tianli0.switchtether.ui.home.QuotaGlance
import io.github.tianli0.switchtether.ui.home.arcSpan
import io.github.tianli0.switchtether.ui.home.dialTiers
import io.github.tianli0.switchtether.widget.QuotaWidgetRenderer
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home's quota dials: which windows go on which arc, a tap opens the Usage page, and renders of
 * the dials (at rest, one arc held) and the long-press menu's rows into
 * build/outputs/screenshots/home-quota-*.png. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rCN-w411dp-h640dp-xxhdpi")
class HomeQuotaDialTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun at(hours: Long) = Instant.now().plusSeconds(hours * 3600).toString()

    private val claude = QuotaView(
        "claude", true, null, "Max",
        listOf(
            QuotaTier("seven_day", 59.0, at(5 * 24 + 3)),
            QuotaTier("five_hour", 28.0, at(3)),
            QuotaTier("seven_day_opus", 12.0, at(5 * 24 + 3)),
            QuotaTier("seven_day_fable", 81.0, at(2 * 24 + 7)),
        ),
    )
    private val codex = QuotaView("codex", true, null, "Plus", listOf(QuotaTier("five_hour", 76.0, at(1)), QuotaTier("seven_day", 93.0, at(40))))
    private val agy = QuotaView(
        "agy", true, null, null,
        listOf(
            QuotaTier("agy_third_party_five_hour", 10.0, at(2)),
            QuotaTier("agy_gemini_five_hour", 0.0, at(4)),
            QuotaTier("agy_gemini_weekly", 35.0, at(100)),
        ),
    )

    @Test
    fun fiveHourOnTopWeekBelowWhateverTheServerOrder() {
        val t = dialTiers(claude)
        assertEquals("five_hour", t.top?.name)
        assertEquals("seven_day", t.bottom?.name)
        assertEquals("seven_day_fable", t.bottomEnd?.name)
        val g = dialTiers(agy)
        assertEquals("agy_gemini_five_hour", g.top?.name)
        assertEquals("agy_gemini_weekly", g.bottom?.name)
        assertNull(g.bottomEnd)
        // Fable without a weekly window takes the whole lower arc.
        val fableOnly = dialTiers(QuotaView("claude", true, null, null, listOf(QuotaTier("five_hour", 1.0, null), QuotaTier("seven_day_fable", 2.0, null))))
        assertEquals("seven_day_fable", fableOnly.bottom?.name)
        assertNull(fableOnly.bottomEnd)
    }

    @Test
    fun missingWindowGivesItsPlaceToTheNextOne() {
        val weekOnly = dialTiers(QuotaView("x", true, null, null, listOf(QuotaTier("seven_day", 10.0, null), QuotaTier("credits", 50.0, null))))
        assertEquals("credits", weekOnly.top?.name)
        assertEquals("seven_day", weekOnly.bottom?.name)
        val single = dialTiers(QuotaView("x", true, null, null, listOf(QuotaTier("monthly", 10.0, null))))
        assertEquals("monthly", single.top?.name)
        assertNull(single.bottom)
        val hiddenOnly = dialTiers(QuotaView("agy", true, null, null, listOf(QuotaTier("agy_third_party_weekly", 10.0, null))))
        assertNull(hiddenOnly.top)
        assertNull(hiddenOnly.bottom)
    }

    @Test
    fun weeklyOnlyCodexUsesOneRingAndShowsOnlyTheWeeklyAllowance() {
        val weeklyOnly = codex.copy(tiers = listOf(QuotaTier("weekly_limit", 25.0, at(40))))
        val tiers = dialTiers(weeklyOnly)
        assertEquals(listOf(DialArc.Bottom), tiers.arcs)
        assertEquals(360f, arcSpan(DialArc.Bottom, tiers).second, 0f)
        assertEquals("75%", QuotaWidgetRenderer.dialCaption(tiers))

        rule.setContent {
            SwitchTetherTheme(ThemeMode.DARK) {
                QuotaMenuRows(tiers)
            }
        }
        rule.onAllNodesWithTag("home-quota-menu-top").assertCountEquals(0)
        rule.onNodeWithTag("home-quota-menu-bottom").assertIsDisplayed()
        rule.onNodeWithText("75%").assertIsDisplayed()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bitmap)) }
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun glance(mode: ThemeMode, onOpen: () -> Unit = {}) {
        rule.setContent {
            SwitchTetherTheme(mode) {
                Column(Modifier.fillMaxSize().background(pageContainerColor()).padding(top = 160.dp), verticalArrangement = Arrangement.Top) {
                    QuotaGlance(listOf(claude, codex, agy), onOpen)
                }
            }
        }
    }

    @Test
    fun tapOpensUsage() {
        var opened = 0
        glance(ThemeMode.LIGHT) { opened++ }
        rule.onNodeWithTag("home-quota-dial-codex").performClick()
        rule.waitForIdle()
        assertEquals(1, opened)
    }

    @Test
    fun dialsAtRestAndHeld() {
        glance(ThemeMode.LIGHT)
        rule.mainClock.advanceTimeBy(2000)
        rule.onNodeWithTag("home-quota").assertIsDisplayed()
        shot("home-quota-light")
        // Hold the upper arc of Claude's dial: it swells, the middle shows its percentage.
        rule.onNodeWithTag("home-quota-dial-claude").performTouchInput { down(Offset(centerX, 12.dp.toPx())) }
        rule.mainClock.advanceTimeBy(1200)
        shot("home-quota-held-top")
        rule.onNodeWithTag("home-quota-dial-claude").performTouchInput { moveTo(Offset(centerX, 60.dp.toPx())) }
        rule.mainClock.advanceTimeBy(800)
        shot("home-quota-held-bottom")
        // Slide right on the lower half: Claude's weekly Fable arc.
        rule.onNodeWithTag("home-quota-dial-claude").performTouchInput { moveTo(Offset(centerX + 18.dp.toPx(), 60.dp.toPx())) }
        rule.mainClock.advanceTimeBy(800)
        shot("home-quota-held-fable")
        rule.onNodeWithTag("home-quota-dial-claude").performTouchInput { up() }
    }

    @Test
    fun dialsDark() {
        glance(ThemeMode.DARK)
        rule.mainClock.advanceTimeBy(2000)
        shot("home-quota-dark")
    }

    @Test
    fun menuRows() {
        rule.setContent {
            SwitchTetherTheme(ThemeMode.LIGHT) {
                Column(Modifier.fillMaxSize().background(pageContainerColor()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    // The rows as the popup menu lays them out, on its surface colour (no blur here).
                    Box(Modifier.widthIn(min = QuotaMenuWidth).background(COUITheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp)), propagateMinConstraints = true) {
                        ListPopupColumn { QuotaMenuRows(dialTiers(claude)) }
                    }
                    Box(Modifier.widthIn(min = QuotaMenuWidth).background(COUITheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp)), propagateMinConstraints = true) {
                        ListPopupColumn { QuotaMenuRows(dialTiers(agy)) }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.onAllNodesWithTag("home-quota-menu-top", useUnmergedTree = true).assertCountEquals(2)
        rule.onAllNodesWithTag("home-quota-menu-bottomend", useUnmergedTree = true).assertCountEquals(1)
        shot("home-quota-menu")
    }
}
