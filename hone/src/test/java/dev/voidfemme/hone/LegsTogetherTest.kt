package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.centred
import dev.voidfemme.hone.core.apparatus.half
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** One leg pulls the other while the red dot is in the middle, and the dot says where it is between them (voidfemme, 12/29). By touch. */
class LegsTogetherTest : WithInstruments() {
    private fun leg(right: Boolean) = (0..1).map { i -> engine.barPolygon(i).reduce { x, y -> x + y } / 4f }.let { if (right) it.maxBy { v -> v.x } else it.minBy { v -> v.x } }
    private fun pull(right: Boolean, by: Float) { val g = leg(right); drag(g, g + Vec2(by, 0f)) }
    private fun halves() = listOf(engine.half(0), engine.half(1))
    private fun words() = page.trials.halves.words(page.apparatus)

    @Test fun oneLegPullsTheOtherUntilTheDotLeavesTheMiddle() {
        turnOn(Trial.RULER, Trial.TOGETHER, Trial.HALVES); val o = Vec2(420f, 560f); drag(engine.pivot.value, o)
        pull(true, 120f); assertEquals(Shape.B1, engine.mode); halves().let { (a, b) -> assertTrue(a > 100f); assertEquals(a, b, 0.5f) }; near(o, engine.pivot.value, 0.5f); assertEquals(listOf(null, null), words()); picture("legs-middle")
        val open = engine.half(1); pull(false, 50f); halves().let { (a, b) -> assertEquals(open - 50f, a, 2f); assertEquals(a, b, 0.5f) }
        // the dot out of the middle: each says how far, and the other leg stays
        pull(true, 60f); drag(engine.pivot.value, engine.pivot.value + Vec2(40f, 0f)); assertFalse(engine.centred()); words().forEach { assertNotNull(it) }; assertTrue(words()[0] != words()[1]); picture("legs-off-middle")
        val still = leg(false); val dot = engine.pivot.value; pull(true, 45f); near(still, leg(false), 0.5f); near(dot, engine.pivot.value, 0.5f)
        // near the middle again it clicks into it, and they go together again
        val (a, b) = halves(); val left = leg(false).x < leg(true).x; assertTrue(left); val mid = (leg(false).x + leg(true).x) / 2f; assertTrue(a != b)
        drag(engine.pivot.value, Vec2(mid + 3f, engine.pivot.value.y)); assertTrue(engine.centred()); assertNull(words()[0]); val l = leg(false); pull(true, 25f); assertEquals(l.x - 25f, leg(false).x, 2f)
    }

    @Test fun aFootOnAWallIsOneFoot() {
        turnOn(Trial.TOGETHER, Trial.HALVES); drag(engine.pivot.value, Vec2(420f, 560f)); val l = leg(false); pull(true, 900f); assertEquals(Shape.C, engine.mode); assertEquals(1, engine.bars.count { it.anchored }); near(l, leg(false), 1f)
        touch(engine.pivot.value); idle(600); assertEquals(Shape.B, engine.mode); assertTrue(engine.centred())
    }

    @Test fun closeToOneLegItIsStillRead() {
        turnOn(Trial.RULER, Trial.TOGETHER, Trial.HALVES); drag(engine.pivot.value, Vec2(420f, 560f)); pull(true, 110f); drag(engine.pivot.value, engine.pivot.value + Vec2(105f, 0f)); words().forEach { assertNotNull(it) }; picture("legs-close")
    }

    @Test fun offTheyAreOnTheirOwn() {
        turnOn(Trial.RULER); drag(engine.pivot.value, Vec2(420f, 560f)); val l = leg(false); pull(true, 100f); near(l, leg(false), 0.5f)
    }
}
