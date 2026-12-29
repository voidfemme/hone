package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.CursorFigure
import dev.voidfemme.hone.core.apparatus.CursorLook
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

/** The cursor in the page's writing, by touch. */
open class CursorTest : WithInstruments() {
    private var kept: LooseCursor? = null
    protected val own get() = kept ?: loose(page.surface).also { kept = it }
    protected fun put(w: String) { val b = page.shownWords.first { it.info?.text == w }.box; tap(onPage(b.right + 4, b.centerY())); idle(1200) }

    @Test fun theApparatusStaysAndTheCursorIsItsOwn() {
        given("alpha beta gamma"); compass(Vec2(420f, 800f)); val at = engine.pivot.value
        put("alpha"); assertFalse(engine.mode == Shape.CURSOR); near(at, engine.pivot.value, 0.01f); val c = page.cursor!!
        assertEquals(CursorLook.PLUMB, own.look); assertEquals(c.left, own.shown!!.bar0.x * d, 0.5f); picture("cursor-own")
        // carried by its circle to another word, the circle first
        val b = page.shownWords.first { it.info?.text == "gamma" }.box; val from = own.shown!!.dot0.let { android.graphics.PointF(it.x * d, it.y * d) }; val f = finger().down(onPage(from.x, from.y))
        for (i in 1..20) f.move(0 to onPage(from.x + (b.right + 4 - from.x) * i / 20, from.y)); assertEquals(CursorFigure.State.CARRIED, own.state); picture("cursor-carried"); f.up(); idle(800); assertEquals(CursorFigure.State.REST, own.state)
        assertTrue(page.cursor!!.left > c.left + 40); assertTrue(own.still); assertEquals(page.cursor!!.left, own.shown!!.bar0.x * d, 0.5f)
        // tapped, its keys come
        val p = own.shown!!.dot0.let { android.graphics.PointF(it.x * d, it.y * d) }; tap(onPage(p.x, p.y)); idle(400); assertNotNull(find("cursor left")); press("cursor left"); idle(600); assertEquals(page.cursor!!.left, own.shown!!.bar0.x * d, 0.5f)
        // selected words have a half at each end, and an end can be pulled
        page.selection = setOf(page.shownWords.first { it.info?.text == "alpha" }.key); page.host.changed(); idle(600); assertEquals(CursorFigure.State.SELECTION, own.state); picture("cursor-selection"); val e = own.grip(false)!!
        val g = finger().down(onPage(e.x, e.y)); for (i in 1..20) g.move(0 to onPage(e.x + (b.centerX() - e.x) * i / 20, e.y)); g.up(); idle(300); assertEquals(3, page.selection.size)
    }
    /** voidfemme, 12/29: its keys come when they are asked for, and only then. */
    @Test fun itsKeysComeOnlyWhenItIsTapped() {
        fun out() = find("return") != null
        given("alpha beta gamma"); put("alpha"); assertNotNull(page.cursor); assertFalse("put there, it is only the cursor", out()); picture("cursor-alone")
        put("beta"); assertFalse(out())
        tapCursor(); assertTrue(out()); picture("cursor-keys"); tapCursor(); assertFalse("tapped again", out())
        // a finger that just misses it, and moves it nowhere
        put("gamma"); val l = page.looseLine()!!.box; tap(onPage(l.left + 9 * d, l.centerY())); idle(600); assertEquals(l.left, page.looseLine()!!.box.left, 1f); assertTrue("beside it", out())
        tapCursor(); val o = own.shown!!.dot0; tap(onPage((o.x - 11) * d, o.y * d)); idle(600); assertEquals(l.left, page.looseLine()!!.box.left, 1f); assertTrue("beside its circle", out())
        // a near miss that does move it only moves it
        tapCursor(); assertFalse(out()); tap(onPage(l.left - 9 * d, l.centerY())); idle(600); assertTrue(page.looseLine()!!.box.left < l.left - 2f); assertFalse("it moved", out()); tapCursor()
        // its own keys leave them out; the page tapped elsewhere puts them away, and so does Android's back
        press("cursor left"); idle(600); assertTrue(out()); put("alpha"); assertFalse("put elsewhere", out())
        tapCursor(); assertTrue(out()); page.activity.onBackPressedDispatcher.onBackPressed(); idle(600); assertFalse("back", out()); assertNotNull(page.cursor)
        // held, they come too; carried off, they go
        val p = own.shown!!.dot0.let { onPage(it.x * d, it.y * d) }; val f = finger().down(p); idle(700); f.up(); idle(600); assertTrue("held", out())
        val q = own.shown!!.dot0.let { android.graphics.PointF(it.x * d, it.y * d) }; val b = page.shownWords.first { it.info?.text == "gamma" }.box
        val g = finger().down(onPage(q.x, q.y)); for (i in 1..20) g.move(0 to onPage(q.x + (b.right + 4 - q.x) * i / 20, q.y)); g.up(); idle(600); assertFalse("carried", out())
    }

    /** voidfemme, 12/29: it may fold and swing as it likes, but it and the apparatus are separate things. */
    @Test fun itFoldsAndSwingsByItself() {
        given("alpha beta gamma"); compass(Vec2(420f, 800f)); fun stands() = listOf(engine.mode, engine.currentPose().toString(), engine.unfold.value, engine.triExt.value)
        val was = stands()
        val a = page.shownWords.first { it.info?.text == "alpha" }; val g = page.shownWords.first { it.info?.text == "gamma" }.box
        /** Every frame until it rests. */
        fun watch(): List<dev.voidfemme.hone.core.apparatus.Shapes> { val out = ArrayList<dev.voidfemme.hone.core.apparatus.Shapes>(); for (n in 0 until 80) { idle(16); own.shown?.let { out.add(it) }; assertEquals("the apparatus has no part in it", was, stands()); if (n > 4 && own.still) break }; return out }
        page.dropCaret(a.box.right + 4, a.box.centerY(), true); val up = watch(); val x = page.cursor!!.left / d
        assertTrue("it unfolds", up.first().bar0.h < 0.5f * up.last().bar0.h && up.size > 6); assertTrue("where it stands, not out of the apparatus", up.all { abs(it.dot0.x - x) < 2f })
        page.selection = setOf(a.key); page.host.changed(); val apart = watch(); assertEquals(CursorFigure.State.SELECTION, own.state)
        assertTrue("its end swings over", apart.map { it.tri1.r }.distinct().size > 6)
        page.selection = emptySet(); page.dropCaret(g.right + 4, g.centerY(), true); watch(); assertEquals(CursorFigure.State.REST, own.state)
        page.removeCaret(); val down = watch(); assertTrue("it folds away", down.last().bar0.h < down.first().bar0.h); idle(300); assertNull(own.shown)
    }

    @Test fun byADrawingItStaysThin() {
        given("alpha"); press("draw"); idle(100)
        val e = pen().down(px(Vec2(260f, 160f))); for (i in 1..40) e.move(0 to px(Vec2(260f + 3 * i, 160f + 5 * i))); e.up(); penAway(); wait("the drawing") { figures.size == 1 && !page.waiting }; idle(1200)
put("alpha"); val a = own.shown!!; val t = page.looseLine()!!.tall
        page.inLine(figures.single(), true); idle(1500); put("alpha")
        repeat(3) { if (page.looseLine()!!.tall == 0f) { press("cursor right"); idle(700) } }; picture("cursor-drawing"); val b = own.shown!!
        assertEquals(0f, t, 0f); assertTrue("longer", b.bar0.h > a.bar0.h * 1.5f); assertEquals("no thicker", a.bar0.w, b.bar0.w, 0.01f); assertEquals(a.dot0.w, b.dot0.w, 0.01f); assertEquals(CursorLook.PLUMB, own.look)
    }
}

/** Written by hand, at night, on its side. */
@Config(qualifiers = OnScreen.SIDEWAYS)
class CursorHandTest : WithInstruments() {
    @Test fun underHandwriting() {
        page.setNight(true)
        for (k in 0..2) { val x = 420f + k * 90; val e = pen().down(px(Vec2(x, 200f))); for (i in 1..30) e.move(0 to px(Vec2(x + i * 1.6f, 200f + (if (i / 5 % 2 == 0) -1 else 1) * (i % 5) * 3f))); e.up() }
        penAway(); wait("the words") { page.shownWords.isNotEmpty() && !page.waiting }; idle(1500)
        val b = page.shownWords.first().box; tap(onPage(b.right + 4, b.centerY())); idle(1200); val own = loose(page.surface); picture("cursor-under")
        assertEquals(CursorLook.UNDER, own.look); assertTrue("beneath the line", own.shown!!.let { q -> q.dot0.y * d > page.looseLine()!!.box.bottom && q.bar0.y * d > page.looseLine()!!.box.bottom }); assertTrue(abs(own.shown!!.tri0.x * d - page.cursor!!.left) < 1f)
    }
}
