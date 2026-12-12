package app.envylist.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [TaskListEntity::class, TaskEntity::class, CompletionEntity::class, QuestEntity::class],
    version = 6,
    exportSchema = true,
    autoMigrations = [
        // 1.3: breaks (kind) and XP. Never drop user data: only columns are added.
        AutoMigration(from = 1, to = 2, spec = AppDatabase.AddLevels::class),
        // 1.4: daily quests – a new table, nothing else changes.
        AutoMigration(from = 3, to = 4),
        // 1.5: subtasks – new empty columns only (parentId, closedAt, groupId); everything existing stays top-level.
        AutoMigration(from = 4, to = 5),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    companion object {
        const val NAME = "envylist.db"

        /** 1.3.1: XP rebalanced. Completions keep their envy level, so the old values map 1:1 to the new ones. */
        val REBALANCE_XP = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE completions SET xp = CASE xp " +
                        "WHEN 10 THEN 5 WHEN 12 THEN 8 WHEN 16 THEN 11 WHEN 24 THEN 14 WHEN 38 THEN 19 ELSE xp END",
                )
            }
        }

        /** 1.6: no more "in progress" step – a tap ticks a task off. Half-started tasks are simply open again. */
        val DROP_IN_PROGRESS = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE tasks SET status = 'OPEN' WHERE status = 'IN_PROGRESS'")
            }
        }

        fun builder(context: Context, name: String = NAME): Builder<AppDatabase> =
            Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(REBALANCE_XP, DROP_IN_PROGRESS)

        fun create(context: Context): AppDatabase = builder(context).build()
    }

    /**
     * Everything closed before levels existed counts as calm work, so nobody starts at zero.
     * 10 was the calm value in 1.3.0; [REBALANCE_XP] then turns it into today's 5.
     */
    class AddLevels : AutoMigrationSpec {
        override fun onPostMigrate(connection: SQLiteConnection) {
            connection.execSQL("UPDATE completions SET xp = 10 WHERE kind = 'TASK'")
        }
    }
}
