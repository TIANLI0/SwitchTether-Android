package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import io.github.tianli0.coui17.patterns.ExpandBody
import io.github.tianli0.switchtether.ui.files.trackLightboxOrigin
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.offset
import io.github.tianli0.coui17.patterns.ActionTone
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.coui17.patterns.SmallButton
import io.github.tianli0.switchtether.ui.icons.AppIcons
import io.github.suqi8.coui.kmp.squircle.SquircleShape

import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import kotlinx.serialization.json.contentOrNull
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.ExpandArrow
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.RadioButton
import io.github.suqi8.coui.kmp.basic.RotatingProgressIndicator
import io.github.tianli0.coui17.patterns.shimmer
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.CapStatus
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.remote.protocol.arr
import io.github.tianli0.switchtether.remote.protocol.bool
import io.github.tianli0.switchtether.remote.protocol.double
import io.github.tianli0.switchtether.remote.protocol.long
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.InjectedText
import io.github.tianli0.switchtether.remote.session.RenderItem
import io.github.tianli0.switchtether.ui.code.CodeBlockView
import io.github.tianli0.switchtether.ui.common.Formatters
import io.github.tianli0.switchtether.ui.common.capColor
import io.github.tianli0.switchtether.ui.common.capStatusLabel
import io.github.tianli0.switchtether.ui.common.resolutionLabel
import io.github.tianli0.switchtether.ui.common.shortClock
import io.github.tianli0.switchtether.ui.common.stepStatusLabel
import io.github.tianli0.coui17.patterns.AttentionCard
import io.github.tianli0.coui17.patterns.ChatBubble
import io.github.tianli0.coui17.patterns.CollapsibleRow
import io.github.tianli0.coui17.patterns.StatusPill
import io.github.tianli0.switchtether.ui.components.StepStatus
import io.github.tianli0.switchtether.ui.components.StepStatusIndicator
import io.github.tianli0.coui17.patterns.TimelineCard
import io.github.tianli0.switchtether.ui.diff.DiffView
import io.github.tianli0.switchtether.ui.markdown.MarkdownView
import io.github.tianli0.switchtether.ui.theme.DevType
import io.github.tianli0.switchtether.ui.theme.LocalDevColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// ---------------------------------------------------------------------------------------------
// Approvals & questions — controls are enabled unless the capability is BLOCKED/unknown.
// ---------------------------------------------------------------------------------------------

@Composable
private fun BlockedNote(status: CapStatus, reason: String?) {
    Text(
        stringResource(R.string.render_control_unavailable, capStatusLabel(status)) + (reason?.let { "\n$it" } ?: ""),
        style = COUITheme.textStyles.footnote2,
        color = capColor(status),
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun AttentionHeader(icon: ImageVector, title: String, ts: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.size(8.dp))
        Text(title, style = COUITheme.textStyles.footnote1, fontWeight = FontWeight.Medium, color = color, modifier = Modifier.weight(1f))
        SubtleMeta(shortClock(ts))
    }
}

@Composable
private fun ResolvedLine(text: String, decision: String? = null) {
    val dev = LocalDevColors.current
    val (icon, tint) = when (decision) {
        "deny", "abort" -> AppIcons.Close to dev.danger
        "cancel", "cancelled" -> AppIcons.Close to COUITheme.colorScheme.onSurfaceVariantSummary
        else -> AppIcons.Done to dev.ok
    }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(6.dp))
        Text(text, style = COUITheme.textStyles.footnote1, color = tint)
    }
}

/** The answer given to a question, shown on the resolved card (one line per chosen value). */
@Composable
private fun AnsweredValue(values: List<String>) {
    val dev = LocalDevColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(SquircleShape(12.dp))
            .background(COUITheme.colorScheme.primary.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("question-answer"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        values.forEach { v ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(AppIcons.Done, contentDescription = null, tint = dev.ok, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                Spacer(Modifier.size(8.dp))
                SelectionContainer {
                    Text(v, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
fun ApprovalRequest(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    val resolution = item.resolution?.data
    val resolved = d.bool("resolved") == true || resolution != null
    val accent = COUITheme.colorScheme.primary
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    AttentionCard(active = !resolved, color = accent, modifier = Modifier.animateContentSize(HeaderResize)) {
        AttentionHeader(AppIcons.Lock, stringResource(if (resolved) R.string.render_approval else R.string.render_approval_needed), item.event.ts, if (resolved) COUITheme.colorScheme.onSurfaceVariantSummary else accent)
        Text(d.str("title").orEmpty(), style = COUITheme.textStyles.body1, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurface, modifier = Modifier.padding(top = 10.dp))
        d.str("detail")?.takeIf { it.isNotBlank() }?.let { Text(it, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 2.dp)) }
        d.str("toolName")?.let { SubtleMeta(stringResource(R.string.render_tool, it), Modifier.padding(top = 4.dp)) }
        d.str("command")?.let { Spacer(Modifier.size(8.dp)); CodeBlockView(it, "bash", maxLines = if (resolved) 3 else Int.MAX_VALUE) }
        d.str("cwd")?.let { SubtleMeta(stringResource(R.string.render_cwd, it), Modifier.padding(top = 4.dp)) }
        val inputObj = d["input"].obj()
        val approvalFiles = remember(inputObj) {
            inputObj?.get("files")?.arr().orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
        }
        val grantRoot = inputObj?.str("grantRoot")?.takeIf { it.isNotBlank() }
        if (grantRoot != null) {
            SubtleMeta(stringResource(R.string.render_approval_grant_root, grantRoot), Modifier.padding(top = 4.dp))
        }
        if (approvalFiles.isNotEmpty()) {
            Spacer(Modifier.size(6.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(SquircleShape(10.dp))
                    .background(LocalDevColors.current.codeBackground)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                approvalFiles.take(8).forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Edit, contentDescription = null, tint = COUITheme.colorScheme.onSurfaceSecondary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(f, style = DevType.codeSmall, color = COUITheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    }
                }
            }
        } else if (!resolved && d.str("command") == null) {
            d["input"]?.takeIf { (it as? JsonObject)?.isNotEmpty() ?: (it.toString() != "{}") }?.let { inp ->
                Spacer(Modifier.size(8.dp))
                val toolName = d.str("toolName")
                val fields = remember(inp, toolName) {
                    io.github.tianli0.switchtether.remote.session.ToolView.inputFields(toolName, io.github.tianli0.switchtether.remote.session.ToolView.categoryOf(toolName), inp.obj())
                }
                if (fields.isNotEmpty()) ToolInputFields(fields, ctx) else CodeBlockView(remember(inp) { prettyJson(inp).take(PREVIEW_CHARS) }, "json")
            }
        }
        if (!resolved && d.str("command") != null && inputObj != null) {
            val extraKeys = inputObj.filterKeys { it !in setOf("command", "cwd", "reason", "files", "grantRoot") }
            if (extraKeys.isNotEmpty()) {
                val fields = remember(extraKeys) {
                    io.github.tianli0.switchtether.remote.session.ToolView.inputFields(d.str("toolName"), null, JsonObject(extraKeys))
                }
                if (fields.isNotEmpty()) {
                    Spacer(Modifier.size(6.dp))
                    ToolInputFields(fields, ctx)
                }
            }
        }
        androidx.compose.animation.AnimatedContent(
            targetState = resolved,
            transitionSpec = {
                androidx.compose.animation.ContentTransform(
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)),
                )
            },
            label = "approval-resolved",
        ) { isResolved ->
            if (isResolved) {
                val decision = d.str("decision") ?: resolution?.str("decision")
                ResolvedLine(resolutionLabel(decision, d.str("by") ?: resolution?.str("by")), decision)
            } else {
                Column {
                    val options = d["options"].arr().orEmpty().mapNotNull { it.obj() }
                    // Disabled while a decision is on its way: a second tap must not send a second decision.
                    val enabled = ctx.approve.usable && ctx.online && !ctx.requestBusy
                    // The agent presents its plan: Claude Code's three answers instead of allow / deny.
                    val approvePlan = ctx.onApprovePlan?.takeIf { isPlanExitApproval(d.str("toolName"), options.mapNotNull { it.str("id") }) }
                    // Compact, end-aligned actions (a card's buttons, not a page's): they wrap onto the next
                    // line when the desktop's labels are long.
                    val optionIds = options.mapNotNull { it.str("id") }
                    val optionLabels = options.associate { (it.str("id") ?: "") to decisionOptionLabel(it.str("id") ?: "", it.str("label")) }
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.fillMaxWidth().padding(top = 12.dp)
                            // Hardware keyboard, only while a button of this card has focus: Y / Ctrl+Enter
                            // allow, N denies; the same call as a tap (step-up and confirmation unchanged).
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val id = io.github.tianli0.switchtether.ui.keys.KeyShortcuts.approval(
                                    io.github.tianli0.switchtether.ui.keys.KeyChord.of(ev.nativeKeyEvent), optionIds, enabled, planCard = approvePlan != null,
                                ) ?: return@onPreviewKeyEvent false
                                ctx.onApprove(d.str("requestId").orEmpty(), id, optionLabels[id] ?: id)
                                true
                            },
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (approvePlan != null) {
                            val rid = d.str("requestId").orEmpty()
                            val keep = stringResource(R.string.plan_keep_planning)
                            val review = stringResource(R.string.plan_approve_review)
                            val auto = stringResource(R.string.plan_approve_auto)
                            if (options.any { it.str("id") == "deny" }) {
                                SmallButton(keep, { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); ctx.onApprove(rid, "deny", keep) }, enabled = enabled, modifier = Modifier.testTag("plan-keep"))
                            }
                            SmallButton(review, { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); approvePlan(rid, "default", review) }, enabled = enabled, modifier = Modifier.testTag("plan-approve-review"))
                            SmallButton(auto, { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); approvePlan(rid, "acceptEdits", auto) }, enabled = enabled, tone = ActionTone.Primary, modifier = Modifier.testTag("plan-approve-auto"))
                        } else options.forEach { o ->
                            val id = o.str("id") ?: return@forEach
                            val label = decisionOptionLabel(id, o.str("label"))
                            val primary = id == "allow"
                            SmallButton(
                                text = label,
                                onClick = {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    ctx.onApprove(d.str("requestId").orEmpty(), id, label)
                                },
                                enabled = enabled,
                                tone = when {
                                    primary -> ActionTone.Primary
                                    id == "deny" || id == "abort" -> ActionTone.Danger
                                    else -> ActionTone.Default
                                },
                            )
                        }
                    }
                    if (!ctx.approve.usable) BlockedNote(ctx.approve, ctx.capabilityReason)
                }
            }
        }
    }
}

/** Tool name of the approval with which Claude Code presents its plan and asks to leave plan mode. */
const val EXIT_PLAN_MODE_TOOL = "ExitPlanMode"

/** The plan choices replace allow / deny only for that tool, and only if the request can be allowed. */
fun isPlanExitApproval(toolName: String?, optionIds: List<String>): Boolean =
    toolName == EXIT_PLAN_MODE_TOOL && "allow" in optionIds

/** Question id of an MCP elicitation that only asks for a confirmation (URL, or no form). */
const val ELICITATION_CONFIRM_ID = "__confirm__"

/** A `question` that is an MCP elicitation: the desktop adds `elicitationMode` and `serverName` (possibly null). */
fun isElicitation(data: JsonObject): Boolean = "elicitationMode" in data || "serverName" in data

/** A question's text without the URL the desktop appended to it (the card shows the URL with its own action). */
fun questionText(text: String, url: String?): String =
    if (url.isNullOrEmpty()) text else text.replace("\n$url", "").let { if (it.trim() == url) "" else it }.trimEnd()

/** Localized label for the protocol's decision ids; unknown ids keep the desktop's label. */
@Composable
fun decisionOptionLabel(id: String, serverLabel: String?): String = when (id) {
    "allow" -> stringResource(R.string.option_allow)
    "allow_session" -> stringResource(R.string.option_allow_session)
    "deny" -> stringResource(R.string.option_deny)
    "abort" -> stringResource(R.string.option_abort)
    else -> serverLabel ?: id
}

@Composable
fun ApprovalResolved(item: RenderItem) {
    val d = item.event.data
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        SubtleMeta(resolutionLabel(d.str("decision"), d.str("by")), align = TextAlign.Center)
    }
}

@Composable
private fun QuestionOption(title: String, summary: String?, selected: Boolean, multi: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val fill by androidx.compose.animation.animateColorAsState(
        if (selected) COUITheme.colorScheme.surfaceContainerHigh
        else COUITheme.colorScheme.surfaceVariant,
        label = "question-selection",
    )
    val modifier = Modifier.fillMaxWidth().clip(SquircleShape(12.dp)).background(fill)
    val inset = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    if (multi) {
        io.github.suqi8.coui.kmp.preference.CheckboxPreference(
            title = title, summary = summary, checked = selected, enabled = enabled,
            onCheckedChange = { onClick() }, modifier = modifier, insideMargin = inset,
        )
    } else {
        io.github.suqi8.coui.kmp.preference.RadioButtonPreference(
            title = title, summary = summary, selected = selected, enabled = enabled,
            onClick = onClick, modifier = modifier, insideMargin = inset,
        )
    }
}

@Composable
fun Question(item: RenderItem, ctx: RenderContext) {
    val d = item.event.data
    val resolution = item.resolution?.data
    val resolved = d.bool("resolved") == true || resolution != null
    val questions = d["questions"].arr().orEmpty().mapNotNull { it.obj() }
    val cancellable = d.bool("cancellable") ?: true
    // Saveable (per list item and page): a half-written answer survives scrolling away to re-read
    // the context, opening a sub-agent page and coming back, and rotation.
    // question key -> selected labels
    val selections = rememberSaveable(item.key, saver = stateMapSaver()) { mutableStateMapOf<String, Set<String>>() }
    // question key -> free-text / "other" input
    val freeTexts = rememberSaveable(item.key, saver = stateMapSaver()) { mutableStateMapOf<String, String>() }
    val otherChosen = rememberSaveable(item.key, saver = stateMapSaver()) { mutableStateMapOf<String, Boolean>() }
    val enabled = !resolved && ctx.answer.usable && ctx.online && !ctx.requestBusy
    val accent = COUITheme.colorScheme.primary
    // An MCP server asking through the agent (PROTOCOL.md "MCP elicitations"): who asks, what it
    // says, the page it wants opened, and decline next to cancel.
    val elicitation = isElicitation(d)
    val serverName = d.str("serverName")?.takeIf { it.isNotBlank() }
    val url = d.str("url")?.trim()?.takeIf { it.isNotEmpty() }
    // Claude Code's message is already the text of the (first) question; Codex sends it only there.
    val leadMessage = d.str("message")?.trim()?.takeIf { m -> m.isNotEmpty() && questions.none { it.str("question").orEmpty().contains(m) } }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    AttentionCard(active = !resolved, color = accent, modifier = Modifier.animateContentSize(HeaderResize)) {
        val questionLabel = when {
            resolved -> R.string.render_question
            d.bool("isBlocking") == false -> R.string.render_codex_optional
            else -> R.string.render_question_needed
        }
        AttentionHeader(AppIcons.Question, stringResource(questionLabel), item.event.ts, if (resolved) COUITheme.colorScheme.onSurfaceVariantSummary else accent)
        d.long("autoResolutionMs")?.takeIf { !resolved && it > 0 }?.let { ms ->
            SubtleMeta(stringResource(R.string.render_codex_auto_resolve, (ms - 1) / 1000 + 1), Modifier.padding(top = 8.dp))
        }
        if (elicitation && serverName != null) SubtleMeta(stringResource(R.string.render_elicitation_server, serverName), Modifier.padding(top = 8.dp))
        leadMessage?.let { Text(it, style = COUITheme.textStyles.body2, color = COUITheme.colorScheme.onSurface, modifier = Modifier.padding(top = 6.dp)) }
        questions.forEach { q ->
            val key = q.str("id") ?: q.str("question") ?: ""
            val multi = q.bool("multiSelect") == true
            // A confirmation (URL elicitation, or one without a form): nothing to pick or type,
            // the desktop ignores its answer. Submit is "Accept".
            val confirm = key == ELICITATION_CONFIRM_ID
            val opts = if (confirm) emptyList() else q["options"].arr().orEmpty().mapNotNull { it.obj() }
            val allowOther = !confirm && (q.bool("allowOther") == true || opts.isEmpty())
            val isSecret = q.bool("isSecret") == true
            // The server name is said once above, not again over every field.
            q.str("header")?.takeIf { !(elicitation && it == serverName) }?.let { SubtleMeta(it, Modifier.padding(top = 10.dp)) }
            questionText(q.str("question").orEmpty(), url).takeIf { it.isNotBlank() || url == null }?.let {
                Text(it, style = COUITheme.textStyles.body1, fontWeight = FontWeight.Medium, color = COUITheme.colorScheme.onSurface, modifier = Modifier.padding(top = 4.dp))
            }
            if (resolved) {
                // What was answered: from the desktop (`data.answers`), else what this phone just sent.
                val fromDesktop = (d["answers"].obj() ?: resolution?.get("answers").obj())?.let { a ->
                    (a[key] ?: q.str("question")?.let { a[it] })?.let { v ->
                        v.arr()?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: listOfNotNull((v as? JsonPrimitive)?.contentOrNull)
                    }
                }
                val local = (selections[key].orEmpty().toList() + listOfNotNull(freeTexts[key]?.trim()?.takeIf { it.isNotEmpty() }))
                    .map { if (isSecret) "••••••" else it }
                val shown = fromDesktop?.takeIf { it.isNotEmpty() } ?: local.takeIf { it.isNotEmpty() }
                // Option values map back to their labels.
                val labels = shown?.map { v -> opts.firstOrNull { it.str("value") == v }?.str("label") ?: v }
                if (labels != null) AnsweredValue(labels)
            }
            if (!resolved) Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                opts.forEach { o ->
                    val label = o.str("label").orEmpty()
                    val sel = selections[key].orEmpty()
                    val selected = label in sel && (multi || otherChosen[key] != true)
                    QuestionOption(label, o.str("description"), selected, multi, enabled) {
                        if (multi) selections[key] = if (selected) sel - label else sel + label
                        else {
                            otherChosen[key] = false
                            selections[key] = setOf(label)
                        }
                    }
                }
                if (allowOther && opts.isNotEmpty() && !resolved) {
                    val isOther = otherChosen[key] == true
                    QuestionOption(stringResource(R.string.render_question_other), null, isOther, multi, enabled) {
                        otherChosen[key] = if (multi) !isOther else true
                        if (!multi) selections[key] = emptySet()
                    }
                }
            }
            if (!confirm && (opts.isEmpty() || otherChosen[key] == true) && !resolved) {
                val ft = freeTexts[key].orEmpty()
                val kbType = when (q.str("schemaType")) {
                    "integer" -> androidx.compose.ui.text.input.KeyboardType.Number
                    "number" -> androidx.compose.ui.text.input.KeyboardType.Decimal
                    else -> androidx.compose.ui.text.input.KeyboardType.Text
                }
                io.github.tianli0.coui17.patterns.TextInput(
                    value = ft,
                    onValueChange = { freeTexts[key] = it },
                    enabled = enabled,
                    singleLine = isSecret,
                    showPasswordToggle = isSecret,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = kbType),
                    label = stringResource(R.string.render_question_input_hint),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
        // The page the server wants opened (sign-in, consent): through the app's link confirmation.
        if (url != null) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SelectionContainer(Modifier.weight(1f)) {
                    Text(url, style = COUITheme.textStyles.footnote1, color = accent, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                if (!resolved) {
                    Spacer(Modifier.size(8.dp))
                    SmallButton(
                        text = stringResource(R.string.render_elicitation_open),
                        onClick = { ctx.onLink(url) },
                        modifier = Modifier.testTag("elicitation-open"),
                    )
                }
            }
        }
        if (resolved) {
            val dec = d.str("decision") ?: resolution?.str("decision")
            val by = d.str("by") ?: resolution?.str("by")
            val label = if (dec != null || by != null) resolutionLabel(dec, by) else stringResource(R.string.render_answered)
            ResolvedLine(label, dec)
        } else {
            val complete = questions.all { q ->
                val key = q.str("id") ?: q.str("question") ?: ""
                if (key == ELICITATION_CONFIRM_ID) return@all true
                val opts = q["options"].arr().orEmpty()
                val selOk = selections[key].orEmpty().isNotEmpty()
                val freeOk = (opts.isEmpty() || otherChosen[key] == true) && freeTexts[key].orEmpty().isNotBlank()
                q.bool("required") == false || if (otherChosen[key] == true || opts.isEmpty()) freeOk else selOk
            }
            val onlyConfirm = questions.isNotEmpty() && questions.all { it.str("id") == ELICITATION_CONFIRM_ID }
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (cancellable) {
                    SmallButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { ctx.onAnswerAction(d.str("requestId").orEmpty(), null, "cancel") },
                        enabled = enabled,
                        tone = if (elicitation) ActionTone.Default else ActionTone.Danger,
                        modifier = Modifier.testTag("question-cancel"),
                    )
                }
                // MCP's three answers: accept, decline (the user says no), cancel (dismissed).
                if (elicitation) {
                    SmallButton(
                        text = stringResource(R.string.render_elicitation_decline),
                        onClick = { ctx.onAnswerAction(d.str("requestId").orEmpty(), null, "decline") },
                        enabled = enabled,
                        tone = ActionTone.Danger,
                        modifier = Modifier.testTag("question-decline"),
                    )
                }
                SmallButton(
                    text = stringResource(if (onlyConfirm) R.string.render_elicitation_accept else R.string.render_submit_answer),
                    tone = ActionTone.Primary,
                    modifier = Modifier.testTag("question-submit"),
                    onClick = {
                        val answers = buildJsonObject {
                            questions.forEach { q ->
                                val key = q.str("id") ?: q.str("question") ?: ""
                                if (key == ELICITATION_CONFIRM_ID) {
                                    // Ignored by the desktop; the desktop's own option label when it has one.
                                    put(key, q["options"].arr().orEmpty().firstNotNullOfOrNull { it.obj()?.str("label") } ?: "Accept")
                                    return@forEach
                                }
                                val opts = q["options"].arr().orEmpty()
                                val picked = selections[key].orEmpty().toMutableList()
                                if ((opts.isEmpty() || otherChosen[key] == true)) {
                                    val ft = freeTexts[key].orEmpty().trim()
                                    if (ft.isNotEmpty()) picked += ft
                                }
                                if (picked.isNotEmpty()) {
                                    val values = picked.map { label ->
                                        q["options"].arr().orEmpty().mapNotNull { it.obj() }.firstOrNull { it.str("label") == label }?.str("value") ?: label
                                    }
                                    if (ctx.agent == "codex" && q.bool("multiSelect") == true) put(key, JsonArray(values.map(::JsonPrimitive)))
                                    else put(key, values.joinToString(", "))
                                }
                            }
                        }
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        ctx.onAnswerAction(d.str("requestId").orEmpty(), answers, "submit")
                    },
                    enabled = enabled && complete,
                )
            }
            if (!ctx.answer.usable) BlockedNote(ctx.answer, ctx.capabilityReason)
        }
    }
}

