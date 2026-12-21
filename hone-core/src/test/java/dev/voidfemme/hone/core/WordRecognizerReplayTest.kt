package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Which of your words is this ink? Each recognizer against your confirmed words, the
 * word's own document left out of what it's compared with. Needs HONE_REPLAY (see
 * [ReplayTest]); skipped without it. Writes the numbers to HONE_REPLAY_OUT or
 * recognizers-report.txt in that folder. Also checks every registered recognizer
 * against a small made-up library, so it runs without your data.
 */
class WordRecognizerReplayTest {
    private fun core(t: String) = t.filter { it.isLetterOrDigit() }.lowercase()

    /** A made-up writing of a word: a path whose direction pattern depends on the letters. */
    private fun fake(text: String, jitter: Double): List<List<Vec>> {
        val pts = ArrayList<Vec>()
        var x = 0.0; var y = 0.0
        pts.add(Vec(x, y))
        for ((i, c) in text.withIndex()) for (k in 0 until 6) {
            val a = (c.code * 0.7 + k * (1.1 + (c.code % 5) * 0.3) + i) + jitter * Math.sin(k + i + c.code.toDouble())
            x += 0.2 * Math.cos(a) + 0.12; y += 0.2 * Math.sin(a)
            pts.add(Vec(x, y))
        }
        return listOf(pts)
    }

    @Test fun everyRecognizerWorksOnAMadeUpLibrary() {
        val lib = WordLibrary()
        val words = listOf("the", "and", "stone", "river", "hello")
        for (w in words) for (j in 0 until 4) lib.add(WordSample(w, fake(w, 0.05 * j), "d$j"))
        for (name in WordRecognizers.names) {
            val r = WordRecognizers.create(name, lib)
            assertEquals(name, r.name)
            for (w in words) {
                assertEquals("$name has $w", true, r.has(w))
                val ink = inkOf(fake(w, 0.03))
                val best = r.nearest(ink, 1, within = 10.0)
                assertEquals("$name reads $w", w, best.firstOrNull()?.first)
                assertNotNull(r.distance(ink, w))
            }
            assertEquals(null, r.distance(inkOf(fake("the", 0.0)), "zzz"))
        }
    }

    private fun inkOf(strokes: List<List<Vec>>): WordInk {
        val pts = strokes.flatten()
        val starts = BooleanArray(pts.size)
        var i = 0
        for (s in strokes) { starts[i] = true; i += s.size }
        return WordInk(pts, starts, pts, LineMetrics(Line(0.0, 0.0), 1.0, 0.0, true))
    }

    @Test fun replay() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue(!dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val wordLib = WordLibrary.fromTsv(File(dir, "words-lib.tsv").readText())
        class W(val doc: String, val text: String, val ink: WordInk)
        val all = File(dir, "words.tsv").readLines().filter { it.isNotBlank() }.mapNotNull { l ->
            val f = l.split('\t')
            if (f[9] != "1" || core(f[10]).isEmpty()) return@mapNotNull null
            val g = WordGroup(InkCodec.decode(f[2]), if (f[3].isEmpty()) emptyList() else InkCodec.decode(f[3]))
            W(f[0], f[10], WordInk.from(g, LineMetrics(Line(f[4].toDouble(), f[5].toDouble()), f[6].toDouble(), f[7].toDouble(), f[8] == "1")))
        }
        val out = StringBuilder()
        for (name in WordRecognizers.names) {
            val byDoc = HashMap<String, WordRecognizer>()
            var n = 0; var top1 = 0; var top5 = 0; var nanos = 0L
            for (w in all) {
                val r = byDoc.getOrPut(w.doc) { WordRecognizers.create(name, wordLib) { it.source != w.doc } }
                // only words the library knows from other documents can be asked for
                if (!r.has(w.text) && !r.has(w.text.lowercase())) continue
                n++
                r.nearest(w.ink, 5, within = 1e9)   // first call prepares the samples; the timing is of the second
                val t0 = System.nanoTime()
                val ranked = r.nearest(w.ink, 5, within = 1e9)
                nanos += System.nanoTime() - t0
                val got = ranked.map { core(it.first) }
                if (got.firstOrNull() == core(w.text)) top1++
                if (core(w.text) in got) top5++
            }
            out.append("%-10s %d words: top-1 %.1f%%  top-5 %.1f%%  %.1f ms a word\n".format(name, n, 100.0 * top1 / maxOf(1, n), 100.0 * top5 / maxOf(1, n), nanos / 1e6 / maxOf(1, n)))
        }
        File(System.getenv("HONE_REPLAY_OUT") ?: File(dir, "recognizers-report.txt").path).writeText(out.toString())
        println(out)
    }
}
