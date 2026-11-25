package app.envylist.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    // --- lists ---

    @Query("SELECT * FROM lists ORDER BY position, id")
    fun observeLists(): Flow<List<TaskListEntity>>

    @Query("SELECT * FROM lists ORDER BY position, id")
    suspend fun lists(): List<TaskListEntity>

    @Query("SELECT * FROM lists WHERE id = :id")
    fun observeList(id: Long): Flow<TaskListEntity?>

    @Query("SELECT * FROM lists WHERE id = :id")
    suspend fun list(id: Long): TaskListEntity?

    @Insert
    suspend fun insertList(list: TaskListEntity): Long

    @Update
    suspend fun updateList(list: TaskListEntity)

    @Query("DELETE FROM lists WHERE id = :id")
    suspend fun deleteList(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM lists")
    suspend fun maxListPosition(): Int

    // --- tasks ---

    @Query("SELECT * FROM tasks WHERE listId = :listId AND archivedAt IS NULL ORDER BY position, id")
    fun observeActive(listId: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE listId = :listId AND archivedAt IS NULL ORDER BY position, id")
    suspend fun active(listId: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE listId = :listId AND archivedAt IS NOT NULL ORDER BY archivedAt DESC")
    fun observeArchived(listId: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun task(id: Long): TaskEntity?

    @Insert
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Update
    suspend fun updateTasks(tasks: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("DELETE FROM tasks WHERE listId = :listId AND archivedAt IS NOT NULL")
    suspend fun clearArchive(listId: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM tasks WHERE listId = :listId AND archivedAt IS NULL")
    suspend fun maxPosition(listId: Long): Int

    @Query("SELECT * FROM tasks WHERE archivePendingAt IS NOT NULL AND archivePendingAt <= :cutoff")
    suspend fun pendingBefore(cutoff: Long): List<TaskEntity>

    @Query("UPDATE tasks SET archivedAt = :now, archivePendingAt = NULL WHERE id IN (:ids)")
    suspend fun archive(ids: List<Long>, now: Long)

    @Query("SELECT MIN(archivePendingAt) FROM tasks WHERE archivePendingAt IS NOT NULL")
    suspend fun earliestPending(): Long?

    // --- completions ---

    @Query("SELECT * FROM completions WHERE listId = :listId")
    fun observeCompletions(listId: Long): Flow<List<CompletionEntity>>

    @Query("SELECT * FROM completions WHERE listId = :listId")
    suspend fun completions(listId: Long): List<CompletionEntity>

    @Insert
    suspend fun insertCompletion(completion: CompletionEntity)

    @Query("SELECT COUNT(*) FROM completions WHERE taskId = :taskId AND timestamp >= :since")
    suspend fun completionsSince(taskId: Long, since: Long): Int

    @Query("DELETE FROM completions WHERE taskId = :taskId AND timestamp >= :since")
    suspend fun deleteCompletionsSince(taskId: Long, since: Long)

    // --- daily quests ---

    @Insert
    suspend fun insertQuest(quest: QuestEntity)

    @Query("SELECT * FROM quests WHERE listId = :listId AND day >= :since ORDER BY id")
    suspend fun questsSince(listId: Long, since: Long): List<QuestEntity>

    /** The quest of a list on a day: the newest row, so a reroll replaces the earlier pick. */
    @Query("SELECT taskId FROM quests WHERE listId = :listId AND day = :day ORDER BY id DESC LIMIT 1")
    suspend fun questOn(listId: Long, day: Long): Long?

    @Query("SELECT * FROM quests WHERE listId = :listId ORDER BY id DESC LIMIT 1")
    fun observeLatestQuest(listId: Long): Flow<QuestEntity?>

    @Query("DELETE FROM quests WHERE listId = :listId")
    suspend fun deleteQuestsOfList(listId: Long)

    // --- levels & breaks ---

    @Query("SELECT COALESCE(SUM(xp), 0) FROM completions")
    fun observeTotalXp(): Flow<Int>

    @Query("SELECT COALESCE(SUM(xp), 0) FROM completions")
    suspend fun totalXp(): Int

    /** Titles of the newest breaks first: open ones and those enjoyed recently. */
    @Query("SELECT title FROM tasks WHERE kind = 'REWARD' ORDER BY (archivedAt IS NULL) DESC, createdAt DESC LIMIT :limit")
    suspend fun recentRewardTitles(limit: Int): List<String>
}
