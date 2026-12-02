package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.coui17.patterns.groupRowShape
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.basic.CardListPosition
import io.github.tianli0.coui17.patterns.PageDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.tianli0.coui17.patterns.InfoChip
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.BackgroundTaskNode
import io.github.tianli0.switchtether.ui.common.pollDelay
import io.github.tianli0.switchtether.ui.common.title
import kotlinx.coroutines.flow.update
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.domain.SessionRepository
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.remote.session.SubagentNode
import io.github.tianli0.switchtether.remote.session.SubagentTree
import io.github.tianli0.switchtether.ui.appContainer
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.Page
import io.github.tianli0.switchtether.ui.common.loadable
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.switchtether.ui.containerViewModel
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.tianli0.switchtether.ui.nav.Route
import io.github.tianli0.switchtether.ui.sessions.render.RenderContext
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Agents whose sub-agents can be opened (desktop `…/subagents` endpoints). */
val SUBAGENT_AGENTS = setOf("claude_code", "codex", "dsh", "agy", "opencode")

/** How long a sub-agent without `finished` still counts as working after its last write. */
private const val ACTIVE_WINDOW_MS = 120_000L

/**
 * Running: the live status when the desktop knows it (the session log's row); otherwise not
 * marked finished and written to recently (Claude Code sets `finished` at the end).
 */
fun SubagentNode.isRunning(now: Long = System.currentTimeMillis()): Boolean =
    status?.let { it == "running" }
        ?: (finished != true && (updatedAtMs ?: 0L) > now - ACTIVE_WINDOW_MS)

/** Steps of a sub-agent read per page (newest first, older pages while scrolling up). */
private const val SUBAGENT_PAGE = 100

data class SubagentState(
    /** The first page: loading, failed, or shown (later polls never turn a shown page into an error). */
    val page: Loadable<Unit> = Loadable.Loading,
    val log: AgentEventLog = AgentEventLog.EMPTY,
    val meta: SubagentNode? = null,
    val hasMoreBefore: Boolean = false,
    val loadingOlder: Boolean = false,
    val olderFailed: Boolean = false,
    val tree: List<SubagentNode> = emptyList(),
    val collapsed: Set<String> = emptySet(),
    val expandedSteps: Set<String> = emptySet(),
    /** The same rows as the conversation page: messages, "N steps" blocks, cards. */
    val timeline: List<TimelineRow> = emptyList(),
    /** Shells this sub-agent left running in the background (from its own transcript). */
    val backgroundTasks: List<BackgroundTaskNode> = emptyList(),
) {
    fun derive(
        log: AgentEventLog = this.log,
        collapsed: Set<String> = this.collapsed,
        expandedSteps: Set<String> = this.expandedSteps,
    ): SubagentState {
        // As in the conversation: the rolling status is not a row, and agents it started open on
        // their own page (the capsule under the title) instead of being drawn inline.
        val items = withoutRepeatedNotices(withoutSubagentRows(log.renderItems(collapsed).filter { it.event.kind != EventKinds.STATUS }, log.events))
        return copy(
            log = log,
            collapsed = collapsed,
            expandedSteps = expandedSteps,
            timeline = buildTimeline(items, expandedSteps),
            backgroundTasks = backgroundTasksOf(log.events),
        )
    }
}

/** Background shells (`tool_call` with `background`) of a transcript, as the Agent map lists them. */
internal fun backgroundTasksOf(events: List<AgentEvent>): List<BackgroundTaskNode> =
    events.filter { it.kind == EventKinds.TOOL_CALL && it.data.bool("background") == true }.map { e ->
        val d = e.data
        BackgroundTaskNode(
            taskId = d.str("taskId"),
            callId = d.str("callId"),
            title = d.str("title"),
            status = d.str("status"),
            summary = d.str("backgroundSummary"),
            exitCode = d.long("exitCode"),
            startedAt = e.ts.takeIf { it.isNotBlank() },
            finishedAt = d.str("finishedAt"),
        )
    }

/**
 * One sub-agent's own steps (read-only). Follows a running sub-agent by polling the desktop, which
 * tails the sub-agent's transcript; stops once it is finished or the page closes. Older steps are
 * read page by page as the list scrolls up.
 */
class SubagentViewModel(
    private val sessionId: String,
    private val agentId: String,
    private val repo: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(SubagentState())
    val state: StateFlow<SubagentState> = _state.asStateFlow()

    /** Whether the page is on screen (started); polling pauses while it is not. */
    private val visible = MutableStateFlow(true)

    fun setVisible(on: Boolean) {
        visible.value = on
    }

    init {
        viewModelScope.launch {
            var round = 0
            while (isActive) {
                refresh(withTree = round % 5 == 0)
                round++
                val st = _state.value
                val me = st.tree.firstOrNull { it.agentId == agentId }
                val running = (me ?: st.meta)?.let { it.finished != true && (me?.isRunning() ?: true) } ?: false
                if (!running && st.page is Loadable.Ready) {
                    if (round == 1) refresh(withTree = true) // children list once more, then stop
                    break
                }
                visible.pollDelay(if (st.page is Loadable.Failed) 5_000 else 2_000)
            }
        }
    }

    fun retry() {
        _state.update { it.copy(page = Loadable.Loading) }
        viewModelScope.launch { refresh(withTree = true) }
    }

    fun toggleCollapse(key: String) {
        _state.update {
            val c = it.collapsed
            it.derive(collapsed = if (key in c) c - key else c + key)
        }
    }

    fun toggleSteps(groupId: String) {
        _state.update {
            val e = it.expandedSteps
            it.derive(expandedSteps = if (groupId in e) e - groupId else e + groupId)
        }
    }

    /** The newest page, merged into what is loaded (older pages the user scrolled to stay). */
    private suspend fun refresh(withTree: Boolean) {
        val treeJob = if (withTree) viewModelScope.async { runCatching { repo.subagentTree(sessionId) }.getOrNull() } else null
        val page = loadable { repo.subagentEvents(sessionId, agentId, SUBAGENT_PAGE) }
        val tree = treeJob?.await()
        _state.update { cur ->
            when (page) {
                is Loadable.Ready -> {
                    val first = cur.page !is Loadable.Ready
                    val log = if (first) AgentEventLog.of(page.value.events) else cur.log.upsert(page.value.events)
                    cur.derive(log = log).copy(
                        page = Loadable.Ready(Unit),
                        meta = page.value.meta ?: cur.meta,
                        hasMoreBefore = if (first) page.value.hasMoreBefore else cur.hasMoreBefore,
                        tree = tree ?: cur.tree,
                    )
                }
                // Keep what is shown when one poll fails.
                is Loadable.Failed -> if (cur.page is Loadable.Ready) cur.copy(tree = tree ?: cur.tree) else cur.copy(page = page, tree = tree ?: cur.tree)
                Loadable.Loading -> cur
            }
        }
    }

    /** The page of steps before the oldest loaded one (the list asks while the user scrolls up). */
    fun loadOlder() {
        val st = _state.value
        val min = st.log.minSeq ?: return
        if (!st.hasMoreBefore || st.loadingOlder) return
        _state.update { it.copy(loadingOlder = true, olderFailed = false) }
        viewModelScope.launch {
            try {
                val page = repo.subagentEvents(sessionId, agentId, SUBAGENT_PAGE, before = min)
                _state.update { it.derive(log = it.log.upsert(page.events)).copy(hasMoreBefore = page.hasMoreBefore, loadingOlder = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(loadingOlder = false, olderFailed = true) }
            }
        }
    }
}

/**
 * A sub-agent's page: drawn like the conversation (same rows, "N steps" blocks, stick-to-bottom,
 * older steps loaded while scrolling up) and opened at its newest step. Agents it started and the
 * shells it left in the background are capsules under the title.
 */
@Composable
fun SubagentScreen(sessionId: String, agentId: String, title: String?, onBack: () -> Unit, onOpen: (Route) -> Unit, agent: String = "claude_code") {
    val container = appContainer()
    val vm = containerViewModel(key = "subagent:$sessionId:$agentId") { SubagentViewModel(sessionId, agentId, it.sessions) }
    androidx.lifecycle.compose.LifecycleStartEffect(vm) {
        vm.setVisible(true)
        onStopOrDispose { vm.setVisible(false) }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val online by container.connection.state.collectAsStateWithLifecycle()
    val node = state.tree.firstOrNull { it.agentId == agentId }
    val me = node ?: state.meta
    val running = me?.let { it.finished != true && (node?.isRunning() ?: true) } ?: false
    val heading = me?.description?.takeIf { it.isNotBlank() } ?: title ?: stringResource(R.string.render_subagent)
    val subtitle = listOfNotNull(
        me?.agentType?.takeIf { it.isNotBlank() },
        if (running) stringResource(R.string.render_status_running) else if (me?.finished == true) stringResource(R.string.step_completed) else null,
    ).joinToString(" · ")
    // Files the sub-agent read or changed open in the viewer (its paths are absolute).
    var viewingFile by remember { mutableStateOf<io.github.tianli0.switchtether.ui.files.RemoteFileRef?>(null) }
    val openFile: (String) -> Unit = { file ->
        io.github.tianli0.switchtether.files.FileTypes.resolveChatPath(file, null)?.let { path ->
            val name = io.github.tianli0.switchtether.files.FileTypes.fileName(path)
            viewingFile = io.github.tianli0.switchtether.ui.files.RemoteFileRef(path, name, io.github.tianli0.switchtether.files.FileTypes.kindOf(name))
        }
    }
    val isOnline = online is io.github.tianli0.switchtether.connection.ConnectionState.Online
    val ctx = remember(agent, isOnline, vm) {
        RenderContext(
            agent = agent,
            agentLabel = Formatters.agentLabel(agent),
            // A sub-agent takes no input from outside: everything here is read-only.
            approve = CapStatus.BLOCKED,
            answer = CapStatus.BLOCKED,
            capabilityReason = null,
            online = isOnline,
            onApprove = { _, _, _ -> },
            onAnswer = { _, _ -> },
            onLoadPayload = {},
            payloadOf = { null },
            onToggleCollapse = vm::toggleCollapse,
            isCollapsed = { it in vm.state.value.collapsed },
            onLink = openFile,
            onOpenFile = openFile,
            onOpenSubagent = { aid, t -> onOpen(Route.Subagent(sessionId, aid, t, agent)) },
        )
    }
    val trail = SubagentTree.trail(state.tree, agentId)
    val children = remember(state.tree) { SubagentTree.flatten(state.tree).filter { it.node.parentAgentId == agentId } }
    var showChildren by rememberSaveable { mutableStateOf(false) }
    var showTasks by rememberSaveable { mutableStateOf(false) }
    // Hoisted so returning to the page keeps the position; tracked by the page inside its body.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val follow = rememberFollowState()
    Page(
        title = heading,
        subtitle = subtitle,
        onBack = onBack,
        immersive = true,
        header = {
            Breadcrumb(sessionId, agent, trail, heading, onOpen)
            SubagentCapsules(
                children = children.map { it.node },
                tasks = state.backgroundTasks,
                onChildren = { showChildren = true },
                onTasks = { showTasks = true },
            )
        },
    ) {
        // The page's title material follows this list (its scroll source only exists in here).
        io.github.tianli0.switchtether.ui.common.TrackPageList(listState)
        val topInset = io.github.tianli0.coui17.patterns.LocalPageTopInset.current
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val p = state.page) {
                Loadable.Loading -> io.github.tianli0.coui17.patterns.LoadingState(stringResource(R.string.state_loading), Modifier.padding(top = topInset))
                is Loadable.Failed -> io.github.tianli0.coui17.patterns.ErrorState(p.error.title(), Modifier.padding(top = topInset), p.error.detail, stringResource(R.string.action_retry), vm::retry)
                is Loadable.Ready -> {
                    TimelineList(
                        listKey = "subagent:$sessionId:$agentId",
                        rows = state.timeline,
                        ctx = ctx,
                        listState = listState,
                        follow = follow,
                        hasMoreBefore = state.hasMoreBefore,
                        loadingOlder = state.loadingOlder,
                        olderFailed = state.olderFailed,
                        onLoadOlder = vm::loadOlder,
                        onToggleSteps = vm::toggleSteps,
                        emptyText = stringResource(if (running) R.string.subagent_starting else R.string.subagent_no_steps),
                        bottomInset = navBottom,
                        topInset = topInset,
                    )
                    NewMessagesPill(listState, follow, state.timeline, navBottom)
                }
            }
        }
    }
    PanelSheet(show = showChildren && children.isNotEmpty(), title = stringResource(R.string.subagent_children), onDismissRequest = { showChildren = false }, imePadding = false) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            GroupCard {
                children.forEachIndexed { i, b ->
                    BranchRow(b.node, last = i == children.lastIndex, position = cardListPositionOf(i, children.size)) {
                        showChildren = false
                        onOpen(Route.Subagent(sessionId, b.node.agentId, b.node.description, agent))
                    }
                }
            }
        }
    }
    BackgroundTasksSheet(show = showTasks && state.backgroundTasks.isNotEmpty(), tasks = state.backgroundTasks, onDismiss = { showTasks = false })
    viewingFile?.let { ref ->
        io.github.tianli0.switchtether.ui.common.AppFullScreenDialog(onDismissRequest = { viewingFile = null }) {
            Box(
                Modifier.fillMaxSize()
                    .background(io.github.tianli0.coui17.patterns.pageContainerColor())
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                io.github.tianli0.switchtether.ui.files.RemoteFileViewer(ref, onBack = { viewingFile = null }, onManageDownloads = null)
            }
        }
    }
}

/** Agents this one started and the shells it left running: the same capsules as over the conversation. */
@Composable
private fun SubagentCapsules(children: List<SubagentNode>, tasks: List<BackgroundTaskNode>, onChildren: () -> Unit, onTasks: () -> Unit) {
    if (children.isEmpty() && tasks.isEmpty()) return
    val dev = LocalDevColors.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (children.isNotEmpty()) {
            val runningAgents = children.count { it.isRunning() }
            val label = if (runningAgents > 0) {
                pluralStringResource(R.plurals.subagent_chip_running, runningAgents, runningAgents)
            } else {
                pluralStringResource(R.plurals.subagent_chip, children.size, children.size)
            }
            InfoChip(
                label,
                leading = { io.github.tianli0.switchtether.ui.common.SubagentGlyph(tint = if (runningAgents > 0) dev.info else dev.ok, running = runningAgents > 0, size = 16.dp) },
                onClick = onChildren,
                modifier = Modifier.testTag("subagent-children"),
            )
        }
        if (tasks.isNotEmpty()) {
            val runningTasks = tasks.count { it.mapState() == AgentMapState.Working }
            val label = if (runningTasks > 0) {
                pluralStringResource(R.plurals.background_task_chip_running, runningTasks, runningTasks)
            } else {
                pluralStringResource(R.plurals.background_task_chip, tasks.size, tasks.size)
            }
            InfoChip(
                label,
                leading = { io.github.tianli0.switchtether.ui.common.BackgroundTaskGlyph(tint = if (runningTasks > 0) dev.info else dev.ok, running = runningTasks > 0, size = 16.dp) },
                onClick = onTasks,
                modifier = Modifier.testTag("subagent-background"),
            )
        }
    }
}

/** "主会话 › 父 agent › 当前": where this branch hangs; ancestors open their own page. */
@Composable
private fun Breadcrumb(sessionId: String, agent: String, trail: List<SubagentNode>, current: String, onOpen: (Route) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PageDefaults.TextGutter, vertical = 6.dp).testTag("subagent-trail"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val crumbs = buildList {
            add(stringResource(R.string.subagent_main_session) to { onOpen(Route.SubagentTree(sessionId, agent)) })
            trail.forEach { n -> add((n.description ?: n.agentType ?: n.agentId) to { onOpen(Route.Subagent(sessionId, n.agentId, n.description, agent)) }) }
        }
        crumbs.forEach { (label, go) ->
            Text(
                label,
                style = COUITheme.textStyles.footnote1,
                color = COUITheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).clip(SquircleShape(6.dp)).clickable(role = Role.Button, onClick = go).padding(2.dp),
            )
            Text(" › ", style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary)
        }
        Text(current, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}

/** A row of the branch tree: connector glyphs, status dot, description, type and time. */
@Composable
private fun BranchRow(node: SubagentNode, last: Boolean, position: CardListPosition, onClick: () -> Unit) {
    val dev = LocalDevColors.current
    val running = node.isRunning()
    Row(
        Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).clip(groupRowShape(position)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp).testTag("branch-${node.agentId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TreeGutter(depth = 0, rails = emptyList(), last = last)
        val dot = if (running) dev.info else if (node.finished == true) dev.ok else dev.neutral
        androidx.compose.foundation.Canvas(Modifier.size(8.dp)) { drawCircle(dot) }
        Spacer(Modifier.size(8.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                node.description?.takeIf { it.isNotBlank() } ?: node.agentType ?: node.agentId,
                style = COUITheme.textStyles.body2,
                color = COUITheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(
                node.agentType?.takeIf { it.isNotBlank() },
                if (running) stringResource(R.string.render_status_running) else if (node.finished == true) stringResource(R.string.step_completed) else stringResource(R.string.subagent_unfinished),
                node.updatedAtMs?.let { io.github.tianli0.switchtether.ui.common.relativeTime(it) },
            ).joinToString(" · ")
            Text(sub, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(16.dp))
    }
}

