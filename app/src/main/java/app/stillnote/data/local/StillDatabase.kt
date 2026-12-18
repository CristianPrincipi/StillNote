package app.stillnote.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

// Version 2 adds TaskRow.edited; 3 adds reminder and snoozedUntil; 4 adds the project registry's
// two tables; 5 adds the registry row's page, archive option and pending archive. Each version's schema is in
// app/schemas, which the migrations are made from.
@Database(
    entities = [TaskRow::class, ProjectRow::class, ProjectGroupRow::class, RegistryRow::class],
    version = 5,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
abstract class StillDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao

    companion object {
        fun open(context: Context): StillDatabase =
            Room.databaseBuilder(context, StillDatabase::class.java, "stillnote.db").build()
    }
}
