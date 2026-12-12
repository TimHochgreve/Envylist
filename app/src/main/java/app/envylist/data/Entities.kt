package app.envylist.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.envylist.domain.TaskKind
import app.envylist.domain.TaskStatus

@Entity(tableName = "lists")
data class TaskListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int,
    val position: Int,
    val createdAt: Long,
)

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("listId"), Index("parentId")],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: Long,
    val title: String,
    val note: String? = null,
    val color: Int,
    val status: TaskStatus = TaskStatus.OPEN,
    val position: Int,
    val createdAt: Long,
    /** Completions of other tasks after this moment make the task jealous. */
    val envyBaseline: Long,
    val completedAt: Long? = null,
    /** Set when the user ticked the close-checkbox; the task is archived shortly after. */
    val archivePendingAt: Long? = null,
    val archivedAt: Long? = null,
    /** A normal task or a break you got for a level-up. */
    @ColumnInfo(defaultValue = "TASK") val kind: TaskKind = TaskKind.TASK,
    /** Set for a subtask: the task it belongs to (one level only). Its position counts among its siblings. */
    val parentId: Long? = null,
    /** Subtasks only: closed (counted) but still shown, ticked off, until the whole group is archived. */
    val closedAt: Long? = null,
)

/** A daily quest: on [day] (epoch day, local time) task [taskId] was the quest of list [listId]. Rerolls add a row. */
@Entity(tableName = "quests", indices = [Index(value = ["listId", "day"])])
data class QuestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: Long,
    val day: Long,
    val taskId: Long,
)

/**
 * One closed task (or enjoyed break). Kept after archiving and after deleting tasks or lists,
 * so envy, history and the player's XP survive.
 */
@Entity(tableName = "completions", indices = [Index("listId"), Index("taskId")])
data class CompletionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val listId: Long,
    val timestamp: Long,
    @ColumnInfo(defaultValue = "TASK") val kind: TaskKind = TaskKind.TASK,
    /** XP earned with this completion. */
    @ColumnInfo(defaultValue = "0") val xp: Int = 0,
    /** For a closed subtask: its parent. That group calms down instead of getting jealous. */
    val groupId: Long? = null,
)
