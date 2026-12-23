package dev.voidfemme.hone

import android.widget.EditText
import android.widget.TextView
import dev.voidfemme.hone.core.Locus
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** The experiment that reads the instruments' lines of construction and keeps them, by touch. */
class ReadTest : Drawers() {
    private val engine get() = page.apparatus.engine
    private val chain get() = page.pivots.chain
    private fun px(v: Vec2) = v.x * d to v.y * d
    private fun drag(a: Vec2, b: Vec2) { val t = finger().down(px(a)); for (i in 1..30) t.move(0 to px(a.lerp(b, i / 30f))); idle(96); t.up(); idle(800) }
    private fun touch(v: Vec2) { tap(px(v)); idle(300) }
    private fun turnOn() { press("tools"); idle(200); press("width"); idle(200); pressIn("read construction"); assertTrue(page.settings.readConstruction); press("tools"); idle(300) }
    private fun pivot(at: Vec2) = chain.pivots.size.let { n -> drag(at(key("pivot supply")).let { Vec2(it.first / d, it.second / d) }, at); assertEquals(n + 1, chain.pivots.size); chain.pivots.last() }
    /** A place on a pivot's circle away from its arrow. */
    private fun on(p: dev.voidfemme.hone.core.apparatus.ChainPivot, turn: Float = 2.4f) = p.centre.value + Vec2.fromAngle(chain.angle(p) + turn) * chain.radius(p)
    private fun says(t: String) = views().filterIsInstance<TextView>().any { t in it.text.toString() }
    private fun kept() = page.construction().last { it.key.startsWith("kept ") }.locus as Locus.Circle
    private fun type(name: String, t: String) { (key(name) as EditText).let { it.requestFocus(); it.setText(t); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }; idle(300) }

    @Test fun offUntilItIsTurnedOn() {
        assertFalse(page.settings.readConstruction)
        val p = pivot(Vec2(420f, 500f)); touch(on(p))
        assertNull(page.readKey); assertNull(find("keep it as a construction line")); assertTrue(page.construction().isEmpty())
        press("tools"); idle(200); press("width"); idle(200); reach("read construction"); picture("read-switch")
    }

    @Test fun aCircleIsReadFollowedKeptInkedAndTakenAway() {
        turnOn()
        val p = pivot(Vec2(420f, 500f)); val q = pivot(Vec2(500f, 520f))
        touch(on(p)); assertEquals("pivot ${p.id}", page.readKey); assertTrue(says("radius")); picture("read-circle")
        press("measures"); idle(100); assertTrue(says("All the way round")); assertTrue(says("Meets other construction: at 2 places")); picture("read-measures")
        press("read in mm"); assertTrue(says(" mm"))
        // the reading goes with the part
        val before = views().filterIsInstance<TextView>().first { "radius" in it.text }.text.toString()
        val t = chain.tip(p); drag(t, t + (t - p.centre.value).normalized() * 60f)
        assertTrue(says("radius")); assertFalse(says(before)); assertEquals("nothing was drawn", 0, figures.size)
        // kept: there, exactly, and still nothing drawn
        press("keep it as a construction line"); idle(300)
        assertEquals(1, page.document.kept.size); assertEquals(0, figures.size)
        assertEquals(chain.radius(p), kept().r, 0.05f); assertEquals(0f, kept().c.distanceTo(p.centre.value), 0.05f)
        picture("read-kept")
        drag(p.centre.value, Vec2(300f, 900f)); drag(q.centre.value, Vec2(500f, 900f))
        val c = kept(); assertEquals(0f, c.c.distanceTo(Vec2(420f, 500f)), 12f)
        assertTrue("nothing hides or marks it: thin dashes", page.keptShown.size == 1); page.readKey = null; idle(200); picture("read-dashes"); touch(c.c + Vec2.fromAngle(-1.2f) * c.r)
        assertNotNull(page.readKept())
        // it goes with the page
        val was = c.c.y; val (x, y) = onPage(20 * d, 300 * d); given((1..160).joinToString(" ") { "word" })
        val from = page.scrolled; finger().down(x to y).to(x to y - 90 * d).up(); idle(1500)
        assertTrue(page.scrolled != from); assertEquals(was - (page.scrolled - from) / d, kept().c.y, 0.1f); page.scrollBy(from - page.scrolled); idle(300)
        // inked, it is that circle
        touch(kept().let { it.c + Vec2.fromAngle(-1.2f) * it.r }); assertNotNull(find("take this line away"))
        press("draw it in ink"); wait("the ink") { figures.size == 1 }; idle(300)
        val ink = page.drawnShapes(emptySet())!!.circles.single()
        assertTrue(ink.whole); assertEquals(kept().r, ink.r, 0.2f); assertEquals(0f, ink.c.distanceTo(kept().c), 0.3f)
        press("undo"); idle(300); assertEquals(0, figures.size); assertEquals(1, page.document.kept.size)
        if (page.readKey == null) touch(kept().let { it.c + Vec2.fromAngle(-1.2f) * it.r })
        press("change"); idle(100); type("its radius", "2 cm"); assertEquals(2.0, kept().r * d * page.mmPerPx() / 10, 0.01); picture("read-change")
        type("its radius", "wide"); assertEquals(2.0, kept().r * d * page.mmPerPx() / 10, 0.01)
        press("take this line away"); idle(300); assertTrue(page.document.kept.isEmpty()); assertNull(page.readKey)
        press("undo"); idle(300); assertEquals(1, page.document.kept.size)
    }

    @Test fun hiddenShownSavedAndSwitchedOff() {
        turnOn(); val p = pivot(Vec2(420f, 500f)); touch(on(p)); press("keep it as a construction line"); idle(300)
        press("hide all construction lines"); idle(200); assertTrue(page.keptShown.isEmpty()); assertNull(page.readKey)
        press("tools"); idle(200); press("width"); idle(200); pressIn("show the lines kept"); assertEquals(1, page.keptShown.size)
        val was = page.document.kept; idle(1500)
        wait("it to be saved") { PageStoreRead.kept(page) == was }
        pressIn("read construction"); assertTrue("off: neither seen nor settled on, but not lost", page.keptShown.isEmpty()); assertEquals(1, page.document.kept.size)
        pressIn("read construction")
        pressIn("take all kept lines away"); assertEquals("once only asks", 1, page.document.kept.size)
        pressIn("take all kept lines away"); assertTrue(page.document.kept.isEmpty())
    }

    @Test fun theInstrumentSettlesOnAKeptLine() {
        turnOn(); val p = pivot(Vec2(420f, 500f)); touch(on(p)); press("keep it as a construction line"); idle(300)
        val c = kept().c; drag(p.centre.value, Vec2(300f, 950f)); page.readKey = null; idle(300)
        drag(engine.pivot.value, c + Vec2(5f, -4f)); assertEquals(Shape.B, engine.mode)
        assertEquals("the dot is on its middle", 0f, engine.pivot.value.distanceTo(c), 0.5f)
        // the apparatus's own circle, and a tap beside everything ends it
        val r = engine.kin.tipDistance(engine.currentPose())
        if (engine.compass) { touch(engine.pivot.value + Vec2.fromAngle(engine.kin.tip(engine.currentPose()).let { (it - engine.pivot.value).angle() } + 2.2f) * r); assertNotNull(page.readKey) }
        else { touch(c + Vec2.fromAngle(1f) * kept().r); assertNotNull(page.readKey) }
        tap(onPage(40 * d, 1000 * d)); idle(300); assertNull(page.readKey)
    }

    @Test fun aChainsCurve() {
        turnOn(); val a = pivot(Vec2(400f, 500f)); val b = pivot(Vec2(520f, 700f))
        drag(chain.tip(a), b.centre.value); assertTrue(chain.isGear(b))
        val f = page.construction().first { it.key.startsWith("curve") }; val l = f.locus as Locus.Chain
        val others = page.construction().filter { it.key != f.key } ; val s = page.surface
        val spot = l.points(4f).first { q -> others.all { it.locus.distance(q) > 20f } && chain.pivots.all { p -> p.centre.value.distanceTo(q) > 50f && chain.tip(p).distanceTo(q) > 40f && chain.numberAt(p).distanceTo(q) > 40f } && kotlin.math.abs(b.centre.value.distanceTo(q) - chain.ring(b)) > 24f && chain.links().all { it.at.distanceTo(q) > 24f } &&
            q.x * d in s.left + 40 * d..s.right - 40 * d && q.y * d in s.top + 40 * d..s.bottom - 40 * d }
        touch(spot); assertEquals(f.key, page.readKey)
        press("measures"); idle(100); assertTrue(says("Closes after")); picture("read-chain")
        press("keep it as a construction line"); idle(300); assertTrue(page.document.kept.single().locus is Locus.Chain)
        // put away while it is read: a kept line is not the part's
        press("tools"); idle(200); press("width"); idle(200); pressIn("put all pivots back"); press("tools"); idle(300); assertNotNull(page.read()); picture("read-chain-kept")
    }

    @Test fun whatIsReadGoesWithItsPart() {
        turnOn(); val p = pivot(Vec2(420f, 500f)); touch(on(p)); assertNotNull(page.readKey)
        page.pivots.putAllAway(); idle(300); assertNull(page.readKey); assertNull(find("keep it as a construction line"))
        val q = pivot(Vec2(420f, 500f)); touch(on(q)); screen.get().onBackPressedDispatcher.onBackPressed(); idle(300); assertNull(page.readKey)
    }

    @Test fun theLineBetweenTheLegs() {
        turnOn(); val o = engine.pivot.value; drag(o, Vec2(420f, 600f))
        fun leg(i: Int) = engine.barPolygon(i).let { p -> p.reduce { a, b -> a + b } / p.size.toFloat() }
        for (i in 0..1) { val g = leg(i); drag(g, g + (g - engine.pivot.value).normalized() * 130f) }
        val l = page.construction().first { it.key == "legs" }.locus as Locus.Line
        page.readKey = "legs"; idle(300); assertTrue(says("level")); picture("read-legs")
        press("keep it as a construction line"); idle(300)
        val k = page.construction().last().locus as Locus.Line; assertEquals(0f, k.a.distanceTo(l.a) + k.b.distanceTo(l.b), 0.1f)
        press("change"); idle(100); type("its length", "3 cm"); assertEquals(30.0, (page.construction().last().locus.length * d * page.mmPerPx()), 0.1)
    }

    @Test fun onPaperItStaysOnItsSheet() {
        turnOn(); page.setPaper(page.paperSizes().first().let { dev.voidfemme.hone.core.PageSetup(it.name, it.widthMm, it.heightMm) }); idle(1000); assertNotNull(page.document.meta.page)
        val p = pivot(Vec2(420f, 500f)); touch(on(p)); press("keep it as a construction line"); idle(300)
        assertEquals(chain.radius(p), kept().r, 0.05f); assertEquals(0f, kept().c.distanceTo(p.centre.value), 0.05f)
        val y = kept().c.y; page.scrollBy(100 * d); idle(300); assertEquals(y - page.scrolled / d, kept().c.y, 0.1f)
        assertTrue(says("radius")); picture("read-paper")
    }

    @Test @Config(qualifiers = SIDEWAYS) fun sideways() {
        turnOn(); val p = pivot(Vec2(600f, 350f)); touch(on(p)); press("measures"); idle(100); picture("sideways-read")
        press("keep it as a construction line"); idle(300); picture("sideways-read-kept")
    }
}

/** At night, with large text and the left hand. */
@Config(qualifiers = OnScreen.UPRIGHT, fontScale = 1.6f)
class ReadLargeTest : Drawers() {
    override fun before(prefs: Prefs) { prefs.leftHanded = true; prefs.readConstruction = true }
    @Test fun looks() {
        page.setNight(true)
        val s = at(key("pivot supply")); finger().down(s).to(330 * d to 500 * d, 30).up(); idle(800)
        val p = page.pivots.chain.pivots.single(); val a = p.centre.value + Vec2.fromAngle(page.pivots.chain.angle(p) + 2.4f) * page.pivots.chain.radius(p)
        tap(a.x * d to a.y * d); idle(300); press("keep it as a construction line"); idle(300); press("measures"); idle(100); picture("large-read")
        for (v in views()) if (v is WordKey) assertTrue("${v.contentDescription} is large enough", v.height >= 47 * d && v.width >= 47 * d)
    }
}

/** The page's own file, read again. */
private object PageStoreRead {
    fun kept(page: HonePage) = runCatching {
        val f = java.io.File(page.activity.filesDir, "").walk().first { it.name == "${page.document.id}.json" }
        dev.voidfemme.hone.core.KeptLines.decode(org.json.JSONObject(dev.voidfemme.hone.core.Packed.read(f)).optString("kept"))
    }.getOrNull()
}
