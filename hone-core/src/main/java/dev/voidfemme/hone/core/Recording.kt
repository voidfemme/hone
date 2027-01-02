package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs

/**
 * Which marks of a whole word belong to which of its letters. The word's strokes stand on one
 * line in the order they were written ([order], indices into its strokes), point after point.
 * That line is cut into pieces: each begins where [at] says and runs to the next, and [owners]
 * are the letters (counted without spaces) it belongs to: one, several (a cross shared by two t's)
 * or none.
 */
data class WordCut(val order: List<Int>, val at: List<Int>, val owners: List<Set<Int>>) {
    /** As kept in words.tsv: the order, the starts, the owners. */
    fun encode() = order.joinToString(",") + ";" + at.joinToString(",") + ";" + owners.joinToString("/") { o -> o.sorted().joinToString("+") }

    /** Whether it can be the cut of a word with these [strokes]. */
    fun fits(strokes: List<List<Vec>>): Boolean {
        val n = strokes.sumOf { it.size }
        return order.sorted() == strokes.indices.toList() && at.isNotEmpty() && at.size == owners.size && at[0] == 0 && at.zipWithNext().all { (a, b) -> a < b } && at.last() < n
    }

    companion object {
        fun decode(s: String): WordCut? = runCatching {
            val (o, a, w) = s.split(';')
            WordCut(o.split(',').map { it.toInt() }, a.split(',').map { it.toInt() }, w.split('/').map { p -> if (p.isEmpty()) emptySet() else p.split('+').mapTo(LinkedHashSet()) { it.toInt() } })
        }.getOrNull()

        /**
         * The cut that the alignment [a] of [ink], with [marks] as its dots and crosses, comes to.
         * [index] says which of the word's strokes an ink stroke is (-1: left out), [order] how
         * those follow each other. Null for ink that doesn't know its strokes.
         */
        fun of(ink: WordInk, a: WordAlignment, marks: List<InkStroke>, strokes: List<List<Vec>>, order: List<Int>, index: (InkStroke) -> Int): WordCut? {
            val first = ink.strokes.runningFold(0) { n, s -> n + s.points.size }
            if (ink.strokes.isEmpty() || first.last() != ink.size) return null
            val owner = IntArray(ink.size) { -1 }
            a.letters.forEachIndexed { i, l -> if (l.status != LetterStatus.MISSING) for (p in l.start until minOf(l.end, ink.size)) owner[p] = i }
            val owned = HashMap<Long, MutableSet<Int>>()
            for ((i, ms) in Aligner.markOwners(ink, a, marks)) if (Letters.takesMark(a.letters[i].char)) for (m in ms) owned.getOrPut(m.id) { LinkedHashSet() }.add(i)
            // per stroke of the word: where each of its pieces begins, whose it is, and where that is in the ink (-1: a mark)
            class Piece(val from: Int, val owners: Set<Int>, val ink: Int, val end: Int)
            val pieces = arrayOfNulls<List<Piece>>(strokes.size)
            ink.strokes.forEachIndexed { k, s ->
                val to = index(s); if (to < 0) return@forEachIndexed
                val l = ArrayList<Piece>(); var i = first[k]
                while (i < first[k + 1]) { var j = i; while (j < first[k + 1] && owner[j] == owner[i]) j++; l.add(Piece(i - first[k], if (owner[i] < 0) emptySet() else setOf(owner[i]), i, j)); i = j }
                pieces[to] = l
            }
            for (m in marks) { val to = index(m); if (to >= 0) pieces[to] = listOf(Piece(0, owned[m.id].orEmpty(), -1, -1)) }
            val at = ArrayList<Int>(); val owners = ArrayList<Set<Int>>(); val body = ArrayList<Boolean>(); var n = 0; var before: Piece? = null
            for (k in order) {
                for (p in pieces[k] ?: listOf(Piece(0, emptySet(), -1, -1))) {
                    // a letter's body of several strokes stays one piece; its dots and crosses are their own
                    val on = before?.let { it.end == p.ink && p.ink >= 0 && it.owners == p.owners } == true
                    if (!on) { at.add(n + p.from); owners.add(p.owners); body.add(p.ink >= 0) }
                    before = p
                }
                n += strokes[k].size
            }
            // A mark is only ever added to a letter written before it. A bar right before its own T is the
            // beginning of the T; one from further back is left without a letter.
            for (p in at.indices.reversed()) if (!body[p]) for (o in owners[p]) {
                val b = at.indices.firstOrNull { body[it] && o in owners[it] } ?: continue
                if (b < p) continue
                if (b == p + 1 && owners[p].size == 1) { at.removeAt(b); owners.removeAt(b); body.removeAt(b); body[p] = true } else owners[p] = owners[p] - o
            }
            return WordCut(order, at, owners).takeIf { it.fits(strokes) }
        }
    }

    /** The same cut once each of [was] has become the stroke of [now] in its place, its points spaced anew. */
    fun spaced(was: List<List<Vec>>, now: List<List<Vec>>): WordCut {
        val a = Recording("", was, this); val b = Recording("", now, WordCut(order, listOf(0), listOf(emptySet())))
        val starts = ArrayList<Int>(); val whose = ArrayList<Set<Int>>()
        at.forEachIndexed { i, p ->
            val k = a.strokeAt(p); val off = p - a.begins[k]; val n = now[order[k]].size
            val to = b.begins[k] + if (off == 0) 0 else {
                val s = cumulative(was[order[k]]); val t = cumulative(now[order[k]]); val f = if (s.last() > 0) s[off] / s.last() else off.toDouble() / s.size
                (1 until n).minByOrNull { abs((if (t.last() > 0) t[it] / t.last() else it.toDouble() / n) - f) } ?: 0
            }
            // two that come to the same point: the later one has it
            if (starts.isNotEmpty() && to <= starts.last()) whose[whose.lastIndex] = owners[i] else { starts.add(to); whose.add(owners[i]) }
        }
        return WordCut(order, starts, whose)
    }
}

/** How much of a stroke, at its end, is too little to be another letter: see [Recording.settled]. */
private const val SLIVER = 0.15

/**
 * A word as it was written down, mark after mark, and what belongs to which letter. Every change
 * gives a new one, so taking a step back is keeping the one before.
 */
class Recording(val text: String, val strokes: List<List<Vec>>, val cut: WordCut) {
    /** All points, in the order written. */
    val points: List<Vec> = cut.order.flatMap { strokes[it] }
    val size get() = points.size
    /** Where each stroke begins, in the order written. */
    val begins: List<Int> = cut.order.runningFold(0) { n, k -> n + strokes[k].size }.dropLast(1)
    /** Where the pen was lifted between two strokes. */
    val lifts: List<Int> get() = begins.drop(1)
    val letters: List<Char> = text.filter { !it.isWhitespace() }.toList()
    val pieces: Int get() = cut.at.size
    fun start(piece: Int) = cut.at[piece]
    fun end(piece: Int) = cut.at.getOrElse(piece + 1) { size }
    fun owners(piece: Int) = cut.owners[piece]
    fun pieceAt(point: Int) = cut.at.indexOfLast { it <= point }.coerceAtLeast(0)
    /** Which stroke (as written) [point] is in. */
    fun strokeAt(point: Int) = begins.indexOfLast { it <= point }.coerceAtLeast(0)

    private fun with(at: List<Int> = cut.at, owners: List<Set<Int>> = cut.owners) = Recording(text, strokes, WordCut(cut.order, at, owners))

    // ---------------- changing it ----------------

    /** Where the boundary before [piece] may be. */
    fun room(piece: Int): IntRange = start(piece - 1) + 1..end(piece) - 1
    /** The boundary before [piece] (1 or more) at [point], as near as it can go: no piece is squeezed out. */
    fun moved(piece: Int, point: Int): Recording = room(piece).let { r -> with(at = cut.at.toMutableList().also { it[piece] = point.coerceIn(r.first, r.last) }) }
    /** Whether [letter] was written after [piece]. A mark can only be added to what was there before it. */
    fun later(piece: Int, letter: Int) = (body(letter) ?: -1) > piece
    /** [piece] belongs to [letter] too; or no longer, if it did. Not to one that comes [later]; one without ink yet has it alone. */
    fun linked(piece: Int, letter: Int): Recording = if (body(letter) == null) with(owners = cut.owners.toMutableList().also { it[piece] = setOf(letter) }) else if (letter !in owners(piece) && later(piece, letter)) this else with(owners = cut.owners.toMutableList().also { it[piece] = if (letter in it[piece]) it[piece] - letter else it[piece] + letter })
    /** Where [piece] is cut in two when asked: where the pen was lifted nearest its middle, or there. Null: one point can't be. */
    fun middle(piece: Int): Int? {
        val a = start(piece); val b = end(piece); if (b - a < 2) return null
        val m = (a + b) / 2
        return lifts.filter { it in a + 1 until b }.minByOrNull { abs(it - m) } ?: m.coerceAtLeast(a + 1)
    }
    /** [piece] in two, each belonging where it did. */
    fun divided(piece: Int): Recording = middle(piece)?.let { m -> with(cut.at.toMutableList().also { it.add(piece + 1, m) }, cut.owners.toMutableList().also { it.add(piece + 1, it[piece]) }) } ?: this
    /** [piece] and the one before it as one, belonging where the one before does. */
    fun joined(piece: Int): Recording = if (piece < 1) this else with(cut.at.toMutableList().also { it.removeAt(piece) }, cut.owners.toMutableList().also { it.removeAt(piece) })

    /**
     * With ink for every letter: one that has none gets half of what the letter before it (or
     * after it) has, for you to slide to where it is. Which letters those are.
     */
    fun filled(): Pair<Recording, Set<Int>> {
        var r = this; val new = LinkedHashSet<Int>()
        for (i in letters.indices) if (r.body(i) == null) {
            val before = (i - 1 downTo 0).firstNotNullOfOrNull { r.body(it) }; val p = before ?: (i + 1..letters.lastIndex).firstNotNullOfOrNull { r.body(it) } ?: r.owners0() ?: continue
            if (r.owners(p).isEmpty()) { r = r.linked(p, i); new.add(i); continue }
            if (r.middle(p) == null) continue
            val two = r.divided(p); r = two.with(owners = two.cut.owners.toMutableList().also { it[if (before != null) p + 1 else p] = setOf(i) }); new.add(i)
        }
        return r to new
    }
    /** Without the slivers: a few points at the end of a stroke that is another letter's otherwise go with the rest of it, unless they are all their letter has. */
    fun settled(): Recording {
        for (p in 0 until pieces) {
            val k = strokeAt(start(p)); val from = begins[k]; val to = from + strokes[cut.order[k]].size
            if (end(p) > to || end(p) - start(p) > (to - from) * SLIVER) continue
            val r = when { start(p) > from && start(p - 1) >= from -> joined(p)
                end(p) < to && end(p + 1) <= to -> with(cut.at.toMutableList().also { it.removeAt(p + 1) }, cut.owners.toMutableList().also { it.removeAt(p) })
                else -> continue }
            if (letters.indices.all { body(it) == null || r.body(it) != null }) return r.settled()
        }
        return this
    }
    private fun owners0() = cut.owners.indices.firstOrNull { owners(it).isEmpty() }

    /** The strokes that [keep] leaves (places in the order written), in the order it gives them, each taking its pieces with it. What comes before its letter now lets go of it. */
    private fun arranged(keep: List<Int>): Recording {
        val at = ArrayList<Int>(); val owners = ArrayList<Set<Int>>(); val was = ArrayList<Int>(); var n = 0; var piece = -1; var upTo = -1
        for (k in keep) {
            val from = begins[k]; val to = from + strokes[cut.order[k]].size
            for (p in 0 until pieces) {
                val a = maxOf(start(p), from); val b = minOf(end(p), to); if (a >= b) continue
                // still one where it goes straight on from the part before
                if (p != piece || a != upTo) { at.add(n + a - from); owners.add(owners(p)); was.add(p) }
                piece = p; upTo = b
            }
            n += to - from
        }
        for (i in letters.indices) for (q in 0 until was.indexOf(body(i) ?: continue)) owners[q] = owners[q] - i
        val left = keep.map { cut.order[it] }.sorted()
        return Recording(text, left.map { strokes[it] }, WordCut(keep.map { left.indexOf(cut.order[it]) }, at, owners))
    }
    /** As if the stroke that was written at [from] had been written at [to]. */
    fun rearranged(from: Int, to: Int): Recording = if (from == to) this else arranged(begins.indices.toMutableList().also { it.add(to, it.removeAt(from)) })
    /** As if the stroke written at [stroke] hadn't been. The only one stays. */
    fun without(stroke: Int): Recording = if (begins.size < 2) this else arranged(begins.indices.filter { it != stroke })

    /**
     * Only the letters [these]: a word without the punctuation round it. Ink that is no letter's stays if it lies
     * among theirs. It begins at 0 again. Null when one of them has no ink, or shares it with one that goes.
     */
    fun only(these: IntRange): Recording? {
        if (these.any { body(it) == null } || letters.indices.any { it !in these && body(it) == null }) return null
        if ((0 until pieces).any { p -> owners(p).any { it in these } && owners(p).any { it !in these } }) return null
        val mine = (0 until pieces).filter { p -> owners(p).any { it in these } }
        val xs = mine.flatMap { p -> points.subList(start(p), end(p)) }; val from = xs.minOf { it.x }; val to = xs.maxOf { it.x }
        val stays = (0 until pieces).filter { p -> p in mine || owners(p).isEmpty() && points.subList(start(p), end(p)).let { q -> val m = (q.minOf { it.x } + q.maxOf { it.x }) / 2; m in from..to } }
        val at = ArrayList<Int>(); val owners = ArrayList<Set<Int>>(); val out = ArrayList<Pair<Int, List<Vec>>>(); var n = 0
        for (k in begins.indices) {
            val a = begins[k]; val b = a + strokes[cut.order[k]].size; var run = ArrayList<Vec>(); var piece = -1; var upTo = a
            fun close() { if (run.size >= 2) { out.add(cut.order[k] to run); n += run.size } else while (at.isNotEmpty() && at.last() >= n) { at.removeAt(at.lastIndex); owners.removeAt(owners.lastIndex) }; run = ArrayList() }
            for (p in stays) {
                val x = maxOf(start(p), a); val y = minOf(end(p), b); if (x >= y) continue
                if (x != upTo) close()
                if (p != piece) { at.add(n + run.size); owners.add(owners(p).mapTo(LinkedHashSet()) { it - these.first }) }
                piece = p; upTo = y; run.addAll(points.subList(x, y))
            }
            close()
        }
        if (out.isEmpty()) return null
        // as the strokes lay before: by the stroke each comes from
        val lie = out.indices.sortedBy { out[it].first }; val left = out.minOf { (_, s) -> s.minOf { it.x } }
        val cut = WordCut(out.indices.map { lie.indexOf(it) }, at, owners); val now = lie.map { i -> out[i].second.map { Vec(it.x - left, it.y) } }
        return Recording(String(letters.subList(these.first, these.last + 1).toCharArray()), now, cut).takeIf { it.cut.fits(now) && it.letters.indices.all { i -> it.body(i) != null } }
    }

    // ---------------- its letters ----------------

    /** The piece that is the body of [letter]: the first that is only its own, or else the first it has. Null: it has none. */
    fun body(letter: Int): Int? = (0 until pieces).let { ps -> ps.firstOrNull { owners(it) == setOf(letter) } ?: ps.firstOrNull { letter in owners(it) } }

    /** The ink of [piece], stroke by stroke; where the pen goes on into the next piece, up to where that begins. */
    fun paths(piece: Int): List<List<Vec>> {
        val a = start(piece); val b = end(piece); val last = if (b < size && b !in begins) b + 1 else b
        val at = listOf(a) + begins.filter { it in a + 1 until last } + last
        return at.zipWithNext { x, y -> points.subList(x, y) }
    }

    private fun middleOf(letter: Int): Double? = body(letter)?.let { p -> paths(p).flatten().let { q -> (q.minOf { it.x } + q.maxOf { it.x }) / 2 } }

    /**
     * [letter] as it is kept: its body in one path and the rest of it as marks, in the library's
     * own space. Of a cross that several letters share, each has the part that lies nearest it, so
     * that a t's cross stays as long as a t's. Null when it has too little ink.
     */
    fun letter(letter: Int): Pair<List<Vec>, List<List<Vec>>>? {
        val body = body(letter) ?: return null
        // a T's bar and a dot written in one go with the rest are still its marks
        val (own, small) = paths(body).let { all ->
            val b = all.runningFold(start(body)) { n, p -> n + p.size }
            val whole = all.indices.filter { b[it] in begins && (b[it + 1] in begins || b[it + 1] == size) }
            if (Letters.isSymbol(letters[letter])) all to emptyList() else all.withIndex().partition { (i, p) -> i !in whole || !Layout.isMinor(p) }
                .let { (x, y) -> if (x.isEmpty()) all to emptyList() else x.map { it.value } to y.map { it.value } }
        }
        val ps = own; var seg = ps.flatten()
        if (seg.size < 2) return null
        if (letters[letter].isDigit()) seg = Shape.leftToRight(seg, ps.runningFold(0) { n, p -> n + p.size }.drop(1).dropLast(1).toIntArray()) ?: seg
        val left = seg.minOf { it.x }
        val marks = (0 until pieces).filter { it != body && letter in owners(it) }.flatMap { p ->
            val mids = owners(p).mapNotNull { o -> middleOf(o)?.let { o to it } }
            paths(p).map { path ->
                val near = if (mids.size < 2) path else path.filter { v -> mids.minBy { abs(it.second - v.x) }.first == letter }
                (if (near.size < 2) path else near).map { Vec(it.x - left, it.y) }.let { if (it.size == 1) listOf(it[0], it[0] + Vec(0.01, 0.0)) else it }
            }
        }
        return resampleKeepingCorners(seg.map { Vec(it.x - left, it.y) }, Shape.N) to small.map { p -> p.map { Vec(it.x - left, it.y) } } + marks
    }
}
