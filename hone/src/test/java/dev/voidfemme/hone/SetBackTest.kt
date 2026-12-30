package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Tilt
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.tip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tap sets a lone pivot back as it came out, and the pen never carries a dot (voidfemme, 12/29). By touch. */
class SetBackTest : WithInstruments() {
    private val c = Vec2(420f, 500f)

    @Test fun aTapSetsItBack() {
        turnOn(Trial.BACK, Trial.SPIRAL, Trial.UNDO); val p = pivot(c); val new = chain.tip(p)
        fun isNew() { near(c, p.centre.value, 0.1f); near(new, chain.tip(p), 0.1f); assertEquals(0f, p.tilt, 0f); assertTrue(!p.folded) }
        drag(chain.tip(p), c + Vec2(110f, 40f)); chain.tip(p, Tilt.TWICE); idle(400); val far = chain.tip(p); picture("back-before")
        touch(c); isNew(); picture("back-after"); press("undo"); idle(900); near(far, chain.tip(p), 1f); touch(c); isNew()
        drag(chain.tip(p), c + Vec2(0f, -2f)); assertTrue(p.folded); touch(c); isNew()
    }

    @Test fun joinedTheTapIsWhatItWas() {
        turnOn(Trial.BACK); val a = pivot(Vec2(260f, 500f)); val b = pivot(Vec2(460f, 500f)); drag(chain.tip(a), b.centre.value); val r = b.reverse; val t = chain.tip(b)
        touch(b.centre.value); assertEquals(!r, b.reverse); assertEquals(b.id, a.next); near(t, chain.tip(b), 0.5f); touch(a.centre.value); assertEquals(b.id, a.next)
    }

    @Test fun thePenOnADotDrawsAndAFingerCarries() {
        turnOn(Trial.PEN); val p = pivot(c); val n = page.document.items.size; val e = pen().down(px(c)); for (i in 1..40) e.move(0 to px(c + Vec2(i * 1f, i * 0.4f))); e.up(); penAway()
        near(c, p.centre.value, 0.1f); assertEquals(0f, angleDelta(chain.angle(p), -Math.PI.toFloat() / 2), 0.01f); wait("the pen left ink") { page.document.items.size > n }; picture("pen-on-dot")
        drag(c, c + Vec2(60f, 80f)); near(c + Vec2(60f, 80f), p.centre.value, 1f)
    }

    @Test fun offThePenCarriesAndTheTapDoesNothing() {
        val p = pivot(c); val t = chain.tip(p); drag(t, c + Vec2(110f, 40f)); val far = chain.tip(p); touch(c); near(far, chain.tip(p), 0.1f)
        drag(c, c + Vec2(60f, 80f), tool = pen()); near(c + Vec2(60f, 80f), p.centre.value, 1f)
    }
}
