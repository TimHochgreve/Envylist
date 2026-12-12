package app.envylist.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.envylist.domain.TaskKind
import app.envylist.domain.TaskStatus
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Users carry their tasks from one version to the next. This builds a database exactly as
 * 1.0–1.2 wrote it (from the exported schema 1.json), then opens it with the current app
 * database, which runs the migration the same way an update on the phone does.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val name = "migration-test.db"
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext

    @Before
    @After
    fun clean() {
        app.deleteDatabase(name)
    }

    /** Creates the tables, indices and Room's identity hash of an old [version], exactly as Room did. */
    private fun createVersion(version: Int, fill: SQLiteDatabase.() -> Unit) {
        val json = instrumentation.context.assets.open("app.envylist.data.AppDatabase/$version.json")
            .bufferedReader().use { JSONObject(it.readText()) }.getJSONObject("database")
        val file = app.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = json.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                val table = e.getString("tableName")
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = e.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
            }
            val setup = json.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.version = version
            db.fill()
        }
    }

    @Test
    fun version1KeepsEverythingAndGetsStartingXp() {
        createVersion(1) {
            execSQL("INSERT INTO lists (id, name, color, position, createdAt) VALUES (1, 'Haushalt', 0, 0, 0)")
            execSQL(
                "INSERT INTO tasks (id, listId, title, note, color, status, position, createdAt, envyBaseline, " +
                    "completedAt, archivePendingAt, archivedAt) VALUES " +
                    "(1, 1, 'Bad putzen', NULL, 0, 'OPEN', 0, 10, 10, NULL, NULL, NULL), " +
                    "(2, 1, 'Müll', NULL, 0, 'DONE', 1, 10, 10, 50, NULL, 60)",
            )
            execSQL("INSERT INTO completions (id, taskId, listId, timestamp) VALUES (1, 2, 1, 50), (2, 9, 1, 70)")
        }

        val room = AppDatabase.builder(app, name).build()
        try {
            runBlocking {
                val dao = room.taskDao()
                // all lists and tasks are still there, as normal tasks
                assertEquals(1, dao.lists().size)
                val active = dao.active(1)
                assertEquals(listOf("Bad putzen"), active.map { it.title })
                assertEquals(TaskStatus.OPEN, active.single().status)
                assertEquals(TaskKind.TASK, active.single().kind)
                assertEquals("Müll", dao.task(2)?.title)
                // every completion from before counts as calm work: 5 XP each
                assertEquals(10, dao.totalXp())
                // and the envy history survived
                assertEquals(2, dao.completionsSince(2, 0) + dao.completionsSince(9, 0))
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun version2XpIsRebalanced() {
        createVersion(2) {
            execSQL("INSERT INTO lists (id, name, color, position, createdAt) VALUES (1, 'Haushalt', 0, 0, 0)")
            execSQL(
                "INSERT INTO tasks (id, listId, title, note, color, status, position, createdAt, envyBaseline, " +
                    "completedAt, archivePendingAt, archivedAt, kind) VALUES " +
                    "(1, 1, 'Spazieren', NULL, 0, 'OPEN', 0, 10, 10, NULL, NULL, NULL, 'REWARD')",
            )
            // one completion per old envy level, plus an enjoyed break
            execSQL(
                "INSERT INTO completions (id, taskId, listId, timestamp, kind, xp) VALUES " +
                    "(1, 5, 1, 1, 'TASK', 10), (2, 6, 1, 2, 'TASK', 12), (3, 7, 1, 3, 'TASK', 16), " +
                    "(4, 8, 1, 4, 'TASK', 24), (5, 9, 1, 5, 'TASK', 38), (6, 1, 1, 6, 'REWARD', 0)",
            )
        }
        val room = AppDatabase.builder(app, name).build()
        try {
            runBlocking {
                val dao = room.taskDao()
                assertEquals(5 + 8 + 11 + 14 + 19, dao.totalXp())
                assertEquals(TaskKind.REWARD, dao.task(1)?.kind) // breaks survive
                assertEquals(6, dao.completions(1).size)
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun version3GetsQuestsAndKeepsEverything() {
        createVersion(3) {
            execSQL("INSERT INTO lists (id, name, color, position, createdAt) VALUES (1, 'Haushalt', 0, 0, 0)")
            execSQL(
                "INSERT INTO tasks (id, listId, title, note, color, status, position, createdAt, envyBaseline, " +
                    "completedAt, archivePendingAt, archivedAt, kind) VALUES " +
                    "(1, 1, 'Bad', NULL, 0, 'OPEN', 0, 10, 10, NULL, NULL, NULL, 'TASK')",
            )
            execSQL("INSERT INTO completions (id, taskId, listId, timestamp, kind, xp) VALUES (1, 5, 1, 1, 'TASK', 11)")
        }
        val room = AppDatabase.builder(app, name).build()
        try {
            runBlocking {
                val dao = room.taskDao()
                assertEquals(listOf("Bad"), dao.active(1).map { it.title })
                assertEquals(11, dao.totalXp())
                // the new quest table works
                dao.insertQuest(QuestEntity(listId = 1, day = 20_000, taskId = 1))
                assertEquals(1L, dao.questOn(1, 20_000))
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun version4KeepsEverythingAndAllTasksStayTopLevel() {
        createVersion(4) {
            execSQL("INSERT INTO lists (id, name, color, position, createdAt) VALUES (1, 'Haushalt', 0, 0, 0)")
            execSQL(
                "INSERT INTO tasks (id, listId, title, note, color, status, position, createdAt, envyBaseline, " +
                    "completedAt, archivePendingAt, archivedAt, kind) VALUES " +
                    "(1, 1, 'Keller', NULL, 0, 'IN_PROGRESS', 0, 10, 10, NULL, NULL, NULL, 'TASK'), " +
                    "(2, 1, 'Eis', NULL, 0, 'OPEN', 1, 10, 10, NULL, NULL, NULL, 'REWARD')",
            )
            execSQL("INSERT INTO completions (id, taskId, listId, timestamp, kind, xp) VALUES (1, 5, 1, 1, 'TASK', 14)")
            execSQL("INSERT INTO quests (id, listId, day, taskId) VALUES (1, 1, 20000, 1)")
        }
        val room = AppDatabase.builder(app, name).build()
        try {
            runBlocking {
                val dao = room.taskDao()
                val active = dao.active(1)
                assertEquals(listOf("Keller", "Eis"), active.map { it.title })
                assertEquals(listOf(null, null), active.map { it.parentId })
                // 1.6 dropped the "in progress" step: a half-started task is simply open again
                assertEquals(TaskStatus.OPEN, active.first().status)
                assertEquals(14, dao.totalXp())
                assertEquals(null, dao.completions(1).single().groupId)
                assertEquals(1L, dao.questOn(1, 20_000))
                // subtasks work on the migrated data
                dao.insertTask(
                    TaskEntity(listId = 1, title = "Regal", color = 0, position = 0, createdAt = 20, envyBaseline = 20, parentId = 1),
                )
                assertEquals(listOf("Regal"), dao.subtasks(1).map { it.title })
            }
        } finally {
            room.close()
        }
    }
}
