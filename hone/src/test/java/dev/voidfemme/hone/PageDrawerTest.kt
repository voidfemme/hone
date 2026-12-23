package dev.voidfemme.hone

import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import dev.voidfemme.hone.core.frameOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** **page**: finding, headings, title and tags, history, paper, and copies to take elsewhere. */
class PageDrawerTest : Drawers() {
    private fun put(name: String, text: String, done: Boolean = true) {
        val f = reach(name) as EditText; f.requestFocus(); f.setText(text); idle(200)
        if (done) { f.onEditorAction(EditorInfo.IME_ACTION_DONE); idle(200) }
    }
    private fun said() = page.document.words.map { it.text?.text }
    private fun open(part: String) { if (find("headings") == null) { press("page"); idle(300) }; press(part); idle(300) }

    @Test fun findsStepsAndReplaces() {
        given("red blue Red green red")
        pull("page", 0); idle(400)
        put("find on this page", "red", done = false)
        assertEquals(3, page.found); assertEquals(0, page.foundAt); picture("page-find")
        press("next match"); assertEquals(1, page.foundAt); press("previous match"); press("previous match"); assertEquals(2, page.foundAt)
        press("match capitals"); assertEquals(2, page.found); press("match capitals"); assertEquals(3, page.found)
        put("put in its place", "pink", done = false)
        press("replace this one"); wait("one replaced") { said().count { it.equals("pink", true) } == 1 }; idle(300); assertEquals(2, page.found)
        press("replace all of them"); wait("the rest") { said().count { it.equals("pink", true) } == 3 }; idle(300)
        assertEquals(0, page.found); picture("page-find-none")
        press("done finding"); idle(300); assertNull(find("find on this page"))
    }

    @Test fun replacesWithCopiedHandwriting() {
        given("red blue red"); finger().down(onWord("blue")).also { idle(500) }.up(); idle(200); press("copy"); idle(200)
        page.activity.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F, 0, KeyEvent.META_CTRL_ON)); idle(300)
        put("find on this page", "red", done = false); assertEquals(2, page.found)
        press("replace this one with the copied handwriting"); idle(300); assertEquals(listOf("blue", "blue", "red"), said())
        press("replace all with the copied handwriting"); idle(300); assertEquals(listOf("blue", "blue", "blue"), said())
        screen.get().onBackPressedDispatcher.onBackPressed(); idle(300); assertNull(find("find on this page"))
    }

    @Test fun goesToAHeading() {
        given("one"); repeat(40) { page.caretAtEnd(); page.paragraphBreak(); given("line$it") }
        page.heading(setOf(words[35].id), 1); page.heading(setOf(words[2].id), 2); idle(600)
        open("headings"); picture("page-headings")
        val far = views().mapNotNull { it.contentDescription?.toString() }.first { it.startsWith("go to heading: line34") }
        pressIn(far); idle(400); assertTrue("scrolled: ${page.scrolled}", page.scrolled > 500)
        assertTrue(onWord("line34").second in 0f..900f * d)
    }

    @Test fun titleTagsAndNotes() {
        given("alpha beta")
        open("title, tags"); picture("page-title")
        put("title", "Moss"); assertEquals("Moss", page.title())
        put("a new tag", "green, wet"); assertEquals(listOf("green", "wet"), page.tags().map { it.label })
        put("tag: wet", "damp"); assertEquals(listOf("green", "damp"), page.tags().map { it.label })
        pressIn("remove tag: green"); idle(200); assertEquals(listOf("damp"), page.tags().map { it.label }); picture("page-tags")
        val f = reach("notes about the page") as EditText; tap(at(f, 0.2f, 0.2f)); idle(300); assertTrue("ready to type in", f.isFocused)
        f.setText("first\nsecond"); idle(200); press("page"); idle(400)
        assertEquals("first\nsecond", page.document.meta.notes)
        open("title, tags")   // with the pen
        val pad = reach("write here with the pen"); idle(200)
        ink(*(0..8).map { val (a, b) = at(pad, 0f, 0f); a + (40 + it * 3f) * d to b + pad.height / 2 + (if (it % 2 == 0) 12f else -12f) * d }.toTypedArray()); picture("page-tag-written")
        pressIn("add the written tag"); idle(300); assertEquals(1, page.document.meta.head.size)
    }

    @Test fun asWrittenHistoryAndCare() {
        given("alpha beta")
        assertTrue(page.showClean); pull("page", 3); assertFalse(page.showClean); idle(400); pull("page", 3); assertTrue(page.showClean); idle(400)
        open("history"); press("keep a copy now"); wait("the copy") { views().any { it.contentDescription?.startsWith("open a copy from") == true } }; picture("page-history")
        press("page"); idle(300); given("gamma"); assertEquals(3, words.size)
        fun row(s: String) = views().mapNotNull { it.contentDescription?.toString() }.last { it.startsWith(s) }
        open("history"); wait("the list") { views().any { it.contentDescription?.startsWith("open a copy from") == true } }
        pressIn(row("put the page back to")); wait("the page as it was") { words.size == 2 }; idle(300)
        val id = page.document.id
        open("history"); wait("the list") { views().any { it.contentDescription?.startsWith("open a copy from") == true } }
        pressIn(row("open a copy from")); wait("the copy open") { page.document.id != id && words.isNotEmpty() }; idle(300)
        open("history"); pressIn("tidy stray marks"); pressIn("replay the writing"); idle(3000); assertEquals(android.view.View.VISIBLE, page.surface.visibility)
        open("history"); val k = reach("hold: as written")
        val t = finger().down(at(k)); idle(200); assertTrue(k.isPressed); t.up(); idle(200)
    }

    @Test fun onPaperAndMeasured() {
        given("alpha beta")
        open("paper"); picture("page-paper"); press("paper: A5"); idle(400)
        assertEquals("A5", page.document.meta.page?.size); picture("page-paper-a5")
        pressIn("sideways"); idle(300); assertTrue(page.document.meta.page!!.landscape); pressIn("upright"); idle(300)
        put("paper margin, typed", "10"); assertEquals(10.0, page.document.meta.page!!.marginMm, 0.01)
        put("letters on paper, typed", "3"); assertEquals(3.0, page.document.meta.page!!.letterMm, 0.01)
        put("paper's name", "Card", done = false); put("paper's size", "100 x 150 mm", done = false); pressIn("keep this paper size"); idle(300)
        press("paper: Card"); idle(300); assertEquals(100.0, page.document.meta.page!!.widthMm, 0.01)
        for ((n, k, v) in listOf(Triple("text width", "text-width", "40"), Triple("margins", "margins", "3"), Triple("line spacing", "line-spacing", "3.5"), Triple("paragraph gap", "paragraph-gap", "1"), Triple("first line indent", "first-line-indent", "2"))) {
            put("$n, typed", v); assertEquals(n, v.toDouble(), page.get(k)!!.toDouble(), 0.01) }
        for ((n, k) in listOf("ruled lines" to "ruled-lines", "grid" to "grid", "show the squares" to "grid-squares")) { val was = page.get(k); pressIn(n); idle(100); assertNotEquals(n, was, page.get(k)) }
        press("page"); idle(400); picture("page-on-paper")
        // the box of text the words are in
        finger().down(onWord("alpha")).also { idle(500) }.up(); idle(200); press("more"); idle(200); picture("page-box")
        val fr = { page.document.frameOf(words[0].id)!! }
        val w = fr().width; press("box narrower"); idle(200); assertTrue(fr().width < w); press("box wider"); idle(200); assertEquals(w, fr().width, 0.1)
        press("box from margin to margin"); idle(200); assertEquals(page.document.meta.page!!.contentWidthXh, fr().width, 0.1)
        press("select the whole box of text"); idle(200); assertEquals(2, page.selection.size)
        screen.get().onBackPressedDispatcher.onBackPressed(); idle(200)
        open("paper"); press("a page without end"); idle(300); assertNull(page.document.meta.page)
    }

    @Test fun copiesToTakeElsewhere() {
        given("alpha beta"); val app = shadowOf(page.activity)
        open("export"); picture("page-export"); press("share as plain text"); idle(300)
        val sent = app.nextStartedActivity.let { @Suppress("DEPRECATION") it.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!! }
        assertEquals("text/plain", sent.type); @Suppress("DEPRECATION") val uri = sent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertTrue(page.activity.contentResolver.openInputStream(uri)!!.bufferedReader().readText().contains("alpha beta"))
        open("export"); press("save as markdown"); idle(300)
        val asked = app.nextStartedActivityForResult; assertTrue(asked.intent.getStringExtra(Intent.EXTRA_TITLE)!!.endsWith(".md"))
        val out = ByteArrayOutputStream(); val to = Uri.parse("content://files/copy.md"); shadowOf(page.activity.contentResolver).registerOutputStream(to, out)
        app.receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().setData(to)); idle(200); assertTrue(out.toString().contains("alpha beta"))
        open("export"); press("share as svg"); idle(200); assertNotNull(app.nextStartedActivity)
        while (app.nextStartedActivityForResult != null) Unit
        open("export"); press("save as pdf"); idle(200); assertNull("not on paper: it says so", app.nextStartedActivityForResult)
        open("paper"); press("paper: A4"); idle(300); open("export"); press("save as pdf"); idle(200)
        assertEquals("application/pdf", app.nextStartedActivityForResult.intent.type)
    }

    @Test @Config(qualifiers = SIDEWAYS, fontScale = 1.5f) fun sidewaysLargeAtNight() {
        page.setNight(true); given("alpha beta alpha")
        for (x in listOf("headings", "title, tags", "history", "paper", "export")) { open(x); picture("sideways-page-${x.substringBefore(',')}") }
        press("page"); idle(300); pull("page", 0); idle(300); put("find on this page", "alpha", done = false); picture("sideways-page-find")
    }
}
