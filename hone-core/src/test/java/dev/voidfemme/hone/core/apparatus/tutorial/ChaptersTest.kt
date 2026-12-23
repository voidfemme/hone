package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

/**
 * The construction chapters, played with the real engine on pages of several shapes, with a hand
 * that lines up exactly and one that is a little off. Each step must be met by its own demo and
 * not before it.
 */
class ChaptersTest {
    /** The page above the tray, as in the app: the tray's slot is under the page. */
    private fun page(w: Float, h: Float) = WorkspaceBounds(0f, 0f, w, h, 12f, h + 12f, 96f)

    private val pages = mapOf(
        "tablet upright" to page(800f, 1000f), "tablet on its side" to page(1333f, 480f), "small tablet" to page(600f, 780f),
        // the page is low here, and the square's highest crossing used to come too near its edge for a leg
        "low and wide" to page(1280f, 460f), "with the band over it" to WorkspaceBounds(0f, 140f, 1280f, 646f, 10f, 672f, 104f),
    )

    private fun play(lesson: Lesson, bounds: WorkspaceBounds, error: Float = 0f): Rig {
        val rig = Rig(lessons = Chapters.all).onPage(bounds).settlesOnInk()
        rig.aimError = error
        rig.tracker.start(lesson.id)
        rig.settle(10)
        for (step in lesson.steps) {
            assertEquals("${lesson.id}: should be on ${step.id}", step.id, rig.tracker.step?.id)
            step.demo(rig)
            rig.settle(5)
            assertTrue("${step.id} on $bounds, $error off: not met (now ${rig.engine.mode}, said ${rig.tracker.missed}, " +
                "circles ${rig.drawing().circles.map { "${it.c} ${it.r} ${it.turn}" }}, lines ${rig.drawing().lines.map { "${it.a} ${it.b}" }})", step.id in rig.tracker.done)
        }
        assertTrue(rig.tracker.lessonDone)
        return rig
    }

    @Test fun everyChapterOnEveryPage() { for (l in Chapters.all) for (b in pages.values) play(l, b) }
    @Test fun aHandThatIsALittleOffStillGetsThere() { for (l in Chapters.all) for (b in pages.values) for (e in listOf(-3f, 3f)) play(l, b, e) }

    @Test fun theTriangleReallyHasThreeEqualSides() {
        val d = play(Chapters.triangle, pages.getValue("tablet upright")).drawing()
        val (s1, s2) = d.lines.sortedByDescending { it.length }.drop(1)
        val r = d.circles.first().r
        for (s in listOf(s1, s2)) assertEquals(r, s.length, 0.02f * r)
    }

    @Test fun theMiddleIsTheMiddle() {
        val rig = play(Chapters.half, pages.getValue("tablet upright"))
        val l = rig.drawing().lines.first()
        assertEquals(l.a.distanceTo(rig.pivot), l.b.distanceTo(rig.pivot), 1f)
        val (a, b) = rig.drawing().lines
        assertEquals(0f, (a.b - a.a).normalized().dot((b.b - b.a).normalized()), 0.01f)
    }

    @Test fun theSquareIsSquare() {
        val d = play(Chapters.square, pages.getValue("tablet upright")).drawing()
        assertEquals(5, d.circles.size)
        val r = d.circles.first().r
        val (_, up, top, side) = d.lines
        for (s in listOf(top, side)) assertEquals(r, s.length, 0.02f * r)
        fun dir(l: Drawing.Line) = (l.b - l.a).normalized()
        assertEquals(0f, dir(up).dot(dir(top)), 0.02f)
        assertEquals(0f, dir(side).dot(dir(top)), 0.02f)
    }

    @Test fun aWrongAimIsNotAcceptedAndSaysSo() {
        val rig = Rig(lessons = Chapters.all).onPage(pages.getValue("tablet upright")).settlesOnInk()
        rig.tracker.start("euclid1"); rig.settle(10)
        for (s in Chapters.triangle.steps.take(4)) { s.demo(rig); rig.settle(5) }
        rig.aimError = 25f
        Chapters.triangle.steps[4].demo(rig); rig.settle(5)
        assertTrue("euclid1.aim" !in rig.tracker.done)
        assertNotNull(rig.tracker.missed)
    }

    @Test fun anArrowLeftOutIsPointedOutBeforeItDrawsASecondLine() {
        val rig = Rig(lessons = Chapters.all).onPage(pages.getValue("tablet upright")).settlesOnInk()
        rig.tracker.start("euclid1"); rig.settle(10)
        for (s in Chapters.triangle.steps.take(4)) { s.demo(rig); rig.settle(5) }
        rig.tracker.done += "euclid1.aim"
        for (i in listOf(1, 0)) { val g = rig.legGrab(i); rig.drag(g, g + rig.legOut(i) * 3000f) }
        assertTrue(rig.tracker.missed.orEmpty(), rig.tracker.missed.orEmpty().startsWith("The arrow is out"))
    }

    @Test fun newStepsOnOtherPagesNeverIncludeTheChapters() {
        assertTrue(Tracker().newSteps().none { it.id.startsWith("euclid") })
        val ids = (Lessons.all + Chapters.all).flatMap { l -> l.steps.map { it.id } }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun aChapterCanBeDoneOver() {
        val rig = play(Chapters.triangle, pages.getValue("tablet upright"))
        rig.tracker.startOver()
        assertEquals("euclid1.line", rig.tracker.step?.id)
    }

    @Test fun drawingReadsCirclesArcsAndLines() {
        fun arc(cx: Float, cy: Float, r: Float, from: Int, to: Int) = FloatArray((to - from + 1) * 2).also { a ->
            for (k in from..to) { val p = Vec2.fromAngle(k * PI.toFloat() / 180f) * r; a[2 * (k - from)] = cx + p.x; a[2 * (k - from) + 1] = cy + p.y }
        }
        val d = Drawing.read(listOf(arc(100f, 100f, 50f, 0, 360), arc(300f, 100f, 60f, 10, 190), arc(300f, 100f, 60f, 185, 371),
            floatArrayOf(0f, 0f, 50f, 1f, 100f, 0f), floatArrayOf(0f, 0f, 50f, 30f, 100f, 0f), arc(500f, 500f, 80f, 0, 120)))
        assertEquals(3, d.circles.size)
        assertEquals(listOf(true, true, false), d.circles.map { it.whole })
        assertEquals(1, d.lines.size)
        assertTrue(abs(d.circles[1].c.x - 300f) < 0.5f)
        val m = d.moved(10f, 20f, 0.5f)
        assertEquals(55f, m.circles[0].c.x, 0.1f); assertEquals(60f, m.circles[0].c.y, 0.1f); assertEquals(25f, m.circles[0].r, 0.1f)
    }
}
