package io.github.tianli0.switchtether.remote

import io.github.tianli0.switchtether.remote.protocol.AgentEvent
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.session.SubagentInternals
import io.github.tianli0.switchtether.remote.session.ToolView
import io.github.tianli0.switchtether.remote.session.ToolView.Label
import io.github.tianli0.switchtether.remote.session.ToolView.Output
import io.github.tianli0.switchtether.remote.session.ToolView.Value
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolViewTest {
    private fun obj(json: String): JsonObject = ProtocolJson.parseToJsonElement(json).jsonObject

    @Test
    fun statusAgreesWithTheResultWithoutLosingRefusalOrBackgroundState() {
        assertEquals("failed", ToolView.status(obj("""{"status":"running"}"""), obj("""{"exitCode":2}""")))
        assertEquals("completed", ToolView.status(obj("""{"status":"running"}"""), obj("""{"exitCode":0}""")))
        assertEquals("running", ToolView.status(obj("""{"status":"running","background":true}"""), obj("""{"isError":false}""")))
        assertEquals("denied", ToolView.status(obj("""{"status":"denied"}"""), obj("""{"isError":true}""")))
        assertEquals("interrupted", ToolView.status(obj("""{"status":"interrupted","exitCode":130}""")))
    }

    @Test
    fun codexWebActionsKeepQueriesAndPageTargets() {
        val search = obj("""{"id":"ws_1","type":"webSearch","action":{"type":"search","queries":["rust"]}}""")
        assertEquals(listOf(Field(Label.QUERY, Value.Chips(listOf("rust")))), ToolView.inputFields("web_search", "web", search))

        val find = obj("""{"action":{"type":"findInPage","url":"https://example.com","pattern":"tokio"}}""")
        assertEquals(
            listOf(Field(Label.URL, Value.Link("https://example.com")), Field(Label.PATTERN, Value.Text("tokio", mono = true))),
            ToolView.inputFields("web_search", "web", find),
        )
    }

    @Test
    fun antigravitySearchUsesAcpInputNames() {
        val input = obj("""{"Query":"needle","SearchPath":"/workspace","Includes":["*.kt"],"CaseInsensitive":true}""")
        assertEquals(
            listOf(Label.PATTERN, Label.PATH, Label.FILE_FILTER, Label.OPTIONS),
            ToolView.inputFields("grep_search", "search", input).map { it.label },
        )
        assertEquals("web", ToolView.categoryFor("search_web", "search"))
        val shell = obj("""{"input":{"CommandLine":"Get-ChildItem"}}""")
        assertEquals("Get-ChildItem", io.github.tianli0.switchtether.remote.session.ToolCommands.raw(shell))
    }

    @Test
    fun opencodeGrepGroupsMatchesByFileAndLine() {
        val output = "Found 2 matches (showing first 2)\n/work/a.kt:\n  Line 12: first\n/work/b.kt:\n  Line 4: second"
        val result = ToolView.output("grep", "search", null, output) as Output.Matches
        assertEquals(listOf("/work/a.kt", "/work/b.kt"), result.groups.map { it.path })
        assertEquals(listOf(12L, 4L), result.groups.flatMap { it.lines }.map { it.line })
    }

    @Test
    fun deepSeekHarnessWebSearchDisplaysStructuredLinks() {
        val output = """{"results":[{"url":"https://example.com","title":"Example"}],"summary":"A result"}"""
        assertEquals(
            Output.Links(listOf(ToolView.LinkItem("Example", "https://example.com")), "A result"),
            ToolView.output("web_search", "web", null, output),
        )
        assertNull(ToolView.output("grep", "search", null, "Search output could not be parsed"))
    }

    @Test
    fun grepInputReadsAsLabelledFields() {
        val f = ToolView.inputFields("Grep", "search", obj("""{"pattern":"keepalive","path":"PROTOCOL.md","output_mode":"content","-i":true,"-C":2,"glob":"*.md"}"""))
        assertEquals(listOf(Label.PATTERN, Label.PATH, Label.FILE_FILTER, Label.OUTPUT_MODE, Label.OPTIONS), f.map { it.label })
        assertEquals(Value.Text("keepalive", mono = true), f[0].value)
        assertEquals(Value.Mode(ToolView.OutputMode.CONTENT), f[3].value)
        assertEquals(Value.Options(listOf(ToolView.Opt.IGNORE_CASE to null, ToolView.Opt.CONTEXT to 2L)), f[4].value)
    }

    @Test
    fun webToolsAndToolSearch() {
        val search = ToolView.inputFields("WebSearch", "web", obj("""{"query":"Kotlin StateFlow docs","mode":"standard","allowed_domains":["kotlinlang.org"]}"""))
        assertEquals(listOf(Label.QUERY, Label.ALLOWED_DOMAINS), search.map { it.label })
        val fetch = ToolView.inputFields("WebFetch", "web", obj("""{"url":"https://example.com","prompt":"Summarize the page in one sentence."}"""))
        assertEquals(Value.Link("https://example.com"), fetch[0].value)
        assertEquals(Label.PROMPT, fetch[1].label)
        val tools = ToolView.inputFields("ToolSearch", "search", obj("""{"query":"select:WebSearch,WebFetch"}"""))
        assertEquals(listOf(Field(Label.TOOLS, Value.Chips(listOf("WebSearch", "WebFetch")))), tools)
        // Codex keeps the query in `action`.
        val codex = ToolView.inputFields("web_search", "web", obj("""{"type":"search","query":"rust tokio select"}"""))
        assertEquals(Value.Text("rust tokio select"), codex.first().value)
    }

    @Test
    fun unknownToolsKeepTheirKeysWithoutJson() {
        val f = ToolView.inputFields("mcp__github__create_issue", "mcp", obj("""{"owner":"x","labels":["bug","ui"],"body":"line one\nline two","meta":{"a":1,"b":"two"}}"""))
        assertEquals(listOf("owner", "labels", "body", "meta"), f.map { it.key })
        assertTrue(f.all { it.label == Label.OTHER })
        assertEquals(Value.Chips(listOf("bug", "ui")), f[1].value)
        assertEquals(Value.Markdown("line one\nline two"), f[2].value)
        assertEquals(Value.Text("a: 1 · b: two"), f[3].value)
        assertEquals("output mode", ToolView.humanize("output_mode"))
        assertEquals("max results", ToolView.humanize("maxResults"))
    }

    @Test
    fun todosAndAgentsAndHandback() {
        val todos = ToolView.inputFields("TodoWrite", "todo", obj("""{"todos":[{"content":"A","status":"completed"},{"content":"B","status":"in_progress"}]}"""))
        assertEquals(Value.Todos(listOf(ToolView.Todo("A", "completed"), ToolView.Todo("B", "in_progress"))), todos.single().value)
        val agent = ToolView.inputFields("Agent", "task", obj("""{"description":"search tools check","subagent_type":"general-purpose","prompt":"Run these tools"}"""))
        assertEquals(listOf(Label.DESCRIPTION, Label.AGENT_TYPE, Label.PROMPT), agent.map { it.label })
        val back = ToolView.inputFields("SubagentHandback", "other", obj("""{"message":"All four tools ran."}"""))
        assertEquals(Value.Markdown("All four tools ran."), back.single().value)
    }

    @Test
    fun webSearchOutputBecomesLinks() {
        val text = "Web search results for query: \"Kotlin StateFlow docs\"\n\n" +
            "Links: [{\"title\":\"kotlinlang.org\",\"url\":\"https://kotlinlang.org/a\"},{\"title\":\"StateFlow and SharedFlow\",\"url\":\"https://developer.android.com/b\"}]\n\n" +
            "StateFlow is a state-holder observable flow.\n\nREMINDER: You MUST include the sources above in your response."
        val out = ToolView.output("WebSearch", "web", null, text) as Output.Links
        assertEquals(listOf("https://kotlinlang.org/a", "https://developer.android.com/b"), out.links.map { it.url })
        assertEquals("StateFlow is a state-holder observable flow.", out.text)
    }

    @Test
    fun searchOutputsByShape() {
        val glob = ToolView.output("Glob", "search", obj("""{"pattern":"*.md"}"""), "PROTOCOL.md\nARCHITECTURE.md") as Output.Files
        assertEquals(listOf("PROTOCOL.md", "ARCHITECTURE.md"), glob.paths)

        val one = ToolView.output("Grep", "search", obj("""{"pattern":"keepalive","path":"PROTOCOL.md","output_mode":"content"}"""),
            "152:{ \"type\": \"keepalive\" }\n170:  `{ \"type\": \"keepalive\" }`") as Output.Matches
        assertEquals("PROTOCOL.md", one.groups.single().path)
        assertEquals(listOf(152L, 170L), one.groups.single().lines.map { it.line })

        val many = ToolView.output("Grep", "search", obj("""{"pattern":"x","output_mode":"content"}"""),
            "src/a.kt:3:val x = 1\nsrc/a.kt-4-// ctx\n--\nD:\\w\\b.kt:9:x()") as Output.Matches
        assertEquals(listOf("src/a.kt", "D:\\w\\b.kt"), many.groups.map { it.path })
        assertTrue(many.groups[0].lines[1].context)

        val files = ToolView.output("Grep", "search", obj("""{"pattern":"relay"}"""), "Found 2 files\nPROTOCOL.md\nRELAY.md") as Output.Files
        assertEquals(listOf("PROTOCOL.md", "RELAY.md"), files.paths)
        // "Found 2 files" only repeats the count the card shows.
        assertNull(files.note)
        assertEquals(Output.ToolsLoaded(listOf("WebSearch", "WebFetch")), ToolView.output("ToolSearch", "search", null, "WebSearch\nWebFetch"))

        val counts = ToolView.output("Grep", "search", obj("""{"pattern":"a","output_mode":"count"}"""), "a.md:3\nb.md:1\n\nFound 4 total occurrences across 2 files.") as Output.Counts
        assertEquals(listOf("a.md" to 3L, "b.md" to 1L), counts.rows)
    }

    @Test
    fun jsonAnswersAreNotShownAsJson() {
        assertEquals(Output.ToolsLoaded(listOf("WebSearch", "WebFetch")),
            ToolView.output("ToolSearch", "search", null, """[{"type":"tool_reference","tool_name":"WebSearch"},{"type":"tool_reference","tool_name":"WebFetch"}]"""))
        assertEquals(Output.Markdown("Report delivered to your caller."),
            ToolView.output("SubagentHandback", "other", null, """{"success":true,"message":"Report delivered to your caller."}"""))
        val fields = ToolView.output("mcp__x__y", "mcp", null, """{"id":42,"state":"open"}""") as Output.Fields
        assertEquals(listOf("id", "state"), fields.fields.map { it.key })
        // Plain shell-like output stays as it is.
        assertNull(ToolView.output("Bash", "shell", null, "total 3\nfile"))
    }

    @Test
    fun agentResultLosesItsBookkeeping() {
        val stub = "  This agent's report was delivered to you as a message from \"a505\" (its SubagentHandback call). Read it there; it is not repeated here.\n  \n" +
            "agentId: a505 (use SendMessage with to: 'a505', summary: '<5-10 word recap>' to continue this agent)\n<usage>subagent_tokens: 31564\ntool_uses: 5\nduration_ms: 12442</usage>"
        assertEquals("", ToolView.cleanAgentResult(stub))
        assertEquals("Found 3 files.", ToolView.cleanAgentResult("Found 3 files.\n\nagentId: x (use SendMessage with to: 'x')\n<usage>tool_uses: 2</usage>"))
    }

    private fun ev(id: String, kind: String, parent: String? = null, data: JsonObject = JsonObject(emptyMap())) =
        AgentEvent(id = id, seq = 0, sessionId = "s", ts = "", kind = kind, parentId = parent, data = data)

    @Test
    fun subagentStepsStayOutOfTheConversation() {
        val call = ev("c1", "tool_call", data = buildJsonObject { put("name", "Agent"); put("callId", "toolu_1"); put("category", "task") })
        val inner = ev("i1", "tool_call", parent = "toolu_1", data = buildJsonObject { put("name", "Grep") })
        val deeper = ev("i2", "tool_result", parent = "i1")
        val ask = ev("q1", "approval_request", parent = "toolu_1")
        val mine = ev("m1", "assistant_message")
        // Before the sub-agent's row exists, the call alone marks it.
        assertEquals(listOf("c1", "q1", "m1"), SubagentInternals.drop(listOf(call, inner, deeper, ask, mine)).map { it.id })
        // Live: the call came earlier.
        assertEquals(emptyList<String>(), SubagentInternals.drop(listOf(inner), known = listOf(call)).map { it.id })
        val row = ev("sa:toolu_1", "subagent", parent = "toolu_1", data = buildJsonObject { put("callId", "toolu_1") })
        assertEquals(listOf("sa:toolu_1"), SubagentInternals.drop(listOf(row, inner)).map { it.id })
    }

    private fun Field(label: Label, value: Value) = ToolView.Field(label, value)
}
