package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.EventKinds
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.sessions.PayloadState
import kotlinx.serialization.json.JsonObject

data class ImagePreview(
    val alt: String? = null,
    val bytes: ByteArray? = null,
    val url: String? = null,
    val path: String? = null,
    /** The other pictures of the same message (this one included), swiped through in the lightbox. */
    val gallery: List<ImagePreview> = emptyList(),
    val index: Int = 0,
    /** The thumbnail it was opened from: the lightbox grows out of it and closes back into it. */
    val origin: io.github.tianli0.switchtether.ui.files.ImageOrigin? = null,
    val eventId: String? = null,
)

/** Callbacks and session-level facts shared by all renderers (stable: does not change per event). */
@Immutable
data class RenderContext(
    /** Agent id of the session (`claude_code`, `codex`, …) and its display name (avatars). */
    val agent: String,
    val agentLabel: String,
    val approve: CapStatus,
    val answer: CapStatus,
    val capabilityReason: String?,
    val online: Boolean,
    val onApprove: (requestId: String, decision: String, label: String) -> Unit,
    val onAnswer: (requestId: String, answers: JsonObject) -> Unit,
    val onAnswerAction: (requestId: String, answers: JsonObject?, action: String?) -> Unit = { id, ans, _ -> if (ans != null) onAnswer(id, ans) },
    val onLoadPayload: (eventId: String) -> Unit,
    val payloadOf: (eventId: String) -> PayloadState?,
    val onToggleCollapse: (eventId: String) -> Unit,
    val isCollapsed: (eventId: String) -> Boolean,
    val onLink: (String) -> Unit,
    /** The turn a `usage` row sums up (one line per turn), null = show the event's own counts. */
    val turnUsageOf: (eventId: String) -> io.github.tianli0.switchtether.ui.sessions.TurnUsage? = { null },
    /** Opens the session's cost sheet from a usage line (null = not offered). */
    val onOpenUsage: (() -> Unit)? = null,
    /** How long the agent thought, for a finished `reasoning` row (null = not known). */
    val thoughtMs: (eventId: String) -> Long? = { null },
    /**
     * Whether a `reasoning` row is still going on; null = not tracked here, then the event's own
     * `streaming` flag tells.
     */
    val isThinking: ((eventId: String) -> Boolean)? = null,
    /** Opens a file on the computer (the one a Read / Edit / Write step is about) in the viewer; null = not offered. */
    val onOpenFile: ((path: String) -> Unit)? = null,
    val onLoadImageBytes: (suspend (path: String) -> ByteArray?)? = null,
    val onViewImage: ((ImagePreview) -> Unit)? = null,
    val requestBusy: Boolean = false,
    /** Opens a Claude Code sub-agent's own steps ("查看过程"); null where that is unavailable. */
    val onOpenSubagent: ((agentId: String, title: String?) -> Unit)? = null,
    /** Latest steps of a sub-agent for the branch lines under its row (null until loaded). */
    val subagentPreview: (agentId: String) -> SubagentPreview? = { null },
    /** Asks for (or refreshes) [subagentPreview]; throttled by the owner. */
    val onWantSubagentPreview: (agentId: String) -> Unit = {},
    /** Claude Code session tools: move a running foreground Bash / Agent call to the background (null = not offered). */
    val onRunInBackground: ((toolUseId: String) -> Unit)? = null,
    /** Whether a run-in-background request for that tool use id is in flight. */
    val isBackgrounding: (toolUseId: String) -> Boolean = { false },
    /** Claude Code session tools: "rewind files to before this message" for a user message id (null = not offered). */
    val onRewindFiles: ((userMessageId: String) -> Unit)? = null,
    /**
     * Leaving plan mode like Claude Code: switch the session to [mode] (`acceptEdits` or `default`)
     * and then approve the `ExitPlanMode` request. Null = not offered (no Claude Code session
     * tools, or offline): the card keeps the plain allow / deny.
     */
    val onApprovePlan: ((requestId: String, mode: String, label: String) -> Unit)? = null,
    /** Opens another session (a delegated task's session, or the one a task came from); null = not offered. */
    val onOpenSession: ((sessionId: String) -> Unit)? = null,
    /** Returns a delegated task's answer to this session (§7.16); null = not offered. */
    val onReturnDelegation: ((delegationId: String) -> Unit)? = null,
    /** Stops a delegated task still running; null = not offered. */
    val onCancelDelegation: ((delegationId: String) -> Unit)? = null,
    val onDraftAnswer: ((String) -> Unit)? = null,
    val onAsyncReply: ((String) -> Unit)? = null,
    val cwd: String? = null,
    val onLoadMessageImage: (suspend (path: String, eventId: String) -> ByteArray?)? = null,
    val earlierImagePaths: (eventId: String) -> Set<String> = { emptySet() },
)

internal fun RenderContext.forEventImages(eventId: String) = copy(
    onLoadImageBytes = onLoadMessageImage?.let { load -> { path -> load(path, eventId) } } ?: onLoadImageBytes,
    onViewImage = onViewImage?.let { view -> { image -> view(image.copy(eventId = eventId)) } },
)

typealias EventRenderer = @Composable (item: RenderItem, ctx: RenderContext) -> Unit

/**
 * Component registry keyed by `AgentEvent.kind` (docs/PROTOCOL.md §10.2). Unknown kinds fall back to
 * [GenericEventCard]; the `ui` kind dispatches again on `data.component` through [UiComponentRegistry].
 */
object AgentEventRegistry {
    val renderers: Map<String, EventRenderer> = mapOf(
        EventKinds.USER_MESSAGE to { i, c -> UserMessage(i, c) },
        EventKinds.ASSISTANT_MESSAGE to { i, c -> AssistantMessage(i, c) },
        EventKinds.REASONING to { i, c -> Reasoning(i, c.thoughtMs(i.key), c.isThinking?.invoke(i.key) ?: i.event.streaming) },
        EventKinds.TOOL_CALL to { i, c -> ToolCall(i, c) },
        EventKinds.TOOL_RESULT to { i, c -> ToolResultStandalone(i, c) },
        EventKinds.FILE_CHANGE to { i, c -> FileChange(i, c) },
        EventKinds.PLAN to { i, _ -> Plan(i) },
        EventKinds.APPROVAL_REQUEST to { i, c -> ApprovalRequest(i, c) },
        EventKinds.APPROVAL_RESOLVED to { i, _ -> ApprovalResolved(i) },
        EventKinds.QUESTION to { i, c -> Question(i, c) },
        EventKinds.SUBAGENT to { i, c -> Subagent(i, c) },
        EventKinds.STATUS to { i, _ -> StatusRow(i) },
        EventKinds.ERROR to { i, _ -> ErrorRow(i) },
        EventKinds.SYSTEM to { i, c -> if (c.agent == "codex") CodexActivity(i, c.onDraftAnswer) else SystemRow(i) },
        EventKinds.USAGE to { i, c -> UsageRow(i, c) },
        EventKinds.UI to { i, c -> UiComponent(i, c) },
        EventKinds.DELEGATION to { i, c -> DelegationCard(i, c) },
    )

    fun rendererFor(kind: String): EventRenderer = renderers[kind] ?: { i, _ -> GenericEventCard(i) }

    /** For docs/tests: kinds with a dedicated renderer. */
    val supportedKinds: Set<String> get() = renderers.keys
}

/** `ui` events: `data.component` = "<namespace>.<name>" → Composable; fallback = structured JSON card. */
object UiComponentRegistry {
    val components: Map<String, @Composable (props: JsonObject, version: Int) -> Unit> = emptyMap()
}
