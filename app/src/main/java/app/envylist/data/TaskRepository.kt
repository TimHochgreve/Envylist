package app.envylist.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.room.withTransaction
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.envylist.R
import app.envylist.domain.Completion
import app.envylist.domain.EnvyEngine
import app.envylist.domain.EnvyLevel
import app.envylist.domain.EnvySettings
import app.envylist.domain.Progress
import app.envylist.domain.QuestRecord
import app.envylist.domain.TaskKind
import app.envylist.domain.TaskItem
import app.envylist.domain.TaskPalette
import app.envylist.domain.TaskStatus
import app.envylist.widget.TaskListWidget
import app.envylist.work.ArchiveWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Everything shown for one list: its tasks with derived envy, plus the settings used. */
data class Board(
    val list: TaskListEntity?,
    val tasks: List<TaskItem>,
    val settings: EnvySettings,
    /** The player's level; null when levels are switched off. */
    val progress: Progress? = null,
    /** Today's daily quest of this list (double XP), if there is one. */
    val questTaskId: Long? = null,
) {
    /** Real tasks only: breaks don't count in "3/8" and are not closed with "close all". */
    val taskCount: Int get() = tasks.count { !it.isReward }
    val doneCount: Int get() = tasks.count { !it.isReward && it.status == TaskStatus.DONE }
    val anyPending: Boolean get() = tasks.any { !it.isReward && it.archivePending }
    fun objectorFor(task: TaskItem): TaskItem? = EnvyEngine.wouldObject(task, tasks, settings)
}

/** A level-up, with the break it brought (null if no break is active). */
data class LevelUp(val level: Int, val reward: String?, val listId: Long)

sealed interface RerollResult {
    data object Done : RerollResult
    data class NotYet(val daysLeft: Int) : RerollResult
    data object NothingElse : RerollResult
}

sealed interface CycleResult {
    data object Changed : CycleResult
    data object Unchanged : CycleResult
    data class Objection(val task: TaskItem, val objector: TaskItem) : CycleResult
}

/**
 * Single entry point for all changes. Every write refreshes all widgets,
 * so the app and the home screen always show the same state.
 */
class TaskRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
) {
    private val dao = db.taskDao()
    private val writeLock = Mutex()

    init {
        // Changing thresholds etc. changes what the widget shows: redraw it, not only the app.
        scope.launch {
            settings.envy.distinctUntilChanged().drop(1).collect { refreshWidgets() }
        }
    }

    val lists: Flow<List<TaskListEntity>> = dao.observeLists()

    fun observeBoard(listId: Long): Flow<Board> = combine(
        combine(
            dao.observeList(listId),
            dao.observeActive(listId),
            dao.observeCompletions(listId),
            settings.envy,
            dao.observeTotalXp(),
        ) { list, tasks, completions, s, xp ->
            Board(list, buildItems(tasks, completions, s), s, if (s.levels) EnvyEngine.progress(xp) else null)
        },
        dao.observeLatestQuest(listId),
    ) { board, quest ->
        val todays = quest?.takeIf { it.day == today() && board.settings.levels }?.taskId
        board.copy(questTaskId = todays?.takeIf { id -> board.tasks.any { it.id == id } })
    }

    val totalXp: Flow<Int> = dao.observeTotalXp()

    suspend fun board(listId: Long): Board = observeBoard(listId).first()

    fun observeArchive(listId: Long): Flow<List<TaskEntity>> = dao.observeArchived(listId)

    // --- lists ---

    suspend fun ensureDefaultList(): Long = writeLock.withLock {
        dao.lists().firstOrNull()?.id ?: dao.insertList(
            TaskListEntity(
                name = context.getString(R.string.default_list_name),
                color = TaskPalette.colors[6],
                position = 0,
                createdAt = clock(),
            ),
        )
    }

    suspend fun list(listId: Long): TaskListEntity? = dao.list(listId)

    suspend fun createList(name: String): Long = write {
        val existing = dao.lists()
        dao.insertList(
            TaskListEntity(
                name = name.trim(),
                color = TaskPalette.next(existing.map { it.color }),
                position = dao.maxListPosition() + 1,
                createdAt = clock(),
            ),
        )
    }

    suspend fun renameList(listId: Long, name: String) = write {
        dao.list(listId)?.let { dao.updateList(it.copy(name = name.trim())) }
    }

    /**
     * Deletes a list with all its tasks. Returns the id of a list that still exists.
     * Its completions stay: they hold the XP you earned, so your level doesn't drop.
     */
    suspend fun deleteList(listId: Long): Long {
        write {
            dao.deleteQuestsOfList(listId)
            dao.deleteList(listId)
        }
        return ensureDefaultList()
    }

    // --- tasks ---

    suspend fun addTask(listId: Long, title: String): Long? {
        val clean = title.trim()
        if (clean.isEmpty()) return null
        return writeTask(listId, clean).also { ensureQuest(listId) } // an empty list gets its quest as soon as there is a task
    }

    private suspend fun writeTask(listId: Long, clean: String): Long =
        write {
            val now = clock()
            val active = dao.active(listId)
            dao.insertTask(
                TaskEntity(
                    listId = listId,
                    title = clean,
                    color = TaskPalette.next(active.map { it.color }),
                    position = dao.maxPosition(listId) + 1,
                    createdAt = now,
                    envyBaseline = now,
                ),
            )
        }

    suspend fun task(taskId: Long): TaskEntity? = dao.task(taskId)

    suspend fun editTask(taskId: Long, title: String, color: Int) = write {
        val t = dao.task(taskId) ?: return@write
        val clean = title.trim().ifEmpty { t.title }
        dao.updateTask(t.copy(title = clean, color = color))
    }

    suspend fun deleteTask(taskId: Long) = write { dao.deleteTask(taskId) }

    /**
     * One tap: open → in progress → done. Completing a task while another one objects
     * returns [CycleResult.Objection] unless [force] is set.
     */
    suspend fun cycle(taskId: Long, force: Boolean = false): CycleResult {
        val task = dao.task(taskId) ?: return CycleResult.Unchanged
        if (task.kind == TaskKind.REWARD) return enjoy(task)
        val next = EnvyEngine.nextStatus(task.status) ?: return CycleResult.Unchanged
        // Jealous tasks complain once: when you *start* another task.
        if (next == TaskStatus.IN_PROGRESS && !force) {
            val board = board(task.listId)
            val item = board.tasks.firstOrNull { it.id == taskId }
            val objector = EnvyEngine.objector(taskId, board.tasks, board.settings)
            if (item != null && objector != null) return CycleResult.Objection(item, objector)
        }
        write {
            val now = clock()
            db.withTransaction {
                val fresh = dao.task(taskId) ?: return@withTransaction
                if (fresh.status != task.status) return@withTransaction // changed meanwhile
                // Done is not final yet: the others only get jealous once the task is closed (see sweep).
                dao.updateTask(if (next == TaskStatus.DONE) fresh.copy(status = next, completedAt = now) else fresh.copy(status = next))
            }
        }
        return CycleResult.Changed
    }

    /**
     * A break is enjoyed with a single tap: it lights up and leaves like a closed task.
     * Tapping again within the grace period takes it back.
     */
    private suspend fun enjoy(task: TaskEntity): CycleResult {
        write {
            val t = dao.task(task.id) ?: return@write
            if (t.archivedAt != null) return@write
            val now = clock()
            dao.updateTask(
                if (t.archivePendingAt == null) {
                    t.copy(status = TaskStatus.DONE, completedAt = now, archivePendingAt = now)
                } else {
                    t.copy(status = TaskStatus.OPEN, completedAt = null, archivePendingAt = null)
                },
            )
        }
        scheduleSweep()
        return CycleResult.Changed
    }

    private val _kicks = MutableSharedFlow<Long>(extraBufferCapacity = 8)

    /** Ids of tasks that just shoved themselves to the top (for the little animation in the app). */
    val kicks: SharedFlow<Long> = _kicks.asSharedFlow()

    /**
     * Back to open. Finished but not yet closed tasks never counted for envy, so nothing to take back.
     * A completion from the last few minutes is treated as a mistake (the task keeps its own envy);
     * an older one (e.g. restored from the archive) counts and the chore starts a fresh round.
     */
    suspend fun reset(taskId: Long) = write {
        val t = dao.task(taskId) ?: return@write
        val now = clock()
        db.withTransaction {
            when (t.status) {
                TaskStatus.OPEN -> Unit
                TaskStatus.IN_PROGRESS -> dao.updateTask(t.copy(status = TaskStatus.OPEN))
                TaskStatus.DONE -> if (EnvyEngine.isUndo(t.completedAt, now)) {
                    t.completedAt?.let { dao.deleteCompletionsSince(t.id, it) }
                    dao.updateTask(t.copy(status = TaskStatus.OPEN, completedAt = null, archivePendingAt = null))
                } else {
                    dao.updateTask(
                        t.copy(status = TaskStatus.OPEN, completedAt = null, archivePendingAt = null, envyBaseline = now),
                    )
                }
            }
        }
    }

    // --- closing (archive) with a short grace period ---

    /** Tick (or untick within the grace period) the close-checkbox of a finished task. */
    suspend fun toggleClose(taskId: Long) {
        write {
            val t = dao.task(taskId) ?: return@write
            if (t.status != TaskStatus.DONE || t.archivedAt != null) return@write
            dao.updateTask(t.copy(archivePendingAt = if (t.archivePendingAt == null) clock() else null))
        }
        scheduleSweep()
    }

    /** Tick (or untick) "close all finished" for a list. */
    suspend fun toggleCloseAllDone(listId: Long) {
        write {
            val done = dao.active(listId).filter { it.status == TaskStatus.DONE && it.kind == TaskKind.TASK }
            if (done.isEmpty()) return@write
            val undo = done.any { it.archivePendingAt != null }
            val now = clock()
            dao.updateTasks(done.map { it.copy(archivePendingAt = if (undo) null else now) })
        }
        scheduleSweep()
    }

    /**
     * Archives every task whose grace period is over. Only now the completion counts: all other open
     * tasks of the list get jealous (several at once if several were closed), may climb a place or
     * kick themselves to the top. Returns true if some tasks are still pending.
     */
    suspend fun sweep(): Boolean {
        val outcome: SweepOutcome = write {
            val now = clock()
            val due = dao.pendingBefore(cutoff = now - CLOSE_GRACE_MS + 250)
            if (due.isEmpty()) return@write SweepOutcome()
            val before = due.map { it.listId }.distinct().associateWith { listId -> board(listId).tasks }
            val s = settings.current()
            val history = due.map { it.listId }.distinct().associateWith { listId ->
                dao.completions(listId).map { Completion(it.taskId, it.timestamp, it.kind) }
            }
            val xpBefore = dao.totalXp()
            db.withTransaction {
                dao.archive(due.map { it.id }, now)
                for (t in due) {
                    // Count each round of a chore once (also tasks finished before this rule existed).
                    val counted = t.completedAt != null && dao.completionsSince(t.id, t.completedAt) > 0
                    if (counted) continue
                    // The more jealous a task was when you finished it, the more XP it brings. Breaks bring none.
                    // The daily quest of the day you finished it brings double.
                    val base = EnvyEngine.xpForClosing(
                        t.id, t.kind, t.envyBaseline, t.completedAt, history[t.listId].orEmpty(), s,
                    )
                    val quest = dao.questOn(t.listId, dayOf(t.completedAt ?: now)) == t.id
                    val xp = if (quest) base * EnvyEngine.QUEST_XP_FACTOR else base
                    dao.insertCompletion(
                        CompletionEntity(taskId = t.id, listId = t.listId, timestamp = now, kind = t.kind, xp = xp),
                    )
                }
            }
            SweepOutcome(
                envyBefore = before.mapValues { (_, items) -> items.associate { it.id to it.envy } },
                levelFrom = EnvyEngine.progress(xpBefore).level,
                levelTo = EnvyEngine.progress(dao.totalXp()).level,
                rewardListId = due.firstOrNull { it.kind == TaskKind.TASK }?.listId,
            )
        }
        for ((listId, before) in outcome.envyBefore) rearrangeAfterClosing(listId, before)
        if (outcome.rewardListId != null && outcome.levelTo > outcome.levelFrom) {
            grantLevelUps(outcome.rewardListId, outcome.levelFrom, outcome.levelTo)
        }
        return dao.earliestPending() != null
    }

    private data class SweepOutcome(
        val envyBefore: Map<Long, Map<Long, Int>> = emptyMap(),
        val levelFrom: Int = 0,
        val levelTo: Int = 0,
        val rewardListId: Long? = null,
    )

    // --- daily quest ---

    /** Local calendar day of a moment, as epoch day. */
    private fun dayOf(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    fun today(): Long = dayOf(clock())

    /** Makes sure every list has drawn its quest for today (called at midnight, on start and from the widget). */
    suspend fun ensureQuests() {
        for (list in dao.lists()) ensureQuest(list.id)
    }

    /** One quest per list and day: drawn once; if the list is empty, as soon as it has a task. */
    suspend fun ensureQuest(listId: Long) {
        if (!settings.current().levels) return
        val today = today()
        if (dao.questOn(listId, today) != null) return // already drawn today (even if that task is gone now)
        drawQuest(listId, today, current = null, onlyIfNone = true)
    }

    /** In the app: draw today's quest again by the same rules. One reroll, a new one 3 days after using it. */
    suspend fun rerollQuest(listId: Long): RerollResult {
        val today = today()
        val left = EnvyEngine.rerollDaysLeft(settings.rerollUsedDay.first(), today)
        if (left > 0) return RerollResult.NotYet(left)
        val current = dao.questOn(listId, today)
        drawQuest(listId, today, current, onlyIfNone = false) ?: return RerollResult.NothingElse
        settings.setRerollUsed(today)
        return RerollResult.Done
    }

    private suspend fun drawQuest(listId: Long, today: Long, current: Long?, onlyIfNone: Boolean): Long? = write {
        if (onlyIfNone && dao.questOn(listId, today) != null) return@write null
        val candidates = dao.active(listId)
            .filter { it.kind == TaskKind.TASK && it.status != TaskStatus.DONE && it.archivePendingAt == null }
            .map { it.id }
        val history = dao.questsSince(listId, today - EnvyEngine.QUEST_LOCK_DAYS).map { QuestRecord(it.day, it.taskId) }
        val pick = EnvyEngine.pickQuest(candidates, history, today, current, random) ?: return@write null
        dao.insertQuest(QuestEntity(listId = listId, day = today, taskId = pick))
        pick
    }

    // --- levels & breaks ---

    private val _levelUps = MutableSharedFlow<LevelUp>(extraBufferCapacity = 4)

    /** Level-ups as they happen (for the celebration in the app). */
    val levelUps: SharedFlow<LevelUp> = _levelUps.asSharedFlow()

    /** Pending level-up the widget shows as a banner until it is tapped. */
    val celebration: Flow<Celebration?> = settings.celebration

    /** Every new level puts a break at a random spot in the list the work was done in. */
    private suspend fun grantLevelUps(listId: Long, from: Int, to: Int) {
        if (!settings.current().levels) return
        var last: LevelUp? = null
        for (level in (from + 1)..to) {
            val reward = EnvyEngine.pickReward(breakPool(), dao.recentRewardTitles(RECENT_BREAKS), random)
            if (reward != null) {
                write {
                    val now = clock()
                    val id = dao.insertTask(
                        TaskEntity(
                            listId = listId,
                            title = reward,
                            color = BREAK_GREEN,
                            position = dao.maxPosition(listId) + 1,
                            createdAt = now,
                            envyBaseline = now,
                            kind = TaskKind.REWARD,
                        ),
                    )
                    // Breaks pop up somewhere in the list, a little surprise while scrolling.
                    val others = dao.active(listId).map { it.id }.filter { it != id }
                    val order = others.toMutableList().apply { add(random.nextInt(others.size + 1), id) }
                    applyOrder(listId, order)
                }
            }
            last = LevelUp(level, reward, listId).also { _levelUps.tryEmit(it) }
        }
        last?.let { settings.setCelebration(Celebration(it.level, it.reward)) }
        refreshWidgets()
    }

    /** Active treats: the suggestions that are switched on, plus your own – all with the same chance. */
    private suspend fun breakPool(): List<String> {
        val catalog = context.resources.getStringArray(R.array.reward_catalog).toList()
        val off = settings.disabledBreaks.first()
        return catalog.filterIndexed { i, _ -> i !in off } + settings.customBreaks.first()
    }

    suspend fun clearCelebration() {
        settings.setCelebration(null)
        refreshWidgets()
    }

    private suspend fun rearrangeAfterClosing(listId: Long, envyBefore: Map<Long, Int>) {
        val board = board(listId)
        val change = EnvyEngine.afterClosing(envyBefore, board.tasks, board.settings, random) ?: return
        write { applyOrder(listId, change.order) }
        change.kicked?.let { _kicks.tryEmit(it) }
    }

    private fun scheduleSweep() {
        // Fast path while the process is alive …
        scope.launch {
            delay(CLOSE_GRACE_MS)
            if (sweep()) {
                delay(CLOSE_GRACE_MS)
                sweep()
            }
        }
        // … and a guaranteed path if the process dies (e.g. widget click while app is closed).
        WorkManager.getInstance(context).enqueueUniqueWork(
            ArchiveWorker.NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ArchiveWorker>()
                .setInitialDelay(CLOSE_GRACE_MS + 1_000, TimeUnit.MILLISECONDS)
                .build(),
        )
    }

    // --- archive ---

    suspend fun restore(taskId: Long) = write {
        val t = dao.task(taskId) ?: return@write
        dao.updateTask(t.copy(archivedAt = null, archivePendingAt = null, position = dao.maxPosition(t.listId) + 1))
    }

    suspend fun clearArchive(listId: Long) = write { dao.clearArchive(listId) }

    // --- ordering ---

    /** A task picked in the widget, waiting for a tap on its new place. */
    data class Placing(val taskId: Long, val listId: Long)

    private val _placing = MutableStateFlow<Placing?>(null)
    val placing: StateFlow<Placing?> = _placing.asStateFlow()

    /** Widget move mode: the next tap on a row decides where [taskId] goes. */
    suspend fun startPlacing(taskId: Long) {
        val t = dao.task(taskId) ?: return
        _placing.value = Placing(t.id, t.listId)
        refreshWidgets()
    }

    suspend fun cancelPlacing() {
        _placing.value = null
        refreshWidgets()
    }

    /** Puts [taskId] where [targetId] is now and leaves move mode. */
    suspend fun placeAt(taskId: Long, targetId: Long) {
        _placing.value = null
        reorderWith(taskId) { ids -> EnvyEngine.moveTo(ids, taskId, targetId) }
    }

    suspend fun moveToTop(taskId: Long) = reorderWith(taskId) { ids -> EnvyEngine.moveToTop(ids, taskId) }

    suspend fun moveBy(taskId: Long, delta: Int) = reorderWith(taskId) { ids -> EnvyEngine.moveBy(ids, taskId, delta) }

    suspend fun reorder(listId: Long, orderedIds: List<Long>) = write { applyOrder(listId, orderedIds) }

    suspend fun sortByEnvy(listId: Long) {
        val ids = EnvyEngine.sortByEnvy(board(listId).tasks)
        write { applyOrder(listId, ids) }
    }

    private suspend fun reorderWith(taskId: Long, transform: (List<Long>) -> List<Long>) = write {
        val t = dao.task(taskId) ?: return@write
        applyOrder(t.listId, transform(dao.active(t.listId).map { it.id }))
    }

    private suspend fun applyOrder(listId: Long, orderedIds: List<Long>) {
        val byId = dao.active(listId).associateBy { it.id }
        val ordered = orderedIds.mapNotNull { byId[it] } + byId.values.filter { it.id !in orderedIds }
        dao.updateTasks(ordered.mapIndexed { i, t -> t.copy(position = i) })
    }

    // --- helpers ---

    private suspend fun <T> write(block: suspend () -> T): T {
        val result = writeLock.withLock { block() }
        refreshWidgets()
        return result
    }

    suspend fun refreshWidgets() {
        runCatching { TaskListWidget().updateAll(context) }
    }

    companion object {
        const val CLOSE_GRACE_MS = 2_500L

        /** Breaks among the newest this many (open or enjoyed) are not picked again. */
        private const val RECENT_BREAKS = 5

        const val BREAK_GREEN = 0xFF3FA34D.toInt()

        fun buildItems(tasks: List<TaskEntity>, completions: List<CompletionEntity>, s: EnvySettings): List<TaskItem> {
            val events = completions.map { Completion(it.taskId, it.timestamp, it.kind) }
            return tasks.map { t ->
                val envy = EnvyEngine.envyOf(t.id, t.status, t.envyBaseline, events, t.kind)
                val thresholds = EnvyEngine.thresholdsFor(t.id, t.envyBaseline, s)
                TaskItem(
                    id = t.id,
                    listId = t.listId,
                    title = t.title,
                    color = t.color,
                    status = t.status,
                    position = t.position,
                    envy = envy,
                    level = EnvyEngine.level(envy, s, thresholds),
                    archivePending = t.archivePendingAt != null,
                    completedAt = t.completedAt,
                    thresholds = thresholds,
                    kind = t.kind,
                )
            }
        }
    }
}
