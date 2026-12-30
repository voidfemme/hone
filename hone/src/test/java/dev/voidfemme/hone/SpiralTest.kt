package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Coil
import dev.voidfemme.hone.core.apparatus.Tilt
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.leans
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An arrow held and tipped, and the spiral it draws: by touch. */
class SpiralTest : WithInstruments() {
    private val c = Vec2(420f, 500f)

    /** Holds an arrow by its tip, and slides to [to] (null: lifts at once). */
    private fun hold(at: Vec2, to: Vec2?) { val t = finger().down(px(at)); idle(600); if (to != null) for (i in 1..20) t.move(0 to px(at.lerp(to, i / 20f))); idle(64); t.up(); idle(600) }

    @Test fun heldSlidDrawnAndTakenBack() {
        turnOn(Trial.SPIRAL, Trial.UNDO); val p = pivot(c); drag(chain.tip(p), c + Vec2(50f, 0f)); val tip = chain.tip(p)
        // lifted at once: right, left, outward
        hold(tip, null); assertEquals(Tilt.TWICE, p.tilt, 1e-4f); picture("spiral-right"); hold(tip, null); assertEquals(-Tilt.TWICE, p.tilt, 1e-4f); hold(tip, null); assertEquals(0f, p.tilt, 0f); assertFalse(chain.leans(p))
        // slid: it points at the finger, finer the further that is, and the arrow is not pulled
        hold(tip, tip + Vec2.fromAngle(0.8f) * 180f); assertEquals(0.8f, p.tilt, 0.04f); assertEquals(50f, chain.radius(p), 0.5f)
        hold(tip, tip + Vec2.fromAngle(Tilt.TWICE + 0.05f) * 40f); assertEquals("settled on twice", Tilt.TWICE, p.tilt, 1e-4f)
        // two and a half turns with the pen, out from the arrow
        val n = page.document.items.size; val e = pen().down(px(tip)); for (k in 1..200) e.move(0 to px(c + Vec2.fromAngle(k * 5 * Math.PI.toFloat() / 200) * 90f)); picture("spiral-drawing"); e.up(); penAway(); wait("the line") { page.document.items.size > n }; idle(1000)
        assertEquals(50f * Math.pow(2.0, 2.5).toFloat(), chain.radius(p), 3f); picture("spiral-drawn")
        press("undo"); idle(900); assertEquals(n, page.document.items.size); assertEquals(50f, chain.radius(p), 1f); assertTrue(chain.leans(p))
        press("undo"); idle(900); assertTrue(p.tilt != Tilt.TWICE)
        // a quick pull is a pull, as ever
        val was = p.tilt; drag(chain.tip(p), c + Vec2(0f, 80f)); assertEquals(was, p.tilt, 0f); assertEquals(80f, chain.radius(p), 1f)
    }

    @Test fun aCircleOnASpiralInOneLine() {
        turnOn(Trial.SPIRAL, Trial.ONE); val p = pivot(c); drag(chain.tip(p), c + Vec2(70f, 0f)); hold(chain.tip(p), null); val s = chain.railOf(p.id) as Coil
        val at = s.at(1.0); val out = (at - c).normalized(); val q = pivot(at + out * 90f); drag(chain.tip(q), at + out * 3f); assertEquals(p.id, q.parent); picture("spiral-met")
        val j = chain.joints().single().at; val to = (j - c).angle().toDouble(); val n = page.document.items.size; var path: List<Int> = emptyList(); val old = page.pivots.onRide; page.pivots.onRide = { path = it; old?.invoke(it) }
        val e = pen().down(px(s.at(-1.5))); for (k in 1..60) e.move(0 to px(s.at(-1.5 + (to + 1.52) * k / 60))); val b = (j - q.centre.value).angle(); val r = chain.radius(q); for (k in 1..60) e.move(0 to px(q.centre.value + Vec2.fromAngle(b - k * 0.05f) * r)); e.up(); penAway()
        assertEquals(listOf(p.id, q.id), path); wait("the line") { page.document.items.size > n }; idle(800); picture("spiral-joined")
        // the switch off again: circles, still joined
        press("tools"); idle(200); press("width"); idle(200); pressIn(Trial.SPIRAL.label); press("tools"); idle(300); assertFalse(chain.leans(p)); assertEquals(p.id, q.parent)
    }

    @Test fun offHoldingDoesNothing() { val p = pivot(c); drag(chain.tip(p), c + Vec2(50f, 0f)); hold(chain.tip(p), null); assertEquals(0f, p.tilt, 0f); assertNull(page.pivots.tipping) }
}
