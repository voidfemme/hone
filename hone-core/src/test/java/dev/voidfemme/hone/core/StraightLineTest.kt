package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters
import dev.voidfemme.hone.core.apparatus.tutorial.Lessons
import dev.voidfemme.hone.core.apparatus.tutorial.Rig
import dev.voidfemme.hone.core.apparatus.tutorial.StraightLine
import dev.voidfemme.hone.core.apparatus.tutorial.straightness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page on a straight line from two pivots: every step is met by its own demo and not before, and what it says is so. */
class StraightLineTest {
    private fun play(until: Int = 99) = Rig(lessons = listOf(StraightLine.lesson)).apply {
        settle(10)
        for (s in StraightLine.lesson.steps.take(until)) { assertEquals(s.id, tracker.step?.id); s.demo(this); settle(5); assertTrue(s.id, s.id in tracker.done) }
    }

    @Test fun everyStep() { assertTrue(play().tracker.lessonDone); val ids = (Lessons.all + Chapters.all + StraightLine.lesson).flatMap { l -> l.steps.map { it.id } }; assertEquals(ids.size, ids.toSet().size) }

    @Test fun theLineIsStraightFourArrowsLongRoundTheFirstDot() {
        val chain = play(3).chain; val a = chain.leads().single(); val r = chain.radius(a); val c = chain.leadCircle(a)!!
        val ride = chain.startLinkedRide(chain.tip(a))!!; val from = chain.angle(a); for (k in 1..130) ride.move(c.c + Vec2.fromAngle(from + k * 0.05f) * r); ride.end()
        val p = ride.points; val far = p.maxOf { it.distanceTo(a.centre.value) }; assertEquals(2 * r, far, 0.2f)
        val e = p.maxByOrNull { it.distanceTo(a.centre.value) }!!; val o = p.maxByOrNull { it.distanceTo(e) }!!; assertEquals(4 * r, e.distanceTo(o), 0.4f); assertTrue(straightness(listOf(e) + p + o) < 0.05f)
    }

    @Test fun whatIsNotStraightYetIsNotTakenForIt() {
        val rig = play(2); val chain = rig.chain; val a = chain.leads().single(); val b = chain.byId(a.next)!!; val r = chain.radius(a); assertEquals(80f, r, 0.1f)
        chain.beginDrag(chain.tip(b))!!.move(chain.centre(b) + Vec2.fromAngle(chain.angle(b)) * (r + 3f)); chain.settleNow(); rig.settle(5); assertEquals("straight.same", rig.tracker.step?.id)
        // the same length, but turning along with the first: a circle
        chain.flip(b); chain.beginDrag(chain.tip(b))!!.move(chain.centre(b) + Vec2.fromAngle(chain.angle(b)) * r); chain.settleNow(); rig.settle(5); assertEquals(Speed.ONE, b.speed); assertEquals("straight.same", rig.tracker.step?.id)
        chain.flip(b); rig.settle(5); assertEquals("straight.draw", rig.tracker.step?.id)
    }
}
