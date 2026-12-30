package dev.voidfemme.hone

import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.PenFirst
import dev.voidfemme.hone.core.apparatus.Vec2
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** The page stays as it is under the moving pen, whatever falls due meanwhile, and no ink is lost by it. */
class PenFirstPageTest : WithInstruments() {
    private val laidOut = HonePage::class.java.getDeclaredField("laid").apply { isAccessible = true }
    private fun laid(): Any? = laidOut.get(page)
    private val x get() = page.settings.docXhDp * d

    /** A line of humps from ([at], [y]) (in letters), for [ms]; [each] frame of it. */
    private fun write(at: Float, y: Float, ms: Int, each: () -> Unit = {}) {
        val p = pen().down(onPage(at * x, y * x))
        val n = maxOf(3, ms / 16)
        for (k in 1..n) { p.move(0 to onPage((at + 3f * k / n) * x, (y - kotlin.math.abs(sin(k * 9.4f / n))) * x)); each() }
        p.up()
    }
    private fun strokes() = page.document.items.sumOf { i -> when (i) { is DocWord -> i.group.strokes.size; is DocFigure -> i.strokes.size; else -> 0 } }
    private fun clear() { page.selectAll(); if (page.selection.isNotEmpty()) page.deleteSelection(); page.removeCaret(); idle(300); assertEquals(0, strokes()) }

    @Test fun whatFallsDueDuringALineGoesInWhenThePenLifts() {
        page.settings.holdWords = 0
        write(4f, 6f, 200); idle(600)
        assertTrue(page.waiting); assertEquals(0, words.size)
        var doc = page.document; var laid = laid(); var frames = 0
        write(4f, 14f, 3000) { if (frames++ == 0) { doc = page.document; laid = laid() }; assertSame(doc, page.document); assertSame(laid, laid()) }
        assertEquals("the word before it is in as soon as it ends", 1, words.size)
        idle(3000); assertEquals(2, strokes()); assertFalse(page.waiting); assertNotSame(laid, laid())
    }

    @Test fun whatTheWorkerFindsWaitsToo() {
        val p = pen().down(onPage(300f, 300f)); var shown = 0
        page.library.run({ 1 }) { shown++ }
        val end = System.nanoTime() + 5_000_000_000L; var n = 0
        while ((n < 40 || page.penFirst.waiting == 0) && System.nanoTime() < end) { Thread.sleep(2); p.move(0 to onPage(300f + n++ % 200, 300f)) }
        assertEquals(0, shown); assertTrue(page.penFirst.waiting > 0)
        p.up(); idle(); assertEquals(1, shown); assertEquals(0, page.penFirst.waiting)
    }

    @Test fun thePageIsNotLaidOutUnderTheLineWhoeverAsks() {
        given("some words here"); wait("them tidied") { laid().let { idle(500); it === laid() } }
        val p = pen().down(onPage(300f, 700f)).to(onPage(400f, 720f), 4); val was = laid()
        page.peek(true); p.to(onPage(600f, 720f), 20); assertSame(was, laid())
        p.up(); idle(); assertNotSame(was, laid())
    }

    @Test fun onlyDrawingWithItCounts() {
        given("some words here")
        assertFalse(page.penFirst.busy)
        val w = pen().down(onPage(300f, 700f)).to(onPage(400f, 720f)); assertTrue("writing", page.penFirst.busy); w.up(); assertFalse(page.penFirst.busy); idle(5000); penAway()
        press("erase"); val e = pen().down(onPage(300f, 900f)).to(onPage(400f, 920f)); assertTrue("rubbing out", page.penFirst.busy); e.up(); assertFalse(page.penFirst.busy); penAway()
        // what the pen drags is laid out as it goes, so it must not wait
        press("select"); val s = pen().down(onWord("words")).to(onPage(400f, 600f)); assertFalse("carrying words", page.penFirst.busy); s.up(); penAway()
        press("write"); val f = finger().down(onPage(300f, 900f)).to(onPage(300f, 800f)); assertFalse("a finger", page.penFirst.busy); f.up()
    }

    @Test fun aPivotInThePensHandCounts() {
        val a = pivot(Vec2(400f, 600f)); val c = a.centre.value; val r = chain.radius(a)
        val p = pen().down(px(c + Vec2.fromAngle(-2f) * r)); for (i in 1..10) p.move(0 to px(c + Vec2.fromAngle(-2f + i * 0.05f) * r))
        assertTrue(page.penFirst.busy); p.up(); assertFalse(page.penFirst.busy)
    }

    @Test fun aLineCalledOffOrAScreenLeftLetsGo() {
        val p = pen().down(onPage(300f, 300f)).to(onPage(400f, 300f)); page.library.run({ 1 }) {}; Thread.sleep(50); idle(16)
        p.cancel(); assertFalse(page.penFirst.busy); idle(); assertEquals(0, page.penFirst.waiting)
        write(4f, 20f, 200); idle(300); pen().down(onPage(300f, 900f)).to(onPage(400f, 900f))
        var shown = 0; page.library.run({ 1 }) { shown++ }; val end = System.nanoTime() + 5_000_000_000L
        while (page.penFirst.waiting == 0 && System.nanoTime() < end) { Thread.sleep(5); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        screen.pause()
        assertEquals(1, shown); assertFalse(page.penFirst.busy); assertEquals(0, page.penFirst.waiting); assertEquals("and what was written is in", 1, strokes())
    }

    @Test fun aPenHeldStillLetsGo() {
        val p = pen().down(onPage(300f, 300f)).to(onPage(400f, 300f)); idle(PenFirst.STILL + 50); assertFalse(page.penFirst.busy)
        p.to(onPage(500f, 300f), 2); assertTrue(page.penFirst.busy); p.up()
    }

    @Test fun eachLineSaysHowItsFramesWent() {
        write(4f, 6f, 800)
        val r = Perf.lastPen; assertNotNull(r)
        assertTrue("${r!!.frames} frames", r.frames in 45..55); assertEquals("the test's clock misses none", 0, r.missed)
        // the screen thread stands still for a while in the middle of a line
        val p = pen().down(onPage(300f, 900f)).to(onPage(400f, 900f), 10)
        android.os.SystemClock.setCurrentTimeMillis(android.os.SystemClock.uptimeMillis() + 160); p.to(onPage(500f, 900f), 10); p.up()
        assertTrue("${Perf.lastPen!!.missed} missed", Perf.lastPen!!.missed in 8..10)
    }

    private data class Line(val ms: Int, val rest: Int, val place: Int)

    @Test fun howeverItIsWrittenThePageHoldsStillAndKeepsAllOfIt() = runBlocking<Unit> {
        page.settings.holdWords = 3
        val line = Arb.bind(Arb.element(60, 200, 500, 1000, 1800, 2600), Arb.element(50, 150, 400, 700, 880, 920, 1500), Arb.int(0..3), ::Line)
        checkAll(12, Arb.list(line, 1..8)) { lines ->
            clear()
            lines.forEachIndexed { i, l ->
                var first = true; var doc = page.document; var laid = laid()
                // along the row, or a row further down
                write(3f + 5f * (i % 4), 6f + 5f * (i / 4) + if (l.place == 0) 10f else 0f, l.ms) {
                    if (first) { first = false; doc = page.document; laid = laid() }
                    assertSame("the page changed under the pen", doc, page.document); assertSame("it was laid out under the pen", laid, laid())
                }
                idle(l.rest.toLong())
            }
            idle(9000)
            assertEquals("all the ink, once", lines.size, strokes()); assertFalse(page.waiting); assertEquals(0, page.penFirst.waiting)
        }
    }
}
