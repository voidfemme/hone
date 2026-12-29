package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ColourCompassTest {
    private fun hex(c: Int) = HexColor.format(c)
    private val from = ColourCompass.Pick(9.0, 0.6, 0.4)
    private fun put(hour: Double, r: Double, settle: Boolean) = ColourCompass.at(r * sin(hour / 6 * PI), -r * cos(hour / 6 * PI), from, settle)

    @Test fun everyColourComesBackAsItWas() {
        for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
            val c = (0xff shl 24) or (r shl 16) or (g shl 8) or b
            assertEquals(hex(c), hex(ColourCompass.of(c).argb))
        }
        for (a in 0..255) { val c = (a shl 24) or 0x3d7bd9; assertEquals(hex(c), hex(ColourCompass.of(c).argb)) }
    }

    @Test fun theHoursGoRoundInOrder() {
        for (i in 0 until 120) assertEquals(i / 10.0, ColourCompass.turnOf(ColourCompass.hueOf(i / 10.0)), 1e-9)
        fun hour(c: Long) = ColourCompass.NAMES[Math.round(ColourCompass.of(c.toInt()).turn).toInt() % 12]
        assertEquals("yellow", hour(0xfff5d518)); assertEquals("orange", hour(0xffe08a1e)); assertEquals("red", hour(0xffd4281c))
        assertEquals("blue", hour(0xff1e4fa3)); assertEquals("green", hour(0xff3f9b4f)); assertEquals("violet", hour(0xffa03fc0))
    }

    @Test fun lightInTheMiddleAndDarkAtTheRim() {
        assertEquals("#ffffff", hex(put(3.0, ColourCompass.INNER, false).argb))
        assertEquals("#000000", hex(put(3.0, ColourCompass.RIM, false).argb))
        assertEquals("past the rim is still the rim", 0.0, put(3.0, 400.0, false).light, 0.0)
        for (l in listOf(0.0, 0.2, 0.5, 0.97, 1.0)) { val p = put(7.3, ColourCompass.reach(l), false); assertEquals(l, p.light, 1e-9); assertEquals(7.3, p.turn, 1e-9) }
        assertEquals("strength is not the disc's to change", 0.6, put(1.0, 80.0, false).strength, 0.0)
        assertEquals("the very middle points nowhere", 9.0, put(2.0, 1.0, true).turn, 0.0)
    }

    @Test fun itSettlesInTheMiddleOfAField() {
        for (h in 0 until 12) for (ring in 0 until 7) {
            val r = ColourCompass.INNER + (ring + 0.2) * (ColourCompass.RIM - ColourCompass.INNER) / 7
            val p = put(h + 0.4, r, true)
            assertEquals(h.toDouble(), p.turn, 0.0); assertEquals(ColourCompass.lightOf(ring), p.light, 1e-9)
        }
        assertEquals("round past the top", 0.0, put(11.8, 80.0, true).turn, 0.0)
    }

    @Test fun greyBlackAndWhiteKeepTheHandWhereItWas() {
        val grey = ColourCompass.of(0xff808080.toInt(), from); assertEquals(9.0, grey.turn, 0.0); assertEquals(0.0, grey.strength, 0.0)
        val black = ColourCompass.of(0xff000000.toInt(), from); assertEquals(from.copy(light = 0.0), black)
        assertEquals(from.copy(light = 1.0), ColourCompass.of(-1, from))
    }

    @Test fun stepsForKeysAndScreenReaders() {
        assertEquals(10.0, ColourCompass.turned(from, 1).turn, 0.0); assertEquals(8.0, ColourCompass.turned(from, -1).turn, 0.0)
        assertEquals(9.0, ColourCompass.turned(from.copy(turn = 8.4), 1).turn, 0.0); assertEquals(8.0, ColourCompass.turned(from.copy(turn = 8.4), -1).turn, 0.0)
        assertEquals(0.0, ColourCompass.turned(from.copy(turn = 11.0), 1).turn, 0.0); assertEquals(11.0, ColourCompass.turned(from.copy(turn = 0.0), -1).turn, 0.0)
        assertTrue(ColourCompass.lighter(from, 1).light > from.light); assertEquals(0.0, ColourCompass.lighter(from.copy(light = 0.05), -1).light, 0.0)
        assertEquals("blue-green, light 40", from.said); assertEquals("black", from.copy(light = 0.0).said); assertEquals("grey, light 40", from.copy(strength = 0.0).said)
    }
}
