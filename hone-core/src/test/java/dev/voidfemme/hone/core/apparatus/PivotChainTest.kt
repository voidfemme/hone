package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos

/**
 * voidfemme's 12/20 idea: pivots in the tray, each a dot and a triangle. Triangle tips are magnetic:
 * brought tip to tip they click together, lined up, and one pen stroke rides one rail and is
 * handed to the next at the meeting, with a smooth (tangent) joint. The apparatus is a pivot too.
 */
class PivotChainTest {

    private val pi = PI.toFloat()
    private fun deg(d: Double) = (d * PI / 180.0).toFloat()
    private fun onCircle(c: Vec2, r: Float, degrees: Double) = c + Vec2.fromAngle(deg(degrees)) * r
    private fun cross(o: Vec2, a: Vec2, b: Vec2) = (a - o).let { u -> (b - o).let { v -> u.x * v.y - u.y * v.x } }

    /** A at the origin, its triangle tip at (100, 0); B's dot at (160, 0), its tip pulled to A's tip. */
    private fun twoJoined(): Triple<PivotChain, ChainPivot, ChainPivot> {
        val ch = PivotChain()
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val b = ch.add(Vec2(160f, 0f), angle = pi, length = 30f)
        ch.settleNow()
        assertEquals(a.id, ch.aim(b, Vec2(104f, 5f)), "B's tip clicks onto A's tip")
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

    @org.junit.Test fun tipsMeetLinedUpOnBothRails() {
        val (ch, a, b) = twoJoined()
        val p = ch.tip(b)
        assertEquals(100f, p.x, 0.01f); assertEquals(0f, p.y, 0.01f)
        assertEquals(100f, ch.tip(a).x, 0.01f); assertEquals(0f, ch.tip(a).y, 0.01f)
        assertEquals(60f, ch.radius(b), 0.01f, "B now reaches exactly to A's rail")
        assertEquals(0f, cross(p, ch.centre(a), ch.centre(b)), 0.01f, "tangent: both dots and the meeting in one line")
        val j = ch.joints().single()
        assertEquals(b.id, j.from); assertEquals(a.id, j.to)
        assertEquals(0f, j.at.distanceTo(p), 1e-3f)
    }

    @org.junit.Test fun aTipOnARailButAwayFromTheOtherTipDoesNotJoin() {
        // voidfemme: tip to tip, not a tip put on a rail or a dot
        val ch = PivotChain()
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val b = ch.add(Vec2(160f, 0f))
        ch.settleNow()
        assertNull(ch.aim(b, Vec2(0f, 100f)), "on A's rail, far from A's tip")
        assertNull(ch.aim(b, Vec2(2f, 2f)), "on A's dot")
        assertNull(b.parent)
        assertNull(ch.aim(b, Vec2(160f, 90f)))
        assertEquals(90f, ch.radius(b), 0.01f)
        assertEquals(100f, ch.radius(a), 0.01f)
    }

    @org.junit.Test fun theFarCrossingJoinsToo() {
        // B's dot inside A's circle, A's tip on the far side: B's circle holds A's inside it
        val ch = PivotChain()
        val a = ch.add(Vec2(0f, 0f), angle = pi, length = 50f)
        val b = ch.add(Vec2(20f, 0f))
        ch.settleNow()
        assertEquals(a.id, ch.aim(b, Vec2(-48f, 3f)))
        assertEquals(-1, b.side)
        assertEquals(70f, ch.radius(b), 0.01f)
    }

    @org.junit.Test fun movingADotKeepsTheMeetingTangent() {
        val (ch, a, b) = twoJoined()
        a.centre.target = Vec2(-30f, 40f)
        ch.settleNow()
        val p = ch.joints().single().at
        assertEquals(ch.radius(a), p.distanceTo(ch.centre(a)), 0.01f, "the meeting stays on A's rail")
        assertEquals(ch.radius(b), p.distanceTo(ch.centre(b)), 0.01f, "and on B's")
        assertEquals(0f, cross(p, ch.centre(a), ch.centre(b)), 0.05f, "and in line with both dots")
    }

    @org.junit.Test fun afterTheKissTheTrianglesAreFreeAndTheMeetingStays() {
        val (ch, a, b) = twoJoined()
        // swing B's triangle round: only its angle changes, A sets its reach
        assertNull(ch.aim(b, Vec2(160f, 90f)))
        assertEquals(60f, ch.radius(b), 0.01f)
        assertEquals(160f, ch.tip(b, true).x, 0.01f); assertEquals(60f, ch.tip(b, true).y, 0.01f)
        assertEquals(1, ch.joints().size, "the meeting stays")
        // swing A's: A's reach can still change, and B follows to stay tangent
        ch.aim(a, Vec2(0f, 120f))
        ch.settleNow()
        assertEquals(120f, ch.radius(a), 0.01f)
        assertEquals(40f, ch.radius(b), 0.01f)
        // a tap on the meeting undoes it
        assertEquals(b, ch.meetingAt(Vec2(121f, 2f)))
        ch.part(b)
        assertTrue(ch.joints().isEmpty())
        assertEquals(40f, ch.radius(b), 0.01f)
    }

    @org.junit.Test fun noLoops() {
        val (ch, a, b) = twoJoined()
        // swing A's triangle off and back onto B's: already met, nothing new
        ch.aim(b, Vec2(160f, 90f)); ch.settleNow()
        assertNull(ch.aim(a, ch.tip(b, true)))
        assertEquals(1, ch.joints().size)
        // a third piece can't make a ring: C off B, then A's tip to C's
        val c = ch.add(Vec2(160f, 200f), angle = -HALF_PI_F, length = 30f)
        ch.settleNow()
        assertEquals(b.id, ch.aim(c, ch.tip(b, true)))
        ch.settleNow()
        ch.aim(c, Vec2(260f, 200f)); ch.settleNow()
        assertNull(ch.aim(a, ch.tip(c, true)), "A can't hang off C, and C already hangs off B")
        assertEquals(2, ch.joints().size)
    }

    @org.junit.Test fun theTriangleRidesUnderThePen() {
        val (ch, a, b) = twoJoined()
        val ride = assertNotNull(ch.startRide(onCircle(ch.centre(a), 100f, -60.0)))
        ride.move(onCircle(ch.centre(a), 100f, -30.0))
        assertEquals(-30f, (ch.tip(a) - ch.centre(a)).angle() * 180f / pi, 0.1f, "A's triangle is the drawing point")
        ride.move(onCircle(ch.centre(b), 60f, 150.0))
        assertEquals(b.id, ride.on)
        assertEquals(150f, (ch.tip(b) - ch.centre(b)).angle() * 180f / pi, 0.1f, "now B's triangle draws")
    }

    @org.junit.Test fun takingAPieceAwayFreesWhatHungOffIt() {
        val (ch, a, b) = twoJoined()
        val was = ch.tip(b)
        ch.remove(a.id)
        assertNull(b.parent)
        assertEquals(was.x, ch.tip(b, target = true).x, 0.01f); assertEquals(was.y, ch.tip(b, target = true).y, 0.01f)
        assertEquals(1, ch.pivots.size)
    }

    @org.junit.Test fun thePenIsHandedOnAtTheMeetingLineWithNoCorner() {
        val (ch, a, b) = twoJoined()
        // a pen wobbling a little off the rails: down A from -60 degrees to the meeting, then on round B
        val pen = ArrayList<Vec2>()
        for (k in -60..-2 step 2) pen += onCircle(ch.centre(a), 103f, k.toDouble())
        for (k in 178 downTo 90 step 2) pen += onCircle(ch.centre(b), 57f, k.toDouble())
        val ride = assertNotNull(ch.startRide(pen.first()))
        assertEquals(a.id, ride.on)
        for (p in pen.drop(1)) ride.move(p)
        assertEquals(listOf(a.id, b.id), ride.path, "handed from A to B once")
        for (p in ride.points) {
            val off = minOf(abs(p.distanceTo(ch.centre(a)) - 100f), abs(p.distanceTo(ch.centre(b)) - 60f))
            assertTrue(off < 0.01f, "point $p is on a rail")
        }
        assertTrue(ride.points.any { it.distanceTo(ch.joints().single().at) < 1e-3f }, "the line passes exactly through the meeting")
        assertTrue(sharpestTurn(ride.points) < 3.0, "smooth all the way (${sharpestTurn(ride.points)} deg)")
        assertEquals(160f, ride.points.last().x, 0.5f); assertEquals(60f, ride.points.last().y, 0.5f)
    }

    @org.junit.Test fun goingBackAcrossTheLineHandsItBack() {
        val (ch, a, b) = twoJoined()
        val ride = assertNotNull(ch.startRide(onCircle(ch.centre(a), 100f, -20.0)))
        ride.move(onCircle(ch.centre(b), 60f, 160.0))
        assertEquals(b.id, ride.on)
        ride.move(onCircle(ch.centre(a), 100f, -15.0))
        assertEquals(listOf(a.id, b.id, a.id), ride.path)
    }

    @org.junit.Test fun theOppositeSideOfTheRailIsNotAMeeting() {
        val (ch, a, _) = twoJoined()
        val ride = assertNotNull(ch.startRide(onCircle(ch.centre(a), 100f, 150.0)))
        for (k in 152..210 step 2) ride.move(onCircle(ch.centre(a), 100f, k.toDouble()))
        assertEquals(listOf(a.id), ride.path)
    }

    @org.junit.Test fun threeInAChainMakeOneSmoothStroke() {
        val (ch, a, b) = twoJoined()
        // B's triangle swung round to the bottom of its circle, where C will meet it
        assertNull(ch.aim(b, Vec2(160f, 60f)))
        assertEquals(60f, ch.radius(b), 0.01f, "B's reach is set by A, so only the angle changes")
        // C below B, its tip brought to B's second tip
        val c = ch.add(Vec2(160f, 140f), angle = -HALF_PI_F, length = 30f)
        ch.settleNow()
        assertEquals(b.id, ch.aim(c, Vec2(158f, 63f)))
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
        val t = ch.tip(a)
        val tri = assertNotNull(ch.beginDrag(t + Vec2(0f, -8f)))
        assertEquals(PivotChain.Part.TRIANGLE, tri.part)
        tri.move(t + Vec2(40f, -8f))
        ch.settleNow()
        assertEquals(t.x + 40f, ch.tip(a).x, 0.01f)
    }

    @org.junit.Test fun theShownTipGlidesIntoTheMeetingAndSettles() {
        val ch = PivotChain()
        ch.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val b = ch.add(Vec2(160f, 0f), angle = pi, length = 30f)
        ch.settleNow()
        ch.aim(b, Vec2(104f, 5f))
        assertFalse(ch.atRest())
        repeat(200) { ch.step() }
        assertTrue(ch.atRest())
        assertEquals(100f, b.arm.shown.value.x, 0.05f)
    }

    // ---------- the apparatus as one more pivot ----------

    @org.junit.Test fun aPieceMeetsTheCompassTipAndThePenGoesOnToIt() {
        // compass mode: the triangle's tip at (100, 0) sweeps a circle of 100 round the ring at the origin
        val ch = PivotChain()
        ch.host = PivotChain.Rail.Circle(Vec2(0f, 0f), 100f, mark = Vec2(100f, 0f))
        val b = ch.add(Vec2(160f, 0f), angle = pi, length = 30f)
        ch.settleNow()
        assertEquals(PivotChain.HOST, ch.aim(b, Vec2(103f, -4f)))
        assertEquals(60f, ch.radius(b), 0.01f)
        assertTrue(ch.hostJoined)
        val pen = ArrayList<Vec2>()
        for (k in -60..-2 step 2) pen += onCircle(Vec2(0f, 0f), 102f, k.toDouble())
        for (k in 178 downTo 100 step 2) pen += onCircle(ch.centre(b), 58f, k.toDouble())
        val ride = assertNotNull(ch.startRide(pen.first()))
        assertEquals(PivotChain.HOST, ride.on)
        for (p in pen.drop(1)) ride.move(p)
        assertEquals(listOf(PivotChain.HOST, b.id), ride.path)
        assertTrue(sharpestTurn(ride.points) < 3.0, "smooth (${sharpestTurn(ride.points)} deg)")
    }

    @org.junit.Test fun theApparatusRailOnlyRidesOnceSomethingHangsOffIt() {
        val ch = PivotChain()
        ch.host = PivotChain.Rail.Circle(Vec2(0f, 0f), 100f, mark = Vec2(100f, 0f))
        assertNull(ch.startRide(Vec2(100f, 0f)), "on its own the apparatus works as before")
        // and its rail away from its tip doesn't pull a triangle in
        val b = ch.add(Vec2(0f, 160f), angle = -HALF_PI_F, length = 30f)
        ch.settleNow()
        assertNull(ch.aim(b, Vec2(0f, 100f)))
    }

    @org.junit.Test fun onTwoWallsTheTrackIsAStraightRailWithATangentArc() {
        // D: the carriage's track runs along y = 0 from x 0 to 300; the carriage is at x 198
        val ch = PivotChain()
        ch.host = PivotChain.Rail.Line(Vec2(0f, 0f), Vec2(300f, 0f), mark = Vec2(198f, 0f))
        val b = ch.add(Vec2(200f, 80f), angle = -HALF_PI_F, length = 50f)
        ch.settleNow()
        assertEquals(PivotChain.HOST, ch.aim(b, Vec2(205f, 6f)))
        val t = ch.tip(b)
        assertEquals(200f, t.x, 0.01f); assertEquals(0f, t.y, 0.01f)
        assertEquals(80f, ch.radius(b), 0.01f)
        val pen = ArrayList<Vec2>()
        for (x in 40..196 step 4) pen += Vec2(x.toFloat(), 3f)
        for (k in -88..60 step 2) pen += onCircle(ch.centre(b), 82f, k.toDouble())
        val ride = assertNotNull(ch.startRide(pen.first()))
        for (p in pen.drop(1)) ride.move(p)
        assertEquals(listOf(PivotChain.HOST, b.id), ride.path)
        assertTrue(ride.points.takeWhile { it.x < 199.9f }.all { abs(it.y) < 1e-3f }, "straight along the track")
        assertTrue(sharpestTurn(ride.points) < 3.0, "line into arc with no corner (${sharpestTurn(ride.points)} deg)")
    }

    @org.junit.Test fun theMeetingFollowsTheApparatusAndLetsGoWhenItFolds() {
        // C: the carriage swings round a hinge at the origin; the hinge moving carries the meeting
        val ch = PivotChain()
        ch.host = PivotChain.Rail.Circle(Vec2(0f, 0f), 100f, mark = Vec2(100f, 0f))
        val b = ch.add(Vec2(160f, 0f), angle = pi, length = 30f)
        ch.settleNow()
        ch.aim(b, Vec2(100f, 0f))
        ch.host = PivotChain.Rail.Circle(Vec2(10f, 0f), 100f, mark = Vec2(110f, 30f))
        assertEquals(110f, ch.joints().single().at.x, 0.01f)
        assertEquals(50f, ch.radius(b), 0.01f)
        ch.host = null
        assertNull(b.parent)
        assertEquals(50f, ch.radius(b, target = true), 0.01f, "it keeps its reach")
        assertTrue(ch.joints().isEmpty())
    }
}
