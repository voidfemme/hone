package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Looking through what was collected ([Examples]). */
class ExamplesTest {
    private fun of(name: String, vararg from: Pair<String, String>) = Examples.Of(name, from.map { it.first }, from.map { it.second })
    private val words = listOf(of("the", "" to "Index", "" to "Garden"), of("breathe", "" to "Index"), of("then", "" to "Garden"), of("rose", "" to "Garden notes", "" to "Index"), of("The", "" to ""))
    private fun names(all: List<Examples.Of>, q: String) = Examples.find(all, q).map { all[it.at].name }

    @Test fun nothingAskedIsEverythingInItsOrder() {
        assertEquals(words.map { it.name }, names(words, "  ")); assertNull(Examples.find(words, "")[3].which)
    }

    @Test fun theNearestNameComesFirst() = assertEquals(listOf("the", "The", "then", "breathe"), names(words, "the"))

    @Test fun aPageFindsOnlyWhatWasWrittenOnIt() {
        val f = Examples.find(words, "garden"); assertEquals(listOf("the", "then", "rose"), f.map { words[it.at].name })
        assertEquals(listOf(setOf(1), setOf(0), setOf(0)), f.map { it.which }); assertEquals(Examples.By.PAGE, f[0].by)
    }

    @Test fun aLetterIsFoundByItsWords() {
        val letters = listOf(of("a", "garden" to "Index", "apple" to "Garden"), of("g", "garden" to "Index"), of("z", "zoo" to "Index"))
        val f = Examples.find(letters, "gard"); assertEquals(listOf("a", "g"), f.map { letters[it.at].name })
        assertEquals("by its word, and not by its page as well", setOf(0), f[0].which)
        assertEquals("one letter is only that letter", listOf("g"), names(letters, "G"))
        assertEquals(emptyList<String>(), names(letters, "qq"))
    }

    @Test fun aWordInALineIsLookedUpWithoutItsMarks() {
        assertEquals(listOf("The", "the"), Examples.wordsLike(listOf("the", "then", "The"), "“The,"))
        assertEquals(emptyList<String>(), Examples.wordsLike(listOf("the"), "..."))
        assertEquals("a sign that is a word of its own", listOf("→"), Examples.wordsLike(listOf("the", "→"), "→"))
        assertEquals(listOf("t", "e", ","), Examples.lettersIn(listOf(",", "e", "t"), "tehet,"))
    }
}
