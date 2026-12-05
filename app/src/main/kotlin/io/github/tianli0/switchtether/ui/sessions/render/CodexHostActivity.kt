package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.ui.icons.AppIcons
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private val hostLabels = mapOf(
    "account" to R.string.cx_host_account,
    "login" to R.string.cx_host_login,
    "gateway" to R.string.cx_host_gateway,
    "rateLimits" to R.string.cx_host_rate_limits,
    "mcpStartup" to R.string.cx_host_mcp_startup,
    "mcpLogin" to R.string.cx_host_mcp_login,
    "mcpEvent" to R.string.cx_host_mcp_event,
    "remoteControl" to R.string.cx_host_remote_control,
    "filesChanged" to R.string.cx_host_files_changed,
    "appsChanged" to R.string.cx_host_apps_changed,
    "skillsChanged" to R.string.cx_host_skills_changed,
    "configImport" to R.string.cx_host_config_import,
    "threadSearch" to R.string.cx_host_thread_search,
    "fileSearch" to R.string.cx_host_file_search,
    "processOutput" to R.string.cx_host_process_output,
    "processExit" to R.string.cx_host_process_exit,
    "windowsPermissions" to R.string.cx_host_windows_permissions,
    "windowsSandbox" to R.string.cx_host_windows_sandbox,
    "projectsChanged" to R.string.cx_host_projects_changed,
)

@Composable
internal fun CodexHostActivity(data: JsonObject) {
    val entries = data["entries"] as? JsonArray ?: return
    val lines = mutableListOf<String>()
    for (entry in entries) {
        val row = entry.obj() ?: continue
        val label = hostLabels[row.str("kind")] ?: continue
        val fields = mutableListOf(stringResource(label))
        for ((field, value) in row["details"].obj().orEmpty()) {
            val text = (value as? JsonPrimitive)?.contentOrNull ?: continue
            fields += when (field) {
                "primaryUsedPercent" -> stringResource(R.string.cx_primary_percent, text)
                "secondaryUsedPercent" -> stringResource(R.string.cx_secondary_percent, text)
                "resetsAt" -> text.toLongOrNull()?.let { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it * 1000)) } ?: continue
                "success" -> stringResource(if (text == "true") R.string.cx_completed else R.string.cx_failed)
                "completed" -> stringResource(if (text == "true") R.string.cx_completed else R.string.cx_running)
                "exitCode" -> stringResource(R.string.cx_exit_code, text)
                else -> text
            }
        }
        lines += fields.joinToString(" · ")
    }
    if (lines.isNotEmpty()) CodexDetails(stringResource(R.string.cx_host_title), lines.joinToString("\n"))
}

@Composable
internal fun CodexDetails(title: String, details: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    TimelineCard(padding = 0.dp) {
        CollapsibleRow(AppIcons.Terminal, title, open, { open = !open }, stringResource(R.string.render_toggle))
        ExpandBody(open) { Column(Modifier.padding(12.dp)) { Text(details, style = COUITheme.textStyles.body2) } }
    }
}
