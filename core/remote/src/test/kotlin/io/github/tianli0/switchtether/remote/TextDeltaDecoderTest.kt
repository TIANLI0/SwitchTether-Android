package io.github.tianli0.switchtether.remote

import io.github.tianli0.switchtether.remote.events.StreamFrame
import io.github.tianli0.switchtether.remote.events.TextDeltaDecoder
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import java.io.File
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** docs/PROTOCOL.md §6 text deltas, against protocol/fixtures/events_text_delta.json. */
class TextDeltaDecoderTest {
    private fun fixture(name: String): String {
        val dir = System.getProperty("switchtether.fixtures") ?: "../../protocol/fixtures"
        return File(dir, name).readText()
    }

    private fun innerOf(frame: StreamFrame?): JsonObject =
        ((frame as StreamFrame.Event).data.jsonObject["data"] as JsonObject)

    @Test
    fun rebuildsTheTextOfTheSharedFixture() {
        val doc = ProtocolJson.parseToJsonElement(fixture("events_text_delta.json")).jsonObject
        val decoder = TextDeltaDecoder()
        for (f in doc["frames"]!!.jsonArray) {
            val o = f.jsonObject
            val wire = o["wire"].takeUnless { it == null || it is JsonNull } ?: o["event"]!!
            val decoded = decoder.decode(StreamFrame.parse(wire.toString()))
            val inner = innerOf(decoded)
            assertEquals(o["text"]!!.jsonPrimitive.content, inner["text"]!!.jsonPrimitive.content)
            assertNull(inner["textAppend"])
            assertNull(inner["textFrom"])
            // Everything but the text is what the desktop published.
            assertEquals(o["event"]!!.jsonObject, (decoded as StreamFrame.Event).let {
                ProtocolJson.parseToJsonElement(
                    """{"type":"event","seq":${it.seq},"epoch":"${it.epoch}","ts":"${it.ts}","topic":"${it.topic}","data":${it.data}}""",
                ).jsonObject
            })
        }
    }

    @Test
    fun dropsADeltaItCannotApply() {
        val decoder = TextDeltaDecoder()
        val delta = """{"type":"event","seq":2,"epoch":"e","ts":"t","topic":"session.event",""" +
            """"data":{"id":"x","streaming":true,"data":{"textAppend":"lo","textFrom":3}}}"""
        // Nothing seen for this event yet.
        assertNull(decoder.decode(StreamFrame.parse(delta)))
        // A base of the wrong length.
        decoder.decode(StreamFrame.parse("""{"type":"event","seq":3,"epoch":"e","ts":"t","topic":"session.event","data":{"id":"x","streaming":true,"data":{"text":"Hello"}}}"""))
        assertNull(decoder.decode(StreamFrame.parse(delta)))
    }

    @Test
    fun leavesOtherFramesAlone() {
        val decoder = TextDeltaDecoder()
        val upserted = StreamFrame.parse("""{"type":"event","seq":1,"epoch":"e","ts":"t","topic":"session.upserted","data":{"id":"x"}}""")
        assertSame(upserted, decoder.decode(upserted))
        val pong = StreamFrame.parse("""{"type":"pong","ts":"t"}""")
        assertSame(pong, decoder.decode(pong))
    }
}
