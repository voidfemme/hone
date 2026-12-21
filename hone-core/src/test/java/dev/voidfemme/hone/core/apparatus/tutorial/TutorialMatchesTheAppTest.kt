package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * voidfemme (12/21): "Measure 5 cm" and "Type a width" never finished on the tablet. The app reads
 * and sets the calipers tip to tip (the red tips), but the goals measured the bars' outer faces,
 * one bar's width wider, so the reading said 5.0 cm while the goal saw about 5.2. The demos
 * measured outer faces too, so the drift test passed. These check the goals against what the
 * app shows and does.
 */
class TutorialMatchesTheAppTest {

    private fun rigAt(stepId: String): Rig {
        val rig = Rig()
        val lesson = Lessons.all.first { l -> l.steps.any { it.id == stepId } }
        rig.tracker.start(lesson.id)
        rig.settle(10)
        for (s in lesson.steps) {
            if (s.id == stepId) break
            s.demo(rig); rig.settle(5)
        }
        assertEquals(stepId, rig.tracker.step?.id)
        return rig
    }

    /** What the app writes on the measuring line: the distance between the red tips, in mm. */
    private fun shownMm(rig: Rig): Double {
        val e = rig.engine
        return e.tipPoint(0, e.targetPose()).distanceTo(e.tipPoint(1, e.targetPose())) * rig.mmPerUnit
    }

    @Test fun theMeasureGoalReadsWhatTheLineShows() {
        val rig = rigAt("calipers.measure")
        val o = Observation(rig.engine, null, rig.mmPerUnit, emptyList())
        assertEquals(shownMm(rig), o.widthMm!!, 0.01)
    }

    @Test fun legsSetSoTheLineReads5cmMeetTheGoal() {
        val rig = rigAt("calipers.measure")
        // the person opens the legs until the line says 5.0 cm (to the tenth): 49.7 mm, say
        val want = (49.7 / rig.mmPerUnit).toFloat()
        rig.engine.setTipGap(want)
        rig.settle(60)
        assertEquals("5.0", String.format(java.util.Locale.ROOT, "%.1f", shownMm(rig) / 10.0))
        assertTrue("calipers.measure" in rig.tracker.done)
    }

    @Test fun outerFaces5cmApartIsNot5cm() {
        // the old goal's 5 cm: the line then reads about 4.8 cm, so this must not count
        val rig = rigAt("calipers.measure")
        val e = rig.engine
        e.setOuterGap((50.0 / rig.mmPerUnit).toFloat())
        rig.settle(60)
        assertTrue(abs(shownMm(rig) - 50.0) > Lessons.MEASURE_TOLERANCE_MM)
        assertTrue("calipers.measure" !in rig.tracker.done)
    }

    @Test fun aTypedWidthMeetsItsGoalTheWayTheAppTypesIt() {
        val rig = rigAt("calipers.typed")
        // the app: setCaliperWidth -> setTipGap, then notes the width it got
        val got = rig.engine.setTipGap((30.0 / rig.mmPerUnit).toFloat())
        rig.tracker.note(Event.WidthTyped(got))
        rig.settle(60)
        assertTrue("calipers.typed" in rig.tracker.done)
    }

    @Test fun aTypedWidthFromTheTrayIsMetOnceTheLegsArrive() {
        // typing a width with the apparatus put away brings it out first: the legs aren't readable on
        // the frame the width is typed, only once it has unfolded
        val rig = rigAt("calipers.typed")
        rig.engine.goHome()
        rig.settle(200)
        assertEquals(Mode.A, rig.engine.mode)
        val got = rig.engine.setTipGap((30.0 / rig.mmPerUnit).toFloat())
        rig.tracker.note(Event.WidthTyped(got))
        rig.frame()
        assertTrue("not yet: still unfolding", "calipers.typed" !in rig.tracker.done)
        rig.settle(200)
        assertTrue("calipers.typed" in rig.tracker.done)
    }
}
