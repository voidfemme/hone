package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MetricsLayoutTest {

    private fun line(words: List<String>, style: Fake.Style, gapXh: Double = 1.4): List<Fake.Word> {
        var x = style.originX
        return words.mapIndexed { i, w ->
            val fw = Fake.word(w, style.copy(originX = x, baseY = style.baseY + style.tilt * (x - style.originX), seed = style.seed + i))
            val width = Fake.normalized(w).first.maxOf { it.x } * style.xh
            x += width + gapXh * style.xh
            fw
        }
    }

    @Test fun measuresBaselineXHeightAndSlant() {
        val style = Fake.Style(xh = 40.0, slantDeg = 15.0, tilt = 0.04, jitter = 0.6)
        val ws = line(listOf("minimum", "lineman", "gamine"), style)
        val m = Metrics.estimate(ws.flatMap { w -> w.strokes.take(1).map { it.points.vecs() } }, unit = 80.0)
        assertTrue(m.confident)
        assertEquals(0.04, m.baseline.slope, 0.01)
        assertEquals(style.baseY, m.baseline.y(style.originX), 0.2 * style.xh)
        assertEquals(40.0, m.xHeight, 6.0)
        assertEquals(15.0, Math.toDegrees(m.slant), 4.0)
    }

    @Test fun uprightWritingHasNoSlant() {
        val style = Fake.Style(slantDeg = 0.0)
        val ws = line(listOf("nun", "mill"), style)
        val m = Metrics.estimate(ws.map { it.strokes[0].points.vecs() }, unit = 80.0)
        assertEquals(0.0, Math.toDegrees(m.slant), 3.0)
    }

    @Test fun extremaIgnoreSmallWiggles() {
        val pts = (0..400).map { i -> Vec(i.toDouble(), if ((i / 100) % 2 == 0) (i % 100).toDouble() else 100.0 - i % 100) }
        val e = Metrics.extrema(pts, 20.0)
        assertEquals(listOf(true, false, true), e.map { it.isBottom })
    }

    @Test fun splitsLinesWordsDotsAndDoodles() {
        val a = line(listOf("min", "ill", "nine"), Fake.Style(baseY = 300.0))
        val b = line(listOf("lime", "ui"), Fake.Style(baseY = 460.0, seed = 9))
        val drawing = Fake.circle(900.0, 380.0, 200.0)
        val tagged = Fake.circle(1400.0, 300.0, 20.0, mapOf(Tags.KIND to Tags.DOODLE))
        val strokes = (a + b).flatMap { it.strokes } + drawing + tagged

        val layout = Layout.analyze(strokes)
        assertEquals(2, layout.lines.size)
        assertEquals(3, layout.lines[0].words.size)
        assertEquals(2, layout.lines[1].words.size)
        assertEquals(listOf(tagged.id), layout.doodles.map { it.id })
        assertTrue("big drawing left alone", drawing.id in layout.unsure.map { it.id })

        // every dot lands in the word it belongs to
        for (w in a + b) {
            val group = layout.wordOf(w.strokes[0].id)!!
            assertEquals(w.strokes.map { it.id }.toSet(), group.ids)
        }
        // reading order
        assertEquals(a[0].strokes[0].id, layout.words[0].main[0].id)
        assertEquals(b[1].strokes[0].id, layout.words.last().main[0].id)
    }

    @Test fun markedTextIsNeverTreatedAsADrawing() {
        val big = Fake.circle(300.0, 300.0, 300.0, mapOf(Tags.KIND to Tags.TEXT))
        val words = line(listOf("nun"), Fake.Style())
        val layout = Layout.analyze(words.flatMap { it.strokes } + big)
        assertFalse(big.id in layout.unsure.map { it.id })
    }

    @Test fun emptyPage() {
        val layout = Layout.analyze(emptyList())
        assertTrue(layout.lines.isEmpty())
        assertTrue(abs(Layout.sizeUnit(emptyList()) - 20.0) < 1e-9)
    }
}
