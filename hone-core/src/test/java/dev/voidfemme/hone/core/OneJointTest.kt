package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.StringLoop
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.armAt
import dev.voidfemme.hone.core.apparatus.carryWhole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A joint of a chain carried by itself: every other one stays pinned. */
class OneJointTest {
    private val chain = PivotChain().apply { oneJoint = true }
    private fun pivot(x: Float, y: Float, a: Float = 0f, l: Float = 70f) = chain.add(Vec2(x, y), a, l)
    private fun pull(p: ChainPivot, to: Vec2) { val d = chain.beginDrag(chain.tip(p))!!; assertEquals(p, d.piece); d.move(to); chain.settleNow() }
    private fun link(p: ChainPivot, q: ChainPivot) { pull(p, q.centre.target); assertNotNull(p.next) }
    private fun near(a: Vec2, b: Vec2, by: Float = 0.02f) = assertTrue("$a and $b", a.distanceTo(b) <= by)
    /** Carries [p]'s dot in many small steps; [check] after each. */
    private fun carry(p: ChainPivot, to: Vec2, check: () -> Unit = {}) {
        val from = p.centre.value; val d = chain.beginDrag(from)!!; assertEquals(p, d.piece)
        for (i in 1..40) { d.move(from.lerp(to, i / 40f)); check(); repeat(3) { chain.step(); check() } }
        repeat(400) { chain.step() }; chain.settleNow()
    }

    @Test fun gearsBendAtOneDot() {
        val a = pivot(100f, 100f); val b = pivot(200f, 100f); val c = pivot(260f, 160f, 1f, 60f); link(a, b); link(b, c)
        val end = chain.tip(c); val start = a.centre.value; val last = c.centre.value
        carry(b, Vec2(170f, 220f)) { near(start, a.centre.value); near(last, c.centre.value); near(end, chain.tip(c)); near(chain.tip(a), b.centre.value); near(chain.tip(b), last) }
        near(Vec2(170f, 220f), b.centre.value)
        // the last dot: the tip stays, on the way too
        carry(c, Vec2(300f, 260f)) { near(end, chain.tip(c), 0.06f); near(Vec2(170f, 220f), b.centre.value) }
        near(end, chain.tip(c)); near(Vec2(300f, 260f), c.centre.value)
        carry(a, Vec2(60f, 40f)) { near(end, chain.tip(c)); near(Vec2(170f, 220f), b.centre.value) }
    }

    @Test fun aPinOfAStringMovesAlone() {
        val a = pivot(200f, 200f); val b = pivot(300f, 200f); link(a, b); pull(b, b.centre.value + Vec2(3f, 0f)); assertTrue(b.folded)
        assertNotNull(chain.startLinkedRide(Vec2(250f, 260f), anywhere = true)); val long = a.loop!!
        carry(b, Vec2(260f, 300f)) { near(Vec2(200f, 200f), a.centre.value) }; assertEquals(long, a.loop!!, 0.0); near(Vec2(260f, 300f), b.centre.value)
        // further than the string goes: held at its end, straight toward the finger, and sliding round with it
        val d = chain.beginDrag(b.centre.value)!!
        for (k in 0..20) { val way = Vec2.fromAngle(1f - k * 0.1f); d.move(Vec2(200f, 200f) + way * 900f); chain.settleNow(); val v = b.centre.value - Vec2(200f, 200f); near(way, v.normalized(), 0.01f); assertTrue(StringLoop.fits(chain.pins(a), long)); assertTrue(v.length() > 90f) }
    }

    @Test fun threePins() {
        val a = pivot(200f, 200f); val b = pivot(300f, 200f); val c = pivot(260f, 300f); link(a, b); link(b, c); pull(c, c.centre.value + Vec2(3f, 0f))
        assertNotNull(chain.startLinkedRide(Vec2(250f, 420f), anywhere = true))
        for ((p, to) in listOf(a to Vec2(180f, 240f), b to Vec2(320f, 180f), c to Vec2(230f, 320f))) { val others = listOf(a, b, c).filter { it !== p }.map { it to it.centre.value }; carry(p, to) { for ((q, at) in others) near(at, q.centre.value) }; near(to, p.centre.value) }
        // an arrow is never shorter than its shortest, and goes round rather than sticking
        carry(b, a.centre.value + Vec2(-60f, 4f)); near(a.centre.value + Vec2(-60f, 4f), b.centre.value)
    }

    @Test fun circlesThatMeet() {
        val a = pivot(100f, 300f, 0f, 60f); val b = pivot(240f, 300f, 3.14159f, 70f); val c = pivot(400f, 300f, 3.14159f, 70f)
        pull(b, chain.tip(a)); assertEquals(1, chain.joints().size); pull(b, b.centre.value + Vec2(80f, 0f)); pull(c, chain.tip(b)); assertEquals(2, chain.joints().size)
        // the first hangs off none; carried, its own circle gives way and the others stay just as they are
        val far = chain.joints().first { it.from == c.id || it.to == c.id }.at; val rb = chain.radius(b); val rc = chain.radius(c)
        carry(a, Vec2(120f, 180f)) { assertEquals(rb, chain.radius(b), 0.05f); assertEquals(rc, chain.radius(c), 0.05f) }
        near(far, chain.joints().first { it.from == c.id || it.to == c.id }.at, 0.1f); assertEquals(2, chain.joints().size)
        for (j in chain.joints()) { val p = chain.byId(j.from)!!; val q = chain.byId(j.to)!!; assertEquals(chain.radius(p), j.at.distanceTo(p.centre.value), 0.05f); assertEquals(chain.radius(q), j.at.distanceTo(q.centre.value), 0.05f) }
        carry(c, Vec2(420f, 380f)) { assertEquals(rb, chain.radius(b), 0.05f) }; near(Vec2(240f, 300f), b.centre.value)
    }

    @Test fun anArmCarriesItAll() {
        val a = pivot(100f, 100f); val b = pivot(200f, 100f); link(a, b); val lone = pivot(100f, 300f)
        assertNull("one alone has no chain to carry", chain.armAt(Vec2(135f, 300f)))
        assertEquals(a, chain.armAt(Vec2(130f, 104f))); val end = chain.tip(b); val d = Vec2(40f, 60f)
        val hold = chain.carryWhole(a, Vec2(130f, 104f))!!; for (i in 1..10) hold.move(Vec2(130f, 104f) + d * (i / 10f))
        near(Vec2(140f, 160f), a.centre.value); near(Vec2(240f, 160f), b.centre.value); near(end + d, chain.tip(b)); near(Vec2(100f, 300f), lone.centre.value)
        chain.oneJoint = false; assertNull(chain.armAt(Vec2(170f, 160f)))
    }

    @Test fun offItIsAsItWas() {
        chain.oneJoint = false; val a = pivot(100f, 100f); val b = pivot(200f, 100f); link(a, b); val c = pivot(260f, 160f); link(b, c)
        chain.moveDot(b, Vec2(200f, 150f)); chain.settleNow(); near(Vec2(260f, 210f), c.centre.value)
    }
}
