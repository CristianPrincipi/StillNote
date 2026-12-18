package app.stillnote.ui.newtask

import app.stillnote.data.ProjectGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectStepTest {
    private val groups = ProjectGroups(listOf("Primario", "Secondario"), mapOf("atlas" to "Primario"))

    @Test
    fun `opens on the chosen project's group, and on the groups without a project`() {
        assertEquals("Primario", ProjectStep.Auto.shownGroup("Atlas", groups))
        assertEquals("Secondario", ProjectStep.Auto.shownGroup("Unknown", groups))
        assertNull(ProjectStep.Auto.shownGroup(null, groups))
    }

    @Test
    fun `goes where the user taps, back to the groups or into one`() {
        assertNull(ProjectStep.Groups.shownGroup("Atlas", groups))
        assertEquals("Secondario", ProjectStep.Group("Secondario").shownGroup("Atlas", groups))
        assertNull(ProjectStep.Group("Gone").shownGroup(null, groups))
    }
}
