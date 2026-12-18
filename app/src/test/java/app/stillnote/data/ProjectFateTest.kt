package app.stillnote.data

import app.stillnote.data.local.RegistryRow
import app.stillnote.ui.projects.archiveWarning
import app.stillnote.ui.projects.counts
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectFateTest {
    private val atlas = RegistryRow("atlas", "Primario", "Active", pageId = "p-atlas", archiveAs = "Archiviato")
    private val rows = listOf(atlas, RegistryRow("convert", "Secondario", "Active", pageId = "p-convert", archiveAs = "Archiviato"))

    @Test
    fun `a project made on the phone can be deleted only while it has no tasks`() {
        assertEquals(ProjectFate.Delete, ProjectFate.of(local = true, tasks = 0, hasStatus = true, rows = rows, row = null))
        assertEquals(ProjectFate.HasTasks, ProjectFate.of(local = true, tasks = 1, hasStatus = false, rows = emptyList(), row = null))
    }

    @Test
    fun `a Notion project is archived through its registry row`() {
        assertEquals(ProjectFate.Archive, ProjectFate.of(local = false, tasks = 3, hasStatus = true, rows = rows, row = atlas))
    }

    @Test
    fun `a Notion project that can't be archived says why`() {
        assertEquals(ProjectFate.NoRegistry, ProjectFate.of(local = false, tasks = 0, hasStatus = false, rows = rows, row = atlas))
        assertEquals(ProjectFate.NotInRegistry, ProjectFate.of(local = false, tasks = 0, hasStatus = true, rows = rows, row = null))
        // A copy from before version 5 has no page until the next pull.
        assertEquals(ProjectFate.NotInRegistry, ProjectFate.of(local = false, tasks = 0, hasStatus = true, rows = rows, row = atlas.copy(pageId = null)))
        val noOption = rows.map { it.copy(archiveAs = null) }
        assertEquals(ProjectFate.NoArchivedOption, ProjectFate.of(local = false, tasks = 0, hasStatus = true, rows = noOption, row = noOption[0]))
        assertEquals(ProjectFate.NoArchivedOption, ProjectFate.of(local = false, tasks = 0, hasStatus = true, rows = noOption, row = null))
    }

    @Test
    fun `the archive warning counts the open tasks and the undated ones`() {
        assertEquals("It stays in Notion, archived. Set it back to active there to see it again.", archiveWarning(0, 0))
        assertEquals("1 open task stays in Notion and still shows on Today and Calendar.", archiveWarning(1, 0))
        assertEquals("1 open task stays in Notion; it has no date and won't show anywhere.", archiveWarning(1, 1))
        assertEquals("2 open tasks stay in Notion; 1 has no date and won't show anywhere.", archiveWarning(2, 1))
        assertEquals("3 open tasks stay in Notion; 2 have no date and won't show anywhere.", archiveWarning(3, 2))
        assertEquals("4 open tasks stay in Notion and still show on Today and Calendar.", archiveWarning(4, 0))
        assertEquals("3 open tasks stay in Notion; they have no date and won't show anywhere.", archiveWarning(3, 3))
    }

    @Test
    fun `the counts name the group and a pause`() {
        val task = Task("t", "Ship it", date = null, priority = Priority.None, project = "Trading-Bot")
        assertEquals("1 open · 5 done · Secondario · paused", counts(Project("Trading-Bot", listOf(task), 5, group = "Secondario", paused = true)))
        assertEquals("0 open · 0 done", counts(Project("Ggggg", emptyList(), 0)))
    }
}
