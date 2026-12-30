package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live drawings: what makes one live goes with its ink, and a pose changes nothing that is kept. */
class LiveTest {
    private fun line(vararg p: Pair<Int, Int>) = InkStroke(p.mapIndexed { i, (x, y) -> InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, i.toLong()) }, 0, 1f, InkStroke.nextId())
    private val hand = line(0 to 0, 0 to 10)
    private val swing = DocFigure(1, listOf(hand), live = listOf(Live(follow = Follow(Binding.PageValue("x"), Follow.How.TURN, Vec(0.0, 10.0)), frames = listOf(listOf(line(5 to 0, 5 to 10))))))
    private val tree = DocFigure(2, listOf(line(0 to 0, 20 to 0, 20 to 20)))
    private fun at(s: InkStroke) = s.points.map { Math.round(it.x) to Math.round(it.y) }

    @Test fun joinedItGoesOnAndSplitItIsAsItWas() {
        val j = JoinDrawings.join(listOf(tree, swing), listOf(Box(0.0, 0.0, 20.0, 20.0), Box(4.0, 6.0, 4.0, 16.0)))!!
        val l = j.live.single()
        assertEquals(listOf(4 to 6, 4 to 16), at(j.strokes.single(l::governs)))
        assertEquals(listOf(9 to 6, 9 to 16), at(l.frames[0][0])); assertEquals(Vec(4.0, 16.0), l.follow!!.about)
        val parts = JoinDrawings.split(j, Box(0.0, 0.0, 20.0, 20.0))!!.map { it.first }
        assertTrue(parts[0].live.isEmpty()); assertEquals(null, parts[1].live.single().part)
        assertEquals(listOf(9 to 6, 9 to 16), at(parts[1].live[0].frames[0][0]))
        // joined twice, and taken apart twice
        val jj = JoinDrawings.join(listOf(j, tree), listOf(Box(0.0, 0.0, 20.0, 20.0), Box(0.0, 0.0, 20.0, 20.0)))!!
        assertEquals("0.1", jj.live[0].part); assertEquals(1, jj.strokes.count(jj.live[0]::governs))
        assertEquals("1", JoinDrawings.split(jj, Box(0.0, 0.0, 20.0, 20.0))!![0].first.live[0].part)
    }

    @Test fun turnedAndCopiedWithItsFrames() {
        val t = FigureRotate.rotated(swing, 90.0).live[0]
        assertEquals(listOf(5 to 10, -5 to 10), at(t.frames[0][0])); assertEquals(-5.0, t.follow!!.about!!.x, 1e-6)
        val d = Doc("a", 0, emptyList()).paste(listOf(listOf(swing)), Where.End).first.liveFigures().single()
        assertTrue(d.live[0].frames[0][0].id != swing.live[0].frames[0][0].id)
    }

    @Test fun aPoseTurnsStretchesAndSwaps() {
        val l = swing.live[0]
        assertEquals(listOf(10 to 10, 0 to 10), at(l.posed(swing.strokes, Pose(turn = 90.0, about = Vec(0.0, 10.0))).single()))
        assertEquals(listOf(0 to 5, 0 to 10), at(l.posed(swing.strokes, Pose(tall = 0.5, about = Vec(0.0, 10.0))).single()))
        assertEquals(listOf(5 to 0, 5 to 10), at(l.posed(swing.strokes, Pose(frame = 1)).single()))
        assertEquals(l.follow, Follow.read(l.follow!!.write()))
    }

    @Test fun placedAsItsInkIs() {
        val p = FigurePlace.between(swing.strokes, listOf(line(30 to 40, 30 to 60)))!!
        assertEquals(2.0, p.k, 1e-9); assertEquals(Vec(40.0, 40.0), p.of(Vec(5.0, 0.0))); assertEquals(Vec(5.0, 0.0), p.back(Vec(40.0, 40.0)))
    }
}
