package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.math.abs
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** The cursor of its own, by touch. */
open class CursorTest : WithInstruments() {
    private var kept: LooseCursor? = null
    protected val own get() = kept ?: views().filterIsInstance<LooseCursor>().single().also { kept = it }
    protected fun put(w: String) { val b = page.shownWords.first { it.info?.text == w }.box; tap(onPage(b.right + 4, b.centerY())); idle(1200) }

    @Test fun offTheApparatusIsTheCursor() { given("alpha beta gamma"); put("alpha"); assertEquals(Shape.CURSOR, engine.mode); assertNull(page.looseCaret()) }

    @Test fun theApparatusStaysAndTheCursorIsItsOwn() {
        turnOn(Trial.CURSOR); given("alpha beta gamma"); compass(Vec2(420f, 800f)); val at = engine.pivot.value
        put("alpha"); assertFalse(engine.mode == Shape.CURSOR); near(at, engine.pivot.value, 0.01f); val c = page.cursor!!
        assertEquals(if (page.caretTyped()) LooseCursor.Look.PLUMB else LooseCursor.Look.UNDER, own.look); assertEquals(c.left, own.restAt, 0.5f); picture("cursor-own")
        // carried by its circle to another word, the circle first
        val b = page.shownWords.first { it.info?.text == "gamma" }.box; val from = own.circleAt; val f = finger().down(onPage(from.x, from.y))
        for (i in 1..20) f.move(0 to onPage(from.x + (b.right + 4 - from.x) * i / 20, from.y)); f.up(); idle(800)
        assertTrue(page.cursor!!.left > c.left + 40); assertTrue(own.still); assertEquals(page.cursor!!.left, own.restAt, 0.5f)
        // tapped, its keys come
        blades().hide(); idle(200); val p = own.circleAt; tap(onPage(p.x, p.y)); idle(400); assertNotNull(find("cursor back")); press("cursor back"); idle(600); assertEquals(page.cursor!!.left, own.restAt, 0.5f)
        // selected words have a half at each end, and an end can be pulled
        page.selection = setOf(page.shownWords.first { it.info?.text == "alpha" }.key); page.host.changed(); idle(300); picture("cursor-selection"); val e = page.looseEnds()!!.second!!
        val g = finger().down(onPage(e.left, e.bottom + 6 * d)); for (i in 1..20) g.move(0 to onPage(e.left + (b.centerX() - e.left) * i / 20, e.bottom + 6 * d)); g.up(); idle(300); assertEquals(3, page.selection.size)
    }
    private fun blades() = views().filterIsInstance<Blade>().first()

    @Test fun byADrawingItStaysThin() {
        turnOn(Trial.CURSOR); given("alpha"); press("draw"); idle(100)
        val e = pen().down(px(Vec2(260f, 160f))); for (i in 1..40) e.move(0 to px(Vec2(260f + 3 * i, 160f + 5 * i))); e.up(); penAway(); wait("the drawing") { figures.size == 1 && !page.waiting }; idle(1200)
page.inLine(figures.single(), true); idle(1500); put("alpha")
        repeat(3) { if (own.look != LooseCursor.Look.LONG) { press("cursor on"); idle(700) } }; picture("cursor-drawing")
        assertTrue("${page.cursor}", page.cursor!!.height() > page.lineHeight() * LooseCursor.TALL); assertEquals(LooseCursor.Look.LONG, own.look)
        assertTrue("its circle can be taken hold of", own.circleAt.y >= 9 * d)
    }

    @Test fun offAgainTheApparatusIsTheCursor() {
        turnOn(Trial.CURSOR); given("alpha beta"); put("alpha"); assertNotNull(own.look); press("tools"); idle(200); press("width"); idle(200); pressIn(Trial.CURSOR.label); press("tools"); idle(1200)
        assertEquals(Shape.CURSOR, engine.mode); assertNull(own.look)
    }
}

/** Written by hand, at night, on its side. */
@Config(qualifiers = OnScreen.SIDEWAYS)
class CursorHandTest : WithInstruments() {
    @Test fun underHandwriting() {
        turnOn(Trial.CURSOR); page.setNight(true)
        for (k in 0..2) { val x = 420f + k * 90; val e = pen().down(px(Vec2(x, 200f))); for (i in 1..30) e.move(0 to px(Vec2(x + i * 1.6f, 200f + (if (i / 5 % 2 == 0) -1 else 1) * (i % 5) * 3f))); e.up() }
        penAway(); wait("the words") { page.shownWords.isNotEmpty() && !page.waiting }; idle(1500)
        val b = page.shownWords.first().box; tap(onPage(b.right + 4, b.centerY())); idle(1200); val own = views().filterIsInstance<LooseCursor>().single(); picture("cursor-under")
        assertEquals(LooseCursor.Look.UNDER, own.look); assertTrue("beneath the line", own.circleAt.y > page.looseCaret()!!.bottom); assertTrue(abs(own.restAt - page.cursor!!.left) < 1f)
    }
}
