package io.github.tianli0.switchtether.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import io.github.tianli0.switchtether.MainActivity
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.SwitchTetherApp
import io.github.tianli0.switchtether.connection.ConnectionController
import io.github.tianli0.switchtether.connection.ConnectionState
import io.github.tianli0.switchtether.domain.QUOTA_TOOLS
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.QuotaView
import io.github.tianli0.switchtether.ui.home.DialArc
import io.github.tianli0.switchtether.ui.home.DialTiers
import io.github.tianli0.switchtether.ui.home.dialTiers
import io.github.tianli0.switchtether.ui.home.leftPercent
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * Subscription quota dial home-screen widget. Mirrors Home's dual-arc quota dials (upper 5-hour
 * arc, lower weekly / split Fable arc, agent brand mark in the center) for up to three tools.
 * Tap anywhere on the widget to open the Usage page.
 */
class QuotaWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val snap = QuotaWidgetStore.load(context)
        val views = QuotaWidgetRenderer.render(context, snap)
        ids.forEach { manager.updateAppWidget(it, views) }
        (context.applicationContext as? SwitchTetherApp)?.link?.quotaWidget?.refreshNow()
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        fun hasWidgets(context: Context): Boolean = widgetIds(context).isNotEmpty()

        fun widgetIds(context: Context): IntArray {
            val mgr = AppWidgetManager.getInstance(context)
            return runCatching { mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetProvider::class.java)) }
                .getOrDefault(IntArray(0))
        }

        /** Updates any placed quota widgets from fresh UI or `:link` data and persists the snapshot. */
        fun push(context: Context, quotas: List<QuotaView>, online: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
            val ordered = orderQuotaTools(quotas)
            val snap = QuotaWidgetSnapshot(quotas = ordered, updatedAtMs = updatedAtMs, online = online)
            QuotaWidgetStore.save(context, snap)
            val ids = widgetIds(context)
            if (ids.isEmpty()) return
            val mgr = AppWidgetManager.getInstance(context)
            val views = QuotaWidgetRenderer.render(context, snap)
            ids.forEach { runCatching { mgr.updateAppWidget(it, views) } }
        }

        /** Clears persisted quota data (e.g. after unpairing or revocation) and resets placed widgets. */
        fun clear(context: Context) {
            QuotaWidgetStore.clear(context)
            val ids = widgetIds(context)
            if (ids.isEmpty()) return
            val mgr = AppWidgetManager.getInstance(context)
            val views = QuotaWidgetRenderer.render(context, null)
            ids.forEach { runCatching { mgr.updateAppWidget(it, views) } }
        }
    }
}

@Serializable
data class QuotaWidgetSnapshot(
    val quotas: List<QuotaView>,
    val updatedAtMs: Long,
    val online: Boolean,
)

/** Cross-process safe file storage for the latest quota widget snapshot (numbers only, never secrets). */
internal object QuotaWidgetStore {
    private const val FILE_NAME = "quota-widget-snapshot.json"

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun load(context: Context): QuotaWidgetSnapshot? = runCatching {
        val f = file(context)
        if (!f.isFile) return null
        ProtocolJson.decodeFromString(QuotaWidgetSnapshot.serializer(), f.readText())
    }.getOrNull()

    fun save(context: Context, snapshot: QuotaWidgetSnapshot) {
        runCatching {
            val target = file(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(ProtocolJson.encodeToString(QuotaWidgetSnapshot.serializer(), snapshot))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}

internal fun orderQuotaTools(quotas: List<QuotaView>): List<QuotaView> {
    val byTool = quotas.filter { it.available && it.tiers.isNotEmpty() }.associateBy { it.tool }
    val primary = QUOTA_TOOLS.mapNotNull { byTool[it] }
    val extras = byTool.entries.filter { it.key !in QUOTA_TOOLS }.map { it.value }
    return (primary + extras).take(3)
}

object QuotaWidgetRenderer {
    private const val SPLIT_DROP_DEG = 24f
    private const val GAP_HALF_DEG = 12f
    private const val CLAUDE_BRAND = 0xFFD97757.toInt()
    private const val DEEPSEEK_BRAND = 0xFF4D6BFE.toInt()
    private const val ANTIGRAVITY_BRAND = 0xFF3186FF.toInt()

    private val SLOTS = listOf(
        Triple(R.id.quota_slot_0, R.id.quota_dial_0, R.id.quota_label_0),
        Triple(R.id.quota_slot_1, R.id.quota_dial_1, R.id.quota_label_1),
        Triple(R.id.quota_slot_2, R.id.quota_dial_2, R.id.quota_label_2),
    )

    fun render(context: Context, snapshot: QuotaWidgetSnapshot?): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_quota)
        v.setOnClickPendingIntent(R.id.quota_widget_root, openUsageIntent(context))
        val items = snapshot?.quotas?.let(::orderQuotaTools).orEmpty()
        if (items.isEmpty()) {
            v.setViewVisibility(R.id.quota_widget_dials, View.GONE)
            v.setViewVisibility(R.id.quota_widget_empty, View.VISIBLE)
            v.setTextViewText(R.id.quota_widget_updated, "")
            v.setTextViewText(
                R.id.quota_widget_empty,
                context.getString(if (snapshot == null) R.string.widget_open_app else R.string.widget_quota_empty),
            )
            return v
        }
        v.setViewVisibility(R.id.quota_widget_dials, View.VISIBLE)
        v.setViewVisibility(R.id.quota_widget_empty, View.GONE)
        val timeText = formatUpdatedTime(context, snapshot!!.updatedAtMs, snapshot.online)
        v.setTextViewText(R.id.quota_widget_updated, timeText)

        SLOTS.forEachIndexed { index, (slotId, dialId, labelId) ->
            val q = items.getOrNull(index)
            if (q == null) {
                v.setViewVisibility(slotId, View.GONE)
            } else {
                v.setViewVisibility(slotId, View.VISIBLE)
                val tiers = dialTiers(q)
                v.setImageViewBitmap(dialId, renderDialBitmap(context, q, tiers))
                v.setTextViewText(labelId, dialCaption(tiers))
            }
        }
        return v
    }

    internal fun dialCaption(tiers: DialTiers): String {
        val top = tiers.top?.leftPercent()?.roundToInt()
        val bottom = tiers.bottom?.leftPercent()?.roundToInt()
        return when {
            top != null && bottom != null -> "$top% · $bottom%"
            top != null -> "$top%"
            bottom != null -> "$bottom%"
            else -> "—"
        }
    }

    internal fun renderDialBitmap(context: Context, q: QuotaView, tiers: DialTiers = dialTiers(q)): Bitmap {
        val density = context.resources.displayMetrics.density.coerceIn(1.5f, 4f)
        val sizePx = (64f * density).roundToInt().coerceIn(128, 256)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val primaryColor = ContextCompat.getColor(context, R.color.widget_primary)
        val accentColor = ContextCompat.getColor(context, R.color.widget_accent)
        val warnColor = ContextCompat.getColor(context, R.color.widget_warn)
        val dangerColor = ContextCompat.getColor(context, R.color.widget_danger)
        val trackAlpha = if (isDark) (0.16f * 255).roundToInt() else (0.09f * 255).roundToInt()
        val trackColor = (primaryColor and 0x00FFFFFF) or (trackAlpha shl 24)

        val strokePx = sizePx * (5f / 68f)
        val radius = sizePx * (26f / 68f)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
        }

        // Draw faint background tracks first.
        paint.color = trackColor
        DialArc.entries.forEach { arc ->
            if (arc != DialArc.BottomEnd || tiers.split) {
                val (start, sweep) = arcSpan(arc, tiers.split)
                canvas.drawArc(rect, start, sweep, false, paint)
            }
        }

        // Draw remaining-quota fills on top.
        tiers.arcs.forEach { arc ->
            val left = tiers.of(arc)?.leftPercent() ?: return@forEach
            val fill = (left / 100.0).toFloat().coerceIn(0f, 1f)
            if (fill <= 0.004f) return@forEach
            val (start, sweep) = arcSpan(arc, tiers.split)
            paint.color = when {
                left <= 10.0 -> dangerColor
                left <= 30.0 -> warnColor
                else -> accentColor
            }
            canvas.drawArc(rect, start, sweep * fill, false, paint)
        }

        // Draw the agent brand mark centered inside the ring.
        val (drawableRes, tint) = brandDrawable(q.tool, primaryColor)
        ContextCompat.getDrawable(context, drawableRes)?.mutate()?.let { raw ->
            val wrapped = DrawableCompat.wrap(raw)
            DrawableCompat.setTint(wrapped, tint)
            val markSize = (sizePx * (28f / 68f)).roundToInt()
            val half = markSize / 2
            wrapped.setBounds((cx - half).roundToInt(), (cy - half).roundToInt(), (cx + half).roundToInt(), (cy + half).roundToInt())
            wrapped.draw(canvas)
        }

        return bmp
    }

    private fun arcSpan(arc: DialArc, split: Boolean): Pair<Float, Float> {
        val leftGap = 180f - SPLIT_DROP_DEG
        val lower = 180f - 2f * SPLIT_DROP_DEG
        return when (arc) {
            DialArc.Top -> (leftGap + GAP_HALF_DEG) to (180f + 2f * SPLIT_DROP_DEG - 2f * GAP_HALF_DEG)
            DialArc.Bottom -> (leftGap - GAP_HALF_DEG) to -(if (split) lower / 2f - 2f * GAP_HALF_DEG else lower - 2f * GAP_HALF_DEG)
            DialArc.BottomEnd -> (90f - GAP_HALF_DEG) to -(lower / 2f - 2f * GAP_HALF_DEG)
        }
    }

    private fun brandDrawable(tool: String, monochromeTint: Int): Pair<Int, Int> = when (tool) {
        "claude", "claude_code" -> R.drawable.ic_agent_claude to CLAUDE_BRAND
        "codex" -> R.drawable.ic_agent_openai to monochromeTint
        "agy" -> R.drawable.ic_agent_antigravity to ANTIGRAVITY_BRAND
        "dsh" -> R.drawable.ic_agent_deepseek to DEEPSEEK_BRAND
        "opencode" -> R.drawable.ic_agent_opencode to monochromeTint
        else -> R.drawable.ic_stat_notify to monochromeTint
    }

    private fun formatUpdatedTime(context: Context, updatedAtMs: Long, online: Boolean): String {
        val clock = runCatching { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(updatedAtMs)) }.getOrDefault("")
        return if (online) clock else listOf(clock, context.getString(R.string.widget_offline)).filter { it.isNotBlank() }.joinToString(" · ")
    }

    private fun openUsageIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        "quota-widget:usage".hashCode(),
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_USAGE, true)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/**
 * Keeps the subscription quota home-screen widget fresh from `:link` while the desktop is online
 * AND at least one widget is placed on the user's home screen.
 */
class QuotaWidgetUpdater(
    private val context: Context,
    private val scope: CoroutineScope,
    private val conn: ConnectionController,
) {
    private var pollJob: Job? = null

    fun start() {
        scope.launch {
            conn.state.collect { state ->
                pollJob?.cancel()
                if (state is ConnectionState.Online) {
                    pollJob = scope.launch(Dispatchers.IO) {
                        while (isActive) {
                            refreshOnce()
                            delay(REFRESH_INTERVAL_MS)
                        }
                    }
                } else {
                    // Mark persisted widget snapshot as offline without wiping the last known dials.
                    val existing = QuotaWidgetStore.load(context)
                    if (existing != null && existing.online && QuotaWidgetProvider.hasWidgets(context)) {
                        QuotaWidgetProvider.push(context, existing.quotas, online = false, updatedAtMs = existing.updatedAtMs)
                    }
                }
            }
        }
    }

    fun refreshNow() {
        scope.launch(Dispatchers.IO) { refreshOnce() }
    }

    fun clear() {
        pollJob?.cancel()
        QuotaWidgetProvider.clear(context)
    }

    private suspend fun refreshOnce() {
        if (!QuotaWidgetProvider.hasWidgets(context)) return
        val api = conn.apiOrNull() ?: return
        val results = coroutineScope {
            QUOTA_TOOLS.map { tool ->
                async {
                    runCatching { QuotaView.parse(api.quota(tool, SERVER_CACHE_MAX_AGE_SEC), tool) }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }
        val available = orderQuotaTools(results)
        if (available.isNotEmpty()) {
            QuotaWidgetProvider.push(context, available, online = true)
        }
    }

    private companion object {
        const val REFRESH_INTERVAL_MS = 15 * 60_000L
        const val SERVER_CACHE_MAX_AGE_SEC = 300L
    }
}
