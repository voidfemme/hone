package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/** Ink, and what chains draw, as rails: by touch. */
class CurvesTest : WithInstruments() {
    private fun hill(k: Int) = Vec2(180f + 3.5f * k, 500f - 60f * sin(k * 0.031f))
    private fun ink() { press("draw"); idle(100); val n = figures.size; val e = pen().down(px(hill(0))); for (i in 1..100) e.move(0 to px(hill(i))); e.up(); penAway(); wait("the ink") { figures.size > n }; idle(1200) }

    @Test fun aTipOnInk() {
        ink(); val p = pivot(Vec2(360f, 760f)); drag(chain.tip(p), Vec2(359f, 443f)); assertNull("off", p.parent)
        drag(chain.tip(p), Vec2(360f, 560f)); turnOn(Trial.CURVES); drag(chain.tip(p), Vec2(359f, 444f)); assertTrue(p.parent!! < PivotChain.HOST); picture("curve-met")
        val at = chain.joints().single().at; near(Vec2(at.x, 440f), at, 2.5f)
        // the pen goes round the pivot's circle and on along the ink
        val c = p.centre.value; val r = chain.radius(p); val n = figures.size
        val e = pen().down(px(c + Vec2.fromAngle(-2.2f) * r)); for (i in 1..12) e.move(0 to px(c + Vec2.fromAngle(-2.2f + i * 0.0524f) * r)); for (i in 1..40) e.move(0 to px(hill(51 + i))); picture("curve-riding"); e.up(); penAway(); wait("the line") { figures.size > n || page.document.items.size > n }; idle(1000); picture("curve-ridden")
        // the page moves, and the tip stays on its line
        press("draw"); val low = figures.size; val z = pen().down(px(Vec2(250f, 1150f))); for (i in 1..20) z.move(0 to px(Vec2(250f + 5 * i, 1150f))); z.up(); penAway(); wait("a line far down") { figures.size > low || !page.waiting }; idle(1500)
        val was = chain.radius(p); val y = page.inkCorner().y; page.scrollBy(40 * d); idle(600); assertEquals("the page went up", y - 40f, page.inkCorner().y, 1f); assertEquals(was + 40f, chain.radius(p), 3f); page.scrollBy(-40 * d); idle(600); assertEquals(was, chain.radius(p), 1f)
        // a tap on the red mark parts them
        turnOff(); assertNull(p.parent); assertEquals(was, chain.radius(p), 1f)
    }
    private fun turnOff() { press("tools"); idle(200); press("width"); idle(200); pressIn(Trial.CURVES.label); press("tools"); idle(300) }

    @Test fun aTipOnWhatAChainDraws() {
        turnOn(Trial.CURVES); val a = pivot(Vec2(300f, 500f)); val b = pivot(Vec2(400f, 480f)); drag(chain.tip(b), b.centre.value + Vec2(30f, 20f)); drag(chain.tip(a), b.centre.value)
        val g = chain.gearsOf(a)!!; val low = (0 until 400).map { g.pen(it * 2 * Math.PI / 400) }.maxByOrNull { it.y }!!
        val p = pivot(Vec2(low.x, 900f)); drag(chain.tip(p), low + Vec2(1f, 2f)); assertTrue(p.parent!! < PivotChain.HOST); picture("curve-chain")
        val r = chain.radius(p); drag(a.centre.value, a.centre.value + Vec2(0f, -60f)); assertTrue("it goes with the curve", abs(chain.radius(p) - r) > 5f)
    }
}
