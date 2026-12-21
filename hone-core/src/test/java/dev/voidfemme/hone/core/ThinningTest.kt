package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinningTest {
    private val day = 86_400_000L

    @Test fun aYearOfDailyCopiesThins() {
        val now = 2000 * day
        val all = (0 until 365).map { now - it * day }
        val kept = all - Thinning.drop(all, now)
        assertTrue((0..7).all { now - it * day in kept })
        assertTrue(kept.size in 24..30)
        assertEquals(kept.toSet(), (kept - Thinning.drop(kept, now)).toSet())
        assertTrue(Thinning.drop(listOf(now - 400 * day), now).isEmpty())
    }
}
