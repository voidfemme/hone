package dev.voidfemme.hone

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The system's magnifier needs a real screen to copy from. */
@Implements(android.widget.Magnifier::class)
class NoMagnifier {
    @Implementation fun show(x: Float, y: Float) {}
    @Implementation fun show(x: Float, y: Float, mx: Float, my: Float) {}
    @Implementation fun dismiss() {}
}

/**
 * THE APPARATUS AND THE PIVOTS ARE NOT TO CHANGE. This plays the same touches (fingers, two
 * fingers, the pen) on [ApparatusLayer] and [PivotLayer] as were once played on the app they come
 * from, and compares where every part went, every call to the host, and how it looked, with what
 * was recorded there (src/test/resources/instrument). Never record it again to make it pass: a
 * difference means the instrument changed, and that change has to go.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h1200dp-xhdpi", application = android.app.Application::class, shadows = [NoMagnifier::class])
class InstrumentUnchangedTest {
    private lateinit var activity: Activity
    private lateinit var root: FrameLayout
    private lateinit var apparatus: ApparatusLayer
    private lateinit var pivots: PivotLayer
    private lateinit var field: EditText
    private val log = StringBuilder()
    private val d = 2f
    // an arbitrary arrangement: the page, and the two places beside it
    private val page = RectF(0f, 0f, 1340f, 2400f)
    private val store = RectF(1380f, 900f, 1560f, 1080f)
    private val supply = RectF(1380f, 1200f, 1560f, 1380f)
    private var caret: RectF? = null

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = FrameLayout(activity)
        field = EditText(activity).apply { setText("some words to put a cursor in"); isFocusableInTouchMode = true; visibility = View.GONE }
        pivots = PivotLayer(activity)
        apparatus = ApparatusLayer(activity)
        root.addView(View(activity).apply { isFocusableInTouchMode = true }, FrameLayout.LayoutParams(-1, -1))
        root.addView(field, FrameLayout.LayoutParams(800, 120).apply { leftMargin = 100; topMargin = 2000 })
        root.addView(pivots, FrameLayout.LayoutParams(-1, -1))
        root.addView(apparatus, FrameLayout.LayoutParams(-1, -1))
        place(apparatus, pivots, { store }, { supply })
        with(apparatus) {
            pageRect = { page }; caretRect = { caret }; outerJaws = true
            measure = { a, b -> f(kotlin.math.hypot(b.x - a.x, b.y - a.y)) }
            onCursorOn = { at -> say("cursorOn", at); caret = RectF(500f, 700f, 500f, 760f); caretChanged(true) }
            onCursorOff = { say("cursorOff"); caret = null; caretChanged(false) }
            onCursorHome = { say("cursorHome"); caret = null; caretChanged(false) }
            onCursorDrag = { at, done -> if (done) say("cursorDrag", at); caret = RectF(at.x, 700f, at.x, 760f); wake() }
            onCursorHold = { say("cursorHold", it) }; onCursorStretch = { r, done -> if (done) say("stretch ${f(r)}") }
            onApparatusHold = { say("hold", it) }; onFoldedTap = { say("folded") }; onReadoutTap = { say("readout") }
            onInk = { pts -> say("ink ${pts.size}", pts.first()); say("  to", pts.last()) }
            onCue = { say("cue ${it.kind}") }
            penIsPivots = { at -> pivots.leadsUnder(at) }
            onFrame = { pivots.apparatusMoved() }
        }
        with(pivots) {
            pageRect = { page }
            hostRail = { apparatus.engine.chainRail() }; hostDot = { apparatus.engine.pinDot() }
            hostTurned = { apparatus.engine.dragTarget == dev.voidfemme.hone.core.apparatus.DragTarget.TRIANGLE }
            hostShowsRail = { apparatus.engine.visualMode == Mode.B && apparatus.engine.compass }
            onCue = { say("pivot cue ${it.kind}") }; onSay = { say("say $it") }; onNumberTap = { say("number ${it.id}") }
            onRing = { it?.let { v -> say("ring ${f(v.toFloat())}") } }
            onInk = { pts -> say("pivot ink ${pts.size}", pts.first()); say("  to", pts.last()) }
            onLines = { parts -> say("lines ${parts.size} ${parts.sumOf { it.size }}", parts.first().first()); say("  to", parts.last().last()) }
        }
        activity.setContentView(root)
        frames(5)
    }

    // ---------- playing ----------

    private fun f(v: Float) = String.format(Locale.ROOT, "%.1f", if (abs(v) < 0.05f) 0f else v)
    private fun say(s: String, at: PointF? = null) { log.append(s); at?.let { log.append(' ').append(f(it.x)).append(',').append(f(it.y)) }; log.append('\n') }
    private fun frames(n: Int) { repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) } }

    /** Where everything is once it has come to rest. */
    private fun state(what: String) {
        frames(90)
        val p = apparatus.engine.currentPose()
        val m = apparatus.engine
        say("== $what: ${m.mode}/${m.visualMode} at ${f(p.pivot.x)},${f(p.pivot.y)} angle ${f(deg(p.angle))} arrow ${f(deg(p.triAngle))} out ${f(p.triExt)} bars ${f(p.ext0)} ${f(p.ext1)} open ${f(p.unfold)} size ${f(p.size)} walls ${m.anchoredCount} parked ${m.parked}")
        for (q in pivots.chain.pivots) {
            val c = pivots.chain.centre(q); val t = pivots.chain.tip(q)
            say("   pivot ${q.id} ${f(c.x)},${f(c.y)} tip ${f(t.x)},${f(t.y)} parent ${q.parent} next ${q.next} speed ${q.speed.label} ${q.reverse} ${q.folded}")
        }
    }
    private fun deg(a: Float): Float { val t = Math.toDegrees(a.toDouble()).toFloat() % 360f; return if (t > 359.95f || t < -359.95f) 0f else if (t < -0.05f) t + 360f else t }

    private var downTime = 0L
    private fun send(action: Int, tool: Int, vararg pts: PointF) {
        val n = pts.size
        val props = Array(n) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = tool } }
        val coords = Array(n) { i -> MotionEvent.PointerCoords().apply { x = pts[i].x; y = pts[i].y; pressure = 0.5f; size = 0.05f } }
        val e = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, n, props, coords, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
        root.dispatchTouchEvent(e)
        e.recycle()
    }

    private val finger = MotionEvent.TOOL_TYPE_FINGER
    private val pen = MotionEvent.TOOL_TYPE_STYLUS

    private fun drag(pts: List<PointF>, tool: Int = finger, hold: Int = 6) {
        downTime = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, tool, pts.first()); frames(1)
        for (p in pts.drop(1)) { send(MotionEvent.ACTION_MOVE, tool, p); frames(1) }
        frames(hold)
        send(MotionEvent.ACTION_UP, tool, pts.last()); frames(1)
    }
    private fun line(a: PointF, b: PointF, n: Int = 20) = (0..n).map { PointF(a.x + (b.x - a.x) * it / n, a.y + (b.y - a.y) * it / n) }
    private fun arc(c: PointF, r: Float, from: Double, turn: Double, n: Int = 40) = (0..n).map { val t = from + turn * it / n; PointF(c.x + r * cos(t).toFloat(), c.y + r * sin(t).toFloat()) }
    private fun tap(p: PointF, tool: Int = finger) = drag(listOf(p), tool, hold = 1)
    private fun two(a: List<PointF>, b: List<PointF>) {
        downTime = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, finger, a[0]); frames(1)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), finger, a[0], b[0]); frames(1)
        for (i in 1 until a.size) { send(MotionEvent.ACTION_MOVE, finger, a[i], b[i]); frames(1) }
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), finger, a.last(), b.last()); frames(1)
        send(MotionEvent.ACTION_UP, finger, a.last()); frames(1)
    }
    private fun px(v: Vec2) = PointF(v.x * d, v.y * d)
    private val dot get() = px(apparatus.engine.currentPose().pivot)
    private fun bar(i: Int): PointF { val b = apparatus.engine.barPolygon(i, apparatus.engine.currentPose()); return px(b.reduce { p, q -> p + q } * (1f / b.size)) }
    private val arrow get() = px(apparatus.engine.kin.triangleVertices(apparatus.engine.currentPose()).let { it.reduce { p, q -> p + q } * (1f / it.size) })
    private val tip get() = px(apparatus.engine.kin.tip(apparatus.engine.currentPose()))

    private fun picture(name: String) {
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE); pivots.draw(c); apparatus.draw(c)
        RECORD?.let { dir ->
            File(dir, "${name.replace(' ', '-')}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return
        }
        val want = javaClass.getResourceAsStream("/instrument/${name.replace(' ', '-')}.png")!!.use { BitmapFactory.decodeStream(it) }
        assertEquals(want.width, b.width); assertEquals(want.height, b.height)
        val p = IntArray(b.width * b.height); val q = IntArray(p.size)
        b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); want.getPixels(q, 0, b.width, 0, 0, b.width, b.height)
        // a machine may smooth an edge a little differently: only pixels clearly another colour count
        val off = p.indices.count { i -> maxOf(abs(Color.red(p[i]) - Color.red(q[i])), abs(Color.green(p[i]) - Color.green(q[i])), abs(Color.blue(p[i]) - Color.blue(q[i]))) > 64 }
        assertTrue("$name looks different: $off pixels", off <= ALLOWED)
    }

    private fun check(name: String) {
        RECORD?.let { File(it, "$name.txt").writeText(log.toString()); return }
        val want = javaClass.getResourceAsStream("/instrument/$name.txt")!!.bufferedReader().readText().lines()
        val got = log.toString().lines()
        for (i in 0 until minOf(want.size, got.size)) assertTrue("$name line ${i + 1}: was\n${want[i]}\nis now\n${got[i]}", same(want[i], got[i]))
        assertEquals(want.size, got.size)
    }
    private val number = Regex("-?\\d+\\.\\d")
    private fun same(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.replace(number, "#") != b.replace(number, "#")) return false
        return number.findAll(a).zip(number.findAll(b)).all { (x, y) -> abs(x.value.toFloat() - y.value.toFloat()) <= 0.35f }
    }

    private fun takeOut(to: PointF = PointF(660f, 1100f)) { drag(line(PointF(store.centerX(), store.centerY()).let { px(apparatus.engine.currentPose().pivot) }, to, 30)); state("taken out") }

    // ---------- the apparatus ----------

    @Test fun everyMode() {
        state("stored"); picture("stored")
        tap(PointF(store.centerX() - 40f, store.centerY() + 30f)); state("folded tapped")
        takeOut(); picture("free")
        // a bar to each wall in turn: one wall, both walls
        drag(line(bar(0), PointF(10f, bar(0).y))); state("a bar pulled left"); picture("one wall")
        drag(line(bar(1), PointF(1335f, bar(1).y))); state("the other pulled right"); picture("two walls")
        drag(line(dot, PointF(dot.x, dot.y + 300f)), pen); state("the pen on the carriage")
        drag(line(dot, PointF(dot.x + 240f, dot.y + 20f)), pen); state("the pen on the carriage, along the line")
        drag(line(arrow, PointF(arrow.x, arrow.y - 160f))); state("the arrow pulled out"); picture("arrow out between walls")
        drag(line(tip, PointF(tip.x, tip.y - 260f)), pen); state("the pen on the arrow")
        drag(line(tip, PointF(tip.x - 300f, tip.y)), pen); state("the pen on the arrow, across")
        drag(line(dot, PointF(700f, 1300f))); state("dot dragged")
        // off the walls again
        drag(line(bar(0), PointF(dot.x - 60f, bar(0).y))); state("first bar pulled in")
        drag(line(bar(1), PointF(dot.x + 60f, bar(1).y))); state("second bar pulled in"); picture("back")
        drag(line(dot, px(Vec2(store.centerX() / d, store.centerY() / d)))); state("carried home")
        check("modes")
    }

    @Test fun compassTurnSizeAndCalipers() {
        takeOut()
        drag(line(arrow, PointF(arrow.x, arrow.y + 220f))); state("arrow out"); picture("compass")
        val c = dot; val r = kotlin.math.hypot(tip.x - c.x, tip.y - c.y)
        drag(arc(c, r, kotlin.math.atan2((tip.y - c.y).toDouble(), (tip.x - c.x).toDouble()), PI, 60), pen); state("half a circle with the pen"); picture("half a circle")
        drag(arc(c, r, kotlin.math.atan2((tip.y - c.y).toDouble(), (tip.x - c.x).toDouble()), -PI / 3, 30)); state("turned by the arrow")
        drag(line(arrow, dot)); state("arrow back in")
        apparatus.setCaliperWidth(420f); state("calipers at 420 px"); say("reads ${f(apparatus.caliperWidth() ?: -1f)} under ${apparatus.underLegs()?.let { f(it.left) + " " + f(it.top) + " " + f(it.right) }}"); picture("calipers")
        two(line(bar(0), PointF(bar(0).x - 80f, bar(0).y)), line(bar(1), PointF(bar(1).x + 80f, bar(1).y))); state("two fingers apart")
        drag(line(dot, dot), hold = 60); state("the dot held")
        // flung toward storage
        downTime = SystemClock.uptimeMillis()
        val a = dot; send(MotionEvent.ACTION_DOWN, finger, a); frames(1)
        var p = a
        repeat(6) { p = PointF(p.x + 60f, p.y - 12f); send(MotionEvent.ACTION_MOVE, finger, p); frames(1) }
        send(MotionEvent.ACTION_UP, finger, p); state("flung")
        apparatus.foldAway(); state("folded away")
        check("compass")
    }

    @Test fun theCursor() {
        takeOut()
        tap(dot); state("the dot tapped: the cursor"); picture("cursor")
        drag(line(dot, PointF(900f, 760f))); state("the cursor carried")
        drag(line(dot, dot), hold = 60); state("the cursor held")
        tap(dot); state("the cursor tapped: the apparatus again")
        tap(dot); state("the cursor once more")
        drag(line(dot, PointF(store.centerX(), store.centerY()))); state("carried home")
        // a text field takes it, and gives it back
        takeOut()
        field.visibility = View.VISIBLE; frames(3)
        field.requestFocus(); field.setSelection(5); state("in a text field"); picture("in a field")
        field.setSelection(12); state("the field's caret moved")
        field.clearFocus(); field.visibility = View.GONE; frames(40); state("the field gone")
        check("cursor")
    }

    // ---------- the pivots ----------

    private fun pull(to: PointF) { drag(line(PointF(supply.centerX(), supply.centerY()), to, 30)); frames(60) }
    private fun piece(i: Int) = pivots.chain.pivots.sortedBy { it.id }[i]
    private fun at(i: Int) = px(pivots.chain.centre(piece(i)))
    private fun tipOf(i: Int) = px(pivots.chain.tip(piece(i)))
    private fun arrowOf(i: Int) = px(pivots.chain.triangle(piece(i)).let { it.reduce { p, q -> p + q } * (1f / it.size) })

    /** Pulls pivot [i]'s arrow by its middle until its tip is at [to]. */
    private fun tipTo(i: Int, to: PointF) { val a = arrowOf(i); val t = tipOf(i); drag(line(a, PointF(to.x - (t.x - a.x), to.y - (t.y - a.y)))) }

    @Test fun compoundCurves() {
        picture("supply")
        pull(PointF(400f, 1000f)); pull(PointF(800f, 1000f)); state("two pivots"); picture("two pivots")
        tipTo(0, PointF(600f, 1000f)); tipTo(1, PointF(604f, 1002f)); state("tips met"); picture("tips met")
        val c = at(0); val r = kotlin.math.hypot(tipOf(0).x - c.x, tipOf(0).y - c.y)
        drag(arc(c, r, -PI / 2, PI / 2 + 0.6, 60), pen); state("the pen over the meeting")
        tap(PointF(600f, 1000f)); state("the meeting tapped")
        drag(line(at(1), PointF(supply.centerX(), supply.centerY()))); state("one put away")
        pivots.putAllAway(); state("all put away")
        check("curves")
    }

    @Test fun gearsAndString() {
        pull(PointF(600f, 900f)); pull(PointF(900f, 1100f)); pull(PointF(700f, 1500f))
        tipTo(0, at(1)); state("the first arrow on the second dot"); picture("linked")
        tap(at(1)); state("the linked dot tapped")
        pivots.typeSpeed(pivots.chain.byId(2)!!, Speed.parse("3/2")!!); state("speed typed"); picture("speed 3 to 2")
        val c = at(0); val r = kotlin.math.hypot(tipOf(0).x - c.x, tipOf(0).y - c.y)
        drag(arc(c, r, kotlin.math.atan2((tipOf(0).y - c.y).toDouble(), (tipOf(0).x - c.x).toDouble()), 2 * PI, 90), pen); state("the pen round the first circle"); picture("after a turn")
        tap(px(pivots.chain.numberAt(pivots.chain.byId(2)!!))); state("the number tapped")
        tipTo(1, at(1)); state("the last arrow folded: a string"); picture("string")
        drag(line(PointF(500f, 1300f), PointF(400f, 1100f), 30), pen); state("the pen in the string"); picture("in the string")
        check("gears")
    }

    // ---------- anything at all ----------

    /** Hundreds of touches at random, most of them on or near something that can be handled. */
    @Test fun anythingAtAll() {
        val rnd = Random(20)
        repeat(260) { n ->
            val near = ArrayList<PointF>().apply {
                add(dot); add(dot); add(arrow); add(bar(0)); add(bar(1)); add(tip); add(PointF(supply.centerX(), supply.centerY()))
                for (i in pivots.chain.pivots.indices) { add(at(i)); add(tipOf(i)); add(arrowOf(i)) }
            }
            val from = near[rnd.nextInt(near.size)].let { PointF(it.x + rnd.nextInt(-8, 9), it.y + rnd.nextInt(-8, 9)) }
            val other = near[rnd.nextInt(near.size)]
            val to = if (rnd.nextInt(3) == 0) PointF(other.x, other.y) else PointF(rnd.nextInt(0, 1600).toFloat(), rnd.nextInt(0, 2400).toFloat())
            when (rnd.nextInt(8)) {
                0 -> tap(from)
                1 -> tap(from, pen)
                2 -> two(line(from, to), line(other, PointF(rnd.nextInt(0, 1340).toFloat(), rnd.nextInt(0, 2400).toFloat())))
                3, 4 -> drag(line(from, to, 6 + rnd.nextInt(20)), pen)
                5 -> drag(listOf(from), finger, hold = 45)
                else -> drag(line(from, to, 5 + rnd.nextInt(25)), finger, rnd.nextInt(8))
            }
            state("$n")
            if (pivots.chain.pivots.size > 6) { pivots.putAllAway(); state("cleared") }
        }
        picture("anything")
        check("anything")
    }

    private companion object {
        /** Set only by whoever made this package, on the original app. */
        val RECORD: File? = System.getenv("RECORD_INSTRUMENT_ORIGINAL")?.let { File(it).apply { mkdirs() } }
        const val ALLOWED = 60
    }
}
