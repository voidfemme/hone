package dev.voidfemme.hone.core

import kotlin.math.abs
import kotlin.math.atan

/**
 * What a line (or word) of writing looks like, measured from the ink.
 * y grows downward, so "above the baseline" means smaller y.
 */
data class LineMetrics(
    /** Where letters sit. */
    val baseline: Line,
    /** Height of small letters (a, o, n, и, о) above the baseline, in px. */
    val xHeight: Double,
    /** Lean of the downstrokes in radians; positive leans right (top further right). */
    val slant: Double,
    /** False when there was too little ink to measure reliably. Cleanup leaves those alone. */
    val confident: Boolean,
) {
    val slantTan: Double get() = kotlin.math.tan(slant)
}

/** One turning point of the pen's vertical motion. */
data class Extreme(val p: Vec, val isBottom: Boolean)

object Metrics {

    /**
     * Turning points of y along a path, ignoring wiggles smaller than [threshold].
     * Bottoms are where the pen stops going down (largest y); tops where it stops going up.
     * Endpoints are left out: entry and exit strokes would bias the estimates.
     */
    fun extrema(pts: List<Vec>, threshold: Double): List<Extreme> {
        val out = ArrayList<Extreme>()
        if (pts.size < 3) return out
        var mode = 0           // 0 unknown, 1 going down (y rising), -1 going up
        var ext = 0
        var lo = 0
        var hi = 0
        for (i in 1 until pts.size) {
            val y = pts[i].y
            when (mode) {
                0 -> {
                    if (y < pts[lo].y) lo = i
                    if (y > pts[hi].y) hi = i
                    if (y - pts[lo].y >= threshold) { mode = 1; ext = i }
                    else if (pts[hi].y - y >= threshold) { mode = -1; ext = i }
                }
                1 -> {
                    if (y >= pts[ext].y) ext = i
                    else if (pts[ext].y - y >= threshold) {
                        out.add(Extreme(pts[ext], isBottom = true)); mode = -1; ext = i
                    }
                }
                else -> {
                    if (y <= pts[ext].y) ext = i
                    else if (y - pts[ext].y >= threshold) {
                        out.add(Extreme(pts[ext], isBottom = false)); mode = 1; ext = i
                    }
                }
            }
        }
        return out
    }

    /**
     * Measures baseline, x-height and slant from strokes that belong to one line
     * (or one word). [unit] is a rough size guess used only for thresholds.
     */
    fun estimate(strokes: List<List<Vec>>, unit: Double, fallback: LineMetrics? = null): LineMetrics {
        val spacing = unit * 0.04
        val paths = strokes.filter { it.size >= 2 }.map { resampleSpacing(it, spacing) }
        val ext = paths.flatMap { extrema(it, unit * 0.18) }
        var bottoms = ext.filter { it.isBottom }.map { it.p }
        val tops = ext.filter { !it.isBottom }.map { it.p }

        val allPts = paths.flatten()
        if (allPts.isEmpty()) return fallback ?: LineMetrics(Line(0.0, 0.0), unit * 0.5, 0.0, false)

        var line = robustLine(bottoms) ?: fallback?.baseline ?: Line(0.0, Box.of(allPts)!!.maxY)
        var xh = estimateXHeight(tops, line) ?: fallback?.xHeight ?: (unit * 0.5)

        // Refine twice: drop descender bottoms (well below) and mid-height valleys (well above).
        repeat(2) {
            val kept = bottoms.filter { b ->
                val r = b.y - line.y(b.x)
                r < 0.35 * xh && r > -0.45 * xh
            }
            if (kept.size >= 2) {
                line = robustLine(kept) ?: line
                bottoms = kept
            }
            xh = estimateXHeight(tops, line) ?: xh
        }
        if (bottoms.size < 2 && fallback != null) line = fallback.baseline

        // A tail that hangs below the line (f, g, p, y) can be taken for a place where letters
        // sit: "left" came out standing on a line that climbs steeper than 70 degrees. Nobody
        // writes on such a line, so the letters are found another way.
        if (abs(line.slope) > STEEPEST) {
            val low = ext.filter { it.isBottom }.map { it.p }
            line = levelLine(low, allPts, unit, fallback?.baseline?.slope?.takeIf { abs(it) <= STEEPEST } ?: 0.0)
            xh = estimateXHeight(tops, line) ?: fallback?.xHeight ?: (unit * 0.5)
            repeat(2) { xh = estimateXHeight(tops.filter { t -> line.y(t.x) - t.y > 0.2 * xh }, line) ?: xh }
            bottoms = low.filter { b -> (b.y - line.y(b.x)).let { it < 0.35 * xh && it > -0.45 * xh } }
        }

        val slant = estimateSlant(paths, xh) ?: fallback?.slant ?: 0.0
        val confident = bottoms.size >= 3 && tops.size >= 2
        return LineMetrics(line, xh, slant, confident)
    }

    /** The steepest line anyone writes on, as rise over run (35 degrees). Long words in real notes stay under 0.6. */
    const val STEEPEST = 0.7

    /**
     * The line, well under [STEEPEST], that most of [bottoms] sit on. When several hold as
     * many, the one with the most ink just above it: letters stand there, and only a tail
     * reaches down to the others. [lean] is the slope to try through a single bottom.
     */
    private fun levelLine(bottoms: List<Vec>, ink: List<Vec>, unit: Double, lean: Double): Line {
        val tries = ArrayList<Line>()
        for (i in bottoms.indices) {
            tries.add(Line(lean, bottoms[i].y - lean * bottoms[i].x))
            for (j in i + 1 until bottoms.size) {
                val dx = bottoms[j].x - bottoms[i].x
                if (abs(dx) < 0.3 * unit) continue
                val slope = (bottoms[j].y - bottoms[i].y) / dx
                if (abs(slope) <= 0.8 * STEEPEST) tries.add(Line(slope, bottoms[i].y - slope * bottoms[i].x))
            }
        }
        if (tries.isEmpty()) return Line(0.0, ink.maxOf { it.y })
        fun held(l: Line) = bottoms.count { abs(it.y - l.y(it.x)) < 0.12 * unit }
        fun above(l: Line) = ink.count { (l.y(it.x) - it.y).let { h -> h > -0.05 * unit && h < 0.5 * unit } }
        val most = tries.maxOf { held(it) }
        return tries.filter { held(it) == most }.maxBy { above(it) }
    }

    /** Heights of tops above the baseline cluster at the x-height; ascenders sit higher. */
    fun estimateXHeight(tops: List<Vec>, baseline: Line): Double? {
        val h = tops.map { baseline.y(it.x) - it.y }.filter { it > 0 }
        if (h.size < 2) return null
        var xh = percentile(h, 35.0)
        repeat(4) {
            val core = h.filter { it > 0.55 * xh && it < 1.45 * xh }
            if (core.isNotEmpty()) xh = median(core)
        }
        return xh
    }

    /**
     * Lean of the downstrokes. Upstrokes (connectors) lean more and vary more,
     * so only runs where the pen travels downward count.
     */
    fun estimateSlant(paths: List<List<Vec>>, xh: Double): Double? {
        val tans = ArrayList<Double>()
        val weights = ArrayList<Double>()
        for (p in paths) {
            var i = 0
            while (i < p.lastIndex) {
                // start a run on a mostly-downward segment
                if (!isDownstroke(p[i], p[i + 1])) { i++; continue }
                var j = i + 1
                while (j < p.lastIndex && isDownstroke(p[j], p[j + 1])) j++
                val run = p.subList(i, j + 1)
                val span = run.last().y - run.first().y
                if (span > 0.45 * xh) {
                    fitXonY(run)?.let { a -> tans.add(-a); weights.add(span) }
                }
                i = j
            }
        }
        if (tans.isEmpty()) return null
        return atan(weightedMedian(tans, weights))
    }

    private fun isDownstroke(a: Vec, b: Vec): Boolean {
        val dy = b.y - a.y
        val dx = b.x - a.x
        return dy > 0 && abs(dx) < dy * 1.0   // within 45° of straight down
    }
}
