package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import dev.voidfemme.hone.core.HexColor
import android.view.MotionEvent
import android.view.HapticFeedbackConstants
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import dev.voidfemme.hone.core.LetterStatus
import dev.voidfemme.hone.core.WordAlignment
import kotlin.math.hypot

/** A word as drawn on screen right now (clean or raw positions). */
class ShownWord(
    val key: String,
    val line: Int,
    val box: RectF,
    val info: WordInfo?,
    /** The word's main points in the order alignment indexes them, in screen coordinates. */
    val mainPoints: List<Pair<Float, Float>>,
    val alignment: WordAlignment?,
) {
    /** The same word [dy] px further down the screen. */
    fun shifted(dy: Float) = ShownWord(key, line, RectF(box.left, box.top + dy, box.right, box.bottom + dy), info,
        if (mainPoints.isEmpty()) mainPoints else mainPoints.map { it.first to it.second + dy }, alignment)
}

/**
 * Sits over the ink. Draws recognized text, letter segments and the selection,
 * and handles the finger gestures (fingers never draw in a document; the pen
 * selects too in Select mode, dragging to highlight):
 *
 *   tap a word            select it (tap empty space to clear, or to place the caret)
 *   drag                  scroll the page; a quick swipe keeps going ([onScroll]) (only when [pageMoves] is FREE)
 *   long-press, then drag highlight from that word to another, in reading order
 *   drag a selected word  move the selection anywhere ([onDrag])
 *   two fingers           pinch to resize the writing, and scroll ([onTwoFinger]) (not when LOCKED)
 *
 * A touch called off (the pen came near, or Android's palm rejection) puts back what it moved ([onTouchCancelled]).
 *   three fingers         swipe left or right for the next or previous document ([onSwipe])
 */
class OverlayView(context: Context) : View(context) {

    var words: List<ShownWord> = emptyList()
        set(v) {
            field = v
            // only words that are gone leave the selection (and only then is it a change)
            if (selected.isNotEmpty()) {
                val keys = v.mapTo(HashSet()) { it.key }
                if (!keys.containsAll(selected)) selected = selected.filterTo(HashSet()) { it in keys }
            }
            invalidate()
        }

    var showText = true
    var showLetters = false
    var penSelects = false

    /**
     * Keys of words and drawings the pen and fingers pass through (on a locked or hidden
     * layer): never tapped, selected or dragged; a tap goes to what's nearest among the rest.
     */
    var passThrough: Set<String> = emptySet()
        set(v) {
            if (v == field) return
            field = v
            // locked while selected: it leaves the selection
            if (selected.any { it in v }) selected = selected.filterTo(HashSet()) { it !in v }
        }

    var selected: Set<String> = emptySet()
        set(v) { val keep = if (passThrough.isEmpty() || v.none { it in passThrough }) v else v.filterTo(HashSet()) { it !in passThrough }; field = keep; onSelection?.invoke(keep); invalidate() }

    var onSelection: ((Set<String>) -> Unit)? = null
    var onLongPress: ((ShownWord) -> Unit)? = null
    /** Three fingers swiped: +1 to the next document (swiping left), -1 to the previous. */
    var onSwipe: ((Int) -> Unit)? = null
    private var three = false
    private var threeX = 0f
    /** One finger dragged the page by [dy] px (down is positive). */
    var onScroll: ((dy: Float) -> Unit)? = null
    /** The finger that was scrolling the page let go (before any fling carries on). */
    var onScrollEnd: (() -> Unit)? = null
    /** Whether the page is coasting on after a quick swipe (not under the finger). */
    val isFlinging: Boolean get() = flingV != 0f
    /** A tap on a word with nothing selected; return true if it did something (ticked a to-do box). */
    var onTapWord: ((ShownWord) -> Boolean)? = null
    /** Where the tap [onTapWord] was told about landed. */
    var tapX = 0f
    var tapY = 0f
    /** A tap on empty space with nothing selected (where to put the caret). */
    var onTapEmpty: ((x: Float, y: Float) -> Unit)? = null
    /** To-do boxes on screen and whether each is ticked; and the words of ticked items, struck through. */
    var todos: List<Pair<RectF, Boolean>> = emptyList()
        set(v) { field = v; invalidate() }
    var struck: List<RectF> = emptyList()
        set(v) { field = v; invalidate() }
    /** Words Find found (each match's box), and which one is current (-1: none). */
    var found: List<RectF> = emptyList()
        set(v) { field = v; invalidate() }
    var foundCurrent = -1
        set(v) { field = v; invalidate() }
    private val foundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foundRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Where new writing goes in, drawn as a text caret: x, and the line's top and bottom. */
    var caret: RectF? = null
        set(v) { field = v; invalidate() }
    /** The caret's drop dragged by a finger: where it is (the caret goes to the gap nearest), and when it's let go. */
    var onCaretDrag: ((x: Float, y: Float, done: Boolean) -> Unit)? = null
    /**
     * Whether this view draws (and lets you drag) the caret. Off when the apparatus is the
     * cursor ([ApparatusLayer]): the caret's place is still kept here, in [caret].
     */
    var showCaret = true
        set(v) { field = v; invalidate() }
    private var draggingCaret = false
    private var caretMoved = false
    /** A tap on the caret's drop (not a drag): for what can go in there (Paste, Type). */
    var onCaretTap: ((x: Float, y: Float) -> Unit)? = null
    /**
     * The cursor in your fingers while it's dragged: drawn where you hold it (x, the
     * bottom of its bar), flat on the page like the caret (no lift, no shadow: it's an
     * instrument, kept crisp); the caret shows where it will land. Null when nothing's
     * being dragged.
     */
    var ghost: android.graphics.PointF? = null
        set(v) {
            if (v != null && !showCaret) return
            val was = field
            field = v
            if (v != null && landing != null) { landing = null; landAnim?.cancel(); landAnim = null }   // caught again as it lands
            else if (v != null && was == null) performHapticFeedback(HapticFeedbackConstants.GESTURE_START)
            if (v == null) { landing = null; landAnim?.cancel(); landAnim = null; landFade = 1f }
            invalidate()
        }

    private var landAnim: android.animation.ValueAnimator? = null
    /** Where a dropped cursor is sliding from, while it lands. */
    private var landing: android.graphics.PointF? = null

    /**
     * Lets go of the held cursor: it slides into the caret (where it landed in the text)
     * and is the caret again. With no caret (dropped away from the text) it fades where it is.
     */
    fun dropGhost() {
        val from = ghost ?: return
        landAnim?.cancel()
        landing = android.graphics.PointF(from.x, from.y)
        performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
        landAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = CursorMotion.DROP_MS
            interpolator = android.view.animation.DecelerateInterpolator(1.5f)
            addUpdateListener {
                val p = it.animatedValue as Float
                val f = landing ?: return@addUpdateListener
                // read the caret each frame: the page may only place it a frame or two after the drop
                val to = caret?.let { c -> android.graphics.PointF(c.left, c.bottom) }
                if (to != null) ghostAt(f.x + (to.x - f.x) * p, f.y + (to.y - f.y) * p)
                landFade = if (to == null) 1f - p else 1f
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(a: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (cancelled || landAnim !== a) return
                    landAnim = null
                    ghost = null   // it's the caret again
                }
            })
            start()
        }
    }

    /** How opaque a cursor fading away from the text is (1: fully). */
    private var landFade = 1f
    private fun ghostAt(x: Float, y: Float) { val g = ghost ?: return; g.set(x, y) }

    /** A faint ¶ where a new paragraph will start: x, baseline, and its height (px). */
    var pilcrow: Triple<Float, Float, Float>? = null
        set(v) { if (v != field) { field = v; invalidate() } }

    /** Dragging the selection: how far from where it started, and whether this is the drop. */
    var onDrag: ((dx: Float, dy: Float, done: Boolean) -> Unit)? = null
    private var draggingSelection = false

    /**
     * Pinch scale since the last call, vertical drag in px, and where the two fingers are
     * between them (screen px); null turns two-finger gestures off.
     */
    var onTwoFinger: ((scale: Float, dy: Float, focusX: Float, focusY: Float) -> Unit)? = null
    /** Both fingers of a two-finger touch lifted: a pinch is over. */
    var onTwoFingerEnd: (() -> Unit)? = null
    /** How fingers may move the page ([PageMoves]). Taps, long-presses and drags of a selection work in every mode. */
    var pageMoves = PageMoves.FREE
    /** A finger touched the page: what it moves from here may have to be put back. */
    var onTouchStart: (() -> Unit)? = null
    /**
     * The touch was called off: the pen came near (it was a resting hand), or Android
     * itself called it a palm. Whatever it scrolled or pinched goes back.
     */
    var onTouchCancelled: (() -> Unit)? = null
    /** Android called part of this touch a palm: the rest of it is ignored until every finger lifts. */
    private var voided = false

    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * density; color = Color.rgb(120, 120, 140) }
    private val offPaint = Paint(textPaint).apply { color = Color.rgb(200, 110, 60) }
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 60, 120, 255) }
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val caretPath = Path()
    private val pilcrowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3.2f * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val strikePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2f * density; strokeCap = Paint.Cap.ROUND }
    private val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5 * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val charPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * density }
    private val missPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED; strokeWidth = 3 * density }
    private val palette = intArrayOf(Color.argb(110, 40, 170, 90), Color.argb(110, 40, 110, 220), Color.argb(110, 160, 60, 200))

    fun applyTheme(t: Theme) {
        textPaint.color = t.labels
        textPaint.typeface = Ui.serif
        offPaint.typeface = Ui.serif
        selPaint.color = t.selection
        caretPaint.color = t.accent
        pilcrowPaint.color = HexColor.withAlpha(t.text, 0x3a)
        pilcrowPaint.typeface = Ui.serif
        tickPaint.color = t.strong
        strikePaint.color = HexColor.withAlpha(t.muted, 0xb0)
        invalidate()
    }

    /** Tables found among the drawings (on screen): they glow softly, brighter while being edited. */
    var tables: List<RectF> = emptyList()
        set(v) { field = v; syncGlow(); invalidate() }
    var tablesActive = false
    /**
     * Each made table's handle, a small square at its top-left corner (on screen): a tap
     * opens the table's options, a drag moves the table up or down the page.
     */
    var tableHandles: List<Pair<Long, RectF>> = emptyList()
        set(v) { if (field != v) { field = v; invalidate() } }
    /** The table whose options are open: its handle is red. */
    var tableHandleActive: Long? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    var onTableHandle: ((Long) -> Unit)? = null
    var onTableDrag: ((id: Long, dx: Float, dy: Float, done: Boolean) -> Unit)? = null
    private var draggingTable: Long? = null
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun handleAt(x: Float, y: Float): Long? {
        val reach = 10 * density
        return tableHandles.firstOrNull { (_, r) -> x >= r.left - reach && x <= r.right + reach && y >= r.top - reach && y <= r.bottom + reach }?.first
    }

    private fun drawHandles(canvas: Canvas) {
        val t = Ui.theme
        for ((id, r) in tableHandles) {
            // a small square with the table's cross in it: red while its options are open
            val on = id == tableHandleActive
            handlePaint.style = Paint.Style.FILL
            handlePaint.color = if (on) t.signal else HexColor.withAlpha(t.ink, 0x30)
            canvas.drawRect(r, handlePaint)
            handlePaint.style = Paint.Style.STROKE
            handlePaint.strokeWidth = 1.5f * density
            handlePaint.color = if (on) t.onSignal else HexColor.withAlpha(t.ink, 0xa0)
            canvas.drawLine(r.centerX(), r.top + 3 * density, r.centerX(), r.bottom - 3 * density, handlePaint)
            canvas.drawLine(r.left + 3 * density, r.centerY(), r.right - 3 * density, r.centerY(), handlePaint)
        }
    }
    private var glow = 0f
    private var glowAnim: android.animation.ValueAnimator? = null
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun syncGlow() {
        if (tables.isEmpty()) { glowAnim?.cancel(); glowAnim = null; return }
        if (glowAnim != null || !android.animation.ValueAnimator.areAnimatorsEnabled()) { glow = 0.6f; return }
        // a slow breath, soft at both ends
        glowAnim = android.animation.ValueAnimator.ofFloat(0.25f, 1f).apply {
            duration = 1800; repeatMode = android.animation.ValueAnimator.REVERSE; repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { glow = it.animatedValue as Float; if (tables.isNotEmpty()) invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { glowAnim?.cancel(); glowAnim = null; super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        drawHandles(canvas)
        for (r in tables) {
            val a = Ui.theme.accent
            val k = if (tablesActive) 1f else glow
            val pad = 6 * density
            // wide and faint outside, narrower and brighter within: a glow
            for ((w, alpha) in listOf(14f to 0x18, 9f to 0x28, 4f to 0x44)) {
                glowPaint.strokeWidth = w * density
                glowPaint.color = HexColor.withAlpha(a, (alpha * (0.5f + k)).toInt().coerceIn(0, 255))
                canvas.drawRoundRect(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad, 10 * density, 10 * density, glowPaint)
            }
        }
        // Find's matches: a soft wash, the current one stronger with a ring
        if (found.isNotEmpty()) {
            val t = Ui.theme
            val r = Ui.radius(context) * 0.5f
            // marked by the search: the selection's yellow; the current one framed in red
            found.forEachIndexed { i, b ->
                foundPaint.color = HexColor.withAlpha(t.selection, if (i == foundCurrent) 0x99 else 0x55)
                canvas.drawRoundRect(b.left - 5 * density, b.top - 4 * density, b.right + 5 * density, b.bottom + 4 * density, r, r, foundPaint)
                if (i == foundCurrent) {
                    foundRing.color = t.signal; foundRing.strokeWidth = Ui.heavy(context).toFloat()
                    canvas.drawRoundRect(b.left - 5 * density, b.top - 4 * density, b.right + 5 * density, b.bottom + 4 * density, r, r, foundRing)
                }
            }
        }
        // ticked to-do items: a tick in the box (over its right part, past any "-"), a line through the words
        for ((b, ticked) in todos) {
            if (!ticked) continue
            val h = b.height()
            val w = minOf(b.width(), h * 1.1f)
            val l = b.right - w
            val path = Path().apply {
                moveTo(l + 0.12f * w, b.top + 0.55f * h)
                lineTo(l + 0.42f * w, b.top + 0.85f * h)
                lineTo(l + 0.95f * w, b.top + 0.05f * h)
            }
            canvas.drawPath(path, tickPaint)
        }
        for (r in struck) {
            val y = r.top + 0.58f * r.height()
            canvas.drawLine(r.left - 2 * density, y, r.right + 2 * density, y, strikePaint)
        }
        pilcrow?.let { (x, y, size) ->
            pilcrowPaint.textSize = size
            canvas.drawText("¶", x, y, pilcrowPaint)
        }
        if (showCaret) ghost?.let { g ->
            // a held cursor: the caret's bar and drop, flat and crisp, where you hold it
            val d = density
            val h = caret?.height() ?: (30 * d)
            val w = 3.5f * d
            val pa = caretPaint.alpha
            caretPaint.alpha = (pa * landFade).toInt()
            canvas.drawRoundRect(g.x - w / 2, g.y - h, g.x + w / 2, g.y, w / 2, w / 2, caretPaint)
            val r = 6.5f * d
            canvas.drawCircle(g.x, g.y + 4 * d + r, r, caretPaint)
            caretPaint.alpha = pa
        }
        if (showCaret) caret?.let { c ->
            // a rounded bar in the accent colour and a drop hanging under the line pointing
            // up at it, so it's easy to find among handwriting (no halo: crisp edges only)
            val x = c.left
            val d = density
            val w = 3.5f * d
            canvas.drawRoundRect(x - w / 2, c.top, x + w / 2, c.bottom, w / 2, w / 2, caretPaint)
            val r = 5.5f * d
            val cy = c.bottom + 4 * d + r
            caretPath.reset()
            caretPath.moveTo(x, c.bottom + 1.5f * d)
            caretPath.lineTo(x + 0.82f * r, cy - 0.57f * r)
            caretPath.lineTo(x - 0.82f * r, cy - 0.57f * r)
            caretPath.close()
            canvas.drawPath(caretPath, caretPaint)
            canvas.drawCircle(x, cy, r, caretPaint)
        }
        val r = 8 * density
        for (w in words) {
            if (w.key in selected) canvas.drawRoundRect(w.box.left - 6, w.box.top - 6, w.box.right + 6, w.box.bottom + 6, r, r, selPaint)
            if (showText) {
                val t = when {
                    w.info == null -> null
                    w.info.handsOff -> "?"
                    w.info.confirmed -> w.info.text + " ✓"
                    w.info.unsure -> w.info.text + " ?"
                    else -> w.info.text
                }
                if (t != null) canvas.drawText(t, w.box.left, w.box.top - 6 * density, if (w.info?.needsLook == true) offPaint else textPaint)
            }
            if (showLetters) drawLetters(canvas, w)
        }
    }

    private fun drawLetters(canvas: Canvas, w: ShownWord) {
        val a = w.alignment ?: return
        val pts = w.mainPoints
        a.letters.forEachIndexed { k, l ->
            if (l.status == LetterStatus.MISSING) {
                val p = pts.getOrNull(l.start.coerceAtMost(pts.size - 1)) ?: return@forEachIndexed
                canvas.drawLine(p.first, p.second + 4 * density, p.first, p.second + 18 * density, missPaint)
                charPaint.color = Color.RED
                canvas.drawText("${l.char}?", p.first - 4 * density, p.second + 32 * density, charPaint)
                return@forEachIndexed
            }
            val end = minOf(l.end + 1, pts.size)
            if (l.start >= end) return@forEachIndexed
            val path = Path()
            path.moveTo(pts[l.start].first, pts[l.start].second)
            for (i in l.start + 1 until end) path.lineTo(pts[i].first, pts[i].second)
            segPaint.color = if (l.status == LetterStatus.GOOD) palette[k % palette.size] else Color.argb(120, 240, 140, 20)
            canvas.drawPath(path, segPaint)
            val top = (l.start until end).minBy { pts[it].second }
            charPaint.color = if (l.status == LetterStatus.GOOD) Color.rgb(30, 120, 60) else Color.rgb(200, 110, 20)
            canvas.drawText(l.char.toString(), pts[top].first, pts[top].second - 4 * density, charPaint)
        }
    }

    // ---------- gestures ----------

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressMs = ViewConfiguration.getLongPressTimeout().toLong()
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var tracking = false
    private var multi = false
    /**
     * Two fingers on the page: a pinch or a scroll, decided once and kept until the fingers
     * lift ([TwoFingerGesture]). Fingers are followed by pointer id, so a third finger or a
     * finger lifting first never makes the page jump.
     */
    private val twoFingers = TwoFingerGesture(resources.displayMetrics.density)
    /** The widest any finger got in this two-finger touch (mm), for the timing log. */
    private var twoWidestMm = 0f
    /** A short record of this two-finger touch's fingers, for the timing log (how real pinches and scrolls go). */
    private val twoTrace = StringBuilder()
    private var twoTraceFrames = 0

    private fun touches(e: MotionEvent, except: Int = -1): List<Touch> {
        val out = ArrayList<Touch>(e.pointerCount)
        for (i in 0 until e.pointerCount) if (i != except) out.add(Touch(e.getPointerId(i), e.getX(i), e.getY(i)))
        return out
    }

    private fun noteTwo(e: MotionEvent) {
        val dm = resources.displayMetrics
        val dpi = dm.xdpi.takeIf { it > 100f } ?: dm.densityDpi.toFloat()
        for (i in 0 until e.pointerCount) twoWidestMm = maxOf(twoWidestMm, e.getTouchMajor(i) / dpi * 25.4f)
        if (twoTraceFrames >= TRACE_FRAMES) return
        twoTraceFrames++
        if (twoTrace.isNotEmpty()) twoTrace.append('|')
        twoTrace.append(e.eventTime - twoFingers.startedAt)
        for (i in 0 until e.pointerCount) {
            twoTrace.append(';').append(e.getPointerId(i)).append(',')
                .append((e.getX(i) / dm.density).toInt()).append(',').append((e.getY(i) / dm.density).toInt())
        }
    }

    /** The two-finger touch is over (every finger lifted, or it was called off): one line in the timing log. */
    private fun logTwo(how: String, speed: Float) {
        Perf.event("two_fingers", "was" to twoFingers.kind.name.lowercase(), "how" to how,
            "ms" to (android.os.SystemClock.uptimeMillis() - twoFingers.startedAt), "decided_ms" to twoFingers.decidedAfterMs,
            "spread_dp" to twoFingers.maxSpreadDp.toInt(), "travel_dp" to twoFingers.maxTravelDp.toInt(),
            "third" to twoFingers.thirdFingers, "lifts" to twoFingers.lifts, "widest_mm" to twoWidestMm,
            "coast" to speed.toInt(), "trace" to twoTrace.toString())
        twoTrace.setLength(0); twoTraceFrames = 0; twoWidestMm = 0f
    }
    /** After a long-press: dragging highlights from the pressed word to wherever the finger goes. */
    private var selecting = false
    /** One finger moving (not after a long-press): the page scrolls. */
    private var scrolling = false
    private var lastY = 0f
    private var velocity: VelocityTracker? = null
    private val flingMin = ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()

    private val longPress = Runnable {
        val w = wordAt(downX, downY) ?: return@Runnable
        selecting = true
        selected = setOf(w.key)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress?.invoke(w)
    }

    // ---------- fling: a quick swipe keeps scrolling, slowing down ----------
    private var flingV = 0f
    private var flingLast = 0L
    private val fling = object : Runnable {
        override fun run() {
            val now = System.nanoTime()
            val dt = (now - flingLast) / 1e9f
            flingLast = now
            onScroll?.invoke(flingV * dt)
            flingV *= kotlin.math.exp(-3.2f * dt)
            if (kotlin.math.abs(flingV) > 40f) postOnAnimation(this) else flingV = 0f
        }
    }
    /** A swipe let go at [speed] px/s coasts on, never faster than [COAST_MAX_DP_S]. */
    private fun startCoast(speed: Float) {
        val most = COAST_MAX_DP_S * density
        flingV = speed.coerceIn(-most, most); flingLast = System.nanoTime(); postOnAnimation(fling)
    }
    /** Stops a swipe that's still coasting (the pen came near: the page holds still to be written on). */
    fun stopFling() { if (flingV != 0f) { flingV = 0f; removeCallbacks(fling) } }

    /** The whole touch is off ([MotionEvent.ACTION_CANCEL], or a palm): nothing it started stays done. */
    private fun cancelTouch(e: MotionEvent, voidRest: Boolean) {
        removeCallbacks(longPress); stopFling()
        val moved = scrolling || multi
        val wasScrolling = scrolling
        val wasTwo = multi
        // two fingers that had clearly pinched or scrolled meant it: the pen coming near ends the
        // touch, but what they did stays (a pinch still sets the new size)
        val deliberate = multi && twoFingers.decided
        // put back only what a hand did: a palm (by Android, or by size), or a touch the pen
        // cut short soon after it began; a long, deliberate scroll you then reach to write after stays
        val undo = voidRest || (e.flags and FLAG_CANCELED) != 0 || PalmGuard.calledOffAsPalm ||
            (!deliberate && e.eventTime - e.downTime < UNDO_WITHIN_MS)
        if (wasTwo) { twoFingers.end(e.eventTime); logTwo(if (undo) "called_off_undone" else "called_off_kept", 0f) }
        tracking = false; scrolling = false; selecting = false; draggingCaret = false; ghost = null
        multi = false; three = false
        if (draggingSelection && dragging) onDrag?.invoke(0f, 0f, true)
        draggingTable?.let { id -> if (dragging) onTableDrag?.invoke(id, 0f, 0f, true) }
        draggingSelection = false; draggingTable = null; dragging = false
        voided = voidRest
        if ((moved || voidRest) && undo) onTouchCancelled?.invoke()
        else {
            // a pinch the pen cut short is still finished (before, its magnified preview stayed on)
            if (wasTwo) onTwoFingerEnd?.invoke()
            if (wasScrolling) onScrollEnd?.invoke()
        }
    }

    private fun wordAt(x: Float, y: Float): ShownWord? {
        val maxD = 40 * density
        val pass = passThrough
        return (if (pass.isEmpty()) words else words.filter { it.key !in pass }).minByOrNull { dist(it.box, x, y) }?.takeIf { dist(it.box, x, y) <= maxD }
    }

    private fun dist(b: RectF, x: Float, y: Float): Float {
        val dx = maxOf(0f, b.left - x, x - b.right)
        val dy = maxOf(0f, b.top - y, y - b.bottom)
        return hypot(dx, dy)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !finger && !penSelects) return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { voided = false; if (finger) onTouchStart?.invoke() }
        // a touch called off from above (the palm guard, when the pen comes near), or a pointer
        // Android's own palm rejection lifted as "canceled": undo what this touch did
        val palmLift = (e.flags and FLAG_CANCELED) != 0 &&
            (e.actionMasked == MotionEvent.ACTION_POINTER_UP || e.actionMasked == MotionEvent.ACTION_UP)
        if (e.actionMasked == MotionEvent.ACTION_CANCEL || palmLift) {
            cancelTouch(e, voidRest = palmLift && e.actionMasked == MotionEvent.ACTION_POINTER_UP)
            return true
        }
        if (voided) { if (e.actionMasked == MotionEvent.ACTION_UP) voided = false; return true }
        // two fingers: pinch to resize, drag to scroll (selection gestures stop for this touch)
        // three fingers: a sideways swipe changes document (nothing else happens in this touch)
        // (a third finger once two have clearly pinched or scrolled is a knuckle or the side of a hand: ignored)
        if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN && e.pointerCount == 3 && onSwipe != null &&
            !(multi && twoFingers.decided)) {
            removeCallbacks(longPress); tracking = false
            if (multi) { multi = false; twoFingers.end(e.eventTime); logTwo("three_fingers", 0f); onTwoFingerEnd?.invoke() }
            three = true
            threeX = (0 until 3).map { e.getX(it) }.average().toFloat()
            return true
        }
        if (three) {
            if (e.actionMasked == MotionEvent.ACTION_MOVE && e.pointerCount >= 3) {
                val x = (0 until 3).map { e.getX(it) }.average().toFloat()
                // once per swipe: the rest of this touch is ignored until the fingers lift
                if (!threeX.isNaN() && kotlin.math.abs(x - threeX) > 120 * density) { onSwipe?.invoke(if (x < threeX) +1 else -1); threeX = Float.NaN }
            }
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) three = false
            return true
        }
        val two = onTwoFinger
        if (two != null) {
            when (e.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> if (!multi && e.pointerCount == 2) {
                    removeCallbacks(longPress); tracking = false; multi = true
                    // a second finger turns a half-done move into a scroll: the selection goes back
                    if (draggingSelection) { if (dragging) onDrag?.invoke(0f, 0f, true); draggingSelection = false; dragging = false }
                    // a one-finger scroll (free page) hands over to the two fingers
                    if (scrolling) { scrolling = false; onScrollEnd?.invoke() }
                    stopFling()
                    twoFingers.begin(touches(e), e.eventTime)
                    noteTwo(e)
                    return true
                } else if (multi) { twoFingers.added(touches(e), e.eventTime); noteTwo(e); return true }
                MotionEvent.ACTION_MOVE -> if (multi) {
                    noteTwo(e)
                    val step = twoFingers.moved(touches(e), e.eventTime)
                    // locked: two fingers don't move the page either (only the scrollbar does)
                    if (step != null && pageMoves != PageMoves.LOCKED) two(step.scale, step.dy, step.fx, step.fy)
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> if (multi) {
                    twoFingers.lifted(e.getPointerId(e.actionIndex), touches(e, except = e.actionIndex), e.eventTime)
                    return true
                }
                MotionEvent.ACTION_UP -> if (multi) {
                    multi = false
                    noteTwo(e)
                    val wasScroll = twoFingers.kind == TwoFingerGesture.Kind.SCROLL
                    val speed = twoFingers.end(e.eventTime)
                    val coast = wasScroll && pageMoves != PageMoves.LOCKED && onScroll != null && kotlin.math.abs(speed) > flingMin
                    logTwo("lifted", if (coast) speed else 0f)
                    onTwoFingerEnd?.invoke()
                    // a quick two-finger scroll coasts on, like a one-finger swipe
                    if (coast) startCoast(speed)
                    return true
                }
            }
            if (multi) return true
        }
        if (finger) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { velocity?.recycle(); velocity = VelocityTracker.obtain() }
            velocity?.addMovement(e)
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stopFling()
                // a finger on the caret's drop: it moves with the finger
                val c = caret
                if (c != null && showCaret && onCaretDrag != null && hypot(e.x - c.left, e.y - (c.bottom + 9.5f * density)) < 22 * density) {
                    draggingCaret = true; caretMoved = false; tracking = false
                    downX = e.x; downY = e.y
                    return true
                }
                downX = e.x; downY = e.y; lastY = e.y; dragging = false; tracking = true
                selecting = false; scrolling = false
                // starting on something already selected: this is a move, not a new selection
                draggingSelection = onDrag != null && wordAt(e.x, e.y)?.key?.let { it in selected } == true
                draggingTable = if (!draggingSelection) handleAt(e.x, e.y) else null
                if (draggingTable != null) removeCallbacks(longPress)
                if (!draggingSelection) postDelayed(longPress, longPressMs)
            }
            MotionEvent.ACTION_MOVE -> {
                // the drop sits just under the finger, so the caret above it stays in sight
                if (draggingCaret) {
                    if (!caretMoved && hypot(e.x - downX, e.y - downY) < slop) return true
                    caretMoved = true
                    ghost = android.graphics.PointF(e.x, e.y - 24 * density); onCaretDrag?.invoke(e.x, e.y - 24 * density, false); return true
                }
                if (!tracking) return true
                draggingTable?.let { id ->
                    if (dragging || hypot(e.x - downX, e.y - downY) > slop) { dragging = true; removeCallbacks(longPress); onTableDrag?.invoke(id, e.x - downX, e.y - downY, false) }
                    return true
                }
                if (draggingSelection) {
                    if (dragging || hypot(e.x - downX, e.y - downY) > slop) { dragging = true; onDrag?.invoke(e.x - downX, e.y - downY, false) }
                    return true
                }
                val moved = hypot(e.x - downX, e.y - downY)
                // just after the pen was near, a finger has to mean it (a hand settling on the glass
                // drifts a little): three times the usual distance before the page moves
                if (!dragging && finger && !selecting && moved <= slop * 3 && PalmGuard.Pen.near(e.eventTime, PEN_RECENT_MS)) return true
                if (!dragging && moved > slop) {
                    dragging = true
                    removeCallbacks(longPress)
                    // a finger that moves before the long-press scrolls; the pen (in select mode) highlights
                    scrolling = finger && !selecting && onScroll != null && pageMoves == PageMoves.FREE
                    // the page starts from where it is (no jump by the distance it took to start)
                    if (scrolling) lastY = e.y
                }
                // one finger that doesn't scroll (two-finger or locked page) does nothing as it moves
                if (dragging && finger && !selecting && !scrolling) return true
                if (scrolling) {
                    onScroll?.invoke(e.y - lastY)
                    lastY = e.y
                    return true
                }
                if (dragging) {
                    val a = wordAt(downX, downY)
                    val b = wordAt(e.x, e.y)
                    if (a != null && b != null) {
                        val i = words.indexOf(a); val j = words.indexOf(b)
                        selected = words.subList(minOf(i, j), maxOf(i, j) + 1).filter { it.key !in passThrough }.mapTo(HashSet()) { it.key }
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (draggingCaret) {
                    draggingCaret = false
                    if (caretMoved) { onCaretDrag?.invoke(e.x, e.y - 24 * density, true); dropGhost() }
                    else { ghost = null; onCaretTap?.invoke(e.x, e.y) }
                    return true
                }
                if (scrolling) {
                    onScrollEnd?.invoke()
                    velocity?.let { v ->
                        v.computeCurrentVelocity(1000)
                        if (kotlin.math.abs(v.yVelocity) > flingMin) startCoast(v.yVelocity)
                    }
                    scrolling = false; tracking = false; dragging = false
                    return true
                }
                if (selecting) {
                    // the highlight stays; the menu shows over it
                    selecting = false; tracking = false; dragging = false
                    onLongPress?.let { cb -> words.firstOrNull { it.key in selected }?.let(cb) }
                    return true
                }
                draggingTable?.let { id ->
                    draggingTable = null
                    if (dragging) onTableDrag?.invoke(id, e.x - downX, e.y - downY, true) else onTableHandle?.invoke(id)
                    tracking = false; dragging = false
                    return true
                }
                if (draggingSelection) {
                    draggingSelection = false
                    if (dragging) {
                        onDrag?.invoke(e.x - downX, e.y - downY, true)
                        tracking = false; dragging = false
                        return true
                    }
                    // a tap on a selected word (no drag) unselects it, as before
                }
                if (tracking && !dragging) {
                    val w = wordAt(e.x, e.y)
                    if (w == null && selected.isEmpty()) onTapEmpty?.invoke(e.x, e.y)
                    tapX = e.x; tapY = e.y
                    if (w != null && selected.isEmpty() && onTapWord?.invoke(w) == true) { tracking = false; return true }
                    selected = if (w == null) emptySet() else if (w.key in selected) selected - w.key else selected + w.key
                }
                tracking = false
            }
            MotionEvent.ACTION_CANCEL -> {
                if (scrolling) onScrollEnd?.invoke()
                removeCallbacks(longPress); tracking = false; scrolling = false; selecting = false; draggingCaret = false; ghost = null
                if (draggingSelection && dragging) onDrag?.invoke(0f, 0f, true)
                draggingTable?.let { id -> if (dragging) onTableDrag?.invoke(id, 0f, 0f, true) }
                draggingSelection = false; draggingTable = null
            }
        }
        return true
    }

    /** The selected words' text, a space between words and a newline between lines. */
    fun selectedText(): String = words.filter { it.key in selected }.groupBy { it.line }.toSortedMap().values
        .joinToString("\n") { ws -> ws.joinToString(" ") { it.info?.text ?: "…" } }
}

/**
 * How fingers may move the page (hone.conf `page-moves`). A drafting table's sheet is
 * taped down: [TWO] and [LOCKED] keep a resting hand from ever sliding it.
 */
enum class PageMoves(val word: String) {
    /** One finger scrolls, two fingers pinch and scroll. */
    FREE("free"),
    /** Only two fingers scroll and pinch; one finger taps, selects and drags the caret. */
    TWO("two-fingers"),
    /** Fingers never move the page; the scrollbar (and jumps: links, find, outline) still do. */
    LOCKED("locked");
    companion object { fun of(w: String) = entries.firstOrNull { it.word == w.lowercase() } }
}

/** Android's flag for a pointer its palm rejection took back (MotionEvent.FLAG_CANCELED, API 33). */
const val FLAG_CANCELED = 0x20
/** How long after the pen was seen a one-finger scroll needs a longer drag to start. */
const val PEN_RECENT_MS = 1500L
/** A touch called off within this long of starting is put back (a hand landing just before the pen). */
const val UNDO_WITHIN_MS = 900L
/**
 * The fastest a swipe coasts on, dp/s (Android lets one go to 8000). From this speed the page
 * coasts about 780 dp, a bit over half an upright tablet screen; a harder flick goes no further.
 */
const val COAST_MAX_DP_S = 2500f
/** How many moments of a two-finger touch go in the timing log (about two seconds). */
private const val TRACE_FRAMES = 120

/**
 * How the cursor moves when it's picked up and put down, in one place so everything
 * that carries it (dragging the caret, the toolbar's cursor, a cursor tray) feels the same.
 */
object CursorMotion {
    /** Sliding into the caret when let go. No lift, no shadow, no bounce anywhere: it's an instrument. */
    const val DROP_MS = 200L
}
