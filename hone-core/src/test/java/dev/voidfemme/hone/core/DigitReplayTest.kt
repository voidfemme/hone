package dev.voidfemme.hone.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Replays the Samples page's check on your accepted lines (corpus.tsv, as for
 * [SamplesReplayTest]) and reports every digit: where it landed, whether it starts and
 * ends at pen lifts, how sure. Made for two-stroke 4s (a line plus a small L). Skipped
 * unless HONE_REPLAY is set; HONE_DIGITS picks the digits (default: all).
 */
class DigitReplayTest {
    @Test fun replay() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue(!dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val f = File(dir, "corpus.tsv")
        assumeTrue(f.isFile)
        val digits = System.getenv("HONE_DIGITS")?.takeIf { it.isNotEmpty() } ?: "0123456789"
        val lib = LetterLibrary.fromTsv(File(dir, "library.tsv").readText())
        val out = StringBuilder()
        var total = 0; var whole = 0; var good = 0
        for (line in f.readLines().filter { it.isNotBlank() }) {
            val (text, packed) = line.split('\t')
            if (text.none { it in digits }) continue
            val parts = PromptLine.align(InkCodec.decode(packed), text, lib) ?: continue
            for ((ink, a) in parts) for (l in a.letters) {
                if (l.char !in digits) continue
                total++
                val lifts = l.end > l.start && (l.start == 0 || ink.strokeStart[l.start]) && (l.end >= ink.size || ink.strokeStart[l.end])
                if (lifts) whole++
                if (l.status == LetterStatus.GOOD) good++
                val strokes = 1 + ink.breaks(l.start, l.end).size
                out.append("${l.char} in [${a.text}] of \"$text\": ${l.start}-${l.end} strokes=$strokes ${l.status}${if (lifts) "" else "  <-- not at pen lifts"}\n")
            }
        }
        out.insert(0, "digits: $total, starting and ending at pen lifts: $whole, GOOD: $good\n")
        File(System.getenv("HONE_REPLAY_OUT") ?: File(dir, "digits-report.txt").path).writeText(out.toString())
        println(out)
    }
}
