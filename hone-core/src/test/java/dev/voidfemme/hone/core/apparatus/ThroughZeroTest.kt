package dev.voidfemme.hone.core.apparatus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** A circle that shrinks to nothing under a tip-to-tip meeting comes out the other side (voidfemme, 12/21). */
class ThroughZeroTest {
    /** Two pivots 200 apart, tips met between them: [first] is the one whose arrow sets the other's reach. */
    private fun met(chain: PivotChain): Pair<ChainPivot, ChainPivot> {
        val a = chain.add(Vec2(100f, 300f), 0f, 100f)
        val b = chain.add(Vec2(300f, 300f), PI_F, 70f)
        chain.aim(b, Vec2(205f, 300f))
        assertEquals(a.id, b.parent)
        return a to b
    }

    private fun check(chain: PivotChain, a: ChainPivot, b: ChainPivot, reach: Float) {
        val want = abs(200f - reach)
        assertEquals("b's circle with a at $reach", want, chain.radius(b, true), 0.05f)
        // the meeting is on both circles, and b's tip is still on it
        val j = chain.joints(true).single()
        assertEquals(100f + reach, j.at.x, 0.05f)
        assertTrue("tip ${chain.tip(b, true)} meeting ${j.at} at $reach", chain.tip(b, true).distanceTo(j.at) < 0.1f)
    }

    @Test fun growingOneArrowPastTheOthersDotAndBack() {
        val chain = PivotChain()
        val (a, b) = met(chain)
        for (r in (100..320 step 1) + (320 downTo 100 step 7)) {
            chain.aim(a, Vec2(100f + r, 300f))
            check(chain, a, b, r.toFloat())
        }
    }

    @Test fun carryingTheDotAcrossTheCircleAndBack() {
        val chain = PivotChain()
        val (a, b) = met(chain)
        for (x in (300 downTo 104 step 3) + (104..300 step 5)) {
            chain.moveDot(b, Vec2(x.toFloat(), 300f))
            assertEquals(abs(x - 200f), chain.radius(b, true), 0.05f)
            assertTrue("at $x", chain.tip(b, true).distanceTo(Vec2(200f, 300f)) < 0.1f)
        }
        assertEquals(a.id, b.parent)
    }

    @Test fun aThirdPivotFollowsThrough() {
        val chain = PivotChain()
        val (a, b) = met(chain)
        // c hangs off b, straight below it
        val c = chain.add(Vec2(300f, 500f), -HALF_PI_F, 90f)
        chain.aim(b, Vec2(300f, 400f))
        assertEquals(b.id, chain.aim(c, Vec2(300f, 402f)))
        var was = chain.radius(c, true)
        for (r in 100..320) {
            chain.aim(a, Vec2(100f + r, 300f))
            val now = chain.radius(c, true)
            assertTrue("no jump at $r: $was to $now", abs(now - was) < 1.1f)
            assertEquals(200f - abs(200f - r), now, 0.1f)
            was = now
        }
    }

    @Test fun aWallsLineCrossedByTheDot() {
        val chain = PivotChain()
        chain.host = PivotChain.Rail.Line(Vec2(0f, 100f), Vec2(400f, 100f), mark = Vec2(200f, 100f))
        val b = chain.add(Vec2(200f, 160f), -HALF_PI_F, 40f)
        assertEquals(PivotChain.HOST, chain.aim(b, Vec2(200f, 104f)))
        for (y in 160 downTo 40 step 3) {
            chain.moveDot(b, Vec2(200f, y.toFloat()))
            assertEquals(abs(y - 100f), chain.radius(b, true), 0.05f)
            assertTrue("at $y", chain.tip(b, true).distanceTo(Vec2(200f, 100f)) < 0.1f)
        }
    }

    /** After the crossing one pen stroke still goes from one circle to the other with no corner. */
    @Test fun thePenStillPassesTheMeeting() {
        val chain = PivotChain()
        val (a, b) = met(chain)
        chain.aim(a, Vec2(360f, 300f)); chain.settleNow()
        assertEquals(60f, chain.radius(b), 0.05f)
        for (from in listOf(a, b)) {
            val c = chain.centre(from); val r = chain.radius(from)
            val ride = chain.startRide(c + Vec2.fromAngle(-0.4f) * r)!!
            val to = chain.centre(if (from === a) b else a); val r2 = chain.radius(if (from === a) b else a)
            for (k in -8..8) ride.move((if (k < 0) c else to) + Vec2.fromAngle(k * 0.05f) * (if (k < 0) r else r2))
            assertEquals(2, ride.path.size)
            val seg = ride.points.zipWithNext { p, q -> q - p }.filter { it.length() > 0.2f }
            assertTrue(seg.zipWithNext().all { (u, v) -> abs(angleDelta(u.angle(), v.angle())) < 0.1f })
        }
    }

    /** From two tips that meet, the pen takes the circle it follows, either way round. */
    @Test fun fromMetTipsThePenChoosesTheCircle() {
        for (first in listOf(0, 1)) for (way in listOf(1, -1)) for (off in listOf(Vec2(0f, 0f), Vec2(3f, 2f), Vec2(-3f, -2f))) {
            val chain = PivotChain()
            val (a, b) = met(chain); chain.settleNow()
            val p = if (first == 0) a else b
            val c = chain.centre(p); val r = chain.radius(p); val s = chain.angle(p)
            val ride = chain.startRide(Vec2(200f, 300f) + off)!!
            for (k in 1..30) ride.move(c + Vec2.fromAngle(s + way * k * 0.05f) * r)
            assertEquals("$first $way $off", listOf(p.id), ride.path)
            assertTrue(ride.points.all { abs(it.distanceTo(c) - r) < 0.05f })
            // the other's arrow is still at the meeting
            assertTrue(chain.tip(if (first == 0) b else a).distanceTo(Vec2(200f, 300f)) < 0.1f)
        }
    }

    // ---------- a gear curve from any arrow ----------

    private fun gears(vararg speeds: String): PivotChain {
        val chain = PivotChain()
        val lengths = listOf(110f, 45f, 25f)
        var x = 300f
        val all = (0..speeds.size).map { k -> chain.add(Vec2(x, 300f), 0f, lengths[k] - 20f).also { x += lengths[k] } }
        chain.settleNow()
        for (k in speeds.indices) {
            val d = chain.beginDrag(chain.tip(all[k]) - Vec2(3f, 0f))!!
            d.move(chain.centre(all[k + 1]) - Vec2(3f, 0f)); chain.settleNow()
            assertEquals(all[k + 1].id, all[k].next)
        }
        speeds.forEachIndexed { k, s -> chain.setSpeed(all[k + 1], Speed.parse(s)!!) }
        return chain
    }

    @Test fun everyArrowDrawsTheSameWholeCurve() {
        // ellipse, deltoid with sharp points (45 of 110 is near enough: rounded), five-thirds star, three arms, same way
        for (speeds in listOf(arrayOf("-1"), arrayOf("-2"), arrayOf("-5/3"), arrayOf("-2", "3"), arrayOf("+2", "-1/2"), arrayOf("-22/9"))) {
            for (arm in 0..speeds.size) for (way in listOf(1, -1)) for (gap in listOf(2.0, 14.0)) {
                val chain = gears(*speeds)
                val lead = chain.leads().single()
                val g = chain.gearsOf(lead)!!
                val whole = g.turns!! * 2 * Math.PI
                val ride = chain.startLinkedRide(g.tip(arm, 0.0)) as PivotChain.GearRide
                val held = ride.arm
                // the pen, a hand's wobble off the line, [gap] dp a move
                val n = (whole * g.reach / gap).toInt()
                for (k in 1..n + 3) {
                    val at = g.tip(arm, way * whole * k / n)
                    ride.move(at + Vec2.fromAngle(k * 1.7f) * 1.5f)
                }
                val name = "${speeds.toList()} arrow $arm (held $held) way $way gap $gap"
                assertTrue("$name closes, turned ${ride.turned} of $whole", ride.closed)
                assertEquals(name, way.toDouble(), Math.signum(ride.turned), 0.0)
                assertEquals(name, 0f, ride.points.first().distanceTo(ride.points.last()), 1e-3f)
            }
        }
    }

    @Test fun aHeldArrowGoesBackTheWayItCame() {
        val chain = gears("-2")
        val g = chain.gearsOf(chain.leads().single())!!
        val ride = chain.startLinkedRide(g.tip(1, 0.0)) as PivotChain.GearRide
        assertEquals(1, ride.arm)
        for (k in 1..60) ride.move(g.tip(1, k * 0.02))
        assertEquals(1.2, ride.turned, 0.01)
        for (k in 59 downTo 0) ride.move(g.tip(1, k * 0.02))
        assertEquals(0.0, ride.turned, 0.05)
    }

    @Test fun theArrowItselfTurnsTheChainFromWhereItRests() {
        val chain = gears("-5/3")
        val lead = chain.leads().single()
        val g = chain.gearsOf(lead)!!
        (chain.startLinkedRide(g.tip(1, 0.0))!!).apply { for (k in 1..100) move(g.tip(1, k * 0.013)); end() }
        // a second stroke, taken up at the resting arrow, starts exactly where the first stopped
        val last = chain.pivots.first { it.id == lead.next }
        assertTrue(chain.tip(last).distanceTo(g.tip(1, 1.3)) < 0.5f)
        val again = chain.startLinkedRide(chain.tip(last)) as PivotChain.GearRide
        assertEquals(1, again.arm)
        assertTrue(again.points.first().distanceTo(g.tip(1, 1.3)) < 0.5f)
    }

    @Test fun thePenDrawsOnACircleThatPassesADot() {
        val chain = PivotChain()
        val a = chain.add(Vec2(100f, 100f), 0f, 100f)
        val b = chain.add(Vec2(212f, 100f), 0f, 60f)
        chain.settleNow()
        assertTrue(chain.railBeats(b, Vec2(200f, 100f)))
        assertTrue(!chain.railBeats(b, Vec2(209f, 100f)))
        assertEquals(a.id, chain.startRide(Vec2(200f, 100f))!!.on)
    }
}
