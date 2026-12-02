package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.glassSurface
import io.github.tianli0.coui17.patterns.shimmer
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.files.FileTypes
import io.github.tianli0.switchtether.ui.common.NoticeVisibility
import io.github.tianli0.switchtether.ui.common.rememberLast
import io.github.tianli0.switchtether.ui.files.fileIconVector

/**
 * Floating frosted-glass autocomplete panel above the composer for `#file` / `@file` references.
 * Matches [SlashSuggestionPanel] and [MentionSuggestionPanel] in shape, glass material and motion.
 */
@Composable
fun FileSuggestionPanel(
    suggestions: List<FileMentionSuggestion>,
    loading: Boolean,
    onPick: (FileMentionSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = suggestions.isNotEmpty() || loading
    val rows = rememberLast(suggestions.takeIf { suggestions.isNotEmpty() }).orEmpty()
    NoticeVisibility(visible, modifier, anchor = Alignment.Bottom) {
        val shape = SquircleShape(20.dp)
        Column(
            Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .glassSurface(shape, halo = true)
                .clip(shape)
                .verticalScroll(rememberScrollState())
                .testTag("file-mention-panel"),
        ) {
            if (loading && suggestions.isEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.file_mention_searching),
                        style = COUITheme.textStyles.body2,
                        color = COUITheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.shimmer(true),
                    )
                }
            } else {
                rows.forEach { item ->
                    val folder = fileMentionFolder(item.relativePath)
                    val icon = fileIconVector(FileTypes.iconOf(item.name, item.isDir))
                    BasicComponent(
                        modifier = Modifier.testTag("file-mention-${item.relativePath}"),
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        enabled = suggestions.isNotEmpty(),
                        role = Role.Button,
                        onClick = { onPick(item) },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = if (item.isDir) COUITheme.colorScheme.primary else COUITheme.colorScheme.onSurfaceSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.name,
                                    style = COUITheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = COUITheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (folder.isNotEmpty()) {
                                    Text(
                                        folder,
                                        style = COUITheme.textStyles.footnote1,
                                        color = COUITheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.StartEllipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
