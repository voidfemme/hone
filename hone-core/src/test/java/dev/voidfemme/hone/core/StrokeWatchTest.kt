package dev.voidfemme.hone.core

import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every frame missed under the pen is counted, one alone too, and none that wasn't missed. */
class StrokeWatchTest {
    private val p = 16_666_667L

    @Test fun oneMissedFrameCounts() {
        val w = StrokeWatch(p); w.down(0)
        w.frame(p); w.frame(2 * p); w.frame(4 * p, "layout"); w.frame(5 * p, "paint")
        val r = w.up(5 * p + 1)!!
        assertEquals(1, r.missed); assertEquals(4, r.frames); assertEquals(2 * p, r.worst); assertEquals("layout", r.during)
    }

    @Test fun aLineWithNoFrameAtAll() {
        val w = StrokeWatch(p); w.down(0)
        assertEquals("a screen that stood still for all of it", 9, w.up(10 * p, "commit")!!.missed)
    }

    @Test fun withoutAPenThereIsNothingToSay() {
        val w = StrokeWatch(p); w.frame(p); w.touch(50); assertNull(w.up(9 * p))
        w.down(10 * p); w.frame(9 * p); w.touch(3); w.touch(20); w.touch(5)
        val r = w.up(10 * p + 5)!!; assertEquals(0, r.frames); assertEquals(0, r.missed); assertEquals(20L, r.late)
        assertNull("only once", w.up(11 * p))
    }

    private val hz = Arb.element(60, 90, 120)
    /** For each frame drawn, how many before it were missed. */
    private val gaps = Arb.list(Arb.int(0..6), 1..80)

    @Test fun countsJustTheMissedOnes() = runBlocking<Unit> {
        // the pen comes down anywhere between two frames, lifts anywhere, and the clock is up to a tenth of a frame off
        checkAll(3000, hz, gaps, Arb.int(1..100), Arb.int(0..40), Arb.list(Arb.int(-10..10), 80..80)) { rate, missed, phase, tail, off ->
            val period = 1_000_000_000L / rate
            val w = StrokeWatch(period)
            var at = 5 * period
            w.down(at - period * phase / 100)
            missed.forEachIndexed { i, m -> if (i > 0) at += (m + 1) * period; w.frame(at + if (i == 0) 0 else period * off[i] / 100, "$i") }
            val r = w.up(at + period * tail / 100 + period / 10)!!
            assertEquals(missed.drop(1).sum(), r.missed); assertEquals(missed.size, r.frames)
            val most = missed.drop(1).maxOrNull() ?: 0
            assertTrue("the worst wait is that of the most missed", r.worst <= (most + 1.21) * period && (most == 0 || r.worst >= (most + 0.79) * period))
            if (most > 0) assertEquals(most, missed[r.during!!.toInt()])
        }
    }

    @Test fun oneLineDoesNotCountForTheNext() = runBlocking<Unit> {
        checkAll(500, Arb.bind(gaps, gaps) { a, b -> a to b }) { (a, b) ->
            fun play(w: StrokeWatch, from: Long, gaps: List<Int>): StrokeWatch.Report { var t = from; w.down(t); for (g in gaps) { t += (g + 1) * p; w.frame(t) }; return w.up(t)!! }
            val used = StrokeWatch(p); play(used, 0, a)
            val x = play(used, 10_000 * p, b); val y = play(StrokeWatch(p), 10_000 * p, b)
            assertEquals(listOf(y.length, y.frames, y.missed, y.worst), listOf(x.length, x.frames, x.missed, x.worst))
        }
    }
}
