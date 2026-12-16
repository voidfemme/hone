package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LibraryAlignTest {

    private fun ink(w: Fake.Word, style: Fake.Style = Fake.Style()) = WordInk.fromStrokes(w.strokes.take(1), Fake.metrics(style))

    // ---------- DTW ----------

    @Test fun dtwBasics() {
        val a = resample(Fake.shapes.getValue('n'), Shape.N)
        assertEquals(0.0, Dtw.distance(a, a), 1e-9)
        val warped = resample(resampleSpacing(Fake.shapes.getValue('n'), 0.01).filterIndexed { i, _ -> i % 3 != 0 || i > 100 }, Shape.N)
        assertTrue(Dtw.distance(a, warped) < 0.05)
        val other = resample(Fake.shapes.getValue('l'), Shape.N)
        assertTrue(Dtw.distance(a, other) > 0.2)
        val path = Dtw.path(a, other)
        assertEquals(0 to 0, path.first()); assertEquals(Shape.N - 1 to Shape.N - 1, path.last())
        for (k in 1 until path.size) assertTrue(path[k].first >= path[k - 1].first && path[k].second >= path[k - 1].second)
    }

    // ---------- library ----------

    @Test fun refusesSyntheticSamples() {
        val lib = LetterLibrary()
        assertFalse(lib.add(LetterSample("a", Form.CURSIVE, listOf(Vec.ZERO, Vec(1.0, 0.0)), true, synthetic = true)))
        assertEquals(0, lib.size)
    }

    @Test fun keepsVariantsApart() {
        val lib = LetterLibrary()
        val r1 = resample(listOf(Vec(0.0, 0.0), Vec(0.3, -1.0), Vec(0.6, -0.8), Vec(0.7, 0.0), Vec(0.9, 0.0)), Shape.N)
        val r2 = resample(listOf(Vec(0.0, 0.0), Vec(0.2, -1.0), Vec(0.25, -0.2), Vec(0.4, -0.9), Vec(0.8, -0.95)), Shape.N)
        repeat(4) { k -> lib.add(LetterSample("r", Form.CURSIVE, r1.map { Vec(it.x * (1 + k * 0.02), it.y) }, true)) }
        repeat(3) { k -> lib.add(LetterSample("r", Form.CURSIVE, r2.map { Vec(it.x, it.y * (1 + k * 0.02)) }, true)) }
        val v = lib.variants("r")
        assertEquals(2, v.size)
        assertEquals(4, v[0].count)
        // the average of the first variant is close to its members, not a blend with the other
        assertTrue(Dtw.distance(v[0].points, r1) < 0.05)
        assertTrue(Dtw.distance(v[0].points, r2) > 0.15)
    }

    @Test fun printAndCursiveAreSeparate() {
        val lib = Fake.library("n")
        lib.add(LetterSample("n", Form.PRINT, resample(Fake.shapes.getValue('l'), Shape.N), true))
        assertEquals(setOf(Form.CURSIVE, Form.PRINT), lib.variants("n").map { it.form }.toSet())
    }

    @Test fun tsvRoundTripIncludingCyrillicAndOddCharacters() {
        val lib = Fake.library("nт")
        lib.add(LetterSample("\t", Form.PRINT, listOf(Vec.ZERO, Vec(1.0, 1.0)), false, "page\\1"))
        val back = LetterLibrary.fromTsv(lib.toTsv())
        assertEquals(lib.size, back.size)
        assertEquals(setOf("n", "т", "\t"), back.chars)
        assertEquals("page\\1", back.samples("\t")[0].source)
        assertTrue(Dtw.distance(lib.variants("т")[0].points, back.variants("т")[0].points) < 1e-3)
    }

    @Test fun dropsOldestBeyondLimit() {
        val lib = LetterLibrary().apply { maxPerChar = 3 }
        repeat(5) { k -> lib.add(LetterSample("a", Form.CURSIVE, listOf(Vec.ZERO, Vec(1.0, k.toDouble())), true, "s$k")) }
        assertEquals(listOf("s2", "s3", "s4"), lib.samples("a").map { it.source })
    }

    @Test fun scriptDetection() {
        assertEquals(Script.CYRILLIC, Script.of("привет"))
        assertEquals(Script.LATIN, Script.of("hello"))
        assertEquals(Script.CYRILLIC, Script.of('ж'))
    }

    // ---------- alignment ----------

    /** Each found boundary is within [tol] x-heights (of path, measured upright) of the truth. */
    private fun assertBoundaries(w: Fake.Word, a: WordAlignment, ink: WordInk, tol: Double) {
        val found = a.letters.filter { it.status != LetterStatus.MISSING }
        assertEquals(w.text.length, found.size)
        for (k in 1 until found.size) {
            val got = ink.norm[minOf(found[k].start, ink.size - 1)].x
            val want = ink.norm[w.letterStarts[k]].x
            assertTrue("letter $k (${w.text[k]}) starts at $got, expected $want", abs(got - want) < tol)
        }
    }

    @Test fun findsLettersWithALibrary() {
        val lib = Fake.library("minuleag")
        for (text in listOf("minimum", "lineman", "gamine", "mill")) {
            if (text.any { it !in "minuleag" }) continue
            val w = Fake.word(text, Fake.Style(jitter = 0.4))
            val ink = ink(w)
            val a = Aligner.align(ink, text, lib)
            assertBoundaries(w, a, ink, 0.2)
            assertTrue("$text mostly good: ${a.letters.map { it.status }}", a.goodFraction > 0.8)
        }
    }

    @Test fun findsLettersFromPriorsAlone() {
        // no samples yet: widths and ascenders/descenders still place letters roughly
        val w = Fake.word("lag", Fake.Style())
        val ink = ink(w)
        val a = Aligner.align(ink, "lag", null)
        assertBoundaries(w, a, ink, 0.35)
        assertTrue(a.letters.all { it.status == LetterStatus.WEAK })   // nothing is GOOD without samples
    }

    @Test fun flagsAMissingLetter() {
        val lib = Fake.library("nail")
        val w = Fake.word("nil")   // "a" left out
        val a = Aligner.align(ink(w), "nail", lib)
        val missing = a.letters.filter { it.status == LetterStatus.MISSING }
        assertEquals(listOf('a'), missing.map { it.char })
        assertEquals(3, a.letters.count { it.status == LetterStatus.GOOD })
    }

    @Test fun flagsAFlubbedLetter() {
        val lib = Fake.library("nail")
        val zigzag = listOf(Vec(0.0, 0.0), Vec(0.2, -1.3), Vec(0.35, 0.2), Vec(0.55, -1.2), Vec(0.7, 0.3), Vec(1.0, 0.0))
        val w = Fake.word("nail", replace = mapOf(1 to zigzag))
        val a = Aligner.align(ink(w), "nail", lib)
        val bad = a.letters.first { it.char == 'a' }
        assertTrue("a should look wrong: $bad", bad.status != LetterStatus.GOOD)
        assertTrue(a.letters.first { it.char == 'n' }.status == LetterStatus.GOOD)
        assertTrue(a.letters.first { it.char == 'l' }.status == LetterStatus.GOOD)
    }

    @Test fun samplesOnlyFromGoodLettersUnlessChecked() {
        val lib = Fake.library("nail")
        val zigzag = listOf(Vec(0.0, 0.0), Vec(0.2, -1.3), Vec(0.35, 0.2), Vec(0.55, -1.2), Vec(0.7, 0.3), Vec(1.0, 0.0))
        val w = Fake.word("nail", replace = mapOf(1 to zigzag))
        val inkW = ink(w)
        val a = Aligner.align(inkW, "nail", lib)
        val learned = Aligner.samples(inkW, a, Form.CURSIVE, "test")
        assertFalse(learned.any { it.char == "a" })
        assertTrue(learned.all { it.points.size == Shape.N && abs(it.points.minOf { p -> p.x }) < 1e-9 })
        assertEquals(4, Aligner.samples(inkW, a, Form.CURSIVE, "test", acceptWeak = true).size)
    }

    // ---------- choosing a reading ----------

    @Test fun picksTheReadingTheInkSupports() {
        val lib = Fake.library("nilmua")
        val w = Fake.word("nil")
        // the recognizer's top guess is wrong
        val c = Reader.choose(ink(w), listOf(Reading("mil", "en", 0), Reading("nil", "en", 1)), lib)
        assertNotNull(c)
        assertEquals("nil", c!!.reading.text)
    }

    @Test fun handsOffWhenNothingFits() {
        val lib = Fake.library("nilmua")
        val scribble = Fake.circle(200.0, 280.0, 18.0)
        val inkS = WordInk.fromStrokes(listOf(scribble), Fake.metrics(Fake.Style()))
        assertNull(Reader.choose(inkS, listOf(Reading("minimum", "en"), Reading("lull", "en")), lib))
    }

    @Test fun choosesRussianWhenTheShapesAreRussian() {
        val lib = Fake.library("mnuiтпи")
        val w = Fake.word("тип")
        val c = Reader.choose(ink(w), listOf(Reading("mun", "en", 0), Reading("тип", "ru", 1)), lib)
        assertEquals("тип", c?.reading?.text)
    }

    @Test fun neighbouringScriptBreaksTies() {
        val w = Fake.word("nun")
        val readings = listOf(Reading("nun", "en", 0), Reading("пип", "ru", 0))
        // no library: both read about equally from priors; context decides
        assertEquals("пип", Reader.choose(ink(w), readings, null, preferScript = Script.CYRILLIC)?.reading?.text)
        assertEquals("nun", Reader.choose(ink(w), readings, null, preferScript = Script.LATIN)?.reading?.text)
    }
}
