package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LookTest {

    @Test fun hexColoursReadAlphaLast() {
        assertEquals(0xff112233.toInt(), HexColor.parse("#112233"))
        assertEquals(0x80112233.toInt(), HexColor.parse("#11223380"))
        assertEquals(0xffaabbcc.toInt(), HexColor.parse("abc"))
        assertEquals(0x88aabbcc.toInt(), HexColor.parse("#abc8"))
        assertEquals(0x00000000, HexColor.parse("#00000000"))
        assertNull(HexColor.parse("#12345"))
        assertNull(HexColor.parse("#zzzzzz"))
        assertNull(HexColor.parse(""))
        for (s in listOf("#112233", "#11223380", "#ffffff", "#00000000")) assertEquals(s, HexColor.format(HexColor.parse(s)!!))
    }

    @Test fun hslRoundTrips() {
        for (hex in listOf("#b08a4a", "#5b7bd6", "#9a6bd8", "#808080", "#000000", "#ffffff", "#ff0000", "#00ff7f")) {
            val c = HexColor.parse(hex)!!
            val (h, s, l) = HexColor.toHsl(c)
            val back = HexColor.fromHsl(h, s, l)
            for (shift in listOf(0, 8, 16)) assertTrue("$hex -> ${HexColor.format(back)}", abs(((c shr shift) and 0xff) - ((back shr shift) and 0xff)) <= 1)
        }
    }

    @Test fun paperTileWrapsSeamlessly() {
        val n = 128
        val t = Paper.tile(n, grain = 1.0, fibers = 0.0)
        fun v(x: Int, y: Int): Double { val p = t[y * n + x]; val a = (p ushr 24) / 255.0; return if (p and 0xffffff != 0) a else -a }
        // the jump across the seam should look like any other step between neighbours
        var inside = 0.0; var seam = 0.0
        for (y in 0 until n) { inside += abs(v(n / 2, y) - v(n / 2 - 1, y)); seam += abs(v(0, y) - v(n - 1, y)) }
        assertTrue("seam $seam vs inside $inside", seam < inside * 1.6)
        // light and dark specks, faint overall
        assertTrue(t.any { it and 0xffffff == 0xffffff && it ushr 24 > 10 })
        assertTrue(t.any { it and 0xffffff == 0 && it ushr 24 > 10 })
        assertTrue(t.map { it ushr 24 }.average() < 60)
        assertEquals(t.toList(), Paper.tile(n, grain = 1.0, fibers = 0.0).toList())
    }
}

class ConfTest {
    @Test fun readsKeyValueLinesWithComments() {
        val text = """
            # my theme
            page   = #f7f3ea
            Ink    = #1d1b22cc     # alpha last
            paper=0.6
            ; old style comment
            nonsense line
            empty =
        """.trimIndent()
        val c = Conf.parse(text)
        assertEquals("#f7f3ea", c["page"])
        assertEquals("#1d1b22cc", c["ink"])
        assertEquals("0.6", c["paper"])
        assertEquals("", c["empty"])
        assertEquals(4, c.size)
        val back = Conf.parse(Conf.format(c.toList(), listOf("header")))
        assertEquals(c, back)
    }
}
