package dev.voidfemme.hone.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Replays the Samples page's check on lines you accepted (corpus.tsv: text, packed ink),
 * the way [PromptLine.align] shares the ink out over the prompt's words, and reports
 * each word's letters. Skipped unless HONE_REPLAY is set.
 */
class SamplesReplayTest {
    @Test fun replay() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue(!dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val f = File(dir, "corpus.tsv")
        assumeTrue(f.isFile)
        val lib = LetterLibrary.fromTsv(File(dir, "library.tsv").readText())
        val out = StringBuilder()
        var glitches = 0
        for (line in f.readLines().filter { it.isNotBlank() }) {
            val (text, packed) = line.split('\t')
            val strokes = InkCodec.decode(packed)
            val parts = PromptLine.align(strokes, text, lib) ?: run { out.append("$text: no ink\n"); null } ?: continue
            out.append("== $text\n")
            if (System.getenv("HONE_DEBUG") != null) {
                val layout = Layout.analyze(strokes.map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TEXT)) })
                val xh = layout.lines.first().metrics.xHeight
                for (l in layout.lines) for (w in l.words) out.append("   group x %.1f..%.1f main=%d minor=%s\n".format(w.box.minX / xh, w.box.maxX / xh, w.main.size,
                    w.minor.map { m -> "%.1f".format(m.points.sumOf { it.x.toDouble() } / m.points.size / xh) }))
                for (u in layout.unsure) out.append("   unsure x %.1f\n".format(u.points.sumOf { it.x.toDouble() } / u.points.size / xh))
                out.append("   lines=${layout.lines.size} xh=%.1f\n".format(xh))
                val toks = PromptWords.tokens(text)
                PromptWords.assign(layout.lines.flatMap { it.words }, layout.lines.first().metrics, toks, out)?.forEachIndexed { k, g ->
                    out.append("   token ${toks[k]} <- x %.1f..%.1f main=%s\n".format(g.box.minX / xh, g.box.maxX / xh, g.main.map { s -> "%.1f-%.1f/%d".format(s.points.minOf { it.x } / xh, s.points.maxOf { it.x } / xh, s.points.size) }))
                }
            }
            for ((ink, a) in parts) {
                out.append("  [${a.text}] strokes=${ink.strokes.size} marks=${ink.marks?.size ?: 0} points=${ink.size}\n")
                for (l in a.letters) {
                    val n = l.end - l.start
                    val bad = l.status == LetterStatus.MISSING || (n < 4 && !l.char.isWhitespace())
                    if (bad) glitches++
                    out.append("    ${l.char} ${l.start}-${l.end} ($n) ${l.status}${if (bad) "  <-- glitch" else ""}\n")
                }
            }
        }
        out.insert(0, "letters with no or almost no ink: $glitches\n")
        File(System.getenv("HONE_REPLAY_OUT") ?: File(dir, "samples-report.txt").path).let { File("$it.samples.txt") }.writeText(out.toString())
        println(out)
    }
}
