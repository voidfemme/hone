package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class LibraryRebuildTest {

    /** A loop-ish letter path, varied by [seed]. */
    private fun path(seed: Int): List<Vec> {
        val r = java.util.Random(seed.toLong())
        val wob = 0.08 * r.nextGaussian()
        val tall = 1.0 + 0.6 * (seed % 3)
        return (0 until 40).map { i ->
            val t = i / 39.0 * 2 * Math.PI
            Vec(0.5 + 0.5 * cos(t) + wob * sin(3 * t) + 0.01 * r.nextGaussian(), -0.5 * tall + 0.5 * tall * sin(t) + 0.01 * r.nextGaussian())
        }
    }

    private fun sig(ts: List<Template>) = ts.map { t -> listOf(t.char, t.form, t.count, t.spread, t.points) }

    @Test fun learningOneSampleAtATimeGivesTheSameAveragesAsStartingFresh() {
        val lib = LetterLibrary()
        lib.maxPerChar = 12
        var n = 0
        repeat(20) { k ->
            lib.add(LetterSample("a", if (k % 5 == 4) Form.PRINT else Form.CURSIVE, path(n++), confirmed = false))
            lib.variants("a")   // built after every sample, as reading does
        }
        lib.remove { it.points == lib.samples("a")[3].points }
        lib.variants("a")
        val fresh = LetterLibrary().also { f -> f.maxPerChar = 12; lib.all().forEach { f.add(it) } }
        assertEquals(sig(fresh.variants("a")), sig(lib.variants("a")))
    }

    @Test fun mergingSamplesLeavesOneCheckedAverage() {
        val lib = LetterLibrary()
        val ss = (0 until 4).map { LetterSample("a", Form.CURSIVE, path(it), confirmed = false, word = listOf("cat", "bat", "cat", "hat")[it]) }
        ss.forEach { lib.add(it) }
        val m = lib.merge(ss.take(3))!!
        assertEquals(2, lib.samples("a").size)
        assertEquals(true, m.confirmed)
        assertEquals("cat, bat", m.word)
        // only one letter at a time, and only samples still in the library
        assertEquals(null, lib.merge(ss.take(2)))
    }

    @Test fun eachFormKnowsItsSamples() {
        val lib = LetterLibrary()
        repeat(6) { lib.add(LetterSample("a", Form.CURSIVE, path(it), confirmed = false)) }
        val ts = lib.variants("a")
        assertEquals(lib.samples("a").size, ts.sumOf { lib.samplesOf(it).size })
        ts.forEach { assertEquals(it.count, lib.samplesOf(it).size) }
    }
}
