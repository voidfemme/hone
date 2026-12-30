package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowTest {
    private val view = Box(100.0, 0.0, 700.0, 1000.0)
    private fun rail(id: Int, x: Double, y: Double, r: Double) = Follow.Rail(id, Box(x - r, y - r, x + r, y + r), Vec2(x.toFloat(), y.toFloat()))
    private fun follow(vararg r: Follow.Rail) = Follow(view).apply { rails(r.toList()) }
    /** The pen from [a] to [b] in [n] steps; what the page slid at each. */
    private fun Follow.go(a: Vec2, b: Vec2, n: Int) = (0..n).map { pen(a.lerp(b, it / n.toFloat())) }

    @Test fun nothingHiddenNothingMoves() {
        val f = follow(rail(1, 300.0, 400.0, 150.0)); f.go(Vec2(200f, 400f), Vec2(690f, 400f), 50); repeat(60) { f.step(1 / 60f) }
        assertEquals(Vec2.Zero, f.gone)
    }

    @Test fun aRimOutOfSightAloneMovesNothing() {
        val f = follow(rail(1, 600.0, 400.0, 150.0)); f.go(Vec2(450f, 400f), Vec2(650f, 400f), 20); assertEquals(Vec2.Zero, f.gone)
    }

    @Test fun everythingIsInSightWhenThePenGetsThere() {
        val f = follow(rail(1, 500.0, 400.0, 150.0), rail(2, 800.0, 400.0, 150.0))
        f.go(Vec2(350f, 400f), Vec2(660f, 400f), 200)
        assertEquals(950 + Follow.AIR - 700, f.gone.x, 2f); assertEquals(0f, f.gone.y, 0f)
    }

    @Test fun aSteadyShareOfThePensOwnStep() {
        val f = follow(rail(2, 800.0, 400.0, 150.0)); val s = f.go(Vec2(350f, 400f), Vec2(640f, 400f), 145).map { it.x }
        assertTrue("it starts softly", s[2] < s[60] / 5)
        val after = s.drop(25); assertTrue("$after", after.max() - after.min() < 0.05f)
        assertTrue(s.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) < 0.35f })
    }

    @Test fun theSameHoweverFinelyThePenIsRead() {
        val a = follow(rail(2, 800.0, 400.0, 150.0)); val b = follow(rail(2, 800.0, 400.0, 150.0))
        a.go(Vec2(350f, 400f), Vec2(600f, 400f), 25); b.go(Vec2(350f, 400f), Vec2(600f, 400f), 500)
        assertEquals(a.gone.x, b.gone.x, 12f)
    }

    @Test fun aPenThatStopsStopsIt() {
        val f = follow(rail(2, 800.0, 400.0, 150.0)); f.go(Vec2(350f, 400f), Vec2(500f, 400f), 50); val g = f.gone
        repeat(120) { f.pen(Vec2(500f, 400f)); f.step(1 / 60f) }; assertEquals(g, f.gone)
    }

    @Test fun aShakingHandMovesNothing() {
        val f = follow(rail(2, 800.0, 400.0, 150.0), rail(3, 0.0, 400.0, 150.0))
        repeat(200) { f.pen(Vec2(400f + if (it % 2 == 0) 0f else 1.5f, 400f)) }; assertEquals(0f, f.gone.x, 0.2f)
    }

    @Test fun atTheSideItGoesOnSlowlyUntilAllIsSeen() {
        val f = follow(rail(2, 3000.0, 400.0, 100.0)); f.go(Vec2(600f, 400f), Vec2(695f, 400f), 40); val g = f.gone.x; assertTrue(g < 95 * Follow.MOST + 1)
        var most = 0f; repeat(60) { most = maxOf(most, f.step(1 / 60f).x) }; assertTrue(f.pushing); assertTrue(most <= Follow.FASTEST / 60 + 0.01f); assertTrue(f.gone.x > g + 60)
        repeat(1200) { f.step(1 / 60f) }; assertEquals(3100 + Follow.AIR - 700, f.gone.x, 1f)
        repeat(120) { f.step(1 / 60f) }; assertFalse(f.pushing)
    }

    @Test fun turningRoundStopsTheSlide() {
        val f = follow(rail(2, 3000.0, 400.0, 100.0)); f.go(Vec2(600f, 400f), Vec2(695f, 400f), 40); repeat(30) { f.step(1 / 60f) }
        f.go(Vec2(690f, 400f), Vec2(680f, 400f), 5); val g = f.gone.x; repeat(30) { f.step(1 / 60f) }; assertEquals(g, f.gone.x, 0.01f)
    }

    @Test fun upAndLeftToo() {
        val f = follow(rail(2, 50.0, -80.0, 100.0)); f.go(Vec2(400f, 500f), Vec2(140f, 40f), 200)
        assertEquals(-50f - Follow.AIR - 100f, f.gone.x, 3f); assertEquals(-180f - Follow.AIR, f.gone.y, 3f)
    }

    @Test fun whatWasWantedStaysWanted() {
        val f = follow(rail(2, 800.0, 400.0, 150.0)); f.go(Vec2(350f, 400f), Vec2(560f, 400f), 100)
        assertTrue("its dot is in sight again", 800 - f.gone.x < 700); f.rails(listOf(rail(2, 800.0, 400.0, 150.0)))
        f.go(Vec2(560f, 400f), Vec2(660f, 400f), 50); assertEquals(950 + Follow.AIR - 700, f.gone.x, 3f)
    }

    @Test fun onlyTheSideWhenThePenTurnsGears() {
        val f = follow(rail(2, 800.0, 400.0, 150.0)); for (i in 0..50) f.pen(Vec2(350f + 4 * i, 400f), along = false); assertEquals(Vec2.Zero, f.gone)
    }

    @Test fun noFurtherThanThePageGoes() {
        val f = Follow(view, Box(0.0, -50.0, 30.0, 1e6)).apply { rails(listOf(rail(1, 500.0, 400.0, 150.0), rail(2, 800.0, -200.0, 150.0))) }
        val s = f.go(Vec2(350f, 400f), Vec2(660f, 100f), 200); repeat(300) { f.step(1 / 60f) }
        assertEquals(30f, f.gone.x, 0.5f); assertTrue(f.gone.y in -50f..0f && f.gone.y < -30f); assertTrue(s.all { it.x < 0.6f })
    }
}
