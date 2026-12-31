package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made ink takes little room, and is the same ink. */
class EvenPointsTest {
    private fun made(n: Int, step: Long = 8) = List(n) { InkPoint(it * 1.5f, 100f - it, 0.55f, 0f, 0f, 1_000_000_000_000 + it * step) }
    private val tags = mapOf(Tags.SYNTHETIC to "1", Tags.FONT to "sans")

    @Test fun theSamePointsInLessRoom() {
        val p = made(40); val even = PackedPoints.of(p)
        assertTrue(even is EvenPoints); assertEquals(p, even); assertEquals(p.hashCode(), even.hashCode()); assertSame(even, PackedPoints.of(even))
        // pressed otherwise anywhere, or not evenly in time: written by hand
        for (other in listOf(p.toMutableList().also { it[39] = it[39].copy(pressure = 0.6f) }, p.toMutableList().also { it[20] = it[20].copy(timeMs = it[20].timeMs + 1) }, p.toMutableList().also { it[0] = it[0].copy(tilt = 0.1f) }))
            PackedPoints.of(other).let { assertFalse(it is EvenPoints); assertEquals(other, it) }
        for (n in 0..3) assertEquals(made(n), PackedPoints.of(made(n)))
        assertEquals(made(5, 0), PackedPoints.of(made(5, 0)))
    }

    @Test fun itIsSavedAsBefore() {
        val p = made(40); val a = InkCodec.encode(listOf(InkStroke(p, 7, 2f, 5, tags)))
        val even = PackedPoints.of(p)
        repeat(2) { assertEquals("time $it", a, InkCodec.encode(listOf(InkStroke(even, 7, 2f, 5, tags)))) }
        val back = InkCodec.decode(a).single(); assertTrue(back.points is EvenPoints); assertEquals(a, InkCodec.encode(listOf(back)))
        assertEquals(List(40) { p[it].x }, back.points.map { it.x })
    }

    @Test fun strokesWithTheSameTagsShareThem() {
        val s = InkCodec.decode(InkCodec.encode(List(3) { InkStroke(made(4), 0, 1f, it + 1L, if (it == 1) mapOf("a" to "b") else tags) } + InkStroke(made(4), 0, 1f, 9, tags.toMap())))
        assertEquals(listOf(tags, mapOf("a" to "b"), tags, tags), s.map { it.tags }); assertSame(s[2].tags, s[3].tags)
    }
}
