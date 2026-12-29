package dev.voidfemme.hone

import dev.voidfemme.hone.core.Rubbing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The eraser: the ink under it goes, and no other. */
class EraserTest : OnScreen() {
    private fun lit(n: String) = key(n).isSelected
    private fun line(y: Float = 600f) { press("draw"); ink(*(0..40).map { onPage(200f + it * 10f, y) }.toTypedArray()); page.putInWriting(); idle(500); penAway() }
    /** Rubs straight down across the page at [x]. */
    private fun rub(x: Float, y0: Float = 500f, y1: Float = 700f) { ink(*(0..8).map { onPage(x, y0 + (y1 - y0) * it / 8) }.toTypedArray()); idle(500); penAway() }

    @Test fun aDrawingIsCutWhereItPassedAndUndoneInOne() {
        line(); val was = figures.single().strokes.single()
        press("erase"); assertTrue(lit("erase"))
        rub(400f)
        val left = figures.single().strokes
        assertEquals(2, left.size)
        val gap = left[1].points.first().x - left[0].points.last().x
        assertEquals(2 * page.rubRadius, gap, 4f)
        picture("eraser-cut")
        press("undo"); assertEquals(was.id, figures.single().strokes.single().id)
        press("redo"); assertEquals(2, figures.single().strokes.size)
        rub(300f); assertEquals(3, figures.single().strokes.size)
        ink(*(0..30).map { onPage(180f + it * 15f, 600f) }.toTypedArray()); idle(500)
        assertEquals("rubbed away, it is gone", 0, figures.size)
    }

    @Test fun theRestStaysWhereItIsWhenACornerGoes() {
        press("draw"); ink(*(0..40).map { onPage(200f + it * 10f, 600f - it * 3f) }.toTypedArray()); page.putInWriting(); idle(500); penAway()
        val was = page.shownWords.single().box
        press("erase"); rub(260f)
        ink(*(0..12).map { onPage(180f + it * 8f, 605f - it * 2.4f) }.toTypedArray()); idle(500); penAway()   // the lower left end of it
        val now = page.shownWords.single().box
        assertTrue("some of it is gone", now.left > was.left + 60f && now.bottom < was.bottom - 15f)
        assertEquals(was.right, now.right, 0.5f); assertEquals(was.top, now.top, 0.5f)
        press("undo"); press("undo"); idle(500); assertEquals(was.left, page.shownWords.single().box.left, 0.5f)
    }

    @Test fun heldItErasesOnlyWhileHeld() {
        val f = finger().down(at(key("erase"))); idle(500); assertTrue(lit("erase")); f.up(); assertTrue(lit("write"))
    }

    @Test fun aWordKeepsTheRestAndIsReadAgain() {
        page.set("type-font", "hand"); page.set("auto-read", "off")
        ink(*(0..40).map { onPage(200f + it * 5f, 400f + if (it % 2 == 0) 0f else 30f) }.toTypedArray()); page.putInWriting(); idle(6000); Thread.sleep(300); idle(500); penAway()
        val w = words.single(); val b = page.shownWords.single().box
        press("erase"); rub(b.centerX(), b.top - 40f, b.bottom + 40f)
        val now = words.single()
        assertEquals("the same word", w.id, now.id)
        assertTrue(now.main.size >= 2); assertTrue(now.main.all { it.tags[Rubbing.CUT] == "1" }); assertNull(now.text)
        // the middle of the ink as written went, although the page shows it tidied and smaller
        val mid = w.main[0].points.let { (it.first().x + it.last().x) / 2 }
        assertTrue(now.main.none { s -> s.points.any { kotlin.math.abs(it.x - mid) < 3f } })
        press("undo"); assertEquals(w.main[0].id, words.single().main.single().id)
    }

    @Test fun inkStillWaitingIsRubbedWhereItIs() {
        ink(*(0..40).map { onPage(200f + it * 5f, 700f + if (it % 2 == 0) 0f else 30f) }.toTypedArray())
        assertTrue(page.waiting); assertEquals(0, words.size); penAway()
        press("erase"); rub(300f, 650f, 780f)
        assertTrue(words.single().main.size >= 2)
        press("undo"); assertEquals("the whole of it", 1, words.single().main.size)
    }

    @Test fun thePensOwnButtonErasesAndWritingGoesOn() {
        line(); press("write")
        val p = pen(); p.button = true
        p.down(onPage(400f, 500f)).to(onPage(400f, 700f)).up(); idle(500)
        assertEquals(2, figures.single().strokes.size); assertTrue(lit("write"))
        // as Samsung's pen says it
        samsung(onPage(300f, 500f), onPage(300f, 700f)); idle(500)
        assertEquals(3, figures.single().strokes.size); assertEquals(0, words.size)
    }

    @Test fun lockedAndCalledOff() {
        line(); val id = figures.single().strokes.single().id
        press("erase")
        val p = pen().down(onPage(400f, 500f)).to(onPage(400f, 700f)); p.cancel(); idle(500)
        assertEquals(id, figures.single().strokes.single().id)
        penAway(); page.lockLayer(dev.voidfemme.hone.core.Layers.DRAWINGS, true); idle(300)
        rub(400f); assertEquals(id, figures.single().strokes.single().id)
        page.lockLayer(dev.voidfemme.hone.core.Layers.DRAWINGS, false); idle(300)
        rub(400f); assertNotEquals(id, figures.single().strokes.first().id)
    }

    @Test fun aSetLetterGoesWhole() {
        page.typeFont = "sans"; given("noon"); page.removeCaret(); idle(1500)
        val n = words.single().main.size; val b = page.shownWords.single().box
        press("erase"); rub(b.left + 0.38f * b.width(), b.top - 20f, b.bottom + 20f)
        assertEquals("an o is two outlines", n - 2, words.single().main.size)
    }
}
