package dev.voidfemme.hone

import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.apparatus.Mode as Shape
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Dots and crosses written after their word: each joins it, over the letter it was put on, and stays there. */
class LateMarksTest : OnScreen() {
    private val shapes = mapOf(
        'i' to listOf(0.0 to 0.0, 0.3 to -1.0, 0.35 to 0.0, 0.5 to 0.0),
        'n' to listOf(0.0 to 0.0, 0.25 to -1.0, 0.3 to 0.0, 0.35 to -0.7, 0.55 to -1.0, 0.75 to -0.7, 0.8 to 0.0, 1.1 to 0.0),
        'm' to listOf(0.0 to 0.0, 0.2 to -1.0, 0.25 to 0.0, 0.3 to -0.7, 0.45 to -1.0, 0.6 to -0.7, 0.65 to 0.0, 0.7 to -0.7, 0.9 to -1.0, 1.1 to -0.7, 1.15 to 0.0, 1.6 to 0.0),
        'e' to listOf(0.0 to 0.0, 0.4 to -0.5, 0.45 to -0.9, 0.25 to -0.95, 0.15 to -0.5, 0.3 to 0.0, 0.7 to 0.0),
        't' to listOf(0.0 to 0.0, 0.3 to -1.8, 0.35 to 0.0, 0.6 to 0.0),
    )
    /** Writes [text] at ([x], [y]) (page px, baseline), letters [xh] tall; gives where each i's or t's top was. */
    private fun write(text: String, x: Float, y: Float, xh: Float): List<Pair<Float, Float>> {
        val path = ArrayList<Pair<Float, Float>>(); val tops = ArrayList<Pair<Float, Float>>(); var at = x
        for (c in text) {
            val s = shapes.getValue(c)
            for (k in s.indices) {
                val (ax, ay) = s[k]; val p = (at + ax.toFloat() * xh) to (y + ay.toFloat() * xh)
                if (k > 0) { val q = path.last(); for (j in 1..3) path.add((q.first + (p.first - q.first) * j / 4) to (q.second + (p.second - q.second) * j / 4)) }
                path.add(p)
                if (c in "it" && k == 1) tops.add(p)
            }
            at += s.last().first.toFloat() * xh
        }
        ink(*path.map { onPage(it.first, it.second) }.toTypedArray())
        return tops
    }
    private fun dot(x: Float, y: Float, r: Float) = ink(onPage(x, y), onPage(x + r, y + r), onPage(x + r / 2, y + r))
    private fun bar(x: Float, y: Float, w: Float) = ink(*(0..6).map { onPage(x - w / 2 + w * it / 6, y) }.toTypedArray())

    private fun shown(): Map<Long, InkStroke> {
        val l = HonePage::class.java.getDeclaredField("laid").apply { isAccessible = true }.get(page)
        @Suppress("UNCHECKED_CAST") val s = l.javaClass.getDeclaredField("strokes").apply { isAccessible = true }.get(l) as List<InkStroke>
        return s.associateBy { it.id }
    }
    /** Everything waiting has gone in and been tidied. */
    private fun settle() { idle(9000); Thread.sleep(300); idle(500) }
    private fun letter() = page.settings.docXhDp * d
    /** The top nearest where it was written, as the page shows it now. */
    private fun topOf(w: DocWord, raw: Pair<Float, Float>): Pair<Float, Float> {
        val m = w.main[0]; val k = m.points.indices.minBy { (m.points[it].x - raw.first).let { a -> a * a } + (m.points[it].y - raw.second).let { a -> a * a } }
        val p = shown().getValue(m.id).points[k]; return p.x to p.y - page.scrolled
    }
    private fun all() = page.document.words.flatMap { w -> (w.main + w.minor).map { it.id } }.toSet()
    private fun clear() { page.selectAll(); if (page.selection.isNotEmpty()) page.deleteSelection(); idle(300) }
    /** The middle of mark [id] as shown, from [top]: letters to the right, letters up. */
    private fun from(top: Pair<Float, Float>, id: Long): Pair<Float, Float> {
        val p = shown().getValue(id).points
        return ((p.map { it.x }.average() - top.first) / letter()).toFloat() to ((top.second + page.scrolled - p.map { it.y }.average()) / letter()).toFloat()
    }

    /** As far over the letter as an i's dot is ever put; near the letter only was once enough to hold it. */
    @Test fun aDotStaysOverItsLetterHoweverHigh() {
        for (written in listOf(1f, 2.4f)) {
            clear()
            val raw = write("mine", 200f, 700f, letter() * written)[0]; settle()
            for (up in listOf(0.2f, 0.5f, 0.8f, 1.1f)) {
                val before = all(); val top = topOf(words.single(), raw)
                dot(top.first, top.second - up * letter(), 0.12f * letter()); settle()
                val w = words.single()
                assertEquals("$up up on a word written ${written}x", 1, w.minor.size)
                val (right, high) = from(topOf(w, raw), w.minor[0].id)
                assertEquals(0.06f, right, 0.15f); assertEquals(up - 0.09f, high, 0.15f)
                assertEquals(0, figures.size)
                page.undoLast(); idle(400); assertEquals(before, all())
            }
        }
        dot(topOf(words.single(), words.single().main[0].points[0].let { it.x to it.y }).first + letter() / 2, page.shownWords[0].box.top - 0.5f * letter(), 0.12f * letter())
        picture("late-dot")
    }

    /** A whole line first and its dots and crosses after, each where its letter is on the screen by then. */
    @Test fun aLineThenItsDotsAndCrosses() {
        for (written in listOf(1f, 1.6f)) for (pause in listOf(300L, 1000L)) {
            clear()
            val xh = letter() * written; var x = 40f
            val line = listOf("mine", "ten", "tin", "nine", "mint", "time"); val owed = ArrayList<Pair<Char, Pair<Float, Float>>>()
            for (t in line) {
                owed += t.filter { it in "it" }.toList().zip(write(t, x, 700f, xh))
                x += xh * (t.sumOf { shapes.getValue(it).last().first } + 1.3).toFloat(); idle(pause)
            }
            for ((c, raw) in owed) {
                val w = wordAtRaw(raw); val (tx, ty) = if (w == null) raw else topOf(w, raw)
                val size = if (w == null) xh else letter()
                if (c == 't') bar(tx, ty + 0.7f * size, 0.7f * size) else dot(tx, ty - 0.6f * size, 0.12f * size)
                idle(250)
            }
            settle()
            val tag = "written ${written}x, $pause ms between words"
            assertEquals(tag, line.map { t -> t.count { it in "it" } }, words.map { it.minor.size })
            assertEquals(tag, 0, figures.size)
            for ((c, raw) in owed) {   // and each over its own letter
                val w = wordAtRaw(raw)!!; val top = topOf(w, raw)
                assertTrue("$tag: a $c lost its mark", w.minor.any { m -> val (r, u) = from(top, m.id); abs(r) < 0.4f && if (c == 't') u in -1f..-0.4f else u in 0.3f..0.8f })
            }
        }
        picture("late-line")
    }
    /** Each was written over its own stretch of the line; ink still waiting can slide up or down a little with the page, never along it. */
    private fun wordAtRaw(raw: Pair<Float, Float>) = words.firstOrNull { w -> w.main.any { m -> raw.first in m.points.minOf { it.x }..m.points.maxOf { it.x } } }

    /** Between two lines it is the lower word's dot, even among the upper one's tails; a full stop stays with the word it follows. */
    @Test fun betweenLinesADotIsTheLowerWords() {
        given("gyp"); page.caretAtEnd(); page.paragraphBreak(); given("nun")
        page.removeCaret(); idle(800)   // the cursor beside a word takes the pen there: not what is asked here
        fun box(t: String) = page.shownWords.first { it.info?.text == t }.box
        fun marks(t: String) = words.first { it.text?.text == t || it.id == ids.getValue(t) }.minor.size
        assertTrue("on two lines: ${box("gyp")} ${box("nun")}", box("nun").top - box("gyp").top in 2.5f * letter()..5f * letter())
        assertTrue("the upper word has tails", box("gyp").height() > 1.4f * letter())
        ids.putAll(words.associate { it.text!!.text!! to it.id })
        val had = listOf(marks("gyp"), marks("nun"))
        for (up in listOf(0.5f, 0.8f, 1.1f)) {
            val b = box("nun"); dot(b.centerX(), b.top - up * letter(), 0.12f * letter()); idle(400)
            assertEquals("$up up", listOf(had[0], had[1] + 1), listOf(marks("gyp"), marks("nun")))
            page.undoLast(); idle(400)
        }
        val b = box("gyp"); dot(b.right + 0.3f * letter(), b.top + letter(), 0.12f * letter()); settle()
        assertEquals(listOf(had[0] + 1, had[1]), listOf(marks("gyp"), marks("nun")))
    }
    /** The cursor stands by the word: the pen still reaches every letter, and the cursor is still the finger's. */
    @Test fun theCursorLeavesThePenItsWord() = leaves(true)
    @Test fun soDoesTheApparatusAsTheCursor() = leaves(false)
    private fun leaves(own: Boolean) {
        page.set(Trial.CURSOR.key, if (own) "on" else "off")
        val e = page.apparatus.engine
        given("gyp nun"); page.caretAtEnd(); idle(800)
        assertEquals(own, e.mode == Shape.A); assertTrue(page.hasCaret)
        for (along in listOf(0.1f, 0.5f, 0.7f, 0.9f, 1f)) {
            val b = page.shownWords.last().box
            dot(b.left + along * b.width(), b.top - 0.5f * letter(), 0.12f * letter()); idle(400)
            assertEquals("$along along", listOf(0, 1), words.map { it.minor.size })
            assertEquals(own, e.mode == Shape.A); assertTrue(page.hasCaret)
            page.undoLast(); idle(400)
        }
        val b = page.shownWords.last().box
        bar(b.right - 0.3f * letter(), b.centerY(), 0.7f * letter()); idle(400)
        assertEquals("a cross on the last letter", 1, words.last().minor.size)
        page.undoLast(); idle(800); penAway()
        if (own) return
        fun drawn() = repeat(60) { picture("late-marks-cursor"); idle(16) }   // its figure moves on as it is drawn
        drawn()
        fun red() = e.currentPose().pivot.let { it.x * d to it.y * d }
        val was = red()
        finger().down(was).to(onPage(page.shownWords[0].box.right + 2f, page.shownWords[0].box.centerY()), 12).up(); idle(1500)   // and it has settled there
        assertTrue("a finger moves it: $was ${red()}", was.first - red().first > letter())
        assertEquals(own, e.mode == Shape.A); assertTrue(page.hasCaret)
        drawn(); tap(red())   // it takes about a second to turn back
        wait("a finger's tap to turn it back") { e.mode == Shape.B && !page.hasCaret }
    }
    private val ids = HashMap<String, Long>()
}
