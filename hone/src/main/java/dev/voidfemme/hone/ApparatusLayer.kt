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
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9 * resources.displayMetrics.scaledDensity; typeface = android.graphics.Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    private val landing = Paint(Paint.ANTI_ALIAS_FLAG)
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val notch = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** The red measuring tips under the legs' feet: flat fill. */
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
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
            onFrame?.invoke()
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
        Prefs(context).let { engine.wallReleasePull = it.wallPullDp; engine.flickHomeSpeed = it.flickHomeSpeed }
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
        followCaret()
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
    fun pageScrolled() { snapToCaret = true; wake() }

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
        engine.pivot.value.distanceTo(engine.pivot.target) > 0.05f

    private fun followCaret() {
        if (!engine.cursorEntering || engine.isHeld) return
        val c = caretNow() ?: return
        // while it's being stretched the finger sets its height; the text catches up
        if (stretching) engine.setTextHeight(stretchHeight / density) else engine.setTextHeight(c.height() / density)
        val at = engine.cursorPivotFor(Vec2(c.left / density, c.top / density))
        engine.moveCursorTo(at, snap = snapToCaret && engine.cursorT >= 1f)
        snapToCaret = false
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
        field?.let { f ->
            // a focused field taken away (its sheet closed) doesn't always say so
            if (!f.isAttachedToWindow || !f.isFocused) post { focusMoved(rootView.findFocus()) }
            else {
                val c = fieldCaret(f)
                val scroll = (f.scrollX.toLong() shl 32) or (f.scrollY.toLong() and 0xffffffffL)
                if (c != null && c != lastField) {
                    // the field scrolled under it: jump with the text, as on the page
                    if (scroll != lastScroll) snapToCaret = true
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
    }

    private fun unwatch(f: EditText) {
        f.text?.removeSpan(selectionWatch)
        f.removeTextChangedListener(textWatch)
    }

    /** The caret: in the field that has it, if one does, otherwise the host's. */
    private fun caretNow(): RectF? = field.let { f -> if (f != null) fieldCaret(f) else caretRect() }

    /** Focus went to [now]: a text field takes the cursor; anything else gives it back. */
    private fun focusMoved(now: View?) {
        // a field with its own caret: the apparatus stays just as it is
        if (now != null && ownCursor.containsKey(now)) return
        // (only a field you can see: a sheet that closes can hand the focus on to a field out of sight)
        val f = (now as? EditText)?.takeIf { !leftAlone.containsKey(it) && it.isAttachedToWindow && it.isShown }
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
        if (f == null) onCursorHold?.invoke(at) else fieldMenu(f)
    }

    private var textSizeFrom = 0f

    /** Drawing the cursor's foot in a field sizes the field's text, as it sizes the letters on the page. */
    private fun cursorStretch(ratio: Float, done: Boolean) {
        val f = field
        if (f == null) { onCursorStretch?.invoke(ratio, done); return }
        if (textSizeFrom <= 0f) textSizeFrom = f.textSize
        val sp = resources.displayMetrics.scaledDensity
        val px = (textSizeFrom * ratio).coerceIn(9f * sp, 40f * sp)
        f.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px)
        if (done) { textSizeFrom = 0f; onFieldTextSize?.invoke(f, px) }
    }

    /** Held still in a field: cut, copy, paste, the word, everything, in the system's floating bar beside the cursor. */
    private fun fieldMenu(f: EditText) {
        val word = 0x484f4e45   // "HONE": a menu id of our own
        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
        f.startActionMode(object : android.view.ActionMode.Callback2() {
            override fun onCreateActionMode(m: android.view.ActionMode, menu: android.view.Menu): Boolean {
                if (f.hasSelection()) {
                    menu.add(0, android.R.id.cut, 0, android.R.string.cut)
                    menu.add(0, android.R.id.copy, 1, android.R.string.copy)
                }
                if (clip?.hasPrimaryClip() == true) menu.add(0, android.R.id.paste, 2, android.R.string.paste)
                if (!f.hasSelection() && f.length() > 0) menu.add(0, word, 3, "Word")
                if (f.length() > 0) menu.add(0, android.R.id.selectAll, 4, android.R.string.selectAll)
                return menu.size() > 0
            }
            override fun onPrepareActionMode(m: android.view.ActionMode, menu: android.view.Menu) = false
            override fun onActionItemClicked(m: android.view.ActionMode, item: android.view.MenuItem): Boolean {
                if (item.itemId == word) selectWord(f) else f.onTextContextMenuItem(item.itemId)
                m.finish()
                return true
            }
            override fun onDestroyActionMode(m: android.view.ActionMode) {}
            override fun onGetContentRect(m: android.view.ActionMode, view: View, out: android.graphics.Rect) {
                val c = fieldCaret(f)
                val o = rectOf(f)
                if (c == null) out.set(0, 0, f.width, f.height)
                else out.set((c.left - o.left).toInt() - 1, (c.top - o.top).toInt(), (c.left - o.left).toInt() + 1, (c.bottom - o.top).toInt())
            }
        }, android.view.ActionMode.TYPE_FLOATING)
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


    // ---------- touch ----------

    private var pointerId = -1
    /** A finger (or the pen) has hold of the apparatus or the cursor right now: the page under it holds still. */
    val inHand: Boolean get() = pointerId >= 0 || stretching
    private var downAt = PointF()
    private var heldCursor = false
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
                if (heldCursor && movedFar) cursorDragged(cursorMiddle(target = true), false)
                wake()
                return true
            }
            MotionEvent.ACTION_UP -> {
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
                removeCallbacks(hold)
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
        val guideXh = if (engine.measuring) sizeGuide()?.takeIf { it > 0f }?.let { it / density } else null
        if (guideXh != null) drawGuides(canvas, guideXh, under = true)
        val shownReading = drawJaws(canvas)
        drawApparatus(canvas)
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
