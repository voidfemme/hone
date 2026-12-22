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
import dev.voidfemme.hone.core.apparatus.Shapes
import dev.voidfemme.hone.core.apparatus.InputDevice
import dev.voidfemme.hone.core.apparatus.LineSnapper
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
    /** How tall the cursor's line is there, px: more than the text beside a drawing, or 0 for just the text. */
    var caretTall: () -> Float = { 0f }
    /** Whether the caret is in typed text (else handwriting): each has its own cursor. */
    var caretTyped: () -> Boolean = { true }

    /** The two ends of the page's selected text, or null when no text is selected there. */
    var pageSelection: () -> SelectionEnds? = { null }
    /** One half of the split cursor is being dragged ([start]: the dot's half): [at] is the point in the text it stands for. */
    var onSelectionDrag: ((start: Boolean, at: PointF, done: Boolean) -> Unit)? = null
    /** The cursor is never drawn shorter than this, dp, however small the text is (hone.conf cursor-min-height). */
    var cursorMinDp = 0f
        set(v) { field = v; wake() }

    /** The resting cursor blinks, as a text caret does (hone.conf cursor-blink). */
    var blink = true
        set(v) { field = v; wake() }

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
    /** Every frame it moves: the chained pivots read its rail ([ApparatusEngine.chainRail]) to follow it. */
    var onFrame: (() -> Unit)? = null
    /** Something to hear and feel: a leg on or off the page's edge, out of the tray and back, the cursor. */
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

    // ---------- voidfemme's notes, 12/20: the red dot's menu, typed width, two-finger resize ----------

    /** The red dot held still (not the cursor): the apparatus's menu, at [at] (this view's px). */
    var onApparatusHold: ((at: PointF) -> Unit)? = null
    /** A tap on the folded apparatus's body (not its red dot), in the tray or parked on the page: type a width. */
    var onFoldedTap: (() -> Unit)? = null
    /** A tap on the calipers' reading: type a width. */
    var onReadoutTap: (() -> Unit)? = null
    /**
     * The calipers read from one bar's outer face to the other's (the document page), rather than
     * between their inner faces (the graphs on Samples and Ink analysis).
     */
    var outerJaws = false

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
        // the page or the bars can change size without this view moving (the keyboard, a panel)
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
        engine.cursorTouch = { p, device ->
            val reach = if (device == InputDevice.TOUCH) ApparatusConfig.CURSOR_HIT_SLOP else CURSOR_PEN_REACH_DP
            (figure.shown()?.distanceTo(p) ?: Float.MAX_VALUE) <= reach
        }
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
    fun pageScrolled() { snapToCaret = true; figureAlong = true; wake() }

    /**
     * The host is switching documents with the cursor out: the caret's going away doesn't send it
     * home; it waits where it is until the host puts the caret in the new document (voidfemme, 12/20).
     */
    var holdCursor = false

    /** Where the page's cursor is (the middle of its bar, px), or null when it isn't the page's cursor. */
    fun pageCursorAt(): PointF? =
        if (field == null && engine.mode == Mode.CURSOR && engine.cursorEntering) cursorMiddle(target = true) else null

    /** The host's caret came or went (Back, Remove cursor, a tap in the text…). */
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
            // coming out of the tray it travels while it folds; as the cursor it is quicker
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
    // Any text field in this window (a settings file opened as a page, find, search, rename,
    // tags, details, links…) gets the apparatus as its cursor: when the field takes focus the
    // apparatus leaves the tray (or crosses from the page's caret) and folds down at the field's
    // caret, the field's own caret and its teardrop handle are hidden, and the cursor follows
    // typing, taps and scrolling. Carry the cursor to move the caret, hold it for cut, copy and
    // paste, draw its foot to size the text, tap it or carry it home to put it away. Fields in a
    // separate window (system dialogs) can't be reached from here and keep their own caret.

    /**
     * Whether the host has text of its own to put the cursor in (the document's page). When it
     * hasn't (Samples, the sample library, or the page while a settings file covers it), the red
     * dot's tap goes into the nearest text field, and does nothing if there's none.
     */
    var hostCursor: () -> Boolean = { true }
    /** A field's text was sized by drawing the cursor's foot: [px] is its new text size. */
    var onFieldTextSize: ((field: EditText, px: Float) -> Unit)? = null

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
            // a focused field taken away (its sheet closed) doesn't always say so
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
        // and its floating bar gives way to our keys
        keptModes = f.customSelectionActionModeCallback to f.customInsertionActionModeCallback
        f.customSelectionActionModeCallback = noBar
        f.customInsertionActionModeCallback = noBubble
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
        keptModes?.let { (s, i) -> f.customSelectionActionModeCallback = s; f.customInsertionActionModeCallback = i }
        keptModes = null
        keysAt = -1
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
        // (only a field you can see: a sheet that closes can hand the focus on to a field out of sight)
        val f = (now as? EditText)?.takeIf { !leftAlone.containsKey(it) && it.isAttachedToWindow && it.isShown }
        // focus dropped for a moment (a sheet rebuilding, a button taking it) is not the field being done with:
        // wait before giving the cursor back, so the apparatus doesn't unfold and fold again (voidfemme, 12/21)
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
            // where it came from, exactly (voidfemme, 12/21): the tray, parked, out in a pose, or the page's cursor.
            // That's where it goes back to when the field lets it go. (Swinging back already, it is still going there.)
            if (had == null) lentFrom = engine.place()
            // its own caret (and the teardrop handle that goes with it) stays hidden: the apparatus is the caret
            f.isCursorVisible = false
            watch(f)
            lastField = RectF(); lastScroll = 0L
            snapToCaret = false
            engine.enterCursorMode()      // out of the tray, or across from wherever the cursor was
        } else if (!puttingAway) {
            // back to the page's caret if it has one; otherwise back exactly where it was before the field
            // took it (voidfemme, 12/21): into the tray, to the same parked spot, or swinging back out to the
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
        // a tap on a field's cursor: it goes back where it came from, as when the field closes (voidfemme, 12/21)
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
        if (f == null) onCursorHold?.invoke(at) else openKeys(f)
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

    // ---------- cut, copy, paste: our own keys, not Android's floating bar ----------

    /** Where the caret was when the keys were asked for (a hold on the cursor or in the field), or -1. */
    private var keysAt = -1
    private class Key(val id: Int, val label: String, val box: RectF)
    private var keys: List<Key> = emptyList()
    private var keysShown = 0f
    private var keysDrawn = 0L
    private var keyHeld: Int? = null
    private val keyText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val keyFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var keptModes: Pair<android.view.ActionMode.Callback?, android.view.ActionMode.Callback?>? = null

    /** Android's own bar over a selection, emptied: the selecting goes on, nothing is shown. */
    private val noBar = object : android.view.ActionMode.Callback {
        override fun onCreateActionMode(m: android.view.ActionMode, menu: android.view.Menu) = true
        override fun onPrepareActionMode(m: android.view.ActionMode, menu: android.view.Menu): Boolean { menu.clear(); return true }
        override fun onActionItemClicked(m: android.view.ActionMode, item: android.view.MenuItem) = false
        override fun onDestroyActionMode(m: android.view.ActionMode) {}
    }
    /** Android wanting its Paste bubble at a bare caret: ours comes up instead. */
    private val noBubble = object : android.view.ActionMode.Callback {
        override fun onCreateActionMode(m: android.view.ActionMode, menu: android.view.Menu): Boolean {
            field?.let { openKeys(it) }
            return false
        }
        override fun onPrepareActionMode(m: android.view.ActionMode, menu: android.view.Menu) = false
        override fun onActionItemClicked(m: android.view.ActionMode, item: android.view.MenuItem) = false
        override fun onDestroyActionMode(m: android.view.ActionMode) {}
    }

    private fun openKeys(f: EditText) { keysAt = f.selectionEnd; invalidate() }

    /** The keys that make sense now, or none. */
    private fun keysWanted(): List<Pair<Int, String>> {
        val f = field ?: return emptyList()
        if (halfHeld != null || (pointerId >= 0 && keyHeld == null)) return emptyList()
        if (!f.hasSelection() && keysAt != f.selectionEnd) return emptyList()
        val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.hasPrimaryClip() == true
        return buildList {
            if (f.hasSelection()) { add(android.R.id.cut to "cut"); add(android.R.id.copy to "copy") }
            if (clip) add(android.R.id.paste to "paste")
            if (!f.hasSelection() && f.length() > 0) add(KEY_WORD to "word")
            if (f.length() > 0) add(android.R.id.selectAll to "all")
        }
    }

    /** Above the text they act on (clear of the red dot), or below it where there's no room above. */
    private fun layKeys(f: EditText, wanted: List<Pair<Int, String>>): List<Key> {
        val ends = selectionNow()
        val first = ends?.start ?: ends?.end ?: fieldCaret(f) ?: return emptyList()
        val last = ends?.end ?: first
        val dot = HANDLE_DOT_DP * 2f * density
        val h = 40f * density
        keyText.textSize = Ui.sp(context, 14f)
        keyText.typeface = Ui.sans
        val widths = wanted.map { maxOf(keyText.measureText(it.second) + 24f * density, 48f * density) }
        val total = widths.sum()
        val edge = 8f * density
        var x = ((first.left + last.left) / 2f - total / 2f).coerceIn(edge, maxOf(edge, width - total - edge))
        var top = first.top - dot - h - 8f * density
        if (top < edge) top = last.bottom + dot + 8f * density
        return wanted.mapIndexed { i, (id, label) -> Key(id, label, RectF(x, top, x + widths[i], top + h)).also { x += widths[i] } }
    }

    private fun drawKeys(canvas: Canvas) {
        val wanted = keysWanted()
        val f = field
        if (f != null && wanted.isNotEmpty()) keys = layKeys(f, wanted)
        val on = wanted.isNotEmpty() && keys.isNotEmpty()
        if (!on && keysShown <= 0f) { keys = emptyList(); keysDrawn = 0L; return }
        val now = SystemClock.uptimeMillis()
        val dt = if (keysDrawn == 0L) 16f else (now - keysDrawn).coerceIn(0L, 64L).toFloat()
        keysDrawn = now
        keysShown = if (on) minOf(1f, keysShown + dt / KEYS_MS) else maxOf(0f, keysShown - dt / KEYS_MS)
        if (keysShown > 0f && keysShown < 1f || !on) postInvalidateOnAnimation()
        if (keys.isEmpty() || keysShown <= 0f) return
        val box = RectF(keys.first().box.left, keys.first().box.top, keys.last().box.right, keys.last().box.bottom)
        val rise = (1f - keysShown) * 6f * density
        val save = canvas.saveLayerAlpha(box.left - 4 * density, box.top - 4 * density, box.right + 4 * density, box.bottom + rise + 4 * density, (keysShown * 255).toInt())
        canvas.translate(0f, rise)
        val t = Ui.theme
        keyFill.style = Paint.Style.FILL
        keyFill.color = t.page
        canvas.drawRect(box, keyFill)
        keyText.color = HexColor.withAlpha(t.text, 0xff)
        val fm = keyText.fontMetrics
        for (k in keys) {
            if (k.id == keyHeld) { keyFill.color = HexColor.withAlpha(t.text, 0x22); canvas.drawRect(k.box, keyFill) }
            canvas.drawText(k.label, k.box.centerX(), k.box.centerY() - (fm.ascent + fm.descent) / 2f, keyText)
        }
        // flat, ruled: a hard edge and hairlines between the keys
        keyFill.style = Paint.Style.STROKE
        keyFill.color = HexColor.withAlpha(t.text, 0xff)
        keyFill.strokeWidth = 1.5f * density
        canvas.drawRect(box, keyFill)
        keyFill.strokeWidth = 0.75f * density
        for (k in keys.drop(1)) canvas.drawLine(k.box.left, k.box.top, k.box.left, k.box.bottom, keyFill)
        canvas.restoreToCount(save)
    }

    private fun keyAt(x: Float, y: Float): Int? = if (keysWanted().isEmpty()) null else keys.firstOrNull { it.box.contains(x, y) }?.id

    private fun press(id: Int) {
        val f = field ?: return
        keysAt = -1
        if (id == KEY_WORD) selectWord(f) else f.onTextContextMenuItem(id)
        invalidate()
    }

    /** Selects the word the cursor is in or beside. */
    private fun selectWord(f: EditText) {
        val t = f.text ?: return
        val at = f.selectionEnd.coerceIn(0, t.length)
        fun inWord(i: Int) = i in t.indices && (t[i].isLetterOrDigit() || t[i] == '_' || t[i] == '\'')
        var a = at; var b = at
        while (inWord(a - 1)) a--
        while (inWord(b)) b++
        if (a < b) f.setSelection(a, b)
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

    private fun selectionNow(): SelectionEnds? {
        val f = field ?: return if (hostCursor()) pageSelection() else null
        if (!f.hasSelection()) return null
        val a = minOf(f.selectionStart, f.selectionEnd)
        val b = maxOf(f.selectionStart, f.selectionEnd)
        return SelectionEnds(fieldLine(f, a), fieldLine(f, b), typed = true)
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

    /** The middle of an end's red dot, the one you drag. */
    private fun dotCentre(line: RectF, start: Boolean): PointF {
        val (at, _) = look.grip(spotOf(line), start, HANDLE_DOT_DP)
        return PointF(at.x * density, at.y * density)
    }

    // ---------- the cursor as drawn (voidfemme's picks from the cursor studies, 12/22) ----------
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
        return (figure.shown()?.distanceTo(dp(x, y)) ?: 0f) > TAP_OFF_DP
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

    /** Text is selected, but neither end of it is in sight. */
    private fun selectionOffPage() = selectionNow()?.let { it.start == null && it.end == null } == true

    /** The cursor isn't there as a whole: it's in two halves round a selection, or off the page. */
    private fun cursorAway() = engine.mode == Mode.CURSOR && !engine.isHeld && (selectionNow() != null || figure.apart || caretOffPage())

    // ---------- the rest of what a system cursor does: blink, magnify, pointer ----------

    /** When the cursor last moved or was touched: it stays solid for a moment after. */
    private var movedAt = 0L

    /** How far into its blink the resting cursor is, ms: still for a moment, then blinking, then still again once left alone for a long while (null). */
    private fun blinkNow(): Float? {
        if (!blink || engine.mode != Mode.CURSOR || !engine.cursorEntering || engine.cursorT < 1f || inHand) return null
        val idle = SystemClock.uptimeMillis() - movedAt - BLINK_AFTER_MS
        if (idle >= BLINKS * CursorMotion.BLINK_MS) return null
        if (idle < 0) { postInvalidateDelayed(-idle); return null }
        postInvalidateOnAnimation()
        return idle.toFloat()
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
            keyAt(x, y) != null -> Pointing.HAND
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
                // voidfemme's mouse (12/21): a red circle with a triangle coming out of it up and to the left
                Pointing.ARROW, Pointing.HAND -> {
                    shape(Path().apply { moveTo(3f, 3f); lineTo(19f, 9f); lineTo(9f, 19f); close() })
                    circle(18f, 18f, 7f)
                    // over something to press: a ring round the dot's middle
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

    /** Small taps that aren't the red dot: the folded body (type a width) or the reading (the same). */
    private var tapping: (() -> Unit)? = null

    /**
     * Where the calipers' reading was last drawn (for a tap on it), or null: the middle of its
     * text (dp), the angle of the measuring line it lies along, its half width and half height (dp).
     */
    private class Readout(val at: Vec2, val angle: Float, val text: String, val halfW: Float, val halfH: Float)
    private var readout: Readout? = null

    /**
     * A press on the calipers' reading (this view's px). Only where no part of the apparatus is
     * under the press (voidfemme, 12/21): the reading must never get in the way of handling it.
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
        // the one under the line is too small to have a foot of its own: it is only carried (the size keys are in the cursor's strip)
        if (look == CursorLook.UNDER) return false
        val (top, tip, mid) = cursorSpan()
        val h = tip - top
        if (h <= 0f) return false
        val reach = maxOf(12f * density, h * 0.25f)
        return kotlin.math.abs(x - mid) <= reach && y >= top + h * 0.6f && y <= tip + reach
    }

    /** How fast the finger holding the apparatus is moving, for a flick toward the tray (voidfemme, 12/21). */
    private var velocity: android.view.VelocityTracker? = null

    /** The holding finger's speed now, dp a second, or null. */
    private fun releaseVelocity(): Vec2? {
        val v = velocity ?: return null
        if (pointerId < 0) return null
        v.computeCurrentVelocity(1000)
        return Vec2(v.getXVelocity(pointerId) / density, v.getYVelocity(pointerId) / density)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) velocity?.clear()
        (velocity ?: android.view.VelocityTracker.obtain().also { velocity = it }).addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (engine.bounds == null) refreshBounds()
                val device = deviceOf(e, 0) ?: return false
                keyAt(e.x, e.y)?.let { id ->
                    keyHeld = id
                    pointerId = e.getPointerId(0)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    invalidate()
                    return true
                }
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
                // a tap on the calipers' reading, or on the folded apparatus's body: type a width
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
                // the red dot held still: its menu (but a pen on the carriage in C or D is drawing)
                heldPivot = !heldCursor && engine.dragTarget == dev.voidfemme.hone.core.apparatus.DragTarget.PIVOT &&
                    !(device == InputDevice.STYLUS && (engine.mode == Mode.C || engine.mode == Mode.D))
                movedFar = false
                parent?.requestDisallowInterceptTouchEvent(true)
                if (heldCursor || heldPivot) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
                wake()
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (halfHeld != null || keyHeld != null) return true
                // a second finger on the calipers (out on the page, free): squeeze or pull to resize the whole apparatus
                if (pointerId < 0 || stretching || heldCursor || tapping != null || pinch != null || pinchSpent) return pointerId >= 0
                val j = e.actionIndex
                // the red dot held still and the other hand on the triangle: a compass turn round the held dot
                // (voidfemme, 12/21: the second touch was ignored, so lifting the still finger was a tap that folded it all up)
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
                if (keyHeld != null) return true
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
                keyHeld?.let { id ->
                    if (keyAt(e.x, e.y) == id) press(id)
                    keyHeld = null
                    pointerId = -1
                    invalidate()
                    return true
                }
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
                // a flick toward the tray sends it home (from the page, or as the cursor)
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
                    // the cursor carried home to the tray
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
                keyHeld = null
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
     * Opens the calipers to [px] (this view's px) between the bars' outer faces; from the tray or
     * parked it first comes out to the middle of the page. Returns the width it will reach, px.
     */
    fun setCaliperWidth(px: Float): Float {
        if (engine.bounds == null) refreshBounds()
        val got = engine.setTipGap(px / density) * density
        wake()
        return got
    }

    /** The calipers' width now, px (tip to tip: voidfemme, 12/21), or null while they can't be read. */
    fun caliperWidth(): Float? = if (engine.measuring) engine.tipGap(engine.targetPose()) * density else null

    /**
     * Just under the calipers' red tips: from one tip point to the other (what the calipers
     * read), at the tips' points, px (bottom = top), or null while they can't be read.
     */
    fun underLegs(): RectF? {
        if (!engine.measuring) return null
        val pose = engine.targetPose()
        // from tip point to tip point (voidfemme, 12/21: the calipers measure tip to tip), just under the tips
        val tips = (0..1).map { i -> engine.measuringTip(i, pose, out = 1f)[2] }
        val left = tips.minOf { it.x } * density
        val right = tips.maxOf { it.x } * density
        val top = tips.maxOf { it.y } * density
        return RectF(left, top, right, top)
    }

    /** Puts the apparatus away into the tray (from any state). */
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
        // the pivot is the theme's signal red (Bauhaus: the one red; Hone: voidfemme's #b8382a)
        red.color = t.signal
        ring.color = t.signal

        // while the cursor is carried: a thin mark where it will land
        if (engine.mode == Mode.CURSOR && engine.isHeld && movedFar) caretNow()?.let { c ->
            landing.color = HexColor.withAlpha(t.accent, 0x70)
            canvas.drawRect(c.left - density, c.top, c.left + density, c.bottom, landing)
        }

        val save = canvas.save()
        canvas.scale(density, density)
        if (drawSlot) drawSlot(canvas)
        drawInk(canvas)
        val labels = ArrayList<Pair<Vec2, String>>()
        drawTechnicalLines(canvas, labels)
        drawCaliperGuides(canvas)
        val guideXh = if (engine.measuring) sizeGuide()?.takeIf { it > 0f }?.let { it / density } else null
        if (guideXh != null) drawGuides(canvas, guideXh, under = true)
        val shownReading = drawJaws(canvas)
        val hidden = caretOffPage()
        val drawn = moveFigure()
        if (engine.mode != Mode.CURSOR) drawApparatus(canvas)
        if (drawn && !hidden && !selectionOffPage()) drawFigure(canvas)
        if (guideXh != null) drawGuides(canvas, guideXh, under = false)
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
        drawKeys(canvas)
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
     * and the host's reading of the gap. Returns where to write the reading.
     */
    private fun drawJaws(canvas: Canvas): Readout? {
        readout = null
        val read = measure ?: return null
        if (engine.techFade < 0.5f) return null
        val pose = engine.currentPose()
        val j = engine.jaws(pose) ?: return null
        // the red tips, centred under the legs (voidfemme, 12/21: the legs read tip to tip), or the inner faces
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
     * Where the calipers' reading goes (voidfemme, 12/21): on the measuring line, never round the red
     * ring or the triangle, where it got in the way of handling the apparatus. It lies along the
     * line, upright, just to the side of it away from the triangle, in the open stretch between
     * the ring and a bar's inner face (the longer one). Null, and not shown, while the bars are
     * too close for it to fit there (voidfemme, 12/21).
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
     * voidfemme (12/21): a red equilateral tip slides down out of each leg's foot once the calipers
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
     * voidfemme (12/22): while the calipers are out, a selected curve shows where to measure it: a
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

    /** A red point on each place the thin line, or the compass's circle, goes exactly through (voidfemme, 12/22). */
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
        private const val KEYS_MS = 140f
        /** Our own "word" key, beside Android's ids for cut, copy, paste and select all. */
        private const val KEY_WORD = 0x484f4e45
        private const val BLINK_AFTER_MS = 600L
        /** Whole blinks before it rests, about 20 s. */
        private const val BLINKS = 19
        /** How near the drawn cursor a press takes hold of it, dp: a finger is broad; a pen is writing beside it. */
        private const val CURSOR_PEN_REACH_DP = 5f
        private const val RELEASE_MS = 250L
        /** How far outside the cursor, dp, a tap still counts as a tap on it. */
        private const val TAP_OFF_DP = 5f
        /** The grown red dot of a selection's end, its least radius and how near a press must be, dp. */
        private const val HANDLE_DOT_DP = 9f
        private const val HANDLE_REACH_DP = 24f
        /** The width of the rim round the cursor, dp. */
        private const val KEYLINE_DP = 1.25f

        private val leftAlone = java.util.WeakHashMap<View, Boolean>()

        /**
         * [v] keeps no cursor of its own and never takes the apparatus: the page's typing bar,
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
