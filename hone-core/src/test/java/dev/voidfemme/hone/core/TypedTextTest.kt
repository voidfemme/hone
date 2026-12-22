package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedTextTest {
    /** Each letter a box one x-height tall and 0.5 wide. */
    private val glyphs = Synth.GlyphSource { _ ->
        Synth.Glyph(listOf(listOf(Vec(0.05, 0.0), Vec(0.05, -1.0), Vec(0.45, -1.0), Vec(0.45, 0.0))), 0.5)
    }
    private val src = { _: String -> glyphs as Synth.GlyphSource }

    private fun docOf(text: String): Doc {
        val words = Typing.words(text, LetterLibrary(), null, 20.0, 0.3, 0, 1f, 100.0, { null },
            mapOf(Tags.FONT to "sans"), glyphs = glyphs, fontOnly = true).words
        return Doc.empty("t").insert(Where.End, words)
    }
    private fun texts(d: Doc) = d.words.map { it.text!!.text!! }

    @Test fun typefaceWordsStandUpright() {
        val w = docOf("ab").words.single()
        assertEquals(0.0, w.metrics.slant, 0.0)
        assertEquals(w.main[0].points[0].x, w.main[0].points[1].x, 0.001f)
    }

    @Test fun typesAndDeletesOneCharacter() {
        val d = docOf("ct")
        val id = d.words.single().id
        val (typed, spot) = TypedText.type(d, TypedText.Spot(id, 1), 'a', src)!!
        assertEquals(listOf("cat"), texts(typed))
        assertEquals(2, spot.index)
        val (back, at) = TypedText.delete(typed, spot, true, src)!!
        assertEquals(listOf("ct"), texts(back))
        assertEquals(1, at!!.index)
    }

    @Test fun spaceSplitsAndBackspaceJoins() {
        val d = docOf("catdog")
        val (split, spot) = TypedText.space(d, TypedText.Spot(d.words.single().id, 3), src)
        assertEquals(listOf("cat", "dog"), texts(split))
        assertEquals(0, spot.index)
        val (joined, at) = TypedText.delete(split, spot, true, src)!!
        assertEquals(listOf("catdog"), texts(joined))
        assertEquals(3, at!!.index)
    }

    @Test fun spaceAtTheEndStartsAWord() {
        val d = docOf("a")
        val (same, spaced) = TypedText.space(d, TypedText.Spot(d.words.single().id, 1), src)
        assertTrue(spaced.spaced)
        val (two, spot) = TypedText.type(same, spaced, 'b', src)!!
        assertEquals(listOf("a", "b"), texts(two))
        // taking the new word's only letter leaves the space, then the space goes
        val (one, before) = TypedText.delete(two, spot, true, src)!!
        assertEquals(listOf("a"), texts(one))
        assertTrue(before!!.spaced)
        assertEquals(false, TypedText.delete(one, before, true, src)!!.second!!.spaced)
    }

    @Test fun oldLeanedWordsAreSetAfresh() {
        val d = docOf("ab")
        val w = d.words.single()
        val old = d.copy(paragraphs = listOf(Paragraph(listOf(w.copy(
            main = w.main.map { s -> dev.voidfemme.ink.InkStroke(s.points, s.color, s.width, s.id, s.tags - TypedText.FACE) })))))
        val fresh = TypedText.refresh(old, src)
        assertTrue(fresh.words.single().main.all { it.tags[TypedText.FACE] == TypedText.FACE_NOW })
        assertTrue(TypedText.refresh(fresh, src) === fresh)
    }
}
