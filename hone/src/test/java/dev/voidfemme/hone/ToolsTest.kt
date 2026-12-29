package dev.voidfemme.hone

import android.widget.EditText
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Layers
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.tutorial.About
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.hone.core.layers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** **tools**: the instruments' lessons and figures, what the pen draws with, layers, and the blade for drawings. */
class ToolsTest : Drawers() {
    private val engine get() = page.apparatus.engine
    private val dot get() = engine.pivot.value
    private val tip get() = engine.kin.tip(engine.currentPose())
    private val reach get() = tip.distanceTo(dot)
    private fun px(v: Vec2) = v.x * d to v.y * d
    /** A finger moves a part, the pen draws with it; places in the apparatus's own dp. */
    private fun go(path: List<Vec2>, pen: Boolean = false) {
        val t = (if (pen) pen() else finger()).down(px(path.first()))
        for (p in path.drop(1)) t.move(0 to px(p))
        idle(96); t.up(); idle(800)
    }
    private fun drag(a: Vec2, b: Vec2, pen: Boolean = false) = go((0..30).map { a.lerp(b, it / 30f) }, pen)
    private fun takeOut(to: Vec2 = Vec2(440f, 640f)) { drag(dot, to); assertEquals(Shape.B, engine.mode) }
    private fun leg(i: Int) = engine.barPolygon(i).let { p -> p.reduce { a, b -> a + b } / p.size.toFloat() }
    private fun pull(i: Int, by: Float) { val g = leg(i); drag(g, g + (g - dot).normalized() * by) }
    private fun walls() { pull(1, 900f); pull(0, 900f); assertEquals(Shape.D, engine.mode) }
    private fun reopen() { go(listOf(dot)); if (engine.mode == Shape.A) drag(dot, dot + Vec2(0f, 30f)); assertEquals(Shape.B, engine.mode) }
    private fun arrowTo(r: Float) { val t = tip; drag(t, t + (t - dot).normalized() * (r - reach)) }
    private fun arrowIn() { val t = tip; drag(t, t - (t - dot).normalized() * (reach + 200f)) }
    private fun circle() { val c = dot; val r = reach; val a = (tip - c).angle(); go((0..124).map { c + Vec2.fromAngle(a + (2 * PI * it / 120).toFloat()) * r }, pen = true); penAway() }
    private fun carry(to: Vec2) { drag(dot, to + Vec2(4f, -3f)); assertEquals(0f, dot.distanceTo(to), 4f) }
    private fun aim(at: Vec2) {
        pull(1, 60f)
        var by = (at - dot).angle() - engine.angle.value
        while (by > PI / 2) by -= PI.toFloat()
        while (by < -PI / 2) by += PI.toFloat()
        val c = dot; val t = tip - c; val turn = by - 0.026f * (if (by < 0) -1 else 1)
        go((0..60).map { c + t.rotate(turn * it / 60f) })
    }
    private fun rule(from: Vec2, to: Vec2) { if (dot.distanceTo(from) > 9f) drag(dot, from); drag(dot, to, pen = true); penAway() }
    private val drawn get() = page.drawnShapes(emptySet())!!

    private fun drawing(x: Float = 300f, y: Float = 300f, w: Float = 120f, h: Float = 80f): String {
        val had = figures.size
        press("draw")
        val (l, t) = onPage(x * d, y * d); val r = l + w * d; val b = t + h * d
        ink(l to t, r to t, r to b, l to b, l to t + 6 * d)
        wait("the drawing") { figures.size == had + 1 }; press("write"); penAway(); idle(300)
        return dev.voidfemme.hone.core.Flow.figureKey(figures.last().strokes)
    }
    private fun box(key: String) = page.shownWords.first { it.key == key }.box
    private fun choose(vararg keys: String) {
        press("select")
        for (k in keys) { val b = box(k); val (x, y) = onPage(b.left + 1, b.centerY()); pen().down(x to y).up(); idle() }
        press("write"); penAway(); idle(200)
        assertEquals(keys.toSet(), page.selection)
    }

    // ---------------------------------------------------------------- the instruments

    @Test fun euclidsThreeEqualSides() {
        press("tools"); idle(200); picture("tools-lessons")
        pressIn("lesson: 1. Three equal sides"); idle(300)
        assertNull("the drawer gives the page back", drawer)
        val c = page.chapter!!
        picture("euclid-start")
        val h = 500f
        takeOut(Vec2(440f, h)); walls(); rule(Vec2(170f, dot.y), Vec2(720f, dot.y)); assertEquals(1, c.at)
        reopen(); arrowTo(130f); assertEquals(2, c.at)
        drag(dot, Vec2(380f, drawn.lines[0].a.y - 3f)); circle(); assertEquals(3, c.at)
        val words = views().filterIsInstance<FigureWords>().single()
        assertTrue("Euclid speaks: ${words.shown.keys}", "euclid1.roundA" in words.shown && "euclid1.A" in words.shown)
        // the page stays where it is while the figure is built
        val was = page.scrolled
        val (fx, fy) = onPage(60 * d, 900 * d); finger().down(fx to fy).to(fx to fy - 200 * d).up(); idle(300)
        assertEquals(was, page.scrolled, 0f)
        val first = drawn.circles[0]; carry(first.c + Vec2(first.r, 0f)); circle(); assertEquals(4, c.at)
        picture("euclid-circles")
        val (a, b) = drawn.circles.map { it.c }; val r = drawn.circles[0].r; val top = (a + b) * 0.5f - Vec2(0f, r * 0.8660254f)
        arrowIn(); carry(top); aim(a); walls(); rule(top, a)
        reopen(); carry(top); aim(b); walls(); rule(top, b)
        assertTrue(c.finished)
        press("show less of the step"); picture("euclid-done")
        // every passage that shows is clear of the others and of the card, and inside the page
        val boxes = words.shown.values.toList()
        for (i in boxes.indices) for (j in 0 until i) assertFalse("$i and $j overlap: ${words.shown}", android.graphics.RectF.intersects(boxes[i], boxes[j]))
        val s = page.surface
        for (q in boxes) assertTrue(q.left >= s.left && q.right <= s.right && q.top >= s.top && q.bottom <= s.bottom)
        for (p in c.passages.filter { it.about is About.Figure }) assertTrue("${p.id} is told", p.id in words.shown)
        // undone: what was said of that side goes
        press("undo"); idle(800); assertFalse("euclid1.story3" in words.shown)
        press("leave the lesson"); idle(400)
        assertNull(page.chapter); assertTrue(words.shown.isEmpty()); assertNull(find("leave the lesson"))
    }

    @Test fun aConstructionSaysWhenSettlingIsOffAndStartsOver() {
        pull("tools", 6); assertFalse(page.snapping)
        press("tools"); idle(200); pressIn("lesson: 2. A line cut in half"); idle(200)
        press("turn settling on"); assertTrue(page.snapping); assertNull(find("turn settling on"))
        press("show less of the step"); picture("euclid-small"); press("show the whole step")
        press("to the top"); picture("euclid-top"); press("to the bottom")
        press("start over"); assertEquals(0, page.chapter!!.at)
        press("leave the lesson"); assertNull(page.chapter)
    }

    @Test fun practiceWithTheInstruments() {
        press("tools"); idle(200); pressIn("lesson: First minute"); idle(200)
        val l = page.practice!!
        assertTrue(views().filterIsInstance<android.widget.TextView>().any { it.text.toString().startsWith("Drag the red dot off the rail") })
        picture("practice")
        takeOut(); assertEquals(1, l.at)
        press("skip this step"); assertEquals(2, l.at); press("the step before"); assertEquals(1, l.at)
        press("skip this step"); press("skip this step"); press("skip this step")
        assertNull(l.step); press("next: Calipers")
        assertEquals("calipers", page.practice!!.lesson.id)
        press("leave the lesson"); assertNull(page.practice)
        press("tools"); idle(200)
        assertTrue(views().filterIsInstance<android.widget.TextView>().any { it.text.toString() == "1 of 4 steps done" })
    }

    @Test fun aWidthIsTyped() {
        press("tools"); idle(200); press("width"); idle(200)
        typeInto("settle on lines this near, typed", "4"); assertEquals(4f, page.settings.caliperSnapDp, 0f)
        typeInto("calipers' width", "5 cm"); idle(600)
        assertEquals("5.0 cm", page.caliperWidth()); picture("tools-width")
        pressIn("read in mm"); assertEquals("50 mm", page.caliperWidth())
        press("tools"); idle(300)
        // a tap on the reading asks for it there
        val at = engine.readingSpot(engine.currentPose(), 30f, 8f)!!.at
        tap(px(at)); idle(300)
        assertNotNull(find("calipers' width")); picture("blade-width")
        (key("calipers' width") as EditText).let { it.requestFocus(); it.setText("6"); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }; idle(600)
        assertTrue(page.caliperWidth(), page.caliperWidth().endsWith(" mm") && page.caliperWidth() != "50 mm")
        press("read in cm"); press("close"); idle(300); assertNull(find("calipers' width"))
    }

    @Test fun aPivotsSpeedIsTyped() {
        val chain = page.pivots.chain
        val supply = at(key("pivot supply")).let { Vec2(it.first / d, it.second / d) }
        drag(supply, Vec2(400f, 500f)); drag(supply, Vec2(520f, 700f)); assertEquals(2, chain.pivots.size)
        val (a, b) = chain.pivots
        drag(chain.tip(a), b.centre.value); idle(300)
        assertTrue(chain.isGear(b))
        tap(px(chain.numberAt(b))); idle(300)
        picture("blade-speed")
        press("speed 3"); assertEquals("3", b.speed.label)
        val way = b.reverse; press("turn the other way"); assertEquals(!way, b.reverse)
        (key("this pivot's speed") as EditText).let { it.requestFocus(); it.setText("-5/3"); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }; idle(200)
        assertEquals("5/3", b.speed.label); assertTrue(b.reverse)
        press("close"); idle(300); assertNull(find("speed 3"))
        press("tools"); idle(200); press("width"); idle(200); pressIn("put all pivots back"); assertTrue(chain.pivots.isEmpty())
    }

    @Test fun foldAwayAndSnapping() {
        takeOut(); pull("tools", 2); idle(800); assertEquals(Shape.A, engine.mode)
        val on = page.snapping; pull("tools", 6); assertEquals(!on, page.snapping); pull("tools", 6); assertEquals(on, page.snapping)
    }

    // ---------------------------------------------------------------- colour, line, settings

    @Test fun colourAndLine() {
        pull("tools", 3); idle(300); picture("tools-colour")
        pressIn("draw in: red"); assertEquals(0xffd84343.toInt(), page.settings.drawInk)
        typeInto("another colour", "#112233"); assertEquals(0xff112233.toInt(), page.settings.drawInk)
        press("line"); idle(300)
        typeInto("width of the pen's line, typed", "5"); assertEquals(5f, page.settings.strokeWidthDp, 0f)
        typeInto("width of the eraser, typed", "30"); assertEquals("30", page.get("eraser-size"))
        val blink = page.settings.cursorBlink; pressIn("blink"); assertEquals(!blink, page.settings.cursorBlink)
        typeInto("never shorter than, typed", "20"); assertEquals(20f, page.settings.cursorMinDp, 0f)
        press("tools"); idle(300)
        val k = drawing(); assertEquals(0xff112233.toInt().toString(), page.document.figureByKey(k)!!.strokes[0].tags[Tags.INK])
    }

    // ---------------------------------------------------------------- layers

    @Test fun layersAreMadeNamedMovedHiddenLockedMergedAndDeleted() {
        val k = drawing()
        press("tools"); idle(200); press("layers"); idle(200)
        pressIn("new layer"); val id = page.activeLayer; assertEquals(3, page.document.layers.size)
        typeInto("layer's name", "Plan"); idle(200); assertEquals("Plan", page.document.layers.first { it.id == id }.name)
        picture("tools-layers")
        pressIn("layer backward"); assertEquals(1, page.document.layers.indexOfFirst { it.id == id })
        pressIn("layer forward"); assertEquals(2, page.document.layers.indexOfFirst { it.id == id })
        pressIn("hide layer: Drawings"); assertTrue(page.shownWords.none { it.key == k }); pressIn("show layer: Drawings"); idle(200); assertTrue(page.shownWords.any { it.key == k })
        pressIn("lock layer: Drawings"); assertTrue(page.document.layers.first { it.id == Layers.DRAWINGS }.locked); pressIn("unlock layer: Drawings")
        // the new layer is the one drawings go in
        press("tools"); idle(300); val k2 = drawing(300f, 600f); val f2 = page.document.figureByKey(k2)!!
        assertEquals(id, page.document.layerOf(f2.id))
        press("tools"); idle(200); press("layers"); idle(200)
        pressIn("merge into the layer behind"); assertEquals(2, page.document.layers.size); assertEquals(Layers.DRAWINGS, page.document.layerOf(f2.id))
        pressIn("delete layer: Drawings"); assertEquals("once only asks", 2, figures.size)
        pressIn("delete layer: Drawings"); assertEquals(0, figures.size)
    }

    // ---------------------------------------------------------------- the blade for drawings

    @Test fun colourPlaceAndLayerOfADrawing() {
        val k = drawing(); choose(k); val id = figures[0].id
        fun f() = figures.first { it.id == id }
        idle(200); picture("blade-drawing")
        press("colour"); idle(100); picture("blade-drawing-colour"); press("drawing: blue"); assertEquals(0xff3d7bd9.toInt().toString(), f().strokes[0].tags[Tags.INK])
        press("drawing: theme"); assertNull(f().strokes[0].tags[Tags.INK])
        press("place"); idle(100); picture("blade-drawing-place")
        val round = page.document.boxOf(id)!!.wrapText
        press("text goes round it"); assertEquals(!round, page.document.boxOf(id)!!.wrapText)
        press("in the line of text"); idle(200); assertNull(page.document.boxOf(id))
        press("stays where it is"); idle(300); assertNotNull(page.document.boxOf(id))
        press("layer"); idle(100); press("to layer: Text"); assertEquals(Layers.TEXT, page.document.layerOf(id))
    }

    @Test fun frontAndBack() {
        val a = drawing(300f, 300f); val b = drawing(300f, 460f)
        choose(a); val ia = page.selectedItems()[0].id; press("place"); idle(100)
        fun order() = page.document.let { doc -> doc.boxes.filter { it.items.isNotEmpty() }.sortedBy { it.z }.map { it.items[0].id } }
        press("in front of the others"); assertEquals(ia, order().last()); press("behind the others"); assertEquals(ia, order().first())
        assertTrue(b.isNotEmpty())
    }

    @Test fun turningAndSizing() {
        val k = drawing(); choose(k); idle(200)
        val h = views().filterIsInstance<Handles>().single()
        fun w(p: Pair<Float, Float>) = onPage(p.first, p.second)
        val b0 = android.graphics.RectF(box(k)); picture("handles")
        // the corner: half as large again, its lower left corner still
        val (sx, sy) = w(h.sizeAt)
        val t = finger().down(sx to sy).to(sx + b0.width() * 0.5f to sy - b0.height() * 0.5f); picture("handles-sizing"); t.up(); idle(300)
        val b1 = android.graphics.RectF(box(k))
        assertEquals(1.5f, b1.width() / b0.width(), 0.05f); assertEquals(b0.left, b1.left, 3f); assertEquals(b0.bottom, b1.bottom, 3f)
        // over the top: a quarter turn, and it stays about its middle
        val (tx, ty) = w(h.turnAt); val (mx, my) = w(b1.centerX() to b1.centerY()); val out = my - ty
        val u = finger().down(tx to ty); for (i in 1..18) { val g = Math.toRadians(i * 5.0); u.move(0 to (mx + (out * Math.sin(g)).toFloat() to my - (out * Math.cos(g)).toFloat())) }
        picture("handles-turning"); u.up(); idle(300)
        val b2 = box(k)
        assertEquals("$b1 to $b2 scale ${figures[0].scale} ${page.document.boxes}".take(400), b1.width(), b2.height(), 4f); assertEquals(b1.centerX(), b2.centerX(), 4f); assertEquals(b1.centerY(), b2.centerY(), 4f)
        // the same by keys and by figures
        press("turn"); idle(100); picture("blade-drawing-turn")
        press("turn a quarter left"); idle(200); assertEquals(b1.width(), box(k).width(), 4f)
        typeInto("size, percent", "100"); idle(200); assertEquals(b0.width(), box(k).width(), 3f)
        typeInto("turn by, degrees", "30"); idle(200); assertTrue(box(k).height() > b0.height() * 1.2f)
        press("undo"); idle(200); assertEquals(b0.height(), box(k).height(), 3f)
    }

    @Test fun joinedAndSplit() {
        val a = drawing(300f, 300f); val b = drawing(460f, 300f)
        choose(a, b); picture("blade-drawings"); press("more"); idle(100); press("join the drawings into one"); idle(300)
        assertEquals(1, figures.size); assertEquals(1, page.selection.size)
        press("more"); idle(100); if (find("split into its drawings") == null) press("more"); idle(100)
        press("split into its drawings"); idle(300); assertEquals(2, figures.size)
    }

    @Test @Config(qualifiers = SIDEWAYS) fun sideways() {
        press("tools"); idle(200); picture("sideways-tools"); pressIn("lesson: 3. A square"); idle(300); picture("sideways-euclid")
        press("leave the lesson"); idle(200)
        val k = drawing(300f, 200f); choose(k); press("place"); idle(100); picture("sideways-blade-drawing")
    }
}

/** At night, with large text and the left hand. */
@Config(qualifiers = OnScreen.UPRIGHT, fontScale = 1.6f)
class ToolsLargeTest : Drawers() {
    override fun before(prefs: Prefs) { prefs.leftHanded = true }
    @Test fun looks() {
        page.setNight(true)
        press("tools"); idle(200); picture("large-tools"); pressIn("lesson: 1. Three equal sides"); idle(300); picture("large-euclid")
        press("leave the lesson"); press("tools"); idle(200); press("layers"); idle(200); picture("large-layers")
        for (v in views()) if (v is WordKey) assertTrue("${v.contentDescription} is large enough", v.height >= 47 * d && v.width >= 47 * d)
    }
}
