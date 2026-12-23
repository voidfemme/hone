package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.MapPlaces.Cell
import org.junit.Assert.*
import org.junit.Test

class MapPlacesTest {
    private val links = mapOf("root" to listOf("a", "b", "c"), "a" to listOf("d", "gone"), "x" to listOf("root"), "p" to listOf("q"))
    private val ids = listOf("root", "a", "b", "c", "d", "x", "p", "q", "l1", "l2")

    @Test fun leadsRightAndComesFromTheLeft() {
        val m = MapPlaces.place(ids, links, emptyMap(), "root")
        assertEquals(ids.toSet(), m.keys); assertEquals("each its own place", ids.size, m.values.toSet().size)
        assertEquals(Cell(0, 0), m["root"]); assertEquals(Cell(1, 0), m["a"]); assertEquals(1, m["b"]!!.col); assertEquals(1, m["c"]!!.col)
        assertEquals(2, m["d"]!!.col); assertEquals(-1, m["x"]!!.col); assertEquals(m["p"]!!.col + 1, m["q"]!!.col)
        assertTrue(m["l1"]!!.row > ids.dropLast(2).maxOf { m[it]!!.row })
    }

    @Test fun whatHasAPlaceKeepsIt() {
        val m = MapPlaces.place(ids, links, emptyMap(), "root")
        val more = MapPlaces.place(ids + "new" + "l3", links + ("l1" to listOf("new")), m, "root")
        for (id in ids) assertEquals(m[id], more[id])
        assertEquals("beside what leads to it", m["l1"]!!.col + 1, more["new"]!!.col)
        assertEquals(more, MapPlaces.decode(MapPlaces.encode(more)))
        assertEquals(12, more.values.toSet().size)
    }

    @Test fun putWhereSomethingIsItGoesBeside() {
        val m = mapOf("a" to Cell(0, 0), "b" to Cell(5, 5))
        assertEquals(Cell(9, 9), MapPlaces.moved(m, "b", Cell(9, 9))["b"])
        val n = MapPlaces.moved(m, "b", Cell(0, 0)); assertEquals(Cell(0, 0), n["a"]); assertNotEquals(Cell(0, 0), n["b"])
    }

    @Test fun aFullColumnGoesOn() {
        val many = (1..40).map { "k$it" }
        val m = MapPlaces.place(listOf("root") + many, mapOf("root" to many), emptyMap(), "root")
        assertEquals(41, m.values.toSet().size)
    }
}
