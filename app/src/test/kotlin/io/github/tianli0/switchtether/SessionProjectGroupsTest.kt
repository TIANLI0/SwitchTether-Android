package io.github.tianli0.switchtether

import io.github.tianli0.switchtether.domain.SessionNaming
import io.github.tianli0.switchtether.remote.protocol.SessionSummary
import io.github.tianli0.switchtether.ui.common.Loadable
import io.github.tianli0.switchtether.ui.sessions.NO_PROJECT
import io.github.tianli0.switchtether.ui.sessions.PROJECT_PREVIEW
import io.github.tianli0.switchtether.ui.sessions.SessionListRow
import io.github.tianli0.switchtether.ui.sessions.SessionScope
import io.github.tianli0.switchtether.ui.sessions.SessionsState
import io.github.tianli0.switchtether.ui.sessions.sessionListRows
import io.github.tianli0.switchtether.ui.sessions.sessionRowOrder
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The session list groups the history by project; conversations outside a workspace go under "no project". */
class SessionProjectGroupsTest {
    private fun past(id: String, cwd: String?, at: Long, title: String = "Task $id", project: String? = null) = SessionSummary(
        id = id, agent = "claude_code", nativeId = id, liveness = "ended", status = "ended", cwd = cwd, project = project, title = title, lastActiveAtMs = at,
    )

    private fun live(id: String, cwd: String, at: Long) = SessionSummary(
        id = id, agent = "claude_code", nativeId = id, liveness = "live", status = "busy", cwd = cwd, title = "Live $id", lastActiveAtMs = at,
    )

    @Test
    fun nonProjectDirsMatchTheDesktopFixture() {
        val dir = System.getProperty("switchtether.fixtures") ?: "../protocol/fixtures"
        val f = File(dir, "non_project_dirs.json")
        assertTrue("fixture missing: ${f.absolutePath}", f.isFile)
        val v = Json.parseToJsonElement(f.readText()).jsonObject
        v.getValue("nonProject").jsonArray.forEach {
            val cwd = it.jsonPrimitive.content
            assertTrue(cwd, SessionNaming.isNonProjectDir(cwd))
            assertNull(cwd, SessionNaming.projectName(past("x", cwd, 0)))
        }
        v.getValue("project").jsonArray.forEach {
            val cwd = it.jsonObject.getValue("cwd").jsonPrimitive.content
            assertFalse(cwd, SessionNaming.isNonProjectDir(cwd))
            assertEquals(cwd, it.jsonObject.getValue("project").jsonPrimitive.content, SessionNaming.projectName(past("x", cwd, 0)))
        }
    }

    @Test
    fun olderDesktopsFolderNameForATempDirIsNotAProject() {
        // Desktops before this change sent the folder name of any cwd as the project.
        assertNull(SessionNaming.projectName(past("t", "C:\\Users\\a\\AppData\\Local\\Temp\\tmp6Zp2pU", 0, project = "tmp6Zp2pU")))
        // No cwd at all (Antigravity without a workspace): the desktop's project, if any, stands.
        assertNull(SessionNaming.projectName(past("n", null, 0)))
    }

    @Test
    fun historyIsGroupedByProjectNewestFirstAndNoProjectLast() {
        val sessions = listOf(
            live("run", "D:\\dev\\app", 100),
            past("a1", "D:\\dev\\app", 10),
            past("d1", "D:\\dev\\docs", 50),
            past("h1", "C:\\Users\\me", 90),
            past("c1", "C:\\Users\\me\\Documents\\Codex\\2026-11-30\\idea", 80),
            past("a2", "D:\\dev\\app\\.claude\\worktrees\\fix", 20),
        )
        val rows = sessionListRows(sessions, SessionScope.ALL, emptySet())
        val shape = rows.map {
            when (it) {
                is SessionListRow.Section -> "#${it.section}"
                is SessionListRow.Project -> "@${it.project ?: "-"}:${it.count}"
                is SessionListRow.Session -> it.session.id
                else -> "?"
            }
        }
        assertEquals(listOf("#running", "run", "@docs:1", "d1", "@app:2", "a2", "a1", "@-:2", "h1", "c1"), shape)
        assertTrue(rows.filterIsInstance<SessionListRow.Session>().filter { it.session.id != "run" }.all { it.inProject })
        // Keyboard order follows the rows.
        assertEquals(listOf("run", "d1", "a2", "a1", "h1", "c1"), sessionRowOrder(sessions, SessionScope.ALL, emptySet()).map { it.first })
    }

    @Test
    fun aBigProjectShowsItsNewestConversationsUntilOpened() {
        val sessions = (1..PROJECT_PREVIEW + 2).map { past("s$it", "/home/me/app", it.toLong()) }
        val closed = sessionListRows(sessions, SessionScope.HISTORY, emptySet())
        assertEquals(PROJECT_PREVIEW, closed.count { it is SessionListRow.Session })
        val more = closed.last() as SessionListRow.More
        assertEquals(2, more.hidden)
        assertFalse(more.open)
        val open = sessionListRows(sessions, SessionScope.HISTORY, emptySet(), openProjects = setOf("app"))
        assertEquals(PROJECT_PREVIEW + 2, open.count { it is SessionListRow.Session })
        assertTrue((open.last() as SessionListRow.More).open)
    }

    @Test
    fun aProjectFilterListsThatProjectFlat() {
        val sessions = listOf(past("a", "/home/me/app", 2), past("t", "/tmp/x", 1))
        val st = SessionsState(items = Loadable.Ready(kotlinx.collections.immutable.persistentListOf(past("a", "/home/me/app", 2), past("t", "/tmp/x", 1))), project = NO_PROJECT)
        assertEquals(listOf("t"), st.visible.map { it.id })
        assertNull(st.serverProject)
        val rows = sessionListRows(st.visible, SessionScope.HISTORY, emptySet(), projectFilter = NO_PROJECT)
        assertTrue(rows.none { it is SessionListRow.Project })
        assertEquals("app", SessionsState(project = "app").serverProject)
    }

    @Test
    fun liveScopeIsNotGrouped() {
        val sessions = listOf(live("a", "/home/me/app", 2), live("b", "/tmp/x", 1))
        assertTrue(sessionListRows(sessions, SessionScope.LIVE, emptySet()).none { it is SessionListRow.Project })
    }
}
