package dev.voidfemme.hone.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

/** Averages keep a letter's sharp pivots sharp instead of rounding them off. */
class PivotTest {

    /** A z-like zigzag: across, sharp turn down-left, sharp turn across again. */
    private fun zig(rnd: Random): Pair<List<Vec>, List<Vec>> {
        val p1 = Vec(0.85 + (rnd.nextDouble() - 0.5) * 0.08, -1.0 + (rnd.nextDouble() - 0.5) * 0.06)
        val p2 = Vec(0.05 + (rnd.nextDouble() - 0.5) * 0.08, (rnd.nextDouble() - 0.5) * 0.06)
        val raw = listOf(Vec(0.0, -1.0), p1, p2, Vec(0.9, 0.0))
        // written at an uneven pace: more points on some legs than others
        val dense = raw.zipWithNext().flatMap { (a, b) -> val k = 6 + rnd.nextInt(14); (0 until k).map { lerp(a, b, it.toDouble() / k) } } + raw.last()
        val wobbly = dense.map { Vec(it.x + (rnd.nextDouble() - 0.5) * 0.01, it.y + (rnd.nextDouble() - 0.5) * 0.01) }
        return wobbly to listOf(p1, p2)
    }

    @Test fun averagedPivotsStaySharp() {
        // the old way (even spacing, everything near a pivot averaged) missed by 0.039 typically
        val misses = ArrayList<Double>()
        repeat(12) { trial ->
            val rnd = Random(trial)
            val lib = LetterLibrary()
            val pivots = ArrayList<List<Vec>>()
            repeat(8) {
                val (path, ps) = zig(rnd)
                pivots.add(ps)
                lib.add(LetterSample("z", Form.CURSIVE, resampleKeepingCorners(path, Shape.N), confirmed = true))
            }
            val avg = lib.variants("z").first().points
            for (k in 0..1) {
                val truth = Vec(pivots.map { it[k].x }.average(), pivots.map { it[k].y }.average())
                misses.add(avg.minOf { hypot(it.x - truth.x, it.y - truth.y) })
            }
        }
        misses.sort()
        assertTrue("typical pivot miss ${"%.3f".format(misses[misses.size / 2])}", misses[misses.size / 2] < 0.024)
        assertTrue("worst pivot miss ${"%.3f".format(misses.last())}", misses.last() < 0.045)
    }

    @Test fun storedSamplesKeepTheirPivots() {
        val rnd = Random(8)
        repeat(20) {
            val (path, ps) = zig(rnd)
            val stored = resampleKeepingCorners(path, Shape.N)
            assertTrue(stored.size == Shape.N)
            for (p in ps) assertTrue(stored.minOf { hypot(it.x - p.x, it.y - p.y) } < 0.02)
        }
    }
}
