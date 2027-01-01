package dev.voidfemme.hone.core

/**
 * Which way outlines run. A page fills and strokes typed words in one go, and then what is inside
 * goes by direction: an edge of ink has to run clockwise on the page, and the edge of a hole in it
 * the other way, as a .ttf's own do. An .otf's run opposite, and joined ones either way.
 */
object Winding {
    /** Twice the area inside [p]; above 0 when it runs clockwise (y goes down). */
    fun turn(p: List<Vec>): Double = p.indices.sumOf { i -> val a = p[i]; val b = p[(i + 1) % p.size]; a.x * b.y - b.x * a.y }

    /** [paths], which don't cross one another, each running the way its place among the others asks for. */
    fun set(paths: List<List<Vec>>): List<List<Vec>> = paths.mapIndexed { i, p ->
        val depth = paths.indices.count { it != i && within(p, paths[it]) }
        if (turn(p) > 0 == (depth % 2 == 0)) p else p.reversed()
    }

    /** [paths] as they are, or all turned round when together they run the wrong way: for ones that cross. */
    fun together(paths: List<List<Vec>>): List<List<Vec>> = if (paths.sumOf(::turn) >= 0) paths else paths.map { it.reversed() }

    /** Most of a few points along [p] are inside [o]: one alone could lie on its edge. */
    private fun within(p: List<Vec>, o: List<Vec>): Boolean {
        if (p.minOf { it.x } < o.minOf { it.x } - 1e-3 || p.maxOf { it.x } > o.maxOf { it.x } + 1e-3) return false
        return (0 until 5).count { inside(p[it * p.size / 5], o) } >= 3
    }

    private fun inside(v: Vec, o: List<Vec>): Boolean {
        var on = false; var b = o.last()
        for (a in o) { if (a.y > v.y != b.y > v.y && v.x < (b.x - a.x) * (v.y - a.y) / (b.y - a.y) + a.x) on = !on; b = a }
        return on
    }
}
