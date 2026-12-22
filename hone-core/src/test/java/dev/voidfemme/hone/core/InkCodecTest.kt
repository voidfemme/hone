package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class InkCodecTest {
    private fun stroke(n: Int, seed: Int, tags: Map<String, String> = emptyMap()): InkStroke {
        val r = java.util.Random(seed.toLong())
        var t = 1_765_000_000_000L + seed
        val pts = (0 until n).map { i ->
            t += 4 + r.nextInt(5)
            InkPoint(100f + i * 1.37f + r.nextFloat(), 50f + 20f * kotlin.math.sin(i / 3f) + r.nextFloat(),
                r.nextFloat(), r.nextFloat() * 1.2f, r.nextFloat() * 6.28f - 3.14f, t)
        }
        return InkStroke(pts, 0x80ff6188.toInt(), 3.25f, 1234567890123L + seed, tags)
    }

    @Test fun roundTripKeepsEverythingToItsStep() {
        val strokes = listOf(stroke(40, 1), stroke(1, 2, mapOf("kind" to "doodle", "ключ" to "значение ✓")), stroke(0, 3), stroke(300, 4))
        val back = InkCodec.decode(InkCodec.encode(strokes))
        assertEquals(strokes.size, back.size)
        for ((a, b) in strokes.zip(back)) {
            assertEquals(a.id, b.id); assertEquals(a.color, b.color); assertEquals(a.width, b.width, 0f); assertEquals(a.tags, b.tags)
            assertEquals(a.points.size, b.points.size)
            for ((p, q) in a.points.zip(b.points)) {
                assertTrue(abs(p.x - q.x) <= 0.051f && abs(p.y - q.y) <= 0.051f)
                assertTrue(abs(p.pressure - q.pressure) <= 0.0006f && abs(p.tilt - q.tilt) <= 0.0006f && abs(p.orientation - q.orientation) <= 0.0006f)
                assertEquals(p.timeMs, q.timeMs)
            }
        }
    }

    @Test fun packingWhatWasUnpackedIsStable() {
        val once = InkCodec.pack(listOf(stroke(120, 7), stroke(30, 8)))
        val again = InkCodec.pack(InkCodec.unpack(once))
        assertArrayEquals(once, again)
    }

    @Test fun negativeAndLargeValues() {
        val s = InkStroke(listOf(InkPoint(-5000.25f, -0.04f, 0f, 0f, -3.1416f, 0L), InkPoint(99999.9f, 123456.7f, 1f, 1.57f, 3.1416f, Long.MAX_VALUE / 4)), -1, 0.5f, -42L)
        val b = InkCodec.decode(InkCodec.encode(listOf(s))).single()
        assertEquals(-42L, b.id); assertEquals(-1, b.color)
        assertEquals(-5000.2f, b.points[0].x, 0.06f); assertEquals(123456.7f, b.points[1].y, 0.06f)
        assertEquals(Long.MAX_VALUE / 4, b.points[1].timeMs)
    }

    @Test fun muchSmallerThanSpelledOut() {
        val strokes = (0 until 20).map { stroke(60, it) }
        val packed = InkCodec.encode(strokes).length
        // the old format: every point an object with six named fields
        val spelled = strokes.sumOf { s -> s.points.sumOf { p -> """{"x":${p.x},"y":${p.y},"pressure":${p.pressure},"tilt":${p.tilt},"orientation":${p.orientation},"timeMs":${p.timeMs}},""".length } }
        assertTrue("packed $packed vs $spelled", packed * 5 < spelled)
    }
}
