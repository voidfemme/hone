package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedFontTest {
    private val square = Synth.GlyphSource { c ->
        if (c == '?') null else Synth.Glyph(listOf(listOf(Vec(0.0, 0.0), Vec(0.6, 0.0), Vec(0.6, -1.0), Vec(0.0, -1.0), Vec(0.0, 0.0))), 0.8)
    }

    private fun words(text: String, glyphs: Synth.GlyphSource?, fontOnly: Boolean) =
        Typing.words(text, LetterLibrary(), null, 20.0, 0.0, 0xff000000.toInt(), 3f, 0.0, { null }, glyphs = glyphs, fontOnly = fontOnly)

    @Test fun lettersNeverWrittenCanComeFromAFont() {
        // nothing written yet: without a font it's missing letters, with one it types
        assertEquals(setOf('a', 'b'), words("ab", null, false).missing)
        val r = words("ab ba", square, false)
        assertTrue(r.missing.isEmpty())
        assertEquals(listOf("ab", "ba"), r.words.map { it.text!!.text })
        assertTrue(r.words.all { it.isMade() })
    }

    @Test fun aTypefaceSetsWholeWordsAsInk() {
        val r = words("abc", square, true)
        assertEquals(1, r.words.size)
        // one outline per letter, side by side
        assertEquals(3, r.words[0].main.size)
        assertTrue(r.words[0].main.all { it.tags[Tags.TYPED] == "1" })
        val xs = r.words[0].main.map { st -> st.points.minOf { it.x } }
        assertTrue(xs[0] < xs[1] && xs[1] < xs[2])
    }

    @Test fun aCharacterWithNoGlyphIsReportedNotDropped() {
        assertEquals(setOf('?'), words("a?", square, true).missing)
    }
}
