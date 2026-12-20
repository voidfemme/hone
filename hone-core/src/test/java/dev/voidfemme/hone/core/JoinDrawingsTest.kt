package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinDrawingsTest {
    private val a = Fake.circle(100.0, 100.0, 50.0, mapOf(Tags.KIND to Tags.DOODLE))
    private val b = Fake.circle(700.0, 400.0, 30.0, mapOf(Tags.KIND to Tags.DOODLE))
    private fun fig(s: dev.voidfemme.ink.InkStroke, scale: Double = 1.0) = DocFigure(Doc.newId(), listOf(s), Wrap.BLOCK, scale)
    private fun shownAt(f: DocFigure, x: Double, y: Double): Box {
        val ink = inkBox(f.strokes)!!
        return Box(x, y, x + ink.width * f.scale, y + ink.height * f.scale)
    }

    @Test fun partsKeepTheirRelativePlaceAndSize() {
        val f1 = fig(a, 1.0); val f2 = fig(b, 2.0)
        val s1 = shownAt(f1, 20.0, 30.0); val s2 = shownAt(f2, 300.0, 250.0)
        val j = JoinDrawings.join(listOf(f1, f2), listOf(s1, s2))!!
        assertEquals(1.0, j.scale, 0.0)
        // in the first part's ink coordinates, the whole spans from its top-left to the second part's far corner
        val whole = inkBox(j.strokes)!!
        val ref = inkBox(f1.strokes)!!
        assertEquals(ref.minX, whole.minX, 0.6)
        assertEquals(ref.minY, whole.minY, 0.6)
        assertEquals(ref.minX + (s2.maxX - s1.minX), whole.maxX, 0.6)
        assertEquals(ref.minY + (s2.maxY - s1.minY), whole.maxY, 0.6)
        // the second part is as big as it was shown (2x its ink)
        val part = inkBox(j.strokes.filter { it.id == b.id })!!
        assertEquals(s2.width, part.width, 0.6)
        assertEquals(s2.height, part.height, 0.6)
    }

    @Test fun partsKeepColoursAndIds() {
        val c = a.withPoints(a.points, a.tags + (Tags.INK to "123"))
        val f1 = fig(c); val f2 = fig(b)
        val j = JoinDrawings.join(listOf(f1, f2), listOf(shownAt(f1, 0.0, 0.0), shownAt(f2, 200.0, 0.0)))!!
        assertEquals(setOf(c.id, b.id), j.strokes.map { it.id }.toSet())
        assertEquals("123", j.strokes.first { it.id == c.id }.tags[Tags.INK])
    }

    @Test fun picturesAndSingletonsCannotJoin() {
        val pic = DocFigure.picture("x.png", 100.0, 80.0)
        assertTrue(!JoinDrawings.canJoin(listOf(fig(a), pic)))
        assertTrue(!JoinDrawings.canJoin(listOf(fig(a))))
        assertNull(JoinDrawings.join(listOf(fig(a)), listOf(Box(0.0, 0.0, 1.0, 1.0))))
    }

    @Test fun docWithJoinedTakesThePartsOut() {
        val f1 = fig(a); val f2 = fig(b)
        val d = Doc.empty("d").insert(Where.End, listOf(f1, f2))
        val (rest, j) = d.withJoined(listOf(f1.id, f2.id), mapOf(f1.id to shownAt(f1, 0.0, 0.0), f2.id to shownAt(f2, 300.0, 0.0)))!!
        assertTrue(rest.items.none { it is DocFigure })
        val back = rest.insert(Where.End, listOf(j))
        assertEquals(1, back.items.filterIsInstance<DocFigure>().size)
        assertNotNull(back.find(j.id))
    }
}
