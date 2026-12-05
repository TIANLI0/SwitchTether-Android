package io.github.tianli0.switchtether.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tianli0.switchtether.connection.ConnectionController
import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.domain.ManagementRepository
import io.github.tianli0.switchtether.domain.QUOTA_TOOLS
import io.github.tianli0.switchtether.domain.UsageSummaryKey
import io.github.tianli0.switchtether.domain.SessionChange
import io.github.tianli0.switchtether.domain.SessionQuery
import io.github.tianli0.switchtether.domain.needsAttention
import io.github.tianli0.switchtether.domain.SessionRepository
import io.github.tianli0.switchtether.remote.protocol.SessionSummary
import io.github.tianli0.switchtether.remote.protocol.UsageSummary
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.loadable
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeState(
    val connection: ConnectionState = ConnectionState.Unpaired,
    val sessions: Loadable<ImmutableList<SessionSummary>> = Loadable.Loading,
    val usageToday: Loadable<UsageSummary> = Loadable.Loading,
    val usageMonth: Loadable<UsageSummary> = Loadable.Loading,
    /** Today's phone activity (Phone activity page); null until read or on a desktop without it. */
    val statsToday: io.github.tianli0.switchtether.remote.protocol.StatsCounters? = null,
    /** Subscription quotas the desktop could read (Claude, Codex); unavailable ones are left out. */
    val quotas: ImmutableList<io.github.tianli0.switchtether.remote.protocol.QuotaView> = persistentListOf(),
    /** Change in utilization percentage per tool and tier since the last cached reading. */
    val quotaDeltas: ImmutableMap<String, ImmutableMap<String, Double>> = persistentMapOf(),
    /** Change in today's cost (USD) since the last cached reading, when positive. */
    val usageTodayDeltaUsd: Double? = null,
    /** A pull-to-refresh is in flight (the list stays visible). */
    val refreshing: Boolean = false,
    /** What runs inside each live session (sub-agents, background tasks), by session id. */
    val activity: ImmutableMap<String, SessionActivity> = persistentMapOf(),
    /** Set while [sessions] is an offline snapshot (see SessionsState.snapshotAtMs). */
    val snapshotAtMs: Long? = null,
) {
    val live: ImmutableList<SessionSummary> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        sessions.valueOrNull.orEmpty().filter { it.isLive }.sortedWith(RECENT_FIRST).toImmutableList()
    }

    /** Live sessions that wait for the user (approval / question / input): shown first on Home. */
    val attention: ImmutableList<SessionSummary> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        live.filter { it.needsAttention }.toImmutableList()
    }
    val waitingCount: Int get() = attention.size
    private val notWaiting: List<SessionSummary> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        live.filterNot { it.needsAttention }
    }

    /**
     * Live sessions that are actually working (not waiting, not idle). A finished turn with
     * sub-agents or background tasks still running counts as working: the desktop's `activeTasks`,
     * or what Home's own Agent map poll found (older desktops).
     */
    val running: ImmutableList<SessionSummary> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        notWaiting.filter { !it.isIdle(activeCount(it.id)) }.toImmutableList()
    }

    /** Live sessions sitting idle (process open, turn finished, nothing left running): listed apart so "running" means running. */
    val idle: ImmutableList<SessionSummary> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        notWaiting.filter { it.isIdle(activeCount(it.id)) }.toImmutableList()
    }

    /** Sub-agents and background tasks Home saw running in a session (null: not polled). */
    fun activeCount(id: String): Int? = activity[id]?.let { it.agents.size + it.tasks.size }
    val recent: ImmutableList<SessionSummary> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        sessions.valueOrNull.orEmpty().filter { !it.isLive }.sortedWith(RECENT_FIRST).take(MAX_RECENT_ROWS).toImmutableList()
    }

    /** Ended sessions in the list: more than [recent] shows → a link to the Sessions tab. */
    val historyCount: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        sessions.valueOrNull.orEmpty().count { !it.isLive }
    }
}

/**
 * The sub-agents and background shell tasks still running in one session, from its Agent map
 * (`GET /v1/sessions/{id}/subagents`): what Home shows under the session's row, so a dev server
 * left running after the turn ended, or agents working in parallel, are visible without opening it.
 */
data class SessionActivity(
    val agents: ImmutableList<io.github.tianli0.switchtether.remote.session.SubagentNode> = persistentListOf(),
    val tasks: ImmutableList<io.github.tianli0.switchtether.remote.session.BackgroundTaskNode> = persistentListOf(),
) {
    val isEmpty: Boolean get() = agents.isEmpty() && tasks.isEmpty()
    val waiting: Boolean get() = agents.any { it.waiting == true }

    companion object {
        fun of(map: io.github.tianli0.switchtether.remote.session.AgentMap): SessionActivity = SessionActivity(
            // Waiting agents first: they need the user.
            agents = map.agents.filter { it.isRunning() }.sortedByDescending { it.waiting == true }.toImmutableList(),
            tasks = map.backgroundTasks.filter { it.status == "running" || it.status == "pending" }.toImmutableList(),
        )
    }
}

private fun io.github.tianli0.switchtether.remote.session.SubagentNode.isRunning(): Boolean =
    status == "running" || (status == null && finished == false)

/** Most recently active first; the id breaks ties so a live update never reshuffles equal rows. */
private val RECENT_FIRST: Comparator<SessionSummary> = compareByDescending<SessionSummary> { it.lastActiveAtMs ?: 0L }.thenBy { it.id }

/** How often Home looks at running agents / tasks (and whether the list is due) while on screen. */
internal const val ACTIVITY_POLL_MS = 4_000L

/**
 * Coming back to Home re-reads the list when the last good read is older than this: a change the
 * event stream did not deliver (a reconnect, the app frozen in the background) otherwise stayed
 * until pulled by hand.
 */
internal const val LIST_STALE_MS = 5_000L

/**
 * While any session is live, the list is also re-read this often (Home on screen only): the event
 * stream keeps it current, this catches what a relay or a frozen app let through.
 */
internal const val LIST_POLL_MS = 20_000L

/** With nothing live, a slower re-read still picks up sessions started on the computer. */
internal const val LIST_IDLE_POLL_MS = 60_000L

/** A list read that hangs (a dead relay socket) must not hold off every later one. */
private const val LIST_READ_TIMEOUT_MS = 25_000L

/** Shortest gap between two Agent map fetches of one session. */
private const val ACTIVITY_MIN_GAP_MS = 4_000L

/** Live sessions whose activity Home follows (the most recently active). */
private const val MAX_ACTIVITY_SESSIONS = 8

/** Ended sessions listed on Home under "Recent". */
const val MAX_RECENT_ROWS = 5

class HomeViewModel(
    private val conn: ConnectionController,
    private val sessions: SessionRepository,
    private val management: ManagementRepository,
    /** Fallback when the desktop does not report its zone; "today" is the computer's day otherwise. */
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val nowSec: () -> Long = { System.currentTimeMillis() / 1000 },
    /** Monotonic ms (tests move it). */
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) : ViewModel() {
    private val _state = MutableStateFlow(
        HomeState(
            connection = conn.state.value,
            quotas = QUOTA_TOOLS.mapNotNull { t -> management.quotas.value[t]?.takeIf { q -> q.available && q.tiers.isNotEmpty() } }.toImmutableList(),
        ),
    )
    val state: StateFlow<HomeState> = _state.asStateFlow()

    /**
     * Last Agent map fetch per session (monotonic ms): at most one per [ACTIVITY_MIN_GAP_MS].
     * Declared before `init`, which can already refresh (an unconfined dispatcher runs it at once).
     */
    private val activityFetchedAt = HashMap<String, Long>()

    /** When the session list was last read successfully ([nowMs]); null: never, or the last read failed. */
    @Volatile private var listReadAt: Long? = null
    @Volatile private var listLoad: kotlinx.coroutines.Job? = null

    /** Live changes that arrive while a list request is in flight (one map per request). */
    private val changedDuringFetch = ArrayList<MutableMap<String, SessionSummary?>>()

    init {
        // Warm persisted quota & usage cache immediately so Home never flashes blank on cold start.
        viewModelScope.launch { runCatching { management.warmCache() } }
        // Last list seen from this desktop, at once (replaced by the first successful load).
        viewModelScope.launch {
            val cached = runCatching { sessions.cachedList() }.getOrNull()
            if (cached != null && cached.items.isNotEmpty()) {
                _state.update { if (it.sessions is Loadable.Ready) it else it.copy(sessions = Loadable.Ready(cached.items.toImmutableList()), snapshotAtMs = io.github.tianli0.switchtether.ui.common.snapshotLabelFor(it.connection, cached.savedAtMs)) }
            }
        }
        viewModelScope.launch {
            conn.state.distinctUntilChangedBy { it::class }.collect { s ->
                // Online again: the label goes at once (the refresh below replaces the data; if it
                // fails, the list is the last one seen online, not an offline snapshot).
                _state.update { it.copy(connection = s).let { st -> if (s is ConnectionState.Online) st.copy(snapshotAtMs = null) else st.markedOffline() } }
                if (s is ConnectionState.Online) refresh()
            }
        }
        viewModelScope.launch { conn.state.collect { s -> _state.update { it.copy(connection = s) } } }
        viewModelScope.launch { sessions.refetch.collect { refresh() } }
        viewModelScope.launch {
            sessions.changes.collect { ch ->
                when (ch) {
                    is SessionChange.Upserted -> {
                        val before = _state.value.sessions.valueOrNull?.firstOrNull { it.id == ch.session.id }
                        changedDuringFetch.forEach { it[ch.session.id] = ch.session }
                        _state.update { st ->
                            val list = st.sessions.valueOrNull ?: return@update st
                            val nextActivity = if (!ch.session.isLive || ch.session.activeTasks == 0) {
                                (st.activity - ch.session.id).toImmutableMap()
                            } else {
                                st.activity
                            }
                            st.copy(
                                sessions = Loadable.Ready((listOf(ch.session) + list.filter { it.id != ch.session.id }).toImmutableList()),
                                activity = nextActivity,
                            )
                        }
                        // A turn started or ended (agents and tasks start and finish with turns).
                        if (ch.session.isLive && ch.session.activeTasks != 0 &&
                            (before == null || before.status != ch.session.status || before.activeTasks != ch.session.activeTasks)
                        ) {
                            activityFetchedAt.remove(ch.session.id)
                            refreshActivity(only = ch.session.id)
                        }
                    }
                    is SessionChange.Removed -> {
                        changedDuringFetch.forEach { it[ch.id] = null }
                        _state.update { st ->
                            val list = st.sessions.valueOrNull ?: return@update st
                            st.copy(
                                sessions = Loadable.Ready(list.filter { it.id != ch.id }.toImmutableList()),
                                activity = (st.activity - ch.id).toImmutableMap(),
                            )
                        }
                    }
                    is SessionChange.HistoryChanged -> refreshSessions()
                    SessionChange.ApprovalsChanged -> refreshSessions()
                    is SessionChange.Event -> {
                        val e = ch.event
                        // A sub-agent or background shell started / moved / ended: its line under the row.
                        if (e.kind == "subagent" || (e.kind == "tool_call" && e.data["background"]?.toString() == "true")) {
                            if (_state.value.live.any { it.id == e.sessionId }) refreshActivity(only = e.sessionId)
                        }
                        // A turn in progress in a session the list shows as finished.
                        if (e.kind == "user_message" || e.kind == "tool_call" || e.kind == "assistant_message" || e.kind == "reasoning") nudgeList(e.sessionId)
                    }
                }
            }
        }
        viewModelScope.launch { management.changes.collect { refreshUsage() } }
        // Usage and quotas read by any screen (the Usage page included) show here too.
        viewModelScope.launch {
            management.quotas.collect { m ->
                _state.update { it.copy(quotas = QUOTA_TOOLS.mapNotNull { t -> m[t]?.takeIf { q -> q.available && q.tiers.isNotEmpty() } }.toImmutableList()) }
            }
        }
        viewModelScope.launch {
            management.quotaDeltas.collect { deltas ->
                _state.update { it.copy(quotaDeltas = deltas.mapValues { (_, v) -> v.toImmutableMap() }.toImmutableMap()) }
            }
        }
        viewModelScope.launch {
            management.summaryDeltas.collect { deltas ->
                _state.update { s -> s.copy(usageTodayDeltaUsd = todayKey?.let { deltas[it] } ?: s.usageTodayDeltaUsd) }
            }
        }
        viewModelScope.launch {
            management.summaries.collect { m ->
                _state.update { s ->
                    s.copy(
                        usageToday = todayKey?.let { m[it] }?.let { Loadable.Ready(it) } ?: s.usageToday,
                        usageMonth = monthKey?.let { m[it] }?.let { Loadable.Ready(it) } ?: s.usageMonth,
                    )
                }
            }
        }
    }

    /**
     * What runs inside live sessions, kept current while Home is on screen: called from the screen
     * (cancelled when it leaves), never from init — a ViewModel-owned forever-loop also kept test
     * schedulers busy forever. Refreshes while something runs (a dev server's age, an agent's
     * progress), not at all when nothing does; a status change refetches on its own.
     */
    suspend fun followActivity() {
        // Back on Home (from another page, or the app from the background): the list and what
        // runs inside the sessions may have changed meanwhile.
        refreshListIfOlderThan(LIST_STALE_MS)
        if (_state.value.connection is ConnectionState.Online) refreshActivity()
        while (true) {
            kotlinx.coroutines.delay(ACTIVITY_POLL_MS)
            val st = _state.value
            if (st.connection !is ConnectionState.Online) continue
            if (st.activity.values.any { !it.isEmpty } || st.live.any { it.status == "busy" || (it.activeTasks ?: 0) > 0 }) refreshActivity()
            // Events keep the list current; this catches what they missed (a failed read is
            // retried on the next tick).
            refreshListIfOlderThan(if (st.live.isNotEmpty()) LIST_POLL_MS else LIST_IDLE_POLL_MS)
        }
    }

    /** Last list re-read asked for by a stream event that disagreed with the list (monotonic ms). */
    private var nudgedAt = 0L

    /**
     * The stream reports activity in a session Home lists as not running (its `session.upserted`
     * was lost, e.g. over a relay that reconnected): read the list again, at most every few seconds.
     */
    private fun nudgeList(sessionId: String) {
        val s = _state.value.sessions.valueOrNull?.firstOrNull { it.id == sessionId } ?: return
        if (s.isLive && s.status == "busy") return
        val now = nowMs()
        if (now - nudgedAt < ACTIVITY_MIN_GAP_MS) return
        nudgedAt = now
        refreshListIfOlderThan(ACTIVITY_MIN_GAP_MS)
    }

    private fun refreshListIfOlderThan(ms: Long) {
        if (_state.value.connection !is ConnectionState.Online) return
        val at = listReadAt
        if (at != null && nowMs() - at < ms) return
        if (listLoad?.isActive == true) return
        refreshSessions()
    }


    /** Refetches the Agent map of live sessions ([only] = just that one, after its status changed). */
    private fun refreshActivity(only: String? = null) {
        val live = _state.value.live.take(MAX_ACTIVITY_SESSIONS)
        val ids = live.map { it.id }.toSet()
        // Ended sessions drop their lines.
        _state.update { st -> if (st.activity.keys.all { it in ids }) st else st.copy(activity = st.activity.filterKeys { it in ids }.toImmutableMap()) }
        val now = System.nanoTime() / 1_000_000
        for (s in live) {
            if (only != null && s.id != only) continue
            if (only == null && s.activeTasks == 0 && s.status != "busy" && _state.value.activity[s.id]?.isEmpty != false) continue
            if (now - (activityFetchedAt[s.id] ?: 0L) < ACTIVITY_MIN_GAP_MS) continue
            activityFetchedAt[s.id] = now
            viewModelScope.launch {
                val a = try {
                    SessionActivity.of(sessions.agentMap(s.id))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // An agent without an Agent map (or an older desktop): nothing to show.
                    return@launch
                }
                _state.update { st -> if (st.activity[s.id] == a) st else st.copy(activity = (st.activity + (s.id to a)).toImmutableMap()) }
            }
        }
    }

    /** The connection dropped: the list stays, labelled as a snapshot of this moment. */
    private fun HomeState.markedOffline(): HomeState =
        if (io.github.tianli0.switchtether.ui.common.isAway(connection) && sessions is Loadable.Ready && snapshotAtMs == null) {
            copy(snapshotAtMs = System.currentTimeMillis())
        } else {
            this
        }

    fun refresh() {
        refreshSessions()
        refreshUsage()
    }

    private fun refreshSessions() = viewModelScope.launch {
        val changed = LinkedHashMap<String, SessionSummary?>()
        changedDuringFetch += changed
        val fetched = try {
            loadable {
                kotlinx.coroutines.withTimeoutOrNull(LIST_READ_TIMEOUT_MS) { sessions.list(SessionQuery(), limit = 50).items }
                    ?: throw java.io.InterruptedIOException("session list timed out")
            }
        } finally {
            changedDuringFetch.remove(changed)
        }
        listReadAt = if (fetched is Loadable.Ready) nowMs() else null
        // The answer was read before these live changes: they stay on top of it.
        val r = if (fetched is Loadable.Ready && changed.isNotEmpty()) {
            Loadable.Ready((changed.values.filterNotNull() + fetched.value.filter { it.id !in changed }).toImmutableList())
        } else if (fetched is Loadable.Ready) {
            Loadable.Ready(fetched.value.toImmutableList())
        } else {
            @Suppress("UNCHECKED_CAST")
            fetched as Loadable<ImmutableList<SessionSummary>>
        }
        // A failed refresh keeps the list that is already shown.
        _state.update {
            when {
                r is Loadable.Failed && it.sessions is Loadable.Ready -> it
                r is Loadable.Ready -> {
                    val clearIds = r.value.filter { s -> !s.isLive || s.activeTasks == 0 }.map { s -> s.id }.toSet()
                    it.copy(sessions = r, activity = (it.activity - clearIds).toImmutableMap(), snapshotAtMs = null).markedOffline()
                }
                else -> it.copy(sessions = r)
            }
        }
        if (r is Loadable.Ready) refreshActivity()
    }.also { listLoad = it }

    /** Pull-to-refresh: reload sessions and usage, showing the indicator until the list is back. */
    fun pullRefresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        refreshUsage(forceQuota = true)
        viewModelScope.launch {
            try {
                refreshSessions().join()
            } finally {
                _state.update { it.copy(refreshing = false) }
            }
        }
    }

    /** Range keys of the totals Home shows, set by [refreshUsage] (read by the shared-summary collector). */
    @Volatile private var todayKey: UsageSummaryKey? = null
    @Volatile private var monthKey: UsageSummaryKey? = null

    /**
     * Today's and this month's totals, and the quotas: those are shared with the Usage page and
     * read again only after [io.github.tianli0.switchtether.domain.QUOTA_TTL_MS] (reconnecting
     * or coming back to Home does not ask the providers again), or on pull-to-refresh.
     */
    private fun refreshUsage(forceQuota: Boolean = false) {
        viewModelScope.launch {
            // Same day boundaries as the Usage page (the desktop's zone), so both show the same totals.
            val status = (conn.state.value as? ConnectionState.Online)?.status
            val z = io.github.tianli0.switchtether.remote.protocol.desktopZone(status?.timeZone, status?.utcOffsetMinutes, zone)
            val now = nowSec()
            val d = java.time.Instant.ofEpochSecond(now).atZone(z).toLocalDate()
            val startToday = d.atStartOfDay(z).toEpochSecond()
            val startMonth = d.withDayOfMonth(1).atStartOfDay(z).toEpochSecond()
            todayKey = UsageSummaryKey(startToday, null)
            monthKey = UsageSummaryKey(startMonth, null)
            val (t, m) = coroutineScope {
                val todayDeferred = async { loadable { management.usageSummary(startToday, now) } }
                val monthDeferred = async { loadable { management.usageSummary(startMonth, now) } }
                todayDeferred.await() to monthDeferred.await()
            }
            _state.update { st ->
                st.copy(
                    usageToday = if (t is Loadable.Failed && st.usageToday is Loadable.Ready) st.usageToday else t,
                    usageMonth = if (m is Loadable.Failed && st.usageMonth is Loadable.Ready) st.usageMonth else m,
                    usageTodayDeltaUsd = management.summaryDeltas.value[todayKey] ?: st.usageTodayDeltaUsd,
                )
            }
        }
        viewModelScope.launch {
            val status = (conn.state.value as? ConnectionState.Online)?.status
            val z = io.github.tianli0.switchtether.remote.protocol.desktopZone(status?.timeZone, status?.utcOffsetMinutes, zone)
            val now = nowSec()
            val startToday = java.time.Instant.ofEpochSecond(now).atZone(z).toLocalDate().atStartOfDay(z).toEpochSecond()
            val today = try {
                if (management.supportsRemoteStats()) management.remoteStats(startToday, now).totals else null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (today != null) _state.update { it.copy(statsToday = today) }
        }
        viewModelScope.launch {
            // Each answer lands in management.quotas, which fills state.quotas; a failed read keeps the last one.
            coroutineScope {
                for (tool in QUOTA_TOOLS) {
                    launch {
                        try {
                            if (forceQuota) management.refreshQuota(tool) else management.quota(tool)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    fun retryConnection() = conn.retryNow()
}
