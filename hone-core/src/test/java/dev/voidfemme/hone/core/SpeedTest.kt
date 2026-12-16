package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The faster reading code has to give exactly the answers the plain code gives. */
class SpeedTest {

    private fun wobbly(rnd: Random, n: Int) = (0 until n).map { Vec(it * 0.05 + rnd.nextDouble() * 0.1, kotlin.math.sin(it * 0.3) + rnd.nextDouble() * 0.2) }

    @Test fun twoRowDtwEqualsTheFullTable() {
        val rnd = Random(5)
        repeat(200) {
            val a = wobbly(rnd, 5 + rnd.nextInt(40))
            val b = wobbly(rnd, 5 + rnd.nextInt(40))
            // the path walk uses the full table; its end cost is the reference
            val full = Dtw.path(a, b).let { _ -> Dtw.distance(a, b) }
            assertEquals(full, Dtw.distance(Dtw.prepare(a), Dtw.prepare(b)), 0.0)
        }
    }

    @Test fun givingUpEarlyOnlyDropsLosers() {
        val rnd = Random(9)
        repeat(200) {
            val a = Dtw.prepare(wobbly(rnd, 32))
            val b = Dtw.prepare(wobbly(rnd, 32))
            val d = Dtw.distance(a, b)
            assertEquals(d, Dtw.distance(a, b, abandonAbove = d * 1.0001 + 1e-12), 0.0)
            assertEquals(Double.POSITIVE_INFINITY, Dtw.distance(a, b, abandonAbove = d * 0.5), 0.0)
        }
    }

    @Test fun sharedScoresChooseExactlyAsBefore() {
        val lib = Fake.library("helpguymna", copies = 4)
        for ((i, t) in listOf("help", "gully", "hymn", "plum", "huge").withIndex()) {
            val w = Fake.word(t, Fake.Style(seed = i, jitter = 1.0))
            val layout = Layout.analyze(w.strokes)
            val line = layout.lines.single()
            val ink = WordInk.from(line.words.maxBy { it.main.size }, line.metrics)
            val readings = listOf(t, t.reversed(), t + "s", t.drop(1), "gum").mapIndexed { k, r -> Reading(r, "en-US", k) }
            // the plain way: every reading aligned on its own
            val plain = readings.map { Aligner.align(ink, it.text, lib) }
            val shared = AlignCache(ink, lib, AlignParams())
            val fast = readings.map { Aligner.align(ink, it.text, lib, cache = shared) }
            for ((a, b) in plain.zip(fast)) assertEquals(a, b)
            // and reading picks what aligning each one plainly (with reading's settings) would
            val read = readings.map { Aligner.align(ink, it.text, lib, Reader.READ) }
            val choice = Reader.choose(ink, readings, lib, maxScore = 99.0)
            val best = readings.zip(read).filter { (_, a) -> a.missingCount * 2 <= a.letterCount }
                .minByOrNull { (r, a) -> a.normalizedCost + Reader.lengthCost(r.text, ink) + 0.05 * r.rank }
            assertEquals(best?.first?.text, choice?.reading?.text)
        }
    }

    @Test fun aCacheIsNotReusedOnceTheLibraryChanges() {
        val lib = Fake.library("helpguymna", copies = 3)
        val w = Fake.word("help", Fake.Style(seed = 3))
        val line = Layout.analyze(w.strokes).lines.single()
        val ink = WordInk.from(line.words.single(), line.metrics)
        val cache = AlignCache(ink, lib, AlignParams())
        assertTrue(cache.fits(ink, lib, AlignParams()))
        lib.add(lib.samples("h").first().copy(source = "again"))
        assertFalse(cache.fits(ink, lib, AlignParams()))
        assertFalse(cache.fits(ink, lib, AlignParams(missPenalty = 9.0)))
        // and align quietly uses a fresh one, so results match a cold run
        assertEquals(Aligner.align(ink, "help", lib), Aligner.align(ink, "help", lib, cache = cache))
    }
}

class SaveFormatTest {
    @Test fun numbersWriteLikeFormat() {
        val rnd = Random(2)
        val values = listOf(0.0, -0.0, 0.00004, -0.00004, 0.00005, -0.00006, 1.0, -1.23456, 12.99995, 0.1, 3.14159265) +
            (0 until 2000).map { (rnd.nextDouble() - 0.5) * 6 }
        for (v in values) {
            val sb = StringBuilder(); LetterLibrary.appendNum(sb, v)
            assertEquals("for $v", String.format(java.util.Locale.ROOT, "%.4f", v).toDouble(), sb.toString().toDouble(), 1.01e-4)
            assertTrue(sb.toString().matches(Regex("-?\\d+\\.\\d{4}")))
        }
    }

    @Test fun librariesRoundTripThroughTheFastFormat() {
        val lib = Fake.library("helpguymn", copies = 2)
        val back = LetterLibrary.fromTsv(lib.toTsv())
        assertEquals(lib.size, back.size)
        for ((a, b) in lib.all().zip(back.all())) for ((p, q) in a.points.zip(b.points)) {
            assertEquals(p.x, q.x, 1e-4); assertEquals(p.y, q.y, 1e-4)
        }
        assertEquals(lib.toTsv(), back.toTsv())
    }
}
