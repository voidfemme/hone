package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A drawing keeps its size and place unless you resize or move it by hand. */
class FixedDrawingsTest {
    private val ring = Fake.circle(400.0, 300.0, 100.0, mapOf(Tags.KIND to Tags.DOODLE))   // 200 x 200

    private fun lay(blocks: List<FlowBlock>, boxes: List<FlowBox>, strokes: List<InkStroke>, settings: FlowSettings, source: Double = 40.0): FlowResult =
        Flow.place(blocks, strokes.associateBy { it.id }, emptyMap(), settings, source, 1.2, 0.0, boxes)

    private fun figureBox(r: FlowResult, f: InkStroke) = r.placed.first { it.key == Flow.figureKey(listOf(f)) }.box

    private fun docWith(scale: Double = 1.0, wrap: Wrap = Wrap.BLOCK) =
        Doc.empty("d").insert(Where.End, listOf(DocFigure(Doc.newId(), listOf(ring), wrap, scale)))

    @Test fun sizeIgnoresLetterSizeAndSourceWritingSize() {
        val d = docWith()
        val a = figureBox(lay(d.toFlow(), d.toBoxes(), listOf(ring), FlowSettings(width = 900.0, xHeight = 20.0), source = 40.0), ring)
        val b = figureBox(lay(d.toFlow(), d.toBoxes(), listOf(ring), FlowSettings(width = 900.0, xHeight = 60.0), source = 25.0), ring)
        assertEquals(200.0, a.width, 0.5); assertEquals(200.0, a.height, 0.5)
        assertEquals(a.width, b.width, 0.01); assertEquals(a.height, b.height, 0.01)
    }

    @Test fun narrowPageDoesNotShrinkIt() {
        val d = docWith()
        val wide = figureBox(lay(d.toFlow(), d.toBoxes(), listOf(ring), FlowSettings(width = 1200.0, xHeight = 30.0)), ring)
        val narrow = figureBox(lay(d.toFlow(), d.toBoxes(), listOf(ring), FlowSettings(width = 250.0, xHeight = 30.0)), ring)
        assertEquals(wide.width, narrow.width, 0.01)
    }

    @Test fun inlineDrawingsAreNotCappedToTheLineHeight() {
        val d = docWith(wrap = Wrap.INLINE)
        val r = figureBox(lay(d.toFlow(), d.toBoxes(), listOf(ring), FlowSettings(width = 900.0, xHeight = 20.0)), ring)
        assertEquals(200.0, r.height, 0.5)
    }

    @Test fun onlyYourOwnSizeSettingResizesIt() {
        val d = docWith(scale = 1.5)
        val r = figureBox(lay(d.toFlow(), d.toBoxes(), listOf(ring), FlowSettings(width = 900.0, xHeight = 20.0)), ring)
        assertEquals(300.0, r.width, 0.5)
    }

    @Test fun aPinnedDrawingStaysPutWhateverIsWrittenAround() {
        val s = FlowSettings(width = 900.0, xHeight = 30.0)
        val pinned = docWith().let { d -> d.place(setOf(d.items.first().id), 3.0, 4.0, 8.0) }
        val first = figureBox(lay(pinned.toFlow(), pinned.toBoxes(), listOf(ring), s), ring)
        // other text size, other width: it moves with nothing but the letter-size units of its place
        val again = figureBox(lay(pinned.toFlow(), pinned.toBoxes(), listOf(ring), s.copy(width = 500.0)), ring)
        assertEquals(first.minX, again.minX, 0.01); assertEquals(first.minY, again.minY, 0.01)
        assertEquals(200.0, again.width, 0.5)
    }

    @Test fun figureSpotPutsTheDrawingExactlyWhereItWas() {
        val s = FlowSettings(width = 900.0, xHeight = 30.0)
        val ink = Box(300.0, 200.0, 500.0, 400.0)
        val spot = DocWrite.figureSpot(ink, s.margin * s.xHeight, s.top, s.xHeight)
        val d = docWith().let { d -> d.place(setOf(d.items.first().id), spot.x, spot.y, spot.width) }
        val r = figureBox(lay(d.toFlow(), d.toBoxes(), listOf(ring), s), ring)
        assertEquals(ink.minX, r.minX, 1.0); assertEquals(ink.maxY, r.maxY, 1.0)
    }

    @Test fun pinFiguresTurnsFlowDrawingsIntoFreeBlocksAndLeavesOthers() {
        val a = Fake.circle(300.0, 300.0, 50.0); val b = Fake.circle(300.0, 700.0, 50.0)
        var d = Doc.empty("d").insert(Where.End, listOf(DocFigure(Doc.newId(), listOf(a)), DocFigure(Doc.newId(), listOf(b))))
        val figs = d.flowFigures()
        assertEquals(2, figs.size)
        d = d.pinFigures(mapOf(figs[0].id to FigureSpot(1.0, 2.0, 5.0)))
        assertEquals(1, d.boxes.size)
        assertEquals(1, d.flowFigures().size)
        assertTrue(d.boxes.single().items.single().id == figs[0].id)
    }
}
