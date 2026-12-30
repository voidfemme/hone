package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.PageLie
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.StringRails
import dev.voidfemme.hone.core.apparatus.Track
import dev.voidfemme.hone.core.apparatus.Tracks
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.carryWhole
import dev.voidfemme.hone.core.apparatus.part
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.slide
import dev.voidfemme.hone.core.apparatus.state
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** An ellipse's second arrow, clicked onto another curve. */
class HingesTest {
    private val chain = PivotChain().apply { oneJoint = true }
    private val rails = StringRails(chain) { -100 - it }
    init {
        chain.tracks = object : Tracks {
            private fun of(l: ChainPivot): Track? { val c = Loci.chain(chain, l) ?: return null; return Track(-10000 - l.id, c.copy(c = Vec2.Zero).way(), c.c, false) }
            override fun near(at: Vec2, reach: Float) = rails.near(at, reach) + chain.leads().filter { !chain.isString(it) }.mapNotNull(::of).filter { it.distance(at) <= reach }
            override fun track(id: Int) = if (id <= -10000) chain.byId(-10000 - id)?.let(::of) else rails.track(-100 - id)
            override fun loop(lead: Int) = rails.track(lead)
            override fun lead(id: Int): Int? = if (id <= -100 && id > -10000) -100 - id else null
            override fun curve(lead: Int): Int? = chain.byId(lead)?.takeIf { chain.linked(it) && !chain.isString(it) }?.let { -10000 - lead }
            override fun turns(id: Int): Int? = if (id <= -10000) -10000 - id else null
        }
    }
    private fun pull(p: ChainPivot, to: Vec2) { val d = chain.beginDrag(chain.tip(p))!!; assertEquals(p, d.piece); d.move(to); chain.settleNow() }
    private fun second(p: ChainPivot) = chain.byId(p.next)!!
    /** Two arrows that turn against each other: the first from [a] to [b], the second as long as [reach], that way. */
    private fun oval(a: Vec2, b: Vec2, reach: Float, angle: Float): ChainPivot {
        val p = chain.add(a, (b - a).angle() - 1.5f, 40f); val q = chain.add(b, angle, reach); pull(p, b); assertEquals(q.id, p.next); assertTrue(!q.folded); return p
    }
    private fun line(l: ChainPivot): List<Vec2> = if (chain.isString(l)) chain.string(l)!!.outline else Loci.chain(chain, l)!!.points(1f)
    private fun Vec2.off(l: List<Vec2>): Float = (1 until l.size).minOf { val v = l[it] - l[it - 1]; val t = if (v.dot(v) < 1e-9f) 0f else ((this - l[it - 1]).dot(v) / v.dot(v)).coerceIn(0f, 1f); distanceTo(l[it - 1] + v * t) }
    /** The two lines go through [at] in one direction. */
    private fun touches(a: List<Vec2>, b: List<Vec2>, at: Vec2) {
        fun way(l: List<Vec2>): Float { assertTrue("on it: ${at.off(l)}", at.off(l) < 0.3f); val k = l.dropLast(1).indices.minByOrNull { l[it].distanceTo(at) }!!; val n = l.size - 1; return (l[(k + 2) % n] - l[(k - 2 + n) % n]).angle() }
        val d = abs(angleDelta(way(a), way(b))); assertTrue("one direction: $d", minOf(d, Math.PI.toFloat() - d) < 0.06f)
    }
    private fun touching(l: ChainPivot, m: List<Vec2>) { val j = chain.joints().single { it.from == -10000 - l.id }; assertTrue(j.at.distanceTo(chain.tip(second(l))) < 0.2f); touches(line(l), m, j.at) }
    private fun smooth(l: List<Vec2>) { for (i in 2 until l.size) { val a = l[i - 1] - l[i - 2]; val b = l[i] - l[i - 1]; assertTrue("no gap at ${l[i]}: ${b.length()}", b.length() < 5f); if (a.length() > 0.8f && b.length() > 0.8f) assertTrue("no corner at ${l[i - 1]}: ${angleDelta(a.angle(), b.angle())}", abs(angleDelta(a.angle(), b.angle())) < 0.35f) } }
    /** Two ellipses side by side, the right one's second arrow on the left one. */
    private fun two(): Pair<ChainPivot, ChainPivot> {
        val l = oval(Vec2(200f, 300f), Vec2(260f, 300f), 25f, 0f)     // from 115 to 285 across, 265 to 335 down
        val m = oval(Vec2(400f, 300f), Vec2(340f, 300f), 30f, 3f)
        pull(second(m), Vec2(288f, 302f)); assertEquals(-10000 - l.id, second(m).touch); return l to m
    }

    @Test fun theSecondArrowClicksOntoAnotherEllipse() {
        val (l, m) = two(); touching(m, line(l)); assertEquals(1, chain.joints().size)
        // slid along the outline it stays on it, touching all the way
        for (i in 1..12) { pull(second(m), chain.tip(second(m)) + Vec2(-3f, 3f)); assertNotNull(second(m).touch); touching(m, line(l)) }
        // pulled well off, it lets go
        pull(second(m), Vec2(330f, 380f)); assertNull(second(m).touch); assertEquals(0, chain.joints().size); assertTrue(chain.tip(second(m)).distanceTo(Vec2(330f, 380f)) < 0.1f)
    }

    @Test fun theyGoOnTouchingWhateverMoves() {
        val (l, m) = two(); val s = chain.state()
        chain.moveDot(m, Vec2(410f, 330f)); repeat(250) { chain.step(); touching(m, line(l)) }; chain.settleNow(); touching(m, line(l))
        chain.moveDot(second(m), Vec2(350f, 280f)); chain.settleNow(); touching(m, line(l))
        chain.moveDot(l, Vec2(205f, 290f)); chain.settleNow(); touching(m, line(l))
        pull(second(l), chain.tip(second(l)) + Vec2(-4f, 2f)); touching(m, line(l))
        chain.slide(PageLie(Vec2(30f, -200f), 1.5f)); touching(m, line(l)); val r = chain.radius(second(m)); chain.settleNow(); assertEquals(r, chain.radius(second(m)), 0.3f)
        chain.restore(s); chain.settleNow(); touching(m, line(l)); assertTrue(s.same(chain.state()))
        // the whole goes along with either
        chain.carryWhole(l, Vec2.Zero)!!.also { h -> for (i in 1..10) h.move(Vec2(3f * i, 2f * i)) }; touching(m, line(l)); assertEquals(430f, m.centre.value.x, 0.1f)
    }

    @Test fun thePenGoesFromOneToTheOtherAndBack() {
        val (l, m) = two(); val at = chain.joints().single(); val a = line(l).dropLast(1); val b = line(m).dropLast(1); val rest = chain.tip(second(m))
        // along the left one to the joint and on along the right one, the way that goes straight on
        val i0 = a.indices.minByOrNull { a[it].distanceTo(at.at) }!!; val j0 = b.indices.minByOrNull { b[it].distanceTo(at.at) }!!
        val ahead = (a[(i0 + 2) % a.size] - a[(i0 - 2 + a.size) % a.size]).dot(b[(j0 + 2) % b.size] - b[(j0 - 2 + b.size) % b.size]) > 0; val d = if (ahead) 1 else -1
        val way = (60 downTo 1).map { a[(i0 - it + a.size) % a.size] } + (1..80).map { b[(j0 + d * it + 4 * b.size) % b.size] }
        for (w in listOf(way, way.reversed())) {
            val on = chain.startLinkedRide(w[0])!!; for (q in w.drop(1)) on.move(q)
            assertEquals(if (w === way) listOf(at.to, at.from) else listOf(at.from, at.to), on.path); smooth(on.points); for (q in w) assertTrue("drawn", q.off(on.points) < 3f)
            // the arms go round with the pen
            val lead = if (w === way) m else l; assertTrue(chain.tip(second(lead)).distanceTo(w.last()) < 3f)
            on.end(); chain.settleNow(); assertTrue(rest.distanceTo(chain.tip(second(m))) < 0.3f); touching(m, line(l))
        }
        // the first circle still turns the whole chain, and it is back on the joint after
        val c = m.centre.value; val r = chain.radius(m); val g = chain.startLinkedRide(c + Vec2(0f, r)); assertTrue(g is PivotChain.GearRide)
        for (k in 1..60) g!!.move(c + Vec2.fromAngle(1.57f + 0.1f * k) * r); g!!.end(); chain.settleNow(); touching(m, line(l))
    }

    @Test fun ontoAStringACircleAndThreeInARow() {
        val (l, m) = two(); val n = oval(Vec2(370f, 440f), Vec2(370f, 400f), 20f, -1.4f); val low = line(m).filter { it.y > 300f }.minByOrNull { abs(it.x - 370f) }!!
        pull(second(n), low + Vec2(2f, 3f)); assertEquals(-10000 - m.id, second(n).touch); touching(n, line(m)); touching(m, line(l))
        chain.moveDot(l, Vec2(190f, 305f)); chain.settleNow(); touching(m, line(l)); touching(n, line(m))
        // no ring of three: the first can't lean on the last
        val q = second(l); chain.Drag(q, PivotChain.Part.TRIANGLE, chain.tip(q)).move(line(n).minByOrNull { it.x }!!); chain.settleNow(); assertNull(q.touch)
        chain.remove(l.id); chain.settleNow(); assertNull(second(m).touch); assertNotNull(second(n).touch); touching(n, line(m))
        // a pivot's circle, and a pivot's tip on what is drawn
        val c = chain.add(Vec2(560f, 440f), 3.14f, 60f); pull(second(n), Vec2(498f, 442f)); assertEquals(c.id, second(n).touch); assertEquals(60f, chain.tip(second(n)).distanceTo(c.centre.value), 0.1f)
        val round = (0..377).map { c.centre.value + Vec2.fromAngle(it / 60f) * 60f }; touching(n, round.dropLast(1) + round[0]); chain.part(chain.joints().single { it.to == c.id }); assertNull(second(n).touch)
    }

    /** Arrows of one length that turn against each other draw a straight line (voidfemme, 12/29). */
    @Test fun aFlatEllipseIsAStraightPiece() {
        val f = oval(Vec2(300f, 300f), Vec2(350f, 300f), 50f, 0f); val xs = line(f); assertEquals(100f, xs.maxOf { it.x } - 300f, 0.1f); assertTrue(xs.all { abs(it.y - 300f) < 0.01f })
        // a circle, and an ellipse at the other side
        val p = chain.add(Vec2(240f, 420f), 0f, 60f); pull(p, Vec2(242f, 304f)); assertEquals(-10000 - f.id, p.parent); assertEquals(120f, chain.radius(p), 0.2f); assertEquals(240f, chain.tip(p).x, 0.5f)
        val m = oval(Vec2(350f, 200f), Vec2(350f, 240f), 30f, 1.5f); pull(second(m), Vec2(352f, 297f)); assertEquals(-10000 - f.id, second(m).touch); touching(m, line(f))
        // round the circle, along the line, onto the ellipse
        val c = p.centre.value; val at = chain.joints().single { it.from == -10000 - m.id }.at; val b = line(m).dropLast(1); val j = b.indices.minByOrNull { b[it].distanceTo(at) }!!; val d = if (b[(j + 3) % b.size].x > at.x) 1 else -1
        val way = (40 downTo 1).map { c + Vec2.fromAngle((-Math.PI / 2).toFloat() - it * 0.02f) * 120f } + (241..at.x.toInt()).map { Vec2(it.toFloat(), 300f) } + (1..50).map { b[(j + d * it + b.size) % b.size] }
        val ride = chain.startLinkedRide(way[0]) ?: chain.startRide(way[0])!!; for (q in way.drop(1)) ride.move(q); assertEquals(3, ride.path.size); smooth(ride.points); ride.end()
    }

    /** Dots on one side of where they meet: the line keeps bending the same way, only harder. */
    @Test fun theBendCanGoOnTheSameWayAndTighter() {
        val a = chain.add(Vec2(300f, 300f), 0f, 100f); val b = chain.add(Vec2(360f, 300f), 1.5f, 30f); pull(b, Vec2(398f, 301f)); assertEquals(1, chain.joints().size); assertEquals(40f, chain.radius(b), 0.2f)
        fun ride(way: List<Vec2>): List<Vec2> { val r = chain.startLinkedRide(way[0]) ?: chain.startRide(way[0])!!; for (q in way.drop(1)) r.move(q); assertEquals(2, r.path.size); smooth(r.points); r.end(); return r.points }
        val p = ride((40 downTo 1).map { a.centre.value + Vec2.fromAngle(-it * 0.03f) * 100f } + (1..40).map { b.centre.value + Vec2.fromAngle(it * 0.05f) * 40f })
        assertTrue(p.last().distanceTo(b.centre.value + Vec2.fromAngle(2f) * 40f) < 1f)
        // an ellipse inside a circle, against its rim
        chain.Drag(a, PivotChain.Part.TRIANGLE, chain.tip(a)).move(Vec2(300f, 400f)); chain.settleNow(); val m = oval(Vec2(300f, 330f), Vec2(300f, 350f), 30f, 1.5f); chain.Drag(second(m), PivotChain.Part.TRIANGLE, chain.tip(second(m))).move(Vec2(302f, 398f)); chain.settleNow(); assertEquals(a.id, second(m).touch)
        val at = chain.joints().single { it.from == -10000 - m.id }.at; val l = line(m).dropLast(1); assertTrue(l.all { it.distanceTo(a.centre.value) < 100.3f }); val i = l.indices.minByOrNull { l[it].distanceTo(at) }!!; val d = if (l[(i + 3) % l.size].x < at.x) 1 else -1; val t = (at - a.centre.value).angle()
        ride((20 downTo 1).map { a.centre.value + Vec2.fromAngle(t - it * 0.03f) * 100f } + (1..40).map { l[(i + d * it + l.size) % l.size] })
    }

    @Test fun switchedOffNothingClicks() {
        chain.tracks = null; oval(Vec2(200f, 300f), Vec2(260f, 300f), 25f, 0f); val m = oval(Vec2(400f, 300f), Vec2(340f, 300f), 30f, 3f)
        pull(second(m), Vec2(288f, 302f)); assertNull(second(m).touch); assertTrue(chain.tip(second(m)).distanceTo(Vec2(288f, 302f)) < 0.1f)
    }
}
