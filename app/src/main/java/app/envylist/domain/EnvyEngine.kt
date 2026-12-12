package app.envylist.domain

import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Pure rules of the envy game.
 *
 * Envy is never stored. A task's envy is the number of completions of *other* tasks in the
 * same list since its baseline (creation, or the last time it was restarted as a recurring chore).
 * A completion only counts once the finished task is closed (moved to the archive), so ticking
 * something off by mistake and taking it back costs nobody anything.
 */
object EnvyEngine {

    /** Resetting a task completed less than this long ago counts as "undo" rather than "do it again". */
    const val UNDO_WINDOW_MS: Long = 10 * 60 * 1000L

    /** A closed subtask calms its own group by this many points. */
    const val SUBTASK_CALM = 2

    /**
     * Every closed task of the list adds a point, every enjoyed break takes one away again
     * (never below zero, so calm can't be saved up). Breaks themselves are never jealous.
     * A task with subtasks is one group with one envy: its own closed subtasks calm it
     * by [SUBTASK_CALM] instead of making it jealous (for everybody else they count as usual).
     */
    fun envyOf(
        taskId: Long,
        status: TaskStatus,
        baseline: Long,
        completions: List<Completion>,
        kind: TaskKind = TaskKind.TASK,
    ): Int {
        if (status == TaskStatus.DONE || kind == TaskKind.REWARD) return 0
        return completions
            .filter { it.taskId != taskId && it.timestamp > baseline }
            .sortedBy { it.timestamp }
            .fold(0) { envy, c ->
                when {
                    c.kind == TaskKind.REWARD -> (envy - 1).coerceAtLeast(0)
                    c.groupId == taskId -> (envy - SUBTASK_CALM).coerceAtLeast(0)
                    else -> envy + 1
                }
            }
    }

    // --- levels & XP ---

    /** XP needed for the first levels (1→2, 2→3, …): the first ones come quickly. */
    val LEVEL_COSTS = listOf(20, 28, 38, 48)

    /** XP needed to get from [level] to the next one; after the first few it stays the same. */
    fun xpToNext(level: Int): Int = LEVEL_COSTS.getOrElse(level - 1) { LEVEL_COSTS.last() }

    /** XP for closing a task: the more jealous it was, the more it is worth (calm 5 … objection 19). */
    fun xpFor(level: EnvyLevel): Int = when (level) {
        EnvyLevel.CALM -> 5
        EnvyLevel.MILD -> 8
        EnvyLevel.ANNOYED -> 11
        EnvyLevel.ANGRY -> 14
        EnvyLevel.OBJECTION -> 19
    }

    /**
     * XP for closing a finished task. A finished task is no longer jealous, so what counts is how
     * jealous it was at the moment you finished it. Breaks bring no XP.
     */
    fun xpForClosing(
        taskId: Long,
        kind: TaskKind,
        baseline: Long,
        completedAt: Long?,
        completions: List<Completion>,
        settings: EnvySettings,
    ): Int {
        if (kind == TaskKind.REWARD) return 0
        val until = completedAt ?: Long.MAX_VALUE
        val envy = envyOf(taskId, TaskStatus.OPEN, baseline, completions.filter { it.timestamp <= until }, kind)
        return xpFor(level(envy, settings, thresholdsFor(taskId, baseline, settings)).let {
            if (settings.enabled) it else EnvyLevel.CALM
        })
    }

    // --- daily quest ---

    /** A task that was the daily quest is not picked again for this many days. */
    const val QUEST_LOCK_DAYS = 3

    /** With fewer open tasks than this the lock is lifted (there would hardly be anything left to pick). */
    const val QUEST_LOCK_MIN_OPEN = 4

    /** A used reroll comes back after this many days; you never hold more than one. */
    const val REROLL_EVERY_DAYS = 3

    /** Closing the daily quest is worth this many times the usual XP. */
    const val QUEST_XP_FACTOR = 2

    /**
     * Picks a list's daily quest among its open [candidates], completely at random – except tasks that were
     * the quest within the last [QUEST_LOCK_DAYS] days (or earlier today, before a reroll). With fewer than
     * [QUEST_LOCK_MIN_OPEN] open tasks that lock is lifted, but yesterday's quest is still avoided if anything
     * else is open. [current] (the quest being rerolled) is never picked again. Null when nothing is open.
     */
    fun pickQuest(
        candidates: List<Long>,
        history: List<QuestRecord>,
        today: Long,
        current: Long?,
        random: Random,
    ): Long? {
        val open = candidates.distinct() - setOfNotNull(current)
        if (open.isEmpty()) return null
        val yesterday = history.filter { it.day == today - 1 }.map { it.taskId }.toSet()
        val locked = history.filter { it.day in (today - QUEST_LOCK_DAYS)..today }.map { it.taskId }.toSet()
        val pool = if (candidates.distinct().size >= QUEST_LOCK_MIN_OPEN) open - locked else open - yesterday
        val from = pool.ifEmpty { (open - yesterday).ifEmpty { open } }
        return from[random.nextInt(from.size)]
    }

    /** Days until the next reroll is available; 0 means you have one now. Everyone starts with one. */
    fun rerollDaysLeft(usedDay: Long?, today: Long): Int =
        if (usedDay == null) 0 else (REROLL_EVERY_DAYS - (today - usedDay)).coerceAtLeast(0).toInt()

    fun progress(totalXp: Int): Progress = Progress(totalXp.coerceAtLeast(0))

    /**
     * Picks the next treat: random, but not one that is open right now or was among the most recent
     * ones. With a small pool the rule loosens (at least no direct repeat); with a single treat it is
     * always that one. Null when no treat is active at all.
     */
    fun pickReward(pool: List<String>, recent: List<String>, random: Random): String? {
        val choices = pool.distinct()
        if (choices.isEmpty()) return null
        val fresh = choices - recent.toSet()
        val notLast = choices - recent.take(1).toSet()
        val from = fresh.ifEmpty { notLast.ifEmpty { choices } }
        return from[random.nextInt(from.size)]
    }

    fun level(envy: Int, settings: EnvySettings, thresholds: Thresholds = settings.average): EnvyLevel = when {
        !settings.enabled -> EnvyLevel.CALM
        envy >= thresholds.objection -> EnvyLevel.OBJECTION
        envy >= thresholds.level3 -> EnvyLevel.ANGRY
        envy >= thresholds.level2 -> EnvyLevel.ANNOYED
        envy >= thresholds.level1 -> EnvyLevel.MILD
        else -> EnvyLevel.CALM
    }

    /** Each step between two levels may be this much shorter or longer for a given task (0.5 = ±50 %). */
    const val STEP_VARIANCE = 0.5

    /**
     * A task's own schedule, rolled once from its id and the start of its current round: every step
     * between two levels is the user's step ±[STEP_VARIANCE] (a step of 10 becomes 5–15). Tasks added
     * together therefore don't all get jealous in sync. Stable across redraws, re-rolled when a chore
     * starts a fresh round.
     */
    fun thresholdsFor(taskId: Long, baseline: Long, settings: EnvySettings): Thresholds {
        val random = Random(taskId * 1_000_003L xor baseline)
        val range = stepRange(settings.step)
        var reached = 0
        val rolled = List(4) {
            reached += random.nextInt(range.first, range.last + 1)
            reached
        }
        return Thresholds(rolled[0], rolled[1], rolled[2], rolled[3])
    }

    /** The possible size of one step for a given average step (10 → 5..15). */
    fun stepRange(step: Int): IntRange {
        val s = step.coerceAtLeast(1)
        val low = (s * (1 - STEP_VARIANCE)).roundToInt().coerceAtLeast(1)
        val high = (s * (1 + STEP_VARIANCE)).roundToInt().coerceAtLeast(low)
        return low..high
    }

    /** Share of the times a task at objection level actually speaks up. Rarely enough not to nag. */
    const val OBJECTION_CHANCE = 0.2

    /**
     * Next status for a tap: one tap and it's done (closing it with the checkbox confirms it).
     * `null` means a tap does nothing (done tasks need an explicit reset).
     * IN_PROGRESS is no longer used (since 1.6); old rows were turned back into OPEN.
     */
    fun nextStatus(current: TaskStatus): TaskStatus? = when (current) {
        TaskStatus.OPEN, TaskStatus.IN_PROGRESS -> TaskStatus.DONE
        TaskStatus.DONE -> null
    }

    /**
     * The task that raises an objection when [taskId] is about to be completed,
     * i.e. the most envious other unfinished task at or above the objection threshold.
     */
    fun objector(
        taskId: Long,
        tasks: List<TaskItem>,
        settings: EnvySettings,
        chance: Double = OBJECTION_CHANCE,
    ): TaskItem? {
        if (!settings.enabled) return null
        // Working on a task that is itself at objection level is always fine: nobody complains.
        // A subtask belongs to its group, so what counts is the group's envy.
        val self = tasks.firstOrNull { it.id == taskId }
        val group = self?.parentId?.let { p -> tasks.firstOrNull { it.id == p } } ?: self
        if (self != null && self.isReward) return null // breaks are always fine
        if (group != null && group.level == EnvyLevel.OBJECTION) return null
        val groupId = group?.id ?: taskId
        val candidate = tasks
            .filter { it.id != groupId && !it.isSubtask && !it.isReward && it.status != TaskStatus.DONE && it.level == EnvyLevel.OBJECTION }
            .sortedWith(compareByDescending<TaskItem> { it.envy }.thenBy { it.position })
            .firstOrNull() ?: return null
        return if (speaksUp(candidate, taskId, chance)) candidate else null
    }

    /**
     * Whether [objector] complains about [taskId] right now. Decided by a dice that stays the same
     * until something is closed again, so the widget (which decides when drawing) and the app agree.
     */
    private fun speaksUp(objector: TaskItem, taskId: Long, chance: Double): Boolean {
        if (chance >= 1.0) return true
        val seed = objector.id * 7_919L + taskId * 104_729L + objector.envy * 1_299_709L
        return Random(seed).nextDouble() < chance
    }

    /**
     * Whether tapping [task] would tick it off while another task objects. Jealous tasks complain
     * once, on that tap; closing it afterwards (the checkbox) never brings a second complaint.
     */
    fun wouldObject(
        task: TaskItem,
        tasks: List<TaskItem>,
        settings: EnvySettings,
        chance: Double = OBJECTION_CHANCE,
    ): TaskItem? =
        if (nextStatus(task.status) == TaskStatus.DONE) objector(task.id, tasks, settings, chance) else null

    /** A task this many points beyond the objection level pushes itself to the top again. */
    const val KICK_EVERY = 3

    /** How many kicks a task has "earned" with this much envy (one every [KICK_EVERY] points past objection). */
    private fun kickStep(envy: Int, objectionAt: Int): Int =
        if (envy > objectionAt) (envy - objectionAt) / KICK_EVERY else 0

    /**
     * After tasks were closed: the most envious task that just passed one of its kick points
     * (every [KICK_EVERY] points beyond the threshold) shoves itself to the top, unless it is already there.
     * Several tasks may be closed at once, so envy can jump over a kick point; crossing it counts.
     */
    fun kicker(envyBefore: Map<Long, Int>, all: List<TaskItem>, settings: EnvySettings): TaskItem? {
        if (!settings.enabled) return null
        val tasks = all.filter { !it.isSubtask } // subtasks always travel with their group
        val candidate = tasks
            .filter { it.status != TaskStatus.DONE && !it.isReward }
            .filter { kickStep(it.envy, it.thresholds.objection) > kickStep(envyBefore[it.id] ?: it.envy, it.thresholds.objection) }
            .sortedWith(compareByDescending<TaskItem> { it.envy }.thenBy { it.position })
            .firstOrNull() ?: return null
        val first = tasks.minByOrNull { it.position }
        return if (first?.id == candidate.id) null else candidate
    }

    /** Chance per new envy point that a jealous task sneaks one place up. Small on purpose: only now and then. */
    fun climbChance(level: EnvyLevel): Double = when (level) {
        EnvyLevel.CALM -> 0.0
        EnvyLevel.MILD -> 0.015
        EnvyLevel.ANNOYED -> 0.03
        EnvyLevel.ANGRY -> 0.05
        EnvyLevel.OBJECTION -> 0.075
    }

    /** Result of [afterClosing]: the new order, the task that kicked itself to the top and those that climbed. */
    data class Rearrangement(val order: List<Long>, val kicked: Long?, val climbed: Set<Long>)

    /**
     * What happens to the order once finished tasks were closed and the others got jealous:
     * every jealous task rolls the dice once per new envy point and, with a small chance that grows with
     * its level, climbs **one** place (never past a more jealous unfinished task). A task passing a kick
     * point goes straight to the top instead. Returns null when nothing moves.
     * Only top-level tasks move (and are in the order); subtasks stay with their group.
     */
    fun afterClosing(
        envyBefore: Map<Long, Int>,
        all: List<TaskItem>,
        settings: EnvySettings,
        random: Random,
    ): Rearrangement? {
        if (!settings.enabled) return null
        val tasks = all.filter { !it.isSubtask }
        val kicked = kicker(envyBefore, tasks, settings)
        val order = tasks.sortedBy { it.position }.toMutableList()
        val climbed = mutableSetOf<Long>()
        for (i in 1 until order.size) {
            val task = order[i]
            if (task.status == TaskStatus.DONE || task.isReward || task.id == kicked?.id) continue
            val gained = task.envy - (envyBefore[task.id] ?: task.envy)
            if (gained <= 0) continue
            val chance = climbChance(task.level)
            if ((1..gained).none { random.nextDouble() < chance }) continue
            val above = order[i - 1]
            if (above.id in climbed) continue // it just climbed itself, don't push it back down
            if (above.status != TaskStatus.DONE && above.envy > task.envy) continue
            order[i - 1] = task
            order[i] = above
            climbed += task.id
        }
        var ids = order.map { it.id }
        if (kicked != null) ids = moveToTop(ids, kicked.id)
        return if (kicked == null && climbed.isEmpty()) null else Rearrangement(ids, kicked?.id, climbed)
    }

    // --- subtasks ---

    /** A task with subtasks can only be finished once all of them are done. */
    fun blockedBySubtasks(task: TaskItem, tasks: List<TaskItem>): Boolean =
        !task.isSubtask && nextStatus(task.status) == TaskStatus.DONE &&
            tasks.any { it.parentId == task.id && it.status != TaskStatus.DONE }

    /**
     * Display order: top-level tasks by position, each directly followed by its subtasks (by position).
     * A subtask whose parent is not in the list (should not happen) is shown at the end rather than lost.
     */
    fun <T> grouped(items: List<T>, id: (T) -> Long, parent: (T) -> Long?, position: (T) -> Int): List<T> {
        val top = items.filter { parent(it) == null }.sortedBy(position)
        val children = items.filter { parent(it) != null }.groupBy { parent(it)!! }
        val topIds = top.map(id).toSet()
        val orphans = children.filterKeys { it !in topIds }.values.flatten().sortedBy(position)
        return top.flatMap { t -> listOf(t) + children[id(t)].orEmpty().sortedBy(position) } + orphans
    }

    fun isUndo(completedAt: Long?, now: Long): Boolean =
        completedAt != null && now - completedAt in 0..UNDO_WINDOW_MS

    // --- ordering helpers (operate on ids in display order) ---

    /** Puts [id] where [targetId] is: moving down it lands below the target, moving up above it. */
    fun moveTo(ids: List<Long>, id: Long, targetId: Long): List<Long> {
        val from = ids.indexOf(id)
        val to = ids.indexOf(targetId)
        if (from < 0 || to < 0 || from == to) return ids
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun moveToTop(ids: List<Long>, id: Long): List<Long> =
        if (id !in ids) ids else listOf(id) + ids.filter { it != id }

    fun moveBy(ids: List<Long>, id: Long, delta: Int): List<Long> {
        val from = ids.indexOf(id)
        if (from < 0) return ids
        val to = (from + delta).coerceIn(0, ids.lastIndex)
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Breaks on top, then unfinished tasks by envy (most jealous first), finished tasks keep their order at the bottom. */
    fun sortByEnvy(tasks: List<TaskItem>): List<Long> {
        val (done, open) = tasks.filter { !it.isSubtask }.sortedBy { it.position }.partition { it.status == TaskStatus.DONE }
        val (breaks, work) = open.partition { it.isReward }
        return breaks.map { it.id } + work.sortedByDescending { it.envy }.map { it.id } + done.map { it.id }
    }
}
