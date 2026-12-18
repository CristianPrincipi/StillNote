package app.stillnote.data

import app.stillnote.data.local.RegistryRow
import app.stillnote.data.local.TaskDao
import app.stillnote.data.local.TaskRow
import app.stillnote.data.local.toTask
import app.stillnote.data.notion.NotionAccount
import app.stillnote.data.notion.NotionSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

/**
 * Tasks live in the phone's database, so every screen reads and writes there and never waits
 * for the network. With Notion connected, each change is queued for a push and [refresh] pulls.
 */
class LocalTaskRepository(
    private val tasks: TaskDao,
    private val sync: NotionSync,
    private val account: NotionAccount,
    online: Flow<Boolean>,
    private val scope: CoroutineScope,
    private val schedulePush: () -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) : TaskRepository {

    override fun observeTasks(from: LocalDate, to: LocalDate): Flow<List<Task>> =
        tasks.observe(from.toString(), to.toString()).map { rows -> rows.map(TaskRow::toTask) }

    override suspend fun create(draft: TaskDraft): Task {
        val row = TaskRow(
            id = UUID.randomUUID().toString(),
            title = draft.title,
            date = draft.date?.toString(),
            minutes = draft.time?.let { it.hour * 60 + it.minute },
            priority = draft.priority.name,
            project = draft.project,
            reminder = draft.reminder,
            created = now(),
            dirty = true,
            changedAt = now(),
        )
        tasks.insert(row)
        schedulePush()
        return row.toTask()
    }

    override suspend fun task(id: String): Task? = tasks.byId(id)?.toTask()

    override suspend fun update(id: String, draft: TaskDraft) {
        val minutes = draft.time?.let { it.hour * 60 + it.minute }
        tasks.edit(id, draft.title, draft.date?.toString(), minutes, draft.priority.name, draft.project, now())
        schedulePush()
    }

    override suspend fun setReminder(id: String, reminder: Int?) = tasks.setReminder(id, reminder)

    override suspend fun setDone(id: String, done: Boolean) {
        tasks.setDone(id, done, now())
        schedulePush()
    }

    override suspend fun trash(id: String) {
        tasks.setTrashed(id, true, now())
        schedulePush()
    }

    override suspend fun restore(id: String) {
        tasks.setTrashed(id, false, now())
        schedulePush()
    }

    override fun observeProjects(): Flow<List<Project>> = combine(
        tasks.observeProjects(),
        tasks.observeProjectTasks(),
        tasks.observeProjectGroups(),
        tasks.observeRegistry(),
        account.database.map { it?.registry?.status != null }.distinctUntilChanged(),
    ) { projects, rows, groups, registry, hasStatus ->
        val byProject = rows.map(TaskRow::toTask).groupBy { it.project }
        val local = projects.filter { it.local }.map { it.name }.toSet()
        val byKey = registry.associateBy { it.key }
        // A task can name a project that isn't in the list yet; give it a card rather than hide it.
        val names = projects.map { it.name } + byProject.keys.filterNotNull().filter { name -> projects.none { it.name == name } }
        val list = names.map { name ->
            val (done, open) = byProject[name].orEmpty().partition { it.done }
            val fate = ProjectFate.of(name in local, open.size + done.size, hasStatus, registry, byKey[name.trim().lowercase()])
            Project(name, open.sortedWith(TaskOrder.project), done.size, fate = fate)
        }
        groupProjects(list, groups.map { it.name }, registry)
    }

    override fun observeProjectGroups(): Flow<ProjectGroups> =
        combine(tasks.observeProjectGroups(), tasks.observeRegistry()) { groups, registry ->
            projectGroups(groups.map { it.name }, registry)
        }.distinctUntilChanged()

    override suspend fun createProject(name: String) {
        if (name.isNotBlank()) tasks.addLocalProject(name.trim())
    }

    override suspend fun archiveProject(name: String) {
        tasks.archive(name.trim().lowercase())
        schedulePush()
    }

    override suspend fun deleteProject(name: String) = tasks.deleteLocalProject(name)

    override val features: Flow<Features> = account.database.map { database ->
        database?.mapping?.let { Features(priority = it.priority != null, projects = it.project != null, notion = true) } ?: Features()
    }.distinctUntilChanged()

    override val syncStatus: Flow<SyncStatus> = combine(
        account.database,
        online,
        sync.running,
        sync.last,
        tasks.observePendingCount(),
    ) { database, online, running, last, pending ->
        when {
            database == null -> SyncStatus.Idle
            !online || last == NotionSync.Outcome.Offline -> SyncStatus.Offline
            running || (pending > 0 && last == NotionSync.Outcome.Done) -> SyncStatus.Syncing
            last != NotionSync.Outcome.Done -> SyncStatus.Failed
            else -> SyncStatus.Idle
        }
    }.distinctUntilChanged()

    override val hasFailedChanges: Flow<Boolean> = tasks.observeFailedCount().map { it > 0 }.distinctUntilChanged()

    override fun refresh(from: LocalDate, to: LocalDate) {
        scope.launch { sync.pull(from, to) }
    }

    override fun refreshProjects() {
        scope.launch { sync.pullProjects() }
    }

    override suspend fun syncNow(from: LocalDate, to: LocalDate) {
        // In the app's scope, so leaving the screen can't cut a request off halfway.
        scope.launch {
            if (sync.push() != NotionSync.Outcome.Done) return@launch
            sync.pull(from, to)
            sync.pullProjects()
        }.join()
    }

    override fun retryFailedChanges() {
        scope.launch {
            tasks.retryFailed()
            schedulePush()
        }
    }
}

/** The groups in [names], and each registry row's group, by lowercase project name. */
internal fun projectGroups(names: List<String>, registry: List<RegistryRow>): ProjectGroups =
    if (names.isEmpty()) ProjectGroups() else ProjectGroups(names, registry.mapNotNull { row -> row.groupName?.let { row.key to it } }.toMap())

/**
 * Puts [projects] in their registry groups (DESIGN.md §5.3): archived ones go, and the rest
 * come group by group with paused ones last, otherwise keeping their order. Without groups,
 * nothing changes.
 */
internal fun groupProjects(projects: List<Project>, groupNames: List<String>, registry: List<RegistryRow>): List<Project> {
    if (groupNames.isEmpty()) return projects
    val groups = projectGroups(groupNames, registry)
    val states = registry.associate { it.key to (runCatching { ProjectState.valueOf(it.state) }.getOrNull() ?: ProjectState.Active) }
    fun state(project: Project) = states[project.name.trim().lowercase()] ?: ProjectState.Active
    return projects
        .filter { state(it) != ProjectState.Archived }
        .map { it.copy(group = groups.of(it.name), paused = state(it) == ProjectState.Paused) }
        .sortedWith(compareBy<Project> { groupNames.indexOf(it.group) }.thenBy { it.paused })
}
