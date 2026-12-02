package io.github.tianli0.switchtether.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.ui.code.CodeBlockView
import io.github.tianli0.switchtether.ui.code.CopyButton
import io.github.tianli0.switchtether.ui.code.LocalCodeCopyLabel
import io.github.tianli0.switchtether.ui.theme.DevType
import io.github.tianli0.switchtether.ui.theme.LocalDevColors

/**
 * Lightweight native Compose Mermaid diagram preview (no WebView): parses common `flowchart` /
 * `graph` and `sequenceDiagram` blocks into structured node-and-edge cards, with a one-tap toggle
 * back to the raw syntax-highlighted source. Unsupported Mermaid types fall back to [CodeBlockView].
 */
sealed interface MermaidDiagram {
    data class Flow(val horizontal: Boolean, val edges: List<FlowEdge>, val standalone: List<FlowNode>) : MermaidDiagram
    data class Sequence(val participants: List<String>, val steps: List<SequenceStep>) : MermaidDiagram
}

data class FlowNode(val id: String, val label: String, val decision: Boolean = false)
data class FlowEdge(val from: FlowNode, val to: FlowNode, val label: String? = null)
data class SequenceStep(val from: String, val to: String, val message: String, val dashed: Boolean)

object MermaidParser {
    private val FLOW_HEADER = Regex("""^(?:flowchart|graph)\s+(TD|TB|BT|LR|RL)\b""", RegexOption.IGNORE_CASE)
    private val FLOW_EDGE = Regex("""^(.+?)\s*(?:--+\s*\|([^|]+)\|\s*-->|-->\|([^|]+)\||-\.->|==>|--\s+([^->]+?)\s+-->|-->|---)\s*(.+)$""")
    private val NODE_TOKEN = Regex("""^([A-Za-z0-9_.-]+)(?:\[\s*"?([^"\]]+?)"?\s*\]|\(\(\s*"?([^")]+?)"?\s*\)\)|\(\s*"?([^")]+?)"?\s*\)|\{\s*"?([^"}]+?)"?\s*\})?$""")
    private val SEQ_STEP = Regex("""^([A-Za-z0-9_.\-\s]+?)\s*(-->>|->>|-->|->)\s*([A-Za-z0-9_.\-\s]+?)\s*:\s*(.+)$""")

    fun parse(source: String): MermaidDiagram? {
        val lines = source.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("%%") }
        if (lines.isEmpty()) return null
        val first = lines.first()
        FLOW_HEADER.find(first)?.let { hm ->
            val dir = hm.groupValues[1].uppercase()
            val horizontal = dir == "LR" || dir == "RL"
            val labels = LinkedHashMap<String, FlowNode>()
            val edges = ArrayList<FlowEdge>()
            fun resolve(raw: String): FlowNode? {
                val cleaned = raw.trim().removeSuffix(";")
                val m = NODE_TOKEN.matchEntire(cleaned) ?: return null
                val id = m.groupValues[1]
                val explicit = (2..5).firstNotNullOfOrNull { idx -> m.groupValues[idx].takeIf { it.isNotEmpty() } }
                val decision = m.groupValues[5].isNotEmpty()
                val existing = labels[id]
                val node = when {
                    explicit != null -> FlowNode(id, explicit, decision)
                    existing != null -> existing
                    else -> FlowNode(id, id, false)
                }
                labels[id] = node
                return node
            }
            for (line in lines.drop(1)) {
                if (line.startsWith("subgraph", ignoreCase = true) || line.equals("end", ignoreCase = true) ||
                    line.startsWith("style ", ignoreCase = true) || line.startsWith("classDef ", ignoreCase = true) ||
                    line.startsWith("class ", ignoreCase = true) || line.startsWith("linkStyle ", ignoreCase = true)
                ) continue
                val em = FLOW_EDGE.matchEntire(line)
                if (em != null) {
                    val left = resolve(em.groupValues[1]) ?: continue
                    val right = resolve(em.groupValues[5]) ?: continue
                    val edgeLabel = listOf(em.groupValues[2], em.groupValues[3], em.groupValues[4])
                        .firstOrNull { it.isNotBlank() }?.trim()
                    edges += FlowEdge(left, right, edgeLabel)
                } else {
                    resolve(line)
                }
            }
            if (edges.isEmpty() && labels.isEmpty()) return null
            // Refresh edge endpoints with any later explicit labels.
            val refined = edges.map { e ->
                e.copy(from = labels[e.from.id] ?: e.from, to = labels[e.to.id] ?: e.to)
            }
            val connected = refined.flatMapTo(HashSet()) { listOf(it.from.id, it.to.id) }
            val standalone = labels.values.filter { it.id !in connected }
            return MermaidDiagram.Flow(horizontal, refined, standalone)
        }
        if (first.startsWith("sequenceDiagram", ignoreCase = true)) {
            val participants = LinkedHashSet<String>()
            val steps = ArrayList<SequenceStep>()
            for (line in lines.drop(1)) {
                if (line.startsWith("participant ", ignoreCase = true) || line.startsWith("actor ", ignoreCase = true)) {
                    val name = line.substringAfter(' ').substringBefore(" as ").trim()
                    if (name.isNotEmpty()) participants += name
                    continue
                }
                val sm = SEQ_STEP.matchEntire(line) ?: continue
                val from = sm.groupValues[1].trim()
                val arrow = sm.groupValues[2]
                val to = sm.groupValues[3].trim()
                val msg = sm.groupValues[4].trim()
                participants += from
                participants += to
                steps += SequenceStep(from, to, msg, dashed = arrow.startsWith("--"))
            }
            if (steps.isEmpty()) return null
            return MermaidDiagram.Sequence(participants.toList(), steps)
        }
        return null
    }
}

@Composable
internal fun MermaidBlockView(code: String, modifier: Modifier = Modifier) {
    val diagram = remember(code) { MermaidParser.parse(code) }
    if (diagram == null) {
        CodeBlockView(code = code, language = "mermaid", modifier = modifier)
        return
    }
    var showSource by rememberSaveable(code.hashCode()) { mutableStateOf(false) }
    val dev = LocalDevColors.current
    val copyLabel = LocalCodeCopyLabel.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(SquircleShape(10.dp))
            .background(dev.codeBackground),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("mermaid", style = DevType.label, color = dev.gutter, modifier = Modifier.weight(1f))
            Text(
                if (showSource) "Preview" else "Code",
                style = DevType.label,
                fontWeight = FontWeight.Medium,
                color = COUITheme.colorScheme.primary,
                modifier = Modifier
                    .clip(SquircleShape(6.dp))
                    .clickable(role = Role.Button) { showSource = !showSource }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
            if (copyLabel != null) CopyButton(code, copyLabel)
        }
        if (showSource) {
            CodeBlockView(code = code, language = null, copyable = false, modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp))
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
            ) {
                when (diagram) {
                    is MermaidDiagram.Flow -> FlowDiagramContent(diagram)
                    is MermaidDiagram.Sequence -> SequenceDiagramContent(diagram)
                }
            }
        }
    }
}

@Composable
private fun FlowDiagramContent(flow: MermaidDiagram.Flow) {
    val muted = COUITheme.colorScheme.onSurfaceVariantSummary
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        flow.edges.forEach { edge ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowNodeChip(edge.from)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    edge.label?.let {
                        Text(it, style = DevType.label, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
                    }
                    Text("──▶", style = DevType.label, color = COUITheme.colorScheme.primary)
                }
                FlowNodeChip(edge.to)
            }
        }
        if (flow.standalone.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                flow.standalone.forEach { FlowNodeChip(it) }
            }
        }
    }
}

@Composable
private fun FlowNodeChip(node: FlowNode) {
    val accent = COUITheme.colorScheme.primary
    val shape = SquircleShape(if (node.decision) 14.dp else 8.dp)
    val fill = if (node.decision) accent.copy(alpha = 0.12f) else COUITheme.colorScheme.surfaceContainer
    val stroke = if (node.decision) accent.copy(alpha = 0.55f) else COUITheme.colorScheme.dividerLine
    Box(
        Modifier
            .widthIn(min = 56.dp, max = 200.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, stroke, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            node.label,
            style = COUITheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = COUITheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SequenceDiagramContent(seq: MermaidDiagram.Sequence) {
    val accent = COUITheme.colorScheme.primary
    val muted = COUITheme.colorScheme.onSurfaceVariantSummary
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        seq.steps.forEachIndexed { idx, step ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${idx + 1}.", style = DevType.label, color = muted)
                FlowNodeChip(FlowNode(step.from, step.from))
                Text(if (step.dashed) "╌╌▶" else "──▶", style = DevType.label, color = accent)
                FlowNodeChip(FlowNode(step.to, step.to))
                Spacer(Modifier.width(4.dp))
                Text(
                    step.message,
                    style = COUITheme.textStyles.footnote1,
                    color = COUITheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp),
                )
            }
        }
    }
}
