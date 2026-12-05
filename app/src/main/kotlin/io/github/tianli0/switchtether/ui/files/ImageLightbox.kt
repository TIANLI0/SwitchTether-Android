package io.github.tianli0.switchtether.ui.files

import android.graphics.ImageDecoder
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.BottomFloatingScrollToolbar
import io.github.suqi8.coui.kmp.basic.BottomFloatingScrollToolbarItem
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.files.FileStore
import io.github.tianli0.switchtether.files.LocalFile
import io.github.tianli0.switchtether.ui.icons.AppIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil3.request.ImageRequest
import coil3.size.Size as CoilSize
import me.saket.telephoto.flick.FlickToDismiss
import me.saket.telephoto.flick.FlickToDismissState
import me.saket.telephoto.flick.rememberFlickToDismissState
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

/**
 * Where a picture sat on screen before the lightbox opened (a thumbnail in a message, a picked
 * photo in the composer), for the transition between the two: the lightbox grows the picture out
 * of [bounds] (cropped and rounded as the thumbnail draws it) and puts it back there on closing.
 * The thumbnail registers itself with [trackLightboxOrigin] and hides while the lightbox shows it
 * ([hidden]), so the picture is never on screen twice.
 */
@Stable
class ImageOrigin {
    /** The thumbnail's box on screen, in px; null until laid out. */
    var bounds: Rect? = null
    var cornerRadius: Dp = 0.dp

    /** The decoded thumbnail: drawn while the full picture decodes; also gives the aspect ratio. */
    var thumbnail: ImageBitmap? = null
    var hidden by mutableStateOf(false)
}

/**
 * Records this element's box on screen in [origin] (put it before the element's clip) and hides
 * the element while the lightbox shows its picture.
 */
fun Modifier.trackLightboxOrigin(origin: ImageOrigin, cornerRadius: Dp): Modifier =
    onGloballyPositioned { c ->
        origin.cornerRadius = cornerRadius
        origin.bounds = Rect(c.positionOnScreen(), c.size.toSize())
    }.graphicsLayer { alpha = if (origin.hidden) 0f else 1f }

/**
 * One picture of a lightbox. It comes from bytes the app already holds (a chat attachment), a file
 * on the computer ([path], loaded with the lightbox's `loadBytes`), or a local copy ([local]).
 * [origin] is the thumbnail it was opened from, if any.
 */
data class LightboxImage(
    val name: String,
    val bytes: ByteArray? = null,
    val path: String? = null,
    val local: LocalFile? = null,
    val origin: ImageOrigin? = null,
) {
    override fun equals(other: Any?): Boolean =
        other is LightboxImage && other.name == name && other.path == path && other.local == local &&
            other.bytes === bytes && other.origin === origin

    override fun hashCode(): Int = (name.hashCode() * 31 + (path?.hashCode() ?: 0)) * 31 + (local?.hashCode() ?: 0)
}

/**
 * The full-screen picture viewer (a lightbox): black behind the picture, pinch / double-tap zoom and
 * pan (Telephoto), swipe sideways between the pictures of one message, pull down to close (the
 * black fades with the pull). A tap shows or hides the floating controls — close, name and position
 * at the top; share, save and open-with at the bottom — which also hide by themselves after a while.
 * The controls are the over-media style of COUI's media bar: white on translucent dark, whatever the
 * app theme, because they always sit on a picture or on black.
 *
 * Opening grows the picture out of its thumbnail ([LightboxImage.origin]) while the black fades
 * in, and the controls come in once it is in place; close and back put the picture back into the
 * thumbnail of the one shown then. Without a thumbnail (a file opened from a list), or zoomed in,
 * it fades and scales in and out at the centre.
 */
@Composable
fun ImageLightbox(
    images: List<LightboxImage>,
    startIndex: Int = 0,
    onDismiss: () -> Unit,
    loadBytes: (suspend (String) -> ByteArray?)? = null,
) {
    if (images.isEmpty()) return
    val closer = remember { LightboxCloser() }
    io.github.tianli0.switchtether.ui.common.AppFullScreenDialog(onDismissRequest = { closer.close?.invoke() ?: onDismiss() }) {
        LightboxContent(images, startIndex.coerceIn(0, images.lastIndex), onDismiss, loadBytes, closer)
    }
}

/** Lets the dialog's back / dismiss run the lightbox's closing transition. */
internal class LightboxCloser {
    var close: (() -> Unit)? = null
}

@OptIn(me.saket.telephoto.ExperimentalTelephotoApi::class)
@Composable
internal fun LightboxContent(
    images: List<LightboxImage>,
    startIndex: Int,
    onDismiss: () -> Unit,
    loadBytes: (suspend (String) -> ByteArray?)?,
    closer: LightboxCloser = remember { LightboxCloser() },
) {
    // Absent where no app container exists (previews): the picture still shows, without the actions.
    val app = LocalContext.current.applicationContext as? io.github.tianli0.switchtether.SwitchTetherApp
    val store: FileStore? = app?.container?.fileStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = startIndex) { images.size }
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    // 0 = the picture sits in its thumbnail, 1 = full screen. Opening runs it up, closing down.
    val shown = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    // Close at the centre (fade / scale) instead of flying into the thumbnail.
    var plainClose by remember { mutableStateOf(false) }
    // The lightbox's own top-left corner on screen: thumbnails report screen boxes.
    var screenOrigin by remember { mutableStateOf<Offset?>(null) }
    // Decoded picture sizes by page (the thumbnail's aspect stands in until then).
    val decodedSizes = remember { mutableStateMapOf<Int, Size>() }
    val fullyShown by remember { derivedStateOf { shown.value >= 1f && !closing } }
    // Immersive like the system gallery: light bar icons on black, and the status / navigation
    // bars leave with the controls (a tap, or the 4 s timeout) so the picture has the whole
    // screen; an edge swipe still shows them for a moment. Closing brings them back at once (the
    // page underneath has them) and gives back its icon colours half way through the fade.
    val darkBehind by remember { derivedStateOf { !closing || shown.value > 0.5f } }
    LightSystemBars(barsVisible = chrome || closing, lightIcons = darkBehind)
    val loaded = remember { mutableStateMapOf<Int, ByteArray>() }
    // Telephoto's flick-to-dismiss: the picture follows the finger with rubber banding and is
    // thrown off screen (or springs back) on release by distance and velocity.
    val flick = rememberFlickToDismissState(dismissThresholdRatio = 0.12f, rotateOnDrag = false)
    val flickGesture = flick.gestureState
    val flickOut = remember { Animatable(0f) }
    LaunchedEffect(flickGesture) {
        when (flickGesture) {
            is FlickToDismissState.GestureState.Dragging -> chrome = false
            // Leave while the picture is still flying out, as the library suggests; meanwhile the
            // black fades out and the thumbnail comes back, instead of both changing in one frame
            // when the window goes.
            is FlickToDismissState.GestureState.Dismissing -> {
                closing = true
                images.forEach { it.origin?.hidden = false }
                val half = (flickGesture.animationDuration.inWholeMilliseconds / 2).toInt().coerceAtLeast(1)
                flickOut.animateTo(1f, tween(half))
                onDismiss()
            }
            else -> Unit
        }
    }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            chrome = false
            val page = pager.currentPage
            plainClose = zoomed || flick.offsetFraction >= 0.005f || transitionGeometry(images[page], decodedSizes[page]) == null
            scope.launch {
                shown.animateTo(0f, tween(CLOSE_MS, easing = LightboxEasing))
                // The picture now covers its thumbnail exactly: show the thumbnail under it, then
                // leave. Letting the window go first could leave a frame with neither.
                images.forEach { it.origin?.hidden = false }
                withFrameNanos { }
                withFrameNanos { }
                onDismiss()
            }
        }
    }
    DisposableEffect(closer) {
        closer.close = close
        onDispose {
            closer.close = null
            images.forEach { it.origin?.hidden = false }
        }
    }
    // The thumbnail of the picture on screen stays hidden: closing flies back into it.
    LaunchedEffect(pager.currentPage, closing) {
        if (!closing) images.forEachIndexed { i, im -> im.origin?.hidden = i == pager.currentPage }
    }
    // Starts once the lightbox knows where it is on screen (first layout).
    LaunchedEffect(Unit) {
        snapshotFlow { screenOrigin }.first { it != null }
        shown.animateTo(1f, tween(OPEN_MS, easing = LightboxEasing))
    }
    // Controls step aside after a few seconds of looking; any tap brings them back.
    LaunchedEffect(chrome, pager.currentPage) {
        if (chrome) {
            delay(4_000)
            chrome = false
        }
    }
    // Evict off-screen pages from the raw-bytes cache to keep heap usage bounded when swiping large galleries.
    LaunchedEffect(pager.currentPage) {
        val cur = pager.currentPage
        loaded.keys.filter { kotlin.math.abs(it - cur) > 2 }.forEach { loaded.remove(it) }
    }
    val pulling by remember { derivedStateOf { flick.offsetFraction >= 0.005f } }
    BoxWithConstraints(
        Modifier.fillMaxSize().testTag("image-lightbox").onGloballyPositioned { screenOrigin = it.positionOnScreen() },
    ) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                val pull = (flick.offsetFraction * 2f).coerceIn(0f, 1f)
                val alpha = shown.value * (1f - 0.75f * pull) * (1f - flickOut.value)
                drawRect(Color.Black.copy(alpha = alpha.coerceIn(0f, 1f)))
            },
        )
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val at = screenOrigin
                if (at == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val p = shown.value
                if (p >= 1f) return@graphicsLayer
                val page = pager.currentPage
                val geo = if (plainClose) null else transitionGeometry(images[page], decodedSizes[page])
                if (geo == null) {
                    // No thumbnail to fly to: fade and scale at the centre.
                    val sc = 0.92f + 0.08f * p
                    scaleX = sc
                    scaleY = sc
                    alpha = p
                    return@graphicsLayer
                }
                val (bounds, picture, radius) = geo
                val m = lightboxMorph(p, size, picture, bounds.translate(-at.x, -at.y), radius.toPx())
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = m.scale
                scaleY = m.scale
                translationX = m.translation.x
                translationY = m.translation.y
                shape = m.clipShape()
                clip = true
            },
        ) {
            FlickToDismiss(state = flick, enabled = !zoomed && fullyShown, modifier = Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pager,
                    userScrollEnabled = !zoomed && fullyShown,
                    beyondViewportPageCount = 1,
                    key = { it },
                    modifier = Modifier.fillMaxSize(),
                ) { index ->
                    LightboxPage(
                        image = images[index],
                        loadBytes = loadBytes,
                        onLoaded = { loaded[index] = it },
                        onDecoded = { decodedSizes[index] = it },
                        onTap = { chrome = !chrome },
                        onZoomed = { if (index == pager.currentPage) zoomed = it },
                    )
                }
            }
        }
        val current = images[pager.currentPage]
        AnimatedVisibility(
            visible = chrome && !pulling && fullyShown,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
                    .statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OverMediaKey(AppIcons.Close, stringResource(R.string.action_close), close)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(current.name, style = COUITheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    if (images.size > 1) {
                        Text(stringResource(R.string.viewer_pdf_page, pager.currentPage + 1, images.size), style = COUITheme.textStyles.footnote1, color = Color.White.copy(alpha = 0.7f))
                    }
                }
            }
        }
        if (store != null) {
            AnimatedVisibility(
                visible = chrome && !pulling && fullyShown,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                val noApp = stringResource(R.string.viewer_no_app)
                val savedTo = stringResource(R.string.viewer_saved_to, FileStore.DOWNLOAD_FOLDER)
                val notReady = stringResource(R.string.state_loading)
                val act: (suspend () -> Unit) -> Unit = { block ->
                    scope.launch {
                        try {
                            block()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(context, e.message ?: noApp, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                val localCopy: suspend () -> LocalFile? = {
                    val bytes = current.bytes ?: loaded[pager.currentPage]
                    when {
                        current.local != null -> current.local
                        current.path != null -> store.resolve(current.path)
                        bytes != null -> store.cacheBytes(current.name, bytes)
                        else -> null
                    }
                }
                Box(
                    Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                        .navigationBarsPadding().padding(top = 32.dp, bottom = 20.dp),
                ) {
                    val actionsEnabled = chrome && !pulling && fullyShown
                    BottomFloatingScrollToolbar {
                        BottomFloatingScrollToolbarItem(
                            icon = AppIcons.Share,
                            label = stringResource(R.string.viewer_share),
                            enabled = actionsEnabled,
                            onClick = {
                                act { localCopy()?.let { startSafely(context, store.shareIntent(it), noApp) } ?: Toast.makeText(context, notReady, Toast.LENGTH_SHORT).show() }
                            },
                        )
                        if (current.local?.fromDownload != true) {
                            BottomFloatingScrollToolbarItem(
                                icon = AppIcons.Download,
                                label = stringResource(R.string.lightbox_save),
                                enabled = actionsEnabled,
                                onClick = {
                                    act {
                                        val bytes = current.bytes ?: loaded[pager.currentPage]
                                        when {
                                            current.path != null -> store.download(current.path)
                                            bytes != null -> store.saveBytes(current.name, bytes)
                                            else -> null
                                        }?.let { Toast.makeText(context, savedTo, Toast.LENGTH_SHORT).show() }
                                            ?: Toast.makeText(context, notReady, Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                        }
                        BottomFloatingScrollToolbarItem(
                            icon = AppIcons.OpenWith,
                            label = stringResource(R.string.lightbox_open_with),
                            enabled = actionsEnabled,
                            onClick = {
                                act { localCopy()?.let { startSafely(context, store.viewIntent(it), noApp) } ?: Toast.makeText(context, notReady, Toast.LENGTH_SHORT).show() }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LightboxPage(
    image: LightboxImage,
    loadBytes: (suspend (String) -> ByteArray?)?,
    onLoaded: (ByteArray) -> Unit,
    onDecoded: (Size) -> Unit,
    onTap: () -> Unit,
    onZoomed: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val remoteBytes by produceState<Result<ByteArray>?>(null, image) {
        value = if (image.bytes == null && image.local == null && image.path != null && loadBytes != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val b = loadBytes(image.path) ?: error("not loaded")
                    withContext(Dispatchers.Main) { onLoaded(b) }
                    b
                }
            }
        } else {
            null
        }
    }
    val model: Any? = when {
        image.bytes != null -> image.bytes
        image.local != null -> image.local.uri
        else -> remoteBytes?.getOrNull()
    }
    val loadFailed = image.bytes == null && image.local == null && (
        (image.path == null || loadBytes == null) || (remoteBytes != null && remoteBytes?.isFailure == true)
    )
    var decodeFailed by remember(image) { mutableStateOf(false) }
    val zoom = rememberZoomableState(zoomSpec = PictureZoomSpec)
    val imageState = rememberZoomableImageState(zoom)
    val request = remember(model) {
        model?.let { data ->
            ImageRequest.Builder(context)
                .data(data)
                .size(CoilSize(LIGHTBOX_MAX_DIM, LIGHTBOX_MAX_DIM))
                .listener(
                    onSuccess = { _, result ->
                        val img = result.image
                        if (img.width > 0 && img.height > 0) {
                            onDecoded(Size(img.width.toFloat(), img.height.toFloat()))
                        }
                    },
                    onError = { _, _ -> decodeFailed = true },
                )
                .build()
        }
    }
    LaunchedEffect(zoom) {
        snapshotFlow { (zoom.zoomFraction ?: 0f) > 0.01f }.collect(onZoomed)
    }
    val thumb = image.origin?.thumbnail
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (request != null) {
            ZoomableAsyncImage(
                model = request,
                contentDescription = image.name,
                state = imageState,
                contentScale = ContentScale.Fit,
                onClick = { onTap() },
                onDoubleClick = PictureDoubleTap,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Until Coil 3 + Telephoto displays the full picture, the thumbnail stands in so the opening
        // morph has a picture from its first frame.
        if (!imageState.isImageDisplayed && !loadFailed && !decodeFailed) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = image.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                LightboxMessage(stringResource(R.string.state_loading))
            }
        }
        if (loadFailed || decodeFailed) {
            LightboxMessage(stringResource(R.string.viewer_image_failed))
        }
    }
}

private const val LIGHTBOX_MAX_DIM = 4096

private const val OPEN_MS = 360
private const val CLOSE_MS = 300
private val LightboxEasing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)

/** The thumbnail's box on screen, the picture's size and the thumbnail's corner, when all are known. */
private fun transitionGeometry(image: LightboxImage, decoded: Size?): Triple<Rect, Size, Dp>? {
    val origin = image.origin ?: return null
    val bounds = origin.bounds?.takeIf { it.width > 0f && it.height > 0f } ?: return null
    val size = decoded ?: origin.thumbnail?.let { Size(it.width.toFloat(), it.height.toFloat()) } ?: return null
    if (size.width <= 0f || size.height <= 0f) return null
    return Triple(bounds, size, origin.cornerRadius)
}

/**
 * The lightbox layer's transform at one point of the transition. Layer coordinates map to the
 * screen as `local * scale + translation`; [clip] (with [radius] corners) is in layer coordinates.
 */
internal data class LightboxMorph(val scale: Float, val translation: Offset, val clip: Rect, val radius: Float) {
    fun clipShape(): Shape = object : Shape {
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
            Outline.Rounded(RoundRect(clip, CornerRadius(radius)))
    }
}

/**
 * The transform at [progress] (0 = in the thumbnail, 1 = full screen) for a picture of [image] size
 * that the lightbox draws "fit" in [container]: the picture moves from its "crop" placement in
 * [origin] (the thumbnail's box, in lightbox coordinates) to its "fit" placement, and the visible
 * window from [origin] with [originRadius] corners to the whole picture with square ones. At 0 it
 * looks exactly like the thumbnail; at 1 it is the identity.
 */
internal fun lightboxMorph(progress: Float, container: Size, image: Size, origin: Rect, originRadius: Float): LightboxMorph {
    val p = progress.coerceIn(0f, 1f)
    val fit = minOf(container.width / image.width, container.height / image.height)
    val target = Rect(Offset((container.width - image.width * fit) / 2f, (container.height - image.height * fit) / 2f), Size(image.width * fit, image.height * fit))
    val crop = maxOf(origin.width / image.width, origin.height / image.height)
    val cropped = Rect(origin.center - Offset(image.width * crop / 2f, image.height * crop / 2f), Size(image.width * crop, image.height * crop))
    val picture = lerp(cropped, target, p)
    val window = lerp(origin, target, p)
    val scale = picture.width / target.width
    val tx = picture.left - target.left * scale
    val ty = picture.top - target.top * scale
    val clip = Rect((window.left - tx) / scale, (window.top - ty) / scale, (window.right - tx) / scale, (window.bottom - ty) / scale)
    return LightboxMorph(scale, Offset(tx, ty), clip, originRadius * (1f - p) / scale)
}

@Composable
private fun LightboxMessage(text: String) {
    Text(text, style = COUITheme.textStyles.body2, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
}

/** A 44dp round key in the over-media style: white glyph on translucent dark, a light rim. */
@Composable
private fun OverMediaKey(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp)) }
}

/**
 * Status and navigation bar icons while the lightbox is open: light on its black, or the page's
 * own colours again ([lightIcons] false) once closing has faded most of the black.
 */
@Composable
private fun LightSystemBars(barsVisible: Boolean, lightIcons: Boolean = true) {
    val view = LocalView.current
    val controller = remember(view) {
        (view.parent as? DialogWindowProvider)?.window?.let { WindowCompat.getInsetsController(it, view) }
    }
    val pageLight = remember { arrayOfNulls<Boolean>(2) }
    DisposableEffect(controller) {
        val wasLightStatus = controller?.isAppearanceLightStatusBars
        val wasLightNav = controller?.isAppearanceLightNavigationBars
        pageLight[0] = wasLightStatus
        pageLight[1] = wasLightNav
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        controller?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            wasLightStatus?.let { controller.isAppearanceLightStatusBars = it }
            wasLightNav?.let { controller.isAppearanceLightNavigationBars = it }
        }
    }
    LaunchedEffect(controller, lightIcons) {
        controller?.isAppearanceLightStatusBars = if (lightIcons) false else pageLight[0] ?: false
        controller?.isAppearanceLightNavigationBars = if (lightIcons) false else pageLight[1] ?: false
    }
    LaunchedEffect(controller, barsVisible) {
        val bars = androidx.core.view.WindowInsetsCompat.Type.systemBars()
        if (barsVisible) controller?.show(bars) else controller?.hide(bars)
    }
}

/** A file name for bytes that have none (a pasted or attached picture), by their first bytes. */
fun imageNameFor(bytes: ByteArray?, fallbackBase: String = "image"): String {
    val ext = when {
        bytes == null || bytes.size < 12 -> "png"
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
        bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() -> "gif"
        bytes[0] == 'R'.code.toByte() && bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() -> "webp"
        else -> "png"
    }
    return "$fallbackBase.$ext"
}
