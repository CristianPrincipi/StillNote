package app.stillnote.data.notion

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.stillnote.data.local.TaskDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * The database the app syncs with, how its properties map to a task, and the optional project
 * registry. [registryDecided] is false for a database saved before registries existed: setup then
 * still offers one, while a registry turned off on purpose stays off.
 */
data class Database(
    val id: String,
    val name: String,
    val mapping: PropertyMapping,
    val registry: Registry? = null,
    val registryDecided: Boolean = registry != null,
)

/** Everything a sync needs. */
data class Connection(val token: String, val database: Database)

/** Remembers the chosen database between launches. */
interface DatabaseStore {
    val database: Flow<Database?>
    suspend fun save(database: Database?)
}

private val Context.notionDataStore by preferencesDataStore("notion")

class PreferencesDatabaseStore(private val context: Context) : DatabaseStore {
    private val id = stringPreferencesKey("data_source_id")
    private val name = stringPreferencesKey("data_source_name")
    private val mapping = stringPreferencesKey("property_mapping")
    private val registry = stringPreferencesKey("project_registry")
    private val registryDecided = booleanPreferencesKey("project_registry_decided")

    override val database: Flow<Database?> = context.notionDataStore.data.map { prefs ->
        val mapping = prefs[mapping]?.let(PropertyMapping::fromJson) ?: return@map null
        val chosen = prefs[registry]?.let(Registry::fromJson)
        Database(prefs[id] ?: return@map null, prefs[name].orEmpty(), mapping, chosen, prefs[registryDecided] == true || chosen != null)
    }

    override suspend fun save(database: Database?) {
        context.notionDataStore.edit { prefs ->
            if (database == null) {
                prefs.clear()
            } else {
                prefs[id] = database.id
                prefs[name] = database.name
                prefs[mapping] = database.mapping.toJson()
                val chosen = database.registry
                if (chosen == null) prefs.remove(registry) else prefs[registry] = chosen.toJson()
                prefs[registryDecided] = database.registryDecided
            }
        }
    }
}

/** The link to the user's Notion: the token, the database it points at, and changing either. */
class NotionAccount(
    private val api: NotionApi,
    private val vault: TokenVault,
    private val store: DatabaseStore,
    private val tasks: TaskDao,
) {
    val database: Flow<Database?> = store.database

    /** True once Notion has refused the saved token; cleared by the next successful sign-in. */
    private val _tokenRejected = MutableStateFlow(false)
    val tokenRejected: StateFlow<Boolean> = _tokenRejected.asStateFlow()

    // The vault decrypts with the Keystore and reads a file, so it stays off the main thread.
    suspend fun token(): String? = withContext(Dispatchers.IO) { vault.load() }

    suspend fun connection(): Connection? {
        val token = token() ?: return null
        return Connection(token, store.database.first() ?: return null)
    }

    fun markTokenRejected() {
        _tokenRejected.value = true
    }

    /** Checks [token] with Notion and stores it. Throws [NotionException] if Notion refuses it or can't be reached. */
    suspend fun signIn(token: String) {
        api.checkToken(token)
        withContext(Dispatchers.IO) { vault.save(token) }
        _tokenRejected.value = false
    }

    /** The databases the stored token can see. */
    suspend fun dataSources(): List<DataSource> = api.dataSources(token() ?: return emptyList())

    /** The properties of [source], for matching them to the app's fields. */
    suspend fun schema(source: DataSource): Schema? = token()?.let { api.schema(it, source.id) }

    /** The project names [source] lists as a registry, its titles; null without a token. */
    suspend fun registryNames(source: DataSource): List<String>? {
        val token = token() ?: return null
        return api.query(token, source.id, null).mapNotNull { page ->
            Registry(source.id, source.name, group = "").toEntry(page)?.name
        }
    }

    /**
     * Points the app at [source] with [mapping], and at [registry] for project groups. Changing to
     * another database drops the tasks that came from the old one; they stay in Notion. Changing
     * the registry drops its copy until the next sync.
     */
    suspend fun choose(source: DataSource, mapping: PropertyMapping, registry: Registry? = null) {
        val current = store.database.first()
        if (current?.id != source.id) tasks.deleteSynced() else if (current.registry != registry) tasks.clearRegistry()
        store.save(Database(source.id, source.name, mapping, registry, registryDecided = true))
    }

    /** Forgets the token and the database. Tasks that came from Notion leave the phone; they stay in Notion. */
    suspend fun signOut() {
        withContext(Dispatchers.IO) { vault.clear() }
        _tokenRejected.value = false
        forgetDatabase()
    }

    private suspend fun forgetDatabase() {
        store.save(null)
        tasks.deleteSynced()
    }
}
