package app.envylist.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [TaskListEntity::class, TaskEntity::class, CompletionEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        // 1.3: breaks (kind) and XP. Never drop user data: only columns are added.
        AutoMigration(from = 1, to = 2, spec = AppDatabase.AddLevels::class),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    /** Everything closed before levels existed counts as calm work: 10 XP each, so nobody starts at zero. */
    class AddLevels : AutoMigrationSpec {
        override fun onPostMigrate(connection: SQLiteConnection) {
            connection.execSQL("UPDATE completions SET xp = 10 WHERE kind = 'TASK'")
        }
    }

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "envylist.db").build()
    }
}
