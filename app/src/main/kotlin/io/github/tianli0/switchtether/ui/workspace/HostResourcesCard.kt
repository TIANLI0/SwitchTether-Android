package io.github.tianli0.switchtether.ui.workspace

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.GroupCard
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.connection.ConnectionController
import io.github.tianli0.switchtether.remote.api.ApiException
import io.github.tianli0.switchtether.remote.protocol.DiskResource
import io.github.tianli0.switchtether.remote.protocol.GpuResource
import io.github.tianli0.switchtether.remote.protocol.SystemResources
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Polls `GET /v1/system/resources` only while online and foregrounded (STARTED); stays null on older desktops (404). */
@Composable
internal fun rememberHostResources(
    conn: ConnectionController,
    online: Boolean,
    refreshTick: Int,
): SystemResources? {
    val lifecycleOwner = LocalLifecycleOwner.current
    var resources by remember { mutableStateOf<SystemResources?>(null) }
    var supported by remember { mutableStateOf(true) }
    LaunchedEffect(online, refreshTick, lifecycleOwner) {
        if (!online) return@LaunchedEffect
        if (refreshTick > 0) supported = true
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (supported) {
                val api = conn.apiOrNull() ?: break
                try {
                    resources = api.systemResources()
                } catch (e: ApiException) {
                    if (e.httpStatus == HTTP_NOT_FOUND) {
                        supported = false
                        resources = null
                        break
                    }
                } catch (_: Exception) {
                    // Keep last sample on transient errors; next poll will retry.
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }
    return resources
}

private data class DialSpec(
    val label: String,
    val sublabel: String,
    val fraction: Float,
    val sublabelColor: Color? = null,
)

/** COUI17 circular gauge strip + compact GPU/disk summary inside WorkspaceScreen. */
@Composable
internal fun HostResourcesCard(res: SystemResources) {
    val validDisks = res.disks.filter { it.totalBytes > 0L }.take(MAX_SHOWN_DISKS)
    val gpus = res.gpus.take(MAX_SHOWN_GPUS)
    val dials = buildPrimaryDials(res, gpus, validDisks)
    // When there is no GPU, the first disk takes the 3rd dial slot so the row stays balanced.
    val footerDisks = if (gpus.isEmpty() && validDisks.isNotEmpty()) validDisks.drop(1) else validDisks
    val hasFooter = gpus.isNotEmpty() || footerDisks.isNotEmpty()

    Column(Modifier.fillMaxWidth().testTag("ws-host-resources")) {
        SmallTitle(stringResource(R.string.ws_resources))
        GroupCard {
            Column(Modifier.fillMaxWidth()) {
                if (dials.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 12.dp,
                                end = 12.dp,
                                top = 16.dp,
                                bottom = if (hasFooter) 14.dp else 16.dp,
                            ),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top,
                    ) {
                        dials.forEach { dial -> ResourceDial(dial) }
                    }
                }
                if (hasFooter) {
                    val hairline = COUITheme.colorScheme.onSurface.copy(
                        alpha = if (LocalDevColors.current.isDark) DARK_HAIRLINE_ALPHA else LIGHT_HAIRLINE_ALPHA,
                    )
                    if (dials.isNotEmpty()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(0.5.dp)
                                .background(hairline),
                        )
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        gpus.forEach { gpu -> GpuSummaryRow(gpu) }
                        if (footerDisks.isNotEmpty()) {
                            DiskChipsRow(footerDisks)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun buildPrimaryDials(
    res: SystemResources,
    gpus: List<GpuResource>,
    disks: List<DiskResource>,
): List<DialSpec> {
    val dev = LocalDevColors.current
    val out = mutableListOf<DialSpec>()
    res.cpuPercent?.let { cpu ->
        out += DialSpec(
            label = stringResource(R.string.ws_res_cpu),
            sublabel = "${res.cpuCores}C",
            fraction = (cpu / PERCENT_MAX).coerceIn(0f, 1f),
        )
    }
    if (res.memoryTotalBytes > 0L) {
        val frac = ratio(res.memoryUsedBytes, res.memoryTotalBytes)
        out += DialSpec(
            label = stringResource(R.string.ws_res_memory),
            sublabel = formatCapacityPair(res.memoryUsedBytes, res.memoryTotalBytes),
            fraction = frac,
        )
    }
    val primaryGpu = gpus.firstOrNull()
    if (primaryGpu != null) {
        val frac = gpuPrimaryFraction(primaryGpu)
        val temp = primaryGpu.temperatureC
        val memUsed = primaryGpu.memoryUsedBytes
        val memTotal = primaryGpu.memoryTotalBytes
        val sub = when {
            temp != null -> "${temp}°C"
            memUsed != null && memTotal != null && memTotal > 0L -> formatCapacityPair(memUsed, memTotal)
            else -> shortGpuName(primaryGpu.name)
        }
        val subColor = when {
            temp != null && temp >= GPU_TEMP_HOT -> dev.danger
            temp != null && temp >= GPU_TEMP_WARM -> dev.warn
            else -> null
        }
        out += DialSpec(
            label = stringResource(R.string.ws_res_gpu),
            sublabel = sub,
            fraction = frac,
            sublabelColor = subColor,
        )
    } else {
        disks.firstOrNull()?.let { disk ->
            out += DialSpec(
                label = stringResource(R.string.ws_res_disk, disk.name),
                sublabel = formatCapacityPair(disk.usedBytes, disk.totalBytes),
                fraction = ratio(disk.usedBytes, disk.totalBytes),
            )
        }
    }
    return out
}

@Composable
private fun ResourceDial(spec: DialSpec) {
    val animated by animateFloatAsState(
        targetValue = spec.fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = DIAL_ANIM_MS, easing = FastOutSlowInEasing),
        label = "res-dial-${spec.label}",
    )
    val accent = loadColor(spec.fraction)
    val track = COUITheme.colorScheme.onSurface.copy(
        alpha = if (LocalDevColors.current.isDark) DARK_TRACK_ALPHA else LIGHT_TRACK_ALPHA,
    )
    val pct = (spec.fraction * PERCENT_MAX).roundToInt().coerceIn(0, 100)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 4.dp),
    ) {
        Box(Modifier.size(DIAL_SIZE), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val strokePx = DIAL_STROKE.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                val topLeft = Offset(inset, inset)
                val style = Stroke(width = strokePx, cap = StrokeCap.Round)
                drawArc(
                    color = track,
                    startAngle = DIAL_START_ANGLE,
                    sweepAngle = DIAL_SWEEP_ANGLE,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = style,
                )
                if (animated > MIN_ARC_FRACTION) {
                    drawArc(
                        color = accent,
                        startAngle = DIAL_START_ANGLE,
                        sweepAngle = DIAL_SWEEP_ANGLE * animated,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = style,
                    )
                }
            }
            Text(
                text = buildAnnotatedString {
                    append(pct.toString())
                    withStyle(SpanStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium)) {
                        append("%")
                    }
                },
                style = COUITheme.textStyles.body2.copy(
                    fontSize = 16.sp,
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = COUITheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Text(
            text = spec.label,
            style = COUITheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = COUITheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = spec.sublabel,
            style = COUITheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
            color = spec.sublabelColor ?: COUITheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GpuSummaryRow(gpu: GpuResource) {
    val dev = LocalDevColors.current
    val chipBg = COUITheme.colorScheme.onSurface.copy(
        alpha = if (dev.isDark) DARK_CHIP_ALPHA else LIGHT_CHIP_ALPHA,
    )
    val frac = gpuPrimaryFraction(gpu)
    val accent = loadColor(frac)
    val memUsed = gpu.memoryUsedBytes
    val memTotal = gpu.memoryTotalBytes
    val vram = if (memUsed != null && memTotal != null && memTotal > 0L) {
        "${stringResource(R.string.ws_res_vram)} ${formatCapacityPair(memUsed, memTotal)}"
    } else {
        null
    }
    val temp = gpu.temperatureC?.let { "${it}°C" }
    val rightText = listOfNotNull(vram, temp).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(12.dp))
            .background(chipBg)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = shortGpuName(gpu.name).ifBlank { stringResource(R.string.ws_res_gpu) },
                style = COUITheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = COUITheme.colorScheme.onSurface,
            )
            if (rightText.isNotEmpty()) {
                Text(
                    text = rightText,
                    style = COUITheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = COUITheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

@Composable
private fun DiskChipsRow(disks: List<DiskResource>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        disks.forEach { disk ->
            DiskMiniChip(disk, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DiskMiniChip(disk: DiskResource, modifier: Modifier = Modifier) {
    val dev = LocalDevColors.current
    val frac = ratio(disk.usedBytes, disk.totalBytes)
    val accent = loadColor(frac)
    val track = COUITheme.colorScheme.onSurface.copy(
        alpha = if (dev.isDark) DARK_TRACK_ALPHA else LIGHT_TRACK_ALPHA,
    )
    val chipBg = COUITheme.colorScheme.onSurface.copy(
        alpha = if (dev.isDark) DARK_CHIP_ALPHA else LIGHT_CHIP_ALPHA,
    )
    val pct = (frac * PERCENT_MAX).roundToInt().coerceIn(0, 100)

    Row(
        modifier = modifier
            .clip(SquircleShape(12.dp))
            .background(chipBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.size(MINI_RING_SIZE)) {
            val strokePx = MINI_RING_STROKE.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)
            val style = Stroke(width = strokePx, cap = StrokeCap.Round)
            drawArc(track, MINI_RING_START, FULL_CIRCLE, false, topLeft, arcSize, style = style)
            if (frac > MIN_ARC_FRACTION) {
                drawArc(accent, MINI_RING_START, FULL_CIRCLE * frac, false, topLeft, arcSize, style = style)
            }
        }
        Column(Modifier.weight(1f)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = disk.name,
                    style = COUITheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = COUITheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$pct%",
                    style = COUITheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                    color = accent,
                    maxLines = 1,
                )
            }
            Text(
                text = formatCapacityPair(disk.usedBytes, disk.totalBytes),
                style = COUITheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                color = COUITheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun loadColor(fraction: Float): Color {
    val dev = LocalDevColors.current
    return when {
        fraction >= LOAD_DANGER -> dev.danger
        fraction >= LOAD_WARN -> dev.warn
        else -> COUITheme.colorScheme.primary
    }
}

private fun gpuPrimaryFraction(gpu: GpuResource): Float {
    val util = gpu.utilizationPercent
    val memUsed = gpu.memoryUsedBytes
    val memTotal = gpu.memoryTotalBytes
    return when {
        util != null -> (util / PERCENT_MAX).coerceIn(0f, 1f)
        memUsed != null && memTotal != null && memTotal > 0L -> ratio(memUsed, memTotal)
        else -> 0f
    }
}

private fun ratio(used: Long, total: Long): Float =
    if (total <= 0L) 0f else (used.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)

private fun shortGpuName(raw: String): String = raw
    .trim()
    .replace(GPU_VENDOR_PREFIX, "")
    .replace(GPU_FAMILY_PREFIX, "")
    .replace(GPU_SUFFIX, "")
    .trim()
    .ifEmpty { raw.trim() }

private val GPU_VENDOR_PREFIX = Regex(
    """^(?:NVIDIA|AMD|Intel(?:\(R\))?)\s+""",
    RegexOption.IGNORE_CASE,
)
private val GPU_FAMILY_PREFIX = Regex(
    """^(?:GeForce|Radeon)\s+(?=(?:RTX|GTX|GT|MX|RX|PRO)\b|\d)""",
    RegexOption.IGNORE_CASE,
)
private val GPU_SUFFIX = Regex("""\s+GPU$""", RegexOption.IGNORE_CASE)

private fun formatCapacityPair(used: Long, total: Long): String {
    val (div, unit) = when {
        total >= TIB -> TIB.toDouble() to "TB"
        total >= GIB -> GIB.toDouble() to "GB"
        else -> MIB.toDouble() to "MB"
    }
    return "${formatCompactNum(used / div)}/${formatCompactNum(total / div)} $unit"
}

private fun formatCompactNum(v: Double): String = when {
    v >= COMPACT_INT_THRESHOLD -> v.roundToInt().toString()
    else -> String.format(Locale.US, "%.1f", v).removeSuffix(".0")
}

private const val POLL_INTERVAL_MS = 5_000L
private const val HTTP_NOT_FOUND = 404
private const val MAX_SHOWN_DISKS = 2
private const val MAX_SHOWN_GPUS = 2
private const val PERCENT_MAX = 100f
private const val LOAD_WARN = 0.65f
private const val LOAD_DANGER = 0.85f
private const val GPU_TEMP_WARM = 75
private const val GPU_TEMP_HOT = 85
private const val DIAL_ANIM_MS = 500
private const val DIAL_START_ANGLE = 135f
private const val DIAL_SWEEP_ANGLE = 270f
private const val MINI_RING_START = -90f
private const val FULL_CIRCLE = 360f
private const val MIN_ARC_FRACTION = 0.005f
private const val LIGHT_TRACK_ALPHA = 0.08f
private const val DARK_TRACK_ALPHA = 0.14f
private const val LIGHT_HAIRLINE_ALPHA = 0.07f
private const val DARK_HAIRLINE_ALPHA = 0.10f
private const val LIGHT_CHIP_ALPHA = 0.035f
private const val DARK_CHIP_ALPHA = 0.06f
private const val COMPACT_INT_THRESHOLD = 100.0
private const val MIB = 1024L * 1024L
private const val GIB = 1024L * 1024L * 1024L
private const val TIB = 1024L * 1024L * 1024L * 1024L
private val DIAL_SIZE = 62.dp
private val DIAL_STROKE = 5.5.dp
private val MINI_RING_SIZE = 20.dp
private val MINI_RING_STROKE = 2.5.dp
