package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drawings link, turn and come back into the line only when asked. */
class DrawingsImagesTest {
    private val ring = Fake.circle(400.0, 300.0, 100.0, mapOf(Tags.KIND to Tags.DOODLE))
    private fun fig(link: String? = null) = DocFigure(Doc.newId(), listOf(ring), Wrap.BLOCK, 1.0, link)

    @Test fun linkSetOnADrawingAndTakenOff() {
        val f = fig()
        var d = Doc.empty("d").insert(Where.End, listOf(f))
        d = d.linked(setOf(f.id), "https://example.org")
        assertEquals("https://example.org", d.figureByKey(Flow.figureKey(f.strokes))?.link)
        d = d.linked(setOf(f.id), null)
        assertNull(d.figureByKey(Flow.figureKey(f.strokes))?.link)
    }

    @Test fun linkOnAPinnedDrawingToo() {
        val f = fig()
        var d = Doc.empty("d").insert(Where.End, listOf(f)).place(setOf(f.id), 1.0, 1.0, 10.0)
        d = d.linked(setOf(f.id), "mailto:a@b.c")
        assertEquals("mailto:a@b.c", d.allFigures().single().link)
    }

    @Test fun backIntoTheTextMeansInLine() {
        val f = fig()
        val d = Doc.empty("d").insert(Where.End, listOf(f)).place(setOf(f.id), 1.0, 1.0, 10.0)
        val back = d.unbox(d.boxes.single().id, Where.End)
        assertEquals(Wrap.INLINE, back.flowFigures().single().wrap)
    }

    @Test fun turningAQuarterSwapsWidthAndHeight() {
        val t = FigureRotate.rotated(DocFigure(Doc.newId(), listOf(Fake.circle(400.0, 300.0, 100.0)), Wrap.BLOCK), 90.0)
        val pts = t.strokes.flatMap { it.points }
        assertEquals(200.0, (pts.maxOf { it.x } - pts.minOf { it.x }).toDouble(), 1.5)
        val sq = DocFigure.picture("p.png", 300.0, 100.0, 50.0, 50.0)
        val turned = FigureRotate.rotated(sq, 90.0)
        val ps = turned.strokes.flatMap { it.points }
        assertEquals(100.0, (ps.maxOf { it.x } - ps.minOf { it.x }).toDouble(), 0.5)
        assertEquals(300.0, (ps.maxOf { it.y } - ps.minOf { it.y }).toDouble(), 0.5)
        val pf = FigureRotate.pictureFrame(turned.strokes.single())
        assertNotNull(pf)
        assertEquals(300.0, pf!!.w.toDouble(), 0.5); assertEquals(100.0, pf.h.toDouble(), 0.5)
        assertEquals(Math.PI / 2, pf.angle.toDouble(), 1e-3)
        assertEquals(200.0, pf.cx.toDouble(), 0.5); assertEquals(100.0, pf.cy.toDouble(), 0.5)
    }

    @Test fun fullTurnLeavesItAlone() {
        val f = fig()
        assertTrue(FigureRotate.rotated(f, 360.0) === f)
    }
}
