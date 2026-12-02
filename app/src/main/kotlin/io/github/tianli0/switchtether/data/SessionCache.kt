package io.github.tianli0.switchtether.data

import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.FsEntry
import io.github.tianli0.switchtether.remote.protocol.ModelOptions
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.QuotaView
import io.github.tianli0.switchtether.remote.protocol.SessionSummary
import io.github.tianli0.switchtether.remote.protocol.ShellInfo
import io.github.tianli0.switchtether.remote.protocol.TerminalInfo
import io.github.tianli0.switchtether.remote.protocol.UsageSummary
import io.github.tianli0.switchtether.security.BlobCipher
import java.io.File
import kotlinx.serialization.Serializable

/** The last session list seen from one computer and when it was read from it. */
data class ListSnapshot(val items: List<SessionSummary>, val savedAtMs: Long)

/** The newest events of one conversation as last seen, and whether older ones exist on the computer. */
data class EventsSnapshot(val events: List<AgentEvent>, val hasMoreBefore: Boolean, val savedAtMs: Long)

/** Display information only. Remote capabilities and open approvals are fetched live. */
@Serializable
data class ConversationPresentation(
    val summary: SessionSummary,
    val savedAtMs: Long,
    val permissionMode: String? = null,
    val modelOptions: ModelOptions? = null,
)

/** One persisted usage summary entry keyed by (fromSec, app). */
@Serializable
data class StoredSummaryEntry(
    val fromSec: Long,
    val app: String? = null,
    val toSec: Long = 0L,
    val summary: UsageSummary,
)

/** Last-known quotas and usage summaries seen from one computer. */
data class ManagementSnapshot(
    val quotas: Map<String, QuotaView>,
    val summaries: List<StoredSummaryEntry>,
    val savedAtMs: Long,
)

/**
 * The Workspace tab as last seen from one computer: its terminals and shells, the shared folders
 * and the repository last opened. Painted at once when the tab opens (also after a restart and
 * while the computer is away); the live reads replace it.
 */
data class WorkspaceSnapshot(
    val terminals: List<TerminalInfo> = emptyList(),
    val shells: List<ShellInfo> = emptyList(),
    val roots: List<FsEntry> = emptyList(),
    val repo: String? = null,
    val savedAtMs: Long = 0L,
)

/**
 * Offline snapshot of what the phone last saw from a paired computer, shown while the computer is
 * asleep / unreachable and before the first connection of a fresh start ("离线快照 · 10:42"). The
 * computer stays the source of truth: the first successful load replaces everything here.
 *
 * Everything persisted to disk is sealed with [cipher] (a non-exportable Android Keystore AES-GCM
 * key) and bound to the computer's id via AAD. Without a cipher nothing is written to disk:
 * - **Session list metadata**: `filesDir/session-cache/<server>/sessions.bin`
 * - **Conversation events**: `filesDir/session-cache/<server>/events/<session>.bin` (bounded by
 *   [maxConversations], [maxEventsPerConversation], and [maxBytes], LRU evicted from memory + disk)
 * - **Quota & usage summaries**: `filesDir/session-cache/<server>/management.bin`
 * - **Workspace hub** (terminals, shells, shared folders, last repository):
 *   `filesDir/session-cache/<server>/workspace.bin`
 *
 * Everything is keyed by the computer's server id, so two computers never mix. [clear] (unpair,
 * revoke, "clear caches") drops memory, deletes the files and destroys the key. Earlier versions
 * wrote plain-text `.json` files; those are deleted on first use.
 */
class SessionCache(
    private val dir: File,
    private val cipher: BlobCipher?,
    private val maxConversations: Int = 40,
    private val maxEventsPerConversation: Int = MAX_EVENTS,
    private val maxBytes: Long = MAX_BYTES,
    private val maxListItems: Int = 200,
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Serializable
    private data class StoredList(val savedAtMs: Long, val items: List<SessionSummary>)

    @Serializable
    private data class StoredEvents(
        val savedAtMs: Long,
        val hasMoreBefore: Boolean,
        val events: List<AgentEvent>,
    )

    @Serializable
    private data class StoredManagement(
        val savedAtMs: Long,
        val quotas: Map<String, QuotaView> = emptyMap(),
        val summaries: List<StoredSummaryEntry> = emptyList(),
    )

    @Serializable
    private data class StoredWorkspace(
        val savedAtMs: Long,
        val terminals: List<TerminalInfo> = emptyList(),
        val shells: List<ShellInfo> = emptyList(),
        val roots: List<FsEntry> = emptyList(),
        val repo: String? = null,
    )

    private data class Key(val serverId: String, val sessionId: String)

    private class Entry(val snapshot: EventsSnapshot, val bytes: Long)

    private val lock = Any()
    private var legacyChecked = false
    private val lists = HashMap<String, ListSnapshot>()
    private val presentations = HashMap<String, List<ConversationPresentation>>()
    private val managementMap = HashMap<String, ManagementSnapshot>()
    private val workspaceMap = HashMap<String, WorkspaceSnapshot>()

    /** Access-ordered: iteration starts at the least recently used conversation. */
    private val conversations = LinkedHashMap<Key, Entry>(16, 0.75f, true)
    private var totalBytes = 0L

    private fun serverDir(serverId: String) = File(dir, safe(serverId))
    private fun listFile(serverId: String) = File(serverDir(serverId), "sessions.bin")
    private fun presentationFile(serverId: String) = File(serverDir(serverId), "conversation-display.bin")
    private fun presentationAad(serverId: String) = "switchtether-conversation-display:v1:$serverId".toByteArray(Charsets.UTF_8)
    private fun eventsDir(serverId: String) = File(serverDir(serverId), "events")
    private fun eventFile(serverId: String, sessionId: String) = File(eventsDir(serverId), safe(sessionId) + ".bin")
    private fun managementFile(serverId: String) = File(serverDir(serverId), "management.bin")
    private fun workspaceFile(serverId: String) = File(serverDir(serverId), "workspace.bin")
    private fun workspaceAad(serverId: String) = "switchtether-workspace:v1:$serverId".toByteArray(Charsets.UTF_8)

    private fun listAad(serverId: String) = "switchtether-session-list:v1:$serverId".toByteArray(Charsets.UTF_8)
    private fun eventsAad(serverId: String, sessionId: String) =
        "switchtether-session-events:v1:$serverId:$sessionId".toByteArray(Charsets.UTF_8)
    private fun managementAad(serverId: String) =
        "switchtether-management:v1:$serverId".toByteArray(Charsets.UTF_8)

    fun loadList(serverId: String): ListSnapshot? = synchronized(lock) {
        dropLegacy()
        lists[serverId]?.let { return it }
        val c = cipher ?: return null
        val snap = runCatching {
            val sealed = listFile(serverId).takeIf { it.isFile }?.readBytes() ?: return null
            val plain = c.open(sealed, listAad(serverId)) ?: return null
            ProtocolJson.decodeFromString(StoredList.serializer(), plain.toString(Charsets.UTF_8))
        }.getOrNull()?.let { ListSnapshot(it.items, it.savedAtMs) }
        snap?.also { lists[serverId] = it }
    }

    /**
     * The list kept in memory for [serverId] (saved or loaded earlier in this process), without
     * touching the disk: cheap enough for a screen's first frame on the main thread.
     */
    fun peekList(serverId: String): ListSnapshot? = synchronized(lock) { lists[serverId] }

    private fun loadPresentations(serverId: String): List<ConversationPresentation> =
        presentations.getOrPut(serverId) {
            runCatching {
                val bytes = cipher?.open(presentationFile(serverId).readBytes(), presentationAad(serverId))
                bytes?.let { ProtocolJson.decodeFromString<List<ConversationPresentation>>(it.toString(Charsets.UTF_8)) }
            }.getOrNull().orEmpty()
        }

    fun loadPresentation(serverId: String, id: String): ConversationPresentation? = synchronized(lock) {
        loadPresentations(serverId).firstOrNull { it.summary.id == id }
    }

    fun savePresentation(
        serverId: String,
        id: String,
        update: (ConversationPresentation?) -> ConversationPresentation?,
    ) = synchronized(lock) {
        val previous = loadPresentations(serverId)
        val current = update(previous.firstOrNull { it.summary.id == id }) ?: return@synchronized
        var keep = (listOf(current.copy(savedAtMs = now())) + previous.filter { it.summary.id != id }).take(maxConversations)
        var encoded = ProtocolJson.encodeToString(keep)
        while (encoded.length > MAX_LIST_BYTES && keep.isNotEmpty()) {
            keep = if (keep.size > 1) keep.dropLast(1) else keep.filter { it.modelOptions != null }.map { it.copy(modelOptions = null) }
            encoded = ProtocolJson.encodeToString(keep)
        }
        presentations[serverId] = keep
        val c = cipher ?: return@synchronized
        runCatching {
            val file = presentationFile(serverId)
            val sealed = c.seal(encoded.toByteArray(Charsets.UTF_8), presentationAad(serverId))
            if (sealed != null) write(file, sealed) else file.delete()
        }
        Unit
    }

    fun saveList(serverId: String, items: List<SessionSummary>) = synchronized(lock) {
        dropLegacy()
        val savedAtMs = now()
        var keep = items.take(maxListItems)
        var encoded = ProtocolJson.encodeToString(StoredList.serializer(), StoredList(savedAtMs, keep))
        // A list too large for the budget keeps its newest rows (the desktop sends them first).
        while (encoded.length > MAX_LIST_BYTES && keep.isNotEmpty()) {
            keep = keep.take(keep.size * 3 / 4)
            encoded = ProtocolJson.encodeToString(StoredList.serializer(), StoredList(savedAtMs, keep))
        }
        val snap = ListSnapshot(keep, savedAtMs)
        lists[serverId] = snap
        val c = cipher ?: return@synchronized
        runCatching {
            val sealed = c.seal(encoded.toByteArray(Charsets.UTF_8), listAad(serverId))
            if (sealed != null) write(listFile(serverId), sealed) else listFile(serverId).delete()
        }
        Unit
    }

    /** Newest events of a conversation as last seen (memory first, then encrypted disk snapshot). */
    fun loadEvents(serverId: String, sessionId: String): EventsSnapshot? = synchronized(lock) {
        dropLegacy()
        val key = Key(serverId, sessionId)
        conversations[key]?.let { return it.snapshot }
        val c = cipher ?: return null
        val file = eventFile(serverId, sessionId).takeIf { it.isFile } ?: return null
        val stored = runCatching {
            val sealed = file.readBytes()
            val plain = c.open(sealed, eventsAad(serverId, sessionId)) ?: return null
            ProtocolJson.decodeFromString(StoredEvents.serializer(), plain.toString(Charsets.UTF_8))
        }.getOrNull() ?: return null
        val snap = EventsSnapshot(stored.events, stored.hasMoreBefore, stored.savedAtMs)
        val bytes = file.length().coerceAtLeast(1L)
        conversations[key] = Entry(snap, bytes)
        totalBytes += bytes
        evict(deleteDisk = false)
        snap
    }

    fun saveEvents(serverId: String, sessionId: String, events: List<AgentEvent>, hasMoreBefore: Boolean) {
        val toPersist: Pair<String, Long>? = synchronized(lock) {
            dropLegacy()
            val key = Key(serverId, sessionId)
            conversations.remove(key)?.let { totalBytes -= it.bytes }
            if (events.isEmpty() || maxConversations <= 0) {
                eventFile(serverId, sessionId).delete()
                return@synchronized null
            }
            // The newest page is enough to show where the conversation stands.
            var keep = events.sortedBy { it.seq }.takeLast(maxEventsPerConversation)
            val sizes = keep.map { sizeOf(it) }.toMutableList()
            var bytes = sizes.sum()
            // One conversation alone may not take more than the whole budget: its oldest events go.
            var dropped = 0
            while (bytes > maxBytes && dropped < keep.size) bytes -= sizes[dropped++]
            if (dropped > 0) keep = keep.drop(dropped)
            if (keep.isEmpty()) {
                eventFile(serverId, sessionId).delete()
                return@synchronized null
            }
            val more = hasMoreBefore || keep.size < events.size
            val savedAtMs = now()
            conversations[key] = Entry(EventsSnapshot(keep, more, savedAtMs), bytes)
            totalBytes += bytes
            evict(deleteDisk = true)
            val encoded = runCatching {
                ProtocolJson.encodeToString(StoredEvents.serializer(), StoredEvents(savedAtMs, more, keep))
            }.getOrNull()
            encoded?.let { it to bytes }
        }
        val (encoded, _) = toPersist ?: return
        val c = cipher ?: return
        synchronized(lock) {
            runCatching {
                val f = eventFile(serverId, sessionId)
                val sealed = c.seal(encoded.toByteArray(Charsets.UTF_8), eventsAad(serverId, sessionId))
                if (sealed != null) {
                    write(f, sealed)
                    pruneDiskEvents(serverId)
                } else {
                    f.delete()
                }
            }
        }
    }

    /** Last-known quotas and usage summaries for [serverId] (memory first, then encrypted disk). */
    fun loadManagement(serverId: String): ManagementSnapshot? = synchronized(lock) {
        dropLegacy()
        managementMap[serverId]?.let { return it }
        val c = cipher ?: return null
        val snap = runCatching {
            val sealed = managementFile(serverId).takeIf { it.isFile }?.readBytes() ?: return null
            val plain = c.open(sealed, managementAad(serverId)) ?: return null
            ProtocolJson.decodeFromString(StoredManagement.serializer(), plain.toString(Charsets.UTF_8))
        }.getOrNull()?.let { ManagementSnapshot(it.quotas, it.summaries, it.savedAtMs) }
        snap?.also { managementMap[serverId] = it }
    }

    /** Persists last-known quotas and usage summaries for [serverId] (sealed with Keystore key). */
    fun saveManagement(
        serverId: String,
        quotas: Map<String, QuotaView>,
        summaries: List<StoredSummaryEntry>,
    ) = synchronized(lock) {
        dropLegacy()
        val savedAtMs = now()
        val snap = ManagementSnapshot(quotas, summaries, savedAtMs)
        managementMap[serverId] = snap
        val c = cipher ?: return@synchronized
        runCatching {
            val encoded = ProtocolJson.encodeToString(
                StoredManagement.serializer(),
                StoredManagement(savedAtMs, quotas, summaries),
            )
            val sealed = c.seal(encoded.toByteArray(Charsets.UTF_8), managementAad(serverId))
            if (sealed != null) write(managementFile(serverId), sealed) else managementFile(serverId).delete()
        }
        Unit
    }

    /** Last-known Workspace hub of [serverId] (memory first, then encrypted disk). */
    fun loadWorkspace(serverId: String): WorkspaceSnapshot? = synchronized(lock) {
        dropLegacy()
        workspaceMap[serverId]?.let { return it }
        val c = cipher ?: return null
        val snap = runCatching {
            val sealed = workspaceFile(serverId).takeIf { it.isFile }?.readBytes() ?: return null
            val plain = c.open(sealed, workspaceAad(serverId)) ?: return null
            ProtocolJson.decodeFromString(StoredWorkspace.serializer(), plain.toString(Charsets.UTF_8))
        }.getOrNull()?.let { WorkspaceSnapshot(it.terminals, it.shells, it.roots, it.repo, it.savedAtMs) }
        snap?.also { workspaceMap[serverId] = it }
    }

    /** Changes part of the Workspace hub of [serverId] ([change] gets the last one, or an empty one). */
    fun updateWorkspace(serverId: String, change: (WorkspaceSnapshot) -> WorkspaceSnapshot) = synchronized(lock) {
        val before = loadWorkspace(serverId) ?: WorkspaceSnapshot()
        val snap = change(before).copy(savedAtMs = now())
        if (snap.copy(savedAtMs = before.savedAtMs) == before) return@synchronized
        workspaceMap[serverId] = snap
        val c = cipher ?: return@synchronized
        runCatching {
            val encoded = ProtocolJson.encodeToString(
                StoredWorkspace.serializer(),
                StoredWorkspace(snap.savedAtMs, snap.terminals, snap.shells, snap.roots, snap.repo),
            )
            val sealed = c.seal(encoded.toByteArray(Charsets.UTF_8), workspaceAad(serverId))
            if (sealed != null) write(workspaceFile(serverId), sealed) else workspaceFile(serverId).delete()
        }
        Unit
    }

    /** Drops everything kept for one computer (it was replaced by another pairing). */
    fun forget(serverId: String) = synchronized(lock) {
        lists.remove(serverId)
        presentations.remove(serverId)
        managementMap.remove(serverId)
        workspaceMap.remove(serverId)
        val it = conversations.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key.serverId == serverId) {
                totalBytes -= e.value.bytes
                it.remove()
            }
        }
        serverDir(serverId).deleteRecursively()
        Unit
    }

    /** Unpair / revoke / "clear caches": memory, files and the key. */
    fun clear() = synchronized(lock) {
        lists.clear()
        presentations.clear()
        managementMap.clear()
        workspaceMap.clear()
        conversations.clear()
        totalBytes = 0
        dir.deleteRecursively()
        cipher?.destroy()
        Unit
    }

    /** Conversations kept in memory right now (tests). */
    internal fun conversationCount(): Int = synchronized(lock) { conversations.size }

    internal fun bytesInMemory(): Long = synchronized(lock) { totalBytes }

    private fun evict(deleteDisk: Boolean) {
        val it = conversations.entries.iterator()
        while ((conversations.size > maxConversations || totalBytes > maxBytes) && it.hasNext()) {
            val e = it.next()
            totalBytes -= e.value.bytes
            if (deleteDisk) {
                runCatching { eventFile(e.key.serverId, e.key.sessionId).delete() }
            }
            it.remove()
        }
    }

    /** Keeps encrypted event files on disk within [maxConversations] and [maxBytes] (oldest first). */
    private fun pruneDiskEvents(serverId: String) {
        val files = eventsDir(serverId).listFiles { f -> f.isFile && f.name.endsWith(".bin") }?.toMutableList() ?: return
        var diskBytes = files.sumOf { it.length() }
        if (files.size <= maxConversations && diskBytes <= maxBytes) return
        files.sortBy { it.lastModified() }
        var remaining = files.size
        for (f in files) {
            if (remaining <= maxConversations && diskBytes <= maxBytes) break
            diskBytes -= f.length()
            remaining -= 1
            f.delete()
        }
    }

    /** Plain-text files of earlier versions (`sessions.json`, legacy `.json` under `events/`): remove if present. */
    private fun dropLegacy() {
        if (legacyChecked) return
        legacyChecked = true
        dir.listFiles()?.filter { it.isDirectory }?.forEach { server ->
            File(server, "sessions.json").delete()
            File(server, "events").listFiles { f -> f.isFile && f.name.endsWith(".json") }?.forEach { it.delete() }
        }
    }

    private fun sizeOf(e: AgentEvent): Long = runCatching { ProtocolJson.encodeToString(AgentEvent.serializer(), e).length.toLong() }.getOrDefault(1024L)

    private fun write(f: File, bytes: ByteArray) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    companion object {
        const val MAX_EVENTS = 300

        /** All conversations together (JSON characters). */
        const val MAX_BYTES = 8L * 1024 * 1024

        /** The persisted list (JSON characters, before sealing). */
        const val MAX_LIST_BYTES = 512 * 1024

        /** File-name safe form of an id (ids contain `:`). */
        internal fun safe(id: String): String =
            id.map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }.joinToString("").take(120) +
                "_" + Integer.toHexString(id.hashCode())
    }
}
