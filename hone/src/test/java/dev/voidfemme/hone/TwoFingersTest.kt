package dev.voidfemme.hone

import org.junit.Assert.assertEquals
import org.junit.Test

class TwoFingersTest {
    @Test fun aScrollWithTheUsualDriftInSpreadStaysAScroll() {
        // 5% spread drift while travelling 40 dp: the old code read the drift as a pinch
        assertEquals(false, TwoFingers.decide(1.05f, 40f))
        assertEquals(false, TwoFingers.decide(0.93f, -25f))
    }

    @Test fun fingersSpreadingApartInPlaceArePinching() {
        assertEquals(true, TwoFingers.decide(1.2f, 3f))
        assertEquals(true, TwoFingers.decide(0.8f, -6f))
    }

    @Test fun smallMovesAreNotDecidedYet() {
        assertEquals(null, TwoFingers.decide(1.03f, 5f))
    }
}
