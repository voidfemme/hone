package dev.voidfemme.hone

import android.graphics.PointF
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import dev.voidfemme.hone.core.apparatus.Mode as Shape
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.tutorial.About
import dev.voidfemme.hone.core.apparatus.tutorial.Drawing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import kotlin.math.PI
import kotlin.math.abs

/** [HonePage] with the least that can hold it. Where the storage is means nothing. */
class PlainScreen : ComponentActivity() {
    lateinit var page: HonePage
    lateinit var root: FrameLayout
    var chapterChanges = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        val storage = View(this)
        page = HonePage(this, object : HonePage.Host {
            override fun storage() = storage
            override fun chapterChanged() { chapterChanges++ }
        })
        root.addView(page.surface, FrameLayout.LayoutParams(1340, -1))
        root.addView(storage, FrameLayout.LayoutParams(180, 180).apply { leftMargin = 1380; topMargin = 900 })
        root.addView(page.pivots, FrameLayout.LayoutParams(-1, -1))
        root.addView(page.apparatus, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        root.post { page.open() }
    }
    override fun onPause() { page.paused(); super.onPause() }
    override fun onDestroy() { page.closed(); super.onDestroy() }
}

/** The construction chapters done by hand on a real page, and the one switch for settling and steps. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h1200dp-xhdpi", application = android.app.Application::class, shadows = [NoMagnifier::class, DefaultDisplay::class],
    instrumentedPackages = ["androidx.input.motionprediction"])
class ConstructionTest {
    private lateinit var screen: ActivityController<PlainScreen>
    private val page get() = screen.get().page
    private val engine get() = page.apparatus.engine
    private val chapter get() = page.chapter!!

    @Before fun open() {
        Engine::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        runCatching { com.google.mlkit.common.MlKit.initialize(org.robolectric.RuntimeEnvironment.getApplication()) }
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        screen = Robolectric.buildActivity(PlainScreen::class.java).setup()
        page.set("ml-kit", "off")
        ready()
    }

    // ---------- a hand: a finger moves, the pen draws; places are the apparatus's dp ----------

    private fun frames(n: Int) = repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
    private fun wait(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (!ok()) { frames(2); Thread.sleep(5); assertTrue("waited too long for $what", System.nanoTime() < end) }
    }
    /** The page is laid out, empty, before its document has been read: that has to be over too. */
    private val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
    private fun ready() { wait("the document") { loading.get(page) == null && page.height > 0f && page.drawnIds() != null }; frames(20) }

    private val finger = MotionEvent.TOOL_TYPE_FINGER
    private val pen = MotionEvent.TOOL_TYPE_STYLUS

    private fun go(path: List<Vec2>, tool: Int = finger) {
        val d = page.apparatus.resources.displayMetrics.density
        val t0 = SystemClock.uptimeMillis()
        fun send(action: Int, at: Vec2) {
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
            val xy = arrayOf(MotionEvent.PointerCoords().apply { x = at.x * d; y = at.y * d; pressure = 0.5f; size = 0.05f })
            val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, 1, props, xy, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
            screen.get().root.dispatchTouchEvent(e); e.recycle(); frames(1)
        }
        send(MotionEvent.ACTION_DOWN, path.first())
        for (p in path.drop(1)) send(MotionEvent.ACTION_MOVE, p)
        frames(6)
        send(MotionEvent.ACTION_UP, path.last())
        frames(50)
    }
    private fun drag(a: Vec2, b: Vec2, tool: Int = finger) = go((0..30).map { a.lerp(b, it / 30f) }, tool)

    private val dot get() = engine.pivot.value
    private val tip get() = engine.kin.tip(engine.currentPose())
    private val reach get() = tip.distanceTo(dot)
    private fun leg(i: Int) = engine.barPolygon(i).let { p -> p.reduce { a, b -> a + b } / p.size.toFloat() }
    private fun pull(i: Int, by: Float) { val g = leg(i); drag(g, g + (g - dot).normalized() * by) }
    private fun walls() { pull(1, 900f); pull(0, 900f); assertEquals(Shape.D, engine.mode) }
    private fun takeOut() = drag(dot, Vec2(330f, 560f))
    private fun reopen() { go(listOf(dot)); if (engine.mode == Shape.A) drag(dot, dot + Vec2(0f, 30f)); assertEquals(Shape.B, engine.mode) }
    private fun arrowTo(r: Float) { val t = tip; drag(t, t + (t - dot).normalized() * (r - reach)) }
    private fun arrowIn() { val t = tip; drag(t, t - (t - dot).normalized() * (reach + 200f)) }
    /**
     * Lands 5 dp off, as a finger does: it has to settle by itself. Where several lines run through
     * nearly one place their crossings lie a little apart, so it is held to what the chapters allow (4).
     */
    private fun carry(to: Vec2) { drag(dot, to + Vec2(4f, -3f)); assertEquals("settled at $to, is at $dot", 0f, dot.distanceTo(to), 4f) }
    private fun carryOnto(l: Drawing.Line, x: Float) { drag(dot, Vec2(x + 4f, l.a.y - 3f)); assertEquals("settled on the line", 0f, l.off(dot), 1f) }
    private fun circle() {
        val c = dot; val r = reach; val a = (tip - c).angle()
        go((0..124).map { c + Vec2.fromAngle(a + (2 * PI * it / 120).toFloat()) * r }, pen)
    }
    private fun aim(at: Vec2) {
        pull(1, 60f)
        var by = (at - dot).angle() - engine.angle.value
        while (by > PI / 2) by -= PI.toFloat()
        while (by < -PI / 2) by += PI.toFloat()
        val c = dot; val t = tip - c
        // a degree and a half short
        val turn = by - 0.026f * (if (by < 0) -1 else 1)
        go((0..60).map { c + t.rotate(turn * it / 60f) })
    }
    private fun rule(from: Vec2, to: Vec2) { if (dot.distanceTo(from) > 9f) drag(dot, from); drag(dot, to, pen) }

    // ---------- doing the chapters ----------

    private val drawn: Drawing get() = page.drawnShapes(emptySet())!!

    /** What a step is said to be must be the step after it is done, and no further. */
    private fun step(id: String, does: () -> Unit) {
        assertEquals(id, chapter.step?.id)
        val n = chapter.at
        does()
        assertEquals("$id: said ${chapter.said}; ${engine.mode} circles ${drawn.circles.map { "${it.c} ${it.r} ${it.turn}" }} lines ${drawn.lines.map { "${it.a} ${it.b}" }}", n + 1, chapter.at)
    }

    private fun longLine() { if (engine.mode == Shape.A) takeOut(); walls(); rule(Vec2(60f, dot.y), Vec2(610f, dot.y)) }
    private fun openCompass(r: Float) { reopen(); arrowTo(r) }
    private fun twoCircles(ch: String) {
        step("$ch.line") { longLine() }
        step("$ch.arrow") { openCompass(140f) }
        step("$ch.first") { carryOnto(drawn.lines[0], 270f); circle() }
        val c = drawn.circles[0]
        step("$ch.second") { carry(c.c + Vec2(c.r, 0f)); circle() }
    }

    private fun triangle() {
        twoCircles("euclid1")
        val (a, b) = drawn.circles.map { it.c }; val r = drawn.circles[0].r
        val top = (a + b) * 0.5f - Vec2(0f, r * 0.8660254f)
        step("euclid1.aim") { arrowIn(); carry(top); aim(a) }
        step("euclid1.side") { walls(); rule(top, a) }
        step("euclid1.last") { reopen(); carry(top); aim(b); walls(); rule(top, b) }
        val sides = drawn.lines.drop(1)
        assertEquals(2, sides.size)
        for (s in sides) assertEquals(r, s.length, 0.03f * r)
    }

    private fun half() {
        step("euclid2.line") { if (engine.mode == Shape.A) takeOut(); walls(); rule(Vec2(220f, dot.y), Vec2(450f, dot.y)) }
        val l = drawn.lines[0]
        step("euclid2.arrow") { openCompass(0.8f * l.length) }
        step("euclid2.first") { carry(l.a); circle() }
        step("euclid2.second") { carry(l.b); circle() }
        val r = drawn.circles[0].r; val h = kotlin.math.sqrt(r * r - l.length * l.length / 4f); val mid = (l.a + l.b) * 0.5f
        val top = mid - Vec2(0f, h); val foot = mid + Vec2(0f, h)
        step("euclid2.aim") { arrowIn(); carry(top); aim(foot) }
        step("euclid2.cut") { walls(); rule(top, foot) }
        step("euclid2.middle") { reopen(); carry(mid) }
    }

    private fun square() {
        twoCircles("euclid3")
        val (a, b) = drawn.circles.map { it.c }; val s = drawn.circles[0].r
        val p = (a + b) * 0.5f - Vec2(0f, s * 0.8660254f); val q = a + p - b; val high = p + q - a
        val d = a - Vec2(0f, s); val e = b - Vec2(0f, s)
        step("euclid3.third") { carry(p); circle() }
        step("euclid3.fourth") { carry(q); circle() }
        step("euclid3.up") { arrowIn(); carry(high); aim(a); walls(); rule(high, a) }
        step("euclid3.fifth") { openCompass(90f); carry(a); arrowTo(s + 3f); assertEquals(s, reach, 0.6f); carry(d); circle() }
        step("euclid3.top") { arrowIn(); carry(d); aim(e); walls(); rule(d, e) }
        step("euclid3.side") { reopen(); carry(e); aim(b); walls(); rule(e, b) }
    }

    private fun played(id: String, does: () -> Unit) {
        assertNotNull(page.startChapter(id))
        val said = screen.get().chapterChanges
        does()
        assertTrue(chapter.finished)
        assertNull(chapter.step)
        assertEquals(chapter.steps.size, chapter.at)
        assertTrue(chapter.finish.isNotBlank())
        assertTrue("the host is told of every step", screen.get().chapterChanges - said >= chapter.steps.size)
    }

    @Test fun threeEqualSides() = played("euclid1") { triangle() }
    @Test fun aLineCutInHalf() = played("euclid2") { half() }
    @Test fun aSquare() = played("euclid3") { square() }

    @Test fun everyConstructionIsPlayedHere() = assertEquals(listOf("euclid1", "euclid2", "euclid3"), Construction.all.map { it.id })

    @Test fun aWrongCircleIsPointedOutAndUndone() {
        page.startChapter("euclid1")
        step("euclid1.line") { longLine() }
        step("euclid1.arrow") { openCompass(140f) }
        // well off the line
        drag(dot, Vec2(330f, drawn.lines[0].a.y - 200f)); circle()
        assertEquals("euclid1.first", chapter.step?.id)
        assertTrue(chapter.said, chapter.said.orEmpty().startsWith("The middle of that circle is off the line"))
        page.undoLast(); frames(40)
        assertEquals(0, drawn.circles.size)
        step("euclid1.first") { carryOnto(drawn.lines[0], 270f); circle() }
        assertNull(chapter.said)
    }

    @Test fun euclidsWordsComeAndGoWithTheFigure() {
        page.startChapter("euclid1")
        assertTrue(chapter.passages.isEmpty())
        triangle()
        val all = chapter.passages
        assertTrue(all.any { it.id == "euclid1.story3" })
        val points = all.mapNotNull { p -> (p.about as? About.Point)?.let { p.text to it.at } }.toMap()
        assertEquals(setOf("A", "B", "C"), points.keys)
        // on the figure's own corners, where they are on the screen
        assertEquals(0f, points.getValue("A").distanceTo(drawn.circles[0].c), 0.5f)
        assertEquals(0f, points.getValue("B").distanceTo(drawn.circles[1].c), 0.5f)
        // the last side undone: only what was said of it goes, and the host hears of it
        val told = screen.get().chapterChanges
        page.undoLast(); frames(60)
        assertEquals(listOf("euclid1.story3"), all.map { it.id } - chapter.passages.map { it.id }.toSet())
        assertTrue(screen.get().chapterChanges > told)
        // the page scrolled: they go with the drawing
        val before = (chapter.passages.first { it.id == "euclid1.A" }.about as About.Point).at
        page.scrollBy(60f); frames(20)
        val by = page.scrolled / page.apparatus.resources.displayMetrics.density
        assertEquals(before.y - by, (chapter.passages.first { it.id == "euclid1.A" }.about as About.Point).at.y, 0.6f)
    }

    @Test fun itIsPickedUpWhereItWasLeftAndStartedOver() {
        page.startChapter("euclid1")
        step("euclid1.line") { longLine() }
        page.putInWriting(); frames(100)
        val doc = page.document.id
        // the app closed and opened again
        screen.pause().stop().destroy()
        open()
        assertEquals(doc, page.document.id)
        assertNull(page.chapter)
        page.startChapter("euclid1"); frames(5)
        assertEquals("euclid1.arrow", chapter.step?.id)
        assertEquals(1, drawn.lines.size)
        // over again: the old line is still there, and doesn't count
        chapter.startOver(); frames(5)
        assertEquals("euclid1.line", chapter.step?.id)
        assertEquals(1, drawn.lines.size)
        page.apparatus.engine.let { if (it.mode == Shape.A) takeOut() }
        assertEquals("euclid1.line", chapter.step?.id)
        // another document ends it, and there it begins fresh
        page.newDoc(); wait("the new document") { page.document.id != doc }
        assertNull(page.chapter)
        ready()
        page.startChapter("euclid1"); frames(5)
        assertEquals(0, chapter.at)
        page.endChapter()
        assertNull(page.chapter)
        assertNull(page.startChapter("no such chapter"))
    }

    @Test fun aLineStillWaitingCanBeSettledOnAtOnce() {
        takeOut(); walls(); rule(Vec2(60f, dot.y), Vec2(400f, dot.y))
        assertTrue(page.waiting)
        val end = drawn.lines[0].b
        reopen()
        drag(dot, end + Vec2(5f, -4f))
        assertEquals(0f, dot.distanceTo(end), 1f)
    }

    @Test fun oneSwitchTurnsSettlingAndStepsOffAndOn() {
        assertTrue(page.snapping)
        takeOut(); walls(); rule(Vec2(60f, dot.y), Vec2(400f, dot.y))
        val end = drawn.lines[0].b
        reopen()
        drag(dot, end + Vec2(-60f, 80f))
        page.snapping = false
        assertEquals("off", page.get("snapping"))
        assertFalse(engine.snapping); assertFalse(page.pivots.chain.ringClicks)
        drag(dot, end + Vec2(5f, -4f))
        assertEquals("goes where it is put", 0f, dot.distanceTo(end + Vec2(5f, -4f)), 0.6f)
        // the setting is the same switch, and it is kept
        assertNull(page.set("snapping", "on"))
        assertTrue(page.snapping); assertTrue(engine.snapping); assertTrue(page.pivots.chain.ringClicks)
        page.snapping = false
        screen.pause().stop().destroy(); open()
        assertFalse(page.snapping); assertFalse(engine.snapping); assertFalse(page.pivots.chain.ringClicks)
    }
}
