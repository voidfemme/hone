package dev.voidfemme.hone

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.net.Uri
import android.widget.EditText
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.CellAlign
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.layerOfControl
import dev.voidfemme.hone.core.todos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** **insert**, and the bars for links, tables and controls. */
class InsertTest : Drawers() {
    private fun type(name: String, text: String, done: Boolean = true) {
        val f = reach(name) as EditText; f.requestFocus(); f.setText(text); idle(200)
        if (done) { f.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); idle(200) }
    }
    private fun select(vararg w: String) {
        finger().down(onWord(w[0])).also { idle(500) }.up(); idle(200)
        if (w.size > 1) { press("select"); for (x in w.drop(1)) { pen().down(onWord(x)).up(); idle() }; press("write"); penAway() }
        idle(200)
    }

    // ---------------------------------------------------------------- pictures

    private fun copied(): Uri {
        val b = android.graphics.Bitmap.createBitmap(60, 40, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xff3d7bd9.toInt()) }
        val png = ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val uri = Uri.parse("content://pictures/one.png")
        shadowOf(page.activity.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(png) }
        page.activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData(ClipDescription("one", arrayOf("image/png")), ClipData.Item(uri)))
        return uri
    }

    @Test fun aCopiedPictureGoesInAndUnderTheCalipers() {
        copied()
        press("insert"); idle(200); picture("insert")
        press("the copied picture"); wait("the picture") { figures.size == 1 }; idle(300)
        assertNotNull(figures[0].imageFile); picture("insert-picture")
        press("insert"); idle(200); press("the copied picture, under the calipers"); idle(200)
        assertEquals("with the legs closed it only says so", 1, figures.size)
        press("insert"); idle(300)
        page.setCaliperWidth("4 cm"); idle(800)
        press("insert"); idle(200); press("the copied picture, under the calipers"); wait("the second picture") { figures.size == 2 }; idle(300)
        val f = figures.last()
        picture("insert-under-calipers")
        val w = page.shownWords.first { it.key == dev.voidfemme.hone.core.Flow.figureKey(f.strokes) }.box.width()
        assertTrue("as wide as the legs: ${w * page.mmPerPx()}", w * page.mmPerPx() in 25.0..55.0); picture("insert-under-calipers")
    }

    @Test fun aPictureFromAFile() {
        val uri = copied()
        press("insert"); idle(200); press("picture from a file"); idle(200)
        val asked = shadowOf(page.activity).nextStartedActivityForResult
        assertEquals("image/*", asked.intent.type)
        shadowOf(page.activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(uri))
        wait("the picture") { figures.size == 1 }
    }

    // ---------------------------------------------------------------- links

    @Test fun wordsAreLinkedOpenedAndUnlinked() {
        given("alpha beta gamma")
        val home = page.document.id
        select("beta"); press("link"); idle(400); picture("blade-link")
        type("link to", "Garden", done = false); picture("blade-link-new")
        pressIn("link to a new page: Garden"); idle(400)
        val link = words[1].style.link; val garden = WordStyle.linkedDoc(link)
        assertNotNull(garden); assertNull(words[0].style.link)
        // a tap follows it, and back comes home
        press("write"); screen.get().onBackPressedDispatcher.onBackPressed(); idle(300)
        tap(onWord("beta")); wait("the garden") { page.document.id == garden && page.height > 0 }; idle(400)
        assertTrue(page.followBack()); wait("home") { page.document.id == home && words.size == 3 }; idle(400)
        select("beta"); press("link"); idle(400)
        press("remove the link"); idle(200); assertNull(words[1].style.link)
    }

    @Test fun toAnAddressAHeadingAndAFile() {
        given("alpha beta gamma"); page.heading(setOf(words[0].id), 1); idle(400); page.paused(); idle(400)
        select("gamma")
        press("insert"); idle(200); press("link"); idle(500); picture("insert-link")
        type("link to", "example.com", done = false); pressIn("link to address: example.com")
        val w = page.document.words.first { it.text?.text == "gamma" }; assertEquals("example.com", w.style.link)
        select("beta"); press("link"); idle(400)
        type("link to", "someone@example.com", done = false); press("link to address: someone@example.com"); idle(200)
        assertEquals("mailto:someone@example.com", page.document.words.first { it.text?.text == "beta" }.style.link)
        press("link"); idle(500); type("link to", "alph", done = false); idle(200)
        views().mapNotNull { it.contentDescription?.toString() }.first { it.startsWith("link to heading: alpha") }.let { pressIn(it) }; idle(200)
        assertEquals(page.document.words.first { it.text?.text == "alpha" }.id, WordStyle.linkedWord(page.document.words.first { it.text?.text == "beta" }.style.link))
        press("link"); idle(300); press("link to a file"); idle(200)
        val asked = shadowOf(page.activity).nextStartedActivityForResult
        shadowOf(page.activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(Uri.parse("content://files/plan.pdf"))); idle(200)
        assertEquals("content://files/plan.pdf", page.document.words.first { it.text?.text == "beta" }.style.link)
    }

    // ---------------------------------------------------------------- tables

    private fun lines(x: Float, y: Float) = { f: Float, g: Float -> onPage((x + f) * d, (y + g) * d) }
    private fun drawTable() {
        press("insert"); idle(200); press("table"); idle(200); picture("insert-table"); press("draw a table's lines"); idle(200)
        val at = lines(120f, 200f)
        for (i in 0..2) ink(*(0..10).map { at(it * 36f, i * 60f) }.toTypedArray())
        for (i in 0..2) ink(*(0..10).map { at(i * 180f, it * 12f) }.toTypedArray())
        wait("the lines") { page.tableCands.isNotEmpty() }; press("write"); penAway(); idle(300)
    }
    private fun cell(col: Int, row: Int): Pair<Float, Float> { val t = page.document.tables[0]; val r = page.tableRect(t.id)!!
        return onPage(r.left + r.width() * (col + 0.5f) / t.grid.columns, r.top + r.height() * (row + 0.5f) / t.grid.rowCount) }

    @Test fun drawnLinesBecomeATable() {
        drawTable()
        val r = page.candidateRect(page.tableCands[0])
        tap(onPage(r.left + r.width() * 0.25f, r.top + r.height() * 0.25f)); idle(300); picture("blade-lines")
        press("make it a table"); idle(400)
        picture("table-made")
        val t = page.document.tables.single(); assertEquals(2, t.grid.columns); assertEquals(2, t.grid.rowCount)
        fun now() = page.document.tables.single()
        tap(cell(0, 0)); idle(700); tapCursor(); press("table"); idle(200); picture("blade-table")
        press("add a row"); idle(200); assertEquals(3, now().grid.rowCount)
        press("add a column"); idle(200); assertEquals(3, now().grid.columns)
        press("take this row away"); idle(200); press("take this column away"); idle(200)
        assertEquals(2 to 2, now().grid.columns to now().grid.rowCount)
        press("column: right"); idle(200); assertEquals(CellAlign.RIGHT, now().alignOf(page.caretTable()!!.second % 2)); press("column: as they suit"); idle(200)
        assertNotNull("it stays where it was drawn", page.floatOf(t.id))
        val w = page.floatOf(t.id)!!.width; press("table narrower"); idle(200); assertTrue(page.floatOf(t.id)!!.width < w); press("table wider"); idle(200)
        val round = page.floatOf(t.id)!!.wrapText; press("text goes round the table"); idle(200); assertEquals(!round, page.floatOf(t.id)!!.wrapText)
        press("beside the text"); idle(300); assertNull(page.floatOf(t.id)); press("beside the text"); idle(300); assertNotNull(page.floatOf(t.id))
        // a line that was missing: drawn on it, and put in
        press("add a missing line"); idle(300)
        val q = page.tableRect(t.id)!!; val y = q.top + q.height() * 0.25f
        ink(*(0..12).map { onPage(q.left + q.width() * it / 12f, y) }.toTypedArray()); idle(200); picture("blade-adding")
        press("put the lines in the table"); idle(400)
        assertEquals(3, now().grid.rowCount)
        penAway(); tap(cell(0, 0)); idle(700); tapCursor(); press("table"); idle(200); press("turn the table back into a drawing"); idle(300)
        assertTrue(page.document.tables.isEmpty()); assertTrue(figures.isNotEmpty())
    }

    @Test fun linesDrawnSlowlyInAnyOrderStillMakeOneTable() {
        press("draw"); val at = lines(120f, 200f)
        fun slow(vararg p: Pair<Float, Float>) { ink(*p); idle(2500) }
        for (i in 0..2) slow(*(0..10).map { at(it * 36f, i * 60f) }.toTypedArray())
        for (i in 0..2) slow(*(0..10).map { at(i * 180f, it * 12f) }.toTypedArray())
        val r = page.candidateRect(page.tableCands.single()); val (x, y) = onPage(r.left, r.top); val (x0, y0) = at(0f, 0f)
        assertEquals("where it was drawn", x0, x, 4 * d); assertEquals(y0, y, 4 * d); assertEquals(1, figures.size)
        press("undo"); idle(300); assertEquals("one line at a time", 6, 1 + figures.sumOf { it.strokes.size })
    }

    @Test fun linesCanBeLeftAsTheyAre() {
        drawTable(); val r = page.candidateRect(page.tableCands[0])
        press("insert"); idle(200); press("table"); idle(200); press("make a table of the lines on the page"); idle(300)
        press("leave the lines as they are"); idle(300); assertNull(page.tableEdit); assertTrue(page.document.tables.isEmpty())
        assertTrue(r.width() > 0)
    }

    // ---------------------------------------------------------------- controls

    @Test fun aControlIsPlacedNamedSetMovedAndDeleted() {
        press("insert"); idle(200); press("control"); idle(200); picture("insert-control")
        press("new slider"); idle(400)
        val id = page.document.controls.single().id; fun it() = page.control(id)!!
        assertEquals(id, page.selectedControl); picture("blade-control")
        press("name"); idle(200); type("control's name", "tempo"); assertEquals("tempo", it().title())
        press("kind"); idle(200); type("control's range", "0 to 100"); assertEquals("0 to 100", page.controlRange(id)); picture("blade-control-kind")
        press("kind: readout"); assertEquals(ControlKind.READOUT, it().kind); press("kind: slider")
        press("sets"); idle(200); type("find a setting", "letter size", done = false); picture("blade-control-sets"); press("sets the setting: letter-size"); idle(200)
        assertEquals(Binding.Setting("letter-size"), it().bind)
        press("sets a new value"); idle(200); assertTrue(it().bind is Binding.PageValue)
        press("layer"); idle(200); press("to layer: Text"); idle(200); assertEquals(0, page.document.layerOfControl(it()))
        // dragged, and stretched by its handle
        val r0 = android.graphics.RectF(page.controlRect(id)!!); val (cx, cy) = onPage(r0.centerX(), r0.centerY())
        finger().down(cx to cy).to(cx + 90 * d to cy + 60 * d).up(); idle(300)
        val r1 = android.graphics.RectF(page.controlRect(id)!!); assertEquals(r0.left + 90 * d, r1.left, 3f); assertEquals(r0.top + 60 * d, r1.top, 3f)
        val (hx, hy) = onPage(r1.right + 8 * d, r1.centerY()); finger().down(hx to hy).to(hx + 50 * d to hy).up(); idle(300)
        assertEquals(r1.width() + 50 * d, page.controlRect(id)!!.width(), 3f)
        press("close"); idle(300); assertNull(page.selectedControl)
        // used where it stands; held, it is worked on again
        val r = page.controlRect(id)!!; val name = (it().bind as Binding.PageValue).name
        val slid = onPage(r.left + r.width() * 0.8f, r.top + 35 * d)
        tap(slid); idle(200); assertNotNull(page.document.meta.values[name])
        finger().down(slid).also { idle(700) }.up(); idle(300); assertEquals(id, page.selectedControl)
        press("delete the control"); idle(200); assertTrue(page.document.controls.isEmpty())
    }

    @Test fun checkBoxesAreMadeTickedAndTakenOff() {
        given("alpha beta"); select("alpha")
        pull("insert", 4); wait("the box") { page.document.todos().size == 1 }; idle(300); picture("insert-check")
        assertFalse(page.document.todos()[0].checked)
        press("write"); screen.get().onBackPressedDispatcher.onBackPressed(); idle(300)
        fun box() = page.shownWords.first { it.key == page.document.todos()[0].box.group.key }.box.let { onPage(it.centerX(), it.centerY()) }
        tap(box()); idle(300); assertTrue(page.document.todos()[0].checked); picture("insert-checked")
        tap(box()); idle(300); assertFalse(page.document.todos()[0].checked)
        select("alpha"); press("text"); idle(200); press("list"); idle(200); pressIn("check box items"); idle(300)
        assertTrue(page.document.todos().isEmpty()); assertEquals(2, words.size)
        press("text"); idle(300)
    }

    @Test fun wordsCopiedInAnotherAppArePasted() {
        given("alpha")
        page.activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("words", "from outside"))
        page.caretAtEnd(); idle(300); assertTrue(page.activity.dispatchKeyEvent(android.view.KeyEvent(0L, 0L, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_V, 0, android.view.KeyEvent.META_CTRL_ON)))
        wait("the words") { words.size == 3 }; assertEquals("outside", words.last().text?.text)
    }

    @Test fun aWordIsRebuiltFromYourLetters() {
        given("alpha beta"); select("alpha"); press("word"); idle(300)
        // with no letters collected it says which are missing, and nothing changes
        press("rebuild it from your letters"); idle(500); assertEquals("alpha", words[0].text?.text); assertNull(words[0].repaired)
        press("repair its letters"); idle(500); assertEquals(2, words.size)
    }

    // ---------------------------------------------------------------- write large

    @Test fun aFewWordsWrittenLarge() {
        given("alpha beta")
        pull("insert", 5); idle(400); picture("write-large")
        val pad = key("write here with the pen")
        fun stroke(x: Float) = ink(*(0..8).map { val (a, b) = at(pad, 0f, 0f); a + (x + it * 3f) * d to b + pad.height / 2 + (if (it % 2 == 0) 20f else -20f) * d }.toTypedArray())
        stroke(60f); stroke(95f); stroke(200f); picture("write-large-written")
        press("take the last stroke back"); press("put it in the page"); wait("the word") { words.size >= 3 }; idle(300)
        assertEquals(3, words.size)
        val w = page.shownWords.first { it.key == words.last().group.key }.box
        assertTrue("in the page's own size: ${w.height()} by a letter of ${page.letterPx}", w.height() < 3 * page.letterPx)
        stroke(60f); press("clear what is written"); press("done writing large"); idle(300)
        assertEquals(3, words.size); assertNull(find("write here with the pen")); picture("write-large-in")
    }

    @Test @Config(qualifiers = SIDEWAYS, fontScale = 1.5f) fun sidewaysLargeAtNight() {
        page.setNight(true); given("alpha beta"); select("alpha"); press("link"); idle(400); picture("sideways-link")
        screen.get().onBackPressedDispatcher.onBackPressed(); idle(200)
        press("insert"); idle(200); press("control"); idle(200); picture("sideways-insert"); press("new choice"); idle(400); picture("sideways-control")
        press("close"); pull("insert", 5); idle(300); picture("sideways-large")
    }
}
