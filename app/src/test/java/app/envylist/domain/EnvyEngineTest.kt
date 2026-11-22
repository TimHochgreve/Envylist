package app.envylist.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvyEngineTest {

    private val settings = EnvySettings(level1 = 5, level2 = 10, level3 = 15, objection = 20)

    private fun item(id: Long, envy: Int, status: TaskStatus = TaskStatus.OPEN, position: Int = id.toInt()) =
        TaskItem(
            id = id, listId = 1, title = "t$id", color = 0, status = status, position = position,
            envy = envy, level = EnvyEngine.level(envy, settings), archivePending = false, completedAt = null,
        )

    @Test
    fun envyCountsOnlyOtherCompletionsAfterBaseline() {
        val completions = listOf(
            Completion(taskId = 2, timestamp = 50),   // before baseline
            Completion(taskId = 2, timestamp = 150),
            Completion(taskId = 3, timestamp = 200),
            Completion(taskId = 1, timestamp = 250),  // own completion never counts
        )
        assertEquals(2, EnvyEngine.envyOf(1, TaskStatus.OPEN, baseline = 100, completions = completions))
        assertEquals(2, EnvyEngine.envyOf(1, TaskStatus.IN_PROGRESS, baseline = 100, completions = completions))
    }

    @Test
    fun doneTasksAreNeverJealous() {
        val completions = listOf(Completion(2, 150), Completion(3, 200))
        assertEquals(0, EnvyEngine.envyOf(1, TaskStatus.DONE, baseline = 0, completions = completions))
    }

    @Test
    fun levelsFollowThresholds() {
        assertEquals(EnvyLevel.CALM, EnvyEngine.level(4, settings))
        assertEquals(EnvyLevel.MILD, EnvyEngine.level(5, settings))
        assertEquals(EnvyLevel.ANNOYED, EnvyEngine.level(10, settings))
        assertEquals(EnvyLevel.ANGRY, EnvyEngine.level(15, settings))
        assertEquals(EnvyLevel.OBJECTION, EnvyEngine.level(20, settings))
        assertEquals(EnvyLevel.CALM, EnvyEngine.level(99, settings.copy(enabled = false)))
    }

    @Test
    fun statusCyclesForwardAndStopsAtDone() {
        assertEquals(TaskStatus.IN_PROGRESS, EnvyEngine.nextStatus(TaskStatus.OPEN))
        assertEquals(TaskStatus.DONE, EnvyEngine.nextStatus(TaskStatus.IN_PROGRESS))
        assertNull(EnvyEngine.nextStatus(TaskStatus.DONE))
    }

    @Test
    fun mostEnviousOtherTaskObjects() {
        val tasks = listOf(item(1, 0), item(2, 21), item(3, 25), item(4, 30, TaskStatus.DONE))
        assertEquals(3L, EnvyEngine.objector(1, tasks, settings)?.id)
        // a task that is itself at objection level may always be completed, nobody complains
        assertNull(EnvyEngine.objector(3, tasks, settings))
        assertNull(EnvyEngine.objector(2, tasks, settings))
        assertNull(EnvyEngine.objector(1, tasks, settings.copy(enabled = false)))
        assertNull(EnvyEngine.objector(1, listOf(item(1, 0), item(2, 19)), settings))
    }

    @Test
    fun objectionOnlyOnceWhenStartingAnotherTask() {
        val tasks = listOf(item(1, 0, TaskStatus.OPEN), item(2, 0, TaskStatus.IN_PROGRESS), item(3, 22))
        assertEquals(3L, EnvyEngine.wouldObject(tasks[0], tasks, settings)?.id) // starting → complains
        assertNull(EnvyEngine.wouldObject(tasks[1], tasks, settings))            // finishing → no second time
    }

    @Test
    fun longObjectingTaskKicksItselfToTheTop() {
        // objection = 20, kicks at 23, 26, ...
        val kicking = listOf(item(1, 0, position = 0), item(2, 23, position = 3), item(3, 21, position = 1))
        assertEquals(2L, EnvyEngine.kicker(mapOf(2L to 22, 3L to 20), kicking, settings)?.id)
        // not on the in-between points
        assertNull(EnvyEngine.kicker(mapOf(2L to 21), listOf(item(1, 0, position = 0), item(2, 22, position = 3)), settings))
        // already on top → nothing to do
        assertNull(EnvyEngine.kicker(mapOf(2L to 22), listOf(item(2, 23, position = 0), item(1, 0, position = 1)), settings))
        // exactly at the threshold it only objects, it does not kick yet
        assertNull(EnvyEngine.kicker(mapOf(2L to 19), listOf(item(1, 0, position = 0), item(2, 20, position = 1)), settings))
        // closing several at once jumps over a kick point: still kicks
        assertEquals(2L, EnvyEngine.kicker(mapOf(2L to 21), listOf(item(1, 0, position = 0), item(2, 24, position = 1)), settings)?.id)
        // no new envy → no kick, even on a kick point
        assertNull(EnvyEngine.kicker(mapOf(2L to 23), listOf(item(1, 0, position = 0), item(2, 23, position = 1)), settings))
    }

    /** A dice that always rolls the given value. */
    private fun dice(value: Double) = object : kotlin.random.Random() {
        override fun nextBits(bitCount: Int) = 0
        override fun nextDouble() = value
    }

    @Test
    fun jealousTasksClimbOnePlaceNowAndThen() {
        val tasks = listOf(item(1, 2, position = 0), item(2, 3, position = 1), item(3, 12, position = 2))
        val before = mapOf(1L to 1, 2L to 2, 3L to 11)
        // lucky roll: the annoyed task climbs exactly one place, calm tasks never move
        val lucky = EnvyEngine.afterClosing(before, tasks, settings, dice(0.0))!!
        assertEquals(listOf(1L, 3L, 2L), lucky.order)
        assertEquals(setOf(3L), lucky.climbed)
        // unlucky roll: nothing moves
        assertNull(EnvyEngine.afterClosing(before, tasks, settings, dice(0.99)))
        // without new envy there is nothing to roll for
        assertNull(EnvyEngine.afterClosing(tasks.associate { it.id to it.envy }, tasks, settings, dice(0.0)))
    }

    @Test
    fun climbingNeverPassesAMoreJealousTask() {
        val tasks = listOf(item(1, 14, position = 0), item(2, 12, position = 1))
        assertNull(EnvyEngine.afterClosing(mapOf(1L to 13, 2L to 11), tasks, settings, dice(0.0)))
    }

    @Test
    fun moreJealousMeansMoreLikely() {
        val chances = EnvyLevel.entries.map(EnvyEngine::climbChance)
        assertEquals(chances.sorted(), chances)
        assertEquals(0.0, chances.first(), 0.0)
        assertTrue(chances.last() <= 0.2) // only now and then
    }

    @Test
    fun kickBeatsClimbing() {
        val tasks = listOf(item(1, 0, position = 0), item(2, 12, position = 1), item(3, 23, position = 2))
        val change = EnvyEngine.afterClosing(mapOf(2L to 11, 3L to 22), tasks, settings, dice(0.0))!!
        assertEquals(3L, change.kicked)
        assertEquals(3L, change.order.first())
    }

    @Test
    fun undoWindow() {
        assertTrue(EnvyEngine.isUndo(completedAt = 1_000, now = 1_000 + 60_000))
        assertFalse(EnvyEngine.isUndo(completedAt = 1_000, now = 1_000 + EnvyEngine.UNDO_WINDOW_MS + 1))
        assertFalse(EnvyEngine.isUndo(completedAt = null, now = 5))
    }

    @Test
    fun ordering() {
        val ids = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(3L, 1L, 2L, 4L), EnvyEngine.moveToTop(ids, 3))
        assertEquals(listOf(1L, 3L, 2L, 4L), EnvyEngine.moveBy(ids, 3, -1))
        assertEquals(listOf(1L, 2L, 4L, 3L), EnvyEngine.moveBy(ids, 3, +1))
        assertEquals(ids, EnvyEngine.moveBy(ids, 1, -1))
        assertEquals(ids, EnvyEngine.moveBy(ids, 4, +5))
    }

    @Test
    fun sortByEnvyKeepsDoneAtBottom() {
        val tasks = listOf(item(1, 2), item(2, 9, TaskStatus.DONE), item(3, 7), item(4, 7))
        assertEquals(listOf(3L, 4L, 1L, 2L), EnvyEngine.sortByEnvy(tasks))
    }

    @Test
    fun paletteSpreadsColors() {
        val c = TaskPalette.colors
        assertEquals(c[0], TaskPalette.next(emptyList()))
        assertEquals(c[1], TaskPalette.next(listOf(c[0])))
        assertEquals(c[0], TaskPalette.next(c))
    }
}
