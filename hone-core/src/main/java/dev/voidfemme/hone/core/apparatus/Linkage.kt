package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Two tips on one dot (an experiment): the arms round that dot stop being gears and become rods
 * of fixed length, as in a four-bar linkage, a pantograph or Peaucellier's. Dots no tip reaches
 * stay where they are; the rest go wherever every rod still reaches. A pen takes hold of any
 * moving dot or tip, and it goes as near the pen as the rods allow: where they allow nothing, it stops.
 *
 * A piece's own arrow, when its tip is on nothing, is fixed to a rod that reaches its dot and draws;
 * pushed into its dot, the dot itself draws. An arrow between two dots hinges at its dot unless it is
 * fixed there ([ChainPivot.hold]).
 */
internal class Linkage(private val chain: PivotChain, any: ChainPivot) {
    /** A place that moves with node [n] and, turning with it, the rod from [m] to [n]: [al] along that rod on from [n], [be] square to it, in its lengths. */
    class Spot(val n: Int, val m: Int, val al: Double, val be: Double)
    private class Rod(val i: Int, val j: Int, val long: Double)

    val pieces: List<ChainPivot> = chain.web(any).toList()
    private val roots = pieces.map { it.stem ?: it.id }.distinct()
    private val still = BooleanArray(roots.size) { k -> pieces.none { it.next == roots[k] } || chain.held(chain.byId(roots[k])!!) }
    private var x = DoubleArray(roots.size * 2).also { x -> roots.forEachIndexed { k, id -> chain.byId(id)!!.centre.value.let { x[2 * k] = it.x.toDouble(); x[2 * k + 1] = it.y.toDouble() } } }
    private val slot = IntArray(roots.size).also { s -> var n = 0; for (k in s.indices) s[k] = if (still[k]) -1 else n++ }
    private val free = still.count { !it } * 2
    private val rods = ArrayList<Rod>()
    private val stiff = ArrayList<Pair<Spot, Int>>()
    /** What draws: the pieces whose arrows end nowhere, and where each draws. */
    val pens = ArrayList<Pair<ChainPivot, Spot>>()

    private fun node(p: ChainPivot) = roots.indexOf(p.stem ?: p.id)

    init {
        for (p in pieces) {
            val n = node(p); val to = p.next?.let { roots.indexOf(it) }
            val on = chain.heldBy(p)?.let(::node)
            if (to != null && to >= 0) {
                rods += Rod(n, to, hypot(x[2 * n] - x[2 * to], x[2 * n + 1] - x[2 * to + 1]))
                if (on != null) stiff += spot(n, on, x[2 * to], x[2 * to + 1]) to to
            } else if (p.next == null && on != null) pens += p to (if (p.folded) Spot(n, n, 0.0, 0.0) else chain.tip(p).let { spot(n, on, it.x.toDouble(), it.y.toDouble()) })
        }
    }

    private fun spot(n: Int, m: Int, px: Double, py: Double): Spot {
        val ux = x[2 * n] - x[2 * m]; val uy = x[2 * n + 1] - x[2 * m + 1]; val l = ux * ux + uy * uy
        if (l < 1e-6) return Spot(n, n, 0.0, 0.0)
        val vx = px - x[2 * n]; val vy = py - x[2 * n + 1]
        return Spot(n, m, (vx * ux + vy * uy) / l, (vy * ux - vx * uy) / l)
    }

    fun at(s: Spot): Vec2 { val (a, b) = xy(s); return Vec2(a.toFloat(), b.toFloat()) }
    private fun xy(s: Spot): Pair<Double, Double> {
        val ux = x[2 * s.n] - x[2 * s.m]; val uy = x[2 * s.n + 1] - x[2 * s.m + 1]
        return x[2 * s.n] + s.al * ux - s.be * uy to x[2 * s.n + 1] + s.al * uy + s.be * ux
    }

    /** What the pen at [at] can take hold of: a dot that moves, or a tip that draws. */
    fun grip(at: Vec2, reach: Float): Spot? =
        (pens.map { it.second } + roots.indices.filter { !still[it] }.map { Spot(it, it, 0.0, 0.0) }).filter { !still[it.n] || it.n != it.m }
            .map { it to at(it).distanceTo(at) }.filter { it.second <= reach }.minByOrNull { it.second }?.first

    /** The rows of [s]'s place against every coordinate that can move. */
    private fun rows(s: Spot): Pair<DoubleArray, DoubleArray> {
        val a = DoubleArray(free); val b = DoubleArray(free)
        fun put(k: Int, along: Double, square: Double) { val c = slot[k]; if (c >= 0) { a[2 * c] += along; a[2 * c + 1] -= square; b[2 * c] += square; b[2 * c + 1] += along } }
        put(s.n, 1.0, 0.0)
        if (s.n != s.m) { put(s.n, s.al, s.be); put(s.m, -s.al, -s.be) }
        return a to b
    }

    /** How far, dp, the worst rod is from its length. */
    private fun off(): Double = max(rods.maxOfOrNull { abs(hypot(x[2 * it.i] - x[2 * it.j], x[2 * it.i + 1] - x[2 * it.j + 1]) - it.long) } ?: 0.0,
        stiff.maxOfOrNull { (s, j) -> xy(s).let { (a, b) -> hypot(a - x[2 * j], b - x[2 * j + 1]) } } ?: 0.0)

    /** One step toward every rod reaching, and [g] being at ([px], [py]) as hard as [w] says. */
    private fun settle(g: Spot, px: Double, py: Double, w: Double) {
        val rows = ArrayList<DoubleArray>(); val miss = ArrayList<Double>()
        for (r in rods) {
            val dx = x[2 * r.i] - x[2 * r.j]; val dy = x[2 * r.i + 1] - x[2 * r.j + 1]; val l = max(hypot(dx, dy), 1e-6)
            val a = DoubleArray(free); val i = slot[r.i]; val j = slot[r.j]
            if (i >= 0) { a[2 * i] += dx / l; a[2 * i + 1] += dy / l }
            if (j >= 0) { a[2 * j] -= dx / l; a[2 * j + 1] -= dy / l }
            rows += a; miss += l - r.long
        }
        for ((s, j) in stiff) {
            val (a, b) = rows(s); val c = slot[j]; if (c >= 0) { a[2 * c] -= 1.0; b[2 * c + 1] -= 1.0 }
            val (sx, sy) = xy(s); rows += a; miss += sx - x[2 * j]; rows += b; miss += sy - x[2 * j + 1]
        }
        val n = free + rows.size
        val m = Array(n) { DoubleArray(n + 1) }
        for (i in 0 until free) m[i][i] = 1.0
        if (w > 0) {
            val (gx, gy) = rows(g); val (cx, cy) = xy(g)
            for (i in 0 until free) { for (j in 0 until free) m[i][j] += w * (gx[i] * gx[j] + gy[i] * gy[j]); m[i][n] = w * (gx[i] * (px - cx) + gy[i] * (py - cy)) }
        }
        for ((k, r) in rows.withIndex()) { val q = free + k; for (i in 0 until free) { m[i][q] = r[i]; m[q][i] = r[i] }; m[q][q] = -1e-7; m[q][n] = -miss[k] }
        val d = solve(m) ?: return
        for (k in roots.indices) { val c = slot[k]; if (c >= 0) { x[2 * k] += d[2 * c].coerceIn(-MOST, MOST); x[2 * k + 1] += d[2 * c + 1].coerceIn(-MOST, MOST) } }
    }

    private fun solve(m: Array<DoubleArray>): DoubleArray? {
        val n = m.size
        for (c in 0 until n) {
            val p = (c until n).maxByOrNull { abs(m[it][c]) }!!
            if (abs(m[p][c]) < 1e-12) return null
            val t = m[c]; m[c] = m[p]; m[p] = t
            for (r in c + 1 until n) { val f = m[r][c] / m[c][c]; if (f != 0.0) for (k in c..n) m[r][k] -= f * m[c][k] }
        }
        val out = DoubleArray(n)
        for (r in n - 1 downTo 0) { var s = m[r][n]; for (k in r + 1 until n) s -= m[r][k] * out[k]; out[r] = s / m[r][r]; if (!out[r].isFinite()) return null }
        return out
    }

    /** [g] goes to [pen], or as near as the rods let it; [each] after every small step on the way. */
    fun pull(g: Spot, pen: Vec2, each: () -> Unit) {
        var step = STEP; var n = 0
        while (n++ < 400) {
            val was = x.copyOf(); val (cx, cy) = xy(g)
            val dx = pen.x - cx; val dy = pen.y - cy; val far = hypot(dx, dy)
            if (far < 0.02) return
            val k = minOf(1.0, step / far); val wx = cx + dx * k; val wy = cy + dy * k
            repeat(5) { settle(g, wx, wy, PULL) }
            for (i in 0 until 6) { if (off() < TRUE / 10) break; settle(g, 0.0, 0.0, 0.0) }
            val (nx, ny) = xy(g)
            val jump = x.indices.maxOf { abs(x[it] - was[it]) }
            // no place where every rod reaches, or only by jumping to another: a smaller step, and then it stops there
            if (off() > TRUE || jump > MOST) { x = was; step /= 2; if (step < 0.05) return; continue }
            if (far - hypot(pen.x - nx, pen.y - ny) < 0.004) { x = was; return }
            each()
            step = minOf(STEP, step * 2)
        }
    }

    /** The pieces go where the rods have them. */
    fun place() {
        for (p in pieces) { val k = node(p); if (!still[k]) p.centre.snap(Vec2(x[2 * k].toFloat(), x[2 * k + 1].toFloat())) }
        for ((p, s) in pens) if (!p.folded) p.arm.angle = (at(s) - p.centre.value).takeIf { it.length() > 1e-3f }?.angle() ?: p.arm.angle
        for (p in pieces) p.arm.shown.snap(chain.tip(p))
    }

    companion object {
        const val STEP = 1.5
        /** The furthest a dot may go in one step: more is a jump to another way the rods could stand. */
        const val MOST = 14.0
        const val PULL = 400.0
        /** A rod's length is kept to this, dp. */
        const val TRUE = 0.01
    }
}

/** The pen holding a linkage by a dot or a tip: everything moves with it, and every free arrow draws. */
class LinkRide internal constructor(chain: PivotChain, held: ChainPivot, private val rods: Linkage, private val grip: Linkage.Spot) : PivotChain.PenRide {
    override val on = held.id
    override val path = listOf(held.id)
    private val lines = rods.pens.map { arrayListOf(rods.at(it.second)) }
    override val points: List<Vec2> get() = lines.firstOrNull() ?: emptyList()
    override val more: List<List<Vec2>> get() = lines.drop(1)
    override fun move(pen: Vec2) {
        rods.pull(grip, pen) {
            rods.pens.forEachIndexed { i, (_, s) -> val q = rods.at(s); val l = lines[i]; if (l.size < PivotChain.MOST_INK && l.last().distanceTo(q) > 0.25f) l += q }
        }
        rods.place()
    }
}
