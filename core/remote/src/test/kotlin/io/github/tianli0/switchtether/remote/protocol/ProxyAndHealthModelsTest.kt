package io.github.tianli0.switchtether.remote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyAndHealthModelsTest {
    @Test
    fun parsesProxyStatusSnakeCaseAndTargets() {
        val json = ProtocolJson.parseToJsonElement(
            """
            {
              "running": true,
              "address": "127.0.0.1",
              "port": 15721,
              "active_connections": 2,
              "total_requests": 140,
              "success_requests": 138,
              "failed_requests": 2,
              "success_rate": 98.57,
              "uptime_seconds": 3665,
              "current_provider": "Anthropic Direct",
              "failover_count": 1,
              "active_targets": [
                {"app_type": "claude", "provider_name": "Anthropic Direct", "provider_id": "p1"},
                {"app_type": "codex", "provider_name": "OpenAI", "provider_id": "p2"}
              ]
            }
            """.trimIndent(),
        )
        val view = ProxyStatusView.parse(json)
        assertTrue(view.running)
        assertEquals("127.0.0.1", view.address)
        assertEquals(15721, view.port)
        assertEquals(2, view.activeConnections)
        assertEquals(140L, view.totalRequests)
        assertEquals(98.57, view.successRate ?: 0.0, 0.01)
        assertEquals(3665L, view.uptimeSeconds)
        assertEquals("Anthropic Direct", view.currentProvider)
        assertEquals(1L, view.failoverCount)
        assertEquals(2, view.activeTargets.size)
        assertEquals("claude", view.activeTargets[0].appType)
        assertEquals("Anthropic Direct", view.activeTargets[0].providerName)
    }

    @Test
    fun parsesHealthViewBackendAndAgents() {
        val json = ProtocolJson.parseToJsonElement(
            """
            {
              "backendAvailable": true,
              "backend": {
                "database": "ok",
                "proxyRunning": true
              },
              "agents": {
                "claudeBin": "/usr/local/bin/claude",
                "claudeDir": true,
                "codexBin": "/usr/local/bin/codex",
                "codexHome": true,
                "dshBin": null,
                "dshHome": false,
                "agyBin": "/usr/local/bin/agy",
                "opencodeBin": "",
                "opencodeDb": false,
                "managedSessions": 3,
                "loadedSessions": 12
              }
            }
            """.trimIndent(),
        )
        val view = HealthView.parse(json)
        assertTrue(view.backendAvailable)
        assertEquals("ok", view.database)
        assertEquals(true, view.proxyRunning)
        assertEquals(3, view.managedSessions)
        assertEquals(12, view.loadedSessions)
        assertEquals(5, view.agents.size)
        assertTrue(view.agents.first { it.agent == "claude_code" }.binaryFound)
        assertEquals(true, view.agents.first { it.agent == "claude_code" }.dataPresent)
        assertFalse(view.agents.first { it.agent == "dsh" }.binaryFound)
        assertFalse(view.agents.first { it.agent == "opencode" }.binaryFound)
    }
}
