package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.ApparatusConfig
import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.InputDevice
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.TAU_F
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds
import dev.voidfemme.hone.core.apparatus.radiansToDegrees
import dev.voidfemme.hone.core.apparatus.snapToDetent
import kotlin.math.roundToInt

/**
 * The Hone apparatus, over the whole document screen: two bars, the red pivot and the
 * triangle, with voidfemme's proportions ([dev.voidfemme.hone.core.apparatus.ApparatusGeometry]).
 *
 * It lives folded in the tray under the page (State A). Pulled out by its red pivot it
 * unfolds and is carried, whole, under the finger onto the page, where it is the drafting
 * instrument (States B, B.1, C, D: bars anchor on the page's edges, the pen on the triangle
 * or the carriage draws). A tap on the red dot turns it into the text cursor (cursor mode):
 * the cursor *is* the apparatus, folded down to the height of a line of text, and it sits
 * at the caret. A tap on the cursor turns it back.
 *
 * A sharp instrument: flat colour, crisp edges, no shadows, halos, lift or bounce.
 *
 * The engine works in dp; this view converts once (px = dp x density) in and out. Touches
 * that don't land on the apparatus fall through to the page below.
 */
class ApparatusLayer(context: Context) : View(context) {

    val engine = ApparatusEngine()
    private val density = resources.displayMetrics.density

    // ---------- what the host (the document screen) tells it, and is told ----------

    /** The page, in this view's px. Bars anchor on its edges. */
    var pageRect: () -> RectF? = { null }
    /** The tray (storage square), in this view's px. */
    var trayRect: () -> RectF? = { null }
    /** The caret on the page, in this view's px, or null when there isn't one. */
    var caretRect: () -> RectF? = { null }

    /** A tap turned it into the cursor: put the caret in, near [at] (this view's px). */
    var onCursorOn: ((at: PointF) -> Unit)? = null
    /** A tap turned the cursor back into the apparatus: take the caret away. */
    var onCursorOff: (() -> Unit)? = null
    /** The cursor is being carried: [at] is the middle of its bar (this view's px); [done] on release. */
    var onCursorDrag: ((at: PointF, done: Boolean) -> Unit)? = null
    /** The cursor was carried back to the tray: it's going home, so take the caret away. */
    var onCursorHome: (() -> Unit)? = null
    /** The cursor was held still: the caret's menu (paste, type, nudge…). */
    var onCursorHold: ((at: PointF) -> Unit)? = null
    /**
     * The cursor's foot (its triangle's tip) was drawn up or down: the cursor is now [ratio]
     * times as tall as when the stretch began. The host sets the letter size from it, so the
     * cursor, which is always as tall as the text, stays under the finger. [done] on release.
     */
    var onCursorStretch: ((ratio: Float, done: Boolean) -> Unit)? = null
    /** A line the apparatus drew (pen on the triangle or the carriage), in this view's px. */
    var onInk: ((points: List<PointF>) -> Unit)? = null

    // ---------- paints ----------

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PIVOT_RED }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PIVOT_RED; style = Paint.Style.STROKE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9 * resources.displayMetrics.scaledDensity; typeface = android.graphics.Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    private val landing = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** Width of the apparatus's own ink, px. */
    var inkWidth = 2.5f * density
    var inkColour = 0xff1b1a17.toInt()

    // ---------- frames ----------

    private var running = false
    private var lastFrameNs = 0L
    private var carry = 0f
    private var snapToCaret = false

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            val dt = if (lastFrameNs == 0L) ApparatusConfig.STEP_SECONDS else ((now - lastFrameNs) / 1e9f).coerceAtMost(0.1f)
            lastFrameNs = now
            tick(dt)
            invalidate()
            if (engine.atRest() && !followingCaret()) { running = false; lastFrameNs = 0L; carry = 0f }
            else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Wakes the animation (it sleeps when nothing moves). */
    fun wake() {
        if (running || !isAttachedToWindow) { invalidate(); return }
        running = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private val relayout = android.view.ViewTreeObserver.OnGlobalLayoutListener { refreshBounds() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // the page or the bars can change size without this view moving (the keyboard, a panel)
        viewTreeObserver.addOnGlobalLayoutListener(relayout)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalLayoutListener(relayout)
        Choreographer.getInstance().removeFrameCallback(frame)
        running = false
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }

    private val finished = ArrayList<List<Vec2>>()

    init {
        engine.ink.onStrokeEnd = { pts -> finished += pts.toList() }
    }

    /** Fixed physics steps, then the host's caret. */
    private fun tick(dt: Float) {
        followCaret()
        carry += dt
        val step = ApparatusConfig.STEP_SECONDS
        while (carry >= step) { engine.step(step); carry -= step }
        if (finished.isNotEmpty()) {
            val done = finished.toList()
            finished.clear()
            engine.ink.dropFinished()
            for (s in done) if (s.size >= 2) onInk?.invoke(s.map { PointF(it.x * density, it.y * density) })
        }
    }

    // ---------- the page and the tray ----------

    /** Reads the page and tray again (after layout, or when the bars change size). */
    fun refreshBounds() {
        val page = pageRect() ?: return
        val tray = trayRect() ?: return
        if (page.width() <= 0f || tray.width() <= 0f) return
        val size = minOf(tray.width(), tray.height()) / density
        val b = WorkspaceBounds(
            left = page.left / density, top = page.top / density,
            right = page.right / density, bottom = page.bottom / density,
            storageLeft = (tray.centerX() / density) - size / 2f,
            storageTop = (tray.centerY() / density) - size / 2f,
            storageSize = size,
        )
        if (b != engine.bounds) { engine.setWorkspace(b); wake() }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        post { refreshBounds() }
    }

    // ---------- the caret ----------

    /** The page scrolled: the cursor jumps with its caret instead of sliding after it. */
    fun pageScrolled() { snapToCaret = true; wake() }

    /** The host's caret came or went (Back, Remove cursor, a tap in the text…). */
    fun caretChanged(hasCaret: Boolean) {
        if (hasCaret && !engine.cursorEntering) { engine.enterCursorMode(); snapToCaret = false }
        else if (!hasCaret && engine.cursorEntering) engine.goHome()
        wake()
    }

    private fun followingCaret() = engine.cursorEntering && !engine.isHeld && caretRect() != null &&
        engine.pivot.value.distanceTo(engine.pivot.target) > 0.05f

    private fun followCaret() {
        if (!engine.cursorEntering || engine.isHeld) return
        val c = caretRect() ?: return
        // while it's being stretched the finger sets its height; the text catches up
        if (stretching) engine.setTextHeight(stretchHeight / density) else engine.setTextHeight(c.height() / density)
        val at = engine.cursorPivotFor(Vec2(c.left / density, c.top / density))
        engine.moveCursorTo(at, snap = snapToCaret && engine.cursorT >= 1f)
        snapToCaret = false
    }

    // ---------- touch ----------

    private var pointerId = -1
    private var downAt = PointF()
    private var heldCursor = false
    private var movedFar = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val hold = Runnable {
        if (pointerId < 0 || !heldCursor || movedFar) return@Runnable
        engine.cancelPointer()
        pointerId = -1
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        onCursorHold?.invoke(cursorMiddle())
        wake()
    }

    private fun deviceOf(e: MotionEvent, i: Int): InputDevice? = when (e.getToolType(i)) {
        MotionEvent.TOOL_TYPE_STYLUS -> InputDevice.STYLUS
        MotionEvent.TOOL_TYPE_ERASER -> null
        MotionEvent.TOOL_TYPE_MOUSE -> InputDevice.MOUSE
        else -> InputDevice.TOUCH
    }

    private fun dp(x: Float, y: Float) = Vec2(x / density, y / density)

    // ---------- stretching the cursor: the letter size ----------

    private var stretching = false
    private var stretchStart = 0f
    private var stretchHeight = 0f
    private var stretchDownY = 0f
    private var stretchMoved = false

    /** The cursor's extent in px: the top of its bars, the tip of its triangle, and its middle x. */
    private fun cursorSpan(): Triple<Float, Float, Float> {
        val pose = engine.currentPose()
        val top = (engine.barPolygon(0, pose) + engine.barPolygon(1, pose)).minOf { it.y }
        val tip = engine.kin.tip(pose).y
        return Triple(top * density, tip * density, pose.pivot.x * density)
    }

    /** A press on the resting cursor's foot (its lower part, or just under the tip) starts a stretch. */
    private fun onCursorFoot(x: Float, y: Float): Boolean {
        if (engine.mode != Mode.CURSOR || !engine.cursorEntering || engine.cursorT < 1f || onCursorStretch == null) return false
        val (top, tip, mid) = cursorSpan()
        val h = tip - top
        if (h <= 0f) return false
        val reach = maxOf(12f * density, h * 0.25f)
        return kotlin.math.abs(x - mid) <= reach && y >= top + h * 0.6f && y <= tip + reach
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (engine.bounds == null) refreshBounds()
                val device = deviceOf(e, 0) ?: return false
                if (onCursorFoot(e.x, e.y)) {
                    val (top, tip, _) = cursorSpan()
                    stretching = true
                    stretchMoved = false
                    stretchStart = tip - top
                    stretchHeight = stretchStart
                    stretchDownY = e.y
                    pointerId = e.getPointerId(0)
                    downAt = PointF(e.x, e.y)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                // only presses on the apparatus itself; everything else is the page's
                if (!engine.pointerDown(dp(e.x, e.y), device)) return false
                pointerId = e.getPointerId(0)
                downAt = PointF(e.x, e.y)
                heldCursor = engine.mode == Mode.CURSOR
                movedFar = false
                parent?.requestDisallowInterceptTouchEvent(true)
                if (heldCursor) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
                wake()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(pointerId)
                if (i < 0) return pointerId >= 0
                if (stretching) {
                    if (!stretchMoved && kotlin.math.abs(e.getY(i) - stretchDownY) > slop) stretchMoved = true
                    if (stretchMoved) {
                        stretchHeight = maxOf(8f * density, stretchStart + (e.getY(i) - stretchDownY))
                        onCursorStretch?.invoke(stretchHeight / stretchStart, false)
                        wake()
                    }
                    return true
                }
                // every sample since the last frame, so a quick pull doesn't skip
                for (h in 0 until e.historySize) engine.pointerMove(dp(e.getHistoricalX(i, h), e.getHistoricalY(i, h)))
                engine.pointerMove(dp(e.getX(i), e.getY(i)))
                if (!movedFar && kotlin.math.hypot(e.getX(i) - downAt.x, e.getY(i) - downAt.y) > slop) {
                    movedFar = true
                    removeCallbacks(hold)
                }
                if (heldCursor && movedFar) onCursorDrag?.invoke(cursorMiddle(target = true), false)
                wake()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (pointerId < 0) return true
                if (stretching) {
                    stretching = false
                    pointerId = -1
                    if (stretchMoved) onCursorStretch?.invoke(stretchHeight / stretchStart, true)
                    else {
                        // not drawn out: a tap on the cursor, as anywhere else on it (back to the apparatus)
                        val at = dp(downAt.x, downAt.y)
                        if (engine.pointerDown(at, deviceOf(e, 0) ?: InputDevice.TOUCH)) {
                            engine.pointerUp()
                            if (engine.cursorLeaving) onCursorOff?.invoke()
                        }
                    }
                    wake()
                    return true
                }
                removeCallbacks(hold)
                pointerId = -1
                val wasCursor = engine.cursorEntering
                val wasMode = engine.mode
                engine.pointerUp()
                when {
                    // a tap on the red dot: into cursor mode
                    wasMode != Mode.CURSOR && engine.mode == Mode.CURSOR -> onCursorOn?.invoke(cursorMiddle(target = true))
                    // a tap on the cursor: back to the apparatus
                    wasCursor && engine.cursorLeaving -> onCursorOff?.invoke()
                    // the cursor carried home to the tray
                    heldCursor && engine.bounds?.storageContains(engine.pivot.target, ApparatusConfig.STORAGE_HYSTERESIS) == true -> {
                        engine.goHome()
                        onCursorHome?.invoke()
                    }
                    heldCursor && movedFar -> onCursorDrag?.invoke(cursorMiddle(target = true), true)
                }
                wake()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                if (stretching) { stretching = false; if (stretchMoved) onCursorStretch?.invoke(stretchHeight / stretchStart, true) }
                if (pointerId >= 0) engine.cancelPointer()
                pointerId = -1
                wake()
                return true
            }
        }
        return pointerId >= 0
    }

    /** The middle of the cursor's bar (where it points into the text), in px. */
    private fun cursorMiddle(target: Boolean = false): PointF {
        val pose = if (target) engine.targetPose() else engine.currentPose()
        val bars = engine.barPolygon(0, pose) + engine.barPolygon(1, pose)
        val top = bars.minOf { it.y }
        val bottom = engine.kin.tip(pose).y
        return PointF(pose.pivot.x * density, (top + bottom) / 2f * density)
    }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        engine.bounds ?: return
        val t = Ui.theme
        body.color = HexColor.withAlpha(t.text, 0xff)
        line.color = body.color
        label.color = HexColor.withAlpha(t.text, 0x73)
        label.typeface = Ui.sans
        // the pivot is the theme's signal red (Bauhaus: the one red; Hone: voidfemme's #b8382a)
        red.color = t.signal
        ring.color = t.signal

        // while the cursor is carried: a thin mark where it will land
        if (engine.mode == Mode.CURSOR && engine.isHeld && movedFar) caretRect()?.let { c ->
            landing.color = HexColor.withAlpha(t.accent, 0x70)
            canvas.drawRect(c.left - density, c.top, c.left + density, c.bottom, landing)
        }

        val save = canvas.save()
        canvas.scale(density, density)
        drawInk(canvas)
        val labels = ArrayList<Pair<Vec2, String>>()
        drawTechnicalLines(canvas, labels)
        drawApparatus(canvas)
        canvas.restoreToCount(save)
        for ((p, s) in labels) canvas.drawText(s, p.x * density, p.y * density, label)
    }

    private fun polygon(canvas: Canvas, pts: List<Vec2>, paint: Paint) {
        path.reset()
        path.moveTo(pts[0].x, pts[0].y)
        for (k in 1 until pts.size) path.lineTo(pts[k].x, pts[k].y)
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawApparatus(canvas: Canvas) {
        val pose = engine.currentPose()
        val kin = engine.kin
        for (i in 0..1) polygon(canvas, engine.barPolygon(i, pose), body)
        polygon(canvas, kin.triangleVertices(pose), body)
        // hinge markers where a bar meets the page's edge
        for (bar in engine.bars) if (bar.anchored) canvas.drawCircle(bar.hinge.x, bar.hinge.y, 2.5f, red)
        // red pivot: solid when free, a hollow carriage when it rides a hinge or carries a pen
        val r = kin.pivotRadius(pose)
        if (engine.ringHollow) {
            val w = r * 0.3f
            ring.strokeWidth = w
            canvas.drawCircle(pose.pivot.x, pose.pivot.y, r - w / 2f, ring)
            red.alpha = 0x99
            canvas.drawCircle(pose.pivot.x, pose.pivot.y, 1.2f, red)
            red.alpha = 0xff
        } else {
            canvas.drawCircle(pose.pivot.x, pose.pivot.y, r, red)
        }
    }

    private fun drawTechnicalLines(canvas: Canvas, labels: MutableList<Pair<Vec2, String>>) {
        val fade = engine.techFade
        if (fade < 0.01f) return
        val pose = engine.currentPose()
        val kin = engine.kin
        val shown = engine.visualMode
        val barsOut = engine.bars.any { it.anchored || it.ext.value > 2f }
        val barAmount = engine.bars.maxOf { if (it.anchored) 20f else it.ext.value }
        val barOpacity = if (barsOut) (barAmount / 18f).coerceIn(0f, 1f) * fade else 0f
        val triOpacity = (engine.triExt.value / 18f).coerceIn(0f, 1f) * fade
        line.strokeWidth = 0.75f

        if (barOpacity > 0.01f) {
            val c0 = engine.contactPoint(0, pose)
            val c1 = engine.contactPoint(1, pose)
            line.alpha = (0.35f * barOpacity * 255).toInt()
            line.pathEffect = if (shown == Mode.D) DashPathEffect(floatArrayOf(4f, 2f), 0f) else null
            canvas.drawLine(c0.x, c0.y, c1.x, c1.y, line)
            line.pathEffect = null
            if (shown != Mode.B) {
                val mid = (c0 + c1) * 0.5f
                val deg = ((radiansToDegrees(pose.angle) % 360f) + 360f) % 360f
                labels += Vec2(mid.x, mid.y - 6f) to "${c0.distanceTo(c1).roundToInt()} · ${deg.roundToInt()}°"
            }
        }
        if (triOpacity > 0.01f) {
            val tip = kin.tip(pose)
            ring.strokeWidth = 0.75f
            ring.alpha = (0.45f * triOpacity * 255).toInt()
            canvas.drawLine(pose.pivot.x, pose.pivot.y, tip.x, tip.y, ring)
            ring.alpha = 0xff
        }
        // compass ring with its detents, while the triangle is out in State B
        if (shown == Mode.B && engine.triExt.value > 4f) {
            val r = kin.tipDistance(pose)
            val count = engine.detentCount
            line.strokeWidth = 0.6f
            line.alpha = (0.14f * triOpacity * 255).toInt()
            line.pathEffect = DashPathEffect(floatArrayOf(3f, 4f), 0f)
            canvas.drawCircle(pose.pivot.x, pose.pivot.y, r, line)
            line.pathEffect = null
            line.strokeWidth = 0.8f
            line.alpha = (0.3f * triOpacity * 255).toInt()
            for (k in 0 until count) {
                val a = snapToDetent(k * TAU_F / count, count)
                val d = Vec2.fromAngle(a)
                val p0 = pose.pivot + d * (r - 4f); val p1 = pose.pivot + d * (r + 4f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, line)
            }
            labels += Vec2(pose.pivot.x + r + 22f, pose.pivot.y + 3f) to "$count detents"
        }
        line.alpha = 0xff
    }

    /** The line being drawn right now (finished ones go into the document). */
    private fun drawInk(canvas: Canvas) {
        val strokes = engine.ink.strokes
        if (strokes.isEmpty()) return
        ink.color = inkColour
        ink.strokeWidth = inkWidth / density
        for (s in strokes) {
            if (s.size < 2) continue
            path.reset()
            path.moveTo(s[0].x, s[0].y)
            for (k in 1 until s.size) path.lineTo(s[k].x, s[k].y)
            canvas.drawPath(path, ink)
        }
    }

    /** Timestamps for apparatus ink: the engine records a point per physics step. */
    fun stampsFor(n: Int): List<Long> {
        val end = SystemClock.uptimeMillis()
        val step = (ApparatusConfig.STEP_SECONDS * 1000).toLong()
        return List(n) { end - (n - 1 - it) * step }
    }

    companion object {
        /** The red of voidfemme's pivot (ApparatusSymbol's PivotRed). */
        const val PIVOT_RED = 0xFFB8382A.toInt()

        /** The tray's size (the storage square), dp: 14% of the screen's short side, 72 to 104 dp (the apparatus's own rule). */
        fun traySizeDp(context: Context): Float {
            val m = context.resources.displayMetrics
            val shortDp = minOf(m.widthPixels, m.heightPixels) / m.density
            return (shortDp * 0.14f).coerceIn(72f, 104f)
        }
    }
}
