package dev.voidfemme.hone

import android.view.View
import android.view.ViewGroup
import dev.voidfemme.hone.core.apparatus.Gesture as G
import dev.voidfemme.hone.core.apparatus.GestureAct as Act
import dev.voidfemme.hone.core.apparatus.GesturePart as Part
import dev.voidfemme.hone.core.apparatus.GestureSpot
import dev.voidfemme.hone.core.apparatus.Stance
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The gesture map in settings: blocks moved by finger, and what the instruments do afterwards. */
class GestureBoardTest : WithInstruments() {
    private fun all(v: View, out: MutableList<View> = ArrayList()): List<View> { if (v.isShown) { out += v; if (v is ViewGroup) for (i in 0 until v.childCount) all(v.getChildAt(i), out) }; return out }
    private fun seek(start: String) = all(page.activity.window.decorView).firstOrNull { it.contentDescription?.startsWith(start) == true } ?: throw AssertionError("no $start; there are ${all(page.activity.window.decorView).mapNotNull { it.contentDescription }}")
    private fun show(v: View): Pair<Float, Float> { v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), true); idle(100); val a = IntArray(2); v.getLocationInWindow(a); return a[0] + v.width / 2f to a[1] + v.height / 2f }
    private fun strip() = all(page.activity.window.decorView).filterIsInstance<Shell.Strip>().single().said.text.toString()
    private fun gestureMap() { press("settings"); idle(300); press("gestures"); idle(300) }
    private fun now(p: Part, g: G, s: Stance = Stance.ALONE, a: Boolean = false) = page.settings.gestures.act(GestureSpot(a, s, p, g))

    @Test fun aBlockCarriedToAnotherSquare() {
        turnOn(Trial.MAP); gestureMap(); picture("board"); val from = seek("drag, red dot"); val to = seek("drag, arrow"); show(to); val a = show(from); val b = show(to).let { val x = IntArray(2); to.getLocationInWindow(x); x[0] + to.width / 2f to x[1] + to.height / 2f }
        val c = IntArray(2).also { from.getLocationInWindow(it) }.let { it[0] + from.width / 2f to it[1] + from.height / 2f }
        val f = finger(); f.down(c); for (i in 1..20) f.move(0 to (c.first + (b.first - c.first) * i / 20f to c.second + (b.second - c.second) * i / 20f)); picture("board-carried"); f.up(); idle(400)
        assertEquals("they change places", Act.AIM, now(Part.DOT, G.DRAG)); assertEquals(Act.CARRY, now(Part.ARROW, G.DRAG)); assertEquals(Act.CARRY, now(Part.ARROW, G.DRAG, a = true)); picture("board-changed"); assertNotNull(a)
        tap(show(seek("take back"))); assertEquals(Act.CARRY, now(Part.DOT, G.DRAG)); assertEquals(Act.AIM, now(Part.ARROW, G.DRAG))
    }

    @Test fun byTapsAndThenItIsSo() {
        turnOn(Trial.MAP); gestureMap(); show(seek("block: make a copy")); tap(show(seek("block: make a copy"))); picture("board-picked"); tap(show(seek("tap, red dot"))); idle(300); assertEquals(Act.COPY, now(Part.DOT, G.TAP))
        // one that doesn't go with that gesture stays out
        tap(show(seek("block: swing and stretch"))); tap(show(seek("hold, red dot"))); idle(200); assertEquals(null, now(Part.DOT, G.HOLD)); assertTrue(strip(), strip().contains("needs another gesture"))
        press("settings"); idle(400); val p = pivot(Vec2(420f, 500f)); touch(p.centre.value); assertEquals(2, chain.pivots.size)
        // as it came
        gestureMap(); tap(show(seek("tap, red dot"))); tap(show(seek("the chosen gesture as it came"))); assertEquals(Act.TUCK, now(Part.DOT, G.TAP))
        tap(show(seek("tap, red dot"))); tap(show(seek("the chosen gesture does nothing"))); assertEquals(null, now(Part.DOT, G.TAP))
    }

    @Test fun theApparatus() {
        turnOn(Trial.MAP); gestureMap(); tap(show(seek("the gestures of"))); idle(200); picture("board-apparatus"); tap(show(seek("state: calipers"))); idle(200); picture("board-calipers"); tap(show(seek("what holds in every state"))); picture("board-every"); seek("what holds in every state")
    }
}
