package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashesTest {
    private fun stroke(vararg xy: Pair<Float, Float>) =
        InkStroke(xy.mapIndexed { i, (x, y) -> InkPoint(x, y, 1f, 0f, 0f, i * 10L) }, 0, 3f)

    private val xh = 40.0
    private fun bar(len: Float, tilt: Float = 0f) = stroke(0f to 0f, len / 2 to tilt / 2, len to tilt)

    @Test fun flatShortStrokeIsADash() {
        assertTrue(Dashes.isDash(listOf(bar(30f)), emptyList(), xh))
    }

    @Test fun tallOrCurvedOrLongOrTinyIsNot() {
        assertFalse(Dashes.isDash(listOf(stroke(0f to 0f, 5f to 40f)), emptyList(), xh))
        assertFalse(Dashes.isDash(listOf(stroke(0f to 0f, 15f to 12f, 30f to 0f)), emptyList(), xh))
        assertFalse(Dashes.isDash(listOf(bar(120f)), emptyList(), xh))
        assertFalse(Dashes.isDash(listOf(bar(4f)), emptyList(), xh))
        assertFalse(Dashes.isDash(listOf(bar(30f), bar(30f)), emptyList(), xh))
    }

    @Test fun textByPlace() {
        assertEquals("•", Dashes.text(0.7, true, "•"))
        assertEquals("-", Dashes.text(0.7, true, null))
        assertEquals("-", Dashes.text(0.5, false, null))
        assertEquals("–", Dashes.text(0.9, false, null))
        assertEquals("—", Dashes.text(1.4, false, null))
    }

    @Test fun repairKeepsWhatIsAlreadyADash() {
        assertNull(Dashes.repair("-", listOf(bar(30f)), emptyList(), xh, true, null))
        assertNull(Dashes.repair("•", listOf(bar(30f)), emptyList(), xh, true, null))
        assertEquals("-", Dashes.repair("l", listOf(bar(30f)), emptyList(), xh, true, null))
        assertEquals("•", Dashes.repair(null, listOf(bar(30f)), emptyList(), xh, true, "•"))
    }
}

class SizeFloorTest {
    private fun s(x: Float, y: Float, w: Float, h: Float, id: Long) =
        InkStroke(listOf(InkPoint(x, y, 1f, 0f, 0f, 0), InkPoint(x + w, y + h, 1f, 0f, 0f, 10)), 0, 3f, id)

    @Test fun marksStayMarksWhenAPieceIsMostlyMarks() {
        // one letter-sized stroke with three little dots: the dots' own size sets the unit, and each became a "word"
        val ink = listOf(s(100f, 100f, 6f, 40f, 1), s(104f, 90f, 4f, 3f, 2), s(112f, 90f, 4f, 3f, 3), s(120f, 90f, 4f, 3f, 4))
        val plain = Layout.analyze(ink).words.size
        val floored = Layout.analyze(ink, LayoutParams(minUnit = 0.9 * 40.0)).words.size
        assertTrue("with a floor the dots don't become words of their own ($plain vs $floored)", floored <= plain)
        assertEquals(1, floored)
    }
}
