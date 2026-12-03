package io.github.tianli0.switchtether.ui.files

import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.ui.theme.DevColors
import io.github.tianli0.switchtether.ui.theme.LocalDevColors

/** True on real devices / emulators where Sora Editor's virtualized 2D canvas runs natively. */
internal fun useSoraCodeEditor(): Boolean = Build.FINGERPRINT != "robolectric"

/**
 * Hardware-accelerated virtualized code viewer powered by Sora Editor (`io.github.rosemoe:editor`)
 * in read-only mode, styled with the app's [DevColors] palette and wired to the viewer's wrap,
 * font size, find-in-file and go-to-line controls.
 */
@Composable
internal fun SoraCodeView(
    text: String,
    wrap: Boolean,
    fontSp: Float,
    query: String,
    findOpen: Boolean,
    searchStep: Int,
    gotoLineTarget: Int?,
    onGotoHandled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dev = LocalDevColors.current
    val primary = COUITheme.colorScheme.primary
    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }

    LaunchedEffect(editorRef, text) {
        val ed = editorRef ?: return@LaunchedEffect
        if (ed.text.toString() != text) ed.setText(text)
    }
    LaunchedEffect(editorRef, wrap) {
        editorRef?.isWordwrap = wrap
    }
    LaunchedEffect(editorRef, fontSp) {
        editorRef?.setTextSize(fontSp)
    }
    LaunchedEffect(editorRef, dev, primary) {
        editorRef?.colorScheme?.applyDevColors(dev, primary.toArgb())
    }
    LaunchedEffect(editorRef, findOpen, query) {
        val ed = editorRef ?: return@LaunchedEffect
        if (findOpen && query.isNotEmpty()) {
            ed.searcher.search(query, EditorSearcher.SearchOptions(true, false))
        } else {
            ed.searcher.stopSearch()
        }
    }
    LaunchedEffect(editorRef, searchStep) {
        val ed = editorRef ?: return@LaunchedEffect
        if (findOpen && query.isNotEmpty() && searchStep != 0) {
            if (searchStep > 0) ed.searcher.gotoNext() else ed.searcher.gotoPrevious()
        }
    }
    LaunchedEffect(editorRef, gotoLineTarget) {
        val ed = editorRef ?: return@LaunchedEffect
        val target = gotoLineTarget ?: return@LaunchedEffect
        ed.jumpToLine(target.coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0)))
        onGotoHandled()
    }
    DisposableEffect(Unit) {
        onDispose {
            editorRef?.release()
            editorRef = null
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            CodeEditor(ctx).apply {
                isEditable = false
                isLineNumberEnabled = true
                isScalable = true
                typefaceText = Typeface.MONOSPACE
                typefaceLineNumber = Typeface.MONOSPACE
                isWordwrap = wrap
                setTextSize(fontSp)
                colorScheme.applyDevColors(dev, primary.toArgb())
                setText(text)
                editorRef = this
            }
        },
        update = { ed ->
            if (editorRef !== ed) editorRef = ed
        },
    )
}

private fun EditorColorScheme.applyDevColors(dev: DevColors, primaryArgb: Int) {
    val bg = dev.codeBackground.toArgb()
    val fg = dev.codeText.toArgb()
    val gutter = dev.gutter.toArgb()
    val matchBg = (primaryArgb and 0x00FFFFFF) or 0x44000000
    val currentLine = (fg and 0x00FFFFFF) or 0x0E000000
    setColor(EditorColorScheme.WHOLE_BACKGROUND, bg)
    setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, bg)
    setColor(EditorColorScheme.LINE_NUMBER_PANEL, bg)
    setColor(EditorColorScheme.LINE_DIVIDER, gutter and 0x33FFFFFF)
    setColor(EditorColorScheme.LINE_NUMBER, gutter)
    setColor(EditorColorScheme.LINE_NUMBER_CURRENT, fg)
    setColor(EditorColorScheme.TEXT_NORMAL, fg)
    setColor(EditorColorScheme.CURRENT_LINE, currentLine)
    setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, matchBg)
    setColor(EditorColorScheme.MATCHED_TEXT_BACKGROUND, matchBg)
    setColor(EditorColorScheme.KEYWORD, dev.keyword.toArgb())
    setColor(EditorColorScheme.LITERAL, dev.number.toArgb())
    setColor(EditorColorScheme.COMMENT, dev.comment.toArgb())
    setColor(EditorColorScheme.OPERATOR, fg)
}
