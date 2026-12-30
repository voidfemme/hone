package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiTest {
    /** An arrow in one stroke, turned [deg] from pointing right, [size] long, its corner at ([x], [y]). */
    private fun arrow(deg: Double, size: Double = 60.0, x: Double = 0.0, y: Double = 0.0, wobble: Double = 0.0): List<InkStroke> {
        val a = Math.toRadians(deg)
        val pts = listOf(Vec(0.0, 0.0), Vec(0.5, wobble), Vec(1.0, 0.0), Vec(0.72, -0.2), Vec(1.0, 0.0), Vec(0.7, 0.22 + wobble))
            .map { Vec(x + size * (it.x * kotlin.math.cos(a) - it.y * kotlin.math.sin(a)), y + size * (it.x * kotlin.math.sin(a) + it.y * kotlin.math.cos(a))) }
        return listOf(InkStroke(resampleSpacing(pts, 1.5).mapIndexed { i, p -> InkPoint(p.x.toFloat(), p.y.toFloat(), 0.5f, 0f, 0f, i * 8L) }, 0, 3f))
    }
    private fun mine() = WordLibrary().apply { add(Emoji.sample(arrow(90.0), "⬇️", 25.0, "d")!!); add(Emoji.sample(arrow(0.0), "➡️", 25.0, "d")!!); add(Emoji.sample(arrow(45.0), "↘️", 25.0, "d")!!) }

    @Test fun whatIsAnEmoji() {
        for (t in listOf("⬇️", "⬇", "↘️", "😀", "👩‍🚀", "👍🏽", "🇳🇱", "1️⃣", "❤️", "☀️", "⭐")) assertTrue(t, Emoji.isEmoji(t))
        for (t in listOf("", "a", "1", "to", "-", "→", "°", "…", "😀😀", "ok👍", "я")) assertFalse(t, Emoji.isEmoji(t))
    }

    @Test fun nothingIsAnEmojiUntilItIsDefined() {
        assertNull(Emoji.Index(WordLibrary()).read(arrow(90.0)))
        assertNull(Emoji.known("⬇️", WordLibrary()))
        assertTrue(Synth.typed("⬇️", LetterLibrary(), WordLibrary()).missing.isNotEmpty())
    }

    @Test fun aDefinedOneIsReadAtAnySizeAndPlace() {
        val ix = Emoji.Index(mine())
        assertEquals("⬇️", ix.read(arrow(94.0, 38.0, 500.0, 900.0, 0.02))?.first)
        assertEquals("➡️", ix.read(arrow(-4.0, 90.0, 20.0, 80.0, -0.02))?.first)
        assertEquals("↘️", ix.read(arrow(48.0, 50.0))?.first)
        assertNull("an arrow the other way isn't defined", ix.read(arrow(-90.0)))
        for (w in listOf("minimum", "nail", "gamine", "l", "e", "y")) assertNull(w, ix.read(Fake.word(w).strokes))
    }

    @Test fun typingItDrawsYours() {
        val lib = mine()
        val made = Synth.typed("⬇", LetterLibrary(), lib)   // without the colour sign it is the same one
        assertEquals(lib.samples("⬇️").single().strokes, made.paths)
        assertNotNull(Synth.word("⬇️", LetterLibrary(), lib))
    }

    @Test fun keptAsLargeAsDrawnAndOnTheLine() {
        val tall = Box.of(Emoji.sample(arrow(90.0, 50.0), "⬇️", 25.0, "")!!.strokes.flatten())!!
        assertEquals(2.0, tall.height, 0.05); assertEquals(0.0, tall.maxY, 0.01)
        val flat = Box.of(Emoji.sample(arrow(0.0, 50.0), "➡️", 25.0, "")!!.strokes.flatten())!!
        assertEquals(-0.5, flat.centerY, 0.05)
    }

    @Test fun theSameInkIsKnownAgain() {
        val kept = mine().samples("⬇️").single()
        assertTrue(Emoji.same(kept, Emoji.sample(arrow(90.0), "⬇️", 31.0, "d")!!))
        assertFalse(Emoji.same(kept, Emoji.sample(arrow(97.0, wobble = 0.05), "⬇️", 25.0, "d")!!))
    }

    @Test fun itSurvivesTheFile() {
        val back = WordLibrary.fromTsv(mine().toTsv())
        assertEquals(setOf("⬇️", "➡️", "↘️"), back.words)
        assertEquals("⬇️", Emoji.Index(back).read(arrow(92.0))?.first)
    }
}
