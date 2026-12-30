package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

class AnalysisCacheTest {
    private fun tmp() = File(System.getProperty("java.io.tmpdir"), "hone-cache-test-" + System.nanoTime()).apply { mkdirs(); deleteOnExit() }

    private object Bytes : AnalysisCache.Codec<ByteArray> {
        override fun write(v: ByteArray, out: DataOutputStream) { out.writeInt(v.size); out.write(v) }
        override fun read(inp: DataInputStream) = ByteArray(inp.readInt()).also { inp.readFully(it) }
    }

    private fun key(i: Int) = AnalysisCache.Hasher("t", 1).int(i).key()

    @Test fun keptOnDiskAcrossRuns() {
        val d = tmp()
        var computed = 0
        val a = AnalysisCache(d)
        assertEquals(3, a.get(key(1), CachedAnalysis.IntCodec) { computed++; 3 })
        assertEquals(3, a.get(key(1), CachedAnalysis.IntCodec) { computed++; 4 })
        assertEquals(1, computed)
        val b = AnalysisCache(d)   // a new run
        assertEquals(3, b.get(key(1), CachedAnalysis.IntCodec) { computed++; 5 })
        assertEquals(1, computed)
        assertEquals(1L, b.diskHits)
    }

    @Test fun memoryStaysUnderItsCap() {
        val c = AnalysisCache(null, ramBytes = 50_000, diskBytes = 0)
        for (i in 0 until 100) c.get(key(i), Bytes) { ByteArray(4000) }
        assertTrue(c.ramUsedBytes <= 50_000)
        assertTrue(c.ramEntries in 1..10)
        // the newest are the ones kept
        var again = 0
        c.get(key(99), Bytes) { again++; ByteArray(4000) }
        assertEquals(0, again)
        c.get(key(0), Bytes) { again++; ByteArray(4000) }
        assertEquals(1, again)
        c.ramBytes = 0
        assertEquals(0, c.ramEntries)
    }

    @Test fun storageStaysUnderItsCap() {
        val d = tmp()
        val c = AnalysisCache(d, ramBytes = 0, diskBytes = 100_000)
        for (i in 0 until 100) c.get(key(i), Bytes) { ByteArray(5000) }
        assertTrue(d.listFiles()!!.sumOf { it.length() } <= 100_000)
        assertTrue(c.diskUsedBytes <= 100_000)
    }

    @Test fun theFirstEntryIsCountedOnce() {
        val d = tmp(); val c = AnalysisCache(d, ramBytes = 0, diskBytes = 100_000)
        c.get(key(0), Bytes) { ByteArray(5000) }; val one = c.diskUsedBytes
        c.get(key(1), Bytes) { ByteArray(5000) }
        assertTrue(one > 0); assertEquals(2 * one, c.diskUsedBytes)
        assertEquals("the same as when it is counted afresh", 2 * one, AnalysisCache(d, ramBytes = 0, diskBytes = 100_000).diskUsedBytes)
    }

    @Test fun damagedEntryIsWorkedOutAgain() {
        val d = tmp()
        AnalysisCache(d).get(key(7), CachedAnalysis.IntCodec) { 42 }
        File(d, key(7)).writeBytes(byteArrayOf(1, 2, 3))
        var computed = 0
        assertEquals(42, AnalysisCache(d).get(key(7), CachedAnalysis.IntCodec) { computed++; 42 })
        assertEquals(1, computed)
        assertEquals(42, AnalysisCache(d).get(key(7), CachedAnalysis.IntCodec) { computed++; 0 })
        assertEquals(1, computed)
    }

    @Test fun offMeansAlwaysWorkedOut() {
        val c = AnalysisCache(tmp()).also { it.enabled = false }
        var computed = 0
        repeat(3) { c.get(key(1), CachedAnalysis.IntCodec) { computed++; 1 } }
        assertEquals(3, computed)
        assertFalse(c.has(key(1)))
    }

    @Test fun keysSeeEveryBit() {
        val a = AnalysisCache.Hasher("k", 1).double(0.1 + 0.2).key()
        val b = AnalysisCache.Hasher("k", 1).double(0.3).key()
        val c = AnalysisCache.Hasher("k", 2).double(0.3).key()
        assertTrue(a != b && b != c)
        assertTrue(a.startsWith("k-") && a.length == 34)
    }

    // ---- results the same with and without the cache ----

    private fun letter(seed: Int, char: String, wobble: Double): LetterSample {
        val r = kotlin.random.Random(seed)
        val pts = (0 until 32).map { i -> val a = i / 31.0 * 6.0; Vec(0.5 + 0.4 * cos(a) + r.nextDouble() * wobble, -0.5 + 0.4 * sin(a) + r.nextDouble() * wobble) }
        return LetterSample(char, if (seed % 5 == 0) Form.PRINT else Form.CURSIVE, pts, confirmed = true, marks = if (seed % 3 == 0) listOf(listOf(Vec(0.5, -1.2), Vec(0.51, -1.2))) else emptyList())
    }

    @Test fun letterFormsSameWithCache() {
        val d = tmp()
        fun fill(l: LetterLibrary) { for (i in 0 until 40) l.add(letter(i, if (i % 2 == 0) "a" else "o", if (i % 7 == 0) 0.3 else 0.05)) }
        val plain = LetterLibrary().also { fill(it) }
        val kept = LetterLibrary().also { it.store = AnalysisCache(d); fill(it) }
        val fresh = LetterLibrary().also { it.store = AnalysisCache(d); fill(it) }
        for (c in listOf("a", "o")) {
            val want = plain.variants(c)
            assertEquals(want, kept.variants(c))
            assertEquals(want, fresh.variants(c))
            for ((t, u) in want.zip(fresh.variants(c))) {
                assertEquals(plain.samplesOf(t).map { s -> plain.samples(c).indexOf(s) }, fresh.samplesOf(u).map { s -> fresh.samples(c).indexOf(s) })
            }
        }
        // a new sample is a new key: worked out, and the same as without the cache
        plain.add(letter(99, "a", 0.05)); fresh.add(letter(99, "a", 0.05))
        assertEquals(plain.variants("a"), fresh.variants("a"))
        assertTrue(plain.shapesSignature("a").contentEquals(fresh.shapesSignature("a")))
    }

    @Test fun wordAveragesSameWithCache() {
        val d = tmp()
        fun fill(l: WordLibrary) {
            for (i in 0 until 6) l.add(WordSample("to", listOf((0 until 20).map { Vec(it * 0.1, -0.5 + 0.3 * sin(it * 0.7 + i * 0.05)) }, listOf(Vec(0.2, -1.0), Vec(0.6, -1.05)))))
        }
        val plain = WordLibrary().also { fill(it) }
        val kept = WordLibrary().also { it.store = AnalysisCache(d, ramBytes = 0); fill(it) }
        assertEquals(plain.template("to"), kept.template("to"))
        assertEquals(plain.template("to"), WordLibrary().also { it.store = AnalysisCache(d, ramBytes = 0); fill(it) }.template("to"))
        assertEquals(plain.template("to", minSamples = 7), kept.template("to", minSamples = 7))
        assertEquals(null, kept.template("missing"))
        plain.remove { it === plain.samples("to").first() }; kept.remove { it === kept.samples("to").first() }
        assertEquals(plain.template("to"), kept.template("to"))
    }

    @Test fun rhythmReusedOnlyWhereUnchanged() {
        // a long spiral written in 30 strokes; the track after each must match working it all out
        val strokes = (0 until 30).map { k ->
            (0 until 60).map { i -> val t = k * 400L + i * 5L; InkPoint((100 + 30 * cos(t / 60.0) + t * 0.05).toFloat(), (200 + 20 * sin(t / 45.0)).toFloat(), 1f, 0f, 0f, t) }
        }
        var prev: Rhythm.Track? = null
        for (n in 1..strokes.size) {
            val m = Motion.of(strokes.take(n)) ?: continue
            val t = Rhythm.track(m, 0.6, 0.1, prev)
            assertEquals(Rhythm.track(m), t.list)
            prev = t
        }
    }

    @Test fun searchIndexRoundTrips() {
        val rows = listOf(SearchIndexFile.Row("doc-1", 123L, "A\ttitle\\n", "tag one", "line\nline two\r\\"), SearchIndexFile.Row("doc-2", 0L, "", "", ""))
        val back = SearchIndexFile.decode(SearchIndexFile.encode(rows))
        assertEquals(rows.map { listOf(it.id, it.stamp, it.title, it.tags, it.text) }, back.map { listOf(it.id, it.stamp, it.title, it.tags, it.text) })
        assertEquals(0, SearchIndexFile.decode("something else\n").size)
    }
}
