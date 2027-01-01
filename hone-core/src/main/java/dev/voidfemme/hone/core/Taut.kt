package dev.voidfemme.hone.core

import kotlin.math.hypot

/**
 * A stroke pulled taut: a slack string lying in the shape it was written in, whose two ends are
 * drawn apart to their places on a line. The slack runs out of it, loops and all, and it is
 * straight. Worked out once, to be played.
 */
object Taut {
    /** Points along the string, and steps from written to straight. */
    const val POINTS = 48
    const val STEPS = 54
    /** How much of its speed the string keeps from one step to the next. */
    private const val KEEPS = 0.86
    private const val ROUNDS = 60
    private const val SNAP = 0.85

    /**
     * [path] drawn out to lie from [from] to [to]: [STEPS] + 1 pictures of it, each its [POINTS]
     * points as x, y, x, y... The first is the path, the last the straight line.
     */
    fun frames(path: List<Vec>, from: Vec, to: Vec): List<FloatArray> {
        val s = cumulative(path); val long = s.last()
        val x = DoubleArray(POINTS); val y = DoubleArray(POINTS); var j = 0
        for (i in 0 until POINTS) {
            val d = long * i / (POINTS - 1)
            while (j < path.size - 2 && s[j + 1] < d) j++
            val a = path[j]; val b = path[minOf(j + 1, path.lastIndex)]; val step = s[minOf(j + 1, path.lastIndex)] - s[j]
            val u = if (step > 0) ((d - s[j]) / step).coerceIn(0.0, 1.0) else 0.0
            x[i] = a.x + (b.x - a.x) * u; y[i] = a.y + (b.y - a.y) * u
        }
        val px = x.copyOf(); val py = y.copyOf(); val last = POINTS - 1
        val a0 = Vec(x[0], y[0]); val b0 = Vec(x[last], y[last])
        val l0 = long / last; val l1 = to.dist(from) / last
        // at the very end it snaps to the line, whatever slack is left
        fun picture(snap: Double) = FloatArray(2 * POINTS) { k -> val i = k / 2; val t = i.toDouble() / last; val p = if (k % 2 == 0) x[i] else y[i]
            (p + ((if (k % 2 == 0) from.x + (to.x - from.x) * t else from.y + (to.y - from.y) * t) - p) * snap).toFloat() }
        val out = ArrayList<FloatArray>(STEPS + 1); out.add(picture(0.0))
        for (f in 1..STEPS) {
            val u = f.toDouble() / STEPS; val e = u * u * (3 - 2 * u); val l = l0 + (l1 - l0) * e
            for (i in 1 until last) { val ox = x[i]; val oy = y[i]; x[i] += (ox - px[i]) * KEEPS; y[i] += (oy - py[i]) * KEEPS; px[i] = ox; py[i] = oy }
            fun ends() { x[0] = a0.x + (from.x - a0.x) * e; y[0] = a0.y + (from.y - a0.y) * e; x[last] = b0.x + (to.x - b0.x) * e; y[last] = b0.y + (to.y - b0.y) * e }
            repeat(ROUNDS) { r ->
                ends()
                for (q in 0 until last) {
                    val i = if (r % 2 == 0) q else last - 1 - q
                    val dx = x[i + 1] - x[i]; val dy = y[i + 1] - y[i]; val d = hypot(dx, dy).coerceAtLeast(1e-6); val k = (d - l) / d / 2
                    x[i] += dx * k; y[i] += dy * k; x[i + 1] -= dx * k; y[i + 1] -= dy * k
                }
            }
            ends(); out.add(picture(((u - SNAP) / (1 - SNAP)).coerceAtLeast(0.0).let { it * it }))
        }
        return out
    }
}
