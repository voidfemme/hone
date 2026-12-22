package dev.voidfemme.hone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectAllTest {
    @Test fun picksEverythingShown() {
        assertEquals(setOf("a", "f:1", "b"), SelectAll.keys(listOf("a", "f:1", "b"), emptySet()))
    }

    @Test fun leavesOutLockedLayers() {
        assertEquals(setOf("a", "b"), SelectAll.keys(listOf("a", "f:1", "b"), setOf("f:1")))
    }

    @Test fun nothingShownIsEmpty() {
        assertTrue(SelectAll.keys(emptyList(), setOf("x")).isEmpty())
    }
}
