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

    /** [n] examples of [c], each [w] wide, so that a letter can be told by its width. */
    private fun LetterLibrary.learn(c: String, n: Int, w: Double) = apply { repeat(n) { add(LetterSample(c, Form.CURSIVE, path(it, w), confirmed = true)) } }
    private fun width(paths: List<List<Vec>>) = paths.flatten().let { ps -> ps.maxOf { it.x } - ps.minOf { it.x } }
    private fun drawn(text: String, lib: LetterLibrary) = Typing.words(text, lib, null, 30.0, 0.0, 0, 3f, 0.0, { null })

    @Test fun aCapitalWithTooFewExamplesIsDrawnInLowercase() {
        for (n in 0 until Synth.CAPITAL_MIN) {
            val lib = LetterLibrary().learn("a", 4, 0.6).learn("n", 4, 0.6).learn("A", n, 2.0)
            val r = drawn("An", lib)
            assertTrue(r.missing.isEmpty())
            assertEquals("An", r.words.single().text?.text)   // it still says what was typed
            assertEquals(width(Synth.typed("an", lib).paths!!), width(Synth.typed("An", lib).paths!!), 1e-9)
        }
    }

    @Test fun aCapitalWithEnoughExamplesIsDrawnAsItself() {
        val lib = LetterLibrary().learn("a", 4, 0.6).learn("n", 4, 0.6).learn("A", Synth.CAPITAL_MIN, 2.0)
        assertTrue(width(Synth.typed("An", lib).paths!!) > width(Synth.typed("an", lib).paths!!) + 1.0)
    }

    @Test fun aLowercaseStandInComesBeforeATypeface() {
        val lib = LetterLibrary().learn("i", 4, 0.3)
        val asked = ArrayList<Char>()
        val font = Synth.GlyphSource { c -> asked.add(c); Synth.Glyph(listOf(listOf(Vec(0.0, 0.0), Vec(5.0, -1.5))), 5.2) }
        val i = Synth.typed("I", lib, glyphs = font).paths!!
        assertTrue(asked.isEmpty())
        assertEquals(2, i.size)   // an i, with its dot
        // neither case written: the typeface's capital, as before
        Synth.typed("Q", lib, glyphs = font)
        assertEquals(listOf('Q'), asked)
    }

    @Test fun aRareCapitalIsKeptWhenThereIsNoLowercaseToStandIn() {
        val lib = LetterLibrary().learn("A", 1, 2.0)
        assertEquals(2.0, width(Synth.typed("A", lib).paths!!), 0.05)
        assertEquals(setOf('B'), drawn("B", lib).missing)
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
