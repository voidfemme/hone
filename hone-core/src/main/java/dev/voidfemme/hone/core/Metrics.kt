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

        val slant = estimateSlant(paths, xh) ?: fallback?.slant ?: 0.0
        val confident = bottoms.size >= 3 && tops.size >= 2
        return LineMetrics(line, xh, slant, confident)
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
