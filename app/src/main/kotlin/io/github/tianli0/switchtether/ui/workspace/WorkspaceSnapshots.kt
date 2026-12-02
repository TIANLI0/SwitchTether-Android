package io.github.tianli0.switchtether.ui.workspace

import io.github.tianli0.switchtether.data.SessionCache
import io.github.tianli0.switchtether.data.WorkspaceSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Workspace tab's last-known state on the phone (terminals, shells, shared folders, last
 * repository), so the tab opens on what was there instead of empty rows that fill in a moment
 * later — also after a restart and while the computer is away. The live reads always follow and
 * replace it.
 */
interface WorkspaceSnapshots {
    suspend fun load(): WorkspaceSnapshot?

    /** Records a change (in the background; never blocks the caller). */
    fun update(change: (WorkspaceSnapshot) -> WorkspaceSnapshot)
}

/** [WorkspaceSnapshots] in the sealed offline cache of the paired computer ([SessionCache]). */
class CachedWorkspaceSnapshots(
    private val cache: SessionCache,
    private val scope: CoroutineScope,
    private val serverId: suspend () -> String?,
) : WorkspaceSnapshots {
    override suspend fun load(): WorkspaceSnapshot? = withContext(Dispatchers.IO) {
        serverId()?.let(cache::loadWorkspace)
    }

    override fun update(change: (WorkspaceSnapshot) -> WorkspaceSnapshot) {
        scope.launch(Dispatchers.IO) {
            val id = serverId() ?: return@launch
            runCatching { cache.updateWorkspace(id, change) }
        }
    }
}
