package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * Numbers, tidied digit by digit (voidfemme, 1/1). Digits beside each other come out equally
 * tall, standing on the line, with even gaps: much sooner than letters are pulled toward an
 * average, since a digit out of proportion shows more. On the grid every digit of a number has a
 * square of its own, so that digits stand under digits. A digit keeps its shape: it is made larger
 * or smaller as a whole.
 *
 * Like [Cleanup] it moves points without adding or taking any away.
 */
object Digits {
    /** How much of the usual pull is the whole way for digits: at tidying's own settings (0.4) they match entirely. */
    private const val EAGER = 2.5
    /** The most one digit is made larger or smaller to match its neighbours. */
    private const val MOST = 2.2
    /** How much of its square a digit may fill. */
    private const val FILL = 0.92

    fun hasDigit(text: String?): Boolean = text != null && text.any { it.isDigit() } && !Emoji.isEmoji(text)

    /**
     * [a], of a number in [ink], with each digit where it stands by itself: people lift the pen between digits, so
     * when the ink falls into as many parts side by side as there are characters, those are they. Letters are looked for in joined
     * ink, and a digit never seen before is easily cut in the wrong place. [a] as it is when that isn't so, or it all fits already.
     */
    fun apart(ink: WordInk, a: WordAlignment): WordAlignment {
        if (a.letters.size < 2 || a.text.none { it.isDigit() } || a.text.any { it.isLetter() } || a.letters.all { it.status == LetterStatus.GOOD }) return a
        class Side(val from: Int, var to: Int, var lo: Double, var hi: Double)
        val sides = ArrayList<Side>(); val starts = (0 until ink.size).filter { ink.strokeStart[it] } + ink.size
        for ((x, y) in starts.zipWithNext()) {
            val xs = ink.norm.subList(x, y).map { it.x }; val lo = xs.min(); val hi = xs.max(); val last = sides.lastOrNull()
            val over = if (last == null) 0.0 else minOf(hi, last.hi) - max(lo, last.lo)
            if (last != null && over >= 0.35 * max(0.1, minOf(hi - lo, last.hi - last.lo))) { last.to = y; last.lo = minOf(lo, last.lo); last.hi = max(hi, last.hi) } else sides.add(Side(x, y, lo, hi))
        }
        if (sides.size != a.letters.size || sides.zipWithNext().any { (p, q) -> q.lo + q.hi <= p.lo + p.hi }) return a
        return a.copy(letters = a.letters.mapIndexed { i, l -> sides[i].let { s -> if (l.start == s.from && l.end == s.to && l.status != LetterStatus.MISSING) l else l.copy(start = s.from, end = s.to, shapeDistance = null, status = LetterStatus.WEAK) } }, extras = emptyList())
    }

    /** How far digits go, for letters going [strength] of the way. */
    fun eager(strength: Double): Double = (strength * EAGER).coerceIn(0.0, 1.0)

    /** One character of a number: its points ([from] until [to] of the word's ink) and the small strokes that are its own. */
    private class Part(val char: Char, val from: Int, val to: Int, val marks: List<Int>)

    /** A number as written, taken apart into its characters. [ink]: its strokes that the points are counted over; [rest]: its other strokes. */
    class Number private constructor(val ink: List<InkStroke>, val rest: List<InkStroke>, private val parts: List<Part>) {
        private fun box(i: Int, ink: List<InkStroke>, rest: List<InkStroke>): Box {
            val p = parts[i]; val pts = ArrayList<Vec>(p.to - p.from); var at = 0
            for (s in ink) { for ((k, q) in s.points.withIndex()) if (at + k in p.from until p.to) pts.add(q.vec()); at += s.points.size }
            for (m in p.marks) for (q in rest[m].points) pts.add(q.vec())
            return Box.of(pts)!!
        }

        /** How tall each of its digits was written. */
        val heights: List<Double> = parts.indices.filter { parts[it].char.isDigit() }.map { box(it, ink, rest).height }

        /** What came of it: its strokes, and from where to where it stands on the grid. */
        class Set(val strokes: List<InkStroke>, val from: Double?, val to: Double?)

        /**
         * [now]: its strokes as tidied so far, by id; they stand on [base]. Its digits go [even] of the way to [tall], and
         * [stand] of the way onto the line. [cell]: how wide a square is, when each has its own.
         */
        fun set(now: Map<Long, InkStroke>, base: Double, tall: Double, even: Double, stand: Double, cell: Double?): Set? {
            val ink = ink.map { now[it.id] ?: it }; val rest = rest.map { now[it.id] ?: it }
            val b = parts.indices.map { box(it, ink, rest) }
            val digits = parts.indices.filter { parts[it].char.isDigit() }
            val usual = if (digits.isEmpty()) tall else median(digits.map { b[it].height })
            // found in the wrong place: better left alone than pulled out of shape
            if (digits.any { b[it].height < 0.2 * usual || b[it].width > 3 * usual }) return null
            // a power, small and raised, is meant so
            fun own(i: Int) = parts[i].char.isDigit() && !(digits.size > 1 && b[i].height < 0.7 * usual && b[i].maxY < base - 0.35 * usual)
            val k0 = digits.filter { own(it) }.map { lerp(1.0, (tall / max(b[it].height, 1e-6)).coerceIn(1 / MOST, MOST), even) }
            val common = if (k0.isEmpty()) 1.0 else median(k0)
            val k = parts.indices.map { i -> if (own(i)) lerp(1.0, (tall / max(b[i].height, 1e-6)).coerceIn(1 / MOST, MOST), even) else if (parts[i].char.isLetter()) 1.0 else common }

            // where each begins, and how wide it is
            val x = DoubleArray(parts.size); val wide = DoubleArray(parts.size) { k[it] }
            var to: Double? = null
            if (cell != null) {
                val each = max(1.0, ceil(0.6 * tall / cell - 0.15)) * cell
                for (i in parts.indices) {
                    val w = b[i].width * k[i]
                    if (w > FILL * each) wide[i] = k[i] * FILL * each / w
                    x[i] = b[0].minX + (i + 0.5) * each - b[i].width * wide[i] / 2
                }
                to = b[0].minX + parts.size * each
            } else {
                fun pair(i: Int) = own(i - 1) && own(i)
                fun gap(i: Int) = b[i].minX - b[i - 1].maxX
                val gaps = (1 until parts.size).filter { pair(it) }.map { gap(it) }
                val usualGap = if (gaps.isEmpty()) 0.0 else median(gaps).coerceIn(0.06 * tall, 0.4 * tall)
                x[0] = b[0].minX
                for (i in 1 until parts.size) x[i] = x[i - 1] + b[i - 1].width * k[i - 1] + if (pair(i)) lerp(gap(i), usualGap, even) else gap(i)
            }
            fun moved(i: Int, px: Double, py: Double): Vec {
                val foot = if (own(i)) b[i].maxY else base
                return Vec(x[i] + (px - b[i].minX) * wide[i], lerp(foot, base, stand) + (py - foot) * k[i])
            }

            // two digits written in one stroke stay joined: what one does fades into what the other does
            val starts = HashSet<Int>(); run { var at = 0; for (s in ink) { starts.add(at); at += s.points.size } }
            var at = 0; var i = 0
            val out = ArrayList<InkStroke>(ink.size + rest.size)
            for (s in ink) out.add(s.withPoints(s.points.map { p ->
                while (i < parts.lastIndex && at >= parts[i + 1].from) i++
                val part = parts[i]; val n = max(1, part.to - part.from); val t = (at - part.from).toDouble() / n
                var v = moved(i, p.x.toDouble(), p.y.toDouble())
                val other = if (t < 0.25 && i > 0 && part.from !in starts) i - 1 else if (t > 0.75 && i < parts.lastIndex && parts[i + 1].from !in starts) i + 1 else -1
                if (other >= 0) {
                    val w = moved(other, p.x.toDouble(), p.y.toDouble()); val f = 0.5 - 2 * minOf(t, 1 - t).coerceAtLeast(0.0)
                    v = Vec(lerp(v.x, w.x, f), lerp(v.y, w.y, f))
                }
                at++
                p.copy(x = v.x.toFloat(), y = v.y.toFloat())
            }))
            for ((m, s) in rest.withIndex()) {
                val whose = parts.indexOfFirst { m in it.marks }
                out.add(if (whose < 0) s else s.withPoints(s.points.map { p -> moved(whose, p.x.toDouble(), p.y.toDouble()).let { v -> p.copy(x = v.x.toFloat(), y = v.y.toFloat()) } }))
            }
            return Set(out, if (cell != null) b[0].minX else null, to)
        }

        companion object {
            /** [word], which says [text], taken apart as [found] has its letters; null when one of them wasn't found. A single character needs no finding. */
            fun of(word: WordGroup, text: String, found: () -> Pair<WordInk, WordAlignment>?): Number? {
                val said = text.filter { !it.isWhitespace() }
                if (said.isEmpty() || word.strokes.any { it.points.isEmpty() }) return null
                if (said.length == 1) return Number(word.strokes, emptyList(), listOf(Part(said[0], 0, word.strokes.sumOf { it.points.size }, emptyList())))
                val (wi, as0) = found() ?: return null; val a = apart(wi, as0)
                if (wi.strokes.isEmpty() || a.letters.isEmpty() || a.letters.any { it.status == LetterStatus.MISSING || it.end <= it.start }) return null
                val mine = wi.strokes.mapTo(HashSet()) { it.id }; val rest = word.strokes.filter { it.id !in mine }
                // each small stroke goes with the character it is over, or nearest to
                val boxes = a.letters.map { l -> Box.of(wi.points.subList(l.start, minOf(l.end, wi.size))) ?: return null }
                val whose = rest.map { s -> val c = Box.of(s.points.vecs())!!.centerX; boxes.indices.minByOrNull { i -> max(0.0, max(boxes[i].minX - c, c - boxes[i].maxX)) * 1000 + abs(boxes[i].centerX - c) }!! }
                return Number(wi.strokes, rest, a.letters.mapIndexed { i, l -> Part(l.char, l.start, l.end, rest.indices.filter { whose[it] == i }) })
            }
        }
    }

    /**
     * How tall the digits of each of [numbers] are to be, in the order they stand in the writing; null where something
     * else was written. Those with only signs between them match each other, and come [size] of
     * the way to [usual], how tall digits are on the whole page.
     */
    fun tall(numbers: List<Number?>, usual: Double, size: Double): List<Double?> {
        val out = arrayOfNulls<Double>(numbers.size); var i = 0
        while (i < numbers.size) {
            if (numbers[i] == null) { i++; continue }
            var z = i; while (z < numbers.size && numbers[z] != null) z++
            val had = (i until z).flatMap { numbers[it]!!.heights }
            if (had.isNotEmpty()) {
                val h = median(had)
                val t = h * lerp(1.0, (usual / h).coerceIn(1 / Cleanup.MOST_RESIZED, Cleanup.MOST_RESIZED), size)
                for (k in i until z) out[k] = t
            }
            i = z
        }
        return out.toList()
    }
}
