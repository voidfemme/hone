package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingTest {

    /** A letter-ish path from the baseline up to x-height and back. */
    private fun path(seed: Int, w: Double = 0.6) = (0 until 30).map { i ->
        val t = i / 29.0
        Vec(w * t, -kotlin.math.sin(t * Math.PI) * (1.0 + 0.01 * ((seed * 7 + i) % 5)))
    }

    private fun library(vararg chars: String): LetterLibrary {
        val lib = LetterLibrary()
        for (c in chars) repeat(4) { lib.add(LetterSample(c, Form.CURSIVE, path(it), confirmed = true)) }
        return lib
    }

    @Test fun lookAlikesShareFormsButKeepTheirOwnSamples() {
        val lib = library("c")
        assertTrue(lib.shapes("с").isEmpty())   // Cyrillic es: nothing yet
        lib.link("c", "с")
        assertEquals(lib.variants("c").size, lib.shapes("с").size)
        assertTrue(lib.shapes("с").all { it.char == "с" })
        assertTrue(lib.samples("с").isEmpty())
        assertEquals(listOf("c" to "с"), lib.lookAlikePairs())
        val back = LetterLibrary().apply { loadLookAlikes(lib.lookAlikesTsv()) }
        assertEquals(setOf("с"), back.lookAlikes("c"))
        lib.unlink("с", "c")
        assertTrue(lib.shapes("с").isEmpty())
    }

    @Test fun typedWordsAreMadeReadAndNeverLearned() {
        val lib = library("a", "n", "d")
        val r = Typing.words("and an", lib, null, 30.0, 0.2, 0xff000000.toInt(), 3f, -1e6, { "en-US" })
        assertTrue(r.missing.isEmpty())
        assertEquals(listOf("and", "an"), r.words.map { it.text?.text })
        assertTrue(r.words.all { it.text!!.confirmed && it.isMade() })
        assertTrue(r.words.flatMap { it.main }.all { it.tags[Tags.TYPED] == "1" && it.isSynthetic() })
        // the second word sits after the first
        assertTrue(r.words[1].group.box.minX > r.words[0].group.box.maxX)
        // a synthetic sample is refused, so the library can't learn from itself
        assertFalse(lib.add(LetterSample("a", Form.CURSIVE, path(9), confirmed = true, synthetic = true)))
    }

    @Test fun unknownLettersAreListedDigitsAndPunctuationComePlain() {
        val lib = library("a", "n")
        val r = Typing.words("an zebra", lib, null, 30.0, 0.0, 0, 3f, 0.0, { null })
        assertTrue(r.words.isEmpty())
        assertEquals(setOf('z', 'e', 'b', 'r'), r.missing)
        val num = Typing.words("12. 3: an!", lib, null, 30.0, 0.0, 0, 3f, 0.0, { null })
        assertEquals(listOf("12.", "3:", "an!"), num.words.map { it.text?.text })
        for (d in "0123456789.,:;-!?") assertNotNull("$d", Synth.plainGlyph(d.toString()))
    }

    @Test fun listMarkersFollowOn() {
        assertEquals("4.", Lists.following(Lists.marker("3.")!!))
        assertEquals("(4)", Lists.following(Lists.marker("(3)")!!))
        assertEquals("c)", Lists.following(Lists.marker("b)")!!))
        assertEquals("B.", Lists.following(Lists.marker("A.")!!))
        assertEquals("-", Lists.following(Lists.marker("-")!!))
        assertEquals("10.", Lists.following(Lists.marker("9.")!!))
    }
}
