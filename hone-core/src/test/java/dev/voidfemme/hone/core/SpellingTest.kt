package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpellingTest {

    private fun vocab(vararg words: String) = Vocabulary().apply { for (w in words) add(w, null, 3.0) }

    @Test fun yourMisreadingsAreCloserThanOtherWords() {
        assertTrue(Spelling.distance("common", "ammon") < Spelling.distance("cannon", "ammon"))
        assertTrue(Spelling.distance("wrapping", "urapping") <= 0.5)
        assertTrue(Spelling.distance("whole", "iale") <= 1.0)
        assertTrue(Spelling.distance("numbers", "rumbers") <= 0.5)
    }

    @Test fun guessesComeFromYourVocabularyWithTheReadingsShape() {
        val v = vocab("common", "color", "wrapping", "the")
        val g = Spelling.guesses(listOf(Reading("Ammon.", "en-US", 0)), v)
        assertEquals("Common.", g.first().text)
        assertEquals(2, g.first().rank)
        assertTrue(Spelling.guesses(listOf(Reading("urapping", "en-US", 0)), v).any { it.text == "wrapping" })
    }

    @Test fun noGuessesWhenItReadAWordYouUseOrAShortOne() {
        val v = vocab("common", "the", "then")
        assertTrue(Spelling.guesses(listOf(Reading("the", "en-US", 0), Reading("ammon", "en-US", 1)), v).isEmpty())
        assertTrue(Spelling.guesses(listOf(Reading("te", "en-US", 0)), v).isEmpty())
        assertTrue(Spelling.guesses(listOf(Reading("аммон", "ru", 0)), v).isEmpty())
    }

    @Test fun aGuessReplacesOnlyOnAClearWinAndIsOfferedOnACloseCall() {
        val a = WordAlignment("x", emptyList(), emptyList(), 0.0)
        val ink = WordInk.from(WordGroup(Fake.word("hill").strokes, emptyList()), LineMetrics(Line(0.0, 0.0), 40.0, 0.0, true))
        fun s(t: String, score: Double) = Reader.Scored(Reading(t, "en-US", 0), a, score, ink)
        // clearly better ink: replaced
        assertEquals("common", Spelling.pick(listOf(s("ammon", 1.5), s("common", 1.2)), setOf("common"))!!.reading.text)
        // about as good: kept, unsure, offered
        val close = Spelling.pick(listOf(s("ammon", 1.5), s("common", 1.49)), setOf("common"))!!
        assertEquals("ammon", close.reading.text)
        assertEquals(false, close.sure)
        assertEquals("common", close.suggestion?.text)
        // worse ink that only the vocabulary favours: left alone
        val v = vocab("list")
        val worse = Spelling.pick(listOf(s("bit", 1.5), s("list", 1.7)), setOf("list"), ReadContext(vocabulary = v))!!
        assertEquals("bit", worse.reading.text)
        assertEquals(null, worse.suggestion)
    }
}
