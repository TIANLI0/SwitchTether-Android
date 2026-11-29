package io.github.tianli0.switchtether.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.CapsuleOutlineShape
import io.github.suqi8.coui.kmp.basic.GradientStrokeStyle
import io.github.suqi8.coui.kmp.basic.MaterialStrokeParams
import io.github.suqi8.coui.kmp.basic.SpotLightDefaults
import io.github.suqi8.coui.kmp.basic.couiGlassSurface
import io.github.suqi8.coui.kmp.basic.couiTouchMotion
import io.github.suqi8.coui.kmp.basic.materialShadowEdge
import io.github.suqi8.coui.kmp.blur.BlendColorEntry
import io.github.suqi8.coui.kmp.blur.BlurBlendMode
import io.github.suqi8.coui.kmp.squircle.isSquircleEnabled
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.tianli0.coui17.patterns.LocalGlassBackdrop
import io.github.tianli0.coui17.patterns.floatingHalo

/**
 * A 36dp COUI-Kit floating pill over the conversation (e.g. "back to latest" / "N new messages"):
 * readability-boosted ColorOS 17 frosted capsule (`CouiTopAppBarButtonDefaults.material` +
 * `TYPE_FRAMEWORK_CAPSULE_1` luminous rim + `floatingHalo` shadow), paired with COUI's touch
 * motion — it gives under the finger and the press spotlight follows it.
 */
@Composable
fun GlassCapsule(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val squircle = isSquircleEnabled()
    val shape = remember(squircle) { CapsuleOutlineShape(squircleEnabled = squircle) }
    val dark = COUITheme.colorScheme.background.luminance() < 0.5f
    val fallbackFill = if (dark) Color(0xFF333333) else Color.White
    val fallbackRim = if (dark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.08f)
    val blendLayers = remember(dark) {
        if (dark) {
            listOf(
                BlendColorEntry(Color(0x80666666), BlurBlendMode.Overlay),
                BlendColorEntry(Color(0xE02B2B2E), BlurBlendMode.Luminosity),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xA3666666), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0xE0FFFFFF), BlurBlendMode.Luminosity),
            )
        }
    }
    val surface = Modifier
        .couiGlassSurface(
            backdrop = LocalGlassBackdrop.current,
            shape = shape,
            containerColor = fallbackFill,
            fallback = Modifier.clip(shape).background(fallbackFill),
            blurRadius = 20f,
            blendColors = blendLayers,
        )
        .clip(shape)
        .materialShadowEdge(
            stroke = MaterialStrokeParams.frameworkCapsule1(dark),
            fallback = Modifier.border(0.5.dp, fallbackRim, shape),
            edgeStyle = GradientStrokeStyle.EDGE_STYLE_0,
        )
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = 36.dp)
            .floatingHalo(shape)
            .couiTouchMotion(
                surface = surface,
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
