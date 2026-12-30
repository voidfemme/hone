package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.tan

/**
 * A straight, nearly level ([horizontal]) or upright piece of a stroke: one line of a
 * hand-drawn table. [at] is its height (level) or its x (upright); it runs [from]..[to]
 * along the other axis.
 */
data class Rule(val horizontal: Boolean, val at: Double, val from: Double, val to: Double) {
    val length get() = to - from
}

/**
 * A table's grid: the column edges left to right and the row edges top to bottom, in
 * one coordinate space (the ink as drawn, or the screen). Edges always go up.
 */
data class TableGrid(val cols: List<Double>, val rows: List<Double>) {
    val columns get() = cols.size - 1
    val rowCount get() = rows.size - 1
    val cellCount get() = maxOf(0, columns) * maxOf(0, rowCount)
    val box get() = Box(cols.first(), rows.first(), cols.last(), rows.last())

    /** The cell (row by row from the top left) at ([x], [y]), or null outside the table. */
    fun cellAt(x: Double, y: Double): Int? {
        if (x < cols.first() || x > cols.last() || y < rows.first() || y > rows.last()) return null
        val c = (0 until columns).firstOrNull { x <= cols[it + 1] } ?: (columns - 1)
        val r = (0 until rowCount).firstOrNull { y <= rows[it + 1] } ?: (rowCount - 1)
        return r * columns + c
    }

    /** The cell nearest ([x], [y]), inside the table or not. */
    fun nearestCell(x: Double, y: Double): Int {
        val c = (0 until columns).firstOrNull { x <= cols[it + 1] } ?: (columns - 1)
        val r = (0 until rowCount).firstOrNull { y <= rows[it + 1] } ?: (rowCount - 1)
        return r * columns + c
    }

    fun cellBox(i: Int): Box {
        val r = i / columns; val c = i % columns
        return Box(cols[c], rows[r], cols[c + 1], rows[r + 1])
    }
}

/**
 * Finding tables you drew by hand, and fitting your lines to a table that grew.
 *
 * A table is a few long, straight lines, each nearly level or upright, that cross or meet
 * each other and make at least two cells. A lone rectangle isn't one (it's a box), nor
 * is an underline, a long dash, or a cross. The lines can be drawn in any order and in
 * any number of strokes: one stroke round the outside and then the dividers is fine.
 * Lines don't have to reach the edge: a "#" or a T chart without a frame gets its
 * outer edges from where its lines end.
 */
object Tables {
    /** A stroke this long (in letter heights) or longer can be a table line. */
    const val MIN_STROKE = 2.5
    /** A straight piece this long counts as a line; shorter bits (hooks, round corners) are slack. */
    const val MIN_PIECE = 1.4
    /** How far from level or upright a line may lean. */
    const val MAX_TILT_DEG = 14.0
    /** A table is at least this wide and this tall, in letter heights. */
    const val MIN_WIDTH = 6.5
    const val MIN_HEIGHT = 2.8
    /** Edges closer than this (in letter heights) are one edge. */
    const val MIN_CELL = 1.0

    /** A table found in some strokes: its grid, the strokes that are its lines, and the rest. */
    class Found(val grid: TableGrid, val lines: List<InkStroke>, val rest: List<InkStroke>)

    /**
     * The straight pieces of [s] if every part of it is a level or upright line (allowing a
     * little slack for hooks and round corners); null if it's anything else, like a letter
     * or a slanted line. [xh]: letter height.
     */
    fun pieces(s: InkStroke, xh: Double): List<Rule>? {
        if (Fills.isFill(s)) return null
        val pts = dedupe(s.points.vecs())
        if (pts.size < 2) return null
        val total = pathLength(pts)
        if (total < MIN_STROKE * xh) return null
        val keep = simplify(pts, 0.3 * xh)
        val out = ArrayList<Rule>()
        var slack = 0.0
        val maxLean = tan(Math.toRadians(MAX_TILT_DEG))
        for (i in 0 until keep.size - 1) {
            val a = keep[i]; val b = keep[i + 1]
            val seg = pts.subList(a, b + 1)
            val dx = pts[b].x - pts[a].x; val dy = pts[b].y - pts[a].y
            val len = hypot(dx, dy)
            if (len < MIN_PIECE * xh) { slack += pathLength(seg); continue }
            val horizontal = abs(dy) <= maxLean * abs(dx)
            val vertical = abs(dx) <= maxLean * abs(dy)
            if (!horizontal && !vertical) return null
            out.add(if (horizontal) Rule(true, seg.map { it.y }.average(), seg.minOf { it.x }, seg.maxOf { it.x })
                    else Rule(false, seg.map { it.x }.average(), seg.minOf { it.y }, seg.maxOf { it.y }))
        }
        if (out.isEmpty() || slack > maxOf(0.25 * total, 1.0 * xh)) return null
        return joinCollinear(out, 0.5 * xh)
    }

    /** Whether [s] could be a line of a table (so a pause between table lines doesn't split the table up). */
    fun lineLike(s: InkStroke, xh: Double): Boolean {
        // asked of every line of a drawing whenever one is added to it, and lines don't change
        asked[s]?.let { (at, yes) -> if (at == xh) return yes }
        return (pieces(s, xh) != null).also { asked[s] = xh to it }
    }
    private val asked = java.util.Collections.synchronizedMap(java.util.WeakHashMap<InkStroke, Pair<Double, Boolean>>())

    /** The table drawn in [strokes] (written at letter height [xh]), or null if there isn't one. [pieces]: for one who has them already. */
    fun detect(strokes: List<InkStroke>, xh: Double, pieces: (InkStroke, Double) -> List<Rule>? = ::pieces): Found? {
        if (strokes.isEmpty() || xh <= 0) return null
        val tol = 0.7 * xh
        val owned = ArrayList<Pair<Rule, InkStroke>>()
        for (s in strokes) pieces(s, xh)?.forEach { owned.add(it to s) }
        if (owned.size < 2) return null

        var hs = cluster(owned.filter { it.first.horizontal }, tol, xh)
        var vs = cluster(owned.filter { !it.first.horizontal }, tol, xh)
        // only lines that meet a line the other way round are part of the table
        while (true) {
            val h2 = hs.filter { h -> vs.any { v -> meets(h.rule, v.rule, tol) } }
            val v2 = vs.filter { v -> h2.any { h -> meets(h.rule, v.rule, tol) } }
            if (h2.size == hs.size && v2.size == vs.size) break
            hs = h2; vs = v2
        }
        if (!enough(hs, vs, xh)) return null
        // and they hang together as one piece
        val joined = connected(hs, vs, tol)
        hs = hs.filter { it in joined }; vs = vs.filter { it in joined }
        if (!enough(hs, vs, xh)) return null

        val grid = gridOf(hs.map { it.rule }, vs.map { it.rule }, xh) ?: return null
        if (grid.cellCount < 2) return null
        // big enough to write in: letters like H, ff and tt are lines that cross too, but small
        val b = grid.box
        if (b.width < MIN_WIDTH * xh || b.height < MIN_HEIGHT * xh) return null
        val lineStrokes = (hs + vs).flatMap { it.strokes }.toSet()
        val lines = strokes.filter { it in lineStrokes }
        return Found(grid, lines, strokes.filter { it !in lineStrokes })
    }

    /**
     * The grid made by [hs] (level lines) and [vs] (upright ones). An edge with no line of
     * its own (a table without a frame) comes from where the lines across it end.
     */
    fun gridOf(hs: List<Rule>, vs: List<Rule>, xh: Double): TableGrid? {
        if (hs.isEmpty() || vs.isEmpty()) return null
        val cols = vs.map { it.at }.sorted().toMutableList()
        val rows = hs.map { it.at }.sorted().toMutableList()
        val left = hs.minOf { it.from }; val right = hs.maxOf { it.to }
        val top = vs.minOf { it.from }; val bottom = vs.maxOf { it.to }
        val open = 1.2 * xh
        if (cols.first() - left > open) cols.add(0, left)
        if (right - cols.last() > open) cols.add(right)
        if (rows.first() - top > open) rows.add(0, top)
        if (bottom - rows.last() > open) rows.add(bottom)
        val c = mergeClose(cols, MIN_CELL * xh)
        val r = mergeClose(rows, MIN_CELL * xh)
        if (c.size < 2 || r.size < 2) return null
        return TableGrid(c, r)
    }

    /** The grid of a table's lines, worked out again (after you added some). */
    fun gridOfLines(lines: List<InkStroke>, xh: Double): TableGrid? {
        val owned = lines.flatMap { s -> pieces(s, xh).orEmpty().map { it to s } }
        val tol = 0.7 * xh
        val hs = cluster(owned.filter { it.first.horizontal }, tol, xh).map { it.rule }
        val vs = cluster(owned.filter { !it.first.horizontal }, tol, xh).map { it.rule }
        return gridOf(hs, vs, xh)?.takeIf { it.cellCount >= 1 }
    }

    // ---------------- fitting your lines to the laid-out table ----------------

    /**
     * Where [v] goes when edges [from] move to [to]: in proportion between the edges it's
     * between, and at scale [k] beyond the first or last. Within [band] of an edge it moves
     * with that edge at scale [k], so the wobble of a line drawn along an edge stays its
     * own size however much the cells beside it grow.
     */
    fun map(v: Double, from: List<Double>, to: List<Double>, k: Double, band: Double = 0.0): Double {
        if (from.isEmpty()) return v
        if (v <= from.first()) return to.first() + (v - from.first()) * k
        if (v >= from.last()) return to.last() + (v - from.last()) * k
        var i = 0
        while (i < from.size - 2 && v > from[i + 1]) i++
        val span = from[i + 1] - from[i]
        if (span <= 1e-9) return to[i]
        val b = minOf(band, span / 3)
        if (b > 0) {
            if (v - from[i] <= b) return to[i] + (v - from[i]) * k
            if (from[i + 1] - v <= b) return to[i + 1] - (from[i + 1] - v) * k
            // between the bands: in proportion
            val a0 = from[i] + b; val a1 = from[i + 1] - b
            val b0 = to[i] + b * k; val b1 = to[i + 1] - b * k
            return b0 + (b1 - b0) * (v - a0) / (a1 - a0)
        }
        val t = (v - from[i]) / span
        return to[i] + (to[i + 1] - to[i]) * t
    }

    /**
     * Your table lines stretched to a grid that grew: each piece between two edges
     * stretches with its cell, so lines stay your own ink (with their wobbles) and still
     * meet where they met. [k] scales the pen width and anything outside the grid; [band]
     * (in [from]'s units) is how near an edge ink moves with it unstretched.
     */
    fun warp(strokes: List<InkStroke>, from: TableGrid, to: TableGrid, k: Double, band: Double = 0.0): List<InkStroke> = strokes.map { s ->
        InkStroke(s.points.map { p ->
            p.copy(x = map(p.x.toDouble(), from.cols, to.cols, k, band).toFloat(), y = map(p.y.toDouble(), from.rows, to.rows, k, band).toFloat())
        }, s.color, (s.width * k).toFloat(), s.id, s.tags)
    }

    /**
     * Where each cell of [old] lands in [new]: the cell its middle falls in, or the nearest.
     * For keeping what's written in a table when lines are added to it.
     */
    fun rehome(old: TableGrid, new: TableGrid): IntArray = IntArray(old.cellCount) { i ->
        val b = old.cellBox(i)
        new.cellAt(b.centerX, b.centerY) ?: new.nearestCell(b.centerX, b.centerY)
    }

    /**
     * A copy of the stretch of your line that runs along an edge (level at [at] when
     * [horizontal], else upright at x = [at]) between [from] and [to]: for a new row or
     * column, drawn in your own hand. A plain straight line if none of [lines] runs there.
     */
    fun trace(lines: List<InkStroke>, horizontal: Boolean, at: Double, from: Double, to: Double, tol: Double): InkStroke {
        var best: List<dev.voidfemme.ink.InkPoint> = emptyList()
        var bestSpan = 0.0
        var bestStroke: InkStroke? = null
        for (s in lines) {
            var run = ArrayList<dev.voidfemme.ink.InkPoint>()
            fun close() {
                if (run.size >= 2) {
                    val along = run.map { if (horizontal) it.x.toDouble() else it.y.toDouble() }
                    val span = along.max() - along.min()
                    if (span > bestSpan) { bestSpan = span; best = run; bestStroke = s }
                }
                run = ArrayList()
            }
            for (p in s.points) {
                val perp = if (horizontal) p.y.toDouble() else p.x.toDouble()
                val along = if (horizontal) p.x.toDouble() else p.y.toDouble()
                if (abs(perp - at) <= tol && along >= from - tol && along <= to + tol) run.add(p) else close()
            }
            close()
        }
        val like = bestStroke ?: lines.firstOrNull()
        val color = like?.color ?: 0xff000000.toInt()
        val width = like?.width ?: 3f
        val tags = like?.tags ?: emptyMap()
        if (bestSpan >= 0.6 * (to - from)) return InkStroke(best, color, width, InkStroke.nextId(), tags)
        val t = System.currentTimeMillis()
        fun pt(a: Double, i: Long) = if (horizontal) dev.voidfemme.ink.InkPoint(a.toFloat(), at.toFloat(), 0.5f, 0f, 0f, t + i)
            else dev.voidfemme.ink.InkPoint(at.toFloat(), a.toFloat(), 0.5f, 0f, 0f, t + i)
        return InkStroke(listOf(pt(from, 0), pt(to, 1)), color, width, InkStroke.nextId(), tags)
    }

    // ---------------- pieces ----------------

    private class Cluster(val rule: Rule, val strokes: List<InkStroke>)

    /** Lines at about the same height (or x) that overlap or nearly meet: one line drawn in bits. */
    private fun cluster(rules: List<Pair<Rule, InkStroke>>, tol: Double, xh: Double): List<Cluster> {
        val sorted = rules.sortedBy { it.first.at }
        val groups = ArrayList<MutableList<Pair<Rule, InkStroke>>>()
        for (r in sorted) {
            val g = groups.firstOrNull { g ->
                val at = weightedAt(g)
                abs(at - r.first.at) <= tol && g.any { o -> r.first.from <= o.first.to + 2 * xh && o.first.from <= r.first.to + 2 * xh }
            }
            if (g != null) g.add(r) else groups.add(mutableListOf(r))
        }
        return groups.map { g ->
            Cluster(Rule(g[0].first.horizontal, weightedAt(g), g.minOf { it.first.from }, g.maxOf { it.first.to }), g.map { it.second }.distinct())
        }
    }

    private fun weightedAt(g: List<Pair<Rule, InkStroke>>): Double {
        val w = g.sumOf { maxOf(it.first.length, 1e-6) }
        return g.sumOf { it.first.at * maxOf(it.first.length, 1e-6) } / w
    }

    /** Lines enough for a table: three or more, or two long ones in a T or a cross (a T chart). */
    private fun enough(hs: List<Cluster>, vs: List<Cluster>, xh: Double) =
        hs.isNotEmpty() && vs.isNotEmpty() && (hs.size + vs.size >= 3 || (hs + vs).all { it.rule.length >= T_CHART * xh })

    /** Each line of a two-line table (a T chart) is at least this long, in letter heights. */
    const val T_CHART = 6.0

    /** Whether level line [h] and upright line [v] cross or touch (within [tol]). */
    private fun meets(h: Rule, v: Rule, tol: Double) =
        v.at >= h.from - tol && v.at <= h.to + tol && h.at >= v.from - tol && h.at <= v.to + tol

    /** The biggest set of lines joined to each other by meeting. */
    private fun connected(hs: List<Cluster>, vs: List<Cluster>, tol: Double): Set<Cluster> {
        val all = hs + vs
        val parent = IntArray(all.size) { it }
        fun find(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; return r }
        for (i in hs.indices) for (j in vs.indices) if (meets(hs[i].rule, vs[j].rule, tol)) parent[find(i)] = find(hs.size + j)
        val groups = all.indices.groupBy { find(it) }.values
        val best = groups.maxByOrNull { g -> g.sumOf { all[it].rule.length } } ?: return emptySet()
        return best.map { all[it] }.toSet()
    }

    /** Lines in a row along the same direction, with a small gap or overlap, as one. */
    private fun joinCollinear(rules: List<Rule>, tol: Double): List<Rule> {
        val out = ArrayList<Rule>()
        for (r in rules) {
            val last = out.lastOrNull()
            if (last != null && last.horizontal == r.horizontal && abs(last.at - r.at) <= tol &&
                r.from <= last.to + tol && last.from <= r.to + tol) {
                val w = last.length + r.length
                out[out.size - 1] = Rule(r.horizontal, (last.at * last.length + r.at * r.length) / maxOf(w, 1e-6), minOf(last.from, r.from), maxOf(last.to, r.to))
            } else out.add(r)
        }
        return out
    }

    private fun mergeClose(edges: List<Double>, gap: Double): List<Double> {
        val out = ArrayList<MutableList<Double>>()
        for (e in edges.sorted()) {
            val g = out.lastOrNull()
            if (g != null && e - g.last() < gap) g.add(e) else out.add(mutableListOf(e))
        }
        return out.map { it.average() }
    }

    private fun dedupe(pts: List<Vec>): List<Vec> {
        val out = ArrayList<Vec>(pts.size)
        for (p in pts) if (out.isEmpty() || out.last().dist(p) > 1e-6) out.add(p)
        return out
    }

    /** Indices of the points kept by Ramer–Douglas–Peucker at tolerance [eps]. */
    private fun simplify(pts: List<Vec>, eps: Double): List<Int> {
        val keep = BooleanArray(pts.size)
        keep[0] = true; keep[pts.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to pts.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            if (b - a < 2) continue
            var worst = -1; var dmax = 0.0
            for (i in a + 1 until b) {
                val d = distToSegment(pts[i], pts[a], pts[b])
                if (d > dmax) { dmax = d; worst = i }
            }
            if (worst >= 0 && dmax > eps) { keep[worst] = true; stack.addLast(a to worst); stack.addLast(worst to b) }
        }
        return keep.indices.filter { keep[it] }
    }

    private fun distToSegment(p: Vec, a: Vec, b: Vec): Double {
        val ab = b - a
        val l2 = ab.dot(ab)
        if (l2 < 1e-12) return p.dist(a)
        val t = ((p - a).dot(ab) / l2).coerceIn(0.0, 1.0)
        return p.dist(a + ab * t)
    }
}

/** How writing sits across a table's cells: [AUTO] puts numbers on the right and words on the left. */
object CellAlign {
    const val AUTO = 0
    const val LEFT = 1
    const val CENTER = 2
    const val RIGHT = 3
}

/** Telling numbers apart from words, for lining sums up. */
object Numbers {
    private val number = Regex("^[-+−±=×÷*/(]?[$€£¥₽]?[0-9][0-9.,:' _]*%?[)]?\\.?$")

    /** Whether [text] reads as a number ("12", "3.50", "1,200", "-4", "$5", "40%"). */
    fun isNumber(text: String?): Boolean {
        val t = text?.trim() ?: return false
        return t.isNotEmpty() && number.matches(t)
    }

    /** A number, or a sign written on its own in a sum ("+", "−", "×", "="). */
    fun isSumPart(text: String?): Boolean = isNumber(text) || text?.trim() in signs

    private val signs = setOf("+", "-", "−", "–", "×", "x", "÷", "=", "*", "/", "±")
}
