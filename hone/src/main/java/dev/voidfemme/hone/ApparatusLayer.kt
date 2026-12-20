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

    // ---------- off the writing page: a ruler (see ApparatusDock) ----------

    /** The storage square sits on the page itself (Samples, Ink analysis): draw its outline as the apparatus's slot. */
    var drawSlot = false
    /**
     * Size guides: the letter x-height in px, or null for none. While the apparatus is out and free,
     * the bars carry notches and the space between them faint lines at descender, baseline, x-height
     * and ascender, the same lines the Samples guides draw, at the same size.
     */
    var sizeGuide: () -> Float? = { null }
    /**
     * Calipers: the host reads the jaws (the bars' inner faces; [a] and [b] are their middles, this
     * view's px) as a measure in its own units, or null when they aren't over anything it measures.
     */
    var measure: ((a: PointF, b: PointF) -> String?)? = null
    /** Where the jaws' hairlines reach (a graph under [at], this view's px), or null for no hairlines. */
    var measureArea: (at: PointF) -> RectF? = { null }

    /** Where [p] (this view's px) falls inside [v], in [v]'s own px. */
    fun pointIn(v: View, p: PointF): PointF {
        val a = IntArray(2); getLocationInWindow(a)
        val b = IntArray(2); v.getLocationInWindow(b)
        return PointF(p.x + a[0] - b[0], p.y + a[1] - b[1])
    }

    /** [v]'s bounds in this view's px. */
    fun rectOf(v: View): RectF {
        val a = IntArray(2); v.getLocationInWindow(a)
        val b = IntArray(2); getLocationInWindow(b)
        val l = (a[0] - b[0]).toFloat(); val t = (a[1] - b[1]).toFloat()
        return RectF(l, t, l + v.width, t + v.height)
    }

    // ---------- paints ----------

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PIVOT_RED }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PIVOT_RED; style = Paint.Style.STROKE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9 * resources.displayMetrics.scaledDensity; typeface = android.graphics.Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    private val landing = Paint(Paint.ANTI_ALIAS_FLAG)
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val notch = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val reading = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * resources.displayMetrics.scaledDensity; textAlign = Paint.Align.CENTER }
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
        if (drawSlot) drawSlot(canvas)
        drawInk(canvas)
        val labels = ArrayList<Pair<Vec2, String>>()
        drawTechnicalLines(canvas, labels)
        val guideXh = if (engine.measuring) sizeGuide()?.takeIf { it > 0f }?.let { it / density } else null
        if (guideXh != null) drawGuides(canvas, guideXh, under = true)
        val readout = drawJaws(canvas)
        drawApparatus(canvas)
        if (guideXh != null) drawGuides(canvas, guideXh, under = false)
        canvas.restoreToCount(save)
        for ((p, s) in labels) canvas.drawText(s, p.x * density, p.y * density, label)
        readout?.let { (p, s) ->
            reading.color = HexColor.withAlpha(t.text, 0xff)
            reading.typeface = Ui.sans
            canvas.drawText(s, p.x * density, p.y * density, reading)
        }
    }

    /** The storage square, when it lies on the page: a hairline square, the apparatus's slot. */
    private fun drawSlot(canvas: Canvas) {
        val b = engine.bounds ?: return
        if (!b.storageInside) return
        line.strokeWidth = 1f
        line.alpha = 0x40
        canvas.drawRect(b.storageLeft, b.storageTop, b.storageRight, b.storageBottom, line)
        line.alpha = 0xff
    }

    /**
     * Size guides, in the apparatus's own frame (so they tilt with it): descender line at the
     * bars' feet, then baseline, x-height and ascender, [xh] dp apart. [under]: the faint lines
     * across the gap and out to the bars' outer faces, drawn under the apparatus; otherwise the
     * notches cut across the bars in the page's colour, drawn over it.
     */
    private fun drawGuides(canvas: Canvas, xh: Float, under: Boolean) {
        val pose = engine.currentPose()
        val kin = engine.kin
        val dims = engine.dims
        val t = Ui.theme
        val foot = dims.barBottom
        val levels = listOf(foot, foot - xh, foot - 2 * xh, foot - 3 * xh)   // descender, baseline, x-height, ascender
        fun outer(i: Int) = dev.voidfemme.hone.core.apparatus.barDir(i) * (kin.halfSep(pose) + pose.ext(i) + dims.barHalfWidth)
        fun inner(i: Int) = dev.voidfemme.hone.core.apparatus.barDir(i) * (kin.halfSep(pose) + pose.ext(i) - dims.barHalfWidth)
        if (under) {
            guide.color = t.labels
            for ((k, y) in levels.withIndex()) {
                val baseline = k == 1
                guide.strokeWidth = if (baseline) 1.2f else 0.8f
                guide.alpha = if (baseline) 0x90 else 0x50
                guide.pathEffect = if (baseline) null else DashPathEffect(floatArrayOf(6f, 4f), 0f)
                val a = kin.localToWorkspace(pose, Vec2(outer(0), y))
                val b = kin.localToWorkspace(pose, Vec2(outer(1), y))
                canvas.drawLine(a.x, a.y, b.x, b.y, guide)
            }
            guide.pathEffect = null
        } else {
            // notches only where they fall on the bars
            notch.color = t.page
            notch.strokeWidth = 1f
            for (y in levels) {
                if (y < dims.barTop || y > dims.barBottom - 0.5f) continue
                for (i in 0..1) {
                    val a = kin.localToWorkspace(pose, Vec2(inner(i), y))
                    val b = kin.localToWorkspace(pose, Vec2(outer(i), y))
                    canvas.drawLine(a.x, a.y, b.x, b.y, notch)
                }
            }
        }
    }

    /**
     * The bars as calipers: hairlines along both jaws across whatever the host measures (a graph),
     * and the host's reading of the gap. Returns where to write the reading (dp) and the text.
     */
    private fun drawJaws(canvas: Canvas): Pair<Vec2, String>? {
        val read = measure ?: return null
        if (engine.techFade < 0.5f) return null
        val pose = engine.currentPose()
        val j = engine.jaws(pose) ?: return null
        val a = (j.first.first + j.first.second) * 0.5f
        val b = (j.second.first + j.second.second) * 0.5f
        val pa = PointF(a.x * density, a.y * density)
        val pb = PointF(b.x * density, b.y * density)
        val text = read(pa, pb) ?: return null
        measureArea(PointF((pa.x + pb.x) / 2f, (pa.y + pb.y) / 2f))?.let { area ->
            hair.color = Ui.theme.signal
            hair.strokeWidth = 0.75f
            hair.alpha = 0xb0
            val save = canvas.save()
            canvas.clipRect(area.left / density, area.top / density, area.right / density, area.bottom / density)
            for ((p0, p1) in listOf(j.first, j.second)) {
                val dir = (p1 - p0).normalized()
                val s = p0 - dir * 4000f; val e = p0 + dir * 4000f
                canvas.drawLine(s.x, s.y, e.x, e.y, hair)
            }
            canvas.restoreToCount(save)
        }
        // the reading sits just above the bars' tops, in the middle
        val at = engine.kin.localToWorkspace(pose, Vec2(0f, engine.dims.barTop - 6f))
        return at to text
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
