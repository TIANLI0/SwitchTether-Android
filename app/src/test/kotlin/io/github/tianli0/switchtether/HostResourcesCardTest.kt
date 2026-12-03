package io.github.tianli0.switchtether

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.switchtether.remote.protocol.GpuResource
import io.github.tianli0.switchtether.remote.protocol.SystemResources
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import io.github.tianli0.switchtether.ui.workspace.HostResourcesCard
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w320dp-h560dp-xhdpi")
class HostResourcesCardTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun fitsTheGpuModelAndMetricsOnANarrowCard() {
        val gpu = GpuResource(
            name = "NVIDIA GeForce RTX 5070 Ti Laptop GPU",
            utilizationPercent = 32f,
            memoryUsedBytes = 5L shl 30,
            memoryTotalBytes = 12L shl 30,
            temperatureC = 72,
        )
        rule.setContent {
            SwitchTetherTheme(ThemeMode.DARK) {
                Box(Modifier.width(210.dp)) {
                    HostResourcesCard(SystemResources(gpus = listOf(gpu)))
                }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("RTX 5070 Ti Laptop")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().hasVisualOverflow)
        rule.onNodeWithText("5/12 GB", substring = true).assertIsDisplayed()
    }
}
