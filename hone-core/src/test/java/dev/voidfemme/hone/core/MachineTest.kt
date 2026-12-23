package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Folding
import dev.voidfemme.hone.core.apparatus.InkMachine
import dev.voidfemme.hone.core.apparatus.Machine
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.state
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Chains folded into one pivot, chains of those, straight tracks that turn them, and ink made into them. */
class MachineTest {
    private val chain = PivotChain()
    private fun link(p: ChainPivot, q: ChainPivot) { val d = chain.beginDrag(chain.tip(p))!!; assertEquals(PivotChain.Part.TRIANGLE, d.part); d.move(q.centre.target); chain.settleNow(); assertEquals(q.id, p.next) }
    /** A lead and arms after it, each (length, angle, speed, reverse). */
    private fun chainOf(at: Vec2, vararg arms: Pair<Pair<Float, Float>, Pair<Speed, Boolean>>): ChainPivot {
        val ps = ArrayList<ChainPivot>(); var c = at
        arms.forEachIndexed { i, (g, _) ->
            // linked well apart, then carried to where its arrow is to end
            val q = chain.add(if (i == 0) at else c + Vec2(0f, 1500f), g.second, g.first)
            if (i > 0) { link(ps[i - 1], q); chain.moveDot(q, c); chain.settleNow() }
            ps += q; c += Vec2.fromAngle(g.second) * g.first
        }
        arms.forEachIndexed { i, (_, s) -> if (i > 0) chain.setSpeed(ps[i], Speed.Typed(s.first, s.second)) }
        chain.settleNow(); return ps[0]
    }
    private fun curve(lead: ChainPivot) = chain.gearsOf(lead)!!.let { g -> List(200) { k -> g.pen(2 * PI * k / 40) } }
    private fun same(a: List<Vec2>, b: List<Vec2>, by: Float = 0.05f) = a.zip(b).forEach { (x, y) -> assertEquals("$x $y", 0f, x.distanceTo(y), by) }

    @Test fun foldedItDrawsTheSameCurve() {
        val lead = chainOf(Vec2(300f, 300f), (80f to 0.3f) to (Speed.ONE to false), (50f to 1.2f) to (Speed.of(3, 2) to true), (30f to -2f) to (Speed.of(4, 1) to false))
        val was = curve(lead); val p = Folding.fold(chain, lead, "one")!!
        assertEquals(1, chain.pivots.size); assertTrue(chain.linked(p)); assertEquals(listOf(p), chain.leads()); assertEquals(2L, chain.gearsOf(p)!!.turns)
        val from = p.let { m -> (0 until 4000).minByOrNull { k -> chain.gearsOf(m)!!.pen(2 * PI * k / 1000).distanceTo(was[0]) }!! * 2 * PI / 1000 }
        same(was, List(200) { k -> chain.gearsOf(p)!!.pen(from + 2 * PI * k / 40) }, 0.8f)
        // opened, it is the pivots it was
        val out = Folding.open(chain, p); assertEquals(3, out.size); assertEquals(3, chain.pivots.size)
        assertEquals(Speed.of(3, 2), out[1].speed); assertTrue(out[1].reverse); assertEquals(Speed.of(4, 1), out[2].speed); assertFalse(out[2].reverse)
        assertEquals(80f, chain.radius(out[0]), 0.01f); assertEquals(30f, chain.radius(out[2]), 0.01f)
    }

    @Test fun aMachineOfMachines() {
        val a = Folding.fold(chain, chainOf(Vec2(300f, 300f), (80f to 0f) to (Speed.ONE to false), (30f to 1f) to (Speed.of(3, 1) to true)), "a")!!
        val b = chain.add(chain.tip(a) + Vec2(200f, 0f)); link(a, b); chain.setSpeed(b, Speed.Typed(Speed.of(5, 2), true))
        // a chain of a folded chain and a plain pivot: three arms
        val g = chain.gearsOf(a)!!; assertEquals(3, g.arms.size); assertEquals(2L, g.turns)
        val was = curve(a)
        val c = Folding.fold(chain, a, "c")!!; assertEquals(3, c.machine!!.all.size)
        // folded, and led by a plain one: each of its arms turns as many times as it says for each of its own turns
        val d = chain.add(Vec2(900f, 900f), 0f, 60f); link(d, c); chain.setSpeed(c, Speed.Typed(Speed.of(2, 1), true))
        val arms = chain.gearsOf(d)!!.arms; assertEquals(4, arms.size); assertEquals(listOf(1.0, -2.0, 6.0, 5.0), arms.map { it.turns })
        val whole = curve(d); Folding.open(chain, c); assertEquals(4, chain.from(d).size); same(whole, curve(d))
        assertEquals(200, was.size)
    }

    @Test fun pulledItGrowsAndTurnsAndThePenLeavesItsSizeAlone() {
        val p = Folding.fold(chain, chainOf(Vec2(300f, 300f), (80f to 0f) to (Speed.ONE to false), (30f to 1f) to (Speed.of(3, 1) to true)), "a")!!
        fun size() = chain.gearsOf(p)!!.arms.sumOf { it.reach }
        val far = chain.radius(p); val d = chain.beginDrag(chain.tip(p))!!; d.move(p.centre.target + Vec2.fromAngle(2f) * far * 2f); chain.settleNow()
        assertEquals(220.0, size(), 0.5)
        val g = chain.gearsOf(p)!!; val r = chain.startLinkedRide(g.pen(0.0))!!
        for (k in 1..150) r.move(g.pen(k * 0.045)); r.end(); chain.settleNow()
        assertEquals("the same size after the pen has turned it", 220.0, size(), 0.5)
        assertTrue((r as PivotChain.GearRide).closed)
        assertTrue("its arrow can be taken hold of", chain.radius(p) > 0.29f * 220f)
        // undo's own copy brings all of it back
        val s = chain.state(); chain.remove(p.id); chain.restore(s); chain.settleNow(); assertEquals(220.0, chain.gearsOf(chain.pivots.single())!!.arms.sumOf { it.reach }, 0.5)
    }

    @Test fun aStraightTrackRollsAWheel() {
        chain.host = PivotChain.Rail.Line(Vec2(0f, 500f), Vec2(1000f, 500f), mark = Vec2(400f, 500f)); chain.hostDot = Vec2(400f, 400f)
        val p = chain.add(Vec2(402f, 501f), (PI / 2).toFloat(), 50f)
        chain.hostTipMoved(true); assertNull("off: a line drives nothing", chain.hostNext)
        chain.hostTipMoved(false); chain.racks = true; chain.hostTipMoved(false); chain.moveDot(p, Vec2(500f, 700f)); chain.hostTipMoved(true); chain.moveDot(p, Vec2(401f, 500f)); chain.hostTipMoved(true)
        assertEquals(p.id, chain.hostNext); chain.setSpeed(p, Speed.Typed(Speed.ONE, false)); chain.settleNow()
        // a cycloid: x = vt + r cos, y = r sin, once round for the wheel's own way round
        val g = chain.gearsOf(p)!!; for (k in -20..20) { val s = k * 10f; val q = g.pen(s / 50.0); val a = PI / 2 + s / 50; assertEquals(0f, q.distanceTo(Vec2((400 + s + 50 * cos(a)).toFloat(), (500 + 50 * sin(a)).toFloat())), 0.05f) }
        val r = chain.startLinkedRide(Vec2(400f, 505f))!!; for (x in 400..1400 step 5) r.move(Vec2(x.toFloat(), 505f))
        assertEquals("it stops at the wall", 1000f + 50f * cos(PI / 2 + 12).toFloat(), r.points.last().x, 0.6f); r.end(); chain.settleNow(); assertEquals(400f, p.centre.value.x, 0.01f)
        // two arms alike, turning against each other, draw a wave
        val q = chain.add(Vec2(800f, 200f), (PI / 2).toFloat(), 50f); link(p, q); chain.setSpeed(q, Speed.Typed(Speed.ONE, true)); q.let { val d = chain.beginDrag(chain.tip(it))!!; d.move(it.centre.target + (chain.tip(p) - p.centre.target)) }; chain.settleNow()
        val w = chain.gearsOf(p)!!; val y0 = p.centre.value; val far = chain.radius(p); val up = chain.angle(p)
        for (k in 0..40) { val t = k * 0.1; val z = w.pen(t) - y0 - Vec2((t * far).toFloat(), 0f); assertEquals("only to and fro along one line", 0f, z.dot(Vec2.fromAngle(up).perpendicular()), 0.2f) }
    }

    @Test fun aTrackPullsAnArrowOutIntoASpiral() {
        chain.racks = true; chain.host = PivotChain.Rail.Line(Vec2(300f, 550f), Vec2(1300f, 550f), mark = Vec2(420f, 550f)); chain.hostDot = Vec2(420f, 500f)
        val p = chain.add(Vec2(300f, 500f), 0.4f, 60f); val d = chain.beginDrag(chain.tip(p))!!; d.move(Vec2(421f, 500f)); chain.settleNow()
        assertEquals(PivotChain.HOST, p.next); assertTrue(chain.winds(p)); assertFalse(chain.isString(p)); assertTrue(chain.isGear(p)); chain.setSpeed(p, Speed.Typed(Speed.ONE, false))
        val g = chain.gearsOf(p)!!; val c = p.centre.value
        for (k in 0..30) { val t = k * 0.2; val v = g.pen(t) - c; assertEquals("as much further out for every turn", 120 + 120 * t, v.length().toDouble(), 0.1) }
        val r = chain.startLinkedRide(Vec2(420f, 500f))!!; for (x in 420..900 step 4) r.move(Vec2(x.toFloat(), 500f)); assertTrue(r.points.size > 100)
        for (i in 1 until r.points.size - 1) assertTrue(r.points[i].distanceTo(c) >= r.points[i - 1].distanceTo(c) - 0.01f)
        r.end(); chain.settleNow(); assertEquals(0f, chain.tip(p).distanceTo(Vec2(420f, 500f)), 0.01f)
        // the walls let go: it is an arrow again
        chain.host = null; chain.hostDot = null; assertNull(p.next)
    }

    @Test fun inkBecomesTheArmsThatDrawIt() {
        fun heart(t: Double) = Vec2((400 + 6 * 16 * sin(t) * sin(t) * sin(t)).toFloat(), (400 - 6 * (13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t))).toFloat())
        val line = (0..200).map { heart(2 * PI * it / 200) }
        for (l in listOf(line, line.reversed())) {
            val m = InkMachine.of(l, "heart")!!
            assertTrue("${m.machine.count}", m.machine.count in 3..30); assertTrue(InkMachine.stray(m.machine, m.middle, l) <= 3.0)
            assertTrue("fewer are further off", InkMachine.stray(m.machine.with(2), m.middle, l) > 5.0)
            val p = Folding.place(chain, m.machine, m.middle); val g = chain.gearsOf(p)!!; assertEquals(1L, g.turns)
            for (k in 0..60) { val q = g.pen(2 * PI * k / 60); assertTrue(l.minOf { hypot(it.x - q.x, it.y - q.y) } < 4f) }
            assertEquals(m.machine.count, Folding.open(chain, p).size); chain.clear()
        }
        assertNull("its ends don't meet", InkMachine.of(line.take(120), "part")); assertNull(InkMachine.of(line.map { it * 0.02f }, "dot"))
    }

    @Test fun keptAsText() {
        val m = Machine("two\twords", listOf(Machine.Arm(80.5, 0.1, 1, 1), Machine.Arm(3.0, -2.0, -7, 3)), 1)
        val back = Machine.decode(Machine.encode(listOf(m)) + "\nnonsense\nx\t1\t1,2,0,1").single()
        assertEquals("two words", back.name); assertEquals(m.all, back.all); assertEquals(1, back.count); assertNotNull(back.rest(0.0))
    }
}
