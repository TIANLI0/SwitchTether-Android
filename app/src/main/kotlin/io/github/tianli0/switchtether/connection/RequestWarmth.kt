package io.github.tianli0.switchtether.connection

import io.github.tianli0.switchtether.remote.relay.RELAY_HOST
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps one request connection to the computer ready while the app is on screen (UI process).
 *
 * Requests use sockets of their own, apart from the event stream, and the computer closes one that
 * idles for 30 s. Opening the next one is cheap on a LAN, but through the relay it is a new tunnel:
 * the relay handshake, the computer dialling the relay back, then TLS — a second or more on a
 * mobile network, paid by whatever the user does first after coming back to the app, and again
 * after every pause in a conversation.
 *
 * So one cheap request ([touch], `GET /v1/hello`) is made as soon as the app comes to the front or
 * the connection comes up, which opens that socket before the user needs it, and through the relay
 * it is repeated every [intervalMs] to keep the socket from idling out. Only while the app is
 * visible: in the background nothing is sent, and the pooled socket lapses on its own.
 */
class RequestWarmth(
    private val scope: CoroutineScope,
    private val connection: ConnectionController,
    private val intervalMs: Long = INTERVAL_MS,
    private val touch: suspend () -> Unit = { connection.apiOrNull()?.hello() },
) {
    private var job: Job? = null

    /** The app came to the front. */
    @Synchronized
    fun start() {
        if (job != null) return
        job = scope.launch {
            connection.state
                .map { (it as? ConnectionState.Online)?.endpoint }
                .distinctUntilChanged()
                .collectLatest { endpoint ->
                    if (endpoint == null) return@collectLatest
                    val viaRelay = endpoint.host == RELAY_HOST
                    while (true) {
                        try {
                            touch()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // The connection loop notices a dead path; this is only a warm-up.
                        }
                        if (!viaRelay) return@collectLatest
                        delay(intervalMs)
                    }
                }
        }
    }

    /** The app left the screen. */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
    }

    companion object {
        /** Inside both the shared pool's 25 s eviction and the desktop's 30 s HTTP/1.1 / 60 s HTTP/2 idle limits. */
        const val INTERVAL_MS = 20_000L
    }
}
