package io.github.tianli0.switchtether.ui.icons

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Duotone
import com.adamglin.phosphoricons.duotone.ArrowsLeftRight
import com.adamglin.phosphoricons.duotone.Bell
import com.adamglin.phosphoricons.duotone.ChartBar
import com.adamglin.phosphoricons.duotone.ChatsCircle
import com.adamglin.phosphoricons.duotone.Clock
import com.adamglin.phosphoricons.duotone.Database
import com.adamglin.phosphoricons.duotone.Folder
import com.adamglin.phosphoricons.duotone.GitBranch
import com.adamglin.phosphoricons.duotone.Globe
import com.adamglin.phosphoricons.duotone.Info
import com.adamglin.phosphoricons.duotone.Notepad
import com.adamglin.phosphoricons.duotone.Plugs
import com.adamglin.phosphoricons.duotone.PlugsConnected
import com.adamglin.phosphoricons.duotone.PuzzlePiece
import com.adamglin.phosphoricons.duotone.ShieldCheck
import com.adamglin.phosphoricons.duotone.SlidersHorizontal
import com.adamglin.phosphoricons.duotone.Sun
import com.adamglin.phosphoricons.duotone.TerminalWindow
import com.adamglin.phosphoricons.duotone.Translate
import com.adamglin.phosphoricons.duotone.TrayArrowDown
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.tianli0.switchtether.ui.theme.LocalDevColors

/** Entry points that keep their category glyph and color across pages. */
enum class RowCategory(internal val vector: () -> ImageVector, private val palette: CategoryColor) {
    Providers({ PhosphorIcons.Duotone.ArrowsLeftRight }, CategoryColor.Blue),
    Usage({ PhosphorIcons.Duotone.ChartBar }, CategoryColor.Green),
    Mcp({ PhosphorIcons.Duotone.Plugs }, CategoryColor.Violet),
    Skills({ PhosphorIcons.Duotone.PuzzlePiece }, CategoryColor.Green),
    Prompts({ PhosphorIcons.Duotone.Notepad }, CategoryColor.Orange),
    Terminal({ PhosphorIcons.Duotone.TerminalWindow }, CategoryColor.Blue),
    Ports({ PhosphorIcons.Duotone.PlugsConnected }, CategoryColor.Violet),
    Git({ PhosphorIcons.Duotone.GitBranch }, CategoryColor.Green),
    Folder({ PhosphorIcons.Duotone.Folder }, CategoryColor.Yellow),
    Web({ PhosphorIcons.Duotone.Globe }, CategoryColor.Blue),
    Sessions({ PhosphorIcons.Duotone.ChatsCircle }, CategoryColor.Blue),
    Time({ PhosphorIcons.Duotone.Clock }, CategoryColor.Violet),
    About({ PhosphorIcons.Duotone.Info }, CategoryColor.Blue),
    Manage({ PhosphorIcons.Duotone.SlidersHorizontal }, CategoryColor.Violet),
    Appearance({ PhosphorIcons.Duotone.Sun }, CategoryColor.Yellow),
    Language({ PhosphorIcons.Duotone.Translate }, CategoryColor.Green),
    Notifications({ PhosphorIcons.Duotone.Bell }, CategoryColor.Blue),
    Downloads({ PhosphorIcons.Duotone.TrayArrowDown }, CategoryColor.Blue),
    Storage({ PhosphorIcons.Duotone.Database }, CategoryColor.Orange),
    Privacy({ PhosphorIcons.Duotone.ShieldCheck }, CategoryColor.Green),
    ;

    internal fun tint(dark: Boolean) = if (dark) palette.night else palette.day
}

/** Category artwork is decorative when paired with the row's title. */
@Composable
fun CategoryRowIcon(category: RowCategory, modifier: Modifier = Modifier) {
    Icon(
        imageVector = category.vector(),
        contentDescription = null,
        modifier = modifier.size(24.dp),
        tint = category.tint(LocalDevColors.current.isDark),
    )
}

private enum class CategoryColor(val day: Color, val night: Color) {
    Blue(Color(0xFF0080FF), Color(0xFF1A8CFF)),
    Green(Color(0xFF00BD13), Color(0xFF24B232)),
    Yellow(Color(0xFFFFB200), Color(0xFFE5A100)),
    Orange(Color(0xFFFF7700), Color(0xFFF08222)),
    Violet(Color(0xFF8457C9), Color(0xFFB693F1)),
}
