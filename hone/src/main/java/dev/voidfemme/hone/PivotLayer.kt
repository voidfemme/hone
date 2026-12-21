package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.ApparatusConfig
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.HALF_PI_F
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2

/**
 * Chained pivots (voidfemme, 12/20), over the document screen just under the apparatus.
 *
 * The tray's well beside the apparatus's slot always holds one more piece: a red dot and a
 * triangle. Pull one out onto the page and it carries a faint circle, its rail: the dot is the
 * compass point and the triangle's tip how far it reaches. A finger (or the pen) on the dot
 * carries the piece; on the triangle it swings and stretches the reach.
 *
 * Triangle tips are magnetic (voidfemme, 12/20): bring one piece's tip to another's and they click
 * together, lined up where the line through both dots crosses the rails, so the arcs touch with
 * one tangent; a short red line marks the meeting (a finger's tap on it undoes it). The
 * triangles are free again after: each is its piece's drawing point. The apparatus is a pivot
 * too: its triangle's tip (never its red dot) is magnetic the same way, and the circle or line
 * that tip sweeps joins the chain.
 *
 * The pen put down on a rail rides it, the piece's triangle going round under the pen; passing a
 * meeting, the drawing point switches to the other piece's triangle, so one stroke draws the
 * whole compound curve. For a third arc, swing the middle piece's triangle round its circle and
 * kiss a third piece's there. The stroke goes into the document as a drawing, like
 * the apparatus's lines (one stroke, one undo). Carry a piece back to the tray to put it away.
 *
 * Flat: red dot, triangle in the text colour, hairlines, no shadows.
 */
class PivotLayer(context: Context) : View(context) {

    val chain = PivotChain()
    private val density = resources.displayMetrics.density

    /** The page, this view's px: rails show (and are ridden) only over it. */
    var pageRect: () -> RectF? = { null }
    /** The well in the tray, this view's px. */
    var wellRect: () -> RectF? = { null }
    /** The whole tray, this view's px: a piece let go over it goes back. */
    var trayRect: () -> RectF? = { null }
    /**
     * The apparatus's rail (this view's dp, which the apparatus layer shares), or null while it
     * can't be a pivot. Read every frame the apparatus moves (see [apparatusMoved]).
     */
    var hostRail: () -> PivotChain.Rail? = { null }
    /** Whether the apparatus draws that rail itself (compass mode's swept circle): then it isn't drawn twice. */
    var hostShowsRail: () -> Boolean = { false }

    /** The apparatus moved (or changed state): pieces joined to it follow. */
    fun apparatusMoved() {
        val had = chain.host
        chain.host = hostRail()
        if (chain.pivots.isNotEmpty() && (had != chain.host)) wake()
    }

    /** A finished stroke, this view's px. */
    var onInk: ((points: List<PointF>) -> Unit)? = null
    /** Something worth a word in the status line ("joined", "put away"). */
    var onSay: ((String) -> Unit)? = null

    /** A pen stroke rode the rails: the rails it was handed along, in order (for the tutorial). */
    var onRide: ((List<Int>) -> Unit)? = null
    /** A hand let go of the pieces (moved, met, parted, put away). */
    var onChanged: (() -> Unit)? = null

    var inkWidth = 2.5f * density
    var inkColour = 0xff1b1a17.toInt()

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val red = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val dashes = DashPathEffect(floatArrayOf(3f, 4f), 0f)

    /** A piece or the pen in hand: the page under it holds still. */
    val inHand: Boolean get() = pointerId >= 0

    // ---------- frames ----------

    private var running = false
    private var lastNs = 0L
    private var carry = 0f
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            val dt = if (lastNs == 0L) ApparatusConfig.STEP_SECONDS else ((now - lastNs) / 1e9f).coerceAtMost(0.1f)
            lastNs = now
            carry += dt
            while (carry >= ApparatusConfig.STEP_SECONDS) { chain.step(); carry -= ApparatusConfig.STEP_SECONDS }
            invalidate()
            if (chain.atRest() && pointerId < 0) { running = false; lastNs = 0L; carry = 0f }
            else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun wake() {
        if (running || !isAttachedToWindow) { invalidate(); return }
        running = true
        lastNs = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(frame)
        running = false
        super.onDetachedFromWindow()
    }

    // ---------- touch ----------

    private var pointerId = -1
    private var drag: PivotChain.Drag? = null
    private var ride: PivotChain.Ride? = null
    /** A piece just pulled from the well: let go before it reaches the page, it goes straight back. */
    private var fresh: ChainPivot? = null

    private fun dp(x: Float, y: Float) = Vec2(x / density, y / density)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val tool = e.getToolType(0)
                if (tool == MotionEvent.TOOL_TYPE_ERASER) return false
                val pen = tool == MotionEvent.TOOL_TYPE_STYLUS
                val at = dp(e.x, e.y)
                val page = pageRect()
                chain.host = hostRail()
                drag = null; ride = null; fresh = null; parting = null
                when {
                    // from the well: a new piece under the finger, its triangle pointing up, away from the tray
                    wellRect()?.contains(e.x, e.y) == true -> {
                        val p = chain.add(at, angle = -HALF_PI_F)
                        fresh = p
                        drag = chain.beginDrag(at)
                    }
                    // the dot first: the pen carries a piece too
                    chain.hit(at)?.part == PivotChain.Part.DOT -> drag = chain.beginDrag(at)
                    // the pen on a rail (over the page) draws along it
                    pen && page?.contains(e.x, e.y) == true && chain.railAt(at) != null -> ride = chain.startRide(at)
                    chain.hit(at) != null -> drag = chain.beginDrag(at)
                    // a finger on a meeting's red line (not the pen, which draws through it)
                    !pen && chain.meetingAt(at) != null -> parting = chain.meetingAt(at)
                    else -> return false
                }
                if (drag == null && ride == null && parting == null) return false
                movedFar = false
                pointerId = e.getPointerId(0)
                downAt = PointF(e.x, e.y); lastAt = at
                joinsAtDown = chain.joints().size

                parent?.requestDisallowInterceptTouchEvent(true)
                wake()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(pointerId)
                if (i < 0) return pointerId >= 0
                if (kotlin.math.hypot(e.getX(i) - downAt.x, e.getY(i) - downAt.y) > slop) movedFar = true
                for (h in 0 until e.historySize) move(dp(e.getHistoricalX(i, h), e.getHistoricalY(i, h)))
                move(dp(e.getX(i), e.getY(i)))
                wake()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (e.getPointerId(e.actionIndex) == pointerId) finish(cancel = false)
                return true
            }
            MotionEvent.ACTION_UP -> { if (pointerId >= 0) finish(cancel = false); return true }
            MotionEvent.ACTION_CANCEL -> { if (pointerId >= 0) finish(cancel = true); return true }
        }
        return pointerId >= 0
    }

    private var downAt = PointF()
    private var lastAt = Vec2.Zero
    private var joinsAtDown = 0
    private var movedFar = false
    /** A finger down on a meeting's red line: a tap there undoes the meeting. */
    private var parting: ChainPivot? = null
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop

    private fun move(at: Vec2) {
        lastAt = at
        val d = drag
        if (d != null) {
            val was = chain.joints().size
            d.move(at)
            // tips clicking together: a small tick under the finger
            if (chain.joints().size > was) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
        ride?.move(at)
    }

    private fun finish(cancel: Boolean) {
        pointerId = -1
        parting?.let { p ->
            // a tap on a meeting's red line: the two pieces part
            if (!cancel && !movedFar) { chain.part(p); onSay?.invoke("Meeting undone") }
            parting = null
        }
        drag?.let { d ->
            val c = chain.centre(d.piece, target = true)
            val cx = c.x * density; val cy = c.y * density
            val page = pageRect()
            val overTray = trayRect()?.contains(cx, cy) == true || wellRect()?.contains(cx, cy) == true
            val offPage = page == null || !page.contains(cx, cy)
            when {
                // carried back to the tray (or a new one never reached the page): it goes back in the well
                overTray || (d.piece === fresh && offPage) || cancel && d.piece === fresh -> {
                    chain.remove(d.piece.id)
                    if (d.piece !== fresh) onSay?.invoke("Pivot put away")
                }
                // let go off the page (over the margins or the status line): it comes back onto the edge of the page
                offPage && page != null -> {
                    d.piece.centre.target = Vec2(cx.coerceIn(page.left, page.right) / density, cy.coerceIn(page.top, page.bottom) / density)
                }
            }
            if (d.part == PivotChain.Part.TRIANGLE && chain.joints().size > joinsAtDown) onSay?.invoke("Joined: the pen carries on from one arc to the next here")
        }
        ride?.let { r ->
            if (!cancel && r.points.size >= 2) onInk?.invoke(r.points.map { PointF(it.x * density, it.y * density) })
            if (!cancel && r.points.size >= 2) onRide?.invoke(r.path.toList())
        }
        drag = null; ride = null; fresh = null; parting = null
        wake()
        onChanged?.invoke()
    }

    /** Every piece back in the well. */
    fun putAllAway() { chain.clear(); invalidate() }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        val t = Ui.theme
        body.color = HexColor.withAlpha(t.text, 0xff)
        hair.color = body.color
        red.color = t.signal
        val save = canvas.save()
        canvas.scale(density, density)
        drawWell(canvas)
        if (chain.pivots.isNotEmpty()) {
            // rails and meetings only over the page; the pieces themselves wherever they are carried
            val page = pageRect()
            val clip = canvas.save()
            if (page != null) canvas.clipRect(page.left / density, page.top / density, page.right / density, page.bottom / density)
            drawRails(canvas)
            drawRide(canvas)
            canvas.restoreToCount(clip)
            for (p in chain.pivots) drawPiece(canvas, p)
            drawMeetings(canvas)
        }
        canvas.restoreToCount(save)
    }

    /** One piece waiting in the well: a dot over its triangle, like the ones on the page. */
    private fun drawWell(canvas: Canvas) {
        val w = wellRect() ?: return
        val cx = w.centerX() / density
        val cy = w.centerY() / density
        val r = PivotChain.DOT_RADIUS
        val len = PivotChain.TRIANGLE_LENGTH
        val half = PivotChain.TRIANGLE_HALF_BASE
        // the triangle points up, as a new piece comes out; the dot sits under it
        val tipY = cy - (len + r * 2f + 6f) / 2f
        path.reset()
        path.moveTo(cx, tipY); path.lineTo(cx + half, tipY + len); path.lineTo(cx - half, tipY + len); path.close()
        canvas.drawPath(path, body)
        canvas.drawCircle(cx, tipY + len + 6f + r, r, red)
    }

    private fun drawRails(canvas: Canvas) {
        hair.strokeWidth = 0.6f
        hair.pathEffect = dashes
        hair.alpha = 0x38
        val riding = ride?.on
        for (p in chain.pivots) {
            val c = p.centre.value
            if (p.id == riding) continue
            canvas.drawCircle(c.x, c.y, chain.radius(p), hair)
        }
        // the apparatus's rail, once a piece hangs off it (in compass mode the apparatus shows its own circle already)
        if (chain.hostJoined && !hostShowsRail()) chain.host?.let { if (riding != PivotChain.HOST) drawRail(canvas, it) }
        hair.pathEffect = null
        // the rail the pen is on, a little firmer
        riding?.let { chain.railOf(it) }?.let { r ->
            hair.alpha = 0x60
            drawRail(canvas, r)
        }
        hair.alpha = 0xff
    }

    private fun drawRail(canvas: Canvas, r: PivotChain.Rail) = when (r) {
        is PivotChain.Rail.Circle -> canvas.drawCircle(r.c.x, r.c.y, r.r, hair)
        is PivotChain.Rail.Line -> canvas.drawLine(r.a.x, r.a.y, r.b.x, r.b.y, hair)
    }

    /** Over the triangles that meet there, so it shows. */
    private fun drawMeetings(canvas: Canvas) {
        // each meeting: a short red line across the rails, along the line through both dots (the line the pen crosses)
        hair.color = red.color
        hair.alpha = 0xff
        hair.strokeWidth = 1f
        for (j in chain.joints()) {
            val from = chain.byId(j.from) ?: continue
            val d = (j.at - from.centre.value).normalized()
            if (d == Vec2.Zero) continue
            val a = j.at - d * MEETING_HALF; val b = j.at + d * MEETING_HALF
            canvas.drawLine(a.x, a.y, b.x, b.y, hair)
        }
        hair.color = body.color
    }

    private fun drawRide(canvas: Canvas) {
        val pts = ride?.points ?: return
        if (pts.size < 2) return
        ink.color = inkColour
        ink.strokeWidth = inkWidth / density
        path.reset()
        path.moveTo(pts[0].x, pts[0].y)
        for (k in 1 until pts.size) path.lineTo(pts[k].x, pts[k].y)
        canvas.drawPath(path, ink)
    }

    private fun drawPiece(canvas: Canvas, p: ChainPivot) {
        val c = p.centre.value
        run {
            val tri = chain.triangle(p)
            // the reach: a hairline from the dot to the triangle's base
            val base = (tri[1] + tri[2]) * 0.5f
            hair.strokeWidth = 0.75f
            hair.alpha = 0x73
            canvas.drawLine(c.x, c.y, base.x, base.y, hair)
            hair.alpha = 0xff
            path.reset()
            path.moveTo(tri[0].x, tri[0].y); path.lineTo(tri[1].x, tri[1].y); path.lineTo(tri[2].x, tri[2].y); path.close()
            canvas.drawPath(path, body)
        }
        canvas.drawCircle(c.x, c.y, PivotChain.DOT_RADIUS, red)
    }

    companion object {
        /** Half the length of a meeting's red line, dp. */
        const val MEETING_HALF = 12f
    }
}
