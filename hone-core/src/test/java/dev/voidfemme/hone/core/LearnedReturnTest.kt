package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedReturnTest {
    private val xh = 40.0

    /** A path through [xy] (scaled by [k], moved by [dx], [dy]) as a stroke with plenty of points. */
    private fun stroke(xy: List<Pair<Double, Double>>, k: Double = 1.0, dx: Double = 0.0, dy: Double = 0.0, wobble: Double = 0.0): InkStroke {
        val pts = ArrayList<InkPoint>()
        var t = 0L
        val r = java.util.Random(7)
        for (i in 0 until xy.size - 1) for (s in 0 until 10) {
            val f = s / 10.0
            val x = (xy[i].first + (xy[i + 1].first - xy[i].first) * f) * k + dx + wobble * r.nextGaussian()
            val y = (xy[i].second + (xy[i + 1].second - xy[i].second) * f) * k + dy + wobble * r.nextGaussian()
            pts.add(InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, t)); t += 4
        }
        return InkStroke(pts, 0, 2f)
    }

    // a loose, rounded return: down with a lean, a wide curve left, a little flick up at the end
    private val mine = listOf(0.0 to 0.0, 4.0 to 30.0, 0.0 to 48.0, -20.0 to 56.0, -50.0 to 54.0, -42.0 to 46.0)

    @Test fun aReturnLikeTheOnesYouDrewPasses() {
        val learned = (0 until 4).map { Gestures.shape(listOf(stroke(mine, 1.0 + it * 0.1, wobble = 0.6)))!! }
        assertTrue(Gestures.likeLearned(listOf(stroke(mine, 1.3, 500.0, 200.0, wobble = 0.8)), xh, learned))
    }

    @Test fun otherShapesDoNot() {
        val learned = (0 until 4).map { Gestures.shape(listOf(stroke(mine, 1.0 + it * 0.1, wobble = 0.6)))!! }
        // a level line
        assertFalse(Gestures.likeLearned(listOf(stroke(listOf(0.0 to 0.0, 60.0 to 0.0, 120.0 to 2.0))), xh, learned))
        // a small j-like hook, too small to be a return
        assertFalse(Gestures.likeLearned(listOf(stroke(mine, 0.3)), xh, learned))
        // nothing learned yet: only the built-in rules decide
        assertFalse(Gestures.likeLearned(listOf(stroke(mine, 1.2)), xh, emptyList()))
    }
}
