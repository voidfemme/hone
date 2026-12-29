package dev.voidfemme.hone

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.Lists
import dev.voidfemme.hone.core.headings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** **text**, the blade for words and for the cursor, and typing. */
class TextTest : Drawers() {
    private fun style(w: String) = words.first { it.text?.text == w }.style
    private fun said() = words.joinToString(" ") { it.text?.text ?: "?" }
    private fun lines() = page.document.paragraphs.map { p -> p.items.filterIsInstance<DocWord>().joinToString(" ") { it.text?.text ?: "?" } }
    /** Held on [a] and dragged to [b]. */
    private fun choose(a: String, b: String = a) { val f = finger().down(onWord(a)); idle(600); if (b != a) f.to(onWord(b)); f.up(); idle(400) }
    /** The cursor put after [w] by a finger. */
    private fun cursor(w: String) { val b = page.shownWords.first { it.info?.text == w }.box; tap(onPage(b.right + 4, b.centerY())); idle(1200); if (find("return") == null) tapCursor() }
    /** A key of the blade, brought into view along it as a finger would. */
    private fun blade(name: String) { pressIn(name); idle(300) }

    @Test fun marksOnWhatIsSelected() {
        given("alpha beta gamma"); choose("beta")
        for ((row, on) in listOf<Pair<Int, () -> Boolean>>(0 to { style("beta").bold }, 1 to { style("beta").italic }, 2 to { style("beta").underline })) { pull("text", row); assertTrue(on()) }
        assertFalse(style("alpha").bold); assertTrue("still selected", page.selection.isNotEmpty())
        press("bold"); idle(300); assertFalse(style("beta").bold)
        press("text"); idle(300); pressIn("ink: red"); assertNotNull(style("beta").ink); assertTrue(key("ink: red").isSelected)
        pressIn("mark: yellow"); assertNotNull(style("beta").highlight)
        pressIn("strike through"); assertTrue(style("beta").strike)
        picture("text-drawer")
        pressIn("clear all formatting"); assertTrue(style("beta").let { !it.strike && it.ink == null && it.highlight == null && !it.italic })
    }

    @Test fun aPullGoesToItsPart() {
        given("alpha beta"); pull("text", 6); idle(200)
        val top = at(key("bulleted list"), 0f, 0f).second; assertTrue("list is in view", top > 0 && top < 1333 * d)
        assertTrue(key("list").isSelected)
    }

    @Test fun headingsListsQuotesAndIndent() {
        given("Title here"); page.caretAtEnd(); page.paragraphBreak(); given("first thing"); idle(300)
        choose("Title"); press("text"); idle(300)
        for ((n, w) in listOf("large", "middle", "small").withIndex()) { pressIn("heading: $w"); assertEquals(n + 1, page.document.headings().first().level); assertTrue(key("heading: $w").isSelected) }
        pressIn("plain text"); assertEquals(0, page.document.headings().size)
        press("text"); idle(300); page.selection = emptySet(); idle(300); choose("first"); press("text"); idle(300)
        fun kind() = Lists.markerOf(page.document.paragraphs[1])?.second?.kind
        pressIn("bulleted list"); wait("the bullet") { kind() == Lists.Kind.BULLET }
        pressIn("numbered list"); wait("the number") { kind() == Lists.Kind.NUMBER }
        picture("text-list")
        pressIn("quote"); assertTrue(style("first").quote)
        pressIn("indent more"); assertEquals(1, page.document.paragraphs[1].indent); pressIn("indent less"); assertEquals(0, page.document.paragraphs[1].indent)
        pressIn("number the next item"); assertEquals("off", page.get("auto-number"))
    }

    @Test fun returnInAListWritesTheNextNumber() {
        given("first thing"); choose("first"); press("text"); idle(300); pressIn("numbered list")
        wait("the number") { words.size == 3 }; press("text"); idle(300); page.selection = emptySet(); cursor("thing")
        blade("return"); wait("the next number") { page.document.paragraphs.size == 2 }
        assertEquals(2, Lists.markerOf(page.document.paragraphs[1])!!.second.value)
    }

    @Test fun theBladeForWords() {
        given("alpha beta gamma delta"); choose("beta", "gamma")
        assertNotNull(find("copy")); picture("blade-words")
        val b = page.shownWords.first { it.info?.text == "beta" }.box
        assertTrue("it doesn't cover them", at(key("copy"), 0f, 0f).second > onPage(0f, b.bottom).second)
        blade("bold"); assertTrue(style("gamma").bold)
        blade("ink"); picture("blade-ink"); blade("ink: blue"); assertNotNull(style("beta").ink)
        blade("ink"); assertNull("the part closes", find("ink: blue"))
        blade("copy"); blade("delete the selection"); assertEquals("alpha delta", said()); assertNull("and it goes", find("copy"))
        cursor("alpha"); blade("paste"); assertEquals("alpha beta gamma delta", said())
        choose("delta"); blade("cut"); assertEquals("alpha beta gamma", said())
        cursor("gamma"); blade("select all"); assertEquals(3, page.selection.size)
    }

    @Test fun whatAWordSays() {
        given("alpha beta gamma"); choose("beta"); blade("word"); picture("blade-word")
        val f = key("what it says") as FieldRow; assertEquals("beta", f.text.toString())
        tap(at(f)); f.setText("better still"); f.onEditorAction(EditorInfo.IME_ACTION_DONE); wait("the change") { said() == "alpha better still gamma" }
        idle(500); choose("better", "still"); blade("word"); blade("join into one word"); assertEquals(3, words.size)
        page.undoLast(); idle(300); choose("alpha"); blade("word"); wait("the list") { find("add to the word list") != null }
        blade("add to the word list"); wait("it in") { find("take out of the word list") != null }
        blade("take out of the word list"); wait("it out") { find("add to the word list") != null }
        blade("set in: serif"); wait("the serif") { words[0].main[0].tags[dev.voidfemme.hone.core.Tags.FONT] == "serif" }
    }

    /** Backspace held until nothing is left, and past that (voidfemme, 12/29). */
    @Test fun backspaceInAnEmptyFieldLeavesThePageAlone() {
        fun down(code: Int, meta: Int = 0) { for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) page.activity.dispatchKeyEvent(KeyEvent(0, 0, a, code, 0, meta)); idle(32) }
        given("alpha beta gamma"); choose("beta"); blade("word"); val f = key("what it says") as FieldRow; tap(at(f)); idle(300); assertTrue(f.isFocused); f.setSelection(f.text.length)
        repeat(9) { down(KeyEvent.KEYCODE_DEL) }; down(KeyEvent.KEYCODE_FORWARD_DEL); assertEquals("", f.text.toString()); down(KeyEvent.KEYCODE_X, KeyEvent.META_CTRL_ON); f.setText("")
        assertEquals("alpha beta gamma", said()); assertEquals(1, page.selection.size); assertTrue("still open", find("what it says") === f && f.isFocused); picture("blade-word-empty")
        // and by the keyboard on the screen, which sends the key itself when there is nothing before the cursor
        val c = f.onCreateInputConnection(EditorInfo())!!; repeat(3) { c.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)); c.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL)) }; idle(200)
        assertEquals("alpha beta gamma", said()); assertTrue(f.isFocused)
        f.setText("better"); f.onEditorAction(EditorInfo.IME_ACTION_DONE); wait("the change") { said() == "alpha better gamma" }
        // with no field, the key deletes what is selected, as before
        idle(300); page.selection = emptySet(); idle(300); choose("gamma"); down(KeyEvent.KEYCODE_DEL); assertEquals("alpha better", said())
    }

    @Test fun writtenAgainByHand() {
        given("alpha beta gamma"); choose("beta"); val id = words[1].id
        blade("word"); blade("write it again by hand"); assertNotNull(page.rewriting); picture("blade-rewrite")
        blade("leave it as it was"); assertEquals("alpha beta gamma", said())
        choose("beta"); blade("word"); blade("write it again by hand")
        ink(*(0..40).map { onPage(260f + it * 4f, 500f + if (it % 2 == 0) 0f else 26f) }.toTypedArray()); penAway()
        blade("done writing it again"); assertNull(page.rewriting)
        assertEquals(3, words.size); assertNotEquals(id, words[1].id); assertEquals("alpha", words[0].text?.text); assertEquals("gamma", words[2].text?.text)
    }

    @Test fun moreForWords() {
        given("alpha beta gamma"); choose("beta"); blade("more"); picture("blade-more")
        val h = page.shownWords[1].box.height()
        blade("make it larger"); assertTrue(page.shownWords[1].box.height() > h); blade("make it smaller")
        blade("start a new paragraph here"); assertEquals(listOf("alpha", "beta gamma"), lines())
        blade("join to the paragraph above"); assertEquals(listOf("alpha beta gamma"), lines())
        blade("wrap in ( )"); wait("the brackets") { words[1].text?.text == "(beta)" }
        if (page.selection.isEmpty()) { choose("(beta)"); blade("more") }
        blade("take the brackets off"); wait("them gone") { words[1].text?.text == "beta" }
    }

    @Test fun theBladeForTheCursor() {
        fun next(s: String) { page.caretAtEnd(); page.paragraphBreak(); given(s) }
        given("top"); next("more"); next("and"); next("alpha beta gamma"); next("delta"); cursor("beta")
        picture("blade-cursor")
        val c = page.cursor!!; assertTrue("over the line", at(key("return"), 0f, 1f).second <= onPage(0f, c.top).second)
        blade("cursor left"); assertTrue(page.cursor!!.left < c.left); blade("cursor right"); assertEquals(c.left, page.cursor!!.left, 1f)
        blade("return"); assertEquals(listOf("top", "more", "and", "alpha beta", "gamma", "delta"), lines())
        blade("lines"); picture("blade-lines"); blade("add an empty line above"); assertEquals(1, page.document.paragraphs[4].blank)
        blade("take away the empty line above"); assertEquals(0, page.document.paragraphs[4].blank)
        blade("add an empty line below"); assertEquals(1, page.document.paragraphs[5].blank); blade("take away the empty line below"); assertEquals(0, page.document.paragraphs[5].blank)
        // it goes when the writing goes on
        ink(*(0..10).map { onPage(300f + it * 10f, 700f) }.toTypedArray()); idle(400); assertNull(find("return"))
    }

    @Test fun deletesAndHoldingThem() {
        given("one two three four five"); cursor("two")
        page.typeFont = "sans"
        blade("delete ahead of the cursor"); assertNotEquals("one two three four five", said())
        val n = said().length
        val f = finger().down(at(key("delete behind the cursor"))); idle(1100); f.up(); idle(200)
        assertTrue("held, it goes on", said().length < n - 3)
    }

    @Test fun typing() {
        given("alpha"); cursor("alpha"); blade("type with the keyboard")
        val t = views().filterIsInstance<Typist>().singleOrNull() ?: throw AssertionError("nothing to type into")
        assertTrue(t.isFocused); val c = t.onCreateInputConnection(EditorInfo())
        c.commitText(" ", 1); c.setComposingText("brav", 1); c.setComposingText("brave", 1); c.commitText("bravo", 1); c.commitText("\n", 1); c.commitText("Next", 1); idle(300)
        assertEquals(listOf("alpha bravo", "Next"), lines())
        c.deleteSurroundingText(2, 0); idle(200); assertEquals("alpha bravo Ne", said())
        // a real keyboard
        fun k(code: Int, ch: Int = 0, meta: Int = 0) { screen.get().onKeyDown(code, object : KeyEvent(0, 0, ACTION_DOWN, code, 0, meta) { override fun getUnicodeChar() = ch }); idle(50) }
        k(KeyEvent.KEYCODE_W, 'w'.code); assertEquals("alpha bravo New", said())
        k(KeyEvent.KEYCODE_DEL); k(KeyEvent.KEYCODE_ENTER); k(KeyEvent.KEYCODE_X, 'x'.code); assertEquals(listOf("alpha bravo", "Ne", "x"), lines())
        k(KeyEvent.KEYCODE_DPAD_UP); assertTrue(page.cursor!!.centerY() < page.shownWords.last().box.top)
        k(KeyEvent.KEYCODE_A, 0, KeyEvent.META_CTRL_ON); assertEquals(4, page.selection.size)
        k(KeyEvent.KEYCODE_B, 0, KeyEvent.META_CTRL_ON); assertTrue(words.all { it.style.bold })
        k(KeyEvent.KEYCODE_DEL); assertEquals(0, words.size)
    }

    @Test fun theCursorStaysAboveTheKeyboard() {
        given((1..90).joinToString(" ") { "word$it" }); page.scrollTo(page.height); idle(400)
        val shell = page.surface.parent as Shell
        page.caretAtEnd(); idle(300); val t = views().filterIsInstance<Typist>().single(); t.begin()
        shell.keyboard = (500 * d).toInt(); idle(200)
        t.type(' '); t.type('x'); idle(300)
        assertTrue(page.cursor!!.bottom <= page.viewHeight - 460 * d)
        picture("typing")
    }

    @Test fun howTypedWordsAreSet() {
        press("text"); idle(300); pressIn("typed words: mono"); assertEquals("mono", page.typeFont); assertTrue(key("typed words: mono").isSelected)
        pressIn("vary the letters"); assertEquals("off", page.get("vary-typed-letters")); typeInto("weight, typed", "1.5"); assertEquals("1.5", page.get("type-weight"))
        given("alpha"); assertEquals("mono", words[0].main[0].tags[dev.voidfemme.hone.core.Tags.FONT])
    }

    @Test @Config(qualifiers = SIDEWAYS, fontScale = 1.5f) fun largeTextLeftHandAtNight() {
        given("alpha beta gamma"); page.set("left-handed", "on"); page.setNight(true); idle(300); choose("beta"); picture("blade-large"); blade("more"); picture("blade-large-more")
        blade("make it larger")
    }
}
