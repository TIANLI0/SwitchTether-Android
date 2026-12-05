package io.github.tianli0.switchtether.remote

import io.github.tianli0.switchtether.remote.session.InjectedText
import org.junit.Assert.assertEquals
import org.junit.Test

class InjectedTextTest {
    @Test
    fun stripsIdeBlocksAndKeepsTheirFilesAsContext() {
        val c = InjectedText.clean(
            "<ide_opened_file>The user opened the file d:\\app\\AndroidManifest.xml in the IDE. This may or may not be related.</ide_opened_file>" +
                "<ide_selection>The user selected the lines 3 to 9 from d:\\app\\Main.kt:\nval x = 1</ide_selection>" +
                "<system-reminder>noise</system-reminder>Fix the dialog buttons",
        )
        assertEquals("Fix the dialog buttons", c.text)
        assertEquals(listOf("AndroidManifest.xml", "Main.kt"), c.context.map { it.fileName })
        assertEquals("3-9", c.context[1].lines)
    }

    @Test
    fun plainTextIsUntouched() {
        assertEquals("a < b", InjectedText.clean(" a < b ").text)
    }

    @Test
    fun codexMemoryCitationStaysHiddenDuringStreamingAndWhenComplete() {
        val partial = "Answer\n\n<oai-mem-citation>\n<citation_entries>\nMEMORY.md:1-2"
        val complete = "$partial\n</citation_entries>\n<rollout_ids>\n</rollout_ids>\n</oai-mem-citation>"
        assertEquals("Answer", InjectedText.withoutCodexMemoryCitation(partial, streaming = true))
        assertEquals("Answer", InjectedText.withoutCodexMemoryCitation(complete, streaming = false))
        val example = "```xml\n$complete\n```"
        assertEquals(example, InjectedText.withoutCodexMemoryCitation(example, streaming = false))
    }
}
