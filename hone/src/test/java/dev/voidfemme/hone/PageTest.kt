package dev.voidfemme.hone

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.Lists
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.apparatus.Mode as Shape
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** The desktop's activity has no display of its own to ask for; this gives the pen's motion prediction the default one. */
@Implements(className = "androidx.input.motionprediction.common.PredictionEstimator\$Api30Impl", isInAndroidSdk = false)
class DefaultDisplay {
    companion object {
        @JvmStatic @Implementation fun getDisplayForContext(context: android.content.Context): android.view.Display =
            context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)
    }
}

/**
 * The harness opened as the app opens it, and [HonePage]'s operations run on a real document.
 * It shows how each is called; whatever screen replaces the harness can keep these as they are.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h1200dp-xhdpi", application = android.app.Application::class, shadows = [NoMagnifier::class, DefaultDisplay::class],
    instrumentedPackages = ["androidx.input.motionprediction"])
class PageTest {
    private lateinit var screen: ActivityController<MainActivity>
    private lateinit var page: HonePage

    @Before fun open() {
        fresh()
        // frames come only as the clock is moved on
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        screen = Robolectric.buildActivity(MainActivity::class.java).setup()
        page = MainActivity::class.java.getDeclaredField("page").apply { isAccessible = true }.get(screen.get()) as HonePage
        page.set("ml-kit", "off")
        page.set("type-font", "sans")
        wait("the first document") { page.height > 0f }
        idle(300)
    }

    /** As in a new process: nothing kept in memory, and the recognizer's library started as its own provider would. */
    private fun fresh() {
        val engine = Engine::class.java.getDeclaredField("instance").apply { isAccessible = true }
        engine.set(null, null)
        runCatching { com.google.mlkit.common.MlKit.initialize(org.robolectric.RuntimeEnvironment.getApplication()) }
    }

    /** Lets what's due in the next [ms] happen, on the main thread. */
    private fun idle(ms: Long = 64) = repeat((ms / 16).toInt().coerceAtLeast(1)) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }

    /** Documents are read and words are typed on other threads. */
    private fun wait(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (!ok()) { idle(); Thread.sleep(5); assertTrue("waited too long for $what", System.nanoTime() < end) }
    }

    private val words get() = page.document.words
    private val figures get() = page.document.items.filterIsInstance<DocFigure>()
    private fun type(text: String) {
        val had = words.size
        page.typeIn(text, null)
        wait("typed words") { words.size >= had + text.split(' ', '\n').count { it.isNotBlank() } }
        idle()
    }

    /** The pen, through the window as Android sends it. */
    private fun pen(vararg at: Pair<Float, Float>) {
        val root = screen.get().findViewById<ViewGroup>(android.R.id.content)
        val t0 = SystemClock.uptimeMillis()
        for ((i, p) in at.withIndex()) {
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
            val xy = arrayOf(MotionEvent.PointerCoords().apply { x = p.first; y = p.second; pressure = 0.5f; size = 0.1f })
            val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; at.lastIndex -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, 1, props, xy, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0)
            root.dispatchTouchEvent(e); e.recycle(); idle(16)
        }
    }

    private fun line(x0: Double, y0: Double, x1: Double, y1: Double, id: Long) =
        InkStroke((0..20).map { InkPoint((x0 + (x1 - x0) * it / 20).toFloat(), (y0 + (y1 - y0) * it / 20).toFloat(), 0.5f, 0f, 0f, it * 8L) }, android.graphics.Color.BLACK, 4f, id = id)

    @Test fun opensWithTheApparatusFolded() {
        assertTrue(page.surface.width > 0)
        assertEquals(Shape.A, page.apparatus.engine.mode)
        assertEquals("", page.caliperWidth())
    }

    @Test fun thePenWritesAndDraws() {
        page.setMode(HonePage.Mode.DOODLE)
        pen(*(0..30).map { 300f + it * 10f to 900f + it * 6f }.toTypedArray())
        assertTrue("the ink waits first", page.waiting)
        page.putInWriting(); idle()
        assertEquals(1, figures.size)
        page.setMode(HonePage.Mode.PEN)
        pen(*(0..12).map { 300f + it * 4f to 500f + (if (it % 2 == 0) 0f else 30f) }.toTypedArray())
        page.putInWriting(); idle()
        assertTrue(page.document.words.isNotEmpty() || figures.size > 1)
        page.undoLast(); idle()
        assertEquals(1, figures.size)
        assertEquals(0, page.document.words.size)
    }

    @Test fun textIsStyledListedMovedAndUndone() {
        type("one two three")
        val ids = words.map { it.id }.toSet()
        page.style(ids) { it.copy(bold = true) }
        assertTrue(words.all { it.style.bold })
        page.heading(ids, 1); idle()
        assertEquals(1, page.headings().size)
        page.heading(ids, 0); page.clearStyle(ids)
        assertFalse(words.any { it.style.bold })
        page.setList(ids, Lists.Kind.BULLET); idle(300)
        page.indent(ids, 1)
        page.undoLast()
        page.selectAll()
        assertTrue(page.selection.isNotEmpty())
        page.copySelection()
        page.selection = emptySet()
        val n = words.size
        page.caretAtEnd(); page.pasteInk(); idle()
        assertTrue(words.size > n)
        page.undoLast()
        assertEquals(n, words.size)
    }

    @Test fun findsAndReplaces() {
        type("red blue red")
        page.find("red"); idle()
        assertEquals(2, page.found)
        page.replaceFound("green", useInk = false, all = true)
        wait("the replacing") { words.count { it.text?.text == "green" } == 2 }
        page.endFind()
    }

    @Test fun aDrawnTableBecomesCells() {
        page.setMode(HonePage.Mode.DOODLE)
        var id = 1L
        // each line meets one before it: a line far from the rest would be a drawing of its own
        for (i in 0..2) {
            page.addStroke(line(300.0, 600.0 + i * 160, 900.0, 600.0 + i * 160, id++), drawing = true)
            page.addStroke(line(300.0 + i * 300, 600.0, 300.0 + i * 300, 920.0, id++), drawing = true)
        }
        page.putInWriting(); idle(300)
        assertEquals(1, page.tableCands.size)
        page.openTable(page.tableCands[0]); page.makeTable(); idle(300)
        val t = page.document.tables.single()
        assertEquals(2, t.grid.columns); assertEquals(2, t.grid.rowCount)
        page.addRow(t.id, 0); page.addColumn(t.id, 0)
        assertEquals(3, page.table(t.id)!!.grid.columns); assertEquals(3, page.table(t.id)!!.grid.rowCount)
        page.unmakeTable(t.id)
        assertTrue(page.document.tables.isEmpty())
    }

    @Test fun layersPaperAndControls() {
        page.setMode(HonePage.Mode.DOODLE)
        page.addStroke(line(300.0, 700.0, 800.0, 900.0, 5L), drawing = true); page.putInWriting(); idle()
        val layer = page.addLayer()
        page.moveSelectionToLayer(figures.toList(), layer)
        page.lockLayer(layer, true); idle()
        page.selectAll()
        assertTrue("a locked layer isn't selected", page.selection.isEmpty())
        page.lockLayer(layer, false)
        val c = page.placeControl(ControlKind.SLIDER)
        assertNotNull(c)
        page.bindControl(c!!, Binding.Setting("letter-size"))
        page.deleteControl(c)
        val size = page.paperSizes().first()
        page.setPaper(PageSetup(size.name, size.widthMm, size.heightMm)); idle(300)
        assertNotNull(page.document.meta.page)
        page.setPaper(null)
        assertNull(page.document.meta.page)
    }

    @Test fun documentsLinkAndComeBack() {
        type("first page")
        val first = page.document.id
        val other = page.linkToNew(setOf(words[0].id), "Second")
        page.openAt(other)
        wait("the second document") { page.document.id == other }
        idle(300)
        assertTrue(page.canFollowBack)
        page.followBack()
        wait("the first document") { page.document.id == first && words.size == 2 }
        page.addTags("blue, green")
        assertEquals(listOf("blue", "green"), page.tags().map { it.label })
        var hits = -1
        page.search("Second") { h, _ -> hits = h.size }
        wait("the search") { hits > 0 }
    }

    @Test fun everySettingTakesItsOwnValue() {
        for (s in Settings.all) {
            val now = page.get(s.key)!!
            assertNull("${s.key} = $now", page.set(s.key, now))
            assertEquals(s.key, now, page.get(s.key))
        }
        assertNotNull(page.set("letter-size", "enormous"))
        page.setNight(true); page.setNight(false)
        page.letterSize(20f); idle(300)
        assertEquals("20", page.get("letter-size"))
    }

    @Test fun aRestartKeepsTheDocument() {
        type("kept words")
        screen.pause().stop().destroy()
        open()
        wait("the words again") { words.map { it.text?.text } == listOf("kept", "words") }
    }

    @Test fun everythingIsOnTheScreenOnce() {
        val root = page.surface.parent as ViewGroup
        val order = (0 until root.childCount).map { root.getChildAt(it) }
        assertTrue(order.indexOf(page.surface as View) < order.indexOf(page.pivots as View))
        assertTrue(order.indexOf(page.pivots as View) < order.indexOf(page.apparatus as View))
    }

    /** Writing copied from a prompt: found letter by letter, a boundary moved, kept as samples. */
    @Test fun practiceKeepsLetterSamples() {
        val practice = Practice(page.library)
        for (k in Practice.Kind.entries) repeat(3) { assertTrue(practice.next(k, it).isNotBlank()) }
        // two joined humps, as an "n" after an "n"
        val hump = (0..60).map { i ->
            InkPoint(200f + i * 4f, (600 - 60 * kotlin.math.abs(kotlin.math.sin(i * Math.PI / 15))).toFloat(), 0.5f, 0f, 0f, i * 8L)
        }
        var done: Boolean? = null
        practice.check(listOf(InkStroke(hump, android.graphics.Color.BLACK, 4f, id = 900)), "nn") { done = it }
        wait("the check") { done != null }
        assertEquals(true, done)
        assertEquals(1, practice.words.size)
        val w = practice.words[0]
        assertEquals("nn", w.text)
        val r = w.range(1)
        val to = w.ink.points[(r.first + r.last) / 2]
        assertTrue(w.moveBoundary(1, to.x, to.y))
        assertTrue(w.letters[1].start in r)
        assertEquals(w.letters[0].end, w.letters[1].start)
        var kept: Int? = null
        var answered = false
        practice.accept { kept = it; answered = true }
        wait("the samples") { answered }
        assertTrue("samples kept", (kept ?: 0) >= 2)
        assertTrue(page.library.samplesOf("n").size >= 2)
        assertTrue(practice.words.isEmpty())
    }
}
