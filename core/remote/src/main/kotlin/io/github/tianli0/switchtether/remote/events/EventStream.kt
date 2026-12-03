package io.github.tianli0.switchtether.remote.events

import io.github.tianli0.switchtether.remote.api.RemoteApi
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Server → client frames of `GET /v1/events` (§6). */
sealed interface StreamFrame {
    @kotlinx.serialization.Serializable
    data class Event(val seq: Long, val epoch: String, val ts: String, val topic: String, val data: JsonElement) : StreamFrame
    data class Resync(val epoch: String, val headSeq: Long, val reason: String) : StreamFrame
    data class Pong(val ts: String?) : StreamFrame

    /** The server's answer to a keepalive request: the interval it now uses. */
    data class KeepAlive(val intervalSec: Long) : StreamFrame

    /** The server's answer to a `subscribe` request: the active filter on this socket. */
    data class Subscribed(
        val sessionIds: Set<String>?,
        val streamSessionIds: Set<String>?,
        val topics: Set<String>?,
        val scope: String,
    ) : StreamFrame

    data class Unknown(val type: String?) : StreamFrame

    companion object {
        fun parse(text: String): StreamFrame {
            val o = runCatching { ProtocolJson.parseToJsonElement(text) }.getOrNull().obj() ?: return Unknown(null)
            return when (val type = o.str("type")) {
                "event" -> Event(
                    seq = seq(o, "seq") ?: return Unknown(type),
                    epoch = o.str("epoch") ?: "",
                    ts = o.str("ts") ?: "",
                    topic = o.str("topic") ?: "",
                    data = o["data"] ?: JsonNull,
                )
                "resync" -> Resync(o.str("epoch") ?: "", seq(o, "headSeq") ?: 0, o.str("reason") ?: "unknown")
                "pong" -> Pong(o.str("ts"))
                "keepalive" -> KeepAlive(seq(o, "intervalSec")?.takeIf { it > 0 } ?: return Unknown(type))
                "subscribed" -> Subscribed(
                    sessionIds = stringSet(o["sessionIds"]),
                    streamSessionIds = stringSet(o["streamSessionIds"]),
                    topics = stringSet(o["topics"]),
                    scope = o.str("scope") ?: "all",
                )
                else -> Unknown(type)
            }
        }

        private fun stringSet(e: JsonElement?): Set<String>? =
            (e as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }?.toSet()

        /**
         * A sequence number: a non-negative integer. Anything else (a fraction, `1e30`, a value beyond
         * the number range) is not one; rounding it would park the cursor at the end of the range and
         * every later event would be dropped as a duplicate.
         */
        private fun seq(o: kotlinx.serialization.json.JsonObject, key: String): Long? =
            (o[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()?.takeIf { it >= 0 }
    }
}

/**
 * Optional server-side filter for `GET /v1/events` (`{"type":"subscribe", ...}`, docs/PROTOCOL.md §6).
 * [ALL] delivers every event (the v1 baseline).
 */
data class EventSubscription(
    val sessionIds: Set<String>? = null,
    val streamSessionIds: Set<String>? = null,
    val topics: Set<String>? = null,
    val mainScopeOnly: Boolean = false,
) {
    fun toWireJson(): String = buildJsonObject {
        put("type", "subscribe")
        put("sessionIds", sessionIds?.let { JsonArray(it.sorted().map(::JsonPrimitive)) } ?: JsonNull)
        put("streamSessionIds", streamSessionIds?.let { JsonArray(it.sorted().map(::JsonPrimitive)) } ?: JsonNull)
        put("topics", topics?.let { JsonArray(it.sorted().map(::JsonPrimitive)) } ?: JsonNull)
        put("scope", if (mainScopeOnly) "main" else "all")
    }.toString()

    companion object {
        val ALL = EventSubscription()
    }
}

/**
 * Rebuilds streaming text that a socket opened with `textDelta=1` sends as appended parts
 * (docs/PROTOCOL.md §6): `data.textAppend` + `data.textFrom` instead of the whole `data.text`.
 * One per socket: it mirrors what the server sent on that socket, and a new socket starts empty
 * (its first frame of every event is full again).
 */
class TextDeltaDecoder {
    // Access-ordered map so reaching MAX_EVENTS evicts only the least-recently-updated stream,
    // matching the server's LRU eviction instead of clearing active streams. Using StringBuilder
    // avoids O(N^2) intermediate String concatenation churn on long streaming replies.
    private val last = LinkedHashMap<String, StringBuilder>(MAX_EVENTS, 0.75f, true)

    /** [frame] with its streaming text rebuilt, or null when a delta cannot be applied (drop it: the final frame is full). */
    fun decode(frame: StreamFrame): StreamFrame? {
        if (frame !is StreamFrame.Event || frame.topic != "session.event") return frame
        val ev = frame.data as? JsonObject ?: return frame
        val id = (ev["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return frame
        val inner = ev["data"] as? JsonObject
        val streaming = (ev["streaming"] as? JsonPrimitive)?.booleanOrNull == true
        val append = (inner?.get("textAppend") as? JsonPrimitive)?.takeIf { it.isString }?.content
        var out: StreamFrame = frame
        if (inner != null && append != null) {
            val from = (inner["textFrom"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
            val base = last[id]
            if (base == null || from == null || base.length.toLong() != from) {
                last.remove(id)
                return null
            }
            base.append(append)
            val text = base.toString()
            val rebuilt = LinkedHashMap(inner).apply {
                remove("textAppend")
                remove("textFrom")
                put("text", JsonPrimitive(text))
            }
            out = frame.copy(data = JsonObject(LinkedHashMap(ev).apply { put("data", JsonObject(rebuilt)) }))
            if (!streaming) last.remove(id)
            return out
        }
        val text = (inner?.get("text") as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (streaming && text != null) {
            val existing = last[id]
            if (existing != null) {
                existing.setLength(0)
                existing.append(text)
            } else {
                if (last.size >= MAX_EVENTS) {
                    last.entries.iterator().let { if (it.hasNext()) { it.next(); it.remove() } }
                }
                last[id] = StringBuilder(text.length + 128).append(text)
            }
        } else {
            last.remove(id)
        }
        return out
    }

    private companion object {
        /** Same bound as the server's: a few events stream at once in practice. */
        const val MAX_EVENTS = 64
    }
}

/** Where the client is in the server's event sequence. Persisted only in memory. */
data class StreamCursor(val epoch: String?, val lastSeq: Long) {
    companion object {
        val INITIAL = StreamCursor(null, 0)
    }
}

sealed interface StreamDecision {
    /** New event, in order: apply it. */
    data class Apply(val event: StreamFrame.Event) : StreamDecision

    /** Already seen (duplicate after reconnect): drop. */
    data object Duplicate : StreamDecision

    /** State may be stale: refetch over REST, then continue with live frames. */
    data class Resync(val reason: String) : StreamDecision

    data object Ignore : StreamDecision
}

/**
 * Pure reducer for the event stream (§6): de-duplicates by `seq` within an `epoch` and turns
 * `resync` frames (gap / epoch change / lagged) into a refetch decision. Gaps in `seq` are normal
 * (device-scoped events of other devices are not delivered) and do not trigger a resync.
 */
object EventStreamReducer {
    fun reduce(cursor: StreamCursor, frame: StreamFrame): Pair<StreamCursor, StreamDecision> = when (frame) {
        is StreamFrame.Event -> when {
            cursor.epoch != null && frame.epoch.isNotEmpty() && frame.epoch != cursor.epoch ->
                // Desktop restarted without telling us: everything we hold may be stale.
                StreamCursor(frame.epoch, frame.seq) to StreamDecision.Resync("epoch_changed")
            frame.seq <= cursor.lastSeq -> cursor to StreamDecision.Duplicate
            else -> StreamCursor(frame.epoch.ifEmpty { cursor.epoch }, frame.seq) to StreamDecision.Apply(frame)
        }
        is StreamFrame.Resync -> StreamCursor(frame.epoch.ifEmpty { cursor.epoch }, frame.headSeq) to StreamDecision.Resync(frame.reason)
        is StreamFrame.Pong, is StreamFrame.KeepAlive, is StreamFrame.Subscribed, is StreamFrame.Unknown -> cursor to StreamDecision.Ignore
    }
}

/** Raw signals from one WebSocket connection. */
sealed interface StreamSignal {
    data object Opened : StreamSignal
    data class Frame(val frame: StreamFrame) : StreamSignal
    data class Closed(val code: Int, val reason: String) : StreamSignal
    data class Failure(val error: Throwable, val httpCode: Int?, val body: String?) : StreamSignal
}

object CloseCodes {
    const val UNPAIRED = 4401
    const val REVOKED = 4403
    const val IDLE_TIMEOUT = 4408
}

/**
 * Opens the events WebSocket and exposes it as a cold Flow. Sends the protocol's JSON
 * `{"type":"ping"}` every [pingIntervalMs] (the server closes idle sockets after 60 s).
 * The flow completes after a close/failure signal; reconnecting is the caller's job.
 */
class EventStreamClient(
    private val api: RemoteApi,
    private val pingIntervalMs: Long = 20_000,
    /**
     * The server answers every ping with a pong, so a healthy socket receives something at least
     * every [pingIntervalMs]. Silence for this long means a half-open socket (Wi-Fi/mobile switch,
     * Doze, NAT timeout): the OS would take minutes to notice, and finished tasks would be
     * announced that much too late. Tear it down so the connection loop reconnects at once.
     */
    private val stallTimeoutMs: Long = 50_000,
    /** How long one ping may go unanswered once the socket is suspect (silence, network change). */
    private val probeTimeoutMs: Long = 10_000,
    /**
     * Monotonic, and must not run on while the CPU sleeps (Android's `System.nanoTime` is
     * CLOCK_MONOTONIC): our own ping timer is paused then too, so wall-clock time would read the
     * phone's sleep as a silent server and drop a healthy socket on every wake-up.
     */
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    /**
     * [checks]: each element asks "is this socket still alive?" (the network changed): one ping,
     * and the stream fails if nothing arrives within [probeTimeoutMs]. Cheaper and more accurate
     * than a REST probe, which over the relay would need a tunnel of its own.
     *
     * [keepAliveSec]: the keepalive interval wanted right now, in seconds (0: the default,
     * [pingIntervalMs]). A change is sent to the server (docs/PROTOCOL.md §6, `keepalive`); once
     * the server answers, its Ping frames and our own pings follow the applied interval, and
     * [stallTimeoutMs] grows in proportion. A server that does not answer keeps the default, and
     * so do we: fewer wake-ups while nobody looks at the app, on the same socket.
     */
    fun connect(
        cursor: StreamCursor,
        checks: ReceiveChannel<Unit>? = null,
        keepAliveSec: StateFlow<Int>? = null,
        subscription: StateFlow<EventSubscription>? = null,
    ): Flow<StreamSignal> = callbackFlow {
        val lastRx = java.util.concurrent.atomic.AtomicLong(nowMs())
        val intervalMs = java.util.concurrent.atomic.AtomicLong(pingIntervalMs)
        // The interval changed: the pinger's current wait starts over.
        val retime = Channel<Unit>(Channel.CONFLATED)
        // Streaming text arrives as appended parts (requested in openEvents); OkHttp delivers one
        // socket's messages in order on one thread.
        val deltas = TextDeltaDecoder()
        // Stop at the first undeliverable frame. Drain what is already queued, then reconnect
        // from the consumer's last cursor so the server can replay the rest or request a resync.
        fun offer(signal: StreamSignal) {
            if (trySend(signal).isFailure) channel.close()
        }
        val ws = api.openEvents(cursor.lastSeq, cursor.epoch, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                offer(StreamSignal.Opened)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastRx.set(nowMs())
                val frame = deltas.decode(StreamFrame.parse(text)) ?: return
                if (frame is StreamFrame.KeepAlive) {
                    val applied = (frame.intervalSec.coerceAtMost(MAX_KEEPALIVE_SEC) * 1000).coerceAtLeast(pingIntervalMs)
                    if (intervalMs.getAndSet(applied) != applied) retime.trySend(Unit)
                    return
                }
                if (frame is StreamFrame.Subscribed) return
                offer(StreamSignal.Frame(frame))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                trySend(StreamSignal.Closed(code, reason))
                channel.close()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                trySend(StreamSignal.Closed(code, reason))
                channel.close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val body = runCatching { response?.peekBody(4096)?.string() }.getOrNull()
                trySend(StreamSignal.Failure(t, response?.code, body))
                channel.close()
            }
        })
        val wanted = keepAliveSec?.let { wish ->
            launch {
                // A new socket starts at the server's default: only a different wish is sent.
                var sent = 0
                wish.collect { sec ->
                    if (sec == sent) return@collect
                    sent = sec
                    ws.send("""{"type":"keepalive","intervalSec":${if (sec > 0) sec.toLong() else pingIntervalMs / 1000}}""")
                }
            }
        }
        val subJob = subscription?.let { subFlow ->
            launch {
                // A new socket starts with EventSubscription.ALL: only send when non-default or changed.
                var sent = EventSubscription.ALL
                subFlow.collect { next ->
                    if (next == sent) return@collect
                    sent = next
                    ws.send(next.toWireJson())
                }
            }
        }
        val pinger = launch {
            while (isActive) {
                val interval = intervalMs.get()
                val woke = withTimeoutOrNull(interval) {
                    select<Boolean> {
                        checks?.onReceive { true }
                        retime.onReceive { false }
                    }
                }
                if (woke == false) continue
                val asked = woke == true
                // A quick pong can arrive as soon as send() queues the frame.
                val sentAt = nowMs()
                if (!ws.send("""{"type":"ping"}""")) {
                    trySend(StreamSignal.Failure(java.io.IOException("event stream send failed"), null, null))
                    channel.close()
                    break
                }
                if (!asked && sentAt - lastRx.get() <= stallTimeoutMs * (interval.toDouble() / pingIntervalMs)) continue
                // Suspect: confirm with the ping just sent before giving up on the socket (after a
                // freeze or a long sleep it is usually still fine, and reconnecting costs far more).
                delay(probeTimeoutMs)
                if (lastRx.get() < sentAt) {
                    trySend(StreamSignal.Failure(java.io.IOException("event stream stalled (no pong)"), null, null))
                    channel.close()
                    break
                }
            }
        }
        awaitClose {
            pinger.cancel()
            wanted?.cancel()
            subJob?.cancel()
            ws.close(1000, null)
            ws.cancel()
        }
    }

    private companion object {
        /** The server never applies more (docs/PROTOCOL.md §6); a larger answer is not believed. */
        const val MAX_KEEPALIVE_SEC = 300L
    }
}
