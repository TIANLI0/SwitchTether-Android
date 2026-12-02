package io.github.tianli0.switchtether.ui.code

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.ui.theme.DevType
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.suqi8.coui.kmp.basic.Icon
import android.content.ClipData
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Label of the copy button on code blocks (localized by the app). Null hides the button
 * (core:ui has no string resources of its own).
 */
val LocalCodeCopyLabel = compositionLocalOf<String?> { null }

/** Labels of the wrap toggle (wrap lines, scroll sideways), localized by the app; null hides it. */
val LocalCodeWrapLabels = compositionLocalOf<Pair<String, String>?> { null }

/** Label of the fullscreen expand button on multi-line code blocks; null hides it. */
val LocalCodeExpandLabel = compositionLocalOf<String?> { null }

private const val SYNC_HIGHLIGHT_LIMIT = 2_048
private const val MAX_HIGHLIGHT_CHARS = 64 * 1024

/** Monospace code block with lightweight syntax highlighting, horizontal scrolling and a copy button. */
@Composable
fun CodeBlockView(
    code: String,
    language: String?,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    highlight: Boolean = true,
    softWrap: Boolean = false,
    copyable: Boolean = true,
    /** Shows a small icon in the header that switches between wrapped lines and sideways scrolling. */
    wrapToggle: Boolean = false,
) {
    var wrapped by androidx.compose.runtime.saveable.rememberSaveable(code.hashCode()) { mutableStateOf(softWrap) }
    val wrapLabels = LocalCodeWrapLabels.current?.takeIf { wrapToggle }
    @Suppress("NAME_SHADOWING")
    val softWrap = if (wrapLabels != null) wrapped else softWrap
    val dev = LocalDevColors.current
    // Short blocks highlight inline with zero flash; larger blocks highlight off the main thread
    // so scrolling and streaming long files never drop frames.
    val syncText = remember(code, language, dev, highlight) {
        if (highlight && code.length <= SYNC_HIGHLIGHT_LIMIT) SyntaxHighlighter.highlight(code, language, dev) else null
    }
    val asyncText by produceState<AnnotatedString?>(initialValue = null, code, language, dev, highlight) {
        value = if (highlight && code.length in (SYNC_HIGHLIGHT_LIMIT + 1)..MAX_HIGHLIGHT_CHARS) {
            withContext(Dispatchers.Default) { SyntaxHighlighter.highlight(code, language, dev) }
        } else {
            null
        }
    }
    val text = syncText ?: asyncText
    val copyLabel = LocalCodeCopyLabel.current?.takeIf { copyable && code.isNotBlank() }
    val lineCount = remember(code) { code.count { it == '\n' } + 1 }
    val expandLabel = LocalCodeExpandLabel.current?.takeIf { code.isNotBlank() && (lineCount >= 4 || code.length >= 240) }
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .clip(SquircleShape(8.dp))
            .background(dev.codeBackground),
    ) {
        // A header only when there is a label or a wrap/expand toggle; a bare block (e.g. a path)
        // keeps its copy icon on the text's own line instead of an empty header row.
        val header = !language.isNullOrBlank() || wrapLabels != null || expandLabel != null
        if (header) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(language.orEmpty(), style = DevType.label, color = dev.gutter, modifier = Modifier.weight(1f))
                if (wrapLabels != null) {
                    val label = if (wrapped) wrapLabels.second else wrapLabels.first
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = label) { wrapped = !wrapped }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (wrapped) AppIcons.ScrollSideways else AppIcons.WrapLines, contentDescription = null, tint = dev.gutter, modifier = Modifier.size(16.dp))
                    }
                }
                if (expandLabel != null) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = expandLabel) { expanded = true }
                            .semantics { contentDescription = expandLabel },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(AppIcons.OpenWith, contentDescription = null, tint = dev.gutter, modifier = Modifier.size(16.dp))
                    }
                }
                if (copyLabel != null) CopyButton(code, copyLabel)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(if (softWrap) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                .padding(start = 10.dp, end = 10.dp, bottom = 8.dp, top = if (header) 0.dp else 8.dp),
        ) {
            if (text != null) {
                Text(text, style = DevType.code, color = dev.codeText, softWrap = softWrap, maxLines = maxLines)
            } else {
                Text(code, style = DevType.code, color = dev.codeText, softWrap = softWrap, maxLines = maxLines)
            }
        }
        if (!header && copyLabel != null) CopyButton(code, copyLabel, Modifier.padding(end = 2.dp))
        }
    }
    if (expanded) {
        FullscreenCodeDialog(
            code = code,
            language = language,
            highlighted = text,
            lineCount = lineCount,
            wrapped = wrapped,
            wrapLabels = LocalCodeWrapLabels.current,
            copyLabel = copyLabel,
            onToggleWrap = { wrapped = !wrapped },
            onDismiss = { expanded = false },
        )
    }
}

@Composable
private fun FullscreenCodeDialog(
    code: String,
    language: String?,
    highlighted: AnnotatedString?,
    lineCount: Int,
    wrapped: Boolean,
    wrapLabels: Pair<String, String>?,
    copyLabel: String?,
    onToggleWrap: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dev = LocalDevColors.current
    val gutterText = remember(lineCount) { (1..lineCount).joinToString("\n") }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(dev.codeBackground)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(COUITheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language?.takeIf { it.isNotBlank() } ?: "$lineCount lines",
                    style = DevType.label,
                    color = COUITheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (wrapLabels != null) {
                    val label = if (wrapped) wrapLabels.second else wrapLabels.first
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = label, onClick = onToggleWrap)
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (wrapped) AppIcons.ScrollSideways else AppIcons.WrapLines, contentDescription = null, tint = dev.gutter, modifier = Modifier.size(16.dp))
                    }
                }
                if (copyLabel != null) CopyButton(code, copyLabel)
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(AppIcons.Close, contentDescription = null, tint = COUITheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
                }
            }
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                if (!wrapped) {
                    Text(
                        gutterText,
                        style = DevType.code,
                        color = dev.gutter.copy(alpha = 0.65f),
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 28.dp).padding(end = 10.dp),
                    )
                }
                Box(
                    Modifier
                        .weight(1f)
                        .then(if (wrapped) Modifier else Modifier.horizontalScroll(rememberScrollState())),
                ) {
                    if (highlighted != null) {
                        Text(highlighted, style = DevType.code, color = dev.codeText, softWrap = wrapped)
                    } else {
                        Text(code, style = DevType.code, color = dev.codeText, softWrap = wrapped)
                    }
                }
            }
        }
    }
}

/** Small copy icon; animates to a check mark for a moment after copying. */
@Composable
fun CopyButton(text: String, label: String, modifier: Modifier = Modifier) {
    val dev = LocalDevColors.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    Box(
        modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label) {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text))) }
                copied = true
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = copied,
            transitionSpec = {
                (fadeIn(tween(140)) + scaleIn(spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.72f)) togetherWith
                    (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.78f))
            },
            label = "copy-feedback",
        ) { done ->
            Icon(
                if (done) AppIcons.Done else AppIcons.Copy,
                contentDescription = null,
                tint = if (done) dev.ok else dev.gutter,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
