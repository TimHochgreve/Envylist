package app.envylist.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvyEngineTest {

    private val settings = EnvySettings(step = 5) // levels at 5 / 10 / 15 / 20 for an average task

    private fun item(
        id: Long,
        envy: Int,
        status: TaskStatus = TaskStatus.OPEN,
        position: Int = id.toInt(),
        kind: TaskKind = TaskKind.TASK,
        parentId: Long? = null,
    ) =
        TaskItem(
            id = id, listId = 1, title = "t$id", color = 0, status = status, position = position,
            envy = envy, level = EnvyEngine.level(envy, settings), archivePending = false, completedAt = null,
            thresholds = settings.average, kind = kind, parentId = parentId,
        )

    // --- subtasks ---

    @Test
    fun closedSubtasksCalmTheirGroupByTwoAndMakeTheOthersJealous() {
        // task 1 has subtasks 11 and 12; task 2 is another task
        val completions = listOf(
            Completion(taskId = 5, timestamp = 10),                 // some other task: +1 for 1 and 2
            Completion(taskId = 6, timestamp = 20),                 // +1 → 1 is at 2
            Completion(taskId = 7, timestamp = 30),                 // +1 → 3
            Completion(taskId = 11, timestamp = 40, groupId = 1),   // own subtask: 1 calms to 1, 2 gets +1
            Completion(taskId = 12, timestamp = 50, groupId = 1),   // own subtask: never below 0
            Completion(taskId = 8, timestamp = 60),                 // +1
        )
        assertEquals(1, EnvyEngine.envyOf(1, TaskStatus.OPEN, baseline = 0, completions = completions))
        assertEquals(6, EnvyEngine.envyOf(2, TaskStatus.OPEN, baseline = 0, completions = completions))
        // closing the main task itself counts for the others only
        val withMain = completions + Completion(taskId = 1, timestamp = 70)
        assertEquals(1, EnvyEngine.envyOf(1, TaskStatus.OPEN, baseline = 0, completions = withMain))
        assertEquals(7, EnvyEngine.envyOf(2, TaskStatus.OPEN, baseline = 0, completions = withMain))
    }

    @Test
    fun aSubtaskIsWorthWhatItsGroupIsWorth() {
        // the group (task 1) got angry from 15 other completions, then a subtask is finished
        val completions = (1..15).map { Completion(taskId = 100L + it, timestamp = it.toLong()) }
        val xp = EnvyEngine.xpForClosing(1, TaskKind.TASK, 0, completedAt = 20, completions = completions, settings = settings)
        assertEquals(EnvyEngine.xpFor(EnvyEngine.level(15, settings, EnvyEngine.thresholdsFor(1, 0, settings))), xp)
        assertTrue(xp > EnvyEngine.xpFor(EnvyLevel.CALM))
    }

    @Test
    fun theMainTaskIsTickedOffLast() {
        val main = item(1, 0)
        val open = listOf(main, item(11, 0, parentId = 1), item(12, 0, TaskStatus.DONE, parentId = 1))
        assertTrue(EnvyEngine.blockedBySubtasks(main, open))
        val allDone = listOf(main, item(11, 0, TaskStatus.DONE, parentId = 1), item(12, 0, TaskStatus.DONE, parentId = 1))
        assertFalse(EnvyEngine.blockedBySubtasks(main, allDone))
        // tasks without subtasks are never blocked, and neither are subtasks
        assertFalse(EnvyEngine.blockedBySubtasks(item(2, 0), open))
        assertFalse(EnvyEngine.blockedBySubtasks(open[1], open))
    }

    @Test
    fun subtasksFollowTheirTaskAndOnlyGroupsMove() {
        val tasks = listOf(
            item(2, 3, position = 1),
            item(11, 0, parentId = 1, position = 1),
            item(1, 9, position = 0),
            item(10, 0, parentId = 1, position = 0),
        )
        val order = EnvyEngine.grouped(tasks, { it.id }, { it.parentId }, { it.position }).map { it.id }
        assertEquals(listOf(1L, 10L, 11L, 2L), order)
        // sorting and climbing only ever deal with whole groups
        assertEquals(listOf(1L, 2L), EnvyEngine.sortByEnvy(tasks))
        assertEquals(listOf(5L, 7L), EnvyEngine.grouped(listOf(item(7, 0, parentId = 99, position = 1), item(5, 0, parentId = 99, position = 0)), { it.id }, { it.parentId }, { it.position }).map { it.id })
    }

    @Test
    fun subtasksBelongToTheirGroupWhenOthersObject() {
        val angry = item(2, 25)
        // starting a subtask of a calm task: the angry one complains about the group
        val calmGroup = listOf(item(1, 0), item(11, 0, parentId = 1), angry)
        assertEquals(2L, EnvyEngine.objector(11, calmGroup, settings, chance = 1.0)?.id)
        // a subtask of the objecting task itself: that's exactly what it wanted
        val ownGroup = listOf(item(1, 0), angry, item(21, 0, parentId = 2))
        assertNull(EnvyEngine.objector(21, ownGroup, settings, chance = 1.0))
    }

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
    fun oneTapAndItIsDone() {
        assertEquals(TaskStatus.DONE, EnvyEngine.nextStatus(TaskStatus.OPEN))
        assertEquals(TaskStatus.DONE, EnvyEngine.nextStatus(TaskStatus.IN_PROGRESS)) // old rows, just in case
        assertNull(EnvyEngine.nextStatus(TaskStatus.DONE))
    }

    @Test
    fun mostEnviousOtherTaskObjects() {
        val tasks = listOf(item(1, 0), item(2, 21), item(3, 25), item(4, 30, TaskStatus.DONE))
        assertEquals(3L, EnvyEngine.objector(1, tasks, settings, chance = 1.0)?.id)
        // a task that is itself at objection level may always be completed, nobody complains
        assertNull(EnvyEngine.objector(3, tasks, settings, chance = 1.0))
        assertNull(EnvyEngine.objector(2, tasks, settings, chance = 1.0))
        assertNull(EnvyEngine.objector(1, tasks, settings.copy(enabled = false), chance = 1.0))
        assertNull(EnvyEngine.objector(1, listOf(item(1, 0), item(2, 19)), settings, chance = 1.0))
    }

    @Test
    fun objectionOnlyOnceWhenTickingOffAnotherTask() {
        val tasks = listOf(item(1, 0, TaskStatus.OPEN), item(2, 0, TaskStatus.DONE), item(3, 22), item(4, 0, kind = TaskKind.REWARD))
        assertEquals(3L, EnvyEngine.wouldObject(tasks[0], tasks, settings, chance = 1.0)?.id) // ticking off → complains
        assertNull(EnvyEngine.wouldObject(tasks[1], tasks, settings, chance = 1.0))            // closing it → no second time
        assertNull(EnvyEngine.wouldObject(tasks[3], tasks, settings, chance = 1.0))            // a treat is always fine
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
    fun objectionsOnlyNowAndThen() {
        // about one in five situations (task pair + envy) leads to a complaint, and the same situation decides the same
        var complaints = 0
        for (envy in 20 until 70) for (other in 100L until 140L) {
            val tasks = listOf(item(1, envy), item(other, 0))
            val first = EnvyEngine.objector(other, tasks, settings)
            assertEquals(first, EnvyEngine.objector(other, tasks, settings))
            if (first != null) complaints++
        }
        val share = complaints / 2000.0
        assertTrue("share was $share", share in 0.15..0.25)
    }

    @Test
    fun everyTaskRollsItsOwnChainOfLevels() {
        val s = EnvySettings() // steps of 10
        val all = (1L..500L).map { EnvyEngine.thresholdsFor(it, baseline = 1_000L, settings = s) }
        for (t in all) {
            val steps = listOf(t.level1, t.level2 - t.level1, t.level3 - t.level2, t.objection - t.level3)
            steps.forEach { assertTrue("step $it", it in 5..15) } // each level 5–15 more than the previous one
        }
        // extremes of the chain: 5/10/15/20 … 15/30/45/60, and the tasks really differ
        assertTrue(all.minOf { it.objection } >= 20 && all.maxOf { it.objection } <= 60)
        assertTrue(all.map { it.level1 }.distinct().size > 5)
        // stable for the same round, re-rolled for a new round
        assertEquals(EnvyEngine.thresholdsFor(7, 1_000L, s), EnvyEngine.thresholdsFor(7, 1_000L, s))
        assertTrue((1L..20L).any { EnvyEngine.thresholdsFor(7, 1_000L, s) != EnvyEngine.thresholdsFor(7, 1_000L + it, s) })
        // small steps never become zero
        val tiny = EnvyEngine.thresholdsFor(3, 0L, EnvySettings(step = 1))
        assertTrue(tiny.level1 >= 1 && tiny.level2 > tiny.level1 && tiny.objection > tiny.level3)
    }

    @Test
    fun stepRangeIsHalfToOneAndAHalf() {
        assertEquals(5..15, EnvyEngine.stepRange(10))
        assertEquals(3..9, EnvyEngine.stepRange(6))
        assertEquals(1..2, EnvyEngine.stepRange(1))
    }

    @Test
    fun personalThresholdsDecideTheLevel() {
        val t = Thresholds(level1 = 7, level2 = 12, level3 = 25, objection = 31)
        assertEquals(EnvyLevel.CALM, EnvyEngine.level(6, settings, t))
        assertEquals(EnvyLevel.MILD, EnvyEngine.level(7, settings, t))
        assertEquals(EnvyLevel.ANGRY, EnvyEngine.level(30, settings, t))
        assertEquals(EnvyLevel.OBJECTION, EnvyEngine.level(31, settings, t))
    }

    @Test
    fun placingPutsTheTaskWhereTheTappedRowIs() {
        val ids = listOf(1L, 2L, 3L, 4L, 5L)
        assertEquals(listOf(1L, 3L, 4L, 2L, 5L), EnvyEngine.moveTo(ids, 2, 4)) // down: below 4
        assertEquals(listOf(4L, 1L, 2L, 3L, 5L), EnvyEngine.moveTo(ids, 4, 1)) // up: above 1 = top
        assertEquals(listOf(2L, 3L, 4L, 5L, 1L), EnvyEngine.moveTo(ids, 1, 5)) // to the very bottom
        assertEquals(ids, EnvyEngine.moveTo(ids, 3, 3))
        assertEquals(ids, EnvyEngine.moveTo(ids, 3, 99))
    }

    // --- breaks, XP and levels ---

    @Test
    fun breaksCalmTheOthersButNeverBelowZero() {
        val r = TaskKind.REWARD
        val events = listOf(
            Completion(2, 10, r),  // calm on a calm task: nothing to take away, nothing saved up
            Completion(2, 20), Completion(3, 30), Completion(4, 40),
            Completion(5, 50, r),
        )
        assertEquals(2, EnvyEngine.envyOf(1, TaskStatus.OPEN, baseline = 0, completions = events))
        // a break itself is never jealous
        assertEquals(0, EnvyEngine.envyOf(9, TaskStatus.OPEN, baseline = 0, completions = events, kind = r))
    }

    @Test
    fun breaksNeverObjectKickOrClimb() {
        val br = item(5, 0, position = 0, kind = TaskKind.REWARD)
        val angry = item(2, 30, position = 1)
        val tasks = listOf(br, angry, item(3, 0, position = 2))
        // starting a break never raises an objection, even with a furious task around
        assertNull(EnvyEngine.objector(5, tasks, settings, chance = 1.0))
        // a break never objects or kicks
        assertNull(EnvyEngine.kicker(mapOf(5L to 0), listOf(item(1, 0, position = 0), br.copy(position = 1)), settings))
        val moved = EnvyEngine.afterClosing(mapOf(5L to 0), listOf(item(1, 0, position = 0), br.copy(position = 1)), settings, dice(0.0))
        assertNull(moved)
        // sorting keeps breaks on top
        assertEquals(5L, EnvyEngine.sortByEnvy(tasks).first())
    }

    @Test
    fun xpGrowsWithEnvyAndFirstLevelsComeQuickly() {
        assertEquals(listOf(5, 8, 11, 14, 19), EnvyLevel.entries.map(EnvyEngine::xpFor))
        // levels cost 20, 28, 38, 48 and then 48 each: totals 20, 48, 86, 134, 182 …
        assertEquals(1, EnvyEngine.progress(19).level)
        assertEquals(2, EnvyEngine.progress(20).level)
        assertEquals(0, EnvyEngine.progress(20).xpInLevel)
        assertEquals(28, EnvyEngine.progress(20).xpPerLevel)
        assertEquals(3, EnvyEngine.progress(48).level)
        assertEquals(4, EnvyEngine.progress(86).level)
        assertEquals(5, EnvyEngine.progress(134).level)
        assertEquals(6, EnvyEngine.progress(182).level)
        assertEquals(48, EnvyEngine.progress(182).xpPerLevel)
        assertEquals(10, EnvyEngine.progress(10 * 48 + 134 + 7).level + 0 - 5) // 10 more levels after level 5
        assertEquals(7, EnvyEngine.progress(10 * 48 + 134 + 7).xpInLevel)
        assertEquals(0.5f, EnvyEngine.progress(10).fraction)
        // four calm tasks for the first level
        assertEquals(2, EnvyEngine.progress(4 * EnvyEngine.xpFor(EnvyLevel.CALM)).level)
    }

    @Test
    fun closingAFinishedTaskPaysForTheEnvyItHadWhenFinished() {
        val others = (1..12L).map { Completion(100 + it, timestamp = it * 10) } // 12 closings before it was done
        val later = others + Completion(200, timestamp = 500)                     // closed after it was done: doesn't count
        val s = EnvySettings(step = 5)
        val xp = EnvyEngine.xpForClosing(1, TaskKind.TASK, baseline = 0, completedAt = 130, completions = later, settings = s)
        val expected = EnvyEngine.xpFor(EnvyEngine.level(12, s, EnvyEngine.thresholdsFor(1, 0, s)))
        assertEquals(expected, xp)
        assertTrue(xp > 5) // a jealous task is worth more than a calm one
        assertEquals(0, EnvyEngine.xpForClosing(2, TaskKind.REWARD, 0, 130, later, s))
        assertEquals(5, EnvyEngine.xpForClosing(1, TaskKind.TASK, 0, 130, later, s.copy(enabled = false)))
    }

    @Test
    fun pickingBreaks() {
        val pool = listOf("Park", "Freunde", "Chillen", "Lesen")
        // never one that is open or recent
        repeat(50) {
            val pick = EnvyEngine.pickReward(pool, recent = listOf("Park", "Freunde", "Chillen"), random = kotlin.random.Random(it))
            assertEquals("Lesen", pick)
        }
        // everything recent: at least no direct repeat
        repeat(50) {
            val pick = EnvyEngine.pickReward(pool, recent = listOf("Lesen", "Park", "Freunde", "Chillen"), random = kotlin.random.Random(it))
            assertTrue(pick != "Lesen")
        }
        // a single break is always that one, even if it just came
        assertEquals("Chillen", EnvyEngine.pickReward(listOf("Chillen"), recent = listOf("Chillen"), random = kotlin.random.Random(1)))
        assertNull(EnvyEngine.pickReward(emptyList(), recent = emptyList(), random = kotlin.random.Random(1)))
    }

    // --- daily quest ---

    private fun picks(candidates: List<Long>, history: List<QuestRecord>, current: Long? = null): Set<Long?> =
        (1..300).map { EnvyEngine.pickQuest(candidates, history, today = 100, current = current, random = kotlin.random.Random(it)) }.toSet()

    @Test
    fun questIsRandomButLocksRecentQuestsForThreeDays() {
        val open = listOf(1L, 2L, 3L, 4L, 5L, 6L)
        val history = listOf(QuestRecord(97, 1), QuestRecord(98, 2), QuestRecord(99, 3), QuestRecord(96, 4))
        // 1, 2, 3 were the quest within the last 3 days; 4 was four days ago and is free again
        assertEquals(setOf<Long?>(4L, 5L, 6L), picks(open, history))
    }

    @Test
    fun withFewerThanFourOpenTasksOnlyYesterdayIsAvoided() {
        val history = listOf(QuestRecord(98, 1), QuestRecord(99, 2))
        assertEquals(setOf<Long?>(1L, 3L), picks(listOf(1L, 2L, 3L), history))
        // the only open task may be the quest again
        assertEquals(setOf<Long?>(2L), picks(listOf(2L), history))
        assertEquals(setOf<Long?>(null), picks(emptyList(), history))
    }

    @Test
    fun rerollNeverPicksTheSameQuestAgain() {
        val open = listOf(1L, 2L, 3L, 4L, 5L)
        // today's first pick was 5; a reroll excludes it (and the lock still applies)
        val today = listOf(QuestRecord(100, 5), QuestRecord(99, 1))
        assertEquals(setOf<Long?>(2L, 3L, 4L), picks(open, today, current = 5))
        // nothing else open: no new quest
        assertEquals(setOf<Long?>(null), picks(listOf(5L), today, current = 5))
    }

    @Test
    fun oneRerollEveryThreeDays() {
        assertEquals(0, EnvyEngine.rerollDaysLeft(usedDay = null, today = 50)) // everyone starts with one
        assertEquals(3, EnvyEngine.rerollDaysLeft(usedDay = 50, today = 50))
        assertEquals(1, EnvyEngine.rerollDaysLeft(usedDay = 50, today = 52))
        assertEquals(0, EnvyEngine.rerollDaysLeft(usedDay = 50, today = 53))
        assertEquals(0, EnvyEngine.rerollDaysLeft(usedDay = 50, today = 90)) // never more than one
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
