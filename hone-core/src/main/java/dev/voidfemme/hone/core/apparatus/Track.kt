package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A line of any shape, as places [GAP] or so apart along it, for a [Track] to run on. */
class Way(raw: List<Vec2>) {
    val closed: Boolean
    private val at: Array<Vec2>
    /** Its length, and the length between two places. */
    val long: Float
    private val gap: Float

    init {
        val p = ArrayList<Vec2>(raw.size); for (q in raw) if (p.isEmpty() || p.last().distanceTo(q) > 1e-3f) p += q
        var whole = 0f; for (i in 1 until p.size) whole += p[i].distanceTo(p[i - 1])
        // ends that meet, or nearly, make it one line all the way round
        closed = p.size > 3 && p.first().distanceTo(p.last()) <= minOf(ENDS, whole / 20)
        if (closed && p.first() != p.last()) { whole += p.first().distanceTo(p.last()); p += p.first() }
        long = whole
        val n = (whole / GAP).toInt().coerceIn(1, MOST); gap = whole / n
        val out = ArrayList<Vec2>(n + 1); var i = 1; var done = 0f
        for (k in 0..n) {
            val want = k * gap
            while (i < p.size - 1 && done + p[i].distanceTo(p[i - 1]) < want) { done += p[i].distanceTo(p[i - 1]); i++ }
            out += if (p.size < 2) p.firstOrNull() ?: Vec2.Zero else p[i - 1].lerp(p[i], ((want - done) / p[i].distanceTo(p[i - 1])).coerceIn(0f, 1f))
        }
        at = out.toTypedArray()
    }

    private fun wrap(s: Float) = if (closed) s - floor(s / long) * long else s.coerceIn(0f, long)
    fun at(s: Float): Vec2 { val k = wrap(s) / gap; val i = k.toInt().coerceIn(0, at.size - 2); return at[i].lerp(at[i + 1], k - i) }
    /** Which way it goes at [s], over a few dp of it: a hand's tremble doesn't turn it. */
    fun toward(s: Float): Vec2 = (at(s + SMOOTH) - at(s - SMOOTH)).normalized()

    /** From the least to the most it reaches, across and down. */
    val span: Pair<Vec2, Vec2> by lazy { Vec2(at.minOf { it.x }, at.minOf { it.y }) to Vec2(at.maxOf { it.x }, at.maxOf { it.y }) }

    /** How far along it is nearest [q], and how far off that is. */
    fun nearest(q: Vec2): Pair<Float, Float> {
        var best = Float.MAX_VALUE; var s = 0f
        for (i in 0 until at.size - 1) { val (t, d) = onto(i, q); if (d < best) { best = d; s = (i + t) * gap } }
        return s to best
    }
    private fun onto(i: Int, q: Vec2): Pair<Float, Float> {
        val a = at[i]; val v = at[i + 1] - a; val l = v.dot(v); val t = if (l < 1e-9f) 0f else ((q - a).dot(v) / l).coerceIn(0f, 1f)
        return t to hypot(a.x + v.x * t - q.x, a.y + v.y * t - q.y)
    }

    /** From [s], downhill to the place nearest [q] without leaving this part of the line, even where another part of it passes closer. */
    fun follow(s: Float, q: Vec2): Float {
        var t = s; var step = 16f
        var d = at(t).distanceTo(q)
        while (step > 0.02f) {
            val up = at(t + step).distanceTo(q); val down = at(t - step).distanceTo(q)
            if (up < d && up <= down) { t = wrap(t + step); d = up } else if (down < d) { t = wrap(t - step); d = down } else step /= 2
        }
        return t
    }

    /** The way from [a] to [b], signed: the short way round when it is closed. */
    fun between(a: Float, b: Float): Float { val d = b - a; return if (!closed) d else d - (d / long).roundToInt() * long }

    private fun lean(s: Float, from: Vec2) = (from - at(s)).dot(toward(s))
    /** The place nearest [s] whose line to [from] is square to the curve: a circle round [from] touches it there. Null: none. */
    fun foot(from: Vec2, s: Float): Float? {
        val l0 = lean(s, from); if (abs(l0) < 1e-3f) return wrap(s)
        var up = l0; var down = l0; var k = 1
        while (k * gap <= long) {
            val a = s + k * gap; val b = s - k * gap
            if (closed || a <= long) { val x = lean(a, from); if ((x >= 0f) != (up >= 0f)) return root(a - gap, a, from); up = x }
            if (closed || b >= 0f) { val x = lean(b, from); if ((x >= 0f) != (down >= 0f)) return root(b, b + gap, from); down = x }
            k++
        }
        return null
    }
    private fun root(a: Float, b: Float, from: Vec2): Float {
        var lo = a; var hi = b; val s = lean(lo, from) >= 0f
        repeat(16) { val m = (lo + hi) / 2; if ((lean(m, from) >= 0f) == s) lo = m else hi = m }
        return wrap((lo + hi) / 2)
    }

    companion object {
        const val GAP = 2f
        const val MOST = 6000
        const val ENDS = 4f
        const val SMOOTH = 5f
    }
}

/**
 * A line on the page as a rail (an experiment): ink, a construction line, or what a chain is about to draw.
 * [id] is its number among the rails, below [PivotChain.HOST]; [off] is where [way]'s own (0, 0) is now.
 * A pivot's tip meets it where the pivot's circle touches it.
 */
class Track(val id: Int, val way: Way, val off: Vec2, /** The pen may draw along it without a tip on it. */ val open: Boolean) : PivotChain.Rail() {
    override val mark: Vec2? get() = null
    override val sides get() = IntArray(0)
    override fun meet(from: Vec2, side: Int): Vec2? = way.foot(from - off, side / FINE)?.let { way.at(it) + off }
    /** The meeting from [from] nearest [near], as a side and a place. */
    fun touching(from: Vec2, near: Vec2): Pair<Int, Vec2>? = way.foot(from - off, way.nearest(near - off).first)?.let { sideAt(it) to way.at(it) + off }
    private fun sideAt(s: Float) = (s * FINE).roundToInt()
    /** The side that says the same meeting from where the dot is now, so that it is never far to look for. */
    fun sideNow(from: Vec2, side: Int): Int = way.foot(from - off, side / FINE)?.let(::sideAt) ?: side
    private fun s(q: Vec2) = way.nearest(q - off).first
    override fun project(q: Vec2): Vec2? = way.at(s(q)) + off
    override fun follow(from: Vec2, q: Vec2): Vec2? = way.at(way.follow(s(from), q - off)) + off
    override fun distance(q: Vec2) = way.nearest(q - off).second
    override fun near(q: Vec2, at: Vec2) = abs(way.between(s(q), s(at))) < NEAR
    override fun beyond(q: Vec2) = false
    /** The places on the way from [a] to [b], both on it and left out. */
    fun along(a: Vec2, b: Vec2, gap: Float): List<Vec2> {
        val from = s(a); val d = way.between(from, s(b)); val n = (abs(d) / gap).toInt()
        return (1 until n).map { way.at(from + d * it / n) + off }
    }

    private companion object { const val FINE = 16f; const val NEAR = 40f }
}

/** Where a chain finds the lines on the page. */
interface Tracks {
    /** Every line passing within [reach] of [at]. */
    fun near(at: Vec2, reach: Float): List<Track>
    /** The line with this number, where it is now, or null when it has gone. */
    fun track(id: Int): Track?
    /** The curve of the string whose first pin is [lead], as a rail ([StringRails]), or null; and which string a rail is, or null. */
    fun loop(lead: Int): Track? = null
    fun lead(id: Int): Int? = null
    /** The number of the rail that is what the linked chain from [lead] on draws, or null; and which chain draws a rail, or null. */
    fun curve(lead: Int): Int? = null
    fun turns(id: Int): Int? = null
}
