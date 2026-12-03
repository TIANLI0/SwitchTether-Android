package io.github.tianli0.switchtether.remote

import io.github.tianli0.switchtether.remote.events.EventSubscription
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

    @Test
    fun evictsLeastRecentlyUsedStreamAtCapacity() {
        val decoder = TextDeltaDecoder()
        for (i in 0 until 64) {
            decoder.decode(StreamFrame.parse("""{"type":"event","seq":$i,"epoch":"e","ts":"t","topic":"session.event","data":{"id":"e$i","streaming":true,"data":{"text":"a"}}}"""))
        }
        // Refresh e0 so e1 becomes the stalest entry.
        val e0Delta = decoder.decode(StreamFrame.parse("""{"type":"event","seq":100,"epoch":"e","ts":"t","topic":"session.event","data":{"id":"e0","streaming":true,"data":{"textAppend":"b","textFrom":1}}}"""))
        assertEquals("ab", innerOf(e0Delta)["text"]!!.jsonPrimitive.content)
        // Inserting a 65th stream evicts e1 while keeping e0.
        decoder.decode(StreamFrame.parse("""{"type":"event","seq":101,"epoch":"e","ts":"t","topic":"session.event","data":{"id":"e-new","streaming":true,"data":{"text":"x"}}}"""))
        val e0Next = decoder.decode(StreamFrame.parse("""{"type":"event","seq":102,"epoch":"e","ts":"t","topic":"session.event","data":{"id":"e0","streaming":true,"data":{"textAppend":"c","textFrom":2}}}"""))
        assertEquals("abc", innerOf(e0Next)["text"]!!.jsonPrimitive.content)
        assertNull(decoder.decode(StreamFrame.parse("""{"type":"event","seq":103,"epoch":"e","ts":"t","topic":"session.event","data":{"id":"e1","streaming":true,"data":{"textAppend":"b","textFrom":1}}}""")))
    }

    @Test
    fun parsesSubscribedAckAndEncodesSubscription() {
        val sub = EventSubscription(
            sessionIds = setOf("s2", "s1"),
            streamSessionIds = setOf("s1"),
            topics = setOf("session.event"),
            mainScopeOnly = true,
        )
        val wire = ProtocolJson.parseToJsonElement(sub.toWireJson()).jsonObject
        assertEquals("subscribe", wire["type"]!!.jsonPrimitive.content)
        assertEquals(listOf("s1", "s2"), wire["sessionIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("s1"), wire["streamSessionIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("session.event"), wire["topics"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("main", wire["scope"]!!.jsonPrimitive.content)

        val ack = StreamFrame.parse("""{"type":"subscribed","sessionIds":["s1"],"streamSessionIds":["s1"],"topics":null,"scope":"main"}""")
        assertEquals(StreamFrame.Subscribed(setOf("s1"), setOf("s1"), null, "main"), ack)
    }
}
