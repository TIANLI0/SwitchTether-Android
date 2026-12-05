package io.github.tianli0.switchtether.ui.files

import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.coui17.patterns.SmallButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.preference.CheckboxLocation
import io.github.suqi8.coui.kmp.preference.CheckboxPreference
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.files.DownloadRecord
import io.github.tianli0.switchtether.files.FileCache
import io.github.tianli0.switchtether.files.FileStore
import io.github.tianli0.switchtether.files.FileTypes
import io.github.tianli0.switchtether.ui.appContainer
import io.github.tianli0.coui17.patterns.GlassMenu
import io.github.tianli0.coui17.patterns.MenuEntry
import io.github.tianli0.switchtether.ui.common.ConfirmDialog
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.switchtether.ui.common.Page
import io.github.tianli0.coui17.patterns.ToolbarIcon
import io.github.tianli0.coui17.patterns.pageListPadding
import io.github.tianli0.coui17.patterns.pageScroll
import io.github.tianli0.switchtether.ui.common.rememberPageListState
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.tianli0.switchtether.ui.theme.DevType
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlinx.coroutines.launch

private sealed interface PendingDelete {
    data class Some(val ids: Set<String>) : PendingDelete
    data object All : PendingDelete
}

/**
 * "Downloads & storage": the one place that manages what the app keeps on this phone — the files the user
 * downloaded (Downloads/SwitchTether) and the temporary preview cache — with clear wording for the difference.
 */
@Composable
fun DownloadsScreen(onBack: () -> Unit) {
    val store = appContainer().fileStore
    val context = androidx.compose.ui.platform.LocalContext.current
    val noApp = stringResource(R.string.viewer_no_app)
    val scope = rememberCoroutineScope()
    val items by store.downloads.collectAsStateWithLifecycle()
    val cacheBytes by store.cacheBytes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { store.refresh() }

    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var viewing by remember { mutableStateOf<DownloadRecord?>(null) }
    // A recently previewed copy opened from the cache list.
    var viewingCached by remember { mutableStateOf<FileCache.Cached?>(null) }
    var cached by remember { mutableStateOf<List<FileCache.Cached>>(emptyList()) }
    LaunchedEffect(cacheBytes) { cached = store.cachedFiles() }
    val savedTo = stringResource(R.string.viewer_saved_to, FileStore.DOWNLOAD_FOLDER)
    val keepCached: (FileCache.Cached) -> Unit = { c ->
        scope.launch {
            val msg = runCatching { store.saveCached(c) }.fold({ savedTo }, { it.message ?: noApp })
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    var pending by remember { mutableStateOf<PendingDelete?>(null) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    val stopSelecting = { selecting = false; selected = emptySet() }
    val back = io.github.tianli0.switchtether.ui.common.rememberPredictiveBack(enabled = viewing != null || viewingCached != null || selecting) {
        when {
            viewing != null -> viewing = null
            viewingCached != null -> viewingCached = null
            else -> stopSelecting()
        }
    }
    // A record that vanished (deleted here or elsewhere) closes its viewer.
    LaunchedEffect(items) {
        if (viewing != null && items.none { it.id == viewing?.id }) viewing = null
        selected = selected.intersect(items.map { it.id }.toSet())
    }

    viewing?.let { r ->
        val local = remember(r) { store.asLocal(r) }
        PreviewSurface {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().then(back)) {
                LocalFileViewer(local, subtitle = listOf(Formatters.bytes(r.size), stringResource(R.string.viewer_saved_copy)).joinToString(" · "), onBack = { viewing = null })
            }
        }
        return
    }
    viewingCached?.let { c ->
        val local = remember(c) { store.asLocal(c) }
        PreviewSurface {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().then(back)) {
            LocalFileViewer(
                local,
                subtitle = listOfNotNull(c.source?.let(::previewFolder), Formatters.bytes(c.size), stringResource(R.string.viewer_temp_copy)).joinToString(" · "),
                onBack = { viewingCached = null },
                onSave = { keepCached(c) },
            )
            }
        }
        return
    }

    Page(
        title = stringResource(R.string.downloads_title),
        onBack = if (selecting) stopSelecting else onBack,
        large = false,
        immersive = true,
        actions = {
            if (items.isNotEmpty()) {
                // A text action of the title bar, as in ColorOS list pages ("选择" / "完成").
                LinkButton(
                    text = stringResource(if (selecting) R.string.downloads_done else R.string.downloads_select),
                    onClick = { selecting = !selecting; selected = emptySet() },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        },
    ) {
        LazyColumn(state = rememberPageListState(), flingBehavior = io.github.tianli0.coui17.patterns.pageFlingBehavior(), modifier = Modifier.fillMaxSize().pageScroll(), contentPadding = pageListPadding(top = 4.dp)) {
            // Keyed sections: deleting downloads lets what is below the list glide up, and the
            // lines of the list fade when the last file goes.
            item(key = "saved-h") { SmallTitle(stringResource(R.string.downloads_section_saved)) }
            if (items.isEmpty()) {
                item(key = "empty") { Text(stringResource(R.string.downloads_empty), style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.animateItem().padding(horizontal = PageDefaults.TextGutter, vertical = 12.dp)) }
            } else {
                item(key = "total") {
                    Text(
                        pluralStringResource(R.plurals.downloads_total, items.size, items.size, Formatters.bytes(items.sumOf { it.size })),
                        style = DevType.label, color = LocalDevColors.current.gutter, modifier = Modifier.animateItem().padding(horizontal = 16.dp).padding(bottom = 6.dp),
                    )
                }
                item(key = "files") {
                    GroupCard(Modifier.animateItem()) {
                        items.forEachIndexed { i, r ->
                            val summary = listOf(Formatters.bytes(r.size), Formatters.dateTime(r.savedAtMs)).joinToString(" · ")
                            val position = cardListPositionOf(i, items.size)
                            androidx.compose.runtime.key(r.id) {
                                if (selecting) {
                                    CheckboxPreference(
                                        title = r.name,
                                        summary = summary,
                                        checked = r.id in selected,
                                        onCheckedChange = { checked -> selected = if (checked) selected + r.id else selected - r.id },
                                        checkboxLocation = CheckboxLocation.Start,
                                        cardListPosition = position,
                                    )
                                } else {
                                    BasicComponent(
                                        title = r.name,
                                        summary = summary,
                                        startAction = { DownloadFileIcon(r.name) },
                                        endActions = {
                                            DownloadActions(r.name, listOf(
                                                MenuEntry(stringResource(R.string.downloads_open), icon = AppIcons.File) { viewing = r },
                                                MenuEntry(stringResource(R.string.viewer_open_with), icon = AppIcons.OpenWith) {
                                                    startSafely(context, store.viewIntent(store.asLocal(r)), noApp)
                                                },
                                                MenuEntry(stringResource(R.string.viewer_share), icon = AppIcons.Share) {
                                                    startSafely(context, store.shareIntent(store.asLocal(r)), noApp)
                                                },
                                                MenuEntry(stringResource(R.string.downloads_delete), danger = true, icon = AppIcons.Delete, dividerBefore = true) {
                                                    pending = PendingDelete.Some(setOf(r.id))
                                                },
                                            ))
                                        },
                                        onClick = { viewing = r },
                                        cardListPosition = position,
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "actions") {
                    Box(Modifier.animateItem()) {
                        if (selecting) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                SmallButton(
                                    text = stringResource(R.string.downloads_select_all),
                                    onClick = { selected = if (selected.size == items.size) emptySet() else items.map { it.id }.toSet() },
                                )
                                SmallButton(
                                    text = stringResource(R.string.downloads_delete_selected, selected.size),
                                    enabled = selected.isNotEmpty(),
                                    tone = ActionTone.Danger,
                                    onClick = { pending = PendingDelete.Some(selected) },
                                )
                            }
                        } else {
                            LinkButton(stringResource(R.string.downloads_delete_all), { pending = PendingDelete.All }, modifier = Modifier.padding(horizontal = 14.dp), color = LocalDevColors.current.danger)
                        }
                    }
                }
            }
            item(key = "cache-h") { SmallTitle(stringResource(R.string.downloads_section_cache), Modifier.animateItem()) }
            item(key = "cache") {
                GroupCard(Modifier.animateItem()) {
                    BasicComponent(
                        title = stringResource(R.string.downloads_cache_title),
                        summary = stringResource(R.string.downloads_cache_summary, Formatters.bytes(cacheBytes), Formatters.bytes(FileCache.DEFAULT_MAX_BYTES)),
                        endActions = { SmallButton(stringResource(R.string.downloads_cache_clear), { confirmClearCache = true }, enabled = cacheBytes > 0) },
                    )
                }
            }
            if (cached.isNotEmpty()) {
                item(key = "recent-h") { SmallTitle(stringResource(R.string.downloads_recent), Modifier.animateItem()) }
                item(key = "recent") {
                    val shown = cached.take(RECENT_LIMIT)
                    GroupCard(Modifier.animateItem()) {
                        shown.forEachIndexed { i, c ->
                            androidx.compose.runtime.key(c.key) { BasicComponent(
                                title = c.name,
                                summary = listOfNotNull(c.source?.let(::previewFolder), Formatters.bytes(c.size), io.github.tianli0.switchtether.ui.common.relativeTime(c.lastUsedMs)).joinToString(" · "),
                                startAction = { DownloadFileIcon(c.name) },
                                endActions = {
                                    DownloadActions(c.name, listOf(
                                        MenuEntry(stringResource(R.string.downloads_open), icon = AppIcons.File) { viewingCached = c },
                                        MenuEntry(stringResource(R.string.viewer_open_with), icon = AppIcons.OpenWith) {
                                            startSafely(context, store.viewIntent(store.asLocal(c)), noApp)
                                        },
                                        MenuEntry(stringResource(R.string.viewer_share), icon = AppIcons.Share) {
                                            startSafely(context, store.shareIntent(store.asLocal(c)), noApp)
                                        },
                                        MenuEntry(stringResource(R.string.downloads_keep), icon = AppIcons.Download) { keepCached(c) },
                                        MenuEntry(stringResource(R.string.downloads_remove_cached), danger = true, icon = AppIcons.Delete, dividerBefore = true) {
                                            scope.launch { store.removeCached(c.key) }
                                        },
                                    ))
                                },
                                onClick = { viewingCached = c },
                                cardListPosition = cardListPositionOf(i, shown.size),
                            ) }
                        }
                    }
                }
            }
            notice?.let { n -> item(key = "notice") { Text(n, style = COUITheme.textStyles.footnote1, color = LocalDevColors.current.warn, modifier = Modifier.animateItem().padding(horizontal = PageDefaults.TextGutter, vertical = 12.dp)) } }
        }
    }

    val p = pending
    ConfirmDialog(
        show = p != null,
        title = stringResource(R.string.downloads_delete_confirm_title),
        message = when (p) {
            is PendingDelete.Some -> pluralStringResource(R.plurals.downloads_delete_confirm, p.ids.size, p.ids.size)
            PendingDelete.All -> stringResource(R.string.downloads_delete_all_confirm, items.size)
            null -> ""
        },
        confirmText = stringResource(R.string.downloads_delete),
        onConfirm = {
            val req = p
            pending = null
            scope.launch {
                val failed = when (req) {
                    is PendingDelete.Some -> store.delete(req.ids)
                    PendingDelete.All -> store.deleteAllDownloads()
                    null -> 0
                }
                selecting = false
                selected = emptySet()
                notice = if (failed > 0) context.resources.getQuantityString(R.plurals.downloads_delete_failed, failed, failed) else null
            }
        },
        onDismiss = { pending = null },
        destructive = true,
    )
    ConfirmDialog(
        show = confirmClearCache,
        title = stringResource(R.string.downloads_cache_clear),
        message = stringResource(R.string.downloads_cache_clear_confirm),
        confirmText = stringResource(R.string.downloads_cache_clear),
        onConfirm = { confirmClearCache = false; scope.launch { store.clearCache() } },
        onDismiss = { confirmClearCache = false },
        destructive = true,
    )
}

@Composable
private fun DownloadActions(name: String, entries: List<MenuEntry>) {
    var open by remember { mutableStateOf(false) }
    Box {
        ToolbarIcon(AppIcons.More, stringResource(R.string.files_actions, name), { open = true })
        GlassMenu(show = open, entries = entries, onDismiss = { open = false }, headerText = name)
    }
}

@Composable
private fun DownloadFileIcon(name: String) {
    Icon(
        fileIconVector(FileTypes.iconOf(name, isDir = false)),
        contentDescription = null,
        tint = COUITheme.colorScheme.onSurfaceSecondary,
        modifier = Modifier.size(20.dp),
    )
}

/** How many recently previewed copies the storage page lists (the cache keeps more, up to its size cap). */
private const val RECENT_LIMIT = 20

/** A full-page preview inside the storage page: the page colour under the system bars, the viewer between them. */
@Composable
private fun PreviewSurface(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(io.github.tianli0.coui17.patterns.pageContainerColor())
            .statusBarsPadding().navigationBarsPadding(),
    ) { content() }
}
