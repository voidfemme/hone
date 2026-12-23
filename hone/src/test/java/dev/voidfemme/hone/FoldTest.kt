package dev.voidfemme.hone

import android.widget.EditText
import android.widget.TextView
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A chain folded into one pivot, kept on the rail, pulled out, named, linked and opened again, by touch. */
class FoldTest : WithInstruments() {
    private val made get() = page.trials.machines
    private fun linked(a: Vec2 = Vec2(350f, 450f), b: Vec2 = Vec2(420f, 620f)): ChainPivot { val p = pivot(a); val q = pivot(b); drag(chain.tip(p), q.centre.value); assertEquals(q.id, p.next); return p }
    private fun fold(lead: ChainPivot): ChainPivot { val last = chain.from(lead).last(); drag(chain.tip(last), lead.centre.value, hold = 900); return chain.pivots.last() }
    private fun name(p: ChainPivot) = (0 until 24).map { p.centre.value + Vec2.fromAngle(it * PI.toFloat() / 12) * 34f }.first { made.named(it) === p }
    private fun type(field: String, t: String) { (key(field) as EditText).let { it.requestFocus(); it.setText(t); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }; idle(300) }
    private fun shelf(): Vec2 = at(key("folded pivots: ${made.shelf[0].name}")).let { Vec2(it.first / d, it.second / d) }

    @Test fun offItOnlyRefuses() {
        val p = linked(); fold(p); assertEquals(2, chain.pivots.size); assertTrue(chain.pivots.none { it.machine != null })
    }

    @Test fun foldKeepPullOutLinkAndOpen() {
        turnOn(Trial.FOLD); val lead = linked(); val g = chain.gearsOf(lead)!!; val was = List(60) { g.pen(2 * PI * it / 60) }
        // a moment there isn't enough
        val last = chain.from(lead).last(); val back = chain.tip(last); drag(back, lead.centre.value); assertEquals(2, chain.pivots.size); near(back, chain.tip(last)); drag(chain.tip(last), last.centre.value + Vec2(60f, 30f))
        val g2 = chain.gearsOf(lead)!!; val now = List(120) { g2.pen(2 * PI * it / 120) }; assertEquals(60, was.size)
        // held, with the mark filling round the first dot
        val f = finger().down(px(chain.tip(last))).to(px(lead.centre.value), 20); idle(50); picture("fold-holding"); assertEquals("not yet", 2, chain.pivots.size); idle(700)
        val p = chain.pivots.single(); assertNotNull(p.machine); f.up(); idle(600)
        assertEquals("curve 1", p.machine!!.name); val m = chain.gearsOf(p)!!; val c = List(600) { m.pen(2 * PI * it / 600) }
        for (q in now) assertTrue("the same curve", c.minOf { it.distanceTo(q) } < 3f)
        assertEquals(1, made.shelf.size); assertNotNull(find("folded pivots: curve 1")); picture("fold-done")
        // pulled out of the rail as often as you like
        drag(shelf(), Vec2(300f, 900f)); val q = chain.pivots.last(); assertEquals("curve 1", q.machine!!.name); drag(shelf(), Vec2(520f, 1000f)); assertEquals(3, chain.pivots.size)
        val r = chain.pivots.last()
        // the pen draws the whole curve with it
        val e = chain.gearsOf(q)!!; val pen = pen().down(px(e.pen(0.0))); for (i in 1..160) pen.move(0 to px(e.pen(i * 2 * PI / 156))); pen.up(); penAway(); wait("the ink") { figures.size == 1 }; picture("fold-drawn")
        // a machine of a machine: its tip on another's dot
        drag(chain.tip(q), r.centre.value); assertEquals(r.id, q.next); assertTrue(chain.isGear(r)); assertEquals(4, dev.voidfemme.hone.core.Loci.chain(chain, q)!!.arms.size); picture("fold-machine-of-machines")
        fold(q); assertEquals(2, chain.pivots.size); assertEquals("curve 2", chain.pivots.last().machine!!.name); assertEquals(2, made.shelf.size)
        // its name opens its keys
        val s = chain.pivots.last(); touch(name(s)); assertNotNull(find("open it into its pivots")); picture("fold-keys")
        type("this pivot's name", "wing"); assertEquals("wing", s.machine!!.name); assertEquals("wing", made.shelf[0].name)
        press("fewer arms"); idle(200); assertEquals(3, s.machine!!.count); press("more arms"); idle(200); assertEquals(4, s.machine!!.count)
        press("open it into its pivots"); idle(400); assertEquals(5, chain.pivots.size); assertNull(find("open it into its pivots")); assertTrue(chain.isGear(chain.pivots.last())); picture("fold-opened")
    }

    @Test fun theOnesOnTheRail() {
        turnOn(Trial.FOLD); fold(linked()); val p = chain.pivots.single(); drag(p.centre.value, at(key("pivot supply")).let { Vec2(it.first / d, it.second / d) }); assertTrue(chain.pivots.isEmpty())
        fold(linked(Vec2(300f, 700f), Vec2(450f, 720f))); assertEquals(listOf("curve 2", "curve 1"), made.shelf.map { it.name })
        touch(shelf()); assertEquals("a tap pulls nothing out", 1, chain.pivots.size); press("all"); idle(200); picture("fold-shelf"); press("pull out curve 1"); idle(200); assertEquals("curve 1", made.shelf[0].name)
        type("its name", "leaf"); assertEquals("leaf", made.shelf[0].name); assertNotNull(find("folded pivots: leaf"))
        press("take it off the rail"); idle(100); assertEquals(2, made.shelf.size); press("take it off the rail"); idle(300); assertEquals(listOf("curve 2"), made.shelf.map { it.name })
        // kept when the app is opened again, and gone from the rail while it is off
        screen.pause().stop().destroy(); open(); assertEquals(listOf("curve 2"), made.shelf.map { it.name }); assertNotNull(find("folded pivots: curve 2"))
        press("tools"); idle(200); press("width"); idle(200); pressIn(Trial.FOLD.label); press("tools"); idle(300); assertNull(find("folded pivots: curve 2"))
    }

    @Test fun inkIntoPivots() {
        turnOn(Trial.INK)
        fun at(t: Double) = Vec2((420 + 110 * cos(t) + 25 * cos(3 * t)).toFloat(), (500 + 80 * sin(t) - 20 * sin(2 * t)).toFloat())
        press("draw"); idle(100); val p = pen().down(px(at(0.0))); for (i in 1..119) p.move(0 to px(at(i * 2 * PI / 120))); p.up(); penAway(); wait("the ink") { figures.size == 1 && page.shownWords.isNotEmpty() }; idle(1500)
        page.selection = page.shownWords.mapTo(HashSet()) { it.key }; page.host.changed(); idle(300); press("make pivots that draw this"); idle(500)
        val m = chain.pivots.single(); assertTrue(m.machine!!.count >= 3); near(Vec2(420f, 500f), m.centre.value, 12f); assertNotNull(find("more arms")); picture("ink-machine")
        val g = chain.gearsOf(m)!!; for (k in 0..40) { val q = g.pen(2 * PI * k / 40); assertTrue((0..720).minOf { at(2 * PI * it / 720).distanceTo(q) } < 4f) }
        val n = m.machine!!.count; press("fewer arms"); idle(200); assertEquals(n - 1, m.machine!!.count); repeat(n) { press("fewer arms") }; idle(200); assertEquals(1, m.machine!!.count); picture("ink-machine-one")
        // the pen goes round it and draws
        press("more arms"); press("more arms"); idle(200); val h = chain.gearsOf(m)!!; val e = pen().down(px(h.pen(0.0))); for (i in 1..100) e.move(0 to px(h.pen(i * 2 * PI / 98))); e.up(); penAway(); wait("its ink") { figures.size == 2 }
        assertEquals(1, chain.pivots.size)
    }

    @Test @Config(qualifiers = SIDEWAYS) fun sideways() { turnOn(Trial.FOLD); fold(linked(Vec2(600f, 300f), Vec2(700f, 420f))); touch(name(chain.pivots.single())); picture("sideways-fold") }
}

/** At night, with large text and the left hand. */
@Config(qualifiers = OnScreen.UPRIGHT, fontScale = 1.6f)
class FoldLargeTest : WithInstruments() {
    override fun before(prefs: Prefs) { prefs.leftHanded = true; prefs.sp.edit().putBoolean(Trial.FOLD.key, true).apply() }
    @Test fun looks() {
        page.setNight(true); val p = pivot(Vec2(300f, 450f)); val q = pivot(Vec2(420f, 600f)); drag(chain.tip(p), q.centre.value); drag(chain.tip(q), p.centre.value, hold = 900)
        val m = chain.pivots.single(); val at = (0 until 24).map { m.centre.value + Vec2.fromAngle(it * PI.toFloat() / 12) * 34f }.first { page.trials.machines.named(it) === m }; touch(at); picture("large-fold")
        for (v in views()) if (v is WordKey) assertTrue("${v.contentDescription} is large enough", v.height >= 47 * d && v.width >= 47 * d)
        assertFalse(views().filterIsInstance<TextView>().isEmpty())
    }
}
