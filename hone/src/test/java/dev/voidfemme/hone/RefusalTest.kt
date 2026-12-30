package dev.voidfemme.hone

import android.graphics.RectF
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import dev.voidfemme.hone.core.Fills
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What can't be done, by touch: what refused moves or lights up, and the way on is shown. */
abstract class RefusalChecks : Drawers() {
    protected val no get() = (key("undo").parent as Shell).refusals
    protected fun strip() = views().filterIsInstance<Shell.Strip>().single().said.text.toString()
    protected fun shown() = no.showing ?: throw AssertionError("nothing is refused; the strip says ${strip()}")
    /** A frame drawn, [ms] on. */
    protected fun on(ms: Long) { idle(ms); picture0() }
    protected fun picture0() { val v = no; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); last = b }
    protected var last: android.graphics.Bitmap? = null
    /** The refusal itself has drawn something in [colour] there. */
    protected fun isIn(colour: Int, r: RectF): Boolean { for (y in r.top.toInt()..r.bottom.toInt() step 1) for (x in r.left.toInt()..r.right.toInt() step 1) if (x in 0 until last!!.width && y in 0 until last!!.height && (last!!.getPixel(x, y) and 0xffffff) == (colour and 0xffffff) && last!!.getPixel(x, y) ushr 24 > 200) return true; return false }
    protected fun box(v: View) = no.rectOf(v)!!.apply { inset(-14 * d, -14 * d) }
    protected fun put(name: String, text: String) { val f = reach(name) as EditText; tap(at(f)); f.setText(text); f.onEditorAction(EditorInfo.IME_ACTION_DONE); idle(16) }
}

class RefusalTest : RefusalChecks() {
    @Test fun nothingToUndoStopsTheKey() {
        val k = key("undo"); tap(at(k)); assertEquals(Refusal.Kind.END, shown().kind); assertEquals("Nothing to undo", strip())
        on(60); assertTrue("it went the way undo goes: ${k.translationX}", k.translationX < -d); assertFalse("no mistake, so not red", isIn(Ui.theme.signal, box(k))); picture("no-undo")
        idle(600); assertEquals(0f, k.translationX, 0f); assertNull(no.showing); assertEquals(View.GONE, no.visibility)
        val r = key("redo"); tap(at(r)); on(60); assertTrue(r.translationX > d); assertTrue("bar", isIn(Ui.theme.text, box(r)))
        // the next touch ends it, with the key where it was
        val f = finger().down(at(key("write"))); assertNull(no.showing); assertEquals(0f, r.translationX, 0f); f.up()
    }

    @Test fun pulledPastTheEndItIsRefusedOnce() {
        given("one"); val (x, y) = at(key("undo")); val f = finger().down(x to y).to(x + 60 * d to y, 4); idle(200)
        var times = 0; var was: Refusal? = null
        repeat(20) { i -> f.move(0 to (x + (90 + 14 * i) * d to y)); idle(100); no.showing.let { if (it != null && it !== was) times++; was = it ?: was } }
        f.up(); assertEquals(1, times)
    }

    @Test fun whatIsTypedWrongIsStruckOutBesideWhatFits() {
        press("tools"); idle(300); press("width"); idle(300)
        val was = page.caliperWidth(); put("calipers' width", "wide"); val f = key("calipers' width") as EditText
        assertEquals("the field has what it had", was, f.text.toString()); val r = shown(); assertEquals("wide", r.typed); assertEquals("a number, such as 5 cm", r.right); assertTrue(strip(), strip().startsWith("A width is a number"))
        on(400); val under = no.rectOf(f)!!.let { RectF(it.left, it.bottom + 4 * d, it.left + 300 * d, it.bottom + 40 * d) }
        assertTrue("struck out in red", isIn(Ui.theme.signal, under)); assertTrue("and a blue triangle", isIn(Ui.theme.link, under)); picture("no-typed")
        idle(3600); assertNull(no.showing)
        // right this time: nothing is refused
        put("calipers' width", "5 cm"); assertNull(no.showing)
    }

    @Test fun aSettingOutOfItsRangeSaysTheRange() {
        press("settings"); idle(300); press("fit to you"); idle(300); val had = page.get("sound-volume"); put("sound, typed", "900")
        assertEquals(had, page.get("sound-volume")); assertEquals("a whole number from 0 to 100", shown().right); assertEquals("900", shown().typed); on(300); picture("no-range")
    }

    @Test fun whatIsMissingIsPointedTo() {
        press("page"); idle(300); press("export"); idle(300); pressIn("save as pdf"); assertEquals(Refusal.Kind.FIRST, shown().kind)
        // pressIn lets some time go by: asked again to see it from the start
        tap(at(key("save as pdf"))); val paper = key("paper"); on(100); assertFalse("not there yet", isIn(Ui.theme.link, box(paper))); assertTrue("red where it was asked", isIn(Ui.theme.signal, box(key("save as pdf"))))
        on(250); picture("no-pdf-going"); on(500); assertTrue("a blue frame", isIn(Ui.theme.link, box(paper))); picture("no-pdf")
        tap(at(paper)); assertNull(no.showing); idle(300); assertNotNull(find("a page without end"))
    }

    @Test fun nothingChosenPointsToSelect() {
        press("text"); idle(300); pressIn("bold")
        assertEquals(Refusal.Kind.FIRST, shown().kind); on(700); assertTrue(isIn(Ui.theme.link, box(key("select")))); picture("no-bold")
    }

    @Test fun whereAShapeIsOpenIsShown() {
        press("draw"); val ring = (0..60).map { val a = 0.3 + (2 * PI - 0.6) * it / 60; onPage(((300 + 90 * cos(a)) * d).toFloat(), ((400 + 90 * sin(a)) * d).toFloat()) }
        ink(*ring.toTypedArray()); wait("the drawing") { !page.waiting }; penAway(); idle(300)
        press("fill"); ink(onPage(300 * d, 400 * d)); wait("the answer") { no.showing != null }; assertTrue(page.document.items.none { it is dev.voidfemme.hone.core.DocFigure && it.strokes.any(Fills::isFill) })
        // the opening is at the ring's right, 53 dp from end to end
        val g = shown().cure!!.on(no)!!; val (x, y) = onPage(386 * d, 400 * d)
        assertTrue("$g, the gap at $x $y", abs(g.centerX() - x) < 14 * d && abs(g.centerY() - y) < 10 * d); assertTrue("${g.height() / d}", g.height() / d in 40f..90f)
        on(700); assertTrue(isIn(Ui.theme.link, RectF(g).apply { inset(-14 * d, -14 * d) })); picture("no-fill")
        // it goes with the page
        val was = g.centerY(); page.scrollBy(40f); idle(32); val now = shown().cure!!.on(no); if (page.scrolled > 0) assertEquals(was - page.scrolled, now!!.centerY(), 1f)
        // nothing drawn there at all: only the place is marked
        idle(3000); penAway(); ink(onPage(600 * d, 900 * d)); wait("the answer") { no.showing != null }; assertNull(shown().cure)
    }

    @Test fun aLockedLayerPointsToItsLock() {
        given("one two"); page.lockLayer(dev.voidfemme.hone.core.Layers.TEXT, true); idle(300); val ids = page.document.words.map { it.id }.toSet()
        page.style(ids) { it.copy(bold = true) }; assertEquals(Refusal.Kind.FIRST, shown().kind); on(700); assertTrue(isIn(Ui.theme.link, box(key("tools")))); assertFalse(page.document.words.any { it.style.bold })
        // with tools out, its own key for them
        press("tools"); idle(300); page.style(ids) { it.copy(bold = true) }; on(700); assertTrue(isIn(Ui.theme.link, box(key("layers"))))
    }

    @Test fun turnedOffItIsOnlySaid() {
        press("settings"); idle(300); press("fit to you"); idle(300); pressIn("show what went wrong"); assertEquals("off", page.get("show-refusals"))
        press("undo"); assertEquals("Nothing to undo", strip()); assertNull(no.showing); assertEquals(0f, key("undo").translationX, 0f)
    }

    @Test fun withAnimationsOffNothingTravels() {
        fun scale(v: Float) = org.robolectric.shadows.ShadowValueAnimator::class.java.getDeclaredMethod("setDurationScale", Float::class.javaPrimitiveType).apply { isAccessible = true }.invoke(null, v)
        press("page"); idle(300); press("export"); idle(300); scale(0f)
        try {
            val k = reach("save as pdf"); tap(at(k)); on(16); assertEquals(0f, k.translationY, 0f); assertTrue("the way on shows at once", isIn(Ui.theme.link, box(key("paper"))))
            idle(3000); val u = key("undo"); tap(at(u)); on(16); assertEquals(0f, u.translationX, 0f); assertTrue(isIn(Ui.theme.text, box(u)))
        } finally { scale(1f) }
    }

    @Test fun whatFailedStaysToBeRead() {
        page.openLink("hone:doc-999999"); if (no.showing == null) page.host.failed("Couldn't save: no room")
        assertEquals(Refusal.Kind.FAILED, shown().kind); on(100); val said = views().filterIsInstance<Shell.Strip>().single().said; assertTrue(isIn(Ui.theme.signal, box(said))); picture("no-saved")
        idle(8000); assertTrue("still there", strip().isNotEmpty()); idle(9000); assertEquals("", strip())
    }

    /** The names that cures go by are really on screen, and each sound is really there. */
    @Test fun whereToGoIsThere() {
        for ((n, s) in listOf("select" to Spot.SELECT, "paper" to Spot.PAPER, "layers" to Spot.LAYERS, "letters" to Spot.LETTERS, "table" to Spot.table(page), "bars" to Spot.bars(page))) assertNotNull(n, s.on(no))
        for (s in Refusals.Sound.entries) page.activity.assets.open("sounds/${s.file}.wav").use { assertTrue(it.available() > 1000) }
    }

    /** It takes no touches and is not there for a screen reader, which is told by the strip. */
    @Test fun itIsInNobodysWay() {
        press("undo"); assertNotNull(no.showing); assertFalse(no.isClickable); assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, no.importantForAccessibility)
        press("tools"); idle(300); assertTrue(drawer!!.open)
    }
}

/** On its side, at night, for the left hand. */
@Config(qualifiers = OnScreen.SIDEWAYS)
class RefusalSidewaysTest : RefusalChecks() {
    override fun before(prefs: Prefs) { prefs.leftHanded = true; prefs.theme = Theme.presets.first { it.second.dark }.second }
    @Test fun theSameAtNightForTheLeftHand() {
        press("page"); idle(300); press("export"); idle(300); val k = reach("save as pdf"); tap(at(k)); on(300); picture("no-night-going"); on(600); assertTrue(isIn(Ui.theme.link, box(key("paper")))); picture("no-night")
        press("undo"); on(60); assertTrue(key("undo").translationX < 0)
    }
}

/** A pivot's tip where it can't be joined. */
class RefusalPivotTest : WithInstruments() {
    private val no get() = (key("undo").parent as Shell).refusals
    @Test fun aTakenDotAndALoopAreShownWhereTheyAre() {
        val a = pivot(Vec2(260f, 500f)); val b = pivot(Vec2(400f, 480f)); val c = pivot(Vec2(300f, 700f)); drag(chain.tip(a), b.centre.value)
        assertEquals(b.id, a.next); idle(400); drag(chain.tip(c), b.centre.value + Vec2(4f, 4f))
        val r = no.showing; assertNotNull("said: ${views().filterIsInstance<Shell.Strip>().single().said.text}", r); assertEquals(Refusal.Kind.WRONG, r!!.kind); assertTrue(r.why, r.why.startsWith("Another tip"))
        val s = r.at!!.on(no)!!; assertTrue(r.at!!.round); near(chain.tip(c), Vec2(s.centerX() / d, s.centerY() / d)); idle(100); picture("no-pivot")
    }
}
