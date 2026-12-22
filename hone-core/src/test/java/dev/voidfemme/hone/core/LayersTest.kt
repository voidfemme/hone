package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LayersTest {
    private var n = 0.0
    private fun fig() = DocFigure(Doc.newId(), listOf(Fake.circle(100.0 + (n++) * 10, 100.0, 20.0, mapOf(Tags.KIND to Tags.DOODLE))))
    private fun box(layer: Int = Layers.DRAWINGS, z: Int = 0, wrap: Boolean = true) = DocBox(Doc.newId(), listOf(fig()), 0.0, 0.0, 10.0, wrap, layer = layer, z = z)

    /** A flowing document: one paragraph with a drawing in it, and [boxes]. */
    private fun doc(vararg boxes: DocBox, meta: DocMeta = DocMeta()) =
        Doc("d", 0L, listOf(Paragraph(listOf(fig()))), boxes.toList(), meta)

    private fun Doc.boxOrder() = stack().filterIsInstance<Layered.Box>().map { it.id }

    // ---- old documents ----

    @Test fun oldDocumentsReadAsTextAndDrawings() {
        val b1 = DocBox(Doc.newId(), listOf(fig()), 0.0, 0.0, 10.0)   // as loaded from a file without layers
        val d = doc(b1)
        assertEquals(listOf(Layers.TEXT, Layers.DRAWINGS), d.layers.map { it.id })
        assertEquals(listOf("Text", "Drawings"), d.layers.map { it.name })
        assertEquals(Layers.DRAWINGS, d.layerOf(b1.id))
        assertEquals(Layers.DRAWINGS, d.layerOf(b1.items[0].id))
        assertEquals(Layers.TEXT, d.layerOf(d.paragraphs[0].items[0].id))
        // nothing to fix, nothing written back
        assertSame(d, d.withLayersNormalized())
        assertTrue(d.meta.layers.isEmpty())
    }

    @Test fun oldDocumentsWrapExactlyAsBefore() {
        val wraps = box(wrap = true); val front = box(wrap = false)
        val d = doc(wraps, front)
        assertTrue(d.wrapsText(wraps))
        assertFalse(d.wrapsText(front))
        assertEquals(listOf(true, false), d.toBoxes().map { it.wrapText })
    }

    @Test fun oldPageLayoutFramesAreInText() {
        val f = DocFrame(Doc.newId(), 0, 4.0, 4.0, 30.0)
        val w = fig()
        val d = Doc("d", 0L, listOf(Paragraph(listOf(w), frame = f.id)), emptyList(), DocMeta(page = PageSetup()), listOf(f))
        assertEquals(Layers.TEXT, d.layerOf(w.id))
        assertEquals(Layers.TEXT, d.layerOf(f.id))
        assertTrue(d.holderOf(w.id) is Layered.Frame)
    }

    @Test fun blocksInMissingLayersAreRepairedOnLoad() {
        val stray = box(layer = 7)
        val f = DocFrame(Doc.newId(), 0, 0.0, 0.0, 10.0, layer = 9)
        val d = Doc("d", 0L, listOf(Paragraph(listOf(fig()), frame = f.id)), listOf(stray), DocMeta(page = PageSetup(), layers = Layers.defaults()), listOf(f))
        assertEquals(Layers.DRAWINGS, d.layerOf(stray.id))   // read right even before repair
        val fixed = d.withLayersNormalized()
        assertEquals(Layers.DRAWINGS, fixed.boxes[0].layer)
        assertEquals(Layers.TEXT, fixed.frames[0].layer)
    }

    @Test fun textComesBackIfTheListLostIt() {
        val ls = Layers.normalized(listOf(DocLayer(3, "Ink"), DocLayer(3, "dup")))
        assertEquals(listOf(Layers.TEXT, 3), ls.map { it.id })
    }

    // ---- saving ----

    @Test fun layerListRoundTrips() {
        val ls = listOf(DocLayer(0, "Text"), DocLayer(1, "Drawings", visible = false), DocLayer(4, "Notes\tand\nthings", locked = true), DocLayer(5, ""))
        val back = Layers.decode(Layers.encode(ls))
        assertEquals(listOf(0, 1, 4, 5), back.map { it.id })
        assertEquals(listOf(true, false, true, true), back.map { it.visible })
        assertEquals(listOf(false, false, true, false), back.map { it.locked })
        assertEquals("Notes and things", back[2].name)
        assertEquals("", back[3].name)
        assertTrue(Layers.decode(null).isEmpty())
        assertTrue(Layers.decode("junk\n-3\t1\t0\tx").isEmpty())
    }

    // ---- draw order ----

    @Test fun stackGoesLayerByLayerThenByZ() {
        val (d0, top) = doc().addLayer("Top")
        val a = box(z = 2); val b = box(z = 1); val c = box(layer = top); val under = box(layer = Layers.TEXT)
        val d = d0.copy(boxes = listOf(a, b, c, under))
        val st = d.stack()
        assertTrue(st[0] is Layered.Flow)
        assertEquals(listOf(under.id, b.id, a.id, c.id), d.boxOrder())
    }

    @Test fun equalZKeepsDocumentOrder() {
        val a = box(); val b = box(); val c = box()
        assertEquals(listOf(a.id, b.id, c.id), doc(a, b, c).boxOrder())
    }

    @Test fun placedBlocksGoOnTopOfTheirLayer() {
        val a = box(z = 5)
        val w = fig()
        val d = Doc("d", 0L, listOf(Paragraph(listOf(w))), listOf(a))
        val p = d.place(setOf(w.id), 1.0, 1.0, 5.0)
        val nb = p.boxes.last()
        assertEquals(Layers.DRAWINGS, nb.layer)
        assertEquals(6, nb.z)
        assertEquals(listOf(a.id, nb.id), p.boxOrder())
    }

    @Test fun placingOutOfABlockKeepsItsLayer() {
        val (d0, top) = doc().addLayer("Top")
        val inner = fig()
        val b = DocBox(Doc.newId(), listOf(inner, fig()), 0.0, 0.0, 10.0, layer = top)
        val p = d0.copy(boxes = listOf(b)).place(setOf(inner.id), 5.0, 5.0, 5.0)
        assertEquals(top, p.layerOf(inner.id))
        assertEquals(top, p.place(setOf(p.paragraphs[0].items[0].id), 0.0, 0.0, 3.0, layer = top).boxes.last().layer)
    }

    @Test fun placingWithNoLayerToGoToAddsDrawings() {
        val w = fig()
        val d = Doc("d", 0L, listOf(Paragraph(listOf(w), blank = 0)), meta = DocMeta(layers = listOf(DocLayer(Layers.TEXT, "Text"))))
        val p = d.place(setOf(w.id), 0.0, 0.0, 5.0)
        val l = p.boxes.single().layer
        assertTrue(l != Layers.TEXT && l != Layers.DRAWINGS)   // a new one, not the old Drawings id
        assertEquals("Drawings", p.layer(l)!!.name)
        assertTrue(p.wrapsText(p.boxes.single()))
    }

    // ---- front and back ----

    @Test fun frontAndBackWithinALayer() {
        val a = box(); val b = box(); val c = box()
        val d = doc(a, b, c)
        assertEquals(listOf(b.id, c.id, a.id), d.toFront(listOf(a.id)).boxOrder())
        assertEquals(listOf(c.id, a.id, b.id), d.toBack(listOf(c.id)).boxOrder())
        assertEquals(listOf(b.id, a.id, c.id), d.forward(listOf(a.id)).boxOrder())
        assertEquals(listOf(a.id, c.id, b.id), d.backward(listOf(c.id)).boxOrder())
        // an item inside a block moves its block
        assertEquals(listOf(b.id, c.id, a.id), d.toFront(listOf(a.items[0].id)).boxOrder())
    }

    @Test fun severalKeepTheirOrderAndAtTheEndsNothingMoves() {
        val a = box(); val b = box(); val c = box(); val e = box()
        val d = doc(a, b, c, e)
        assertEquals(listOf(b.id, e.id, a.id, c.id), d.toFront(listOf(c.id, a.id)).boxOrder())
        assertEquals(listOf(a.id, b.id, c.id, e.id), d.toFront(listOf(e.id)).boxOrder())
        assertEquals(listOf(a.id, b.id, c.id, e.id), d.backward(listOf(a.id)).boxOrder())
        assertEquals(listOf(a.id, c.id, e.id, b.id), d.forward(listOf(b.id)).forward(listOf(b.id)).boxOrder())
    }

    @Test fun frontNeverLeavesTheLayer() {
        val (d0, top) = doc().addLayer("Top")
        val a = box(); val b = box(); val t = box(layer = top)
        val d = d0.copy(boxes = listOf(a, b, t))
        assertEquals(listOf(b.id, a.id, t.id), d.toFront(listOf(a.id)).boxOrder())
    }

    @Test fun flowItemsHaveNoPlaceToMove() {
        val d = doc(box())
        val w = d.paragraphs[0].items[0].id
        assertEquals(d, d.toFront(listOf(w)))
        assertEquals(d, d.toLayer(listOf(w), Layers.DRAWINGS))
    }

    @Test fun textStaysUnderEverythingInItsLayer() {
        val a = box(layer = Layers.TEXT)
        val d = doc(a).toBack(listOf(a.id))
        assertTrue(d.stack()[0] is Layered.Flow)
    }

    // ---- between layers ----

    @Test fun toLayerPutsBlocksOnTopThere() {
        val (d0, top) = doc().addLayer("Top")
        val a = box(); val b = box(); val t = box(layer = top, z = 3)
        val d = d0.copy(boxes = listOf(a, b, t)).toLayer(listOf(b.id, a.id), top)
        assertEquals(top, d.layerOf(a.id))
        assertEquals(listOf(t.id, a.id, b.id), d.stackIn(top).map { it.id })
        assertEquals(d, d.toLayer(listOf(a.id), 99))   // no such layer
    }

    @Test fun wrapOnlyAboveTextAndWhenShown() {
        val a = box()
        var d = doc(a)
        assertTrue(d.wrapsText(d.boxes[0]))
        d = d.moveLayer(Layers.DRAWINGS, 0)   // Drawings under Text: an underlay
        assertEquals(listOf(Layers.DRAWINGS, Layers.TEXT), d.layers.map { it.id })
        assertFalse(d.wrapsText(d.boxes[0]))
        d = d.moveLayer(Layers.DRAWINGS, 5).setLayerVisible(Layers.DRAWINGS, false)
        assertFalse(d.wrapsText(d.boxes[0]))
        assertEquals(listOf(false), d.toBoxes().map { it.wrapText })
    }

    // ---- the layers themselves ----

    @Test fun addRenameMoveLayers() {
        val (d1, x) = doc().addLayer("X")
        val (d2, y) = d1.addLayer("Y", above = Layers.TEXT)
        assertEquals(listOf(Layers.TEXT, y, Layers.DRAWINGS, x), d2.layers.map { it.id })
        assertTrue(x != y && x > Layers.DRAWINGS && y > Layers.DRAWINGS)
        val d3 = d2.renameLayer(y, "  Sketch\n").shiftLayer(y, 1)
        assertEquals("Sketch", d3.layer(y)!!.name)
        assertEquals(listOf(Layers.TEXT, Layers.DRAWINGS, y, x), d3.layers.map { it.id })
        assertEquals(d3, d3.renameLayer(42, "nope"))
        assertEquals("Layer 5", d3.newLayerName())
    }

    @Test fun lockedAndHiddenAreNotEditable() {
        val a = box()
        var d = doc(a).setLayerLocked(Layers.DRAWINGS, true)
        assertTrue(d.isLocked(a.items[0].id))
        assertFalse(d.isEditable(a.id))
        assertTrue(d.isEditable(d.paragraphs[0].items[0].id))
        assertEquals(setOf(d.paragraphs[0].items[0].id), d.editableOnly(listOf(a.id, d.paragraphs[0].items[0].id)))
        assertNull(d.newItemLayer())
        d = d.setLayerLocked(Layers.DRAWINGS, false).setLayerVisible(Layers.DRAWINGS, false)
        assertFalse(d.isShown(a.id))
        assertFalse(d.isEditable(a.id))
    }

    @Test fun newItemsPreferTheChosenLayer() {
        val (d, x) = doc().addLayer("X")
        assertEquals(x, d.newItemLayer())   // the top one
        assertEquals(Layers.DRAWINGS, d.newItemLayer(Layers.DRAWINGS))
        assertEquals(x, d.newItemLayer(Layers.TEXT))   // never Text
        assertEquals(Layers.DRAWINGS, d.setLayerLocked(x, true).newItemLayer(x))
    }

    @Test fun mergeDownKeepsOrderOnTop() {
        val (d0, x) = doc().addLayer("X")
        val a = box(); val b = box(layer = x, z = 1); val c = box(layer = x, z = 0)
        val d = d0.copy(boxes = listOf(a, b, c)).mergeDown(x)
        assertEquals(listOf(Layers.TEXT, Layers.DRAWINGS), d.layers.map { it.id })
        assertEquals(listOf(a.id, c.id, b.id), d.stackIn(Layers.DRAWINGS).map { it.id })
        assertEquals(d, d.mergeDown(Layers.TEXT))
    }

    @Test fun removeLayerTakesItsBlocks() {
        val (d0, x) = doc().addLayer("X")
        val a = box(); val b = box(layer = x)
        val d = d0.copy(boxes = listOf(a, b)).removeLayer(x)
        assertEquals(listOf(a.id), d.boxes.map { it.id })
        assertEquals(d, d.removeLayer(Layers.TEXT))
    }

    @Test fun removeLayerOnPaperTakesItsBoxesOfText() {
        val main = DocFrame(Doc.newId(), 0, 4.0, 4.0, 30.0)
        val label = DocFrame(Doc.newId(), 0, 10.0, 10.0, 10.0)
        val w1 = fig(); val w2 = fig()
        val d0 = Doc("d", 0L, listOf(Paragraph(listOf(w1), frame = main.id), Paragraph(listOf(w2), frame = label.id)), emptyList(), DocMeta(page = PageSetup()), listOf(main, label))
        val (d1, x) = d0.addLayer("Labels")
        val d2 = d1.toLayer(listOf(w2.id), x)
        assertEquals(x, d2.layerOf(w2.id))
        assertEquals(Layers.TEXT, d2.layerOf(w1.id))
        val d3 = d2.removeLayer(x)
        assertEquals(listOf(w1.id), d3.items.map { it.id })
        assertEquals(listOf(main.id), d3.frames.map { it.id })
        // flowing, the writing stays: its box of text goes back to Text
        val flowing = d2.copy(meta = d2.meta.copy(page = null)).removeLayer(x)
        assertEquals(2, flowing.paragraphs.size)
        assertEquals(Layers.TEXT, flowing.frames.first { it.id == label.id }.layer)
    }

    @Test fun framesAboveAreLaidOutFirst() {
        val f1 = DocFrame(Doc.newId(), 0, 0.0, 0.0, 10.0)
        val f2 = DocFrame(Doc.newId(), 0, 0.0, 0.0, 10.0)
        val d0 = Doc("d", 0L, listOf(Paragraph(listOf(fig()), frame = f1.id), Paragraph(listOf(fig()), frame = f2.id)), emptyList(), DocMeta(page = PageSetup()), listOf(f1, f2))
        assertTrue(d0.frameRanks()[f2.id]!! > d0.frameRanks()[f1.id]!!)   // as before: later on top
        val d1 = d0.toFront(listOf(f1.id))
        assertTrue(d1.frameRanks()[f1.id]!! > d1.frameRanks()[f2.id]!!)
    }

    @Test fun addFrameGoesOnTop() {
        val f1 = DocFrame(Doc.newId(), 0, 0.0, 0.0, 10.0)
        val d = Doc("d", 0L, emptyList(), meta = DocMeta(page = PageSetup())).addFrame(f1, listOf(fig()))
        val f2 = DocFrame(Doc.newId(), 0, 0.0, 0.0, 10.0)
        val d2 = d.addFrame(f2, listOf(fig()))
        assertTrue(d2.frames[1].z > d2.frames[0].z)
    }

    // ---- hidden layers in export ----

    @Test fun withoutHiddenDropsHiddenBlocksAndText() {
        val a = box(); val (d0, x) = doc(a).addLayer("X")
        val b = box(layer = x)
        val d = d0.copy(boxes = listOf(a, b))
        assertSame(d, d.withoutHidden())
        assertEquals(listOf(b.id), d.setLayerVisible(Layers.DRAWINGS, false).withoutHidden().boxes.map { it.id })
        val noText = d.setLayerVisible(Layers.TEXT, false).withoutHidden()
        assertTrue(noText.paragraphs.isEmpty())
        assertEquals(2, noText.boxes.size)
    }

    @Test fun pageLayoutKeepsLayers() {
        val (d0, x) = doc(box()).addLayer("X")
        val b = box(layer = x, z = 4)
        val d = d0.copy(boxes = d0.boxes + b)
        val paged = d.toPageLayout(PageSetup())
        assertEquals(x, paged.boxes.last().layer)
        assertEquals(4, paged.boxes.last().z)
        assertEquals(d.layers, paged.toFlowing().layers)
    }
}
