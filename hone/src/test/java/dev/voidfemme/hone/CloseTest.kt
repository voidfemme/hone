package dev.voidfemme.hone

import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Everything that comes out over the page has a cross in its far upper corner, and the cross puts it away and does nothing else. */
open class CloseTest : Drawers() {
    private fun said() = words.joinToString(" ") { it.text?.text ?: "?" }
    private fun choose(w: String) { val f = finger().down(onWord(w)); idle(600); f.up(); idle(400) }
    /** The cross of the panel out now is in reach, and in the corner of [holder]. */
    private fun cross(name: String, holder: View) {
        val k = views(holder).single { it is CloseKey && it.width > 0 }; assertEquals(name, k.contentDescription)
        val (r, t) = at(k, 1f, 0f); val (hr, ht) = at(holder, 1f, 0f)
        assertTrue("$name: $r of $hr, $t of $ht", hr - r < 20 * d && t - ht < 20 * d); assertTrue(k.width >= 48 * d && k.height >= 48 * d)
        press(name); idle(400)
    }
    private fun panel(): View = (views().filterIsInstance<Blade>().single() as ViewGroup).getChildAt(0)
    private fun low(c: Class<out Low>): View = (views().first { c.isInstance(it) } as ViewGroup).getChildAt(0)

    @Test fun everyDrawer() {
        for (n in listOf("tools", "text", "insert", "page", "map", "hand", "settings")) {
            press(n); idle(500); assertNotNull(drawer?.shows); if (n == "settings" || n == "map") picture("close-$n"); cross("close", drawer!!); assertNull(n, views().filterIsInstance<Drawer>().firstOrNull()?.shows)
        }
    }

    @Test fun everyCard() {
        press("settings"); idle(300); press("machine"); idle(300); pressIn("try the recogniser on a drawing"); idle(400); picture("close-try"); cross("done trying", low(TryCard::class.java)); assertNull(find("try: shapes"))
        press("page"); idle(300); press("find"); idle(400); picture("close-find"); cross("done finding", low(FindBar::class.java)); assertNull(find("find on this page"))
        press("hand"); idle(300); press("practice"); idle(300); pressIn("practice words"); idle(400); picture("close-practice"); cross("done practising", low(PracticeCard::class.java)); assertNull(find("write here with the pen"))
        press("hand"); idle(300); press("practice"); idle(300); pressIn("open the graphs"); idle(400); cross("done with the graphs", low(AnalysisCard::class.java)); assertNull(find("clear the graphs"))
        pull("insert", 5); idle(400); picture("close-large"); cross("close, and leave this out", low(WriteLarge::class.java)); assertNull(find("write here with the pen")); assertEquals(0, words.size)
    }

    @Test fun theBlade() {
        given("alpha beta gamma"); choose("beta"); cross("close", panel()); assertTrue(page.selection.isEmpty()); assertNull(find("copy")); assertEquals("alpha beta gamma", said())
        choose("beta"); pressIn("word"); idle(300); tap(at(key("what it says"))); idle(300); picture("close-word"); cross("close", panel()); assertNull(find("what it says")); assertFalse(page.activity.window.decorView.findFocus() is android.widget.EditText); assertEquals("alpha beta gamma", said())
        choose("beta"); pressIn("word"); idle(300); pressIn("write it again by hand"); idle(300); assertNotNull(page.rewriting); cross("close", panel()); assertNull(page.rewriting); assertEquals("alpha beta gamma", said())
        val b = page.shownWords.first().box; tap(onPage(b.right + 4, b.centerY())); idle(1200); if (find("return") == null) tapCursor(); cross("close", panel()); assertNull(find("return")); assertNotNull("the cursor stays", page.cursor)
    }
}

@Config(qualifiers = OnScreen.SIDEWAYS)
class CloseSidewaysTest : CloseTest()
