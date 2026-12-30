package dev.voidfemme.hone

import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An emoji of your own: drawn, said to be one, kept when asked, and read from then on. */
class EmojiPageTest : Drawers() {
    /** An arrow pointing down, drawn with the pen in one stroke, its top at ([x], [y]) dp on the page. */
    private fun arrow(x: Float, y: Float, long: Float = 46f) {
        fun p(dx: Float, dy: Float) = onPage((x + dx) * d, (y + dy) * d)
        val turns = listOf(0f to 0f, 1f to long / 2, 0f to long, -9f to long - 13f, 0f to long, 10f to long - 12f)
        val at = ArrayList<Pair<Float, Float>>()
        for (i in 0 until turns.lastIndex) for (k in 0 until 8) { val (ax, ay) = turns[i]; val (bx, by) = turns[i + 1]; at.add(p(ax + (bx - ax) * k / 8, ay + (by - ay) * k / 8)) }
        at.add(turns.last().let { (ax, ay) -> p(ax, ay) })
        ink(*at.toTypedArray())
    }
    private fun select(i: Int) {
        penAway()
        val at = page.shownWords[i].box
        finger().down(onPage(at.centerX(), at.centerY())).also { idle(600) }.up(); idle(400)
    }
    private fun kept(t: String): Int { var n = -1; page.library.run({ page.library.emojiKept(t) }) { n = it.getOrNull() ?: -2 }; wait("the count") { n >= -1 && n != -1 }; return n }

    @Test fun drawnNamedKeptAndReadAgain() {
        arrow(200f, 300f); wait("the arrow to go in") { words.size == 1 }; idle(2500)
        select(0); press("word"); idle(200)
        assertNull("not an emoji until you say so", find("keep this drawing as ⬇️"))
        (key("what it says") as EditText).let { it.requestFocus(); it.setText("⬇️"); it.onEditorAction(EditorInfo.IME_ACTION_DONE) }
        wait("the text") { words[0].text?.text == "⬇️" }; idle(400)
        assertEquals("saying what it is keeps nothing by itself", 0, kept("⬇️"))

        select(0); press("word"); wait("the key") { find("keep this drawing as ⬇️") != null }; picture("emoji-keep")
        press("keep this drawing as ⬇️"); wait("it to be kept") { kept("⬇️") == 1 }; idle(300)

        // the next one is read without a word from you
        page.selection = emptySet(); idle(400)
        val c = page.shownWords.last().box
        arrow(c.right / d + 60f, c.top / d, 40f); wait("the second arrow") { words.size == 2 }
        wait("it to be read") { words.firstOrNull { it.text?.text == "⬇️" && it.text?.confirmed != true } != null }
        assertTrue(words.all { it.text?.text == "⬇️" }); picture("emoji-read")
        assertEquals("reading keeps nothing either", 1, kept("⬇️"))

        // the same drawing a second time is refused, not kept twice
        select(0); press("word"); wait("the key") { find("keep this drawing as ⬇️") != null }
        press("keep this drawing as ⬇️"); idle(1500); assertEquals(1, kept("⬇️"))

        // and it is among your words, to look at or remove
        page.selection = emptySet(); idle(300); press("hand"); press("words"); wait("it in the list") { views().any { v -> v.isShown && ((v as? android.widget.TextView)?.text?.contains("⬇️") == true || v.contentDescription?.contains("⬇️") == true) } }; picture("emoji-in-words")
    }
}
