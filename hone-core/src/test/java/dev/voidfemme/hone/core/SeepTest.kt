package dev.voidfemme.hone.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SeepTest {
    private val w = 120; private val h = 80
    private fun times(x: Int, y: Int, drop: Float = 0f, inside: (Int, Int) -> Boolean) = Seep.times(BooleanArray(w * h) { inside(it % w, it / w) }, w, h, x, y, drop, 7)

    @Test fun itStartsAtTheTouchAndGetsEverywhereInTheShape() {
        val t = times(60, 40) { x, y -> x in 10..109 && y in 10..69 }
        assertEquals(0f, t[60 + 40 * w]); assertEquals(1f, t.max())
        for (i in t.indices) assertEquals(i % w in 10..109 && i / w in 10..69, t[i] >= 0)
        // nowhere before all that is next to it: it seeps, and doesn't turn up in spots
        for (y in 11..68) for (x in 11..108) if (x != 60 || y != 40) {
            val i = x + y * w; assertTrue((-1..1).any { dy -> (-1..1).any { dx -> t[i + dx + dy * w] < t[i] } })
        }
        // and not as a circle
        val rim = t.indices.filter { hypot(it % w - 60.0, it / w - 40.0) in 24.0..25.0 }.map { t[it] }
        assertTrue("${rim.min()} to ${rim.max()}", rim.max() > 1.3 * rim.min())
        assertArrayEquals("the same paper", t, times(60, 40) { x, y -> x in 10..109 && y in 10..69 }, 0f)
    }

    @Test fun itGoesRoundWhatIsInItsWay() {
        // a wall with its opening at the bottom
        val t = times(20, 10) { x, y -> x in 5..114 && y in 5..74 && (x !in 58..60 || y > 65) }
        assertTrue(t[62 + 10 * w] > t[57 + 10 * w] * 1.5); assertTrue(t[62 + 10 * w] > t[62 + 70 * w])
    }

    @Test fun aPartByItselfIsReachedToo() {
        val t = times(20, 40, drop = 4f) { x, y -> y in 5..74 && (x in 5..50 || x in 70..110) }
        assertTrue(t[90 + 40 * w] > 0); assertEquals(0f, t[23 + 40 * w]); assertEquals(-1f, t[60 + 40 * w])
        assertTrue(times(0, 0) { _, _ -> false }.all { it == -1f })
    }
}
