package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpellCheckTest {
    private val empty = Vocabulary()

    @Test fun theWordListFixesAMisreadWordYouNeverUsed() {
        val d = WordDictionary(listOf("common", "wrapping"))
        assertTrue(Spelling.guesses(listOf(Reading("ammon", "en-US", 0)), empty).isEmpty())
        assertEquals("common", Spelling.guesses(listOf(Reading("ammon", "en-US", 0)), empty, dictionary = d).first().text)
    }

    @Test fun wordsYouAddAreGuessedToo() {
        val d = WordDictionary(listOf("common"), listOf("Hornsby"))
        val g = Spelling.guesses(listOf(Reading("homsby", "en-US", 0)), empty, dictionary = d)
        assertEquals("hornsby", g.first().text.lowercase())
    }

    @Test fun aWordInTheListIsLeftAlone() {
        val d = WordDictionary(listOf("common"))
        assertTrue(Spelling.guesses(listOf(Reading("common", "en-US", 0)), empty, dictionary = d).isEmpty())
    }
}
