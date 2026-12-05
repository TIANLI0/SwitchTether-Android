package io.github.tianli0.switchtether.ui.sessions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.CollapsibleRow
import io.github.tianli0.coui17.patterns.ExpandBody
import io.github.tianli0.coui17.patterns.TimelineCard
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.ui.icons.AppIcons
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

@Composable
internal fun CodexDesktopQueue(state: SessionDetailState) {
    val detail = state.detail.valueOrNull ?: return
    if (detail.summary.agent != "codex") return
    val live = state.log["cx-desktop-queue"]
    val snapshot = detail.codexQueue
    val event = if (snapshot != null && (live == null || (rfcMs(snapshot.ts) ?: 0) > (rfcMs(live.ts) ?: 0))) snapshot else live
    if (event != null) CodexQueueCard(event.data)
}

@Composable
internal fun CodexQueueCard(data: JsonObject) {
    val entries = data["entries"] as? JsonArray ?: return
    if (entries.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    val count = entries.size.toString() + if (data.bool("hasMore") == true) "+" else ""
    TimelineCard(padding = 0.dp) {
        CollapsibleRow(AppIcons.Plan, stringResource(R.string.cx_desktop_queue, count), open, { open = !open }, stringResource(R.string.render_toggle))
        ExpandBody(open) {
            Column(Modifier.fillMaxWidth().heightIn(max = 144.dp).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                entries.forEachIndexed { index, element ->
                    val entry = element.obj() ?: return@forEachIndexed
                    val media = entry.long("attachments") ?: 0
                    val parts = listOfNotNull(entry.str("text")?.takeIf { it.isNotBlank() }, if (media > 0) stringResource(R.string.cx_queue_media, media) else null)
                    Text("${index + 1}. ${parts.joinToString(" · ")}", style = COUITheme.textStyles.body2)
                }
            }
        }
    }
}
