package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/** voidfemme, 12/21: a tip on a red dot links two pivots, as gears (last arrow out) or as a string's pins (folded in). */
class LinkedPivotsTest {
    private val cues = ArrayList<Cue>()
    private fun kinds() = cues.map { it.kind }

    private fun PivotChain.pull(from: Vec2, vararg to: Vec2) {
        val d = assertNotNull(beginDrag(from))
        for (p in to) d.move(p)
        settleNow()
    }

    /** Lead at (0, 0) with its tip on the second's dot at ([r1], 0); the second's arrow [r2] long, pointing the same way. */
    private fun gears(r1: Float = 90f, r2: Float = 40f): Triple<PivotChain, ChainPivot, ChainPivot> {
        val ch = PivotChain().apply { onCue = { cues += it } }
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 50f)
        val b = ch.add(Vec2(r1, 0f), angle = 0f, length = r2)
        ch.settleNow()
        ch.pull(Vec2(48f, 0f), Vec2(60f, 3f), Vec2(r1 - 4f, 5f))
        assertEquals(b.id, a.next, "tip on dot")
        return Triple(ch, a, b)
    }

    private fun PivotChain.turn(degrees: IntProgression, r: Float, at: Vec2 = Vec2.Zero): PivotChain.GearRide {
        fun pen(d: Int) = at + Vec2.fromAngle((d * PI / 180).toFloat()) * r
        val ride = assertNotNull(startLinkedRide(pen(degrees.first))) as PivotChain.GearRide
        for (d in degrees.drop(1)) ride.move(pen(d))
        ride.end()
        return ride
    }

    private fun PivotChain.speed(p: ChainPivot, s: String) = setSpeed(p, Speed.parse(s)!!)

    // ---------- speeds ----------

    @org.junit.Test fun typedSpeedsAreExact() {
        assertEquals(Speed.of(5, 3), Speed.parse("5/3")!!.speed)
        assertEquals(Speed.of(809, 500), Speed.parse("1.618")!!.speed)
        assertEquals("1.618", Speed.parse("1.618")!!.speed.label)
        assertEquals("3/2", Speed.parse("1.5")!!.speed.label)
        assertEquals("1/3", Speed.parse(" 1 / 3 ")!!.speed.label)
        assertEquals("0.3333", Speed.parse(".3333")!!.speed.label)
        assertEquals(true, Speed.parse("-2")!!.reverse)
        assertEquals(false, Speed.parse("+2")!!.reverse)
        assertNull(Speed.parse("2")!!.reverse)
        for (bad in listOf("", "0", "-0", "1/0", "a", "1/2/3", "0.001", "101", "--2", "1e3", "/", ".")) assertNull(Speed.parse(bad), bad)
    }

    @org.junit.Test fun curvesCloseAfterTheCommonDenominator() {
        fun turns(vararg s: String) = Speed.closingTurns(s.map { Speed.parse(it)!!.speed })
        assertEquals(1L, turns("2", "3")); assertEquals(6L, turns("3/2", "1/3")); assertEquals(10000L, turns("0.3333"))
        assertNull(Speed.closingTurns(listOf(Speed.of(1, 25)), 24))
    }

    @org.junit.Test fun theRingClicksIntoSimpleRatiosAndGoesPastThem() {
        assertEquals(Speed.of(2, 1), Speed.fromRing(72f, 37f))
        assertEquals(Speed.of(1, 2), Speed.fromRing(72f, 141f))
        assertEquals(1.714, Speed.fromRing(72f, 42f).value, "between the clicks it is what it is")
        // on a short arrow the clicks never run into each other
        val seen = (60..500).map { Speed.fromRing(16f, it / 10f) }
        assertTrue(Speed.STOPS.all { it in seen } && seen.any { it !in Speed.STOPS })
    }

    // ---------- linking ----------

    @org.junit.Test fun aTipOnADotLinksAndTheDotStaysPut() {
        val (ch, a, b) = gears()
        assertEquals(90f, ch.radius(a), 1e-3f); assertEquals(90f, ch.centre(b).x, 1e-3f); assertEquals(0f, ch.centre(b).y, 1e-3f)
        assertTrue(ch.isGear(b)); assertFalse(ch.isGear(a)); assertTrue(b.reverse)
        assertEquals(listOf(1.0, 1.0), cues.single { it.kind == CueKind.CONNECT }.notes)
    }

    @org.junit.Test fun nineDpIsTheReachForBoth() {
        val ch = PivotChain()
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 50f); ch.add(Vec2(100f, 0f), angle = 0f)
        ch.settleNow()
        ch.pull(Vec2(48f, 0f), Vec2(88f, 0f)); assertNull(a.next)
        val ch2 = PivotChain()
        ch2.add(Vec2(0f, 0f), angle = 0f, length = 100f)
        val d = ch2.add(Vec2(160f, 0f), angle = PI_F, length = 30f)
        assertNull(ch2.aim(d, Vec2(110f, 0f))); assertNotNull(ch2.aim(d, Vec2(108f, 0f)))
    }

    @org.junit.Test fun theSameDragCanTakeItOffAgainButALaterOneCarriesTheDot() {
        val (ch, a, b) = gears()
        ch.pull(Vec2(90f, 0f), Vec2(80f, 60f))
        assertEquals(b.id, a.next); assertEquals(100f, ch.radius(a), 1e-3f)
        assertEquals(40f, ch.radius(b), 1e-3f, "its own arrow comes along unchanged")
        val c = ch.add(Vec2(300f, 0f), angle = 0f, length = 30f); ch.settleNow()
        val tip = ch.tip(b)
        ch.pull(tip - Vec2(2f, 0f), Vec2(299f, 0f), Vec2(250f, 0f))
        assertNull(b.next, "pulled off in the same drag"); assertEquals(300f, ch.centre(c).x, 1e-3f)
        assertEquals(1, kinds().count { it == CueKind.PART })
    }

    @org.junit.Test fun undoingALinkLeavesEverythingAndDoesNotClickStraightBack() {
        val (ch, a, b) = gears()
        ch.part(assertNotNull(ch.linkAt(Vec2(46f, 3f))))
        assertNull(a.next); assertEquals(90f, ch.radius(a), 1e-3f)
        ch.pull(Vec2(72f, 0f), Vec2(73f, 1f)) // its triangle, just behind the dot
        assertNull(a.next, "still on the dot: nudging it doesn't link again")
        assertEquals(90f, ch.centre(b).x, 1e-3f)
    }

    @org.junit.Test fun noLoopsNoSecondTipAndNoMixingWithMeetings() {
        val (ch, a, b) = gears()
        ch.pull(ch.tip(b) - Vec2(2f, 0f), Vec2(1f, 1f)); assertNull(b.next, "back onto the lead's dot")
        assertNotNull(ch.refusal(b))
        val c = ch.add(Vec2(200f, 200f), angle = 0f, length = 40f); ch.settleNow()
        ch.pull(ch.tip(c) - Vec2(2f, 0f), Vec2(91f, 1f)); assertNull(c.next, "two tips on one dot")
        val d = ch.add(Vec2(400f, 200f), angle = 0f, length = 40f); ch.settleNow()
        ch.aim(d, Vec2(400f, 300f)); ch.aim(c, Vec2(400f, 298f)); ch.settleNow()
        assertEquals(1, ch.joints().size)
        ch.pull(ch.tip(b), Vec2(200f, 201f)); assertNull(b.next, "c meets d tip to tip")
        assertEquals(b.id, a.next)
    }

    @org.junit.Test fun takingAMiddlePieceAwaySplitsTheChain() {
        val (ch, a, b) = gears()
        val c = ch.add(Vec2(200f, 0f), angle = 0f, length = 30f); ch.settleNow()
        ch.pull(ch.tip(b), Vec2(199f, 0f)); assertEquals(c.id, b.next)
        ch.remove(b.id)
        assertNull(a.next); assertFalse(ch.linked(c)); assertEquals(90f, ch.radius(a), 1e-3f); assertEquals(200f, ch.centre(c).x, 1e-3f)
    }

    // ---------- the controls ----------

    @org.junit.Test fun theArrowKeepsTheSpeedAndTheRingChangesOnlyIt() {
        val (ch, _, b) = gears(r2 = 60f)
        assertEquals(60f, ch.ring(b), 1e-3f)
        ch.pull(Vec2(90f, 60f), Vec2(90f, 41f), Vec2(90f, 31f))
        assertEquals(Speed.of(2, 1), b.speed); assertEquals(60f, ch.radius(b), 1e-3f); assertEquals(30f, ch.ring(b), 1e-3f)
        assertEquals(listOf(3 / 2.0, 2.0), cues.filter { it.kind == CueKind.RATIO }.flatMap { it.notes })
        ch.speed(b, "1/3")
        ch.pull(ch.tip(b) - Vec2(4f, 0f), Vec2(130f, 50f), Vec2(170f, 33f))
        assertEquals(Speed.of(1, 3), b.speed); assertEquals(3 * ch.radius(b), ch.ring(b), 1e-2f)
    }

    @org.junit.Test fun flippingSaysWhichWayByTheOrderOfTheNotes() {
        val (ch, _, b) = gears()
        ch.speed(b, "2"); ch.flip(b)
        assertFalse(b.reverse); assertEquals(listOf(2.0, 1.0), cues.last().notes); assertTrue(cues.last().apart)
        ch.speed(b, "-3"); assertTrue(b.reverse)
    }

    // ---------- gears ----------

    @org.junit.Test fun aNewLinkDrawsAnEllipse() {
        val (ch, _, _) = gears(90f, 40f)
        val ride = ch.turn(0..365 step 5, 92f)
        assertTrue(ride.closed); assertEquals(ride.points.first(), ride.points.last())
        for (p in ride.points) assertEquals(1f, hypot(p.x / 130f, p.y / 50f), 1e-3f)
        assertEquals(1, kinds().count { it == CueKind.CLOSED })
        assertTrue(ride.points.zipWithNext().all { (p, q) -> p.distanceTo(q) < 10.01f })
    }

    @org.junit.Test fun halfSpeedNeedsTwoTurnsAndNeverJumps() {
        val (ch, _, b) = gears()
        ch.speed(b, "+1/2")
        val once = ch.turn(0..360 step 6, 90f)
        assertFalse(once.closed)
        assertEquals(50f, once.points.last().x, 0.1f, "after one turn the second arm points back")
        assertEquals(PI, abs(b.arm.angle.toDouble()), 1e-3)
        val (ch2, _, b2) = gears(); ch2.speed(b2, "+1/2")
        val twice = ch2.turn(0..725 step 5, 90f)
        assertTrue(twice.closed); assertTrue(twice.points.zipWithNext().all { (p, q) -> p.distanceTo(q) < 10.01f })
    }

    @org.junit.Test fun goingBackRunsAlongTheSameLineAndTheNextStrokeCarriesOn() {
        val (ch, _, b) = gears()
        ch.speed(b, "-3")
        val out = ch.turn(0..100 step 4, 90f)
        val end = ch.tip(b)
        assertEquals(0f, end.distanceTo(out.points.last()), 1e-2f)
        val back = ch.turn(100 downTo 0 step 4, 90f)
        assertEquals(0f, back.points.last().distanceTo(Vec2(130f, 0f)), 0.05f)
        val line = PivotChain().let { out.points }
        for (p in back.points) assertTrue(line.zipWithNext().minOf { (u, v) -> distanceToSegment(p, u, v) } < 0.05f)
    }

    @org.junit.Test fun thePreviewIsTheLineThatGetsDrawn() {
        val (ch, a, b) = gears()
        ch.speed(b, "3/2")
        val g = assertNotNull(ch.gearsOf(a)); assertEquals(2L, g.turns)
        val c = g.curve(); val pre = (0 until c.size / 2).map { Vec2(c[2 * it], c[2 * it + 1]) }
        assertEquals(0f, pre.first().distanceTo(pre.last()), 1e-2f)
        // starting away from the arrow: the arms jump under the pen, and the line is still that curve
        val ride = ch.turn(40..200 step 5, 95f)
        for (p in ride.points) assertTrue(pre.zipWithNext().minOf { (u, v) -> distanceToSegment(p, u, v) } < 0.2f)
    }

    @org.junit.Test fun threePiecesEachTurnAgainstThePage() {
        val (ch, a, b) = gears()
        val c = ch.add(Vec2(170f, 0f), angle = 0f, length = 20f); ch.settleNow()
        ch.pull(ch.tip(b), Vec2(169f, 0f))
        ch.speed(b, "+2"); ch.speed(c, "-3")
        assertEquals(listOf(1.0, 2.0, 3.0), ch.chord(a))
        val ride = ch.turn(0..90 step 3, 90f)
        // 90 down, 80 turned half round, 20 turned three quarters back
        assertEquals(0f, ride.points.last().distanceTo(Vec2(-80f, 90f + 20f)), 0.05f)
    }

    // ---------- the string ----------

    private fun string(d: Float = 120f): Triple<PivotChain, ChainPivot, ChainPivot> {
        val (ch, a, b) = gears(d, 40f)
        ch.pull(ch.tip(b) - Vec2(2f, 0f), Vec2(d + 20f, 0f), Vec2(d + 3f, 0f))
        assertTrue(b.folded); assertTrue(ch.isString(a))
        return Triple(ch, a, b)
    }

    @org.junit.Test fun theFirstTouchSetsTheStringAndItDrawsAnEllipse() {
        val (ch, a, _) = string()
        assertNull(ch.startLinkedRide(Vec2(60f, 80f)), "loose, and not asked for any touch")
        val ride = assertNotNull(ch.startLinkedRide(Vec2(60f, 80f), anywhere = true)) as PivotChain.StringRide
        assertEquals(320.0, a.loop!!, 1e-3)
        for (k in 0..75) { val t = PI / 2 + k * PI / 36; ride.move(Vec2(60f + 130f * kotlin.math.cos(t).toFloat(), 70f * kotlin.math.sin(t).toFloat())) }
        assertTrue(ride.closed)
        for (p in ride.points) assertEquals(1f, hypot((p.x - 60f) / 100f, p.y / 80f), 1e-3f)
        assertTrue(ride.points.zipWithNext().all { (p, q) -> p.distanceTo(q) <= PivotChain.ARC_STEP + 0.01f })
        // set now: only near the line
        assertNull(ch.startLinkedRide(Vec2(60f, 40f), anywhere = true)); assertNotNull(ch.startLinkedRide(Vec2(60f, 88f)))
        ch.loosen(assertNotNull(ch.stringAt(Vec2(60f, 82f)))); assertNull(a.loop)
        assertEquals(listOf(CueKind.TAUT, CueKind.CLOSED, CueKind.LOOSE), kinds().takeLast(3))
    }

    @org.junit.Test fun aTouchTooCloseToTheTetherWritesInstead() {
        val (ch, _, _) = string()
        assertNull(ch.startLinkedRide(Vec2(60f, 7f), anywhere = true)); assertNotNull(ch.startLinkedRide(Vec2(60f, 9f), anywhere = true))
    }

    @org.junit.Test fun movingAPinKeepsTheLoopAndStopsBeforeItGoesFlat() {
        val (ch, a, b) = string()
        ch.startLinkedRide(Vec2(60f, 80f), anywhere = true)
        ch.pull(Vec2(120f, 0f), Vec2(140f, 0f))
        val s = assertNotNull(ch.string(a)); assertEquals(320.0, s.length, 1e-3)
        assertEquals(20f + 140f + 0f, s.at(0.0).x, 0.01f, "(320 - 140) / 2 past the middle at 70")
        ch.pull(Vec2(140f, 0f), Vec2(400f, 0f))
        assertTrue(ch.centre(b).x in 158f..160f, "${ch.centre(b)}"); assertNotNull(ch.string(a))
    }

    @org.junit.Test fun pullingTheArrowOutMakesThemGearsAgainAtTheOldSpeed() {
        val (ch, a, b) = string()
        ch.speed(b, "-5/3")
        ch.pull(Vec2(132f, 0f), Vec2(140f, 0f), Vec2(120f, 50f))
        assertFalse(b.folded); assertFalse(ch.isString(a)); assertEquals(Speed.of(5, 3), b.speed); assertEquals(50f, ch.radius(b), 1e-3f)
        assertEquals(CueKind.UNFOLD, kinds().last())
    }

    @org.junit.Test fun threePinsMakeASmoothOvalOfTheSameLoop() {
        val pins = listOf(Vec2(0f, 0f), Vec2(120f, 0f), Vec2(40f, 70f))
        val s = assertNotNull(StringLoop.through(pins, Vec2(60f, -60f)))
        for (p in s.outline) assertEquals(s.length, StringLoop.around(pins, p.x.toDouble(), p.y.toDouble()), 1e-2)
        val o = s.arc(0.0, 2 * PI, 2f, arrayListOf(s.at(0.0)))
        val seg = o.zipWithNext { p, q -> q - p }.filter { it.length() > 0.5f }
        assertTrue(seg.zipWithNext().all { (u, v) -> abs(angleDelta(u.angle(), v.angle())) < 0.12f }, "no corner")
        assertNull(StringLoop.through(pins, Vec2(50f, 20f)), "inside the pins")
    }

    // ---------- the apparatus ----------

    @org.junit.Test fun theApparatusLeadsGearsFromItsTip() {
        val ch = PivotChain().apply { onCue = { cues += it } }
        ch.host = PivotChain.Rail.Circle(Vec2(0f, 0f), 90f, mark = Vec2(90f, 0f))
        val b = ch.add(Vec2(95f, 4f), angle = 0f, length = 40f); ch.settleNow()
        ch.hostTipMoved(held = false); assertNull(ch.hostNext, "only its own arrow being moved links")
        ch.hostTipMoved(held = true); assertEquals(b.id, ch.hostNext); ch.settleNow()
        assertEquals(90f, ch.centre(b).x, 1e-3f); assertTrue(ch.isGear(b))
        ch.host = PivotChain.Rail.Circle(Vec2(10f, 0f), 90f, mark = Vec2(100f, 0f))
        assertEquals(100f, ch.centre(b).x, 1e-3f, "it comes along")
        val ride = ch.turn(0..365 step 5, 90f, Vec2(10f, 0f))
        assertTrue(ride.closed); assertEquals(PivotChain.HOST, ride.on)
        for (p in ride.points) assertEquals(1f, hypot((p.x - 10f) / 130f, p.y / 50f), 1e-3f)
        assertEquals(100f, ch.centre(b).x, 1e-2f); assertEquals(0f, ch.centre(b).y, 1e-2f, "back on the apparatus's own tip")
        ch.host = null
        assertNull(ch.hostNext); assertFalse(ch.linked(b))
    }

    @org.junit.Test fun theApparatusesDotIsAPin() {
        val ch = PivotChain()
        ch.hostDot = Vec2(120f, 0f)
        val a = ch.add(Vec2(0f, 0f), angle = 0f, length = 50f); ch.settleNow()
        ch.pull(Vec2(48f, 0f), Vec2(118f, 0f))
        assertEquals(PivotChain.HOST, a.next); assertTrue(ch.isString(a))
        assertNotNull(ch.startLinkedRide(Vec2(60f, 80f), anywhere = true)); assertEquals(320.0, a.loop!!, 1e-3)
        ch.hostDot = Vec2(200f, 0f); assertNull(a.loop, "pulled too far: loose again")
        ch.hostDot = null; assertNull(a.next)
    }

    @org.junit.Test fun recordedNotesCoverEveryPitch() {
        for (n in listOf(0.01, 0.25, 0.5, 1.0, 1.5, 2.0, 3.0, 5.9, 8.0, 50.0)) {
            val (k, rate) = Pitch.of(n)
            assertEquals(n.coerceIn(0.25, 8.0), Pitch.RECORDED[k] * rate, 1e-6)
        }
    }

    private fun assertEquals(a: Double, b: Double, message: String) = org.junit.Assert.assertEquals(message, a, b, 1e-9)
    private fun assertEquals(a: Double, b: Double, tol: Double) = org.junit.Assert.assertEquals(a, b, tol)
}
