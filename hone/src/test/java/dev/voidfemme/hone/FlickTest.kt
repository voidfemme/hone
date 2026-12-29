package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** voidfemme, 12/29: a pivot is flicked home as the apparatus is. */
class FlickTest : WithInstruments() {
    private val home get() = at(key("pivot supply")).let { Vec2(it.first / d, it.second / d) }
    /** [p]'s dot taken, and let go after [steps] frames of [each] dp the way [toward] is (turned by [off] degrees). */
    private fun flick(p: ChainPivot, each: Float = 30f, steps: Int = 5, off: Double = 0.0, toward: Vec2 = home): Vec2 {
        val a = p.centre.value; val u = (toward - a).normalized().rotate(Math.toRadians(off).toFloat())
        val f = finger().down(px(a)); for (i in 1..steps) f.move(0 to px(a + u * (each * i))); f.up()
        return a + u * (each * steps)
    }

    @Test fun aFlickTowardTheSupplyPutsItAway() {
        val p = pivot(Vec2(500f, 700f)); flick(p); assertTrue(chain.pivots.isEmpty())
        // out of the chain at once, and seen on its way: every frame nearer, in one go, and then it is only the one in the supply
        val way = ArrayList<Float>(); repeat(60) { page.pivots.flyingAt?.let { v -> way += v.distanceTo(home) }; idle(16) }
        assertTrue("$way", way.size in 5..40 && way.zipWithNext().all { (x, y) -> y < x + 6f } && way.first() > 100f); assertNull(page.pivots.flyingAt)
        // slowly, or another way, it is only carried
        val q = pivot(Vec2(500f, 700f)); val slow = flick(q, each = 6f, steps = 20); idle(800); assertEquals(1, chain.pivots.size); near(slow, q.centre.value, 1f)
        val aside = flick(q, off = 70.0); idle(800); assertEquals(1, chain.pivots.size); near(aside, q.centre.value, 1f)
        // the one setting for both: off is off
        assertNull(page.set("flick-home", "0")); val r = flick(q, each = 20f); idle(800); assertEquals(1, chain.pivots.size); near(r, q.centre.value, 1f)
    }

    /** A quick flick often ends past the page's edge, beside the supply. */
    @Test fun pastTheEdgeOfThePageToo() {
        val p = pivot(Vec2(180f, 160f)); flick(p, each = 45f, steps = 2); idle(800); assertTrue(chain.pivots.isEmpty())
    }

    @Test fun outOfAChainOnlyTheOneFlicked() {
        val a = pivot(Vec2(400f, 700f)); val b = pivot(Vec2(520f, 700f)); val c = pivot(Vec2(620f, 800f))
        drag(chain.tip(a), b.centre.value); drag(chain.tip(b), c.centre.value); assertEquals(listOf(a, b, c), chain.from(a))
        val stood = c.centre.value; val lead = a.centre.value
        flick(b); idle(800); assertEquals(setOf(a, c), chain.pivots.toSet()); near(stood, c.centre.value); near(lead, a.centre.value)
    }

    @Test fun undoneItIsBackWhereItStood() {
        turnOn(Trial.UNDO); val p = pivot(Vec2(500f, 700f)); val stood = p.centre.value
        flick(p); idle(800); assertTrue(chain.pivots.isEmpty()); press("undo"); idle(800); near(stood, chain.pivots.single().centre.value)
    }
}
