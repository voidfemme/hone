package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Replays your writing, stroke by stroke in the order and at the times you wrote it,
 * through two ways of taking ink into the document, and counts where each dot and
 * cross ends up:
 * - with its word: it was still waiting together with its word, and Layout gave it to that word
 * - late: its word had already gone in, so it depended on the late-mark path (the one that fails)
 * - wrong: it went in with other ink, on another word or alone
 *
 * Which word a mark belongs to is the word it's in in your saved documents. Needs
 * HONE_REPLAY (words.tsv from replay-tools/export.py); skipped otherwise.
 */
class HeldWordsReplayTest {

    private class Stroke(val s: InkStroke, val word: Long, val mark: Boolean) {
        val start = s.points.first().timeMs
        val end = s.points.last().timeMs
    }

    /** One way of taking ink in. */
    private data class Policy(
        val name: String,
        /** Words held (0: everything goes in after each pause, as before). */
        val hold: Int,
        /** The pause after which everything held goes in, ms (the short pause that ends a piece stays 900 ms). */
        val pauseMs: Long,
        /** Whether "far from the waiting ink" is measured at the size you write (true) or the document's letter size. */
        val writtenSize: Boolean,
        val markWaitMs: Long = 700,
        val floor: Double = 0.0,
    )

    private class Tally { var with = 0; var late = 0; var wrong = 0; var alone = 0; var commits = 0; var maxWait = 0
        override fun toString() = "with its word %4d   late %4d   other word %3d   alone %3d   (%d pieces taken in)".format(with, late, wrong, alone, commits) }

    private fun load(dir: File): Map<String, List<Stroke>> {
        val out = HashMap<String, MutableList<Stroke>>()
        for (l in File(dir, "words.tsv").readLines()) {
            if (l.isBlank()) continue
            val f = l.split('\t')
            val id = f[1].toLong()
            val main = InkCodec.decode(f[2]).filter { it.points.size >= 1 && it.tags[Tags.SYNTHETIC] != "1" && it.tags["typed"] == null }
            val minor = if (f[3].isEmpty()) emptyList() else InkCodec.decode(f[3]).filter { it.points.isNotEmpty() && it.tags[Tags.SYNTHETIC] != "1" }
            if (main.isEmpty()) continue
            val list = out.getOrPut(f[0]) { ArrayList() }
            main.forEach { list.add(Stroke(it, id, false)) }
            minor.forEach { list.add(Stroke(it, id, true)) }
        }
        return out.mapValues { (_, v) -> geometric(v.sortedBy { it.start }) }
    }

    /**
     * Where a mark sits decides its word, not where it was saved: the saved documents carry
     * the old way's mistakes (a dot saved in the word after its own). The word it's on, as
     * written, among words written within 20 s of it, when it isn't on its saved word.
     */
    private fun geometric(doc: List<Stroke>): List<Stroke> {
        val xh = xhOf(doc)
        val words = doc.filter { !it.mark }.groupBy { it.word }.mapValues { (_, v) ->
            Triple(Box.of(v.flatMap { it.s.points.vecs() })!!, v.minOf { it.start }, v.maxOf { it.end }) }
        return doc.mapNotNull { st ->
            if (!st.mark) return@mapNotNull st
            // added late by hand (moved into its word's ink, at a time long after), or saved with a
            // word written long before or after it (rewritten, joined): not a mark written with its word
            val own = words[st.word]
            if (st.s.tags["added"] != null || own == null || st.start < own.second - 2_000 || st.start > own.third + 30_000) {
                dropped++; return@mapNotNull null
            }
            val n = Box.of(st.s.points.vecs()) ?: return@mapNotNull st
            var best: Long? = null; var bestD = Double.MAX_VALUE
            for ((w, v) in words) {
                val (b, t0, t1) = v
                if (st.start < t0 - 20_000 || st.start > t1 + 20_000) continue
                if (n.centerX !in (b.minX - 0.6 * xh)..(b.maxX + 0.9 * xh) || n.centerY !in (b.minY - 1.4 * xh)..(b.maxY + 0.6 * xh)) continue
                val d = maxOf(0.0, b.minX - n.centerX, n.centerX - b.maxX) + 0.25 * maxOf(0.0, b.minY - n.centerY, n.centerY - b.maxY)
                if (d < bestD) { bestD = d; best = w }
            }
            // on its saved word after all: that's its word
            val ownBox = own.first
            if (n.centerX in (ownBox.minX - 0.6 * xh)..(ownBox.maxX + 0.9 * xh) && n.centerY in (ownBox.minY - 1.4 * xh)..(ownBox.maxY + 0.6 * xh)) return@mapNotNull st
            if (best != null && best != st.word) { relabelled++; Stroke(st.s, best, true) } else st
        }
    }
    private var relabelled = 0
    private var dropped = 0

    private fun xhOf(strokes: List<Stroke>): Double {
        val boxes = strokes.filter { !it.mark }.mapNotNull { Box.of(it.s.points.vecs()) }
        return Layout.sizeUnit(boxes)
    }

    /** Your device: 14 dp letters at 1.5 px a dp, what "far" used to be measured in. */
    private val docXPx = 21.0

    private fun oldFar(pending: List<InkStroke>, s: InkStroke, X: Double): Boolean {
        val b = Box.of(pending.flatMap { it.points.vecs() }) ?: return false
        val n = Box.of(s.points.vecs()) ?: return false
        val apart = maxOf(n.minX - b.maxX, b.minX - n.maxX)
        return apart > 4 * X || kotlin.math.abs(n.centerY - b.centerY) > 2.2 * X
    }

    private fun run(doc: List<Stroke>, p: Policy, t: Tally) {
        val xh = xhOf(doc)
        val byId = doc.associateBy { it.s.id }
        val pending = ArrayList<InkStroke>()                 // the piece being written
        val held = ArrayList<MutableList<InkStroke>>()       // pieces written, waiting on screen
        val committedWords = HashSet<Long>()                 // words whose letters have gone in
        var lastEnd = Long.MIN_VALUE
        var settleAt = Long.MAX_VALUE                        // when the piece being written is finished
        var idleAt = Long.MAX_VALUE                          // when everything waiting goes in

        fun take(ink: List<InkStroke>) {
            if (ink.isEmpty()) return
            t.commits++
            val layout = Layout.analyze(ink, LayoutParams(minUnit = p.floor * xh))
            val groupOf = HashMap<Long, WordGroup>()
            for (g in layout.words) for (id in g.ids) groupOf[id] = g
            for (s in ink) {
                val st = byId.getValue(s.id)
                if (!st.mark) continue
                val g = groupOf[s.id]
                // the word the mark landed in: whose letters most of that group's letters are
                val owner = g?.main?.filter { !byId.getValue(it.id).mark }?.map { byId.getValue(it.id).word }
                    ?.groupingBy { it }?.eachCount()?.maxByOrNull { it.value }?.key
                if (p.name.contains("built in")) System.getenv("HONE_REPLAY_SIZES")?.let { path ->
                    val mb = Box.of(s.points.vecs())!!
                    java.io.File(path).appendText("%s\t%.3f\t%.3f\t%d\t%d\n".format(if (owner == st.word) "ok" else "bad", mb.width / xh, mb.height / xh, s.points.size, s.durationMs))
                }
                if (owner != st.word && p.name.contains("built in")) System.getenv("HONE_REPLAY_DEBUG")?.let { path ->
                    val mb = Box.of(s.points.vecs())!!
                    val wb = Box.of(doc.filter { !it.mark && it.word == st.word }.flatMap { it.s.points.vecs() })
                    val sameBatch = ink.any { byId.getValue(it.id).let { o -> !o.mark && o.word == st.word } }
                    val line = "%s\tmark %.2f x %.2f xh\tdx %s\tdy %s\tword in batch %s\ttimeFromWordEnd %d ms\tstrokesInGroup %d\tunsure %s\tunit/xh %.2f\tinkStrokes %d".format(
                        if (g == null || g.main.all { byId.getValue(it.id).mark }) "alone" else "wrong", mb.width / xh, mb.height / xh,
                        wb?.let { "%.2f".format((mb.centerX - wb.centerX) / xh) }, wb?.let { "%.2f".format((mb.centerY - wb.minY) / xh) }, sameBatch,
                        st.start - (doc.filter { !it.mark && it.word == st.word }.maxOfOrNull { it.end } ?: 0L), g?.main?.size ?: 0, layout.unsure.any { it.id == s.id }, Layout.sizeUnit(ink.filter { it.points.isNotEmpty() }.map { Box.of(it.points.vecs())!! }) / xh, ink.size)
                    java.io.File(path).appendText(line + "\n")
                }
                if (owner == st.word) t.with++ else if (g == null || g.main.all { byId.getValue(it.id).mark }) t.alone++ else t.wrong++
            }
            for (s in ink) { val st = byId.getValue(s.id); if (!st.mark) committedWords.add(st.word) }
        }
        fun settle() {
            if (pending.isEmpty()) return
            if (p.hold <= 0) { take(ArrayList(pending)); pending.clear(); return }
            held.add(ArrayList(pending)); pending.clear()
            while (held.size > p.hold) take(held.removeAt(0))
        }
        fun takeAll() { settle(); while (held.isNotEmpty()) take(held.removeAt(0)) }
        fun waiting() = held.flatten() + pending

        for (st in doc) {
            val s = st.s
            // time passes: the piece being written is finished, or everything goes in
            if (st.start > settleAt) { settle(); settleAt = Long.MAX_VALUE }
            if (st.start > idleAt) { takeAll(); idleAt = Long.MAX_VALUE }
            if (p.hold > 0 && st.mark) {
                val i = HeldWords.pieceFor(held, pending, s, xh)
                if (i != null) {
                    held[i].add(s); lastEnd = st.end; idleAt = st.end + p.pauseMs
                    continue
                }
            }
            val ink = waiting()
            if (st.mark && st.word in committedWords && ink.none { byId.getValue(it.id).word == st.word && !byId.getValue(it.id).mark }) {
                // its word has already gone in: it can only reach it by the late path
                val far = ink.isEmpty() || if (p.writtenSize) !HeldWords.nearPending(pending, s, xh) else oldFar(pending, s, docXPx)
                if (far) { t.late++; lastEnd = maxOf(lastEnd, st.end); continue }
            }
            val ref = if (pending.isNotEmpty()) pending else held.lastOrNull().orEmpty()
            if (ref.isNotEmpty()) {
                val far = if (p.writtenSize) HeldWords.far(ref, s, xh) else oldFar(ref, s, docXPx)
                if (far) takeAll()
            }
            pending.add(s)
            lastEnd = st.end
            val owes = p.markWaitMs > 0 && MarkWait.owesMark(pending, xh)
            settleAt = st.end + 900 + if (owes) p.markWaitMs else 0
            idleAt = if (p.hold > 0) st.end + p.pauseMs else Long.MAX_VALUE
            t.maxWait = maxOf(t.maxWait, held.size + 1)
        }
        takeAll()
    }

    @Test fun replay() {
        val dirName = System.getenv("HONE_REPLAY")
        assumeTrue("HONE_REPLAY not set", !dirName.isNullOrEmpty())
        val docs = load(File(dirName!!))
        val policies = listOf(
            Policy("before (900 ms pause, far in doc letters)", 0, 0, false),
            Policy("size fix only", 0, 0, true),
            Policy("hold 1, 5 s pause", 1, 5000, true),
            Policy("hold 2, 5 s pause", 2, 5000, true),
            Policy("hold 3, 3 s pause", 3, 3000, true),
            Policy("hold 3, 5 s pause", 3, 5000, true),
            Policy("hold 3, 10 s pause", 3, 10000, true),
            Policy("hold 4, 5 s pause", 4, 5000, true),
            Policy("hold 3, 5 s, no mark wait", 3, 5000, true, 0),
            Policy("hold 3, 5 s + size floor 0.5", 3, 5000, true, floor = 0.5),
            Policy("hold 3, 5 s + size floor 0.7", 3, 5000, true, floor = 0.7),
            Policy("hold 3, 5 s + size floor 0.9 (built in)", 3, 5000, true, floor = 0.9),
            Policy("hold 3, 5 s + size floor 1.1", 3, 5000, true, floor = 1.1),
        )
        val report = StringBuilder()
        report.appendLine("$dropped marks left out: added by hand later, or saved with a word written more than 30 s away from them")
        report.appendLine("$relabelled marks sit on another word than the one they were saved in (counted for the word they sit on)")
        report.appendLine("${docs.size} documents, ${docs.values.sumOf { d -> d.count { it.mark } }} dots and crosses")
        for (p in policies) {
            val t = Tally()
            for ((_, d) in docs.toSortedMap()) run(d, p, t)
            report.appendLine("%-45s %s".format(p.name, t))
        }
        println(report)
        val out = System.getenv("HONE_REPLAY_OUT")?.let { File(it) } ?: File(dirName, "held-words-report.txt")
        out.writeText(report.toString())
    }
}
