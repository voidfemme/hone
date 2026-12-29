package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only the part of the page that looks different is painted again. */
class DamageTest {
    private fun stroke(id: Long, x: Float, y: Float, tags: Map<String, String> = emptyMap(), size: Float = 30f) =
        InkStroke(List(12) { InkPoint(x + size * it / 11, y + size * (it % 2), 0.5f, 0f, 0f, it.toLong()) }, 0, 4f, id, tags)
    private fun page(l: List<InkStroke>, faded: Set<Long> = emptySet(), hidden: Set<Long> = emptySet()) =
        Damage.Page(l, FloatArray(l.size) { l[it].extent[1] }, FloatArray(l.size) { l[it].extent[3] }, faded, hidden)
    private fun bands(a: Damage.Page, b: Damage.Page) = Damage.bands(a, b, 0f, 2000f)

    /** Twenty lines of ten strokes, a line every 100 px. */
    private val lines = List(200) { stroke(it + 1L, 50f + it % 10 * 100, 50f + it / 10 * 100) }

    @Test fun nothingChangedPaintsNothing() = assertEquals(0, bands(page(lines), page(lines.toList()))!!.size)

    @Test fun aNewWordPaintsItsOwnSpot() {
        val b = bands(page(lines), page(lines + stroke(900, 400f, 1020f)))!!.single()
        assertTrue("$b", b.left <= 393f && b.right >= 437f && b.top <= 1013f && b.bottom >= 1057f && b.area < 60 * 60)
    }

    @Test fun movedAndRemovedInkPaintsWhereItWasToo() {
        val moved = lines.map { s -> if (s.id == 5L) s.withPoints(s.points.map { it.copy(y = it.y + 500f) }) else s }
        assertEquals(2, bands(page(lines), page(moved))!!.size)
        assertEquals(1, bands(page(lines), page(lines - lines[4]))!!.size)
    }

    @Test fun fadedHiddenAndColouredCount() {
        assertEquals(1, bands(page(lines), page(lines, faded = setOf(7)))!!.size)
        assertEquals(1, bands(page(lines), page(lines, hidden = setOf(7)))!!.size)
        val red = lines.map { if (it.id == 7L) it.withPoints(it.points, mapOf(Tags.INK to "1")) else it }
        assertEquals(1, bands(page(lines), page(red))!!.size)
        // ink that changes only where nobody is looking
        assertEquals(0, Damage.bands(page(lines), page(lines, faded = setOf(7)), 500f, 900f)!!.size)
    }

    @Test fun linesTheLayoutDrawsAgainAreTheSame() {
        fun rule() = Flow.decor(Deco.UNDERLINE, "w", 0, 10.0, 90.0, 300.0, 2.0, null)
        assertEquals(0, bands(page(lines + rule()), page(lines + rule()))!!.size)
    }

    @Test fun colouredInkThatChangesPlacesInThePilePaintsAll() {
        val a = stroke(901, 0f, 0f, mapOf(Tags.INK to "1")); val b = stroke(902, 10f, 0f, mapOf(Tags.INK to "2"))
        assertNull(bands(page(listOf(a, b)), page(listOf(b, a))))
        assertNotNull(bands(page(listOf(a, b)), page(listOf(a, b))))
        assertNull("the same id twice", bands(page(listOf(a)), page(listOf(a, a))))
    }

    @Test fun bandsNeverOverlap() {
        val r = java.util.Random(4)
        val m = Damage.merge(List(80) { val y = r.nextFloat() * 1900; Damage.Band(r.nextFloat() * 500, y, 600f, y + 20) }, 100f, 1800f)
        assertTrue(m.zipWithNext().all { (a, b) -> a.bottom < b.top })
        assertTrue(m.first().top >= 100f && m.last().bottom <= 1800f)
    }

    @Test fun theEraserPaintsOnlyWhereItWent() {
        val long = InkStroke(List(101) { InkPoint(10f * it, 100f, 0.5f, 0f, 0f, it.toLong()) }, 0, 4f, 1)
        fun with(gone: Map<Long, List<ClosedRange<Double>>>) = Damage.Page(listOf(long), floatArrayOf(100f), floatArrayOf(100f), emptySet(), emptySet(), gone = gone)
        val a = with(emptyMap()); val b = with(mapOf(1L to listOf(20.0..30.0))); val c = with(mapOf(1L to listOf(20.0..31.0)))
        assertTrue(bands(a, b)!!.single().let { it.left in 180f..200f && it.right in 300f..320f })
        assertTrue("only the new end of it", bands(b, c)!!.single().let { it.left > 285f })
        assertEquals("called off, it is back", 1, bands(c, a)!!.size)
        assertEquals("all of it, however long", 1, bands(a, with(mapOf(1L to listOf(0.0..1e9))))!!.size)
        assertEquals(0, bands(b, with(mapOf(1L to listOf(20.0..30.0))))!!.size)
    }
}
