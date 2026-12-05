package io.github.tianli0.switchtether.ui.sessions.render

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.LinkButton
import io.github.tianli0.coui17.patterns.SmallButton
import io.github.tianli0.switchtether.R
import io.github.tianli0.switchtether.remote.protocol.arr
import io.github.tianli0.switchtether.remote.protocol.obj
import io.github.tianli0.switchtether.remote.protocol.str
import io.github.tianli0.switchtether.remote.session.CodexQuestionReply
import io.github.tianli0.switchtether.remote.session.RenderItem
import kotlinx.serialization.json.JsonPrimitive

@Composable
internal fun CodexAsyncQuestions(item: RenderItem, ctx: RenderContext) {
    val questions = item.event.data["questions"].arr().orEmpty().mapNotNull { it.obj() }
    val values = rememberSaveable(item.key, saver = stateMapSaver()) { mutableStateMapOf<String, String>() }
    val send = ctx.onAsyncReply?.takeIf { item.event.parentId == null && !item.event.streaming }
    questions.forEach { q ->
        val id = q.str("questionItemId") ?: return@forEach
        Text(q.str("title").orEmpty(), style = COUITheme.textStyles.body2)
        val confirmed = item.questionAnswers[id]
        if (confirmed != null) {
            Text(confirmed)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                q["options"].arr().orEmpty().forEach { option ->
                    val label = (option as? JsonPrimitive)?.takeIf { it.isString }?.content
                    if (label != null) {
                        if (send == null) Text(label) else LinkButton(label, { values[id] = label })
                    }
                }
            }
            if (send != null) {
                TextField(
                    value = values[id].orEmpty(),
                    onValueChange = { values[id] = it },
                    label = stringResource(R.string.render_question_input_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    if (send != null && questions.any { it.str("questionItemId") !in item.questionAnswers.keys }) {
        val frame = CodexQuestionReply.encode(questions, values - item.questionAnswers.keys)
        SmallButton(
            text = stringResource(R.string.render_submit_answer),
            enabled = frame != null && !ctx.requestBusy,
            onClick = { if (frame != null) send(frame) },
        )
    }
}
