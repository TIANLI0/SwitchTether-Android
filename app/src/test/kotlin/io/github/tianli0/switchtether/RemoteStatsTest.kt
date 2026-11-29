package io.github.tianli0.switchtether

import io.github.tianli0.switchtether.data.ForegroundLedger
import io.github.tianli0.switchtether.remote.protocol.ForegroundInterval
import io.github.tianli0.switchtether.remote.protocol.DayStats
import io.github.tianli0.switchtether.ui.settings.StatsChange
import io.github.tianli0.switchtether.ui.settings.StatsPreset
import io.github.tianli0.switchtether.ui.settings.peakWindow
import io.github.tianli0.switchtether.ui.settings.previousStatsRange
import io.github.tianli0.switchtether.ui.settings.statsChange
import io.github.tianli0.switchtether.ui.settings.statsHabits
import io.github.tianli0.switchtether.ui.settings.statsRange
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RemoteStatsTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun sec(y: Int, m: Int, d: Int, h: Int = 0) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toEpochSecond()

    @Test
    fun rangesFollowTheDesktopCalendar() {
        // Saturday 2026-11-28 15:00 in Shanghai.
        val now = sec(2026, 11, 28, 15) * 1000
        assertEquals(sec(2026, 11, 23) to now / 1000, statsRange(StatsPreset.THIS_WEEK, now, zone))
        assertEquals(sec(2026, 11, 16) to sec(2026, 11, 23) - 1, statsRange(StatsPreset.LAST_WEEK, now, zone))
        assertEquals(sec(2026, 11, 1) to now / 1000, statsRange(StatsPreset.THIS_MONTH, now, zone))
        assertEquals(null to now / 1000, statsRange(StatsPreset.ALL, now, zone))
        // On a Monday the week starts that day.
        val monday = sec(2026, 11, 23, 9) * 1000
        assertEquals(sec(2026, 11, 23), statsRange(StatsPreset.THIS_WEEK, monday, zone).first)
    }

    @Test
    fun checkpointsMergeIntoOneInterval() {
        var l = ForegroundLedger().start(1_000)
        l = l.checkpoint(61_000).checkpoint(121_000).stop(130_000)
        assertEquals(listOf(ForegroundInterval(1_000, 130_000)), l.pending)
        assertNull(l.open)
        // A second start while in front keeps the first.
        assertEquals(5L, ForegroundLedger(open = 5).start(9).open)
    }

    @Test
    fun aReportKeepsItsIdUntilDone() {
        var l = ForegroundLedger().start(0).stop(10_000).start(20_000).stop(25_000)
        val (l1, r1) = l.nextReport(30_000) { "c1" }
        assertEquals("c1", r1!!.commandId)
        assertEquals(2, r1.intervals.size)
        assertEquals(0, l1.pending.size)
        // New time while the report is in flight waits; a retry sends the same report.
        l = l1.start(40_000).stop(41_000)
        val (l2, r2) = l.nextReport(50_000) { "c2" }
        assertSame(r1, r2)
        l = l2.done("other")
        assertEquals(r1, l.inFlight)
        l = l.done("c1")
        val (l3, r3) = l.nextReport(60_000) { "c3" }
        assertEquals("c3", r3!!.commandId)
        assertEquals(listOf(ForegroundInterval(40_000, 41_000)), r3.intervals)
        // Everything sent: the next round of the same flush has nothing to send.
        assertNull(l3.done("c3").nextReport(61_000) { "c4" }.second)
    }

    @Test
    fun oldTimeIsDropped() {
        val now = ForegroundLedger.MAX_AGE_MS + 100_000
        val l = ForegroundLedger(pending = listOf(ForegroundInterval(0, 50_000), ForegroundInterval(now - 10_000, now - 5_000)))
        val (_, r) = l.nextReport(now) { "c" }
        assertEquals(listOf(ForegroundInterval(now - 10_000, now - 5_000)), r!!.intervals)
    }

    @Test
    fun comparisonRangesCoverTheSameStretchBefore() {
        // Saturday 2026-11-28 15:00: this week so far ↔ last week up to Saturday 15:00.
        val now = sec(2026, 11, 28, 15) * 1000
        assertEquals(sec(2026, 11, 16) to sec(2026, 11, 21, 15), previousStatsRange(StatsPreset.THIS_WEEK, now, zone))
        assertEquals(sec(2026, 11, 9) to sec(2026, 11, 16) - 1, previousStatsRange(StatsPreset.LAST_WEEK, now, zone))
        assertEquals(sec(2026, 10, 1) to sec(2026, 10, 28, 15), previousStatsRange(StatsPreset.THIS_MONTH, now, zone))
        assertNull(previousStatsRange(StatsPreset.ALL, now, zone))
        // March 31st compares with the whole of February.
        val march31 = sec(2026, 3, 31, 10) * 1000
        assertEquals(sec(2026, 2, 1) to sec(2026, 3, 1) - 1, previousStatsRange(StatsPreset.THIS_MONTH, march31, zone))
    }

    @Test
    fun peakWindowWrapsPastMidnight() {
        val v = LongArray(24).also { it[23] = 5; it[0] = 5; it[1] = 5; it[12] = 9 }.toList()
        assertEquals(23, peakWindow(v))
        assertNull(peakWindow(List(24) { 0L }))
        assertNull(peakWindow(listOf(1L)))
    }

    @Test
    fun habitsFromDays() {
        fun day(d: String, tasks: Long = 0, taskMs: Long = 0, allowed: Long = 0, denied: Long = 0, fg: Long = 0) =
            DayStats(d, tasks = tasks, taskMs = taskMs, approvalsAllowed = allowed, approvalsDenied = denied, foregroundMs = fg)
        val days = listOf(
            day("2026-11-23", tasks = 2, taskMs = 600_000, allowed = 3, fg = 60_000), // Monday
            day("2026-11-24", tasks = 1, taskMs = 300_000, denied = 1, fg = 120_000),
            day("2026-11-25"),
            day("2026-11-26", tasks = 4, taskMs = 900_000),
            day("2026-11-27", allowed = 1),
            day("2026-11-28", tasks = 1, fg = 30_000), // Saturday
            day("2026-11-29"),
        )
        val h = statsHabits(days, "2026-11-23", "2026-11-29")
        assertEquals(5, h.activeDays)
        assertEquals(7, h.totalDays)
        assertEquals(3, h.longestStreak)
        assertEquals("2026-11-26", h.busiestDay!!.date)
        assertEquals(1_800_000L / 8, h.avgTaskMs)
        assertEquals(80, h.allowPercent)
        assertEquals(210_000L / 5, h.avgForegroundMs)
        assertEquals(7L, h.weekdayTasks)
        assertEquals(1L, h.weekendTasks)
        val empty = statsHabits(listOf(day("2026-11-23")), "2026-11-23", "2026-11-23")
        assertEquals(0, empty.activeDays)
        assertNull(empty.busiestDay)
        assertNull(empty.avgTaskMs)
        assertNull(empty.allowPercent)
    }

    @Test
    fun changesAgainstThePreviousStretch() {
        assertEquals(StatsChange.Up(50), statsChange(3.0, 2.0))
        assertEquals(StatsChange.Down(25), statsChange(3.0, 4.0))
        assertEquals(StatsChange.Same, statsChange(2.0, 2.0))
        assertEquals(StatsChange.New, statsChange(1.0, 0.0))
        assertEquals(StatsChange.None, statsChange(0.0, 0.0))
    }
}
