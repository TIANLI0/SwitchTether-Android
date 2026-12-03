package io.github.tianli0.switchtether.connection

import io.github.tianli0.switchtether.data.PairedDesktop
import io.github.tianli0.switchtether.data.PairingStore
import io.github.tianli0.switchtether.remote.api.ApiException
import io.github.tianli0.switchtether.remote.api.Endpoint
import io.github.tianli0.switchtether.remote.api.RemoteApi
import io.github.tianli0.switchtether.remote.events.CloseCodes
import io.github.tianli0.switchtether.remote.events.EventStreamClient
import io.github.tianli0.switchtether.remote.events.EventStreamReducer
import io.github.tianli0.switchtether.remote.events.StreamCursor
import io.github.tianli0.switchtether.remote.events.StreamDecision
import io.github.tianli0.switchtether.remote.events.StreamFrame
import io.github.tianli0.switchtether.remote.events.StreamSignal
import io.github.tianli0.switchtether.remote.pairing.HostRace
import io.github.tianli0.switchtether.remote.pairing.NoReachableHostException
import io.github.tianli0.switchtether.remote.pairing.causeChain
import io.github.tianli0.switchtether.remote.protocol.ApiErrorBody
import io.github.tianli0.switchtether.remote.protocol.ErrorCodes
import io.github.tianli0.switchtether.remote.protocol.Hello
import io.github.tianli0.switchtether.remote.protocol.StatusView
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.tls.ClientIdentity
import io.github.tianli0.switchtether.remote.tls.TlsClientFactory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient

/** Connection status shown across the app. */
sealed interface ConnectionState {
    data object Unpaired : ConnectionState
    data class Connecting(val desktop: PairedDesktop, val attempt: Int, val lastError: String?) : ConnectionState
    data class Online(val desktop: PairedDesktop, val endpoint: Endpoint, val status: StatusView?) : ConnectionState
    data class Offline(val desktop: PairedDesktop, val reason: String?, val retryAtMs: Long?) : ConnectionState

    /** The desktop revoked or forgot this phone. Keys/pairing were wiped; re-pair required. */
    data class Revoked(val desktopName: String?, val reason: String) : ConnectionState

    /** Protocol ranges do not overlap (§9). */
    data class Incompatible(val desktop: PairedDesktop, val kind: Hello.Compatibility, val serverVersion: String) : ConnectionState
}

/** Something the connection layer can hand to repositories. */
interface ConnectionController {
    val state: StateFlow<ConnectionState>

    /** Live events after de-duplication (topic + data). */
    val events: SharedFlow<StreamFrame.Event>

    /** Emitted when state must be refetched over REST (resync / reconnect / epoch change). */
    val resyncs: SharedFlow<String>

    /** The API of the current desktop, or null when not online. */
    fun apiOrNull(): RemoteApi?

    fun retryNow()
}

class NotConnectedException : Exception("not connected to the desktop")

/**
 * Keeps exactly one desktop connection (§1, §6):
 *
 * 1. Find a reachable host (last good host first, then all candidates in parallel; pinned mTLS).
 * 2. `GET /v1/hello` (compatibility + still paired) and `GET /v1/status` (epoch/headSeq).
 * 3. Open the events WebSocket with `since`/`epoch`, de-duplicate by seq, handle `resync`.
 * 4. On failure: exponential backoff with jitter (1 s … 15 s); network changes retry immediately.
 *    A stream that had been open for a while ([STABLE_ONLINE_MS]) and then dropped reconnects at
 *    once, without an offline step: that is the phone waking up or being thawed by the system
 *    (the OS destroyed the socket meanwhile), a relay recycling its tunnel, or a network switch.
 * 5. `unpaired`/`device_revoked` (HTTP or close codes 4401/4403, or `hello.paired == false`)
 *    → [onRevoked] wipes pairing state and keys, state becomes [ConnectionState.Revoked].
 */
class ConnectionManager(
    private val scope: CoroutineScope,
    private val pairingStore: PairingStore,
    private val identityLoader: (String) -> ClientIdentity?,
    private val onRevoked: suspend (PairedDesktop, String) -> Unit,
    private val baseClient: OkHttpClient = OkHttpClient(),
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * LAN discovery (NSD): endpoints currently advertised by the desktop with this fingerprint.
     * Used only when every stored host failed (e.g. the computer got a new IP address).
     */
    private val discover: (suspend (fingerprint: String, timeoutMs: Long) -> List<Endpoint>)? = null,
    /**
     * Android 17 `ACCESS_LOCAL_NETWORK`. When false, LAN hosts and LAN discovery are skipped (they
     * could only time out); VPN/Tailscale/DNS hosts and the relay are still tried.
     */
    private val localNetworkAllowed: () -> Boolean = { true },
    /** Opens/seals the stored relay token + key (Keystore-encrypted in the app). */
    private val relaySecrets: RelaySecrets = RelaySecrets.None,
    private val onStateChanged: (ConnectionState) -> Unit = {},
    private val onEvent: (String, StreamFrame.Event) -> Unit = { _, _ -> },
    private val onResync: () -> Unit = {},
    private val previouslyViaRelay: (String) -> Boolean = { false },
    private val rememberRoute: (String, Boolean) -> Unit = { _, _ -> },
) : ConnectionController {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Unpaired)
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<StreamFrame.Event>(extraBufferCapacity = 256)
    override val events: SharedFlow<StreamFrame.Event> = _events.asSharedFlow()

    private val _resyncs = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val resyncs: SharedFlow<String> = _resyncs.asSharedFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val jobLock = Any()
    private var job: Job? = null
    private var generation = 0L
    @Volatile private var api: RemoteApi? = null
    @Volatile private var cursor: StreamCursor = StreamCursor.INITIAL
    @Volatile private var streamJob: Job? = null
    @Volatile private var clientFor: Pair<String, OkHttpClient>? = null

    override fun apiOrNull(): RemoteApi? = api.takeIf { _state.value is ConnectionState.Online }

    /** Starts (or restarts) the connection loop for the stored desktop. */
    fun start() {
        // Decided here, not in a coroutine of its own: a stop() right after start() must find the job.
        synchronized(jobLock) {
            if (job?.isActive == true) return
            val previous = job
            val owner = ++generation
            job = scope.launch {
                previous?.join()
                runLoop(owner)
            }
        }
    }

    /** Stops networking (app in background, unpair). */
    fun stop() {
        synchronized(jobLock) {
            generation++
            job?.cancel()
            api = null
            when (val s = _state.value) {
                is ConnectionState.Online -> setState(ConnectionState.Offline(s.desktop, null, null))
                is ConnectionState.Connecting -> setState(ConnectionState.Offline(s.desktop, null, null))
                else -> Unit
            }
        }
    }

    /** Forget everything in memory (after unpair). */
    fun reset() = synchronized(jobLock) {
        stop()
        cursor = StreamCursor.INITIAL
        clientFor = null
        lastRoute = null
        setState(ConnectionState.Unpaired)
    }

    private fun setState(state: ConnectionState) {
        _state.value = state
        onStateChanged(state)
    }

    private inline fun whileOwner(owner: Long, action: () -> Unit): Boolean = synchronized(jobLock) {
        if (generation != owner) return false
        action()
        true
    }

    override fun retryNow() {
        wake.trySend(Unit)
        start()
    }

    /**
     * Network became available / changed: skip remaining backoff, or check the live socket. The
     * check is one ping on the event stream itself (it fails the stream when unanswered): a REST
     * probe would need a connection of its own, which over the relay means a new tunnel that rarely
     * fits a short timeout — that used to tear down healthy relay connections on every
     * mobile-network capability update.
     */
    fun onNetworkAvailable() {
        if (apiOrNull() != null) {
            streamChecks.trySend(Unit)
            return
        }
        retryNow()
    }

    /** A UI request got an auth error. Confirm it through this owner's connection loop. */
    fun recheckAuthentication(deviceId: String) {
        synchronized(jobLock) {
            if ((_state.value as? ConnectionState.Online)?.desktop?.deviceId == deviceId) {
                streamJob?.cancel()
                wake.trySend(Unit)
            }
        }
    }

    /** Liveness checks for the current event stream (conflated: one pending check is enough). */
    private val streamChecks = Channel<Unit>(Channel.CONFLATED)

    private val keepAliveSec = MutableStateFlow(0)
    private val subscription = MutableStateFlow(io.github.tianli0.switchtether.remote.events.EventSubscription.ALL)

    /**
     * Keepalive interval for the event stream, in seconds (0: the default 20 s). A longer one
     * while nobody looks at the app means fewer radio wake-ups on the same socket; the desktop
     * has to agree (see [EventStreamClient.connect]), otherwise nothing changes.
     */
    fun setKeepAlive(seconds: Int) {
        keepAliveSec.value = seconds.coerceAtLeast(0)
    }

    /** Server-side event filter (`subscribe`, docs/PROTOCOL.md §6); older desktops ignore it. */
    fun setSubscription(sub: io.github.tianli0.switchtether.remote.events.EventSubscription) {
        subscription.value = sub
    }

    /** The last connection went through the relay: try it right away next time (see [connectOnce]). */
    @Volatile private var lastRoute: Pair<String, Boolean>? = null

    /** One-shot bounded connection probe for background WorkManager recovery. */
    suspend fun probeOnce(timeoutMs: Long = 15_000L): Boolean {
        val desktop = pairingStore.current() ?: return false
        val identity = identityLoader(desktop.identityAlias) ?: return false
        if (_state.value is ConnectionState.Online) return true
        start()
        // (Leaving the collection with a CancellationException of our own would cancel the caller.)
        return withTimeoutOrNull(timeoutMs) { state.first { it is ConnectionState.Online } } != null ||
            _state.value is ConnectionState.Online
    }

    private suspend fun runLoop(owner: Long) {
        var attempt = 0
        while (currentCoroutineContext().isActive) {
            val desktop = pairingStore.current()
            if (desktop == null) {
                // After a revoke nothing is stored either: keep the reason for the onboarding screen.
                whileOwner(owner) { if (_state.value !is ConnectionState.Revoked) setState(ConnectionState.Unpaired) }
                return
            }
            val identity = identityLoader(desktop.identityAlias)
            if (identity == null) {
                // Keystore entry gone (e.g. app data restored to another device): cannot authenticate.
                revoke(owner, desktop, "identity key missing on this phone")
                return
            }
            attempt++
            if (!whileOwner(owner) {
                    setState(ConnectionState.Connecting(desktop, attempt, (state.value as? ConnectionState.Offline)?.reason))
                }) return
            val outcome = try {
                connectOnce(owner, desktop, identity)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Outcome.Failed(describe(e))
            }
            when (outcome) {
                is Outcome.Revoked -> {
                    revoke(owner, desktop, outcome.reason)
                    return
                }
                is Outcome.Incompatible -> {
                    whileOwner(owner) { setState(ConnectionState.Incompatible(desktop, outcome.kind, outcome.serverVersion)) }
                    return
                }
                is Outcome.Failed -> {
                    if (outcome.stable) {
                        // No backoff and no "offline, retrying in …" in between: the next attempt
                        // shows as Connecting right away. Only once per drop (attempt 1 next), so
                        // a desktop that closes every new stream still gets the normal backoff.
                        attempt = 0
                        if (!whileOwner(owner) { api = null }) return
                        continue
                    }
                    if (outcome.wasOnline) attempt = 1
                    val delayMs = backoffMs(attempt)
                    if (!whileOwner(owner) {
                            api = null
                            setState(ConnectionState.Offline(desktop, outcome.reason, clock() + delayMs))
                        }) return
                    // Wait for backoff, or an explicit wake-up (network change / user retry).
                    withTimeoutOrNull(delayMs) { wake.receive() }
                }
            }
        }
    }

    private sealed interface Outcome {
        /** [stable]: the event stream had been open for at least [STABLE_ONLINE_MS]. */
        data class Failed(val reason: String, val wasOnline: Boolean = false, val stable: Boolean = false) : Outcome
        data class Revoked(val reason: String) : Outcome
        data class Incompatible(val kind: Hello.Compatibility, val serverVersion: String) : Outcome
    }

    private fun clientFor(desktop: PairedDesktop, identity: ClientIdentity): OkHttpClient {
        val key = desktop.identityAlias + "|" + desktop.fingerprint
        clientFor?.let { if (it.first == key) return it.second }
        val c = TlsClientFactory.create(identity, desktop.fingerprint, base = baseClient)
        clientFor = key to c
        return c
    }

    private suspend fun refreshRelay(remote: RemoteApi, deviceId: String) {
        val r = runCatching { remote.relay() }.getOrNull() ?: return
        val cur = pairingStore.current()?.takeIf { it.deviceId == deviceId } ?: return
        val url = r.url
        val key = r.key
        val updated = if (r.enabled && url != null && key != null &&
            io.github.tianli0.switchtether.remote.relay.RelayConfig.parseOrNull(url, r.token, key) != null
        ) {
            if (cur.relayUrl == url && relaySecrets.open(cur) == RelaySecret(r.token, key)) return
            val sealed = relaySecrets.seal(RelaySecret(r.token, key)) ?: return
            cur.copy(relayUrl = url, relaySecret = sealed, relayToken = null)
        } else {
            if (cur.relayUrl == null && cur.relaySecret == null) return
            cur.copy(relayUrl = null, relaySecret = null, relayToken = null)
        }
        pairingStore.save(updated)
    }

    private suspend fun connectOnce(owner: Long, desktop: PairedDesktop, identity: ClientIdentity): Outcome {
        val client = clientFor(desktop, identity)
        val authFailure = java.util.concurrent.atomic.AtomicReference<ApiException?>(null)
        val makeApiFor = { c: OkHttpClient ->
            { ep: Endpoint ->
                RemoteApi(c, ep) {
                    // Any REST call of any screen answered unpaired/device_revoked: end the session.
                    whileOwner(owner) {
                        authFailure.compareAndSet(null, it)
                        streamJob?.cancel()
                    }
                }
            }
        }
        val makeApi = makeApiFor(client)
        var pathClient = client

        // 1. Stored hosts: last good host first (fast path), then race every candidate.
        // 2. LAN discovery (same pinned fingerprint) when all stored hosts failed.
        // 3. The desktop's relay, if it has one. TLS, pin and client certificate are identical on every path.
        val lanAllowed = localNetworkAllowed()
        val ordered = desktop.orderedHosts()
            .let { if (lanAllowed) it else io.github.tianli0.switchtether.remote.pairing.LocalNetwork.withoutLocal(it) }
            .map { Endpoint(it, desktop.port) }
        // Relay path, built on demand (null: no relay configured, or its key cannot be opened).
        val relayClient: OkHttpClient? by lazy {
            relaySecrets.clientForRelay(desktop, identity, baseClient)
        }
        val relayEp = Endpoint(io.github.tianli0.switchtether.remote.relay.RELAY_HOST, 443)

        // Race a configured relay against stored hosts. Give direct a short head start if it was
        // the last route. An unreachable LAN must not delay relay recovery after a process restart.
        val wasRelay = lastRoute?.takeIf { it.first == desktop.deviceId }?.second ?: previouslyViaRelay(desktop.deviceId)
        val earlyRelayClient = relayClient
        val early: Pair<Endpoint, Hello>? = if (earlyRelayClient != null) coroutineScope {
            val viaRelay = async {
                if (!wasRelay && ordered.isNotEmpty()) delay(DIRECT_HEAD_START_MS)
                runCatching { makeApiFor(earlyRelayClient)(relayEp).hello() }.getOrNull()?.let { relayEp to it }
            }
            val direct = async {
                if (ordered.isEmpty()) null else runCatching {
                    HostRace.first(ordered, perHostTimeoutMs = 3_000) { ep -> makeApi(ep).hello() }
                }.getOrNull()
            }
            val winner = select<Pair<Endpoint, Hello>?> {
                direct.onAwait { it ?: viaRelay.await() }
                viaRelay.onAwait { it ?: direct.await() }
            }
            viaRelay.cancel()
            direct.cancel()
            if (winner?.first == relayEp) pathClient = earlyRelayClient
            winner
        } else null

        val (endpoint, hello) = if (early != null) early else try {
            if (ordered.isEmpty()) throw NoReachableHostException(emptyList())
            val first = ordered.first()
            val quick = withTimeoutOrNull(3_000) { runCatching { makeApi(first).hello() }.getOrNull() }
            if (quick != null) first to quick else HostRace.first(ordered) { ep -> makeApi(ep).hello() }
        } catch (e: NoReachableHostException) {
            if (e.pinMismatch) return Outcome.Failed("certificate mismatch: the desktop presented a different certificate than the one paired")
            if (isRevokedTlsAlert(e)) return Outcome.Revoked("the desktop refused this phone's certificate")
            val direct = if (!lanAllowed && e.failures.isEmpty()) LOCAL_NETWORK_DENIED else describe(e.failures.lastOrNull()?.second ?: e)
            val lan = discover?.takeIf { lanAllowed }?.let { find ->
                val found = runCatching { find(desktop.fingerprint, DISCOVERY_TIMEOUT_MS) }.getOrDefault(emptyList())
                    .filter { it !in ordered }
                if (found.isEmpty()) null else runCatching { HostRace.first(found) { ep -> makeApi(ep).hello() } }.getOrNull()
            }
            if (lan != null) {
                // The computer moved (new IP): remember the discovered address for next time.
                val (ep, _) = lan
                pairingStore.current()?.takeIf { it.deviceId == desktop.deviceId }?.let { cur ->
                    pairingStore.save(
                        cur.copy(
                            hosts = io.github.tianli0.switchtether.remote.discovery.DiscoveryTxt.mergeHosts(cur.hosts, ep.host),
                            lastGoodHost = ep.host,
                            port = ep.port,
                        ),
                    )
                }
                lan
            } else {
                // No relay key (or it cannot be opened): the relay would refuse us; do not try.
                val viaRelay = relayClient ?: return Outcome.Failed(direct)
                val ep = relayEp
                val h = try {
                    makeApiFor(viaRelay)(ep).hello()
                } catch (re: Exception) {
                    if (re is CancellationException) throw re
                    if (re.causeChain().any { it is io.github.tianli0.switchtether.remote.tls.PinMismatchException }) {
                        return Outcome.Failed("certificate mismatch: the desktop presented a different certificate than the one paired")
                    }
                    return Outcome.Failed("$direct; relay: ${describe(re)}")
                }
                pathClient = viaRelay
                ep to h
            }
        }

        val compat = hello.compatibility()
        if (compat != Hello.Compatibility.OK) return Outcome.Incompatible(compat, hello.serverVersion)
        if (!hello.paired) return Outcome.Revoked("the desktop no longer knows this phone")

        val remote = makeApiFor(pathClient)(endpoint)
        val status = try {
            remote.status()
        } catch (e: ApiException) {
            if (e.isAuthFailure) return Outcome.Revoked(e.body.message.ifEmpty { e.code })
            null
        }
        val viaRelay = endpoint.host == io.github.tianli0.switchtether.remote.relay.RELAY_HOST
        pairingStore.current()?.takeIf { it.deviceId == desktop.deviceId }?.let { cur ->
            val updated = refreshedAddresses(cur, status, if (viaRelay) null else endpoint.host)
            if (updated != cur) pairingStore.save(updated)
        }
        // Epoch bookkeeping: a new epoch (desktop restart) or first connect → refetch everything.
        val serverEpoch = status?.epoch?.takeIf { it.isNotEmpty() } ?: hello.epoch
        val previousCursor = cursor
        val epochChanged = previousCursor.epoch != null && previousCursor.epoch != serverEpoch
        val streamCursor = if (previousCursor.epoch == serverEpoch) previousCursor else StreamCursor(serverEpoch, status?.headSeq ?: 0)

        // Event stream; returns when the socket ends.
        var opened = false
        var openedAt = 0L
        streamChecks.tryReceive() // a check meant for the previous socket
        coroutineScope {
            val stream = launch(start = CoroutineStart.LAZY) {
                EventStreamClient(remote).connect(streamCursor, streamChecks, keepAliveSec, subscription).collect { signal ->
                    when (signal) {
                        StreamSignal.Opened -> {
                            val current = whileOwner(owner) {
                                opened = true
                                openedAt = clock()
                                cursor = streamCursor
                                api = remote
                                val route = desktop.deviceId to viaRelay
                                if (lastRoute != route) {
                                    lastRoute = route
                                    rememberRoute(route.first, route.second)
                                }
                                setState(ConnectionState.Online(desktop, endpoint, status))
                            }
                            if (current) _resyncs.emit(if (epochChanged) "epoch_changed" else "connected")
                        }
                        is StreamSignal.Frame -> {
                            val (next, decision) = EventStreamReducer.reduce(cursor, signal.frame)
                            val current = whileOwner(owner) {
                                cursor = next
                                when (decision) {
                                    is StreamDecision.Apply -> onEvent(desktop.deviceId, decision.event)
                                    is StreamDecision.Resync -> onResync()
                                    else -> Unit
                                }
                            }
                            if (!current) return@collect
                            when (decision) {
                                is StreamDecision.Apply -> {
                                    val event = decision.event
                                    if (event.topic == "device.revoked" && (event.data as? JsonObject)?.str("deviceId") == desktop.deviceId) {
                                        authFailure.compareAndSet(null, authError(403, ErrorCodes.DEVICE_REVOKED, "revoked on the desktop"))
                                    }
                                    _events.emit(event)
                                }
                                is StreamDecision.Resync -> _resyncs.emit(decision.reason)
                                else -> Unit
                            }
                        }
                        is StreamSignal.Closed -> when (signal.code) {
                            CloseCodes.UNPAIRED -> authFailure.compareAndSet(null, authError(401, ErrorCodes.UNPAIRED, signal.reason))
                            CloseCodes.REVOKED -> authFailure.compareAndSet(null, authError(403, ErrorCodes.DEVICE_REVOKED, signal.reason))
                            else -> Unit
                        }
                        is StreamSignal.Failure -> {
                            val httpCode = signal.httpCode
                            if (httpCode != 401 && httpCode != 403) return@collect
                            val code = listOf(ErrorCodes.DEVICE_REVOKED, ErrorCodes.UNPAIRED)
                                .firstOrNull { signal.body?.contains(it) == true }
                            if (code != null) authFailure.compareAndSet(null, authError(httpCode, code, "event stream refused"))
                        }
                    }
                }
            }
            if (!whileOwner(owner) { streamJob = stream }) {
                stream.cancel()
                return@coroutineScope
            }
            // Read relay changes on a direct connection. This request ends with this attempt.
            val relayRefresh = if (viaRelay) null else launch { refreshRelay(remote, desktop.deviceId) }
            try {
                stream.join()
            } finally {
                relayRefresh?.cancel()
                whileOwner(owner) { streamJob = null }
            }
        }
        authFailure.get()?.let { return Outcome.Revoked(it.body.message.ifEmpty { it.code }) }
        return Outcome.Failed(
            if (opened) "event stream closed" else "event stream could not be opened",
            wasOnline = opened,
            stable = opened && clock() - openedAt >= STABLE_ONLINE_MS,
        )
    }

    private fun authError(status: Int, code: String, reason: String) =
        ApiException(status, ApiErrorBody(code, reason), null)

    private suspend fun revoke(owner: Long, desktop: PairedDesktop, reason: String) {
        if (!whileOwner(owner) {
                api = null
                cursor = StreamCursor.INITIAL
                clientFor = null
            }) return
        try {
            withContext(NonCancellable) { onRevoked(desktop, reason) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the revocation visible if local cleanup fails.
        }
        whileOwner(owner) { setState(ConnectionState.Revoked(desktop.name, reason)) }
    }

    private fun isRevokedTlsAlert(e: Throwable): Boolean =
        e.causeChain().any { it.message?.contains("revoked", ignoreCase = true) == true }

    internal fun backoffMs(attempt: Int): Long {
        val base = (1_000L shl (attempt - 1).coerceIn(0, 6)).coerceAtMost(MAX_BACKOFF_MS)
        return base / 2 + Random.nextLong(base / 2 + 1)
    }

    companion object {
        private const val DIRECT_HEAD_START_MS = 750L

        /** An event stream open this long counts as a working connection: its drop reconnects at once. */
        const val STABLE_ONLINE_MS = 10_000L
        /**
         * Stored addresses after a successful connection: the path that worked first, then the
         * desktop's current candidates (`/v1/status` → `hosts`, so a changed LAN address heals on any
         * connection, including via Tailscale or the relay), then the older ones, bounded. Wake-on-LAN
         * targets are replaced when the desktop reports some (an empty list keeps the last known).
         */
        fun refreshedAddresses(cur: PairedDesktop, status: io.github.tianli0.switchtether.remote.protocol.StatusView?, workingHost: String?): PairedDesktop {
            val reported = status?.hosts.orEmpty()
                .map { it.trim().removePrefix("[").removeSuffix("]") }
                .filter { it.isNotEmpty() && it != io.github.tianli0.switchtether.remote.relay.RELAY_HOST }
            val hosts = (listOfNotNull(workingHost) + reported + cur.hosts).distinct()
                .take(io.github.tianli0.switchtether.remote.pairing.PairingLink.MAX_HOSTS)
            val wake = status?.wake?.filter { io.github.tianli0.switchtether.remote.wake.WakeOnLan.macBytes(it.mac) != null }
                ?.takeIf { it.isNotEmpty() } ?: cur.wake
            return cur.copy(
                hosts = hosts,
                lastGoodHost = workingHost ?: cur.lastGoodHost,
                wake = wake,
            )
        }


        /** Longest wait between reconnect attempts: a task that finished while offline must not wait a minute more. */
        const val MAX_BACKOFF_MS = 15_000L

        /** How long LAN discovery may take before falling back to the relay. */
        const val DISCOVERY_TIMEOUT_MS = 5_000L

        /** Offline reason when only LAN hosts are known and the local-network permission is missing. */
        const val LOCAL_NETWORK_DENIED = "local network permission not granted"

        fun describe(e: Throwable): String = when (e) {
            is ApiException -> "${e.code}: ${e.body.message}"
            else -> e.causeChain().lastOrNull { it.message != null }?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: e.javaClass.simpleName
        }
    }
}
