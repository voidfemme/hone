package dev.voidfemme.hone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import dev.voidfemme.hone.core.DocFigure
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

/** The whole app opened at the tablet's own size, and worked only by touches on what is on screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = OnScreen.UPRIGHT, application = android.app.Application::class, shadows = [NoMagnifier::class, DefaultDisplay::class],
    instrumentedPackages = ["androidx.input.motionprediction"])
abstract class OnScreen {
    protected lateinit var screen: ActivityController<MainActivity>
    protected lateinit var page: HonePage
    protected val d get() = page.activity.resources.displayMetrics.density

    /** What is stored before the app starts (a hand, a theme). */
    protected open fun before(prefs: Prefs) {}

    @Before fun open() {
        Engine::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        PalmGuard.Pen.hovering = false; PalmGuard.Pen.down = false; PalmGuard.Pen.seenAt = 0; PalmGuard.Pen.liftedAt = 0
        val app = RuntimeEnvironment.getApplication()
        runCatching { com.google.mlkit.common.MlKit.initialize(app) }
        Prefs(app).also { it.mlKit = false; before(it) }
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        screen = Robolectric.buildActivity(MainActivity::class.java).setup()
        page = MainActivity::class.java.getDeclaredField("page").apply { isAccessible = true }.get(screen.get()) as HonePage
        // the page is laid out, empty, before its document has been read: that has to be over too
        val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
        wait("the document") { loading.get(page) == null && page.height > 0f }
        idle(300)
    }

    protected fun idle(ms: Long = 64) = repeat((ms / 16).toInt().coerceAtLeast(1)) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }

    protected fun wait(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (!ok()) { idle(); Thread.sleep(5); assertTrue("waited too long for $what", System.nanoTime() < end) }
    }

    protected val words get() = page.document.words
    protected val figures get() = page.document.items.filterIsInstance<DocFigure>()

    /** Words to work on (typing them is another part's test). */
    protected fun given(text: String) {
        val had = words.size
        page.typeIn(text, null)
        wait("the words") { words.size >= had + text.split(' ', '\n').count { it.isNotBlank() } }
        idle(300)
    }

    private val root get() = screen.get().findViewById<ViewGroup>(android.R.id.content)

    /** Everything on screen, seen and as large as something. */
    protected fun views(v: View = root): List<View> = if (v.visibility != View.VISIBLE) emptyList() else
        listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } } ?: emptyList())
    protected fun find(name: String): View? = views().firstOrNull { it.contentDescription?.toString() == name && it.width > 0 }
    protected fun key(name: String): View = find(name) ?: throw AssertionError("no \"$name\" on screen; there are " + views().mapNotNull { it.contentDescription })
    protected fun at(v: View, fx: Float = 0.5f, fy: Float = 0.5f): Pair<Float, Float> {
        val a = IntArray(2); v.getLocationInWindow(a); val b = IntArray(2); root.getLocationInWindow(b)
        return a[0] - b[0] + v.width * fx to a[1] - b[1] + v.height * fy
    }
    /** A spot on the page (its own px) in the window's. */
    protected fun onPage(x: Float, y: Float): Pair<Float, Float> { val (l, t) = at(page.surface, 0f, 0f); return l + x to t + y }
    protected fun onWord(text: String): Pair<Float, Float> {
        val b = page.shownWords.first { it.info?.text == text }.box
        return onPage(b.centerX(), b.centerY())
    }

    /** One or more pointers, each its tool and where it is at each moment; null while it is off the glass. */
    protected inner class Touch(private vararg val tools: Int) {
        private val where = arrayOfNulls<Pair<Float, Float>>(tools.size)
        private var t0 = 0L
        /** The pen's own button is held. */
        var button = false
        private fun send(action: Int, which: Int = 0) {
            val on = where.indices.filter { where[it] != null }
            val props = on.map { i -> MotionEvent.PointerProperties().apply { id = i; toolType = tools[i] } }.toTypedArray()
            val xy = on.map { i -> MotionEvent.PointerCoords().apply { x = where[i]!!.first; y = where[i]!!.second; pressure = 0.5f; size = 0.05f } }.toTypedArray()
            val pen = on.any { tools[it] == PEN }
            val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action or (on.indexOf(which) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), on.size, props, xy, 0, if (button) MotionEvent.BUTTON_STYLUS_PRIMARY else 0, 1f, 1f, 0, 0,
                if (pen) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
            root.dispatchTouchEvent(e); e.recycle(); idle(16)
        }
        fun down(at: Pair<Float, Float>, i: Int = 0) = apply {
            val first = where.all { it == null }
            if (first) t0 = SystemClock.uptimeMillis()
            where[i] = at
            send(if (first) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, i)
        }
        fun move(vararg at: Pair<Int, Pair<Float, Float>>) = apply { for ((i, p) in at) where[i] = p; send(MotionEvent.ACTION_MOVE, where.indices.first { where[it] != null }) }
        fun to(end: Pair<Float, Float>, steps: Int = 8, i: Int = 0) = apply {
            val a = where[i]!!
            for (k in 1..steps) move(i to (a.first + (end.first - a.first) * k / steps to a.second + (end.second - a.second) * k / steps))
        }
        fun up(i: Int = 0) = apply {
            val last = where.count { it != null } == 1
            send(if (last) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, i)
            where[i] = null
        }
        fun cancel() { send(MotionEvent.ACTION_CANCEL, where.indices.first { where[it] != null }); where.fill(null) }
    }

    /** The pen with its button held, from [a] to [b], in Samsung's own numbers, through the activity as Android gives it. */
    protected fun samsung(a: Pair<Float, Float>, b: Pair<Float, Float>) {
        val (ox, oy) = IntArray(2).also { root.getLocationInWindow(it) }.let { it[0] to it[1] }; val t0 = SystemClock.uptimeMillis()
        for (k in 0..9) {
            val f = minOf(k, 8) / 8f
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = PEN })
            val xy = arrayOf(MotionEvent.PointerCoords().apply { x = ox + a.first + (b.first - a.first) * f; y = oy + a.second + (b.second - a.second) * f; pressure = 0.5f })
            val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), if (k == 0) 211 else if (k == 9) 212 else 213, 1, props, xy, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            screen.get().dispatchTouchEvent(e); e.recycle(); idle(16)
        }
    }
    protected fun finger() = Touch(FINGER)
    protected fun pen() = Touch(PEN)
    protected fun tap(at: Pair<Float, Float>) { finger().down(at).up(); idle() }
    protected fun press(name: String) = tap(at(key(name)))
    /** The cursor that stands in [where]: the page, or whichever field is typed in (the shell). */
    protected fun loose(where: View) = views().filterIsInstance<LooseCursor>().single { it.parent === where }
    /** The page's cursor tapped, by its circle: its keys come, or go. */
    protected fun tapCursor() { val c = loose(page.surface); val p = (c.shown ?: throw AssertionError("no cursor")).dot0; tap(at(c, p.x * d / c.width, p.y * d / c.height)); idle(500) }
    protected fun ink(vararg at: Pair<Float, Float>) { val p = pen().down(at[0]); for (q in at.drop(1)) p.move(0 to q); p.up(); idle() }
    /** The pen is gone from the glass long enough for fingers to count again. */
    protected fun penAway() = idle(700)

    /** What is on screen, kept under build/pictures to be looked at. */
    protected fun picture(name: String) {
        // the ink is painted on a thread of its own, which the test's clock doesn't wait for
        val ink = views(page.surface).filterIsInstance<DocInkView>().single()
        val busy = DocInkView::class.java.getDeclaredField("painting").apply { isAccessible = true }
        idle(200); wait("the ink to be painted") { !busy.getBoolean(ink) }; idle()
        val v = root
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val f = File("build/pictures/$name.png"); f.parentFile!!.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    companion object {
        const val UPRIGHT = "w800dp-h1333dp-hdpi"
        const val SIDEWAYS = "w1333dp-h800dp-land-hdpi"
        const val FINGER = MotionEvent.TOOL_TYPE_FINGER
        const val PEN = MotionEvent.TOOL_TYPE_STYLUS
    }
}
