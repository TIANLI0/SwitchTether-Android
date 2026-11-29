package io.github.tianli0.switchtether.ui

import io.github.tianli0.switchtether.ui.diff.DiffLine
import io.github.tianli0.switchtether.ui.diff.gutterNumber
import org.junit.Assert.assertEquals
import org.junit.Test

/** The diff's single line-number column: old number for removed lines, new number otherwise. */
class DiffGutterTest {
    @Test fun removedLinesShowTheirOldNumber() {
        assertEquals(12, gutterNumber(DiffLine(DiffLine.Type.DEL, "x", oldNumber = 12, newNumber = null)))
    }

    @Test fun addedAndContextLinesShowTheirNewNumber() {
        assertEquals(15, gutterNumber(DiffLine(DiffLine.Type.ADD, "x", oldNumber = null, newNumber = 15)))
        assertEquals(16, gutterNumber(DiffLine(DiffLine.Type.CONTEXT, "x", oldNumber = 13, newNumber = 16)))
    }

    @Test fun metaLinesHaveNone() {
        assertEquals(null, gutterNumber(DiffLine(DiffLine.Type.META, "\\ No newline at end of file", oldNumber = null, newNumber = null)))
    }
}
