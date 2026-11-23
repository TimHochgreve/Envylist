package app.envylist.domain

/** Lifecycle of a task: one tap moves it one step forward. */
enum class TaskStatus { OPEN, IN_PROGRESS, DONE }

/** How jealous a task currently is, derived from its envy points and the user's thresholds. */
enum class EnvyLevel { CALM, MILD, ANNOYED, ANGRY, OBJECTION }

/**
 * Envy settings. [step] is how many closed tasks a task needs on average to reach its next level;
 * every task rolls its own steps around it (see [EnvyEngine.thresholdsFor]).
 */
data class EnvySettings(
    val enabled: Boolean = true,
    val step: Int = 10,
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
)

/** A completion that made the other tasks of the list jealous. */
data class Completion(val taskId: Long, val timestamp: Long)
