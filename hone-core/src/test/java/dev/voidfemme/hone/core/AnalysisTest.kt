package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class AnalysisTest {
    private fun p(x: Double, y: Double, ms: Long) = InkPoint(x.toFloat(), y.toFloat(), 1f, 0f, 0f, ms)

    @Test fun constantSpeedLineHasFlatVelocityAndNoAcceleration() {
        // 200 px/s to the right, sampled every 4 ms, with two samples sharing each millisecond now and then
        val pts = (0..100).flatMap { k -> val t = k * 4L; listOf(p(t * 0.2, 50.0, t)) + if (k % 7 == 0) listOf(p(t * 0.2 + 0.01, 50.0, t)) else emptyList() }
        val m = Motion.of(listOf(pts))!!
        val mid = m.size / 2
        assertEquals(200.0, m.vx[mid], 2.0)
        assertEquals(0.0, m.vy[mid], 1e-6)
        assertEquals(0.0, m.ax[mid], 50.0)
        assertTrue(m.penDown.all { it })
    }

    @Test fun circleHasCentripetalAcceleration() {
        // radius 100 px, one turn per second: speed 2πr, acceleration (2π)²r
        val pts = (0..1000 step 2).map { ms -> val a = 2 * PI * ms / 1000.0; p(100 * cos(a), 100 * sin(a), ms.toLong()) }
        val m = Motion.of(listOf(pts), smoothMs = 6.0)!!
        val mid = m.size / 2
        assertEquals(2 * PI * 100, m.speed(mid), 5.0)
        assertEquals(4 * PI * PI * 100, m.accel(mid), 40.0)
    }

    @Test fun penLiftIsMarked() {
        val a = (0..20).map { p(it.toDouble(), 0.0, it * 5L) }
        val b = (0..20).map { p(it.toDouble(), 10.0, 300 + it * 5L) }
        val m = Motion.of(listOf(a, b))!!
        assertTrue(m.penDown.first())
        assertTrue(m.penDown.last())
        assertTrue(m.penDown.any { !it })
    }

    @Test fun ellipseIsOneHarmonicAndRebuildsExactly() {
        val ring = (0 until 64).map { k -> val a = 2 * PI * k / 64; Vec(3 + 2 * cos(a), 1 + sin(a)) }
        val s = Spectrum.of(ring + ring.first(), k = 8, open = false)!!
        val c0 = s.harmonics.first { it.frequency == 0 }
        assertEquals(3.0, c0.re, 0.05)
        assertEquals(1.0, c0.im, 0.05)
        // an ellipse is two circles: frequency +1 and -1, nothing higher
        assertTrue(s.energyUpTo(1) > 0.99)
        val back = s.rebuild(1, 64)
        val err = back.zip(resample(ring + ring.first(), 64)).maxOf { (a, b) -> hypot(a.x - b.x, a.y - b.y) }
        assertTrue("rebuild error $err", err < 0.2)
    }

    @Test fun openPathRebuildsWithoutRinging() {
        // an open hook, like the stem of a j
        val hook = (0..40).map { k -> val t = k / 40.0; Vec(0.3 * sin(PI * t * 1.2), -1.5 + 2 * t) }
        val s = Spectrum.of(hook, k = 12)!!
        val back = s.rebuild(12, 41)
        val err = back.zip(resample(hook, 41)).maxOf { (a, b) -> hypot(a.x - b.x, a.y - b.y) }
        assertTrue("rebuild error $err", err < 0.05)
    }

    @Test fun spectrumDistanceIgnoresSizeAndPlace() {
        val loop = (0..40).map { k -> val a = 2 * PI * k / 40; Vec(cos(a) + 0.3 * cos(3 * a), sin(a)) }
        val big = loop.map { Vec(it.x * 4 + 10, it.y * 4 - 3) }
        val line = (0..40).map { Vec(it / 40.0, 0.0) }
        val a = Spectrum.of(loop)!!; val b = Spectrum.of(big)!!; val c = Spectrum.of(line)!!
        assertTrue(Spectrum.distance(a, b) < 0.01)
        assertTrue(Spectrum.distance(a, c) > 0.1)
    }

    @Test fun rhythmFindsTheWritingRate() {
        // garland-like loops at 5 Hz, horizontal motion a quarter turn ahead of vertical
        val pts = (0..1500 step 4).map { ms ->
            val t = ms / 1000.0
            p(60 * t + 10 * cos(2 * PI * 5 * t), 10 * sin(2 * PI * 5 * t), ms.toLong())
        }
        val m = Motion.of(listOf(pts))!!
        val r = Rhythm.at(m)
        assertNotNull(r)
        assertEquals(5.0, r!!.frequencyHz, 0.3)
        assertEquals(PI / 2, abs(r.relativePhase), 0.2)
        assertTrue(Rhythm.track(m).size > 3)
    }

    @Test fun outlierPullsHardestAndItsBendIsWhereSamplesDisagree() {
        val base = (0 until Shape.N).map { k -> Vec(k / (Shape.N - 1.0), 0.0) }
        val near = (1..4).map { d -> base.map { Vec(it.x, it.y + d * 0.005) } }
        // one sample with a bump in the middle
        val odd = base.mapIndexed { k, v -> if (k in 13..18) Vec(v.x, -0.4) else v }
        val inf = Influence.of(base, near + listOf(odd))
        assertEquals(4, inf.pull.indices.maxBy { inf.pull[it] })
        val hot = inf.disagreement.indices.maxBy { inf.disagreement[it] }
        assertTrue("hottest point $hot", hot in 11..20)
        assertEquals(1.0, inf.pullHeat.max(), 1e-9)
        assertEquals(5, inf.pointPull.size)
    }

    @Test fun wordStrokesAreWeighedAsTheyAre() {
        val lib = WordLibrary()
        val wave = (0..60).map { k -> Vec(k * 0.05, -0.5 * kotlin.math.sin(k * 0.3)) }
        for (d in listOf(0.0, 0.01, 0.02)) lib.add(WordSample("in", listOf(wave.map { Vec(it.x, it.y + d) }), "t"))
        lib.add(WordSample("in", listOf(wave.map { Vec(it.x, it.y * 1.6) }), "odd"))
        val t = lib.template("in")!!
        val members = lib.samplesOf(t)
        assertEquals(4, members.size)
        val inf = Influence.of(t.strokes[0], members.map { it.strokes[0] }, resampleTo = null)
        assertEquals(3, inf.pull.indices.maxBy { inf.pull[it] })
        assertEquals(members[3].strokes[0].size, inf.pointPull[3].size)
    }
}
