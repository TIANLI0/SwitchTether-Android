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

/** Mirrors the owner's route and event stream. Its API client only opens on-demand request sockets. */
internal class LinkedConnection(
    scope: CoroutineScope,
    private val link: LinkClient,
    private val pairing: PairingStore,
    private val identityLoader: (String) -> ClientIdentity?,
    private val base: OkHttpClient,
    private val relaySecrets: RelaySecrets,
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
        _state.value = ConnectionState.Unpaired
    }

    private suspend fun receive() {
        while (coroutineContext.isActive) {
            val (owner, cursor) = synchronized(lock) { generation to feedCursor }
            val frame = link.readConnection(cursor.source, cursor.revision)
            if (frame == null) {
                linkUnavailable(owner)
                delay(300)
                continue
            }
            val desktop = pairing.current()
            val shouldResync = synchronized(lock) {
                if (generation != owner) return@synchronized null
                val previouslyOnline = _state.value is ConnectionState.Online
                _state.value = toState(frame.status, desktop)
                _state.value is ConnectionState.Online && (frame.resync || !previouslyOnline)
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
                _state.value = ConnectionState.Offline(desktop, LinkProtocol.LINK_UNAVAILABLE, null)
            }
        }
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
