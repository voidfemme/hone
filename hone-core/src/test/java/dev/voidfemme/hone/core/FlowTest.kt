package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowTest {

    /** Lines of words written at [baseY] steps, each line starting at [indents] x-heights in. */
    private fun page(lines: List<List<String>>, ys: List<Double>, indents: List<Double> = lines.map { 0.0 }, xh: Double = 40.0): List<InkStroke> {
        val out = ArrayList<InkStroke>()
        lines.forEachIndexed { li, ws ->
            var x = 100.0 + indents[li] * xh
            ws.forEachIndexed { wi, t ->
                out.addAll(Fake.word(t, Fake.Style(originX = x, baseY = ys[li], xh = xh, slantDeg = 15.0, seed = li * 10 + wi)).strokes)
                x += Fake.normalized(t).first.maxOf { it.x } * xh + 1.2 * xh
            }
        }
        return out
    }

    private fun flow(strokes: List<InkStroke>, settings: FlowSettings): Triple<PageLayout, List<FlowBlock>, FlowResult> {
        val layout = Layout.analyze(strokes)
        val frames = HashMap<String, WordFrame>()
        val target = Cleanup.target(layout)!!
        Cleanup.apply(strokes, CleanupSettings(0.0, 0.0, 0.0, 0.0, 0.0), layout, target, frames = frames)
        val blocks = Flow.blocks(layout)
        return Triple(layout, blocks, Flow.place(blocks, strokes.associateBy { it.id }, frames, settings, target.xHeight, target.wordGap))
    }

    private val text = listOf(listOf("help", "gully", "phylum"), listOf("glyph", "hymn", "yelp"), listOf("hill", "gap", "lully"))

    @Test fun wordsWrapInsideTheWidthAndKeepReadingOrder() {
        val strokes = page(text, listOf(300.0, 420.0, 540.0))
        val (layout, _, r) = flow(strokes, FlowSettings(width = 700.0, xHeight = 30.0))
        val right = 700.0 - 2.0 * 30.0
        for (p in r.placed) assertTrue("${p.key} ends at ${p.box.maxX}", p.box.maxX <= right + 1)
        val order = layout.lines.flatMap { l -> l.words.sortedBy { it.box.minX } }.map { it.key }
        assertEquals(order, r.placed.map { it.key })
        // reading order on screen: line by line, left to right
        r.placed.zipWithNext { a, b -> assertTrue(b.line > a.line || (b.line == a.line && b.box.minX > a.box.maxX)) }
        assertEquals(strokes.size, r.strokes.size)
    }

    @Test fun shrinkingFitsMoreOnALine() {
        val strokes = page(text, listOf(300.0, 420.0, 540.0))
        val big = flow(strokes, FlowSettings(width = 900.0, xHeight = 40.0)).third
        val small = flow(strokes, FlowSettings(width = 900.0, xHeight = 16.0)).third
        assertTrue(small.placed.maxOf { it.line } < big.placed.maxOf { it.line })
        assertTrue(small.height < big.height)
    }

    @Test fun wordsOnOneLineShareABaseline() {
        // words made only of x-height letters: their bottoms sit on the baseline
        val strokes = page(listOf(listOf("mum", "nun", "mini"), listOf("unum", "mum")), listOf(300.0, 420.0))
        val (_, _, r) = flow(strokes, FlowSettings(width = 2000.0, xHeight = 30.0))
        val first = r.placed.filter { it.line == 0 }
        assertEquals("one paragraph, so both lines join up", 5, first.size)
        val bottoms = first.map { it.box.maxY }
        assertTrue("bottoms $bottoms", bottoms.max() - bottoms.min() < 0.15 * 30)
    }

    @Test fun bigGapsAndIndentsStartParagraphs() {
        val strokes = page(listOf(listOf("help", "gully"), listOf("glyph", "hymn"), listOf("hill", "gap"), listOf("yelp", "lully")),
            listOf(300.0, 420.0, 780.0, 900.0), indents = listOf(0.0, 0.0, 0.0, 3.0))
        val (_, blocks, _) = flow(strokes, FlowSettings(width = 2000.0))
        val paras = blocks.filterIsInstance<FlowBlock.Paragraph>().map { it.words.size }
        assertEquals(listOf(4, 2, 2), paras)
    }

    @Test fun drawingsStayWholeBetweenParagraphs() {
        val words = page(listOf(listOf("help", "gully"), listOf("hill", "gap")), listOf(300.0, 900.0))
        val doodle = listOf(Fake.circle(250.0, 600.0, 90.0, mapOf(Tags.KIND to Tags.DOODLE)), Fake.circle(330.0, 600.0, 40.0, mapOf(Tags.KIND to Tags.DOODLE)))
        val (_, blocks, r) = flow(words + doodle, FlowSettings(width = 1200.0, xHeight = 30.0))
        assertEquals(listOf("P", "F", "P"), blocks.map { if (it is FlowBlock.Figure) "F" else "P" })
        assertEquals(2, (blocks[1] as FlowBlock.Figure).strokes.size)
        val fig = r.placed.filter { it.key.startsWith("f:") }.map { it.box }.reduce { a, b -> a.union(b) }
        val above = r.placed.filter { it.key == blocks.filterIsInstance<FlowBlock.Paragraph>()[0].words.last().key }.single().box
        val below = r.placed.filter { it.key == blocks.filterIsInstance<FlowBlock.Paragraph>()[1].words.first().key }.single().box
        assertTrue(fig.minY > above.maxY - 1 && fig.maxY < below.minY + 1)
    }

    @Test fun scrollingShiftsEverythingUp() {
        val strokes = page(text, listOf(300.0, 420.0, 540.0))
        val layout = Layout.analyze(strokes)
        val blocks = Flow.blocks(layout)
        val a = Flow.place(blocks, strokes.associateBy { it.id }, emptyMap(), FlowSettings(width = 800.0), 40.0, 1.2)
        val b = Flow.place(blocks, strokes.associateBy { it.id }, emptyMap(), FlowSettings(width = 800.0), 40.0, 1.2, scroll = 100.0)
        a.placed.zip(b.placed).forEach { (p, q) -> assertEquals(p.box.minY - 100, q.box.minY, 0.01) }
    }

    /** Deep loops and tall letters on neighbouring lines never touch; plain lines keep their spacing. */
    @Test fun linesClearTheInkAboveThem() {
        val xh = 40.0
        val deepG = listOf(Vec(0.9, -0.7), Vec(0.5, -1.0), Vec(0.1, -0.6), Vec(0.3, -0.1), Vec(0.8, -0.2), Vec(0.9, -0.9),
            Vec(0.9, 1.0), Vec(0.85, 2.2), Vec(0.6, 2.8), Vec(0.3, 2.5), Vec(0.4, 1.6), Vec(0.9, 0.6), Vec(1.3, -0.2))
        val texts = listOf("gum", "hill", "gum", "lily", "help", "gum", "hymn", "plum")
        val strokes = ArrayList<InkStroke>()
        var x = 100.0
        for ((i, t) in texts.withIndex()) {
            val rep = if (t == "gum") mapOf(0 to deepG) else emptyMap()
            strokes.addAll(Fake.word(t, Fake.Style(originX = x, baseY = 300.0, xh = xh, seed = i), rep).strokes)
            x += Fake.normalized(t, replace = rep).first.maxOf { it.x } * xh + 1.2 * xh
        }
        val (_, _, r) = flow(strokes, FlowSettings(width = 520.0, xHeight = 30.0, lineSpacing = 2.6))
        assertTrue(r.placed.maxOf { it.line } >= 2)
        for (a in r.placed) for (b in r.placed) if (b.line == a.line + 1 && a.box.maxX > b.box.minX && a.box.minX < b.box.maxX) {
            assertTrue("${a.key} on line ${a.line} touches ${b.key} below", b.box.minY >= a.box.maxY + 0.2 * 30)
        }
        // with nothing tall or deep, lines sit exactly line-spacing apart
        val plain = page(listOf(listOf("nun", "mum", "unum", "minimum", "nun", "mum")), listOf(300.0))
        val (_, _, p) = flow(plain, FlowSettings(width = 520.0, xHeight = 30.0, lineSpacing = 3.4))
        val bottoms = p.placed.groupBy { it.line }.toSortedMap().values.map { ws -> ws.maxOf { it.box.maxY } }
        bottoms.zipWithNext { a, b -> assertEquals(3.4 * 30, b - a, 0.2 * 30) }
    }

    /** A drawing beside the text, as on a page where you sketched in the margin. */
    private fun withSketch(wrapTag: String?, sketchX: Double): Pair<List<InkStroke>, List<InkStroke>> {
        val words = page(listOf(listOf("help", "gully", "hymn"), listOf("lily", "plum", "yelp"), listOf("hue", "nil", "mug"),
            listOf("pigmy", "hemp", "um"), listOf("glyph", "in", "nail")), listOf(300.0, 420.0, 540.0, 660.0, 780.0))
        val tags = buildMap { put(Tags.KIND, Tags.DOODLE); if (wrapTag != null) put(Tags.WRAP, wrapTag) }
        val sketch = listOf(Fake.circle(sketchX, 420.0, 110.0, tags), Fake.circle(sketchX + 20, 430.0, 50.0, tags))
        return words to sketch
    }

    @Test fun aSketchBesideTheTextFloatsThatSideAndWordsGoAroundIt() {
        val (words, sketch) = withSketch(null, 1100.0)   // drawn to the right of the lines
        val (layout, blocks, r) = flow(words + sketch, FlowSettings(width = 900.0, xHeight = 30.0))
        val figure = blocks.filterIsInstance<FlowBlock.Paragraph>().flatMap { it.items }.filterIsInstance<FlowItem.Figure>().single()
        assertEquals(Wrap.RIGHT, figure.wrap)
        val fig = r.placed.single { it.key.startsWith("f:") }.box
        assertEquals(900.0 - 2 * 30.0, fig.maxX, 1.0)                    // at the right margin
        val wordsBeside = r.placed.filter { !it.key.startsWith("f:") && it.box.maxY > fig.minY && it.box.minY < fig.maxY }
        assertTrue("some words sit beside it", wordsBeside.isNotEmpty())
        for (w in wordsBeside) assertTrue("${w.key} runs into the sketch", w.box.maxX < fig.minX)
        val below = r.placed.filter { !it.key.startsWith("f:") && it.box.minY > fig.maxY }
        assertTrue("lines below it get the full width again", below.isEmpty() || below.maxOf { it.box.maxX } > fig.minX)
        assertEquals(layout.words.size, r.placed.count { !it.key.startsWith("f:") })
    }

    @Test fun wrapChoicesAreRespected() {
        for ((tag, check) in listOf<Pair<String, (Box, FlowResult) -> Unit>>(
            "left" to { fig, r ->
                assertEquals(2 * 30.0, fig.minX, 1.0)
                for (w in r.placed.filter { !it.key.startsWith("f:") && it.box.maxY > fig.minY && it.box.minY < fig.maxY }) assertTrue(w.box.minX > fig.maxX)
            },
            "center" to { fig, r ->
                assertEquals(450.0, fig.centerX, 2.0)
                for (w in r.placed.filter { !it.key.startsWith("f:") }) assertTrue("nothing beside a centred drawing", w.box.maxY < fig.minY || w.box.minY > fig.maxY)
            },
            "inline" to { fig, r ->
                val line = r.placed.single { it.key.startsWith("f:") }.line
                assertTrue("it sits in a line with words", r.placed.any { !it.key.startsWith("f:") && it.line == line })
            },
        )) {
            val (words, sketch) = withSketch(tag, 1100.0)
            val (_, _, r) = flow(words + sketch, FlowSettings(width = 900.0, xHeight = 30.0))
            check(r.placed.single { it.key.startsWith("f:") }.box, r)
        }
    }

    @Test fun sizeSettingScalesTheDrawing() {
        val (words, sketch) = withSketch("block", 1100.0)
        val big = sketch.map { it.withPoints(it.points, it.tags + (Tags.SCALE to "1.5")) }
        val w1 = flow(words + sketch, FlowSettings(width = 2000.0, xHeight = 30.0)).third.placed.single { it.key.startsWith("f:") }.box.width
        val w2 = flow(words + big, FlowSettings(width = 2000.0, xHeight = 30.0)).third.placed.single { it.key.startsWith("f:") }.box.width
        assertEquals(1.5, w2 / w1, 0.02)
    }

    @Test fun aCacheGivesTheSameLayoutAndReusesWhatDidNotMove() {
        val strokes = page(text, listOf(300.0, 420.0, 540.0))
        val layout = Layout.analyze(strokes)
        val frames = HashMap<String, WordFrame>()
        val target = Cleanup.target(layout)!!
        Cleanup.apply(strokes, CleanupSettings(0.0, 0.0, 0.0, 0.0, 0.0), layout, target, frames = frames)
        val blocks = Flow.blocks(layout)
        val shown = strokes.associateBy { it.id }
        val settings = FlowSettings(width = 700.0, xHeight = 30.0)
        fun run(c: FlowCache?, scroll: Double = 0.0) = Flow.place(blocks, shown, frames, settings, target.xHeight, target.wordGap, scroll, cache = c)
        val plain = run(null)
        val cache = FlowCache()
        val first = run(cache)
        assertEquals(strokes.size, cache.made)
        val again = run(cache)
        assertEquals(0, cache.made)
        assertEquals(strokes.size, cache.reused)
        for (r in listOf(first, again)) {
            assertEquals(plain.placed.map { it.key to it.box }, r.placed.map { it.key to it.box })
            assertEquals(plain.strokes.map { s -> s.points.map { it.x to it.y } }, r.strokes.map { s -> s.points.map { it.x to it.y } })
        }
        // the same strokes, so nothing new was made
        assertTrue(again.strokes.zip(first.strokes).all { (a, b) -> a === b })
        // scrolling moves everything: all made again, and still the same as without a cache
        val scrolled = run(cache, 120.0)
        assertEquals(strokes.size, cache.made)
        assertEquals(run(null, 120.0).placed.map { it.box }, scrolled.placed.map { it.box })
    }
}
