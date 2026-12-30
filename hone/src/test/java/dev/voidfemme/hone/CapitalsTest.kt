package dev.voidfemme.hone

import dev.voidfemme.hone.core.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Typing in your own hand, with capitals you have hardly written. */
class CapitalsTest : Drawers() {
    /** Letters collected before: narrow a and n, a wide A twice and a wide N three times. */
    override fun before(prefs: Prefs) {
        fun row(c: String, w: Double) = "$c\tCURSIVE\t1\tdoc-000001\t" + (0..12).joinToString(";") { "${w * it / 12},${-kotlin.math.sin(it * Math.PI / 12)}" }
        val rows = List(4) { row("a", 0.6) } + List(4) { row("n", 0.6) } + List(2) { row("A", 3.0) } + List(3) { row("N", 3.0) }
        File(RuntimeEnvironment.getApplication().filesDir, "library.tsv").writeText(rows.joinToString("\n", "# char\n", "\n"))
    }

    @Test fun aCapitalYouHaveHardlyWrittenIsDrawnInLowercase() {
        press("text"); idle(300); pressIn("typed words: in my hand"); pressIn("vary the letters"); press("text"); idle(300)
        given("aaa Aaa nnn Nnn"); picture("typed-capitals")
        fun wide(w: String) = words.first { it.text?.text == w }.group.box.let { it.maxX - it.minX }
        assertTrue("in your hand", words.all { w -> w.main.none { Tags.FONT in it.tags } })
        assertEquals("too few: its lowercase", wide("aaa"), wide("Aaa"), 0.5)
        assertTrue("enough: itself", wide("Nnn") > wide("nnn") * 1.5)
    }
}
