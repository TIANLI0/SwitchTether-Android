package io.github.tianli0.switchtether

import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.sessions.SUBAGENT_AGENTS
import io.github.tianli0.switchtether.ui.sessions.SlashAction
import io.github.tianli0.switchtether.ui.sessions.SlashEntry
import io.github.tianli0.switchtether.ui.sessions.builtinSlashCommands
import io.github.tianli0.switchtether.ui.sessions.fallbackEfforts
import io.github.tianli0.switchtether.ui.sessions.forAgent
import io.github.tianli0.switchtether.ui.sessions.launcherAgents
import io.github.tianli0.switchtether.ui.sessions.shortModelName
import io.github.tianli0.switchtether.ui.sessions.supportsEffort
import io.github.tianli0.switchtether.ui.sessions.supportsSlashCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OpenCode ("opencode") sessions: started from the phone when the desktop can, with its commands. */
class OpenCodeAppsTest {
    @Test
    fun launcherOffersOpenCodeOnlyWhenTheDesktopCanStartIt() {
        assertFalse("opencode" in launcherAgents(setOf("managed_sessions", "managed_agy")))
        assertEquals(
            listOf("claude_code", "codex", "dsh", "agy", "opencode"),
            launcherAgents(setOf("managed_sessions", "managed_agy", "managed_opencode")),
        )
        assertEquals("OpenCode", Formatters.agentLabel("opencode"))
        assertTrue("opencode" in SUBAGENT_AGENTS)
    }

    @Test
    fun effortsComeFromEachModel() {
        // Variants differ per model: nothing generic before the desktop's list arrives.
        assertEquals(emptyList<String>(), fallbackEfforts("opencode"))
        assertFalse(supportsEffort("opencode"))
        assertEquals("claude-sonnet-4.6", shortModelName("github-copilot/claude-sonnet-4.6"))
        assertEquals("deepseek-v4.1-flash-free", shortModelName("opencode/deepseek-v4.1-flash-free"))
    }

    @Test
    fun slashCommandsArePhoneScreensOrMessages() {
        assertTrue(supportsSlashCommands("opencode"))
        val names = builtinSlashCommands("opencode").map { it.name }
        assertTrue("compact" in names && "model" in names && "init" in names)
        val fromDesktop = listOf(
            SlashEntry("compact", description = "Compact the conversation"),
            SlashEntry("review", description = "review changes", argumentHint = "<arguments>"),
            SlashEntry("model", description = "model"),
        )
        val mapped = forAgent(fromDesktop, "opencode").associateBy { it.name }
        assertEquals(SlashAction.SEND, mapped.getValue("compact").action)
        assertEquals(SlashAction.INSERT, mapped.getValue("review").action)
        assertEquals(null, mapped.getValue("model").action)
    }
}
