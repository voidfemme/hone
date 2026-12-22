package dev.voidfemme.hone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class PalmRulesTest {
    @Test fun aThumbPressedFlatBesideAnotherFingerIsNotAHand() {
        // a flat thumb is about 20 mm across: a hand alone, but not with another finger going
        assertTrue(20f > PalmRules.limitMm(18f, 1))
        assertTrue(20f < PalmRules.limitMm(18f, 2))
    }

    @Test fun twoFingertipsJustAfterThePenGoThrough() {
        assertTrue(PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = false, newIsPalm = false, apparatusHeld = false))
    }

    @Test fun twoFingertipsLandingTogetherGoThroughWhileThePenHovers() {
        // the other hand, while the pen hand hovers
        assertTrue(PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = true, penDown = false, newIsPalm = false, apparatusHeld = false,
            bothFingertips = true, apartMs = 90))
        // but not a wide touch, or one that lands long after the first (a hand settling)
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = true, penDown = false, newIsPalm = false, apparatusHeld = false,
            bothFingertips = false, apartMs = 90))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = true, penDown = false, newIsPalm = false, apparatusHeld = false,
            bothFingertips = true, apartMs = 600))
    }

    @Test fun notWhileThePenTouchesOrForAHand() {
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = true, newIsPalm = false, apparatusHeld = false))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = false, newIsPalm = true, apparatusHeld = false))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 1, 0, penHovering = false, penDown = false, newIsPalm = false, apparatusHeld = false))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = false, newIsPalm = false, apparatusHeld = true))
    }
}
