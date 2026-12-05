package io.github.tianli0.switchtether.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.ChipTabData
import io.github.suqi8.coui.kmp.basic.ChipTabGroup
import io.github.suqi8.coui.kmp.basic.TabRowWithContour
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.EmptyMessage
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.switchtether.ui.common.Page
import io.github.tianli0.coui17.patterns.SectionHeader
import io.github.tianli0.coui17.patterns.pageListPadding
import io.github.tianli0.coui17.patterns.pageScroll
import io.github.tianli0.switchtether.ui.common.rememberPageListState
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.domain.LocalMoney
import io.github.tianli0.switchtether.remote.protocol.DayStats
import io.github.tianli0.switchtether.remote.protocol.DeviceStats
import io.github.tianli0.switchtether.remote.protocol.RemoteStatsView
import io.github.tianli0.switchtether.remote.usage.UsageFormat
import io.github.tianli0.switchtether.ui.appContainer
import io.github.tianli0.switchtether.ui.common.ConnectionBanner
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.LoadableContent
import io.github.tianli0.switchtether.ui.common.RefreshToolbarIcon
import io.github.tianli0.switchtether.ui.containerViewModel
import java.time.LocalDate
import java.time.format.TextStyle

/** `Route.RemoteStats`: what the paired phones did through SwitchTether (PROTOCOL.md §7.15). */
@Composable
fun RemoteStatsScreen(onBack: () -> Unit) {
    val container = appContainer()
    val vm = containerViewModel { RemoteStatsViewModel(it.connection, it.management) }
    val state by vm.state.collectAsStateWithLifecycle()
    val conn by container.connection.state.collectAsStateWithLifecycle()
    Page(
        title = stringResource(R.string.stats_title),
        onBack = onBack,
        large = false,
        actions = { RefreshToolbarIcon(vm::load, refreshing = (state.stats as? Loadable.Ready<*>)?.refreshing == true) },
        header = {
            ConnectionBanner(conn, { container.connection.retryNow() })
            if (state.supported != false) StatsFilters(state.preset, vm::setPreset)
        },
    ) {
        StatsContent(state, onRetry = vm::load)
    }
}

@Composable
fun RemoteStatsContent(state: RemoteStatsState, onPreset: (StatsPreset) -> Unit, onRetry: () -> Unit) = Column(Modifier.fillMaxSize()) {
    if (state.supported != false) StatsFilters(state.preset, onPreset)
    StatsContent(state, onRetry)
}

@Composable
private fun StatsFilters(preset: StatsPreset, onPreset: (StatsPreset) -> Unit) {
    val presets = StatsPreset.entries
    ChipTabGroup(
        tabs = presets.map { ChipTabData(stringResource(presetRes(it))) },
        selectedIndex = presets.indexOf(preset).coerceAtLeast(0),
        onSelectedChange = { onPreset(presets[it]) },
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.padding(vertical = 4.dp).testTag("stats-range"),
    )
}

@Composable
private fun StatsContent(state: RemoteStatsState, onRetry: () -> Unit) {
    if (state.supported == false) {
        EmptyMessage(stringResource(R.string.stats_unsupported), Modifier.padding(top = io.github.tianli0.coui17.patterns.LocalPageTopInset.current))
        return
    }
    LoadableContent(state.stats, onRetry) { v -> StatsList(v, state.preset, state.previous) }
}

private fun presetRes(p: StatsPreset): Int = when (p) {
    StatsPreset.THIS_WEEK -> R.string.stats_preset_this_week
    StatsPreset.LAST_WEEK -> R.string.stats_preset_last_week
    StatsPreset.THIS_MONTH -> R.string.stats_preset_this_month
    StatsPreset.ALL -> R.string.stats_preset_all
}

@Composable
private fun StatsList(v: RemoteStatsView, preset: StatsPreset, previous: RemoteStatsView?) {
    val t = v.totals
    val habits = remember(v) { statsHabits(v.days, v.fromDate, v.toDate) }
    LazyColumn(
        state = rememberPageListState(),
        flingBehavior = io.github.tianli0.coui17.patterns.pageFlingBehavior(),
        modifier = Modifier.fillMaxSize().pageScroll().testTag("stats"),
        contentPadding = pageListPadding(top = 4.dp),
    ) {
        item(key = "hero") { GroupCard(Modifier.animateItem()) { Hero(v) } }
        // Up to a month of days as bars; "All" over a long time lists no chart.
        if (v.days.size in 2..31 && v.days.any { it.tasks > 0 }) {
            item(key = "daily-title") { SectionHeader(stringResource(R.string.stats_daily)) }
            item(key = "daily") { GroupCard(Modifier.animateItem()) { DailyBars(v.days) } }
        }
        if (v.hours.size == 24 || v.agentHours?.size == 24) {
            item(key = "hours-title") { SectionHeader(stringResource(R.string.stats_hours_section)) }
            item(key = "hours") { GroupCard(Modifier.animateItem()) { ActiveHours(v, habits) } }
        }
        if (habits.activeDays > 0) {
            item(key = "habits-title") { SectionHeader(stringResource(R.string.stats_habits_section)) }
            item(key = "habits") { GroupCard(Modifier.animateItem()) { Habits(habits) } }
        }
        item(key = "time-title") { SectionHeader(stringResource(R.string.stats_time_section)) }
        item(key = "time") {
            GroupCard(Modifier.animateItem()) {
                BasicComponent(
                    title = stringResource(R.string.stats_task_time),
                    summary = stringResource(R.string.stats_task_time_summary),
                    endActions = { Value(statsDurationText(t.taskMs)) },
                    cardListPosition = cardListPositionOf(0, 2),
                )
                BasicComponent(
                    title = stringResource(R.string.stats_foreground_time),
                    summary = stringResource(R.string.stats_foreground_time_summary),
                    endActions = { Value(statsDurationText(t.foregroundMs)) },
                    cardListPosition = cardListPositionOf(1, 2),
                )
            }
        }
        item(key = "cost-title") { SectionHeader(stringResource(R.string.stats_cost_section)) }
        item(key = "cost") {
            GroupCard(Modifier.animateItem()) {
                val c = v.cost
                BasicComponent(
                    title = stringResource(R.string.stats_cost),
                    summary = if (c == null) {
                        stringResource(R.string.stats_cost_unavailable)
                    } else {
                        stringResource(R.string.stats_cost_summary, UsageFormat.tokens(c.totalTokens), c.requests)
                    },
                    endActions = { Value(if (c == null) "—" else UsageFormat.money(c.costUsd, LocalMoney.current, 2)) },
                    cardListPosition = cardListPositionOf(0, 1),
                )
            }
        }
        if (previous != null) {
            item(key = "compare-title") { SectionHeader(stringResource(compareTitleRes(preset))) }
            item(key = "compare") { GroupCard(Modifier.animateItem()) { Comparison(v, previous, preset) } }
        }
        if (v.devices.isNotEmpty()) {
            item(key = "devices-title") { SectionHeader(stringResource(R.string.stats_devices)) }
            item(key = "devices") {
                GroupCard(Modifier.animateItem()) {
                    v.devices.forEachIndexed { i, d -> DeviceRow(d, i, v.devices.size) }
                }
            }
        }
    }
}

/** When the agents work (desktop request log) and when the phone is used, by hour of the day. */
@Composable
private fun ActiveHours(v: RemoteStatsView, habits: StatsHabits) {
    val agents = v.agentHours?.takeIf { it.size == 24 }?.sortedBy { it.hour }?.map { it.requests }
    val phone = v.hours.takeIf { it.size == 24 }?.sortedBy { it.hour }?.map { it.actions }
    // Agents first: they have history from the request log, the phone's hours start with this version.
    val modes = listOfNotNull(agents?.let { R.string.stats_hours_agents to it }, phone?.let { R.string.stats_hours_phone to it })
    if (modes.isEmpty()) return
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val index = selected.coerceIn(0, modes.lastIndex)
    val (_, values) = modes[index]
    val isAgents = modes[index].first == R.string.stats_hours_agents
    val peak = peakWindow(values)
    Column(Modifier.padding(vertical = 12.dp).testTag("stats-hours")) {
        if (modes.size > 1) {
            TabRowWithContour(
                tabs = modes.map { stringResource(it.first) },
                selectedTabIndex = index,
                onTabSelected = { selected = it },
                commitOnRelease = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).testTag("stats-hours-mode"),
            )
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (peak == null) {
                Text(stringResource(R.string.stats_hours_empty), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurfaceVariantSummary)
            } else {
                Text(
                    stringResource(R.string.stats_hours_peak, hourLabel(peak), hourLabel(peak + PEAK_WINDOW_HOURS)),
                    style = COUITheme.textStyles.title4,
                    color = COUITheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("stats-hours-peak"),
                )
                val total = values.sum()
                Text(
                    if (isAgents) {
                        pluralStringResource(R.plurals.stats_hours_requests, total.toInt().coerceAtLeast(0), total)
                    } else {
                        pluralStringResource(R.plurals.stats_hours_actions, total.toInt().coerceAtLeast(0), total)
                    },
                    style = COUITheme.textStyles.footnote1,
                    color = COUITheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        HourBars(values, peak)
        if (habits.weekdayTasks + habits.weekendTasks > 0) {
            BasicComponent(
                title = stringResource(R.string.stats_weekday_weekend),
                endActions = { Value(stringResource(R.string.stats_weekday_weekend_value, habits.weekdayTasks, habits.weekendTasks)) },
                cardListPosition = cardListPositionOf(0, 1),
            )
        }
    }
}

/** 24 bars, hour 0 first; the busiest [PEAK_WINDOW_HOURS] hours in the accent colour. */
@Composable
private fun HourBars(values: List<Long>, peak: Int?) {
    val max = values.maxOrNull()?.coerceAtLeast(1) ?: 1
    val inPeak = { h: Int -> peak != null && ((h - peak + 24) % 24) < PEAK_WINDOW_HOURS }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(96.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            values.forEachIndexed { h, value ->
                val share by animateFloatAsState((value.toFloat() / max).coerceIn(0f, 1f), spring(dampingRatio = 0.9f, stiffness = 420f), label = "hour")
                val color = when {
                    value <= 0 -> COUITheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    inPeak(h) -> COUITheme.colorScheme.primary
                    else -> COUITheme.colorScheme.primary.copy(alpha = 0.35f)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(share.coerceAtLeast(0.03f))
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(color),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            for (h in listOf(0, 6, 12, 18)) {
                Text(
                    hourLabel(h),
                    style = COUITheme.textStyles.footnote2,
                    color = COUITheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun hourLabel(h: Int): String = "%02d:00".format(java.util.Locale.ROOT, if (h % 24 == 0 && h > 0) 24 else h % 24)

@Composable
private fun Habits(h: StatsHabits) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val rows = buildList<Pair<String, String>> {
        add(stringResource(R.string.stats_active_days) to stringResource(R.string.stats_days_of, h.activeDays, h.totalDays))
        add(stringResource(R.string.stats_longest_streak) to pluralStringResource(R.plurals.stats_days, h.longestStreak, h.longestStreak))
        h.busiestDay?.let { d ->
            add(stringResource(R.string.stats_busiest_day) to shortDayLabel(d.date, locale) + " · " + pluralStringResource(R.plurals.stats_task_count, d.tasks.toInt(), d.tasks))
        }
        h.avgTaskMs?.let { add(stringResource(R.string.stats_avg_task_time) to statsDurationText(it)) }
        h.allowPercent?.let { add(stringResource(R.string.stats_allow_rate) to stringResource(R.string.stats_percent, it)) }
        h.avgForegroundMs?.let { add(stringResource(R.string.stats_avg_foreground) to statsDurationText(it)) }
    }
    Column(Modifier.testTag("stats-habits")) {
        rows.forEachIndexed { i, (title, value) ->
            BasicComponent(title = title, endActions = { Value(value) }, cardListPosition = cardListPositionOf(i, rows.size))
        }
    }
}

private fun compareTitleRes(p: StatsPreset): Int = when (p) {
    StatsPreset.LAST_WEEK -> R.string.stats_compare_last_week
    StatsPreset.THIS_MONTH -> R.string.stats_compare_this_month
    else -> R.string.stats_compare_this_week
}

private fun comparePrevRes(p: StatsPreset): Int = when (p) {
    StatsPreset.LAST_WEEK -> R.string.stats_compare_prev_last_week
    StatsPreset.THIS_MONTH -> R.string.stats_compare_prev_this_month
    else -> R.string.stats_compare_prev_this_week
}

/** Tasks, messages, agent time and cost against the stretch before. */
@Composable
private fun Comparison(v: RemoteStatsView, prev: RemoteStatsView, preset: StatsPreset) {
    val money = LocalMoney.current
    val rows = buildList {
        add(Triple(stringResource(R.string.stats_tasks), v.totals.tasks.toDouble() to prev.totals.tasks.toDouble(), prev.totals.tasks.toString()))
        add(Triple(stringResource(R.string.stats_messages), v.totals.messages.toDouble() to prev.totals.messages.toDouble(), prev.totals.messages.toString()))
        add(Triple(stringResource(R.string.stats_task_time), v.totals.taskMs.toDouble() to prev.totals.taskMs.toDouble(), statsDurationText(prev.totals.taskMs)))
        val c = v.cost
        val pc = prev.cost
        if (c != null && pc != null) add(Triple(stringResource(R.string.stats_cost_section), c.costUsd to pc.costUsd, UsageFormat.money(pc.costUsd, money, 2)))
    }
    Column(Modifier.testTag("stats-compare")) {
        rows.forEachIndexed { i, (title, values, prevText) ->
            BasicComponent(
                title = title,
                summary = stringResource(comparePrevRes(preset), prevText),
                endActions = { ChangeValue(statsChange(values.first, values.second)) },
                cardListPosition = cardListPositionOf(i, rows.size),
            )
        }
    }
}

@Composable
private fun ChangeValue(c: StatsChange) {
    val text = when (c) {
        is StatsChange.Up -> stringResource(R.string.stats_change_up, c.percent)
        is StatsChange.Down -> stringResource(R.string.stats_change_down, c.percent)
        StatsChange.Same -> stringResource(R.string.stats_change_same)
        StatsChange.New -> stringResource(R.string.stats_change_new)
        StatsChange.None -> "—"
    }
    val color = when (c) {
        is StatsChange.Up, StatsChange.New -> COUITheme.colorScheme.primary
        else -> COUITheme.colorScheme.onSurfaceVariantSummary
    }
    Text(text, style = COUITheme.textStyles.body2, color = color)
}

@Composable
private fun Hero(v: RemoteStatsView) {
    val t = v.totals
    Column(Modifier.padding(16.dp).testTag("stats-hero")) {
        Text(stringResource(R.string.stats_tasks), style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary)
        Text(
            t.tasks.toString(),
            style = COUITheme.textStyles.title2,
            fontWeight = FontWeight.SemiBold,
            color = COUITheme.colorScheme.onSurface,
            modifier = Modifier.testTag("stats-tasks"),
        )
        Text(
            if (t.tasks == 0L && t.messages == 0L && t.approvals == 0L) stringResource(R.string.stats_none) else stringResource(R.string.stats_tasks_hint),
            style = COUITheme.textStyles.footnote2,
            color = COUITheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(12.dp))
        Row {
            Figure(stringResource(R.string.stats_messages), t.messages.toString(), Modifier.weight(1f))
            Figure(stringResource(R.string.stats_approvals), t.approvals.toString(), Modifier.weight(1f))
            Figure(stringResource(R.string.stats_answers), t.answers.toString(), Modifier.weight(1f))
            Figure(stringResource(R.string.stats_sessions), v.sessions.toString(), Modifier.weight(1f))
        }
        if (t.approvals > 0) {
            Text(
                stringResource(R.string.stats_approvals_detail, t.approvalsAllowed, t.approvalsDenied),
                style = COUITheme.textStyles.footnote2,
                color = COUITheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = COUITheme.textStyles.title4, color = COUITheme.colorScheme.onSurface)
        Text(label, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1)
    }
}

@Composable
private fun Value(text: String) {
    Text(text, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
}

/** Tasks per day as bars, the count above each bar and the day below it. */
@Composable
private fun DailyBars(days: List<DayStats>) {
    val max = days.maxOf { it.tasks }.coerceAtLeast(1)
    val week = days.size <= 7
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Row(
        Modifier.fillMaxWidth().height(148.dp).padding(horizontal = 12.dp, vertical = 12.dp).testTag("stats-daily"),
        horizontalArrangement = Arrangement.spacedBy(if (week) 10.dp else 3.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        days.forEachIndexed { i, d ->
            val date = runCatching { LocalDate.parse(d.date) }.getOrNull()
            val label = when {
                date == null -> ""
                week -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                i == 0 || date.dayOfMonth == 1 || date.dayOfMonth % 7 == 1 -> date.dayOfMonth.toString()
                else -> ""
            }
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                if (week && d.tasks > 0) {
                    Text(d.tasks.toString(), style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary)
                }
                val share by animateFloatAsState((d.tasks.toFloat() / max).coerceIn(0f, 1f), spring(dampingRatio = 0.9f, stiffness = 420f), label = "bar")
                Box(Modifier.fillMaxWidth().weight(1f, fill = true), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(share.coerceAtLeast(0.02f))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (d.tasks > 0) COUITheme.colorScheme.primary else COUITheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    )
                }
                Text(
                    label,
                    style = COUITheme.textStyles.footnote2,
                    color = COUITheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun DeviceRow(d: DeviceStats, index: Int, count: Int) {
    val name = d.name ?: stringResource(R.string.stats_device_unknown)
    BasicComponent(
        title = if (d.revoked) "$name · ${stringResource(R.string.stats_device_revoked)}" else name,
        summary = stringResource(R.string.stats_device_summary, d.tasks, d.messages, statsDurationText(d.foregroundMs)),
        cardListPosition = cardListPositionOf(index, count),
    )
}

/** Short agent time for one-line summaries: minutes under an hour, else hours with one decimal ("3.6 小时"). */
@Composable
fun statsShortDurationText(ms: Long): String {
    if (ms < 3_600_000) return statsDurationText(ms)
    val hours = java.math.BigDecimal(ms / 3_600_000.0).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    return stringResource(R.string.stats_home_hours, hours)
}

@Composable
fun statsDurationText(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        ms <= 0 -> stringResource(R.string.stats_duration_m, 0L)
        minutes == 0L -> stringResource(R.string.stats_duration_lt1)
        minutes < 60 -> stringResource(R.string.stats_duration_m, minutes)
        else -> stringResource(R.string.stats_duration_hm, minutes / 60, minutes % 60)
    }
}

/** `YYYY-MM-DD` as month, day and weekday ("11月25日 周三", "Wed, Nov 25"). */
private fun shortDayLabel(day: String, locale: java.util.Locale): String = runCatching {
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMdEEE")
    LocalDate.parse(day).format(java.time.format.DateTimeFormatter.ofPattern(pattern, locale))
}.getOrDefault(day)

