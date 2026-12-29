package dev.voidfemme.hone

import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Kept
import dev.voidfemme.hone.core.Palette
import dev.voidfemme.hone.core.Palettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Colours kept in palettes, by touch: while one is picked, and in tools. */
abstract class Keeping : Picking() {
    protected val yellow = 0xfff5c518.toInt(); protected val red = 0xffd4281c.toInt(); protected val teal = 0xff239494.toInt(); protected val brown = 0xff8a4b2a.toInt()
    protected val garden = Palettes(listOf(Palette("Garden", listOf(Kept(yellow), Kept(red, "the good red"), Kept(teal), Kept(brown))), Palette("harbour", listOf(Kept(0xff1e4fa3.toInt()), Kept(-1)))))
    protected val kept get() = page.settings.palettes
    protected fun words(name: String) = (key(name) as FieldRow).text.toString()
    protected fun named(name: String = "name of the colour", s: String) = wait("the name $s, not ${words(name)}") { words(name) == s }
    protected fun picker() { pull("tools", 3); idle(300); pressIn("pick another colour"); idle(200) }
    protected fun list() { pull("tools", 4); idle(300) }
}

class PalettesPageTest : Keeping() {
    @Test fun namedAndKeptWhilePicking() {
        picker(); typeInto("another colour", "#239494"); named(s = "Java"); assertFalse(key("keep the colour").isSelected)
        pressIn("keep the colour"); assertEquals(listOf(Palette("palette 1", listOf(Kept(teal)))), kept.all); assertTrue(key("keep the colour").isSelected)
        pressIn("keep the colour"); assertEquals("once", 1, kept.current!!.colours.size)
        typeInto("name of the colour", "deep water"); assertEquals("kept already, so it is called that at once", "deep water", kept.current!!.colours[0].name)
        typeInto("name of the colour", ""); assertNull(kept.current!!.colours[0].name); named(s = "Java")

        typeInto("another colour", "#d4281c"); assertNotEquals("Java", words("name of the colour")); typeInto("name of the colour", "the good red")
        pressIn("keep the colour"); assertEquals("named, then kept", Kept(red, "the good red"), kept.current!!.colours[1]); picture("palettes-picking")
        pressIn("use #239494"); assertEquals("taken from it", "#239494", hex(page.settings.drawInk)); named(s = "Java"); assertTrue(key("keep the colour").isSelected)
        pressIn("use the good red"); assertEquals("the good red", words("name of the colour"))

        pressIn("new palette"); assertEquals(1, kept.now); assertFalse(key("keep the colour").isSelected); assertNull("its colours show, not the other's", find("use the good red"))
        pressIn("keep the colour"); assertEquals(listOf(red), kept.current!!.colours.map { it.argb }); pressIn("palette: palette 1"); assertEquals(0, kept.now); assertNotNull(find("use #239494"))
        assertEquals("read back as they are", kept, Prefs(page.activity).palettes)
    }

    @Test fun namesThatWereChanged() {
        picker(); for ((c, n) in listOf("#006383" to "Courtesan Silk", "#850e04" to "Dark Red")) { typeInto("another colour", c); named(s = n) }
    }

    @Test fun aNameHalfTypedStaysWithItsColour() {
        page.settings.palettes = garden; picker(); typeInto("another colour", "#239494"); named(s = "Java")
        val f = key("name of the colour") as FieldRow; reach("name of the colour"); tap(at(f)); f.setText("deep water")
        reach("colour compass"); tap(spot(2.0, 0.5)); idle(200)
        assertEquals("deep water", kept.current!!.colours[2].name); assertNotEquals("deep water", words("name of the colour")); assertEquals("and no other", garden.all[0].colours.map { it.argb }, kept.current!!.colours.map { it.argb })
    }

    @Test fun theThemeTakesOneAsSolidAsItWas() {
        page.settings.palettes = garden; pull("settings", 5); idle(300); pressIn("pick selected colour"); val solid = HexColor.alpha(Ui.theme.selection); assertTrue(solid < 255)
        pressIn("use the good red"); assertEquals(HexColor.withAlpha(red, solid), Ui.theme.selection); assertEquals("the good red", words("name of the colour")); picture("palettes-theme")
    }

    @Test fun aDrawingsColour() {
        page.settings.palettes = garden; val k = drawing(); choose(k); press("colour"); idle(100); press("pick another colour"); idle(200); picture("palettes-blade")
        pressIn("use the good red"); assertEquals(red, figures[0].strokes[0].tags[dev.voidfemme.hone.core.Tags.INK]?.toInt())
    }

    @Test fun madeInTools() {
        drawing(); list(); picture("palettes-none"); assertTrue(kept.all.isEmpty())
        pressIn("new palette"); assertTrue(key("open palette: palette 1").isSelected)
        typeInto("name of the palette", "Garden"); idle(100); assertEquals("Garden", kept.all[0].name); assertTrue("its key says so", key("open palette: Garden").isSelected)
        pressIn("add the colours on this page"); val ink = hex(Ui.theme.doodleInk); assertEquals(listOf(ink), kept.all[0].colours.map { hex(it.argb) })
        pressIn("add the colours on this page"); assertEquals("nothing twice", 1, kept.all[0].colours.size)
        pressIn("add a colour"); idle(200); assertEquals(2, kept.all[0].colours.size); assertNotNull("the compass is out for it", find("colour compass"))
        reach("colour compass"); tap(spot(9.0, 0.5)); idle(100); val c = kept.all[0].colours[1].argb; assertNotEquals(ink, hex(c)); assertEquals("only that one", ink, hex(kept.all[0].colours[0].argb))
        assertNull("the pen's own is left alone", page.settings.drawInk); picture("palettes-changing")
        pressIn("take out $ink"); assertEquals("there are two called that: the first goes", listOf(c), kept.all[0].colours.map { it.argb }); assertNull(find("colour compass"))
    }

    @Test fun workedOnInTools() {
        page.settings.palettes = garden; page.setNight(false); list(); named("name of #239494", "Java"); picture("palettes-tools")
        assertEquals("the good red", words("name of the good red"))
        typeInto("name of #239494", "deep water"); assertEquals("deep water", kept.all[0].colours[2].name)
        pressIn("change the good red"); idle(200); assertNotNull(find("colour compass")); reach("colour compass"); tap(spot(4.0, 0.5)); idle(100)
        assertEquals("its own name stays", "the good red", kept.all[0].colours[1].name); assertNotEquals(red, kept.all[0].colours[1].argb)
        pressIn("change the good red"); assertNull(find("colour compass"))
        pressIn("take out deep water"); assertEquals(3, kept.all[0].colours.size)

        // a name still being typed when its palette goes doesn't land on the next one
        val f = key("name of the palette") as FieldRow; reach("name of the palette"); tap(at(f)); f.setText("gone")
        pressIn("delete the palette"); assertEquals("it asks first", 2, kept.all.size); pressIn("delete the palette"); assertEquals(garden.all.drop(1), kept.all)
        assertNull("none is open", find("name of the palette")); pressIn("open palette: harbour"); assertEquals("harbour", words("name of the palette")); pressIn("open palette: harbour"); assertNull(find("name of the palette"))
    }

    @Test fun everyKeyIsLargeEnough() {
        page.settings.palettes = garden; list()
        for (v in views()) if (v is WordKey || v is ColourSquare || v is FieldRow || v is Sure) assertTrue("${v.contentDescription} is large enough: ${v.width / d} by ${v.height / d}", v.height >= 47 * d && v.width >= 47 * d)
    }
}

@Config(qualifiers = OnScreen.SIDEWAYS)
class PalettesSidewaysTest : Keeping() {
    @Test fun looks() { page.settings.palettes = garden; list(); picture("palettes-sideways"); pressIn("change the good red"); idle(200); picture("palettes-sideways-changing"); picker(); picture("palettes-sideways-picking") }
}

/** At night, with large text and the left hand. */
@Config(qualifiers = OnScreen.UPRIGHT, fontScale = 1.6f)
class PalettesLargeTest : Keeping() {
    override fun before(prefs: Prefs) { prefs.leftHanded = true }
    @Test fun looks() {
        page.setNight(true); page.settings.palettes = garden; list(); idle(300); picture("palettes-large-night")
        for (v in views()) if (v is WordKey || v is ColourSquare || v is FieldRow) assertTrue("${v.contentDescription} is large enough", v.height >= 47 * d && v.width >= 47 * d)
        pressIn("change the good red"); idle(200); picture("palettes-large-changing"); picker(); reach("palette: harbour"); picture("palettes-large-picking")
    }
}
