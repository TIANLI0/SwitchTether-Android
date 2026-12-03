package io.github.tianli0.switchtether.widget

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import io.github.tianli0.switchtether.remote.protocol.QuotaTier
import io.github.tianli0.switchtether.remote.protocol.QuotaView
import io.github.tianli0.switchtether.ui.home.dialTiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class QuotaWidgetTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun claudeQuota() = QuotaView(
        tool = "claude",
        available = true,
        reason = null,
        planName = "Max",
        tiers = listOf(
            QuotaTier(name = "five_hour", utilizationPercent = 18.0, resetsAt = null),
            QuotaTier(name = "seven_day", utilizationPercent = 40.0, resetsAt = null),
            QuotaTier(name = "seven_day_fable", utilizationPercent = 92.0, resetsAt = null),
        ),
    )

    private fun codexQuota() = QuotaView(
        tool = "codex",
        available = true,
        reason = null,
        planName = "Plus",
        tiers = listOf(
            QuotaTier(name = "five_hour", utilizationPercent = 75.0, resetsAt = null),
            QuotaTier(name = "weekly_limit", utilizationPercent = 20.0, resetsAt = null),
        ),
    )

    @Test
    @Config(sdk = [35])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun singleQuotaHasAContinuousTrackEvenWhenExhausted() {
        val weekly = codexQuota().tiers.last()
        val exhausted = codexQuota().copy(tiers = listOf(weekly.copy(utilizationPercent = 100.0)))
        val partial = exhausted.copy(tiers = listOf(weekly.copy(utilizationPercent = 75.0)))
        val full = exhausted.copy(tiers = listOf(weekly.copy(utilizationPercent = 0.0)))
        val emptyDial = QuotaWidgetRenderer.renderDialBitmap(context, exhausted)
        val partialDial = QuotaWidgetRenderer.renderDialBitmap(context, partial)
        val fullDial = QuotaWidgetRenderer.renderDialBitmap(context, full)

        val x = emptyDial.width / 2
        val top = (emptyDial.height * 8 / 68)
        val bottom = (emptyDial.height * 60 / 68)
        val trackColor = emptyDial.getPixel(x, bottom)
        assertTrue(Color.alpha(trackColor) > 0)
        assertEquals(trackColor, partialDial.getPixel(x, bottom))
        assertEquals(255, Color.alpha(partialDial.getPixel(x, top)))
        assertEquals(255, Color.alpha(fullDial.getPixel(x, bottom)))
    }

    @Test
    fun rendersDialsAndPersistsSnapshot() {
        val ordered = orderQuotaTools(listOf(codexQuota(), claudeQuota()))
        assertEquals(listOf("claude", "codex"), ordered.map { it.tool })

        val claudeTiers = dialTiers(claudeQuota())
        assertTrue(claudeTiers.split)
        assertEquals("82% · 60%", QuotaWidgetRenderer.dialCaption(claudeTiers))

        val bmp = QuotaWidgetRenderer.renderDialBitmap(context, claudeQuota(), claudeTiers)
        assertTrue(bmp.width >= 128 && bmp.height == bmp.width)

        val snap = QuotaWidgetSnapshot(ordered, updatedAtMs = 1_700_000_000_000L, online = true)
        assertNotNull(QuotaWidgetRenderer.render(context, snap))
        assertNotNull(QuotaWidgetRenderer.render(context, null))

        QuotaWidgetStore.save(context, snap)
        val restored = QuotaWidgetStore.load(context)
        assertEquals(snap, restored)

        QuotaWidgetStore.clear(context)
        assertNull(QuotaWidgetStore.load(context))
    }
}
