package dev.voidfemme.hone.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Replays reading on real documents, offline. Needs a folder (env HONE_REPLAY) with
 * words.tsv (one word per line: doc, id, ink, minor, baseline a, b, xHeight, slant,
 * confident, confirmed, text, recognizer alts, paragraph, first, last, firstRead) and
 * the app's library.tsv, words.tsv (as words-lib.tsv) and vocab.tsv. The recognizer
 * isn't run: its stored guesses for each word stand in for it, so this measures how
 * Hone chooses between them. Skipped when HONE_REPLAY isn't set.
 *
 * Writes a report to HONE_REPLAY_OUT (default: the folder's report.txt).
 */
class ReplayTest {

    class Row(
        val doc: String, val id: Long, val main: List<dev.voidfemme.ink.InkStroke>, val minor: List<dev.voidfemme.ink.InkStroke>,
        val metrics: LineMetrics, val confirmed: Boolean, val text: String, val alts: List<Reading>,
        val para: Int, val first: Boolean, val last: Boolean, val firstRead: String,
    )

    private fun load(dir: File): List<Row> = File(dir, "words.tsv").readLines().filter { it.isNotBlank() }.map { l ->
        val f = l.split('\t')
        val alts = if (f[11].isEmpty()) emptyList() else f[11].split('\u001e').map { a ->
            val p = a.split('\u001f'); Reading(p[0], p[1], p[2].toInt())
        }
        Row(f[0], f[1].toLong(), InkCodec.decode(f[2]), if (f[3].isEmpty()) emptyList() else InkCodec.decode(f[3]),
            LineMetrics(Line(f[4].toDouble(), f[5].toDouble()), f[6].toDouble(), f[7].toDouble(), f[8] == "1"),
            f[9] == "1", f[10], alts, f[12].toInt(), f[13] == "1", f[14] == "1", f.getOrElse(15) { "" })
    }

    private fun core(t: String) = t.filter { it.isLetterOrDigit() }.lowercase()

    @Test fun replay() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue("HONE_REPLAY not set", !dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val rows = load(dir)
        val lib = LetterLibrary.fromTsv(File(dir, "library.tsv").readText())
        val vocab = Vocabulary.fromTsv(File(dir, "vocab.tsv").readText())
        val dict = File(dir, "dictionary.txt").takeIf { it.isFile }?.let { WordDictionary(WordDictionary.lines(it.readText())) }
        val report = StringBuilder()
        var nearNanos = 0L; var lost = 0; var total = 0; var right = 0; var rank0 = 0; var none = 0; var sureWrong = 0; var unsureRight = 0
        val wrong = HashMap<String, Int>()
        val byLen = HashMap<Int, IntArray>()
        val started = System.currentTimeMillis()
        val variant = System.getenv("HONE_VARIANT").orEmpty()
        // learned as it goes, document by document, so a word is never helped by its own correction
        val misreads = Misreads()
        val wordLib = WordLibrary.fromTsv(File(dir, "words-lib.tsv").readText())
        var currentDoc = ""
        // a document's own words are left out of whole-word matching (they'd match themselves)
        val wordIndexes = HashMap<String, WordRecognizer>()
        val calib = StringBuilder()
        for ((doc, ws) in rows.groupBy { it.doc }) {
            val scripts = ws.mapNotNull { Script.of(it.text).takeIf { s -> s != Script.OTHER && it.text.isNotEmpty() } }
            val mainScript = scripts.groupingBy { it }.eachCount().maxByOrNull { it.value }
                ?.takeIf { scripts.size >= 6 && it.value >= 0.75 * scripts.size }?.key
            currentDoc = doc
            val index = wordIndexes.getOrPut(doc) { WordRecognizers.create(System.getenv("HONE_RECOGNIZER") ?: "dtw", wordLib) { it.source != doc } }
            for ((i, w) in ws.withIndex()) {
                if (!w.confirmed || w.alts.isEmpty() || core(w.text).isEmpty()) continue
                total++
                val g = WordGroup(w.main, w.minor)
                val ink = WordInk.from(g, w.metrics)
                val short0 = Reader.shortlist(w.alts, mainScript)
                val short1 = if ("nomis" in variant) short0 else short0 + misreads.readings(short0)
                val t0 = System.nanoTime()
                val near = if ("nonear" in variant) emptyList() else index.nearest(ink, within = System.getenv("HONE_NEAR")?.toDoubleOrNull() ?: index.near).map { (t, _) -> Reading(t, if (Script.of(t) == Script.CYRILLIC) "ru" else "en-US", 1) }
                nearNanos += System.nanoTime() - t0
                val short = (short1 + near).distinctBy { it.text }
                val guesses = Spelling.guesses(short, vocab)
                val guessed = guesses.mapTo(HashSet()) { it.text }
                val scored = Reader.score(ink, short + guesses, lib, preferScript = mainScript,
                    preferFactor = if (mainScript != null) 0.7 else 0.85, symbolInk = { WordInk.withSymbols(g, w.metrics) },
                    words = if ("noword" in variant) null else index, wordScale = System.getenv("HONE_K")?.toDoubleOrNull() ?: index.scoreScale)
                for (sc in scored) index.distance(sc.ink, sc.reading.text)?.let { d ->
                    calib.append(if (core(sc.reading.text) == core(w.text)) "T" else "F").append('\t').append("%.3f".format(d)).append('\t').append("%.3f".format(sc.score)).append('\t').append(sc.reading.text).append('\t').append(w.text).append('\n')
                }
                if (System.getenv("HONE_DEBUG")?.split(',')?.contains(w.id.toString()) == true) {
                    println("DEBUG ${w.id} ${w.text} near=${index.nearest(ink, 8, 1.0)} " + listOf("the", "to", "in", "a", "I", "and").joinToString { "$it=%.3f".format(index.distance(ink, it) ?: -1.0) })
                }
                val ctx = ReadContext(ws.getOrNull(i - 1)?.text, ws.getOrNull(i + 1)?.text, w.first, w.last, vocab)
                val c = Spelling.pick(scored, guessed, ctx)
                val got = c?.reading?.text
                val ok = got != null && core(got) == core(w.text)
                val firstRight = w.alts.firstOrNull { it.rank == 0 && Script.of(it.text) != Script.CYRILLIC }?.let { core(it.text) == core(w.text) } == true
                if (firstRight) rank0++
                if (firstRight && !ok) lost++
                val n = core(w.text).length.coerceAtMost(6)
                byLen.getOrPut(n) { IntArray(2) }.let { it[0]++; if (ok) it[1]++ }
                Misreads.learnFrom(w.firstRead, w.alts, w.text)?.let { (r, m) -> misreads.add(r, m) }
                if (ok) { right++; if (c?.sure == false) unsureRight++ } else {
                    if (got == null) none++ else if (c.sure) sureWrong++
                    val k = "${core(w.text)} <- ${got ?: "-"}"
                    wrong[k] = (wrong[k] ?: 0) + 1
                    report.append("MISS $doc ${w.id} truth=${w.text} got=$got sure=${c?.sure} short=${short.map { it.text }} guesses=${guesses.map { it.text }} ")
                    report.append(scored.sortedBy { it.score }.take(4).joinToString { "%s:%.2f".format(it.reading.text, it.score) }).append('\n')
                }
            }
        }
        // whole-word matching once warmed up, as in the app (one index, kept): every word of the last document
        val warm = wordIndexes[currentDoc]!!
        val lastWords = rows.filter { it.doc == currentDoc }.map { WordInk.from(WordGroup(it.main, it.minor), it.metrics) }
        val tw = System.nanoTime()
        for (ink in lastWords) warm.nearest(ink)
        val warmMs = (System.nanoTime() - tw) / 1e6 / maxOf(1, lastWords.size)
        val gate = dict?.let { d ->
            val texts = wordLib.words.toList()
            val out = texts.filter { !d.accepts(it) }
            "word list: ${texts.size - out.size} of ${texts.size} of your word-form words accepted; turned away: ${out.take(40)}\n"
        }.orEmpty()
        val head = buildString {
            append(gate)
            append("whole-word matching, warmed up: %.2f ms a word over %d words\n".format(warmMs, lastWords.size))
            append("words scored: $total  right: $right (%.1f%%)  recognizer's own first guess right: $rank0 (of those, now wrong: $lost)\n".format(100.0 * right / maxOf(1, total)))
            append("wrong and shown as sure: $sureWrong  left unread: $none  right but shown unsure: $unsureRight\n")
            append("by length (letters: scored/right): " + byLen.toSortedMap().entries.joinToString { "${it.key}: ${it.value[0]}/${it.value[1]}" } + "\n")
            append("time: ${System.currentTimeMillis() - started} ms (whole-word matching: ${nearNanos / 1_000_000} ms)\n")
            append("commonest misses: " + wrong.entries.sortedByDescending { it.value }.take(30).joinToString { "${it.key} x${it.value}" } + "\n\n")
        }
        val out = System.getenv("HONE_REPLAY_OUT")?.let { File(it) } ?: File(dir, "report.txt")
        out.writeText(head + report)
        File(out.path + ".calib.tsv").writeText(calib.toString())
        println(head)
    }
}
