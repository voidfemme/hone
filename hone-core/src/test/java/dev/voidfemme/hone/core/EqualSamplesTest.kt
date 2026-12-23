package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Samples are told apart by which they are, not by what they look like: taking one away leaves its double. */
class EqualSamplesTest {
    private fun shape() = (0..8).map { Vec(it / 8.0, -(it % 3) / 3.0) }

    @Test fun oneOfTwoEqualLettersGoesAlone() {
        val lib = LetterLibrary(); val a = LetterSample("m", Form.CURSIVE, shape(), confirmed = true); val b = LetterSample("m", Form.CURSIVE, shape(), confirmed = true)
        assertEquals(a, b); lib.add(a); lib.add(b)
        lib.remove { it === a }
        assertEquals(1, lib.samples("m").size)
    }

    @Test fun oneOfTwoEqualWordsGoesAlone() {
        val lib = WordLibrary(); val a = WordSample("mm", listOf(shape())); val b = WordSample("mm", listOf(shape()))
        assertEquals(a, b); lib.add(a); lib.add(b); val had = lib.samples("mm")
        lib.remove { it === had[0] }
        assertEquals(had.size - 1, lib.samples("mm").size); assertEquals(2, had.size)
    }
}
