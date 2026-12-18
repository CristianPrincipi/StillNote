package app.stillnote.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TaskDao {
    @Query("SELECT * FROM tasks WHERE trashed = 0 AND date BETWEEN :from AND :to ORDER BY created, id")
    abstract fun observe(from: String, to: String): Flow<List<TaskRow>>

    @Insert
    abstract suspend fun insert(row: TaskRow)

    @Update
    abstract suspend fun update(row: TaskRow)

    @Query("DELETE FROM tasks WHERE id = :id")
    abstract suspend fun delete(id: String)

    // Local changes: each one marks the row for the next push and clears an earlier refusal.

    @Query("UPDATE tasks SET done = :done, dirty = 1, failed = 0, rev = rev + 1, changedAt = :now WHERE id = :id")
    abstract suspend fun setDone(id: String, done: Boolean, now: Long)

    @Query("UPDATE tasks SET trashed = :trashed, dirty = 1, failed = 0, rev = rev + 1, changedAt = :now WHERE id = :id")
    abstract suspend fun setTrashed(id: String, trashed: Boolean, now: Long)

    // An edit can move the task's time, so it drops a snooze that was for the old one.
    @Query(
        "UPDATE tasks SET title = :title, date = :date, minutes = :minutes, priority = :priority, project = :project, " +
            "snoozedUntil = 0, edited = 1, dirty = 1, failed = 0, rev = rev + 1, changedAt = :now WHERE id = :id"
    )
    abstract suspend fun edit(id: String, title: String, date: String?, minutes: Int?, priority: String, project: String?, now: Long)

    @Query("SELECT * FROM tasks WHERE id = :id AND trashed = 0")
    abstract suspend fun byId(id: String): TaskRow?

    // Reminders. They stay on the phone, so changing one leaves the row clean.

    @Query("UPDATE tasks SET reminder = :reminder WHERE id = :id")
    abstract suspend fun setReminder(id: String, reminder: Int?)

    @Query("UPDATE tasks SET snoozedUntil = :until WHERE id = :id")
    abstract suspend fun snooze(id: String, until: Long)

    /** The open dated tasks, which are all a reminder or the morning list can be about. */
    @Query("SELECT * FROM tasks WHERE trashed = 0 AND done = 0 AND date IS NOT NULL")
    abstract fun observeOpenDated(): Flow<List<TaskRow>>

    @Query("SELECT * FROM tasks WHERE trashed = 0 AND done = 0 AND date IS NOT NULL")
    abstract suspend fun openDated(): List<TaskRow>

    // Pushing to Notion. A deleted task that never reached Notion has nothing to push.

    @Query("SELECT * FROM tasks WHERE dirty = 1 AND failed = 0 AND NOT (trashed = 1 AND pageId IS NULL) ORDER BY created, id")
    abstract suspend fun pending(): List<TaskRow>

    @Query(
        "SELECT (SELECT COUNT(*) FROM tasks WHERE dirty = 1 AND failed = 0 AND NOT (trashed = 1 AND pageId IS NULL)) + " +
            "(SELECT COUNT(*) FROM registry WHERE archiving = 1 AND failed = 0)"
    )
    abstract fun observePendingCount(): Flow<Int>

    @Query("SELECT (SELECT COUNT(*) FROM tasks WHERE failed = 1) + (SELECT COUNT(*) FROM registry WHERE failed = 1)")
    abstract fun observeFailedCount(): Flow<Int>

    /** Records a successful push. The row stays dirty if it changed again while the push was in flight. */
    @Query(
        "UPDATE tasks SET pageId = :pageId, pushedAt = :now, " +
            "dirty = CASE WHEN rev = :rev THEN 0 ELSE dirty END, " +
            "edited = CASE WHEN rev = :rev THEN 0 ELSE edited END WHERE id = :id"
    )
    abstract suspend fun markPushed(id: String, rev: Int, pageId: String, now: Long)

    @Query("UPDATE tasks SET failed = 1 WHERE id = :id AND rev = :rev")
    abstract suspend fun markFailed(id: String, rev: Int)

    @Query("UPDATE tasks SET failed = 1 WHERE dirty = 1 AND NOT (trashed = 1 AND pageId IS NULL)")
    protected abstract suspend fun failPendingTasks()

    @Query("UPDATE registry SET failed = 1 WHERE archiving = 1")
    protected abstract suspend fun failPendingArchives()

    @Transaction
    open suspend fun failPending() {
        failPendingTasks()
        failPendingArchives()
    }

    @Query("UPDATE tasks SET failed = 0 WHERE failed = 1")
    protected abstract suspend fun retryFailedTasks()

    @Query("UPDATE registry SET failed = 0 WHERE failed = 1")
    protected abstract suspend fun retryFailedArchives()

    @Transaction
    open suspend fun retryFailed() {
        retryFailedTasks()
        retryFailedArchives()
    }

    // Housekeeping.

    /**
     * Drops tasks deleted before [before] that have nothing left to push, or whose deletion
     * Notion refused: a refused deletion would otherwise stay, unseen, behind "Couldn't save."
     * for good. The delay keeps a deleted task around for as long as Undo can bring it back.
     */
    @Query("DELETE FROM tasks WHERE trashed = 1 AND changedAt < :before AND (pageId IS NULL OR dirty = 0 OR failed = 1)")
    abstract suspend fun purgeTrashed(before: Long)

    @Query("DELETE FROM tasks WHERE pageId IS NOT NULL")
    protected abstract suspend fun deleteSyncedTasks()

    @Query("DELETE FROM projects WHERE local = 0")
    protected abstract suspend fun deleteSyncedProjects()

    /** Forgets everything that came from Notion; tasks and projects that only exist here stay. */
    @Transaction
    open suspend fun deleteSynced() {
        deleteSyncedTasks()
        deleteSyncedProjects()
        clearRegistry()
    }

    // Projects.

    @Query("SELECT * FROM projects ORDER BY position, name")
    abstract fun observeProjects(): Flow<List<ProjectRow>>

    @Query("SELECT * FROM tasks WHERE trashed = 0 AND project IS NOT NULL ORDER BY created, id")
    abstract fun observeProjectTasks(): Flow<List<TaskRow>>

    @Query("SELECT * FROM projects")
    protected abstract suspend fun projects(): List<ProjectRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun putProject(row: ProjectRow)

    @Query("DELETE FROM projects WHERE name = :name")
    protected abstract suspend fun deleteProject(name: String)

    /** Adds a project made on this phone at the end of the list, unless the name is taken. */
    @Transaction
    open suspend fun addLocalProject(name: String) {
        val existing = projects()
        if (existing.any { it.name.equals(name, ignoreCase = true) }) return
        putProject(ProjectRow(name, position = (existing.maxOfOrNull { it.position } ?: -1) + 1, local = true))
    }

    @Query("SELECT COUNT(*) FROM tasks WHERE project = :name AND trashed = 0")
    protected abstract suspend fun taskCount(name: String): Int

    /** Deletes a project made on this phone, unless it has tasks or reached Notion meanwhile. */
    @Transaction
    open suspend fun deleteLocalProject(name: String) {
        if (projects().none { it.name == name && it.local } || taskCount(name) > 0) return
        deleteProject(name)
    }

    /**
     * Makes the list match Notion's [names], in Notion's order. A project made here stays,
     * after Notion's, until Notion has an option of that name.
     */
    @Transaction
    open suspend fun applyProjects(names: List<String>) {
        val existing = projects()
        existing.filter { !it.local && it.name !in names }.forEach { deleteProject(it.name) }
        names.forEachIndexed { index, name -> putProject(ProjectRow(name, position = index)) }
        existing.filter { it.local && it.name !in names }.sortedBy { it.position }.forEachIndexed { index, row ->
            putProject(row.copy(position = names.size + index))
        }
    }

    // The project registry.

    @Query("SELECT * FROM project_groups ORDER BY position")
    abstract fun observeProjectGroups(): Flow<List<ProjectGroupRow>>

    @Query("SELECT * FROM registry")
    abstract fun observeRegistry(): Flow<List<RegistryRow>>

    @Query("SELECT * FROM registry")
    protected abstract suspend fun registryRows(): List<RegistryRow>

    /** Archives the project with lowercase name [key] here, and queues the change for Notion. */
    @Query("UPDATE registry SET state = 'Archived', archiving = 1, failed = 0 WHERE key = :key AND pageId IS NOT NULL AND archiveAs IS NOT NULL")
    abstract suspend fun archive(key: String)

    @Query("SELECT * FROM registry WHERE archiving = 1 AND failed = 0")
    abstract suspend fun pendingArchives(): List<RegistryRow>

    @Query("UPDATE registry SET archiving = 0, failed = 0 WHERE key = :key")
    abstract suspend fun markArchived(key: String)

    @Query("UPDATE registry SET failed = 1 WHERE key = :key")
    abstract suspend fun markArchiveFailed(key: String)

    @Query("DELETE FROM project_groups")
    protected abstract suspend fun deleteProjectGroups()

    @Query("DELETE FROM registry")
    protected abstract suspend fun deleteRegistryRows()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun putProjectGroups(rows: List<ProjectGroupRow>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun putRegistryRows(rows: List<RegistryRow>)

    /** Forgets the registry, which brings back the one-step picker. */
    @Transaction
    open suspend fun clearRegistry() {
        deleteProjectGroups()
        deleteRegistryRows()
    }

    /**
     * Replaces the registry's copy with [groups], in order, and [rows]. A row archived here and
     * not yet written to Notion stays archived, unless Notion no longer has it.
     */
    @Transaction
    open suspend fun applyRegistry(groups: List<String>, rows: List<RegistryRow>) {
        val waiting = registryRows().filter { it.archiving }.associateBy { it.key }
        clearRegistry()
        putProjectGroups(groups.mapIndexed { index, name -> ProjectGroupRow(name, index) })
        // Two rows for one name: the first one Notion returned wins.
        putRegistryRows(
            rows.distinctBy { it.key }.map { row ->
                waiting[row.key]?.let { row.copy(state = it.state, archiving = true, failed = it.failed) } ?: row
            }
        )
    }

    // Pulling from Notion.

    @Query("SELECT * FROM tasks WHERE pageId IN (:pageIds)")
    protected abstract suspend fun byPageIds(pageIds: List<String>): List<TaskRow>

    @Query("SELECT * FROM tasks WHERE pageId IS NOT NULL AND date BETWEEN :from AND :to")
    protected abstract suspend fun syncedBetween(from: String, to: String): List<TaskRow>

    @Query("SELECT * FROM tasks WHERE pageId IS NOT NULL AND project IS NOT NULL")
    protected abstract suspend fun syncedWithProject(): List<TaskRow>

    /**
     * Makes the local copy match what Notion returned for the dates [from]..[to]: new pages are
     * added, known ones updated, and tasks in that range that Notion no longer has are removed.
     */
    @Transaction
    open suspend fun applyMonthPull(from: String, to: String, pages: List<TaskRow>, settledBefore: Long) =
        merge(pages, syncedBetween(from, to), settledBefore)

    /** The same for every task that has a project, whatever its date. */
    @Transaction
    open suspend fun applyProjectPull(pages: List<TaskRow>, settledBefore: Long) =
        merge(pages, syncedWithProject(), settledBefore)

    /**
     * [expected] are the local tasks that [pages] would contain if Notion still had them.
     *
     * Rows with unpushed changes are left alone, and so are rows pushed after [settledBefore]:
     * a query made right after a write can still return the old state.
     */
    private suspend fun merge(pages: List<TaskRow>, expected: List<TaskRow>, settledBefore: Long) {
        val incoming = pages.associateBy { it.pageId!! }
        val known = (incoming.keys.chunked(500).flatMap { byPageIds(it) } + expected).associateBy { it.pageId!! }

        for ((pageId, page) in incoming) {
            val row = known[pageId]
            when {
                row == null -> insert(page)
                row.dirty || row.pushedAt >= settledBefore -> Unit
                else -> update(
                    row.copy(
                        title = page.title,
                        date = page.date,
                        minutes = page.minutes,
                        priority = page.priority,
                        project = page.project,
                        done = page.done,
                        created = page.created,
                        trashed = false,
                        failed = false,
                    )
                )
            }
        }
        for (row in expected) {
            if (row.pageId !in incoming && !row.dirty && row.pushedAt < settledBefore) delete(row.id)
        }
    }
}
