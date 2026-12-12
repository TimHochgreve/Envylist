package app.envylist.domain

/** Lifecycle of a task: one tap moves it one step forward. */
enum class TaskStatus { OPEN, IN_PROGRESS, DONE }

/** A normal task, or a break (a green "reward" task you get for levelling up). */
enum class TaskKind { TASK, REWARD }

/** How jealous a task currently is, derived from its envy points and the user's thresholds. */
enum class EnvyLevel { CALM, MILD, ANNOYED, ANGRY, OBJECTION }

/**
 * Envy settings. [step] is how many closed tasks a task needs on average to reach its next level;
 * every task rolls its own steps around it (see [EnvyEngine.thresholdsFor]).
 */
data class EnvySettings(
    val enabled: Boolean = true,
    val step: Int = 10,
    /** Level bar, XP and breaks for every level-up. */
    val levels: Boolean = true,
) {
    /** Where an average task reaches each level. */
    val average: Thresholds get() = Thresholds(step, 2 * step, 3 * step, 4 * step)

    companion object {
        const val MIN_STEP = 1
        const val MAX_STEP = 30
    }
}

/** Envy points at which one particular task reaches each level. */
data class Thresholds(val level1: Int, val level2: Int, val level3: Int, val objection: Int)

/** A task as shown in the app and the widget, including its derived envy. */
data class TaskItem(
    val id: Long,
    val listId: Long,
    val title: String,
    val color: Int,
    val status: TaskStatus,
    val position: Int,
    val envy: Int,
    val level: EnvyLevel,
    val archivePending: Boolean,
    val completedAt: Long?,
    /** This task's own schedule: when it reaches which level. */
    val thresholds: Thresholds,
    val kind: TaskKind = TaskKind.TASK,
    /**
     * Set for a subtask: the task it belongs to. Subtasks have no envy of their own (envy 0), the group shares
     * one; a subtask's [level] is its group's, so it can wear the group's colour.
     */
    val parentId: Long? = null,
    /** A subtask that was closed (counted) but stays visible, ticked off, until its group is done. */
    val closed: Boolean = false,
) {
    val isReward: Boolean get() = kind == TaskKind.REWARD
    val isSubtask: Boolean get() = parentId != null

    /** The task whose envy counts for this one: its parent for a subtask, itself otherwise. */
    val groupId: Long get() = parentId ?: id
}

/**
 * A closed task (makes the others jealous) or an enjoyed break (calms them).
 * [groupId] is set for a closed subtask: its own group calms down instead of getting jealous.
 */
data class Completion(
    val taskId: Long,
    val timestamp: Long,
    val kind: TaskKind = TaskKind.TASK,
    val groupId: Long? = null,
)

/** On [day] (epoch day, local time) task [taskId] was a list's daily quest. */
data class QuestRecord(val day: Long, val taskId: Long)

/** The player's level, derived from all XP ever earned. */
data class Progress(val totalXp: Int) {
    val level: Int
    val xpInLevel: Int
    val xpPerLevel: Int

    init {
        var level = 1
        var rest = totalXp.coerceAtLeast(0)
        while (rest >= EnvyEngine.xpToNext(level)) {
            rest -= EnvyEngine.xpToNext(level)
            level++
        }
        this.level = level
        xpInLevel = rest
        xpPerLevel = EnvyEngine.xpToNext(level)
    }

    val fraction: Float get() = xpInLevel / xpPerLevel.toFloat()
}
