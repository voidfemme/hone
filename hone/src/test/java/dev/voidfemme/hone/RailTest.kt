package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Mode as Shape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The rail and the page beside it, worked by hand. */
class RailTest : OnScreen() {
    private fun lit(name: String) = key(name).isSelected
    private fun scribble(x: Float, y: Float) = (0..12).map { onPage(x + it * 5f, y + if (it % 2 == 0) 0f else 24f) }.toTypedArray()
    private fun stroke(x: Float, y: Float) = (0..20).map { onPage(x + it * 10f, y + it * 6f) }.toTypedArray()

    @Test fun thePenWritesThenDraws() {
        assertTrue(lit("write"))
        ink(*scribble(200f, 200f)); page.putInWriting(); idle()
        assertEquals(1, words.size); assertEquals(0, figures.size)
        penAway(); press("draw")
        assertTrue(lit("draw")); assertFalse(lit("write"))
        ink(*stroke(200f, 700f)); page.putInWriting(); idle()
        assertEquals(1, figures.size)
        picture("rail-draw")
    }

    @Test fun drawHeldDrawsOnlyWhileHeld() {
        val f = finger().down(at(key("draw"))); idle(500)
        assertTrue(lit("draw"))
        f.up()
        assertTrue(lit("write"))
    }

    @Test fun drawTwiceDrawsOnce() {
        press("draw"); press("draw")
        assertTrue(find("draw, once") != null)
        ink(*stroke(200f, 500f))
        assertTrue(lit("write"))
        page.putInWriting(); idle()
        assertEquals(1, figures.size)
    }

    @Test fun aPressTakenAwayFromAKeyChangesNothing() {
        finger().down(at(key("draw"))).to(onPage(300f, 900f)).up()
        assertTrue(lit("write"))
    }

    @Test fun undoAndRedo() {
        given("one"); given("two"); given("three")
        press("undo"); assertEquals(2, words.size)
        press("undo"); assertEquals(1, words.size)
        press("redo"); assertEquals(2, words.size)
        press("redo"); assertEquals(3, words.size)
        // a new change leaves nothing to redo
        press("undo"); given("four"); press("redo")
        assertEquals(listOf("one", "two", "four"), words.map { it.text?.text })
    }

    @Test fun undoPulledRunsBackAndForthAndEndsWhereItBegan() {
        for (w in listOf("a", "b", "c", "e")) given(w)
        val (x, y) = at(key("undo"))
        val f = finger().down(x to y)
        fun out(n: Float) = x + (8 + 28 * n) * d to y
        f.to(out(3.2f)); assertEquals(1, words.size)
        f.to(out(1.2f)); assertEquals(3, words.size)
        f.to(x to y); assertEquals(4, words.size)
        f.up(); idle(); assertEquals(4, words.size)
        f.down(x to y).to(out(2.2f)).cancel(); idle()
        assertEquals(4, words.size)
        finger().down(x to y).to(out(2.2f)).up(); idle()
        assertEquals(2, words.size)
    }

    @Test fun theInstrumentComesOffTheRailAndGoesBack() {
        val home = at(key("apparatus"))
        assertEquals(Shape.A, page.apparatus.engine.mode)
        val dot = page.apparatus.engine.currentPose().pivot.let { it.x * d to it.y * d }
        finger().down(dot).to(onPage(500f, 900f), 20).up(); idle(500)
        assertNotEquals(Shape.A, page.apparatus.engine.mode)
        picture("rail-instrument-out")
        val now = page.apparatus.engine.currentPose().pivot.let { it.x * d to it.y * d }
        finger().down(now).to(home, 20).up(); idle(500)
        assertEquals(Shape.A, page.apparatus.engine.mode)
        finger().down(at(key("pivot supply"))).to(onPage(400f, 700f), 20).up(); idle(300)
        assertEquals(1, page.pivots.chain.pivots.size)
    }

    @Test fun everyKeyIsLargeEnoughAndNamed() {
        for (k in views().filterIsInstance<Key>()) {
            assertTrue("${k.contentDescription}", k.width >= 48 * d && k.height >= 48 * d && !k.contentDescription.isNullOrBlank())
            assertTrue(k.isClickable && k.isFocusable)
        }
        given("some words to see here"); picture("rail-upright")
        page.setNight(true); idle(); picture("rail-night")
    }

    @Test fun aScreenReaderCanPressTheKeys() {
        key("draw").performClick(); assertTrue(lit("draw"))
        given("one"); key("undo").performClick(); idle(); assertEquals(0, words.size)
    }

    @Config(qualifiers = SIDEWAYS) @Test fun sideways() {
        given("some words to see here"); picture("rail-sideways")
        press("draw"); assertTrue(lit("draw"))
        assertTrue(at(key("redo"), 1f, 1f).second < 800 * d)
    }

    @Config(fontScale = 2f) @Test fun largeText() { given("large"); picture("rail-large-text"); press("select"); assertTrue(lit("select")) }

    @Test fun itComesBackToTheDocumentLeftOpen() {
        val other = page.makeDoc("other"); page.openAt(other)
        wait("the other") { page.document.id == other }; idle(300)
        given("kept")
        screen.pause().stop().destroy(); open()
        assertEquals(other, page.document.id)
        wait("its word") { words.map { it.text?.text } == listOf("kept") }
    }
}

/** Fingers on the page, and the pen while it selects. */
class PageTouchTest : OnScreen() {
    private fun lit(name: String) = key(name).isSelected

    @Test fun twoFingersTapToUndoAndSpreadToZoom() {
        given("one"); given("two")
        val a = onPage(300f, 900f); val b = onPage(600f, 900f)
        Touch(FINGER, FINGER).down(a, 0).down(b, 1).up(1).up(0); idle()
        assertEquals(1, words.size)
        val was = page.settings.docXhDp
        val t = Touch(FINGER, FINGER).down(a, 0).down(b, 1)
        for (k in 1..10) t.move(0 to (a.first - k * 12f to a.second), 1 to (b.first + k * 12f to b.second))
        t.up(1).up(0); idle(200)
        assertTrue("${page.zoom}", page.zoom > 1.3f); assertEquals("the text size is its own", was, page.settings.docXhDp, 0f)
        assertEquals(1, words.size)
    }

    @Test fun aFingerPutsTheCursorSelectsAndMoves() {
        given("alpha beta gamma delta")
        tap(onWord("beta")); idle(500)
        assertTrue(page.hasCaret)
        assertEquals("the apparatus stays in its tray", Shape.A, page.apparatus.engine.mode)
        // (the cursor stands by "beta" and its touches are its own)
        val f = finger().down(onWord("gamma")); idle(500)
        assertEquals("gamma", page.selectedText())
        f.to(onWord("delta")).up(); idle(300)
        assertEquals("gamma delta", page.selectedText())
        picture("rail-selected")
        val (x, y) = onWord("gamma")
        finger().down(x to y).to(x + 60f to y + 500f).up(); idle(300)
        assertEquals("a block of its own", 1, page.document.boxes.size)
        press("undo"); assertEquals(0, page.document.boxes.size)
    }

    @Test fun thePenSelects() {
        given("alpha beta gamma delta")
        press("select"); assertTrue(lit("select"))
        val n = words.size
        ink(onWord("beta"), onWord("gamma"))
        assertEquals("beta gamma", page.selectedText())
        ink(onWord("beta")); assertEquals("gamma", page.selectedText())
        val (x, y) = onWord("alpha")
        val (x1, _) = onWord("beta")
        val far = 70f
        ink(x - far to y - far, x1 + 20f to y - far, x1 + 20f to y + far, x - far to y + far, x - far to y - far + 10)
        assertEquals("alpha beta", page.selectedText())
        page.putInWriting(); assertEquals("no ink came of it", n, words.size)
    }

    @Test fun aFingerScrollsUnlessThePageIsHeld() {
        given((1..260).joinToString(" ") { "word$it" })
        page.scrollTo(0f); idle()
        val a = onPage(400f, 1500f); val b = onPage(400f, 900f)
        finger().down(a).to(b).move(0 to b).move(0 to b).up(); idle(3000)   // it runs on a little, and stops
        val there = page.scrolled
        assertTrue("$there", there > 400f)
        picture("rail-scrolled")
        page.set("hold-page", "on")
        finger().down(a).to(b).up(); idle(500)
        assertEquals(there, page.scrolled, 1f)
        val t = Touch(FINGER, FINGER).down(a, 0).down(a.first + 100f to a.second, 1)
        for (k in 1..10) t.move(0 to (a.first to a.second + k * 20f), 1 to (a.first + 100f to a.second + k * 20f))
        t.up(1).up(0); idle()
        assertTrue(page.scrolled < there - 100f)
    }
}

class LeftHandTest : OnScreen() {
    override fun before(prefs: Prefs) { prefs.leftHanded = true }
    @Test fun theRailStandsOnTheRight() {
        given("a left hand writes here")
        val page0 = at(page.surface, 1f, 0f).first
        for (n in listOf("write", "draw", "undo", "apparatus")) assertTrue(n, at(key(n), 0f, 0f).first >= page0)
        val (x, y) = at(key("undo"))
        finger().down(x to y).to(x - (8 + 28 * 1.2f) * d to y).up(); idle()
        assertEquals("pulled toward the page", 0, words.size)
        picture("rail-left-hand")
    }
}
