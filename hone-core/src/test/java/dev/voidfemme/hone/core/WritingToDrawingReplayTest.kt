package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Replays your writing, in the pieces it went into the document in (strokes split at the pauses
 * that end a piece), through the step that sorts new ink into words and drawings, and counts
 * the writing that came out as a drawing, and why. Which strokes are writing: the ones saved
 * in words in your documents. Needs HONE_REPLAY (words.tsv from replay-tools/export.py).
 */
class WritingToDrawingReplayTest {

    private class St(val s: InkStroke, val word: Long, val text: String) {
        val start = s.points.first().timeMs
        val end = s.points.last().timeMs
    }

    @Test
    fun writingThatBecameDrawings() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue("HONE_REPLAY not set", !dirName.isNullOrEmpty())
        val docs = HashMap<String, MutableList<St>>()
        val xhs = HashMap<String, MutableList<Double>>()
        for (l in File(dirName, "words.tsv").readLines()) {
            if (l.isBlank()) continue
            val f = l.split('\t')
            val main = InkCodec.decode(f[2]).filter { it.points.isNotEmpty() && it.tags[Tags.SYNTHETIC] != "1" && it.tags["typed"] == null && it.tags["added"] == null }
            val minor = if (f[3].isEmpty()) emptyList() else InkCodec.decode(f[3]).filter { it.points.isNotEmpty() && it.tags[Tags.SYNTHETIC] != "1" && it.tags["added"] == null }
            if (main.isEmpty()) continue
            val list = docs.getOrPut(f[0]) { ArrayList() }
            (main + minor).forEach { list.add(St(it, f[1].toLong(), f[10])) }
            xhs.getOrPut(f[0]) { ArrayList() }.add(f[6].toDouble())
        }
        val out = StringBuilder()
        for (floor in listOf(0.0, 0.9, 1.35, 1.8)) {
            var pieces = 0; var bad = 0; var strokes = 0; var lost = 0; var tall = 0; var orphan = 0; var wordsHit = HashSet<Long>()
            val examples = ArrayList<String>()
            for ((doc, all) in docs) {
                val sorted = all.sortedBy { it.start }
                val xh = xhs.getValue(doc).sorted().let { it[it.size / 2] }
                // pieces: a pause over 1.25 s (900 ms + dot wait) ends one
                val ps = ArrayList<MutableList<St>>()
                var lastEnd = Long.MIN_VALUE
                for (s in sorted) {
                    if (ps.isEmpty() || s.start - lastEnd > 1250) ps.add(ArrayList())
                    ps.last().add(s); lastEnd = maxOf(lastEnd, s.end)
                }
                for (p in ps) {
                    pieces++; strokes += p.size
                    // only small marks (a period, a comma after a pause): the app puts them on a word, never a drawing
                    if (p.all { st -> Box.of(st.s.points.vecs())!!.let { maxOf(it.width, it.height) } <= 0.6 * xh }) continue
                    val items = Doc.capture(p.map { it.s }, params = LayoutParams(minUnit = floor * xh))
                    val figs = items.filterIsInstance<DocFigure>().flatMap { it.strokes }
                    if (figs.isEmpty()) continue
                    bad++; lost += figs.size
                    val ids = figs.map { it.id }.toSet()
                    val unit = maxOf(Layout.sizeUnit(p.mapNotNull { Box.of(it.s.points.vecs()) }), floor * xh)
                    for (f in figs) { val b = Box.of(f.points.vecs())!!; if (b.height > 4.0 * unit) tall++ else orphan++ }
                    p.filter { it.s.id in ids }.forEach { wordsHit.add(it.word) }
                    if (examples.size < 25) examples.add("  %s: %d of %d strokes -> drawing; words %s; heights/xh %s; piece unit/xh %.2f".format(doc, figs.size, p.size,
                        p.filter { it.s.id in ids }.map { it.text }.distinct(), figs.map { "%.2f".format(Box.of(it.points.vecs())!!.height / xh) }, unit / xh))
                }
            }
            out.append("floor %.2f x your size: %d of %d pieces had writing go in as a drawing (%d of %d strokes; %d too tall, %d marks with no line; %d words)\n".format(floor, bad, pieces, lost, strokes, tall, orphan, wordsHit.size))
            if (floor == 0.9) examples.forEach { out.append(it).append('\n') }
        }
        println(out)
        File(System.getenv("HONE_REPLAY_OUT") ?: "$dirName/writing-to-drawing.txt").writeText(out.toString())
    }
}
