package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.Flow
import dev.voidfemme.hone.core.Layers
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.layerOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Details drawn on a drawing, and drawings chosen and moved by where they are. In dp of the page. */
class DetailTest : Drawers() {
    private fun p(x: Double, y: Double) = onPage((x * d).toFloat(), (y * d).toFloat())
    private fun draw(vararg at: Pair<Double, Double>) { press("draw"); ink(*at.map { p(it.first, it.second) }.toTypedArray()); wait("the drawing") { !page.waiting }; penAway(); idle(300) }
    private fun around(cx: Double, cy: Double, r: Double, n: Int = 40) = (0..n).map { val a = 2 * PI * it / n; cx + r * cos(a) to cy + r * sin(a) }.toTypedArray()
    private fun ring(cx: Double, cy: Double, r: Double) = draw(*around(cx, cy, r))
    private fun vein(x: Double, y: Double) = draw(*(0..10).map { x + it * 3 to y + 4 * sin(it * 1.1) }.toTypedArray())
    private fun key(f: DocFigure) = Flow.figureKey(f.strokes)
    private fun box(f: DocFigure) = page.shownWords.first { it.key == key(f) }.box
    /** Where a stroke is on the page, dp. */
    private fun at(id: Long): Pair<Float, Float> { val f = figures.first { g -> g.strokes.any { it.id == id } }; val b = box(f); val s = f.strokes.first { it.id == id }
        val x = f.strokes.minOf { it.extent[0] }; val y = f.strokes.minOf { it.extent[1] }; val k = f.scale.toFloat()
        return (b.left + (s.extent[0] - x) * k) / d to (b.top + (s.extent[1] - y) * k) / d }
    private fun off() { page.set("details-join", "off") }
    private fun lasso(vararg at: Pair<Double, Double>) { press("select"); ink(*at.map { p(it.first, it.second) }.toTypedArray()); press("write"); penAway(); idle(300) }

    @Test fun detailsArePartOfTheFlower() {
        ring(300.0, 400.0, 90.0); val flower = figures.single(); val id = flower.id; val s = flower.strokes[0].id; val was = at(s)
        vein(280.0, 380.0); vein(280.0, 400.0); vein(280.0, 420.0)
        draw(300.0 to 490.0, 306.0 to 530.0, 296.0 to 580.0)   // a stem, out of its foot: the flower itself stays where it was
        assertEquals(1, figures.size); assertEquals(id, figures[0].id); assertEquals(5, figures[0].strokes.size); assertEquals(s, figures[0].strokes[0].id)
        assertEquals(was.first, at(s).first, 0.6f); assertEquals(was.second, at(s).second, 0.6f)
        val last = figures[0].strokes.last().id; assertEquals(296f, at(last).first, 1f); assertEquals(490f, at(last).second, 1f)
        picture("detail-flower")
        // one stroke is one undo
        press("undo"); idle(400); assertEquals(4, figures[0].strokes.size)
        // split: the flower, and all that was added
        page.selection = setOf(key(figures[0])); page.host.changed(); idle(300); page.splitDrawing(figures[0]); idle(400)
        assertEquals(listOf(1, 3), figures.map { it.strokes.size }); assertEquals(was.first, at(s).first, 0.6f)
    }

    @Test fun zoomedItStillGoesWhereItWasDrawn() {
        ring(300.0, 400.0, 90.0); page.zoomBy(1.7f, 300 * d, 400 * d, 0f, 0f); page.zoomDone(); idle(500)
        val s = figures[0].strokes[0].id; val was = at(s)
        vein(300.0, 390.0); assertEquals(1, figures.size); assertEquals(2, figures[0].strokes.size)
        assertEquals(300f, at(figures[0].strokes[1].id).first, 1f); assertEquals(was.first, at(s).first, 1f); assertEquals(was.second, at(s).second, 1f)
    }

    @Test fun crossedLinesOnADrawingAreShadingNotATable() {
        ring(300.0, 400.0, 90.0); val id = figures.single().id
        fun line(x: Double, y: Double, u: Double, v: Double) = ink(*(0..10).map { p(x + (u - x) * it / 10, y + (v - y) * it / 10) }.toTypedArray())
        press("draw")
        // two at once, then two more: across and down
        line(250.0, 380.0, 350.0, 380.0); line(280.0, 350.0, 280.0, 450.0); wait("the drawing") { !page.waiting }; idle(300)
        line(250.0, 420.0, 350.0, 420.0); wait("the drawing") { !page.waiting }; line(320.0, 350.0, 320.0, 450.0); wait("the drawing") { !page.waiting }; penAway(); idle(600)
        assertEquals(id, figures.single().id); assertEquals(5, figures[0].strokes.size); assertTrue(figures[0].strokes.none { it.tags[Tags.KIND] == Tags.TABLE })
        val words = HonePage::class.java.getDeclaredField("wordLayer").apply { isAccessible = true }.get(page) as WordLayer
        assertTrue("no frame offering a table", words.tables.isEmpty()); picture("detail-shading")
        // the same lines on empty page are still a table
        press("draw"); line(450.0, 680.0, 550.0, 680.0); line(480.0, 650.0, 480.0, 750.0); line(450.0, 720.0, 550.0, 720.0); line(520.0, 650.0, 520.0, 750.0); wait("the table") { !page.waiting }; penAway(); idle(600)
        assertEquals(1, words.tables.size)
    }

    @Test fun offTheyStandByThemselvesAndInstrumentsAlwaysDo() {
        ring(300.0, 400.0, 90.0)
        val line = dev.voidfemme.ink.InkStroke((0..20).map { dev.voidfemme.ink.InkPoint((260 + 4 * it) * d, (390 + it) * d, 0.5f, 0f, 0f, it * 8L) }, 0, 3f)
        page.addStroke(line, drawing = true); page.putInWriting(); idle(400); assertEquals(2, figures.size)
        press("tools"); idle(200); press("colour"); idle(300); pressIn("details join their drawing"); assertEquals("off", page.get("details-join")); picture("detail-switch"); press("tools"); idle(300)
        vein(280.0, 440.0); assertEquals(3, figures.size)
    }

    @Test fun aLayerChosenToDrawOnIsKeptAndAnotherIsNotFallenBehind() {
        ring(300.0, 400.0, 90.0); val id = figures[0].id
        val top = page.addLayer("Shading"); page.moveSelectionToLayer(figures, top); idle(300)
        // drawn on the other layer because it was chosen: it stays apart from the flower
        page.activeLayer = Layers.DRAWINGS; vein(280.0, 380.0); assertEquals(2, figures.size)
        val apart = figures.first { it.id != id }; assertEquals(Layers.DRAWINGS, page.document.layerOf(apart.id))
        press("undo"); idle(400)
        // none chosen, as when Hone has just been opened
        HonePage::class.java.getDeclaredField("layerChosenIn").apply { isAccessible = true }.set(page, null)
        vein(280.0, 380.0); assertEquals(1, figures.size); assertEquals(top, page.document.layerOf(id))
        off(); vein(280.0, 420.0); assertEquals(2, figures.size); assertTrue("not behind it", figures.all { page.document.layerOf(it.id) == top })
    }

    /** The colour of the ink painted at a spot of the page, dp. */
    private fun colourAt(x: Double, y: Double): Int {
        picture("detail-colour")
        val v = page.surface; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        return b.getPixel((x * d).toInt(), (y * d).toInt()).also { b.recycle() }
    }
    private fun near(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) < 60

    @Test fun plainInkOnColouredInkIsInFront() {
        off(); val red = 0xffd84343.toInt()
        page.set("stroke-width", "12"); page.set("draw-ink", "#d84343"); draw(*(0..40).map { 200.0 + 5 * it to 400 - 40 * sin(PI * it / 20) }.toTypedArray())   // a wave: two straight lines crossing would be a table
        page.set("draw-ink", "theme"); draw(*(0..24).map { 300.0 + 40 * sin(PI * it / 12) to 340.0 + 5 * it }.toTypedArray())
        assertTrue(near(red, colourAt(250.0, 360.0)))
        assertTrue("the later line is on top", near(Ui.theme.doodleInk, colourAt(300.0, 400.0)))
        // sent back, it is behind, and brought forward again it is not
        val b = page.document.boxOf(figures.last().id)!!.id
        page.toBack(listOf(b)); idle(500); assertTrue(near(red, colourAt(300.0, 400.0)))
        page.toFront(listOf(b)); idle(500); assertTrue(near(Ui.theme.doodleInk, colourAt(300.0, 400.0)))
        // and with the coloured one gone it is still all there
        page.selection = setOf(key(figures.first { it.id != page.document.boxOf(b)!!.items[0].id })); page.deleteSelection(); idle(600)
        assertTrue(near(Ui.theme.doodleInk, colourAt(340.0, 370.0))); assertTrue(near(Ui.theme.doodleInk, colourAt(300.0, 400.0)))
    }

    @Test fun chosenByAreaMovedTogetherAndJoined() {
        off(); given("alpha beta gamma delta")
        ring(300.0, 500.0, 90.0); val flower = figures[0]
        vein(270.0, 470.0); vein(300.0, 500.0); vein(270.0, 530.0); val details = figures.drop(1); assertEquals(3, details.size)
        ring(600.0, 500.0, 40.0); val other = figures.last()
        // a ring drawn round the details, inside the flower: they, and not the flower
        lasso(*around(300.0, 500.0, 60.0)); assertEquals(details.map(::key).toSet(), page.selection); picture("detail-chosen")
        // a line across them: what it crosses
        lasso(285.0 to 455.0, 286.0 to 480.0, 285.0 to 487.0); assertEquals(setOf(key(details[0])), page.selection)
        // a finger held on the top detail and dragged over the others: no row, no words, no other drawing
        tap(p(650.0, 900.0)); idle(300)
        val b = box(details[0]); val f = finger().down(onPage(b.left + 2 * d, b.centerY())); idle(700); f.to(p(340.0, 540.0)); picture("detail-area"); f.up(); idle(300)
        assertEquals(details.map(::key).toSet(), page.selection)
        // moved, they lie to each other as they did
        val was = details.map { at(it.strokes[0].id) }; val g = box(details[1]); val z = finger().down(onPage(g.centerX(), g.centerY())); z.to(p(g.centerX() / d + 200.0, g.centerY() / d + 150.0)); z.up(); idle(500)
        details.forEachIndexed { i, q -> val n = at(q.strokes[0].id); assertEquals(was[i].first + 200, n.first, 1f); assertEquals(was[i].second + 150, n.second, 1f) }
        press("undo"); idle(500); assertEquals(was[2].second, at(details[2].strokes[0].id).second, 1f)
        // the key that joins is there at once
        page.selection = (details + flower).map(::key).toSet(); page.host.changed(); idle(400); picture("detail-join"); press("join them"); idle(500)
        assertEquals(2, figures.size); assertTrue(figures.any { it.strokes.size == 4 }); assertNotNull(figures.firstOrNull { it.id == other.id }); assertNull(find("join them"))
    }
}
