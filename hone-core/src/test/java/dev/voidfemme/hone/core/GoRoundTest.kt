package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which side of a drawing the words go: a matter of the room beside it, never of how wide the page is. */
class GoRoundTest {
    private val xh = 20.0
    private var id = 1L
    private fun stroke(w: Double, h: Double) = InkStroke(listOf(InkPoint(0f, 0f, 0.5f, 0f, 0f, 0), InkPoint((w * xh).toFloat(), (-h * xh).toFloat(), 0.5f, 0f, 0f, 1)), 0, 2f, id++)
    /** Words [w] letters wide each. */
    private fun text(vararg w: Double) = FlowBlock.Paragraph(w.map { FlowItem.Word(WordGroup(listOf(stroke(it, 1.0)), emptyList())) })
    /** Bullets, each a marker and words of these widths. */
    private fun item(vararg w: Double) = FlowBlock.Paragraph((listOf(0.3) + w.toList()).map { FlowItem.Word(WordGroup(listOf(stroke(it, 1.0)), emptyList())) }, markerItems = 1)
    /** A drawing [w] by [h] letters, its left edge [x] letters from the margin. */
    private fun drawing(x: Double, w: Double, h: Double = 14.0, y: Double = 0.0) = FlowBox(listOf(FlowItem.Figure(listOf(stroke(w, h)), Wrap.INLINE, 1.0)), x, y + h - 2, w + 1, true, id++)

    private class Out(val first: List<Double>, val right: List<Double>, val baselines: List<Double>, val figure: Box)
    /** Laid out on a page [wide] letters wide: where each paragraph's first word begins, and its furthest reach. All from the margin, in letters. */
    private fun lay(wide: Double, blocks: List<FlowBlock.Paragraph>, vararg d: FlowBox): Out {
        val all = (blocks.flatMap { p -> p.words.flatMap { it.strokes } } + d.flatMap { b -> b.items.flatMap { (it as FlowItem.Figure).strokes } }).associateBy { it.id }
        val frames = blocks.flatMap { it.words }.associate { it.key to WordFrame(0.0, xh) }
        val r = Flow.place(blocks, all, frames, FlowSettings(wide * xh, xh), xh, 0.6, boxes = d.toList())
        val at = r.placed.associateBy { it.key }
        fun x(v: Double) = v / xh - 2.0
        return Out(blocks.map { x(at.getValue(it.words[0].key).box.minX) }, blocks.map { p -> p.words.maxOf { x(at.getValue(it.key).box.maxX) } }, r.baselines, r.boxes.values.first().let { Box(x(it.minX), it.minY, x(it.maxX), it.maxY) })
    }

    @Test fun turningThePageLeavesWordsOnTheirSide() {
        val list = listOf(item(4.0, 5.0), item(3.0), item(6.0, 4.0, 3.0))
        // right of the middle on a narrow page, left of it on a wide one
        for (wide in listOf(40.0, 60.0, 90.0)) {
            val o = lay(wide, list, drawing(20.0, 12.0))
            assertTrue("$wide: ${o.first}", o.first.all { it < 4.0 }); assertTrue(o.right.all { it < o.figure.minX })
        }
    }

    @Test fun aLongParagraphWrapsBesideItOnTheSameSide() {
        val long = listOf(text(*DoubleArray(24) { 4.0 }))
        for (wide in listOf(40.0, 60.0, 90.0)) { val o = lay(wide, long, drawing(14.0, 10.0, 8.0)); assertEquals("$wide", 0.0, o.first[0], 0.1); assertTrue("it wraps", o.baselines.size > 2) }
    }

    @Test fun shortLinesFitWhereLongOnesWouldNot() {
        assertEquals(0.0, lay(60.0, listOf(text(3.0)), drawing(6.0, 12.0)).first[0], 0.1)
        assertTrue("no room at the left for this", lay(60.0, listOf(text(*DoubleArray(9) { 4.0 })), drawing(6.0, 12.0)).let { it.first[0] > it.figure.maxX })
        assertTrue("nor at the margin itself", lay(60.0, listOf(text(3.0)), drawing(0.0, 12.0)).let { it.first[0] > it.figure.maxX })
    }

    @Test fun aListIsNotPartedByADrawing() {
        val o = lay(60.0, listOf(item(2.0), item(4.0, 4.0, 4.0), item(2.0)), drawing(6.5, 12.0, 16.0))
        assertTrue("${o.first}", o.first.all { it > o.figure.maxX })
    }

    @Test fun twoDrawingsLeaveTheRoomBetweenThem() {
        val o = lay(80.0, listOf(text(4.0, 4.0, 4.0)), drawing(0.0, 10.0), drawing(40.0, 10.0))
        assertTrue("${o.first}", o.first[0] > 10.0 && o.right[0] < 40.0)
    }

    @Test fun withNoRoomAtAllTheyGoUnderIt() {
        val o = lay(30.0, listOf(text(4.0)), drawing(1.0, 25.0, 10.0)); assertTrue(o.baselines[0] > o.figure.maxY)
    }
}
