package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {

    private fun sampleOf(text: String, seed: Int, jitter: Double = 0.5): WordSample {
        val st = Fake.Style(seed = seed, jitter = jitter)
        val w = Fake.word(text, st)
        return WordLibrary.sample(WordInk.fromStrokes(w.strokes.take(1), Fake.metrics(st)), text, "t$seed")
    }

    @Test fun averagesWholeWords() {
        val lib = WordLibrary()
        assertNull(lib.template("mill"))
        lib.add(sampleOf("mill", 1))
        assertNull("one sample isn't an average", lib.template("mill"))
        lib.add(sampleOf("mill", 2)); lib.add(sampleOf("mill", 3))
        val t = lib.template("mill")
        assertNotNull(t)
        assertEquals(3, t!!.count)
        assertEquals(1, t.strokes.size)
        // close to a clean rendering of the same word
        val clean = sampleOf("mill", 9, jitter = 0.0)
        val d = Dtw.distance(t.strokes[0], clean.strokes[0])
        assertTrue("distance $d", d < 0.05)
    }

    @Test fun differentPenLiftsAreNotBlended() {
        val lib = WordLibrary()
        repeat(3) { lib.add(sampleOf("nun", it)) }
        val split = sampleOf("nun", 7).let { s ->
            val p = s.strokes[0]
            s.copy(strokes = listOf(p.subList(0, p.size / 2), p.subList(p.size / 2, p.size)))
        }
        lib.add(split)
        assertEquals(1, lib.template("nun")!!.strokes.size)
        assertEquals(3, lib.template("nun")!!.count)
    }

    @Test fun refusesSyntheticAndRoundTrips() {
        val lib = WordLibrary()
        assertFalse(lib.add(sampleOf("mill", 1).copy(synthetic = true)))
        lib.add(sampleOf("тип", 1)); lib.add(sampleOf("тип", 2))
        val back = WordLibrary.fromTsv(lib.toTsv())
        assertEquals(2, back.size)
        assertEquals(setOf("тип"), back.words)
        val d = Dtw.distance(lib.template("тип")!!.strokes[0], back.template("тип")!!.strokes[0])
        assertTrue("round trip drift $d", d < 0.01)
    }

    @Test fun rebuildPrefersTheWholeWord() {
        val letters = Fake.library("mil")
        val words = WordLibrary().apply { add(sampleOf("mill", 1)); add(sampleOf("mill", 2)) }
        val viaWord = Synth.word("mill", letters, words)!!
        val t = words.template("mill")!!.strokes
        val minX = t.flatten().minOf { it.x }
        assertEquals(t.map { p -> p.map { Vec(it.x - minX, it.y) } }, viaWord)
        // unknown words still come from letters
        assertNotNull(Synth.word("lil", letters, words))
    }
}

class WordMarksTest {
    @Test fun wordSamplesKeepDotsInPlace() {
        val st = Fake.Style()
        val w = Fake.word("nil", st)
        val ink = WordInk.fromStrokes(w.strokes.take(1), Fake.metrics(st))
        val s = WordLibrary.sample(ink, "nil", "t", minor = w.strokes.drop(1))
        assertEquals(2, s.strokes.size)
        val dot = s.strokes[1]
        assertTrue("dot above the x-height: ${dot[0]}", dot[0].y < -1.4 && dot[0].y > -1.8)
        // round trip through normalize/toPage
        val p = w.strokes[1].points[0].vec()
        assertTrue(ink.toPage(ink.normalize(p)).dist(p) < 0.5)
    }
}
