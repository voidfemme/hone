package dev.voidfemme.hand

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class GestureTest {
    private val xh = 40.0
    private var id = 1000L

    /** A stroke through [corners], with points every few px and a little wobble, turned by [turnDeg]. */
    private fun stroke(vararg corners: Pair<Double, Double>, turnDeg: Double = 0.0, wobble: Double = 1.5, seed: Int = 1): InkStroke {
        val rnd = java.util.Random(seed.toLong())
        val pts = ArrayList<InkPoint>()
        val (cx, cy) = corners[0]
        val t = Math.toRadians(turnDeg)
        var time = 0L
        for (i in 1 until corners.size) {
            val (ax, ay) = corners[i - 1]
            val (bx, by) = corners[i]
            val n = maxOf(2, (Math.hypot(bx - ax, by - ay) / 3).toInt())
            for (k in 0 until n) {
                val f = k / n.toDouble()
                var x = ax + (bx - ax) * f + rnd.nextGaussian() * wobble
                var y = ay + (by - ay) * f + rnd.nextGaussian() * wobble
                val rx = cx + (x - cx) * cos(t) - (y - cy) * sin(t)
                val ry = cy + (x - cx) * sin(t) + (y - cy) * cos(t)
                x = rx; y = ry
                pts.add(InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, time)); time += 8
            }
        }
        val (lx, ly) = corners.last()
        pts.add(InkPoint((cx + (lx - cx) * cos(t) - (ly - cy) * sin(t)).toFloat(), (cy + (lx - cx) * sin(t) + (ly - cy) * cos(t)).toFloat(), 0.5f, 0f, 0f, time))
        return InkStroke(pts, 0, 4f, id++)
    }

    @Test fun returnInOneStroke() {
        // down, left, then the arrowhead: up-right, back, down-right
        assertTrue(Gestures.isReturn(listOf(stroke(500.0 to 300.0, 500.0 to 380.0, 400.0 to 380.0, 425.0 to 360.0, 400.0 to 380.0, 425.0 to 400.0)), xh))
        // a sloppier, slightly turned and smaller one
        assertTrue(Gestures.isReturn(listOf(stroke(500.0 to 300.0, 503.0 to 345.0, 445.0 to 347.0, 462.0 to 333.0, 445.0 to 347.0, 462.0 to 362.0, turnDeg = 8.0, wobble = 2.0, seed = 3)), xh))
    }

    @Test fun shakyAndTurnedReturnsStillCount() {
        // up to 2 px of jitter on every point, far shakier than a pen trace; turned up to 10°
        for (w in listOf(0.0, 1.0, 2.0)) for (turn in listOf(-10.0, 0.0, 10.0)) for (seed in 1..4) {
            val r = stroke(500.0 to 300.0, 503.0 to 345.0, 445.0 to 347.0, 462.0 to 333.0, 445.0 to 347.0, 462.0 to 362.0, turnDeg = turn, wobble = w, seed = seed)
            assertTrue("wobble $w turn $turn seed $seed", Gestures.isReturn(listOf(r), xh))
        }
    }

    @Test fun returnWithTheArrowheadSeparate() {
        val hook = stroke(500.0 to 300.0, 500.0 to 380.0, 400.0 to 380.0)
        val head = stroke(428.0 to 358.0, 400.0 to 380.0, 428.0 to 402.0, seed = 2)
        assertTrue(Gestures.isReturn(listOf(hook, head), xh))
        assertTrue(Gestures.isReturn(listOf(head, hook), xh))
    }

    @Test fun lettersAndShapesAreNotReturns() {
        // the hook alone, no arrowhead
        assertFalse(Gestures.isReturn(listOf(stroke(500.0 to 300.0, 500.0 to 380.0, 400.0 to 380.0)), xh))
        // down then right (an L)
        assertFalse(Gestures.isReturn(listOf(stroke(500.0 to 300.0, 500.0 to 380.0, 600.0 to 380.0, 575.0 to 360.0)), xh))
        // a straight line, a circle
        assertFalse(Gestures.isReturn(listOf(stroke(400.0 to 300.0, 400.0 to 400.0)), xh))
        assertFalse(Gestures.isReturn(listOf(Fake.circle(500.0, 300.0, 50.0)), xh))
        // every word the fake writer can write, at the same letter size
        val words = listOf("help", "gully", "human", "mile", "plum", "aiming", "nine", "lagging", "he", "a", "lemming", "hug", "pay",
            "unhappy", "i", "l", "y", "g", "p", "h", "u", "m", "n", "e", "тип", "пи", "ии")
        for ((k, w) in words.withIndex()) {
            val strokes = Fake.word(w, Fake.Style(originX = 100.0, baseY = 300.0, xh = xh, seed = k)).strokes
            for (n in 1..minOf(3, strokes.size)) assertFalse("$w (last $n strokes)", Gestures.isReturn(strokes.takeLast(n), xh))
            assertFalse(w, Gestures.isReturn(strokes.take(3), xh))
        }
    }
}
