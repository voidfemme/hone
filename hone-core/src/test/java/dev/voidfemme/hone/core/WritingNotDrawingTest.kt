package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * Writing that went in as a drawing (voidfemme, 12/20: "some text inexplicably turns into drawings"):
 * a joined-up word with an "f" that loops above and below the line, and a lone dash, now go in
 * as words; drawn shapes as tall stay drawings.
 */
class WritingNotDrawingTest {
    private val xh = 40.0
    private val params = LayoutParams(minUnit = 0.9 * xh)

    /** A cursive f: up to 2.6 x-heights above the line, down to 1.9 below, back to the line. */
    private val f = listOf(Vec(0.0, 0.0), Vec(0.35, -1.6), Vec(0.45, -2.6), Vec(0.3, -2.5), Vec(0.25, -1.0), Vec(0.2, 1.9),
        Vec(0.05, 1.6), Vec(0.25, 0.3), Vec(0.6, 0.0))

    private fun shape(pts: List<Pair<Double, Double>>) =
        InkStroke(pts.mapIndexed { i, (x, y) -> InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, 1000L + 8 * i) }, 0, 4f)

    @Test fun aJoinedUpWordWithATallLoopIsAWord() {
        val w = Fake.word("inlini", replace = mapOf(2 to f))
        val h = Box.of(w.strokes[0].points.vecs())!!.height / xh
        assertTrue("the word's stroke is ${"%.1f".format(h)} letters tall", h > 4.0)
        val items = Doc.capture(w.strokes, params = params)
        assertEquals(emptyList<DocItem>(), items.filterIsInstance<DocFigure>())
        assertTrue(items.any { it is DocWord })
    }

    @Test fun aLoneDashIsAWord() {
        val dash = shape(listOf(100.0 to 300.0, 120.0 to 301.0, 140.0 to 300.0, 160.0 to 301.0))
        val items = Doc.capture(listOf(dash), params = params)
        assertEquals(1, items.filterIsInstance<DocWord>().size)
        assertEquals(0, items.filterIsInstance<DocFigure>().size)
    }

    @Test fun tallDrawnShapesStayDrawings() {
        val r = 2.6 * xh
        val circle = shape((0..80).map { i -> val a = i * 2 * Math.PI / 80; 300 + r * cos(a) to 300 + r * sin(a) })
        val box = shape(listOf(100.0 to 100.0, 300.0 to 100.0, 300.0 to 300.0, 100.0 to 300.0, 100.0 to 100.0).let { c ->
            c.zipWithNext().flatMap { (a, b) -> (0 until 20).map { k -> a.first + (b.first - a.first) * k / 20 to a.second + (b.second - a.second) * k / 20 } } })
        val upright = shape((0..30).map { 500.0 + it * 0.3 to 100.0 + it * 7.0 })
        val unit = 0.9 * xh
        for ((name, s) in listOf("circle" to circle, "box" to box, "upright line" to upright)) {
            val b = Box.of(s.points.vecs())!!
            assertTrue("$name is tall enough to be looked at", b.height > 4.0 * unit)
            assertTrue("$name should stay a drawing", !Layout.wordLike(s, b, unit))
        }
        val w = Fake.word("inlini", replace = mapOf(2 to f)).strokes[0]
        assertTrue(Layout.wordLike(w, Box.of(w.points.vecs())!!, unit))
    }
}
