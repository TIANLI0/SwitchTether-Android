package io.github.tianli0.switchtether

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.tianli0.switchtether.ui.files.lightboxMorph
import io.github.tianli0.switchtether.ui.sessions.RowToggleMotion
import io.github.tianli0.switchtether.ui.sessions.TimelineRow
import io.github.tianli0.switchtether.ui.sessions.toggleDiff
import io.github.tianli0.switchtether.ui.sessions.withGhosts
import org.junit.Assert.assertEquals
import org.junit.Test

/** Row toggle motion (RowMotion.kt) and the lightbox's open / close geometry. */
class TimelineMotionTest {
    private fun row(id: String): TimelineRow = TimelineRow.Steps(id, 2, running = false, failed = 0, expanded = false, latestTitle = null)
    private fun keys(rows: List<TimelineRow>) = rows.map { it.key.removePrefix("steps:") }

    @Test fun openingAGroupMarksOnlyItsNewRows() {
        val d = toggleDiff(listOf(row("a"), row("h"), row("z")), listOf(row("a"), row("h"), row("m1"), row("m2"), row("z")))
        assertEquals(setOf("steps:m1", "steps:m2"), d.entering)
        assertEquals(0, d.leaving.size)
    }

    @Test fun closedRowsStayUnderTheirHeaderWhileTheyFold() {
        val old = listOf(row("a"), row("h"), row("m1"), row("m2"), row("z"))
        val new = listOf(row("a"), row("h"), row("z"))
        val d = toggleDiff(old, new)
        assertEquals(listOf("steps:h", "steps:h"), d.leaving.map { it.first })
        val shown = withGhosts(new, d.leaving.map { (anchor, r) -> RowToggleMotion.Ghost(r, anchor) })
        assertEquals(listOf("a", "h", "m1", "m2", "z"), keys(shown))
    }

    @Test fun rowsClosedAtTheTopGoFirst() {
        val d = toggleDiff(listOf(row("x"), row("a")), listOf(row("a")))
        val shown = withGhosts(listOf(row("a")), d.leaving.map { (anchor, r) -> RowToggleMotion.Ghost(r, anchor) })
        assertEquals(listOf("x", "a"), keys(shown))
    }

    private fun near(expected: Float, actual: Float) = assertEquals(expected, actual, 0.01f)

    @Test fun lightboxStartsExactlyAsTheThumbnail() {
        // A 2:1 picture in a 1000x2000 lightbox (fit: 1000x500 at y=750), from a 100x100 thumbnail at (200, 300).
        val thumb = Rect(Offset(200f, 300f), Size(100f, 100f))
        val m = lightboxMorph(0f, Size(1000f, 2000f), Size(400f, 200f), thumb, 20f)
        // Cropped into the square: the picture is 200x100 wide, centred on the thumbnail.
        near(0.2f, m.scale)
        val left = 0f * m.scale + m.translation.x
        val top = 750f * m.scale + m.translation.y
        near(150f, left)
        near(300f, top)
        // The visible window is the thumbnail, with its corners.
        near(thumb.left, m.clip.left * m.scale + m.translation.x)
        near(thumb.top, m.clip.top * m.scale + m.translation.y)
        near(thumb.right, m.clip.right * m.scale + m.translation.x)
        near(thumb.bottom, m.clip.bottom * m.scale + m.translation.y)
        near(20f, m.radius * m.scale)
    }

    @Test fun lightboxEndsAsTheIdentity() {
        val m = lightboxMorph(1f, Size(1000f, 2000f), Size(400f, 200f), Rect(Offset(200f, 300f), Size(100f, 100f)), 20f)
        near(1f, m.scale)
        near(0f, m.translation.x)
        near(0f, m.translation.y)
        near(0f, m.radius)
        near(750f, m.clip.top)
        near(1250f, m.clip.bottom)
    }
}
