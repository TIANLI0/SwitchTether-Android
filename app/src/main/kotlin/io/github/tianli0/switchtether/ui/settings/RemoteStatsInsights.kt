package io.github.tianli0.switchtether.ui.settings

import io.github.tianli0.switchtether.remote.protocol.DayStats
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/** Hours in the busiest stretch the statistics page highlights. */
const val PEAK_WINDOW_HOURS = 3

/**
 * First hour of the [width] consecutive hours (wrapping past midnight) with the most activity in
 * [values] (24 entries, hour 0 first); null when everything is zero.
 */
fun peakWindow(values: List<Long>, width: Int = PEAK_WINDOW_HOURS): Int? {
    if (values.size != 24 || values.all { it <= 0 }) return null
    var best = 0
    var bestSum = Long.MIN_VALUE
    for (start in 0 until 24) {
        val sum = (0 until width).sumOf { values[(start + it) % 24] }
        if (sum > bestSum) {
            bestSum = sum
            best = start
        }
    }
    return best
}

/** Habits read from the days of a range (phone activity). */
data class StatsHabits(
    /** Days with phone activity, and the days of the range. */
    val activeDays: Int,
    val totalDays: Int,
    /** Most consecutive active days. */
    val longestStreak: Int,
    /** The day with the most tasks (null: no task in the range). */
    val busiestDay: DayStats?,
    /** Agent time per phone task (null: no task). */
    val avgTaskMs: Long?,
    /** Share of approvals allowed, 0–100 (null: no approval). */
    val allowPercent: Int?,
    /** Foreground time per active day (null: no active day). */
    val avgForegroundMs: Long?,
    /** Tasks on Monday–Friday and on weekends. */
    val weekdayTasks: Long,
    val weekendTasks: Long,
)

private fun DayStats.active(): Boolean = tasks + messages + approvalsAllowed + approvalsDenied + answers > 0 || taskMs > 0

private fun DayStats.localDate(): LocalDate? = runCatching { LocalDate.parse(date) }.getOrNull()

fun statsHabits(days: List<DayStats>, fromDate: String, toDate: String): StatsHabits {
    val active = days.filter { it.active() }
    val from = runCatching { LocalDate.parse(fromDate) }.getOrNull()
    val to = runCatching { LocalDate.parse(toDate) }.getOrNull()
    val total = if (from != null && to != null && !to.isBefore(from)) (to.toEpochDay() - from.toEpochDay() + 1).toInt() else days.size
    var longest = 0
    var run = 0
    var last: LocalDate? = null
    for (d in active.mapNotNull { it.localDate() }.sorted()) {
        run = if (last != null && d == last.plusDays(1)) run + 1 else 1
        longest = maxOf(longest, run)
        last = d
    }
    val tasks = days.sumOf { it.tasks }
    val taskMs = days.sumOf { it.taskMs }
    val allowed = days.sumOf { it.approvalsAllowed }
    val approvals = allowed + days.sumOf { it.approvalsDenied }
    var weekday = 0L
    var weekend = 0L
    for (d in days) {
        val dow = d.localDate()?.dayOfWeek ?: continue
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) weekend += d.tasks else weekday += d.tasks
    }
    return StatsHabits(
        activeDays = active.size,
        totalDays = total,
        longestStreak = longest,
        busiestDay = days.filter { it.tasks > 0 }.maxWithOrNull(compareBy<DayStats> { it.tasks }.thenBy { it.taskMs }),
        avgTaskMs = if (tasks > 0) taskMs / tasks else null,
        allowPercent = if (approvals > 0) (allowed * 100.0 / approvals).roundToInt() else null,
        avgForegroundMs = if (active.isNotEmpty()) days.sumOf { it.foregroundMs } / active.size else null,
        weekdayTasks = weekday,
        weekendTasks = weekend,
    )
}

/**
 * The range [preset] is compared with, in epoch seconds: the same stretch of the week or month
 * before (this week so far ↔ last week up to the same moment; last week ↔ the week before; this
 * month so far ↔ last month up to the same day and time). Null for [StatsPreset.ALL].
 */
fun previousStatsRange(preset: StatsPreset, nowMs: Long, zone: ZoneId): Pair<Long, Long>? {
    val now = Instant.ofEpochMilli(nowMs).atZone(zone)
    val today = now.toLocalDate()
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return when (preset) {
        StatsPreset.THIS_WEEK -> {
            val start = monday.minusWeeks(1).atStartOfDay(zone)
            start.toEpochSecond() to now.minusWeeks(1).toEpochSecond()
        }
        StatsPreset.LAST_WEEK -> monday.minusWeeks(2).atStartOfDay(zone).toEpochSecond() to monday.minusWeeks(1).atStartOfDay(zone).toEpochSecond() - 1
        StatsPreset.THIS_MONTH -> {
            val prev = YearMonth.from(today).minusMonths(1)
            val start = prev.atDay(1).atStartOfDay(zone)
            // The 31st compares with the whole of a shorter month.
            val end = if (today.dayOfMonth > prev.lengthOfMonth()) {
                prev.atEndOfMonth().plusDays(1).atStartOfDay(zone).toEpochSecond() - 1
            } else {
                now.minusMonths(1).toEpochSecond()
            }
            start.toEpochSecond() to end
        }
        StatsPreset.ALL -> null
    }
}

/** How [current] compares with [previous]. */
sealed interface StatsChange {
    data class Up(val percent: Int) : StatsChange
    data class Down(val percent: Int) : StatsChange
    data object Same : StatsChange
    /** Nothing before, something now. */
    data object New : StatsChange
    /** Nothing in either. */
    data object None : StatsChange
}

fun statsChange(current: Double, previous: Double): StatsChange = when {
    previous <= 0.0 && current <= 0.0 -> StatsChange.None
    previous <= 0.0 -> StatsChange.New
    else -> {
        val pct = ((current - previous) / previous * 100).roundToInt()
        when {
            pct > 0 -> StatsChange.Up(pct)
            pct < 0 -> StatsChange.Down(-pct)
            else -> StatsChange.Same
        }
    }
}
