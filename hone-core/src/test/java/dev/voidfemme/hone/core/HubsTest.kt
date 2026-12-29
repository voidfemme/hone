package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HubsTest {
    private fun links(vararg l: Pair<String, String>, alone: Int = 0) = l.associate { (a, b) -> a to b.split(' ').filter { it.isNotEmpty() } }
        .let { m -> m + m.values.flatten().filter { it !in m }.associateWith { emptyList() } + (1..alone).associate { "alone$it" to emptyList() } }

    @Test fun aHubLeadsToManyOthers() {
        assertEquals(emptySet<String>(), Hubs.of(emptyMap()))
        assertEquals("two are too few", emptySet<String>(), Hubs.of(links("a" to "b c")))
        assertEquals(setOf("a"), Hubs.of(links("a" to "b c d")))
        assertEquals("the same page again, and itself, don't count", emptySet<String>(), Hubs.of(links("a" to "b b c a")))
        assertEquals("nor do pages that are gone", emptySet<String>(), Hubs.of(mapOf("a" to listOf("x", "y", "z"))))
    }

    @Test fun onlyTheTopTenthAndThoseLevelWithIt() {
        assertEquals(setOf("a"), Hubs.of(links("a" to "p q r s", "b" to "p q r")))
        assertEquals("a larger notebook has room for both", setOf("a", "b"), Hubs.of(links("a" to "p q r s", "b" to "p q r", alone = 10)))
        assertEquals("level", setOf("a", "b"), Hubs.of(links("a" to "p q r", "b" to "q r s")))
    }

    @Test fun theNearest() {
        val l = links("big" to "p q r s mid", "small" to "x y z", "mid" to "me", "me" to "", alone = 15)
        assertEquals("big", Hubs.nearest("me", l))
        assertEquals("big", Hubs.nearest("mid", l))
        assertEquals("small", Hubs.nearest("x", l))
        assertNull("not itself, and no way to the other", Hubs.nearest("big", l))
        assertNull(Hubs.nearest("alone1", l)); assertNull(Hubs.nearest("me", l, setOf("big"))); assertNull(Hubs.nearest("gone", l))
        // as near: the one that leads here before the larger one this leads to
        val two = links("me" to "large", "large" to "a b c d", "up" to "me a b", alone = 20)
        assertEquals("up", Hubs.nearest("me", two))
    }

    @Test fun ringsOfLinksEnd() { assertNull(Hubs.nearest("a", links("a" to "b", "b" to "a", "h" to "x y z"))) }
}
