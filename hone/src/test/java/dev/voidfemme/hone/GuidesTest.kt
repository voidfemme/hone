package dev.voidfemme.hone

import dev.voidfemme.hone.core.GuideColour
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The thin lines take their colour from what is behind them. */
class GuidesTest : WithInstruments() {
    private val guides get() = page.trials.guides!!
    private fun ready() { page.pivots.invalidate(); try { wait("the guides' colours") { guides.ready } } catch (e: AssertionError) { throw AssertionError("the guides' colours: ${guides.state()}") }; idle(50) }
    private fun off(at: Vec2, ground: Int) = GuideColour.contrast(guides.colourAt(at), ground)
    /** A broad field of colour, drawn with an instrument across the page. */
    private fun field(y: Float, colour: Int, wide: Float = 90f) {
        page.set("draw-ink", String.format("#%06x", colour and 0xffffff)); val n = figures.size
        val t = page.pivots.pageRect()!!; val k = -t.left; val m = -t.top
        page.addStroke(InkStroke((0..40).map { InkPoint((180 + 14 * it) * d + k, y * d + m, 0.5f, 0f, 0f, it * 8L) }, colour, wide * d), drawing = true); page.putInWriting(); idle(400); assertEquals(n + 1, figures.size)
    }
    private fun linked() {
        val a = pivot(Vec2(330f, 420f)); val b = pivot(Vec2(520f, 520f)); val c = pivot(Vec2(420f, 800f))
        drag(chain.tip(a), Vec2(330f, 560f)); drag(chain.tip(c), Vec2(420f, 660f)); drag(chain.tip(b), Vec2(600f, 560f)); drag(chain.tip(a), b.centre.value); assertEquals(b.id, a.next)
    }

    @Test fun onTheBarePageLightAndDark() {
        turnOn(Trial.GUIDE); linked(); ready()
        assertTrue(off(Vec2(300f, 300f), Ui.theme.page) in 4.0..5.5); picture("guides-light")
        pull("settings", 1); idle(500); assertTrue(Ui.theme.dark); ready()
        assertTrue(off(Vec2(300f, 300f), Ui.theme.page) in 4.0..5.5); assertTrue(GuideColour.light(guides.colourAt(Vec2(300f, 300f))) > GuideColour.light(Ui.theme.page)); picture("guides-dark")
    }

    @Test fun overColoursEachStandsOut() {
        val reds = 0xffc8362b.toInt(); val blue = 0xff2b4f9e.toInt(); val sun = 0xfff2c230.toInt(); val leaf = 0xff5c9a5a.toInt()
        field(380f, sun); field(500f, reds); field(620f, blue); field(740f, leaf)
        turnOn(Trial.GUIDE); linked(); picture("guides-warm"); ready()
        for ((y, c) in listOf(380f to sun, 500f to reds, 620f to blue, 740f to leaf)) assertTrue("${off(Vec2(400f, y), c)}", off(Vec2(400f, y), c) > 3.5)
        picture("guides-colours")
    }

    @Test fun theyStayWithThePageUntilItRests() {
        val blue = 0xff2b4f9e.toInt(); field(500f, blue); given((1..20).joinToString("\n") { "line" })
        turnOn(Trial.GUIDE); pivot(Vec2(420f, 300f)); ready(); val c0 = page.inkCorner()
        val here = Vec2(400f, 500f); val c = guides.colourAt(here); assertTrue(GuideColour.contrast(c, blue) > 3.5)
        // the pen is down: nothing new is taken, and the colours go where the page goes
        val at = onPage(40f, 900f); val p = pen().down(at).move(0 to (at.first + 30 to at.second))
        page.scrollTo(200f); idle(300); val by = page.inkCorner() - c0
        if (by != Vec2.Zero) assertFalse(guides.ready)
        assertEquals(c, guides.colourAt(here + by)); p.up(); penAway(); ready(); assertTrue(off(here + (page.inkCorner() - c0), blue) > 3.5)
        // drawn aside, as while the page goes along with a line
        guides.aside = Vec2(0f, 40f); assertTrue(off(here + (page.inkCorner() - c0) + Vec2(0f, 40f), blue) > 3.5); guides.aside = Vec2.Zero
    }

    @Test fun offTheyAreAsTheyWere() {
        pivot(Vec2(420f, 500f)); idle(400); assertNull(page.trials.guides); assertNull(page.pivots.guides); picture("guides-off")
        turnOn(Trial.GUIDE); assertNotNull(page.pivots.guides); assertSame(page.pivots.guides, page.apparatus.guides)
        press("tools"); idle(200); press("width"); idle(200); pressIn(Trial.GUIDE.label); assertNull(page.pivots.guides); assertNull(page.apparatus.guides)
    }
}
