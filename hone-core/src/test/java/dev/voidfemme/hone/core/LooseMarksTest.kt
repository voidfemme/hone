package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dots and dashes well away from any word don't glue onto the nearest one. */
class LooseMarksTest {
    private val st = Fake.Style()

    @Test fun dashBetweenTwoWordsIsItsOwnWord() {
        val a = Fake.word("nin", st)
        val right = a.strokes.flatMap { it.points }.maxOf { it.x }.toDouble()
        val b = Fake.word("nin", st.copy(originX = right + 5.0 * st.xh))
        val dash = Fake.line(right + 2.0 * st.xh, st.baseY - 0.5 * st.xh, right + 3.0 * st.xh, st.baseY - 0.5 * st.xh)
        val layout = Layout.analyze(a.strokes + b.strokes + dash)
        assertEquals(3, layout.words.size)
        assertTrue(layout.words.none { g -> dash.id in g.minor.map { it.id } })
        assertEquals(dash.id, layout.words[1].main.single().id)
    }

    @Test fun dotOverTheIStillBelongs() {
        val w = Fake.word("nin", st)
        val layout = Layout.analyze(w.strokes)
        assertEquals(1, layout.words.size)
        assertEquals(1, layout.words.single().minor.size)
    }

    @Test fun fullStopJustAfterAWordStaysWithIt() {
        val w = Fake.word("nin", st)
        val right = w.strokes.flatMap { it.points }.maxOf { it.x }.toDouble()
        val dot = Fake.line(right + 0.3 * st.xh, st.baseY - 0.05 * st.xh, right + 0.32 * st.xh, st.baseY)
        val layout = Layout.analyze(w.strokes + dot)
        assertEquals(1, layout.words.size)
    }
}
