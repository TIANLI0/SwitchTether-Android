package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.remote.protocol.DelegateBody
import io.github.tianli0.switchtether.remote.protocol.DelegationContext
import io.github.tianli0.switchtether.remote.protocol.DelegationView

/**
 * "@agent" in the composer (docs/PROTOCOL.md §7.16, docs/ANDROID_UI.md §45): the pure rules.
 *
 * Typing "@" at the start of the draft lists the agents the computer can start; picking one turns
 * the "@…" into the composer's delegate chip ([DelegateTarget]), and the next send hands the draft
 * to that agent as a task instead of sending it to this session's agent. "@codex fix it" typed in
 * full (hardware keyboard, paste) does the same with the agent's last settings.
 */

/** The `GET /v1/capabilities` feature of desktops that run delegated tasks. */
const val DELEGATION_FEATURE = "delegation"

/** How many of this session's last turns the task gets as context unless changed. */
const val DEFAULT_RECENT_TURNS = 3

/** Turn counts the delegate sheet offers (0 = none). */
val RECENT_TURN_CHOICES = listOf(0, 1, 3, 5, 10)

/** What the composer's delegate chip holds: the agent and how the task runs. Blank = the agent's default. */
data class DelegateTarget(
    val agent: String,
    val model: String = "",
    val effort: String = "",
    val permissionMode: String = "",
    val recentTurns: Int = DEFAULT_RECENT_TURNS,
    val turnDiff: Boolean = true,
    val uncommitted: Boolean = false,
    /** Return the answer to this session by itself when the task is done. */
    val autoReturn: Boolean = false,
) {
    /** The request for `POST /v1/sessions/{id}/delegations` (the repository sets the command id). */
    fun body(task: String, attachments: List<String>): DelegateBody = DelegateBody(
        commandId = "",
        agent = agent,
        task = task,
        model = model.takeUnless { it.isBlank() || it == "default" },
        effort = effort.takeUnless { it.isBlank() || it == "default" },
        permissionMode = permissionMode.takeUnless { it.isBlank() || it == "default" },
        context = DelegationContext(recentTurns = recentTurns.coerceIn(0, 10), turnDiff = turnDiff, uncommitted = uncommitted),
        attachments = attachments,
        returnMode = if (autoReturn) DelegationView.RETURN_AUTO else DelegationView.RETURN_MANUAL,
    )
}

/** Words after "@" that name an agent, besides its id. */
private val MENTION_NAMES: Map<String, List<String>> = mapOf(
    "claude_code" to listOf("claude", "claudecode", "cc"),
    "codex" to listOf("codex", "gpt", "openai"),
    "opencode" to listOf("opencode", "oc"),
    "agy" to listOf("agy", "antigravity", "gemini"),
    "dsh" to listOf("dsh", "deepseek", "harness"),
)

private fun namesOf(agent: String): List<String> = listOf(agent) + MENTION_NAMES[agent].orEmpty()

/** The word being typed right after a leading "@" (null when the draft does not start with "@" or the word is finished). */
fun mentionQuery(draft: String): String? {
    if (!draft.startsWith("@")) return null
    val word = draft.substring(1)
    return if (word.any { it.isWhitespace() }) null else word
}

/** The offered [agents] a partly typed [query] can mean, in the order offered. */
fun mentionMatches(query: String, agents: List<String>): List<String> {
    val q = query.lowercase()
    return agents.filter { a -> namesOf(a).any { it.startsWith(q) } }
}

/**
 * "@codex fix it" typed in full: the agent the word names (exactly, among [agents]) and the task.
 * Null when it does not start that way, names no offered agent, or has no task after it.
 */
fun parseMention(draft: String, agents: List<String>): Pair<String, String>? {
    if (!draft.startsWith("@")) return null
    val end = draft.indexOfFirst { it.isWhitespace() }.takeIf { it > 1 } ?: return null
    val word = draft.substring(1, end).lowercase()
    val agent = agents.firstOrNull { word in namesOf(it) } ?: return null
    val task = draft.substring(end).trim()
    return if (task.isEmpty()) null else agent to task
}

/** The draft once its leading "@word" became the chip. */
fun withoutMention(draft: String): String {
    if (!draft.startsWith("@")) return draft
    val end = draft.indexOfFirst { it.isWhitespace() }
    return if (end < 0) "" else draft.substring(end).trimStart()
}
