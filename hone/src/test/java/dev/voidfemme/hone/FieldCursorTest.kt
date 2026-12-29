package dev.voidfemme.hone

import android.view.View
import android.widget.EditText
import dev.voidfemme.hone.core.apparatus.CursorFigure
import dev.voidfemme.hone.core.apparatus.CursorLook
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.*
import org.junit.Test
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** The apparatus and the cursor are two things: whatever is typed or tapped, the one never becomes the other. */
class FieldCursorTest : WithInstruments() {
    private val inField by lazy { loose(page.surface.parent as View) }
    private val onPage by lazy { loose(page.surface) }
    private fun notes(): EditText { press("page"); idle(300); press("title, tags"); idle(500); return reach("notes about the page") as EditText }
    private fun caretX(f: EditText) = at(f, 0f, 0f).first + f.layout.getPrimaryHorizontal(f.selectionEnd) + f.totalPaddingLeft - f.scrollX
    private fun stands() = listOf(engine.mode, engine.currentPose().toString(), engine.unfold.value, engine.triExt.value)
    private fun red() = inField.shown!!.dot0.let { it.x * d to it.y * d }

    @Test fun aFieldHasTheCursorAndTheApparatusStays() {
        given("some words"); compass(Vec2(560f, 900f)); val was = stands(); page.caretAtEnd(); idle(1200)
        assertNotNull(onPage.shown); assertNull(inField.shown)
        val f = notes(); f.requestFocus(); f.setText("plum and pear"); f.setSelection(4); idle(1200)
        assertNull("one cursor at a time", onPage.shown); assertEquals(CursorLook.PLUMB, inField.look); assertEquals(CursorFigure.State.REST, inField.state)
        assertEquals(caretX(f), inField.shown!!.bar0.x * d, 1f); assertFalse("not Android's own", f.isCursorVisible); picture("field-cursor")
        assertEquals(was, stands())
        // moved by a key: it follows
        f.setSelection(9); idle(900); assertEquals(caretX(f), inField.shown!!.bar0.x * d, 1f)
        // carried by a finger
        val (x, y) = red(); val to = x - 60f; finger().down(x to y).to(to to y, 12).up(); idle(900); assertTrue("carried back", f.selectionEnd < 9); assertEquals(caretX(f), inField.shown!!.bar0.x * d, 1f)
        // selected: an end at each side, and either can be pulled, but never past the other
        picture("field-cursor-moved"); f.setSelection(0, 4); idle(900); assertEquals(CursorFigure.State.SELECTION, inField.state); picture("field-selection")
        val e = inField.grip(false)!!; finger().down(e.x to e.y).to(e.x + 90f to e.y, 12).up(); idle(300); assertEquals(0, f.selectionStart); assertTrue(f.selectionEnd > 4)
        val g = inField.grip(false)!!; finger().down(g.x to g.y).to(g.x - 400f to g.y, 12).up(); idle(300); assertEquals(0 to 1, f.selectionStart to f.selectionEnd)
        assertEquals(was, stands())
        // the page is touched: the page has it again
        press("page"); idle(600); assertNull(inField.shown); val b = page.shownWords.first().box; tap(onPage(b.right + 4, b.centerY())); idle(1200); assertNotNull(onPage.shown); assertEquals(was, stands())
    }

    @Test fun aTapOnThePageTakesItFromAnOpenField() {
        given("some words"); val f = notes(); tap(at(f, 0.2f, 0.2f)); idle(900); assertTrue(f.isFocused); assertNotNull(inField.shown)
        val s = page.surface; tap(onPage(s.width - 20f, s.height - 200f)); idle(1200)
        assertFalse(f.isFocused); assertNull(inField.shown); assertNotNull(onPage.shown)
    }

    @Test fun itsFootSizesTheFieldsText() {
        val f = notes(); f.requestFocus(); f.setText("plum"); idle(1200); val was = f.textSize
        val x = caretX(f); val y = at(f, 0f, 0f).second + f.totalPaddingTop + f.layout.getLineBottom(0) - 3f
        finger().down(x to y).to(x to y + 30f, 12).up(); idle(300); assertTrue(f.textSize > was * 1.2f)
    }

    /** An empty field too: there is nothing in it to hold a finger on. */
    @Test fun aTapOnItOffersToPaste() {
        page.activity.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", "plum"))
        val f = notes(); f.requestFocus(); f.setText(""); idle(1200)
        var bar: android.view.ActionMode? = null; val w = page.activity.window; val was = w.callback
        w.callback = object : android.view.Window.Callback by was { override fun onActionModeStarted(m: android.view.ActionMode) { bar = m; was.onActionModeStarted(m) } }
        tap(red()); idle(300)
        assertNotNull(bar!!.menu.findItem(android.R.id.paste)); assertNull("nothing to select", bar!!.menu.findItem(android.R.id.selectAll))
        bar!!.menu.performIdentifierAction(android.R.id.paste, 0); idle(300); assertEquals("plum", f.text.toString()); w.callback = was
    }

    @Test fun theSecondTapOnAWordIsTheFields() {
        val f = notes(); f.requestFocus(); f.setText("plum and pear"); idle(1200)
        val (x, y) = at(f, 0f, 0f).let { it.first + f.totalPaddingLeft + f.layout.getPrimaryHorizontal(6) to it.second + f.totalPaddingTop + f.layout.getLineBottom(0) / 2f }
        tap(x to y); idle(60); tap(x to y); idle(900); assertTrue("a double tap selects the word", f.hasSelection()); assertEquals(CursorFigure.State.SELECTION, inField.state)
    }

    @Test fun theRedDotNeverMakesACursor() {
        given("some words"); page.caretAtEnd(); idle(800)
        touch(engine.pivot.value); idle(800); assertEquals("in its tray", Shape.A, engine.mode)
        compass(); repeat(3) { touch(engine.pivot.value); idle(800); assertEquals(Shape.B, engine.mode) }
        val f = notes(); f.requestFocus(); idle(800); assertEquals(Shape.B, engine.mode); assertTrue(page.hasCaret)
        assertTrue(page.setCaliperWidth("5 cm")); idle(1200); assertNotEquals(Shape.CURSOR, engine.mode); assertTrue(f.isFocused)
    }
}
