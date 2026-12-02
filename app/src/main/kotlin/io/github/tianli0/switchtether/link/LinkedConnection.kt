package io.github.tianli0.switchtether.link

import io.github.tianli0.switchtether.connection.ConnectionController
import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.connection.RelaySecrets
import io.github.tianli0.switchtether.connection.clientForRelay
import io.github.tianli0.switchtether.data.PairedDesktop
import io.github.tianli0.switchtether.data.PairingStore
import io.github.tianli0.switchtether.remote.api.Endpoint
import io.github.tianli0.switchtether.remote.api.RemoteApi
import io.github.tianli0.switchtether.remote.events.StreamFrame
import io.github.tianli0.switchtether.remote.events.StreamCursor
import io.github.tianli0.switchtether.remote.relay.RELAY_HOST
import io.github.tianli0.switchtether.remote.tls.ClientIdentity
import io.github.tianli0.switchtether.remote.tls.TlsClientFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.coroutines.coroutineContext

/**
 * Mirrors the owner's route and event stream. Its API client only opens on-demand request sockets.
 *
 * A connection that was online and starts reconnecting keeps showing online for up to
 * [quietMs]: after the phone slept or the system froze the app (ColorOS does so even with the
 * monitor service running, and destroys the sockets), the owner reconnects at once and is usually
 * back within that window. Longer outages show as they are. Requests made meanwhile use their own
 * sockets over the last route; events missed during the gap arrive as a resync.
 */
internal class LinkedConnection(
    private val scope: CoroutineScope,
    private val link: LinkClient,
    private val pairing: PairingStore,
    private val identityLoader: (String) -> ClientIdentity?,
    private val base: OkHttpClient,
    private val relaySecrets: RelaySecrets,
    private val quietMs: Long = RECONNECT_QUIET_MS,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) : ConnectionController {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Unpaired)
    override val state = _state.asStateFlow()

    private val _events = MutableSharedFlow<StreamFrame.Event>(extraBufferCapacity = 256)
    override val events = _events.asSharedFlow()
    private val _resyncs = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val resyncs = _resyncs.asSharedFlow()

    private val lock = Any()
    private var generation = 0L
    private var suppressedDevice: String? = null
    private data class FeedCursor(val source: String? = null, val revision: Long = 0)
    private var feedCursor = FeedCursor()
    private var eventCursor = StreamCursor.INITIAL

    private data class RequestRoute(
        val endpoint: Endpoint,
        val alias: String,
        val fingerprint: String,
        val relayUrl: String?,
        val sealedRelay: String?,
    )

    private var requestClient: Pair<RequestRoute, RemoteApi>? = null

    /** The owner's latest state while a reconnect is kept quiet, since when, and the job that ends it. */
    private var held: ConnectionState? = null
    private var heldSince = 0L
    private var release: Job? = null

    init {
        scope.launch {
            link.binding.collectLatest { binding ->
                when (binding) {
                    LinkClient.Binding.CONNECTED -> receive()
                    LinkClient.Binding.LOST -> linkUnavailable()
                    LinkClient.Binding.UNBOUND -> Unit
                }
            }
        }
    }

    override fun apiOrNull(): RemoteApi? = synchronized(lock) {
        requestClient?.second?.takeIf { _state.value is ConnectionState.Online }
    }

    override fun retryNow() {
        link.send(LinkProtocol.message(LinkProtocol.RETRY_CONNECTION))
    }

    fun reset(forgetDevice: String? = null) = synchronized(lock) {
        generation++
        suppressedDevice = forgetDevice
        feedCursor = FeedCursor()
        eventCursor = StreamCursor.INITIAL
        requestClient = null
        endHold()
        _state.value = ConnectionState.Unpaired
    }

    private suspend fun receive() {
        // The first read of a binding answers at once: what is shown may be stale (the app was
        // in the background, perhaps frozen), and an unchanged feed would hold it for 7 s.
        var wait = false
        var failures = 0
        while (coroutineContext.isActive) {
            val (owner, cursor) = synchronized(lock) { generation to feedCursor }
            val frame = link.readConnection(cursor.source, cursor.revision, wait)
            if (frame == null) {
                // One unanswered read proves little: when the system thaws both processes the
                // request's timeout can fire before the answer is delivered, and a deliberate
                // unbind fails the request in flight. A link process that died is reported by the
                // binding itself (LOST).
                if (++failures >= UNAVAILABLE_AFTER_FAILURES) linkUnavailable(owner)
                wait = false
                delay(300)
                continue
            }
            failures = 0
            wait = true
            val desktop = pairing.current()
            val shouldResync = synchronized(lock) {
                if (generation != owner) return@synchronized null
                val previouslyOnline = _state.value is ConnectionState.Online
                publish(toState(frame.status, desktop), owner)
                // Consumers observing `state` already run a full refresh/load on transitioning into
                // Online; only emit `resyncs` when we remained Online across a gap (quiet reconnect
                // or event-ring overflow) to avoid double-fetching on every connect.
                previouslyOnline && _state.value is ConnectionState.Online && frame.resync
            } ?: continue
            if (shouldResync) _resyncs.emit("link_resync")
            for (event in frame.events) {
                val apply = synchronized(lock) {
                    generation == owner && (_state.value as? ConnectionState.Online)?.desktop?.deviceId == frame.status.deviceId &&
                        (eventCursor.epoch != event.epoch || event.seq > eventCursor.lastSeq)
                }
                if (apply) {
                    _events.emit(event)
                    synchronized(lock) {
                        if (generation == owner) eventCursor = StreamCursor(event.epoch, event.seq)
                    }
                }
            }
            synchronized(lock) {
                if (generation == owner) feedCursor = FeedCursor(frame.source, frame.revision)
            }
        }
    }

    private suspend fun linkUnavailable(expected: Long? = null) {
        val desktop = pairing.current() ?: return
        synchronized(lock) {
            if ((expected == null || expected == generation) && desktop.deviceId != suppressedDevice) {
                endHold()
                _state.value = ConnectionState.Offline(desktop, LinkProtocol.LINK_UNAVAILABLE, null)
            }
        }
    }

    /** Under [lock]: shows [next], or keeps showing online while the owner reconnects (see the class). */
    private fun publish(next: ConnectionState, owner: Long) {
        val reconnecting = (next as? ConnectionState.Connecting)?.desktop ?: (next as? ConnectionState.Offline)?.desktop
        val shown = _state.value as? ConnectionState.Online
        if (reconnecting != null && shown != null && shown.desktop.deviceId == reconnecting.deviceId && quietMs > 0) {
            if (held == null) heldSince = now()
            held = next
            if (release == null) {
                val left = (quietMs - (now() - heldSince)).coerceAtLeast(0)
                release = scope.launch {
                    delay(left)
                    synchronized(lock) {
                        if (release !== coroutineContext[Job]) return@synchronized
                        release = null
                        val pending = held
                        held = null
                        if (pending != null && generation == owner) _state.value = pending
                    }
                }
            }
            return
        }
        endHold()
        _state.value = next
    }

    private fun endHold() {
        release?.cancel()
        release = null
        held = null
    }

    private fun toState(status: LinkConnectionStatus, desktop: PairedDesktop?): ConnectionState {
        if (desktop != null && desktop.deviceId == suppressedDevice) return ConnectionState.Unpaired
        if (status.phase == LinkConnectionPhase.REVOKED && desktop == null) {
            requestClient = null
            return ConnectionState.Revoked(status.desktopName, status.reason.orEmpty())
        }
        if (desktop == null) {
            requestClient = null
            return ConnectionState.Unpaired
        }
        if (status.deviceId != desktop.deviceId) return ConnectionState.Connecting(desktop, 1, null)
        return when (status.phase) {
            LinkConnectionPhase.ONLINE -> {
                val endpoint = Endpoint(requireNotNull(status.host), requireNotNull(status.port))
                if (apiFor(desktop, endpoint) == null) ConnectionState.Offline(desktop, LinkProtocol.LINK_UNAVAILABLE, null)
                else ConnectionState.Online(desktop, endpoint, status.status)
            }
            LinkConnectionPhase.OFFLINE -> ConnectionState.Offline(desktop, status.reason, status.retryAtMs)
            LinkConnectionPhase.INCOMPATIBLE -> ConnectionState.Incompatible(
                desktop, requireNotNull(status.compatibility), status.serverVersion.orEmpty(),
            )
            else -> ConnectionState.Connecting(desktop, status.attempt, status.reason)
        }
    }

    companion object {
        /** How long a reconnect of a working connection stays out of sight. */
        const val RECONNECT_QUIET_MS = 4_000L

        /** Consecutive failed reads before the link process counts as unavailable. */
        const val UNAVAILABLE_AFTER_FAILURES = 2
    }

    private fun apiFor(desktop: PairedDesktop, endpoint: Endpoint): RemoteApi? {
        val viaRelay = endpoint.host == RELAY_HOST
        val route = RequestRoute(
            endpoint, desktop.identityAlias, desktop.fingerprint,
            desktop.relayUrl.takeIf { viaRelay }, desktop.relaySecret.takeIf { viaRelay },
        )
        requestClient?.let { if (it.first == route) return it.second }
        requestClient = null
        val client = runCatching {
            val identity = identityLoader(desktop.identityAlias) ?: return null
            if (viaRelay) relaySecrets.clientForRelay(desktop, identity, base)
            else TlsClientFactory.create(identity, desktop.fingerprint, base = base)
        }.getOrNull() ?: return null
        return RemoteApi(client, endpoint) {
            link.send(LinkProtocol.message(LinkProtocol.CHECK_AUTH) { putString(LinkProtocol.K_DEVICE, desktop.deviceId) })
        }.also { requestClient = route to it }
    }
}
