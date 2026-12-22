package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/**
 * Fake cursive with known answers, for tests. Letters are polylines in
 * normalized space (x-heights; y = 0 baseline, y = -1 x-height, y grows down),
 * each starting and ending in a valley on the baseline, so they join like cursive.
 */
object Fake {
    val shapes: Map<Char, List<Vec>> = mapOf(
        'i' to pts(0.0, 0.0, 0.3, -1.0, 0.35, 0.0, 0.5, 0.0),
        'n' to pts(0.0, 0.0, 0.25, -1.0, 0.3, 0.0, 0.35, -0.7, 0.55, -1.0, 0.75, -0.7, 0.8, 0.0, 1.1, 0.0),
        'u' to pts(0.0, 0.0, 0.25, -1.0, 0.3, -0.15, 0.45, 0.0, 0.6, -0.3, 0.75, -1.0, 0.8, 0.0, 1.1, 0.0),
        'm' to pts(0.0, 0.0, 0.2, -1.0, 0.25, 0.0, 0.3, -0.7, 0.45, -1.0, 0.6, -0.7, 0.65, 0.0, 0.7, -0.7, 0.9, -1.0, 1.1, -0.7, 1.15, 0.0, 1.6, 0.0),
        'l' to pts(0.0, 0.0, 0.4, -1.6, 0.45, -2.3, 0.3, -2.3, 0.25, -1.5, 0.35, 0.0, 0.6, 0.0),
        'e' to pts(0.0, 0.0, 0.4, -0.5, 0.45, -0.9, 0.25, -0.95, 0.15, -0.5, 0.3, 0.0, 0.7, 0.0),
        'a' to pts(0.0, 0.0, 0.3, -0.9, 0.1, -0.8, 0.05, -0.2, 0.35, -0.3, 0.6, -1.0, 0.65, 0.0, 1.0, 0.0),
        'g' to pts(0.0, 0.0, 0.3, -0.9, 0.1, -0.8, 0.05, -0.2, 0.35, -0.3, 0.6, -1.0, 0.65, 0.0, 0.6, 0.8, 0.35, 0.9, 0.4, 0.4, 1.0, 0.0),
        'y' to pts(0.0, 0.0, 0.25, -1.0, 0.3, -0.15, 0.45, 0.0, 0.6, -0.3, 0.75, -1.0, 0.75, 0.2, 0.65, 0.9, 0.45, 0.85, 0.55, 0.3, 1.0, 0.0),
        'p' to pts(0.0, 0.0, 0.25, -1.05, 0.22, 0.9, 0.26, -0.4, 0.5, -0.95, 0.75, -0.6, 0.6, -0.05, 0.35, -0.1, 0.9, 0.0),
        'h' to pts(0.0, 0.0, 0.4, -1.6, 0.45, -2.3, 0.3, -2.3, 0.25, -1.5, 0.3, 0.0, 0.35, -0.7, 0.55, -1.0, 0.75, -0.7, 0.8, 0.0, 1.1, 0.0),
        // Cyrillic т in school cursive looks like m; п like n. Slightly different proportions here.
        'т' to pts(0.0, 0.0, 0.2, -0.9, 0.3, -1.0, 0.35, 0.0, 0.4, -0.8, 0.6, -1.0, 0.75, -0.8, 0.8, 0.0, 0.85, -0.8, 1.05, -1.0, 1.25, -0.8, 1.3, 0.0, 1.6, 0.0),
        'п' to pts(0.0, 0.0, 0.2, -0.9, 0.3, -1.0, 0.35, 0.0, 0.4, -0.8, 0.6, -1.0, 0.8, -0.8, 0.85, 0.0, 1.1, 0.0),
        'и' to pts(0.0, 0.0, 0.25, -1.0, 0.3, -0.15, 0.45, 0.0, 0.6, -0.3, 0.75, -1.0, 0.8, 0.0, 1.1, 0.0),
    )

    private fun pts(vararg v: Double) = (v.indices step 2).map { Vec(v[it], v[it + 1]) }

    /** A written word: its strokes and, for checking, where each letter begins (index into the joined points). */
    class Word(val strokes: List<InkStroke>, val letterStarts: List<Int>, val letterEnds: List<Int>, val text: String)

    data class Style(
        val originX: Double = 100.0,
        val baseY: Double = 300.0,
        val xh: Double = 40.0,
        val slantDeg: Double = 15.0,
        /** baseline slope (dy/dx) */
        val tilt: Double = 0.0,
        val jitter: Double = 0.0,
        val seed: Int = 1,
        /** per-letter size multipliers, by index; missing = 1 */
        val sizes: List<Double> = emptyList(),
    )

    /** Normalized path for [text] with letters back to back, and each letter's start/end x. */
    fun normalized(text: String, sizes: List<Double> = emptyList(), replace: Map<Int, List<Vec>> = emptyMap()): Triple<List<Vec>, List<Int>, List<Int>> {
        val out = ArrayList<Vec>()
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()
        var x = 0.0
        text.forEachIndexed { i, c ->
            val k = sizes.getOrElse(i) { 1.0 }
            val shape = replace[i] ?: shapes.getValue(c)
            val dense = resampleSpacing(shape, 0.03)
            starts.add(if (out.isEmpty()) 0 else out.size - 1)
            dense.forEachIndexed { j, p -> if (j > 0 || out.isEmpty()) out.add(Vec(x + p.x * k, p.y * k)) }
            ends.add(out.size - 1)
            x += shape.last().x * k
        }
        return Triple(out, starts, ends)
    }

    fun word(text: String, style: Style = Style(), replace: Map<Int, List<Vec>> = emptyMap(), tags: Map<String, String> = emptyMap()): Word {
        val (norm, starts, ends) = normalized(text, style.sizes, replace)
        val rnd = Random(style.seed)
        val t = tan(Math.toRadians(style.slantDeg))
        var time = 1000L
        val pts = norm.map { q ->
            val v = q.y * style.xh
            val x = style.originX + q.x * style.xh - v * t
            val y = style.baseY + style.tilt * (x - style.originX) + v
            time += 8
            InkPoint(
                (x + rnd.nextDouble(-1.0, 1.0) * style.jitter).toFloat(),
                (y + rnd.nextDouble(-1.0, 1.0) * style.jitter).toFloat(),
                0.5f + 0.2f * rnd.nextFloat(), 0f, 0f, time,
            )
        }
        val strokes = mutableListOf(InkStroke(pts, 0, 4f, tags = tags))
        // dots for i
        text.forEachIndexed { i, c ->
            if (c == 'i') {
                val top = norm[starts[i] + (ends[i] - starts[i]) / 2]
                val v = -1.6 * style.xh
                val x = style.originX + top.x * style.xh - v * t
                val y = style.baseY + style.tilt * (x - style.originX) + v
                strokes.add(InkStroke(listOf(InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, time + 50), InkPoint(x.toFloat() + 1, y.toFloat() + 1, 0.5f, 0f, 0f, time + 60)), 0, 4f))
            }
        }
        return Word(strokes, starts, ends, text)
    }

    /** A straight stroke, for bars and dashes. */
    fun line(x0: Double, y0: Double, x1: Double, y1: Double): InkStroke {
        var time = 60_000L
        val pts = (0..12).map { k ->
            val f = k / 12.0
            time += 8
            InkPoint((x0 + (x1 - x0) * f).toFloat(), (y0 + (y1 - y0) * f).toFloat(), 0.5f, 0f, 0f, time)
        }
        return InkStroke(pts, 0, 4f)
    }

    /** A circle, for doodles. */
    fun circle(cx: Double, cy: Double, r: Double, tags: Map<String, String> = emptyMap()): InkStroke {
        var time = 50_000L
        val pts = (0..80).map { k ->
            val a = 2 * Math.PI * k / 80
            time += 8
            InkPoint((cx + r * cos(a)).toFloat(), (cy + r * sin(a)).toFloat(), 0.5f, 0f, 0f, time)
        }
        return InkStroke(pts, 0, 4f, tags = tags)
    }

    fun metrics(style: Style) = LineMetrics(
        Line(style.tilt, style.baseY - style.tilt * style.originX), style.xh, Math.toRadians(style.slantDeg), true,
    )

    /** Library samples of [chars] taken straight from the fake shapes. */
    fun library(chars: String, copies: Int = 3): LetterLibrary {
        val lib = LetterLibrary()
        for (c in chars) repeat(copies) { k ->
            val wobble = 1.0 + (k - 1) * 0.03
            val pts = resample(shapes.getValue(c).map { Vec(it.x * wobble, it.y) }, Shape.N)
            lib.add(LetterSample(c.toString(), Form.CURSIVE, pts, confirmed = true))
        }
        return lib
    }
}
