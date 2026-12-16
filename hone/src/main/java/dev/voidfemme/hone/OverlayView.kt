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
 *   drag                  scroll the page; a quick swipe keeps going ([onScroll])
 *   long-press, then drag highlight from that word to another, in reading order
 *   drag a selected word  move the selection anywhere ([onDrag])
 *   two fingers           pinch to resize the writing, and scroll ([onTwoFinger])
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

    var selected: Set<String> = emptySet()
        set(v) { field = v; onSelection?.invoke(v); invalidate() }

    var onSelection: ((Set<String>) -> Unit)? = null
    var onLongPress: ((ShownWord) -> Unit)? = null
    /** Three fingers swiped: +1 to the next document (swiping left), -1 to the previous. */
    var onSwipe: ((Int) -> Unit)? = null
    private var three = false
    private var threeX = 0f
    /** One finger dragged the page by [dy] px (down is positive). */
    var onScroll: ((dy: Float) -> Unit)? = null
    /** A tap on a word with nothing selected; return true if it did something (ticked a to-do box). */
    var onTapWord: ((ShownWord) -> Boolean)? = null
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
    private var draggingCaret = false
    private var caretMoved = false
    /** A tap on the caret's drop (not a drag): for what can go in there (Paste, Type). */
    var onCaretTap: ((x: Float, y: Float) -> Unit)? = null
    /**
     * The cursor in your fingers while it's dragged: drawn where you hold it (x, the
     * bottom of its bar), a little lifted, free of the text; the caret shows where it
     * will land. Null when nothing's being dragged.
     */
    var ghost: android.graphics.PointF? = null
        set(v) { field = v; invalidate() }

    /** A faint ¶ where a new paragraph will start: x, baseline, and its height (px). */
    var pilcrow: Triple<Float, Float, Float>? = null
        set(v) { if (v != field) { field = v; invalidate() } }

    /** Dragging the selection: how far from where it started, and whether this is the drop. */
    var onDrag: ((dx: Float, dy: Float, done: Boolean) -> Unit)? = null
    private var draggingSelection = false

    /** Pinch scale since the last call and vertical drag in px; null turns two-finger gestures off. */
    var onTwoFinger: ((scale: Float, dy: Float) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * density; color = Color.rgb(120, 120, 140) }
    private val offPaint = Paint(textPaint).apply { color = Color.rgb(200, 110, 60) }
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 60, 120, 255) }
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val caretHalo = Paint(Paint.ANTI_ALIAS_FLAG)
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
        caretHalo.color = HexColor.withAlpha(t.accent, 0x2e)
        pilcrowPaint.color = HexColor.withAlpha(t.text, 0x3a)
        pilcrowPaint.typeface = Ui.serif
        tickPaint.color = t.strong
        strikePaint.color = HexColor.withAlpha(t.muted, 0xb0)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        // Find's matches: a soft wash, the current one stronger with a ring
        if (found.isNotEmpty()) {
            val t = Ui.theme
            val r = 8 * density
            found.forEachIndexed { i, b ->
                foundPaint.color = HexColor.withAlpha(t.accent, if (i == foundCurrent) 0x55 else 0x26)
                canvas.drawRoundRect(b.left - 5 * density, b.top - 4 * density, b.right + 5 * density, b.bottom + 4 * density, r, r, foundPaint)
                if (i == foundCurrent) {
                    foundRing.color = HexColor.withAlpha(t.strong, 0xd0); foundRing.strokeWidth = 2 * density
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
        ghost?.let { g ->
            // a held cursor: a bar with its drop, a soft shadow under it as if lifted off the page
            val d = density
            val h = caret?.height() ?: (30 * d)
            val w = 3.5f * d
            canvas.drawRoundRect(g.x - 9 * d, g.y - h - 6 * d, g.x + 9 * d, g.y + 20 * d, 9 * d, 9 * d, caretHalo)
            canvas.drawRoundRect(g.x - w / 2, g.y - h, g.x + w / 2, g.y, w / 2, w / 2, caretPaint)
            val r = 6.5f * d
            canvas.drawCircle(g.x, g.y + 4 * d + r, r, caretPaint)
        }
        caret?.let { c ->
            // a rounded bar in the accent colour with a soft halo, and a drop hanging under
            // the line pointing up at it, so it's easy to find among handwriting
            val x = c.left
            val d = density
            val w = 3.5f * d
            canvas.drawRoundRect(x - 6 * d, c.top - 3 * d, x + 6 * d, c.bottom + 3 * d, 6 * d, 6 * d, caretHalo)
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
    private var lastSpan = 0f
    private var lastFocusY = 0f

    private fun spanAndFocus(e: MotionEvent): Pair<Float, Float> {
        val dx = e.getX(0) - e.getX(1)
        val dy = e.getY(0) - e.getY(1)
        return hypot(dx, dy) to (e.getY(0) + e.getY(1)) / 2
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
            if (kotlin.math.abs(flingV) > 40f) postOnAnimation(this)
        }
    }
    private fun stopFling() { flingV = 0f; removeCallbacks(fling) }

    private fun wordAt(x: Float, y: Float): ShownWord? {
        val maxD = 40 * density
        return words.minByOrNull { dist(it.box, x, y) }?.takeIf { dist(it.box, x, y) <= maxD }
    }

    private fun dist(b: RectF, x: Float, y: Float): Float {
        val dx = maxOf(0f, b.left - x, x - b.right)
        val dy = maxOf(0f, b.top - y, y - b.bottom)
        return hypot(dx, dy)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !finger && !penSelects) return false
        // two fingers: pinch to resize, drag to scroll (selection gestures stop for this touch)
        // three fingers: a sideways swipe changes document (nothing else happens in this touch)
        if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN && e.pointerCount == 3 && onSwipe != null) {
            removeCallbacks(longPress); tracking = false; multi = false; three = true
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
                MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2) {
                    removeCallbacks(longPress); tracking = false; multi = true
                    // a second finger turns a half-done move into a scroll: the selection goes back
                    if (draggingSelection) { if (dragging) onDrag?.invoke(0f, 0f, true); draggingSelection = false; dragging = false }
                    spanAndFocus(e).let { (sp, fy) -> lastSpan = sp; lastFocusY = fy }
                    return true
                }
                MotionEvent.ACTION_MOVE -> if (multi && e.pointerCount >= 2) {
                    val (sp, fy) = spanAndFocus(e)
                    val scale = if (lastSpan > 10f && sp > 10f) sp / lastSpan else 1f
                    two(scale, fy - lastFocusY)
                    lastSpan = sp; lastFocusY = fy
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (multi) { multi = false; return true }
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
                if (c != null && onCaretDrag != null && hypot(e.x - c.left, e.y - (c.bottom + 9.5f * density)) < 22 * density) {
                    draggingCaret = true; caretMoved = false; tracking = false
                    downX = e.x; downY = e.y
                    return true
                }
                downX = e.x; downY = e.y; lastY = e.y; dragging = false; tracking = true
                selecting = false; scrolling = false
                // starting on something already selected: this is a move, not a new selection
                draggingSelection = onDrag != null && wordAt(e.x, e.y)?.key?.let { it in selected } == true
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
                if (draggingSelection) {
                    if (dragging || hypot(e.x - downX, e.y - downY) > slop) { dragging = true; onDrag?.invoke(e.x - downX, e.y - downY, false) }
                    return true
                }
                if (!dragging && hypot(e.x - downX, e.y - downY) > slop) {
                    dragging = true
                    removeCallbacks(longPress)
                    // a finger that moves before the long-press scrolls; the pen (in select mode) highlights
                    scrolling = finger && !selecting && onScroll != null
                }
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
                        selected = words.subList(minOf(i, j), maxOf(i, j) + 1).mapTo(HashSet()) { it.key }
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (draggingCaret) {
                    draggingCaret = false; ghost = null
                    if (caretMoved) onCaretDrag?.invoke(e.x, e.y - 24 * density, true) else onCaretTap?.invoke(e.x, e.y)
                    return true
                }
                if (scrolling) {
                    velocity?.let { v ->
                        v.computeCurrentVelocity(1000)
                        if (kotlin.math.abs(v.yVelocity) > flingMin) { flingV = v.yVelocity; flingLast = System.nanoTime(); postOnAnimation(fling) }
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
                    if (w != null && selected.isEmpty() && onTapWord?.invoke(w) == true) { tracking = false; return true }
                    selected = if (w == null) emptySet() else if (w.key in selected) selected - w.key else selected + w.key
                }
                tracking = false
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress); tracking = false; scrolling = false; selecting = false; draggingCaret = false; ghost = null
                if (draggingSelection && dragging) onDrag?.invoke(0f, 0f, true)
                draggingSelection = false
            }
        }
        return true
    }

    /** The selected words' text, a space between words and a newline between lines. */
    fun selectedText(): String = words.filter { it.key in selected }.groupBy { it.line }.toSortedMap().values
        .joinToString("\n") { ws -> ws.joinToString(" ") { it.info?.text ?: "…" } }
}
