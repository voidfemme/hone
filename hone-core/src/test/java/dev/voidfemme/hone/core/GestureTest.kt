package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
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

    /** A bend from going down to going left: a quarter of an ellipse, centred at ([cx], [cy]). */
    private fun bend(x0: Double, y0: Double, down: Double, left: Double, r: Double, steps: Int = 10): List<Pair<Double, Double>> {
        // straight down to where the bend starts, round the bend, then straight left
        val out = ArrayList<Pair<Double, Double>>()
        out.add(x0 to y0)
        val cx = x0 - r
        val cy = y0 + down - r
        for (k in 0..steps) {
            val t = Math.PI / 2 * k / steps   // 0: heading down at (x0, cy); pi/2: heading left at (cx, y0 + down)
            out.add(cx + r * cos(t) to cy + r * sin(t))
        }
        out.add(x0 - left to y0 + down)
        return out
    }

    @Test fun roundedReturnsCount() {
        for (r in listOf(15.0, 30.0, 45.0)) for (turn in listOf(-10.0, 0.0, 10.0)) for (seed in 1..3) {
            val hook = bend(500.0, 300.0, 80.0, 100.0, r)
            // arrowhead in the same stroke
            val one = stroke(*(hook + listOf(425.0 to 360.0, 400.0 to 380.0, 425.0 to 400.0)).toTypedArray(), turnDeg = turn, wobble = 1.0, seed = seed)
            assertTrue("one stroke, bend $r turn $turn seed $seed", Gestures.isReturn(listOf(one), xh))
            // arrowhead separate
            val h = stroke(*hook.toTypedArray(), turnDeg = turn, wobble = 1.0, seed = seed)
            val head = stroke(428.0 to 358.0, 400.0 to 380.0, 428.0 to 402.0, turnDeg = turn, seed = seed + 9)
            assertTrue("two strokes, bend $r turn $turn seed $seed", Gestures.isReturn(listOf(h, head), xh))
        }
        // a whole quarter circle, no straight parts at all
        val arc = bend(500.0, 300.0, 70.0, 70.0, 70.0, steps = 16)
        assertTrue(Gestures.isReturn(listOf(stroke(*(arc + listOf(455.0 to 352.0, 430.0 to 370.0, 455.0 to 390.0)).toTypedArray())), xh))
    }

    @Test fun roundedHookWithoutArrowheadIsNot() {
        assertFalse(Gestures.isReturn(listOf(stroke(*bend(500.0, 300.0, 80.0, 100.0, 30.0).toTypedArray())), xh))
        // a j-like curve: down, round, and back up to the left
        val j = bend(500.0, 300.0, 80.0, 60.0, 30.0) + listOf(420.0 to 340.0)
        assertFalse(Gestures.isReturn(listOf(stroke(*j.toTypedArray())), xh))
    }

    @Test fun marginArrows() {
        for (turn in listOf(-8.0, 0.0, 8.0)) for (seed in 1..3) {
            // ↑ drawn bottom to top, head in the same stroke: up to the tip, down-left barb, back, down-right barb
            val up1 = stroke(100.0 to 400.0, 100.0 to 330.0, 85.0 to 345.0, 100.0 to 330.0, 115.0 to 345.0, turnDeg = turn, seed = seed)
            assertEquals("up one stroke $turn $seed", 1, Gestures.lineArrow(listOf(up1), xh))
            // (two-stroke ones upright: the helper turns each stroke about its own start)
            // ↓ as a shaft and a separate v
            val shaft = stroke(100.0 to 330.0, 100.0 to 400.0, seed = seed)
            val head = stroke(84.0 to 384.0, 100.0 to 401.0, 116.0 to 384.0, seed = seed + 5)
            assertEquals("down two strokes $turn $seed", -1, Gestures.lineArrow(listOf(shaft, head), xh))
            // ↑ as a shaft and a separate ^
            val shaftUp = stroke(100.0 to 400.0, 100.0 to 330.0, seed = seed)
            val hat = stroke(85.0 to 346.0, 100.0 to 329.0, 115.0 to 346.0, seed = seed + 7)
            assertEquals("up two strokes $turn $seed", 1, Gestures.lineArrow(listOf(shaftUp, hat), xh))
        }
    }

    @Test fun notArrows() {
        // a t: shaft and a flat crossbar near the top
        val t = stroke(100.0 to 320.0, 100.0 to 400.0)
        val bar = stroke(82.0 to 345.0, 118.0 to 345.0, seed = 3)
        assertEquals(0, Gestures.lineArrow(listOf(t, bar), xh))
        // a plain line, an l, a 1 with a flag only on one side
        assertEquals(0, Gestures.lineArrow(listOf(stroke(100.0 to 320.0, 100.0 to 400.0)), xh))
        assertEquals(0, Gestures.lineArrow(listOf(stroke(88.0 to 340.0, 100.0 to 320.0, 100.0 to 400.0)), xh))
        // a return mark isn't an arrow
        assertEquals(0, Gestures.lineArrow(listOf(stroke(500.0 to 300.0, 500.0 to 380.0, 400.0 to 380.0, 425.0 to 360.0, 400.0 to 380.0, 425.0 to 400.0)), xh))
        // letters
        for ((k, w) in listOf("l", "i", "h", "y", "p", "u", "n").withIndex()) {
            val strokes = Fake.word(w, Fake.Style(originX = 100.0, baseY = 300.0, xh = xh, seed = k)).strokes
            assertEquals(w, 0, Gestures.lineArrow(strokes, xh))
        }
    }
}
