package io.github.tianli0.switchtether.remote.session

import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Antigravity background task replies, kept separate from sub-agent conversations. */
object AgyTaskView {
    fun decode(text: String): String {
        if (!text.startsWith('"') || !text.endsWith('"')) return text
        return (runCatching { ProtocolJson.parseToJsonElement(text) }.getOrNull() as? JsonPrimitive)?.contentOrNull ?: text
    }

    fun output(text: String): ToolView.Output? {
        val json = runCatching { ProtocolJson.parseToJsonElement(text) }.getOrNull()
        val tasks = (json as? JsonArray) ?: (json.obj()?.get("tasks") as? JsonArray)
        if (tasks != null) {
            if (tasks.isEmpty()) return ToolView.Output.Fields(listOf(ToolView.Field(ToolView.Label.TASK, ToolView.Value.TaskStatus("EMPTY"))))
            val fields = tasks.flatMap { entry ->
                val task = entry.obj() ?: return null
                val id = task.str("taskId", "task_id", "id", "TaskId") ?: return null
                buildList {
                    add(ToolView.Field(ToolView.Label.TASK, ToolView.Value.Text(id, mono = true)))
                    task.str("status", "Status")?.let { add(ToolView.Field(ToolView.Label.STATUS, ToolView.Value.TaskStatus(it))) }
                    task.str("command", "commandLine", "description")?.let { add(ToolView.Field(ToolView.Label.DESCRIPTION, ToolView.Value.Text(it, mono = true))) }
                }
            }
            return ToolView.Output.Fields(fields)
        }
        // Only parse headers: log lines can themselves contain "Status:" or "Task:".
        val header = text.substringBefore("Log output:")
        val fields = buildList {
            for (line in header.lineSequence()) {
                val key = line.substringBefore(':').trim().lowercase()
                val value = line.substringAfter(':', "").trim()
                if (value.isEmpty()) continue
                when (key) {
                    "task" -> add(ToolView.Field(ToolView.Label.TASK, ToolView.Value.Text(value, mono = true)))
                    "status" -> add(ToolView.Field(ToolView.Label.STATUS, ToolView.Value.TaskStatus(value)))
                    "log" -> add(ToolView.Field(ToolView.Label.LOG, ToolView.Value.Text(value, mono = true)))
                }
            }
            if (isNotEmpty() && text.contains("Log output:")) {
                val log = text.substringAfter("Log output:").trim()
                if (log.isNotEmpty()) add(ToolView.Field(ToolView.Label.LOG, ToolView.Value.Text(log, mono = true)))
            }
        }
        return fields.takeIf { it.isNotEmpty() }?.let { ToolView.Output.Fields(it) }
    }
}
