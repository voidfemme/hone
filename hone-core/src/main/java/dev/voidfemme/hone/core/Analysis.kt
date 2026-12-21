package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pen motion as functions of time: position f(t), velocity f'(t) and acceleration f''(t),
 * for x and y, on an even time grid.
 *
 * Raw pen timestamps are whole milliseconds and often repeat (several samples per event),
 * so the points are first put on a regular grid of [stepMs], then smoothed with a Gaussian
 * of [smoothMs] before differentiating; without smoothing, f'' is mostly digitizer noise.
 * Pen-up gaps between strokes are bridged in a straight line and marked in [penDown].
 *
 * Units: position in input pixels, velocity in px/s, acceleration in px/s².
 */
class Motion(
    /** Seconds from the first sample. */
    val t: DoubleArray,
    val x: DoubleArray, val y: DoubleArray,
    val vx: DoubleArray, val vy: DoubleArray,
    val ax: DoubleArray, val ay: DoubleArray,
    val penDown: BooleanArray,
) {
    val size: Int get() = t.size
    val duration: Double get() = if (t.isEmpty()) 0.0 else t.last()
    fun speed(i: Int) = hypot(vx[i], vy[i])
    fun accel(i: Int) = hypot(ax[i], ay[i])

    companion object {
        /** Null when there's too little ink (under three samples or no time passed). */
        fun of(strokes: List<List<InkPoint>>, stepMs: Double = 4.0, smoothMs: Double = 10.0): Motion? {
            val spans = ArrayList<Pair<Long, Long>>()
            val pts = ArrayList<InkPoint>()
            for (s in strokes) {
                if (s.isEmpty()) continue
                spans.add(s.first().timeMs to s.last().timeMs)
                pts.addAll(s)
            }
            if (pts.size < 3) return null
            pts.sortBy { it.timeMs }
            // one point per timestamp: samples sharing a millisecond are averaged
            val ts = ArrayList<Double>(); val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
            var i = 0
            while (i < pts.size) {
                var j = i; var sx = 0.0; var sy = 0.0
                while (j < pts.size && pts[j].timeMs == pts[i].timeMs) { sx += pts[j].x; sy += pts[j].y; j++ }
                ts.add(pts[i].timeMs.toDouble()); xs.add(sx / (j - i)); ys.add(sy / (j - i))
                i = j
            }
            if (ts.size < 3) return null
            val t0 = ts.first()
            val n = ((ts.last() - t0) / stepMs).toInt() + 1
            if (n < 3) return null
            val gx = DoubleArray(n); val gy = DoubleArray(n); val down = BooleanArray(n)
            var k = 0
            // pen down at tm when some stroke started by tm hasn't ended before it: with the
            // strokes in order of starting, that's the latest end among those started so far
            // (same answer as checking every stroke, without going through them all each step)
            val starts = spans.map { it.first.toDouble() to it.second.toDouble() }.sortedBy { it.first }
            var started = 0
            var latestEnd = Double.NEGATIVE_INFINITY
            for (g in 0 until n) {
                val tm = t0 + g * stepMs
                while (k < ts.size - 2 && ts[k + 1] < tm) k++
                val span = ts[k + 1] - ts[k]
                val f = if (span <= 0) 0.0 else ((tm - ts[k]) / span).coerceIn(0.0, 1.0)
                gx[g] = xs[k] + (xs[k + 1] - xs[k]) * f
                gy[g] = ys[k] + (ys[k + 1] - ys[k]) * f
                while (started < starts.size && starts[started].first <= tm) { latestEnd = maxOf(latestEnd, starts[started].second); started++ }
                down[g] = latestEnd >= tm
            }
            val sigma = smoothMs / stepMs
            val px = gaussian(gx, sigma); val py = gaussian(gy, sigma)
            val dt = stepMs / 1000.0
            val vx = derivative(px, dt); val vy = derivative(py, dt)
            val ax = derivative(vx, dt); val ay = derivative(vy, dt)
            return Motion(DoubleArray(n) { it * dt }, px, py, vx, vy, ax, ay, down)
        }

        /** Gaussian smoothing, edges held at their end values. */
        fun gaussian(v: DoubleArray, sigma: Double): DoubleArray {
            if (sigma < 0.5 || v.size < 3) return v.copyOf()
            val r = (3 * sigma).roundToInt().coerceAtLeast(1)
            val w = DoubleArray(2 * r + 1) { exp(-0.5 * ((it - r) / sigma).let { d -> d * d }) }
            val sum = w.sum()
            return DoubleArray(v.size) { i ->
                var acc = 0.0
                for (k in -r..r) acc += w[k + r] * v[(i + k).coerceIn(0, v.lastIndex)]
                acc / sum
            }
        }

        /** Central differences (one-sided at the ends). */
        fun derivative(v: DoubleArray, dt: Double): DoubleArray = DoubleArray(v.size) { i ->
            when {
                v.size < 2 -> 0.0
                i == 0 -> (v[1] - v[0]) / dt
                i == v.lastIndex -> (v[i] - v[i - 1]) / dt
                else -> (v[i + 1] - v[i - 1]) / (2 * dt)
            }
        }
    }
}

/** One complex Fourier coefficient: the circle of [frequency] turns per pass, its size and starting angle. */
data class Harmonic(val frequency: Int, val re: Double, val im: Double) {
    val magnitude: Double get() = hypot(re, im)
    val phase: Double get() = atan2(im, re)
}

/**
 * Fourier descriptors of a pen path: the path read as one complex signal z = x + iy,
 * evenly spaced along its length, split into circles turning at whole-number speeds
 * (the "epicycles" picture). The low harmonics hold the overall shape, the high ones
 * the wiggles and corners, so the spectrum is a compact fingerprint of a letter that
 * doesn't depend on where it sits on the page.
 *
 * Letters are open paths, and a plain transform treats the end as joined to the start,
 * which shows up as ringing. [open] (the default) traces the path there and back first,
 * which closes it smoothly, like a cosine transform does.
 */
class Spectrum(
    /** Frequencies -k..k, frequency 0 (the centroid) first. */
    val harmonics: List<Harmonic>,
    /** Samples per pass the transform used. */
    val samples: Int,
    val open: Boolean,
) {
    /** Size of each frequency 1..k, both turning directions together, scaled so the strongest is 1. */
    fun profile(): DoubleArray {
        val k = harmonics.maxOf { it.frequency }
        val p = DoubleArray(k) { f -> harmonics.filter { kotlin.math.abs(it.frequency) == f + 1 }.sumOf { it.magnitude } }
        val top = p.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        return DoubleArray(k) { p[it] / top }
    }

    /** The path rebuilt from the centroid plus frequencies up to [upTo], [n] points (the outbound half only, for open paths). */
    fun rebuild(upTo: Int, n: Int = 96): List<Vec> {
        val used = harmonics.filter { kotlin.math.abs(it.frequency) <= upTo }
        return (0 until n).map { j ->
            // an open path's outbound trip is the first half of the closed loop
            val s = if (open) j / (2.0 * (n - 1)) else j / n.toDouble()
            var re = 0.0; var im = 0.0
            for (h in used) {
                val a = 2 * PI * h.frequency * s
                re += h.re * cos(a) - h.im * sin(a)
                im += h.re * sin(a) + h.im * cos(a)
            }
            Vec(re, im)
        }
    }

    /** Share of the shape's energy (excluding position) held by frequencies up to [upTo]. */
    fun energyUpTo(upTo: Int): Double {
        val all = harmonics.filter { it.frequency != 0 }.sumOf { it.magnitude * it.magnitude }
        if (all <= 0) return 1.0
        return harmonics.filter { it.frequency != 0 && kotlin.math.abs(it.frequency) <= upTo }.sumOf { it.magnitude * it.magnitude } / all
    }

    companion object {
        fun of(path: List<Vec>, k: Int = 16, samples: Int = 128, open: Boolean = true): Spectrum? {
            if (path.size < 2 || pathLength(path) <= 1e-9) return null
            val even = resample(path, if (open) samples / 2 + 1 else samples)
            val loop = if (open) even + even.reversed().subList(1, even.size - 1) else even
            val n = loop.size
            val hs = ArrayList<Harmonic>()
            for (f in listOf(0) + (1..k).flatMap { listOf(it, -it) }) {
                var re = 0.0; var im = 0.0
                for (j in 0 until n) {
                    val a = -2 * PI * f * j / n
                    val (x, y) = loop[j].let { it.x to it.y }
                    re += x * cos(a) - y * sin(a)
                    im += x * sin(a) + y * cos(a)
                }
                hs.add(Harmonic(f, re / n, im / n))
            }
            return Spectrum(hs, n, open)
        }

        /** The ink as one path in drawing order (pen lifts jump straight to the next stroke). */
        fun ofStrokes(strokes: List<List<Vec>>, k: Int = 16): Spectrum? = of(strokes.filter { it.isNotEmpty() }.flatten(), k)

        /** Distance between two spectra's size profiles (0 = same proportions); compares shapes regardless of size. */
        fun distance(a: Spectrum, b: Spectrum): Double {
            val pa = a.profile(); val pb = b.profile()
            val n = minOf(pa.size, pb.size)
            return sqrt((0 until n).sumOf { (pa[it] - pb[it]).let { d -> d * d } } / maxOf(1, n))
        }
    }
}

/**
 * Writing rhythm, after Hollerbach's model of handwriting as two coupled oscillators
 * (one horizontal, one vertical). [frequencyHz] is the vertical oscillation's dominant
 * rate; [relativePhase] is how far the horizontal motion leads the vertical one at that
 * rate (radians, -π..π). Cursive and print tend to sit at different rates and phases,
 * so a sudden jump in either over a line of writing is a candidate for a style switch.
 */
data class Rhythm(val time: Double, val frequencyHz: Double, val relativePhase: Double, val strength: Double) {
    companion object {
        /** Rhythm of [m] between samples [from] and [to] (exclusive); null when too short to tell. */
        fun at(m: Motion, from: Int = 0, to: Int = m.size, minHz: Double = 1.5, maxHz: Double = 15.0): Rhythm? {
            val n = to - from
            if (n < 16) return null
            val dt = if (m.size > 1) m.t[1] - m.t[0] else return null
            val window = n * dt
            val vxm = (from until to).sumOf { m.vx[it] } / n
            val vym = (from until to).sumOf { m.vy[it] } / n
            var best: Rhythm? = null
            var bestPow = 0.0
            var hz = maxOf(minHz, 1.0 / window)
            while (hz <= maxHz) {
                var yr = 0.0; var yi = 0.0; var xr = 0.0; var xi = 0.0
                for (j in from until to) {
                    // a Hann window, so the edges don't add false frequencies
                    val w = 0.5 - 0.5 * cos(2 * PI * (j - from) / (n - 1))
                    val a = -2 * PI * hz * m.t[j]
                    val c = cos(a); val s = sin(a)
                    yr += w * (m.vy[j] - vym) * c; yi += w * (m.vy[j] - vym) * s
                    xr += w * (m.vx[j] - vxm) * c; xi += w * (m.vx[j] - vxm) * s
                }
                val pow = yr * yr + yi * yi
                if (pow > bestPow) {
                    bestPow = pow
                    var ph = atan2(xi, xr) - atan2(yi, yr)
                    while (ph > PI) ph -= 2 * PI
                    while (ph < -PI) ph += 2 * PI
                    best = Rhythm(m.t[from + n / 2], hz, ph, sqrt(pow) / n)
                }
                hz += 0.25
            }
            return best
        }

        /** Rhythm in sliding windows of [windowS] seconds, every [stepS]: how it drifts or jumps across the writing. */
        fun track(m: Motion, windowS: Double = 0.6, stepS: Double = 0.1): List<Rhythm> = track(m, windowS, stepS, null).list

        /**
         * [track], reusing [before] (the track of the same writing a stroke ago): a window
         * whose samples are all exactly as they were has the same rhythm, so only windows
         * that reach into what changed (the last stroke, and the smoothing's edge before it)
         * are worked out. Same result as working it all out; the samples are compared, not assumed.
         */
        fun track(m: Motion, windowS: Double, stepS: Double, before: Track?): Track {
            if (m.size < 2) return Track(m, windowS, stepS, emptyArray(), emptyList())
            val dt = m.t[1] - m.t[0]
            val w = (windowS / dt).toInt()
            val step = maxOf(1, (stepS / dt).toInt())
            if (m.size < w) return Track(m, windowS, stepS, emptyArray(), listOfNotNull(at(m)))
            // how many samples at the start are unchanged
            val same = before?.takeIf { it.windowS == windowS && it.stepS == stepS && it.motion.size >= 2 && it.motion.t[1] - it.motion.t[0] == dt }?.let { b ->
                val o = b.motion
                val lim = minOf(o.size, m.size)
                var i = 0
                while (i < lim && o.t[i] == m.t[i] && o.vx[i] == m.vx[i] && o.vy[i] == m.vy[i]) i++
                i
            } ?: 0
            val starts = (0..m.size - w step step).toList()
            val byStart = arrayOfNulls<Rhythm>(starts.size)
            val known = before?.byStart
            for ((k, s) in starts.withIndex()) {
                byStart[k] = if (known != null && k < known.size && s + w <= same) known[k] else at(m, s, s + w)
            }
            return Track(m, windowS, stepS, byStart, byStart.filterNotNull())
        }
    }

    /** A rhythm track and what it was worked out from, so the next one can reuse it (see [Rhythm.track]). */
    class Track(val motion: Motion, val windowS: Double, val stepS: Double, internal val byStart: Array<Rhythm?>, val list: List<Rhythm>)
}

/**
 * How much each sample pulls an averaged letter toward itself, and where along the letter
 * your samples disagree. A form is the average of its samples, so leaving sample s out would
 * move point i by (s's matching point − average)/(n − 1): [pull] is that, averaged over the
 * letter, in x-heights. [disagreement] is, per point of the average, how far the samples
 * matched to it sit from it on average. Both are also given scaled 0..1 for colouring.
 */
class Influence(val pull: DoubleArray, val disagreement: DoubleArray) {
    /** [pull] scaled so the strongest sample is 1. */
    val pullHeat: DoubleArray get() = scaled(pull)
    /** [disagreement] scaled so the most disputed point is 1. */
    val disagreementHeat: DoubleArray get() = scaled(disagreement)
    /** Per sample, per point of that sample: how far it is from the part of the average it matched. */
    var pointPull: List<DoubleArray> = emptyList()
        internal set

    companion object {
        /** [resampleTo]: points to put each member at first (letters: [Shape.N]); null to use them as they are (word strokes). */
        fun of(average: List<Vec>, members: List<List<Vec>>, resampleTo: Int? = Shape.N): Influence {
            val avg = average
            val dis = DoubleArray(avg.size)
            val cnt = IntArray(avg.size)
            val n = members.size
            val pull = DoubleArray(n)
            val perPoint = ArrayList<DoubleArray>()
            members.forEachIndexed { k, raw ->
                val m = if (resampleTo == null) raw else resample(raw, resampleTo)
                val own = DoubleArray(m.size)
                val ownN = IntArray(m.size)
                val path = Dtw.path(avg, m)
                var total = 0.0
                for ((i, j) in path) {
                    val d = hypot(m[j].x - avg[i].x, m[j].y - avg[i].y)
                    dis[i] += d; cnt[i]++
                    own[j] += d; ownN[j]++
                    total += d
                }
                pull[k] = if (path.isEmpty() || n < 2) 0.0 else total / path.size / (n - 1)
                // the raw sample's own points, for colouring it as drawn
                val ownAvg = DoubleArray(m.size) { if (ownN[it] == 0) 0.0 else own[it] / ownN[it] }
                perPoint.add(if (m === raw) ownAvg else DoubleArray(raw.size) { r -> ownAvg[(r * (m.size - 1.0) / maxOf(1, raw.size - 1)).roundToInt().coerceIn(0, m.lastIndex)] })
            }
            for (i in dis.indices) if (cnt[i] > 0) dis[i] /= cnt[i]
            return Influence(pull, dis).also { it.pointPull = perPoint }
        }

        fun scaled(v: DoubleArray): DoubleArray {
            val top = v.maxOrNull()?.takeIf { it > 0 } ?: return DoubleArray(v.size)
            return DoubleArray(v.size) { v[it] / top }
        }
    }
}
