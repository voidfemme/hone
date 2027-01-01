package dev.voidfemme.hone

import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Words and letters written and set right by hand: **hand**, letters and words, and the strokes on their slider (voidfemme, 1/1). */
class SliderTest : Drawers() {
    private fun <T> work(f: () -> T): T { var r: Result<T>? = null; page.library.run(f) { r = it }; wait("the work") { r != null }; return r!!.getOrThrow() }
    private fun open(part: String) { if (find("letter edges") == null) { press("hand"); idle(300) }; press(part); idle(300) }
    private fun names(start: String) = views().filter { it.width > 0 }.mapNotNull { it.contentDescription?.toString() }.filter { it.startsWith(start) }
    private val slider get() = views().filterIsInstance<StrokeSlider>().single()
    private fun on(p: Pair<Float, Float>): Pair<Float, Float> { val (x, y) = at(slider, 0f, 0f); return x + p.first to y + p.second }
    private fun owners() = slider.now.cut.owners

    /** Lines drawn on the pad, in dp from its left and from the line letters stand on. */
    private fun write(vararg strokes: List<Pair<Int, Int>>) {
        val pad = reach("write here with the pen") as Pad; val (l, t) = at(pad, 0f, 0f)
        for (s in strokes) ink(*s.zipWithNext().flatMap { (a, b) -> (0..5).map { k -> l + (a.first + (b.first - a.first) * k / 6f) * d to t + pad.base + (a.second + (b.second - a.second) * k / 6f) * d } }.toTypedArray())
    }
    private val stem = listOf(100 to -92, 101 to -8, 108 to 0, 118 to -6)
    private val a = listOf(170 to -36, 156 to -46, 140 to -24, 152 to 0, 168 to -20, 170 to -44, 172 to -4, 180 to 0)
    private val stem2 = listOf(214 to -92, 215 to -8, 222 to 0, 232 to -6)
    private val cross = listOf(78 to -62, 250 to -62)

    private fun tat() {
        open("words"); wait("the drawer") { find("write a new word") != null }; press("write a new word"); idle(200)
        (reach("what it says") as EditText).setText("tat"); write(stem, a, stem2, cross); picture("write-word")
        pressIn("find the letters in it"); wait("the slider") { find("strokes of tat") != null }; idle(3000)
    }

    @Test fun aWordWrittenByHandIsSharedOutAndKept() {
        tat(); picture("slider-word"); val s = slider
        assertEquals("tat", s.now.text); assertEquals(4, s.now.strokes.size); assertEquals("the bar is both of theirs", setOf(0, 2), owners().last())
        // its boundary clicks into where the pen was lifted
        reach("strokes of tat"); val lift = s.now.lifts[0]; val (bx, by) = s.boundary(1); val at = s.along(lift)
        finger().down(on(bx to by)).to(on(at + 30 * d to by)).also { picture("slider-held") }.to(on(at + 6 * d to by)).up(); idle(100); assertEquals(lift, s.now.start(1))
        // further on than the pen lift, it is inside the next stroke
        finger().down(on(s.boundary(1))).to(on(s.boundary(1).first + 40 * d to by)).up(); idle(100); assertTrue(s.now.start(1) > lift); pressIn("undo the last change to the letters"); assertEquals(lift, s.now.start(1))
        pressIn("keep the letters as they are now"); wait("it kept") { find("write here with the pen") != null }
        val w = work { page.library.wordSamplesOf("tat") }.single(); assertTrue(w.cut!!.fits(w.strokes)); assertEquals(Engine.BY_HAND, w.source)
        assertEquals(2, work { page.library.samplesOf("t") }.size); assertTrue(work { page.library.samplesOf("t") }.all { it.marks.size == 1 && it.of == w.id })
        // another of the same, and back to them both
        write(stem, a, stem2, cross); pressIn("find the letters in it"); wait("the slider") { find("strokes of tat") != null }; pressIn("keep the letters as they are now"); wait("it kept") { find("write here with the pen") != null }
        pressIn("done writing examples"); wait("the two") { names("sample 2 of tat").isNotEmpty() }; picture("slider-kept")

        // from a letter, the same word: what is changed for it changes its neighbour, and the other t stays as it was
        press("letters"); wait("the letters") { names("letters: a").isNotEmpty() }; idle(200); press(names("letters: a")[0]); wait("its samples") { names("sample 1 of a").isNotEmpty() }; idle(200)
        val t0 = work { page.library.samplesOf("t") }; val a0 = work { page.library.samplesOf("a") }
        pressIn(names("sample 1 of a")[0]); pressIn("the word it came from"); wait("its word") { find("strokes of tat") != null }; idle(3000); picture("slider-letter")
        reach("strokes of tat"); finger().down(on(slider.boundary(1))).to(on(slider.boundary(1).let { it.first - 50 * d to it.second })).up(); idle(100)
        pressIn("keep the letters as they are now"); wait("it kept") { find("strokes of tat") == null && names("sample 1 of a").isNotEmpty() }
        val t1 = work { page.library.samplesOf("t") }; val a1 = work { page.library.samplesOf("a") }; assertEquals(t0.size, t1.size); assertEquals(a0.size, a1.size)
        assertEquals("one t", t0.size - 1, t1.count { x -> t0.any { it.points == x.points } }); assertEquals("and the a", a0.size - 1, a1.count { x -> a0.any { it.points == x.points } })
        assertEquals(2, work { page.library.wordSamplesOf("tat") }.size)
    }

    @Test fun strokesAreTiedRearrangedAndRemoved() {
        tat(); val s = reach("strokes of tat") as StrokeSlider; val bar = { s.now.pieces - 1 }
        fun pull(piece: Int, letter: Int, name: String? = null) { val f = finger().down(on(s.stretch(piece))).to(on(s.name(letter))); if (name != null) picture(name); f.up(); idle(200) }
        pull(bar(), 0, "slider-arrow"); assertEquals("let go of one", setOf(2), owners().last()); pull(bar(), 0); assertEquals(setOf(0, 2), owners().last())
        pull(bar(), 1); assertEquals("and to any other", setOf(0, 1, 2), owners().last()); pressIn("undo the last change to the letters"); assertEquals(setOf(0, 2), owners().last())
        // never to one written later
        reach("strokes of tat"); val before = s.now.cut; pull(0, 2); assertEquals(before, s.now.cut)
        // the bar slid to the front lets go of both; let go where it began, nothing happens
        finger().down(on(s.stretch(bar()))).to(on(-20 * d to s.stretch(0).second)).also { picture("slider-side") }.to(on(s.stretch(bar()))).up(); idle(100); assertEquals(before, s.now.cut)
        finger().down(on(s.stretch(bar()))).to(on(-20 * d to s.stretch(0).second)).up(); idle(300); assertEquals(listOf(3, 0, 1, 2), s.now.cut.order); assertEquals(emptySet<Int>(), owners()[0]); picture("slider-first")
        pressIn("undo the last change to the letters"); assertEquals(before, s.now.cut)
        // pulled out of the tray it is gone
        reach("strokes of tat"); val (x, y) = s.stretch(bar()); finger().down(on(x to y)).to(on(x to y + 70 * d)).also { picture("slider-out") }.up(); idle(200); assertEquals(3, s.now.strokes.size); pressIn("undo the last change to the letters"); assertEquals(before, s.now.cut)

        // all of it by keys
        reach("strokes of tat"); tap(on(s.stretch(bar()))); idle(100); if (s.picked < 0) tap(on(s.stretch(bar()))); assertEquals(bar(), s.picked); reach("belongs to letter 1, t"); picture("slider-chosen")
        pressIn("belongs to letter 1, t"); assertEquals(setOf(2), owners().last()); pressIn("belongs to letter 1, t"); assertEquals(setOf(0, 2), owners().last())
        pressIn("the chosen stroke was written sooner"); assertEquals(listOf(0, 1, 3, 2), s.now.cut.order); assertEquals("the second t is later than it now", setOf(0), s.now.owners(s.picked))
        pressIn("the chosen stroke was written later"); assertEquals(before.order, s.now.cut.order)
        val n = s.now.pieces; pressIn("cut the chosen stretch in two"); assertEquals(n + 1, s.now.pieces); pressIn("join it to the stretch before"); assertEquals(n, s.now.pieces)
        pressIn("take the chosen stroke out"); assertEquals(3, s.now.strokes.size); pressIn("the letters as they were"); assertEquals(before, s.now.cut)
        pressIn("letter 2, a"); assertEquals(s.now.body(1), s.picked)
        pressIn("leave the letters as they were"); assertNotNull("asked first", find("strokes of tat")); pressIn("leave the letters as they were"); idle(200); assertNull(find("strokes of tat")); assertTrue(work { page.library.wordSamplesOf("tat") }.isEmpty())
    }

    @Test fun aNewLetterIsWritten() {
        open("letters"); wait("the drawer") { find("write a new letter") != null }; press("write a new letter"); idle(200)
        pressIn("keep this letter"); assertEquals("nothing said, nothing kept", 0, work { page.library.libraryStats().size })
        (reach("which letter it is") as EditText).setText("t")
        repeat(2) { k -> write(stem, listOf(78 to -62, 126 to -62 - k)); if (k == 0) picture("write-letter"); pressIn("keep this letter"); wait("it kept") { work { page.library.samplesOf("t").size } == k + 1 }; idle(100) }
        val t = work { page.library.samplesOf("t") }[0]; assertEquals("its cross is a mark", 1, t.marks.size); assertEquals("on the line", 0.0, t.points.maxOf { it.y }, 0.1); assertTrue(t.points.minOf { it.y } < -1.2)
        pressIn("done writing examples"); wait("them") { names("sample 2 of t").isNotEmpty() }; idle(200); picture("letter-written")
        press("write another t"); idle(200); assertEquals("t", (key("which letter it is") as EditText).text.toString()); pressIn("done writing examples"); idle(200)
        // by itself it can be set right too
        pressIn(names("sample 1 of t")[0]); pressIn("the word it came from"); wait("it alone") { find("strokes of t") != null }; idle(2000); assertEquals(2, slider.now.strokes.size); picture("letter-alone")
        val (x, y) = slider.stretch(slider.now.pieceAt(slider.now.begins[1])); reach("strokes of t"); finger().down(on(x to y)).to(on(x to y + 70 * d)).up(); idle(200)
        pressIn("keep the letters as they are now"); wait("it changed") { work { page.library.samplesOf("t").count { it.marks.isEmpty() } } == 1 }; assertFalse(work { page.library.samplesOf("t").size } != 2)
    }

    @Test @Config(qualifiers = SIDEWAYS, fontScale = 1.5f) fun sidewaysLargeAtNight() {
        page.setNight(true); tat(); reach("strokes of tat"); tap(on(slider.stretch(slider.now.pieces - 1))); idle(200); reach("strokes of tat"); picture("sideways-slider"); assertNotEquals(-1, slider.picked)
    }
}
