package io.github.tianli0.switchtether.ui

import io.github.tianli0.switchtether.ui.diff.DiffLine
import io.github.tianli0.switchtether.ui.diff.UnifiedDiff
import io.github.tianli0.switchtether.ui.markdown.Align
import io.github.tianli0.switchtether.ui.markdown.MarkdownParser
import io.github.tianli0.switchtether.ui.markdown.MdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun sourceLinksAreClickableWithoutEnablingArbitraryAppSchemes() {
        val links = io.github.tianli0.switchtether.ui.markdown.InlineMarkdown
        assertTrue(links.isSupportedLink("D:/project/a.rs:12"))
        assertTrue(links.isSupportedLink("file:///C:/project/a.kt#L12"))
        assertTrue(links.isSupportedLink("src/main.rs"))
        org.junit.Assert.assertFalse(links.isSupportedLink("javascript:alert(1)"))
        org.junit.Assert.assertFalse(links.isSupportedLink("intent://app"))
        org.junit.Assert.assertFalse(links.isSupportedLink("#section"))
    }

    @Test
    fun blocks() {
        val md = """
            # Title
            Some *text* with `code`.
            continued line

            ```kotlin
            fun main() {}
            ```

            > quoted
            > lines

            - a
            - [x] done
              nested para
            1. one
            2. two

            | Col | Num |
            |:----|----:|
            | a \| b | 1 |

            ---
        """.trimIndent()
        val b = MarkdownParser.parse(md)
        assertEquals(MdBlock.Heading(1, "Title"), b[0])
        assertEquals(MdBlock.Paragraph("Some *text* with `code`.\ncontinued line"), b[1])
        assertEquals(MdBlock.Code("kotlin", "fun main() {}"), b[2])
        assertTrue(b[3] is MdBlock.Quote)
        val list = b[4] as MdBlock.ListBlock
        assertEquals(false, list.ordered)
        assertEquals(2, list.items.size)
        assertEquals(true, list.items[1].checked)
        val ordered = b[5] as MdBlock.ListBlock
        assertTrue(ordered.ordered)
        assertEquals(2, ordered.items.size)
        val table = b[6] as MdBlock.Table
        assertEquals(listOf("Col", "Num"), table.header)
        assertEquals(listOf(Align.START, Align.END), table.align)
        assertEquals(listOf("a | b", "1"), table.rows.single())
        assertEquals(MdBlock.Rule, b[7])
    }

    @Test
    fun unterminatedFenceKeepsContent() {
        val b = MarkdownParser.parse("```\nstreaming code")
        assertEquals(MdBlock.Code(null, "streaming code"), b.single())
    }

    @Test
    fun markdownImagesAndBoldFallbackWork() {
        val blocks = MarkdownParser.parse("![diagram](data:image/png;base64,AAA)\n\n**中文粗体**：[wiki](https://en.wikipedia.org/wiki/Foo_(bar))")
        assertTrue(blocks[0] is MdBlock.Image)
        val img = blocks[0] as MdBlock.Image
        assertEquals("diagram", img.alt)
        val colors = io.github.tianli0.switchtether.ui.markdown.InlineColors(
            link = androidx.compose.ui.graphics.Color.Blue,
            codeText = androidx.compose.ui.graphics.Color.Black,
            codeBackground = androidx.compose.ui.graphics.Color.LightGray,
        )
        val rendered = io.github.tianli0.switchtether.ui.markdown.InlineMarkdown.render("**中文粗体** and ***both***", colors)
        assertTrue(rendered.spanStyles.any { it.item.fontWeight == androidx.compose.ui.text.font.FontWeight.Bold })
        assertTrue(rendered.spanStyles.any { it.item.fontStyle == androidx.compose.ui.text.font.FontStyle.Italic })
    }

    @Test
    fun displayAndInlineMathSkipCurrency() {
        val d = "$"
        val md = """
            Inline: ${d}\alpha + \beta = \gamma${d}, ${d}x^2 + y_1${d}, and prices like ${d}10 or ${d}5.00 or ${d}10 + ${d}20 stay literal.

            ${d}${d}
            \sum_{i=1}^{n} \frac{1}{i^2} = \frac{\pi^2}{6}
            ${d}${d}

            ${d}${d} E = mc^2 ${d}${d}
        """.trimIndent()
        val blocks = MarkdownParser.parse(md)
        assertEquals(3, blocks.size)
        assertTrue(blocks[1] is MdBlock.Math)
        assertTrue(blocks[2] is MdBlock.Math)
        assertEquals("E = mc^2", (blocks[2] as MdBlock.Math).latex)

        val colors = io.github.tianli0.switchtether.ui.markdown.InlineColors(
            link = androidx.compose.ui.graphics.Color.Blue,
            codeText = androidx.compose.ui.graphics.Color.Black,
            codeBackground = androidx.compose.ui.graphics.Color.LightGray,
        )
        val rendered = io.github.tianli0.switchtether.ui.markdown.InlineMarkdown.render((blocks[0] as MdBlock.Paragraph).text, colors)
        assertTrue("Greek symbols should be formatted: ${rendered.text}", rendered.text.contains("α + β = γ"))
        assertTrue("Superscript/subscript should be formatted: ${rendered.text}", rendered.text.contains("x² + y₁"))
        assertTrue("Currency ${d}10 must stay literal: ${rendered.text}", rendered.text.contains("${d}10"))
        assertTrue("Currency ${d}5.00 must stay literal: ${rendered.text}", rendered.text.contains("${d}5.00"))
        assertTrue("Currency ${d}20 must stay literal: ${rendered.text}", rendered.text.contains("${d}20"))

        val formattedBlock = io.github.tianli0.switchtether.ui.markdown.MathFormatter.formatLatex((blocks[1] as MdBlock.Math).latex)
        assertTrue("Should format sum and pi: $formattedBlock", formattedBlock.contains("∑") && formattedBlock.contains("π²"))
    }

    @Test
    fun githubAlertCalloutsParseAllKinds() {
        val md = """
            > [!NOTE]
            > Background details.

            > [!WARNING] Watch out
            > Second line.

            > [!CAUTION]
            > Irreversible action.
        """.trimIndent()
        val blocks = MarkdownParser.parse(md)
        assertEquals(3, blocks.size)
        val note = blocks[0] as MdBlock.Alert
        assertEquals(io.github.tianli0.switchtether.ui.markdown.AlertKind.NOTE, note.kind)
        assertEquals(listOf(MdBlock.Paragraph("Background details.")), note.blocks)

        val warn = blocks[1] as MdBlock.Alert
        assertEquals(io.github.tianli0.switchtether.ui.markdown.AlertKind.WARNING, warn.kind)
        assertEquals(listOf(MdBlock.Paragraph("Watch out\nSecond line.")), warn.blocks)

        val caution = blocks[2] as MdBlock.Alert
        assertEquals(io.github.tianli0.switchtether.ui.markdown.AlertKind.CAUTION, caution.kind)
    }

    @Test
    fun mermaidParserHandlesFlowchartAndSequence() {
        val flow = io.github.tianli0.switchtether.ui.markdown.MermaidParser.parse(
            """
            flowchart LR
                A[Phone] -->|mTLS| B(Desktop)
                B --> C{Agent}
            """.trimIndent(),
        )
        assertTrue(flow is io.github.tianli0.switchtether.ui.markdown.MermaidDiagram.Flow)
        val fc = flow as io.github.tianli0.switchtether.ui.markdown.MermaidDiagram.Flow
        assertTrue(fc.horizontal)
        assertEquals(2, fc.edges.size)
        assertEquals("Phone", fc.edges[0].from.label)
        assertEquals("Desktop", fc.edges[0].to.label)
        assertEquals("mTLS", fc.edges[0].label)
        assertTrue(fc.edges[1].to.decision)

        val seq = io.github.tianli0.switchtether.ui.markdown.MermaidParser.parse(
            """
            sequenceDiagram
                Phone->>Desktop: POST /v1/auth/step-up
                Desktop-->>Phone: 200 OK
            """.trimIndent(),
        )
        assertTrue(seq is io.github.tianli0.switchtether.ui.markdown.MermaidDiagram.Sequence)
        val sd = seq as io.github.tianli0.switchtether.ui.markdown.MermaidDiagram.Sequence
        assertEquals(listOf("Phone", "Desktop"), sd.participants)
        assertEquals(2, sd.steps.size)
        assertTrue(sd.steps[1].dashed)
    }

    @Test
    fun incrementalCacheMatchesFullParseAcrossStreamingAppends() {
        val full = """
            # Plan

            First paragraph with `inline`.

            ```kotlin
            fun add(a: Int, b: Int) = a + b
            ```

            > [!TIP]
            > Streaming keeps parsed prefix stable.

            - item 1
            - item 2

            Final paragraph.
        """.trimIndent()
        val cache = io.github.tianli0.switchtether.ui.markdown.IncrementalMarkdownCache()
        for (len in 1..full.length step 7) {
            val prefix = full.substring(0, len)
            assertEquals("Mismatch at length $len", MarkdownParser.parse(prefix), cache.parse(prefix))
        }
        assertEquals(MarkdownParser.parse(full), cache.parse(full))
    }
}

class UnifiedDiffTest {
    @Test
    fun parsesHunksWithLineNumbers() {
        val diff = "diff --git a/x.kt b/x.kt\nindex 1..2 100644\n--- a/x.kt\n+++ b/x.kt\n@@ -10,3 +10,4 @@ fun f()\n ctx\n-old\n+new\n+added\n ctx2\n\\ No newline at end of file\n"
        val f = UnifiedDiff.parse(diff).single()
        assertEquals("x.kt", f.displayPath)
        assertEquals(2, f.additions)
        assertEquals(1, f.deletions)
        val lines = f.hunks.single().lines
        assertEquals(DiffLine(DiffLine.Type.CONTEXT, "ctx", 10, 10), lines[0])
        assertEquals(DiffLine(DiffLine.Type.DEL, "old", 11, null), lines[1])
        assertEquals(DiffLine(DiffLine.Type.ADD, "new", null, 11), lines[2])
        assertEquals(DiffLine(DiffLine.Type.CONTEXT, "ctx2", 12, 13), lines[4])
        assertEquals(DiffLine.Type.META, lines[5].type)
    }

    @Test fun aggregateDiffLabelsTextAndMetadataOnlyFiles() {
        val diff = """
            diff --git a/one b/one
            --- a/one
            +++ b/one
            @@ -1 +1 @@
            -before
            +after
            diff --git a/two b/renamed
            similarity index 100%
            rename from two
            rename to renamed
            diff --git a/img.png b/img.png
            Binary files a/img.png and b/img.png differ
        """.trimIndent()
        val files = UnifiedDiff.parse(diff, includeFileHeaders = true)
        assertEquals(listOf("one"), files[0].headers)
        assertEquals(listOf("a/two b/renamed", "rename from two", "rename to renamed"), files[1].headers)
        assertEquals("Binary files a/img.png and b/img.png differ", files[2].headers.last())
    }

    @Test
    fun multipleFilesAndNewFile() {
        val diff = "--- /dev/null\n+++ b/new.txt\n@@ -0,0 +1 @@\n+hello\n--- a/old.txt\n+++ /dev/null\n@@ -1 +0,0 @@\n-bye\n"
        val files = UnifiedDiff.parse(diff)
        assertEquals(listOf("new.txt", "old.txt"), files.map { it.displayPath })
    }
}
