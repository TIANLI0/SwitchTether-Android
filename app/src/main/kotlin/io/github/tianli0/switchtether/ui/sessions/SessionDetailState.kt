package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tianli0.switchtether.connection.ConnectionController
import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.data.DraftStore
import io.github.tianli0.switchtether.data.OutgoingJournal
import io.github.tianli0.switchtether.remote.command.CommandStatus
import io.github.tianli0.switchtether.domain.SessionChange
import io.github.tianli0.switchtether.domain.SessionRepository
import io.github.tianli0.switchtether.domain.createdSession
import io.github.tianli0.switchtether.connection.ConnectionManager
import io.github.tianli0.switchtether.remote.command.CommandOutcome
import io.github.tianli0.switchtether.remote.command.newCommandId
import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.Capability
import io.github.tianli0.switchtether.remote.protocol.SessionDetail
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.remote.session.ClaudeTools
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.common.CommandTracker
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.UiError
import io.github.tianli0.switchtether.ui.common.loadable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** System subtypes that carry no information for the user (bookkeeping from the agent runtime). */
val HIDDEN_SYSTEM_SUBTYPES = setOf("thinking_tokens", "commands_changed", "status", "dev_intent", "hook_response", "hook_started")

/** `system` rows without text (or whose text only repeats the subtype) and known noise are hidden. */
fun isLowValueSystem(e: AgentEvent): Boolean {
    if (e.kind != "system") return false
    val subtype = e.data.str("subtype").orEmpty()
    val text = e.data.str("text").orEmpty().trim()
    return subtype in HIDDEN_SYSTEM_SUBTYPES || text.isEmpty() || text == subtype ||
        (subtype == "info" && text == "Conversation title updated")
}

/** Id of the rolling status event the desktop updates in place (shown in the header). */
const val ROLLING_STATUS_ID = "status:current"

data class PayloadState(val text: String, val loading: Boolean, val complete: Boolean, val error: String?)

/** "Rewind files to before this message": dry run first, then the confirmed restore. */
data class RewindState(
    val userMessageId: String,
    val loading: Boolean = true,
    val preview: io.github.tianli0.switchtether.remote.session.RewindResult? = null,
    val error: String? = null,
    val applying: Boolean = false,
)

/** One-shot feedback of a Claude Code session tool used from the conversation (shown as a toast). */
sealed interface ToolNotice {
    data object Withdrawn : ToolNotice
    data object WithdrawTooLate : ToolNotice
    data object Backgrounded : ToolNotice
    data object NotBackgrounded : ToolNotice
    data object JournalFailed : ToolNotice
    data class Rewound(val files: Int) : ToolNotice
    data class Failed(val message: String) : ToolNotice
}

data class SessionDetailState(
    val sessionId: String,
    val detail: Loadable<SessionDetail> = Loadable.Loading,
    val events: Loadable<Unit> = Loadable.Loading,
    val log: AgentEventLog = AgentEventLog.EMPTY,
    /** Usage of the loaded turns (cost sheet, one usage line per turn); null = none reported. */
    val usage: SessionUsageBreakdown? = null,
    val items: ImmutableList<RenderItem> = persistentListOf(),
    /** [items] folded into chat rows and "N steps" blocks (see [buildTimeline]). */
    val timeline: ImmutableList<TimelineRow> = persistentListOf(),
    /** Keys of approval/question rows still waiting for an answer. */
    val pending: ImmutableList<String> = persistentListOf(),
    val collapsed: ImmutableSet<String> = persistentSetOf(),
    val expandedSteps: ImmutableSet<String> = persistentSetOf(),
    val hasMoreBefore: Boolean = false,
    val loadingOlder: Boolean = false,
    /** The last page of older events could not be read: the list offers a retry instead of loading again by itself. */
    val olderFailed: Boolean = false,
    val connection: ConnectionState = ConnectionState.Unpaired,
    val draft: String = "",
    /** Images attached to the current draft (encoded base64, sent once on send). */
    val attachedImages: ImmutableList<io.github.tianli0.switchtether.remote.protocol.ImageInput> = persistentListOf(),
    /** Files attached to the current draft, uploaded to the computer as soon as they are picked. */
    val draftAttachments: ImmutableList<DraftAttachment> = persistentListOf(),
    /** Managed session created by "continue on phone" (navigate to it once). */
    val continuedAs: io.github.tianli0.switchtether.remote.protocol.SessionSummary? = null,
    /** Messages sent from this phone and not echoed by the desktop yet (optimistic bubbles). */
    val outgoing: ImmutableList<OutgoingMessage> = persistentListOf(),
    /** "正在回复…" row after the user's latest message. */
    val typing: Boolean = false,
    /** Bumped on every send: the list jumps to the newest message. */
    val sendTick: Int = 0,
    /** Our message was echoed and the agent has not answered yet. */
    val awaitingReply: Boolean = false,
    /** Models / effort levels for the model sheet (loaded when it opens). */
    val modelOptions: io.github.tianli0.switchtether.remote.protocol.ModelOptions? = null,
    /** [modelOptions] is being read / could not be read (the model sheet says so). */
    val modelOptionsLoading: Boolean = false,
    val modelOptionsFailed: Boolean = false,
    /** Permission mode being switched to (Claude Code session tools). */
    val permissionPending: String? = null,
    val permissionError: String? = null,
    /** Tool calls being moved to the background (tool use ids). */
    val backgrounding: ImmutableSet<String> = persistentSetOf(),
    val rewind: RewindState? = null,
    val notice: ToolNotice? = null,
    /** Slash commands the running agent reported ("Slash commands" block of the view model; rules in SlashCommands.kt). */
    val desktopSlashCommands: ImmutableList<io.github.tianli0.switchtether.remote.session.SlashCommand> = persistentListOf(),
    /**
     * Set while the conversation shown is an offline snapshot ("离线快照 · 10:42"): from the phone's
     * memory, or kept from the moment the connection dropped. Null once a live load replaced it.
     */
    val snapshotAtMs: Long? = null,
    /** Display data from the cache while the desktop's access and tools are loading. */
    val detailFromCache: Boolean = false,
    /** Offline and nothing of this conversation is on the phone: shown instead of a spinner. */
    val notInSnapshot: Boolean = false,
    /** Agents a task can be handed to from here ("@" in the composer); empty = the computer cannot (§7.16). */
    val delegationAgents: ImmutableList<String> = persistentListOf(),
    /** The composer's "@agent" chip: the next send hands the draft to that agent. */
    val delegateTarget: DelegateTarget? = null,
    /** Models / effort levels / permission modes of [delegateTarget]'s agent (its sheet). */
    val delegateOptions: io.github.tianli0.switchtether.remote.protocol.ModelOptions? = null,
    val delegateOptionsLoading: Boolean = false,
    val delegateOptionsFailed: Boolean = false,
    /** A delegation is being sent (fingerprint, request): the send key spins and takes no second tap. */
    val delegating: Boolean = false,
    /** Composer `#file` / `@file` autocomplete suggestions from the session's working directory. */
    val fileSuggestions: List<FileMentionSuggestion> = emptyList(),
    val fileSuggestionsLoading: Boolean = false,
    /** Active Codex thread goal docked directly above the composer (null when unset or cleared). */
    val codexGoal: CodexGoalState? = null,
    /** Active plan docked directly above the composer (null when none or finished in an earlier turn). */
    val dockedPlan: DockedPlanState? = null,
) {
    /** A task can be handed to another agent from this session: it has a folder and the computer is reachable. */
    val canDelegate: Boolean get() = online && !detailFromCache && delegationAgents.isNotEmpty() &&
        detail.valueOrNull?.summary?.let { !it.cwd.isNullOrBlank() && !it.id.startsWith("starting:") } == true

    /** The agents the "@…" being typed can mean (empty when there is nothing to offer). */
    fun mentionSuggestionsFor(draft: String): List<String> {
        if (!canDelegate || delegateTarget != null) return emptyList()
        val q = mentionQuery(draft) ?: return emptyList()
        return mentionMatches(q, delegationAgents)
    }

    val online: Boolean get() = connection is ConnectionState.Online
    fun cap(c: Capability): CapStatus = detail.valueOrNull?.capabilities?.status(c) ?: CapStatus.UNKNOWN
    val canSend: Boolean get() = online && cap(Capability.SEND_MESSAGE).usable

    /** Offline but the session could take messages when last seen: a send waits for the connection. */
    val canQueue: Boolean get() = !online && connection !is ConnectionState.Unpaired && cap(Capability.SEND_MESSAGE).usable &&
        detail.valueOrNull?.summary?.isLive == true
    val canInterrupt: Boolean get() = online && cap(Capability.INTERRUPT).usable

    /** The agent process can be ended from the phone: only a live session SwitchTether started.
     *  Never an attached / taken-over one: that process belongs to the user's IDE or terminal. */
    val canStop: Boolean get() = online && !detailFromCache && detail.valueOrNull?.summary?.let { it.isLive && (it.managed || it.origin == "managed") } == true

    /** Model and effort can be changed from the phone: a session it controls (also one taken over
     *  with the opt-in hook), or a conversation that is not running, for the resume that the next
     *  message starts. The desktop's capability decides. */
    val canChangeModel: Boolean get() = online && cap(Capability.CHANGE_MODEL).usable

    /** Not running anywhere: the next message resumes the conversation on the computer (same id). */
    val resumesOnSend: Boolean get() = canSend && detail.valueOrNull?.summary?.let { !it.isLive } == true
    val rollingStatus: AgentEvent? get() = log[ROLLING_STATUS_ID]

    /** Claude Code session tools (permission mode, context, plan, MCP, /btw, rewind, …) are offered. */
    val claudeTools: Boolean get() = detail.valueOrNull?.let { it.claudeTools && it.summary.isLive } == true

    /** Observed Claude Code session: only the read-only tools (plan, export, task output). */
    val claudeReadTools: Boolean get() = !claudeTools && detail.valueOrNull?.claudeReadTools == true

    /** Not running anywhere: the permission mode chosen now applies when a message resumes it. */
    val resumable: Boolean get() = detail.valueOrNull?.resumable == true

    /** Tools that act on the running process also need the connection. */
    val canUseClaudeTools: Boolean get() = online && claudeTools

    /** Permission modes the desktop offers for this session (Claude Code and Codex alike). */
    val permissionModes: List<io.github.tianli0.switchtether.remote.protocol.PermissionModeOption>
        get() = detail.valueOrNull?.permissionModes.orEmpty()

    /** The mode is shown and can be picked: a running session the phone controls, or a conversation
     *  that is not running (the mode then applies when a message resumes it). Older desktops send
     *  no list: a Claude Code session with its tools still gets Claude Code's modes. */
    val hasPermissionModes: Boolean get() = permissionModes.isNotEmpty() || claudeTools
    val canPickPermission: Boolean get() = online && hasPermissionModes &&
        (detail.valueOrNull?.summary?.isLive == true || resumable)

    /** One session tool is offered (Claude Code's all of them; Codex / Antigravity those in `sessionTools`,
     *  plus read-only tools on observed sessions). */
    fun hasSessionTool(action: String): Boolean {
        if (claudeTools) return true
        val d = detail.valueOrNull ?: return false
        if ((d.summary.isLive || d.claudeReadTools || d.resumable) && action in d.sessionTools) return true
        if (claudeReadTools && action in setOf(ClaudeTools.PLAN, ClaudeTools.EXPORT, ClaudeTools.TASK_OUTPUT)) return true
        return false
    }

    /** Whether the Session Tools page has any section to display for this session. */
    val hasAnyToolsPage: Boolean
        get() = claudeTools || claudeReadTools || hasPermissionModes ||
            listOf(
                ClaudeTools.CONTEXT_USAGE,
                ClaudeTools.PLAN,
                ClaudeTools.MCP_STATUS,
                ClaudeTools.SIDE_QUESTION,
                ClaudeTools.RENAME,
                ClaudeTools.EXPORT,
            ).any(::hasSessionTool)

    /**
     * "Continue on phone": offered only when the desktop advertises `capabilities.continueSession`
     * (external Claude Code / Codex sessions) and the phone cannot already drive the session.
     */
    val canOfferContinue: Boolean get() {
        val d = detail.valueOrNull ?: return false
        return d.capabilities.continueSession != null && !canSend && d.summary.controlLevel != io.github.tianli0.switchtether.remote.protocol.ControlLevel.FULL
    }

    /** Claude sessions may also be forked (a copy that leaves the original transcript untouched). */
    val canFork: Boolean get() {
        val d = detail.valueOrNull ?: return false
        return online && d.capabilities.continueSession != null && d.summary.agent.let { it == "claude_code" || it == "claude" } &&
            d.summary.controlLevel != io.github.tianli0.switchtether.remote.protocol.ControlLevel.FULL
    }

    /** The desktop refuses to fork a session whose original is mid-turn. */
    val originalBusy: Boolean get() = detail.valueOrNull?.summary?.let { it.isLive && it.status == "busy" } == true

    /** The turn whose usage line is the `usage` event with this id (one line per turn, §44). */
    val turnUsage: Map<String, TurnUsage> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        usage?.turns?.associateBy { it.lastEventId }.orEmpty()
    }

    /** Rebuild derived rows after the log / collapse / expansion state changed. */
    fun derive(
        log: AgentEventLog = this.log,
        collapsed: Set<String> = this.collapsed,
        expandedSteps: Set<String> = this.expandedSteps,
        outgoing: List<OutgoingMessage> = this.outgoing,
    ): SessionDetailState {
        // Sub-agents are not drawn in the conversation: they open on their own page.
        val usage = if (log === this.log && this.usage != null) this.usage else sessionUsageBreakdown(log.events, detail.valueOrNull?.summary?.agent)
        val usageLines = usage?.turns?.mapTo(HashSet()) { it.lastEventId }
        val items = withoutRepeatedNotices(
            withoutSubagentRows(
                log.renderItems(collapsed).filter {
                    it.event.id != ROLLING_STATUS_ID && it.event.id != CODEX_GOAL_ID && !isLowValueSystem(it.event)
                },
                log.events,
            ),
        ).filter { usageLines == null || it.event.kind != io.github.tianli0.switchtether.remote.protocol.EventKinds.USAGE || it.event.id in usageLines }
        val codexGoal = extractCodexGoal(log)
        val dockedPlan = extractDockedPlan(log)
        val pendingOut = reconcileOutgoing(outgoing, log)
        val busy = detail.valueOrNull?.summary?.let { it.isLive && it.status == "busy" } == true
        // One of our bubbles was just echoed: keep "正在回复…" even if the summary still says idle.
        val echoed = pendingOut.size < outgoing.size
        val awaiting = (awaitingReply || echoed) && !agentRepliedAfterLastUser(items)
        return copy(
            outgoing = pendingOut.toImmutableList(),
            awaitingReply = awaiting,
            typing = showTypingRow(items, pendingOut, busy || awaiting),
            log = log,
            usage = usage,
            collapsed = collapsed.toImmutableSet(),
            expandedSteps = expandedSteps.toImmutableSet(),
            items = items.toImmutableList(),
            timeline = buildTimeline(items, expandedSteps),
            pending = if (detail.valueOrNull?.summary?.isLive == true && !detailFromCache) pendingRequestKeys(items).toImmutableList() else persistentListOf(),
            codexGoal = codexGoal,
            dockedPlan = dockedPlan,
        )
    }
}

