package dev.voidfemme.hone.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Waiting a little longer when an i or t still owes its dot or cross. */
class MarkWaitTest {
    private val st = Fake.Style()
    private val xh = st.xh

    @Test fun undottedIWaits() {
        val w = Fake.word("lil", st)
        assertTrue(MarkWait.owesMark(w.strokes.take(1), xh))
    }

    @Test fun dottedIDoesNot() {
        val w = Fake.word("lil", st)
        assertFalse(MarkWait.owesMark(w.strokes, xh))
    }

    @Test fun loopsAreNotSpikes() {
        // l's loop and e's loop come down a different way from the way they went up
        assertFalse(MarkWait.owesMark(Fake.word("lel", st).strokes, xh))
    }

    @Test fun uncrossedTWaitsAndCrossedDoesNot() {
        val t = listOf(Vec(0.0, 0.0), Vec(0.3, -1.8), Vec(0.35, 0.0), Vec(0.6, 0.0))
        val w = Fake.word("lel", st, replace = mapOf(1 to t))
        assertTrue(MarkWait.owesMark(w.strokes, xh))
        // the bar across the stem, about one x-height up
        val stemX = st.originX + 0.85 * xh + 1.1 * xh * kotlin.math.tan(Math.toRadians(st.slantDeg))
        val bar = Fake.line(stemX - 0.4 * xh, st.baseY - 1.1 * xh, stemX + 0.4 * xh, st.baseY - 1.1 * xh)
        assertFalse(MarkWait.owesMark(w.strokes + bar, xh))
    }

    @Test fun drawingsNeverWait() {
        val w = Fake.word("lil", st, tags = mapOf(Tags.KIND to Tags.DOODLE))
        assertFalse(MarkWait.owesMark(w.strokes.take(1), xh))
    }
}
