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
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.HALF_PI_F
import dev.voidfemme.hone.core.apparatus.PageCut
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.armAt
import dev.voidfemme.hone.core.apparatus.carryWhole
import dev.voidfemme.hone.core.apparatus.jointAt
import dev.voidfemme.hone.core.apparatus.leans
import dev.voidfemme.hone.core.apparatus.meetingUnderTip
import dev.voidfemme.hone.core.apparatus.part
import dev.voidfemme.hone.core.apparatus.canSetBack
import dev.voidfemme.hone.core.apparatus.setBack
import dev.voidfemme.hone.core.apparatus.take
import dev.voidfemme.hone.core.apparatus.StringLoop
import dev.voidfemme.hone.core.apparatus.Vec2

/**
 * Chained pivots, over the whole window just under the apparatus.
 *
 * The supply always holds one more piece: a red dot and a
 * triangle. Where the supply is, is the host's to say. Pull one out onto the page and it carries a faint circle, its rail: the dot is the
 * compass point and the triangle's tip how far it reaches. A finger (or the pen) on the dot
 * carries the piece; on the triangle it swings and stretches the reach.
 *
 * Triangle tips are magnetic: bring one piece's tip to another's and they click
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
 * the apparatus's lines (one stroke, one undo). Carry a piece back to the supply to put it away.
 *
 * A tip on another piece's red dot links the two. With the last arrow out they are
 * gears: the pen goes round the first one's circle, the rest turn by themselves, and the last tip
 * draws. Each later piece has a gray ring (its speed), a number (tap it to type one) and a round
 * arrow hugging its dot (its spin; tap the dot to turn it the other way). With the last arrow
 * folded into its dot, the dots are pins for a loop of string that holds the pen. A dashed line
 * shows what will be drawn.
 *
 * Flat: red dot, triangle in the text colour, hairlines, no shadows.
 */
class PivotLayer(context: Context) : View(context) {

    val chain = PivotChain()
    private val density = resources.displayMetrics.density

    /** The page, this view's px: rails show (and are ridden) only over it. */
    var pageRect: () -> RectF? = { null }
    /** The supply: a piece is pulled out of here. This view's px. */
    var supplyRect: () -> RectF? = { null }
    /** Where else a piece let go goes back into the supply (a larger area round it, say), this view's px. */
    var storageArea: () -> RectF? = { null }
    /**
     * The apparatus's rail (this view's dp, which the apparatus layer shares), or null while it
     * can't be a pivot. Read every frame the apparatus moves (see [apparatusMoved]).
     */
    var hostRail: () -> PivotChain.Rail? = { null }
    /** Whether the apparatus draws that rail itself (compass mode's swept circle): then it isn't drawn twice. */
    var hostShowsRail: () -> Boolean = { false }

    /** The apparatus moved (or changed state): pieces joined to it follow. */
    fun apparatusMoved() {
        together?.invoke()
        if (chain.pivots.isEmpty()) return
        val had = chain.host; val dot = chain.hostDot
        readHost()
        chain.hostTipMoved(hostTurned())
        if (had != chain.host || dot != chain.hostDot) wake()
    }

    /** The page moved or changed under pieces whose tips are on its lines. */
    fun tracksMoved() { if (chain.pivots.any { p -> p.parent.let { it != null && it < PivotChain.HOST } || p.touch != null }) { chain.tracksMoved(); wake() } }

    /** An apparatus may be one of the pieces (an experiment, see [Guests]): makes the two of them one again after either moved. */
    var together: (() -> Unit)? = null
    /** The pen is drawing along the pieces. */
    val riding get() = ride != null
    /** An apparatus that is [p] was let go: what that joined, against how it was before. */
    internal fun sayJoined(p: ChainPivot, joints: Int, links: Int, folded: Boolean) {
        if (inHand) return
        linkedAtDown = links; foldedAtDown = folded
        if (chain.joints().size > joints) onSay?.invoke("Joined: the pen carries on from one arc to the next here") else sayLink(p)
    }

    private fun readHost() { together?.invoke(); chain.host = hostRail(); chain.hostDot = hostDot() }

    /** The apparatus's red dot (this view's dp) while it is out on the page: it can be a string's last pin. */
    var hostDot: () -> Vec2? = { null }
    /** Whether the apparatus's own arrow is in hand: its tip can click onto a dot. */
    var hostTurned: () -> Boolean = { false }

    /** Something to hear and feel. */
    var onCue: ((Cue) -> Unit)? = null
    /** The ring is being dragged at this speed (null: let go). */
    var onRing: ((Double?) -> Unit)? = null
    /** A tap on a linked pivot's number: type its speed. */
    var onNumberTap: ((ChainPivot) -> Unit)? = null

    /** Drawn over the pieces, in dp: where experiments show themselves. Null: nothing. */
    var over: ((Canvas) -> Unit)? = null
    /** Follows what a hand does with a piece, for experiments. */
    interface Hand {
        fun began(d: PivotChain.Drag?)
        fun moved(d: PivotChain.Drag, at: Vec2)
        fun lifted()
    }
    var hand: Hand? = null
    /** What an experiment has at a place (dp) for a tap to open, or null. */
    var tapOn: ((at: Vec2) -> (() -> Unit)?)? = null
    private var tapped: (() -> Unit)? = null
    /** Where else pieces are pulled out of (this view's px): makes the piece there. */
    var shelf: ((x: Float, y: Float, at: Vec2) -> ChainPivot?)? = null
    /** The shelf was tapped, not pulled. */
    var onShelfTap: (() -> Unit)? = null

    /** The pieces are pins in the page: what is off it isn't seen or touched, and stays there (an experiment, see [Pins]). */
    var pinned = false
    /** What shows, over everything, for pieces out of sight; [tap] is what a finger's tap at a place (dp) does, or null. */
    interface Edge { fun draw(canvas: Canvas); fun down(); fun tap(at: Vec2): (() -> Unit)? }
    var edge: Edge? = null
    /** The page may go along while the pen draws (an experiment, see [Alongside]). */
    interface Slide {
        /** This ride can take the page along. */
        val riding: Boolean
        /** How much further on the page is than the pieces know, dp. */
        val gone: Vec2
        fun began(r: PivotChain.PenRide, at: Vec2)
        /** The pen is at [at] in the view. */
        fun pen(at: Vec2)
        /** [dt] seconds more. Whether the page slid by itself. */
        fun frame(dt: Float): Boolean
        /** The pen lifted: the pieces have their new places, and what was in the line is to be carried along by this. Null: nothing slid. */
        fun lifted(): dev.voidfemme.hone.core.apparatus.PageLie?
    }
    var slide: Slide? = null
    private val gone get() = slide?.gone ?: Vec2.Zero
    /** Where a line can go in, this view's px: [pageRect], or more than is in sight. */
    var paperRect: () -> RectF? = { pageRect() }
    /** Whether [p] is in hand. */
    fun holds(p: ChainPivot) = drag?.piece === p
    /** The dot that would move was in sight when the piece in hand was taken. */
    private var dotSeen = true
    private var shelved = false

    /**
     * A flick of a piece's red dot toward the supply at least this fast (dp a second) sends it home,
     * as a flick does the apparatus; 0 is off. The same setting, flick-home, sets both.
     */
    var flickHomeSpeed = 0f
    /** Pieces flicked home: out of the chain already, and still on their way. */
    private val flying = ArrayList<ChainPivot>()
    /** Where the last of them is now, dp, or null. */
    val flyingAt: Vec2? get() = flying.lastOrNull()?.centre?.value
    private var velocity: android.view.VelocityTracker? = null
    /** A flick does something else now. */
    var flicksOff = false

    /** A press whose gestures do something else than they came with (an experiment, see [Hands]); null from it: it goes on here. */
    var changed: ((MotionEvent) -> Boolean?)? = null
    /** What [grab] takes hold of. */
    enum class Grip { DOT, ARROW, RING, ALL, LINE }
    /** The pen is on a line, but not where it was taken: how far off. */
    private var rideOff = Vec2.Zero
    /** Takes hold of [p] by its [how] for the pointer [e] came with, which came down at [from]: from here on it is as if that part had been under it. */
    internal fun grab(p: ChainPivot, how: Grip, e: MotionEvent, i: Int, from: Vec2): Boolean {
        readHost(); edge?.down()
        drag = null; ride = null; fresh = null; parting = null; numbered = null; unlinking = null; loosening = null; tapped = null; shelved = false; carrying = null; rideOff = Vec2.Zero
        when (how) {
            Grip.DOT -> { drag = chain.take(p, PivotChain.Part.DOT, from); dotAt = p.centre.target }
            Grip.ARROW -> drag = chain.take(p, PivotChain.Part.TRIANGLE, from)
            Grip.RING -> drag = chain.take(p, PivotChain.Part.RING, from)
            Grip.ALL -> carrying = chain.carryWhole(p, from)
            Grip.LINE -> {
                val free = !chain.linked(p); val at = if (chain.railAt(from) == p.id || !free && (chain.gripAt(from) != null || chain.stringAt(from) != null)) from else chain.tip(p)
                ride = (if (free) null else chain.startLinkedRide(at) ?: chain.startLinkedRide(at, anywhere = true)) ?: chain.startRide(at); rideOff = at - from
            }
        }
        if (drag == null && ride == null && carrying == null) return false
        dotSeen = true
        hand?.began(drag)
        pointerId = e.getPointerId(i); downAt = PointF(from.x * density, from.y * density); lastAt = from; movedFar = true
        ride?.let { slide?.began(it, from + rideOff) }
        joinsAtDown = chain.joints().size; linkedAtDown = chain.links().size; foldedAtDown = drag?.piece?.folded ?: false
        wake()
        return true
    }
    /** Where the pen on a line is for it. */
    private fun onLine(at: Vec2) = at + rideOff

    /** Whether [d], let go now, was a flick home: fast enough, and near enough straight at the supply, as the apparatus has it. */
    private fun flicksHome(d: PivotChain.Drag, pointer: Int): Boolean {
        if (flickHomeSpeed <= 0f || d.part != PivotChain.Part.DOT || !movedFar) return false
        val v = velocity?.let { it.computeCurrentVelocity(1000); Vec2(it.getXVelocity(pointer) / density, it.getYVelocity(pointer) / density) } ?: return false
        val way = (supplyDot() ?: return false) - d.piece.centre.value
        val speed = v.length()
        if (speed < flickHomeSpeed || way.length() < 1f) return false
        if (flicksOff) return false
        return v.dot(way) / (speed * way.length()) >= kotlin.math.cos(Math.toRadians(ApparatusConfig.FLICK_HOME_CONE_DEGREES.toDouble())).toFloat()
    }

    /** Off the page at once (what it was linked to stays where it stood), and seen flying to the supply. */
    internal fun flyHome(p: ChainPivot, from: Vec2 = dotAt) {
        val at = p.centre.value; val arrow = p.arm.shown.value
        if (p !== fresh && chain.linked(p)) chain.moveDot(p, from)
        chain.remove(p.id)
        p.centre.value = at; p.arm.shown.value = arrow
        flying += p
        onSay?.invoke("Pivot put away")
    }

    private fun stepFlying() {
        if (flying.isEmpty()) return
        val dot = supplyDot() ?: return flying.clear()
        val tip = dot - Vec2(0f, SUPPLY_REACH)
        flying.removeAll { p ->
            p.centre.target = dot; p.centre.step(ApparatusConfig.STEP_SECONDS, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
            p.arm.shown.target = tip; p.arm.shown.step(ApparatusConfig.STEP_SECONDS, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
            (p.centre.value.distanceTo(dot) < 1f && p.arm.shown.value.distanceTo(tip) < 1f).also { if (it) onCue?.invoke(Cue(CueKind.SET_DOWN)) }
        }
    }

    /** Lets go of the piece in hand, where it is, without the finger lifting. */
    fun letGo() { if (pointerId >= 0) { drag = null; chain.inHand = null; movedFar = true; finish(cancel = true) } }

    /** A finished stroke, this view's px. */
    var onInk: ((points: List<PointF>) -> Unit)? = null
    /** A finished line of gears or a string: the parts of it on the page (one drawing, one undo). */
    var onLines: ((parts: List<List<PointF>>) -> Unit)? = null
    /** Something worth a word ("joined", "put away"). */
    var onSay: ((String) -> Unit)? = null
    /** A tip was let go where it can't be joined, and why. Without this it is only said. */
    var onRefuse: ((p: ChainPivot, why: String) -> Unit)? = null

    /** A pen stroke rode the rails: the rails it was handed along, in order. */
    var onRide: ((List<Int>) -> Unit)? = null
    /** A hand let go of the pieces (moved, met, parted, put away). */
    var onChanged: (() -> Unit)? = null

    var inkWidth = 2.5f * density
    var inkColour = 0xff1b1a17.toInt()

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val red = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 13f }
    private val path = Path()

    init { chain.onCue = { onCue?.invoke(it) } }
    private val dashes = DashPathEffect(floatArrayOf(3f, 4f), 0f)

    /** A piece or the pen in hand: the page under it holds still. */
    val inHand: Boolean get() = pointerId >= 0 || pressed()
    /** A changed press is down ([changed]). */
    var pressed: () -> Boolean = { false }

    // ---------- frames ----------

    private var running = false
    private var lastNs = 0L
    private var carry = 0f
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            val dt = if (lastNs == 0L) ApparatusConfig.STEP_SECONDS else ((now - lastNs) / 1e9f).coerceAtMost(0.1f)
            lastNs = now
            carry += dt
            if (slide?.frame(dt) == true) ride?.move(onLine(lastAt) + gone)
            while (carry >= ApparatusConfig.STEP_SECONDS) { chain.step(); stepFlying(); carry -= ApparatusConfig.STEP_SECONDS }
            together?.invoke()
            invalidate()
            if (chain.atRest() && flying.isEmpty() && pointerId < 0) { running = false; lastNs = 0L; carry = 0f }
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
        flying.clear(); velocity?.recycle(); velocity = null
        super.onDetachedFromWindow()
    }

    // ---------- touch ----------

    private var pointerId = -1
    private var drag: PivotChain.Drag? = null
    private var ride: PivotChain.PenRide? = null
    /** A finger or pen down on a linked pivot's number. */
    private var numbered: ChainPivot? = null
    /** A finger down on a link's red mark, or on a taut string: a tap there undoes it, or lets it loose. */
    private var unlinking: PivotChain.Link? = null
    private var loosening: ChainPivot? = null
    /** Where a dot was when it was pressed: a tap leaves it there. */
    private var dotAt = Vec2.Zero
    /** A piece just pulled from the supply: let go before it reaches the page, it goes straight back. */
    private var fresh: ChainPivot? = null

    private fun dp(x: Float, y: Float) = Vec2(x / density, y / density)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { velocity?.clear(); rideOff = Vec2.Zero }
        (velocity ?: android.view.VelocityTracker.obtain().also { velocity = it }).addMovement(e)
        changed?.invoke(e)?.let { return it }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val tool = e.getToolType(0)
                if (tool == MotionEvent.TOOL_TYPE_ERASER) return false
                val pen = tool == MotionEvent.TOOL_TYPE_STYLUS
                val at = dp(e.x, e.y)
                val page = pageRect()
                readHost()
                edge?.down()
                drag = null; ride = null; fresh = null; parting = null; numbered = null; unlinking = null; loosening = null; tapped = null; shelved = false; carrying = null
                val onPage = page?.contains(e.x, e.y) == true
                // a turned arm can end up off the page: only the page's part of a chain can be held
                val hit = chain.hit(at)?.takeIf { onPage || !pinned && !chain.linked(it.piece) }
                val sign = if (pen || !onPage) null else edge?.tap(at)
                when {
                    sign != null -> tapped = sign
                    shelf?.invoke(e.x, e.y, at)?.also { fresh = it; shelved = true; drag = chain.beginDrag(at); onCue?.invoke(Cue(CueKind.LIFT)) } != null -> {}
                    // from the supply: a new piece under the finger, its triangle pointing up
                    supplyRect()?.contains(e.x, e.y) == true -> {
                        val p = chain.add(at, angle = -HALF_PI_F)
                        fresh = p
                        drag = chain.beginDrag(at)
                        onCue?.invoke(Cue(CueKind.LIFT))
                    }
                    // the pen near the circle, an arrow's tip or the string of linked pieces draws, even on top of a dot
                    pen && onPage && chain.startLinkedRide(at).also { ride = it } != null -> {}
                    // the pen on an arrow that is inside out turns it from there
                    pen && onPage && chain.rideInside(at).also { ride = it } != null -> {}
                    // the dot first: the pen carries a piece too, unless it came down on a circle passing close by
                    hit?.part == PivotChain.Part.DOT && !(pen && onPage && (penDraws || chain.railBeats(hit.piece, at))) -> { drag = chain.beginDrag(at); dotAt = hit.piece.centre.target }
                    // the pen on a rail (over the page) draws along it
                    pen && onPage && chain.railAt(at) != null -> ride = chain.startRide(at)
                    hit?.part == PivotChain.Part.TRIANGLE -> drag = chain.beginDrag(at)
                    onPage && numberUnder(at) != null -> numbered = numberUnder(at)
                    onPage && tapOn?.invoke(at)?.also { tapped = it } != null -> {}
                    !pen && onPage && chain.linkAt(at) != null -> unlinking = chain.linkAt(at)
                    // a finger on a meeting's red line (not the pen, which draws through it)
                    !pen && (onPage || !pinned) && chain.jointAt(at) != null -> parting = chain.jointAt(at)
                    hit != null && !(pen && onPage && penDraws && hit.part == PivotChain.Part.DOT) -> drag = chain.beginDrag(at)
                    !pen && onPage && chain.stringAt(at) != null -> loosening = chain.stringAt(at)
                    // a finger on an arm carries the whole chain
                    !pen && onPage && chain.armAt(at)?.let { chain.carryWhole(it, at) }.also { carrying = it } != null -> {}
                    // a loose string: the pen's first touch sets how long it is
                    pen && onPage && chain.startLinkedRide(at, anywhere = true).also { ride = it } != null -> {}
                    else -> return false
                }
                if (drag == null && ride == null && parting == null && numbered == null && unlinking == null && loosening == null && tapped == null && carrying == null) return false
                dotSeen = drag?.let { d -> val c = chain.centre(chain.byId(d.piece.next).takeIf { d.part == PivotChain.Part.TRIANGLE } ?: d.piece); page?.contains(c.x * density, c.y * density) } != false
                hand?.began(drag)
                tipping?.began(drag.takeIf { !pen }, at)
                movedFar = false
                pointerId = e.getPointerId(0)
                downAt = PointF(e.x, e.y); lastAt = at
                ride?.let { slide?.began(it, at) }
                joinsAtDown = chain.joints().size
                linkedAtDown = chain.links().size
                foldedAtDown = drag?.piece?.folded ?: false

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
    private var parting: PivotChain.Joint? = null
    /** The pen never carries a dot: on one it does what it does on the page (an experiment). */
    var penDraws = false
    /** A tap on the dot of a pivot by itself sets it back as it came out (an experiment). */
    var tapSetsBack = false
    /** An arrow held to tip its triangle, while that is on. */
    var tipping: Tipping? = null
    /** A whole chain in a finger, by an arm or a red mark. */
    private var carrying: dev.voidfemme.hone.core.apparatus.Carry? = null
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop

    private fun move(at: Vec2) {
        lastAt = at
        val d = drag
        if (d != null) {
            // a press on the ring that hasn't gone anywhere yet leaves the speed as it is
            if (d.part == PivotChain.Part.RING && !movedFar) return
            if (tipping?.moved(at, movedFar) == true) return
            val was = d.piece.speed
            d.move(at)
            hand?.moved(d, at)
            if (d.part == PivotChain.Part.RING && movedFar && d.piece.speed != was) onRing?.invoke(d.piece.speed.value)
        }
        ride?.let { slide?.pen(onLine(at)); it.move(onLine(at) + gone) }
        together?.invoke()
        if (!movedFar) return
        // a red mark dragged, not tapped: the whole chain comes along
        if (carrying == null) (unlinking?.let { chain.byId(it.from) } ?: parting?.let { chain.byId(it.from) })?.let { p -> carrying = chain.carryWhole(p, dp(downAt.x, downAt.y)) }
        carrying?.move(pageRect()?.let { r -> Vec2(at.x.coerceIn(r.left / density, r.right / density), at.y.coerceIn(r.top / density, r.bottom / density)) } ?: at)
    }

    private fun finish(cancel: Boolean) {
        val flicked = !cancel && drag?.let { flicksHome(it, pointerId) } == true
        pointerId = -1
        hand?.lifted()
        tipping?.lifted(cancel)
        // the page went along: everything gets its new place first, and then the line goes in there
        val ended = ride != null && gone != Vec2.Zero
        if (ended) ride?.end()
        val went = if (ride != null) slide?.lifted() else null
        fun there(l: List<Vec2>) = went?.let { m -> l.map { m.out(it) } } ?: l
        val tap = tapped?.takeIf { !cancel && !movedFar } ?: onShelfTap?.takeIf { shelved && !cancel && !movedFar }
        tapped = null
        parting?.let { p ->
            // a tap on a meeting's red line: the two pieces part
            if (!cancel && !movedFar) { chain.part(p); onSay?.invoke("Meeting undone") }
            parting = null
        }
        if (!cancel && !movedFar) {
            numbered?.let { onNumberTap?.invoke(it) }
            unlinking?.let { chain.part(it); onSay?.invoke("Unlinked") }
            loosening?.let { chain.loosen(it); onSay?.invoke("The string is loose: the pen's next touch sets its length") }
        }
        numbered = null; unlinking = null; loosening = null; carrying = null
        val d0 = drag
        if (d0 != null && d0.part == PivotChain.Part.DOT && d0.piece !== fresh && !cancel && !movedFar && chain.isGear(d0.piece)) {
            // a tap on a linked pivot's dot turns it the other way
            chain.moveDot(d0.piece, dotAt)
            chain.flip(d0.piece)
            onSay?.invoke(if (d0.piece.reverse) "Turns against the first pivot" else "Turns with the first pivot")
        } else if (d0 != null && d0.part == PivotChain.Part.DOT && d0.piece !== fresh && !cancel && !movedFar && chain.inRods(d0.piece)) {
            chain.moveDot(d0.piece, dotAt)
            onSay?.invoke(chain.turnHold(d0.piece) + ".")
        } else if (tapSetsBack && d0 != null && d0.part == PivotChain.Part.DOT && d0.piece !== fresh && !cancel && !movedFar && chain.canSetBack(d0.piece)) {
            chain.moveDot(d0.piece, dotAt)
            if (chain.setBack(d0.piece)) onSay?.invoke("Back as it came out")
        }
        else if (d0 != null && d0.part == PivotChain.Part.TRIANGLE && !cancel && !movedFar) chain.joints().firstOrNull { it.pole != null && d0.piece.touch == it.to && it.at.distanceTo(chain.tip(d0.piece)) < 1f }.let { it ?: if (chain.pulls) chain.meetingUnderTip(d0.piece) else null }?.let {
            // an ellipse's second arrow never leaves the red line it is joined at, so a tap there is a tap on that; so is one on a tip that sits on a meeting
            chain.part(it); onSay?.invoke("Meeting undone")
        }
        onRing?.invoke(null)
        // the ring moves no piece; an arrow on a dot moves that dot
        val moved = d0?.takeIf { it.part != PivotChain.Part.RING }?.let { d -> d.piece.takeIf { d.part == PivotChain.Part.DOT } ?: chain.byId(d.piece.next) ?: d.piece }
        if (d0 != null && moved != null) d0.let { d ->
            // the arrow of a pin out of sight was turned: the pin stays where it is
            val stays = pinned && d.part == PivotChain.Part.TRIANGLE && !dotSeen && d.piece !== fresh
            val c = chain.centre(moved, target = true)
            val cx = c.x * density; val cy = c.y * density
            val page = pageRect()
            val overSupply = storageArea()?.contains(cx, cy) == true || supplyRect()?.contains(cx, cy) == true
            val offPage = page == null || !page.contains(cx, cy)
            if (!stays) when {
                // carried back (or a new one never reached the page): it goes back in the supply
                overSupply && moved === d.piece || (d.piece === fresh && offPage) || cancel && d.piece === fresh -> {
                    chain.remove(d.piece.id)
                    if (d.piece !== fresh) onSay?.invoke("Pivot put away")
                    onCue?.invoke(Cue(CueKind.SET_DOWN))
                }
                flicked -> flyHome(d.piece)
                // let go off the page : it comes back onto the edge of the page
                offPage && page != null -> {
                    chain.moveDot(moved, Vec2(cx.coerceIn(page.left, page.right) / density, cy.coerceIn(page.top, page.bottom) / density))
                }
            }
            if (d.part == PivotChain.Part.TRIANGLE && chain.joints().size > joinsAtDown) onSay?.invoke("Joined: the pen carries on from one arc to the next here")
            if (d.part == PivotChain.Part.TRIANGLE && !cancel) { if (movedFar && chain.joints().size < joinsAtDown && chain.links().size == linkedAtDown) onSay?.invoke("Pulled apart") else sayLink(d.piece) }
        }
        ride?.takeIf { it !is PivotChain.Ride }?.let { r ->
            if (!cancel && movedFar) (linesOnPage(there(r.points)) + r.more.flatMap { linesOnPage(there(it)) }).takeIf { it.isNotEmpty() }?.let { onLines?.invoke(it) }
            if (!cancel && (r as? PivotChain.GearRide)?.full == true) onSay?.invoke("That's as long as one line can be. Lift and start again to go on")
            if (!ended) r.end()
            if (!cancel && movedFar) onRide?.invoke(r.path)
        }
        (ride as? PivotChain.Ride)?.let { r ->
            if (!ended) r.end()
            if (!cancel && r.points.size >= 2) onInk?.invoke(there(r.points).map { PointF(it.x * density, it.y * density) })
            if (!cancel && r.points.size >= 2) onRide?.invoke(r.path.toList())
        }
        drag = null; ride = null; fresh = null; parting = null; chain.inHand = null
        shelved = false
        chain.reachMatch?.clear()
        wet.clear(); for (w in wets) w.clear()
        wake()
        onChanged?.invoke()
        tap?.invoke()
    }

    /** [p]'s speed typed in. */
    fun typeSpeed(p: ChainPivot, typed: dev.voidfemme.hone.core.apparatus.Speed.Typed) {
        if (chain.byId(p.id) !== p || !chain.isGear(p)) return
        chain.setSpeed(p, typed)
        chain.gearsOf(chain.leadOf(p))?.let { g ->
            onSay?.invoke(when (val t = g.turns) {
                null -> "Speed ${p.speed.label}: the curve takes more than ${PivotChain.MOST_TURNS} turns to close"
                1L -> "Speed ${p.speed.label}: the curve closes in one turn"
                else -> "Speed ${p.speed.label}: the curve closes in $t turns"
            })
        }
        wake()
        onChanged?.invoke()
    }

    /** Whether a pen at [at] (this view's px) turns linked pieces that the apparatus leads: on its circle or a later arrow's tip. */
    fun leadsUnder(at: PointF): Boolean = (chain.hostNext != null || chain.racks) && chain.gripAt(dp(at.x, at.y))?.lead?.let { it.id == chain.hostNext || chain.winds(it) } == true

    /** How many links there were, and whether the piece in hand was folded, when this drag began. */
    private var linkedAtDown = 0
    private var foldedAtDown = false

    private fun sayLink(p: ChainPivot) {
        val string = chain.linked(p) && chain.isString(chain.leadOf(p))
        when {
            chain.links().size > linkedAtDown || p.folded != foldedAtDown && chain.linked(p) -> onSay?.invoke(
                if (chain.inRods(p)) "Two tips on one dot: the arms are rods now. Pull any moving dot or tip with the pen"
                else if (chain.winds(p)) "Linked: slide the red dot between its walls with the pen, and it winds a spiral"
                else if (string) "A string round the dots: touch the page with the pen to set its length"
                else "Linked: go round the first circle with the pen, or pull any arrow's tip, and the last arrow draws")
            else -> chain.refusal(p)?.let { why -> onRefuse?.invoke(p, why) ?: onSay?.invoke(why) }
                ?: if (chain.pulls && chain.links().size < linkedAtDown) onSay?.invoke("Pulled apart") else {}
        }
    }

    /** The linked pivot whose number is under [at], or null. */
    internal fun numberAt(at: Vec2) = numberUnder(at)
    /** From [at] to the supply, or null. */
    internal fun homeFrom(at: Vec2): Vec2? = supplyDot()?.let { it - at }
    private fun numberUnder(at: Vec2): ChainPivot? = chain.pivots.lastOrNull { p ->
        chain.isGear(p) && chain.numberAt(p).let { n -> kotlin.math.abs(at.x - n.x) <= NUMBER_HIT_X && kotlin.math.abs(at.y - n.y) <= NUMBER_HIT_Y }
    }

    /**
     * [pts] (dp) in px, cut where the line leaves the page: the pen's ink stops at the edge and goes
     * on where it comes back. A very long line comes in several pieces, end to end.
     */
    private fun linesOnPage(pts: List<Vec2>): List<List<PointF>> {
        val page = paperRect() ?: return emptyList()
        val box = floatArrayOf(page.left / density, page.top / density, page.right / density, page.bottom / density)
        return PageCut.cut(pts, box[0], box[1], box[2], box[3], PIECE).map { l -> l.map { PointF(it.x * density, it.y * density) } }
    }

    /** Every piece back in the supply. */
    fun putAllAway() { chain.clear(); invalidate() }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        val t = Ui.theme
        body.color = HexColor.withAlpha(t.text, 0xff)
        hair.color = body.color
        red.color = t.signal
        val save = canvas.save()
        canvas.scale(density, density)
        drawSupply(canvas)
        if (chain.pivots.isNotEmpty()) {
            // rails and meetings only over the page; the pieces themselves wherever they are carried
            val page = pageRect()
            val clip = canvas.save()
            if (page != null) canvas.clipRect(page.left / density, page.top / density, page.right / density, page.bottom / density)
            canvas.translate(-gone.x, -gone.y)
            drawRails(canvas)
            drawRide(canvas)
            canvas.restoreToCount(clip)
            // the page's edge cuts a linked chain's arms: they can turn out past it
            val arms = canvas.save()
            if (page != null) canvas.clipRect(page.left / density, page.top / density, page.right / density, page.bottom / density)
            canvas.translate(-gone.x, -gone.y)
            fun cut(p: ChainPivot) = chain.linked(p) || pinned && !holds(p)
            for (p in chain.pivots) if (cut(p)) drawPiece(canvas, p)
            drawLinkMarks(canvas)
            if (pinned) drawMeetings(canvas)
            canvas.restoreToCount(arms)
            for (p in chain.pivots) if (!cut(p)) drawPiece(canvas, p)
            if (!pinned) drawMeetings(canvas)
        }
        for (p in flying) drawPiece(canvas, p)
        over?.let { val o = canvas.save(); canvas.translate(-gone.x, -gone.y); it(canvas); canvas.restoreToCount(o) }
        edge?.draw(canvas)
        canvas.restoreToCount(save)
    }

    /** Where the red dot of the piece waiting in the supply is, dp. */
    private fun supplyDot(): Vec2? = supplyRect()?.let { w -> Vec2(w.centerX() / density, w.centerY() / density + (PivotChain.TRIANGLE_LENGTH + 6f) / 2f) }

    /** One piece waiting in the supply: a dot over its triangle, like the ones on the page. */
    private fun drawSupply(canvas: Canvas) {
        val w = supplyRect() ?: return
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

    /** Paints the thin lines in a colour of its own; null: the words' colour, faint. */
    var guides: Guides? = null
    private fun guide(alpha: Int) { guides?.dress(hair, alpha) ?: run { hair.alpha = alpha } }
    private fun solid() { if (hair.shader != null) hair.shader = null; hair.alpha = 0xff; if (guides != null) hair.color = body.color }

    private fun drawRails(canvas: Canvas) {
        hair.strokeWidth = 0.6f
        hair.pathEffect = dashes
        guide(0x38)
        val riding = ride?.on
        for (p in chain.pivots) {
            val c = p.centre.value
            if (p.id == riding || p.folded || chain.linked(p)) continue
            if (p.guest?.let { !it.joined || it.showsCircle } == true) continue
            if (chain.leans(p)) { (chain.railOf(p.id) as? dev.voidfemme.hone.core.apparatus.Coil)?.let { drawRail(canvas, it) }; continue }
            canvas.drawCircle(c.x, c.y, chain.radius(p), hair)
        }
        // the apparatus's rail, once a piece hangs off it (in compass mode the apparatus shows its own circle already)
        if (chain.hostJoined && !hostShowsRail()) chain.host?.let { if (riding != PivotChain.HOST) drawRail(canvas, it) }
        hair.pathEffect = null
        drawChains(canvas)
        // the rail the pen is on, a little firmer
        riding?.takeIf { ride is PivotChain.Ride }?.let { chain.railOf(it) }?.let { r ->
            guide(0x60)
            drawRail(canvas, r)
        }
        solid()
    }

    private fun drawRail(canvas: Canvas, r: PivotChain.Rail) = when (r) {
        is PivotChain.Rail.Circle -> canvas.drawCircle(r.c.x, r.c.y, r.r, hair)
        is PivotChain.Rail.Line -> canvas.drawLine(r.a.x, r.a.y, r.b.x, r.b.y, hair)
        is dev.voidfemme.hone.core.apparatus.Coil -> {
            path.reset()
            r.outline().forEachIndexed { i, q -> if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
            canvas.drawPath(path, hair)
        }
        // its own line is on the page already
        is dev.voidfemme.hone.core.apparatus.Track -> {}
    }

    /** Over the triangles that meet there, so it shows. */
    private fun drawMeetings(canvas: Canvas) {
        // each meeting: a short red line across the rails, along the line through both dots (the line the pen crosses)
        solid()
        hair.color = red.color
        hair.strokeWidth = 1f
        for (j in chain.joints()) {
            val from = j.pole ?: chain.byId(j.from)?.centre?.value ?: continue
            val d = (j.at - from).normalized()
            if (d == Vec2.Zero) continue
            val a = j.at - d * MEETING_HALF; val b = j.at + d * MEETING_HALF
            canvas.drawLine(a.x, a.y, b.x, b.y, hair)
        }
        hair.color = body.color
    }

    /** Each linked chain's guides: what it will draw, the circle the pen goes round, the rings. */
    private fun drawChains(canvas: Canvas) {
        for (lead in chain.leads()) {
            hair.strokeWidth = 0.75f
            if (chain.isString(lead)) {
                val s = chain.string(lead) ?: continue
                guide(0x50)
                hair.pathEffect = dashes
                path.reset()
                s.outline.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                canvas.drawPath(path, hair)
                hair.pathEffect = null
                // taut round the pins and the pen
                (ride as? PivotChain.StringRide)?.takeIf { it.lead === lead }?.let { r ->
                    val loop = StringLoop.hull(chain.pins(lead) + r.at)
                    path.reset()
                    loop.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                    path.close()
                    guide(0xc0)
                    canvas.drawPath(path, hair)
                }
                continue
            }
            val gears = chain.allGears(lead); if (gears.isEmpty()) continue
            // the preview: only every other step of the curve, which is the dashes (and quicker than dashing a long path)
            guide(0x50)
            gears.forEachIndexed { i, g -> canvas.drawLines(preview(lead, g, i), hair) }
            val turning = (ride as? PivotChain.GearRide)?.lead === lead
            if (lead.machine != null && lead.id != chain.hostNext || chain.racked(lead)) {} else if ((lead.id != chain.hostNext || !hostShowsRail()) && lead.guest?.showsCircle != true) chain.leadCircle(lead)?.let {
                hair.pathEffect = dashes
                guide(if (turning) 0x80 else 0x48)
                canvas.drawCircle(it.c.x, it.c.y, it.r, hair)
                hair.pathEffect = null
            }
            hair.strokeWidth = 1f
            guide(0x60)
            for (p in chain.turnedBy(lead)) if (chain.isGear(p)) p.centre.value.let { canvas.drawCircle(it.x, it.y, chain.ring(p), hair) }
        }
    }

    private class Shown(val key: List<Float>, val lines: FloatArray)
    private val previews = HashMap<Pair<Int, Int>, Shown>()

    /** The curve's dashes, worked out again only when an arm, a speed or a place has changed. */
    private fun preview(lead: ChainPivot, gears: PivotChain.Gears, way: Int): FloatArray {
        val had = previews[lead.id to way]
        // while the pen turns it the arms move but the curve doesn't
        if (had != null && (ride as? PivotChain.GearRide)?.lead === lead) return had.lines
        val key = ArrayList<Float>()
        chain.leadCircle(lead)?.let { key += it.c.x; key += it.c.y; key += it.r; key += it.mark?.x ?: 0f; key += it.mark?.y ?: 0f }
        chain.host?.takeIf { chain.racked(lead) }?.let { h -> (h as? PivotChain.Rail.Line)?.let { key += it.a.x; key += it.a.y; key += it.b.x; key += it.b.y; key += it.mark?.x ?: 0f; key += it.mark?.y ?: 0f } }
        for (p in chain.turnedBy(lead)) { p.machine?.let { key += it.hashCode().toFloat() }; key += chain.angle(p); key += chain.radius(p); key += p.speed.num.toFloat(); key += if (p.reverse) -p.speed.den.toFloat() else p.speed.den.toFloat() }
        if (had?.key == key) return had.lines
        val c = gears.curve()
        val n = c.size / 2 - 1
        val out = FloatArray((n + 1) / 2 * 4)
        var o = 0
        for (k in 0 until n step 2) { out[o++] = c[2 * k]; out[o++] = c[2 * k + 1]; out[o++] = c[2 * k + 2]; out[o++] = c[2 * k + 3] }
        previews[lead.id to way] = Shown(key, out)
        return out
    }

    /** Half way along each linked arm, a short red line across it: a finger's tap there undoes the link. */
    private fun drawLinkMarks(canvas: Canvas) {
        if (guides != null) solid()
        hair.color = red.color
        hair.strokeWidth = 1.5f
        for (l in chain.links()) {
            val n = (l.b - l.a).normalized().perpendicular() * LINK_HALF
            canvas.drawLine(l.at.x - n.x, l.at.y - n.y, l.at.x + n.x, l.at.y + n.y, hair)
        }
        hair.color = body.color
    }

    /** A linked pivot's spin, a round arrow hugging its dot, and its speed beside it. */
    private fun drawSpin(canvas: Canvas, p: ChainPivot) {
        val c = p.centre.value
        val at = chain.numberAt(p)
        val r = p.dot + 4f
        // on the number's side of the dot, where there are no arrows
        val mid = (at - c).angle()
        val sweep = if (p.reverse) -1f else 1f
        solid()
        hair.strokeWidth = 1.25f
        val from = mid - sweep * SPIN_HALF
        canvas.drawArc(c.x - r, c.y - r, c.x + r, c.y + r, Math.toDegrees(from.toDouble()).toFloat(), Math.toDegrees((2 * SPIN_HALF * sweep).toDouble()).toFloat(), false, hair)
        val end = mid + sweep * SPIN_HALF
        val tip = c + Vec2.fromAngle(end) * r
        val way = Vec2.fromAngle(end).perpendicular() * sweep
        val out = Vec2.fromAngle(end) * 3f
        path.reset()
        val head = tip + way * 5f
        path.moveTo(head.x, head.y); path.lineTo(tip.x + out.x, tip.y + out.y); path.lineTo(tip.x - out.x, tip.y - out.y); path.close()
        canvas.drawPath(path, body)
        if (ride != null) return
        number.color = body.color
        number.typeface = Ui.sans
        canvas.drawText(p.speed.label, at.x, at.y - (number.ascent() + number.descent()) / 2f, number)
    }

    /** The line being drawn. What won't change is painted once, onto [wet]; only its end is drawn each frame. */
    private fun drawRide(canvas: Canvas) {
        val r = ride ?: return
        val pts = r.points
        if (pts.size < 2) return
        val far = gone
        if (slide?.riding == true) { val x = far.x * density + width / 2f; val y = far.y * density + height / 2f; wet.roam(x, y); for (w in wets) w.roam(x, y) }
        // the other tips that draw at the same time
        r.more.forEachIndexed { i, l ->
            if (l.size < 2) return@forEachIndexed
            while (wets.size <= i) wets += WetInk()
            val done = (l.size - 1).coerceAtLeast(0)
            wets[i].add(l, done, density, inkWidth)
            canvas.save(); canvas.scale(1f / density, 1f / density); wets[i].draw(canvas, inkColour); canvas.restore()
            ink.color = inkColour; ink.strokeWidth = inkWidth / density
            canvas.drawLine(l[done - 1].x, l[done - 1].y, l[done].x, l[done].y, ink)
        }
        wet.add(pts, r.settled, density, inkWidth)
        canvas.save()
        canvas.scale(1f / density, 1f / density)
        wet.draw(canvas, inkColour)
        canvas.restore()
        ink.color = inkColour
        ink.strokeWidth = inkWidth / density
        path.reset()
        val from = (r.settled - 1).coerceAtLeast(0)
        path.moveTo(pts[from].x, pts[from].y)
        for (k in from + 1 until pts.size) path.lineTo(pts[k].x, pts[k].y)
        canvas.drawPath(path, ink)
    }
    private val wet = WetInk()
    private val wets = ArrayList<WetInk>()

    private val ringed = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.75f }

    private fun drawPiece(canvas: Canvas, p: ChainPivot) {
        val c = p.centre.value
        // an apparatus shows itself
        if (p.guest != null) { if (chain.isGear(p)) drawSpin(canvas, p); return }
        run {
            val tri = chain.triangle(p)
            // the reach: a hairline from the dot to the triangle's base
            val base = if (p.folded) c else (tri[1] + tri[2]) * 0.5f
            hair.strokeWidth = 0.75f
            guide(0x73)
            canvas.drawLine(c.x, c.y, base.x, base.y, hair)
            solid()
            path.reset()
            path.moveTo(tri[0].x, tri[0].y); path.lineTo(tri[1].x, tri[1].y); path.lineTo(tri[2].x, tri[2].y); path.close()
            canvas.drawPath(path, body)
        }
        // a circle as small as the dot: a ring, to see it through
        if (p.inside && chain.radius(p) < PivotChain.DOT_RADIUS + 1f) { ringed.color = red.color; canvas.drawCircle(c.x, c.y, PivotChain.DOT_RADIUS + 1f, ringed); canvas.drawCircle(c.x, c.y, 0.75f, red) }
        else canvas.drawCircle(c.x, c.y, PivotChain.DOT_RADIUS, red)
        if (chain.isGear(p)) drawSpin(canvas, p)
    }

    companion object {
        /** From the dot of the piece in the supply to its arrow's tip, dp. */
        const val SUPPLY_REACH = PivotChain.TRIANGLE_LENGTH + 6f + PivotChain.DOT_RADIUS
        /** Half the length of a meeting's red line, dp. */
        const val MEETING_HALF = 12f
        /** Half the length of a link's red mark, dp. */
        const val LINK_HALF = 6f
        /** Half the round arrow's sweep, radians. */
        const val SPIN_HALF = 1.9f
        /** How far from a number's middle a tap still counts, dp. */
        const val NUMBER_HIT_X = 20f
        const val NUMBER_HIT_Y = 14f
        /** The most points in one stroke of a drawn line: a longer one is several strokes of one drawing. */
        const val PIECE = 4000
    }
}
