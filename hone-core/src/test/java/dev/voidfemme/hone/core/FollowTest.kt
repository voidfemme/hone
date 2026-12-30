package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import io.kotest.property.Arb
import io.kotest.property.arbitrary.numericDouble
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a drawing follows, and how that makes it look. */
class FollowTest {
    private fun line(vararg p: Pair<Double, Double>) = InkStroke(p.mapIndexed { i, (x, y) -> InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, i.toLong()) }, 0, 1f, InkStroke.nextId())
    private fun apart(a: Double, b: Double) = abs(((a - b) % 360 + 540) % 360 - 180)
    private val hands = listOf(Binding.Time.Of.HOUR, Binding.Time.Of.MINUTE, Binding.Time.Of.SECOND)
    private fun hand(of: Binding.Time.Of, t: LocalTime) = Dial.hand(of, t)!!.points!!

    @Test fun theHandsAtTenPastTen() {
        val t = LocalTime.of(22, 10, 35)
        assertEquals(listOf(305.0, 60.0, 210.0), hands.map { hand(it, t) })
        assertEquals(0.0, hand(Binding.Time.Of.HOUR, LocalTime.NOON), 0.0)
        assertNull(Dial.hand(Binding.Time.Of.NOW, t))
    }

    /** The time can be read back from the hands, whatever the time. */
    @Test fun theHandsSayTheTime() = runBlocking<Unit> {
        checkAll(Arb.int(0 until 86_400)) { s ->
            val t = LocalTime.ofSecondOfDay(s.toLong())
            val (h, m, sec) = hands.map { hand(it, t) }
            assertEquals(t.hour % 12, (h / 30 + 1e-9).toInt()); assertEquals(t.minute, Math.round(m / 6).toInt()); assertEquals(t.second, Math.round(sec / 6).toInt())
            assertEquals("the hour hand is as far on as the minutes are", t.minute / 60.0, h / 30 % 1, 1e-6)
        }
    }

    /** However a hand was drawn, and wherever it turns about, its far end points at the time. */
    @Test fun drawnAnyWayItPointsAtTheTime() = runBlocking<Unit> {
        checkAll(Arb.numericDouble(0.0, 360.0), Arb.numericDouble(20.0, 200.0), Arb.numericDouble(0.0, 0.4), Arb.int(0 until 86_400), Arb.element(hands)) { was, long, tail, s, of ->
            val o = Vec(50.0, 70.0); val a = Math.toRadians(was)
            fun on(d: Double) = o.x + sin(a) * d to o.y - cos(a) * d
            val ink = listOf(line(on(-tail * long), on(long / 2), on(long)))
            val f = Following(Follow(Binding.Time(of), Follow.How.TURN, o), ink, 0)
            assertTrue(apart(was, f.drawn) < 0.01)
            val t = LocalTime.ofSecondOfDay(s.toLong())
            val tip = f.at(Dial.hand(of, t)).of(on(long).let { Vec(it.first, it.second) })
            assertTrue(apart(hand(of, t), Math.toDegrees(atan2(tip.x - o.x, o.y - tip.y))) < 0.01)
            assertEquals(long, Math.hypot(tip.x - o.x, tip.y - o.y), 1e-6)
        }
    }

    @Test fun aValueTurnsStretchesFillsAndChangesFrame() {
        val ink = listOf(line(10.0 to 0.0, 20.0 to 100.0)); val o = Vec(0.0, 0.0); val b = Binding.PageValue("x")
        fun at(how: Follow.How, f: Double, frames: Int = 0, from: Double = 0.0, to: Double = 360.0) = Following(Follow(b, how, o, from, to), ink, frames).at(Dial(f))
        assertEquals(Pose(turn = 90.0, about = o), at(Follow.How.TURN, 0.25)); assertEquals(0.0, at(Follow.How.TURN, 0.5, from = -45.0, to = 45.0).turn, 1e-9)
        assertEquals(Pose(tall = 0.5, about = Vec(15.0, 100.0)), at(Follow.How.STRETCH, 0.5)); assertEquals(Pose(fill = 0.3), at(Follow.How.FILL, 0.3))
        assertEquals(listOf(0, 0, 1, 2, 2), listOf(0.0, 0.3, 0.4, 0.7, 1.0).map { at(Follow.How.FRAME, it, 2).frame })
        assertEquals("one word of a choice for each frame", (0..4).toList(), (0..4).map { at(Follow.How.FRAME, it / 4.0, 4).frame }); assertEquals(0, at(Follow.How.FRAME, 1.0).frame)
        assertTrue("gone, it is as it was drawn", Following(Follow(b, Follow.How.TURN, o), ink, 0).at(null).still)
        val sec = Following(Follow(Binding.Time(Binding.Time.Of.SECOND), Follow.How.FRAME), ink, 59)
        assertEquals((0..59).toList(), (0..59).map { sec.at(Dial.hand(Binding.Time.Of.SECOND, LocalTime.of(1, 1, it))).frame })
    }

    @Test fun valuesAlongTheirRange() {
        assertEquals(0.5, Dial.value(ValueSpec.Number(-10.0, 10.0), "0")!!.share, 1e-9); assertEquals(1.0, Dial.value(ValueSpec.OnOff, "on")!!.share, 0.0)
        assertEquals(0.5, Dial.value(ValueSpec.Choice(listOf("a", "b", "c").map { ValueSpec.Option(it) }), "b")!!.share, 0.0); assertNull(Dial.value(ValueSpec.Text, "x"))
        assertEquals(0.0, Dial.count(0, 0).share, 0.0); assertEquals(0.75, Dial.count(3, 4).share, 0.0)
    }

    @Test fun keptAsWritten() = runBlocking<Unit> {
        checkAll(Arb.numericDouble(-1e4, 1e4), Arb.numericDouble(-1e4, 1e4), Arb.numericDouble(-720.0, 720.0), Arb.element(Follow.How.entries)) { x, y, turn, how ->
            for (b in Binding.Time.Of.entries.map { Binding.Time(it) } + Binding.Count(123456789012L) + Binding.PageValue("tempo") + Binding.parse("moon:phase|a"))
                for (f in listOf(Follow(b, how), Follow(b, how, Vec(x, y)), Follow(b, how, Vec(x, y), 0.0, turn), Follow(b, how, null, turn, 5.0))) assertEquals(f, Follow.read(f.write()))
        }
        // a later one's sources are kept as they are written; what it does that this one can't, or nonsense, is nothing
        for (raw in listOf("time:moon", "count:abc", "time:", "tide:brest")) { assertEquals(Binding.Other(raw), Binding.parse(raw)); assertEquals(raw, Binding.parse(raw).encode()) }
        checkAll(Arb.string(0, 40)) { Follow.read(it); Binding.parse(it) }
        assertNull(Follow.read("SPIN|1,2|time:hour")); assertNull(Follow.read(null)); assertNull(Follow.read("TURN|NaN,1|time:hour")!!.about)
    }

    @Test fun whereAHandTurns() {
        val dial = Box(0.0, 0.0, 200.0, 200.0); val other = Box(95.0, 20.0, 105.0, 110.0)
        // near the middle of the dial: right in it; drawn beside anything, its foot
        assertEquals(Vec(100.0, 100.0), Following.turnsAbout(listOf(line(104.0 to 108.0, 100.0 to 20.0)), listOf(other, dial)))
        assertEquals(Vec(300.0, 100.0), Following.turnsAbout(listOf(line(300.0 to 100.0, 310.0 to 20.0)), listOf(dial)))
        // far from the middle: the end that is nearest it
        assertEquals(Vec(150.0, 100.0), Following.turnsAbout(listOf(line(190.0 to 100.0, 150.0 to 100.0)), listOf(dial)))
    }

    @Test fun filledItIsCutWhereItEnds() {
        val l = Live(follow = Follow(Binding.Count(1), Follow.How.FILL)); val ink = listOf(line(0.0 to 0.0, 0.0 to 100.0, 10.0 to 100.0, 10.0 to 0.0))
        val half = l.posed(ink, Pose(fill = 0.4)).single()
        assertEquals(listOf(60f, 100f, 100f, 60f), half.points.map { it.y }); assertTrue(l.posed(ink, Pose(fill = 0.0)).isEmpty())
        assertEquals("two when its middle is above", 2, l.posed(listOf(line(0.0 to 100.0, 5.0 to 0.0, 10.0 to 100.0)), Pose(fill = 0.5)).size)
    }

    @Test fun aCopyHasItAsItStands() {
        val face = DocFigure(1, listOf(line(0.0 to 0.0, 200.0 to 0.0, 200.0 to 200.0, 0.0 to 200.0)))
        val hand = DocFigure(2, listOf(line(100.0 to 100.0, 100.0 to 20.0)), live = listOf(Live(follow = Follow(Binding.Time(Binding.Time.Of.MINUTE), Follow.How.TURN, Vec(100.0, 100.0)))))
        val d = Doc("a", 0, listOf(Paragraph(listOf(face, hand))))
        // laid out twice as large and moved
        val laid = (face.strokes + hand.strokes).map(FigurePlace(2.0, 10.0, 0.0)::of)
        val out = d.posed(laid) { f, l -> Following(l.follow!!, f.inkOf(l), 0).at(Dial.hand(Binding.Time.Of.MINUTE, LocalTime.of(3, 15))) }
        assertEquals(laid[0], out[0]); assertEquals(listOf(210f to 200f, 370f to 200f), out[1].points.map { it.x to it.y })
        assertTrue(d.toSvg() != d.toSvg(pose = { _, _ -> Pose(turn = 90.0, about = Vec(100.0, 100.0)) }))
    }

    @Test fun aNewNameIsFollowed() {
        val x = Binding.PageValue("x"); val y = Binding.PageValue("y")
        val d = Doc("a", 0, listOf(Paragraph(listOf(DocFigure(2, listOf(line(0.0 to 0.0, 1.0 to 1.0)), live = listOf(Live(follow = Follow(x, Follow.How.FILL)))))))).copy(controls = listOf(DocControl(1, ControlKind.SLIDER, x, 0.0, 0.0, 5.0)))
        val r = d.rebound(x, y); assertEquals(y, r.liveFigures().single().live[0].follow!!.bind); assertEquals(y, r.controls[0].bind); assertEquals(d, d.rebound(y, x))
    }

    /** A part that goes by itself isn't drawn again with the whole. */
    @Test fun aPartIsMovedOnce() {
        val a = line(0.0 to 0.0, 1.0 to 1.0).let { it.withPoints(it.points, mapOf(JoinDrawings.PART to "0")) }; val b = line(2.0 to 0.0, 3.0 to 1.0).let { it.withPoints(it.points, mapOf(JoinDrawings.PART to "1")) }
        val whole = Live(follow = Follow(Binding.Count(1), Follow.How.FILL)); val part = Live("1", whole.follow)
        val f = DocFigure(1, listOf(a, b), live = listOf(whole, part))
        assertEquals(listOf(a), f.inkOf(whole)); assertEquals(listOf(b), f.inkOf(part))
    }

    /** A filled shape shown from its foot up, for an export: cut straight across, its hole too, and still one shape. */
    @Test fun aFilledShapeIsCutAcross() {
        fun square(a: Double, b: Double) = listOf(Vec(a, a), Vec(b, a), Vec(b, b), Vec(a, b))
        val s = Fills.stroke(listOf(square(0.0, 100.0), square(25.0, 75.0).reversed()), 7, 0)
        val half = filled(listOf(s), 0.5).single()
        assertTrue(half.filled); assertEquals(s.tags, half.tags); assertEquals(100.0 * 50 - 50 * 25, Fills.area(Fills.rings(half)), 1e-3)
        assertFalse(Fills.holds(half, 10.0, 40.0)); assertTrue(Fills.holds(half, 10.0, 60.0)); assertFalse(Fills.holds(half, 50.0, 60.0)); assertTrue(Fills.holds(half, 50.0, 90.0))
    }
}
