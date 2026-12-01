package io.github.tianli0.switchtether.link

import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.remote.events.StreamFrame
import io.github.tianli0.switchtether.remote.protocol.Hello
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.StatusView
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

@Serializable
internal enum class LinkConnectionPhase { UNPAIRED, CONNECTING, ONLINE, OFFLINE, REVOKED, INCOMPATIBLE }

/** Only connection metadata crosses Binder. The UI reads its pairing and keys from local stores. */
@Serializable
internal data class LinkConnectionStatus(
    val phase: LinkConnectionPhase = LinkConnectionPhase.UNPAIRED,
    val deviceId: String? = null,
    val host: String? = null,
    val port: Int? = null,
    val status: StatusView? = null,
    val attempt: Int = 0,
    val reason: String? = null,
    val retryAtMs: Long? = null,
    val desktopName: String? = null,
    val compatibility: Hello.Compatibility? = null,
    val serverVersion: String? = null,
) {
    companion object {
        fun from(state: ConnectionState): LinkConnectionStatus = when (state) {
            ConnectionState.Unpaired -> LinkConnectionStatus()
            is ConnectionState.Connecting -> LinkConnectionStatus(
                LinkConnectionPhase.CONNECTING, state.desktop.deviceId, attempt = state.attempt, reason = state.lastError,
            )
            is ConnectionState.Online -> LinkConnectionStatus(
                LinkConnectionPhase.ONLINE, state.desktop.deviceId, state.endpoint.host, state.endpoint.port, state.status,
            )
            is ConnectionState.Offline -> LinkConnectionStatus(
                LinkConnectionPhase.OFFLINE, state.desktop.deviceId, reason = state.reason, retryAtMs = state.retryAtMs,
            )
            is ConnectionState.Revoked -> LinkConnectionStatus(
                LinkConnectionPhase.REVOKED, reason = state.reason, desktopName = state.desktopName,
            )
            is ConnectionState.Incompatible -> LinkConnectionStatus(
                LinkConnectionPhase.INCOMPATIBLE, state.desktop.deviceId, compatibility = state.kind, serverVersion = state.serverVersion,
            )
        }
    }
}

@Serializable
internal data class LinkConnectionBatch(
    val source: String,
    val revision: Long,
    val status: LinkConnectionStatus,
    val events: List<StreamFrame.Event> = emptyList(),
    val resync: Boolean = false,
)

/**
 * The UI pulls one bounded Binder reply at a time. This keeps a frozen or slow UI from queuing
 * Binder transactions or slowing down the socket. The revision is local to this process; the
 * connection manager owns the remote epoch/seq and reconnects independently.
 */
internal class ConnectionFeed {
    private val source = UUID.randomUUID().toString()
    private val revision = MutableStateFlow(0L)
    private var status = LinkConnectionStatus()
    private data class Entry(val revision: Long, val event: StreamFrame.Event, val chars: Int)
    private val events = ArrayDeque<Entry>()
    private var retainedChars = 0
    private var resyncAt = 0L

    @Synchronized
    fun update(state: ConnectionState) {
        val next = LinkConnectionStatus.from(state)
        if (next == status) return
        if (next.deviceId != status.deviceId) {
            events.clear()
            retainedChars = 0
            resyncAt = revision.value + 1
        }
        if (next.phase == LinkConnectionPhase.ONLINE && status.phase != LinkConnectionPhase.ONLINE) {
            resyncAt = revision.value + 1
        }
        status = next
        revision.value += 1
    }

    @Synchronized
    fun event(deviceId: String, event: StreamFrame.Event) {
        if (deviceId != status.deviceId) return
        val next = revision.value + 1
        val chars = ProtocolJson.encodeToString(StreamFrame.Event.serializer(), event).length
        if (chars <= BATCH_CHARS) {
            events.addLast(Entry(next, event, chars))
            retainedChars += chars
            while (retainedChars > RETAINED_CHARS || events.size > RETAINED_EVENTS) {
                val evicted = events.removeFirst()
                retainedChars -= evicted.chars
                resyncAt = maxOf(resyncAt, evicted.revision)
            }
        } else {
            resyncAt = next
        }
        revision.value = next
    }

    @Synchronized
    fun resync() {
        resyncAt = revision.value + 1
        revision.value = resyncAt
    }

    /**
     * [wait]: hold the answer until something changes (at most [WAIT_MS]). The UI asks without
     * waiting after (re)binding or a failed read: what it shows may be stale then, and an unchanged
     * feed would otherwise keep that on screen for the whole wait.
     */
    suspend fun read(previousSource: String?, after: Long, wait: Boolean = true): LinkConnectionBatch {
        if (wait && previousSource == source) {
            withTimeoutOrNull(WAIT_MS) { revision.first { it != after } }
        }
        return snapshot(previousSource, after)
    }

    @Synchronized
    private fun snapshot(previousSource: String?, after: Long): LinkConnectionBatch {
        val latest = revision.value
        if (previousSource != source || after < resyncAt || after > latest) {
            return LinkConnectionBatch(source, latest, status, resync = true)
        }
        var chars = 0
        val batch = events.asSequence().filter { it.revision > after }.takeWhile {
            chars += it.chars
            chars <= BATCH_CHARS
        }.take(BATCH_EVENTS).toList()
        val more = batch.isNotEmpty() && events.last().revision > batch.last().revision
        return LinkConnectionBatch(source, if (more) batch.last().revision else latest, status, batch.map { it.event })
    }

    private companion object {
        const val WAIT_MS = 7_000L
        // Binder strings are UTF-16; leave room for escaping and state in the same transaction.
        const val BATCH_CHARS = 64 * 1024
        const val BATCH_EVENTS = 64
        const val RETAINED_CHARS = 256 * 1024
        const val RETAINED_EVENTS = 512
    }
}
