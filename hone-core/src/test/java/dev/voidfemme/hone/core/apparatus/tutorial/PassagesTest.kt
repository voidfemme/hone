package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.LineSnapper
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Euclid's words on the figure: each piece comes with its own step, on the right points, and goes with its line. */
class PassagesTest {
    private fun page(w: Float, h: Float) = WorkspaceBounds(0f, 0f, w, h, w + 12f, h / 2f, 96f)
    private val pages = listOf(page(800f, 1000f), page(1333f, 480f), page(600f, 780f))

    /** Plays [lesson] and hands over the drawing after each step. */
    private fun play(lesson: Lesson, bounds: WorkspaceBounds, error: Float = 0f, each: (Step, Drawing) -> Unit): Drawing {
        val rig = Rig(lessons = Chapters.all).onPage(bounds).settlesOnInk()
        rig.aimError = error
        rig.tracker.start(lesson.id); rig.settle(10)
        for (s in lesson.steps) { s.demo(rig); rig.settle(5); each(s, rig.drawing()) }
        return rig.drawing()
    }

    @Test fun eachPassageComesWithItsStepAndNotBefore() {
        for (l in Chapters.all) for (b in pages) for (e in listOf(-3f, 0f, 3f)) {
            val order = l.steps.map { it.id }
            val seen = LinkedHashMap<String, String>()
            play(l, b, e) { step, d ->
                val now = Passages.on(l.id, d, b)
                assertEquals(now.size, now.map { it.id }.toSet().size)
                for (p in now) {
                    if (p.id in seen) assertEquals("its words changed", seen[p.id], p.text)
                    else { assertEquals("${p.id} on $b", p.after, step.id); seen[p.id] = p.text }
                }
                // only the words on the bare line leave again, when the first circle needs the room
                for (id in seen.keys - now.map { it.id }.toSet()) assertTrue(id, id.endsWith(".along") && order.indexOf(step.id) >= 2)
            }
            assertTrue(l.id, seen.keys.any { it.endsWith(".story3") })
        }
    }

    private fun at(d: Drawing, chapter: String, name: String) =
        (Passages.on(chapter, d, pages[0]).first { it.id == "$chapter.$name" }.about as About.Point).at

    @Test fun theLettersAreOnTheCorners() {
        val t = play(Chapters.triangle, pages[0]) { _, _ -> }
        val (a, b, c) = listOf("A", "B", "C").map { at(t, "euclid1", it) }
        assertEquals(a.distanceTo(b), a.distanceTo(c), 1f); assertEquals(a.distanceTo(b), b.distanceTo(c), 1f)
        val s = play(Chapters.square, pages[0]) { _, _ -> }
        val q = listOf("A", "B", "E", "D").map { at(s, "euclid3", it) }
        for (i in 0..3) assertEquals(q[0].distanceTo(q[1]), q[i].distanceTo(q[(i + 1) % 4]), 1f)
        assertTrue(q[3].y < q[0].y)
        val h = play(Chapters.half, pages[0]) { _, _ -> }
        assertEquals(0f, at(h, "euclid2", "D").distanceTo((at(h, "euclid2", "A") + at(h, "euclid2", "B")) * 0.5f), 0.5f)
    }

    /** A hand-made triangle figure: [toLeft] puts the second circle on the other side, [low] uses the lower crossing, [bFirst] rules that side first. */
    private fun figure(toLeft: Boolean, low: Boolean, bFirst: Boolean, sides: Int): Drawing {
        val a = Vec2(400f, 500f); val b = Vec2(if (toLeft) 250f else 550f, 500f)
        val c = Vec2((a.x + b.x) / 2f, 500f + (if (low) 1 else -1) * 150f * 0.8660254f)
        val ends = if (bFirst) listOf(b, a) else listOf(a, b)
        return Drawing(listOf(Drawing.Circle(a, 150f, 1f), Drawing.Circle(b, 150f, 1f)),
            listOf(Drawing.Line(Vec2(60f, 500f), Vec2(740f, 500f))) + ends.take(sides).map { Drawing.Line(c, it) }, 3 + sides)
    }

    @Test fun theWordsFollowWhatWasReallyDrawn() {
        for (toLeft in listOf(true, false)) for (low in listOf(true, false)) for (bFirst in listOf(true, false)) {
            val one = Passages.on("euclid1", figure(toLeft, low, bFirst, 1), pages[0])
            val all = Passages.on("euclid1", figure(toLeft, low, bFirst, 2), pages[0])
            val a = (one.first { it.id == "euclid1.A" }.about as About.Point).at
            assertEquals("A is the first circle", 400f, a.x, 0.1f)
            assertEquals(low, (one.first { it.id == "euclid1.C" }.about as About.Point).at.y > 500f)
            val told = one.first { it.id == "euclid1.story2" }.text
            assertTrue(told, told.startsWith(if (bFirst) "CB" else "CA"))
            assertEquals("the first side's words stay", told, all.first { it.id == "euclid1.story2" }.text)
            assertTrue(all.first { it.id == "euclid1.story3" }.text.startsWith(if (bFirst) "CA" else "CB"))
        }
    }

    @Test fun undoingALineTakesItsWordsWithIt() {
        val had = Passages.on("euclid1", figure(false, false, false, 1), pages[0]).map { it.id }
        val left = Passages.on("euclid1", figure(false, false, false, 0), pages[0]).map { it.id }
        assertEquals(listOf("euclid1.story2"), had - left.toSet())
        assertTrue(Passages.on("euclid1", Drawing.NONE, pages[0]).isEmpty())
        assertTrue(Passages.on("practice", figure(false, false, false, 1), pages[0]).isEmpty())
    }

    /** The points a passage names are all there to be found, and its circle or line is one that was drawn. */
    @Test fun everyNameInTheTextIsAPointOfTheFigure() {
        for (l in Chapters.all) play(l, pages[0]) { _, d ->
            val now = Passages.on(l.id, d, pages[0])
            for (p in now) when (val on = p.about) {
                is About.Figure -> {
                    val words = p.text.split(' ')
                    for (i in words.indices) if (Passages.names(words[i], words.getOrNull(i + 1)))
                        for (n in words[i].filter { it in 'A'..'E' }) assertTrue("${p.id}: $n in ${p.text}", n.toString() in on.points)
                }
                is About.Circle -> assertTrue(p.id, d.circles.any { it.c.distanceTo(on.c) <= 4f && abs(it.r - on.r) <= 4f })
                is About.Line -> assertTrue(p.id, d.lines.any { it.off(on.a) < 1f && it.off(on.b) < 1f })
                is About.Point -> assertEquals(1, p.text.length)
            }
        }
    }

    @Test fun lettersInTheTextAreToldFromTheArticle() {
        fun named(t: String) = t.split(' ').let { w -> w.indices.filter { Passages.names(w[it], w.getOrNull(it + 1)) }.map { w[it] } }
        assertEquals(listOf("AB", "A,", "B,", "C."), named("He is given the line AB and nothing else. A circle round A, a circle round B, and they cross at C."))
        assertEquals(emptyList<String>(), named("A line is length without width. A straight one lies evenly."))
        assertEquals(listOf("A", "B."), named("the first measures from A to B."))
    }

    @Test fun aMiddleWinsOverACrossingCloseBesideIt() {
        val d = figure(false, false, false, 2)
        val near = d.settle(Vec2(405f, 503f), 9f, LineSnapper.Snap(402.8f, 500f, LineSnapper.SnapKind.CROSSING))!!
        assertEquals(400f, near.x, 0.01f)
        val far = d.settle(Vec2(405f, 503f), 9f, LineSnapper.Snap(408f, 500f, LineSnapper.SnapKind.CROSSING))!!
        assertEquals(408f, far.x, 0.01f); assertFalse(far.x == near.x)
    }
}
