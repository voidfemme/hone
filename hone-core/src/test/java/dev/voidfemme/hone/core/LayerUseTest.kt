package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Layers at work: what's touchable, what's shown and exported, what edits are refused, draw order, and Split. */
class LayerUseTest {
    private var n = 0.0
    private fun fig() = DocFigure(Doc.newId(), listOf(Fake.circle(100.0 + (n++) * 10, 100.0, 20.0, mapOf(Tags.KIND to Tags.DOODLE))))
    private fun box(layer: Int = Layers.DRAWINGS, z: Int = 0) = DocBox(Doc.newId(), listOf(fig()), 0.0, 0.0, 10.0, true, layer = layer, z = z)
    private fun key(b: DocBox) = Flow.figureKey((b.items[0] as DocFigure).strokes)
    private fun key(f: DocFigure) = Flow.figureKey(f.strokes)

    private fun doc(vararg boxes: DocBox, flow: DocFigure = fig(), layers: List<DocLayer> = Layers.defaults()) =
        Doc("d", 0L, listOf(Paragraph(listOf(flow))), boxes.toList(), DocMeta(layers = layers))

    // ---- what the pen can touch ----

    @Test fun nothingIsUntouchableWhenNothingIsLockedOrHidden() {
        val d = doc(box())
        assertTrue(d.untouchableKeys().isEmpty())
        assertTrue(d.textWritable())
    }

    @Test fun lockedLayersAreUntouchableAndOthersAreNot() {
        val b1 = box(); val flow = fig()
        val d = doc(b1, flow = flow).setLayerLocked(Layers.DRAWINGS, true)
        assertEquals(setOf(key(b1)), d.untouchableKeys())
        assertTrue(d.textWritable())
        val t = d.setLayerLocked(Layers.TEXT, true)
        assertEquals(setOf(key(b1), key(flow)), t.untouchableKeys())
        assertFalse(t.textWritable())
    }

    @Test fun hiddenTextCantBeWrittenInto() {
        val d = doc().setLayerVisible(Layers.TEXT, false)
        assertFalse(d.textWritable())
        assertEquals(setOf(key(d.paragraphs[0].items[0] as DocFigure)), d.untouchableKeys())
    }

    @Test fun lockedBoxOfTextOnPaperIsUntouchable() {
        val f1 = DocFrame(Doc.newId(), 0, 4.0, 4.0, 30.0)
        val f2 = DocFrame(Doc.newId(), 0, 4.0, 20.0, 30.0, layer = 2)
        val a = fig(); val b = fig()
        val ls = Layers.defaults() + DocLayer(2, "Notes", locked = true)
        val d = Doc("d", 0L, listOf(Paragraph(listOf(a), frame = f1.id), Paragraph(listOf(b), frame = f2.id)), emptyList(),
            DocMeta(page = PageSetup(), layers = ls), listOf(f1, f2))
        assertEquals(listOf(Layers.TEXT, 2), d.paragraphLayers())
        assertEquals(setOf(key(b)), d.untouchableKeys())
        assertTrue(d.textWritable())
    }

    @Test fun tablesAndTheirCellsAreUntouchableWithTheirLayer() {
        val word = fig()
        val t = DocTable(Doc.newId(), emptyList(), TableGrid(listOf(0.0, 10.0), listOf(0.0, 10.0)), listOf(listOf(word)), 40.0)
        val d = Doc("d", 0L, listOf(Paragraph(listOf(t))), meta = DocMeta(layers = Layers.defaults())).setLayerLocked(Layers.TEXT, true)
        assertEquals(setOf(FlowResult.tableKey(t.id), key(word)), d.untouchableKeys())
    }

    @Test fun touchableLeavesOutLockedPlacesAndTables() {
        val r = FlowResult(emptyList(), listOf(Placed("a", 0, Box(0.0, 0.0, 1.0, 1.0)), Placed("b", 0, Box(2.0, 0.0, 3.0, 1.0))), 10.0,
            tables = mapOf(5L to TableGrid(listOf(0.0, 1.0), listOf(0.0, 1.0)), 6L to TableGrid(listOf(0.0, 1.0), listOf(0.0, 1.0))))
        assertSame(r, r.touchable(emptySet()))
        val t = r.touchable(setOf("b", FlowResult.tableKey(6L)))
        assertEquals(listOf("a"), t.placed.map { it.key })
        assertEquals(setOf(5L), t.tables.keys)
    }

    // ---- refusing edits to locked layers ----

    @Test fun movingOrDeletingALockedBlockIsRefused() {
        val b1 = box(); val b2 = box(layer = Layers.TEXT)
        val d = doc(b1, b2).setLayerLocked(Layers.DRAWINGS, true)
        assertTrue(d.changesLocked(d.moveBox(b1.id, 5.0, 5.0)))
        assertTrue(d.changesLocked(d.remove(setOf(b1.items[0].id))))
        // the unlocked one: fine
        assertFalse(d.changesLocked(d.moveBox(b2.id, 5.0, 5.0)))
    }

    @Test fun writingIntoLockedTextIsRefusedButBlocksAreNot() {
        val d = doc().setLayerLocked(Layers.TEXT, true)
        assertTrue(d.changesLocked(d.insert(Where.End, listOf(fig()))))
        val (withLayer, l) = d.withDrawingLayer()
        val f = fig()
        val placed = withLayer.copy(boxes = withLayer.boxes + DocBox(Doc.newId(), listOf(f), 0.0, 0.0, 5.0, layer = l))
        // the layer list changed (Drawings was usable, so it didn't), and the new block isn't in Text
        assertEquals(Layers.DRAWINGS, l)
        assertFalse(d.changesLocked(placed))
    }

    @Test fun layerChangesAreNeverRefused() {
        val b1 = box()
        val d = doc(b1).setLayerLocked(Layers.DRAWINGS, true)
        assertFalse(d.changesLocked(d.setLayerLocked(Layers.DRAWINGS, false)))
        assertFalse(d.changesLocked(d.removeLayer(Layers.DRAWINGS)))
        assertFalse(d.changesLocked(d.mergeDown(Layers.DRAWINGS)))
        assertFalse(d.changesLocked(d))
    }

    @Test fun nothingLockedNothingRefused() {
        val b1 = box()
        val d = doc(b1)
        assertFalse(d.changesLocked(d.moveBox(b1.id, 9.0, 9.0)))
    }

    // ---- hidden: not shown, exported or searched ----

    @Test fun hiddenLayersAreLeftOutOfTheSvgAndText() {
        val w = (Doc.capture(Fake.word("in").strokes).first { it is DocWord } as DocWord).copy(text = WordText("inn", "en-US", 0.0))
        val b1 = box()
        val d = Doc("d", 0L, listOf(Paragraph(listOf(w))), listOf(b1), DocMeta(layers = Layers.defaults()))
        val all = d.toSvg()
        val noDrawings = d.setLayerVisible(Layers.DRAWINGS, false).toSvg()
        assertTrue(all.count { it == 'M' } > noDrawings.count { it == 'M' })
        val noText = d.setLayerVisible(Layers.TEXT, false)
        assertEquals("", noText.withoutHidden().toPlainText().trim())
        assertTrue(d.withoutHidden().toPlainText().contains("inn"))
    }

    @Test fun hiddenBoxesDontPushTextAround() {
        val b1 = box()
        val d = doc(b1)
        assertEquals(1, d.withoutHidden().toBoxes().size)
        assertEquals(0, d.setLayerVisible(Layers.DRAWINGS, false).withoutHidden().toBoxes().size)
    }

    // ---- draw order ----

    @Test fun strokesAreDrawnLayerByLayer() {
        val low = box(layer = Layers.DRAWINGS, z = 0); val high = box(layer = Layers.DRAWINGS, z = 1)
        val flow = fig()
        // listed front first: drawn back first
        val d = doc(high, low, flow = flow)
        val sLow = (low.items[0] as DocFigure).strokes[0]; val sHigh = (high.items[0] as DocFigure).strokes[0]; val sFlow = flow.strokes[0]
        assertEquals(listOf(sFlow, sLow, sHigh), d.inDrawOrder(listOf(sHigh, sLow, sFlow)))
        // Drawings moved under Text: they go behind the writing
        val under = d.moveLayer(Layers.DRAWINGS, 0)
        assertEquals(listOf(sLow, sHigh, sFlow), under.inDrawOrder(listOf(sHigh, sLow, sFlow)))
    }

    @Test fun drawOrderKeepsTheListWhenItsRightAlready() {
        val b1 = box()
        val flow = fig()
        val d = doc(b1, flow = flow)
        val list = listOf(flow.strokes[0], (b1.items[0] as DocFigure).strokes[0])
        assertSame(list, d.inDrawOrder(list))
        val plain = Doc("d", 0L, listOf(Paragraph(listOf(flow))))
        val one = listOf(flow.strokes[0])
        assertSame(one, plain.inDrawOrder(one))
    }

    @Test fun layoutLinesGoWithTheInkAfterThem() {
        val b1 = box(); val flow = fig()
        val d = doc(b1, flow = flow)
        val deco = Flow.decor(Deco.UNDERLINE, "k", 0, 0.0, 10.0, 5.0, 1.0, null)
        val sBox = (b1.items[0] as DocFigure).strokes[0]
        // the underline sits before the box's ink in the list: it goes up with it
        assertEquals(listOf(flow.strokes[0], deco, sBox), d.inDrawOrder(listOf(deco, sBox, flow.strokes[0])))
    }

    // ---- Split ----

    private val a = Fake.circle(100.0, 100.0, 50.0, mapOf(Tags.KIND to Tags.DOODLE))
    private val b = Fake.circle(700.0, 400.0, 30.0, mapOf(Tags.KIND to Tags.DOODLE))
    private val c = Fake.circle(300.0, 900.0, 20.0, mapOf(Tags.KIND to Tags.DOODLE))
    private fun part(s: dev.voidfemme.ink.InkStroke, scale: Double = 1.0) = DocFigure(Doc.newId(), listOf(s), Wrap.BLOCK, scale)
    private fun shownAt(f: DocFigure, x: Double, y: Double): Box {
        val ink = inkBox(f.strokes)!!
        return Box(x, y, x + ink.width * f.scale, y + ink.height * f.scale)
    }

    @Test fun onlyJoinedDrawingsSplit() {
        assertFalse(JoinDrawings.canSplit(part(a)))
        assertNull(JoinDrawings.split(part(a), Box(0.0, 0.0, 10.0, 10.0)))
        val f1 = part(a); val f2 = part(b)
        val j = JoinDrawings.join(listOf(f1, f2), listOf(shownAt(f1, 0.0, 0.0), shownAt(f2, 200.0, 0.0)))!!
        assertTrue(JoinDrawings.canSplit(j))
    }

    @Test fun splitPutsEachPartBackWhereAndAsBigAsItShows() {
        val f1 = part(a, 1.0); val f2 = part(b, 2.0)
        val s1 = shownAt(f1, 20.0, 30.0); val s2 = shownAt(f2, 300.0, 250.0)
        val j = JoinDrawings.join(listOf(f1, f2), listOf(s1, s2))!!
        // shown as joined: exactly where the parts were
        val whole = JoinDrawings.union(listOf(s1, s2))
        val parts = JoinDrawings.split(j, whole)!!
        assertEquals(2, parts.size)
        val (p1, b1) = parts[0]; val (p2, b2) = parts[1]
        assertEquals(listOf(a.id), p1.strokes.map { it.id })
        assertEquals(listOf(b.id), p2.strokes.map { it.id })
        for ((want, got) in listOf(s1 to b1, s2 to b2)) {
            assertEquals(want.minX, got.minX, 0.8); assertEquals(want.minY, got.minY, 0.8)
            assertEquals(want.maxX, got.maxX, 0.8); assertEquals(want.maxY, got.maxY, 0.8)
        }
        // the part tag is gone again, other tags stay
        assertTrue(parts.all { (p, _) -> p.strokes.all { it.tags[JoinDrawings.PART] == null && it.tags[Tags.KIND] == Tags.DOODLE } })
        // a part's ink at the joined size setting shows as big as its box
        assertEquals(b2.width, inkBox(p2.strokes)!!.width * p2.scale, 0.8)
    }

    @Test fun splitUndoesOnlyTheLastJoin() {
        val f1 = part(a); val f2 = part(b); val f3 = part(c)
        val s1 = shownAt(f1, 0.0, 0.0); val s2 = shownAt(f2, 200.0, 0.0); val s3 = shownAt(f3, 0.0, 300.0)
        val ab = JoinDrawings.join(listOf(f1, f2), listOf(s1, s2))!!
        val sab = JoinDrawings.union(listOf(s1, s2))
        val abc = JoinDrawings.join(listOf(ab, f3), listOf(sab, s3))!!
        val parts = JoinDrawings.split(abc, JoinDrawings.union(listOf(sab, s3)))!!
        assertEquals(2, parts.size)
        val again = parts[0].first
        assertEquals(setOf(a.id, b.id), again.strokes.map { it.id }.toSet())
        assertTrue(JoinDrawings.canSplit(again))
        val inner = JoinDrawings.split(again, parts[0].second)!!
        assertEquals(listOf(listOf(a.id), listOf(b.id)), inner.map { (p, _) -> p.strokes.map { it.id } })
        assertFalse(JoinDrawings.canSplit(inner[0].first))
        assertEquals(s2.minX, inner[1].second.minX, 0.8)
    }

    @Test fun docWithSplitTakesTheJoinedOneOut() {
        val f1 = part(a); val f2 = part(b)
        val s1 = shownAt(f1, 0.0, 0.0); val s2 = shownAt(f2, 300.0, 0.0)
        val j = JoinDrawings.join(listOf(f1, f2), listOf(s1, s2))!!
        val d = Doc.empty("d").insert(Where.End, listOf(j))
        val (rest, parts) = d.withSplit(j.id, JoinDrawings.union(listOf(s1, s2)))!!
        assertNull(rest.find(j.id))
        assertEquals(2, parts.size)
        assertNull(Doc.empty("d").insert(Where.End, listOf(f1)).withSplit(f1.id, s1))
        assertNotNull(parts[0].first.id)
    }

    // ---- undo: layer changes are ordinary document changes ----

    @Test fun layerChangesAreUndoneBySnapshot() {
        val b1 = box()
        val before = doc(b1)
        val steps = listOf<(Doc) -> Doc>(
            { it.setLayerLocked(Layers.DRAWINGS, true) },
            { it.setLayerVisible(Layers.DRAWINGS, false) },
            { it.addLayer("New").first },
            { it.renameLayer(Layers.DRAWINGS, "Sketch") },
            { it.shiftLayer(Layers.DRAWINGS, -1) },
            { it.toFront(listOf(b1.id)) },
            { it.mergeDown(Layers.DRAWINGS) },
            { it.removeLayer(Layers.DRAWINGS) },
        )
        for (step in steps) {
            val after = step(before)
            // each step is a new document; the old one is untouched, so Undo (going back to it) restores everything
            assertTrue(after !== before)
            assertEquals(Layers.defaults(), before.layers)
            assertEquals(listOf(b1), before.boxes)
        }
    }

    @Test fun whatRunsAfterEveryEditKeepsTheLayers() {
        // DocActivity.changed() runs these after each edit: they mustn't drop layers, z or a block's layer
        val b1 = box(layer = 2, z = 3)
        val f = DocFrame(Doc.newId(), 0, 4.0, 4.0, 30.0, layer = 2, z = 1)
        val ls = Layers.defaults() + DocLayer(2, "Notes", visible = false, locked = true)
        val d = Doc("d", 0L, listOf(Paragraph(listOf(fig()), frame = f.id)), listOf(b1), DocMeta(page = PageSetup(), layers = ls), listOf(f))
        val after = d.steadyMetrics().dropDoubledMarkers().fixFrames()
        assertEquals(ls, after.meta.layers)
        assertEquals(listOf(2 to 3), after.boxes.map { it.layer to it.z })
        assertEquals(listOf(2 to 1), after.frames.map { it.layer to it.z })
    }
}
