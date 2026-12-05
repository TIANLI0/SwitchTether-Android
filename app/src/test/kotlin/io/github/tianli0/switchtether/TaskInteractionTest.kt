package io.github.tianli0.switchtether

import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.session.AgentEventLog
import io.github.tianli0.switchtether.ui.sessions.render.Question
import io.github.tianli0.switchtether.ui.sessions.render.RenderContext
import io.github.tianli0.switchtether.ui.sessions.render.ToolCall
import io.github.tianli0.switchtether.ui.sessions.render.UserMessage
import io.github.tianli0.switchtether.ui.sessions.render.AssistantMessage
import io.github.tianli0.switchtether.ui.sessions.render.ImagePreview
import io.github.tianli0.switchtether.files.FileTypes
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import java.io.File
import java.io.ByteArrayOutputStream
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w411dp-h891dp-xxhdpi")
class TaskInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private fun context(answer: (JsonObject?) -> Unit = {}) = RenderContext(
        agent = "codex", agentLabel = "Codex", approve = CapStatus.PARTIAL, answer = CapStatus.PARTIAL,
        capabilityReason = null, online = true, onApprove = { _, _, _ -> }, onAnswer = { _, a -> answer(a) },
        onAnswerAction = { _, a, _ -> answer(a) }, onLoadPayload = {}, payloadOf = { null },
        onToggleCollapse = {}, isCollapsed = { false }, onLink = {},
    )
    private fun screenshot(name: String) {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(500)
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.mainClock.autoAdvance = true
    }
    private fun question(mode: ThemeMode) {
        var answer: JsonObject? = null
        val q = event("q", 1, "question", """{"requestId":"q1","questions":[{"id":"target","question":"Choose the target environment","multiSelect":false,"allowOther":true,"options":[{"label":"Staging","description":"Run checks before release"}]}]}""")
        val item = AgentEventLog.of(listOf(q)).renderItems().single()
        rule.setContent { SwitchTetherTheme(mode) {
            Column(Modifier.fillMaxSize().background(COUITheme.colorScheme.surface).padding(16.dp)) { Question(item, context { answer = it }) }
        } }
        rule.onNodeWithText("Submit answer").assertIsNotEnabled()
        rule.onNodeWithText("Other (custom answer)").performClick()
        rule.onNodeWithText("Submit answer").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("production, eu")
        rule.onNodeWithText("Submit answer").assertIsEnabled()
        screenshot("codex-question-${mode.name.lowercase()}")
        rule.onNodeWithText("Submit answer").performClick()
        assertEquals("production, eu", answer?.get("target")?.jsonPrimitive?.content)
    }
    @Test fun questionLight() = question(ThemeMode.LIGHT)
    @Test fun questionDark() = question(ThemeMode.DARK)

    private fun sampleImage(): ByteArray = ByteArrayOutputStream().use { stream ->
        Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.BLUE)
            compress(Bitmap.CompressFormat.PNG, 100, stream)
        }.recycle()
        stream.toByteArray()
    }

    @Test fun codexReadImageShowsAThumbnailBeforeOpening() {
        val png = sampleImage()
        var path: String? = null
        var preview: ImagePreview? = null
        val data = """{"callId":"view","name":"view_image","title":"./images/look.png","category":"read","status":"completed","files":[{"path":"./images/look.png"}]}"""
        val item = AgentEventLog.of(listOf(event("view", 1, "tool_call", data))).renderItems().single()
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) {
            ToolCall(item, context().copy(cwd = "C:/repo", onLoadImageBytes = { path = it; png }, onViewImage = { preview = it }))
        } }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("look.png").fetchSemanticsNodes().size == 1 }
        rule.onNodeWithContentDescription("look.png").performClick()
        assertEquals("C:/repo/images/look.png", path)
        assertEquals("C:/repo/images/look.png", preview?.path)
        assertEquals("view", preview?.eventId)
        assertEquals(png, preview?.bytes)
    }

    @Test fun uploadedPictureAndMarkdownReferenceShareOnePreview() {
        val png = sampleImage()
        var preview: ImagePreview? = null
        val data = """{"text":"Screenshot ![Duplicate](./img/a%20b.png) here.","images":1,"imageItems":[{"kind":"local","path":"img/a b.png"}],"attachments":[{"name":"a b.png","path":"C:/repo/img/a b.png"}]}"""
        val item = AgentEventLog.of(listOf(event("photo", 1, "user_message", data))).renderItems().single()
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) {
            UserMessage(item, context().copy(cwd = "C:/repo", onLoadImageBytes = { png }, onViewImage = { preview = it }))
        } }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("a b.png").fetchSemanticsNodes().size == 1 }
        rule.onNodeWithText("Duplicate", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("a b.png").performClick()
        assertEquals(1, preview?.gallery?.size)
        assertEquals(png, preview?.bytes)
    }

    @Test fun assistantMarkdownLoadsAnInlineRelativePicture() {
        val png = sampleImage()
        val paths = mutableListOf<String>()
        val data = """{"text":"Preview ![Chart](../output/chart.png) and ![Already shown](../output/generated.png)"}"""
        val item = AgentEventLog.of(listOf(event("reply", 1, "assistant_message", data))).renderItems().single()
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) {
            AssistantMessage(item, context().copy(
                cwd = "/repo/work",
                onLoadImageBytes = { paths += it; png },
                earlierImagePaths = { setOf("/repo/output/generated.png") },
            ))
        } }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Chart").fetchSemanticsNodes().size == 1 }
        rule.onNodeWithText("Already shown", substring = true).assertDoesNotExist()
        assertEquals(listOf("/repo/output/chart.png"), paths)
    }

    @Test fun desktopImagePathsResolveAcrossWindowsAndPosix() {
        assertEquals("C:/project/My image+1.png", FileTypes.resolveChatImagePath("file:///C:/project/My%20image%2B1.png", null))
        assertEquals("C:/repo/assets/图.png", FileTypes.resolveChatImagePath("../assets/图.png", "C:\\repo\\src"))
        assertEquals("/repo/a+b.png", FileTypes.resolveChatImagePath("./a+b.png", "/repo", markdown = true))
        assertEquals(null, FileTypes.resolveChatImagePath("file://foreign/repo/image.png", "/repo"))
        assertEquals(null, FileTypes.resolveChatImagePath("https://example.com/image.png", "/repo"))
    }

    @Test fun collapsedSearchAndCommandsSummarizeCountAndExitCode() {
        val call = event("search", 1, "tool_call", """{"callId":"search","name":"grep","title":"Search for marker","category":"search","status":"running"}""")
        val hits = event("hits", 2, "tool_result", """{"callId":"search","text":"Found 2 matches\n/a.kt:\n  Line 4: marker\n  Line 6: marker"}""")
        val command = event("command", 3, "tool_call", """{"callId":"command","name":"run_command","title":"Build","category":"shell","status":"running","input":{"CommandLine":"build"}}""")
        val failure = event("exited", 4, "tool_result", """{"callId":"command","exitCode":2,"text":"Compiler error"}""")
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) {
            Column { AgentEventLog.of(listOf(call, hits, command, failure)).renderItems().forEach { ToolCall(it, context()) } }
        } }
        rule.onNodeWithText("2 matches").assertExists()
        rule.onNodeWithText("Exit code 2").assertExists()
        rule.onNodeWithText("Compiler error").assertExists()
        screenshot("tool-cards-summary")
    }

    @Test fun codexMultiSelectPreservesCommasAndOptionValues() {
        var answer: JsonObject? = null
        val q = event("q", 1, "question", """{"requestId":"q1","questions":[{"id":"checks","question":"Choose checks","multiSelect":true,"options":[{"label":"Unit, integration","value":"tests"},{"label":"Lint"}]}]}""")
        val item = AgentEventLog.of(listOf(q)).renderItems().single()
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) { Question(item, context { answer = it }) } }
        rule.onNodeWithText("Unit, integration").performClick()
        rule.onNodeWithText("Lint").performClick()
        rule.onNodeWithText("Submit answer").performClick()
        assertEquals(listOf("tests", "Lint"), answer?.get("checks")?.jsonArray?.map { it.jsonPrimitive.content })
    }

    private fun command(mode: ThemeMode) {
        val command = "\"C:\\Program Files\\WindowsApps\\OpenAI.Codex_1\\pwsh.exe\" -NoProfile -Command \"Get-Content 'D:\\projects\\SwitchTether\\android\\app\\src\\main\\kotlin\\ui\\SessionDetailScreen.kt'\""
        val data = """{"callId":"c1","name":"shell","title":"long wrapper","category":"shell","status":"completed","input":{"command":${ProtocolJson.encodeToString(kotlinx.serialization.serializer<String>(), command)},"cwd":"D:/projects/SwitchTether"}}"""
        val item = AgentEventLog.of(listOf(event("cmd", 1, "tool_call", data))).renderItems().single()
        rule.setContent { SwitchTetherTheme(mode) {
            // The app provides these labels at its root (SwitchTetherRoot).
            androidx.compose.runtime.CompositionLocalProvider(
                io.github.tianli0.switchtether.ui.code.LocalCodeCopyLabel provides "Copy",
                io.github.tianli0.switchtether.ui.code.LocalCodeWrapLabels provides ("Wrap lines" to "Horizontal scroll"),
            ) {
                Column(Modifier.fillMaxSize().background(COUITheme.colorScheme.surface).verticalScroll(rememberScrollState()).padding(12.dp)) { ToolCall(item, context()) }
            }
        } }
        rule.onNodeWithText("Get-Content", substring = true).performClick()
        // Wrap and copy are icons in the command block's header, not text buttons above it.
        rule.onAllNodesWithContentDescription("Copy").onFirst().assertExists()
        rule.onNodeWithText("Copy full command").assertDoesNotExist()
        rule.onNodeWithText(command).assertExists()
        rule.onNodeWithText("Working directory").assertExists()
        screenshot("long-command-${mode.name.lowercase()}")
        rule.onNodeWithContentDescription("Horizontal scroll").performClick()
        rule.onNodeWithContentDescription("Wrap lines").assertExists()
    }
    @Test fun commandLight() = command(ThemeMode.LIGHT)
    @Test fun commandDark() = command(ThemeMode.DARK)

    /** A Codex command that read a file is a read step whose file opens in the viewer, like Claude Code's Read. */
    @Test fun codexReadOpensTheFile() {
        val opened = mutableListOf<String>()
        val data = """{"callId":"c2","name":"shell","title":"/repo/src/lib.rs","category":"read","status":"completed","input":{"command":"sed -n '10,19p' src/lib.rs","cwd":"/repo"},"files":[{"path":"/repo/src/lib.rs","offset":10,"limit":10}]}"""
        val item = AgentEventLog.of(listOf(event("rd", 1, "tool_call", data))).renderItems().single()
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) {
            androidx.compose.runtime.CompositionLocalProvider(
                io.github.tianli0.switchtether.ui.code.LocalCodeCopyLabel provides "Copy",
                io.github.tianli0.switchtether.ui.code.LocalCodeWrapLabels provides ("Wrap lines" to "Horizontal scroll"),
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                    ToolCall(item, context().copy(onOpenFile = { opened += it }))
                }
            }
        } }
        // Titled by the file like a Read step; expanded it offers the file and still shows the command.
        rule.onNodeWithText("lib.rs").performClick()
        rule.onNodeWithText("sed -n '10,19p' src/lib.rs").assertExists()
        rule.onNode(androidx.compose.ui.test.hasTestTag("tool-file")).performClick()
        assertEquals(listOf("/repo/src/lib.rs"), opened)
    }

    @Test fun codexRenameShowsBothPathsAndOpensTheDestination() {
        val opened = mutableListOf<String>()
        val data = """{"path":"/repo/docs/guide.md","oldPath":"/repo/readme.md","change":"rename","diff":""}"""
        val item = AgentEventLog.of(listOf(event("rename", 1, "file_change", data))).renderItems().single()
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) {
            io.github.tianli0.switchtether.ui.sessions.render.FileChange(item, context().copy(onOpenFile = { opened += it }))
        } }
        rule.onNodeWithText("readme.md → guide.md").assertExists()
        rule.onNodeWithText("/repo/readme.md → /repo/docs/guide.md").assertExists()
        rule.onNode(androidx.compose.ui.test.hasTestTag("tool-file")).performClick()
        assertEquals(listOf("/repo/docs/guide.md"), opened)
    }

    /** Direct file reads render as a compact file row (no tool name or raw output) and open directly on tap. */
    @Test fun directFileReadOpensWithoutToolOutput() {
        val opened = mutableListOf<String>()
        val items = AgentEventLog.of(
            listOf(
                event("rd", 1, "tool_call", """{"callId":"c3","name":"read_file","title":"/repo/src/App.kt","category":"read","status":"completed","files":[{"path":"/repo/src/App.kt","offset":1,"limit":50}]}"""),
                event("res", 2, "tool_result", """{"callId":"c3","isError":false,"text":"1: package app\n2: fun main() {}"}"""),
            ),
        ).renderItems()
        rule.setContent { SwitchTetherTheme(ThemeMode.LIGHT) {
            Column(Modifier.fillMaxSize().background(COUITheme.colorScheme.surface).padding(12.dp)) {
                ToolCall(items.single(), context().copy(onOpenFile = { opened += it }))
            }
        } }
        rule.onNodeWithText("App.kt").assertExists()
        rule.onNodeWithText("read_file", substring = true).assertDoesNotExist()
        rule.onNodeWithText("fun main()", substring = true).assertDoesNotExist()
        rule.onNode(androidx.compose.ui.test.hasTestTag("tool-file")).performClick()
        assertEquals(listOf("/repo/src/App.kt"), opened)
    }
}
