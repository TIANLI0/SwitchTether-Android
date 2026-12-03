package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.ui.common.ConfirmDialog
import io.github.tianli0.coui17.patterns.PageDefaults
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.coui17.patterns.SmallButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.input.couiLongPressSelection
import io.github.suqi8.coui.kmp.input.couiLongPressSelectionItem
import io.github.suqi8.coui.kmp.input.rememberCOUILongPressSelectionState
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.connection.ConnectionManager
import io.github.tianli0.switchtether.connection.NotConnectedException
import io.github.tianli0.switchtether.domain.SessionRepository
import io.github.tianli0.switchtether.remote.command.CommandOutcome
import io.github.tianli0.switchtether.remote.protocol.PermissionModeOption
import io.github.tianli0.switchtether.remote.session.ClaudeTools
import io.github.tianli0.switchtether.remote.session.ContextUsage
import io.github.tianli0.switchtether.remote.session.ExportedConversation
import io.github.tianli0.switchtether.remote.session.McpServerStatus
import io.github.tianli0.switchtether.remote.session.PlanView
import io.github.tianli0.switchtether.remote.session.RewindResult
import io.github.tianli0.coui17.patterns.PanelSheet
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.common.LoadableContent
import io.github.tianli0.switchtether.ui.common.Page
import io.github.tianli0.coui17.patterns.TextInput
import io.github.tianli0.switchtether.ui.common.UiError
import io.github.tianli0.coui17.patterns.pageListPadding
import io.github.tianli0.coui17.patterns.pageScroll
import io.github.tianli0.switchtether.ui.common.rememberPageListState
import io.github.tianli0.coui17.patterns.StatusDot
import io.github.tianli0.switchtether.ui.containerViewModel
import io.github.tianli0.switchtether.ui.markdown.MarkdownView
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// ---- Shared helpers (also used by SessionDetailViewModel / AgentMapViewModel) ---------------------

/** A session tool the desktop refused or that did not get through, with the message to show. */
class ToolCallException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The response body of a Claude Code session tool, or why there is none. Never retried. */
fun claudeToolResult(out: CommandOutcome): Result<JsonElement> = when (out) {
    is CommandOutcome.Succeeded -> Result.success(out.response.body)
    is CommandOutcome.Rejected -> Result.failure(ToolCallException(out.error.body.message.ifBlank { out.error.code }, out.error))
    is CommandOutcome.NotSent ->
        if (out.cause is NotConnectedException) Result.failure(out.cause) else Result.failure(ToolCallException(ConnectionManager.describe(out.cause), out.cause))
    is CommandOutcome.Unknown -> Result.failure(ToolCallException(ConnectionManager.describe(out.cause), out.cause))
    is CommandOutcome.InProgress -> Result.failure(ToolCallException("command_in_progress"))
}

fun toolErrorMessage(t: Throwable): String =
    (t as? ToolCallException)?.message ?: UiError.from(t).detail ?: t.message ?: t.javaClass.simpleName

private fun toolUiError(t: Throwable): UiError =
    if (t is ToolCallException) UiError(UiError.Kind.SERVER, t.message) else UiError.from(t)

fun jsonOf(vararg pairs: Pair<String, String>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to JsonPrimitive(v) })

fun rewindParams(userMessageId: String, dryRun: Boolean): JsonObject =
    JsonObject(mapOf("userMessageId" to JsonPrimitive(userMessageId), "dryRun" to JsonPrimitive(dryRun)))

/** `messageUuid` of a send response (Claude Code sessions SwitchTether started). */
fun queuedMessageUuid(body: JsonElement?): String? = ClaudeTools.messageUuidOf(body)

/** Runs one tool through [repo] and maps the outcome. */
@Suppress("TooGenericExceptionCaught")
suspend fun SessionRepository.runClaudeTool(sessionId: String, action: String, params: JsonObject = JsonObject(emptyMap())): Result<JsonElement> = try {
    claudeToolResult(claudeTool(sessionId, action, params))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

// ---- Session tools page ---------------------------------------------------------------------------

data class SessionToolsState(
    val context: Loadable<ContextUsage> = Loadable.Loading,
    val plan: Loadable<PlanView> = Loadable.Loading,
    val mcp: Loadable<List<McpServerStatus>> = Loadable.Loading,
    val reconnecting: Set<String> = emptySet(),
    val reconnected: Set<String> = emptySet(),
    val mcpErrors: Map<String, String> = emptyMap(),
    val asking: Boolean = false,
    val answer: String? = null,
    val askError: String? = null,
    val renaming: Boolean = false,
    val renameError: String? = null,
    val renamed: Boolean = false,
    val exporting: Boolean = false,
    val exportError: String? = null,
)

class SessionToolsViewModel(
    private val sessionId: String,
    private val repo: SessionRepository,
    autoLoad: Boolean = true,
) : ViewModel() {
    private val _state = MutableStateFlow(SessionToolsState())
    val state: StateFlow<SessionToolsState> = _state.asStateFlow()

    private val _exports = Channel<ExportedConversation>(Channel.BUFFERED)

    /** Exported conversations, handed to the share sheet once each. */
    val exports: Flow<ExportedConversation> = _exports.receiveAsFlow()

    private var loadedContext = false
    private var loadedPlan = false
    private var loadedMcp = false

    init {
        if (autoLoad) refreshAll()
    }

    fun refreshAll() {
        ensureLoaded(context = true, plan = true, mcp = true)
    }

    fun ensureLoaded(context: Boolean, plan: Boolean, mcp: Boolean) {
        if (context && !loadedContext) {
            loadedContext = true
            loadContext()
        }
        if (plan && !loadedPlan) {
            loadedPlan = true
            loadPlan()
        }
        if (mcp && !loadedMcp) {
            loadedMcp = true
            loadMcp()
        }
    }

    private suspend fun <T> load(action: String, parse: (JsonElement) -> T): Loadable<T> =
        repo.runClaudeTool(sessionId, action).fold({ Loadable.Ready(parse(it)) }, { Loadable.Failed(toolUiError(it)) })

    fun loadContext() {
        _state.update { it.copy(context = Loadable.Loading) }
        viewModelScope.launch {
            val r = load(ClaudeTools.CONTEXT_USAGE, ClaudeTools::parseContextUsage)
            _state.update { it.copy(context = r) }
        }
    }

    fun loadPlan() {
        _state.update { it.copy(plan = Loadable.Loading) }
        viewModelScope.launch {
            val r = load(ClaudeTools.PLAN, ClaudeTools::parsePlan)
            _state.update { it.copy(plan = r) }
        }
    }

    fun loadMcp() {
        _state.update { it.copy(mcp = Loadable.Loading) }
        viewModelScope.launch {
            val r = load(ClaudeTools.MCP_STATUS, ClaudeTools::parseMcpStatus)
            _state.update { it.copy(mcp = r) }
        }
    }

    fun reconnect(server: String) {
        if (server in _state.value.reconnecting) return
        _state.update { it.copy(reconnecting = it.reconnecting + server, reconnected = it.reconnected - server, mcpErrors = it.mcpErrors - server) }
        viewModelScope.launch {
            val r = repo.runClaudeTool(sessionId, ClaudeTools.MCP_RECONNECT, jsonOf("server" to server))
            _state.update { st ->
                st.copy(
                    reconnecting = st.reconnecting - server,
                    reconnected = if (r.isSuccess) st.reconnected + server else st.reconnected,
                    mcpErrors = r.exceptionOrNull()?.let { st.mcpErrors + (server to toolErrorMessage(it)) } ?: st.mcpErrors,
                )
            }
            if (r.isSuccess) {
                val fresh = load(ClaudeTools.MCP_STATUS, ClaudeTools::parseMcpStatus)
                if (fresh is Loadable.Ready) _state.update { it.copy(mcp = fresh) }
            }
        }
    }

    /** A quick question answered without interrupting the current task (/btw). */
    fun ask(question: String) {
        val q = question.trim()
        if (q.isEmpty() || _state.value.asking) return
        _state.update { it.copy(asking = true, answer = null, askError = null) }
        viewModelScope.launch {
            val r = repo.runClaudeTool(sessionId, ClaudeTools.SIDE_QUESTION, jsonOf("question" to q))
            _state.update { st ->
                r.fold(
                    { st.copy(asking = false, answer = ClaudeTools.parseAnswer(it)) },
                    { st.copy(asking = false, askError = toolErrorMessage(it)) },
                )
            }
        }
    }

    fun export() {
        if (_state.value.exporting) return
        _state.update { it.copy(exporting = true, exportError = null) }
        viewModelScope.launch {
            val r = repo.runClaudeTool(sessionId, ClaudeTools.EXPORT)
            r.onSuccess { _exports.trySend(ClaudeTools.parseExport(it)) }
            _state.update { it.copy(exporting = false, exportError = r.exceptionOrNull()?.let(::toolErrorMessage)) }
        }
    }

    fun setRenaming(busy: Boolean, error: String? = null, done: Boolean = false) {
        _state.update { it.copy(renaming = busy, renameError = error, renamed = done) }
    }
}

