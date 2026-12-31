package dev.voidfemme.hone.core.wiki

/** What two lists have in common, in order: the shortest way from one to the other (Myers, 1986). */
object Diff {
    /** Past this many differences the rest is taken as changed: nobody reads such a comparison, and it would take long. */
    private const val MOST = 3000

    /** Pairs of places in [a] and [b] that are the same, going up in both. */
    fun <T> same(a: List<T>, b: List<T>): List<Pair<Int, Int>> {
        val names = HashMap<T, Int>()
        fun ints(l: List<T>) = IntArray(l.size) { i -> names.getOrPut(l[i]) { names.size } }
        return same(ints(a), ints(b))
    }

    fun same(a: IntArray, b: IntArray): List<Pair<Int, Int>> {
        var s = 0
        while (s < a.size && s < b.size && a[s] == b[s]) s++
        var e = 0
        while (e < a.size - s && e < b.size - s && a[a.size - 1 - e] == b[b.size - 1 - e]) e++
        val out = ArrayList<Pair<Int, Int>>(minOf(a.size, b.size))
        for (i in 0 until s) out.add(i to i)
        for ((i, j) in middle(a.copyOfRange(s, a.size - e), b.copyOfRange(s, b.size - e))) out.add(i + s to j + s)
        for (i in e downTo 1) out.add(a.size - i to b.size - i)
        return out
    }

    private fun middle(a: IntArray, b: IntArray): List<Pair<Int, Int>> {
        val n = a.size; val m = b.size
        if (n == 0 || m == 0) return emptyList()
        val max = minOf(n + m, MOST)
        val v = IntArray(2 * max + 3); val o = max + 1
        val kept = ArrayList<IntArray>()
        for (d in 0..max) {
            kept.add(v.copyOfRange(o - d - 1, o + d + 2))
            var k = -d
            while (k <= d) {
                var x = if (k == -d || k != d && v[o + k - 1] < v[o + k + 1]) v[o + k + 1] else v[o + k - 1] + 1
                var y = x - k
                while (x < n && y < m && a[x] == b[y]) { x++; y++ }
                v[o + k] = x
                if (x >= n && y >= m) return back(kept, n, m, d)
                k += 2
            }
        }
        return emptyList()
    }

    private fun back(kept: List<IntArray>, n: Int, m: Int, last: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var x = n; var y = m
        for (d in last downTo 0) {
            val v = kept[d]; val o = d + 1   // as it was before step d
            val k = x - y
            val from = if (k == -d || k != d && v[o + k - 1] < v[o + k + 1]) k + 1 else k - 1
            val px = if (d == 0) 0 else v[o + from]; val py = if (d == 0) 0 else px - from
            while (x > px && y > py && (d == 0 || x > (if (from == k + 1) px else px + 1))) { x--; y--; out.add(x to y) }
            x = px; y = py
        }
        return out.reversed()
    }
}

/** Two texts that both came from a third, put together a word at a time. */
object Merge {
    /** A part of the outcome: [text], or, where both changed the same words, what each has there. */
    sealed class Part {
        data class Same(val text: String) : Part()
        data class Clash(val base: String, val here: String, val there: String) : Part()
    }
    enum class Pick { HERE, THERE, BOTH }

    private val pieces = rx("\\n|[^\\s]+|[ \\t\\x0B\\f\\r]+")
    private fun split(t: String) = pieces.findAll(t).map { it.value }.toList()

    fun parts(base: String, here: String, there: String): List<Part> {
        if (here == there || base == there) return listOf(Part.Same(here))
        if (base == here) return listOf(Part.Same(there))
        val o = split(base); val a = split(here); val b = split(there)
        val toA = IntArray(o.size) { -1 }; val toB = IntArray(o.size) { -1 }
        for ((i, j) in Diff.same(o, a)) toA[i] = j
        for ((i, j) in Diff.same(o, b)) toB[i] = j
        val out = ArrayList<Part>(); val run = StringBuilder()
        fun flush() { if (run.isNotEmpty()) { out.add(Part.Same(run.toString())); run.clear() } }
        var i = 0; var x = 0; var y = 0
        while (true) {
            // up to the next piece all three have
            var k = i
            while (k < o.size && !(toA[k] >= 0 && toB[k] >= 0)) k++
            val ax = if (k < o.size) toA[k] else a.size; val by = if (k < o.size) toB[k] else b.size
            if (k > i || ax > x || by > y) {
                val w = o.subList(i, k).joinToString(""); val h = a.subList(x, ax).joinToString(""); val t = b.subList(y, by).joinToString("")
                when {
                    h == t || t == w -> run.append(h)
                    h == w -> run.append(t)
                    else -> { flush(); out.add(Part.Clash(w, h, t)) }
                }
            }
            if (k >= o.size) break
            run.append(o[k]); i = k + 1; x = ax + 1; y = by + 1
        }
        flush()
        return out
    }

    /** The outcome with [picks] made, one for each clash; null while some are still to be made. */
    fun text(parts: List<Part>, picks: List<Pick>): String? {
        if (parts.count { it is Part.Clash } > picks.size) return null
        var n = 0
        return parts.joinToString("") { p ->
            when (p) {
                is Part.Same -> p.text
                is Part.Clash -> when (picks[n++]) {
                    Pick.HERE -> p.here
                    Pick.THERE -> p.there
                    Pick.BOTH -> p.here + (if (p.here.isEmpty() || p.there.isEmpty() || p.here.last().isWhitespace() || p.there.first().isWhitespace()) "" else " ") + p.there
                }
            }
        }
    }
}
