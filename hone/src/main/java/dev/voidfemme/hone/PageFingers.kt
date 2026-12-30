package dev.voidfemme.hone

import dev.voidfemme.hone.core.gathers
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Region
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.hypot

/**
 * What fingers do on the page, and the pen while [penSelects], [penErases] or [penFills]. It lies on top of the page's own
 * layers, under its palm guard, and lets through what isn't its own: the pen's writing and
 * touches on placed controls.
 *
 * One finger: a tap puts the cursor there (or ticks a box, or follows a link); a drag moves the
 * page, or what is selected if it begins there; held on a word it selects, and dragged on from
 * there it selects up to where it is; held on a drawing and dragged on, every drawing the frame reaches. Two fingers: apart or together, the page nearer or further;
 * side by side, the page moves with them; a tap, undo. A flick from a flip book sets it going.
 */
@Suppress("ViewConstructor")
class PageFingers(context: Context, private val page: HonePage) : View(context) {
    /** The page stays where it is, whatever the setting says: a figure is being built on it. */
    var still = false
    /** The pen selects instead of writing. */
    var penSelects = false
    /** The pen rubs out instead of writing. Its own button does that whatever this says. */
    var penErases = false

    /** The pen fills the shape it taps. */
    var penFills = false

    /** The next touch is the pen with its button held, whatever the touch itself says. */
    var buttonHeld = false

    private enum class Doing { NOTHING, MAYBE, SCROLL, CARRY, EXTEND, AREA, TWO, ZOOM, LASSO, RUB, FILL, SPENT }
    private var doing = Doing.NOTHING
    /** Something is being selected or carried just now. */
    val choosing get() = doing == Doing.CARRY || doing == Doing.EXTEND || doing == Doing.AREA || doing == Doing.LASSO
    /** A touch is over. */
    var settled: () -> Unit = {}
    /** A finger put the cursor somewhere. */
    var cursorPut: () -> Unit = {}
    private val slop = Ui.dp(context, 8f)
    private var x0 = 0f; private var y0 = 0f
    private var lastX = 0f; private var lastY = 0f
    private var downAt = 0L
    private var from: ShownWord? = null
    private var onSelected = false
    private var spread0 = 0f; private var spread = 0f
    private var mid0 = PointF(); private var midX = 0f; private var midY = 0f
    /** Where the page was when this touch came down: a touch that turns out to be a hand puts it back there. */
    private var was: HonePage.Lie? = null
    /** What a flick from here sets going, until the touch turns out to be something else. */
    private var flicks: HonePage.Flippable? = null
    /** The page keeps to up and down: the drag set off nearly straight, or there is nothing to either side. */
    private var upright = true
    private var speed: VelocityTracker? = null
    private val scroller = OverScroller(context)
    private var flungTo = 0; private var flungAcross = 0
    private val lasso = Path()
    private val trail = ArrayList<PointF>()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private val hold = Runnable {
        val w = from ?: return@Runnable
        if (doing != Doing.MAYBE) return@Runnable
        doing = if (w.drawing) Doing.AREA else Doing.EXTEND
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        page.selection = setOf(w.key)
    }

    private val fling = object : Runnable {
        override fun run() {
            if (!scroller.computeScrollOffset()) return
            page.scrollBy((scroller.currY - flungTo).toFloat(), (scroller.currX - flungAcross).toFloat()); flungTo = scroller.currY; flungAcross = scroller.currX
            postOnAnimation(this)
        }
    }

    /** The page stops where it is: the pen is near, and it is about to be written on. */
    fun stopFling() { scroller.forceFinished(true); removeCallbacks(fling) }

    /** The word whose box (a little wider) is under the touch. */
    private fun under(x: Float, y: Float): ShownWord? {
        val w = page.wordAt(x, y)?.takeIf { x > it.box.left - slop && x < it.box.right + slop && y > it.box.top - slop && y < it.box.bottom + slop }
        // a drawing that moves by itself is found where it is now
        return page.liveAt(x, y, if (w?.drawing == true) minOf(slop, page.inkDistance(w.key, x, y)) else slop) ?: w
    }

    @Suppress("ClickableViewAccessibility")   // the page's words are reached by other keys, not by a click on this
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pen = PalmGuard.isPen(e, 0)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            stopFling(); flicks = null
            val button = e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY) != 0 || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER || buttonHeld
            buttonHeld = false
            if (pen && (penErases || button)) {
                if (!page.rubStart()) return true
                doing = Doing.RUB; lastX = e.x; lastY = e.y
                page.rubAlong(e.x, e.y, e.x, e.y); page.rubShow(); invalidate()
                return true
            }
            if (pen && penFills) { doing = Doing.FILL; x0 = e.x; y0 = e.y; return true }
            if (pen && !penSelects) return false
            if (!pen && page.controlAt(e.x, e.y) != null) return false
            x0 = e.x; y0 = e.y; lastX = x0; lastY = y0; downAt = e.eventTime; was = page.lie
            if (pen) {
                doing = Doing.LASSO; trail.clear(); trail.add(PointF(x0, y0)); lasso.rewind(); lasso.moveTo(x0, y0)
                return true
            }
            doing = Doing.MAYBE
            // what is chosen is in hand first, whatever else lies there
            from = page.shownWords.firstOrNull { it.drawing && it.key in page.selection && it.box.contains(x0, y0) } ?: under(x0, y0)
            onSelected = from?.key?.let { it in page.selection } == true
            if (!onSelected) flicks = page.flippableAt(x0, y0)
            speed?.recycle(); speed = VelocityTracker.obtain().also { it.addMovement(e) }
            if (from != null && !onSelected) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            return true
        }
        if (doing == Doing.LASSO) { lassoed(e); return true }
        if (doing == Doing.RUB) { rubbed(e); return true }
        if (doing == Doing.FILL) {
            // slid away from where it came down, it fills nothing
            if (e.actionMasked == MotionEvent.ACTION_MOVE && hypot(e.x - x0, e.y - y0) > 3 * slop) doing = Doing.SPENT
            if (e.actionMasked == MotionEvent.ACTION_UP) { page.fill(x0, y0); end() } else if (e.actionMasked == MotionEvent.ACTION_CANCEL) end()
            return true
        }
        // Android's own palm rejection takes a finger back by lifting it as "canceled"
        val takenBack = e.flags and CANCELED != 0 && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_POINTER_UP)
        if (e.actionMasked == MotionEvent.ACTION_CANCEL || takenBack) {
            calledOff(e, takenBack)
            if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) doing = Doing.SPENT else end()
            return true
        }
        speed?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> { flicks = null; if (e.pointerCount == 2 && (doing == Doing.MAYBE || doing == Doing.SCROLL)) {
                removeCallbacks(hold)
                doing = Doing.TWO
                spread0 = spreadOf(e); spread = spread0
                mid0 = PointF((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2); midX = mid0.x; midY = mid0.y
            } else if (e.pointerCount > 2) { if (doing == Doing.ZOOM) page.zoomDone(); doing = Doing.SPENT } }
            MotionEvent.ACTION_MOVE -> moved(e)
            MotionEvent.ACTION_POINTER_UP -> when (doing) {
                Doing.TWO -> {
                    doing = Doing.SPENT
                    if (e.eventTime - downAt < TWO_TAP_MS) page.undoLast()
                }
                Doing.ZOOM -> { page.zoomDone(); doing = Doing.SPENT }
                else -> Unit
            }
            MotionEvent.ACTION_UP -> { removeCallbacks(hold); lifted(e); end() }
        }
        return true
    }

    /**
     * The touch is off. What a hand did is undone: one Android took back ([takenBack]), one that spread to
     * a palm's size, or one the pen cut short soon after it began. A page moved on purpose, which
     * you then reach to write on, stays where you moved it.
     */
    private fun calledOff(e: MotionEvent, takenBack: Boolean) {
        removeCallbacks(hold); stopFling()
        val hand = takenBack || PalmGuard.calledOffAsPalm || e.eventTime - e.downTime < UNDO_WITHIN_MS
        when (doing) {
            Doing.CARRY -> page.dragSelection(0f, 0f, true)
            Doing.ZOOM -> if (hand) page.zoomCancel() else page.zoomDone()
            else -> Unit
        }
        if (hand && (doing == Doing.SCROLL || doing == Doing.TWO || doing == Doing.ZOOM)) was?.let { page.lie = it }
    }

    private fun end() { if (doing == Doing.AREA) invalidate(); doing = Doing.NOTHING; from = null; speed?.recycle(); speed = null; settled() }

    private fun spreadOf(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)).coerceAtLeast(1f)

    private fun moved(e: MotionEvent) {
        // just after writing, a hand settling on the page looks like a short drag: it takes a longer one
        val far = if (PalmGuard.Pen.near(e.eventTime, PEN_RECENT_MS)) 3 * slop else slop
        if (doing == Doing.MAYBE && hypot(e.x - x0, e.y - y0) > far) {
            removeCallbacks(hold)
            doing = if (onSelected) Doing.CARRY else if (page.settings.holdPage || still) Doing.SPENT else Doing.SCROLL
            val (a, b) = page.sidewaysReach
            upright = b <= a || abs(e.x - x0) < STRAIGHT * abs(e.y - y0)
        }
        when (doing) {
            // so fast from a flip book, it is most likely a flick: the page waits, and goes after the finger if it isn't
            Doing.SCROLL -> if (flicks != null && quick(e) && hypot(e.x - x0, e.y - y0) * 1000 > LIKELY * Ui.dp(context, 1f) * (e.eventTime - e.downTime)) return
                else page.scrollBy(lastY - e.y, if (upright) 0f else lastX - e.x)
            Doing.CARRY -> page.dragSelection(e.x - x0, e.y - y0, false)
            Doing.AREA -> { area(e.x, e.y); lastX = e.x; lastY = e.y; invalidate() }
            Doing.EXTEND -> page.wordAt(e.x, e.y)?.let { w -> from?.let { page.selectBetween(it.key, w.key) } }
            Doing.TWO, Doing.ZOOM -> if (e.pointerCount >= 2 && !still) {
                val now = spreadOf(e); val mx = (e.getX(0) + e.getX(1)) / 2; val my = (e.getY(0) + e.getY(1)) / 2
                if (doing == Doing.TWO && abs(now - spread0) > 2 * slop) { doing = Doing.ZOOM; spread = now; midX = mx; midY = my }
                if (doing == Doing.ZOOM) page.zoomBy(now / spread, mx, my, mx - midX, my - midY)
                else if (hypot(mx - mid0.x, my - mid0.y) > slop || downAt == 0L) { page.scrollBy(midY - my, midX - mx); downAt = 0L }
                spread = now; midX = mx; midY = my
            }
            else -> Unit
        }
        lastX = e.x; lastY = e.y
    }

    /** The drawing held, and every drawing whose ink the frame from there to (x, y) reaches. */
    private fun area(x: Float, y: Float) {
        val first = from ?: return
        val r = RectF(minOf(x0, x), minOf(y0, y), maxOf(x0, x), maxOf(y0, y))
        if (r.width() < slop && r.height() < slop) return
        page.selection = page.shownWords.filter { it.drawing && (it.key == first.key || RectF.intersects(it.box.wide(), r) && page.inkShare(it, r::contains) > 0f) }.mapTo(HashSet()) { it.key }
    }
    /** A level or upright line has a box of no height or width, which nothing would meet. */
    private fun RectF.wide() = RectF(this).apply { inset(-1f, -1f) }

    private fun quick(e: MotionEvent) = e.eventTime - e.downTime <= FLICK_MS

    /** A short fast swipe from a flip book sets it going, and the page is where it was. */
    private fun flicked(e: MotionEvent): Boolean {
        val f = flicks ?: return false; val v = speed ?: return false
        if (doing != Doing.SCROLL && doing != Doing.SPENT || !quick(e)) return false
        v.computeCurrentVelocity(1000)
        val dp = hypot(v.xVelocity, v.yVelocity) / Ui.dp(context, 1f)
        if (dp < FLICK) return false
        was?.let { page.lie = it }
        page.flick(f, dp.toDouble())
        return true
    }

    private fun lifted(e: MotionEvent) {
        if (flicked(e)) return
        // the page had waited for a flick that didn't come
        if (doing == Doing.SCROLL && (e.y != lastY || e.x != lastX)) page.scrollBy(lastY - e.y, if (upright) 0f else lastX - e.x)
        when (doing) {
            // a hand that slid a little, just after writing, is no tap
            Doing.MAYBE -> if (hypot(e.x - x0, e.y - y0) <= slop) tapped(e.x, e.y)
            Doing.CARRY -> page.dragSelection(e.x - x0, e.y - y0, true)
            Doing.SCROLL -> speed?.let { v ->
                v.computeCurrentVelocity(1000)
                val s = -v.yVelocity; val sx = if (upright) 0f else -v.xVelocity
                if (hypot(s, sx) > ViewConfiguration.get(context).scaledMinimumFlingVelocity) {
                    flungTo = 0; flungAcross = 0
                    scroller.fling(0, 0, sx.toInt(), s.toInt(), -1_000_000, 1_000_000, -1_000_000, 1_000_000)
                    postOnAnimation(fling)
                }
            }
            else -> Unit
        }
    }

    private fun tapped(x: Float, y: Float) {
        val w = from
        // beside a drawing whose frames are open: done with them
        if (page.frames != null) { if (!page.onFrames(x, y)) page.closeFrames(); return }
        if (page.selection.isEmpty() && page.tapGathered(x, y)) return
        if (w != null && !onSelected) {
            page.document.wordByKey(w.key)?.let { word -> page.document.gathers().firstOrNull { l -> l.words.any { it.id == word.id } } }?.let { l -> page.openGather = if (page.openGather == l.id) null else l.id; return }
            if (page.toggleTodo(w.key)) return
            page.linkAt(w.key)?.let { page.openLink(it); return }
        }
        if (page.openGather != null) { page.openGather = null; return }
        if (page.selectedControl != null) { page.selectedControl = null; return }
        // a line of construction under the finger is read; a tap beside it ends that. A word right under it comes first.
        val near = if (w == null || w.box.contains(x, y).not()) page.constructionAt(x, y) else page.constructionAt(x, y, 4f)
        if (near != null) { page.selection = emptySet(); page.readKey = near.key; return }
        if (page.readKey != null) { page.readKey = null; return }
        // lines that look like a table: a tap on them asks whether to make it one; beside them, not
        if (page.tableEdit != null || page.tableAdding != null) { page.endTableEdit(); return }
        if (w == null || page.document.figureByKey(w.key) != null) page.candidateAt(x, y)?.let { c -> page.selection = emptySet(); page.openTable(c); return }
        if (page.selection.isNotEmpty()) page.selection = emptySet()
        (rootView.findFocus() as? FieldRow)?.finish()   // the cursor is the page's again
        page.dropCaret(x, y, true)
        cursorPut()
    }

    // ---------------------------------------------------------------- the pen, rubbing out

    private fun rubbed(e: MotionEvent) {
        fun to(x: Float, y: Float) { page.rubAlong(lastX, lastY, x, y); lastX = x; lastY = y }
        for (h in 0 until e.historySize) to(e.getHistoricalX(h), e.getHistoricalY(h))
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { to(e.x, e.y); page.rubShow() }
            MotionEvent.ACTION_UP -> { to(e.x, e.y); doing = Doing.NOTHING; page.rubDone() }
            MotionEvent.ACTION_CANCEL -> { doing = Doing.NOTHING; page.rubCancel() }
        }
        invalidate()
    }

    // ---------------------------------------------------------------- the pen, selecting

    private fun lassoed(e: MotionEvent) {
        for (h in 0 until e.historySize) grow(e.getHistoricalX(h), e.getHistoricalY(h))
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> grow(e.x, e.y)
            MotionEvent.ACTION_UP -> { grow(e.x, e.y); choose(); clearLasso() }
            MotionEvent.ACTION_CANCEL -> clearLasso()
        }
    }

    private fun grow(x: Float, y: Float) { trail.add(PointF(x, y)); lasso.lineTo(x, y); invalidate() }
    private fun clearLasso() { lasso.rewind(); trail.clear(); doing = Doing.NOTHING; invalidate(); settled() }

    /** Drawn round things: what's inside. Drawn across them: what it crossed. A tap: that one, in or out. */
    private fun choose() {
        val b = RectF(); lasso.computeBounds(b, true)
        if (b.width() < slop && b.height() < slop) {
            val w = under(x0, y0)
            page.selection = if (w == null) emptySet() else if (w.key in page.selection) page.selection - w.key else page.selection + w.key
            return
        }
        val gap = hypot(trail.last().x - trail.first().x, trail.last().y - trail.first().y)
        val round = gap < 0.35f * PathMeasure(lasso, false).length
        val got = HashSet<String>()
        if (round) {
            val area = Region().apply { setPath(Path(lasso).apply { close() }, Region(b.left.toInt(), b.top.toInt(), b.right.toInt() + 1, b.bottom.toInt() + 1)) }
            // a word by its middle; a drawing when most of its ink is inside, so what is drawn on it can be taken without it
            for (w in page.shownWords) if (if (w.drawing) RectF.intersects(w.box.wide(), b) && page.inkShare(w) { x, y -> area.contains(x.toInt(), y.toInt()) } >= MOSTLY
                else area.contains(w.box.centerX().toInt(), w.box.centerY().toInt())) got.add(w.key)
        } else for (w in page.shownWords) if (crosses(w)) got.add(w.key)
        page.selection = got
    }

    /** The trail's points can lie further apart than a word is wide, so it is walked in small steps. */
    private fun crosses(w: ShownWord): Boolean {
        // a drawing is crossed where its ink is, not anywhere in its box
        val near = slop / 2; val r = if (w.drawing) RectF(w.box).apply { inset(-near, -near) } else w.box
        for (i in 1 until trail.size) {
            val a = trail[i - 1]; val z = trail[i]
            val n = (hypot(z.x - a.x, z.y - a.y) / slop).toInt() + 1
            for (k in 0..n) { val x = a.x + (z.x - a.x) * k / n; val y = a.y + (z.y - a.y) * k / n; if (r.contains(x, y) && (!w.drawing || page.inkDistance(w.key, x, y, near) <= near)) return true }
        }
        return false
    }

    override fun onDraw(c: Canvas) {
        line.color = Ui.theme.text; line.strokeWidth = Ui.rule(context).toFloat()
        if (doing == Doing.RUB) c.drawCircle(lastX, lastY, page.rubRadius, line)
        if (doing == Doing.AREA) c.drawRect(minOf(x0, lastX), minOf(y0, lastY), maxOf(x0, lastX), maxOf(y0, lastY), line)
        if (lasso.isEmpty) return
        c.drawPath(lasso, line)
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); stopFling(); removeCallbacks(hold) }

    companion object { const val TWO_TAP_MS = 300L
        /** This much of a drawing's ink inside a ring drawn round it, and it is chosen. */
        private const val MOSTLY = 0.7f
        /** A touch the pen cut short within this of its start was the hand coming down with it. */
        const val UNDO_WITHIN_MS = 900L
        /** For this long after the pen was near, one finger has to go three times as far to move the page. */
        const val PEN_RECENT_MS = 1500L
        /** A flick is over within this, and leaves the glass at least this fast, dp a second; [LIKELY] is how fast it goes for the page to wait. */
        const val FLICK_MS = 260L
        const val FLICK = 400f
        private const val LIKELY = 300f
        /** MotionEvent.FLAG_CANCELED, which has a name only from API 33. */
        private const val CANCELED = 0x20
        /** Sideways for each px up or down: less than this is a straight drag by a hand that isn't a ruler. */
        private const val STRAIGHT = 0.6f
    }
}
