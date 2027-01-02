package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.tan

/**
 * How strongly each cleanup pulls your writing toward your own average.
 * 0 leaves it as written, 1 is your most consistent self.
 */
data class CleanupSettings(
    val baseline: Double = 0.6,
    val slant: Double = 0.5,
    val size: Double = 0.4,
    val smoothing: Double = 0.3,
    val spacing: Double = 0.3,
    /** Pulls pen pressure toward its average, so line width responds less. */
    val pressure: Double = 0.0,
    /** Added to the target slant. Positive leans further right; use it to exaggerate. */
    val slantOffsetDeg: Double = 0.0,
    /** Fixed-width letters (needs alignments). 0 off, 1 fully monospaced. */
    val monospace: Double = 0.0,
    /** Monospace cell width in x-heights. */
    val cellWidth: Double = 1.15,
)

/**
 * Where a word sits after cleanup: its baseline height (at the word) and its x-height. A number
 * whose digits each have a square of the grid ([Digits]) also says where its first square begins
 * ([from]) and its last one ends ([to]): it is set by those, not by where its ink begins.
 */
data class WordFrame(val baseline: Double, val xHeight: Double, val from: Double? = null, val to: Double? = null)

/** Your average, which cleanup pulls toward. */
data class StyleTarget(
    val xHeight: Double,
    val slant: Double,
    /** Typical gap between words, in x-heights. */
    val wordGap: Double,
    val pressure: Double,
)

object Cleanup {

    /** Your average as measured on this page. Null when there's no measurable writing. */
    fun target(layout: PageLayout): StyleTarget? {
        val lines = layout.lines.filter { it.metrics.confident && it.metrics.xHeight > 0 }
        if (lines.isEmpty()) return null
        val words = lines.flatMap { it.words }
        val xh = median(lines.map { it.metrics.xHeight })
        val slants = lines.map { it.metrics.slant }
        val gaps = ArrayList<Double>()
        for (l in lines) {
            val ws = l.words.sortedBy { it.box.minX }
            for (i in 1 until ws.size) {
                val g = ws[i].box.minX - ws[i - 1].box.maxX
                if (g > 0) gaps.add(g / l.metrics.xHeight)
            }
        }
        // summed in place: a list of every point's pressure was tens of MB on a long page, on every edit
        var pressureSum = 0.0
        var points = 0
        for (w in words) for (s in w.strokes) for (p in s.points) { pressureSum += p.pressure; points++ }
        return StyleTarget(
            xHeight = xh,
            slant = median(slants),
            wordGap = if (gaps.isEmpty()) 1.2 else median(gaps),
            pressure = if (points == 0) 0.5 else pressureSum / points,
        )
    }

    /**
     * Cleaned copies of [strokes], same ids and order. Raw ink is never modified;
     * call this again with other settings to get a different view of the same page.
     *
     * Doodles and unsure strokes come back untouched. Words listed in [cautious]
     * only get smoothing and pressure, nothing that assumes they're measured right.
     * Every operation moves points without adding or removing any, so indices into
     * a word's points (alignments) stay valid on the result.
     */
    fun apply(
        strokes: List<InkStroke>,
        settings: CleanupSettings,
        layout: PageLayout = Layout.analyze(strokes),
        target: StyleTarget? = target(layout),
        cautious: Set<String> = emptySet(),
        /** If given, filled with each word's baseline and x-height after cleanup (for reflowing). */
        frames: MutableMap<String, WordFrame>? = null,
    ): List<InkStroke> {
        if (target == null) return strokes
        val replaced = HashMap<Long, InkStroke>()

        for (line in layout.lines) {
            val L = line.metrics
            val targetY = L.baseline.y(line.box.centerX)
            val targetTan = tan(target.slant + Math.toRadians(settings.slantOffsetDeg))
            // new boxes per word, for the spacing pass
            val placed = ArrayList<Pair<WordGroup, List<InkStroke>>>()

            for (word in line.words) {
                val smoothed = word.strokes.map { smooth(it, settings.smoothing, L.xHeight) }
                    .map { pressure(it, settings.pressure, target.pressure) }
                if (!L.confident || word.key in cautious || kotlin.math.abs(L.baseline.slope) > Metrics.STEEPEST) {
                    frames?.put(word.key, WordFrame(L.baseline.y(word.box.centerX), L.xHeight))
                    placed.add(word to smoothed)
                    continue
                }
                // the word's own measurements when it has enough ink, else the line's
                val W = Metrics.estimate(word.main.map { it.points.vecs() }, L.xHeight * 2, fallback = L)
                    .let { if (it.confident && agrees(it, L)) it else L }
                val curTan = W.slantTan
                val newTan = lerp(curTan, targetTan, settings.slant)
                val k = lerp(1.0, target.xHeight / W.xHeight, settings.size).coerceIn(1 / MOST_RESIZED, MOST_RESIZED)
                val ax = word.box.minX
                frames?.put(word.key, WordFrame(lerp(W.baseline.y(word.box.centerX), targetY, settings.baseline), W.xHeight * k))

                val moved = smoothed.map { s ->
                    s.withPoints(s.points.map { p ->
                        val base = W.baseline.y(p.x.toDouble())
                        val v = p.y - base                          // height, negative above baseline
                        val u = p.x + v * (curTan - newTan)         // re-slant
                        val x = ax + (u - ax) * k                   // resize about the word's left edge
                        val y = lerp(base, targetY, settings.baseline) + v * k   // straighten the baseline
                        p.copy(x = x.toFloat(), y = y.toFloat())
                    })
                }
                placed.add(word to moved)
            }

            // spacing: pull gaps between words toward your typical gap
            if (settings.spacing > 0 && L.confident) {
                val effXh = lerp(L.xHeight, target.xHeight, settings.size)
                val wanted = target.wordGap * effXh
                var shift = 0.0
                var prevRight: Double? = null
                for (i in placed.indices) {
                    val (w, ss) = placed[i]
                    val box = Box.of(ss.flatMap { it.points.vecs() }) ?: continue
                    if (prevRight != null && w.key !in cautious) {
                        val gap = box.minX + shift - prevRight
                        shift += lerp(gap, wanted, settings.spacing) - gap
                    }
                    val shifted = if (shift == 0.0) ss else ss.map { s ->
                        s.withPoints(s.points.map { p -> p.copy(x = (p.x + shift).toFloat()) })
                    }
                    placed[i] = w to shifted
                    prevRight = box.maxX + shift
                }
            }
            for ((_, ss) in placed) for (s in ss) replaced[s.id] = s
        }
        return strokes.map { replaced[it.id] ?: it }
    }

    /** The most a word is made larger or smaller: past this it was measured wrong, and would look stretched. */
    const val MOST_RESIZED = 1.35

    /**
     * Whether [w], measured from one word's ink alone, can be believed beside its line [l]. A
     * short word is easily measured at its ascenders ("still") or on its descenders ("up"),
     * and pulling it toward your average from there bent it out of shape.
     */
    internal fun agrees(w: LineMetrics, l: LineMetrics): Boolean =
        kotlin.math.abs(w.baseline.slope - l.baseline.slope) <= 0.35 && kotlin.math.abs(w.baseline.slope) <= Metrics.STEEPEST &&
            w.xHeight / l.xHeight in 0.7..1.45

    private fun smooth(s: InkStroke, strength: Double, xh: Double): InkStroke {
        if (strength <= 0 || s.points.size < 3) return s
        // full strength smooths over a quarter of a letter height; corners stay sharp
        val sm = smoothPath(s.points.vecs(), sigma = 0.25 * xh * strength * kotlin.math.sqrt(strength), cornerSpan = 0.12 * xh)
        return s.withPoints(s.points.mapIndexed { i, p -> p.at(sm[i]) })
    }

    private fun pressure(s: InkStroke, strength: Double, mean: Double): InkStroke {
        if (strength <= 0) return s
        return s.withPoints(s.points.map { p -> p.copy(pressure = lerp(p.pressure.toDouble(), mean, strength).toFloat()) })
    }
}
