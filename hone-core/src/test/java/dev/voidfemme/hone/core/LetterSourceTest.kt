package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class LetterSourceTest {

    private val metrics = LineMetrics(Line(0.0, 100.0), 20.0, 0.0, true)

    /** A cursive-ish word: a wave along the baseline in one stroke, then a second stroke. */
    private fun word(): WordInk {
        val a = (0..120).map { i -> Vec(i * 1.5, 100.0 - 10.0 - 10.0 * sin(i / 6.0)) }
        val b = (0..30).map { i -> Vec(190.0 + i, 100.0 - 15.0 * (i / 30.0)) }
        return WordInk.fromPaths(listOf(a, b), metrics)
    }

    @Test fun findsTheExactInkASampleWasCutFrom() {
        val ink = word()
        for ((s, e) in listOf(10 to 40, 0 to 25, 60 to 121, 121 to 152, 100 to 140)) {
            val pts = LetterSource.cut(ink, s, e)!!
            // as the library keeps it: written out and read back (4 decimals)
            val lib = LetterLibrary.fromTsv(LetterLibrary().apply { add(LetterSample("a", Form.CURSIVE, pts, false, "doc-1", word = "wave")) }.toTsv())
            val kept = lib.all().single().points
            val spot = LetterSource.locate(kept, ink)
            assertNotNull("$s..$e", spot)
            assertTrue("$s..$e exact", spot!!.exact)
            assertEquals(s, spot.start)
            // an end at a pen lift and one just before it cut the same ink
            assertEquals(LetterSource.cut(ink, s, e), LetterSource.cut(ink, spot.start, spot.end))
        }
    }

    @Test fun inkFromAnotherWordIsNotTakenForIt() {
        val other = WordInk.fromPaths(listOf((0..60).map { i -> Vec(i * 2.0, 100.0 - 20.0 * (i % 7) / 7.0) }), metrics)
        val pts = LetterSource.cut(word(), 10, 40)!!
        val spot = LetterSource.locate(pts, other, loose = 0.0)
        assertTrue(spot == null || !spot.exact)
    }

    @Test fun theFocusedLetterPushesItsNeighboursAside() {
        fun l(c: Char, s: Int, e: Int) = LetterMatch(c, 0, s, e, 0.0, null, LetterStatus.GOOD)
        val ls = listOf(l('c', 0, 10), l('a', 10, 30), l('t', 30, 50))
        // "a" also took the "t": trimmed back to 10..22, and before that it had taken some of the "c"
        val out = LetterSource.withFocus(ls, 1, 6, 22)
        assertEquals(0, out[0].start); assertEquals(6, out[0].end)
        assertEquals(6, out[1].start); assertEquals(22, out[1].end)
        assertEquals(30, out[2].start); assertEquals(50, out[2].end)
        // pushed to nothing: missing
        val gone = LetterSource.withFocus(ls, 1, 0, 50)
        assertEquals(LetterStatus.MISSING, gone[0].status)
        assertEquals(LetterStatus.MISSING, gone[2].status)
    }

    @Test fun theLetterIsTheOneOfItsCharacterOverlappingMost() {
        fun l(c: Char, s: Int, e: Int) = LetterMatch(c, 0, s, e, 0.0, null, LetterStatus.GOOD)
        val ls = listOf(l('l', 0, 10), l('e', 10, 20), l('l', 20, 30), l('l', 30, 40))
        assertEquals(2, LetterSource.letterAt(ls, "l", LetterSource.Spot(18, 34, true, 0.0)))
        assertEquals(1, LetterSource.letterAt(ls, "x", LetterSource.Spot(9, 21, true, 0.0)))
        assertNull(LetterSource.letterAt(emptyList(), "l", LetterSource.Spot(0, 1, true, 0.0)))
    }

    @Test fun contextStopsAtTheParagraph() {
        val para = listOf(0, 0, 0, 1, 1, 1, 1, 1, 1, 2)
        assertEquals(3..7, LetterSource.around(para.size, 4, 3) { para[it] })
        assertEquals(0..2, LetterSource.around(para.size, 1, 5) { para[it] })
        assertEquals(9..9, LetterSource.around(para.size, 9, 5) { para[it] })
        assertTrue(LetterSource.around(para.size, 12, 5) { para[it] }.isEmpty())
    }

    @Test fun aTrimmedSampleTakesTheOldOnesPlace() {
        val ink = word()
        val lib = LetterLibrary()
        val first = LetterSample("w", Form.CURSIVE, LetterSource.cut(ink, 0, 20)!!, false, "doc-1", word = "wave")
        val old = LetterSample("a", Form.CURSIVE, LetterSource.cut(ink, 20, 70)!!, false, "doc-1", word = "wave")
        lib.add(first); lib.add(old)
        val a = WordAlignment("wa", listOf(LetterMatch('w', 0, 0, 20, 0.0, null, LetterStatus.GOOD), LetterMatch('a', 1, 20, 70, 0.0, null, LetterStatus.GOOD)), emptyList(), 0.0)
        val cut = Aligner.samples(ink, WordAlignment(a.text, LetterSource.withFocus(a.letters, 1, 20, 45), emptyList(), 0.0), Form.CURSIVE, "doc-1",
            acceptWeak = true, confirmed = true, only = 1)
        assertEquals(1, cut.size)
        val fresh = cut.single()
        assertEquals("a", fresh.char)
        assertTrue(fresh.confirmed)
        assertTrue(lib.replace(old, fresh))
        assertEquals(listOf(first, fresh), lib.all())
        assertFalse(lib.replace(old, fresh))   // the old one is gone now
        val spot = LetterSource.locate(fresh.points, ink)!!
        assertEquals(20 to 45, spot.start to spot.end)
    }
}
