package app.stillnote.data.notion

import app.stillnote.data.ProjectState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistryTest {
    private val registry = Registry("reg", "Progetti", group = "grp", status = "st")

    private fun page(properties: String) = RemotePage(
        id = "p",
        createdTime = 0,
        properties = (Json.parseToJsonElement(properties) as JsonObject).mapValues { it.value as JsonObject },
    )

    private val schema = Schema(
        "Progetti",
        listOf(
            SchemaProperty("title", "Name", "title"),
            SchemaProperty("dir", "Cartella", "rich_text"),
            SchemaProperty("st", "Stato", "select", listOf("Attivo", "In pausa", "Archiviato")),
            SchemaProperty("grp", "Gruppo", "select", listOf("Primario", "Secondario")),
        ),
    )

    @Test
    fun `reads a row's name, group and status, whatever the title property is called`() {
        val entry = registry.toEntry(
            page(
                """{
                "title": {"id": "title", "type": "title", "title": [{"plain_text": "Side"}, {"plain_text": "-Hustle "}]},
                "grp": {"id": "grp", "type": "select", "select": {"name": "Primario"}},
                "st": {"id": "st", "type": "select", "select": {"name": "In pausa"}}
            }"""
            )
        )
        assertEquals(RegistryEntry("Side-Hustle", "Primario", ProjectState.Paused, pageId = "p"), entry)
    }

    @Test
    fun `takes a row with no group or status as active and ungrouped, and skips one with no name`() {
        val bare = registry.toEntry(page("""{"title": {"type": "title", "title": [{"plain_text": "Atlas"}]}, "grp": {"type": "select", "select": null}}"""))
        assertEquals(RegistryEntry("Atlas", null, ProjectState.Active, pageId = "p"), bare)
        assertNull(registry.toEntry(page("""{"title": {"type": "title", "title": []}}""")))
    }

    @Test
    fun `archives with the status's first archived option, and can't without one`() {
        assertEquals("Archiviato", registry.archivedOption(schema))
        val noArchive = schema.copy(properties = schema.properties.map { if (it.id == "st") it.copy(options = listOf("Attivo", "In pausa")) else it })
        assertNull(registry.archivedOption(noArchive))
        assertNull(registry.copy(status = null).archivedOption(schema))
        assertEquals(
            Json.parseToJsonElement("""{"st": {"select": {"name": "Archiviato"}}}"""),
            registry.archiveProperties("Archiviato"),
        )
    }

    @Test
    fun `recognises the statuses by name, in English and Italian`() {
        assertEquals(ProjectState.Archived, ProjectState.of("Archiviato"))
        assertEquals(ProjectState.Archived, ProjectState.of(" archived"))
        assertEquals(ProjectState.Paused, ProjectState.of("In pausa"))
        assertEquals(ProjectState.Paused, ProjectState.of("On hold"))
        assertEquals(ProjectState.Active, ProjectState.of("Attivo"))
        assertEquals(ProjectState.Active, ProjectState.of("Someday"))
        assertEquals(ProjectState.Active, ProjectState.of(null))
    }

    @Test
    fun `guesses the group and status selects by name, and lists groups in option order`() {
        assertEquals("grp" to "st", Registry.guess(schema))
        assertEquals(listOf("Primario", "Secondario"), registry.groups(schema))
        val noGroup = schema.copy(properties = schema.properties.filter { it.id != "grp" })
        assertEquals(null to "st", Registry.guess(noGroup))
        assertEquals(listOf("st", "grp"), Registry.candidates(schema).map { it.id })
    }

    @Test
    fun `knows a registry by its name`() {
        assertTrue(Registry.likely(DataSource("a", "Progetti")))
        assertTrue(Registry.likely(DataSource("a", " Projects ")))
        assertFalse(Registry.likely(DataSource("a", "Tasks")))
    }

    @Test
    fun `survives being saved and loaded`() {
        assertEquals(registry, Registry.fromJson(registry.toJson()))
        assertEquals(registry.copy(status = null), Registry.fromJson(registry.copy(status = null).toJson()))
        assertNull(Registry.fromJson("{}"))
    }
}
