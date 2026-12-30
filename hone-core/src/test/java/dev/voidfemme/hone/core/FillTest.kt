package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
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

/** What a tap fills, on small pictures made here: gaps, corners, rooms, patches of ink, and where the edge ends up. */
class FillTest {
    private class Scene(val w: Int = 200, val h: Int = 200) {
        val seen = IntArray(w * h); val marks = ArrayList<FillRegion.Mark>()
        /** A line through [pts], [thick] wide. */
        fun line(vararg pts: Pair<Double, Double>, thick: Double = 4.0, colour: Int = 1) = apply {
            marks += FillRegion.Mark(colour, true, (thick / 2).toFloat())
            for (y in 0 until h) for (x in 0 until w) {
                val p = Vec(x + 0.5, y + 0.5)
                if ((1 until pts.size).any { i -> to(p, pts[i - 1], pts[i]) <= thick / 2 }) seen[x + y * w] = marks.size
            }
        }
        private fun to(p: Vec, a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
            val dx = b.first - a.first; val dy = b.second - a.second; val l = dx * dx + dy * dy
            val t = if (l == 0.0) 0.0 else (((p.x - a.first) * dx + (p.y - a.second) * dy) / l).coerceIn(0.0, 1.0)
            return hypot(p.x - a.first - t * dx, p.y - a.second - t * dy)
        }
        fun block(x0: Int, y0: Int, x1: Int, y1: Int, colour: Int, solid: Boolean = false) = apply {
            marks += FillRegion.Mark(colour, false, 0f, solid)
            for (y in y0 until y1) for (x in x0 until x1) seen[x + y * w] = marks.size
        }
        val finder get() = FillRegion(seen, w, h, marks)
        fun tap(x: Int, y: Int, most: Float = 24f) = finder.at(x + 0.5f, y + 0.5f, 4f, 4f, most)
    }
    private fun arc(r: Double, from: Double, to: Double, cx: Double = 100.0, cy: Double = 100.0) = (0..60).map { val a = from + (to - from) * it / 60; cx + r * cos(a) to cy + r * sin(a) }.toTypedArray()
    private fun fill(f: FillRegion.Found, under: Int = 0) = Fills.stroke(f.rings(under), null, 0)
    private fun area(f: FillRegion.Found, under: Int = 0) = Fills.area(f.rings(under))
    private fun circle(r: Double) = PI * r * r

    @Test fun aShutRingIsFilledToTheMiddleOfItsLine() {
        val s = Scene().line(*arc(60.0, 0.0, 2 * PI))
        val f = s.tap(100, 100)!!
        assertEquals(emptyList<Int>(), f.on); assertEquals(listOf(0), f.by); assertNull(f.whole)
        assertEquals(circle(60.0), area(f), 0.03 * circle(60.0))
        // in front of the line it stops where the line begins
        assertEquals(circle(58.7), area(f, under = 1), 0.03 * circle(58.0))
        // no point of the edge is outside the line, and there are few of them
        val rings = f.rings(0); assertEquals(1, rings.size)
        assertTrue(rings[0].all { hypot(it.x - 100, it.y - 100) < 62 }); assertTrue("${rings[0].size} points", rings[0].size < 90)
    }

    @Test fun aGapIsShutAndTooWideAOneIsNot() {
        for (gap in listOf(3.0, 8.0, 16.0)) {
            val a = (gap + 4) / 60   // from edge to edge, the line's round ends counted
            val f = Scene().line(*arc(60.0, a / 2, 2 * PI - a / 2)).tap(100, 100)
            assertNotNull("a gap of $gap", f); assertEquals("a gap of $gap", circle(60.0), area(f!!), 0.04 * circle(60.0))
        }
        val open = Scene().line(*arc(60.0, 0.5, 2 * PI - 0.5)).finder
        assertNull(open.at(100f, 100f, 4f, 4f, 24f)); assertEquals(FillRegion.No.OPEN, open.no)
        assertNull(Scene().line(*arc(60.0, 0.0, 2 * PI)).tap(10, 10))
        assertNull(Scene().tap(100, 100))
    }

    @Test fun cornersAreFilledToTheirTipsThoughAGapIsShut() {
        // a long thin triangle, open by 10 px in the middle of its short side
        val s = Scene().line(20.0 to 95.0, 20.0 to 60.0, 180.0 to 100.0, 20.0 to 140.0, 20.0 to 109.0)
        val f = fill(s.tap(50, 100)!!)
        assertTrue(Fills.holds(f, 160.0, 100.0)); assertTrue(Fills.holds(f, 24.0, 65.0)); assertTrue(Fills.holds(f, 24.0, 135.0)); assertFalse(Fills.holds(f, 10.0, 102.0))
    }

    @Test fun aRoomBeyondASmallGapIsAnotherAndBeyondAWideOneTheSame() {
        fun rooms(gap: Double) = Scene().line(20.0 to 40.0, 180.0 to 40.0, 180.0 to 160.0, 20.0 to 160.0, 20.0 to 40.0)
            .line(100.0 to 40.0, 100.0 to 100 - gap / 2 - 2).line(100.0 to 160.0, 100.0 to 100 + gap / 2 + 2)
        val one = fill(rooms(3.0).tap(60, 100)!!); assertTrue(Fills.holds(one, 90.0, 60.0)); assertFalse(Fills.holds(one, 120.0, 100.0))
        val both = fill(rooms(40.0).tap(60, 100)!!); assertTrue(Fills.holds(both, 150.0, 60.0))
        // and still when a gap in the outside wall makes it look for wider gaps
        val s = Scene().line(20.0 to 90.0, 20.0 to 40.0, 180.0 to 40.0, 180.0 to 160.0, 20.0 to 160.0, 20.0 to 104.0)
            .line(100.0 to 40.0, 100.0 to 94.0).line(100.0 to 160.0, 100.0 to 106.0)
        val f = fill(s.tap(60, 100)!!); assertTrue(Fills.holds(f, 150.0, 60.0)); assertTrue(Fills.holds(f, 60.0, 60.0))
    }

    @Test fun whatIsDrawnInsideIsLeftOut() {
        val s = Scene().line(*arc(60.0, 0.0, 2 * PI)).block(90, 90, 110, 110, 7)
        val f = s.tap(60, 100)!!
        val under = fill(f, 0); assertEquals(2, Fills.rings(under).size); assertFalse(Fills.holds(under, 100.0, 100.0)); assertTrue(Fills.holds(under, 80.0, 100.0))
        // the block itself: all there is of it, so it is only given another colour
        assertEquals(1, s.tap(100, 100)!!.whole)
        // with a line over it, half of it
        s.line(100.0 to 80.0, 100.0 to 120.0)
        val half = s.tap(94, 100)!!; assertNull(half.whole); assertEquals(listOf(1), half.on)
        assertFalse(Fills.holds(fill(half, 2), 106.0, 100.0))
    }

    @Test fun aTapOnALineMeansBesideItAndOnAPatchOfInkThePatch() {
        val s = Scene().line(*arc(60.0, 0.0, 2 * PI))
        assertEquals(circle(60.0), area(s.finder.at(158.6f, 100.5f, 4f, 4f, 24f)!!), 0.03 * circle(60.0))
        val patch = Scene(); for (i in 0..5) patch.line(50.0 to 60.0 + 10 * i, 150.0 to 60.0 + 10 * i, thick = 12.0, colour = 5)
        val f = patch.tap(100, 95)!!; assertEquals(6, f.on.size); assertEquals(100.0 * 62 + PI * 36, area(f, 6), 700.0)
    }

    @Test fun aPictureIsNotFilled() {
        val f = Scene().block(50, 50, 150, 150, 0, solid = true).finder
        assertNull(f.at(100f, 100f, 4f, 4f, 24f)); assertEquals(FillRegion.No.PICTURE, f.no)
    }

    private fun line(id: Long, vararg p: Pair<Double, Double>, tags: Map<String, String> = emptyMap()) =
        InkStroke(p.mapIndexed { i, (x, y) -> InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, i * 8L) }, 0, 3f, id, tags)
    private fun square(x: Double, y: Double, a: Double) = listOf(Vec(x, y), Vec(x + a, y), Vec(x + a, y + a), Vec(x, y + a))

    @Test fun itIsKeptAsTheOtherInkIs() {
        val f = Fills.stroke(listOf(square(0.0, 0.0, 100.0), square(40.0, 40.0, 20.0).reversed()), 0xffd84343.toInt(), 0)
        val back = InkCodec.decode(InkCodec.encode(listOf(f))).single()
        assertEquals(Fills.rings(f), Fills.rings(back)); assertTrue(Fills.isFill(back)); assertEquals(f.tags, back.tags)
        assertTrue(Fills.holds(back, 20.0, 50.0)); assertFalse(Fills.holds(back, 50.0, 50.0)); assertFalse(Fills.holds(back, 120.0, 50.0))
        assertTrue(Fills.meets(back, 50f, 50f, 50f, 50f, 11f)); assertFalse(Fills.meets(back, 50f, 50f, 50f, 50f, 9f)); assertTrue(Fills.meets(back, -50f, 50f, 150f, 51f, 1f))
        // drawn on it is drawn on the drawing
        assertEquals(0.0, Detailing.nearest(Vec(20.0, 50.0), listOf(back)), 0.0); assertEquals(10.0, Detailing.nearest(Vec(50.0, 50.0), listOf(back)), 1e-6)
    }

    @Test fun inTheDrawingItGoesWhereItIsPutAndStaysWithItsPart() {
        val fig = DocFigure(1, listOf(line(10, 0.0 to 0.0, 50.0 to 50.0, tags = mapOf(JoinDrawings.PART to "0")), line(11, 50.0 to 0.0, 0.0 to 50.0, tags = mapOf(JoinDrawings.PART to "1", Detailing.DETAIL to "1"))), scale = 2.0)
        // lying at (300, 500), twice as large
        val made = Fills.into(Detailing.Lying(fig, 300.0, 500.0, 2.0), Fills.stroke(listOf(square(320.0, 420.0, 40.0)), 5, 0), 1)
        assertEquals(listOf(10L, made.strokes[1].id, 11L), made.strokes.map { it.id })
        assertEquals(square(10.0, 10.0, 20.0), Fills.rings(made.strokes[1]).single()); assertEquals("1", made.strokes[1].tags[JoinDrawings.PART])
        val parts = JoinDrawings.split(made, Box(300.0, 400.0, 400.0, 500.0))!!.map { it.first }
        assertEquals(listOf(1, 2), parts.map { it.strokes.size }); assertTrue(parts[1].strokes.any { Fills.isFill(it) })
        // turned a quarter, it is the same shape
        assertEquals(400.0, Fills.area(Fills.rings(FigureRotate.rotated(made, 90.0).strokes[1])), 0.1)
    }

    @Test fun writingOnItIsShownAndSavedOnTop() {
        val word = line(1, 10.0 to 10.0, 30.0 to 20.0); val far = line(2, 400.0 to 10.0, 430.0 to 20.0)
        val f = Fills.stroke(listOf(square(0.0, 0.0, 60.0)), 5, 0); val ring = line(3, 0.0 to 0.0, 60.0 to 60.0)
        assertEquals(setOf(1L), Fills.written(listOf(word, far, f, ring), setOf(f.id, 3L)))
        assertEquals(emptySet<Long>(), Fills.written(listOf(word, far, ring), setOf(3L)))
    }
}
