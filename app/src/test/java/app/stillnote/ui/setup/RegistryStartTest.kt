package app.stillnote.ui.setup

import app.stillnote.data.notion.Database
import app.stillnote.data.notion.PropertyMapping
import app.stillnote.data.notion.Registry
import org.junit.Assert.assertEquals
import org.junit.Test

class RegistryStartTest {
    private val mapping = PropertyMapping(title = "title", done = "chk", date = "dt", project = "prj")
    private val registry = Registry("reg", "Progetti", "grp", "st")

    @Test
    fun `keeps the saved registry`() {
        assertEquals(RegistryStart.Keep(registry), registryStart(Database("ds", "Tasks", mapping, registry)))
    }

    @Test
    fun `leaves off a registry turned off on purpose`() {
        assertEquals(RegistryStart.Off, registryStart(Database("ds", "Tasks", mapping, null, registryDecided = true)))
    }

    @Test
    fun `offers one to a database saved before registries existed, and to a new one`() {
        assertEquals(RegistryStart.Guess, registryStart(Database("ds", "Tasks", mapping)))
        assertEquals(RegistryStart.Guess, registryStart(null))
    }
}
