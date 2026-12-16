package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tan

/** Dots and crosses written after the word, the way most cursive writers do. */
class MarksTest {

    /** A long, slightly rising t-cross swept across most of the word, written last. */
    private fun cross(st: Fake.Style, fromXh: Double, toXh: Double, atXh: Double = -1.15): InkStroke {
        val t = tan(Math.toRadians(st.slantDeg))
        var time = 90_000L
        val pts = (0..30).map { k ->
            val nx = lerp(fromXh, toXh, k / 30.0)
            val v = (atXh - 0.1 * k / 30.0) * st.xh
            val x = st.originX + nx * st.xh - v * t
            time += 8
            InkPoint(x.toFloat(), (st.baseY + v).toFloat(), 0.5f, 0f, 0f, time)
        }
        return InkStroke(pts, 0, 4f)
    }

    @Test fun longEndOfWordCrossIsAMarkNotALetter() {
        val st = Fake.Style()
        val w = Fake.word("lil", st)
        val x = cross(st, -0.1, 1.9)
        val layout = Layout.analyze(w.strokes + x)
        assertEquals(1, layout.words.size)
        val word = layout.words[0]
        assertEquals(listOf(w.strokes[0].id), word.main.map { it.id })
        assertTrue("cross kept with the word", x.id in word.minor.map { it.id })

        // and alignment finds the letters where they are (alignBest: a lone short word
        // with two ascenders out of three is exactly where the plain x-height guess fails)
        val (_, a) = Aligner.alignBest(word, layout.lines[0].metrics, "lil", Fake.library("li"))
        assertEquals(0, a.missingCount)
        assertTrue("letters ${a.letters.map { it.status }}", a.goodFraction > 0.6)
        assertTrue(a.extras.isEmpty())
    }

    @Test fun promptStyleWordWithCrossAndDot() {
        // everything tagged as text, like the Samples screen does
        val st = Fake.Style()
        val w = Fake.word("nil", st)
        val x = cross(st, 1.4, 2.6)
        val strokes = (w.strokes + x).map { it.withPoints(it.points, mapOf(Tags.KIND to Tags.TEXT)) }
        val layout = Layout.analyze(strokes)
        val main = layout.lines.flatMap { l -> l.words.flatMap { it.main } }
        assertEquals(1, main.size)
    }

    @Test fun alignBestRecoversTheXHeightOfAnAscenderHeavyWord() {
        val st = Fake.Style()
        val w = Fake.word("lil", st)
        val layout = Layout.analyze(w.strokes)
        val m = layout.lines[0].metrics
        val (ink, a) = Aligner.alignBest(layout.words[0], m, "lil", Fake.library("li"))
        assertEquals(st.xh, ink.metrics.xHeight, 0.2 * st.xh)
        assertEquals(3, a.letters.count { it.status == LetterStatus.GOOD })
        // on an ordinary word it agrees with the plain measurement
        val w2 = Fake.word("minimum", st)
        val l2 = Layout.analyze(w2.strokes)
        val (ink2, _) = Aligner.alignBest(l2.words[0], l2.lines[0].metrics, "minimum", Fake.library("minu"))
        assertEquals(st.xh, ink2.metrics.xHeight, 0.15 * st.xh)
    }

    @Test fun aSeparateLetterStrokeTouchingTheBaselineStaysALetter() {
        // "nil" written in two pen-downs: n, then il. Both touch the baseline.
        val st = Fake.Style()
        val w = Fake.word("nil", st)
        val pts = w.strokes[0].points
        val half = pts.size / 3
        val a = InkStroke(pts.subList(0, half), 0, 4f)
        val b = InkStroke(pts.subList(half, pts.size), 0, 4f)
        val layout = Layout.analyze(listOf(a, b) + w.strokes.drop(1))
        assertEquals(setOf(a.id, b.id), layout.words.flatMap { it.main }.map { it.id }.toSet())
    }
}

/** A few bad samples in the library must not swallow whole stretches of a prompt. */
class PoisonedLibraryTest {
    @Test fun badlyCutSamplesCannotEatNeighbours() {
        val st = Fake.Style(slantDeg = 15.0, jitter = 0.5)
        val w = Fake.word("glyph", st)
        val layout = Layout.analyze(w.strokes.map { it.withPoints(it.points, mapOf(Tags.KIND to Tags.TEXT)) })
        // "l" samples that are really "gl", "p" samples that are really "yph"
        val sloppy = LetterLibrary().apply {
            for (c in "lp") repeat(3) { k ->
                add(LetterSample(c.toString(), Form.CURSIVE,
                    resample(Fake.normalized(if (c == 'l') "gl" else "yph").first.map { Vec(it.x * (1 + 0.02 * k), it.y) }, Shape.N), true))
            }
        }
        val (ink, a) = Aligner.alignBest(layout.words[0], layout.lines[0].metrics, "glyph", sloppy)
        assertEquals("all five letters placed: ${a.letters.map { it.status }}", 0, a.missingCount)
        // Bad samples still pull boundaries off (that's what the Letters screen is for),
        // but no letter gets squeezed to nothing, so every boundary dot can be dragged.
        for (l in a.letters) {
            val seg = ink.segment(l.start, l.end)
            val width = (seg.maxOf { it.x } - seg.minOf { it.x }) * ink.metrics.xHeight / st.xh
            assertTrue("${l.char} is $width wide", width > 0.3)
        }
    }
}
