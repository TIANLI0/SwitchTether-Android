package io.github.tianli0.switchtether.remote.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Delegation (docs/PROTOCOL.md §7.16): from one session (the parent) the user hands a task to
 * another agent; the desktop runs it as a new managed session (the child) in the same folder.
 */

/** What the child is given besides the task: files the desktop writes for it. */
@Serializable
data class DelegationContext(
    /** The parent's last N turns as `conversation.md` (0..10). */
    val recentTurns: Int = 0,
    /** The parent's last turn's changes as `turn.diff`. */
    val turnDiff: Boolean = false,
    /** The folder's uncommitted changes as `uncommitted.diff`. */
    val uncommitted: Boolean = false,
)

/** `POST /v1/sessions/{parentId}/delegations`. */
@Serializable
data class DelegateBody(
    val commandId: String,
    val agent: String,
    val task: String,
    val model: String? = null,
    val effort: String? = null,
    val permissionMode: String? = null,
    val context: DelegationContext = DelegationContext(),
    /** Attachments uploaded for the parent session. */
    val attachments: List<String> = emptyList(),
    /** `manual` (the phone returns the answer) or `auto` (the desktop does when the child finishes). */
    val returnMode: String = DelegationView.RETURN_MANUAL,
)

/** A delegation as the desktop reports it; also the data of a `delegation` event. */
@Serializable
data class DelegationView(
    val delegationId: String,
    val parentSessionId: String = "",
    val childSessionId: String = "",
    val agent: String = "unknown",
    val model: String? = null,
    val effort: String? = null,
    val permissionMode: String? = null,
    val task: String = "",
    /** Names of the context files written for the child. */
    val context: List<String> = emptyList(),
    val returnMode: String = RETURN_MANUAL,
    /** `starting`, `running`, `waiting`, `completed`, `failed`, `interrupted`. */
    val status: String = "starting",
    val result: String? = null,
    val resultTruncated: Boolean = false,
    val error: String? = null,
    val createdAtMs: Long = 0,
    val finishedAtMs: Long? = null,
    val returnedAtMs: Long? = null,
    val returnError: String? = null,
) {
    /** The child is still working on it (or has not begun). */
    val active: Boolean get() = status == "starting" || status == "running" || status == "waiting"
    val completed: Boolean get() = status == "completed"
    val returned: Boolean get() = returnedAtMs != null

    companion object {
        const val RETURN_MANUAL = "manual"
        const val RETURN_AUTO = "auto"

        /** The view in a `delegation` event's data (null when it cannot be read). */
        fun of(data: JsonObject): DelegationView? =
            runCatching { ProtocolJson.decodeFromJsonElement(serializer(), data) }.getOrNull()
    }
}

/** `user_message.data.delegation`: the first message of a delegated session. */
@Serializable
data class DelegationOrigin(val delegationId: String, val fromSessionId: String) {
    companion object {
        fun of(data: JsonObject): DelegationOrigin? = (data["delegation"] as? JsonObject)?.let {
            runCatching { ProtocolJson.decodeFromJsonElement(serializer(), it) }.getOrNull()
        }
    }
}

/** `user_message.data.delegationResult`: an answer returned from a delegated session. */
@Serializable
data class DelegationResult(
    val delegationId: String,
    val agent: String = "unknown",
    val model: String? = null,
    val effort: String? = null,
    val task: String? = null,
    val result: String? = null,
) {
    companion object {
        fun of(data: JsonObject): DelegationResult? = (data["delegationResult"] as? JsonObject)?.let {
            runCatching { ProtocolJson.decodeFromJsonElement(serializer(), it) }.getOrNull()
        }
    }
}

/** Where a delegated session's task came from (`SessionSummary.delegatedFrom`). */
@Serializable
data class DelegatedFrom(val sessionId: String, val delegationId: String)
