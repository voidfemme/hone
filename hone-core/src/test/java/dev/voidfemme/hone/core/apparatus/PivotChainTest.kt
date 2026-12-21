package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos

/**
 * voidfemme's 12/20 idea: pivots in the tray, each a dot and a triangle. Line the triangles up where
 * the arcs should meet, then one pen stroke rides one rail and is handed to the next at the
 * meeting point, with a smooth (tangent) joint.
 */
class PivotChainTest {

    private fun deg(d: Double) = (d * PI / 180.0).toFloat()
    private fun onCircle(c: Vec2, r: Float, degrees: Double) = c + Vec2.fromAngle(deg(degrees)) * r

    /** A at the origin reaching 100 to the right; B's dot at (160, 0), its triangle aimed at A's rail. */
    private fun twoJoined(): Triple<PivotChain, ChainPivot, ChainPivot> {
        val ch = PivotChain()
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val b = ch.add(Vec2(160f, 0f), angle = PI.toFloat(), length = 30f)
        ch.settleNow()
        val joined = ch.aim(b, Vec2(104f, 5f))
        assertEquals(a, joined, "B's tip clicks onto A's rail")
        ch.settleNow()
        return Triple(ch, a, b)
    }

    /** The biggest turn between consecutive pieces of the line, degrees (ignores tiny steps). */
    private fun sharpestTurn(pts: List<Vec2>): Double {
        val segs = pts.zipWithNext().map { (p, q) -> q - p }.filter { it.length() > 0.2f }
        return segs.zipWithNext().maxOf { (u, v) ->
            val c = (u.dot(v) / (u.length() * v.length())).toDouble().coerceIn(-1.0, 1.0)
            acos(c) * 180.0 / PI
        }
    }

    @org.junit.Test fun aJoinedTipSitsOnBothRailsInLineWithBothDots() {
        val (ch, a, b) = twoJoined()
        val p = ch.tip(b)
        assertEquals(100f, p.x, 0.01f); assertEquals(0f, p.y, 0.01f)
        assertEquals(60f, ch.radius(b), 0.01f, "B now reaches exactly to A's rail")
        // tangent: the two dots and the meeting point are on one line
        val cross = (ch.centre(a) - p).let { u -> (ch.centre(b) - p).let { v -> u.x * v.y - u.y * v.x } }
        assertEquals(0f, cross, 0.01f)
        assertEquals(listOf(PivotChain.Joint(b.id, a.id, p)), ch.joints())
    }

    @org.junit.Test fun farFromAMeetingPointTheTriangleJustFollows() {
        val ch = PivotChain()
        ch.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val b = ch.add(Vec2(160f, 0f))
        ch.settleNow()
        assertNull(ch.aim(b, Vec2(160f, 90f)))
        assertNull(b.joinedTo)
        assertEquals(90f, ch.radius(b), 0.01f)
    }

    @org.junit.Test fun theFarCrossingJoinsToo() {
        // B's dot inside A's circle, its tip on the far side: B's circle holds A's inside it
        val ch = PivotChain()
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 50f)
        val b = ch.add(Vec2(20f, 0f))
        ch.settleNow()
        assertEquals(a, ch.aim(b, Vec2(-48f, 3f)))
        assertEquals(-1, b.side)
        assertEquals(70f, ch.radius(b), 0.01f)
    }

    @org.junit.Test fun movingADotKeepsTheJointTangent() {
        val (ch, a, b) = twoJoined()
        a.centre.target = Vec2(-30f, 40f)
        ch.settleNow()
        val p = ch.tip(b)
        assertEquals(ch.radius(a), p.distanceTo(ch.centre(a)), 0.01f, "the tip stays on A's rail")
        val cross = (ch.centre(a) - p).let { u -> (ch.centre(b) - p).let { v -> u.x * v.y - u.y * v.x } }
        assertEquals(0f, cross, 0.05f, "and in line with both dots")
    }

    @org.junit.Test fun noLoops() {
        val (ch, a, b) = twoJoined()
        // A's tip can't go onto B's rail: B already hangs off A
        assertFalse(ch.canJoin(a, b))
        assertNull(ch.aim(a, ch.tip(b)))
        assertFalse(ch.canJoin(a, a))
    }

    @org.junit.Test fun takingAPieceAwayFreesWhatHungOffIt() {
        val (ch, a, b) = twoJoined()
        val was = ch.tip(b)
        ch.remove(a.id)
        assertNull(b.joinedTo)
        assertEquals(was.x, ch.tip(b, true).x, 0.01f); assertEquals(was.y, ch.tip(b, true).y, 0.01f)
        assertEquals(1, ch.pivots.size)
    }

    @org.junit.Test fun thePenIsHandedOnAtTheMeetingLineWithNoCorner() {
        val (ch, a, b) = twoJoined()
        // a pen wobbling a little off the rails: down A from -60 degrees to the joint, then on round B
        val pen = ArrayList<Vec2>()
        for (k in -60..-2 step 2) pen += onCircle(ch.centre(a), 103f, k.toDouble())
        for (k in 178 downTo 90 step 2) pen += onCircle(ch.centre(b), 57f, k.toDouble())
        val ride = assertNotNull(ch.startRide(pen.first()))
        assertEquals(a.id, ride.on)
        for (p in pen.drop(1)) ride.move(p)
        assertEquals(listOf(a.id, b.id), ride.path, "handed from A to B once")
        assertEquals(b.id, ride.on)
        // every point lies on one rail or the other
        for (p in ride.points) {
            val off = minOf(abs(p.distanceTo(ch.centre(a)) - 100f), abs(p.distanceTo(ch.centre(b)) - 60f))
            assertTrue(off < 0.01f, "point $p is on a rail")
        }
        assertTrue(ride.points.any { it.distanceTo(ch.tip(b)) < 1e-3f }, "the line passes exactly through the meeting point")
        assertTrue(sharpestTurn(ride.points) < 3.0, "smooth all the way (${sharpestTurn(ride.points)} deg)")
        assertEquals(160f, ride.points.last().x, 0.5f); assertEquals(60f, ride.points.last().y, 0.5f)
    }

    @org.junit.Test fun goingBackAcrossTheLineHandsItBack() {
        val (ch, a, b) = twoJoined()
        val ride = assertNotNull(ch.startRide(onCircle(ch.centre(a), 100f, -20.0)))
        ride.move(onCircle(ch.centre(b), 60f, 160.0))
        assertEquals(b.id, ride.on)
        ride.move(onCircle(ch.centre(a), 100f, -15.0))
        assertEquals(a.id, ride.on)
        assertEquals(listOf(a.id, b.id, a.id), ride.path)
    }

    @org.junit.Test fun theOppositeSideOfTheRailIsNotAJoint() {
        // the dots' line crosses A's rail twice; only the crossing at the joint hands the pen on
        val (ch, a, _) = twoJoined()
        val ride = assertNotNull(ch.startRide(onCircle(ch.centre(a), 100f, 150.0)))
        for (k in 152..210 step 2) ride.move(onCircle(ch.centre(a), 100f, k.toDouble()))
        assertEquals(listOf(a.id), ride.path)
    }

    @org.junit.Test fun threeInAChainMakeOneSmoothStroke() {
        // A, then B off A's rail, then C off B's rail: an S and back
        val ch = PivotChain()
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val b = ch.add(Vec2(160f, 0f))
        ch.settleNow()
        assertEquals(a, ch.aim(b, Vec2(100f, 0f)))
        ch.settleNow()
        // C's dot below B; its tip on B's rail, toward C
        val c = ch.add(Vec2(160f, 140f))
        ch.settleNow()
        assertEquals(b, ch.aim(c, Vec2(160f, 60f)))
        ch.settleNow()
        assertEquals(80f, ch.radius(c), 0.01f)
        val pen = ArrayList<Vec2>()
        for (k in -40..-2 step 2) pen += onCircle(ch.centre(a), 100f, k.toDouble())
        for (k in 178 downTo 92 step 2) pen += onCircle(ch.centre(b), 60f, k.toDouble())
        for (k in -88..40 step 2) pen += onCircle(ch.centre(c), 80f, k.toDouble())
        val ride = assertNotNull(ch.startRide(pen.first()))
        for (p in pen.drop(1)) ride.move(p)
        assertEquals(listOf(a.id, b.id, c.id), ride.path)
        assertTrue(sharpestTurn(ride.points) < 3.0, "smooth (${sharpestTurn(ride.points)} deg)")
    }

    @org.junit.Test fun penAwayFromEveryRailDoesNotRide() {
        val (ch, _, _) = twoJoined()
        assertNull(ch.startRide(Vec2(0f, 0f)))
        assertNull(ch.startRide(Vec2(400f, 400f)))
    }

    @org.junit.Test fun dragsCarryTheDotOrAimTheTriangle() {
        val ch = PivotChain()
        val a = ch.add(Vec2(100f, 100f), angle = HALF_PI_F, length = 80f)
        ch.settleNow()
        val d = assertNotNull(ch.beginDrag(Vec2(102f, 101f)))
        assertEquals(PivotChain.Part.DOT, d.part)
        d.move(Vec2(202f, 101f))
        ch.settleNow()
        assertEquals(200f, ch.centre(a).x, 0.01f)
        assertEquals(80f, ch.radius(a), 0.01f, "carrying the dot keeps the reach")
        // the triangle sits just inside the tip, pointing away from the dot
        val t = ch.tip(a)
        val tri = assertNotNull(ch.beginDrag(t + Vec2(0f, -8f)))
        assertEquals(PivotChain.Part.TRIANGLE, tri.part)
        tri.move(t + Vec2(40f, -8f))
        ch.settleNow()
        assertEquals(t.x + 40f, ch.tip(a).x, 0.01f)
    }

    @org.junit.Test fun theShownTipGlidesToAJointAndSettles() {
        val ch = PivotChain()
        ch.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val b = ch.add(Vec2(160f, 0f), angle = PI.toFloat(), length = 30f)
        ch.settleNow()
        ch.aim(b, Vec2(104f, 5f))
        assertFalse(ch.atRest())
        repeat(200) { ch.step() }
        assertTrue(ch.atRest())
        assertEquals(100f, b.shownTip.value.x, 0.05f)
    }
}
