package io.github.tianli0.switchtether.remote

import io.github.tianli0.switchtether.remote.api.RemoteApi
import io.github.tianli0.switchtether.remote.protocol.ApiErrorEnvelope
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.Capability
import io.github.tianli0.switchtether.remote.protocol.ControlLevel
import io.github.tianli0.switchtether.remote.protocol.ErrorCodes
import io.github.tianli0.switchtether.remote.protocol.Hello
import io.github.tianli0.switchtether.remote.protocol.PairRequest
import io.github.tianli0.switchtether.remote.protocol.PairResponse
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.remote.session.InjectedText
import io.github.tianli0.switchtether.remote.session.ToolView
import java.io.File
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parses the shared JSON fixtures in protocol/fixtures (copied from the desktop repo, where the Rust tests parse them). */
class ProtocolFixturesTest {
    private fun fixture(name: String): String {
        val dir = System.getProperty("switchtether.fixtures") ?: "../../protocol/fixtures"
        val f = File(dir, name)
        assertTrue("fixture missing: ${f.absolutePath}", f.isFile)
        return f.readText()
    }

    @Test
    fun codexImageGenerationPlaceholder() {
        val event = ProtocolJson.decodeFromString<io.github.tianli0.switchtether.remote.protocol.AgentEvent>(
            fixture("codex_image_pending.json"),
        )
        assertEquals("assistant_message", event.kind)
        assertTrue(event.streaming)
        assertEquals("true", event.data["imageGenerationPending"].toString())
    }

    @Test
    fun codexViewedImageUsesTheFileToolCard() {
        val event = ProtocolJson.decodeFromString<io.github.tianli0.switchtether.remote.protocol.AgentEvent>(
            fixture("codex_image_view.json"),
        )
        assertEquals("tool_call", event.kind)
        assertEquals("view_image", event.data.str("name"))
        assertEquals("completed", event.data.str("status"))
        assertEquals("C:/workspace/图 + 1.png", io.github.tianli0.switchtether.remote.session.ToolFiles.path(event.data))
    }

    @Test
    fun codexDesktopReplaysItemsInCanonicalOrderAndPreservesVoiceAndDiff() {
        val events = ProtocolJson.decodeFromString<List<io.github.tianli0.switchtether.remote.protocol.AgentEvent>>(
            fixture("codex_desktop.json"),
        )
        assertEquals(3500L, events[0].data.long("durationMs"))
        assertEquals("delegation", events[1].data.str("deliveryKind"))
        assertEquals(true, events[1].data.bool("isSteer"))
        assertEquals(1L, events[2].data.long("additions"))
        assertEquals("Hello there", events[3].data.str("text"))
        assertEquals(true, events[3].data.bool("voice"))
        val positioned = events.mapIndexed { index, event ->
            if (index > 1) event else event.copy(
                data = kotlinx.serialization.json.JsonObject(
                    event.data + ("timelinePosition" to kotlinx.serialization.json.JsonPrimitive(10 - index)),
                ),
            )
        }
        val log = AgentEventLog.of(events).upsert(positioned).upsert(positioned)
        assertEquals(listOf(events[1].id, events[0].id, events[2].id, events[3].id), log.renderItems().map { it.event.id })
        assertEquals(events.map { it.seq }, log.events.map { it.seq })
    }

    @Test
    fun codexTimelineKeepsImagesRenamesAndAnswerPhase() {
        val events = ProtocolJson.decodeFromString<List<io.github.tianli0.switchtether.remote.protocol.AgentEvent>>(
            fixture("codex_timeline.json"),
        )
        assertEquals(listOf("user_message", "file_change", "assistant_message", "assistant_message", "tool_call", "tool_result"), events.map { it.kind })
        assertEquals("turn-demo", events.map { it.turnId }.distinct().single())
        val image = (events[0].data["imageItems"] as kotlinx.serialization.json.JsonArray).single().jsonObject
        assertEquals("local", image.str("kind"))
        assertEquals("/workspace/example.png", image.str("path"))
        assertEquals("rename", events[1].data.str("change"))
        assertEquals("/workspace/example.md", events[1].data.str("path"))
        assertEquals("/workspace/readme.md", events[1].data.str("oldPath"))
        assertEquals("final_answer", events[2].data.str("phase"))
        val prompts = InjectedText.prompts(events[3].data)
        assertEquals(InjectedText.Prompt("Which file?", listOf("A", "B")), prompts.single())
        assertTrue(InjectedText.repeatsPrompts(events[3].data.str("text").orEmpty(), prompts))
        assertFalse(InjectedText.repeatsPrompts("More context", prompts))
        val search = AgentEventLog.of(events).renderItems().last()
        assertEquals("cx-w-search", search.event.id)
        val links = ToolView.output("web_search", "web", null, search.attachedResult?.data?.str("text")) as ToolView.Output.Links
        assertEquals("https://example.com/docs", links.links.single().url)
    }

    @Test
    fun systemResourcesFixture() {
        val r = ProtocolJson.decodeFromString(
            io.github.tianli0.switchtether.remote.protocol.SystemResources.serializer(),
            fixture("system_resources.json"),
        )
        assertEquals(24.5f, r.cpuPercent!!, 1e-4f)
        assertEquals(16, r.cpuCores)
        assertEquals(12_884_901_888L, r.memoryUsedBytes)
        assertEquals(34_359_738_368L, r.memoryTotalBytes)
        assertEquals(1, r.disks.size)
        assertEquals("C:", r.disks[0].name)
        assertEquals(1, r.gpus.size)
        assertEquals("NVIDIA GeForce RTX 4090", r.gpus[0].name)
        assertEquals(52, r.gpus[0].temperatureC)
    }

    @Test
    fun unifiedDiffHunksSplitsMultiHunkFileDiff() {
        val diff = """
            diff --git a/doc.txt b/doc.txt
            index 1111111..2222222 100644
            --- a/doc.txt
            +++ b/doc.txt
            @@ -1,3 +1,3 @@
             line 1
            -line 2
            +LINE TWO
             line 3
            @@ -18,3 +18,3 @@
             line 18
            -line 19
            +LINE NINETEEN
             line 20
        """.trimIndent()
        val hunks = io.github.tianli0.switchtether.remote.protocol.UnifiedDiffHunks.split(diff)
        assertEquals(2, hunks.size)
        assertTrue(hunks[0].patch.contains("--- a/doc.txt"))
        assertTrue(hunks[0].patch.contains("+LINE TWO"))
        assertFalse(hunks[0].patch.contains("+LINE NINETEEN"))
        assertTrue(hunks[1].patch.contains("--- a/doc.txt"))
        assertTrue(hunks[1].patch.contains("+LINE NINETEEN"))
    }

    @Test
    fun terminalScrollUpPatchShiftsExistingLines() {
        val line = { t: String -> io.github.tianli0.switchtether.remote.protocol.TermLine(listOf(io.github.tianli0.switchtether.remote.protocol.TermRun(t))) }
        val base = io.github.tianli0.switchtether.remote.terminal.TermScreen(
            version = 1,
            cols = 80,
            rows = 4,
            lines = listOf(line("a"), line("b"), line("c"), line("d")),
        )
        val frame = io.github.tianli0.switchtether.remote.terminal.TermFrame.parse(
            """{"type":"patch","version":2,"scrollUp":2,"lines":[{"y":2,"line":{"runs":[{"t":"e"}]}},{"y":3,"line":{"runs":[{"t":"f"}]}}]}""",
        )
        val next = base.apply(frame)
        assertEquals(listOf("c", "d", "e", "f"), next.lines.map { it.text })
    }

    @Test
    fun codexQuestionFixture() {
        val event = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.AgentEvent.serializer(), fixture("agent_question.json"))
        assertEquals("question", event.kind)
        val questions = event.data["questions"] as kotlinx.serialization.json.JsonArray
        assertEquals("true", questions[1].jsonObject["multiSelect"].toString())
        assertEquals("false", questions[1].jsonObject["required"].toString())
    }

    @Test
    fun usageProjectsFixture() {
        val v = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.ProjectUsageView.serializer(), fixture("usage_projects.json"))
        val p = v.projects.single()
        assertEquals("SwitchTether", p.project)
        assertEquals(2, p.sessionCount)
        assertEquals(3.125, p.costUsd, 1e-9)
        assertEquals(52000L + 18000L + 2400000L + 96000L, p.totalTokens)
        assertEquals("claude:0f8e5a2c-7d1b-4c3e-9a6f-1b2c3d4e5f60", p.sessions[0].id)
        assertNull(p.sessions[1].title)
        assertNull(v.otherProjects)
        assertEquals(4L, v.unattributed!!.requests)
    }

    @Test
    fun remoteStatsFixture() {
        val v = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.RemoteStatsView.serializer(), fixture("remote_stats.json"))
        assertEquals(5L, v.totals.tasks)
        assertEquals(16L, v.totals.approvals)
        assertEquals(5_400_000L, v.totals.taskMs)
        assertEquals(3, v.days.size)
        assertEquals("2026-11-24", v.days[1].date)
        assertEquals(0L, v.days[1].counters.messages)
        assertEquals(v.totals.tasks, v.days.sumOf { it.tasks })
        assertEquals(v.totals.foregroundMs, v.devices.sumOf { it.foregroundMs })
        assertNull(v.devices[1].name)
        assertEquals(true, v.devices[1].revoked)
        assertEquals(6, v.sessions)
        assertEquals(7.8125, v.cost!!.costUsd, 1e-9)
        assertEquals(24, v.hours.size)
        assertEquals(v.totals.tasks, v.hours.sumOf { it.tasks })
        assertEquals(21, v.hours.maxBy { it.actions }.hour)
        assertEquals(24, v.agentHours!!.size)
        assertEquals(150L, v.agentHours!![21].requests)
    }

    @Test
    fun hello() {
        val h = ProtocolJson.decodeFromString(Hello.serializer(), fixture("hello.json"))
        assertEquals(1, h.protocolVersion)
        assertEquals("DESKTOP-01", h.serverName)
        assertTrue(h.paired)
        assertEquals("0c3e9a77-2b9f-4f61-8a43-5d1b2e3f4a5b", h.deviceId)
        assertEquals(Hello.Compatibility.OK, h.compatibility())
        assertEquals(Hello.Compatibility.DESKTOP_TOO_OLD, h.copy(protocolVersion = 0, minProtocolVersion = 0).compatibility())
        assertEquals(Hello.Compatibility.APP_TOO_OLD, h.copy(protocolVersion = 3, minProtocolVersion = 2).compatibility())
    }

    @Test
    fun pairRequestRoundTripUsesWireFieldNames() {
        val req = ProtocolJson.decodeFromString(PairRequest.serializer(), fixture("pair_request.json"))
        assertEquals("android", req.platform)
        assertEquals("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE", req.stepUpPublicKey)
        val encoded = ProtocolJson.parseToJsonElement(ProtocolJson.encodeToString(PairRequest.serializer(), req)).jsonObject
        val expected = ProtocolJson.parseToJsonElement(fixture("pair_request.json")).jsonObject
        assertEquals(expected, encoded)
    }

    @Test
    fun messageWithAttachmentsAndUploadStateRoundTrip() {
        val body = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.SendMessageBody.serializer(), fixture("send_message_attachments.json"))
        assertEquals(2, body.attachments.size)
        val encoded = ProtocolJson.parseToJsonElement(ProtocolJson.encodeToString(io.github.tianli0.switchtether.remote.protocol.SendMessageBody.serializer(), body)).jsonObject
        assertEquals(ProtocolJson.parseToJsonElement(fixture("send_message_attachments.json")).jsonObject, encoded)
        val view = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.AttachmentView.serializer(), fixture("attachment_view.json"))
        assertEquals(2_097_152L, view.received)
        assertEquals(false, view.complete)
        val back = ProtocolJson.parseToJsonElement(ProtocolJson.encodeToString(io.github.tianli0.switchtether.remote.protocol.AttachmentView.serializer(), view)).jsonObject
        assertEquals(ProtocolJson.parseToJsonElement(fixture("attachment_view.json")).jsonObject, back)
    }

    @Test
    fun codePairRequestRoundTrip() {
        val req = ProtocolJson.decodeFromString(PairRequest.serializer(), fixture("pair_request_code.json"))
        assertEquals("042917", req.code)
        assertEquals(null, req.pairingId)
        val encoded = ProtocolJson.parseToJsonElement(ProtocolJson.encodeToString(PairRequest.serializer(), req)).jsonObject
        assertEquals(ProtocolJson.parseToJsonElement(fixture("pair_request_code.json")).jsonObject, encoded)
    }

    @Test
    fun pairRequestWithoutStepUpKeyOmitsField() {
        val req = PairRequest(pairingId = "p", secret = "s", deviceName = "d", stepUpPublicKey = null)
        val o = ProtocolJson.parseToJsonElement(ProtocolJson.encodeToString(PairRequest.serializer(), req)).jsonObject
        assertFalse(o.containsKey("stepUpPublicKey"))
        assertEquals("android", o.str("platform"))
    }

    @Test
    fun pairResponse() {
        val r = ProtocolJson.decodeFromString(PairResponse.serializer(), fixture("pair_response.json"))
        assertEquals("042317", r.verificationCode)
        assertTrue(r.stepUpEnabled)
        assertEquals(64, r.serverFingerprint.length)
    }

    @Test
    fun errorEnvelope() {
        val e = ProtocolJson.decodeFromString(ApiErrorEnvelope.serializer(), fixture("error.json")).error
        assertEquals(ErrorCodes.STEP_UP_REQUIRED, e.code)
        assertEquals("terminal", e.details?.str("scope"))
        assertFalse(e.retryable)
        assertNull(e.requestId)
    }

    @Test
    fun sessionShapesFromServer() {
        val page = RemoteApi.parseSessionPage(
            ProtocolJson.parseToJsonElement(
                """{"items":[{"id":"claude:4160f711","agent":"claude_code","origin":"vscode","liveness":"live",
                   "status":"idle","control":"observe","futureField":42}],"nextCursor":null}""",
            ),
        )
        assertEquals(1, page.items.size)
        assertTrue(page.items[0].isLive)
        assertEquals(ControlLevel.OBSERVE, page.items[0].controlLevel)

        val detail = RemoteApi.parseSessionDetail(
            ProtocolJson.parseToJsonElement(
                """{"id":"claude:1","agent":"claude_code","liveness":"live","control":"observe",
                   "capabilities":{"sendMessage":"BLOCKED","approve":"BLOCKED","readHistory":"VERIFIED","interrupt":"WEIRD"},
                   "pendingRequests":[{"id":"e1","seq":3,"kind":"approval_request","data":{"requestId":"r1","options":[]}}]}""",
            ),
        )
        assertEquals(CapStatus.BLOCKED, detail.capabilities.status(Capability.SEND_MESSAGE))
        assertEquals(CapStatus.VERIFIED, detail.capabilities.status(Capability.READ_HISTORY))
        assertEquals(CapStatus.UNKNOWN, detail.capabilities.status(Capability.INTERRUPT))
        assertEquals(CapStatus.UNKNOWN, detail.capabilities.status(Capability.ANSWER_QUESTION))
        assertEquals("r1", detail.pendingRequests.single().data.str("requestId"))

        val events = RemoteApi.parseEventPage(
            ProtocolJson.parseToJsonElement(
                """{"events":[{"id":"b","seq":2,"kind":"assistant_message","data":{"text":"hi"}},
                             {"id":"a","seq":1,"kind":"user_message","data":{"text":"yo"}}],"hasMore":true,"lastSeq":2}""",
            ),
            limit = 300,
            olderPossible = true,
        )
        assertEquals(listOf("a", "b"), events.events.map { it.id })
        assertTrue(events.hasMoreBefore)
    }

    @Test
    fun sessionOptionsAndModelOptionsFixtures() {
        val body = io.github.tianli0.switchtether.remote.protocol.SessionOptionsBody("c-41d2", model = "sonnet", effort = "high", permissionMode = "acceptEdits")
        assertEquals(ProtocolJson.parseToJsonElement(fixture("session_options.json")).jsonObject, ProtocolJson.encodeToJsonElement(io.github.tianli0.switchtether.remote.protocol.SessionOptionsBody.serializer(), body))
        val o = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.ModelOptions.serializer(), fixture("model_options.json"))
        assertEquals("agent", o.source)
        assertEquals(listOf("default", "sonnet", "haiku"), o.models.map { it.id })
        assertEquals(listOf("low", "medium", "high"), o.models[1].efforts)
        assertEquals(null, o.models[2].efforts)
        assertEquals(5, o.efforts.size)
        assertEquals(listOf("default", "acceptEdits", "plan", "auto", "dontAsk", "bypassPermissions"), o.permissionModes.map { it.id })
        assertEquals(listOf("bypassPermissions"), o.permissionModes.filter { it.dangerous }.map { it.id })
        // Antigravity: models with their thinking levels; agy's own ACP modes plus `bypassPermissions`
        // (`agy acp --dangerously-skip-permissions`), the only dangerous one.
        val agy = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.ModelOptions.serializer(), fixture("model_options_agy.json"))
        assertEquals(listOf("gemini-4-neon", "gemini-pro-orchestrator", "claude-sonnet-5-5"), agy.models.map { it.id })
        assertEquals(listOf("low", "medium", "high", "xhigh"), agy.models[0].efforts)
        assertEquals(emptyList<String>(), agy.models[1].efforts)
        assertEquals(listOf("default", "acceptEdits", "auto", "plan", "bypassPermissions"), agy.permissionModes.map { it.id })
        assertEquals(listOf("bypassPermissions"), agy.permissionModes.filter { it.dangerous }.map { it.id })
        // OpenCode: `provider/model` ids, each model's own variants as efforts (none at agent level),
        // its build / plan agents and approvals as modes.
        val oc = ProtocolJson.decodeFromString(io.github.tianli0.switchtether.remote.protocol.ModelOptions.serializer(), fixture("model_options_opencode.json"))
        assertEquals("opencode", oc.agent)
        assertEquals(listOf("github-copilot/claude-sonnet-4.6", "github-copilot/gpt-6-luna", "opencode/big-pickle"), oc.models.map { it.id })
        assertEquals(listOf("low", "medium", "high"), oc.models[1].efforts)
        assertEquals(emptyList<String>(), oc.models[2].efforts)
        assertEquals(emptyList<String>(), oc.efforts)
        assertEquals(listOf("default", "acceptEdits", "plan", "bypassPermissions"), oc.permissionModes.map { it.id })
        assertEquals(listOf("bypassPermissions"), oc.permissionModes.filter { it.dangerous }.map { it.id })
    }

    @Test
    fun sessionSummaryActiveTasksFixture() {
        val o = ProtocolJson.parseToJsonElement(fixture("session_summary.json")).jsonObject
        val withTasks = ProtocolJson.decodeFromJsonElement(io.github.tianli0.switchtether.remote.protocol.SessionSummary.serializer(), o["idleWithTasks"]!!)
        assertEquals(2, withTasks.activeTasks)
        assertFalse(withTasks.isIdle())
        assertEquals("busy", withTasks.displayStatus())
        // An older desktop leaves the field out: idle, unless the phone saw work itself.
        val old = ProtocolJson.decodeFromJsonElement(io.github.tianli0.switchtether.remote.protocol.SessionSummary.serializer(), o["olderDesktop"]!!)
        assertNull(old.activeTasks)
        assertTrue(old.isIdle())
        assertFalse(old.isIdle(fallback = 1))
    }
}
