package dev.voidfemme.hone.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SamplesThemeTest {
    private fun loop(seed: Int, dx: Double = 0.0): List<Vec> {
        val r = java.util.Random(seed.toLong())
        return (0 until 30).map { i ->
            val t = i / 29.0 * 2 * Math.PI
            Vec(dx + 0.5 + 0.5 * Math.cos(t) + 0.01 * r.nextGaussian(), -0.5 + 0.5 * Math.sin(t) + 0.01 * r.nextGaussian())
        }
    }

    @Test fun dictionaryIgnoresCaseAndPunctuationAndTakesCustomEntries() {
        val d = WordDictionary(listOf("the", "Common"))
        assertTrue(d.accepts("The"))
        assertTrue(d.accepts("“common,”"))
        assertFalse(d.accepts("ammon"))
        assertFalse(d.accepts("..."))
        d.addCustom("Hone")
        assertTrue(d.accepts("hone."))
        assertTrue(d.isCustom("HONE"))
        assertEquals(listOf("hone"), d.customEntries)
        d.removeCustom("hone")
        assertFalse(d.accepts("hone"))
        assertEquals(listOf("a", "b"), WordDictionary.lines("# c\na\n\n b \n"))
    }

    @Test fun pickIsWeightedByHowOftenEachFormIsWritten() {
        val a = Template("a", Form.CURSIVE, loop(1), 90)
        val b = Template("a", Form.CURSIVE, loop(2, 5.0), 10)
        val r = Random(7)
        val n = (0 until 1000).count { Synth.pick(listOf(a, b), r) === a }
        assertTrue("got $n", n in 840..960)
        assertSame(a, Synth.pick(listOf(a), r))
    }

    @Test fun variedStaysCloseButIsNotIdentical() {
        val t = Template("a", Form.CURSIVE, loop(1), 5)
        val v = Synth.varied(t, Random(3))
        assertEquals(t.points.size, v.points.size)
        assertNotEquals(t.points, v.points)
        val worst = t.points.indices.maxOf { t.points[it].dist(v.points[it]) }
        assertTrue("moved $worst", worst < 0.15)
    }

    @Test fun randomWordSampleIsARealWritingNotTheAverage() {
        val w = WordLibrary()
        val strokes = { dx: Double -> listOf(loop(1, dx)) }
        for (k in 0 until 4) w.add(WordSample("the", strokes(k * 0.1), "t"))
        val picked = (0 until 20).map { w.randomSample("the", Random(it))!! }.toSet()
        assertTrue(picked.size > 1)
        assertTrue(picked.all { s -> w.samples("the").any { it === s } })
        assertNull(w.randomSample("the", Random(1), minSamples = 5))
        assertNull(w.randomSample("nope", Random(1)))
    }

    @Test fun relabelMovesSamplesToAnotherLetterAndRebuildRecomputes() {
        val lib = LetterLibrary()
        val ss = (0 until 3).map { LetterSample("o", Form.CURSIVE, loop(it), confirmed = false) }
        ss.forEach { lib.add(it) }
        lib.variants("o")
        val v = lib.version
        assertEquals(2, lib.relabel(listOf(ss[0], ss[1]), "a"))
        assertEquals(1, lib.samples("o").size)
        assertEquals(2, lib.samples("a").size)
        assertTrue(lib.samples("a").all { it.confirmed })
        assertEquals(0, lib.relabel(listOf(ss[2]), "o"))   // already there
        assertTrue(lib.version > v)
        assertTrue(lib.rebuild() >= 2)

        val w = WordLibrary()
        w.add(WordSample("teh", listOf(loop(1)), "x"))
        assertEquals(1, w.relabel(w.samples("teh"), "the"))
        assertTrue(w.samples("teh").isEmpty())
        assertEquals(1, w.samples("the").size)
    }

    @Test fun typedWithVariationUsesAnyOfYourFormsAndStillBuildsTheWord() {
        val lib = Fake.library("nu", copies = 4)
        val plain = Synth.typed("nu", lib).paths
        val varied = Synth.typed("nu", lib, null, Random(5)).paths
        assertNotNull(plain); assertNotNull(varied)
        assertEquals(plain!!.size, varied!!.size)
    }
}
