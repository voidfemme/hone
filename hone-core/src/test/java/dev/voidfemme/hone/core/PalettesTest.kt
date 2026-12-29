package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PalettesTest {
    private val teal = 0xff239494.toInt(); private val red = 0xffd4281c.toInt()

    @Test fun keptColoursAndTheirNames() {
        var p = Palettes().keep(teal)
        assertEquals("the first one is made for it", listOf(Palette("palette 1", listOf(Kept(teal)))), p.all)
        p = p.keep(teal); assertEquals("once is enough", 1, p.current!!.colours.size)
        p = p.keep(teal, " my  teal "); assertEquals("my teal", p.current!!.colours[0].name)
        p = p.keep(0x40d4281c, "the good red"); assertEquals("kept solid", Kept(red, "the good red"), p.current!!.colours[1])
        p = p.call(0, 1, "  "); assertNull("no name: the list's again", p.current!!.colours[1].name)
        p = p.recolour(0, 1, -1); assertEquals(-1, p.current!!.colours[1].argb)
        p = p.drop(0, 0); assertEquals(listOf(-1), p.current!!.colours.map { it.argb })
        p = p.addTo(0, listOf(-1, red, red)); assertEquals("only what isn't there", listOf(-1, red), p.current!!.colours.map { it.argb })
    }

    @Test fun moreThanOne() {
        var p = Palettes().add().add(listOf(teal, teal, red)); assertEquals(1, p.now); assertEquals("palette 2", p.current!!.name); assertEquals(2, p.current!!.colours.size)
        p = p.rename(0, "garden"); assertEquals("garden", p.all[0].name); assertEquals("a name is needed", p, p.rename(0, " "))
        p = p.remove(0); assertEquals(0, p.now); assertEquals("palette 2", p.current!!.name)
        assertEquals("a name that is free", "palette 1", p.add().current!!.name)
        p = p.remove(0); assertNull(p.current); assertEquals(Palettes(), p); assertEquals(p, p.remove(3)); assertEquals(p, p.choose(3))
    }

    @Test fun asText() {
        val p = Palettes(listOf(Palette("= odd #name", listOf(Kept(teal, "#1, the best"), Kept(red))), Palette("empty")), 1)
        assertEquals("= = odd #name\n#239494 #1, the best\n#d4281c\n= empty", p.format()); assertEquals(p, Palettes.parse(p.format(), 1))
        assertEquals(Palettes(), Palettes.parse("")); assertEquals("what can't be read is left out", 1, Palettes.parse("#fff\n= a\nhello\n#fff white\n", 9).also { assertEquals(0, it.now) }.current!!.colours.size)
    }

    @Test fun theNearestName() {
        val n = ColourNames(sequenceOf("Shamrock,#009e60", "Comma, With,#ffffff", "", "bad line", "Saffron,#f4c430")); assertEquals(3, n.size)
        assertEquals("Shamrock", n.of(0xff3f9b4f.toInt())); assertEquals("Saffron", n.of(0xfff5c518.toInt())); assertEquals("Comma, With", n.of(0xfff8f1e1.toInt()))
        assertNull(ColourNames(emptySequence()).of(-1))
    }
}
