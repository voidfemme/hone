package dev.voidfemme.hone

import android.view.accessibility.AccessibilityNodeInfo
import dev.voidfemme.hone.core.ColourCompass
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The compass worked by touch, wherever a colour can be picked. */
abstract class Picking : Drawers() {
    protected fun disc() = key("colour compass")
    /** The spot on the disc at [hour], [light]. */
    protected fun spot(hour: Double, light: Double): Pair<Float, Float> {
        val r = ColourCompass.reach(light) / ColourCompass.SIZE; val a = hour / 6 * PI
        return at(disc(), (0.5 + r * sin(a)).toFloat(), (0.5 - r * cos(a)).toFloat())
    }
    protected fun along(name: String, f: Float): Pair<Float, Float> { val v = key(name); val k = 10 * d / v.width; return at(v, k + f * (1 - 2 * k), 0.8f) }
    protected fun hex(c: Int?) = c?.let { HexColor.format(it) }
    protected fun typed(name: String) = (key("$name colour") as FieldRow).text.toString()

    protected fun drawing(x: Float = 300f, y: Float = 300f): String {
        val had = figures.size; press("draw")
        val (l, t) = onPage(x * d, y * d); val r = l + 120 * d; val b = t + 80 * d
        ink(l to t, r to t, r to b, l to b, l to t + 6 * d)
        wait("the drawing") { figures.size == had + 1 }; press("write"); penAway(); idle(300)
        return dev.voidfemme.hone.core.Flow.figureKey(figures.last().strokes)
    }
    protected fun choose(key: String) {
        press("select"); val b = page.shownWords.first { it.key == key }.box; val (x, y) = onPage(b.left + 1, b.centerY()); pen().down(x to y).up(); idle()
        press("write"); penAway(); idle(200); assertEquals(setOf(key), page.selection)
    }
}

class ColourPickerTest : Picking() {
    private fun tools() { pull("tools", 3); idle(300); pressIn("pick another colour") }

    @Test fun aColourForNewDrawings() {
        given("a page"); drawing()
        pull("tools", 3); idle(300); pressIn("draw in: green")
        assertNull("it is folded away until it is asked for", find("colour compass"))
        pressIn("pick another colour"); assertTrue(key("pick another colour").isSelected); picture("compass-tools")
        val was = page.settings.drawInk!!

        val f = finger().down(spot(8.0, 0.5)).to(spot(9.1, 0.42), 6)
        assertEquals("nothing is set under a moving finger", was, page.settings.drawInk)
        assertNotEquals("but the figures go with it", hex(was), typed("another"))
        f.up(); idle(100)
        val s = ColourCompass.of(was).strength
        val teal = ColourCompass.argb(9.0, s, ColourCompass.lightOf(4))
        assertEquals("settled on blue-green, the fifth field out", hex(teal), hex(page.settings.drawInk)); assertEquals(hex(teal), typed("another"))

        finger().down(along("strength", 0.3f)).to(along("strength", 0.8f)).up(); idle(100)
        assertEquals(hex(ColourCompass.argb(9.0, 0.8, ColourCompass.lightOf(4))), hex(page.settings.drawInk))
        picture("compass-tools-picked")

        tap(at(key("back to the colour it was"), 0.75f)); assertNotEquals("now is no key", was, page.settings.drawInk)
        tap(at(key("back to the colour it was"), 0.25f)); assertEquals(hex(was), hex(page.settings.drawInk))
        pressIn("use ${hex(Ui.theme.doodleInk)}"); assertEquals(hex(Ui.theme.doodleInk), hex(page.settings.drawInk))
        typeInto("another colour", "#112233"); assertEquals("#112233", hex(page.settings.drawInk)); assertNotNull(find("colour compass"))
        pressIn("draw in: red"); assertEquals("the keys move it too", "#d84343", typed("another"))
        pressIn("pick another colour"); assertNull(find("colour compass"))
    }

    @Test fun lettingGoElsewhereAndSettlingOff() {
        tools(); val was = page.settings.drawInk
        finger().down(spot(2.0, 0.5)).to(spot(5.0, 0.3)).cancel(); idle(100)
        assertEquals("a touch taken away changes nothing", was, page.settings.drawInk); assertEquals(hex(Ui.theme.doodleInk), typed("another"))
        tap(at(disc(), 0.03f, 0.03f)); assertEquals("the corner is not the disc", was, page.settings.drawInk)
        page.snapping = false
        tap(spot(4.5, 0.61)); val p = ColourCompass.of(page.settings.drawInk!!)
        assertEquals(0.61, p.light, 0.02)
        finger().down(spot(4.5, 0.6)).to(spot(4.5, -0.3)).up(); assertEquals("past the rim is black", "#000000", hex(page.settings.drawInk))
        tap(spot(4.5, 0.6))
        val q = ColourCompass.of(page.settings.drawInk!!); assertEquals("and back from black as it was", p.strength, q.strength, 0.02)
    }

    /** What is painted at a spot of [v], as #rrggbb. */
    private fun painted(v: android.view.View, x: Float, y: Float): String? {
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
        return hex(b.getPixel(x.toInt(), y.toInt())).also { b.recycle() }
    }

    @Test fun theHandleIsTheColour() {
        for (night in listOf(false, true)) {
            page.setNight(night); tools(); val v = disc(); val out = (ColourCompass.reach(ColourCompass.lightOf(3)) / ColourCompass.SIZE * v.width).toFloat()
            val f = finger().down(spot(1.0, 0.9)).to(spot(3.0, 0.5))
            val x = v.width / 2f + out; val y = v.height / 2f
            assertEquals("while it moves", typed("another"), painted(v, x, y))
            assertEquals("its outline", hex(Ui.theme.text), painted(v, x, y - 14f * d))
            assertEquals("the pivot", typed("another"), painted(v, v.width / 2f, v.height / 2f)); assertEquals("the hand between them", typed("another"), painted(v, v.width / 2f + out / 2, y))
            f.up(); val s = key("strength"); tap(along("strength", 0.5f))
            assertEquals("on the ruler too", typed("another"), painted(s, 10 * d + 0.5f * (s.width - 20 * d), s.height - 12 * d))
            press("tools"); idle(300); page.set("draw-ink", "theme")
        }
    }

    @Test fun theArrowPointsAtTheColour() {
        page.setNight(true); tools(); tap(spot(3.0, 0.5)); val v = disc(); val u = v.width / ColourCompass.SIZE.toFloat(); val m = v.width / 2f
        val far = ((ColourCompass.RING_IN + ColourCompass.RING_OUT) / 2).toFloat() * u
        assertEquals("in the ring, over its column", typed("another"), painted(v, m + far, m)); assertEquals("and only there", "#00000000", painted(v, m, m + far))
        val light = ColourCompass.of(page.settings.drawInk!!).light
        val (x, y) = at(v, 0f, 0f)
        finger().down(x + m + far to y + m).to(x + m + far * 0.8f to y + m + far * 0.6f).to(x + m to y + m + far).up(); idle(100)
        val now = ColourCompass.of(page.settings.drawInk!!); assertEquals("dragged round to violet", 6.0, now.turn, 0.1); assertEquals("no darker for it", light, now.light, 0.01)
        assertEquals(typed("another"), painted(v, m, m + far)); assertEquals("#00000000", painted(v, m + far, m)); picture("compass-ring")
    }

    @Test fun aHardColourGetsAnOutline() {
        for ((_, t) in Theme.presets) {
            for (c in listOf(t.drawer, t.page, t.surface)) assertTrue("the drawer's own colour is outlined, so it shows", Theme.contrast(t.edgeFor(HexColor.withAlpha(c, 0xff))!!, t.drawer) >= 3)
            for (c in listOf(-1, 0xff000000.toInt(), 0xff239494.toInt(), t.page, t.text)) assertTrue("the ring is seen round it", Theme.contrast(t.ringFor(c), c) >= 3)
        }
        assertNull("one that stands out has none", Theme.BAUHAUS.edgeFor(0xff1e4fa3.toInt()))
        assertEquals("words that are faint themselves are no outline", 0xff000000.toInt(), Theme.BAUHAUS.copy(text = 0xffe0ddd0.toInt()).edgeFor(-1))
    }

    @Test fun aColourOutOfBlack() {
        tools(); assertEquals("#141414", typed("another")); picture("compass-from-black")
        tap(spot(4.0, 0.5)); assertTrue("one touch gives a colour", ColourCompass.of(page.settings.drawInk!!).strength > 0.5); assertEquals(4.0, ColourCompass.of(page.settings.drawInk!!).turn, 0.1)
        tap(at(key("back to the colour it was"), 0.25f)); assertEquals("#141414", hex(page.settings.drawInk))
        disc().performAccessibilityAction(R.id.colour_lighter, null); assertEquals("lighter, and still grey", 0.0, ColourCompass.of(page.settings.drawInk!!).strength, 0.0)
        tap(along("strength", 0f)); tap(spot(4.0, 0.5)); assertEquals("a grey, where no strength was asked for", 0.0, ColourCompass.of(page.settings.drawInk!!).strength, 0.0)
    }

    @Test fun withoutTouch() {
        tools(); pressIn("draw in: blue"); val v = disc()
        fun light() = ColourCompass.of(page.settings.drawInk!!).light
        fun hour() = ColourCompass.of(page.settings.drawInk!!).turn
        val info = v.createAccessibilityNodeInfo()
        assertTrue(info.stateDescription.toString(), info.stateDescription!!.startsWith("blue, light "))
        val h = hour(); v.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null); assertTrue(hour() > h)
        val l = light(); v.performAccessibilityAction(info.actionList.first { it.label == "lighter" }.id, null); assertTrue(light() > l)
        val m = light(); v.performAccessibilityAction(info.actionList.first { it.label == "darker" }.id, null); assertTrue(light() < m)
        val s = key("strength").createAccessibilityNodeInfo().rangeInfo.current; key("strength").performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null)
        assertEquals(s - 5, key("strength").createAccessibilityNodeInfo().rangeInfo.current, 0f)
        for (n in listOf("strength", "back to the colour it was", "pick another colour")) assertTrue("$n is large enough", key(n).height >= 47 * d)
    }

    @Test fun aColourOfTheTheme() {
        pull("settings", 5); idle(300)
        pressIn("pick page colour"); assertNotNull(find("how solid")); assertNull("not about a page", views().firstOrNull { it is ColourSquare })
        pressIn("pick selected colour"); assertFalse(key("pick page colour").isSelected); assertEquals("one at a time", 1, views().count { it is ColourDisc })
        picture("compass-theme")
        val was = Ui.theme.selection
        finger().down(along("how solid", 0.3f)).to(along("how solid", 0.6f)).up(); idle(100)
        assertEquals(153, HexColor.alpha(Ui.theme.selection)); assertEquals("only how solid it is", was and 0xffffff, Ui.theme.selection and 0xffffff)
        assertNotNull("it stays out", find("colour compass"))
        reach("colour compass"); tap(spot(0.0, 0.5)); assertEquals(153, HexColor.alpha(Ui.theme.selection))
        assertEquals("kept", Ui.theme, page.settings.theme)
        pressIn("theme: Bauhaus"); assertEquals("the preset shows in it", hex(Theme.BAUHAUS.selection), typed("selected"))
        reach("back to the colour it was"); picture("compass-theme-lower")
    }

    @Test fun aDrawingsColour() {
        val k = drawing(); val other = drawing(300f, 460f); choose(k); val id = page.selectedItems()[0].id
        fun f() = figures.first { it.id == id }.strokes[0].tags[Tags.INK]?.toInt()
        press("colour"); idle(100); press("drawing: orange"); picture("compass-blade-closed")
        press("pick another colour"); idle(200); picture("compass-blade")
        val f = finger().down(spot(8.0, 0.3)).to(spot(6.0, 0.36), 6); assertEquals(0xffe08a1e.toInt(), f()); f.up(); idle(200)
        val violet = f()!!; assertEquals(ColourCompass.argb(6.0, ColourCompass.of(0xffe08a1e.toInt()).strength, ColourCompass.lightOf(4)), violet)
        assertNotNull("it stays out", find("colour compass")); picture("compass-blade-picked")
        tap(along("strength", 1f)); assertNotEquals(violet, f())
        press("undo"); idle(200); assertEquals("one step for each", hex(violet), hex(f())); assertEquals("and it follows", hex(violet), typed("another"))
        press("undo"); idle(200); assertEquals("#e08a1e", hex(f()))
        assertEquals("the other is as it was", null, figures.first { it.id != id }.strokes[0].tags[Tags.INK]); assertTrue(other.isNotEmpty())
        press("pick another colour"); idle(100); assertNull(find("colour compass")); assertFalse(page.pickingColour)
    }
}

/** Sideways there is little height: the compass still fits under the keys. */
@Config(qualifiers = OnScreen.SIDEWAYS)
class ColourPickerSidewaysTest : Picking() {
    @Test fun aDrawingsColour() {
        choose(drawing(500f, 200f)); press("colour"); idle(100); press("pick another colour"); idle(200); picture("compass-sideways")
        tap(spot(9.0, 0.5)); idle(200); assertEquals(ColourCompass.lightOf(3), ColourCompass.of(figures[0].strokes[0].tags[Tags.INK]!!.toInt()).light, 0.01)
    }
}

/** At night, with large text and the left hand. */
@Config(qualifiers = OnScreen.UPRIGHT, fontScale = 1.6f)
class ColourPickerLargeTest : Picking() {
    override fun before(prefs: Prefs) { prefs.leftHanded = true }
    @Test fun looks() {
        page.setNight(true); val k = drawing(); given("night")
        pull("tools", 3); idle(300); pressIn("draw in: blue"); pressIn("pick another colour"); idle(200); picture("compass-large-night")
        for (v in views()) if (v is WordKey || v is ColourSquare) assertTrue("${v.contentDescription} is large enough", v.height >= 47 * d && v.width >= 47 * d)
        pull("settings", 5); idle(300); pressIn("pick round the page colour"); idle(200); picture("compass-large-theme"); press("settings"); idle(300)
        choose(k); press("colour"); idle(100); press("pick another colour"); idle(200); picture("compass-large-blade")
    }
}
