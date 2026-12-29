package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.os.SystemClock
import android.widget.EditText
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.FlipBook
import dev.voidfemme.hone.core.Flow
import dev.voidfemme.hone.core.Turning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A swing drawn on a tree, given frames on the page itself, and flicked. In dp of the page. */
class FlipBookPageTest : Drawers() {
    private fun p(x: Double, y: Double) = onPage((x * d).toFloat(), (y * d).toFloat())
    /** By hand: a little wavy, so that lines crossing aren't a table on its way. */
    private fun line(vararg at: Pair<Double, Double>) = at.toList().zipWithNext().flatMap { (a, b) ->
        val u = b.first - a.first; val v = b.second - a.second; val l = kotlin.math.hypot(u, v); val by = if (l > 60) 12.0 else 0.0
        (0..12).map { val w = by * kotlin.math.sin(it * Math.PI / 6); p(a.first + u * it / 12 - v / l * w, a.second + v * it / 12 + u / l * w) } }.toTypedArray()
    private fun put(vararg at: Pair<Double, Double>) { ink(*line(*at)); wait("the ink") { !page.waiting }; idle(200) }
    private fun key(f: DocFigure) = Flow.figureKey(f.strokes)
    private val layer get() = views().filterIsInstance<LiveLayer>().single()
    private val swing get() = figures.first { it.strokes[0].id == swingId }
    private val tree get() = figures.first { it.strokes[0].id == treeId }
    private var swingId = 0L; private var treeId = 0L
    private val tyre = arrayOf(0.0 to 0.0, 25.0 to 10.0, 30.0 to 30.0, 10.0 to 50.0, -10.0 to 50.0, -30.0 to 30.0, -25.0 to 10.0, 0.0 to 0.0)
    private fun tyre(x: Double, y: Double) = tyre.map { it.first + x to it.second + y }.toTypedArray()

    /** A tree, and beside it, apart from it, a swing from its branch. */
    private fun drawn() {
        page.set("details-join", "off"); press("draw")
        put(150.0 to 620.0, 160.0 to 300.0, 420.0 to 270.0); treeId = figures.single().strokes[0].id
        put(350.0 to 290.0, 350.0 to 420.0); page.set("details-join", "on"); put(*tyre(350.0, 420.0)); page.set("details-join", "off"); penAway()
        assertEquals(2, figures.size); swingId = figures.first { it.strokes[0].id != treeId }.strokes[0].id; assertEquals(2, swing.strokes.size)
    }
    private fun choose(f: DocFigure) { page.selection = setOf(key(f)); page.host.changed(); idle(300) }
    private fun open(f: DocFigure) { choose(f); press("motion"); idle(200); pressIn("its frames"); idle(300) }
    /** The swing with three frames: at rest, a little to the right, further. */
    private fun swinging() {
        drawn(); open(swing)
        press("new frame"); idle(200); swung(40.0)
        press("new frame"); idle(200); swung(80.0)
    }
    private fun swung(by: Double) { ink(*line(350.0 to 290.0, (350.0 + by) to 420.0 - by / 6)); ink(*line(*tyre(350.0 + by, 420.0 - by / 6))); wait("the frame") { !page.waiting }; idle(200) }
    private fun counts() = listOf(swing.strokes.size) + swing.live.flatMap { it.frames.map { f -> f.size } }
    /** Which frame shows now. */
    private fun shows(): Int { val l = layer.entries.first { it.live != null }.live!!; val pose = LiveLayer::class.java.getDeclaredField("pose").apply { isAccessible = true }.get(layer) as kotlin.reflect.KFunction1<LiveShown, dev.voidfemme.hone.core.Pose>; return pose(l).frame }
    /** A finger from ([x], [y]), [dx] to the side and [dy] down in [ms]. */
    private fun swipe(x: Double, y: Double, dx: Double, dy: Double, steps: Int) { finger().down(p(x, y)).to(p(x + dx, y + dy), steps).up() }

    @Test fun framesAreDrawnOnThePageAndTheTreeIsLeftAlone() {
        drawn(); val treeWas = tree; val restWas = swing.strokes.map { it.points.toList() }; choose(swing); picture("flip-keys")
        press("motion"); idle(300); picture("motion"); pressIn("its frames"); idle(300); assertNotNull(find("frame 1 of 1")); assertTrue("the pen draws", page.mode == HonePage.Mode.DOODLE)
        assertTrue("nothing chosen", page.selection.isEmpty())
        press("new frame"); idle(200); assertNotNull(find("frame 2 of 2")); assertEquals(listOf(2, 0), counts())
        swung(40.0); assertEquals(listOf(2, 2), counts()); picture("flip-onion")
        // it is where it was drawn, in the drawing's own ink
        val l = layer.entries.first { it.live != null }.live!!; assertEquals(390f, l.ink(1).last().points.first().x / d + page.scrolledAcross / d, 0.5f)
        // drawn right over the tree, it is still the frame's
        put(170.0 to 500.0, 230.0 to 500.0); assertEquals(listOf(2, 3), counts()); assertEquals(treeWas.strokes, tree.strokes); assertEquals(2, figures.size)
        press("undo"); idle(300); assertEquals(listOf(2, 2), counts()); press("redo"); idle(300); assertEquals(listOf(2, 3), counts()); press("undo"); idle(300)
        press("a new frame like this one"); idle(200); assertEquals(listOf(2, 2, 2), counts()); assertNotNull(find("frame 3 of 3"))
        press("new frame"); idle(200); assertNotNull(find("frame 4 of 4")); picture("flip-empty-frame"); press("take this frame out"); idle(200); assertNotNull(find("frame 3 of 3"))
        press("the frame before"); press("the frame before"); idle(200); assertNotNull(find("frame 1 of 3"))
        // frame 1 is the drawing itself, and what is drawn there stays where it was drawn
        val at = page.shownWords.first { it.key == key(swing) }.box
        put(250.0 to 520.0, 310.0 to 520.0); assertEquals(listOf(3, 2, 2), counts()); val now = page.shownWords.first { it.key == key(swing) }.box
        assertEquals(250f * d, now.left, 1f); assertEquals(at.right, now.right, 1f); assertEquals(at.top, now.top, 1f)
        press("done with the frames"); idle(300); assertNull(page.frames); assertEquals(restWas, swing.strokes.take(2).map { it.points.toList() })
        assertEquals("at rest", 0, shows()); assertEquals(treeWas.strokes, tree.strokes); picture("flip-rest")
        // undo takes the frames back one by one, to the first stroke
        repeat(4) { press("undo"); idle(200) }; assertEquals("the line on the first, the frame taken out, the one it was, the copy", listOf(2, 2), counts())
        repeat(3) { press("undo"); idle(200) }; assertEquals(listOf(2), counts())
    }

    @Test fun undoGoesToTheFrameItChanges() {
        swinging(); press("the frame before"); press("the frame before"); idle(200); assertNotNull(find("frame 1 of 3"))
        press("undo"); idle(300); assertNotNull(find("frame 3 of 3")); assertEquals(listOf(2, 2, 1), counts())
        press("undo"); idle(200); press("undo"); idle(300); assertNotNull(find("frame 2 of 2")); press("redo"); idle(300); assertNotNull(find("frame 3 of 3"))
    }

    @Test fun theEraserTakesOnlyFromTheFrameThatShows() {
        swinging(); val was = tree.strokes; press("erase")
        ink(*line(150.0 to 500.0, 250.0 to 500.0)); idle(400); assertEquals("the tree is not the frame's", was, tree.strokes)
        ink(*line(340.0 to 340.0, 420.0 to 340.0)); idle(400)   // across all three ropes
        assertEquals(listOf(2, 2, 3), counts()); assertNull("cut in two: the other two frames are whole", swing.live[0].frames[0].firstOrNull { "cut" in it.tags })
        press("undo"); idle(300); assertEquals(listOf(2, 2, 2), counts()); assertNotNull(find("frame 3 of 3"))
    }

    @Test fun flickedItSwaysAndComesToRest() {
        swinging(); page.setTurning(Turning(10.0, true)); press("done with the frames"); idle(300)
        val undo = page.undoTop; val doc = page.document; val at = page.scrolled; assertEquals(0, shows())
        swipe(350.0, 445.0, 60.0, 10.0, 3)
        val seen = ArrayList<Int>(); val t0 = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - t0 < 6000) { val s = shows(); if (seen.lastOrNull() != s) seen += s; idle(16) }
        assertEquals("$seen", listOf(1, 2, 1, 0), seen.take(4)); assertEquals(0, seen.last()); assertEquals(0, shows())
        assertTrue("nothing of the page changed", page.document === doc && page.undoTop === undo); assertEquals(at, page.scrolled, 0f)
        // nothing moves until it is touched again
        idle(2000); assertEquals(0, shows())
        // from the tree nothing is set going, and a tap or a slow drag doesn't either
        swipe(155.0, 500.0, 60.0, 0.0, 3); idle(150); assertEquals(0, shows())
        tap(p(350.0, 445.0)); idle(150); assertEquals(0, shows())
        // in the middle of it, for a look
        page.selection = emptySet(); repeat(3) { swipe(350.0, 445.0, 90.0, 0.0, 3) }; picture("flip-playing"); idle(6000); assertEquals(0, shows())
        // the pen on it draws
        val n = counts(); press("draw"); put(330.0 to 440.0, 370.0 to 450.0); assertEquals(0, shows()); assertEquals(n, counts()); assertEquals(3, figures.size)
    }

    @Test fun aSlowDragMovesThePageAndAFlickLeavesIt() {
        given((1..260).joinToString(" ") { "word" }); swinging(); press("done with the frames"); penAway(); idle(500)
        assertTrue(page.height > page.viewHeight * 1.2f)
        val was = page.scrolled
        swipe(350.0, 445.0, 0.0, -100.0, 40); idle(200); assertEquals(0, shows()); assertEquals(was + 100 * d, page.scrolled, 14 * d)
        page.scrollTo(was); idle(300)
        swipe(350.0, 445.0, 0.0, -70.0, 4); assertEquals(1, shows()); assertEquals(was, page.scrolled, 0.5f); idle(300); assertEquals(was, page.scrolled, 0.5f)
    }

    @Test fun flickedHarderWhileItPlaysItGoesFaster() {
        swinging(); press("done with the frames"); idle(300)
        swipe(350.0, 445.0, 30.0, 0.0, 4); idle(32); assertTrue(shows() > 0)
        fun speed() = (HonePage::class.java.getDeclaredField("plays").apply { isAccessible = true }.get(page) as Map<*, *>).values.single()!!.let { g -> (g.javaClass.getDeclaredMethod("getPlay").apply { isAccessible = true }.invoke(g) as dev.voidfemme.hone.core.Play).speed }
        val first = speed(); swipe(350.0, 445.0, 90.0, 0.0, 3); assertTrue("$first then ${speed()}", speed() > first)
        // another page: it stops
        page.openNew("other"); idle(600); assertTrue((HonePage::class.java.getDeclaredField("plays").apply { isAccessible = true }.get(page) as Map<*, *>).isEmpty())
    }

    private fun animations(scale: Float) { org.robolectric.shadows.ShadowValueAnimator::class.java.getDeclaredMethod("setDurationScale", Float::class.javaPrimitiveType).apply { isAccessible = true }.invoke(null, scale) }
    @Test fun withAnimationsOffAFlickTurnsOneFrame() {
        swinging(); press("done with the frames"); idle(300)
        animations(0f)
        try {
            assertFalse(ValueAnimator.areAnimatorsEnabled())
            val seen = (1..3).map { swipe(350.0, 445.0, 60.0, 0.0, 3); idle(700); shows() }
            assertEquals(listOf(1, 2, 0), seen)
        } finally { animations(1f) }
    }

    @Test fun howItPlaysAndHowItIsMade() {
        swinging(); press("more"); idle(300); picture("flip-more")
        assertEquals(Turning(12.0, true), page.turning)
        val f = reach("frames a second, typed") as EditText; tap(at(f)); f.setText("8"); f.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); idle(200)
        pressIn("plays there and back"); assertEquals(Turning(8.0, false), page.turning); assertEquals(Turning(8.0, false), swing.live[0].turning)
        val third = swing.live[0].frames[1].map { it.id }
        pressIn("move this frame earlier"); assertEquals(third, swing.live[0].frames[0].map { it.id }); assertNotNull(find("frame 2 of 3"))
        pressIn("earlier frames that show through: 3"); assertEquals("3", page.get("frames-through")); picture("flip-more-changed")
        press("more"); idle(200); press("play the frames"); idle(48); assertTrue(page.playingFrames); idle(3000); assertFalse(page.playingFrames); assertNotNull(find("frame 2 of 3"))
    }

    @Test fun keptAndReadAgain() {
        swinging(); page.setTurning(Turning(7.0, false)); press("new frame"); idle(200)
        val id = page.document.id; val was = swing
        page.openNew("other"); wait("the other page") { page.ready && page.document.id != id }; assertNull(page.frames)
        page.openDoc(id); wait("the page") { page.ready && page.document.id == id }; idle(400)
        val f = figures.first { it.id == was.id }
        assertEquals(listOf(2, 2, 0), f.live.single().frames.map { it.size }); assertEquals(Turning(7.0, false), f.live[0].turning)
        assertEquals(was.live[0].frames[1][0].points.size, f.live[0].frames[1][0].points.size)
        // Android's back leaves the frames and nothing else
        open(f); assertNotNull(find("frame 1 of 4")); screen.get().onBackPressedDispatcher.onBackPressed(); idle(300); assertNull(page.frames); assertEquals(id, page.document.id)
    }

    @Test fun leavingByTouchingElsewhereOrWriting() {
        swinging(); penAway(); tap(p(350.0, 445.0)); assertNotNull("on it, it stays open", page.frames)
        ink(*line(360.0 to 500.0, 400.0 to 500.0)); penAway(); tap(p(600.0, 900.0)); assertNull(page.frames); assertEquals("the last line is kept", listOf(2, 2, 3), counts())
        open(swing); press("write"); assertNull(page.frames); assertEquals(HonePage.Mode.PEN, page.mode)
        // opened while writing, the pen writes again afterwards
        open(swing); assertEquals(HonePage.Mode.DOODLE, page.mode); press("done with the frames"); assertEquals(HonePage.Mode.PEN, page.mode)
    }

    @Test fun joinedTheTyreStillSwingsAndTheTreeStandsStill() {
        swinging(); press("done with the frames"); idle(300)
        page.selection = setOf(key(tree), key(swing)); page.host.changed(); idle(300); press("join them"); idle(600)
        val one = figures.single(); assertEquals(listOf<String?>("1"), FlipBook.parts(one)); page.selection = emptySet(); idle(300); picture("flip-joined")
        swipe(155.0, 500.0, 60.0, 0.0, 3); idle(100); assertEquals("the tree", 0, shows())
        swipe(350.0, 445.0, 60.0, 0.0, 3); idle(32); assertTrue("the tyre", shows() > 0); idle(5000); assertEquals(0, shows())
        // its frames open as the swing's alone, and a new line on the first is the swing's
        open(figures.single()); assertNotNull(find("frame 1 of 3")); assertEquals("1", page.frames!!.part)
        put(340.0 to 500.0, 360.0 to 500.0); assertEquals("1", figures.single().strokes.last().tags["part"]); press("done with the frames"); idle(300)
        page.splitDrawing(figures.single()); idle(500); assertEquals(2, figures.size); page.selection = emptySet(); idle(200)
        val s = figures.first { it.live.isNotEmpty() }; assertEquals(3, s.strokes.size); assertNull(s.live[0].part); assertEquals(2, s.live[0].frames.size)
        swipe(155.0, 500.0, 60.0, 0.0, 3); idle(100); assertEquals(0, shows()); swipe(350.0, 445.0, 60.0, 0.0, 3); idle(32); assertTrue(shows() > 0)
    }

    @Test fun framesGoWithACopyASizeAndATurn() {
        swinging(); press("done with the frames"); idle(300); choose(swing); page.growFigure(swing, 0.5); idle(400)
        val l = layer.entries.first { it.live != null }.live!!; assertEquals(0.5, l.place.k, 0.01)
        val far = l.ink(2).maxOf { it.extent[2] } - l.ink(0).minOf { it.extent[0] }; assertEquals(70f, far / d, 1.5f)
        choose(swing); press("copy"); page.selection = emptySet(); page.pasteInk(); idle(600)
        assertEquals(3, figures.size); assertEquals(2, figures.count { it.live.singleOrNull()?.frames?.size == 2 })
        page.colourFigures(listOf(swing), 0xffd84343.toInt()); assertTrue(swing.live[0].frames.flatten().all { "ink" in it.tags })
    }

    @Test fun zoomedAndOnPaperAFrameIsDrawnWhereThePenGoes() {
        fun shown(): dev.voidfemme.ink.InkPoint { val l = layer.entries.first { it.live != null }.live!!; return l.ink(page.frames!!.at).last().points.first() }
        fun check(x: Double, y: Double) { put(x to y, x + 40 to y + 10); val q = shown(); assertEquals(x, ((q.x - page.scrolledAcross) / d).toDouble(), 1.0); assertEquals(y, ((q.y - page.scrolled) / d).toDouble(), 1.0) }
        swinging(); check(420.0, 440.0); page.zoomTo(1.6f); idle(500); check(300.0, 200.0); assertTrue("the keys go with the drawing", page.framesRect()!!.width() > 60 * d * 1.4f)
        press("the frame before"); press("the frame before"); idle(200); check(250.0, 330.0); assertEquals(listOf(3, 2, 4), counts()); page.zoomTo(1f); idle(500)
        press("done with the frames"); page.setPaper(dev.voidfemme.hone.core.PageSetup()); idle(1000); open(swing)
        check(300.0, 600.0); press("the next frame"); check(330.0, 640.0); assertEquals(listOf(4, 3, 4), counts()); picture("flip-paper")
    }

    @Test fun atNight() {
        page.setNight(true); swinging(); picture("flip-onion-night")
    }
}
