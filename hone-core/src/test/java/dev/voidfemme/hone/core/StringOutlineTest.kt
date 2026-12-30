package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.StringLoop
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/** The curve of a string round three pins or more, worked out in few steps, since a pin that is dragged asks for all of it at every frame. */
class StringOutlineTest {
    private val r = java.util.Random(4)
    private fun pins(n: Int) = List(n) { Vec2(200f + 300f * r.nextFloat(), 300f + 300f * r.nextFloat()) }

    @Test fun everyPointIsWhereTheStringIsTaut() {
        repeat(300) {
            val p = pins(3 + it % 5); val l = StringLoop(p, StringLoop.around(p) + 4 + 600 * r.nextFloat())
            for (k in 0 until 24) { val at = l.at(k * PI / 12 + 0.01); assertEquals("$p", l.length, StringLoop.around(p, at.x.toDouble(), at.y.toDouble()), 2e-3); assertEquals(0.0, kotlin.math.abs(kotlin.math.sin(l.angleOf(at) - k * PI / 12 - 0.01)), 1e-4) }
        }
    }

    @Test fun pinsInOneLineToo() {
        val p = listOf(Vec2(100f, 100f), Vec2(200f, 100f), Vec2(260f, 100f)); val l = StringLoop(p, 500.0)
        for (k in 0 until 24) { val at = l.at(k * PI / 12); assertEquals(500.0, StringLoop.around(p, at.x.toDouble(), at.y.toDouble()), 2e-3) }
    }

    @Test fun aWholeOneIsQuick() {
        val all = List(400) { pins(3 + it % 3).let { p -> StringLoop(p, StringLoop.around(p) + 300) } }
        all.take(200).forEach { it.outline }
        val t = System.nanoTime(); all.drop(200).forEach { it.outline }; val ms = (System.nanoTime() - t) / 2e8
        println("one outline: $ms ms, ${all[0].outline.size} points")
        assertTrue("$ms ms", ms < 2)
    }
}
