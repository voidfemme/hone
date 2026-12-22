package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.DragTarget
import dev.voidfemme.hone.core.apparatus.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps the tutorial and the apparatus in step (voidfemme, 12/21: "easily updated with every
 * component"). Each lesson's steps are played in order on a fresh headless engine; every step's
 * demo must meet its own goal, as checked by the engine. A gesture that changes breaks its step
 * here, and a component with no step breaks the coverage test.
 */
class TutorialDriftTest {

    private fun play(lesson: Lesson): Rig {
        val rig = Rig()
        rig.tracker.start(lesson.id)
        rig.settle(10)
        for (step in lesson.steps) {
            assertEquals("${lesson.id}: the tracker should be on ${step.id}", step.id, rig.tracker.step?.id)
            step.demo(rig)
            rig.settle(5)
            assertTrue("${step.id}: its demo did not meet its goal (now ${rig.engine.mode}; met ${rig.met})", step.id in rig.tracker.done)
        }
        assertTrue(rig.tracker.lessonDone)
        return rig
    }

    @Test fun firstMinute() { play(Lessons.firstMinute) }
    @Test fun calipers() { play(Lessons.calipers) }
    @Test fun compass() { play(Lessons.compass) }
    @Test fun wall() { play(Lessons.wall) }
    @Test fun pivots() { play(Lessons.pivots) }
    @Test fun gears() { play(Lessons.gears) }

    @Test fun everyLessonIsPlayed() {
        // a lesson added to the list but not to the tests above would go unchecked
        assertEquals(listOf("first", "calipers", "compass", "wall", "pivots", "gears"), Lessons.all.map { it.id })
    }

    @Test fun everyFeatureHasAStep() {
        val taught = Lessons.all.flatMap { l -> l.steps.flatMap { it.features } }.toSet()
        val missing = Feature.entries.filter { it !in taught }
        assertTrue("no step teaches $missing", missing.isEmpty())
    }

    @Test fun theLessonsGoThroughEveryStateAndPart() {
        val rigs = Lessons.all.map { play(it) }
        val modes = rigs.flatMap { it.modesSeen }.toSet()
        val targets = rigs.flatMap { it.targetsSeen }.toSet()
        // a new state or a new part to hold means a new step
        assertEquals(Mode.entries.toSet(), modes)
        assertEquals(DragTarget.entries.toSet(), targets)
    }

    @Test fun stepIdsAreUnique() {
        val ids = Lessons.all.flatMap { l -> l.steps.map { it.id } }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun progressSurvivesASaveAndUnknownIdsAreDropped() {
        val rig = play(Lessons.calipers)
        val t = Tracker()
        t.load(rig.tracker.saveDone() + ",gone.step", rig.tracker.saveBest() + ";gone.step=1.0")
        assertEquals(rig.tracker.done, t.done)
        assertEquals(rig.tracker.best, t.best)
        t.resume()
        assertEquals("first", t.lesson.id)
    }

    @Test fun measuringRecordsHowCloseItCame() {
        val rig = play(Lessons.calipers)
        val off = rig.tracker.best["calipers.measure"]
        assertTrue("reading kept: $off", off != null && off <= Lessons.MEASURE_TOLERANCE_MM)
    }

    @Test fun aStepCanBeDoneAgain() {
        val rig = play(Lessons.firstMinute)
        rig.tracker.repeat("first.cursor")
        assertEquals("first.cursor", rig.tracker.step?.id)
        Lessons.firstMinute.steps.first { it.id == "first.cursor" }.demo(rig)
        rig.settle(5)
        assertEquals(null, rig.tracker.step)
    }

    @Test fun aChangedGestureBreaksItsStep() {
        // as if the wall-pull distance went up without the step's demo changing: the step must fail
        val rig = Rig()
        rig.engine.wallReleasePull = 400f
        rig.tracker.start("wall")
        rig.settle(10)
        for (step in Lessons.wall.steps) { step.demo(rig); rig.settle(5) }
        assertTrue("wall.lineoff" !in rig.tracker.done)
        assertTrue("wall.line" in rig.tracker.done)
    }

    @Test fun aCircleIsOneTurnAndALineIsStraight() {
        val c = dev.voidfemme.hone.core.apparatus.Vec2(0f, 0f)
        val turn = (0..36).map { dev.voidfemme.hone.core.apparatus.Vec2.fromAngle(it * 10f * Math.PI.toFloat() / 180f) * 50f }
        assertEquals(360.0, sweepDegrees(turn, c), 0.5)
        assertEquals(180.0, sweepDegrees(turn.take(19), c), 0.5)
        val line = (0..10).map { dev.voidfemme.hone.core.apparatus.Vec2(it * 10f, it * 5f) }
        assertEquals(0f, straightness(line), 1e-3f)
    }

    @Test fun anUpdateBringsUpOnlyItsNewStepsAndSkipPassesThemOver() {
        val t = Tracker()
        val log = ArrayList<String>()
        t.onLog = { log += it }
        // an earlier build: everything met except the pivots lesson, which this build adds
        val before = Lessons.all.filter { it.id != "pivots" }.flatMap { l -> l.steps.map { it.id } }
        t.load(before.joinToString(","), null, null)
        assertEquals(Lessons.pivots.steps.map { it.id }, t.newSteps().map { it.id })
        assertTrue(t.resumeNew())
        assertEquals("pivots", t.lesson.id)
        t.skipNew()
        assertTrue(t.newSteps().isEmpty())
        assertTrue(!t.resumeNew())
        assertTrue(log.last().startsWith("skip pivots.place"))
        val again = Tracker(); again.load(t.saveDone(), t.saveBest(), t.saveSkipped())
        assertTrue(again.newSteps().isEmpty())
    }

    @Test fun metStepsAreLoggedWithTheirReading() {
        val rig = Rig()
        val log = ArrayList<String>()
        rig.tracker.onLog = { log += it }
        rig.tracker.start("calipers")
        rig.settle(10)
        for (step in Lessons.calipers.steps) { step.demo(rig); rig.settle(5) }
        assertTrue(log.toString(), log.any { it.startsWith("met calipers.measure ") })
        assertTrue(log.toString(), "met calipers.open" in log)
    }
}
