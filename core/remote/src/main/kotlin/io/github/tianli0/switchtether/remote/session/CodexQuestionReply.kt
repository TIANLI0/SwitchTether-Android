package io.github.tianli0.switchtether.remote.session

import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Codex receives asynchronous answers as ordinary user input keyed to the original questions. */
object CodexQuestionReply {
    private const val OPEN = "<send_user_message_question_reply>"
    private const val CLOSE = "</send_user_message_question_reply>"

    fun encode(questions: List<JsonObject>, values: Map<String, String>): String? {
        val entries = questions.mapNotNull { q ->
            val id = q.str("questionItemId") ?: return@mapNotNull null
            val answer = values[id]?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            buildJsonObject {
                put("questionItemId", id)
                put("question", q.str("title").orEmpty())
                put("answer", answer)
            }
        }
        return if (entries.isEmpty()) null else "$OPEN\n${JsonArray(entries)}\n$CLOSE"
    }

    fun display(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith(OPEN) || !trimmed.endsWith(CLOSE)) return text
        val body = trimmed.removePrefix(OPEN).removeSuffix(CLOSE)
        val entries = runCatching { ProtocolJson.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return text
        if (entries.isEmpty()) return text
        return entries.map { entry ->
            val q = entry as? JsonObject ?: return text
            val key = q.stringValue("questionItemId") ?: return text
            val parts = runCatching { ProtocolJson.parseToJsonElement(key) as? JsonArray }.getOrNull() ?: return text
            if (parts.size != 3 || parts[0] != JsonPrimitive("request_user_input_async")) return text
            val item = parts[1] as? JsonPrimitive ?: return text
            val index = parts[2] as? JsonPrimitive ?: return text
            if (!item.isString || item.content.isEmpty() || index.isString || index.content.toULongOrNull() == null) return text
            val answer = q.stringValue("answer") ?: return text
            listOfNotNull(q.stringValue("question")?.takeIf(String::isNotEmpty), answer).joinToString(" — ")
        }.joinToString("\n")
    }

    private fun JsonObject.stringValue(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
