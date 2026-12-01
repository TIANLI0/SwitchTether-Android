package io.github.tianli0.switchtether.connection

import io.github.tianli0.switchtether.FakeConnection
import io.github.tianli0.switchtether.data.PairedDesktop
import io.github.tianli0.switchtether.remote.api.Endpoint
import io.github.tianli0.switchtether.remote.relay.RELAY_HOST
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestWarmthTest {
    private fun online(conn: FakeConnection, host: String): ConnectionState {
        val desktop: PairedDesktop = (conn.state.value as ConnectionState.Online).desktop
        return ConnectionState.Online(desktop, Endpoint(host, 443), null)
    }

    @Test
    fun throughTheRelayTheSocketIsOpenedAtOnceAndKeptWarmUntilTheAppLeaves() = runTest {
        val conn = FakeConnection()
        conn.state.value = online(conn, RELAY_HOST)
        var touches = 0
        val warmth = RequestWarmth(backgroundScope, conn, intervalMs = 15_000) { touches++ }
        warmth.start()
        runCurrent()
        assertEquals(1, touches)
        advanceTimeBy(30_001)
        assertEquals(3, touches)
        warmth.stop()
        advanceTimeBy(60_000)
        assertEquals(3, touches)
    }

    @Test
    fun aDirectConnectionIsOnlyOpenedOnce() = runTest {
        val conn = FakeConnection()
        conn.state.value = online(conn, "192.168.1.20")
        var touches = 0
        val warmth = RequestWarmth(backgroundScope, conn, intervalMs = 15_000) { touches++ }
        warmth.start()
        advanceTimeBy(60_000)
        assertEquals(1, touches)
    }

    @Test
    fun nothingIsSentWhileOfflineAndAFailedTouchDoesNotEndTheLoop() = runTest {
        val conn = FakeConnection()
        val up = online(conn, RELAY_HOST)
        conn.state.value = ConnectionState.Offline((up as ConnectionState.Online).desktop, null, null)
        var touches = 0
        val warmth = RequestWarmth(backgroundScope, conn, intervalMs = 15_000) {
            touches++
            throw java.io.IOException("relay: offline")
        }
        warmth.start()
        advanceTimeBy(60_000)
        assertEquals(0, touches)
        conn.state.value = up
        runCurrent()
        assertEquals(1, touches)
        advanceTimeBy(15_001)
        assertEquals(2, touches)
    }
}
