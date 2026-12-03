package io.github.tianli0.switchtether.remote

import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.session.AgyTaskView
import io.github.tianli0.switchtether.remote.session.ToolView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyTaskViewTest {
    @Test
    fun quotedTranscriptArgumentsAndAcpArgumentsReadTheSame() {
        val raw = ProtocolJson.parseToJsonElement("""{"Action":"send_input","TaskId":"conv/task-1","Input":"yes\n"}""").obj()
        val quoted = ProtocolJson.parseToJsonElement("""{"Action":"\"send_input\"","TaskId":"\"conv/task-1\"","Input":"\"yes\\n\""}""").obj()
        val fields = ToolView.inputFields("manage_task", null, raw)
        assertEquals(fields, ToolView.inputFields("manage_task", "task", quoted))
        assertEquals(ToolView.Value.Text("yes\n", mono = true), fields.last().value)
        assertEquals(listOf(ToolView.Label.ACTION, ToolView.Label.TASK, ToolView.Label.CONTENT), fields.map { it.label })
        assertEquals("task", ToolView.categoryFor("manage_task", null))
    }

    @Test
    fun statusHeadersAreSeparateFromUntrustedLogText() {
        val output = ToolView.output("manage_task", "task", null,
            "Task: conv/task-1\nStatus: RUNNING\nLog: file:///tmp/task-1.log\nLog output:\nStatus: DONE\n1 completed") as ToolView.Output.Fields
        assertEquals(ToolView.Value.TaskStatus("RUNNING"), output.fields.single { it.label == ToolView.Label.STATUS }.value)
        assertEquals(ToolView.Value.Text("Status: DONE\n1 completed", mono = true), output.fields.last().value)
    }

    @Test
    fun listAndEmptyListUseTaskFields() {
        val output = AgyTaskView.output("""{"tasks":[{"taskId":"conv/task-1","status":"RUNNING","command":"cargo test"},{"id":"task-2","status":"DONE"}]}""") as ToolView.Output.Fields
        assertEquals(2, output.fields.count { it.label == ToolView.Label.TASK })
        val empty = AgyTaskView.output("[]") as ToolView.Output.Fields
        assertEquals(ToolView.Value.TaskStatus("EMPTY"), empty.fields.single().value)
    }

    @Test
    fun unknownRepliesKeepTheOriginalOutput() {
        assertNull(AgyTaskView.output("Task cancelled."))
        assertNull(AgyTaskView.output("[{\"unexpected\":true}]"))
        assertNull(AgyTaskView.output("Task output that is still streaming"))
        assertTrue(ToolView.inputFields("manage_task", null,
            ProtocolJson.parseToJsonElement("""{"Action":"status","FutureOption":true}""").obj()).any { it.key == "FutureOption" })
    }
}
