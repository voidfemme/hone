package dev.voidfemme.hone.core

import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Finds the shape a tap means to fill, on a picture of the drawing where every pixel says which stroke
 * is seen there. The shape is what can be reached from the tap over one colour (the bare page is one too).
 *
 * Lines drawn by hand often don't quite meet. So a way through that is narrower than a small gap
 * counts as shut, and when the shape is open to the page round it, wider and wider ones do, up to
 * [most]. What is shut is only the gap: corners narrower than it are still filled to their tips.
 */
class FillRegion(
    /** What is seen at each pixel, row by row: 0 the page, otherwise a stroke's number and 1. */
    private val seen: IntArray, private val w: Int, private val h: Int,
    /** For each stroke, in the order they are painted. */
    private val marks: List<Mark>,
) {
    /** A stroke: its colour, whether it is a line, and half its line's width in pixels. [solid]: a picture, which can't be filled. */
    class Mark(val colour: Int, val line: Boolean, val half: Float, val solid: Boolean = false)

    /** Why there is nothing to fill, when there isn't. */
    enum class No { OPEN, PICTURE, SMALL }

    /** What was found. [on]: the strokes seen in it, which it covers; [by]: those seen round it. In order. */
    inner class Found internal constructor(private val inside: BooleanArray, private val free: BooleanArray, val on: List<Int>, val by: List<Int>, private val share: Double) {
        /** The one stroke it is all of, as far as that is seen: filling it again is giving that stroke another colour. */
        val whole: Int? get() = on.singleOrNull()?.takeIf { share >= ALL }

        /** The widest place it was held shut though no line does: its left, top, right and bottom in pixels. Null when lines hold it all round. */
        fun gap(): FloatArray? {
            val been = BooleanArray(inside.size); var best: IntArray? = null; var most = 0; val line = IntList()
            for (i in inside.indices) if (!been[i] && open(i)) {
                line.clear(); line.add(i); been[i] = true; var k = 0
                val b = intArrayOf(i % w, i / w, i % w, i / w)
                while (k < line.size) {
                    val j = line[k++]; val x = j % w; val y = j / w
                    b[0] = minOf(b[0], x); b[1] = minOf(b[1], y); b[2] = maxOf(b[2], x); b[3] = maxOf(b[3], y)
                    near(j, true) { if (!been[it] && open(it)) { been[it] = true; line.add(it) } }
                }
                if (line.size > most) { most = line.size; best = b }
            }
            return best?.let { floatArrayOf(it[0].toFloat(), it[1].toFloat(), it[2] + 1f, it[3] + 1f) }
        }
        /** On the picture's own edge it is open too: nothing drawn is further out. */
        private fun open(i: Int) = inside[i] && (i % w == 0 || i % w == w - 1 || i < w || i >= w * (h - 1) || around(i) { free[it] && !inside[it] })

        /**
         * Its edges, in pixels. It goes in the pile before stroke [under]: there it reaches in under the
         * lines round it to their middles, so no page shows between, and lines behind it are barely touched.
         */
        fun rings(under: Int): List<List<Vec>> {
            val all = inside.copyOf()
            val reach = FloatArray(marks.size) { if (it >= under) maxOf(1.5f, marks[it].half) else 1f }
            // out from the edge, a pixel at a time
            var edge = IntList(); var next = IntList()
            for (i in all.indices) if (all[i] && around(i) { !all[it] }) edge.add(i)
            var d = 1
            while (edge.size > 0) {
                next.clear()
                for (k in 0 until edge.size) near(edge[k], d % 2 == 0) { n ->
                    if (!all[n]) { val s = seen[n]; if (s > 0 && d <= reach[s - 1]) { all[n] = true; next.add(n) } }
                }
                val t = edge; edge = next; next = t; d++
            }
            return Edges.of(all, w, h)
        }
    }

    private val kinds = HashMap<Pair<Int, Boolean>, Int>()
    /** For each number in [seen], its colour as a small number; the page is 0, a filled shape isn't the lines of its colour, and each picture is one of its own. */
    private val kind = IntArray(marks.size + 1).also { k -> marks.forEachIndexed { i, m -> k[i + 1] = if (m.solid) -1 - i else kinds.getOrPut(m.colour to m.line) { kinds.size + 1 } } }

    var no: No? = null; private set

    /**
     * The shape at ([x], [y]). [aim]: a tap on a lone line means what is beside it, this near.
     * [small]: a gap this narrow is always shut; [most]: the widest that is, when nothing else holds the shape. All in pixels.
     */
    fun at(x: Float, y: Float, aim: Float, small: Float, most: Float): Found? {
        no = null
        var from = x.toInt().coerceIn(0, w - 1) + y.toInt().coerceIn(0, h - 1) * w
        if (seen[from] > 0 && marks[seen[from] - 1].solid) { no = No.PICTURE; return null }
        from = beside(from, aim)
        val mine = kind[seen[from]]
        val free = BooleanArray(seen.size) { kind[seen[it]] == mine }
        val far = distances(free)
        var r = small / 2
        while (true) {
            val got = held(from, free, far, (r * 3).toInt(), r > small / 2)
            if (got != null) return found(got, free)
            if (r >= most / 2) break
            r = minOf(r * 1.5f + 1f, most / 2)
        }
        // too narrow everywhere for that, such as between two lines close together: only if it is shut as it is
        val got = held(from, free, far, 0, false)
        if (got != null) return found(got, free)
        no = No.OPEN
        return null
    }

    private fun found(inside: BooleanArray, free: BooleanArray): Found? {
        var size = 0
        val on = BooleanArray(marks.size + 1); val by = BooleanArray(marks.size + 1)
        for (i in inside.indices) if (inside[i]) { size++; on[seen[i]] = true; near(i, true) { if (!free[it]) by[seen[it]] = true } }
        if (size < 9) { no = No.SMALL; return null }
        val ons = (1..marks.size).filter { on[it] }.map { it - 1 }
        val share = if (ons.size == 1) size.toDouble() / seen.count { it == ons[0] + 1 } else 0.0
        return Found(inside, free, ons, (1..marks.size).filter { by[it] }.map { it - 1 }, share)
    }

    /** [from], or when that is on a line that isn't part of a patch of lines, the nearest place that is off it. */
    private fun beside(from: Int, aim: Float): Int {
        val s = seen[from]
        if (s == 0 || !marks[s - 1].line) return from
        val half = marks[s - 1].half; val k = kind[s]
        val x0 = from % w; val y0 = from / w
        // how thick the colour is hereabouts: from any place near, the nearest of another colour
        val look = ceil(half + 1).toInt(); val far = ceil(1.5f * half + 3).toInt()
        fun other(x: Int, y: Int, most: Int): Double {
            var best = Double.MAX_VALUE
            for (v in maxOf(0, y - most)..minOf(h - 1, y + most)) for (u in maxOf(0, x - most)..minOf(w - 1, x + most))
                if (kind[seen[u + v * w]] != k) best = minOf(best, hypot((u - x).toDouble(), (v - y).toDouble()))
            return best
        }
        val step = maxOf(1, look / 4)
        for (y in y0 - look..y0 + look step step) for (x in x0 - look..x0 + look step step)
            if (x in 0 until w && y in 0 until h && kind[seen[x + y * w]] == k && other(x, y, far) > 1.4 * half + 1.5) return from
        val reach = ceil(aim + 2 * half).toInt()
        var best = from; var least = Double.MAX_VALUE
        for (y in maxOf(0, y0 - reach)..minOf(h - 1, y0 + reach)) for (x in maxOf(0, x0 - reach)..minOf(w - 1, x0 + reach)) {
            val o = seen[x + y * w]; if (kind[o] == k || o > 0 && marks[o - 1].let { it.line || it.solid }) continue
            val d = hypot((x - x0).toDouble(), (y - y0).toDouble()); if (d < least) { least = d; best = x + y * w }
        }
        return best
    }

    /** How far each pixel of [free] is from one that isn't, in thirds of a pixel (chamfer 3-4). The picture's own edge holds nothing in. */
    private fun distances(free: BooleanArray): IntArray {
        val d = IntArray(free.size) { if (free[it]) FAR else 0 }
        for (y in 0 until h) for (x in 0 until w) {
            val i = x + y * w; var v = d[i]; if (v == 0) continue
            if (x > 0) v = minOf(v, d[i - 1] + 3)
            if (y > 0) { v = minOf(v, d[i - w] + 3); if (x > 0) v = minOf(v, d[i - w - 1] + 4); if (x < w - 1) v = minOf(v, d[i - w + 1] + 4) }
            d[i] = v
        }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
            val i = x + y * w; var v = d[i]; if (v == 0) continue
            if (x < w - 1) v = minOf(v, d[i + 1] + 3)
            if (y < h - 1) { v = minOf(v, d[i + w] + 3); if (x < w - 1) v = minOf(v, d[i + w + 1] + 4); if (x > 0) v = minOf(v, d[i + w - 1] + 4) }
            d[i] = v
        }
        return d
    }

    /**
     * What [from] is in when only places further than [r] from every line can be passed, with the narrower
     * places round it that lead nowhere else; null when that is open to the picture's edge, or there is no
     * such place. [wide]: gaps wider than the small ones are being shut, so rooms beyond a neck are part of it.
     */
    private fun held(from: Int, free: BooleanArray, far: IntArray, r: Int, wide: Boolean): BooleanArray? {
        val label = IntArray(free.size)
        var line = IntList()
        // the nearest open place, going over free ones
        var start = -1
        run {
            val been = BooleanArray(free.size); been[from] = true; line.add(from); var k = 0
            while (k < line.size) {
                val i = line[k++]
                if (far[i] > r) { start = i; break }
                near(i, false) { if (free[it] && !been[it]) { been[it] = true; line.add(it) } }
            }
        }
        if (start < 0) return null
        fun room(first: Int, name: Int): Int {   // its size, or -1 when it reaches the picture's edge
            line.clear(); line.add(first); label[first] = name; var k = 0; var open = false
            while (k < line.size) {
                val i = line[k++]
                val x = i % w; if (x == 0 || x == w - 1 || i < w || i >= w * (h - 1)) { open = true; if (name == 1) return -1 }
                near(i, false) { if (label[it] == 0 && far[it] > r) { label[it] = name; line.add(it) } }
            }
            return if (open) -1 else line.size
        }
        val size = room(start, 1)
        if (size < 0) return null
        if (r == 0) return BooleanArray(free.size) { label[it] == 1 }
        val sizes = arrayListOf(0, size)
        for (i in far.indices) if (far[i] > r && label[i] == 0) sizes.add(room(i, sizes.size))
        // the narrow places go to whichever room they widen toward, so two rooms meet at the narrowest of the gap between them
        val at = Array(r + 1) { IntList() }
        for (i in label.indices) if (label[i] != 0 && around(i) { free[it] && label[it] == 0 }) at[r].add(i)
        val meets = HashSet<Long>()
        var level = r
        while (level >= 0) {
            val l = at[level]
            if (l.size == 0) { level--; continue }
            val i = l.pop(); val mine = label[i]
            near(i, false) { n ->
                if (!free[n]) return@near
                if (label[n] == 0) { label[n] = mine; at[minOf(level, far[n])].add(n) }
                else if (label[n] != mine) meets.add(minOf(label[n], mine).toLong() shl 32 or maxOf(label[n], mine).toLong())
            }
        }
        // rooms that are only the rest of this one
        val part = BooleanArray(sizes.size); part[1] = true
        var more = true
        while (more) {
            more = false
            for (m in meets) {
                val a = (m shr 32).toInt(); val b = m.toInt()
                val o = if (part[a] && !part[b]) b else if (part[b] && !part[a]) a else continue
                if (sizes[o] >= 0 && (wide || sizes[o] <= NOOK * size)) { part[o] = true; more = true }
            }
        }
        return BooleanArray(free.size) { part[label[it]] }
    }

    /** The pixels beside [i]; with [corners] the ones at its corners too. */
    private inline fun near(i: Int, corners: Boolean, f: (Int) -> Unit) {
        val x = i % w; val l = x > 0; val r = x < w - 1; val u = i >= w; val d = i < w * (h - 1)
        if (l) f(i - 1); if (r) f(i + 1); if (u) f(i - w); if (d) f(i + w)
        if (corners) { if (l && u) f(i - w - 1); if (r && u) f(i - w + 1); if (l && d) f(i + w - 1); if (r && d) f(i + w + 1) }
    }
    private inline fun around(i: Int, f: (Int) -> Boolean): Boolean { near(i, false) { if (f(it)) return true }; return false }

    private class IntList {
        private var a = IntArray(256); var size = 0; private set
        operator fun get(i: Int) = a[i]
        fun add(v: Int) { if (size == a.size) a = a.copyOf(2 * size); a[size++] = v }
        fun pop() = a[--size]
        fun clear() { size = 0 }
    }

    private companion object {
        const val FAR = Int.MAX_VALUE / 4
        /** This much of what is seen of a stroke is all of it. */
        const val ALL = 0.97
        /** A room past a small gap, this much smaller, is a nook of the one tapped. */
        const val NOOK = 0.02
    }
}
