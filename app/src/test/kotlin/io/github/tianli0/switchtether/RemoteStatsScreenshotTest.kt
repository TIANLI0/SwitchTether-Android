package io.github.tianli0.switchtether

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.coui17.patterns.pageContainerColor
import io.github.tianli0.switchtether.remote.protocol.AgentHour
import io.github.tianli0.switchtether.remote.protocol.DayStats
import io.github.tianli0.switchtether.remote.protocol.HourStats
import io.github.tianli0.switchtether.remote.protocol.RemoteStatsView
import io.github.tianli0.switchtether.remote.protocol.StatsCounters
import io.github.tianli0.switchtether.remote.protocol.UsageTotals
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.settings.RemoteStatsContent
import io.github.tianli0.switchtether.ui.settings.RemoteStatsState
import io.github.tianli0.switchtether.ui.settings.StatsPreset
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The phone activity page with active hours, habits and the comparison with last week, rendered
 * into build/outputs/screenshots/stats-*.png (a tall window: the whole page). Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rCN-w411dp-h2200dp-xxhdpi")
class RemoteStatsScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1200)
        val v = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bitmap)) }
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.mainClock.autoAdvance = true
    }

    private val days = listOf(
        DayStats("2026-11-23", tasks = 3, messages = 11, approvalsAllowed = 6, approvalsDenied = 1, taskMs = 2_400_000, foregroundMs = 1_500_000),
        DayStats("2026-11-24", tasks = 1, messages = 4, approvalsAllowed = 2, taskMs = 900_000, foregroundMs = 600_000),
        DayStats("2026-11-25", tasks = 5, messages = 18, approvalsAllowed = 9, answers = 2, taskMs = 4_200_000, foregroundMs = 2_400_000),
        DayStats("2026-11-26"),
        DayStats("2026-11-27", tasks = 2, messages = 6, approvalsAllowed = 3, approvalsDenied = 1, taskMs = 1_200_000, foregroundMs = 900_000),
        DayStats("2026-11-28", tasks = 1, messages = 3, taskMs = 300_000, foregroundMs = 300_000),
        DayStats("2026-11-29"),
    )

    private val view = RemoteStatsView(
        since = "2026-09-01",
        fromDate = "2026-11-23",
        toDate = "2026-11-29",
        totals = StatsCounters(tasks = 12, messages = 42, approvalsAllowed = 20, approvalsDenied = 2, answers = 2, taskMs = 9_000_000, foregroundMs = 5_700_000),
        days = days,
        sessions = 7,
        cost = UsageTotals(requests = 512, costUsd = 9.4, inputTokens = 140_000, outputTokens = 72_000, cacheReadTokens = 6_100_000),
        hours = (0 until 24).map { h ->
            val n = when (h) { 9 -> 4L; 10 -> 6L; 14 -> 5L; 20 -> 7L; 21 -> 12L; 22 -> 9L; 23 -> 3L; else -> 0L }
            HourStats(h, messages = n, approvalsAllowed = n / 2)
        },
        agentHours = (0 until 24).map { h ->
            val n = when (h) { in 0..1 -> 10L; in 9..11 -> 40L + h; in 14..17 -> 55L; in 20..23 -> 90L + h * 2; else -> 0L }
            AgentHour(h, requests = n, totalTokens = n * 9_000)
        },
    )

    private val previous = view.copy(
        totals = StatsCounters(tasks = 8, messages = 42, taskMs = 10_800_000),
        cost = UsageTotals(requests = 300, costUsd = 6.1),
    )

    private fun page(st: RemoteStatsState) {
        rule.setContent {
            SwitchTetherTheme(ThemeMode.LIGHT) {
                Box(Modifier.fillMaxSize().background(pageContainerColor())) { RemoteStatsContent(st, onPreset = {}, onRetry = {}) }
            }
        }
    }

    @Test
    fun weekWithHoursHabitsAndComparison() {
        page(RemoteStatsState(StatsPreset.THIS_WEEK, supported = true, stats = Loadable.Ready(view), previous = previous))
        rule.onNodeWithTag("stats-hours").assertIsDisplayed()
        rule.onNodeWithTag("stats-hours-peak").assertIsDisplayed()
        rule.onNodeWithText("最活跃 21:00–24:00").assertIsDisplayed()
        shot("stats-week-top")
        rule.onNodeWithTag("stats").performScrollToNode(hasTestTag("stats-compare"))
        rule.onNodeWithText("↑ 50%").assertIsDisplayed()
        shot("stats-week-bottom")
    }

    @Test
    fun olderDesktopWithoutHours() {
        page(RemoteStatsState(StatsPreset.ALL, supported = true, stats = Loadable.Ready(view.copy(hours = emptyList(), agentHours = null))))
        rule.onNodeWithTag("stats-hours").assertDoesNotExist()
        rule.onNodeWithTag("stats-compare").assertDoesNotExist()
        shot("stats-old-desktop")
    }
}
