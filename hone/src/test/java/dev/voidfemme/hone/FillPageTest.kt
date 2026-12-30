package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import dev.voidfemme.hone.core.Fills
import dev.voidfemme.hone.core.Flow
import dev.voidfemme.hone.core.JoinDrawings
import dev.voidfemme.hone.core.Layers
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.hone.core.toSvg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The fill key: a tap of the pen inside what is drawn. In dp of the page. */
class FillPageTest : Drawers() {
    private val red = 0xffd84343.toInt(); private val blue = 0xff3060c0.toInt()
    private fun p(x: Double, y: Double) = onPage((x * d).toFloat(), (y * d).toFloat())
    private fun draw(vararg at: Pair<Double, Double>) { press("draw"); ink(*at.map { p(it.first, it.second) }.toTypedArray()); wait("the drawing") { !page.waiting }; penAway(); idle(300) }
    private fun around(cx: Double, cy: Double, r: Double, from: Double = 0.0, to: Double = 2 * PI, n: Int = 60) = (0..n).map { val a = from + (to - from) * it / n; cx + r * cos(a) to cy + r * sin(a) }.toTypedArray()
    private fun colour(c: Int?) { page.set("draw-ink", if (c == null) "theme" else "#%06x".format(c and 0xffffff)) }
    private fun fills() = figures.flatMap { it.strokes }.filter { Fills.isFill(it) }
    private fun settled() { val f = HonePage::class.java.getDeclaredField("pouring").apply { isAccessible = true }; wait("the fill") { !f.getBoolean(page) }; picture("fill-seen"); idle(2000) }
    private fun fill(x: Double, y: Double) { press("fill"); ink(p(x, y)); settled(); penAway() }
    private fun rub(vararg at: Pair<Double, Double>) { press("erase"); ink(*at.map { p(it.first, it.second) }.toTypedArray()); penAway(); idle(400) }
    /** The colours painted at spots of the page, dp. */
    private fun seen(vararg at: Pair<Double, Double>, name: String = "fill-seen"): List<Int> {
        picture(name)
        val v = page.surface; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        return at.map { (x, y) -> b.getPixel((x * d).toInt(), (y * d).toInt()) }.also { b.recycle() }
    }
    private fun same(what: String, want: Int, got: Int) = assertTrue("$what: ${Integer.toHexString(got)}, not ${Integer.toHexString(want)}", abs(Color.red(want) - Color.red(got)) + abs(Color.green(want) - Color.green(got)) + abs(Color.blue(want) - Color.blue(got)) < 60)
    private val line get() = Ui.theme.doodleInk
    private fun strip() = views().filterIsInstance<Shell.Strip>().single().said.text.toString()

    @Test fun aRingThatDoesNotQuiteMeetIsFilledUnderItsLine() {
        val paper = seen(300.0 to 400.0)[0]
        page.set("stroke-width", "4"); draw(*around(300.0, 400.0, 90.0, 0.06, 2 * PI - 0.06))   // a gap of 11 dp
        val ring = figures.single(); colour(red); fill(300.0, 400.0)
        assertEquals("part of the ring's drawing", 1, figures.size); assertEquals(ring.id, figures[0].id)
        assertEquals("under its line", listOf(true, false), figures[0].strokes.map { Fills.isFill(it) }); assertEquals(red.toString(), fills()[0].tags[Tags.INK])
        val (middle, onLine, beyond, justIn) = seen(300.0 to 400.0, 300.0 to 310.0, 300.0 to 300.0, 300.0 to 314.0, name = "fill-ring")
        same("inside", red, middle); same("the line", line, onLine); same("outside", paper, beyond); same("right up to the line", red, justIn)
        assertTrue("${fills()[0].points.size} points", fills()[0].points.size < 200)
        // one tap, one undo
        press("undo"); idle(400); assertEquals(emptyList<Any>(), fills()); same("undone", paper, seen(300.0 to 400.0)[0])
        press("redo"); idle(400); assertEquals(1, fills().size)
        // in another colour it is the same shape
        val s = fills()[0]; colour(blue); fill(300.0, 400.0); assertEquals(s.id, fills().single().id); same("again", blue, seen(300.0 to 400.0)[0])
        val doc = page.document; fill(300.0, 400.0); assertTrue("nothing to change", doc === page.document)
        // the theme's own colour follows the theme
        colour(null); fill(300.0, 400.0); assertFalse(Tags.INK in fills()[0].tags)
    }

    /** The ink's own time, stopped and moved on by hand. */
    private var t = 1_000_000L
    @org.junit.Before fun stopTheInk() { inkClock = Bloom.clock; paper = Bloom.paper; Bloom.paper = { 1L } }
    private lateinit var paper: (dev.voidfemme.ink.InkStroke) -> Long
    private lateinit var inkClock: () -> Long
    @org.junit.After fun letTheInkRun() { Bloom.clock = inkClock; Bloom.paper = paper }
    /** The pen taps, and the page is painted with the fill in it, the ink about to spread. */
    private fun touch(x: Double, y: Double, done: () -> Boolean) { ink(p(x, y)); wait("the fill", done); picture("fill-seen"); idle(100); Thread.sleep(100); idle(100) }

    @Test fun itSeepsInFromWhereThePenTouched() {
        val paper = seen(300.0 to 400.0)[0]; page.set("stroke-width", "6"); draw(*around(300.0, 400.0, 130.0)); colour(red); press("fill"); Bloom.clock = { t }
        val at = 220.0 to 400.0; val far = 424.0 to 400.0; val onLine = 300.0 to 270.0
        // at once a drop, and nothing of the rest
        touch(at.first, at.second) { fills().isNotEmpty() }
        seen(at, 260.0 to 400.0, far, onLine, name = "bloom-0").let { (a, near, b, l) -> same("a drop", red, a); same("only that", paper, near); same("nor there", paper, b); same("the line", line, l) }
        t += 400; seen(at, 235.0 to 400.0, far, onLine, name = "bloom-1").let { (a, near, b, l) -> same("there", red, a); same("round it", red, near); same("not yet", paper, b); same("over it, the line", line, l) }
        t += 200; seen(at, far, name = "bloom-2").let { (a, b) -> same("there", red, a); same("still not", paper, b) }
        t += 2000; same("everywhere", red, seen(far, name = "bloom-3")[0])
        // in another colour it seeps over the first
        colour(blue); touch(300.0, 480.0) { fills().single().tags[Tags.INK] == blue.toString() }
        t += 400; seen(300.0 to 480.0, 300.0 to 290.0, name = "bloom-over").let { (new, old) -> same("new", blue, new); same("old", red, old) }
        // undone on the way, it is gone at once
        press("undo"); idle(300); same("undone", red, seen(300.0 to 480.0)[0])
        Bloom.clock = inkClock; fill(600.0, 1000.0); same("nothing to fill: the drop goes", paper, seen(600.0 to 1000.0)[0])
    }

    private fun scale(by: Float) { android.animation.ValueAnimator::class.java.getDeclaredMethod("setDurationScale", Float::class.javaPrimitiveType).apply { isAccessible = true }.invoke(null, by) }
    @Test fun withoutAnimationsItIsThereAtOnce() {
        draw(*around(300.0, 400.0, 90.0)); colour(red); press("fill"); Bloom.clock = { t }
        scale(0f)
        try { touch(300.0, 400.0) { fills().isNotEmpty() }; same("everywhere", red, seen(370.0 to 400.0)[0]) } finally { scale(1f) }
    }

    @Test fun whatIsOpenIsLeftAndSaysSo() {
        draw(*around(300.0, 400.0, 90.0, 0.3, 2 * PI - 0.3))
        fill(300.0, 400.0); assertEquals(0, fills().size); assertTrue(strip(), strip().contains("Nothing drawn closes that off"))
        // told to close wider gaps, it does
        page.set("fill-gap", "60"); fill(300.0, 400.0); assertEquals(1, fills().size)
        // the bare page, and a tap slid away
        fill(600.0, 900.0); assertEquals(1, fills().size)
        press("undo"); idle(400); press("fill"); ink(p(300.0, 400.0), p(420.0, 400.0)); settled(); assertEquals(0, fills().size)
    }

    private fun choose(i: Int) { page.selection = setOf(Flow.figureKey(figures[i].strokes)); page.host.changed(); idle(300); press("motion"); idle(300) }

    /** With frames open the one that shows is filled, and rubbed, and no other. */
    @Test fun aFrameIsFilledByItself() {
        page.set("stroke-width", "4"); draw(*around(300.0, 300.0, 60.0)); choose(0); pressIn("its frames"); idle(300)
        press("new frame"); idle(200); colour(red); fill(300.0, 300.0); assertTrue(strip(), strip().contains("Nothing is drawn in this frame"))
        press("draw"); ink(*around(400.0, 300.0, 60.0).map { p(it.first, it.second) }.toTypedArray()); wait("the frame") { !page.waiting }; penAway(); idle(300)
        val paper = seen(400.0 to 300.0)[0]; val first = figures.single().strokes
        // it seeps in here as on the page
        press("fill"); Bloom.clock = { t }; touch(360.0, 300.0) { figures.single().live.single().frames.single().any { Fills.isFill(it) } }; t += 250
        seen(360.0 to 300.0, 456.0 to 300.0, name = "bloom-frame").let { (near, far) -> same("near", red, near); same("far", paper, far) }
        t += 3000; seen(456.0 to 300.0).let { (far) -> same("everywhere", red, far) }; Bloom.clock = inkClock; penAway()
        fun frame() = figures.single().live.single().frames.single()
        assertEquals("under its line", listOf(true, false), frame().map { Fills.isFill(it) }); assertEquals(first, figures.single().strokes)
        same("the frame", red, seen(400.0 to 300.0, name = "fill-frame")[0])
        colour(blue); fill(400.0, 300.0); assertEquals(2, frame().size); same("again", blue, seen(400.0 to 300.0)[0])
        // the eraser takes what it goes over, and shows so as it goes
        press("erase"); val e = pen().down(p(330.0, 300.0)).to(p(470.0, 300.0), 20); idle(100)
        seen(400.0 to 300.0, 400.0 to 330.0, name = "fill-frame-rubbing").let { (gone, left) -> same("rubbed", paper, gone); same("beside it", blue, left) }
        e.up(); penAway(); idle(400)
        seen(400.0 to 300.0, 400.0 to 330.0).let { (gone, left) -> same("rubbed", paper, gone); same("beside it", blue, left) }
        assertEquals(1, frame().count { Fills.isFill(it) }); assertEquals(first, figures.single().strokes)
        press("undo"); idle(400); same("whole again", blue, seen(400.0 to 300.0)[0])
        // the first frame is the drawing itself
        press("the frame before"); idle(200); fill(300.0, 300.0); assertEquals(listOf(true, false), figures.single().strokes.map { Fills.isFill(it) }); assertEquals(2, frame().size)
        same("the first", blue, seen(300.0 to 300.0)[0])
        press("done with the frames"); idle(300); same("done", blue, seen(300.0 to 300.0)[0])
    }

    /** A clock's face is filled under its hands, wherever they were drawn, and a filled hand is filled where it points. */
    @Test fun aClockIsFilled() {
        page.set("details-join", "off"); page.set("stroke-width", "4")
        page.now = { java.time.LocalDateTime.of(2026, 3, 4, 9, 15).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        draw(*around(300.0, 400.0, 120.0))
        // a wide hand, drawn pointing up
        draw(290.0 to 400.0, 290.0 to 300.0, 310.0 to 300.0, 310.0 to 400.0, 290.0 to 400.0)
        press("write"); choose(1); pressIn("follows the minute"); idle(400); press("close"); idle(400)
        val hand = figures[1]
        colour(red); fill(300.0, 330.0)
        assertEquals("the face, where the hand only was drawn", 1, figures[0].strokes.count { Fills.isFill(it) }); assertEquals(hand.strokes, figures[1].strokes)
        seen(300.0 to 330.0, 220.0 to 400.0, 350.0 to 390.0, name = "fill-clock").let { (was, face, line) -> same("the face", red, was); same("the face", red, face); same("the hand is over it", line, line) }
        // tapped where it is shown, the hand itself is filled
        colour(blue); fill(370.0, 400.0); assertEquals(1, figures[1].strokes.count { Fills.isFill(it) }); assertEquals(1, figures[0].strokes.count { Fills.isFill(it) })
        seen(370.0 to 400.0, 300.0 to 330.0, name = "fill-hand").let { (points, was) -> same("the hand", blue, points); same("where it was drawn", red, was) }
    }

    @Test fun drawnOverAFillItStaysAPartAndIsOnTop() {
        page.set("stroke-width", "6"); draw(*around(300.0, 400.0, 90.0)); colour(red); fill(300.0, 400.0)
        // a bar across it, on the filled part and touching no line: it is a detail of the same drawing
        colour(null); draw(*(0..20).map { 230.0 + 7 * it to 400.0 + 3 * sin(it * 1.0) }.toTypedArray())
        assertEquals(1, figures.size); assertEquals(3, figures[0].strokes.size); same("the bar", line, seen(300.0 to 400.0 + 3 * sin(10.0))[0])
        // from side to side it makes two shapes of it: the lower one is filled over the first and still under the lines
        draw(*(0..20).map { 205.0 + 9.5 * it to 430.0 + 3 * sin(it * 1.0) }.toTypedArray()); colour(blue); fill(300.0, 460.0)
        val (up, down, bar) = seen(300.0 to 370.0, 300.0 to 460.0, 300.0 to 430.0 + 3 * sin(10.0), name = "fill-two")
        same("above", red, up); same("below", blue, down); same("between", line, bar)
        // taken apart, the first fill goes with the ring
        assertTrue(JoinDrawings.canSplit(figures[0]))
        page.selection = setOf(Flow.figureKey(figures[0].strokes)); page.host.changed(); idle(300); page.splitDrawing(figures[0]); idle(400)
        assertEquals(2, figures.size); assertTrue(figures[0].strokes.any { Fills.isFill(it) })
        val again = seen(300.0 to 370.0, 300.0 to 460.0); same("above, apart", red, again[0]); same("below, apart", blue, again[1])
    }

    @Test fun shadingIsFilledAsOnePatch() {
        page.set("stroke-width", "10"); colour(red)
        for (i in 0..4) draw(*(0..12).map { 220.0 + 12 * it to 380.0 + 8 * i + 2 * sin(it * 1.3) }.toTypedArray())
        colour(blue); fill(290.0, 398.0)
        same("the patch", blue, seen(290.0 to 398.0, name = "fill-patch")[0]); same("all over", blue, seen(240.0 to 384.0)[0]); assertEquals(1, fills().size)
    }

    @Test fun theEraserTakesWhatItGoesOver() {
        page.set("eraser-size", "30"); draw(*around(300.0, 400.0, 90.0)); colour(red); fill(300.0, 400.0)
        val paper = seen(600.0 to 400.0)[0]
        // while it rubs
        press("erase"); val pen = pen().down(p(300.0, 380.0)); pen.to(p(300.0, 440.0)); idle(200)
        val now = seen(300.0 to 400.0, 340.0 to 400.0, name = "fill-rubbing"); same("rubbed", paper, now[0]); same("beside", red, now[1])
        // taken back, it is all there
        pen.cancel(); idle(400); same("called off", red, seen(300.0 to 400.0)[0]); penAway()
        rub(*(0..12).map { 300.0 to 380.0 + 5 * it }.toTypedArray())
        assertEquals("a hole in it", 2, Fills.rings(fills().single()).size); assertEquals(1, figures.size)
        val after = seen(300.0 to 400.0, 340.0 to 400.0, 300.0 to 350.0, name = "fill-rubbed"); same("rubbed", paper, after[0]); same("beside", red, after[1]); same("above", red, after[2])
        assertEquals("the ring is whole", 1, figures[0].strokes.count { !Fills.isFill(it) })
        press("undo"); idle(400); same("undone", red, seen(300.0 to 400.0)[0])
        // right through, line and all
        rub(*(0..30).map { 300.0 to 290.0 + 8 * it }.toTypedArray()); assertTrue(figures[0].strokes.size >= 3); same("cut through", paper, seen(300.0 to 400.0)[0]); same("a half", red, seen(250.0 to 400.0)[0])
        // all of it
        page.set("eraser-size", "60"); for (x in listOf(210.0, 250.0, 290.0, 330.0, 370.0, 390.0)) rub(*(0..24).map { x to 295.0 + 9 * it }.toTypedArray()); assertEquals(0, figures.size)
    }

    @Test fun writingInItShows() {
        given("alpha beta gamma"); val was = page.shownWords.first { it.info?.text == "beta" }.box; val x = was.centerX() / d.toDouble(); val y = was.centerY() / d.toDouble()
        draw(*around(x, y, 50.0)); page.wrapText(page.document.boxes.single(), false); idle(400)
        colour(0xfff2c14e.toInt()); fill(x, y + 35); assertEquals(1, figures.size)
        fun shows(name: String) {
            val v = page.surface; picture(name); val m = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(m))
            val b = page.shownWords.first { it.info?.text == "beta" }.box
            var dark = 0; var yellow = 0
            for (i in b.left.toInt()..b.right.toInt()) for (j in b.top.toInt()..b.bottom.toInt()) { val c = m.getPixel(i, j); if (Color.red(c) < 90 && Color.green(c) < 90) dark++; if (Color.red(c) > 200 && Color.blue(c) < 110) yellow++ }
            assertTrue("the word is there: $dark", dark > 60); assertTrue("on the colour: $yellow", yellow > dark)
        }
        shows("fill-word")
        // a drawing that follows something is drawn over the page, and the word over that
        page.setFollow(figures.single(), dev.voidfemme.hone.core.Follow(dev.voidfemme.hone.core.Binding.PageValue("nothing"), dev.voidfemme.hone.core.Follow.How.FILL)); idle(400)
        assertTrue(views().filterIsInstance<LiveLayer>().single().entries.size > 1); shows("fill-word-live")
        // turning about its foot, when nobody said where, it can reach all the way round: the word beside it stays on top too
        page.setFollow(figures.single(), dev.voidfemme.hone.core.Follow(dev.voidfemme.hone.core.Binding.Time(dev.voidfemme.hone.core.Binding.Time.Of.MINUTE), dev.voidfemme.hone.core.Follow.How.TURN)); idle(400)
        val over = views().filterIsInstance<LiveLayer>().single().entries.filter { it.live == null }.flatMap { it.ids }.toSet()
        for (w in page.document.words) assertTrue("${w.text?.text} is over it", w.group.strokes.all { it.id in over })
        val svg = page.document.toSvg(); val at = svg.indexOf("fill-rule=\"evenodd\" fill=\"#f2c14e\""); assertTrue("in the drawing it exports", at > 0); assertTrue("with writing after it", svg.lastIndexOf("<path") > at)
    }

    @Test fun movedZoomedAndColouredItKeepsUp() {
        page.set("stroke-width", "4"); draw(*around(300.0, 400.0, 90.0)); page.zoomBy(1.6f, 300 * d, 400 * d, 0f, 0f); page.zoomDone(); idle(500)
        colour(red); fill(300.0, 400.0); val s = fills().single(); assertEquals(1, figures.size)
        val near = seen(300.0 to 400.0, 300.0 to 400.0 - 1.6 * 80, 300.0 to 400.0 - 1.6 * 100, name = "fill-near"); same("near", red, near[0]); same("near, by the line", red, near[1]); assertFalse(near[2] == red)
        page.fitWidth(); idle(500)
        // a finger held on the filled part has the drawing, and it is dragged filled
        press("write"); val b = page.shownWords.single { it.drawing }.box; assertEquals(0f, page.inkDistance(page.shownWords.single { it.drawing }.key, b.centerX(), b.centerY()))
        page.selection = setOf(Flow.figureKey(figures[0].strokes)); idle(300)
        val f = finger().down(onPage(b.centerX(), b.centerY())); f.to(onPage(b.centerX() + 150 * d, b.centerY() + 90 * d)); idle(200)
        same("in hand", red, seen((b.centerX() / d + 150.0 + 20) to (b.centerY() / d + 90.0), name = "fill-dragged")[0].let { it }); f.up(); idle(500)
        page.selection = emptySet(); idle(300)
        same("moved", red, seen((b.centerX() / d + 150.0) to (b.centerY() / d + 90.0))[0])
        // its lines in another colour: the filled part keeps its own
        page.colourFigure(figures[0], blue); idle(400); assertEquals(red.toString(), fills().single().tags[Tags.INK]); assertEquals(blue.toString(), figures[0].strokes.first { !Fills.isFill(it) }.tags[Tags.INK])
        assertEquals(s.id, fills().single().id)
    }

    @Test fun onALayerChosenItGoesThere() {
        page.set("stroke-width", "6"); draw(*around(300.0, 400.0, 90.0)); val lines = page.addLayer("Lines"); page.moveSelectionToLayer(figures, lines); idle(300)
        page.activeLayer = Layers.DRAWINGS; colour(red); fill(300.0, 400.0)
        assertEquals(2, figures.size); val made = figures.first { it.strokes.any { s -> Fills.isFill(s) } }; assertEquals(Layers.DRAWINGS, page.document.layerOf(made.id))
        val c = seen(300.0 to 400.0, 300.0 to 310.0, name = "fill-layer"); same("inside", red, c[0]); same("the line over it", line, c[1])
        // the lines locked, it is filled all the same
        press("undo"); idle(400); page.lockLayer(lines, true); idle(300); fill(300.0, 400.0); assertEquals(1, fills().size); assertEquals(1, figures.count { page.document.layerOf(it.id) == lines })
    }

    @Test fun severalTapsAtOnceAllCount() {
        for (i in 0..2) draw(*around(180.0 + 180 * i, 400.0, 60.0)); colour(red); press("fill")
        for (i in 0..2) ink(p(180.0 + 180 * i, 400.0)); settled(); assertEquals(3, fills().size)
        assertEquals(3, figures.size)
    }

    @Test fun heldItFillsOnlyWhileHeld() {
        draw(*around(300.0, 400.0, 90.0)); press("write"); val f = finger().down(at(key("fill"))); idle(500); assertTrue(key("fill").isSelected)
        f.up(); assertTrue(key("write").isSelected)
        press("tools"); idle(200); press("colour"); idle(300); picture("fill-drawer")
    }
}

/** On its side the tablet is short, and every key is still there and large enough. */
@Config(qualifiers = OnScreen.SIDEWAYS)
class FillKeySidewaysTest : OnScreen() {
    @Test fun theKeyAndAllNamesFit() {
        picture("fill-sideways")
        for (n in listOf("write", "erase", "redo", "fill", "tools", "map", "settings")) assertTrue(n, key(n).height >= 48 * d - 1)
        assertTrue(at(key("settings"), 0.5f, 1f).second <= 800 * d); assertTrue(at(key("fill"), 0.5f, 1f).second <= at(key("tools"), 0.5f, 0f).second)
    }
}
