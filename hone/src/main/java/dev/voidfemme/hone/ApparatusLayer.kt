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
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.ApparatusConfig
import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.ApparatusGeometry
import dev.voidfemme.hone.core.apparatus.CursorFigure
import dev.voidfemme.hone.core.apparatus.CursorLook
import dev.voidfemme.hone.core.apparatus.CursorMotion
import dev.voidfemme.hone.core.apparatus.CursorMove
import dev.voidfemme.hone.core.apparatus.CursorSpot
import dev.voidfemme.hone.core.apparatus.InputDevice
import dev.voidfemme.hone.core.apparatus.Shapes
import dev.voidfemme.hone.core.apparatus.LineSnapper
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.TAU_F
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds
import dev.voidfemme.hone.core.apparatus.radiansToDegrees
import dev.voidfemme.hone.core.apparatus.snapToDetent
import kotlin.math.roundToInt

/**
 * The Hone apparatus, over the whole window: two bars, the red pivot and the
 * triangle, with the proportions of ([dev.voidfemme.hone.core.apparatus.ApparatusGeometry]).
 *
 * It lives folded in storage (State A), wherever the host keeps it. Pulled out by its red pivot it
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

    // ---------- what the host (whoever shows it) tells it, and is told ----------

    /** The page, in this view's px. Bars anchor on its edges. */
    var pageRect: () -> RectF? = { null }
    /** Storage: the square the folded apparatus is kept in, in this view's px. */
    var storageRect: () -> RectF? = { null }
    /** The caret on the page, in this view's px, or null when there isn't one. */
    var caretRect: () -> RectF? = { null }
    /** How tall the cursor's line is there, px: more than the text beside a drawing, or 0 for just the text. */
    var caretTall: () -> Float = { 0f }
    /** Whether the caret is in typed text (else handwriting): each has its own cursor. */
    var caretTyped: () -> Boolean = { true }
    /**
     * The cursor looks and moves as it was picked in the cursor studies ([CursorFigure]): under the line in
     * handwriting, a plumb line in typed text and in fields. Off, it is the engine's own small apparatus.
     */
    var figured = false
        set(on) {
            field = on
            engine.cursorTouch = if (!on) null else { p, device ->
                val reach = if (device == InputDevice.TOUCH) ApparatusConfig.CURSOR_HIT_SLOP else CURSOR_PEN_REACH_DP
                (device == InputDevice.TOUCH || !PalmGuard.Pen.writing()) && (figure.shown()?.distanceTo(p) ?: Float.MAX_VALUE) <= reach
            }
            wake()
        }

    /** The two ends of the page's selected text, or null when no text is selected there. */
    var pageSelection: () -> SelectionEnds? = { null }
    /** One half of the split cursor is being dragged ([start]: the dot's half): [at] is the point in the text it stands for. */
    var onSelectionDrag: ((start: Boolean, at: PointF, done: Boolean) -> Unit)? = null
    /** The cursor is never drawn shorter than this, dp, however small the text is (the setting cursor-min-height). */
    var cursorMinDp = 0f
        set(v) { field = v; wake() }

    /** The resting cursor blinks, as a text caret does (the setting cursor-blink). */
    var blink = true
        set(v) { field = v; wake() }

    /** A tap turned it into the cursor: put the caret in, near [at] (this view's px). */
    var onCursorOn: ((at: PointF) -> Unit)? = null
    /** A tap turned the cursor back into the apparatus: take the caret away. */
    var onCursorOff: (() -> Unit)? = null
    /** The cursor is being carried: [at] is the middle of its bar (this view's px); [done] on release. */
    var onCursorDrag: ((at: PointF, done: Boolean) -> Unit)? = null
    /** The cursor was carried back to storage: it's going home, so take the caret away. */
    var onCursorHome: (() -> Unit)? = null
    /** The cursor was held still at [at]. What that means is the host's to say. */
    var onCursorHold: ((at: PointF) -> Unit)? = null
    /**
     * The cursor's foot (its triangle's tip) was drawn up or down: the cursor is now [ratio]
     * times as tall as when the stretch began. The host sets the letter size from it, so the
     * cursor, which is always as tall as the text, stays under the finger. [done] on release.
     */
    var onCursorStretch: ((ratio: Float, done: Boolean) -> Unit)? = null
    /** Every frame it moves: the chained pivots read its rail ([ApparatusEngine.chainRail]) to follow it. */
    var onFrame: (() -> Unit)? = null
    /** Something to hear and feel: a leg on or off the page's edge, out of storage and back, the cursor. */
    var onCue: ((dev.voidfemme.hone.core.apparatus.Cue) -> Unit)? = null
    private val cues = dev.voidfemme.hone.core.apparatus.ApparatusCues { onCue?.invoke(it) }
    /** Whether a pen here is the linked pivots' (it goes round this apparatus's circle to turn them), not the apparatus's. */
    var penIsPivots: (at: PointF) -> Boolean = { false }
    /** A line the apparatus drew (pen on the triangle or the carriage), in this view's px. */
    var onInk: ((points: List<PointF>) -> Unit)? = null
    /**
     * Compass mode (the triangle out): the drawn lines the red ring settles on. Given where the
     * ring's centre would go and how far it reaches (this view's px), where it settles (a
     * crossing first), or null. Unset: no snapping.
     */
    var snapLines: ((at: PointF, radius: Float) -> LineSnapper.Snap?)? = null

    // ---------- the red dot held, typed width, two-finger resize ----------

    /** The red dot held still (not the cursor), at [at] (this view's px). What that means is the host's to say. */
    var onApparatusHold: ((at: PointF) -> Unit)? = null
    /** A tap on the folded apparatus's body (not its red dot), in storage or parked on the page: a width can be typed. */
    var onFoldedTap: (() -> Unit)? = null
    /** A tap on the calipers' reading: a width can be typed. */
    var onReadoutTap: (() -> Unit)? = null
    /**
     * The calipers read from one bar's outer face to the other's (the document page), rather than
     * between their inner faces (over graphs, [Measuring]).
     */
    var outerJaws = false

    // ---------- over something other than writing: a ruler (see [Measuring]) ----------

    /**
     * Size guides: the letter x-height in px, or null for none. While the apparatus is out and free,
     * the bars carry notches and the space between them faint lines at descender, baseline, x-height
     * and ascender, for writing samples of one size.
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
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = Ui.sp(context, 9f); typeface = android.graphics.Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    private val landing = Paint(Paint.ANTI_ALIAS_FLAG)
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val notch = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** The red measuring tips under the legs' feet: flat fill. */
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val reading = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = Ui.sp(context, 12f); textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val keyline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER }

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
            if (onCue != null) cues.frame(engine)
            onFrame?.invoke()
            invalidate()
            if (engine.atRest() && !followingCaret()) { running = false; lastFrameNs = 0L; carry = 0f }
            else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Wakes the animation (it sleeps when nothing moves). */
    fun wake() {
        movedAt = SystemClock.uptimeMillis()
        if (running || !isAttachedToWindow) { invalidate(); return }
        running = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private val relayout = android.view.ViewTreeObserver.OnGlobalLayoutListener { refreshBounds() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Prefs(context).let { engine.wallReleasePull = it.wallPullDp; engine.caliperSnap = it.caliperSnapDp; engine.snapping = it.snapping; engine.flickHomeSpeed = it.flickHomeSpeed; cursorMinDp = it.cursorMinDp; blink = it.cursorBlink }
        // the page or the bars can change size without this view moving (the keyboard, say)
        viewTreeObserver.addOnGlobalLayoutListener(relayout)
        viewTreeObserver.addOnGlobalFocusChangeListener(focusWatch)
        viewTreeObserver.addOnPreDrawListener(drawWatch)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalLayoutListener(relayout)
        viewTreeObserver.removeOnGlobalFocusChangeListener(focusWatch)
        viewTreeObserver.removeOnPreDrawListener(drawWatch)
        field?.let { unwatch(it) }
        field = null
        Choreographer.getInstance().removeFrameCallback(frame)
        velocity?.recycle(); velocity = null
        running = false
        removeCallbacks(release)
        releaseWaiting = false
        unmagnify()
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }

    private val finished = ArrayList<List<Vec2>>()

    init {
        // it can hold the focus when a field lets the cursor go, so no other field takes it; it shows no focus mark
        defaultFocusHighlightEnabled = false
        engine.ink.onStrokeEnd = { pts -> finished += pts.toList() }
        // compass mode: the tip's copy of the line goes into the document the same way
        engine.tipInk.onStrokeEnd = { pts -> finished += pts.toList() }
        engine.snapper = { at, r ->
            snapLines?.invoke(PointF(at.x * density, at.y * density), r * density)
                ?.let { LineSnapper.Snap(it.x / density, it.y / density, it.kind) }
        }
    }

    /** Fixed physics steps, then the host's caret. */
    private fun tick(dt: Float) {
        followCaret(dt)
        carry += dt
        val step = ApparatusConfig.STEP_SECONDS
        while (carry >= step) { engine.step(step); carry -= step }
        if (finished.isNotEmpty()) {
            val done = finished.toList()
            finished.clear()
            engine.ink.dropFinished()
            engine.tipInk.dropFinished()
            for (s in done) if (s.size >= 2) onInk?.invoke(s.map { PointF(it.x * density, it.y * density) })
        }
    }

    // ---------- the page and storage ----------

    /** Reads the page and storage again (after layout, or when either changes size). */
    fun refreshBounds() {
        val page = pageRect() ?: return
        val store = storageRect() ?: return
        if (page.width() <= 0f || store.width() <= 0f) return
        val size = minOf(store.width(), store.height()) / density
        val b = WorkspaceBounds(
            left = page.left / density, top = page.top / density,
            right = page.right / density, bottom = page.bottom / density,
            storageLeft = (store.centerX() / density) - size / 2f,
            storageTop = (store.centerY() / density) - size / 2f,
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
    fun pageScrolled() { snapToCaret = true; figureAlong = true; wake() }

    /**
     * The host is switching documents with the cursor out: the caret's going away doesn't send it
     * home; it waits where it is until the host puts the caret in the new document.
     */
    var holdCursor = false

    /** Where the page's cursor is (the middle of its bar, px), or null when it isn't the page's cursor. */
    fun pageCursorAt(): PointF? =
        if (field == null && engine.mode == Mode.CURSOR && engine.cursorEntering) cursorMiddle(target = true) else null

    /** The host's caret came or went (the host placed or removed it). */
    fun caretChanged(hasCaret: Boolean) {
        if (field != null) { wake(); return }      // a text field has the cursor; the page's caret waits its turn
        if (!hasCaret && holdCursor) { wake(); return }
        if (hasCaret && !engine.cursorEntering) { engine.enterCursorMode(); snapToCaret = false }
        else if (!hasCaret && engine.cursorEntering) engine.goHome()
        wake()
    }

    private fun followingCaret() = engine.cursorEntering && !engine.isHeld && caretNow() != null &&
        (glideTo != null || engine.pivot.value.distanceTo(engine.pivot.target) > 0.05f)

    // a move to somewhere else on the page is one eased glide, height and all, not a leap
    private var glideTo: Vec2? = null
    private var glideFrom = Vec2.Zero
    private var glideFromHeight = 0f
    private var glideTime = 0f
    private var glideSeconds = 0f

    private fun followCaret(dt: Float) {
        val c = if (!engine.cursorEntering || engine.isHeld) null else caretNow()
        if (c == null) { glideTo = null; return }
        val from = engine.textHeight
        // while it's being stretched the finger sets its height; the text catches up
        val h = if (stretching) stretchHeight / density else maxOf(c.height() / density, cursorMinDp)
        engine.setTextHeight(h)
        val at = engine.cursorPivotFor(Vec2(c.left / density, c.centerY() / density - h / 2f))
        val settled = engine.cursorT >= 1f
        if (stretching || (snapToCaret && settled)) {
            // the page scrolled: it stays with its text
            glideTo = null
            engine.moveCursorTo(at, snap = snapToCaret && settled)
            snapToCaret = false
            return
        }
        snapToCaret = false
        val to = glideTo
        if (to == null || to.distanceTo(at) > 0.5f) {
            val far = engine.pivot.value.distanceTo(at)
            if (far < GLIDE_FROM_DP && kotlin.math.abs(h - from) < 1f) { glideTo = null; engine.moveCursorTo(at, snap = false); return }
            glideFrom = engine.pivot.value
            glideFromHeight = from
            glideTo = at
            glideTime = 0f
            // coming out of storage it travels while it folds; as the cursor it is quicker
            glideSeconds = if (settled) (0.14f + far / 4000f).coerceAtMost(0.3f) else 0.5f
        }
        glideTime += dt
        val x = (glideTime / glideSeconds).coerceIn(0f, 1f)
        val k = x * x * (3f - 2f * x)
        engine.setTextHeight(glideFromHeight + (h - glideFromHeight) * k)
        engine.moveCursorTo(glideFrom + (at - glideFrom) * k, snap = true)
        if (x >= 1f) glideTo = null
    }

    // ---------- text fields: the cursor in every text box ----------
    //
    // Any text field in this window the host puts up gets the apparatus as its cursor: when the field takes focus the
    // apparatus leaves storage (or crosses from the page's caret) and folds down at the field's
    // caret, the field's own caret and its teardrop handle are hidden, and the cursor follows
    // typing, taps and scrolling. Carry the cursor to move the caret, draw its foot to size the text, tap it or carry it home to put it away. Fields in a
    // separate window can't be reached from here and keep their own caret.

    /**
     * Whether the host has text of its own to put the cursor in (the document's page). When it
     * hasn't (something covers the page, say), the red
     * dot's tap goes into the nearest text field, and does nothing if there's none.
     */
    var hostCursor: () -> Boolean = { true }
    /** A field's text was sized by drawing the cursor's foot: [px] is its new text size. */
    var onFieldTextSize: ((field: EditText, px: Float) -> Unit)? = null

    /** The cursor was held still in a text field. */
    var onFieldHold: ((field: EditText, at: PointF) -> Unit)? = null

    /** The text field whose cursor the apparatus is now, or null (then it's the host's caret, if any). */
    var field: EditText? = null
        private set

    private val focusWatch = ViewTreeObserver.OnGlobalFocusChangeListener { _, now -> focusMoved(now) }
    private var lastField = RectF()
    private var lastScroll = 0L
    private val drawWatch = ViewTreeObserver.OnPreDrawListener {
        // the selection came, moved or went: draw the halves where it is now
        val ends = selectionNow()
        if (ends != shownEnds) {
            shownEnds = ends
            invalidate()
        }
        if (field == null) {
            val now = rootView.findFocus() as? EditText
            if (now != null && now.isShown && !leftAlone.containsKey(now)) post { focusMoved(rootView.findFocus()) }
        }
        field?.let { f ->
            // a focused field taken away (what held it closed) doesn't always say so
            if (!f.isAttachedToWindow || !f.isFocused) post { focusMoved(rootView.findFocus()) }
            else {
                val c = fieldCaret(f)
                val scroll = (f.scrollX.toLong() shl 32) or (f.scrollY.toLong() and 0xffffffffL)
                if (c != null && c != lastField) {
                    // the field scrolled under it: jump with the text, as on the page
                    if (scroll != lastScroll) { snapToCaret = true; figureAlong = true }
                    lastField = c
                    wake()
                }
                lastScroll = scroll
            }
        }
        true
    }
    /** The caret moved without a redraw (the field's own caret is hidden, so it may not draw). */
    private val selectionWatch = object : android.text.SpanWatcher {
        override fun onSpanAdded(text: android.text.Spannable, what: Any, start: Int, end: Int) = moved(what)
        override fun onSpanRemoved(text: android.text.Spannable, what: Any, start: Int, end: Int) = moved(what)
        override fun onSpanChanged(text: android.text.Spannable, what: Any, os: Int, oe: Int, ns: Int, ne: Int) = moved(what)
        private fun moved(what: Any) { if (what === android.text.Selection.SELECTION_END || what === android.text.Selection.SELECTION_START) wake() }
    }
    /** setText swaps the field's text for a new one: watch that one instead. */
    private val textWatch = object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(e: android.text.Editable) {
            if (e.getSpans(0, e.length, android.text.SpanWatcher::class.java).none { it === selectionWatch }) watchSelection(e)
            wake()
        }
    }

    private fun watchSelection(e: android.text.Editable) {
        e.setSpan(selectionWatch, 0, e.length, android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }

    private fun watch(f: EditText) {
        f.text?.let { watchSelection(it) }
        f.addTextChangedListener(textWatch)
        // the system's selection handles give way to the two halves of the cursor
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            keptHandles = f.textSelectHandleLeft to f.textSelectHandleRight
            val none = android.graphics.drawable.GradientDrawable().apply { setColor(0); setSize(1, 1) }
            f.setTextSelectHandleLeft(none)
            f.setTextSelectHandleRight(none)
        }
    }

    private fun unwatch(f: EditText) {
        f.text?.removeSpan(selectionWatch)
        f.removeTextChangedListener(textWatch)
        if (android.os.Build.VERSION.SDK_INT >= 29) keptHandles?.let { (l, r) ->
            l?.let { f.setTextSelectHandleLeft(it) }
            r?.let { f.setTextSelectHandleRight(it) }
        }
        keptHandles = null
    }

    /** The caret: in the field that has it, if one does, otherwise the host's. */
    private fun caretNow(): RectF? = field.let { f -> if (f != null) fieldCaret(f) else caretRect() }

    /** Focus went to [now]: a text field takes the cursor; anything else gives it back. */
    private fun focusMoved(now: View?, settled: Boolean = false) {
        // a field with its own caret: the apparatus stays just as it is
        if (now != null && ownCursor.containsKey(now)) return
        // (only a field you can see: a closing container can hand the focus on to a field out of sight)
        val f = (now as? EditText)?.takeIf { !leftAlone.containsKey(it) && it.isAttachedToWindow && it.isShown }
        // focus dropped for a moment (its surroundings rebuilt) is not the field being done with:
        // wait before giving the cursor back, so the apparatus doesn't unfold and fold again
        if (f == null && field != null && now !== this && !puttingAway && !settled) {
            if (!releaseWaiting) { releaseWaiting = true; postDelayed(release, RELEASE_MS) }
            return
        }
        releaseWaiting = false
        removeCallbacks(release)
        if (f === field) return
        val had = field
        field?.let { unwatch(it) }
        field = f
        if (engine.bounds == null) refreshBounds()
        if (f != null) {
            // where it came from, exactly: storage, parked, out in a pose, or the page's cursor.
            // That's where it goes back to when the field lets it go. (Swinging back already, it is still going there.)
            if (had == null) lentFrom = engine.place()
            // its own caret (and the teardrop handle that goes with it) stays hidden: the apparatus is the caret
            f.isCursorVisible = false
            watch(f)
            lastField = RectF(); lastScroll = 0L
            snapToCaret = false
            engine.enterCursorMode()      // out of storage, or across from wherever the cursor was
        } else if (!puttingAway) {
            // back to the page's caret if it has one; otherwise back exactly where it was before the field
            // took it: into storage, to the same parked spot, or swinging back out to the
            // same place in the same pose, never left as the cursor in the way
            val back = lentFrom
            lentFrom = null
            if (caretRect() != null) engine.enterCursorMode()
            else if (engine.cursorEntering) {
                if (holdCursor || back == null) engine.leaveCursorMode() else engine.returnTo(back)
            }
        } else lentFrom = null
        wake()
    }

    private var releaseWaiting = false
    private val release = Runnable { releaseWaiting = false; focusMoved(rootView.findFocus(), settled = true) }

    /** Where [f]'s caret (the end of its selection) is, in this view's px, or null while it's scrolled out of sight. */
    private fun fieldCaret(f: EditText): RectF? {
        if (!f.isAttachedToWindow || !f.isShown) return null
        val lay = f.layout ?: return null
        val off = f.selectionEnd.takeIf { it >= 0 } ?: return null
        val line = lay.getLineForOffset(off)
        // getTotalPaddingTop includes the shift for gravity (a single line centred in a tall field)
        val x = lay.getPrimaryHorizontal(off) + f.totalPaddingLeft - f.scrollX
        val top = lay.getLineTop(line) + f.totalPaddingTop - f.scrollY.toFloat()
        val bottom = lay.getLineBottom(line) + f.totalPaddingTop - f.scrollY.toFloat()
        val seen = android.graphics.Rect()
        if (!f.getLocalVisibleRect(seen)) return null
        val slack = 2f * density
        if (x < seen.left - slack || x > seen.right + slack || bottom < seen.top || top > seen.bottom) return null
        val o = rectOf(f)
        // never smaller than a small line of text
        val h = maxOf(bottom - top, 12f * density)
        val mid = (top + bottom) / 2f
        return RectF(o.left + x, o.top + mid - h / 2f, o.left + x, o.top + mid + h / 2f)
    }

    /** Every text field in this window that could take the cursor now. */
    private fun fields(): List<EditText> = ArrayList<EditText>().also { collect(rootView, it) }

    private fun collect(v: View, out: MutableList<EditText>) {
        if (v.visibility != VISIBLE) return
        if (v is EditText) {
            if (v.isEnabled && v.isFocusable && v.width > 0 && !leftAlone.containsKey(v) && v.getGlobalVisibleRect(android.graphics.Rect())) out += v
            return
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i), out)
    }

    /** The field under [at] (this view's px), the topmost if they overlap. */
    private fun fieldAt(at: PointF): EditText? = fields().lastOrNull { rectOf(it).contains(at.x, at.y) }

    private fun nearestField(at: PointF): EditText? = fields().minByOrNull { f ->
        val r = rectOf(f)
        kotlin.math.hypot(at.x - at.x.coerceIn(r.left, r.right), at.y - at.y.coerceIn(r.top, r.bottom))
    }

    /** The caret in [f] to the text nearest [at] (this view's px). */
    private fun caretTo(f: EditText, at: PointF) {
        val p = pointIn(f, at)
        val off = f.getOffsetForPosition(p.x, p.y)
        if (off >= 0) f.setSelection(off.coerceIn(0, f.length()))
    }

    /** The cursor goes into [f] at [at], and the keyboard comes up for it. */
    private fun putInto(f: EditText, at: PointF) {
        f.requestFocus()
        caretTo(f, at)
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0)
    }

    private var puttingAway = false
    /** Where the apparatus was when a text field took it as its cursor, to go back to when the field lets it go. */
    private var lentFrom: ApparatusEngine.Place? = null

    /** The field lets the cursor go: its keyboard goes down and the focus comes here, so no other field picks it up. */
    private fun letGo(f: EditText) {
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0)
        puttingAway = true
        isFocusableInTouchMode = true
        requestFocus()
        if (field === f) focusMoved(this)
        puttingAway = false
    }

    /**
     * The host put its caret on its page (a tap in the text): the cursor leaves the field it was in
     * and goes there, and the field's keyboard goes down.
     */
    fun pageTookCaret() {
        val f = field ?: return
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0)
        isFocusableInTouchMode = true
        requestFocus()
        if (field === f) focusMoved(this)
    }

    // what the cursor's own gestures do, in a field or on the host's page

    private fun cursorOn(at: PointF) {
        val f = fieldAt(at) ?: if (!hostCursor()) nearestField(at) else null
        if (f != null) putInto(f, at) else onCursorOn?.invoke(at)
    }

    private fun cursorOff() {
        // a tap on a field's cursor: it goes back where it came from, as when the field closes
        if (field != null) lentFrom?.let { if (it.kind != ApparatusEngine.Place.Kind.CURSOR) engine.returnTo(it) }
        field?.let { letGo(it) }
        onCursorOff?.invoke()
    }

    private fun cursorHome() {
        field?.let { letGo(it) }
        onCursorHome?.invoke()
    }

    private fun cursorDragged(at: PointF, done: Boolean) {
        val f = field
        // only on letting go: finding the field under it walks every view in the window, too much for every move
        val over = if (done) fieldAt(at) else null
        when {
            // let go over another field: the cursor moves into it
            done && over != null && over !== f -> putInto(over, at)
            f != null -> caretTo(f, at)
            else -> onCursorDrag?.invoke(at, done)
        }
    }

    private fun cursorHold(at: PointF) {
        val f = field
        if (f == null) onCursorHold?.invoke(at) else onFieldHold?.invoke(f, at)
    }

    private var textSizeFrom = 0f

    /** Drawing the cursor's foot in a field sizes the field's text, as it sizes the letters on the page. */
    private fun cursorStretch(ratio: Float, done: Boolean) {
        val f = field
        if (f == null) { onCursorStretch?.invoke(ratio, done); return }
        if (textSizeFrom <= 0f) textSizeFrom = f.textSize
        val px = (textSizeFrom * ratio).coerceIn(Ui.sp(context, 9f), Ui.sp(context, 40f))
        f.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px)
        if (done) { textSizeFrom = 0f; onFieldTextSize?.invoke(f, px) }
    }

    // ---------- selected text: the cursor comes apart ----------

    /**
     * The lines at the two ends of a selection, in this view's px: left = right = the x of that end,
     * top and bottom its line's. An end scrolled out of sight is null. [typed]: typed text, not handwriting.
     */
    data class SelectionEnds(val start: RectF?, val end: RectF?, val typed: Boolean = true)

    private var shownEnds: SelectionEnds? = null
    private var keptHandles: Pair<android.graphics.drawable.Drawable?, android.graphics.drawable.Drawable?>? = null
    /** The half in hand: true the start's, false the end's, null neither. */
    private var halfHeld: Boolean? = null
    private var halfGrab = PointF()
    /** In a field, the end of the selection that stays put while the other is dragged. */
    private var fieldAnchor = 0
    /** 0 the cursor whole, 1 come apart to the two ends; and where each end is drawn, easing after the text. */
    private var apart = 0f
    private var startAt: RectF? = null
    private var endAt: RectF? = null
    private var splitDrawn = 0L

    private fun selectionNow(): SelectionEnds? {
        val f = field ?: return if (hostCursor()) pageSelection() else null
        if (!f.hasSelection()) return null
        val a = minOf(f.selectionStart, f.selectionEnd)
        val b = maxOf(f.selectionStart, f.selectionEnd)
        return SelectionEnds(fieldLine(f, a), fieldLine(f, b))
    }

    /** The line of [f] at text offset [off], as an end of a selection. */
    private fun fieldLine(f: EditText, off: Int): RectF? {
        if (!f.isShown) return null
        val lay = f.layout ?: return null
        val line = lay.getLineForOffset(off)
        val x = lay.getPrimaryHorizontal(off) + f.totalPaddingLeft - f.scrollX
        val top = lay.getLineTop(line) + f.totalPaddingTop - f.scrollY.toFloat()
        val bottom = lay.getLineBottom(line) + f.totalPaddingTop - f.scrollY.toFloat()
        val seen = android.graphics.Rect()
        if (!f.getLocalVisibleRect(seen) || x < seen.left - 2 || x > seen.right + 2 || bottom <= seen.top || top >= seen.bottom) return null
        val o = rectOf(f)
        return RectF(o.left + x, o.top + top, o.left + x, o.top + bottom)
    }

    /** One end's cursor, px: its top and bottom, its width, and the radius of its grown red dot. */
    private class Half(val top: Float, val bottom: Float, val width: Float, val dot: Float)

    private fun halfFor(line: RectF): Half {
        val d = engine.dims
        val h = maxOf(line.height(), cursorMinDp * density)
        val u = h / (d.barBottom - d.barTop + d.triBarGap + d.triHeight)
        val width = maxOf(4f * d.barHalfWidth * ApparatusGeometry.CURSOR_SLIM * u, 2.5f * density)
        return Half(line.centerY() - h / 2f, line.centerY() + h / 2f, width, maxOf(width, HANDLE_DOT_DP * density))
    }

    /** The middle of an end's red dot: above the start's cursor, below the end's. */
    private fun dotCentre(line: RectF, start: Boolean): PointF {
        if (figured) return look.grip(spotOf(line), start, HANDLE_DOT_DP).first.let { PointF(it.x * density, it.y * density) }
        val s = halfFor(line)
        return PointF(line.left, if (start) s.top - s.dot else s.bottom + s.dot)
    }

    /** [a] moved [k] of the way to [b]. */
    private fun between(a: RectF, b: RectF, k: Float) = RectF(a.left + (b.left - a.left) * k, a.top + (b.top - a.top) * k,
        a.right + (b.right - a.right) * k, a.bottom + (b.bottom - a.bottom) * k)

    /**
     * A cursor at each end of the selection: upright at the start with its red dot
     * grown out of the top, upside down at the end with the dot below. The dots are whole circles,
     * and are what you drag. They leave from the cursor's place, turning and growing on the way,
     * and go back to it the same way when the selection clears.
     */
    private fun drawSplit(canvas: Canvas) {
        val ends = selectionNow()
        val now = SystemClock.uptimeMillis()
        val dt = if (splitDrawn == 0L) 16f else (now - splitDrawn).coerceIn(0L, 64L).toFloat()
        if (ends == null && apart <= 0f) { startAt = null; endAt = null; splitDrawn = 0L; return }
        splitDrawn = now
        apart = if (ends != null) minOf(1f, apart + dt / SPLIT_MS) else maxOf(0f, apart - dt / SPLIT_MS)
        var moving = apart > 0f && apart < 1f || ends == null
        // towards where the text's end is now: quickly, but never in one leap
        fun ease(shown: RectF?, to: RectF?): RectF? {
            if (ends == null) return shown
            if (to == null) return null
            if (shown == null) return RectF(to)
            if (kotlin.math.abs(shown.left - to.left) + kotlin.math.abs(shown.top - to.top) < 1f) return RectF(to)
            moving = true
            return between(shown, to, 1f - kotlin.math.exp(-dt / EASE_MS))
        }
        startAt = ease(startAt, ends?.start)
        endAt = ease(endAt, ends?.end)
        val home = caretNow()?.takeIf { engine.mode == Mode.CURSOR }
        val k = apart * apart * (3f - 2f * apart)
        for (start in listOf(true, false)) {
            val r = (if (start) startAt else endAt) ?: continue
            drawHalf(canvas, between(home ?: r, r, k), start, k)
        }
        if (moving) postInvalidateOnAnimation()
    }

    private fun drawHalf(canvas: Canvas, line: RectF, start: Boolean, k: Float) {
        val s = halfFor(line)
        val d = engine.dims
        val u = (s.bottom - s.top) / (d.barBottom - d.barTop + d.triBarGap + d.triHeight)
        val barLong = (d.barBottom - d.barTop) * u
        val tri = d.triHeight * u
        val x = line.left
        keyline.color = Ui.theme.page
        keyline.alpha = 0xff
        keyline.strokeWidth = KEYLINE_DP * 2f * density
        val save = canvas.save()
        // drawn upright; the end's turns over as it goes (the shape is the same either side of its middle)
        if (!start) canvas.rotate(180f * k, x, (s.top + s.bottom) / 2f)
        val w = s.width / 2f
        path.reset()
        path.moveTo(x - w, s.bottom - tri)
        path.lineTo(x + w, s.bottom - tri)
        path.lineTo(x, s.bottom)
        path.close()
        val radius = w + (s.dot - w) * k
        val cy = (s.top + w) + ((s.top - s.dot) - (s.top + w)) * k
        canvas.drawRect(x - w, s.top, x + w, s.top + barLong, keyline)
        canvas.drawPath(path, keyline)
        canvas.drawCircle(x, cy, radius, keyline)
        canvas.drawRect(x - w, s.top, x + w, s.top + barLong, body)
        canvas.drawPath(path, body)
        canvas.drawCircle(x, cy, radius, red)
        canvas.restoreToCount(save)
    }

    // ---------- the cursor as drawn when it is [figured] ----------
    //
    // The engine keeps a plain cursor the height of the text, in the line: it knows where the
    // cursor is, follows the finger and points into the text. What is seen is [figure]: under the
    // line in handwriting, a plumb line in typed text.

    private val figure = CursorFigure()
    private var look = CursorLook.PLUMB
    /** The page or field scrolled: the cursor goes along with its text instead of setting off after it. */
    private var figureAlong = false
    private var figureAt = 0L
    /** The apparatus as last drawn, to turn into the cursor from. */
    private var lastOut: (CursorFigure.Goal)? = null
    private var hollowOut = false
    /** Turning in (1) or out (-1), and how far through the engine was when it began. */
    private var turnDir = 0
    private var turnFrom = 0f
    private var lastT = 0f

    /** A line of text (px) as a place for the cursor (dp), no smaller than the smallest cursor. */
    private fun spotOf(line: RectF, tall: Float = 0f): CursorSpot {
        val text = line.height() / density
        val h = maxOf(text, cursorMinDp, 4f)
        // grown to the least height round the middle of the line; what hangs under the line stays where the line is
        val foot = line.bottom / density + (if (look == CursorLook.UNDER) 0f else (h - text) / 2f)
        return CursorSpot(Vec2(line.left / density, foot), h, maxOf(h, tall / density))
    }

    /** Where the engine has it: in the hand, or while its text isn't laid out yet. */
    private fun engineSpot(target: Boolean): CursorSpot =
        CursorSpot(engine.kin.tip(if (target) engine.targetPose() else engine.currentPose()), engine.textHeight)

    /** Tells the figure where to be, moves it on, and says whether the cursor is drawn by it now. */
    private fun moveFigure(): Boolean {
        val now = SystemClock.uptimeMillis()
        val ms = if (figureAt == 0L) 16f else (now - figureAt).coerceIn(0L, 64L).toFloat()
        val along = figureAlong || stretching
        figureAlong = false
        val ends = selectionNow()
        val cursor = engine.mode == Mode.CURSOR
        look = when {
            field != null -> CursorLook.PLUMB
            ends != null -> if (ends.typed) CursorLook.PLUMB else CursorLook.UNDER
            caretRect() != null -> if (caretTyped()) CursorLook.PLUMB else CursorLook.UNDER
            else -> look
        }
        engine.enterSeconds = look.motion.timing(CursorMove.IN).ms / 1000f
        engine.leaveSeconds = look.motion.timing(CursorMove.OUT).ms / 1000f
        val picked = ends?.let { e -> CursorFigure.selection(look, e.start?.let { spotOf(it) }, e.end?.let { spotOf(it) }, HANDLE_DOT_DP) }

        if (!cursor) {
            turnDir = 0; lastT = 0f
            hollowOut = engine.ringHollow
            val pose = engine.currentPose()
            lastOut = CursorFigure.apparatus(engine.kin, pose, look, engine.textHeight / 102f) { engine.barPolygon(it, pose) }
            // no cursor on the page, but text is selected: only the two ends, out of nothing and back
            if (picked != null) {
                if (figure.state != CursorFigure.State.SELECTION && figure.state != CursorFigure.State.GONE) { figure.clear(); figure.toward(CursorFigure.gone(picked)) }
                figure.toward(picked, along)
                leftFrom = picked
            } else if (figure.state == CursorFigure.State.SELECTION && ends == null) leftFrom?.let { figure.toward(CursorFigure.gone(it)) }
            else if (figure.state != CursorFigure.State.GONE || !figure.moving) figure.clear()
        } else {
            val dir = if (engine.cursorLeaving) -1 else if (engine.cursorT < 1f) 1 else 0
            if (dir != turnDir) { turnDir = dir; turnFrom = lastT }
            lastT = engine.cursorT
            val share = when (dir) {
                1 -> if (turnFrom < 1f) (engine.cursorT - turnFrom) / (1f - turnFrom) else 1f
                -1 -> if (turnFrom > 0f) (turnFrom - engine.cursorT) / turnFrom else 1f
                else -> 1f
            }
            if (figure.state == null || figure.state == CursorFigure.State.GONE) lastOut?.let { figure.beginAs(it.shapes, it.at, look) }
            val c = caretNow()
            val to = when {
                dir < 0 -> CursorFigure.apparatus(engine.kin, engine.outPose(), look, engine.textHeight / 102f)
                picked != null -> picked.also { leftFrom = it }
                engine.isHeld && movedFar -> CursorFigure.carried(look, engineSpot(target = false))
                stretching || c == null -> CursorFigure.resting(look, engineSpot(target = !stretching))
                else -> CursorFigure.resting(look, spotOf(c, if (field == null) caretTall() else 0f))
            }
            figure.toward(to, along || caretOffPage() || (engine.isHeld && movedFar), share)
        }
        figure.step(ms)
        figureAt = if (figure.moving) now else 0L
        if (figure.moving) { movedAt = now; postInvalidateOnAnimation() }
        return cursor || figure.state != null
    }
    private var leftFrom: CursorFigure.Goal? = null

    /** The cursor's shapes (dp), over a thin rim of the page's colour so it stands clear of the ink behind it. */
    private fun drawFigure(canvas: Canvas) {
        val s = figure.shown(blinkNow()) ?: return
        val bars = listOf(s.bar0, s.bar1).filter { it.w > 0.05f && it.h > 0.05f }.map { Shapes.barCorners(it) }
        val tris = listOf(s.tri0, s.tri1).filter { it.w > 0.05f && it.h > 0.05f }.map { Shapes.triangleCorners(it) }
        val dots = (if (s.dot0 == s.dot1) listOf(s.dot0) else listOf(s.dot0, s.dot1)).filter { it.w > 0.05f }
        keyline.color = Ui.theme.page
        keyline.alpha = if (engine.mode == Mode.CURSOR) (engine.cursorT * 255).toInt().coerceIn(0, 255) else 0xff
        keyline.strokeWidth = KEYLINE_DP * 2f
        for (p in bars) polygon(canvas, p, keyline)
        for (p in tris) polygon(canvas, p, keyline)
        for (d in dots) canvas.drawCircle(d.x, d.y, d.w, keyline)
        for (p in bars) polygon(canvas, p, body)
        for (p in tris) polygon(canvas, p, body)
        // a ring that was open (compass, on a wall) fills in as it turns into the cursor, and opens again on the way back
        val t = engine.cursorT / 0.4f
        val open = if (engine.mode == Mode.CURSOR && (if (turnDir < 0) engine.ringHollow else hollowOut)) (1f - t).coerceIn(0f, 1f) else 0f
        for (d in dots) {
            if (open <= 0f) canvas.drawCircle(d.x, d.y, d.w, red)
            else { val w = d.w * (1f - 0.7f * open); ring.strokeWidth = w; canvas.drawCircle(d.x, d.y, d.w - w / 2f, ring) }
        }
    }

    /** How far into its blink the resting cursor is, ms: still for a moment, then blinking, then still again once left alone for a long while (null). */
    private fun blinkNow(): Float? {
        if (!blink || engine.mode != Mode.CURSOR || !engine.cursorEntering || engine.cursorT < 1f || inHand) return null
        val idle = SystemClock.uptimeMillis() - movedAt - BLINK_AFTER_MS
        if (idle >= BLINKS * CursorMotion.BLINK_MS) return null
        if (idle < 0) { postInvalidateDelayed(-idle); return null }
        postInvalidateOnAnimation()
        return idle.toFloat()
    }

    /** Which end's red dot is under a press. */
    private fun halfAt(x: Float, y: Float): Boolean? {
        val ends = selectionNow() ?: return null
        fun distance(r: RectF?, start: Boolean): Float? {
            if (r == null) return null
            val c = dotCentre(r, start)
            return kotlin.math.hypot(x - c.x, y - c.y).takeIf { it <= HANDLE_REACH_DP * density }
        }
        val a = distance(ends.start, true)
        val b = distance(ends.end, false)
        return when {
            a != null && (b == null || a <= b) -> true
            b != null -> false
            else -> null
        }
    }

    /** A press beside the resting cursor rather than on it. */
    private fun besideCursor(x: Float, y: Float): Boolean {
        if (engine.mode != Mode.CURSOR || !engine.cursorEntering || engine.cursorT < 1f) return false
        if (figured) return (figure.shown()?.distanceTo(dp(x, y)) ?: 0f) > TAP_OFF_DP
        val (top, tip, mid) = cursorSpan()
        val reach = TAP_OFF_DP * density
        return kotlin.math.abs(x - mid) > reach || y < top - reach || y > tip + reach
    }

    private fun grabHalf(start: Boolean, x: Float, y: Float) {
        val ends = selectionNow() ?: return
        val r = (if (start) ends.start else ends.end) ?: return
        halfHeld = start
        // the point in the text follows the finger from the middle of the line, not from the knob
        halfGrab = PointF(r.left - x, r.centerY() - y)
        field?.let { f -> fieldAnchor = if (start) maxOf(f.selectionStart, f.selectionEnd) else minOf(f.selectionStart, f.selectionEnd) }
    }

    private fun dragHalf(start: Boolean, x: Float, y: Float, done: Boolean) {
        val at = PointF(x + halfGrab.x, y + halfGrab.y)
        val f = field
        if (f == null) onSelectionDrag?.invoke(start, at, done)
        else {
            val p = pointIn(f, at)
            val off = f.getOffsetForPosition(p.x, p.y)
            // never down to nothing: the halves would rejoin under the finger
            if (off >= 0 && off != fieldAnchor) f.setSelection(minOf(off, fieldAnchor), maxOf(off, fieldAnchor))
        }
        invalidate()
    }

    /** The page's cursor whose caret has scrolled off the page: not drawn, and not there to touch. */
    private fun caretOffPage(): Boolean {
        if (field != null || engine.mode != Mode.CURSOR || !engine.cursorEntering || engine.isHeld) return false
        val c = caretRect() ?: return false
        val page = pageRect() ?: return false
        return c.centerY() < page.top || c.centerY() > page.bottom
    }

    /** The cursor isn't there as a whole: it's in two halves round a selection, or off the page. */
    private fun cursorAway() = engine.mode == Mode.CURSOR && !engine.isHeld && (selectionNow() != null || apart > 0f || figured && figure.apart || caretOffPage())
    /** Text is selected, but neither end of it is in sight. */
    private fun selectionOffPage() = selectionNow()?.let { it.start == null && it.end == null } == true

    // ---------- the rest of what a system cursor does: blink, magnify, pointer ----------

    /** When the cursor last moved or was touched: it stays solid for a moment after. */
    private var movedAt = 0L

    /** Solid, then a soft blink, then solid again once left alone for a long while. */
    private fun blinkAlpha(): Float {
        if (!blink || engine.mode != Mode.CURSOR || !engine.cursorEntering || engine.cursorT < 1f || inHand) return 1f
        val idle = SystemClock.uptimeMillis() - movedAt - BLINK_AFTER_MS
        if (idle >= BLINK_FOR_MS) return 1f
        if (idle < 0) { postInvalidateDelayed(-idle); return 1f }
        // half a period dim, half solid, with a short fade between
        val t = idle % (2 * BLINK_MS)
        val into = t % BLINK_MS
        val k = (into / BLINK_FADE_MS).coerceAtMost(1f)
        if (into < BLINK_FADE_MS) postInvalidateOnAnimation() else postInvalidateDelayed(BLINK_MS - into)
        val dim = if (t < BLINK_MS) k else 1f - k
        return 1f - (1f - BLINK_LOW) * dim
    }

    /** The loupe while the cursor or a red dot is dragged: flat, no shadow. */
    private val lens by lazy {
        android.widget.Magnifier.Builder(this)
            .setSize((110 * density).toInt(), (52 * density).toInt())
            .setCornerRadius(6 * density)
            .setElevation(0f)
            .setInitialZoom(1.4f)
            .setDefaultSourceToMagnifierOffset(0, (-72 * density).toInt())
            .build()
    }
    private var lensUp = false

    private fun magnify(line: RectF?) {
        if (line == null) { unmagnify(); return }
        lens.show(line.left, line.centerY())
        lensUp = true
    }

    private fun unmagnify() { if (lensUp) { lens.dismiss(); lensUp = false } }

    private val pointers = HashMap<Pointing, android.view.PointerIcon>()
    private var pointersFor = 0

    private enum class Pointing { ARROW, TEXT, HAND, GRAB, GRABBING }

    /** A mouse (or, where Android shows one, a hovering pen) gets the apparatus's pointers, not the system's. */
    override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): android.view.PointerIcon {
        val x = event.getX(pointerIndex); val y = event.getY(pointerIndex)
        val onIt = engine.bounds != null && !cursorAway() && engine.hitTest(dp(x, y), InputDevice.MOUSE) != null
        return pointer(when {
            pointerId >= 0 -> Pointing.GRABBING
            halfAt(x, y) != null || onIt -> Pointing.GRAB
            else -> {
                val at = IntArray(2); getLocationInWindow(at)
                val v = viewAt(rootView, x + at[0], y + at[1])
                when {
                    v is EditText -> Pointing.TEXT
                    v != null && v.isClickable -> Pointing.HAND
                    pageRect()?.contains(x, y) == true -> Pointing.TEXT
                    else -> Pointing.ARROW
                }
            }
        })
    }

    /** The topmost field or clickable thing (not a container) at a window point. */
    private fun viewAt(v: View, x: Float, y: Float): View? {
        if (v === this || v.visibility != VISIBLE) return null
        val at = IntArray(2); v.getLocationInWindow(at)
        if (x < at[0] || y < at[1] || x > at[0] + v.width || y > at[1] + v.height) return null
        if (v is ViewGroup) {
            for (i in v.childCount - 1 downTo 0) viewAt(v.getChildAt(i), x, y)?.let { return it }
            return null
        }
        return v.takeIf { it is EditText || it.isClickable }
    }

    private fun pointer(kind: Pointing): android.view.PointerIcon {
        val dark = Ui.theme.text
        val rim = Ui.theme.page
        if (pointersFor != dark xor (rim * 31)) { pointers.clear(); pointersFor = dark xor (rim * 31) }
        return pointers.getOrPut(kind) {
            val n = (32 * density).toInt()
            val bitmap = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            c.scale(density, density)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HexColor.withAlpha(dark, 0xff) }
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.theme.signal }
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rim; style = Paint.Style.STROKE; strokeWidth = 2.5f }
            fun shape(p: Path) { c.drawPath(p, edge); c.drawPath(p, fill) }
            fun circle(x: Float, y: Float, r: Float) { c.drawCircle(x, y, r, edge); c.drawCircle(x, y, r, dot) }
            var hot = 16f to 16f
            when (kind) {
                // the cursor itself: bar, triangle, red dot on top
                Pointing.TEXT -> {
                    shape(Path().apply { addRect(14.5f, 6f, 17.5f, 20f, Path.Direction.CW) })
                    shape(Path().apply { moveTo(14.5f, 22f); lineTo(17.5f, 22f); lineTo(16f, 28f); close() })
                    circle(16f, 6f, 2.5f)
                }
                // the triangle as an arrow, its tip the point, the red dot behind it
                // a red circle with a triangle coming out of it up and to the left
                Pointing.ARROW, Pointing.HAND -> {
                    shape(Path().apply { moveTo(3f, 3f); lineTo(19f, 9f); lineTo(9f, 19f); close() })
                    circle(18f, 18f, 7f)
                    // over something that takes a press: a ring round the dot's middle
                    if (kind == Pointing.HAND) c.drawCircle(18f, 18f, 3f, Paint(edge).apply { strokeWidth = 1.5f })
                    hot = 3f to 3f
                }
                Pointing.GRAB -> {
                    c.drawCircle(16f, 16f, 8f, Paint(edge).apply { strokeWidth = 5f })
                    c.drawCircle(16f, 16f, 8f, Paint(dot).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f })
                }
                Pointing.GRABBING -> circle(16f, 16f, 7f)
            }
            android.view.PointerIcon.create(bitmap, hot.first * density, hot.second * density)
        }
    }

    // ---------- touch ----------

    private var pointerId = -1
    /** A finger (or the pen) has hold of the apparatus or the cursor right now: the page under it holds still. */
    val inHand: Boolean get() = pointerId >= 0 || stretching
    private var downAt = PointF()
    private var heldCursor = false
    private var nearMiss = false
    private var movedFar = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var heldPivot = false
    private val hold = Runnable {
        if (pointerId < 0 || movedFar || pinch != null) return@Runnable
        if (!heldCursor && !(heldPivot && onApparatusHold != null)) return@Runnable
        engine.cancelPointer()
        pointerId = -1
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        if (heldCursor) cursorHold(cursorMiddle())
        else {
            val p = engine.currentPose().pivot
            onApparatusHold?.invoke(PointF(p.x * density, p.y * density))
        }
        wake()
    }

    // ---------- two fingers on the calipers: the apparatus's size ----------

    private var pinch: ApparatusEngine.Resize? = null
    private var pinchIds = -1 to -1
    private var pinchFrom = 0f
    /** After a resize the remaining finger does nothing until it lifts. */
    private var pinchSpent = false

    private fun spread(e: MotionEvent): Float? {
        val a = e.findPointerIndex(pinchIds.first); val b = e.findPointerIndex(pinchIds.second)
        if (a < 0 || b < 0) return null
        return kotlin.math.hypot(e.getX(a) - e.getX(b), e.getY(a) - e.getY(b))
    }

    /** Small taps that aren't the red dot: the folded body or the reading. */
    private var tapping: (() -> Unit)? = null

    /**
     * Where the calipers' reading was last drawn (for a tap on it), or null: the middle of its
     * text (dp), the angle of the measuring line it lies along, its half width and half height (dp).
     */
    private class Readout(val at: Vec2, val angle: Float, val text: String, val halfW: Float, val halfH: Float)
    private var readout: Readout? = null

    /**
     * A press on the calipers' reading (this view's px). Only where no part of the apparatus is
     * under the press: the reading must never get in the way of handling it.
     */
    private fun onReadout(x: Float, y: Float): Boolean {
        val r = readout ?: return false
        val p = dp(x, y)
        // (the measuring line under it is a handle too, but the reading's own box wins over the line)
        if (engine.hitTest(p, InputDevice.TOUCH, lines = false) != null) return false
        val local = (p - r.at).rotate(-r.angle)
        val pad = 6f
        return kotlin.math.abs(local.x) <= r.halfW + pad && kotlin.math.abs(local.y) <= r.halfH + pad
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
        if (engine.mode != Mode.CURSOR || !engine.cursorEntering || engine.cursorT < 1f || (onCursorStretch == null && field == null)) return false
        // the one under the line is too small to have a foot of its own: it is only carried
        if (figured && look == CursorLook.UNDER) return false
        val (top, tip, mid) = cursorSpan()
        val h = tip - top
        if (h <= 0f) return false
        val reach = maxOf(12f * density, h * 0.25f)
        return kotlin.math.abs(x - mid) <= reach && y >= top + h * 0.6f && y <= tip + reach
    }

    /** How fast the finger holding the apparatus is moving, for a flick toward storage. */
    private var velocity: android.view.VelocityTracker? = null

    /** The holding finger's speed now, dp a second, or null. */
    private fun releaseVelocity(): Vec2? {
        val v = velocity ?: return null
        if (pointerId < 0) return null
        v.computeCurrentVelocity(1000)
        return Vec2(v.getXVelocity(pointerId) / density, v.getYVelocity(pointerId) / density)
    }

    /** Drawn over the apparatus, in dp: where experiments show themselves. Null: nothing. */
    var over: ((Canvas) -> Unit)? = null

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) velocity?.clear()
        (velocity ?: android.view.VelocityTracker.obtain().also { velocity = it }).addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (engine.bounds == null) refreshBounds()
                val device = deviceOf(e, 0) ?: return false
                halfAt(e.x, e.y)?.let { start ->
                    grabHalf(start, e.x, e.y)
                    pointerId = e.getPointerId(0)
                    downAt = PointF(e.x, e.y)
                    movedFar = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                if (cursorAway()) return false
                if (device == InputDevice.STYLUS && penIsPivots(PointF(e.x, e.y))) return false
                // only a tap on the cursor itself turns it back; a near miss is a tap in the text beside it
                nearMiss = besideCursor(e.x, e.y)
                // the red dot's tap is cursor mode, and only that: it needs somewhere to put the cursor
                engine.cursorEnabled = hostCursor() || fields().isNotEmpty()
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
                pinch = null; pinchSpent = false; tapping = null
                // a tap on the calipers' reading, or on the folded apparatus's body: the host's
                val readTap = onReadoutTap?.takeIf { device != InputDevice.STYLUS && onReadout(e.x, e.y) }
                val foldTap = onFoldedTap?.takeIf { device != InputDevice.STYLUS && engine.hitFolded(dp(e.x, e.y)) }
                (readTap ?: foldTap)?.let { act ->
                    tapping = act
                    pointerId = e.getPointerId(0)
                    downAt = PointF(e.x, e.y)
                    movedFar = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                // only presses on the apparatus itself; everything else is the page's
                if (!engine.pointerDown(dp(e.x, e.y), device)) return false
                pointerId = e.getPointerId(0)
                downAt = PointF(e.x, e.y)
                heldCursor = engine.mode == Mode.CURSOR
                // the red dot held still (but a pen on the carriage in C or D is drawing)
                heldPivot = !heldCursor && engine.dragTarget == dev.voidfemme.hone.core.apparatus.DragTarget.PIVOT &&
                    !(device == InputDevice.STYLUS && (engine.mode == Mode.C || engine.mode == Mode.D))
                movedFar = false
                parent?.requestDisallowInterceptTouchEvent(true)
                if (heldCursor || heldPivot) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
                wake()
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (halfHeld != null) return true
                // a second finger on the calipers (out on the page, free): squeeze or pull to resize the whole apparatus
                if (pointerId < 0 || stretching || heldCursor || tapping != null || pinch != null || pinchSpent) return pointerId >= 0
                val j = e.actionIndex
                // the red dot held still and the other hand on the triangle: a compass turn round the held dot
                // (the second touch must not be ignored: lifting the still finger would be a tap that folds it all up)
                val armDevice = deviceOf(e, j)
                if (armDevice != null && !movedFar && engine.spinFromHeldDot(dp(e.getX(j), e.getY(j)), armDevice)) {
                    removeCallbacks(hold)
                    heldPivot = false
                    movedFar = true
                    pointerId = e.getPointerId(j)
                    downAt = PointF(e.getX(j), e.getY(j))
                    wake()
                    return true
                }
                if (deviceOf(e, j) != InputDevice.TOUCH || deviceOf(e, e.findPointerIndex(pointerId).coerceAtLeast(0)) != InputDevice.TOUCH) return true
                if (engine.hitTest(dp(e.getX(j), e.getY(j)), InputDevice.TOUCH) == null) return true
                val r = engine.beginResize() ?: return true
                pinch = r
                pinchIds = pointerId to e.getPointerId(j)
                pinchFrom = spread(e) ?: 0f
                removeCallbacks(hold)
                movedFar = true
                wake()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val gone = e.getPointerId(e.actionIndex)
                halfHeld?.let {
                    if (gone == pointerId) { unmagnify(); dragHalf(it, e.getX(e.actionIndex), e.getY(e.actionIndex), true); halfHeld = null; pointerId = -1 }
                    return true
                }
                if (pinch != null && (gone == pinchIds.first || gone == pinchIds.second)) {
                    pinch = null
                    pinchSpent = true
                    engine.evaluateState()
                    wake()
                } else if (gone == pointerId && pinch == null) {
                    // the finger that held the apparatus lifted while another stays: let go
                    // (a turning arm lifting ends its turn as a release, so the line its tip drew is kept)
                    removeCallbacks(hold)
                    if (engine.dragTarget == dev.voidfemme.hone.core.apparatus.DragTarget.TRIANGLE) engine.pointerUp() else engine.cancelPointer()
                    pointerId = -1
                    wake()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                pinch?.let { r ->
                    val d = spread(e)
                    if (d != null && pinchFrom > 0f) engine.resizeTo(r, d / pinchFrom)
                    wake()
                    return true
                }
                if (pinchSpent) return true
                val i = e.findPointerIndex(pointerId)
                if (i < 0) return pointerId >= 0
                halfHeld?.let { start ->
                    if (!movedFar && kotlin.math.hypot(e.getX(i) - downAt.x, e.getY(i) - downAt.y) > slop) movedFar = true
                    if (movedFar) {
                        dragHalf(start, e.getX(i), e.getY(i), false)
                        // the end under the finger (the two swap when they cross)
                        val ends = selectionNow()
                        val px = e.getX(i) + halfGrab.x; val py = e.getY(i) + halfGrab.y
                        magnify(listOfNotNull(ends?.start, ends?.end).minByOrNull { kotlin.math.hypot(it.left - px, it.centerY() - py) })
                    }
                    return true
                }
                tapping?.let {
                    if (kotlin.math.hypot(e.getX(i) - downAt.x, e.getY(i) - downAt.y) > slop) movedFar = true
                    return true
                }
                if (stretching) {
                    if (!stretchMoved && kotlin.math.abs(e.getY(i) - stretchDownY) > slop) stretchMoved = true
                    if (stretchMoved) {
                        stretchHeight = maxOf(8f * density, stretchStart + (e.getY(i) - stretchDownY))
                        cursorStretch(stretchHeight / stretchStart, false)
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
                if (heldCursor && movedFar) {
                    cursorDragged(cursorMiddle(target = true), false)
                    magnify(caretNow())
                }
                wake()
                return true
            }
            MotionEvent.ACTION_UP -> {
                unmagnify()
                movedAt = SystemClock.uptimeMillis()
                halfHeld?.let {
                    if (movedFar) dragHalf(it, e.x, e.y, true)
                    halfHeld = null
                    pointerId = -1
                    return true
                }
                if (pinch != null || pinchSpent) {
                    pinch = null; pinchSpent = false; pointerId = -1
                    engine.evaluateState()
                    wake()
                    return true
                }
                tapping?.let { act ->
                    tapping = null
                    pointerId = -1
                    if (!movedFar) act()
                    wake()
                    return true
                }
                if (pointerId < 0) return true
                if (stretching) {
                    stretching = false
                    pointerId = -1
                    if (stretchMoved) cursorStretch(stretchHeight / stretchStart, true)
                    else if (nearMiss) cursorDragged(downAt, true)
                    else {
                        // not drawn out: a tap on the cursor, as anywhere else on it (back to the apparatus)
                        val at = dp(downAt.x, downAt.y)
                        if (engine.pointerDown(at, deviceOf(e, 0) ?: InputDevice.TOUCH)) {
                            engine.pointerUp()
                            if (engine.cursorLeaving) cursorOff()
                        }
                    }
                    wake()
                    return true
                }
                removeCallbacks(hold)
                if (heldCursor && nearMiss && !movedFar) {
                    engine.cancelPointer()
                    cursorDragged(downAt, true)
                    wake()
                    return true
                }
                val wasCursor = engine.cursorEntering
                val wasMode = engine.mode
                // a flick toward storage sends it home (from the page, or as the cursor)
                val flung = releaseVelocity()
                pointerId = -1
                if (engine.pointerUp(flung)) {
                    if (wasMode == Mode.CURSOR) cursorHome()
                    wake()
                    return true
                }
                when {
                    // a tap on the red dot: into cursor mode
                    wasMode != Mode.CURSOR && engine.mode == Mode.CURSOR -> cursorOn(cursorMiddle(target = true))
                    // a tap on the cursor: back to the apparatus
                    wasCursor && engine.cursorLeaving -> cursorOff()
                    // the cursor carried home to storage
                    heldCursor && engine.bounds?.storageContains(engine.pivot.target, ApparatusConfig.STORAGE_HYSTERESIS) == true -> {
                        engine.goHome()
                        cursorHome()
                    }
                    heldCursor && movedFar -> cursorDragged(cursorMiddle(target = true), true)
                }
                wake()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                unmagnify()
                removeCallbacks(hold)
                halfHeld?.let { dragHalf(it, e.x, e.y, true); halfHeld = null; pointerId = -1; return true }
                pinch = null; pinchSpent = false; tapping = null
                if (stretching) { stretching = false; if (stretchMoved) cursorStretch(stretchHeight / stretchStart, true) }
                if (pointerId >= 0) engine.cancelPointer()
                pointerId = -1
                wake()
                return true
            }
        }
        return pointerId >= 0
    }

    /**
     * Opens the calipers to [px] (this view's px) between the bars' outer faces; from storage or
     * parked it first comes out to the middle of the page. Returns the width it will reach, px.
     */
    fun setCaliperWidth(px: Float): Float {
        if (engine.bounds == null) refreshBounds()
        val got = engine.setTipGap(px / density) * density
        wake()
        return got
    }

    /** The calipers' width now, px (tip to tip), or null while they can't be read. */
    fun caliperWidth(): Float? = if (engine.measuring) engine.tipGap(engine.targetPose()) * density else null

    /**
     * Just under the calipers' red tips: from one tip point to the other (what the calipers
     * read), at the tips' points, px (bottom = top), or null while they can't be read.
     */
    fun underLegs(): RectF? {
        if (!engine.measuring) return null
        val pose = engine.targetPose()
        // from tip point to tip point, just under the tips
        val tips = (0..1).map { i -> engine.measuringTip(i, pose, out = 1f)[2] }
        val left = tips.minOf { it.x } * density
        val right = tips.maxOf { it.x } * density
        val top = tips.maxOf { it.y } * density
        return RectF(left, top, right, top)
    }

    /** Puts the apparatus away into storage (from any state). */
    fun foldAway() { engine.goHome(); field?.let { letGo(it) }; wake() }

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
        // the pivot is the theme's signal red (the one red)
        red.color = t.signal
        ring.color = t.signal

        // while the cursor is carried: a thin mark where it will land
        if (engine.mode == Mode.CURSOR && engine.isHeld && movedFar) caretNow()?.let { c ->
            landing.color = HexColor.withAlpha(t.accent, 0x70)
            canvas.drawRect(c.left - density, c.top, c.left + density, c.bottom, landing)
        }

        val save = canvas.save()
        canvas.scale(density, density)
        drawInk(canvas)
        val labels = ArrayList<Pair<Vec2, String>>()
        drawTechnicalLines(canvas, labels)
        drawCaliperGuides(canvas)
        val guideXh = if (engine.measuring) sizeGuide()?.takeIf { it > 0f }?.let { it / density } else null
        if (guideXh != null) drawGuides(canvas, guideXh, under = true)
        val shownReading = drawJaws(canvas)
        if (figured) {
            val drawn = moveFigure()
            if (engine.mode != Mode.CURSOR) drawApparatus(canvas)
            if (drawn && !caretOffPage() && !selectionOffPage()) drawFigure(canvas)
        } else if (!cursorAway()) {
            val alpha = blinkAlpha()
            // (only the cursor's own patch of the screen is faded)
            val at = engine.currentPose().pivot
            val h = engine.textHeight + 8f
            val layer = if (alpha < 1f) canvas.saveLayerAlpha(at.x - h, at.y - h, at.x + h, at.y + 2f * h, (alpha * 255).toInt()) else -1
            drawApparatus(canvas)
            if (layer >= 0) canvas.restoreToCount(layer)
        }
        if (guideXh != null) drawGuides(canvas, guideXh, under = false)
        over?.invoke(canvas)
        canvas.restoreToCount(save)
        for ((p, s) in labels) canvas.drawText(s, p.x * density, p.y * density, label)
        shownReading?.let { r ->
            // along the measuring line, upright, centred on its spot
            reading.color = HexColor.withAlpha(t.text, 0xff)
            val keep = canvas.save()
            canvas.translate(r.at.x * density, r.at.y * density)
            canvas.rotate(radiansToDegrees(r.angle))
            val fm = reading.fontMetrics
            canvas.drawText(r.text, 0f, -(fm.ascent + fm.descent) / 2f, reading)
            canvas.restoreToCount(keep)
        }
        if (!figured) drawSplit(canvas)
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
     * and the host's reading of the gap. Returns where to write the reading.
     */
    private fun drawJaws(canvas: Canvas): Readout? {
        readout = null
        val read = measure ?: return null
        if (engine.techFade < 0.5f) return null
        val pose = engine.currentPose()
        val j = engine.jaws(pose) ?: return null
        // the red tips, centred under the legs (the legs read tip to tip), or the inner faces
        val a = if (outerJaws) engine.tipPoint(0, pose) else (j.first.first + j.first.second) * 0.5f
        val b = if (outerJaws) engine.tipPoint(1, pose) else (j.second.first + j.second.second) * 0.5f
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
        reading.typeface = Ui.sans
        return placeReading(pose, text).also { readout = it }
    }

    /**
     * Where the calipers' reading goes: on the measuring line, never round the red
     * ring or the triangle, where it got in the way of handling the apparatus. It lies along the
     * line, upright, just to the side of it away from the triangle, in the open stretch between
     * the ring and a bar's inner face (the longer one). Null, and not shown, while the bars are
     * too close for it to fit there.
     */
    private fun placeReading(pose: dev.voidfemme.hone.core.apparatus.Pose, text: String): Readout? {
        val halfW = reading.measureText(text) / 2f / density
        val fm = reading.fontMetrics
        val halfH = (fm.descent - fm.ascent) / 2f / density
        val spot = engine.readingSpot(pose, halfW, halfH) ?: return null
        return Readout(spot.at, spot.angle, text, halfW, halfH)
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
        // as the cursor: a thin rim of the page's colour, so it stands clear of the ink behind it
        if (engine.cursorT > 0f) {
            keyline.color = Ui.theme.page
            keyline.alpha = (engine.cursorT * 255).toInt().coerceIn(0, 255)
            keyline.strokeWidth = KEYLINE_DP * 2f
            for (i in 0..1) polygon(canvas, engine.barPolygon(i, pose), keyline)
            polygon(canvas, kin.triangleVertices(pose), keyline)
            canvas.drawCircle(pose.pivot.x, pose.pivot.y, kin.pivotRadius(pose), keyline)
        }
        for (i in 0..1) polygon(canvas, engine.barPolygon(i, pose), body)
        drawOuterFaces(canvas, pose)
        polygon(canvas, kin.triangleVertices(pose), body)
        // hinge markers where a bar meets the page's edge
        for (bar in engine.bars) if (bar.anchored) canvas.drawCircle(bar.hinge.x, bar.hinge.y, 2.5f, red)
        // red pivot: solid when free, a hollow carriage when it rides a hinge or carries a pen,
        // a ring in compass mode (the triangle out) so the lines under it show through
        val r = kin.pivotRadius(pose)
        if (engine.ringHollow) {
            val compass = engine.compass
            val w = r * (if (compass) 0.22f else 0.3f)
            ring.strokeWidth = w
            canvas.drawCircle(pose.pivot.x, pose.pivot.y, r - w / 2f, ring)
            val snap = engine.snapped
            if (snap != null) {
                // settled on a line: the centre mark is solid; on a crossing, a fine cross too
                canvas.drawCircle(pose.pivot.x, pose.pivot.y, 1.4f, red)
                if (snap.kind == LineSnapper.SnapKind.CROSSING) {
                    ring.strokeWidth = 0.6f
                    val c = r - w
                    canvas.drawLine(pose.pivot.x - c, pose.pivot.y, pose.pivot.x + c, pose.pivot.y, ring)
                    canvas.drawLine(pose.pivot.x, pose.pivot.y - c, pose.pivot.x, pose.pivot.y + c, ring)
                }
            } else {
                red.alpha = 0x99
                canvas.drawCircle(pose.pivot.x, pose.pivot.y, 1.2f, red)
                red.alpha = 0xff
            }
        } else {
            canvas.drawCircle(pose.pivot.x, pose.pivot.y, r, red)
        }
    }

    /**
     * A red equilateral tip slides down out of each leg's foot once the calipers
     * count as open, its point straight under the outer face: what the calipers measure to.
     * Only the part past the foot is drawn, so it comes out of the leg rather than over it. It
     * goes with the other technical lines as the apparatus turns into the cursor. Flat: no glow,
     * no shadow.
     */
    private fun drawOuterFaces(canvas: Canvas, pose: dev.voidfemme.hone.core.apparatus.Pose) {
        val out = engine.tipMarks.value.coerceIn(0f, 1f)
        if (out < 0.01f) return
        val fade = engine.techFade
        if (fade < 0.01f) return
        edge.style = Paint.Style.FILL
        edge.color = Ui.theme.signal
        edge.alpha = (fade * 255).toInt().coerceIn(0, 255)
        for (i in 0..1) {
            val (foot, down) = engine.tipClip(i, pose)
            val across = down.perpendicular() * 1000f
            val far = down * 1000f
            val keep = canvas.save()
            path.reset()
            path.moveTo((foot + across).x, (foot + across).y)
            path.lineTo((foot - across).x, (foot - across).y)
            path.lineTo((foot - across + far).x, (foot - across + far).y)
            path.lineTo((foot + across + far).x, (foot + across + far).y)
            path.close()
            canvas.clipPath(path)
            polygon(canvas, engine.measuringTip(i, pose, out), edge)
            canvas.restoreToCount(keep)
        }
    }

    /**
     * While the calipers are out, a selected curve shows where to measure it: a
     * cross on its centre, a short edge where the legs would touch it at its widest (these turn
     * with the calipers), and a dashed line along its longest way across. A tip that has settled
     * on one, or on a line, gets a dot, with a hairline to the point it measures to.
     */
    private fun drawCaliperGuides(canvas: Canvas) {
        val fade = engine.techFade
        if (fade < 0.01f) return
        val pose = engine.currentPose()
        val axis = Vec2.fromAngle(pose.angle)
        val down = axis.perpendicular()
        hair.color = Ui.theme.signal
        hair.strokeWidth = 1f
        fun mark(p: Vec2, dir: Vec2, half: Float) {
            val a = p - dir * half; val b = p + dir * half
            canvas.drawLine(a.x, a.y, b.x, b.y, hair)
        }
        for (m in engine.caliperGuides(pose)) {
            hair.alpha = (0xd0 * fade).toInt()
            m.centre?.let { c -> mark(c, axis, 6f); mark(c, down, 6f) }
            for (p in listOf(m.along.first, m.along.second)) mark(p, down, 24f)
            hair.alpha = (0x90 * fade).toInt()
            for (p in listOf(m.across.first, m.across.second)) mark(p, axis, 16f)
            m.longest?.let { (a, b) ->
                hair.pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
                canvas.drawLine(a.x, a.y, b.x, b.y, hair)
                hair.pathEffect = null
            }
        }
        hair.alpha = (0xd0 * fade).toInt()
        for (i in 0..1) engine.tipSnap(i)?.let { s ->
            if (s.guide && s.on.distanceTo(s.tip) > 1f) canvas.drawLine(s.tip.x, s.tip.y, s.on.x, s.on.y, hair)
            canvas.drawCircle(s.on.x, s.on.y, 2.5f, red)
        }
    }

    /** A red point on each place the thin line, or the compass's circle, goes exactly through. */
    private fun drawThroughPoints(canvas: Canvas) {
        if (engine.techFade < 0.99f) return
        for (p in engine.throughPoints()) canvas.drawCircle(p.x, p.y, 2.5f, red)
    }

    private fun drawTechnicalLines(canvas: Canvas, labels: MutableList<Pair<Vec2, String>>) {
        drawThroughPoints(canvas)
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
            // (not while the calipers' own reading is up: one measure, not two in different units)
            if (shown != Mode.B && !(engine.measuring && measure != null && outerJaws)) {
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
        val strokes = engine.ink.strokes + engine.tipInk.strokes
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
        /** A caret move longer than this (dp) is an eased glide. */
        private const val GLIDE_FROM_DP = 24f
        private const val BLINK_AFTER_MS = 600L
        /** Whole blinks before it rests, about 20 s. */
        private const val BLINKS = 19
        /** How near the drawn cursor the pen takes hold of it, dp: a finger is broad, a pen is writing beside it. */
        private const val CURSOR_PEN_REACH_DP = 5f
        private const val BLINK_FOR_MS = 20_000L
        private const val BLINK_MS = 530L
        private const val BLINK_FADE_MS = 120f
        private const val BLINK_LOW = 0.2f
        private const val RELEASE_MS = 250L
        /** How far outside the cursor, dp, a tap still counts as a tap on it. */
        private const val TAP_OFF_DP = 5f
        /** The grown red dot of a selection's end, its least radius and how near a press must be, dp. */
        private const val HANDLE_DOT_DP = 9f
        private const val HANDLE_REACH_DP = 24f
        /** How long the cursor takes to come apart or rejoin, and how quickly an end eases after its text. */
        private const val SPLIT_MS = 220f
        private const val EASE_MS = 45f
        /** The width of the rim round the cursor, dp. */
        private const val KEYLINE_DP = 1.25f

        private val leftAlone = java.util.WeakHashMap<View, Boolean>()

        /**
         * [v] keeps no cursor of its own and never takes the apparatus: a field
         * whose words land at the page's caret, where the apparatus already is.
         */
        fun leaveAlone(v: EditText) {
            leftAlone[v] = true
            v.isCursorVisible = false
        }

        /**
         * [v] keeps its own caret and never takes the apparatus: the calipers' width field, which
         * is typed in while the apparatus stays out as the calipers it's measuring for.
         */
        fun keepOwnCursor(v: EditText) { leftAlone[v] = true; ownCursor[v] = true }
        private val ownCursor = java.util.WeakHashMap<View, Boolean>()

        /** The pivot's red. */
        const val PIVOT_RED = 0xFFB8382A.toInt()

        /** The size the stored apparatus is made for (the storage square), dp: 14% of the screen's short side, 72 to 104 dp (the apparatus's own rule). */
        fun storedSizeDp(context: Context): Float {
            val m = context.resources.displayMetrics
            val shortDp = minOf(m.widthPixels, m.heightPixels) / m.density
            return (shortDp * 0.14f).coerceIn(72f, 104f)
        }
    }
}
