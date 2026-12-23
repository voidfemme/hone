package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Drawings keep the letter size's company ([fitted]). */
class DrawingSizeTest {
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float) = DocFigure(Doc.newId(), listOf(InkStroke(List(9) { InkPoint(x0 + (x1 - x0) * it / 8, y0 + (y1 - y0) * it / 8, .5f, 0f, 0f, it.toLong()) }, 0, 2f)))
    /** As [HonePage] puts a drawing where it was drawn, letters [x] tall. */
    private fun Doc.drawn(f: DocFigure, x: Double): Doc {
        val s = DocWrite.figureSpot(Box.of(f.strokes[0].points.map { Vec(it.x.toDouble(), it.y.toDouble()) })!!, 1.5 * x, 3.0 * x, x)
        return insert(Where.End, listOf(f)).place(setOf(f.id), s.x, s.y, s.width)
    }
    private fun Doc.scales() = allFigures().map { it.scale }

    @Test fun `there and back again is where it was`() {
        val d = Doc.empty("a").drawn(line(100f, 100f, 300f, 200f), 20.0).fitted(20.0)
        assertEquals(20.0, d.meta.drawnAt!!.x, 0.0); assertEquals(1.0, d.scales()[0], 0.0)
        assertSame(d, d.fitted(20.0))
        assertEquals(2.5, d.fitted(50.0).scales()[0], 1e-9); assertEquals(1.0, d.fitted(50.0).fitted(7.0).fitted(20.0).scales()[0], 1e-9)
        assertSame(Doc.empty("b").paragraphs, Doc.empty("b").fitted(20.0).paragraphs)
    }

    @Test fun `an older page is put right, each drawing by the size it was drawn at`() {
        // two drawn at one size, two more after the letters were made larger, and an upright one that can't say
        var d = Doc.empty("a")
        for ((f, x) in listOf(line(100f, 100f, 300f, 200f) to 20.0, line(300f, 200f, 400f, 90f) to 20.0, line(50f, 60f, 250f, 60f) to 40.0, line(90f, 60f, 190f, 160f) to 40.0, line(300f, 90f, 300f, 200f) to 20.0)) d = d.drawn(f, x)
        val s = d.fitted(40.0).scales()
        listOf(2.0, 2.0, 1.0, 1.0).forEachIndexed { i, v -> assertEquals(v, s[i], 1e-3) }
    }

    @Test fun `writing of another size leaves drawings where they are`() {
        val d = Doc.empty("a").drawn(line(100f, 100f, 300f, 200f), 20.0).fitted(20.0, 20.0, 1.5, 3.0)
        val e = d.fitted(30.0, 30.0, 1.5, 3.0); assertEquals(1.0, e.scales()[0], 1e-9)
        // the same px from the page's corner: the margin is wider now, and it isn't
        fun at(q: Doc, x: Double) = q.boxes[0].let { listOf((1.5 + it.x) * x, (3.0 + 2.0 + it.y) * x, (it.width - 1) * x) }
        at(d, 20.0).zip(at(e, 30.0)).forEach { (a, b) -> assertEquals(a, b, 1e-6) }
        // both at once: twice as near, and the writing half as large
        val z = d.fitted(20.0, 10.0, 1.5, 3.0); assertEquals(2.0, z.scales()[0], 1e-9); at(d, 20.0).zip(at(z, 20.0)).forEach { (a, b) -> assertEquals(2 * a, b, 1e-6) }
        assertEquals(d.boxes[0].x, e.fitted(20.0, 20.0, 1.5, 3.0).boxes[0].x, 1e-9)
    }

    @Test fun `one that was resized or stands alone is left as it is`() {
        val d = Doc.empty("a").drawn(line(100f, 100f, 300f, 200f), 20.0)
        assertEquals(1.0, d.fitted(40.0).scales()[0], 0.0)
    }
}
