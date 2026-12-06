package io.github.tianli0.switchtether.ui.sessions

import io.github.suqi8.coui.kmp.basic.preciseClickAnchor
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import io.github.tianli0.coui17.patterns.LinkButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.suqi8.coui.kmp.basic.BindScrollToTop
import io.github.suqi8.coui.kmp.basic.ChipTabData
import io.github.suqi8.coui.kmp.basic.EmptyState
import io.github.suqi8.coui.kmp.basic.PullToRefresh
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SearchFilterTopAppBar
import io.github.suqi8.coui.kmp.basic.AppBarBlurOverlayDefaults
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.TabRowWithContour
import io.github.suqi8.coui.kmp.basic.TopAppBarSearchBar
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.ui.appContainer
import io.github.tianli0.switchtether.ui.common.ConnectionBanner
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.coui17.patterns.LazyGroupRow
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.LoadableContent
import io.github.suqi8.coui.kmp.blur.LocalBackdrop
import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.tianli0.coui17.patterns.pageFlingBehavior
import io.github.tianli0.coui17.patterns.pageContainerColor
import io.github.tianli0.coui17.patterns.pageListPadding
import io.github.tianli0.coui17.patterns.pageScroll
import io.github.tianli0.switchtether.ui.containerViewModel
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.tianli0.switchtether.ui.nav.Route

@Composable
fun SessionsScreen(onOpen: (Route) -> Unit, searchRequested: Boolean = false, onSearchHandled: () -> Unit = {}) {
    val container = appContainer()
    val vm = containerViewModel { SessionsViewModel(it.connection, it.sessions) }
    val state by vm.state.collectAsStateWithLifecycle()
    val content by vm.content.state.collectAsStateWithLifecycle()
    SessionsContent(
        state = state,
        onScope = vm::setScope,
        onAgent = vm::setAgent,
        onProject = vm::setProject,
        onQuery = vm::setQuery,
        onReload = vm::reload,
        onLoadMore = vm::loadMore,
        onRetryConnection = { container.connection.retryNow() },
        onOpen = onOpen,
        contentSearch = content,
        onContentSearch = vm.content::setEnabled,
        onCloseSearch = vm::closeSearch,
        searchRequested = searchRequested,
        onSearchHandled = onSearchHandled,
    )
}

@Composable
fun SessionsContent(
    state: SessionsState,
    onScope: (SessionScope) -> Unit,
    onAgent: (String?) -> Unit,
    onProject: (String?) -> Unit,
    onQuery: (String) -> Unit,
    onReload: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryConnection: () -> Unit,
    onOpen: (Route) -> Unit,
    contentSearch: ContentSearchUi = ContentSearchUi(),
    onContentSearch: (Boolean) -> Unit = {},
    searchRequested: Boolean = false,
    onSearchHandled: () -> Unit = {},
    onCloseSearch: () -> Unit = {
        onQuery("")
        if (state.agent != null) onAgent(null)
    },
) {
    val refreshing = state.items is Loadable.Ready && state.items.refreshing
    val pins by appContainer().livePins.pins.collectAsStateWithLifecycle()
    var menuFor by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<io.github.tianli0.switchtether.remote.protocol.SessionSummary?>(null) }
    var expanded by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var openProjects by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var searchExpanded by rememberSaveable { mutableStateOf(state.query.isNotEmpty()) }
    // The bar's search key (Home / Sessions) opens the field once, then the request is handled.
    androidx.compose.runtime.LaunchedEffect(searchRequested) {
        if (searchRequested) {
            searchExpanded = true
            onSearchHandled()
        }
    }
    val containerColor = pageContainerColor()
    val title = stringResource(R.string.tab_sessions)
    val agents = if (state.knownAgents.size > 1) listOf<String?>(null) + state.knownAgents else null
    val agentTabs = agents?.map { ChipTabData(if (it == null) stringResource(R.string.sessions_all_agents) else Formatters.agentLabel(it)) }
    val touch = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
    PinMenu(menuFor, menuFor?.id in pins, touch) { menuFor = null }
    val searchOpen = searchExpanded || state.query.isNotEmpty()
    val searchContent = searchOpen && contentSearch.enabled
    val filtering = searchOpen && (state.query.isNotBlank() || state.agent != null || searchContent)
    val browsingList = rememberLazyListState()
    val resultsList = rememberLazyListState()
    val list = if (filtering) resultsList else browsingList
    LaunchedEffect(filtering, state.query, state.agent, searchContent) {
        if (filtering) {
            resultsList.requestScrollToItem(0)
        }
    }
    val shortcuts = io.github.tianli0.switchtether.ui.keys.LocalShortcuts.current
    val keyOrder = remember(state.visible, expanded, openProjects, state.scope, state.project, searchContent) {
        if (searchContent) emptyList() else sessionRowOrder(state.visible, state.scope, expanded, openProjects, state.project)
    }
    DisposableEffect(shortcuts, keyOrder) {
        shortcuts?.sessionOrder = keyOrder
        onDispose { if (shortcuts?.sessionOrder === keyOrder) shortcuts.sessionOrder = emptyList() }
    }

    // The header and the captured content are siblings, so glass only samples the scrolling list.
    val backdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop {
            drawRect(containerColor)
            drawContent()
        }
    } else null
    val density = LocalDensity.current
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = containerColor,
        edgeToEdge = true,
        topBar = {
            androidx.compose.foundation.layout.Column {
                SearchFilterTopAppBar(
                    backdrop = backdrop,
                    scrollFraction = {
                        if (list.firstVisibleItemIndex > 0) 1f
                        else AppBarBlurOverlayDefaults.scrollAlpha(list.firstVisibleItemScrollOffset.toFloat(), density, startOffset = 8.dp)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = containerColor,
                    searchRow = {
                        TopAppBarSearchBar(
                            query = state.query,
                            onQueryChange = onQuery,
                            expanded = searchOpen,
                            onExpandedChange = { searchExpanded = it },
                            modifier = Modifier.fillMaxWidth().testTag("session-search"),
                            title = title,
                            placeholder = stringResource(R.string.sessions_search),
                            cancelText = stringResource(R.string.action_cancel),
                            searchButtonContentDescription = stringResource(R.string.sessions_search),
                            onCancel = {
                                onCloseSearch()
                                searchExpanded = false
                            },
                            gradientColor = Color.Transparent,
                            extraActions = { io.github.tianli0.switchtether.ui.common.RefreshToolbarIcon(onReload, refreshing = refreshing) },
                        )
                    },
                )
                AnimatedVisibility(
                    visible = searchOpen,
                    enter = expandVertically(tween(260), expandFrom = androidx.compose.ui.Alignment.Top) + fadeIn(tween(220)),
                    exit = shrinkVertically(tween(220), shrinkTowards = androidx.compose.ui.Alignment.Top) + fadeOut(tween(160)),
                ) {
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().background(containerColor)) {
                        io.github.suqi8.coui.kmp.basic.ChipTabGroup(
                            tabs = listOf(ChipTabData(stringResource(R.string.tab_sessions)), ChipTabData(stringResource(R.string.search_content_mode))),
                            selectedIndex = if (searchContent) 1 else 0,
                            onSelectedChange = { onContentSearch(it == 1) },
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.padding(bottom = 4.dp).testTag("search-mode"),
                        )
                        if (agentTabs != null && agents != null) {
                            io.github.suqi8.coui.kmp.basic.ChipTabGroup(
                                tabs = agentTabs,
                                selectedIndex = agents.indexOf(state.agent).coerceAtLeast(0),
                                onSelectedChange = { onAgent(agents.getOrNull(it)) },
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                modifier = Modifier.padding(bottom = 4.dp).testTag("agent-filter"),
                            )
                        }
                    }
                }
            }
        },
    ) { inner ->
        BindScrollToTop(list)
        // Endless list: a few rows before the end the next page is read, as in any feed. Again when a
        // page arrives and the end is still near; a failed page waits for the retry link.
        val nextCursor by androidx.compose.runtime.rememberUpdatedState(state.nextCursor)
        val loadingMore by androidx.compose.runtime.rememberUpdatedState(state.loadingMore)
        val moreFailed by androidx.compose.runtime.rememberUpdatedState(state.moreFailed)
        val loadMore by androidx.compose.runtime.rememberUpdatedState(onLoadMore)
        androidx.compose.runtime.LaunchedEffect(list, searchContent) {
            if (searchContent) return@LaunchedEffect
            androidx.compose.runtime.snapshotFlow {
                val info = list.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                nextCursor != null && !loadingMore && !moreFailed && info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
            }.collect { if (it) loadMore() }
        }
        val top = inner.calculateTopPadding()
        val sessionList: @Composable () -> Unit = {
            LazyColumn(
                state = list,
                flingBehavior = pageFlingBehavior(),
                modifier = Modifier.fillMaxSize().imePadding().pageScroll().preciseClickAnchor(touch)
                    .testTag(if (searchContent) "session-content-results" else "session-list"),
                contentPadding = pageListPadding(top = top + 8.dp),
            ) {
                item(key = "filters") {
                    ConnectionBanner(state.connection, onRetryConnection)
                    io.github.tianli0.switchtether.ui.common.OfflineSnapshotNotice(state.snapshotAtMs)
                    if (!searchContent) {
                        TabRowWithContour(
                            tabs = listOf(stringResource(R.string.sessions_tab_live), stringResource(R.string.sessions_history), stringResource(R.string.sessions_all)),
                            selectedTabIndex = state.scope.ordinal,
                            onTabSelected = { onScope(SessionScope.entries[it]) },
                            commitOnRelease = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        if (state.knownProjects.size > 1) {
                            val projects = listOf<String?>(null) + state.knownProjects
                            io.github.suqi8.coui.kmp.basic.ChipTabGroup(
                                tabs = projects.map {
                                    ChipTabData(
                                        when (it) {
                                            null -> stringResource(R.string.sessions_all_projects)
                                            NO_PROJECT -> stringResource(R.string.sessions_no_project)
                                            else -> it
                                        },
                                    )
                                },
                                selectedIndex = projects.indexOf(state.project).coerceAtLeast(0),
                                onSelectedChange = { onProject(projects[it]) },
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                modifier = Modifier.padding(bottom = 4.dp).testTag("project-filter"),
                            )
                        }
                    }
                }
                if (searchContent) {
                    item(key = "content") {
                        ContentSearchResults(contentSearch, onOpen = { r -> onOpen(Route.SessionDetail(r.sessionId, r.title)) })
                    }
                    return@LazyColumn
                }
                if (state.items !is Loadable.Ready) {
                    item(key = "load") {
                        Box(Modifier.fillParentMaxHeight(0.6f)) {
                            LoadableContent(state.items, onRetry = onReload) {}
                        }
                    }
                    return@LazyColumn
                }
                val visible = state.visible
                val hasFilters = state.query.isNotBlank() || state.agent != null || state.project != null
                if (visible.isEmpty()) {
                    item {
                        if (hasFilters) {
                            EmptyState(
                                title = stringResource(R.string.sessions_empty_filtered),
                                actionText = stringResource(R.string.sessions_clear_filters),
                                onActionClick = {
                                    onQuery("")
                                    if (state.agent != null) onAgent(null)
                                    if (state.project != null) onProject(null)
                                },
                                illustration = {
                                    io.github.suqi8.coui.kmp.basic.Icon(
                                        io.github.tianli0.switchtether.ui.icons.AppIcons.Search,
                                        contentDescription = null,
                                        tint = io.github.suqi8.coui.kmp.theme.COUITheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                                        modifier = Modifier.size(56.dp),
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 32.dp).testTag("sessions-empty-filtered"),
                            )
                        } else {
                            EmptyState(
                                title = when (state.scope) {
                                    SessionScope.LIVE -> stringResource(R.string.sessions_empty_live)
                                    SessionScope.HISTORY -> stringResource(R.string.sessions_empty_history)
                                    SessionScope.ALL -> stringResource(R.string.sessions_empty)
                                },
                                // History alone said only "none found": say where it comes from.
                                subtitle = if (state.scope == SessionScope.LIVE) null else stringResource(R.string.sessions_empty_history_hint),
                                illustration = {
                                    io.github.suqi8.coui.kmp.basic.Icon(
                                        if (state.scope == SessionScope.LIVE) io.github.tianli0.switchtether.ui.icons.AppIcons.Terminal else io.github.tianli0.switchtether.ui.icons.AppIcons.Clock,
                                        contentDescription = null,
                                        tint = io.github.suqi8.coui.kmp.theme.COUITheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                                        modifier = Modifier.size(56.dp),
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                            )
                        }
                    }
                }
                // Live sessions split identically to Home: "待处理" for waiting, "运行中" for working,
                // "空闲" for live ones with nothing to do. A finished turn with sub-agents or
                // background tasks still running (`activeTasks`) is working. The history is
                // grouped by project (sessionListRows), conversations outside a workspace last.
                val rows = sessionListRows(visible, state.scope, expanded, openProjects, state.project)
                val cards = cardPositions(rows)
                itemsIndexed(
                    rows,
                    key = { _, row -> row.key },
                    contentType = { _, row -> row::class.simpleName },
                ) { i, row ->
                    when (row) {
                        is SessionListRow.Section -> SmallTitle(
                            when (row.section) {
                                "attention" -> stringResource(R.string.home_attention, row.count)
                                "running" -> stringResource(R.string.home_running, row.count)
                                "idle" -> stringResource(R.string.home_idle, row.count)
                                else -> stringResource(R.string.sessions_history)
                            },
                            Modifier.animateItem(),
                        )
                        is SessionListRow.Project -> SmallTitle(
                            stringResource(R.string.sessions_project_count, row.project ?: stringResource(R.string.sessions_no_project), row.count),
                            Modifier.animateItem().testTag("project-header"),
                        )
                        else -> {
                            val position = cards[i]
                            LazyGroupRow(position, modifier = Modifier.animateItem(placementSpec = null)) {
                                when (row) {
                                    is SessionListRow.Related -> {
                                        val group = row.group
                                        val open = group.primary.id in expanded
                                        io.github.suqi8.coui.kmp.basic.BasicComponent(
                                            title = stringResource(if (open) R.string.sessions_related_hide else R.string.sessions_related, group.others.size),
                                            cardListPosition = position,
                                            onClick = { expanded = if (open) expanded - group.primary.id else expanded + group.primary.id },
                                        )
                                    }
                                    is SessionListRow.More -> io.github.suqi8.coui.kmp.basic.BasicComponent(
                                        title = if (row.open) stringResource(R.string.sessions_project_less) else stringResource(R.string.sessions_project_more, row.hidden),
                                        cardListPosition = position,
                                        modifier = Modifier.testTag("project-more"),
                                        onClick = { openProjects = if (row.open) openProjects - row.project else openProjects + row.project },
                                    )
                                    is SessionListRow.Session -> {
                                        val session = row.session
                                        SessionRow(
                                            session, onClick = { onOpen(Route.SessionDetail(session.id, session.title)) },
                                            position = position, pinned = session.id in pins, onLongClick = { menuFor = session },
                                            holdDown = menuFor?.id == session.id,
                                            // The project header above already names it.
                                            showProject = !row.inProject,
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
                if (state.nextCursor != null) {
                    item(key = "more") {
                        // The list's end while more is coming: a spinner (the next page loads by
                        // itself), or a retry link when it could not be read.
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("sessions-more"), contentAlignment = Alignment.Center) {
                            if (state.moreFailed) {
                                LinkButton(text = stringResource(R.string.sessions_more_failed), onClick = onLoadMore)
                            } else {
                                io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator(color = io.github.suqi8.coui.kmp.theme.COUITheme.colorScheme.primary, size = 18.dp, ringDiameter = 14.4.dp, strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
            if (searchContent) {
                sessionList()
            } else {
                PullToRefresh(isRefreshing = refreshing, onRefresh = onReload, contentPadding = PaddingValues(top = top)) {
                    sessionList()
                }
            }
        }
    }
}

/**
 * The session rows in the order the list shows them ([sessionListRows]: running, idle, then the
 * history by project; the folded sessions of an [expanded] conversation under it), as (id, title)
 * for the keyboard's previous / next session.
 */
fun sessionRowOrder(
    visible: List<io.github.tianli0.switchtether.remote.protocol.SessionSummary>,
    scope: SessionScope,
    expanded: Set<String>,
    openProjects: Set<String> = emptySet(),
    projectFilter: String? = null,
): List<Pair<String, String?>> =
    sessionListRows(visible, scope, expanded, openProjects, projectFilter)
        .filterIsInstance<SessionListRow.Session>()
        .map { it.session.id to it.session.title }

/** Card position of every row: a card runs from one header (section / project) to the next. */
private fun cardPositions(rows: List<SessionListRow>): List<io.github.suqi8.coui.kmp.basic.CardListPosition> {
    val out = ArrayList<io.github.suqi8.coui.kmp.basic.CardListPosition>(rows.size)
    var i = 0
    while (i < rows.size) {
        if (rows[i].isHeader) {
            out += io.github.suqi8.coui.kmp.basic.CardListPosition.None
            i++
            continue
        }
        var j = i
        while (j < rows.size && !rows[j].isHeader) j++
        for (k in i until j) out += cardListPositionOf(k - i, j - i)
        i = j
    }
    return out
}

private val SessionListRow.isHeader get() = this is SessionListRow.Section || this is SessionListRow.Project
