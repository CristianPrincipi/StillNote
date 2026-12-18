package app.stillnote.data.notion

import app.stillnote.data.ProjectState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The optional project registry (DESIGN.md §5.3): a second database whose titles are project
 * names, with a select for the group and maybe one for the status. Properties are kept by id.
 */
data class Registry(val id: String, val name: String, val group: String, val status: String? = null) {

    /** What [page] says about its project, or null for a row with no title. */
    fun toEntry(page: RemotePage): RegistryEntry? {
        val title = page.properties.values.firstOrNull { it.string("type") == "title" }
            ?.array("title").orEmpty().joinToString("") { (it as? JsonObject)?.string("plain_text").orEmpty() }.trim()
        if (title.isEmpty()) return null
        val group = page.properties[group]?.obj("select")?.string("name")
        val status = status?.let { page.properties[it]?.obj("select")?.string("name") }
        return RegistryEntry(title, group, ProjectState.of(status), page.id)
    }

    /** The first option of the Status select the app reads as archived, or null if it has none. */
    fun archivedOption(schema: Schema): String? =
        status?.let { id -> schema.properties.firstOrNull { it.id == id } }?.options?.firstOrNull { ProjectState.of(it) == ProjectState.Archived }

    /** The properties that mark a row [option]: its status, set to that option. */
    fun archiveProperties(option: String): JsonObject = buildJsonObject {
        putJsonObject(status ?: error("A registry without a status can't archive")) {
            putJsonObject("select") { put("name", option) }
        }
    }

    /** The registry's groups, in the order of the Group select's options. */
    fun groups(schema: Schema): List<String> = schema.properties.firstOrNull { it.id == group }?.options.orEmpty()

    fun toJson(): String = buildJsonObject {
        put("id", id)
        put("name", name)
        put("group", group)
        status?.let { put("status", it) }
    }.toString()

    companion object {
        fun fromJson(text: String): Registry? = runCatching {
            val json = Json.parseToJsonElement(text) as JsonObject
            Registry(json.string("id")!!, json.string("name").orEmpty(), json.string("group")!!, json.string("status"))
        }.getOrNull()

        private val REGISTRY_NAMES = setOf("projects", "progetti", "project", "progetto")
        private val GROUP_NAMES = setOf("group", "gruppo")
        private val STATUS_NAMES = setOf("status", "stato", "state")

        /** True when [source] is named like a project registry; its schema still has to have a group. */
        fun likely(source: DataSource): Boolean = source.name.trim().lowercase() in REGISTRY_NAMES

        /** The Group and Status selects the app would pick in [schema], by name; Group is null if none fits. */
        fun guess(schema: Schema): Pair<String?, String?> {
            val selects = schema.properties.filter { it.type == "select" }
            val group = selects.firstOrNull { it.name.trim().lowercase() in GROUP_NAMES }
            val status = selects.firstOrNull { it != group && it.name.trim().lowercase() in STATUS_NAMES }
            return group?.id to status?.id
        }

        /** The selects of [schema] that can be a registry's Group or Status. */
        fun candidates(schema: Schema): List<SchemaProperty> = schema.properties.filter { it.type == "select" }
    }
}

/** One registry row: the project's name as written there, its group, whether it is in use, and its page. */
data class RegistryEntry(val name: String, val group: String?, val state: ProjectState, val pageId: String? = null)
