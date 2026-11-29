package io.github.tianli0.switchtether.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.SpotLightDefaults
import io.github.suqi8.coui.kmp.basic.couiTouchMotion
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.floatingHalo
import io.github.tianli0.coui17.patterns.pageContainerColor

/**
 * A 36dp floating pill over the conversation (e.g. "back to latest" / "N new messages"): opaque
 * elevated COUI surface with a crisp hairline rim and soft floating shadow so it stays clearly
 * legible over scrolling text and code blocks, paired with COUI's touch motion — it gives under
 * the finger and the press spotlight follows it.
 */
@Composable
fun GlassCapsule(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(50)
    val scheme = COUITheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val fill = if (dark) {
        Color(0xFF2C2C2E)
    } else {
        scheme.surfaceContainer.compositeOver(pageContainerColor().compositeOver(scheme.background))
    }
    val rim = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = 36.dp)
            .floatingHalo(shape)
            .couiTouchMotion(
                surface = Modifier.clip(shape).background(fill).border(0.5.dp, rim, shape),
                enabled = enabled,
                shape = shape,
                lightParams = SpotLightDefaults.capsuleParams2(dark),
                // The capsule takes the drag, gives under the finger and springs back, as a COUI
                // button does. Handing the drag on as well let the conversation scroll at the same
                // time, which cut the spring short: the bounce stuttered.
                consumeDrag = true,
            )
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
