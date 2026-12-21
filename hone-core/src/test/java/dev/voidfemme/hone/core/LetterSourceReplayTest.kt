package dev.voidfemme.hone.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * On your own letters and documents: how many document samples [LetterSource] finds the
 * word for, exactly (the very ink), roughly (closest stretch of a word that says the
 * same), or not at all. Needs HONE_REPLAY (words.tsv from replay-tools/export.py and
 * library.tsv); skipped otherwise.
 */
class LetterSourceReplayTest {
    @Test fun findsWhereYourLettersCameFrom() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue("HONE_REPLAY not set", !dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val lib = LetterLibrary.fromTsv(File(dir, "library.tsv").readText())
        class W(val doc: String, val text: String, val inks: List<WordInk>)
        val words = File(dir, "words.tsv").readLines().filter { it.isNotBlank() }.mapNotNull { l ->
            val f = l.split('\t')
            val main = InkCodec.decode(f[2]).filter { it.points.isNotEmpty() }
            if (main.isEmpty()) return@mapNotNull null
            val minor = if (f[3].isEmpty()) emptyList() else InkCodec.decode(f[3]).filter { it.points.isNotEmpty() }
            val m = LineMetrics(Line(f[4].toDouble(), f[5].toDouble()), f[6].toDouble(), f[7].toDouble(), f[8] == "1")
            val g = WordGroup(main, minor)
            W(f[0], f[10], listOf(WordInk.from(g, m), WordInk.withSymbols(g, m)).distinctBy { it.size })
        }.groupBy { it.doc }
        var exact = 0; var rough = 0; var roughOther = 0; var aligned = 0; var none = 0; var noWord = 0; var noDoc = 0
        val t0 = System.nanoTime()
        val docSamples = lib.all().filter { it.source.startsWith("doc-") }
        for (s in docSamples) {
            val ws = words[s.source]
            if (ws == null) { noDoc++; continue }
            if (s.word.isEmpty()) noWord++
            val same = ws.filter { it.text == s.word }
            val others = ws - same.toSet()
            when {
                (same + others).any { w -> w.inks.any { LetterSource.locate(s.points, it, loose = 0.0)?.exact == true } } -> exact++
                same.any { w -> w.inks.any { LetterSource.locate(s.points, it) != null } } -> rough++
                others.any { w -> w.inks.any { LetterSource.locate(s.points, it, loose = 0.12) != null } } -> roughOther++
                same.any { w -> Aligner.align(w.inks[0], w.text, lib).letters.any { it.char.toString() == s.char && it.status != LetterStatus.MISSING } } -> aligned++
                else -> none++
            }
        }
        val ms = (System.nanoTime() - t0) / 1e6
        val report = "document samples ${docSamples.size}: exact $exact, closest stretch $rough, closest in another word $roughOther, " +
            "read again $aligned, not found $none " +
            "(no word kept $noWord, document gone $noDoc); %.1f ms each".format(ms / maxOf(1, docSamples.size))
        println(report)
        File(System.getenv("HONE_REPLAY_OUT") ?: File(dir, "letter-source-report.txt").path).writeText(report + "\n")
    }

    /**
     * Samples-page letters: each accepted line (corpus-ink.tsv, from the samples corpus) is
     * shared out and aligned again as the app does, and each prompt sample that knows its
     * word looked for in it.
     */
    @Test fun findsSamplesPageLetters() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue("HONE_REPLAY not set", !dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val f = File(dir, "corpus-ink.tsv")
        assumeTrue("no corpus-ink.tsv", f.isFile)
        val lib = LetterLibrary.fromTsv(File(dir, "library.tsv").readText())
        val lines = f.readLines().filter { it.isNotBlank() }.map { l ->
            val (text, ink) = l.split('\t')
            text to ink.split('|').map { st ->
                val (id, pts) = st.split(':', limit = 2)
                dev.voidfemme.ink.InkStroke(pts.split(';').map { p -> val v = p.split(','); dev.voidfemme.ink.InkPoint(v[0].toFloat(), v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), v[5].toDouble().toLong()) }, 0, 1f, id.toLong())
            }
        }
        val parts = lines.flatMap { (text, strokes) -> PromptLine.align(strokes, text, lib).orEmpty() }
        val prompt = lib.all().filter { it.source == "prompt" && it.word.isNotEmpty() && parts.any { p -> p.second.text == it.word } }
        val found = prompt.count { s -> parts.filter { it.second.text == s.word }.any { LetterSource.locate(s.points, it.first, loose = 0.0)?.exact == true } }
        val close = prompt.count { s -> parts.filter { it.second.text == s.word }.any { LetterSource.locate(s.points, it.first) != null } }
        val report = "Samples-page letters whose line is in the corpus: ${prompt.size}, found exactly: $found, exactly or closest stretch: $close"
        println(report)
        File(dir, "letter-source-prompt.txt").writeText(report + "\n")
    }
}
