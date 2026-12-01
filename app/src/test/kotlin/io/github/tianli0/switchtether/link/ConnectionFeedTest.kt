package io.github.tianli0.switchtether.link

import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.data.PairedDesktop
import io.github.tianli0.switchtether.remote.api.Endpoint
import io.github.tianli0.switchtether.remote.events.StreamFrame
import io.github.tianli0.switchtether.remote.relay.RELAY_HOST
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionFeedTest {
    private val desktop = PairedDesktop(
        serverId = "desk", name = "PC", fingerprint = "pin", hosts = emptyList(), lastGoodHost = null, port = 443,
        deviceId = "phone", identityAlias = "key", stepUpAlias = null, stepUpEnabled = false, pairedAtMs = 0,
        relaySecret = "local-only",
    )

    private fun online(desktop: PairedDesktop = this.desktop) =
        ConnectionState.Online(desktop, Endpoint(RELAY_HOST, 443), null)

    private fun event(seq: Long, content: String = "data") =
        StreamFrame.Event(seq, "epoch", "", "session.event", JsonPrimitive(content))

    @Test
    fun resubscribeReadsTheMissingEventsFromTheSameOwnerInOrder() = runTest {
        val feed = ConnectionFeed()
        feed.update(online())
        val initial = feed.read(null, 0)
        assertTrue(initial.resync)
        assertEquals(LinkConnectionPhase.ONLINE, initial.status.phase)
        assertFalse(LinkProtocol.encodeConnection(initial).contains("local-only"))
        feed.event(desktop.deviceId, event(3))
        feed.event(desktop.deviceId, event(5))
        val resumed = feed.read(initial.source, initial.revision)
        assertFalse(resumed.resync)
        assertEquals(initial.source, resumed.source)
        assertEquals(listOf(3L, 5L), resumed.events.map { it.seq })
        assertEquals(resumed, LinkProtocol.decodeConnection(LinkProtocol.encodeConnection(resumed)))
    }

    @Test
    fun oversizedEventAndMissedHistoryBecomeResyncs() = runTest {
        val feed = ConnectionFeed()
        feed.update(online())
        val initial = feed.read(null, 0)
        feed.event(desktop.deviceId, event(1, "x".repeat(100_000)))
        val oversized = feed.read(initial.source, initial.revision)
        assertTrue(oversized.resync)
        assertTrue(oversized.events.isEmpty())
        repeat(550) { feed.event(desktop.deviceId, event(it + 2L)) }
        assertTrue(feed.read(oversized.source, oversized.revision).resync)
    }

    @Test
    fun anotherPairingOrProcessCannotReplayTheOldDesktopEvents() = runTest {
        val feed = ConnectionFeed()
        feed.update(online())
        val first = feed.read(null, 0)
        feed.event(desktop.deviceId, event(1))
        feed.update(online(desktop.copy(deviceId = "other")))
        feed.event(desktop.deviceId, event(2))
        val replaced = feed.read(first.source, first.revision)
        assertTrue(replaced.resync)
        assertTrue(replaced.events.isEmpty())
        assertEquals("other", replaced.status.deviceId)
        val restarted = ConnectionFeed().read(replaced.source, replaced.revision)
        assertTrue(restarted.resync)
        assertNotEquals(replaced.source, restarted.source)
    }

    /** After (re)binding the UI asks without waiting: an unchanged feed answers at once, not after 7 s. */
    @Test
    fun aReadWithoutWaitAnswersAtOnceWhenNothingChanged() = runTest {
        val feed = ConnectionFeed()
        feed.update(online())
        val initial = feed.read(null, 0)
        val started = testScheduler.currentTime
        val again = feed.read(initial.source, initial.revision, wait = false)
        assertEquals(started, testScheduler.currentTime)
        assertFalse(again.resync)
        assertEquals(initial.revision, again.revision)
        assertEquals(LinkConnectionPhase.ONLINE, again.status.phase)
    }
}
