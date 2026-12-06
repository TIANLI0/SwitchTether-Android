package io.github.tianli0.switchtether.ui.settings

import io.github.tianli0.switchtether.ui.icons.CategoryRowIcon
import io.github.tianli0.switchtether.ui.icons.RowCategory

import io.github.tianli0.coui17.patterns.PageDefaults
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import io.github.tianli0.switchtether.ui.common.LocalNetworkStrip
import io.github.tianli0.switchtether.ui.common.backgroundBatteryRestricted
import io.github.tianli0.switchtether.ui.common.connectionRetryAction
import io.github.tianli0.switchtether.ui.common.requestBackgroundBatteryAccess
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.suqi8.coui.kmp.basic.CardListPosition
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.BuildConfig
import io.github.tianli0.switchtether.R
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.coui17.patterns.pageListPadding
import io.github.tianli0.coui17.patterns.pageScroll
import io.github.tianli0.switchtether.ui.common.rememberPageListState
import io.github.tianli0.switchtether.connection.ConnectionManager
import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.notify.Notifier
import io.github.tianli0.switchtether.remote.notify.NotifyPrefs
import io.github.tianli0.switchtether.remote.notify.NotifyType
import io.github.tianli0.coui17.patterns.TextInput
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import io.github.tianli0.switchtether.remote.protocol.StepUpScopes
import io.github.tianli0.switchtether.remote.tls.Fingerprints
import io.github.tianli0.switchtether.security.StepUpSignException
import io.github.tianli0.switchtether.ui.appContainer
import io.github.tianli0.switchtether.ui.common.ConfirmDialog
import io.github.tianli0.coui17.patterns.ChoiceDialog
import io.github.tianli0.coui17.patterns.ChoiceEntry
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.common.Page
import io.github.tianli0.switchtether.ui.common.connectionText
import io.github.tianli0.coui17.patterns.KeyValueRow
import io.github.tianli0.coui17.patterns.SectionHeader
import io.github.tianli0.switchtether.ui.nav.Route
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onOpen: (Route) -> Unit, onBack: (() -> Unit)? = null, manageItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {}) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val desktop by container.pairingStore.desktop.collectAsStateWithLifecycle(null)
    val theme by container.settingsStore.themeMode.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
    val background by container.settingsStore.backgroundConnection.collectAsStateWithLifecycle(true)
    val conn by container.connection.state.collectAsStateWithLifecycle()
    var confirmUnpair by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var chooseTheme by remember { mutableStateOf(false) }
    val themeChoices = listOf(
        ChoiceEntry(ThemeMode.SYSTEM, stringResource(R.string.theme_system)),
        ChoiceEntry(ThemeMode.LIGHT, stringResource(R.string.theme_light)),
        ChoiceEntry(ThemeMode.DARK, stringResource(R.string.theme_dark)),
    )
    ChoiceDialog(
        show = chooseTheme,
        title = stringResource(R.string.settings_appearance),
        entries = themeChoices,
        selected = theme,
        onSelect = { mode -> scope.launch { container.settingsStore.setThemeMode(mode) } },
        onDismiss = { chooseTheme = false },
    )
    val toastContext = LocalContext.current.applicationContext
    val clearedText = stringResource(R.string.settings_clear_cache_done)
    val unpairLocalOnly = stringResource(R.string.settings_unpair_local_only)

    // Landscape: the large collapsing title and the space above it took a third of the height.
    val roomy = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 480
    Page(title = stringResource(R.string.tab_manage), onBack = onBack, immersive = true, large = roomy) {
        LazyColumn(state = rememberPageListState(), flingBehavior = io.github.tianli0.coui17.patterns.pageFlingBehavior(), modifier = Modifier.fillMaxSize().pageScroll(), contentPadding = pageListPadding()) {
            item { LocalNetworkStrip() }
            item {
                GroupCard {
                    val statusDot: @Composable () -> Unit = {
                        Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.animation.animateColorAsState(io.github.tianli0.switchtether.ui.common.connectionColor(conn), label = "conn-dot").value))
                    }
                    val paired = desktop
                    if (paired == null) {
                        io.github.suqi8.coui.kmp.basic.BasicComponent(
                            title = stringResource(R.string.field_desktop),
                            summary = connectionText(conn),
                            startAction = statusDot,
                            cardListPosition = CardListPosition.Full,
                        )
                    } else ArrowPreference(
                        title = paired.name,
                        summary = connectionText(conn),
                        startAction = statusDot,
                        endActions = {
                            connectionRetryAction(conn, container.connection::retryNow)?.let { (label, run) ->
                                io.github.tianli0.coui17.patterns.LinkButton(label, run)
                            }
                        },
                        onClick = { onOpen(Route.DesktopInfo) },
                        cardListPosition = CardListPosition.Full,
                    )
                }
            }
            manageItems()
            item {
                GroupCard {
                    ArrowPreference(
                        title = stringResource(R.string.stats_title),
                        summary = stringResource(R.string.stats_settings_summary),
                        startAction = { CategoryRowIcon(RowCategory.Usage) },
                        onClick = { onOpen(Route.RemoteStats) },
                        cardListPosition = CardListPosition.Full,
                        modifier = Modifier.testTag("remote-stats"),
                    )
                }
            }
            item {
                val predictive by container.settingsStore.predictiveBack.collectAsStateWithLifecycle(true)
                GroupCard {
                    ArrowPreference(
                        title = stringResource(R.string.settings_appearance),
                        summary = themeChoices.first { it.value == theme }.text,
                        startAction = { CategoryRowIcon(RowCategory.Appearance) },
                        cardListPosition = CardListPosition.Head,
                        onClick = { chooseTheme = true },
                    )
                    SwitchPreference(
                        checked = predictive,
                        onCheckedChange = { v -> scope.launch { container.settingsStore.setPredictiveBack(v) } },
                        title = stringResource(R.string.settings_predictive_back),
                        summary = stringResource(R.string.settings_predictive_back_summary),
                        startAction = { CategoryRowIcon(RowCategory.Manage) },
                        cardListPosition = CardListPosition.Tail,
                    )
                }
            }
            // Android 13+: the system's per-app language page (locales_config lists en / zh-CN).
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                item {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    GroupCard {
                        ArrowPreference(
                            title = stringResource(R.string.settings_language),
                            summary = stringResource(R.string.settings_language_summary),
                            startAction = { CategoryRowIcon(RowCategory.Language) },
                            cardListPosition = CardListPosition.Full,
                            onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        android.content.Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS)
                                            .setData(android.net.Uri.fromParts("package", ctx.packageName, null)),
                                    )
                                }
                            },
                        )
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.settings_connection)) }
            item {
                GroupCard {
                    SwitchPreference(
                        checked = background,
                        onCheckedChange = { v -> container.setBackgroundConnection(v) },
                        title = stringResource(R.string.settings_background),
                        summary = stringResource(R.string.settings_background_summary),
                        startAction = { CategoryRowIcon(RowCategory.Web) },
                        cardListPosition = CardListPosition.Head,
                    )
                    CompanionPreference(cardListPosition = CardListPosition.Middle)
                    val ctx = LocalContext.current
                    var unrestricted by remember { mutableStateOf(true) }
                    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                        unrestricted = !ctx.backgroundBatteryRestricted()
                        onPauseOrDispose { }
                    }
                    if (!unrestricted) {
                        // Doze / OEM battery managers cut the connection: finished tasks are announced late.
                        ArrowPreference(
                            title = stringResource(R.string.notif_battery_fix_title),
                            summary = stringResource(R.string.notif_battery_fix_summary),
                            startAction = { CategoryRowIcon(RowCategory.Manage) },
                            onClick = { ctx.requestBackgroundBatteryAccess() },
                            cardListPosition = CardListPosition.Middle,
                        )
                    }
                    ArrowPreference(
                        title = stringResource(R.string.settings_notifications),
                        summary = stringResource(R.string.settings_notifications_summary),
                        startAction = { CategoryRowIcon(RowCategory.Notifications) },
                        onClick = { onOpen(Route.NotificationPrefs) },
                        cardListPosition = CardListPosition.Tail,
                    )
                }
            }
            item { SectionHeader(stringResource(R.string.settings_storage)) }
            item {
                GroupCard {
                    ArrowPreference(
                        title = stringResource(R.string.downloads_title),
                        summary = stringResource(R.string.downloads_settings_summary),
                        startAction = { CategoryRowIcon(RowCategory.Downloads) },
                        onClick = { onOpen(Route.Downloads) },
                        cardListPosition = CardListPosition.Head,
                    )
                    ArrowPreference(
                        title = stringResource(R.string.settings_clear_cache),
                        summary = stringResource(R.string.settings_clear_cache_summary),
                        startAction = { CategoryRowIcon(RowCategory.Storage) },
                        onClick = { confirmClear = true },
                        cardListPosition = CardListPosition.Tail,
                    )
                }
            }
            item { SectionHeader(stringResource(R.string.settings_about)) }
            item {
                GroupCard {
                    val updState by container.updates.state.collectAsStateWithLifecycle()
                    ArrowPreference(
                        title = stringResource(R.string.about_title),
                        summary = updateSummary(updState, BuildConfig.VERSION_NAME),
                        startAction = { CategoryRowIcon(RowCategory.About) },
                        onClick = { onOpen(Route.About) },
                        cardListPosition = CardListPosition.Full,
                        modifier = Modifier.testTag("about"),
                    )
                }
            }
            item { SectionHeader(stringResource(R.string.settings_desktop)) }
            item {
                GroupCard {
                    ArrowPreference(
                        title = stringResource(R.string.settings_unpair),
                        startAction = { CategoryRowIcon(RowCategory.Privacy) },
                        summary = stringResource(R.string.settings_unpair_summary),
                        onClick = { confirmUnpair = true },
                        cardListPosition = CardListPosition.Full,
                    )
                }
            }
        }
    }
    ConfirmDialog(
        show = confirmUnpair,
        title = stringResource(R.string.settings_unpair),
        message = stringResource(R.string.settings_unpair_confirm, desktop?.name ?: ""),
        confirmText = stringResource(R.string.settings_unpair),
        onConfirm = {
            confirmUnpair = false
            scope.launch {
                // Offline: this phone forgets the computer, but the computer still lists the phone.
                if (!container.unpair()) {
                    android.widget.Toast.makeText(toastContext, unpairLocalOnly, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        },
        onDismiss = { confirmUnpair = false },
        destructive = true,
    )
    ConfirmDialog(
        show = confirmClear,
        title = stringResource(R.string.settings_clear_cache),
        message = stringResource(R.string.settings_clear_cache_confirm),
        confirmText = stringResource(R.string.settings_clear_cache),
        onConfirm = {
            confirmClear = false
            container.clearCachesAndDrafts()
            android.widget.Toast.makeText(toastContext, clearedText, android.widget.Toast.LENGTH_SHORT).show()
        },
        onDismiss = { confirmClear = false },
        destructive = true,
    )
}

@Composable
fun DesktopInfoScreen(onBack: () -> Unit) {
    val container = appContainer()
    val desktop by container.pairingStore.desktop.collectAsStateWithLifecycle(null)
    val conn by container.connection.state.collectAsStateWithLifecycle()
    val online = conn is ConnectionState.Online
    var refreshTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var loadingStatus by remember { mutableStateOf(false) }
    var proxy by remember { mutableStateOf<io.github.tianli0.switchtether.remote.protocol.ProxyStatusView?>(null) }
    var proxyError by remember { mutableStateOf<String?>(null) }
    var health by remember { mutableStateOf<io.github.tianli0.switchtether.remote.protocol.HealthView?>(null) }
    var healthError by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(online, refreshTick) {
        if (!online) return@LaunchedEffect
        loadingStatus = true
        val pRes = runCatching { container.management.proxyStatus() }
        proxy = pRes.getOrNull()
        proxyError = pRes.exceptionOrNull()?.let { io.github.tianli0.switchtether.ui.common.UiError.from(it).detail ?: it.message }
        val hRes = runCatching { container.management.health() }
        health = hRes.getOrNull()
        healthError = hRes.exceptionOrNull()?.let { io.github.tianli0.switchtether.ui.common.UiError.from(it).detail ?: it.message }
        loadingStatus = false
    }
    Page(
        title = stringResource(R.string.settings_desktop),
        onBack = onBack,
        immersive = true,
        actions = {
            if (online) {
                io.github.tianli0.switchtether.ui.common.RefreshToolbarIcon({ refreshTick++ }, refreshing = loadingStatus)
            }
        },
    ) {
        val d = desktop ?: return@Page
        val dev = io.github.tianli0.switchtether.ui.theme.LocalDevColors.current
        LazyColumn(state = rememberPageListState(), flingBehavior = io.github.tianli0.coui17.patterns.pageFlingBehavior(), modifier = Modifier.fillMaxSize().pageScroll(), contentPadding = pageListPadding()) {
            item {
                GroupCard {
                    // The visible rows first: the last one is conditional, and each row needs its place in the card.
                    // Identifiers (fingerprint, device id) are what one compares or reports: copyable.
                    val rows = buildList {
                        add(Triple(stringResource(R.string.field_desktop), d.name, false))
                        add(Triple(stringResource(R.string.field_status), connectionText(conn), false))
                        add(Triple(stringResource(R.string.field_fingerprint), Fingerprints.grouped(d.fingerprint), true))
                        add(Triple(stringResource(R.string.field_last_host), (d.lastGoodHost ?: "—") + ":" + d.port, false))
                        add(Triple(stringResource(R.string.field_addresses), d.hosts.joinToString("\n"), false))
                        add(Triple(stringResource(R.string.field_device_id), d.deviceId, true))
                        add(Triple(stringResource(R.string.field_paired_at), Formatters.dateTime(d.pairedAtMs), false))
                        add(Triple(stringResource(R.string.field_step_up), if (d.stepUpEnabled) stringResource(R.string.stepup_enabled) else stringResource(R.string.stepup_disabled), false))
                        add(Triple(stringResource(R.string.field_key_storage), keyStorageLabel(container.keys.securityLevel(d.identityAlias)), false))
                        (conn as? ConnectionState.Online)?.status?.let { s ->
                            add(Triple(stringResource(R.string.field_server_version), listOfNotNull(s.serverVersion, s.platform?.takeIf { it.isNotBlank() }?.let(::platformLabel)).joinToString(" · "), false))
                        }
                    }
                    val ctx = LocalContext.current
                    val copied = stringResource(R.string.files_copied)
                    val copyLabel = stringResource(R.string.action_copy)
                    rows.forEachIndexed { i, (label, value, copyable) ->
                        if (copyable) {
                            io.github.suqi8.coui.kmp.basic.BasicComponent(
                                title = label,
                                summary = value,
                                onClick = {
                                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText(label, value.replace(" ", "")))
                                    android.widget.Toast.makeText(ctx, copied, android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onClickLabel = copyLabel,
                                endActions = {
                                    io.github.suqi8.coui.kmp.basic.Icon(io.github.tianli0.switchtether.ui.icons.AppIcons.Copy, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(18.dp))
                                },
                                cardListPosition = cardListPositionOf(i, rows.size),
                            )
                        } else {
                            KeyValueRow(label, value, cardListPosition = cardListPositionOf(i, rows.size))
                        }
                    }
                }
            }
            if (online) {
                item(key = "proxy-h") { SectionHeader(stringResource(R.string.proxy_section_title)) }
                item(key = "proxy") {
                    GroupCard(Modifier.testTag("desktop-proxy-card")) {
                        val p = proxy
                        when {
                            p != null -> {
                                val rows = buildList<Pair<String, String>> {
                                    if (p.running && p.address.isNotBlank() && p.port > 0) {
                                        add(stringResource(R.string.proxy_address) to "${p.address}:${p.port}")
                                    }
                                    if (p.activeTargets.isNotEmpty()) {
                                        add(
                                            stringResource(R.string.proxy_active_targets) to p.activeTargets.joinToString("\n") { t ->
                                                "${Formatters.agentLabel(t.appType.lowercase())} → ${t.providerName}"
                                            },
                                        )
                                    } else if (!p.currentProvider.isNullOrBlank()) {
                                        add(stringResource(R.string.proxy_current_provider) to p.currentProvider!!)
                                    }
                                    if (p.totalRequests > 0 || p.running) {
                                        val rate = p.successRate?.let { "%.1f%%".format(java.util.Locale.ROOT, it) }
                                        val reqSummary = buildList {
                                            add(stringResource(R.string.proxy_requests_total, p.totalRequests))
                                            if (rate != null && p.totalRequests > 0) add(stringResource(R.string.proxy_success_rate, rate))
                                            if (p.failoverCount > 0) add(stringResource(R.string.proxy_failovers, p.failoverCount))
                                        }.joinToString(" · ")
                                        add(stringResource(R.string.proxy_requests) to reqSummary)
                                    }
                                    if (p.running && p.uptimeSeconds > 0) {
                                        add(stringResource(R.string.proxy_uptime) to statsDurationText(p.uptimeSeconds * 1000L))
                                    }
                                    if (p.running && p.activeConnections > 0) {
                                        add(stringResource(R.string.proxy_active_connections) to p.activeConnections.toString())
                                    }
                                    p.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                                        add(stringResource(R.string.proxy_last_error) to err)
                                    }
                                }
                                val total = rows.size + 1
                                io.github.suqi8.coui.kmp.basic.BasicComponent(
                                    title = stringResource(R.string.proxy_status_label),
                                    endActions = {
                                        io.github.tianli0.coui17.patterns.StatusPill(
                                            stringResource(if (p.running) R.string.proxy_running else R.string.proxy_stopped),
                                            if (p.running) dev.ok else dev.neutral,
                                        )
                                    },
                                    cardListPosition = cardListPositionOf(0, total),
                                )
                                rows.forEachIndexed { idx, (k, v) ->
                                    KeyValueRow(k, v, cardListPosition = cardListPositionOf(idx + 1, total))
                                }
                            }
                            loadingStatus -> KeyValueRow(
                                stringResource(R.string.proxy_status_label),
                                stringResource(R.string.state_loading),
                                cardListPosition = CardListPosition.Full,
                            )
                            else -> KeyValueRow(
                                stringResource(R.string.proxy_status_label),
                                proxyError ?: stringResource(R.string.proxy_unavailable),
                                cardListPosition = CardListPosition.Full,
                            )
                        }
                    }
                }
                item(key = "health-h") { SectionHeader(stringResource(R.string.health_section_title)) }
                item(key = "health") {
                    GroupCard(Modifier.testTag("desktop-health-card")) {
                        val h = health
                        when {
                            h != null -> {
                                val totalRows = 2 + h.agents.size + if (h.backendError != null) 1 else 0
                                var pos = 0
                                io.github.suqi8.coui.kmp.basic.BasicComponent(
                                    title = stringResource(R.string.health_backend),
                                    summary = h.database?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.health_database, it) },
                                    endActions = {
                                        io.github.tianli0.coui17.patterns.StatusPill(
                                            stringResource(if (h.backendAvailable) R.string.health_ok else R.string.health_unavailable),
                                            if (h.backendAvailable) dev.ok else dev.warn,
                                        )
                                    },
                                    cardListPosition = cardListPositionOf(pos++, totalRows),
                                )
                                h.backendError?.let { err ->
                                    KeyValueRow(stringResource(R.string.proxy_last_error), err, cardListPosition = cardListPositionOf(pos++, totalRows))
                                }
                                KeyValueRow(
                                    stringResource(R.string.health_sessions),
                                    stringResource(R.string.health_sessions_value, h.managedSessions, h.loadedSessions),
                                    cardListPosition = cardListPositionOf(pos++, totalRows),
                                )
                                h.agents.forEach { a ->
                                    io.github.suqi8.coui.kmp.basic.BasicComponent(
                                        title = Formatters.agentLabel(a.agent),
                                        startAction = { io.github.tianli0.switchtether.ui.common.AgentBadge(a.agent, size = 24.dp) },
                                        endActions = {
                                            io.github.tianli0.coui17.patterns.StatusPill(
                                                stringResource(if (a.binaryFound) R.string.health_agent_ready else R.string.health_agent_missing),
                                                if (a.binaryFound) dev.ok else dev.neutral,
                                            )
                                        },
                                        cardListPosition = cardListPositionOf(pos++, totalRows),
                                    )
                                }
                            }
                            loadingStatus -> KeyValueRow(
                                stringResource(R.string.health_backend),
                                stringResource(R.string.state_loading),
                                cardListPosition = CardListPosition.Full,
                            )
                            else -> KeyValueRow(
                                stringResource(R.string.health_backend),
                                healthError ?: stringResource(R.string.health_unavailable),
                                cardListPosition = CardListPosition.Full,
                            )
                        }
                    }
                }
            }
            item {
                Text(stringResource(R.string.desktop_info_note), style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(horizontal = PageDefaults.TextGutter, vertical = 12.dp))
            }
        }
    }
}

@Composable
fun NotificationPrefsScreen(onBack: () -> Unit) {
    val container = appContainer()
    val context = LocalContext.current
    val prefs by container.notifyPrefsState.collectAsStateWithLifecycle()
    fun update(t: (NotifyPrefs) -> NotifyPrefs) = container.appScope.launch { container.settingsStore.updateNotifyPrefs(t) }
    val conn by container.connection.state.collectAsStateWithLifecycle()
    val online = conn is io.github.tianli0.switchtether.connection.ConnectionState.Online
    var quietPick by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var projectsState by remember { mutableStateOf<io.github.tianli0.switchtether.ui.common.Loadable<List<String>>>(io.github.tianli0.switchtether.ui.common.Loadable.Loading) }
    var projectsRetry by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(online, projectsRetry) {
        if (!online) return@LaunchedEffect
        projectsState = io.github.tianli0.switchtether.ui.common.Loadable.Loading
        projectsState = io.github.tianli0.switchtether.ui.common.loadable {
            val found = LinkedHashSet<String>()
            var cursor: String? = null
            repeat(5) {
                val page = container.sessions.list(io.github.tianli0.switchtether.domain.SessionQuery(), limit = 100, cursor = cursor)
                page.items.forEach { s ->
                    val name = io.github.tianli0.switchtether.domain.SessionNaming.projectName(s) ?: s.project?.takeIf { p -> p.isNotBlank() }
                    if (name != null) found += name
                }
                cursor = page.nextCursor
                if (cursor == null || page.items.isEmpty()) return@repeat
            }
            found.sortedBy { it.lowercase() }
        }
    }
    QuietTimeSheet(
        title = when (quietPick) {
            QUIET_START -> stringResource(R.string.notif_quiet_start)
            QUIET_END -> stringResource(R.string.notif_quiet_end)
            else -> null
        },
        minutes = when (quietPick) {
            QUIET_START -> prefs.quietStartMin
            QUIET_END -> prefs.quietEndMin
            else -> null
        },
        onDismiss = { quietPick = 0 },
    ) { m ->
        val which = quietPick
        quietPick = 0
        update { if (which == QUIET_START) it.copy(quietStartMin = m) else it.copy(quietEndMin = m) }
    }
    Page(title = stringResource(R.string.settings_notifications), onBack = onBack, immersive = true) {
        LazyColumn(state = rememberPageListState(), flingBehavior = io.github.tianli0.coui17.patterns.pageFlingBehavior(), modifier = Modifier.fillMaxSize().pageScroll(), contentPadding = pageListPadding()) {
            item { SectionHeader(stringResource(R.string.live_settings_title)) }
            item {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val live = container.livePins
                var autoPin by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(live.autoPinPhoneSessions) }
                var promotable by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(live.canPromote()) }
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                    promotable = live.canPromote()
                    onPauseOrDispose { }
                }
                GroupCard {
                    val fIntent = io.github.tianli0.switchtether.ui.common.fluidCloudSettingsIntent(ctx)
                    ArrowPreference(
                        title = stringResource(R.string.live_settings_status),
                        summary = stringResource(
                            when {
                                android.os.Build.VERSION.SDK_INT < 36 -> R.string.live_status_unsupported
                                promotable -> R.string.live_status_on
                                else -> R.string.live_status_off
                            },
                        ),
                        onClick = { runCatching { ctx.startActivity(io.github.tianli0.switchtether.ui.common.promotionSettingsIntent(ctx)) } },
                        cardListPosition = CardListPosition.Head,
                    )
                    fIntent?.let { intent ->
                        ArrowPreference(
                            title = stringResource(R.string.pin_open_fluid_cloud),
                            onClick = { runCatching { ctx.startActivity(intent) } },
                            cardListPosition = CardListPosition.Middle,
                        )
                    }
                    SwitchPreference(
                        checked = autoPin,
                        onCheckedChange = { v -> autoPin = v; live.setAutoPinPhoneSessions(v) },
                        title = stringResource(R.string.live_auto_pin),
                        summary = stringResource(R.string.live_auto_pin_summary),
                        cardListPosition = CardListPosition.Tail,
                    )
                }
            }
            item {
                GroupCard {
                    NotifyType.entries.forEachIndexed { i, type ->
                        SwitchPreference(
                            checked = type in prefs.enabled,
                            onCheckedChange = { v -> update { p -> p.copy(enabled = if (v) p.enabled + type else p.enabled - type) } },
                            title = stringResource(Notifier.channelName(type)),
                            cardListPosition = cardListPositionOf(i, NotifyType.entries.size),
                        )
                    }
                }
            }
            // Conversation notifications (§34): priority and per-conversation options live in the
            // system's own settings.
            item { SectionHeader(stringResource(R.string.conv_settings_title)) }
            item {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                GroupCard {
                    ArrowPreference(
                        title = stringResource(R.string.conv_conversation_settings),
                        summary = stringResource(R.string.conv_conversation_settings_summary),
                        onClick = {
                            runCatching {
                                ctx.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName),
                                )
                            }
                        },
                        cardListPosition = CardListPosition.Full,
                    )
                }
            }
            item { SectionHeader(stringResource(R.string.notif_quiet)) }
            item {
                GroupCard {
                    SwitchPreference(
                        checked = prefs.quietHoursEnabled,
                        onCheckedChange = { v -> update { it.copy(quietHoursEnabled = v) } },
                        // The section header already says "quiet hours": the switch says what it does,
                        // and the summary only promises silence while it is on.
                        title = stringResource(R.string.notif_quiet_switch),
                        summary = if (prefs.quietHoursEnabled) stringResource(R.string.notif_quiet_summary, hm(prefs.quietStartMin), hm(prefs.quietEndMin))
                        else stringResource(R.string.notif_quiet_off),
                        cardListPosition = CardListPosition.Head,
                    )
                    ArrowPreference(
                        title = stringResource(R.string.notif_quiet_start),
                        summary = hm(prefs.quietStartMin),
                        enabled = prefs.quietHoursEnabled,
                        onClick = { quietPick = QUIET_START },
                        cardListPosition = CardListPosition.Middle,
                    )
                    ArrowPreference(
                        title = stringResource(R.string.notif_quiet_end),
                        summary = hm(prefs.quietEndMin),
                        enabled = prefs.quietHoursEnabled,
                        onClick = { quietPick = QUIET_END },
                        cardListPosition = CardListPosition.Tail,
                    )
                }
            }
            // Mute by switching off, not by typing internal ids: known agents plus the projects of recent sessions.
            item { SectionHeader(stringResource(R.string.notif_muted_agents)) }
            item {
                val agents = (listOf("claude_code", "codex", "dsh", "agy", "opencode") + prefs.mutedAgents).distinct()
                GroupCard {
                    agents.forEachIndexed { i, a ->
                        SwitchPreference(
                            checked = a in prefs.mutedAgents,
                            onCheckedChange = { v -> update { p -> p.copy(mutedAgents = if (v) p.mutedAgents + a else p.mutedAgents - a) } },
                            title = io.github.tianli0.switchtether.ui.common.Formatters.agentLabel(a),
                            cardListPosition = cardListPositionOf(i, agents.size),
                        )
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.notif_muted_projects)) }
            item {
                val knownProjects = (projectsState as? io.github.tianli0.switchtether.ui.common.Loadable.Ready)?.value.orEmpty()
                val projects = (prefs.mutedProjects.toList() + knownProjects).distinct()
                GroupCard {
                    when {
                        projects.isNotEmpty() -> {
                            projects.forEachIndexed { i, proj ->
                                SwitchPreference(
                                    checked = proj in prefs.mutedProjects,
                                    onCheckedChange = { v -> update { p -> p.copy(mutedProjects = if (v) p.mutedProjects + proj else p.mutedProjects - proj) } },
                                    title = proj,
                                    cardListPosition = cardListPositionOf(i, projects.size),
                                )
                            }
                        }
                        !online && projectsState is io.github.tianli0.switchtether.ui.common.Loadable.Loading -> {
                            io.github.suqi8.coui.kmp.basic.BasicComponent(title = stringResource(R.string.notif_muted_projects_offline), cardListPosition = CardListPosition.Full)
                        }
                        projectsState is io.github.tianli0.switchtether.ui.common.Loadable.Loading -> {
                            io.github.suqi8.coui.kmp.basic.BasicComponent(title = stringResource(R.string.notif_muted_projects_loading), cardListPosition = CardListPosition.Full)
                        }
                        projectsState is io.github.tianli0.switchtether.ui.common.Loadable.Failed -> {
                            io.github.suqi8.coui.kmp.basic.BasicComponent(
                                title = stringResource(R.string.notif_muted_projects_failed),
                                endActions = {
                                    io.github.tianli0.coui17.patterns.SmallButton(stringResource(R.string.action_retry), { projectsRetry++ })
                                },
                                cardListPosition = CardListPosition.Full,
                            )
                        }
                        else -> {
                            io.github.suqi8.coui.kmp.basic.BasicComponent(title = stringResource(R.string.notif_muted_projects_empty), cardListPosition = CardListPosition.Full)
                        }
                    }
                }
            }
            item {
                GroupCard {
                    ArrowPreference(
                        title = stringResource(R.string.notif_system_settings),
                        cardListPosition = CardListPosition.Head,
                        onClick = {
                            runCatching {
                                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                            }
                        },
                    )
                    var unrestricted by remember { mutableStateOf(false) }
                    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                        unrestricted = context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
                        onPauseOrDispose { }
                    }
                    ArrowPreference(
                        title = stringResource(R.string.notif_battery),
                        summary = stringResource(if (unrestricted) R.string.notif_battery_unrestricted else R.string.notif_battery_restricted),
                        cardListPosition = CardListPosition.Tail,
                        onClick = { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } },
                    )
                }
            }
            item { Text(stringResource(R.string.notif_privacy), style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(horizontal = PageDefaults.TextGutter)) }
        }
    }
}

private fun hm(min: Int) = "%02d:%02d".format(min / 60, min % 60)

data class LicenseEntry(val name: String, val license: String, val note: String)

/** Mirrors THIRD_PARTY_LICENSES.md. */
val LICENSES = listOf(
    LicenseEntry("COUI17 (TIANLI0/COUI17, from Costben/coui17 @ 7135f75)", "Apache-2.0 (+ MPL-2.0 files in kit/**)", "Built from source (git submodule third_party/coui17). MPL-2.0 sources: https://github.com/TIANLI0/COUI17/tree/c78553dc7d17906f414728bb62894ba2ee43dbc3/coui-ui/src/commonMain/kotlin/io/github/suqi8/coui/kmp/kit and https://github.com/TIANLI0/COUI17/tree/c78553dc7d17906f414728bb62894ba2ee43dbc3/coui-ui/src/androidMain/kotlin/io/github/suqi8/coui/kmp/kit"),
    LicenseEntry("COUI (suqi8/coui), Miuix (compose-miuix-ui/miuix)", "Apache-2.0", "Upstream projects of coui17 (NOTICE)"),
    LicenseEntry("COUI-Kit (ItosEO/COUI-Kit)", "MPL-2.0", "Ported files keep their MPL-2.0 headers"),
    LicenseEntry("Jetpack Compose / Compose Multiplatform", "Apache-2.0", "Google LLC, JetBrains s.r.o."),
    LicenseEntry("AndroidX (activity, core, fragment, lifecycle, datastore, biometric, camera, work, dynamicanimation, navigationevent)", "Apache-2.0", "The Android Open Source Project"),
    LicenseEntry("Kotlin stdlib, kotlinx.coroutines, kotlinx.serialization, kotlinx.collections.immutable", "Apache-2.0", "JetBrains s.r.o."),
    LicenseEntry("OkHttp / Okio", "Apache-2.0", "Square, Inc."),
    LicenseEntry("ZXing-C++ (io.github.zxing-cpp:android)", "Apache-2.0", "ZXing-C++ authors"),
    LicenseEntry("Coil 3 (io.coil-kt.coil3)", "Apache-2.0", "Coil Contributors"),
    LicenseEntry("Telephoto (zoomable, zoomable-image-coil3, sub-sampling-image, flick)", "Apache-2.0", "Saket Narayan"),
    LicenseEntry("multiplatform-markdown-renderer, JetBrains Markdown", "Apache-2.0", "Mike Penz; JetBrains s.r.o."),
    LicenseEntry("Highlights (dev.snipme)", "Apache-2.0", "SnipMe"),
    LicenseEntry("Metro (dev.zacsweers.metro)", "Apache-2.0", "Zac Sweers"),
    LicenseEntry("Lottie for Android (airbnb/lottie-android)", "Apache-2.0", "Airbnb, Inc."),
    LicenseEntry("useAnimations (useAnimations/react-useanimations @ f7af6f5): clock, gitBranch, notification4", "MIT", "Copyright (c) useAnimations. Animated icons bundled as res/raw/lottie_*.json"),
    LicenseEntry("AndroidX Media3 ExoPlayer (video / audio preview)", "Apache-2.0", "The Android Open Source Project"),
    LicenseEntry("material-color-utilities (com.materialkolor)", "Apache-2.0", "Google LLC / Jordon de Hoog"),
    LicenseEntry("material3-window-size-class (JetBrains)", "Apache-2.0", "JetBrains s.r.o."),
    LicenseEntry("Phosphor Icons (com.adamglin:phosphor-icon 1.0.0)", "MIT", "Icons by Phosphor Icons (Helena Zhang, Tobias Fried); Compose port by Adam Glin"),
    LicenseEntry("LobeHub Icons (Claude and OpenAI marks, @lobehub/icons-static-svg 1.102.0)", "MIT", "Copyright (c) 2023 LobeHub. Claude is a trademark of Anthropic PBC, OpenAI a trademark of OpenAI; used only to identify the agent."),
)

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Page(title = stringResource(R.string.settings_licenses), onBack = onBack, immersive = true) {
        LazyColumn(state = rememberPageListState(), flingBehavior = io.github.tianli0.coui17.patterns.pageFlingBehavior(), modifier = Modifier.fillMaxSize().pageScroll(), contentPadding = pageListPadding()) {
            item { Text(stringResource(R.string.licenses_intro), style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(horizontal = PageDefaults.TextGutter, vertical = 12.dp)) }
            item {
                GroupCard {
                  androidx.compose.foundation.text.selection.SelectionContainer {
                   Column {
                    LICENSES.forEachIndexed { i, l ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            // The name gets the full width (a long licence label beside it squeezed
                            // "COUI17 (…)" into a four-line column); the licence is a quiet line under
                            // it, not link-blue — it is not a link.
                            Text(l.name, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                            Text(l.license, style = COUITheme.textStyles.footnote1, color = COUITheme.colorScheme.onSurfaceSecondary)
                            Text(l.note, style = COUITheme.textStyles.footnote2, color = COUITheme.colorScheme.onSurfaceVariantSummary)
                        }
                        if (i < LICENSES.lastIndex) io.github.suqi8.coui.kmp.basic.HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                   }
                  }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private const val QUIET_START = 1
private const val QUIET_END = 2

/**
 * The quiet-hours time in a COUI half-screen panel with the COUI wheel picker (hours and minutes,
 * 12/24 h as the phone is set). The platform TimePickerDialog it replaces was the one teal,
 * square-cornered dialog in the app.
 */
@Composable
private fun QuietTimeSheet(title: String?, minutes: Int?, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    var value by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(minutes ?: 0) }
    androidx.compose.runtime.LaunchedEffect(minutes) {
        minutes?.let { value = it }
    }
    val shownTitle = io.github.tianli0.switchtether.ui.common.rememberLast(title)
    io.github.tianli0.coui17.patterns.PanelSheet(
        show = minutes != null,
        title = shownTitle,
        onDismissRequest = onDismiss,
        confirm = io.github.tianli0.coui17.patterns.SheetConfirm(
            text = stringResource(R.string.action_done),
            enabled = minutes != null,
            onClick = { onPick(value) },
        ),
    ) {
        Box(Modifier.fillMaxWidth().padding(bottom = 24.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            io.github.suqi8.coui.kmp.basic.TimePicker(
                value = io.github.suqi8.coui.kmp.basic.TimeValue(value / 60, value % 60),
                onValueChange = { value = it.hour * 60 + it.minute },
                is24Hour = android.text.format.DateFormat.is24HourFormat(context),
                amLabel = stringResource(R.string.time_am),
                pmLabel = stringResource(R.string.time_pm),
            )
        }
    }
}

/** Where the phone's pairing key lives, in words (the Keystore reports strongbox / tee / software). */
@Composable
private fun keyStorageLabel(level: String): String = when (level) {
    "strongbox" -> stringResource(R.string.key_storage_strongbox)
    "tee" -> stringResource(R.string.key_storage_tee)
    "software" -> stringResource(R.string.key_storage_software)
    "missing" -> stringResource(R.string.key_storage_missing)
    else -> stringResource(R.string.key_storage_unknown)
}

/** The computer's OS as people write it (the server reports `windows`, `macos`, `linux`). */
private fun platformLabel(p: String): String = when (p.lowercase()) {
    "windows" -> "Windows"
    "macos", "darwin" -> "macOS"
    "linux" -> "Linux"
    else -> p
}
