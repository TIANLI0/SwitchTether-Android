package io.github.tianli0.switchtether.ui.sessions

import io.github.tianli0.switchtether.remote.protocol.FsEntry
import io.github.tianli0.switchtether.remote.protocol.SearchHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileMentionTest {
    @Test
    fun detectsHashAnywhereAndAtMidMessage() {
        val hash = fileMentionToken("inspect #src/main", allowLeadingAt = false)
        assertEquals(FileMentionToken('#', 8, "src/main"), hash)

        val midAt = fileMentionToken("please check @app/build.gradle", allowLeadingAt = false)
        assertEquals(FileMentionToken('@', 13, "app/build.gradle"), midAt)

        // Leading @ yields to agent delegation unless allowLeadingAt is true.
        assertNull(fileMentionToken("@codex", allowLeadingAt = false))

        // Leading @ works for files when allowLeadingAt is true (and query is non-empty).
        assertEquals(FileMentionToken('@', 0, "README"), fileMentionToken("@README", allowLeadingAt = true))
        assertNull(fileMentionToken("@", allowLeadingAt = true))

        // Email address in the middle of a word does not trigger.
        assertNull(fileMentionToken("user@example.com", allowLeadingAt = true))
    }

    @Test
    fun relativePathsNormalizeWindowsAndPosixSeparators() {
        assertEquals("src/App.kt", relativeToCwd("D:\\repo\\src\\App.kt", "D:\\repo"))
        assertEquals("src/App.kt", relativeToCwd("/home/u/repo/src/App.kt", "/home/u/repo/"))
        assertEquals("src", fileMentionFolder("src/App.kt"))
        assertEquals("", fileMentionFolder("README.md"))
    }

    @Test
    fun applyReplacesTokenAndBackticksSpaces() {
        val token = fileMentionToken("read #my", allowLeadingAt = false)!!
        val plain = FileMentionSuggestion("Main.kt", "src/Main.kt", "/repo/src/Main.kt", isDir = false)
        val spaced = FileMentionSuggestion("my file.md", "docs/my file.md", "/repo/docs/my file.md", isDir = false)
        assertEquals("read src/Main.kt ", applyFileMention("read #my", token, plain))
        assertEquals("read `docs/my file.md` ", applyFileMention("read #my", token, spaced))
    }

    @Test
    fun convertsSearchHitsAndListings() {
        val hits = searchHitsToFileMentions(
            listOf(SearchHit(path = "/repo/app/App.kt", name = "App.kt", line = null, snippet = null)),
            cwd = "/repo",
        )
        assertEquals(listOf(FileMentionSuggestion("App.kt", "app/App.kt", "/repo/app/App.kt", isDir = false)), hits)

        val listing = listingToFileMentions(
            listOf(
                FsEntry(name = "README.md", path = "/repo/README.md", kind = "file"),
                FsEntry(name = "src", path = "/repo/src", kind = "dir"),
                FsEntry(name = ".env", path = "/repo/.env", kind = "file", hidden = true, sensitive = true),
            ),
            cwd = "/repo",
        )
        assertEquals(listOf("src", "README.md"), listing.map { it.relativePath })
        assertEquals(listOf(true, false), listing.map { it.isDir })
    }
}
