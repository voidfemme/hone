package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Replays the quotation marks in your saved documents (every word you confirmed with a
 * quote in it), with the words written just before and after it, two ways:
 *
 * - one piece: all of it taken in at once (a rewrite, or writing with no pause), and
 *   whether each quote mark lands in its own word, or as its own item right beside it on
 *   the right side, in the right order;
 * - stroke by stroke: in the order and at the times you wrote it, through the words held
 *   on screen, and whether each quote mark goes in with its word or is left on its own.
 *
 * Each runs as the app did before (v19) and as it does now. Needs HONE_REPLAY (words.tsv
 * from replay-tools/export.py); skipped otherwise.
 */
class QuoteReplayTest {

    private class W(val doc: String, val para: Int, val text: String, val strokes: List<InkStroke>, val xh: Double) {
        val box = Box.of(strokes.flatMap { it.points.vecs() })!!
        val t0 = strokes.minOf { it.points.first().timeMs }
        val t1 = strokes.maxOf { it.points.last().timeMs }
    }

    private fun load(dir: File): List<W> = File(dir, "words.tsv").readLines().filter { it.isNotBlank() }.mapNotNull { l ->
        val f = l.split('\t')
        fun keep(s: InkStroke) = s.points.isNotEmpty() && s.tags[Tags.SYNTHETIC] != "1" && s.tags["typed"] == null && s.tags["added"] == null
        val main = InkCodec.decode(f[2]).filter(::keep)
        val minor = if (f[3].isEmpty()) emptyList() else InkCodec.decode(f[3]).filter(::keep)
        val all = main + minor
        if (all.isEmpty()) null else {
            // the size as written: the saved one can be the document's, not your hand's
            val measured = Metrics.estimate(all.map { it.points.vecs() }, Layout.sizeUnit(all.mapNotNull { Box.of(it.points.vecs()) })).xHeight
            W(f[0], f[12].toInt(), f[10], all, maxOf(f[6].toDouble(), measured))
        }
    }

    /** The ticks of a quote in word [w]: short strokes up high, before its first letter or after its last. */
    private fun ticks(w: W): List<InkStroke> {
        val xh = w.xh
        return w.strokes.filter { s ->
            if (!QuoteMarks.tick(s, xh)) return@filter false
            val letters = w.strokes.filter { it !== s && !QuoteMarks.tick(it, xh) }.ifEmpty { return@filter false }
            val lb = Box.of(letters.flatMap { it.points.vecs() })!!
            val b = Box.of(s.points.vecs())!!
            QuoteMarks.high(listOf(s), letters, xh) && (b.maxX <= lb.minX + 0.15 * xh || b.minX >= lb.maxX - 0.15 * xh)
        }
    }

    private class Case(val word: W, val around: List<W>, val ticks: List<InkStroke>)

    private fun cases(words: List<W>): List<Case> = words.mapNotNull { w ->
        if (w.text.none { it in "\"“”„«»" }) return@mapNotNull null
        // written in one go: not put together later from ink written at different times (Join)
        if (w.t1 - w.t0 > 30_000) return@mapNotNull null
        val t = ticks(w)
        if (t.isEmpty()) return@mapNotNull null
        // the words written with it: same paragraph and written line, within half a minute
        val near = words.filter { o ->
            o !== w && o.doc == w.doc && o.para == w.para && o.t1 - o.t0 <= 30_000 && kotlin.math.abs(o.t0 - w.t0) < 30_000 &&
                minOf(o.box.maxY, w.box.maxY) - maxOf(o.box.minY, w.box.minY) > 0.3 * minOf(o.box.height, w.box.height)
        }
        Case(w, (near + w).sortedBy { it.box.minX }, t)
    }

    /** Taken in at once: is each tick in its word (or right beside it, on its side, as its own item)? */
    private fun onePiece(c: Case, lift: Boolean): Int {
        val strokes = c.around.flatMap { it.strokes }.sortedBy { it.points.first().timeMs }
        val xh = c.around.map { it.xh }.sorted()[c.around.size / 2]
        val items = Doc.capture(strokes, params = LayoutParams(minUnit = 0.9 * xh, liftMarks = lift)).filterIsInstance<DocWord>()
        fun at(s: InkStroke) = items.indexOfFirst { w -> (w.main + w.minor).any { it.id == s.id } }
        val letters = c.word.strokes.filter { it !in c.ticks }
        val home = letters.map { at(it) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return 0
        return c.ticks.count { t ->
            val i = at(t)
            if (i == home) return@count true
            if (i < 0) return@count false
            val before = Box.of(t.points.vecs())!!.centerX < Box.of(letters.flatMap { it.points.vecs() })!!.centerX
            // its own item, next to its word on its own side, with only other ticks of this quote between
            val between = if (before) (i + 1 until home) else (home + 1 until i)
            (if (before) i < home else i > home) && between.all { k -> (items[k].main + items[k].minor).all { s -> c.word.strokes.any { it === s } } }
        }
    }

    /** Old routing (v19): only dots and crosses as small as a dot went to a held word. */
    private fun oldPieceFor(held: List<List<InkStroke>>, pending: List<InkStroke>, s: InkStroke, xh: Double): Int? {
        if (held.isEmpty() || s.isDoodle() || !HeldWords.isMark(s, xh)) return null
        if (pending.isNotEmpty() && HeldWords.nearPending(pending, s, xh)) return null
        var best: Int? = null
        var bestD = Double.MAX_VALUE
        val n = Box.of(s.points.vecs()) ?: return null
        held.forEachIndexed { i, piece ->
            if (!HeldWords.nearPending(piece, s, xh)) return@forEachIndexed
            val b = Box.of(piece.filter { !HeldWords.isMark(it, xh) }.flatMap { it.points.vecs() }) ?: return@forEachIndexed
            val d = maxOf(0.0, b.minX - n.centerX, n.centerX - b.maxX) + 0.25 * maxOf(0.0, b.minY - n.centerY, n.centerY - b.maxY)
            if (d <= bestD) { bestD = d; best = i }
        }
        return best
    }

    /** Stroke by stroke through held words (hold 3, 0.9 s pieces, 5 s pause): the pieces that went in. */
    private fun held(c: Case, quotes: Boolean): List<List<InkStroke>> {
        val strokes = c.around.flatMap { it.strokes }.sortedBy { it.points.first().timeMs }
        val xh = c.around.map { it.xh }.sorted()[c.around.size / 2]
        val held = ArrayList<MutableList<InkStroke>>()
        val pending = ArrayList<InkStroke>()
        val out = ArrayList<List<InkStroke>>()
        fun commitAll() {
            if (quotes) HeldWords.closeWaitingQuote(held, pending, xh)
            while (held.isNotEmpty()) out.add(held.removeAt(0))
            if (pending.isNotEmpty()) { out.add(ArrayList(pending)); pending.clear() }
        }
        var lastEnd = Long.MIN_VALUE
        for (s in strokes) {
            val gap = s.points.first().timeMs - lastEnd
            if (lastEnd != Long.MIN_VALUE && gap > 5_000) commitAll()
            else if (lastEnd != Long.MIN_VALUE && gap > 900 && pending.isNotEmpty()) {
                held.add(ArrayList(pending)); pending.clear()
                while (held.size > 3) out.add(held.removeAt(0))
            }
            lastEnd = s.points.last().timeMs
            if (quotes) HeldWords.placeWaitingQuote(held, pending, s, xh)
            val i = if (quotes) HeldWords.pieceFor(held, pending, s, xh) else oldPieceFor(held, pending, s, xh)
            if (i != null) { held[i].add(s); continue }
            val ref = if (pending.isNotEmpty()) pending else held.lastOrNull()
            if (ref != null && HeldWords.far(ref, s, xh)) commitAll()
            pending.add(s)
        }
        commitAll()
        return out
    }

    private fun withWord(c: Case, pieces: List<List<InkStroke>>): Int {
        val letters = c.word.strokes.filter { it !in c.ticks }.toSet()
        return c.ticks.count { t -> pieces.first { t in it }.any { it in letters } }
    }

    @Test fun quotesLandWithTheirWords() {
        val dir = System.getenv("HONE_REPLAY")?.let(::File)
        assumeTrue("set HONE_REPLAY to replay your writing", dir != null && File(dir, "words.tsv").exists())
        val cs = cases(load(dir!!))
        val ticks = cs.sumOf { it.ticks.size }
        val pieceBefore = cs.sumOf { onePiece(it, lift = false) }
        val pieceNow = cs.sumOf { onePiece(it, lift = true) }
        val heldBefore = cs.sumOf { withWord(it, held(it, quotes = false)) }
        val heldNow = cs.sumOf { withWord(it, held(it, quotes = true)) }
        println("quote words with handwritten ticks: ${cs.size}, ticks: $ticks")
        println("one piece:      right word, right order  before $pieceBefore   now $pieceNow")
        println("stroke by stroke: in with its word        before $heldBefore   now $heldNow")
        for (c in cs) println("  %-12s %-10s  ticks %d  one piece %d->%d  held %d->%d".format(c.word.doc, c.word.text, c.ticks.size,
            onePiece(c, false), onePiece(c, true), withWord(c, held(c, false)), withWord(c, held(c, true))))
        assertTrue(pieceNow >= pieceBefore)
        assertTrue(heldNow >= heldBefore)
    }
}
