package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What is drawn on a drawing is part of it, and what is beside it is not. */
class DetailingTest {
    private val xh = 20.0
    private fun stroke(vararg p: Pair<Double, Double>, tags: Map<String, String> = mapOf(Tags.KIND to Tags.DOODLE)) =
        InkStroke(p.mapIndexed { i, (x, y) -> InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, i * 8L) }, 0, 3f, tags = tags)
    private fun ring(cx: Double, cy: Double, r: Double) = stroke(*(0..40).map { val a = 2 * PI * it / 40; cx + r * cos(a) to cy + r * sin(a) }.toTypedArray())
    private fun wave(x: Double, y: Double, w: Double) = stroke(*(0..20).map { x + w * it / 20 to y + 9 * sin(it * 0.9) }.toTypedArray())
    /** Lying where it was drawn, at its own size. */
    private fun lies(vararg s: InkStroke, k: Double = 1.0, dx: Double = 0.0, dy: Double = 0.0) = inkBox(s.toList())!!.let { Detailing.Lying(DocFigure(Doc.newId(), s.toList()), it.minX + dx, it.maxY + dy, k) }
    private fun to(ink: InkStroke, vararg d: Detailing.Lying) = Detailing.target(listOf(ink), d.toList(), xh)

    @Test fun insideAndTouchingArePartOfIt() {
        val f = lies(ring(300.0, 300.0, 100.0))
        assertSame("inside, touching nothing", f, to(wave(270.0, 300.0, 60.0), f))
        assertSame("from its edge outward", f, to(stroke(300.0 to 398.0, 306.0 to 450.0, 290.0 to 520.0), f))
        assertNull("beside it", to(wave(430.0, 300.0, 60.0), f))
        assertNull("in the empty corner of its box", to(ring(388.0, 388.0, 8.0), f))
    }

    @Test fun theSmallestOfThoseRoundIt() {
        val face = lies(ring(300.0, 300.0, 120.0)); val eye = lies(ring(260.0, 270.0, 25.0))
        assertSame(eye, to(ring(260.0, 270.0, 8.0), face, eye)); assertSame(eye, to(ring(260.0, 270.0, 8.0), eye, face))
        assertSame(face, to(wave(270.0, 350.0, 60.0), eye, face))
    }

    @Test fun aLineBetweenTwoBelongsToNeither() {
        val a = lies(ring(100.0, 300.0, 50.0)); val b = lies(ring(500.0, 300.0, 50.0))
        assertNull(to(stroke(148.0 to 300.0, 250.0 to 310.0, 452.0 to 300.0), a, b))
        assertNull("much larger than what it touches", to(stroke(148.0 to 300.0, 400.0 to 340.0, 900.0 to 300.0), a))
    }

    @Test fun aFrameRoundThePageDoesNotTakeInThePage() {
        val frame = lies(stroke(0.0 to 0.0, 1000.0 to 0.0, 1000.0 to 1400.0, 0.0 to 1400.0, 0.0 to 5.0))
        assertNull(to(wave(450.0, 700.0, 60.0), frame))
    }

    @Test fun notPicturesNorTables() {
        val pic = DocFigure.picture("a.png", 200.0, 200.0, 100.0, 100.0)
        assertNull(to(wave(150.0, 200.0, 60.0), Detailing.Lying(pic, 100.0, 300.0, 1.0)))
        assertNull(to(wave(150.0, 200.0, 60.0), lies(stroke(100.0 to 100.0, 300.0 to 100.0, 300.0 to 300.0, 100.0 to 300.0, tags = mapOf(Tags.KIND to Tags.TABLE)))))
        // two straight lines crossing may be the start of a table
        assertNull(to(stroke(200.0 to 100.0, 200.0 to 200.0, 200.0 to 400.0), lies(stroke(100.0 to 200.0, 200.0 to 200.0, 400.0 to 200.0))))
    }

    @Test fun addedWhereItWasDrawnWhateverTheSize() {
        // drawn at 300,300 with a radius of 100, shown twice as large and somewhere else
        val f = lies(ring(300.0, 300.0, 100.0), k = 2.0, dx = 50.0, dy = 70.0); val b = f.box!!
        val vein = stroke(b.centerX to b.centerY, b.centerX + 40 to b.centerY + 60)
        assertSame(f, to(vein, f))
        val made = Detailing.added(f, listOf(vein))
        assertEquals(f.fig.id, made.id); assertEquals("on top", vein.id, made.strokes.last().id)
        val p = made.strokes.last().points
        assertEquals(300f, p[0].x, 0.1f); assertEquals(300f, p[0].y, 0.1f); assertEquals(320f, p[1].x, 0.1f); assertEquals(330f, p[1].y, 0.1f)
        assertEquals("as thick as it was drawn", 1.5f, made.strokes.last().width, 0.01f)
    }

    @Test fun splitGivesTheDrawingAndAllItsDetails() {
        val petals = listOf(ring(300.0, 300.0, 100.0), ring(300.0, 300.0, 40.0))
        var f = lies(*petals.toTypedArray())
        assertFalse(JoinDrawings.canSplit(f.fig))
        repeat(3) { i -> val g = Detailing.added(f, listOf(wave(270.0, 280.0 + 15 * i, 50.0))); f = Detailing.Lying(g, 200.0, 400.0, 1.0) }
        val parts = JoinDrawings.split(f.fig, f.box!!)!!
        assertEquals(listOf(2, 3), parts.map { it.first.strokes.size })
        assertTrue("nothing left of the join", parts.all { (p, _) -> p.strokes.none { JoinDrawings.PART in it.tags || Detailing.DETAIL in it.tags } })
        // a drawing you had joined yourself keeps its own parts under the details
        val joined = JoinDrawings.join(petals.map { DocFigure(Doc.newId(), listOf(it)) }, petals.map { inkBox(listOf(it))!! })!!
        val more = Detailing.added(Detailing.Lying(joined, 200.0, 400.0, 1.0), listOf(wave(270.0, 300.0, 50.0)))
        val top = JoinDrawings.split(more, f.box!!)!!
        assertEquals(2, top.size); assertEquals(2, JoinDrawings.split(top[0].first, top[0].second)!!.size)
        // and one joined with another drawing afterwards isn't mistaken for a drawing with details
        val other = JoinDrawings.join(listOf(more, DocFigure(Doc.newId(), listOf(ring(600.0, 300.0, 30.0)))), listOf(inkBox(more.strokes)!!, Box(570.0, 270.0, 630.0, 330.0)))!!
        val again = Detailing.added(Detailing.Lying(other, 200.0, 400.0, 1.0), listOf(wave(270.0, 320.0, 50.0)))
        assertEquals(listOf(4, 1), JoinDrawings.split(again, inkBox(again.strokes)!!)!!.map { it.first.strokes.size })
    }
}
