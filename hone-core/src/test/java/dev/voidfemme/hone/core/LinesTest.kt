package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Test

/** Paragraphs with lines close together, full of ascenders and descenders. */
class LinesTest {

    /** Writes [lines] of words, [spacingXh] x-heights apart, with an optional tilt per line. */
    private fun paragraph(lines: List<List<String>>, spacingXh: Double, xh: Double = 40.0, tilt: Double = 0.0): Pair<List<InkStroke>, List<List<Fake.Word>>> {
        val all = ArrayList<InkStroke>()
        val words = lines.mapIndexed { li, ws ->
            var x = 100.0 + (li % 2) * 25.0
            ws.mapIndexed { wi, t ->
                val base = 300.0 + li * spacingXh * xh + tilt * (x - 100.0)
                val w = Fake.word(t, Fake.Style(originX = x, baseY = base, xh = xh, slantDeg = 18.0, tilt = tilt, seed = li * 10 + wi, jitter = 0.6))
                x += Fake.normalized(t).first.maxOf { it.x } * xh + 1.3 * xh
                all.addAll(w.strokes)
                w
            }
        }
        return all to words
    }

    private val text = listOf(
        listOf("help", "gully", "phylum"),
        listOf("glyph", "hymn", "yelp", "plug"),
        listOf("hill", "gap", "lully"),
        listOf("ply", "him"),
    )

    @Test fun closeLinesWithAscendersAndDescendersStaySeparate() {
        for (spacing in listOf(2.6, 3.0, 3.6)) {
            val (strokes, words) = paragraph(text, spacing)
            val layout = Layout.analyze(strokes)
            assertEquals("lines at spacing $spacing", 4, layout.lines.size)
            assertEquals("words per line at spacing $spacing", text.map { it.size }, layout.lines.map { it.words.size })
            // every written word comes back as exactly one word, with its own strokes
            for (w in words.flatten()) assertEquals(w.strokes.map { it.id }.toSet(), layout.wordOf(w.strokes[0].id)!!.ids)
        }
    }

    @Test fun slightlyTiltedLinesStaySeparate() {
        val (strokes, _) = paragraph(text, 2.8, tilt = 0.06)
        val layout = Layout.analyze(strokes)
        assertEquals(4, layout.lines.size)
        assertEquals(text.map { it.size }, layout.lines.map { it.words.size })
    }

    @Test fun oneShortLineAloneStillWorks() {
        val (strokes, _) = paragraph(listOf(listOf("um")), 3.0)
        assertEquals(1, Layout.analyze(strokes).lines.size)
    }

    /**
     * Like the page in the screenshot: full lines about 3 x-heights apart, a line with
     * a single short word squeezed between two of them, and a short last line.
     */
    @Test fun shortLinesAreLinesToo() {
        val xh = 40.0
        val rows = listOf(
            0.0 to listOf("hey", "gully", "help", "in", "plum", "glyph"),
            4.4 to listOf("um"),
            7.4 to listOf("hue", "nil", "hymn", "glum", "lily"),
            10.3 to listOf("pigmy", "lummy", "hemp", "mug"),
            13.3 to listOf("piney", "in", "mylam", "plump", "yelp"),
            16.7 to listOf("hug", "my"),
        )
        for ((_, ws) in rows) for (w in ws) for (c in w) check(c in Fake.shapes.keys) { "test alphabet has no $c" }
        val strokes = ArrayList<InkStroke>()
        val words = rows.mapIndexed { li, (dy, ws) ->
            var x = 100.0
            ws.mapIndexed { wi, t ->
                val w = Fake.word(t, Fake.Style(originX = x, baseY = 300.0 + dy * xh, xh = xh, slantDeg = 20.0, seed = li * 10 + wi, jitter = 0.8))
                x += Fake.normalized(t).first.maxOf { it.x } * xh + 1.1 * xh
                strokes.addAll(w.strokes)
                w
            }
        }
        val layout = Layout.analyze(strokes)
        assertEquals("lines", rows.size, layout.lines.size)
        assertEquals(rows.map { it.second.size }, layout.lines.map { it.words.size })
        for (w in words.flatten()) assertEquals(w.text, w.strokes.map { it.id }.toSet(), layout.wordOf(w.strokes[0].id)!!.ids)
    }

    /**
     * A short word whose loop hangs far below the line (like a cursive f or g written
     * big) at the end of a line, with the next line close under it. Its middle sits
     * nearer the next line, but its letters belong to this one.
     */
    @Test fun deepLoopsStayOnTheirLine() {
        val xh = 40.0
        // a g whose descender loop reaches 2.8 x-heights down
        val deepG = listOf(Vec(0.9, -0.7), Vec(0.5, -1.0), Vec(0.1, -0.6), Vec(0.3, -0.1), Vec(0.8, -0.2), Vec(0.9, -0.9),
            Vec(0.9, 1.0), Vec(0.85, 2.2), Vec(0.6, 2.8), Vec(0.3, 2.5), Vec(0.4, 1.6), Vec(0.9, 0.6), Vec(1.3, -0.2))
        for (spacing in listOf(3.0, 3.4)) {
            val strokes = ArrayList<InkStroke>()
            val words = ArrayList<Fake.Word>()
            val rows = listOf(listOf("help", "in", "hum", "gum"), listOf("hymn", "lily", "plum", "um"), listOf("nil", "hue", "gum"))
            rows.forEachIndexed { li, ws ->
                var x = 100.0
                ws.forEachIndexed { wi, t ->
                    val replace = if (t == "gum") mapOf(0 to deepG) else emptyMap()
                    val w = Fake.word(t, Fake.Style(originX = x, baseY = 300.0 + li * spacing * xh, xh = xh, slantDeg = 18.0, seed = li * 10 + wi, jitter = 0.6), replace)
                    x += Fake.normalized(t, replace = replace).first.maxOf { it.x } * xh + 1.2 * xh
                    strokes.addAll(w.strokes); words.add(w)
                }
            }
            val layout = Layout.analyze(strokes)
            assertEquals("spacing $spacing", rows.map { it.size }, layout.lines.map { it.words.size })
            for (w in words) assertEquals("${w.text} at spacing $spacing", w.strokes.map { it.id }.toSet(), layout.wordOf(w.strokes[0].id)!!.ids)
        }
    }
}
