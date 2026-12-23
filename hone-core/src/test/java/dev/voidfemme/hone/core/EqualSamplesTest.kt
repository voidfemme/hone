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

    /** A word read before its dots, then again with them: one sample each, with the dots. */
    @Test fun lateMarksCompleteWhatWasLearned() {
        val dot = listOf(Vec(0.1, -1.5), Vec(0.12, -1.5))
        val lib = LetterLibrary(); lib.add(LetterSample("i", Form.CURSIVE, shape(), confirmed = false, source = "doc-1", word = "in"))
        lib.add(LetterSample("i", Form.CURSIVE, shape().map { Vec(it.x, it.y + 0.003) }, confirmed = false, source = "doc-1", marks = listOf(dot), word = "in"))
        assertEquals(listOf(1), lib.samples("i").map { it.marks.size }); assertEquals(1, lib.variants("i").single().marks.size)
        lib.add(LetterSample("i", Form.CURSIVE, shape().map { Vec(it.x, it.y * 1.1) }, confirmed = false, source = "doc-1", marks = listOf(dot), word = "in"))
        assertEquals("another i is another sample", 2, lib.samples("i").size)
        val words = WordLibrary(); words.add(WordSample("in", listOf(shape()), "doc-1")); words.add(WordSample("in", listOf(shape(), dot), "doc-1"))
        assertEquals(listOf(2), words.samples("in").map { it.strokes.size })
        words.add(WordSample("in", listOf(shape().map { Vec(it.x * 1.2, it.y) }, dot), "doc-1")); assertEquals(2, words.samples("in").size)
    }
}
