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
    return subtype in HIDDEN_SYSTEM_SUBTYPES || text.isEmpty() || text == subtype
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
    val items: List<RenderItem> = emptyList(),
    /** [items] folded into chat rows and "N steps" blocks (see [buildTimeline]). */
    val timeline: List<TimelineRow> = emptyList(),
    /** Keys of approval/question rows still waiting for an answer. */
    val pending: List<String> = emptyList(),
    val collapsed: Set<String> = emptySet(),
    val expandedSteps: Set<String> = emptySet(),
    val hasMoreBefore: Boolean = false,
    val loadingOlder: Boolean = false,
    /** The last page of older events could not be read: the list offers a retry instead of loading again by itself. */
    val olderFailed: Boolean = false,
    val connection: ConnectionState = ConnectionState.Unpaired,
    val draft: String = "",
    /** Images attached to the current draft (encoded base64, sent once on send). */
    val attachedImages: List<io.github.tianli0.switchtether.remote.protocol.ImageInput> = emptyList(),
    /** Files attached to the current draft, uploaded to the computer as soon as they are picked. */
    val draftAttachments: List<DraftAttachment> = emptyList(),
    /** Managed session created by "continue on phone" (navigate to it once). */
    val continuedAs: io.github.tianli0.switchtether.remote.protocol.SessionSummary? = null,
    /** Messages sent from this phone and not echoed by the desktop yet (optimistic bubbles). */
    val outgoing: List<OutgoingMessage> = emptyList(),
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
    val backgrounding: Set<String> = emptySet(),
    val rewind: RewindState? = null,
    val notice: ToolNotice? = null,
    /** Slash commands the running agent reported ("Slash commands" block of the view model; rules in SlashCommands.kt). */
    val desktopSlashCommands: List<io.github.tianli0.switchtether.remote.session.SlashCommand> = emptyList(),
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
    val delegationAgents: List<String> = emptyList(),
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
                log.renderItems(collapsed).filter { it.event.id != ROLLING_STATUS_ID && !isLowValueSystem(it.event) },
                log.events,
            ),
        ).filter { usageLines == null || it.event.kind != io.github.tianli0.switchtether.remote.protocol.EventKinds.USAGE || it.event.id in usageLines }
        val pendingOut = reconcileOutgoing(outgoing, log)
        val busy = detail.valueOrNull?.summary?.let { it.isLive && it.status == "busy" } == true
        // One of our bubbles was just echoed: keep "正在回复…" even if the summary still says idle.
        val echoed = pendingOut.size < outgoing.size
        val awaiting = (awaitingReply || echoed) && !agentRepliedAfterLastUser(items)
        return copy(
            outgoing = pendingOut,
            awaitingReply = awaiting,
            typing = showTypingRow(items, pendingOut, busy || awaiting),
            log = log,
            usage = usage,
            collapsed = collapsed,
            expandedSteps = expandedSteps,
            items = items,
            timeline = buildTimeline(items, expandedSteps),
            pending = if (detail.valueOrNull?.summary?.isLive == true && !detailFromCache) pendingRequestKeys(items) else emptyList(),
        )
    }
}

@OptIn(FlowPreview::class)
class SessionDetailViewModel(
    private val sessionId: String,
    private val conn: ConnectionController,
    private val repo: SessionRepository,
    private val drafts: DraftStore,
    /** Tells the notifier about the phone's own actions (no echo notification). */
    private val onLocalAction: (String, io.github.tianli0.switchtether.remote.notify.LocalAction) -> Unit = { _, _ -> },
    /** Reads picked files for upload (tests run it on their own dispatcher). */
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
    /**
     * Where streamed events are folded into the timeline. The app passes `Dispatchers.Default`: a long
     * session rebuilds thousands of rows per update, which on the main thread dropped frames on every
     * streamed event and made opening a busy session an ANR. Null (tests) applies each event at once.
     */
    private val liveDispatcher: kotlinx.coroutines.CoroutineDispatcher? = null,
    /** Biometric step-up for a scope (true = granted); null (tests) leaves it to the desktop. */
    private val stepUp: (suspend (String) -> Boolean)? = null,
    /** Attachment uploads run as user-initiated data transfer jobs in the app (docs/ANDROID_UI.md §36). */
    private val transfers: io.github.tianli0.switchtether.transfer.TransferRunner = io.github.tianli0.switchtether.transfer.DirectTransfers,
    private val openJournal: (suspend (String) -> OutgoingJournal.Conversation?)? = null,
) : ViewModel() {
    /** Streamed events waiting for the next batch (see [liveDispatcher]). */
    private val liveInbox = kotlinx.coroutines.channels.Channel<AgentEvent>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    private val _state = MutableStateFlow(SessionDetailState(sessionId, connection = conn.state.value))
    val state: StateFlow<SessionDetailState> = _state.asStateFlow()

    /** Full outputs loaded on demand via the payload endpoint (memory only). */
    val payloads = mutableStateMapOf<String, PayloadState>()

    /** Which reasoning blocks are still going on and how long finished ones took (as seen live). */
    val thinkingClock = ThinkingClock()

    /** Branch lines of Claude Code sub-agents (agent id → latest steps), see [loadSubagentPreview]. */
    val subagentPreviews = mutableStateMapOf<String, io.github.tianli0.switchtether.ui.sessions.render.SubagentPreview>()
    private val previewFetchedAt = HashMap<String, Long>()
    private val previewInFlight = HashSet<String>()

    /** Fetches a sub-agent's latest steps; at most once per 2.5 s per agent, never twice at once. */
    fun loadSubagentPreview(agentId: String) {
        val now = System.currentTimeMillis()
        if (agentId in previewInFlight || now - (previewFetchedAt[agentId] ?: 0L) < 2_500) return
        previewInFlight += agentId
        previewFetchedAt[agentId] = now
        viewModelScope.launch {
            try {
                val page = repo.subagentEvents(sessionId, agentId, 200)
                subagentPreviews[agentId] = io.github.tianli0.switchtether.ui.sessions.render.SubagentPreview.of(page.events)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (subagentPreviews[agentId] == null) {
                    subagentPreviews[agentId] = io.github.tianli0.switchtether.ui.sessions.render.SubagentPreview(emptyList(), 0, error = true)
                }
            } finally {
                previewInFlight -= agentId
            }
        }
    }

    private val uploadJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val outgoingAttachments = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /**
     * Attaches a picked file: it is uploaded to the computer at once (progress on its chip), so
     * sending is instant. The agent receives it as a path on the computer.
     */
    fun addAttachment(name: String, size: Long, mediaType: String?, localUri: String? = null, open: () -> java.io.InputStream?) {
        val st = _state.value
        if (st.draftAttachments.size >= MAX_ATTACHMENTS) return
        val a = DraftAttachment(newCommandId(), name.ifBlank { "file" }, size, mediaType, localUri = localUri)
        if (size > MAX_ATTACHMENT_BYTES || size <= 0) {
            val failure = if (size <= 0) AttachmentFailure.EMPTY else AttachmentFailure.TOO_LARGE
            _state.update { it.copy(draftAttachments = it.draftAttachments + a.copy(failure = failure)) }
            return
        }
        _state.update { it.copy(draftAttachments = it.draftAttachments + a) }
        uploadJobs[a.localId] = viewModelScope.launch {
            transfers.run(io.github.tianli0.switchtether.transfer.TransferKind.ATTACHMENT_UPLOAD, a.name, size) { ticket ->
                var attachmentId: String? = null
                try {
                    val begun = repo.beginAttachment(sessionId, a.name, size, mediaType)
                    attachmentId = begun.attachmentId
                    ticket.ref(io.github.tianli0.switchtether.transfer.RemoteRef(sessionId = sessionId, attachmentId = begun.attachmentId))
                    updateAttachment(a.localId) { it.copy(attachmentId = begun.attachmentId) }
                    var complete = false
                    kotlinx.coroutines.withContext(ioDispatcher) {
                        (open() ?: throw java.io.IOException("cannot read the file")).use { input ->
                            val buf = ByteArray(ATTACHMENT_CHUNK)
                            var offset = 0L
                            while (true) {
                                var n = 0
                                while (n < buf.size) {
                                    val r = input.read(buf, n, buf.size - n)
                                    if (r < 0) break
                                    n += r
                                }
                                if (n == 0) break
                                val v = repo.uploadAttachmentChunk(sessionId, begun.attachmentId, offset, buf.copyOf(n))
                                offset = v.received
                                complete = v.complete
                                ticket.progress(v.received, size)
                                updateAttachment(a.localId) { it.copy(sent = v.received) }
                                if (complete || n < buf.size) break
                            }
                        }
                    }
                    updateAttachment(a.localId) {
                        if (complete) it.copy(ready = true) else it.copy(failure = AttachmentFailure.FAILED, detail = "the file changed while it was read")
                    }
                    if (!complete) ticket.fail("the file changed while it was read")
                } catch (e: CancellationException) {
                    // Cancelled from outside the chip (the transfer notification, the system stopping the job,
                    // the page going away): drop the chip and the partial upload. A chip the user removed is
                    // already gone and its upload already discarded.
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { dropCancelledUpload(a.localId, attachmentId) }
                    throw e
                } catch (e: Exception) {
                    val old = (e as? io.github.tianli0.switchtether.remote.api.ApiException)?.httpStatus == 404
                    val detail = UiError.from(e).detail ?: e.message
                    updateAttachment(a.localId) { it.copy(failure = if (old) AttachmentFailure.OLD_DESKTOP else AttachmentFailure.FAILED, detail = detail) }
                    ticket.fail(e.javaClass.simpleName)
                } finally {
                    uploadJobs.remove(a.localId)
                }
            }
        }
    }

    private suspend fun dropCancelledUpload(localId: String, attachmentId: String?) {
        if (_state.value.draftAttachments.none { it.localId == localId }) return
        _state.update { st -> st.copy(draftAttachments = st.draftAttachments.filterNot { it.localId == localId }) }
        if (attachmentId != null) runCatching { repo.cancelAttachment(sessionId, attachmentId) }
    }

    fun removeAttachment(localId: String) {
        val a = _state.value.draftAttachments.firstOrNull { it.localId == localId } ?: return
        uploadJobs.remove(localId)?.cancel()
        _state.update { st -> st.copy(draftAttachments = st.draftAttachments.filterNot { it.localId == localId }) }
        a.attachmentId?.let { id -> viewModelScope.launch { repo.cancelAttachment(sessionId, id) } }
    }

    private fun updateAttachment(localId: String, f: (DraftAttachment) -> DraftAttachment) {
        _state.update { st -> st.copy(draftAttachments = st.draftAttachments.map { if (it.localId == localId) f(it) else it }) }
    }

    /** Bounded in-memory LRU cache of downloaded local images (never written to disk). */
    private val imageCacheLock = Any()
    private val imageCache = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var imageCacheBytes = 0L
    private val outgoingImages = java.util.concurrent.ConcurrentHashMap<String, List<io.github.tianli0.switchtether.remote.protocol.ImageInput>>()

    val commands = CommandTracker(viewModelScope) { repo.commandStatus(it) }

    private val _draft = MutableStateFlow("")
    /** Composer draft held outside [SessionDetailState] so keystrokes recompose only the composer. */
    val draft: StateFlow<String> = _draft.asStateFlow()
    private val draftFlow = MutableStateFlow<String?>(null)
    private var loadJob: Job? = null
    /** Tail of the FIFO send chain so slash commands and consecutive messages always reach the desktop in order. */
    private var lastDeliverJob: Job? = null
    private val journalReady = kotlinx.coroutines.CompletableDeferred<OutgoingJournal.Conversation?>()
    private val journalIds = mutableSetOf<String>()
    private var lastEnqueueJob: Job? = null
    private var savingComposer = false

    /** Live events that arrive while [load] fetches the newest page: re-applied over that page. */
    private var liveDuringLoad: MutableList<AgentEvent>? = null

    /** Bumped whenever [load] replaces the log: an older page fetched for the previous log is dropped. */
    private var logGeneration = 0

    init {
        if (openJournal != null) restoreOutgoing(openJournal)
        viewModelScope.launch {
            _state.map { it.online && it.outgoing.any { msg -> msg.status == OutgoingStatus.VERIFYING } }
                .distinctUntilChanged().collectLatest { checking ->
                    if (checking) verifyOutgoing()
                }
        }
        // Where the conversation stood last time, at once (replaced by the first successful load).
        viewModelScope.launch {
            val presentation = runCatching { repo.cachedPresentation(sessionId) }.getOrNull()
            val cachedList = if (presentation == null) runCatching { repo.cachedList() }.getOrNull() else null
            val cachedSummary = presentation?.summary ?: cachedList?.items?.firstOrNull { it.id == sessionId }
            val savedAt = presentation?.savedAtMs ?: cachedList?.savedAtMs
            _state.update { st ->
                val cachedOptions = st.modelOptions ?: presentation?.modelOptions
                if (st.detail is Loadable.Ready || cachedSummary == null || savedAt == null) {
                    st.copy(modelOptions = cachedOptions)
                } else {
                    st.copy(
                        detail = Loadable.Ready(SessionDetail(
                            cachedSummary,
                            io.github.tianli0.switchtether.remote.protocol.SessionCapabilities(readHistory = "VERIFIED"),
                            emptyList(),
                            permissionMode = presentation?.permissionMode,
                        )),
                        detailFromCache = true,
                        modelOptions = cachedOptions,
                        snapshotAtMs = st.snapshotAtMs ?: io.github.tianli0.switchtether.ui.common.snapshotLabelFor(st.connection, savedAt),
                    )
                }
            }
            val cached = runCatching { repo.cachedEvents(sessionId) }.getOrNull()
            _state.update { st ->
                var n = st
                if (n.events !is Loadable.Ready && cached != null && cached.events.isNotEmpty()) {
                    // Live events that arrived before the cache was read stay.
                    n = n.derive(log = AgentEventLog.of(cached.events).upsert(n.log.events))
                        .copy(events = Loadable.Ready(Unit), hasMoreBefore = cached.hasMoreBefore, snapshotAtMs = io.github.tianli0.switchtether.ui.common.snapshotLabelFor(n.connection, cached.savedAtMs))
                }
                if (n.events !is Loadable.Ready && io.github.tianli0.switchtether.ui.common.isAway(n.connection)) n = n.copy(notInSnapshot = true)
                n
            }
        }
        if (liveDispatcher != null) {
            viewModelScope.launch(liveDispatcher) {
                // The first event of a burst is shown at once; what streams in meanwhile is folded in
                // one rebuild, at most every LIVE_BATCH_MS.
                while (true) {
                    val batch = arrayListOf(liveInbox.receive())
                    while (true) batch += liveInbox.tryReceive().getOrNull() ?: break
                    applyEvents(batch)
                    kotlinx.coroutines.delay(LIVE_BATCH_MS)
                }
            }
        }
        viewModelScope.launch {
            val saved = drafts.draft(sessionId).first()
            if (_draft.value.isEmpty() && saved.isNotEmpty()) _draft.value = saved
        }
        viewModelScope.launch {
            draftFlow.drop(1).debounce(400).collect { text -> if (text != null) drafts.setDraft(sessionId, text) }
        }
        viewModelScope.launch {
            conn.state.distinctUntilChangedBy { it::class }.collect { s ->
                _state.update { it.copy(connection = s).let { st -> if (s is ConnectionState.Online) st.copy(snapshotAtMs = null, notInSnapshot = false) else st.markedOffline() } }
                if (io.github.tianli0.switchtether.ui.common.isAway(s)) rememberSnapshot()
                if (s is ConnectionState.Online) load()
            }
        }
        viewModelScope.launch { conn.state.collect { s -> _state.update { it.copy(connection = s) } } }
        viewModelScope.launch { repo.refetch.collect { reason -> if (reason == "epoch_changed") load() else catchUp() } }
        viewModelScope.launch {
            repo.changes.collect { ch ->
                when (ch) {
                    is SessionChange.Event -> if (ch.event.sessionId == sessionId) {
                        liveDuringLoad?.add(ch.event)
                        if (liveDispatcher == null) applyEvents(listOf(ch.event)) else liveInbox.trySend(ch.event)
                    }
                    is SessionChange.Upserted -> if (ch.session.id == sessionId) {
                        val before = _state.value.detail.valueOrNull?.summary
                        if (before != null && (before.liveness != ch.session.liveness || before.control != ch.session.control)) {
                            // Resumed on the computer (or ended / taken over): capabilities and the
                            // live tail change with it, so reload instead of patching the summary.
                            load()
                            return@collect
                        }
                        _state.update { st ->
                            val d = st.detail.valueOrNull ?: return@update st
                            // A turn that ends without output (interrupted, failed) ends the wait too.
                            val turnEnded = d.summary.status == "busy" && ch.session.status != "busy"
                            val nextAwaiting = st.awaitingReply && !turnEnded && ch.session.isLive
                            val next = st.copy(detail = Loadable.Ready(d.copy(summary = ch.session)), awaitingReply = nextAwaiting)
                            val needsDerive = d.summary.status != ch.session.status ||
                                d.summary.isLive != ch.session.isLive ||
                                d.summary.agent != ch.session.agent ||
                                st.awaitingReply != nextAwaiting
                            if (needsDerive) next.derive() else next
                        }
                    }
                    // An observed process exited: the conversation stays readable as history.
                    is SessionChange.Removed -> if (ch.id == sessionId && _state.value.detail.valueOrNull?.summary?.isLive == true) load()
                    else -> Unit
                }
            }
        }
    }

    /** Fresh load: detail + newest page. On reconnect/resync the log is replaced (seq may change). */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val prevDetail = _state.value.detail.valueOrNull
            val live = ArrayList<AgentEvent>()
            liveDuringLoad = live
            try {
                // Fetch session detail and the newest event page concurrently (1 RTT over HTTP/2).
                val (d, pageResult) = coroutineScope {
                    val detailDeferred = async { loadable { repo.detail(sessionId) } }
                    val eventsDeferred = async {
                        try {
                            Result.success(repo.events(sessionId, limit = PAGE))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }
                    detailDeferred.await() to eventsDeferred.await()
                }
                if (d is Loadable.Failed && sessionId.startsWith("managed:") &&
                    d.error.kind == UiError.Kind.NOT_FOUND && prevDetail != null
                ) {
                    // Desktop restarted: managed processes lived inside the old process and are now ended.
                    val endedSummary = prevDetail.summary.copy(liveness = "ended", status = "ended", control = "history", waitingFor = null)
                    val endedCaps = io.github.tianli0.switchtether.remote.protocol.SessionCapabilities(
                        readHistory = "VERIFIED",
                        sendMessage = "BLOCKED",
                        approve = "BLOCKED",
                        answerQuestion = "BLOCKED",
                        interrupt = "BLOCKED",
                        reason = prevDetail.capabilities.reason,
                    )
                    _state.update {
                        it.copy(
                            detail = Loadable.Ready(SessionDetail(endedSummary, endedCaps, emptyList())),
                            awaitingReply = false,
                        ).derive()
                    }
                    flushWaiting() // queued messages cannot go out any more: say so instead of "waiting"
                    return@launch
                }
                // A failed reload keeps what is shown (cached or earlier) instead of an empty page.
                _state.update { if (d is Loadable.Failed && it.detail is Loadable.Ready) it else it.copy(detail = d, detailFromCache = false) }
                d.valueOrNull?.let { runCatching { repo.rememberPresentation(it) } }
                val page = pageResult.getOrElse { e ->
                    _state.update { if (it.events is Loadable.Ready && it.log.size > 0) it else it.copy(events = Loadable.Failed(UiError.from(e))) }
                    return@launch
                }
                // The page was read before these live events: they go on top of it instead of being lost.
                val log = AgentEventLog.of(page.events).upsert(live)
                logGeneration++
                // Folding a 300-event page is real work: off the main thread when the app gave us a pool.
                if (liveDispatcher != null) {
                    kotlinx.coroutines.withContext(liveDispatcher) {
                        _state.update { it.derive(log = log).copy(hasMoreBefore = page.hasMoreBefore, events = Loadable.Ready(Unit)).liveAgain() }
                    }
                } else {
                    _state.update { it.derive(log = log).copy(hasMoreBefore = page.hasMoreBefore, events = Loadable.Ready(Unit)).liveAgain() }
                }
                thinkingClock.seed(_state.value.log.events, d.valueOrNull?.summary?.let { it.isLive && it.status in setOf("busy", "running") } == true)
                d.valueOrNull?.pendingRequests?.let { applyEvents(it) }
                endStaleWait(d)
                flushWaiting()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { if (it.events is Loadable.Ready && it.log.size > 0) it else it.copy(events = Loadable.Failed(UiError.from(e))) }
            } finally {
                if (liveDuringLoad === live) liveDuringLoad = null
            }
        }
    }

    /** The connection dropped: the conversation stays, labelled as a snapshot of this moment. */
    private fun SessionDetailState.markedOffline(): SessionDetailState = when {
        !io.github.tianli0.switchtether.ui.common.isAway(connection) -> this
        events is Loadable.Ready && snapshotAtMs == null -> copy(snapshotAtMs = System.currentTimeMillis())
        else -> this
    }

    /** A live answer replaced the snapshot (only while online: a reply that raced a drop keeps the label). */
    private fun SessionDetailState.liveAgain(): SessionDetailState =
        if (connection is ConnectionState.Online) copy(snapshotAtMs = null, notInSnapshot = false) else copy(notInSnapshot = false)

    /** Keeps what this screen shows as the conversation's offline snapshot (memory only, see SessionCache). */
    private fun rememberSnapshot() {
        val st = _state.value
        if (st.events !is Loadable.Ready || st.log.size == 0) return
        runCatching { repo.rememberEvents(sessionId, st.log.events, st.hasMoreBefore) }
    }

    override fun onCleared() {
        rememberSnapshot()
        super.onCleared()
    }

    /**
     * A turn that ended without output while the phone was away ends the wait for a reply too: the
     * fresh detail says the session is not working, so nothing more will follow our message.
     */
    private fun endStaleWait(d: Loadable<SessionDetail>) {
        val working = d.valueOrNull?.summary?.let { it.isLive && it.status == "busy" } ?: return
        if (!working) _state.update { if (it.awaitingReply) it.copy(awaitingReply = false).derive() else it }
    }

    /**
     * After a reconnect/resync within the same desktop epoch: fetch everything newer than the last
     * seen seq (`after=` pages) AND refresh the newest page so in-place updates (subagent/tool
     * completion, resolved approvals/questions) during disconnect are recovered cleanly.
     */
    fun catchUp() {
        // Nothing loaded yet (only live events so far, or the first load failed): a full load decides.
        if (_state.value.events !is Loadable.Ready) return load()
        val max = _state.value.log.maxSeq ?: return load()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val live = ArrayList<AgentEvent>()
            liveDuringLoad = live
            try {
                val (d, latest, firstAfter) = coroutineScope {
                    val detailDeferred = async { loadable { repo.detail(sessionId) } }
                    val latestDeferred = async { repo.events(sessionId, limit = PAGE) }
                    val afterDeferred = async { repo.events(sessionId, after = max, limit = PAGE) }
                    Triple(detailDeferred.await(), latestDeferred.await(), afterDeferred.await())
                }
                if (d is Loadable.Ready) _state.update { it.copy(detail = d) }
                val fetched = ArrayList<AgentEvent>()
                fetched.addAll(firstAfter.events)
                var pages = 1
                var after = firstAfter.events.maxOfOrNull { it.seq } ?: max
                var hasMoreNewer = firstAfter.hasMoreBefore && after > max
                while (hasMoreNewer && pages < CATCH_UP_MAX_PAGES) {
                    val page = repo.events(sessionId, after = after, limit = PAGE)
                    fetched.addAll(page.events)
                    pages++
                    val newMax = page.events.maxOfOrNull { it.seq } ?: break
                    hasMoreNewer = page.hasMoreBefore && newMax > after // with after=, hasMore means "more newer"
                    after = newMax
                }
                // Stream updates that arrived while waiting on REST take precedence over its snapshots.
                applyEvents(latest.events + d.valueOrNull?.pendingRequests.orEmpty() + fetched + live)
                endStaleWait(d)
                _state.update { it.liveAgain() }
                // This catch-up usually cancelled the load() of the same reconnect: queued messages go out here.
                if (pages >= CATCH_UP_MAX_PAGES) load() else flushWaiting() // too far behind: start from the newest page
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                load()
            } finally {
                if (liveDuringLoad === live) liveDuringLoad = null
            }
        }
    }

    fun loadOlder() {
        val st = _state.value
        val min = st.log.minSeq ?: return
        if (!st.hasMoreBefore || st.loadingOlder) return
        _state.update { it.copy(loadingOlder = true, olderFailed = false) }
        val generation = logGeneration
        viewModelScope.launch {
            try {
                val page = repo.events(sessionId, before = min, limit = PAGE)
                val applyOlder = {
                    _state.update {
                        // load() replaced the log meanwhile: this page belongs to the old one (seq gap, stale hasMore).
                        if (generation != logGeneration) return@update it.copy(loadingOlder = false)
                        val log = it.log.upsert(page.events)
                        it.derive(log = log).copy(hasMoreBefore = page.hasMoreBefore, loadingOlder = false)
                    }
                }
                if (liveDispatcher != null) {
                    kotlinx.coroutines.withContext(liveDispatcher) { applyOlder() }
                } else {
                    applyOlder()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingOlder = false, olderFailed = true) }
            }
        }
    }

    /** Loads the models / effort levels the running agent offers (built-in aliases on failure). */
    fun loadModelOptions() {
        val s = _state.value.detail.valueOrNull?.summary ?: return
        if (!_state.value.online || _state.value.modelOptionsLoading) return
        _state.update { it.copy(modelOptionsLoading = true, modelOptionsFailed = false) }
        viewModelScope.launch {
            val o = runCatching { repo.modelOptions(s.agent, sessionId) }.getOrNull()
            _state.update { it.copy(modelOptions = o ?: it.modelOptions, modelOptionsLoading = false, modelOptionsFailed = o == null && it.modelOptions == null) }
            if (o != null && !_state.value.detailFromCache) {
                _state.value.detail.valueOrNull?.let { runCatching { repo.rememberPresentation(it, o) } }
            }
        }
    }

    /** Switch model (`""` = the agent's default) of the running session. */
    fun setModel(model: String, label: String) = setOptions(model = model, effort = null, label = label)

    /** Switch effort level (`""` = the default) of the running session. */
    fun setEffort(effort: String, label: String) = setOptions(model = null, effort = effort, label = label)

    private fun setOptions(model: String?, effort: String?, label: String) {
        commands.run(label, onSuccess = { out ->
            val updated = runCatching {
                io.github.tianli0.switchtether.remote.protocol.ProtocolJson.decodeFromJsonElement(
                    io.github.tianli0.switchtether.remote.protocol.SessionSummary.serializer(), out.response.body,
                )
            }.getOrNull()
            _state.update { st ->
                val d = st.detail.valueOrNull ?: return@update st
                val s = updated ?: d.summary.copy(
                    model = model?.ifBlank { null } ?: d.summary.model,
                    effort = if (effort != null) effort.ifBlank { null } else d.summary.effort,
                )
                st.copy(detail = Loadable.Ready(d.copy(summary = s)))
            }
            _state.value.detail.valueOrNull?.let { detail ->
                viewModelScope.launch { runCatching { repo.rememberPresentation(detail) } }
            }
        }) { id -> repo.setOptions(sessionId, model, effort, id) }
    }

    /** Live updates replace by event id (§10.2). */
    fun applyEvents(events: List<AgentEvent>) {
        _state.update { st ->
            // A sub-agent's steps come over the stream too; they are read on its own page.
            val own = io.github.tianli0.switchtether.remote.session.SubagentInternals.drop(events, st.log.events)
            if (own.isEmpty()) return@update st
            thinkingClock.observe(own)
            val log = st.log.upsert(own)
            if (log === st.log) st else st.derive(log = log)
        }
    }

    fun toggleCollapse(parentId: String) {
        _state.update { st ->
            val c = if (parentId in st.collapsed) st.collapsed - parentId else st.collapsed + parentId
            st.derive(collapsed = c)
        }
    }

    fun toggleSteps(groupId: String) {
        _state.update { st ->
            val e = if (groupId in st.expandedSteps) st.expandedSteps - groupId else st.expandedSteps + groupId
            st.derive(expandedSteps = e)
        }
    }

    /**
     * Continue (or, for Claude, fork) this externally started session as a SwitchTether-managed one
     * with the same history (`POST /v1/sessions {resumeFrom, mode}`). Never retried silently; a 409
     * (original busy on the computer / Codex thread open elsewhere) shows the desktop's message.
     */
    fun continueOnPhone(label: String, fork: Boolean = false) {
        val s = _state.value.detail.valueOrNull?.summary ?: return
        val req = io.github.tianli0.switchtether.domain.NewSessionRequest(
            agent = if (s.agent == "claude") "claude_code" else s.agent,
            cwd = s.cwd.orEmpty(), // optional: the desktop defaults to the original's directory
            prompt = null,
            model = null,
            permissionMode = null,
            resumeFrom = sessionId,
            mode = if (fork) "fork" else "continue",
        )
        commands.run(label, onSuccess = { out ->
            _state.update { it.copy(continuedAs = out.createdSession()) }
        }) { id -> repo.createSession(req, id) }
    }

    fun consumeContinued() {
        _state.update { it.copy(continuedAs = null) }
    }

    fun loadPayload(eventId: String) {
        val cur = payloads[eventId]
        if (cur?.loading == true || cur?.complete == true) return
        payloads[eventId] = PayloadState(cur?.text.orEmpty(), loading = true, complete = false, error = null)
        viewModelScope.launch {
            try {
                var text = cur?.text.orEmpty()
                var offset = text.toByteArray().size.toLong()
                var complete = false
                var rounds = 0
                // Up to 1 MiB per tap; more can be loaded with another tap.
                while (!complete && rounds < 16) {
                    val chunk = repo.payload(sessionId, eventId, offset)
                    text += chunk.text
                    offset = chunk.offset + chunk.text.toByteArray().size
                    complete = chunk.eof || chunk.text.isEmpty()
                    rounds++
                }
                payloads[eventId] = PayloadState(text, loading = false, complete = complete, error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                payloads[eventId] = PayloadState(cur?.text.orEmpty(), loading = false, complete = false, error = UiError.from(e).detail ?: e.message)
            }
        }
    }

    fun setDraft(text: String) {
        _draft.value = text
        draftFlow.value = text
    }

    fun addImage(img: io.github.tianli0.switchtether.remote.protocol.ImageInput) {
        _state.update { st ->
            if (st.attachedImages.size >= 4) st else st.copy(attachedImages = st.attachedImages + img)
        }
    }

    fun removeImage(index: Int) {
        _state.update { st ->
            if (index !in st.attachedImages.indices) st
            else st.copy(attachedImages = st.attachedImages.filterIndexed { i, _ -> i != index })
        }
    }

    suspend fun loadImageBytes(path: String): ByteArray? {
        synchronized(imageCacheLock) { imageCache[path] }?.let { return it }
        val bytes = repo.downloadFile(path) ?: return null
        if (bytes.size <= IMAGE_CACHE_MAX_BYTES) {
            synchronized(imageCacheLock) {
                imageCache.remove(path)?.let { imageCacheBytes -= it.size }
                imageCache[path] = bytes
                imageCacheBytes += bytes.size
                val it = imageCache.entries.iterator()
                while (imageCacheBytes > IMAGE_CACHE_MAX_BYTES && it.hasNext()) {
                    val oldest = it.next()
                    if (oldest.key == path) continue
                    imageCacheBytes -= oldest.value.size
                    it.remove()
                }
            }
        }
        return bytes
    }

    /**
     * Optimistic send: the bubble appears at once ("发送中"), the composer clears, and the list jumps
     * to the bottom. The desktop's `user_message` echo replaces the bubble ([reconcileOutgoing]).
     * Offline (session usable when last seen) it waits for the connection with the same commandId.
     */
    fun send(directText: String? = null) {
        val st = _state.value
        val composer = _draft.value
        val text = (directText ?: composer).trim()
        val useAttachments = directText == null
        val imgs = if (useAttachments) st.attachedImages else emptyList()
        val files = if (useAttachments) st.draftAttachments else emptyList()
        if ((useAttachments && savingComposer) || files.any { !it.ready }) return
        if ((text.isEmpty() && imgs.isEmpty() && files.isEmpty()) || !(st.canSend || st.canQueue)) return
        val msg = OutgoingMessage(
            commandId = newCommandId(),
            text = text.ifEmpty { if (files.isNotEmpty()) "" else "[image]" },
            attachmentNames = files.map { it.name },
            status = OutgoingStatus.WAITING_CONNECTION,
            afterSeq = st.log.maxSeq ?: 0,
        )
        if (openJournal == null) {
            enqueue(msg, composer, useAttachments, imgs, files)
            return
        }
        if (useAttachments) savingComposer = true
        val before = lastEnqueueJob
        lastEnqueueJob = viewModelScope.launch {
            try {
                before?.join()
                if (imgs.isEmpty() && files.isEmpty() && !saveOutgoing(msg)) return@launch
                enqueue(msg, composer, useAttachments, imgs, files)
            } finally {
                if (useAttachments) savingComposer = false
            }
        }
    }

    private fun enqueue(
        msg: OutgoingMessage,
        composer: String,
        useAttachments: Boolean,
        imgs: List<io.github.tianli0.switchtether.remote.protocol.ImageInput>,
        files: List<DraftAttachment>,
    ) {
        val id = msg.commandId
        if (imgs.isNotEmpty()) outgoingImages[id] = imgs
        if (files.isNotEmpty()) outgoingAttachments[id] = files.mapNotNull { it.attachmentId }
        val canSend = _state.value.canSend
        _state.update {
            it.derive(outgoing = it.outgoing + msg.copy(status = if (canSend) OutgoingStatus.SENDING else msg.status)).copy(
                attachedImages = if (useAttachments) it.attachedImages - imgs.toSet() else it.attachedImages,
                draftAttachments = if (useAttachments) it.draftAttachments.filterNot { a -> files.any { f -> f.localId == a.localId } } else it.draftAttachments,
                sendTick = it.sendTick + 1,
            )
        }
        if (_draft.value == composer) {
            _draft.value = ""
            draftFlow.value = ""
            viewModelScope.launch { drafts.setDraft(sessionId, "") }
        }
        if (canSend) deliver(id)
    }

    private fun restoreOutgoing(bind: suspend (String) -> OutgoingJournal.Conversation?) {
        viewModelScope.launch {
            val journal = journalOperation { bind(sessionId) }
            val entries = journal?.let { journalOperation { it.load() } }.orEmpty()
            journalIds.addAll(entries.map { it.commandId })
            _state.update { st ->
                st.derive(outgoing = entries.map {
                    OutgoingMessage(it.commandId, it.text, OutgoingStatus.VERIFYING, it.afterSeq, restored = true)
                } + st.outgoing)
            }
            journalReady.complete(journal)
            if (journal == null) return@launch
            _state.map { st -> st.outgoing.filter { it.status != OutgoingStatus.DELIVERED }.map { it.commandId }.toSet() }
                .distinctUntilChanged().collect { unsettled ->
                    val completed = (journalIds - unsettled).filter { id ->
                        _state.value.outgoing.none { it.commandId == id && it.status != OutgoingStatus.DELIVERED }
                    }.toSet()
                    if (completed.isNotEmpty() && journalOperation { journal.remove(completed); true } == true) {
                        journalIds.removeAll(completed)
                    }
                }
        }
    }

    private suspend fun verifyOutgoing() {
        while (true) {
            val pending = _state.value.outgoing.filter { it.status == OutgoingStatus.VERIFYING }
            if (pending.isEmpty()) return
            for (msg in pending) {
                when (val status = repo.commandStatus(msg.commandId)) {
                    is CommandStatus.Pending, is CommandStatus.Unreachable -> Unit
                    else -> applyCommandStatus(msg.commandId, status) {
                        setOutgoing(msg.commandId, OutgoingStatus.FAILED, OUTCOME_UNKNOWN)
                    }
                }
            }
            kotlinx.coroutines.delay(3_000)
        }
    }

    private suspend fun saveOutgoing(msg: OutgoingMessage, replacing: String = msg.commandId): Boolean {
        val journal = journalReady.await()
        val saved = journal != null && journalOperation {
            journal.put(OutgoingJournal.Text(msg.commandId, msg.text, msg.afterSeq), replacing)
            true
        } == true
        if (!saved) {
            _state.update { it.copy(notice = ToolNotice.JournalFailed) }
            return false
        }
        journalIds.remove(replacing)
        journalIds.add(msg.commandId)
        return true
    }

    private suspend fun <T> journalOperation(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        _state.update { it.copy(notice = ToolNotice.JournalFailed) }
        null
    }

    /**
     * Tap on a failed bubble: same commandId, so the desktop runs it at most once — unless the old id
     * can only be answered with a stored failure or a 409 ([OutgoingMessage.retryAsNew]): then the
     * user's tap sends it again as a new message under a new id.
     */
    fun retrySend(commandId: String) {
        val st = _state.value
        val bubble = st.outgoing.firstOrNull { it.commandId == commandId } ?: return
        // A second tap while the first POST is in flight must not start another one for the same id.
        if (bubble.status != OutgoingStatus.FAILED) return
        if (commandId in journalIds) {
            if (st.canSend) {
                setOutgoing(commandId, OutgoingStatus.SENDING, null)
                viewModelScope.launch { retryJournaled(bubble) }
            }
            return
        }
        val id = if (bubble.retryAsNew) renewCommandId(commandId) else commandId
        if (st.canSend) deliver(id) else setOutgoing(id, OutgoingStatus.WAITING_CONNECTION, null)
    }

    private suspend fun retryJournaled(msg: OutgoingMessage) {
        val id = msg.commandId
        when (val status = repo.commandStatus(id)) {
            is CommandStatus.Succeeded -> markDelivered(id)
            is CommandStatus.Pending -> setOutgoing(id, OutgoingStatus.VERIFYING, null)
            is CommandStatus.Unreachable -> setOutgoing(id, OutgoingStatus.FAILED, OUTCOME_UNKNOWN)
            is CommandStatus.Failed, is CommandStatus.Interrupted, CommandStatus.NotFound -> {
                val retryId = if (status == CommandStatus.NotFound) id else newCommandId()
                if (retryId == id || saveOutgoing(msg.copy(commandId = retryId), replacing = id)) {
                    if (retryId != id) updateOutgoing(id) { it.copy(commandId = retryId, retryAsNew = false) }
                    if (_state.value.canSend) deliver(retryId)
                    else setOutgoing(retryId, OutgoingStatus.FAILED, OUTCOME_UNKNOWN)
                } else {
                    setOutgoing(id, OutgoingStatus.FAILED, OUTCOME_UNKNOWN)
                }
            }
        }
    }

    /** Gives a bubble a new command id (its pending images / files move with it); returns the new id. */
    private fun renewCommandId(old: String): String {
        val new = newCommandId()
        outgoingImages.remove(old)?.let { outgoingImages[new] = it }
        outgoingAttachments.remove(old)?.let { outgoingAttachments[new] = it }
        _state.update { st ->
            st.derive(outgoing = st.outgoing.map { if (it.commandId == old) it.copy(commandId = new, retryAsNew = false) else it })
        }
        return new
    }

    /** A failed message goes back into the composer (files sent with it have to be picked again). */
    fun editOutgoing(commandId: String) {
        val m = _state.value.outgoing.firstOrNull { it.commandId == commandId } ?: return
        val current = _draft.value
        val text = if (current.isBlank()) m.text else current.trimEnd() + "\n" + m.text
        if (commandId in journalIds) {
            viewModelScope.launch {
                if (journalOperation { drafts.setDraft(sessionId, text); true } != true) return@launch
                if (removeJournaled(commandId)) {
                    setDraft(text)
                    dropOutgoing(commandId)
                }
            }
        } else {
            dropOutgoing(commandId)
            setDraft(text)
        }
    }

    fun deleteOutgoing(commandId: String) {
        if (commandId in journalIds) {
            viewModelScope.launch { if (removeJournaled(commandId)) dropOutgoing(commandId) }
        } else {
            dropOutgoing(commandId)
        }
    }

    private suspend fun removeJournaled(commandId: String): Boolean {
        val journal = journalReady.await() ?: return false
        return (journalOperation { journal.remove(setOf(commandId)); true } == true)
            .also { removed -> if (removed) journalIds.remove(commandId) }
    }

    private fun dropOutgoing(commandId: String) {
        outgoingImages.remove(commandId)
        outgoingAttachments.remove(commandId)
        _state.update { st -> st.derive(outgoing = st.outgoing.filterNot { it.commandId == commandId }) }
    }

    private fun setOutgoing(commandId: String, status: OutgoingStatus, error: String?, retryAsNew: Boolean = false) {
        _state.update { st ->
            if (st.outgoing.none { it.commandId == commandId }) st // already echoed: nothing to update
            else st.derive(outgoing = st.outgoing.map { if (it.commandId == commandId) it.copy(status = status, error = error, retryAsNew = retryAsNew) else it })
        }
    }

    /**
     * What the desktop's command record says about a message whose POST was not confirmed (or got
     * `409 command_in_progress`). Pending / succeeded = it has it; `unknown` = it restarted mid-send
     * and will never finish it: failed, and a retry (the user's tap) uses a new id.
     */
    private fun applyCommandStatus(commandId: String, st: io.github.tianli0.switchtether.remote.command.CommandStatus?, otherwise: () -> Unit) {
        when (st) {
            is CommandStatus.Succeeded -> markDelivered(commandId)
            is CommandStatus.Pending -> setOutgoing(commandId, OutgoingStatus.VERIFYING, null)
            is io.github.tianli0.switchtether.remote.command.CommandStatus.Interrupted ->
                setOutgoing(commandId, OutgoingStatus.FAILED, OUTCOME_UNKNOWN, retryAsNew = true)
            is io.github.tianli0.switchtether.remote.command.CommandStatus.Failed ->
                // A stored failure is replayed for the same id: the retry is a new message.
                setOutgoing(
                    commandId, OutgoingStatus.FAILED,
                    (st.record.error as? kotlinx.serialization.json.JsonObject)?.get("message")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content },
                    retryAsNew = true,
                )
            else -> otherwise()
        }
    }

    private fun markDelivered(commandId: String) {
        outgoingImages.remove(commandId)
        outgoingAttachments.remove(commandId)
        setOutgoing(commandId, OutgoingStatus.DELIVERED, null)
    }

    private fun deliver(commandId: String, after: Job? = null): Job? {
        val prev = after ?: lastDeliverJob
        val msg = _state.value.outgoing.firstOrNull { it.commandId == commandId } ?: return prev
        val imgs = outgoingImages[commandId].orEmpty()
        val files = outgoingAttachments[commandId].orEmpty()
        setOutgoing(commandId, OutgoingStatus.SENDING, null)
        val job = viewModelScope.launch {
            prev?.join() // every send (including slash commands) reaches the agent in strict FIFO order
            when (val out = repo.sendMessage(sessionId, if (msg.text == "[image]" && imgs.isNotEmpty()) "" else msg.text, commandId, imgs, files)) {
                // 409 for this id: the desktop has it running — or lost it in a restart (`unknown`
                // records answer 409 for good), which only its command record tells apart.
                is CommandOutcome.InProgress ->
                    applyCommandStatus(commandId, runCatching { repo.commandStatus(commandId) }.getOrNull()) {
                        setOutgoing(commandId, OutgoingStatus.VERIFYING, null)
                    }
                is CommandOutcome.Succeeded -> {
                    markDelivered(commandId)
                    // Claude Code queues a message sent while it works: keep its id so it can be withdrawn.
                    val uuid = queuedMessageUuid(out.response.body)
                    if (uuid != null) {
                        _state.update { st ->
                            val queued = st.claudeTools && st.detail.valueOrNull?.summary?.status == "busy"
                            if (!queued) st
                            else st.derive(outgoing = st.outgoing.map { if (it.commandId == commandId) it.copy(messageUuid = uuid) else it })
                        }
                    }
                }
                // Definitive: it did not run. The desktop stores the failure and replays it for the
                // same id, so the user's retry goes out as a new request.
                is CommandOutcome.Rejected -> setOutgoing(commandId, OutgoingStatus.FAILED, out.error.body.message.ifBlank { out.error.code }, retryAsNew = true)
                is CommandOutcome.NotSent ->
                    if (_state.value.online) setOutgoing(commandId, OutgoingStatus.FAILED, ConnectionManager.describe(out.cause))
                    else setOutgoing(commandId, OutgoingStatus.WAITING_CONNECTION, null)
                // Sent but unconfirmed (§5): ask the desktop first (read-only); retry only on the user's tap.
                is CommandOutcome.Unknown -> applyCommandStatus(commandId, runCatching { repo.commandStatus(commandId) }.getOrNull()) {
                    setOutgoing(commandId, OutgoingStatus.FAILED, ConnectionManager.describe(out.cause))
                }
            }
        }
        lastDeliverJob = job
        return job
    }

    /** Back online with a fresh detail: send what the user queued, or say why it cannot go. */
    private fun flushWaiting() {
        val st = _state.value
        var previous: Job? = null
        st.outgoing.filter { it.status == OutgoingStatus.WAITING_CONNECTION }.forEach { m ->
            when {
                st.canSend -> previous = deliver(m.commandId, previous)
                st.online && st.detail.valueOrNull?.summary?.isLive == false -> setOutgoing(m.commandId, OutgoingStatus.FAILED, SESSION_ENDED)
                st.online -> setOutgoing(m.commandId, OutgoingStatus.FAILED, null)
            }
        }
    }

    // ---- Claude Code session tools (only when the detail says `claudeTools`) -------------------------

    private suspend fun claudeTool(action: String, params: JsonObject = JsonObject(emptyMap())): Result<kotlinx.serialization.json.JsonElement> =
        repo.runClaudeTool(sessionId, action, params)

    /** Switch the permission mode of the running session (Claude Code: like Shift+Tab; Codex: from the
     *  next turn). A mode that runs without asking needs the terminal step-up first. */
    fun setPermissionMode(mode: String) {
        if (_state.value.permissionPending != null) return
        _state.update { it.copy(permissionPending = mode, permissionError = null) }
        viewModelScope.launch {
            if (isDangerousPermissionMode(mode, _state.value.permissionModes) &&
                stepUp?.invoke(io.github.tianli0.switchtether.remote.protocol.StepUpScopes.TERMINAL) == false
            ) {
                _state.update { it.copy(permissionPending = null) }
                return@launch
            }
            val r = claudeTool(ClaudeTools.PERMISSION_MODE, jsonOf("mode" to mode))
            _state.update { st ->
                val d = st.detail.valueOrNull
                r.fold(
                    onSuccess = { body ->
                        val now = ClaudeTools.parseMode(body, mode)
                        st.copy(permissionPending = null, detail = if (d != null) Loadable.Ready(d.copy(permissionMode = now)) else st.detail)
                    },
                    onFailure = { st.copy(permissionPending = null, permissionError = toolErrorMessage(it)) },
                )
            }
            if (r.isSuccess) _state.value.detail.valueOrNull?.let { runCatching { repo.rememberPresentation(it) } }
        }
    }

    /** Rename the session (Claude Code's `/rename`); [done] gets null or the error. */
    fun renameSession(title: String, done: (String?) -> Unit) {
        val t = title.trim()
        if (t.isEmpty()) return
        viewModelScope.launch {
            val r = claudeTool(ClaudeTools.RENAME, jsonOf("title" to t))
            if (r.isSuccess) {
                _state.update { st ->
                    val d = st.detail.valueOrNull ?: return@update st
                    st.copy(detail = Loadable.Ready(d.copy(summary = d.summary.copy(title = t))))
                }
            }
            done(r.exceptionOrNull()?.let(::toolErrorMessage))
        }
    }

    /** Move a running foreground Bash / Agent call to the background (Ctrl+B in the IDE). */
    fun runInBackground(toolUseId: String) {
        if (toolUseId in _state.value.backgrounding) return
        _state.update { it.copy(backgrounding = it.backgrounding + toolUseId) }
        viewModelScope.launch {
            val r = claudeTool(ClaudeTools.RUN_IN_BACKGROUND, jsonOf("toolUseId" to toolUseId))
            val notice = r.fold(
                onSuccess = { if (ClaudeTools.parseFlag(it, "backgrounded")) ToolNotice.Backgrounded else ToolNotice.NotBackgrounded },
                onFailure = { ToolNotice.Failed(toolErrorMessage(it)) },
            )
            _state.update { it.copy(backgrounding = it.backgrounding - toolUseId, notice = notice) }
        }
    }

    /** Withdraw a message queued behind a busy turn; it is then never answered or echoed. */
    fun withdrawOutgoing(commandId: String) {
        val m = _state.value.outgoing.firstOrNull { it.commandId == commandId } ?: return
        val uuid = m.messageUuid ?: return
        if (m.withdrawing) return
        updateOutgoing(commandId) { it.copy(withdrawing = true) }
        viewModelScope.launch {
            val r = claudeTool(ClaudeTools.CANCEL_MESSAGE, jsonOf("messageUuid" to uuid))
            val cancelled = r.getOrNull()?.let { ClaudeTools.parseFlag(it, "cancelled") } == true
            if (cancelled) {
                _state.update { st -> st.derive(outgoing = st.outgoing.filterNot { it.commandId == commandId }).copy(notice = ToolNotice.Withdrawn) }
            } else {
                // Too late (the agent took it) or failed: it stays a normal delivered message.
                updateOutgoing(commandId) { it.copy(withdrawing = false, messageUuid = if (r.isSuccess) null else it.messageUuid) }
                val notice = r.exceptionOrNull()?.let { ToolNotice.Failed(toolErrorMessage(it)) } ?: ToolNotice.WithdrawTooLate
                _state.update { it.copy(notice = notice) }
            }
        }
    }

    private fun updateOutgoing(commandId: String, f: (OutgoingMessage) -> OutgoingMessage) {
        _state.update { st ->
            if (st.outgoing.none { it.commandId == commandId }) st
            else st.derive(outgoing = st.outgoing.map { if (it.commandId == commandId) f(it) else it })
        }
    }

    /** Step 1 of "rewind files": what would change (nothing is touched yet). */
    fun previewRewind(userMessageId: String) {
        _state.update { it.copy(rewind = RewindState(userMessageId)) }
        viewModelScope.launch {
            val r = claudeTool(ClaudeTools.REWIND, rewindParams(userMessageId, dryRun = true))
            _state.update { st ->
                if (st.rewind?.userMessageId != userMessageId) return@update st
                st.copy(
                    rewind = r.fold(
                        onSuccess = { RewindState(userMessageId, loading = false, preview = ClaudeTools.parseRewind(it)) },
                        onFailure = { RewindState(userMessageId, loading = false, error = toolErrorMessage(it)) },
                    ),
                )
            }
        }
    }

    /** Step 2: restore the files (only after the user confirmed the dry run). */
    fun confirmRewind() {
        val cur = _state.value.rewind ?: return
        if (cur.applying || cur.preview?.canRewind != true) return
        _state.update { it.copy(rewind = cur.copy(applying = true, error = null)) }
        viewModelScope.launch {
            val r = claudeTool(ClaudeTools.REWIND, rewindParams(cur.userMessageId, dryRun = false))
            val result = r.getOrNull()?.let { ClaudeTools.parseRewind(it) }
            _state.update { st ->
                if (result != null && result.error == null) {
                    st.copy(rewind = null, notice = ToolNotice.Rewound(result.filesChanged.size))
                } else {
                    st.copy(rewind = cur.copy(applying = false, error = result?.error ?: r.exceptionOrNull()?.let(::toolErrorMessage)))
                }
            }
        }
    }

    fun dismissRewind() {
        _state.update { it.copy(rewind = null) }
    }

    fun consumeNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun clearPermissionError() {
        _state.update { it.copy(permissionError = null) }
    }

    fun interrupt(label: String) {
        onLocalAction(sessionId, io.github.tianli0.switchtether.remote.notify.LocalAction.INTERRUPT)
        commands.run(label) { id -> repo.interrupt(sessionId, id) }
    }

    /** Ends the managed agent process on the computer (not just the turn). */
    fun stopSession(label: String) {
        if (!_state.value.canStop) return
        onLocalAction(sessionId, io.github.tianli0.switchtether.remote.notify.LocalAction.STOP)
        commands.run(label) { id -> repo.stop(sessionId, id) }
    }

    fun resolveApproval(label: String, requestId: String, decision: String) {
        commands.run(label) { id -> repo.resolveApproval(sessionId, requestId, decision, id) }
    }

    // ---- Plan approval (ExitPlanMode): set the mode, then approve ------------------------------------

    /**
     * Claude Code's "Yes, and auto-accept edits" / "Yes, and manually approve edits", done the way
     * the VS Code extension (2.1.331) does it: it first switches the session's permission mode
     * (`acceptEdits`, or `default` for the review choice; the session is still in `plan`) and only
     * then allows the `ExitPlanMode` request, so the first edit after the plan already runs in the
     * new mode. Like the extension, the plan is approved even when the mode change is refused; the
     * refusal is shown as a notice under [modeLabel]. One command for the tracker: the approval
     * (its prompt, its retry); a retry sets the mode again, which is harmless.
     */
    fun approvePlan(label: String, modeLabel: String, requestId: String, mode: String) {
        if (!_state.value.canUseClaudeTools) return resolveApproval(label, requestId, "allow")
        commands.run(label) { id ->
            val modeOut = try {
                repo.claudeTool(sessionId, ClaudeTools.PERMISSION_MODE, jsonOf("mode" to mode), newCommandId())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CommandOutcome.NotSent(newCommandId(), e)
            }
            when (modeOut) {
                is CommandOutcome.Succeeded -> {
                    val now = ClaudeTools.parseMode(modeOut.response.body, mode)
                    _state.update { st ->
                        val d = st.detail.valueOrNull ?: return@update st
                        st.copy(detail = Loadable.Ready(d.copy(permissionMode = now)))
                    }
                }
                is CommandOutcome.Rejected -> _state.update {
                    it.copy(notice = ToolNotice.Failed("$modeLabel: ${modeOut.error.body.message.ifBlank { modeOut.error.body.code }}"))
                }
                else -> _state.update { it.copy(notice = ToolNotice.Failed(modeLabel)) }
            }
            repo.resolveApproval(sessionId, requestId, "allow", id)
        }
    }

    // ---- end of plan approval ----------------------------------------------------------------------

    fun answer(label: String, requestId: String, answers: JsonObject?, action: String? = null) {
        commands.run(label) { id -> repo.answer(sessionId, requestId, answers, id, action) }
    }

    // ==== Delegation ("@agent" in the composer, docs/PROTOCOL.md §7.16): BEGIN ===========================

    init {
        // What the computer offers, read again after every reconnect (it may have been updated).
        viewModelScope.launch {
            conn.state.map { it is ConnectionState.Online }.distinctUntilChanged().collect { online -> if (online) loadDelegationAgents() }
        }
    }

    private suspend fun loadDelegationAgents() {
        val features = try {
            repo.features()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        val agents = if (DELEGATION_FEATURE in features) launcherAgents(features) else emptyList()
        _state.update { if (it.delegationAgents == agents) it else it.copy(delegationAgents = agents) }
    }

    /** "@agent" picked from the panel: the typed "@…" becomes the chip, with the agent's last settings. */
    fun pickDelegateAgent(agent: String) {
        setDraft(withoutMention(_draft.value))
        val target = lastDelegateTargets[agent] ?: DelegateTarget(agent)
        _state.update { it.copy(delegateTarget = target, delegateOptions = null, delegateOptionsFailed = false) }
        loadDelegateOptions()
    }

    fun updateDelegateTarget(target: DelegateTarget) {
        _state.update { if (it.delegateTarget?.agent == target.agent) it.copy(delegateTarget = target) else it }
    }

    fun clearDelegateTarget() {
        _state.update { it.copy(delegateTarget = null) }
    }

    /** Models, effort levels and permission modes of the chip's agent, for its sheet. */
    fun loadDelegateOptions() {
        val agent = _state.value.delegateTarget?.agent ?: return
        if (!_state.value.online || _state.value.delegateOptionsLoading) return
        _state.update { it.copy(delegateOptionsLoading = true, delegateOptionsFailed = false) }
        viewModelScope.launch {
            val o = try {
                repo.modelOptions(agent, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _state.update { st ->
                if (st.delegateTarget?.agent != agent) st.copy(delegateOptionsLoading = false)
                else st.copy(delegateOptions = o ?: st.delegateOptions, delegateOptionsLoading = false, delegateOptionsFailed = o == null && st.delegateOptions == null)
            }
        }
    }

    /**
     * The composer's send: with a delegate chip (or a typed "@codex …") the draft becomes a task for
     * that agent; otherwise it is an ordinary message ([send]).
     */
    fun sendOrDelegate(delegateLabel: String) {
        val st = _state.value
        if (st.delegating) return
        if (st.delegateTarget != null) return delegate(delegateLabel)
        if (st.canDelegate && st.attachedImages.isEmpty()) {
            val typed = parseMention(_draft.value, st.delegationAgents)
            if (typed != null) {
                val (agent, task) = typed
                _state.update { it.copy(delegateTarget = lastDelegateTargets[agent] ?: DelegateTarget(agent)) }
                setDraft(task)
                return delegate(delegateLabel)
            }
        }
        send()
    }

    /** Hands the draft (and its attached files) to the chip's agent (§7.16). */
    fun delegate(label: String) {
        val st = _state.value
        val target = st.delegateTarget ?: return
        val task = _draft.value.trim()
        val files = st.draftAttachments
        if (st.delegating || task.isEmpty() || !st.canDelegate || files.any { !it.ready }) return
        // Busy from the tap until the desktop answered: a second tap must not start a second task.
        _state.update { it.copy(delegating = true) }
        viewModelScope.launch {
            if (isDangerousPermissionMode(target.permissionMode, st.delegateOptions?.permissionModes.orEmpty()) &&
                stepUp?.invoke(io.github.tianli0.switchtether.remote.protocol.StepUpScopes.TERMINAL) == false
            ) {
                _state.update { it.copy(delegating = false) }
                return@launch
            }
            commands.run(label, onSuccess = { out ->
                lastDelegateTargets[target.agent] = target
                _state.update { cur ->
                    cur.copy(
                        delegateTarget = null,
                        draftAttachments = cur.draftAttachments.filterNot { a -> files.any { f -> f.localId == a.localId } },
                        sendTick = cur.sendTick + 1,
                    )
                }
                if (_draft.value.trim() == task) {
                    setDraft("")
                    viewModelScope.launch { drafts.setDraft(sessionId, "") }
                }
                // The row shows at once; the desktop's own event (same id) replaces it.
                (out.response.body as? JsonObject)?.let { showDelegation(it) }
            }) { id ->
                // Also a retry from the command prompt shows the spinner again.
                _state.update { it.copy(delegating = true) }
                try {
                    repo.delegate(sessionId, target.body(task, files.mapNotNull { it.attachmentId }), id)
                } finally {
                    _state.update { it.copy(delegating = false) }
                }
            }
        }
    }

    private fun showDelegation(view: JsonObject) {
        val v = io.github.tianli0.switchtether.remote.protocol.DelegationView.of(view) ?: return
        _state.update { st ->
            val id = "dlg:${v.delegationId}"
            if (st.log[id] != null) return@update st
            val event = AgentEvent(
                id = id,
                seq = (st.log.maxSeq ?: 0) + 1,
                sessionId = sessionId,
                ts = java.time.Instant.ofEpochMilli(v.createdAtMs.takeIf { it > 0 } ?: System.currentTimeMillis()).toString(),
                kind = io.github.tianli0.switchtether.remote.protocol.EventKinds.DELEGATION,
                data = view,
            )
            st.derive(log = st.log.upsert(event))
        }
    }

    /** Sends a finished delegated task's answer to this session's agent. */
    fun returnDelegation(label: String, delegationId: String) {
        commands.run(label, onSuccess = { out ->
            ((out.response.body as? JsonObject)?.get("delegation") as? JsonObject)?.let { updateDelegationRow(it) }
        }) { id -> repo.returnDelegation(delegationId, id) }
    }

    /** Stops a delegated task that is still running. */
    fun cancelDelegation(label: String, delegationId: String) {
        commands.run(label, onSuccess = { out -> (out.response.body as? JsonObject)?.let { updateDelegationRow(it) } }) { id ->
            repo.cancelDelegation(delegationId, id)
        }
    }

    private fun updateDelegationRow(view: JsonObject) {
        val v = io.github.tianli0.switchtether.remote.protocol.DelegationView.of(view) ?: return
        _state.update { st ->
            val old = st.log["dlg:${v.delegationId}"] ?: return@update st
            if (old.data == view) st else st.derive(log = st.log.upsert(old.copy(data = view)))
        }
    }

    // ==== Delegation: END ===========================================================================

    // ==== Slash commands ("/" panel over the composer): BEGIN ==========================================
    // The rules (built-in list, merge, filter, what a tap does) are pure functions in SlashCommands.kt,
    // and so are the derived `slashCommands` / `slashSuggestions` of the state. This block loads
    // the running agent's own list and runs a picked command.

    init {
        // Once per session while the phone drives a running agent process, and again after a
        // reconnect or a resume (the condition turns false and true again). If the first fetch while
        // starting/busy returned empty, retry once when the session settles to idle — never on
        // steady-state idle <-> busy transitions.
        viewModelScope.launch {
            var wasReady = false
            var fetchedWhileSettled = false
            _state
                .map { st ->
                    val agent = st.detail.valueOrNull?.summary?.agent
                    val hasCmds = st.hasSessionTool(ClaudeTools.COMMANDS) || (st.resumable && (agent == "agy" || agent == "opencode"))
                    Pair(st.online && hasCmds && st.canSend && supportsSlashCommands(agent), st.detail.valueOrNull?.summary?.status)
                }
                .distinctUntilChanged()
                .collect { (ready, status) ->
                    if (!ready) {
                        wasReady = false
                        fetchedWhileSettled = false
                        return@collect
                    }
                    val becameReady = !wasReady
                    wasReady = true
                    val settledRetry = !fetchedWhileSettled && status == "idle" && _state.value.desktopSlashCommands.isEmpty()
                    if (becameReady || settledRetry) {
                        if (status == "idle") fetchedWhileSettled = true
                        loadSlashCommands()
                    }
                }
        }
    }

    /** An older desktop has no such action: any failure leaves the phone's built-in list. */
    private suspend fun loadSlashCommands() {
        val list = try {
            repo.claudeCommands(sessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        _state.update { if (it.desktopSlashCommands == list) it else it.copy(desktopSlashCommands = list) }
    }

    /**
     * A command picked from the "/" panel or the "/help" list. A command without arguments goes
     * out as the message "/name" through [send]; one with arguments becomes the draft "/name ";
     * for everything the phone does itself the typed "/…" is cleared and the caller opens it.
     */
    fun pickSlashCommand(entry: SlashEntry): SlashAction {
        val action = slashActionFor(entry)
        when (action) {
            SlashAction.SEND -> send(directText = "/${entry.name}")
            SlashAction.INSERT -> setDraft("/${entry.name} ")
            else -> setDraft("")
        }
        return action
    }

    // ==== Slash commands: END =========================================================================

    // ---- File reference autocomplete (#file / @file) -----------------------------------------------

    private var cachedRootCwd: String? = null
    private var cachedRootEntries: List<FileMentionSuggestion> = emptyList()

    init {
        viewModelScope.launch {
            _draft
                .debounce(160)
                .distinctUntilChanged()
                .collectLatest { text -> refreshFileMentions(text) }
        }
    }

    private suspend fun refreshFileMentions(text: String) {
        val st = _state.value
        val cwd = st.detail.valueOrNull?.summary?.cwd?.takeIf { it.isNotBlank() }
        val allowLeadingAt = st.mentionSuggestionsFor(text).isEmpty()
        val token = fileMentionToken(text, allowLeadingAt = allowLeadingAt)
        if (token == null || cwd == null || !st.online) {
            if (st.fileSuggestions.isNotEmpty() || st.fileSuggestionsLoading) {
                _state.update { it.copy(fileSuggestions = emptyList(), fileSuggestionsLoading = false) }
            }
            return
        }
        if (token.query.isEmpty()) {
            if (cachedRootCwd == cwd && cachedRootEntries.isNotEmpty()) {
                _state.update { it.copy(fileSuggestions = cachedRootEntries, fileSuggestionsLoading = false) }
                return
            }
            _state.update { it.copy(fileSuggestionsLoading = true) }
            val items = try {
                listingToFileMentions(repo.fsList(cwd).entries, cwd, limit = 15)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (items.isNotEmpty()) {
                cachedRootCwd = cwd
                cachedRootEntries = items
            }
            _state.update { it.copy(fileSuggestions = items, fileSuggestionsLoading = false) }
            return
        }
        _state.update { it.copy(fileSuggestionsLoading = true) }
        val items = try {
            searchHitsToFileMentions(repo.fsSearch(cwd, token.query, limit = 15), cwd)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        _state.update { it.copy(fileSuggestions = items, fileSuggestionsLoading = false) }
    }

    /** Inserts the chosen file's relative path in place of the trailing `#…` or `@…` token. */
    fun pickFileMention(suggestion: FileMentionSuggestion) {
        val text = _draft.value
        val allowLeadingAt = _state.value.mentionSuggestionsFor(text).isEmpty()
        val token = fileMentionToken(text, allowLeadingAt = allowLeadingAt) ?: return
        setDraft(applyFileMention(text, token, suggestion))
        _state.update { it.copy(fileSuggestions = emptyList(), fileSuggestionsLoading = false) }
    }

    companion object {
        /** The settings each agent was last delegated to with (this app process), keyed by agent. */
        private val lastDelegateTargets = java.util.concurrent.ConcurrentHashMap<String, DelegateTarget>()

        /** [OutgoingMessage.error] marker: the session ended while the message waited. */
        const val SESSION_ENDED = "session_ended"

        /** Bubble error: the computer restarted while sending (command status `unknown`). */
        const val OUTCOME_UNKNOWN = "outcome_unknown"
        /** Events per page: the newest page opens the conversation, older ones load while scrolling up. */
        const val PAGE = 100
        /** Minimum time between two timeline rebuilds while events stream in. */
        const val LIVE_BATCH_MS = 120L
        const val CATCH_UP_MAX_PAGES = 20
        /** Memory cap for downloaded image bytes kept in this conversation (LRU evicted). */
        const val IMAGE_CACHE_MAX_BYTES = 24L * 1024 * 1024
    }
}
