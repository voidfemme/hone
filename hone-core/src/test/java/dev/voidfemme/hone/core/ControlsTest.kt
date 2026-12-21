package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlsTest {

    @Test fun specsFromHoneConfComments() {
        assertEquals(ValueSpec.Number(4.0, 48.0), ValueSpec.fromComment("how big writing shows, dp (stretching the cursor sets it too) (4 to 48)"))
        assertEquals(ValueSpec.Number(0.0, 90.0), ValueSpec.fromComment("fixed width in letter heights; 0 fills the screen (0, or 8 to 90)"))
        assertEquals(ValueSpec.Number(-10.0, 45.0), ValueSpec.fromComment("pull toward this slant, or off (off, or -10 to 45)"))
        assertEquals(ValueSpec.OnOff, ValueSpec.fromComment("faint lines (on | off)"))
        val sb = ValueSpec.fromComment("where the scrollbar sits (right | left | off)") as ValueSpec.Choice
        assertEquals(listOf("right", "left", "off"), sb.options.map { it.value })
        val r = ValueSpec.fromComment("how ink is drawn (0 Front buffer | 1 Views)") as ValueSpec.Choice
        assertEquals(listOf("0", "1"), r.options.map { it.value })
        assertEquals(listOf("Front buffer", "Views"), r.options.map { it.label })
        assertEquals(ValueSpec.Text, ValueSpec.fromComment("colour of new drawings (theme, or #rrggbb)"))
        assertEquals(ValueSpec.Text, ValueSpec.fromComment("no brackets"))
    }

    @Test fun kindsFitValues() {
        assertTrue(ValueSpec.Number(0.0, 1.0).fits(ControlKind.SLIDER))
        assertFalse(ValueSpec.Number(0.0, 1.0).fits(ControlKind.SWITCH))
        assertTrue(ValueSpec.OnOff.fits(ControlKind.CHECK))
        assertTrue(ValueSpec.OnOff.fits(ControlKind.CHOICE))
        assertTrue(ValueSpec.Number(0.0, 6.0, whole = true).fits(ControlKind.CHOICE))
        assertFalse(ValueSpec.Number(0.0, 3000.0, whole = true).fits(ControlKind.CHOICE))
        assertTrue(ValueSpec.Text.fits(ControlKind.READOUT))
        assertFalse(ValueSpec.Text.fits(ControlKind.SLIDER))
        assertEquals(ControlKind.SWITCH, ValueSpec.OnOff.bestKind())
    }

    @Test fun slidersSnapToTidySteps() {
        val unit = ValueSpec.Number(0.0, 1.0)
        assertEquals(0.01, ControlMath.stepOf(unit), 1e-12)
        assertEquals(0.3, ControlMath.at(unit, 0.30004), 1e-12)
        assertEquals("0.3", ControlMath.format(unit, ControlMath.at(unit, 0.3)))
        val size = ValueSpec.Number(4.0, 48.0)
        assertEquals(0.5, ControlMath.stepOf(size), 1e-12)
        assertEquals("26", ControlMath.format(size, ControlMath.at(size, 0.5)))
        val ms = ValueSpec.Number(0.0, 3000.0, whole = true)
        assertEquals("1234", ControlMath.format(ms, ControlMath.at(ms, 1234.4 / 3000)))
        // out of range comes back in
        assertEquals(48.0, ControlMath.snap(size, 99.0), 1e-12)
        assertEquals(0.5, ControlMath.fraction(size, 26.0), 1e-12)
    }

    @Test fun stepsCountFromTheLowEnd() {
        // stroke-width: 0.5 to 12, step 0.2. The low end is reachable and the grid starts there.
        val width = ValueSpec.Number(0.5, 12.0)
        assertEquals(0.2, ControlMath.stepOf(width), 1e-12)
        assertEquals(0.5, ControlMath.at(width, 0.0), 1e-12)
        assertEquals("0.5", ControlMath.format(width, ControlMath.at(width, 0.0)))
        assertEquals(12.0, ControlMath.at(width, 1.0), 1e-12)
        assertEquals(0.7, ControlMath.snap(width, 0.68), 1e-12)
        // history-half-life: 3 to 180, step 2: 3 stays 3 (it became 4)
        val days = ValueSpec.Number(3.0, 180.0)
        assertEquals(3.0, ControlMath.at(days, 0.0), 1e-12)
        assertEquals(180.0, ControlMath.at(days, 1.0), 1e-12)
        // a typed range whose ends aren't multiples of its step never leaves the range
        val odd = ValueSpec.Number(0.5, 1.7, step = 0.4)
        assertEquals(listOf(0.5, 0.9, 1.3, 1.7), listOf(0.0, 0.34, 0.66, 1.0).map { ControlMath.at(odd, it) })
        val quarter = ValueSpec.Number(0.25, 5.25, step = 0.5)
        assertEquals("0.25", ControlMath.format(quarter, ControlMath.at(quarter, 0.0)))
        for (f in 0..100) {
            val v = ControlMath.at(width, f / 100.0)
            assertTrue(v in 0.5..12.0)
            assertEquals(v, ControlMath.format(width, v).toDouble(), 1e-12)
        }
    }

    @Test fun choicesSlideInSteps() {
        val c = ValueSpec.Choice(listOf("right", "left", "off").map { ValueSpec.Option(it) })
        assertEquals("right", ControlMath.slide(c, 0.1))
        assertEquals("left", ControlMath.slide(c, 0.5))
        assertEquals("off", ControlMath.slide(c, 0.9))
        assertEquals(0.5, ControlMath.slidFraction(c, "LEFT"), 1e-12)
        assertEquals(listOf("off", "on"), ControlMath.cells(ValueSpec.OnOff).map { it.value })
        assertEquals(7, ControlMath.cells(ValueSpec.Number(0.0, 6.0, whole = true)).size)
    }

    @Test fun typedRanges() {
        assertEquals(ValueSpec.Number(0.0, 10.0), ControlMath.parseSpec("0 to 10"))
        assertEquals(ValueSpec.Number(-1.0, 1.0, 0.05), ControlMath.parseSpec(" -1 to 1 by 0.05 "))
        assertEquals(ValueSpec.Number(0.0, 12.0, 1.0, whole = true), ControlMath.parseSpec("0 to 12 by 1"))
        assertEquals(ValueSpec.OnOff, ControlMath.parseSpec("on | off"))
        assertEquals(listOf("sine", "square"), (ControlMath.parseSpec("sine | square | sine") as ValueSpec.Choice).options.map { it.value })
        assertNull(ControlMath.parseSpec("lots"))
        assertNull(ControlMath.parseSpec("3 to 3"))
        for (s in listOf("0 to 10", "-1 to 1 by 0.05", "on | off", "a | b")) assertEquals(s, ControlMath.describe(ControlMath.parseSpec(s)!!))
    }

    @Test fun bindingsRoundTripAndKeepUnknownOnes() {
        assertEquals(Binding.ConfLine("letter-size"), Binding.parse("conf:Letter-Size"))
        assertEquals(Binding.PageValue("speed"), Binding.parse("page: Speed"))
        assertEquals(Binding.None, Binding.parse(""))
        val later = Binding.parse("fn:sin(x)*a")
        assertEquals(Binding.Other("fn:sin(x)*a"), later)
        assertEquals("fn:sin(x)*a", later.encode())
    }

    @Test fun controlsRoundTripThroughTheirLines() {
        val cs = listOf(
            DocControl(7, ControlKind.SLIDER, Binding.ConfLine("letter-size"), 1.5, 3.25, 16.0),
            DocControl(8, ControlKind.CHOICE, Binding.PageValue("wave"), 0.0, 9.0, 18.0, page = 2, layer = 3, z = 4, label = "the wave\tshape",
                spec = ValueSpec.Choice(listOf(ValueSpec.Option("0", "sine"), ValueSpec.Option("1", "square")))),
            DocControl(9, ControlKind.SLIDER, Binding.PageValue("a"), 0.0, 0.0, 10.0, spec = ValueSpec.Number(-2.0, 2.0, 0.25)),
            DocControl(10, ControlKind.READOUT, Binding.Other("fn:a*x"), 0.0, 0.0, 10.0, spec = ValueSpec.Number(0.0, 6.0, whole = true)),
        )
        val back = ControlCodec.decode(ControlCodec.encode(cs))
        assertEquals(cs.map { if (it.label != null) it.copy(label = it.label!!.replace('\t', ' ')) else it }, back)
        // a line it can't read is dropped, the rest kept
        assertEquals(1, ControlCodec.decode("junk\n" + ControlCodec.encode(cs.take(1))).size)
    }

    @Test fun pageValuesAndFreshNames() {
        var d = Doc.empty("d")
        assertEquals("x", PageValues.freshName(d))
        d = d.withValue("x", "3").withControl(DocControl(1, ControlKind.SLIDER, Binding.PageValue("y"), 0.0, 0.0, 10.0))
        assertEquals("z", PageValues.freshName(d))
        assertEquals("3", d.value("x"))
        assertTrue(d.withValue("x", "3") === d)
        assertEquals(mapOf("x" to "3", "speed" to "0.5"), PageValues.decode(PageValues.encode(mapOf("x" to "3", "speed" to "0.5"))))
        assertEquals("my-value", PageValues.cleanName(" My Value! "))
    }

    @Test fun controlsLiveOnLayers() {
        var d = Doc.empty("d")
        val (withTop, top) = d.addLayer("Controls")
        d = withTop.withControl(DocControl(1, ControlKind.SLIDER, Binding.PageValue("x"), 0.0, 0.0, 10.0), layer = top)
            .withControl(DocControl(2, ControlKind.SWITCH, Binding.PageValue("y"), 0.0, 0.0, 10.0))
        assertEquals(top, d.control(1)!!.layer)
        assertEquals(Layers.DRAWINGS, d.control(2)!!.layer)
        // back to front: Drawings is under the new layer
        assertEquals(listOf(2L, 1L), d.shownControls().map { it.id })
        // hidden with its layer
        val hidden = d.setLayerVisible(top, false)
        assertEquals(listOf(2L), hidden.shownControls().map { it.id })
        assertEquals(listOf(2L), hidden.withoutHidden().controls.map { it.id })
        // locked: can't move, and moving it counts as changing a locked layer
        val locked = d.setLayerLocked(top, true)
        assertFalse(locked.controlMovable(1))
        assertTrue(locked.controlMovable(2))
        assertTrue(locked.changesLocked(locked.moveControl(1, 0, 5.0, 5.0)))
        assertFalse(locked.changesLocked(locked.withValue("x", "4")))
        // merged down: onto Drawings, above what's there
        val merged = d.mergeDown(top)
        assertEquals(Layers.DRAWINGS, merged.control(1)!!.layer)
        assertTrue(merged.control(1)!!.z > merged.control(2)!!.z)
        // removed with its layer
        assertEquals(listOf(2L), d.removeLayer(top).controls.map { it.id })
        // a control whose layer is gone comes back on Drawings
        val stray = d.copy(controls = d.controls + DocControl(3, ControlKind.CHECK, Binding.None, 0.0, 0.0, 9.0, layer = 42))
        assertEquals(Layers.DRAWINGS, stray.withLayersNormalized().control(3)!!.layer)
    }

    @Test fun controlMarkersInConfLines() {
        val line = "letter-size  = 12       # how big writing shows (4 to 48)"
        assertNull(Conf.markerOf(line))
        val marked = Conf.withMarker(line, ControlKind.SLIDER)
        assertEquals("letter-size  = 12       # [slider] how big writing shows (4 to 48)", marked)
        assertEquals(ControlKind.SLIDER, Conf.markerOf(marked))
        // the value still reads the same, the comment is still a comment
        assertEquals("12", Conf.valueOf(marked))
        assertEquals("12", Conf.parse(marked)["letter-size"])
        // changing kind replaces it, removing gives the line back
        assertEquals(ControlKind.CHOICE, Conf.markerOf(Conf.withMarker(marked, ControlKind.CHOICE)))
        assertEquals(line, Conf.withMarker(marked, null))
        // a line without a comment gets one, and loses it again
        assertEquals("ruled = on   # [switch]", Conf.withMarker("ruled = on", ControlKind.SWITCH))
        assertEquals("ruled = on", Conf.withMarker("ruled = on   # [switch]", null))
        // a colour value isn't a comment
        assertEquals("ink = #1d1b22cc   # [readout] alpha last", Conf.withMarker("ink = #1d1b22cc   # alpha last", ControlKind.READOUT))
        assertNull(Conf.markerOf("ink = #1d1b22cc"))
        // comments and blanks are left alone
        assertEquals("# [slider] a comment", Conf.withMarker("# [slider] a comment", null))
        assertNull(Conf.markerOf("# [slider] a comment"))
        // writing a value in keeps the marker
        val updated = Conf.update(marked + "\n", listOf("letter-size" to "20"))
        assertEquals(ControlKind.SLIDER, Conf.markerOf(updated.lines().first()))
        assertEquals("20", Conf.valueOf(updated.lines().first()))
    }
}
