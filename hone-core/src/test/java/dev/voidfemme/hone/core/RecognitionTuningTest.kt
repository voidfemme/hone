package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Misreads, whole-word matching, the word list's plain forms, and sharing a sample line out over its words. */
class RecognitionTuningTest {

    // ---------------- misreads ----------------

    @Test fun aCorrectionIsOfferedNextTimeWithTheReadingsShape() {
        val m = Misreads()
        assertTrue(m.add("d", "I"))
        assertTrue(m.add("te", "the"))
        val r = m.readings(listOf(Reading("d.", "en-US", 0), Reading("я", "ru", 0)))
        assertEquals(listOf("I."), r.map { it.text })
        assertEquals("The", m.readings(listOf(Reading("Te", "en-US", 0))).single().text)
        // not offered for a reading far down the list
        assertTrue(m.readings(listOf(Reading("d", "en-US", 3))).isEmpty())
    }

    @Test fun nothingIsLearnedFromNoChangeSeveralWordsOrListNumbers() {
        val m = Misreads()
        assertFalse(m.add("the", "The"))
        assertFalse(m.add("to the", "tothe"))
        assertNull(Misreads.learnFrom("t.", emptyList(), "22."))
        assertNull(Misreads.learnFrom("?", emptyList(), "the"))
        assertEquals("te" to "the", Misreads.learnFrom("te", emptyList(), "the"))
        // without a first reading, the recognizer's own first guess in the same script
        assertEquals("t" to "the", Misreads.learnFrom(null, listOf(Reading("т", "ru", 0), Reading("t", "en-US", 0)), "the"))
    }

    @Test fun misreadsSurviveSaving() {
        val m = Misreads().apply { add("d", "I"); add("d", "I"); add("o", "to") }
        val back = Misreads.fromTsv(m.toTsv())
        assertEquals(2.0, back.count("d", "I"), 1e-9)
        assertEquals(listOf("to"), back.meant("o").map { it.first })
    }

    // ---------------- whole-word matching ----------------

    private val metrics = LineMetrics(Line(0.0, 300.0), 40.0, Math.toRadians(15.0), true)
    private fun ink(text: String, seed: Int) = WordInk.from(WordGroup(Fake.word(text, Fake.Style(seed = seed, jitter = 1.5)).strokes, emptyList()), metrics)

    @Test fun aWordLooksLikeYourOwnWritingsOfIt() {
        val lib = WordLibrary()
        for (seed in 1..4) for (t in listOf("he", "man", "hill")) lib.add(WordLibrary.sample(ink(t, seed), t, "test"))
        val index = WordMatch.Index(lib)
        val probe = ink("he", 99)
        val near = index.nearest(probe, within = 1.0)
        assertEquals("he", near.first().first)
        val dHe = index.distance(probe, "he")!!
        val dHill = index.distance(probe, "hill")!!
        assertTrue("he $dHe vs hill $dHill", dHe < dHill)
        // "He" is looked up as your "he"; a word with too few samples isn't matched
        assertNotNull(index.distance(probe, "He"))
        assertNull(index.distance(probe, "fox"))
    }

    @Test fun theIndexKeepsUpWithTheLibrary() {
        val lib = WordLibrary()
        val index = WordMatch.Index(lib)
        for (seed in 1..2) lib.add(WordLibrary.sample(ink("man", seed), "man", "test"))
        assertFalse(index.has("man"))
        lib.add(WordLibrary.sample(ink("man", 3), "man", "test"))
        assertTrue(index.has("man"))
        lib.remove { it.text == "man" }
        assertFalse(index.has("man"))
    }

    @Test fun aWordYouWriteScoresByItsShapeToo() {
        val lib = WordLibrary()
        for (seed in 1..4) lib.add(WordLibrary.sample(ink("hill", seed), "hill", "test"))
        val probe = ink("hill", 42)
        val readings = listOf(Reading("hil", "en-US", 0), Reading("hill", "en-US", 1))
        val without = Reader.score(probe, readings, null).associate { it.reading.text to it.score }
        val with = Reader.score(probe, readings, null, words = WordMatch.Index(lib)).associate { it.reading.text to it.score }
        assertTrue(with.getValue("hill") <= without.getValue("hill"))
        assertEquals(without.getValue("hil"), with.getValue("hil"), 1e-9)
    }

    // ---------------- the word list ----------------

    @Test fun plainFormsCount() {
        val d = WordDictionary(listOf("guess", "jump", "number", "does", "stop", "happy", "make"))
        for (w in listOf("guessing", "jumps", "numbered", "doesnt", "doesn't", "stopped", "happily", "making", "Guess.")) assertTrue(w, d.accepts(w))
        for (w in listOf("ammon", "rumbers", "gues")) assertFalse(w, d.accepts(w))
    }

    // ---------------- sample lines ----------------

    @Test fun aSymbolIsNeverSqueezedIntoALettersTail() {
        // "hen." with no period written: the period is missing, not the last two points of the e
        val w = Fake.word("hen")
        val ink = WordInk.from(WordGroup(w.strokes, emptyList()), metrics)
        val a = Aligner.align(ink, "hen.", null)
        val dot = a.letters.first { it.char == '.' }
        assertEquals(LetterStatus.MISSING, dot.status)
        assertEquals(0, a.letters.count { it.char != '.' && it.status == LetterStatus.MISSING })
    }

    private fun bar(x0: Double, x1: Double, y: Double, t: Long) = dev.voidfemme.ink.InkStroke(
        (0..10).map { k -> dev.voidfemme.ink.InkPoint((x0 + (x1 - x0) * k / 10).toFloat(), y.toFloat(), 0.5f, 0f, 0f, t + k * 8L) }, 0, 4f)

    @Test fun theBarsOfAnEqualsSignStayTogether() {
        val man = Fake.word("man", Fake.Style(originX = 100.0))
        val hen = Fake.word("hen", Fake.Style(originX = 400.0))
        val groups = listOf(WordGroup(man.strokes, emptyList()), WordGroup(listOf(bar(260.0, 300.0, 280.0, 5000)), emptyList()),
            WordGroup(listOf(bar(262.0, 300.0, 265.0, 5200)), emptyList()), WordGroup(hen.strokes, emptyList()))
        val out = PromptWords.assign(groups, metrics, listOf("man", "=", "hen"))!!
        assertEquals(listOf(1, 2, 1), out.map { it.main.size })
    }

    @Test fun aQuoteInsideAWordsExtentDoesntPushTheWordApart() {
        // a closing quote, then a colon written apart: both go with the word, not the next one
        val word = Fake.word("hen", Fake.Style(originX = 100.0))
        val right = word.strokes.flatMap { it.points }.maxOf { it.x }.toDouble()
        val openQuote = bar(102.0, 104.0, 230.0, 100)
        val closeQuote = bar(right + 8, right + 10, 230.0, 6000)
        val colon = bar(right + 26, right + 27, 290.0, 6200)
        val next = Fake.word("man", Fake.Style(originX = right + 90))
        val groups = listOf(WordGroup(listOf(openQuote), emptyList()), WordGroup(word.strokes, emptyList()),
            WordGroup(listOf(closeQuote), emptyList()), WordGroup(listOf(colon), emptyList()), WordGroup(next.strokes, emptyList()))
        val out = PromptWords.assign(groups, metrics, listOf("\"hen\":", "man"))!!
        assertEquals(listOf(4, 1), out.map { it.main.size })
    }
}
