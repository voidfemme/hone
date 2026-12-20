package dev.voidfemme.hone.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Does the Fourier profile or the writing rhythm carry anything useful on real writing?
 * Leave-one-out nearest neighbour on your confirmed words (which word is this?), against
 * whole-word shape matching and chance; and how rhythm varies across documents and
 * between joined-up and lifted writing. Skipped unless HONE_REPLAY is set.
 */
class AnalysisReplayTest {
    private fun core(t: String) = t.filter { it.isLetterOrDigit() }.lowercase()

    @Test fun replay() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue(!dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val out = StringBuilder()
        class W(val doc: String, val text: String, val strokes: List<List<Vec>>, val spectrum: Spectrum?, val body: Array<DoubleArray>?,
                val rhythm: Rhythm?, val lifts: Int, val letters: Int, val seconds: Double)
        val all = File(dir, "words.tsv").readLines().filter { it.isNotBlank() }.mapNotNull { l ->
            val f = l.split('\t')
            if (f[9] != "1") return@mapNotNull null
            val text = core(f[10]); if (text.isEmpty()) return@mapNotNull null
            val main = InkCodec.decode(f[2])
            val metrics = LineMetrics(Line(f[4].toDouble(), f[5].toDouble()), f[6].toDouble(), f[7].toDouble(), f[8] == "1")
            val ink = WordInk.from(WordGroup(main, emptyList()), metrics)
            val strokes = WordMatch.strokesOf(ink)
            val motion = Motion.of(main.map { it.points })
            val secs = main.flatMap { it.points }.let { p -> if (p.isEmpty()) 0.0 else (p.maxOf { it.timeMs } - p.minOf { it.timeMs }) / 1000.0 }
            W(f[0], text, strokes, Spectrum.ofStrokes(strokes), WordMatch.body(strokes)?.let { Dtw.prepare(it) },
                motion?.let { Rhythm.at(it) }, main.size - 1, text.length, secs)
        }
        out.append("confirmed words: ${all.size}\n")

        // which word is it? among words written at least 6 times
        val common = all.groupBy { it.text }.filterValues { it.size >= 6 }.keys
        val pool = all.filter { it.text in common }
        val chance = pool.groupingBy { it.text }.eachCount().values.let { c -> c.sumOf { it.toDouble() * it } / (pool.size.toDouble() * pool.size) }
        fun loo(name: String, d: (W, W) -> Double?) {
            var right = 0; var n = 0
            for (a in pool) {
                val best = pool.filter { it !== a && it.doc != a.doc }.mapNotNull { b -> d(a, b)?.let { b to it } }.minByOrNull { it.second } ?: continue
                n++; if (best.first.text == a.text) right++
            }
            out.append("  %-28s %d/%d right (%.0f%%)\n".format(name, right, n, 100.0 * right / maxOf(1, n)))
        }
        out.append("which word? ${pool.size} writings of ${common.size} words (${common.sorted().joinToString(" ")}); chance %.0f%%\n".format(100 * chance))
        loo("Fourier profile") { a, b -> if (a.spectrum != null && b.spectrum != null) Spectrum.distance(a.spectrum, b.spectrum) else null }
        loo("whole-word shape (DTW)") { a, b -> if (a.body != null && b.body != null) Dtw.distance(a.body, b.body) else null }
        loo("rhythm (Hz, strength)") { a, b -> if (a.rhythm != null && b.rhythm != null) kotlin.math.abs(a.rhythm.frequencyHz - b.rhythm.frequencyHz) + kotlin.math.abs(a.rhythm.strength - b.rhythm.strength) else null }
        loo("letters/second") { a, b -> if (a.seconds > 0 && b.seconds > 0) kotlin.math.abs(a.letters / a.seconds - b.letters / b.seconds) else null }

        // rhythm across documents, and joined-up vs lifted writing
        out.append("\nrhythm by document (median Hz, median strength, words, letters/s):\n")
        fun med(v: List<Double>) = v.sorted().let { if (it.isEmpty()) Double.NaN else it[it.size / 2] }
        for ((doc, ws) in all.groupBy { it.doc }.toSortedMap()) {
            val r = ws.mapNotNull { it.rhythm }
            out.append("  %s  %.1f Hz  %.2f  n=%d  %.1f l/s\n".format(doc, med(r.map { it.frequencyHz }), med(r.map { it.strength }), r.size,
                med(ws.filter { it.seconds > 0 }.map { it.letters / it.seconds })))
        }
        val long = all.filter { it.letters >= 4 && it.rhythm != null }
        val joined = long.filter { it.lifts == 0 }; val lifted = long.filter { it.lifts.toDouble() / it.letters >= 0.5 }
        out.append("\nwords of 4+ letters: joined in one stroke n=${joined.size} median %.1f Hz strength %.2f; lifted every other letter or more n=${lifted.size} median %.1f Hz strength %.2f\n".format(
            med(joined.map { it.rhythm!!.frequencyHz }), med(joined.map { it.rhythm!!.strength }), med(lifted.map { it.rhythm!!.frequencyHz }), med(lifted.map { it.rhythm!!.strength })))
        // Hz against letters per second: does the rhythm track letters?
        val pairs = long.filter { it.seconds > 0 }.map { it.rhythm!!.frequencyHz to it.letters / it.seconds }
        if (pairs.size > 3) {
            val mx = pairs.map { it.first }.average(); val my = pairs.map { it.second }.average()
            val cov = pairs.sumOf { (it.first - mx) * (it.second - my) }
            val r = cov / kotlin.math.sqrt(pairs.sumOf { (it.first - mx).let { d -> d * d } } * pairs.sumOf { (it.second - my).let { d -> d * d } })
            out.append("rhythm Hz vs letters per second: correlation %.2f over %d words (median ratio %.2f strokes-cycles per letter)\n".format(r, pairs.size, med(pairs.map { it.first / it.second })))
        }
        File(dir, "analysis-report.txt").writeText(out.toString())
        println(out)
    }
}
