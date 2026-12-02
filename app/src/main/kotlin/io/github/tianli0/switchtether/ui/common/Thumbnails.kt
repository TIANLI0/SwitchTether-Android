package io.github.tianli0.switchtether.ui.common

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import java.util.zip.CRC32
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Small previews of images held as bytes (pasted screenshots, `data:` URLs, images the agent read).
 *
 * A thumbnail used to be decoded at the picture's full size: a 4000×3000 photo is a 48 MB bitmap
 * for a 120 dp square, and a conversation with a few of them held hundreds of MB (it showed as
 * 350–450 MB RSS in the process exit records). Decoding with a power-of-two sample size keeps each
 * one near the size it is drawn at; the lightbox decodes its own, larger copy when opened.
 *
 * Decoded thumbnails and Base64 blobs are held in bounded LRU caches cleared on `onTrimMemory()` so
 * scrolling messages off- and back on-screen does not re-decode the same image repeatedly.
 */
object Thumbnails {
    private const val MAX_THUMB_CACHE_BYTES = 16L * 1024 * 1024
    private const val MAX_BASE64_CACHE_BYTES = 8L * 1024 * 1024

    private data class ThumbKey(val size: Int, val crc: Long, val maxPx: Int)
    private data class Base64Key(val length: Int, val headHash: Int, val tailHash: Int, val fullHash: Int)

    private val thumbLock = Any()
    private val thumbCache = LinkedHashMap<ThumbKey, Pair<ImageBitmap, Long>>(32, 0.75f, true)
    private var thumbBytes = 0L

    private val base64Lock = Any()
    private val base64Cache = LinkedHashMap<Base64Key, ByteArray>(16, 0.75f, true)
    private var base64Bytes = 0L

    private fun thumbKey(bytes: ByteArray, maxPx: Int): ThumbKey {
        val crc = CRC32().apply { update(bytes) }.value
        return ThumbKey(bytes.size, crc, maxPx)
    }

    private fun base64Key(b64: String): Base64Key {
        val len = b64.length
        val head = b64.substring(0, minOf(len, 64)).hashCode()
        val tail = b64.substring(maxOf(0, len - 64)).hashCode()
        return Base64Key(len, head, tail, b64.hashCode())
    }

    /** Clears both in-memory caches (called from `onTrimMemory()` and Settings → Clear cache). */
    fun clearCache() {
        synchronized(thumbLock) {
            thumbCache.clear()
            thumbBytes = 0L
        }
        synchronized(base64Lock) {
            base64Cache.clear()
            base64Bytes = 0L
        }
    }

    /** Decodes inline Base64 image data with a bounded LRU cache to avoid re-decoding on scroll. */
    fun decodeBase64(b64: String): ByteArray? {
        if (b64.isEmpty()) return null
        val key = base64Key(b64)
        synchronized(base64Lock) { base64Cache[key] }?.let { return it }
        val decoded = runCatching { android.util.Base64.decode(b64, android.util.Base64.DEFAULT) }.getOrNull() ?: return null
        if (decoded.size <= MAX_BASE64_CACHE_BYTES) {
            synchronized(base64Lock) {
                base64Cache.remove(key)?.let { base64Bytes -= it.size }
                base64Cache[key] = decoded
                base64Bytes += decoded.size
                val it = base64Cache.entries.iterator()
                while (base64Bytes > MAX_BASE64_CACHE_BYTES && it.hasNext()) {
                    val oldest = it.next()
                    if (oldest.key == key) continue
                    base64Bytes -= oldest.value.size
                    it.remove()
                }
            }
        }
        return decoded
    }

    /**
     * The largest power-of-two sample size that keeps the long side at or above [maxPx] (so the
     * thumbnail is never blurrier than its slot), 1 for unknown or already small sizes.
     */
    fun sampleSize(width: Int, height: Int, maxPx: Int): Int {
        val longSide = maxOf(width, height)
        if (longSide <= 0 || maxPx <= 0) return 1
        var sample = 1
        while (longSide / (sample * 2) >= maxPx) sample *= 2
        return sample
    }

    /** [bytes] decoded with at most [maxPx] (rounded up to the next power-of-two step) on the long side; null if not an image. */
    fun decode(bytes: ByteArray, maxPx: Int): ImageBitmap? {
        if (bytes.isEmpty()) return null
        val key = thumbKey(bytes, maxPx)
        synchronized(thumbLock) { thumbCache[key]?.first }?.let { return it }
        val bitmap = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxPx) }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        }.getOrNull() ?: return null
        val estimatedBytes = bitmap.width.toLong() * bitmap.height.toLong() * 4L
        if (estimatedBytes in 1..MAX_THUMB_CACHE_BYTES) {
            synchronized(thumbLock) {
                thumbCache.remove(key)?.let { thumbBytes -= it.second }
                thumbCache[key] = bitmap to estimatedBytes
                thumbBytes += estimatedBytes
                val it = thumbCache.entries.iterator()
                while (thumbBytes > MAX_THUMB_CACHE_BYTES && it.hasNext()) {
                    val oldest = it.next()
                    if (oldest.key == key) continue
                    thumbBytes -= oldest.value.second
                    it.remove()
                }
            }
        }
        return bitmap
    }
}

/** A thumbnail being decoded, decoded, or not an image at all. */
sealed interface Thumb {
    data object Decoding : Thumb
    data class Ready(val bitmap: ImageBitmap) : Thumb
    data object None : Thumb
}

/** [bytes] as a thumbnail for a slot [size] on its long side, decoded off the main thread. */
@Composable
fun rememberThumbnail(bytes: ByteArray?, size: Dp): State<Thumb> {
    val maxPx = with(LocalDensity.current) { size.roundToPx() }
    return produceState<Thumb>(if (bytes == null) Thumb.None else Thumb.Decoding, bytes, maxPx) {
        if (bytes == null) {
            value = Thumb.None
            return@produceState
        }
        value = Thumb.Decoding
        value = withContext(Dispatchers.Default) { Thumbnails.decode(bytes, maxPx) }?.let { Thumb.Ready(it) } ?: Thumb.None
    }
}
