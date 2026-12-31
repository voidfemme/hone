package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Which handwriting may keep its ink when a wiki says it says something else. */
class MendingTest {
    private fun ink(x0: Float, y0: Float, x1: Float, y1: Float) = InkStroke(listOf(InkPoint(x0, y0, 1f, 0f, 0f, 0), InkPoint(x1, y1, 1f, 0f, 0f, 9)), 0, 4f)
    private val body = ink(0f, 60f, 100f, 100f)
    private fun word(text: String?, sure: Boolean, vararg more: InkStroke) = DocWord(Doc.newId(), listOf(body) + more, emptyList(), LineMetrics(Line(0.0, 100.0), 40.0, 0.0, true), text?.let { WordText(it, null, 1.0, confirmed = sure) })
    private fun mend(w: DocWord, t: String) = Mending.mend(w, t) { _, _, _, _ -> listOf(ink(0f, -2f, 3f, 0f)) }

    @Test fun misreadWordsKeepAllOfIt() {
        for (w in listOf(word(null, false), word("hause", false))) { val m = mend(w, "house")!!; assertSame(body, m.main.single()); assertEquals("house", m.text!!.text); assertEquals(true, m.text!!.confirmed) }
        assertNull("another word", mend(word("garden", false), "house"))
        assertNull("you said it was that", mend(word("hause", true), "house"))
    }
    @Test fun anEndIsAddedOrTakenOff() {
        val m = mend(word("house", true), "house,")!!; assertEquals(2, m.main.size); assertSame(body, m.main[0])
        val e = m.main[1].extent; assertEquals("just after it, on the line", listOf(104.8f, 100f), listOf(e[0], e[3]))
        val dot = ink(108f, 97f, 111f, 100f)
        assertEquals(listOf(body), mend(word("house.", true, dot), "house")!!.main)
        assertEquals("one for the other", 2, mend(word("house.", true, dot), "house!")!!.main.size)
        assertNull("the dot isn't on its own", mend(word("house.", true), "house"))
        assertNull("that is no dot", mend(word("house.", true, ink(108f, 20f, 111f, 60f)), "house"))
    }
    @Test fun palettesOfTheSameNameAreReplaced() {
        val a = Palettes.parse("= a\n#ff0000\n= b\n#00ff00", 1); val c = a.with(Palettes.parse("= b\n#0000ff sea\n= c\n#ffffff"))
        assertEquals("= a\n#ff0000\n= b\n#0000ff sea\n= c\n#ffffff", c.format().lowercase()); assertEquals("the one in use stays", 1, c.now)
    }
}
