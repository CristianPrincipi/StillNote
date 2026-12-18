package app.stillnote.data

import app.stillnote.data.local.RegistryRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProjectGroupsTest {
    private val groups = listOf("Primario", "Secondario")
    private val registry = listOf(
        RegistryRow("atlas", "Primario", "Active"),
        RegistryRow("convert", "Secondario", "Active"),
        RegistryRow("trading-bot", "Secondario", "Paused"),
        RegistryRow("steady", "Primario", "Paused"),
        RegistryRow("arch", "Secondario", "Archived"),
        RegistryRow("odd", "Elsewhere", "Active"),
    )

    private fun project(name: String) = Project(name, emptyList(), 0)

    @Test
    fun `puts projects group by group, paused ones last in each, and leaves archived ones out`() {
        val names = listOf("Trading-Bot", "Convert", "Arch", "Steady", "Atlas", "New one", "Odd")
        val grouped = groupProjects(names.map(::project), groups, registry)

        assertEquals(listOf("Atlas", "Steady", "Convert", "New one", "Odd", "Trading-Bot"), grouped.map { it.name })
        assertEquals(listOf("Primario", "Primario", "Secondario", "Secondario", "Secondario", "Secondario"), grouped.map { it.group })
        assertEquals(listOf("Steady", "Trading-Bot"), grouped.filter { it.paused }.map { it.name })
    }

    @Test
    fun `changes nothing without groups`() {
        val projects = listOf(project("Arch"), project("Atlas"))
        assertEquals(projects, groupProjects(projects, emptyList(), registry))
        assertFalse(projectGroups(emptyList(), registry).enabled)
    }

    @Test
    fun `sends a project the registry doesn't place to the last group`() {
        val known = projectGroups(groups, registry)
        assertEquals("Primario", known.of(" ATLAS"))
        assertEquals("Secondario", known.of("Made on the phone"))
        // A group that is no longer an option counts as none.
        assertEquals("Secondario", known.of("Odd"))
    }
}
