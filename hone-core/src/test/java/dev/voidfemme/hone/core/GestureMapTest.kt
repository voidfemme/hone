package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.*
import org.junit.Assert.*
import org.junit.Test

class GestureMapTest {
    private fun s(p: GesturePart, g: Gesture, st: Stance = Stance.EVERY, a: Boolean = false) = GestureSpot(a, st, p, g)
    private val every = buildList { for (a in listOf(false, true)) for (st in Stance.of(a) + Stance.EVERY) for (p in st.parts(a)) for (g in Gesture.entries) add(GestureSpot(a, st, p, g)) }

    @Test fun whatTheyComeWithFitsWhereItIs() { for (x in every) GestureMap.START.act(x)?.let { assertTrue("$x $it", GestureMap.START.fits(it, x)) } }
    @Test fun everyActCanBeSomewhere() { for (a in GestureAct.entries) assertTrue("$a", every.any { GestureMap.START.fits(a, it) }) }

    @Test fun theApparatusInheritsAndGivesNothingBack() {
        val dot = GesturePart.DOT; val m = GestureMap.START.with(s(dot, Gesture.TAP), GestureAct.HOME)
        assertEquals(GestureAct.HOME, m.act(s(dot, Gesture.TAP, Stance.ALONE))); assertEquals(GestureAct.HOME, m.act(s(dot, Gesture.TAP, Stance.CALIPERS, true)))
        // what it does in a state goes first
        assertEquals(GestureAct.TURN, m.act(s(dot, Gesture.TAP, Stance.GEAR))); assertEquals(GestureAct.TURN, m.act(s(dot, Gesture.TAP, Stance.GEAR, true))); assertEquals(GestureAct.LEGS_IN, m.act(s(dot, Gesture.TAP, Stance.MEETING, true)))
        val n = m.with(s(dot, Gesture.TAP, a = true), GestureAct.MENU)
        assertEquals(GestureAct.MENU, n.act(s(dot, Gesture.TAP, Stance.ALONE, true))); assertEquals(GestureAct.HOME, n.act(s(dot, Gesture.TAP, Stance.ALONE)))
        for (x in every.filter { !it.apparatus }) assertEquals(m.act(x), n.act(x))
        // and what only a pivot can do, the apparatus doesn't
        assertNull(GestureMap.START.with(s(GesturePart.ARROW, Gesture.TAP), GestureAct.COPY).act(s(GesturePart.ARROW, Gesture.TAP, Stance.ALONE, true)))
    }

    @Test fun changedAndBack() {
        val x = s(GesturePart.ARROW, Gesture.HOLD, Stance.ALONE); val m = GestureMap.START.with(x, null)
        assertTrue(m.changed(x)); assertNull(m.act(x)); assertFalse(Stance.ALONE to Stance.SPIRAL in m.ways(false)); assertTrue(Stance.ALONE to Stance.SPIRAL in GestureMap.START.ways(false))
        assertEquals(GestureMap.START, m.without(x)); assertEquals(GestureMap.START, m.with(x, GestureAct.TIP))
    }

    @Test fun keptAndRead() {
        var m = GestureMap.START; for ((i, x) in every.withIndex()) { val fit = GestureAct.entries.filter { m.fits(it, x) }; if (fit.isNotEmpty() && i % 3 != 0) m = m.with(x, fit[i % fit.size]) else if (i % 7 == 0) m = m.with(x, null) }
        assertTrue(m.own.size > 40); assertEquals(m, GestureMap.decode(m.encode())); assertEquals(GestureMap.START, GestureMap.decode("")); assertEquals(GestureMap.START, GestureMap.decode("pivot.ALONE.DOT.TAP=AIM;nonsense;a.b.c.d=e;=;"))
    }
}
