package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** Every cleanup setting has to visibly change the ink between 0 and full strength. */
class CleanupStrengthTest {

    /** A few lines whose words wander in size, slant, baseline and spacing, with pen noise. */
    private fun page(): List<InkStroke> {
        val texts = listOf(listOf("help", "gully", "phylum"), listOf("glyph", "hymn", "yelp"), listOf("hill", "gap", "lully"))
        val out = ArrayList<InkStroke>()
        texts.forEachIndexed { li, ws ->
            var x = 100.0
            ws.forEachIndexed { wi, t ->
                val k = li * 3 + wi
                val xh = 40.0 * (1 + 0.15 * ((k % 3) - 1))
                val st = Fake.Style(originX = x, baseY = 300.0 + li * 110 + ((k % 2) * 2 - 1) * 6.0, xh = xh,
                    slantDeg = 12.0 + (k % 3) * 6, seed = k, jitter = 1.5)
                x += Fake.normalized(t).first.maxOf { it.x } * xh + (0.8 + 0.5 * (k % 2)) * 40
                out.addAll(Fake.word(t, st).strokes.map { s ->
                    s.withPoints(s.points.mapIndexed { i, p -> p.copy(pressure = (0.3 + 0.4 * ((i / 7) % 2)).toFloat()) })
                })
            }
        }
        return out
    }

    private fun moved(a: List<InkStroke>, b: List<InkStroke>): Pair<Double, Double> {
        var d = 0.0; var dp = 0.0; var n = 0
        for ((s, t) in a.zip(b)) for ((p, q) in s.points.zip(t.points)) {
            d += hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble()); dp += abs(p.pressure - q.pressure); n++
        }
        return d / n / 40.0 to dp / n
    }

    @Test fun everySliderDoesSomething() {
        val strokes = page()
        val layout = Layout.analyze(strokes)
        val target = Cleanup.target(layout)!!
        val off = CleanupSettings(0.0, 0.0, 0.0, 0.0, 0.0)
        val knobs = listOf<Pair<String, (Double) -> CleanupSettings>>(
            "baseline" to { v -> off.copy(baseline = v) }, "slant" to { v -> off.copy(slant = v) },
            "size" to { v -> off.copy(size = v) }, "smoothing" to { v -> off.copy(smoothing = v) },
            "spacing" to { v -> off.copy(spacing = v) },
            "slant offset" to { v -> off.copy(slant = 0.5, slantOffsetDeg = 20 * v) },
        )
        for ((name, at) in knobs) {
            val (d, _) = moved(Cleanup.apply(strokes, at(0.0), layout, target), Cleanup.apply(strokes, at(1.0), layout, target))
            // smoothing only removes wobble, so on this ink it moves less than the others
            val least = if (name == "smoothing") 0.025 else 0.04
            assertTrue("$name moves the ink by only ${"%.3f".format(d)} x-heights", d > least)
        }
        val (_, dp) = moved(Cleanup.apply(strokes, off, layout, target), Cleanup.apply(strokes, off.copy(pressure = 1.0), layout, target))
        assertTrue("pressure", dp > 0.1)
    }
}
