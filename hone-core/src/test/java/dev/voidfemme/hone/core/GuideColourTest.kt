package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class GuideColourTest {
    private val cream = 0xfff3ead6.toInt(); private val night = 0xff1c1a17.toInt()
    private val grounds = (0..255 step 15).flatMap { r -> (0..255 step 51).flatMap { g -> (0..255 step 51).map { b -> (0xff shl 24) or (r shl 16) or (g shl 8) or b } } }

    @Test fun oklabThereAndBack() {
        for (c in grounds) { val l = GuideColour.lab(c); val d = GuideColour.rgb(l[0], l[1], l[2]); for (s in listOf(0, 8, 16)) assertTrue("${HexColor.format(c)} ${HexColor.format(d)}", abs((c shr s and 0xff) - (d shr s and 0xff)) <= 1) }
    }

    @Test fun standsOffEveryGroundAsMuch() {
        for (page in listOf(cream, night, -1, 0xff000000.toInt())) for (g in grounds + page) {
            val k = GuideColour.contrast(GuideColour(page).against(g), g)
            assertTrue("${HexColor.format(g)}: $k", k >= GuideColour.ASK - 0.1 && k < GuideColour.ASK + 0.9)
        }
    }

    @Test fun keepsTheGroundsHue() {
        for (g in listOf(0xffd03020, 0xff2050c0, 0xff30a050, 0xffe8c040).map { it.toInt() }) {
            val a = GuideColour.lab(g); val b = GuideColour.lab(GuideColour(cream).against(g))
            val turn = abs(Math.IEEEremainder(atan2(a[2], a[1]) - atan2(b[2], b[1]), 2 * Math.PI))
            assertTrue("${HexColor.format(g)} turned $turn", turn < 0.4); assertTrue("${HexColor.format(g)} not gray", hypot(b[1], b[2]) > 0.01)
        }
    }

    @Test fun deeperOnALightPageAndPalerOnADarkOne() {
        assertTrue(GuideColour.light(GuideColour(cream).against(cream)) < GuideColour.light(cream))
        assertTrue(GuideColour.light(GuideColour(night).against(night)) > GuideColour.light(night))
        // black ink on a light page has no room below it
        assertTrue(GuideColour.light(GuideColour(cream).against(0xff101010.toInt())) > 0.1)
    }

    @Test fun aPictureOfTheGround() {
        val w = 12; val h = 10; val red = 0xffd03020.toInt()
        val p = IntArray(w * h) { if (it % w < 6) cream else red }
        val g = GuideColour(cream); val out = g.over(p, w, h)
        fun near(a: Int, b: Int) = listOf(0, 8, 16).all { abs((a shr it and 0xff) - (b shr it and 0xff)) < 12 }
        assertTrue(near(g.against(cream), out[5 * w + 2])); assertTrue(near(g.against(red), out[5 * w + 9]))
        assertTrue("the page goes on beyond it", near(g.against(cream), out[5 * w + w - 1]))
        assertEquals(6 * 5, GuideColour.half(p, w, h).size); assertEquals(cream, GuideColour.half(p, w, h)[0]); assertEquals(red, GuideColour.half(p, w, h)[5])
    }
}
