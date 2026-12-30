package dev.voidfemme.hone.core.apparatus

import dev.voidfemme.hone.core.apparatus.ApparatusConfig as Cfg

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class Mode(val title: String, val hint: String) {
    A("STATE A", "Compact storage · drag the red pivot out"),
    B("STATE B", "Free, closed · pull a bar or drag the triangle"),
    B1("STATE B.1", "Deployed caliper · push a bar to the border to anchor"),
    C("STATE C", "One anchor · swing the pivot; pull the anchored bar in to release"),
    D("STATE D", "Two anchors · slide the carriage between the hinges"),
    CURSOR("CURSOR", "Text cursor · drag to place it, tap it to bring the apparatus back"),
}

enum class DragTarget { PIVOT, BAR0, BAR1, TRIANGLE }

/** A leg out further than this (dp) shows the measuring line, which is then a handle too. */
private const val LINE_SHOWS_AT = 2f

enum class TriangleGesture {
    /** Touch/mouse, still under the 10 dp threshold. */
    UNDECIDED,
    RADIAL,
    ROTATIONAL,
    /** State B.1, touch/mouse: the whole assembly rotates around the pivot. */
    ASSEMBLY,
    /** Stylus: radius locked, rotates around the pivot. */
    STYLUS,
}

class Bar(val index: Int) {
    val ext = Follower()
    var anchored = false
        internal set
    var hinge = Vec2.Zero
        internal set
    var side: Side? = null
        internal set
    /** Keeps the anchored bar at the same height along the wall as it was when it landed. */
    var tangentOffset = Vec2.Zero
        internal set
}

/**
 * Classifies a touch/mouse triangle drag (§9). Returns UNDECIDED until the drag passes [threshold].
 * [radialDir] is the unit vector from the red pivot outward.
 */
fun classifyTriangleGesture(
    delta: Vec2,
    radialDir: Vec2,
    threshold: Float = Cfg.GESTURE_THRESHOLD,
    ratio: Float = Cfg.TANGENT_RATIO,
): TriangleGesture {
    if (delta.length() < threshold) return TriangleGesture.UNDECIDED
    val radial = abs(delta.dot(radialDir))
    val tangential = abs(delta.dot(radialDir.perpendicular()))
    return if (radial < 1e-3f || tangential > ratio * radial) TriangleGesture.ROTATIONAL else TriangleGesture.RADIAL
}

/**
 * The mechanical engine. Input sets targets; [step] moves the real values toward them and records ink.
 * No Compose in here, so it can be unit tested and reused on another platform.
 */
class ApparatusEngine {
    var bounds: WorkspaceBounds? = null
        private set
    var kin = ApparatusKinematics(ApparatusDims(1f))
        private set
    val dims get() = kin.dims

    var mode = Mode.A
        private set

    val pivot = Vec2Follower()
    val angle = AngleFollower(0f)
    val bars = listOf(Bar(0), Bar(1))
    val triExt = Follower()
    val triAngle = AngleFollower(HALF_PI_F)
    val unfold = Follower()

    /**
     * The red measuring tips: 0 = tucked inside the legs' feet, 1 = slid out
     * below them. They come out once the calipers count as open ([outerFacesMarked]) and go
     * back in when the legs close or fold. Critically damped: no bounce.
     */
    val tipMarks = Follower()

    /**
     * The whole apparatus's size against its stored size (1 = the size that fits storage). Two
     * fingers on the calipers squeeze or pull it smaller or bigger ([beginResize]); it goes back
     * to 1 as it folds away into storage.
     */
    val scale = Follower(1f)
    private var builtScale = 1f

    /** State C: the fixed distance from the hinge to the pivot. */
    var swingRadius = 0f
        private set

    val ink = InkModel()

    /**
     * Compass mode's second line: while the pen on the red ring draws, the
     * triangle's tip draws the same movement as a duplicate. Kept apart from [ink] because the
     * two lines are drawn at the same time.
     */
    val tipInk = InkModel()

    /**
     * Hosts with no text to put a caret in turn this off: a tap on the red
     * dot then does nothing there. The red dot is never given another job.
     */
    var cursorEnabled = true

    /**
     * Where a tap puts the apparatus away, and where the cursor comes back to: folded in the middle
     * of the page (the document), or, turned off, home to its storage (for hosts
     * that need the middle of the page clear).
     */
    var parkOnPage = true

    /**
     * Out of its storage it is always open. A tap on the red dot slides the legs and the arrow in and leaves it
     * where it stands, and one let go on its way home opens there. It folds only as it goes into storage. Off (the default), a tap folds it on the page.
     */
    var staysOpen = false

    /** Pages that have nowhere to keep the apparatus's lines turn this off: the pen on it then draws nothing. */
    var drawsInk = true

    /**
     * How far (dp) a leg on a wall, or its measuring line, must be pulled in before the leg lets
     * go. The setting wall-pull sets it.
     */
    var wallReleasePull = Cfg.ANCHOR_RELEASE_PULL

    /**
     * A flick of the red dot toward storage at least this fast (dp a second) sends the apparatus
     * home; 0 turns flicking off. The setting flick-home sets it.
     */
    var flickHomeSpeed = Cfg.FLICK_HOME_SPEED

    /** How many times a flick has sent it home (the tutorial watches this). */
    var homeFlicks = 0L
        private set

    // Where experiments connect. Each is null or off until its switch is turned on, and then
    // everything is as it was without it (see Feels.kt).
    /** A tap folds the apparatus where it stands, not in the middle of the page. */
    var foldsInPlace = false
    /** The same clicks at every reach. */
    var evenClicks: EvenClicks? = null
    /** A clear change of direction changes pull to turn, or back. */
    var changeOfMind: ChangeOfMind? = null
    /** A pulled arrow clicks at other circles' reaches. */
    var reachMatch: ReachMatch? = null
    /** It is a piece of a chain, joined to others ([Guest]): the pen that carries it doesn't draw. */
    var quiet = false
    /** After every move of the hand on it. */
    var moved: (() -> Unit)? = null
    /** A tap on the red dot, out on the page: true when that did something else than slide everything in. */
    var tapped: (() -> Boolean)? = null
    /** A finger wants the arrow's tip there: whether it goes right there, out of its steps. */
    var tipPull: ((want: Vec2) -> Boolean)? = null
    /** A place on the page that the arrow's tip carried there settles on ([PageMark]), or null. */
    var aims: ((Vec2) -> Vec2?)? = null
    /** With a foot on a wall, whether its arrow is joined to something ([Guest]): then it isn't locked up the bars, and stays as it is. */
    var arrowJoined: (() -> Boolean)? = null
    private val arrowFree get() = arrowJoined?.invoke() == true
    /**
     * Circles smaller than the triangle ([PivotChain.small]): from rest the arrow can be pushed further in. Let go there, its
     * triangle turns to the far side of its tip, and from there the tip goes on in to the red dot.
     */
    var small = false
    /** Its arrow's tip is on a dot or another tip, and stays there. */
    var tipHeld: (() -> Boolean)? = null
    /** A finger has some part of it. */
    internal val inFinger get() = drag?.let { it.device != InputDevice.STYLUS } == true
    /** Off a wall the legs are as they were on it: turned clear of an arrow whose tip stays where it is. */
    internal fun legsClear() { val p = targetPose(); val q = keepClear(p); if (q.angle != p.angle) angle.target = normalizeAngle(q.angle) }
    /** Its arrow's tip is on a dot, which says how long it is. */
    var tipOn: (() -> Boolean)? = null
    var inside = false
        private set
    private var insideShown = 0f
    /** The arrow is out, or in so far that it is a compass for a small circle. */
    val arrowOut get() = triExt.target >= Cfg.TRIANGLE_OUT || small && triExt.target <= -Cfg.TRIANGLE_OUT
    /** The least [triExt] can be: the tip all but on the dot. */
    internal val shortestExt get() = PivotChain.SHORTEST - kin.triBase(1f) - dims.triHeight
    private fun turnInside(dt: Float) {
        if (!small && !inside && insideShown == 0f) return
        if (drag?.target != DragTarget.TRIANGLE) inside = small && triExt.target <= -Cfg.TRIANGLE_OUT && tipOn?.invoke() != true
        val to = if (inside) 1f else 0f
        insideShown = if (abs(to - insideShown) < 0.01f) to else insideShown + (to - insideShown) * (dt * 20f).coerceAtMost(1f)
    }
    /**
     * The arrow at rest is level with the legs' red tips, on their side of the dot, on walls too; carried to that line it clicks
     * onto it ([onLevel]). Between open legs the pen on it rules that line. The red tips settle on [stuff] as well.
     */
    var level = false
        set(v) { if (v != field) { field = v; kin = ApparatusKinematics(ApparatusDims(kin.dims.scale, v)) } }
    var onLevel: (() -> Unit)? = null
    /** Places that aren't on the page for the red tips to settle on: the pivots'. */
    var stuff: (() -> List<Vec2>)? = null
    /** While the dot is in the middle, a leg pulled out or in takes the other along; a finger sliding the dot clicks into the middle ([onMiddle]). */
    var together = false
    var onMiddle: (() -> Unit)? = null
    private var inMiddle = false
    /** Its open legs are a ruler: the red dot runs on the line between them, and a pen on it draws that line. */
    var rules = false
    /** With no foot on a wall it lies on the page, which can be moved under it, also out of sight ([ApparatusPin]). */
    var roams = false
    /** Part of it was out of sight when it was last taken hold of: the page's edge doesn't hold it back then. */
    var reachesOut = false
        private set
    /** Taken back into sight, or no longer able to be out of it. */
    fun allInSight() { reachesOut = false }
    private val loose get() = reachesOut && roams && bars.none { it.anchored }

    private var drag: DragSession? = null
    private var inkSource: InkSource? = null

    val dragTarget: DragTarget? get() = drag?.target
    val dragDevice: InputDevice? get() = drag?.device
    val gesture: TriangleGesture? get() = drag?.gesture

    /** Legs that have let go of a wall by being pulled in, ever; [lineReleases] of them by their measuring line (the tutorial counts these). */
    var wallReleases = 0L
        private set
    var lineReleases = 0L
        private set

    private enum class InkSource { PIVOT, TIP }

    private class DragSession(
        val target: DragTarget,
        val device: InputDevice,
        var mode: Mode,
        var startPointer: Vec2,
        var grabOffset: Vec2,
        var startPivot: Vec2,
        var startAngle: Float,
        var startTriAngle: Float,
        var startTriExt: Float,
        var startExt0: Float,
        var startExt1: Float,
        var gesture: TriangleGesture?,
    ) {
        /** Furthest the pointer has been from where it went down. Under TAP_SLOP at release = a tap. */
        var travel = 0f
        /** The press was on a leg's measuring line, not on the leg itself. */
        var onLine = false
        /** The pen is on the arrow, and rules with its tip ([rulesLevel]). */
        var byTip = false
        /** [rules]: whether the finger on the dot slides it between the legs, or carries it all; null: not clear yet. */
        var slides: Boolean? = null

        /** [together]: how far out the other leg was before this one took it along. */
        var alone: Float? = null

        fun startExt(i: Int) = if (i == 0) startExt0 else startExt1
    }

    // ------------------------------------------------------------------
    // Poses
    // ------------------------------------------------------------------

    fun targetPose() = withCursor(Pose(
        pivot.target, angle.target, triAngle.target, triExt.target,
        bars[0].ext.target, bars[1].ext.target, unfold.target, inside = if (inside) 1f else 0f,
    ))

    fun currentPose() = keepClear(withCursor(Pose(
        pivot.value, angle.value, triAngle.value, triExt.value,
        bars[0].ext.value, bars[1].ext.value, unfold.value, opening = unfold.target >= 0.5f, inside = insideShown,
    )))

    // ------------------------------------------------------------------
    // Triangle / bar clearance
    // ------------------------------------------------------------------

    /** The air the triangle must keep from each bar, at this pose's size. */
    fun requiredGap(pose: Pose) = dims.triBarGap * pose.size

    /** Smallest distance from the triangle to either bar (0 = touching or crossing). */
    fun triangleClearance(pose: Pose): Float {
        val tri = kin.triangleVertices(pose)
        return (0..1).minOf { polygonDistance(tri, barPolygon(it, pose)) }
    }

    fun clearsBars(pose: Pose): Boolean {
        val need = requiredGap(pose) - 0.01f
        val tri = kin.triangleVertices(pose)
        val bar0 = barPolygon(0, pose); val bar1 = barPolygon(1, pose)
        // Quick yes: boxes around the parts can't be nearer than the parts, so boxes well apart settle it
        // without the full polygon distance (most poses while the apparatus is handled are nowhere near).
        if (boxGap(tri, bar0) >= need + CLEAR_SLACK && boxGap(tri, bar1) >= need + CLEAR_SLACK) return true
        return minOf(polygonDistance(tri, bar0), polygonDistance(tri, bar1)) >= need
    }

    /**
     * Safety net for what is drawn and hit-tested: the followers move on separate springs, so for a
     * frame or two (folding home, entering or leaving cursor mode, a bar letting go of a wall) the
     * triangle could swing through a bar. If it would, turn it back toward straight down, relative to
     * the bars, until it has its gap again; failing that, pull it in. Targets are validated separately,
     * so at rest this never changes anything.
     */
    private fun keepClear(p: Pose): Pose {
        // a pen on its way along the line between open legs goes on over them, to their tips
        if (rules && bars.any { it.ext.target < 0f || it.ext.value < -0.01f }) return p
        // on a wall the legs can't turn out of the way of a joined arrow, and where that ends is not up to them
        if (bars.any { it.anchored } && arrowFree || clearsBars(p)) return p
        val rel = angleDelta(p.angle, p.triAngle)
        val toHome = angleDelta(rel, HALF_PI_F)
        // its tip is on something: that stays true, and the legs turn out of the way
        if (tipHeld?.invoke() == true) {
            for (k in 1..90) p.copy(angle = p.angle - toHome * k / 90f).let { if (clearsBars(it)) return it }
            return p.copy(angle = p.angle - toHome)
        }
        for (k in 1..90) {
            val cand = p.copy(triAngle = p.angle + rel + toHome * k / 90f)
            if (clearsBars(cand)) return cand
        }
        val home = p.copy(triAngle = p.angle + HALF_PI_F)
        var e = p.triExt
        while (e > 0f) {
            e = max(0f, e - 1f)
            val cand = home.copy(triExt = e)
            if (clearsBars(cand)) return cand
        }
        return home.copy(triExt = 0f)
    }

    val anchoredCount get() = bars.count { it.anchored }

    val ringHollow: Boolean
        // settled on a crossing the dot opens into a ring, to show what it is on
        get() = if (compass || snapped != null) true else when (visualMode) {
            Mode.C, Mode.D -> cursorT < 0.4f
            Mode.B1 -> drag?.device == InputDevice.STYLUS
            else -> false
        }

    /** The mode to draw as: while cursor mode is animating, the state it came from, so lines and rings fade instead of popping. */
    val visualMode: Mode get() = if (mode == Mode.CURSOR) cursorFrom else mode

    /** Technical lines and labels fade out over the first quarter of the cursor animation. */
    val techFade: Float get() = unfold.value.coerceIn(0f, 1f) * (1f - cursorT * 4f).coerceIn(0f, 1f)

    val detentCount get() = if (evenClicks != null) 24 else Cfg.detentCount(triExt.target)

    // ------------------------------------------------------------------
    // Compass mode
    // ------------------------------------------------------------------
    //
    // With the triangle pulled out on the page, the apparatus is a compass and a duplicator:
    //  - the red dot is drawn as a ring, so the lines under it show through;
    //  - the pen on the ring carries the whole apparatus and draws under itself, and the
    //    triangle's tip draws the same line again where it is (a copy, offset by the triangle);
    //  - carried by pen or finger, the ring settles on drawn lines under it, on a crossing first.
    // A tap on the ring (pen or finger) still puts everything away, as everywhere else: the
    // red dot gets no new tap. Only a pen that moves draws.

    /**
     * The apparatus as one more pivot in a chain, or null while it can't be one.
     * Its drawing point is its triangle's tip, never its red dot (on the walls its legs hold it):
     * free on the page in compass mode, the circle the tip sweeps round the red ring; on one wall
     * (C), the arc the tip swings round the hinge; on two walls (D), the line the tip runs along
     * as the carriage slides. The tip is magnetic to the pieces' triangle tips: they meet it tip
     * to tip, and the pen is handed on to its rail and back.
     */
    fun chainRail(): PivotChain.Rail? {
        if (mode == Mode.CURSOR || unfold.target < 0.5f) return null
        val pose = currentPose()
        val tip = kin.tip(pose)
        return when (mode) {
            Mode.C -> bars.firstOrNull { it.anchored }?.let { b ->
                val r = tip.distanceTo(b.hinge)
                if (r > 1f) PivotChain.Rail.Circle(b.hinge, r, mark = tip) else null
            }
            Mode.D -> carriageTrack()?.let { (a, b) ->
                // the track, carried along by where the tip sits from the carriage
                val off = tip - pose.pivot
                if (a.distanceTo(b) < 1f) null else PivotChain.Rail.Line(a + off, b + off, mark = tip)
            }
            Mode.B, Mode.B1 -> if (!compass) null else PivotChain.Rail.Circle(pose.pivot, kin.tipDistance(pose), mark = tip)
            else -> null
        }
    }

    /** The red dot, where it can be a pin for the pivots' string: open on the page, not folded and not the cursor. */
    fun pinDot(): Vec2? =
        if (mode == Mode.A || mode == Mode.CURSOR || unfold.target < 0.5f) null else currentPose().pivot

    /** The triangle is pulled out and the apparatus is open on a page it can draw on. */
    val compass: Boolean
        get() = drawsInk && unfold.target >= 0.5f && arrowOut &&
            (mode == Mode.B || mode == Mode.B1 || mode == Mode.C || mode == Mode.D)

    /**
     * The drawn lines the ring can settle on: given where the red dot's centre would go and how
     * far it reaches (workspace units), the point it settles on, or null to stay where it's put.
     * Null (the default) means nothing to snap to.
     */
    var snapper: ((at: Vec2, radius: Float) -> LineSnapper.Snap?)? = null

    /** What the ring is settled on right now while it's carried (for drawing), or null. */
    var snapped: LineSnapper.Snap? = null
        private set

    /**
     * The one switch for everything that settles by itself (the setting snapping):
     * the ring, the red tips, the thin line and the opening settling on what is drawn, and the
     * arrow's steps as a finger turns it. Off, every part goes exactly where the hand puts it.
     */
    var snapping = true

    /**
     * The places on the page worth aiming at, workspace units: where lines cross, where they end
     * and the middles of circles. Null (the default) means none.
     */
    var pagePoints: (() -> List<Vec2>)? = null

    private fun points(): List<Vec2> = if (snapping) pagePoints?.invoke().orEmpty() else emptyList()

    /** The place the thin line, or the opening, is settled on while it is being moved, so it holds on a little further. */
    private var settledOn: Vec2? = null

    /**
     * The whole apparatus is being turned so the thin line lies at [axis]: the angle that puts it
     * right through a place on the page (so a line can go exactly between two crossings),
     * or [axis] when it passes none closely. What the legs already reach over comes first.
     */
    private fun aimLine(axis: Float): Float {
        val at = pivot.target
        val pose = targetPose()
        val u = Vec2.fromAngle(axis)
        var best: Vec2? = null; var bestTurn = 0f; var bestCost = Float.MAX_VALUE
        for (q in points()) {
            val v = q - at
            val far = v.length()
            if (far < Cfg.AIM_NEAREST) continue
            // either leg may be the one that points at it
            val along = v.dot(u)
            val turn = angleDelta(axis, if (along >= 0f) v.angle() else (-v).angle())
            val hold = if (settledOn == q) Cfg.SNAP_HOLD else 1f
            if (abs(turn) > Math.toRadians(Cfg.AIM_DEGREES.toDouble()).toFloat() * hold || abs(turn) * far > Cfg.AIM_REACH * hold) continue
            val leg = if (along >= 0f) 1 else 0
            val over = far <= kin.contactDistance(pose, leg) + Cfg.AIM_REACH
            val cost = abs(turn) + (if (over) 0f else 1f)
            if (cost < bestCost) { best = q; bestTurn = turn; bestCost = cost }
        }
        settledOn = best
        return axis + bestTurn
    }

    /** The arrow is being pulled to [ext]: the extension whose circle goes right through a place on the page, or [ext]. */
    private fun settleOpening(ext: Float, most: Float): Float {
        if (!drawsInk || ext < Cfg.TRIANGLE_OUT) { settledOn = null; return ext }
        val pose = targetPose()
        val reach = kin.tipDistance(pose.copy(triExt = ext))
        val shortest = kin.tipDistance(pose.copy(triExt = Cfg.TRIANGLE_OUT))
        val longest = kin.tipDistance(pose.copy(triExt = most))
        var best: Vec2? = null; var move = 0f; var bestD = Float.MAX_VALUE
        for (q in points()) {
            val far = q.distanceTo(pivot.target)
            if (far < shortest || far > longest) continue
            val d = abs(far - reach)
            if (d <= Cfg.OPENING_REACH * (if (settledOn == q) Cfg.SNAP_HOLD else 1f) && d < bestD) { best = q; bestD = d; move = far - reach }
        }
        settledOn = best
        return ext + move / pose.size
    }

    /** The carriage is being slid to [t] along the track from [start] along [u]: where it stops, on a place the track runs through. */
    private fun settleCarriage(t: Float, start: Vec2, u: Vec2, len: Float): Float {
        var to = t; var bestD = Cfg.TRACK_REACH
        for (q in points()) {
            val v = q - start
            if (abs(v.x * u.y - v.y * u.x) > Cfg.TRACK_WIDTH) continue
            val at = v.dot(u)
            if (at in 0f..len && abs(at - t) <= bestD) { bestD = abs(at - t); to = at }
        }
        return to
    }

    /**
     * The places on the page the apparatus goes exactly through as it stands, for the host to
     * mark: along the thin line while a leg is out, else on the compass's circle.
     */
    fun throughPoints(pose: Pose = currentPose()): List<Vec2> {
        if (!snapping || pagePoints == null || unfold.target < 0.5f) return emptyList()
        val clear = kin.pivotRadius(pose) + 2f
        return when (mode) {
            Mode.B1, Mode.C, Mode.D -> {
                val u = Vec2.fromAngle(pose.angle)
                val lo = -kin.contactDistance(pose, 0); val hi = kin.contactDistance(pose, 1)
                points().filter { q -> val v = q - pose.pivot; val t = v.dot(u); t in lo..hi && abs(t) > clear && abs(v.x * u.y - v.y * u.x) <= 0.75f }
            }
            Mode.B -> if (!compass) emptyList() else {
                val r = kin.tipDistance(pose)
                points().filter { abs(it.distanceTo(pose.pivot) - r) <= 0.75f }
            }
            else -> emptyList()
        }
    }

    /** Where the ring wants to go with snapping applied: on a line (a crossing first) under it, if any. */
    private fun snapTo(want: Vec2): Vec2 {
        val find = snapper
        if (find == null || !snapping || (!compass && mode != Mode.B)) { snapped = null; return want }
        if (!compass) {
            // the arrow in: the red dot settles too, so a line can start
            // right on a crossing; only on crossings and ends, and only close by, so it still parks anywhere
            val s = find(want, Cfg.DOT_REACH * (if (snapped != null) Cfg.SNAP_HOLD else 1f))?.takeIf { it.kind != LineSnapper.SnapKind.LINE }
            snapped = s
            return if (s == null) want else Vec2(s.x, s.y)
        }
        // once on a line it holds on a little further, so it doesn't flicker on and off at the ring's edge
        val reach = kin.pivotRadius(targetPose()) * (if (snapped != null) Cfg.SNAP_HOLD else 1f)
        val s = find(want, reach)
        snapped = s
        return if (s == null) want else Vec2(s.x, s.y)
    }

    // ------------------------------------------------------------------
    // Cursor mode
    // ------------------------------------------------------------------
    //
    // Entering freezes the apparatus pose as a snapshot, then a single progress value
    // [cursorT] (0 = apparatus, 1 = cursor) drives five overlapping phases:
    //   straighten (bars upright, triangle down) -> triangle drops out below the bars ->
    //   bars close behind the red dot -> everything thins to half its width while the red dot
    //   rides up to the top of the bars -> everything scales to the text height.
    // Leaving runs the same value backwards, so the exit is the exact reverse.
    // The real followers do not move while in cursor mode (except the pivot, which is the
    // cursor's position), so leaving restores the snapshot with no bookkeeping.

    /** 0 = full apparatus, 1 = text cursor. */
    var cursorT = 0f
        private set
    private var cursorDir = 0           // +1 entering, -1 leaving, 0 resting
    private var cursorFrom = Mode.B
    private var entry: Pose? = null

    /** Line height of the page text, in dp. The cursor (bar plus triangle) is scaled to this tall. */
    var textHeight = Cfg.CURSOR_TEXT_HEIGHT
        private set

    fun setTextHeight(dp: Float) { textHeight = dp.coerceAtLeast(4f) }

    /** Tap on the cursor: into cursor mode, or (reversing) back out. Mid-animation it reverses where it is. */
    fun toggleCursorMode() {
        if (bounds == null) return
        if (mode == Mode.CURSOR) {
            if (cursorDir >= 0) leaveCursor() else cursorDir = 1
        } else {
            enterCursor()
        }
    }

    private fun enterCursor() {
        restoring = null
        val snap = currentPose()
        cursorFrom = mode
        // Anchors let go; the bars keep exactly the length they had.
        for ((i, bar) in bars.withIndex()) {
            bar.anchored = false
            bar.side = null
            bar.ext.snap(snap.ext(i))
        }
        angle.snap(snap.angle)
        triAngle.snap(snap.triAngle)
        triExt.snap(snap.triExt)
        unfold.target = 1f
        entry = snap.copy(unfold = 1f)
        mode = Mode.CURSOR
        cursorDir = 1
    }

    /**
     * Back out of the cursor by the shortest way: it opens straight into the closed
     * apparatus, not back through the pose it had before, and goes to [to] (default: the middle
     * of the page) as it grows. Reversing half way into the cursor just runs back the way it came.
     */
    private fun leaveCursor(to: Vec2? = null, park: Boolean = to == null && parkOnPage) {
        val s = entry ?: return
        restoring = null
        if (cursorT >= 1f) {
            // at rest as the cursor, the morph no longer depends on the saved pose, so swapping it is seamless
            entry = s.copy(angle = 0f, triAngle = HALF_PI_F, triExt = 0f, ext0 = 0f, ext1 = 0f)
            angle.snap(0f); triAngle.snap(HALF_PI_F); triExt.snap(0f)
            for (bar in bars) bar.ext.snap(0f)
        }
        val e = entry ?: s
        // it folds as it grows: back to State A, in the middle of the page or (hosts without room for it there) its storage
        unfold.target = 0f
        val dest = to ?: if (parkOnPage) pageCentre() else bounds?.let { homePosition(it) }
        parkAfterCursor = park
        if (!parkAfterCursor) scale.target = 1f
        pivot.target = dest ?: clampTranslation(pivot.target, e.copy(pivot = pivot.target))
        cursorDir = -1
    }

    private var parkAfterCursor = false

    /** The animation has run all the way back: hand control to the normal state machine. */
    private fun finishLeavingCursor() {
        entry = null
        restoring?.let { restoring = null; settleAt(it); return }
        if (parkAfterCursor) { parkAfterCursor = false; mode = Mode.A; unfold.target = 0f; return }
        mode = Mode.B
        evaluateState()      // storage square -> fold to A, otherwise B or B.1 by bar length
    }

    private fun stepCursor(dt: Float) {
        if (cursorDir == 0) return
        cursorT += cursorDir * dt / Cfg.CURSOR_SECONDS
        if (cursorT >= 1f) { cursorT = 1f; cursorDir = 0 }
        else if (cursorT <= 0f) { cursorT = 0f; cursorDir = 0; finishLeavingCursor() }
    }

    private fun phase(a: Float, b: Float): Float {
        val x = ((cursorT - a) / (b - a)).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** Overrides the follower pose with the cursor morph. Does nothing outside cursor mode. */
    private fun withCursor(base: Pose): Pose {
        val s = entry ?: return base
        if (mode != Mode.CURSOR) return base
        val straighten = phase(0f, 0.2f)
        val drop = phase(0.15f, 0.45f)
        // The bars only start closing once the triangle has dropped clear below them (the drop ends at 0.45),
        // so the triangle never sits beside a bar that is moving in on it.
        val close = phase(0.45f, 0.72f)
        // Then it thins: the closed
        // bars, the dot and the triangle narrow together, and the dot rises to the top of the bars.
        val slim = phase(0.6f, 0.9f)
        val shrink = phase(0.68f, 1f)
        // The triangle's base ends just under the bottom of the bars, with its gap.
        val droppedExt = dims.barBottom + dims.triBarGap - kin.triBase(base.triUnfold)
        val fullSize = cursorSize()
        return base.copy(
            angle = s.angle + angleDelta(s.angle, 0f) * straighten,
            triAngle = s.triAngle + angleDelta(s.triAngle, HALF_PI_F) * straighten,
            triExt = lerp(s.triExt, droppedExt, drop),
            ext0 = lerp(s.ext0, 0f, close),
            ext1 = lerp(s.ext1, 0f, close),
            close = close,
            size = lerp(1f, fullSize, shrink),
            slim = slim,
        )
    }

    /** Size factor that makes the cursor, from the top of the bars to the triangle tip, [textHeight] tall. */
    private fun cursorSize(): Float {
        val total = (dims.barBottom + dims.triBarGap + dims.triHeight) - dims.barTop
        return textHeight / total
    }

    // ------------------------------------------------------------------
    // For a host app that has real text (Hone's pages)
    // ------------------------------------------------------------------

    /** True while the cursor animation is running toward the cursor, or resting as the cursor. */
    val cursorEntering: Boolean get() = mode == Mode.CURSOR && cursorDir >= 0
    /** True while the cursor is growing back into the apparatus. */
    val cursorLeaving: Boolean get() = mode == Mode.CURSOR && cursorDir < 0

    /**
     * Where the pivot sits when the finished cursor's top (the top of its bar, level with the top
     * of the red dot) is at [top].
     */
    fun cursorPivotFor(top: Vec2): Vec2 = Vec2(top.x, top.y + dims.pivotRadius * ApparatusGeometry.CURSOR_SLIM * cursorSize())

    /**
     * Moves the cursor to [p] (a pivot position) without a pointer: the host's caret moved.
     * [snap] jumps there (the page scrolled); otherwise it slides. Ignored outside cursor mode
     * and while someone holds the cursor.
     */
    fun moveCursorTo(p: Vec2, snap: Boolean) {
        if (mode != Mode.CURSOR || drag != null) return
        if (snap) pivot.snap(p) else pivot.target = p
    }

    /** Into cursor mode, if it isn't there (or on its way) already. */
    fun enterCursorMode() {
        if (bounds == null) return
        if (mode != Mode.CURSOR) enterCursor() else if (cursorDir < 0) cursorDir = 1
    }

    /** Out of cursor mode, if it's in it: it grows back into the apparatus where it is. */
    fun leaveCursorMode() {
        if (mode == Mode.CURSOR && cursorDir >= 0) leaveCursor()
    }

    // ------------------------------------------------------------------
    // Lent to a text field, and given back
    // ------------------------------------------------------------------
    //
    // A text field borrows the apparatus as its cursor. When the field
    // lets it go, it goes back exactly where it was: into storage if it was in storage, folded
    // at the same spot if it was parked on the page, and, if it was out, it swings back to the
    // same place in the same pose (bar lengths, the triangle, the angle, its legs on the same
    // walls) instead of folding up in the middle of the page, in the way.

    /** Where the apparatus was, exactly: taken with [place], given back with [returnTo]. */
    class Place internal constructor(
        val kind: Kind,
        internal val mode: Mode,
        internal val pose: Pose,
        internal val anchors: List<Anchor?>,
        internal val scale: Float,
        internal val dimsScale: Float,
        internal val bounds: WorkspaceBounds?,
        /** Taken on the page ([ApparatusPin.place]): whether the arrow and each leg are out, their lengths then being the page's. Null: on the glass. */
        internal val outOnPage: List<Boolean>? = null,
    ) {
        enum class Kind {
            /** Folded in storage. */
            STORED,
            /** Folded, out on the page. */
            PARKED,
            /** Out and open (States B, B.1, C, D). */
            OUT,
            /** The page's own text cursor. */
            CURSOR,
        }
    }

    internal class Anchor(val hinge: Vec2, val side: Side, val tangentOffset: Vec2)

    /** On its way back to a [Place] (see [returnTo]), or null. */
    private var restoring: Place? = null

    /** True while it is swinging back to the place it was lent from. */
    val returning: Boolean get() = restoring != null && mode == Mode.CURSOR && cursorDir < 0

    /** Where the apparatus is now (or, on its way somewhere, where it is going), to come back to later with [returnTo]. */
    fun place(): Place {
        val b = bounds
        fun at(kind: Place.Kind, m: Mode, p: Vec2) = opened(Place(kind, m, restPose(p), listOf(null, null), scale.target, kin.dims.scale, b))
        if (mode == Mode.CURSOR) {
            if (cursorDir >= 0) return at(Place.Kind.CURSOR, Mode.CURSOR, pivot.target)
            // on its way back already: where it's going
            restoring?.let { return it }
            return if (parkAfterCursor || b?.storageContains(pivot.target, Cfg.STORAGE_HYSTERESIS) != true) at(Place.Kind.PARKED, Mode.A, pivot.target)
            else at(Place.Kind.STORED, Mode.A, pivot.target)
        }
        if (mode == Mode.A) {
            val home = b?.storageContains(pivot.target, Cfg.STORAGE_HYSTERESIS) != false
            return at(if (home) Place.Kind.STORED else Place.Kind.PARKED, Mode.A, pivot.target)
        }
        // out: the pose it is heading for (a leg on a wall reaches the wall)
        val ext = bars.map { bar ->
            if (bar.anchored) max(0f, pivot.target.distanceTo(bar.hinge) - kin.halfSep(1f) - dims.barHalfWidth) else bar.ext.target
        }
        val pose = Pose(pivot.target, angle.target, triAngle.target, triExt.target, ext[0], ext[1], 1f)
        val anchors = bars.map { bar -> bar.side?.takeIf { bar.anchored }?.let { Anchor(bar.hinge, it, bar.tangentOffset) } }
        return Place(Place.Kind.OUT, mode, pose, anchors, scale.target, kin.dims.scale, b)
    }

    /** [p], or, where it [staysOpen] and [p] was folded on the page, the same spot with it open. */
    private fun opened(p: Place): Place = if (!staysOpen || p.kind != Place.Kind.PARKED) p
        else Place(Place.Kind.OUT, Mode.B, restPose(p.pose.pivot, 1f), p.anchors, p.scale, p.dimsScale, p.bounds)

    /**
     * Out of cursor mode, back to [place] exactly (see [ApparatusEngine.place]): storage, the same parked spot, or
     * out on the page in the same pose. Does nothing outside cursor mode. A page cursor
     * ([Place.Kind.CURSOR]) has no place of its own to go back to: it grows back as from a tap.
     */
    fun returnTo(place: Place) {
        val b = bounds ?: return
        if (mode != Mode.CURSOR) return
        val p = opened(place)
        drag = null
        when (p.kind) {
            Place.Kind.STORED -> goHome()
            Place.Kind.PARKED -> {
                val at = p.pose.pivot
                leaveCursor(to = if (p.bounds == b) at else clampInside(at, restPose(at)), park = true)
            }
            Place.Kind.CURSOR -> leaveCursor()
            Place.Kind.OUT -> swingBack(p)
        }
    }

    /** To [place] from wherever it is, gliding, for the instruments' undo. As the cursor it swings back as it does when it was lent. */
    fun glideTo(place: Place) {
        val p = opened(place)
        if (bounds == null || p.kind == Place.Kind.CURSOR) return
        if (mode == Mode.CURSOR) { returnTo(p); return }
        drag = null
        if (p.kind == Place.Kind.STORED) { goHome(); return }
        for (bar in bars) if (bar.anchored) unanchor(bar, pull = 0f)
        val pose = lengthsNow(p)
        for ((i, bar) in bars.withIndex()) bar.ext.target = pose.ext(i)
        triExt.target = pose.triExt; angle.target = pose.angle; triAngle.target = pose.triAngle
        scale.target = p.scale
        if (p.kind == Place.Kind.PARKED) {
            mode = Mode.A; unfold.target = 0f
            pivot.target = clampInside(pose.pivot, restPose(pose.pivot))
        } else {
            unfold.target = 1f
            pivot.target = returnPivot(p)
            settleAt(p)
        }
    }

    /** The saved pose's lengths, rescaled if the apparatus has been resized since (storage changed size). */
    private fun lengthsNow(p: Place): Pose {
        val r = kin.dims.scale / p.dimsScale
        if (abs(r - 1f) < 1e-4f) return p.pose
        return p.pose.copy(triExt = p.pose.triExt * r, ext0 = p.pose.ext0 * r, ext1 = p.pose.ext1 * r)
    }

    /** Where the red dot goes back to: exactly where it was, if the page is the same; otherwise as near as fits. */
    private fun returnPivot(p: Place): Vec2 {
        val at = p.pose.pivot
        if (p.bounds == bounds || roams && p.anchors.all { it == null }) return at
        return clampTranslation(at, lengthsNow(p).copy(pivot = at))
    }

    /** The cursor grows back into [p]'s pose as it swings over to [p]'s place: the same morph as going in, run backwards. */
    private fun swingBack(p: Place) {
        val pose = lengthsNow(p)
        // at rest as the cursor, the morph no longer depends on the pose it came from, so it can grow into any
        // pose; half way in, it is still the pose it came from, which is this one
        if (cursorT >= 1f || entry == null) entry = pose.copy(unfold = 1f)
        cursorFrom = p.mode
        angle.snap(pose.angle); triAngle.snap(pose.triAngle); triExt.snap(pose.triExt)
        for ((i, bar) in bars.withIndex()) { bar.anchored = false; bar.side = null; bar.ext.snap(pose.ext(i)) }
        unfold.target = 1f
        scale.target = p.scale
        parkAfterCursor = false
        restoring = p
        pivot.target = returnPivot(p)
        cursorDir = -1
    }

    /** Back in [p]'s place: its legs on the same walls (where the walls are still there), and its state. */
    private fun settleAt(p: Place) {
        val b = bounds
        mode = Mode.B
        if (b != null && p.anchors.any { it != null }) {
            val fits = p.anchors.all { a -> a == null || onWall(a, b) }
            if (fits) {
                for ((i, a) in p.anchors.withIndex()) {
                    if (a == null) continue
                    val bar = bars[i]
                    bar.anchored = true; bar.side = a.side; bar.hinge = a.hinge; bar.tangentOffset = a.tangentOffset
                }
                val one = bars.firstOrNull { it.anchored }
                if (anchoredCount == 1 && one != null) swingRadius = pivot.target.distanceTo(one.hinge)
                mode = if (anchoredCount == 2) Mode.D else Mode.C
                return
            }
            // the page changed under it (a wall moved): it comes back free, as near as fits
            pivot.target = clampTranslation(pivot.target, targetPose())
        }
        evaluateState()      // B or B.1 by bar length
    }

    /** True when [a]'s hinge is still on its wall of [b]. */
    private fun onWall(a: Anchor, b: WorkspaceBounds): Boolean {
        val eps = 0.5f
        val h = a.hinge
        return when (a.side) {
            Side.LEFT -> abs(h.x - b.left) < eps && h.y >= b.top - eps && h.y <= b.bottom + eps
            Side.RIGHT -> abs(h.x - b.right) < eps && h.y >= b.top - eps && h.y <= b.bottom + eps
            Side.TOP -> abs(h.y - b.top) < eps && h.x >= b.left - eps && h.x <= b.right + eps
            Side.BOTTOM -> abs(h.y - b.bottom) < eps && h.x >= b.left - eps && h.x <= b.right + eps
        }
    }

    /**
     * Back into storage from wherever it is: out of cursor mode if need be, anchors let go,
     * and it folds up as it arrives.
     */
    fun goHome() {
        val b = bounds ?: return
        drag = null
        if (mode == Mode.CURSOR) {
            leaveCursor(to = homePosition(b))     // straight into storage: it folds, and comes back to the stored size, as it grows
            return       // finishLeavingCursor folds it, because the pivot is in storage by then
        }
        for (bar in bars) if (bar.anchored) unanchor(bar, pull = 0f)
        pivot.target = homePosition(b)
        evaluateState()
    }

    val home: Vec2? get() = bounds?.let { homePosition(it) }

    /** Lets go of the current press without it counting as a tap (the host handled it). */
    fun cancelPointer() {
        drag = null
        snapped = null
        tipSnaps.fill(null)
        inkTrail = false
        evaluateState()
    }

    val isHeld: Boolean get() = drag != null

    /** Nothing moving and nothing to animate: a host can stop asking for frames. */
    fun atRest(eps: Float = 0.02f): Boolean {
        if (drag != null || cursorDir != 0) return false
        fun still(f: Follower) = abs(f.target - f.value) < eps && abs(f.velocity) < eps
        fun stillA(f: AngleFollower) = abs(angleDelta(f.value, f.target)) < 0.001f && abs(f.velocity) < eps
        return pivot.target.distanceTo(pivot.value) < eps && pivot.velocity.length() < eps &&
            insideShown == (if (inside) 1f else 0f) && stillA(angle) && stillA(triAngle) && still(triExt) && still(unfold) && still(scale) && still(tipMarks) &&
            bars.all { it.anchored || still(it.ext) }
    }

    private fun hitCursor(p: Vec2): Boolean {
        val pose = currentPose()
        val slop = Cfg.CURSOR_HIT_SLOP
        if (p.distanceTo(pose.pivot) <= kin.pivotRadius(pose) + slop) return true
        if (distanceToPolygon(kin.triangleVertices(pose), p) <= slop) return true
        return (0..1).any { distanceToPolygon(barPolygon(it, pose), p) <= slop }
    }

    // ------------------------------------------------------------------
    // Workspace
    // ------------------------------------------------------------------

    fun setWorkspace(newBounds: WorkspaceBounds) {
        val first = bounds == null
        if (newBounds == bounds) return
        val wasParked = parked
        // on its way into storage (from the cursor, or put away) when storage moved (the workspace
        // changed): it follows storage instead of stopping where storage used to be
        val oldHome = bounds?.let { homePosition(it) }
        val headingHome = oldHome != null && pivot.target.distanceTo(oldHome) < 0.5f &&
            (mode != Mode.CURSOR || cursorDir < 0) && !parkAfterCursor && restoring == null && drag == null
        val oldScale = kin.dims.scale
        bounds = newBounds
        kin = ApparatusKinematics(ApparatusDims(newBounds.apparatusScale * scale.value, level))
        builtScale = scale.value
        // The saved pose is in dp: rescale its lengths so leaving cursor mode after a resize still fits.
        entry?.let { val r = kin.dims.scale / oldScale; entry = it.copy(triExt = it.triExt * r, ext0 = it.ext0 * r, ext1 = it.ext1 * r) }

        if (mode == Mode.A && !first && wasParked) {
            pageCentre()?.let { pivot.snap(it) }
            if (staysOpen) evaluateState()
            return
        }
        if (first || mode == Mode.A) {
            pivot.snap(homePosition(newBounds))
            if (first) { mode = Mode.A; unfold.snap(0f) }
            return
        }
        // on the page and not on a wall: it goes where the page goes, and the page's new edges are nothing to it
        if (roams && !headingHome && restoring == null && (mode == Mode.B || mode == Mode.B1) && bars.none { it.anchored }) return
        // Resized while deployed: walls moved, so let go of anchors and keep everything inside.
        for (bar in bars) if (bar.anchored) unanchor(bar, pull = 0f)
        if (headingHome) { pivot.target = homePosition(newBounds); return }
        // (swinging back to where it was lent from: it keeps going there, or as near as the page now allows)
        val back = restoring?.takeIf { returning }
        if (back != null) { pivot.target = returnPivot(back); return }
        pivot.target = clampTranslation(pivot.target, targetPose())
        pivot.snap(pivot.target)
        evaluateState()
    }

    /** The red dot's place in storage, at the stored size (whatever size the apparatus is now). */
    private fun homePosition(b: WorkspaceBounds) = Vec2(
        b.storageLeft + ApparatusGeometry.PIVOT_CENTER_X * b.apparatusScale,
        b.storageTop + ApparatusGeometry.PIVOT_CENTER_Y * b.apparatusScale,
    )

    private fun rebuildKin() {
        val b = bounds ?: return
        kin = ApparatusKinematics(ApparatusDims(b.apparatusScale * scale.value, level))
        builtScale = scale.value
    }

    // ------------------------------------------------------------------
    // Rest: the closed apparatus, in the middle of the page
    // ------------------------------------------------------------------

    /** The apparatus with everything in, upright, at [at]: folded (State A) at [unfold] 0, open at 1. */
    private fun restPose(at: Vec2, unfold: Float = 0f) = Pose(at, 0f, HALF_PI_F, 0f, 0f, 0f, unfold, opening = unfold >= 0.5f)

    /**
     * Where the pivot goes so the apparatus (folded, or open with [unfold] 1) sits in the middle
     * of the page. It always comes back to the centre.
     */
    fun pageCentre(unfold: Float = 0f): Vec2? {
        val b = bounds ?: return null
        val local = kin.extentPoints(restPose(Vec2.Zero, unfold)) { true }
        val midX = (local.minOf { it.x } + local.maxOf { it.x }) / 2f
        val midY = (local.minOf { it.y } + local.maxOf { it.y }) / 2f
        val want = Vec2((b.left + b.right) / 2f - midX, (b.top + b.bottom) / 2f - midY)
        return clampInside(want, restPose(want, unfold))
    }

    /**
     * Folded (State A) out on the page rather than in storage: where a tap puts it away, and
     * where the cursor comes back to. Picked up by its red dot it opens, as from storage.
     */
    val parked: Boolean get() = mode == Mode.A && bounds?.storageContains(pivot.target, Cfg.STORAGE_HYSTERESIS) == false

    /** A press on the folded apparatus's body (its bars or triangle, not the red dot), in storage or parked. */
    fun hitFolded(p: Vec2): Boolean {
        if (mode != Mode.A || bounds == null) return false
        val pose = currentPose()
        if (p.distanceTo(pose.pivot) <= kin.pivotRadius(pose) + Cfg.HIT_SLOP) return false
        val slop = Cfg.HIT_SLOP
        return distanceToPolygon(kin.triangleVertices(pose), p) <= slop || (0..1).any { distanceToPolygon(barPolygon(it, pose), p) <= slop }
    }

    /** True when something is pulled out: a bar, the triangle, or a bar on a wall. */
    val deployed: Boolean
        get() = when (mode) {
            Mode.B1, Mode.C, Mode.D -> true
            Mode.B -> arrowOut || bars.any { it.ext.target >= Cfg.RETRACTED_THRESHOLD }
            else -> false
        }

    /**
     * Back to State A: anchors let go, bars and triangle go in, it stands upright and folds, and
     * glides to the middle of the page (it stays there, folded, until it's picked up or carried
     * to storage). The shortest way: each part goes straight to where it rests, not back
     * through the states it went through.
     */
    fun putAway() {
        if (bounds == null || mode == Mode.CURSOR) return
        if (staysOpen) { pullIn(); return }
        if (!parkOnPage) { goHome(); return }
        drag = null
        for (bar in bars) if (bar.anchored) unanchor(bar, pull = 0f)
        for (bar in bars) bar.ext.target = 0f
        triExt.target = 0f
        angle.target = 0f
        triAngle.target = HALF_PI_F
        mode = Mode.A
        unfold.target = 0f
        if (foldsInPlace) pivot.target = clampInside(pivot.target, restPose(pivot.target))
        else pageCentre()?.let { pivot.target = it }
    }

    /** The legs let go of the walls and slide in, and the arrow too; it stays open, where and as it stands. */
    fun pullIn() {
        if (bounds == null || mode == Mode.CURSOR || mode == Mode.A) return
        drag = null
        for (bar in bars) if (bar.anchored) unanchor(bar, pull = 0f)
        evaluateState()      // off the walls the arrow is free again, and goes back to its resting side
        for (bar in bars) bar.ext.target = 0f
        triExt.target = 0f
        evaluateState()
    }

    /** Out of State A (storage or parked) to the middle of the page, open. */
    private fun comeOut() {
        pageCentre(unfold = 1f)?.let { pivot.target = it }
        mode = Mode.B
        unfold.target = 1f
    }

    // ------------------------------------------------------------------
    // Two-finger resize
    // ------------------------------------------------------------------

    /** Where a resize started: the size and lengths everything is scaled from. */
    class Resize internal constructor(val scale: Float, val ext0: Float, val ext1: Float, val triExt: Float)

    /**
     * Two fingers on the calipers: the start of a resize, or null when it can't be resized now
     * (folded, a cursor, or a bar on a wall). Lets go of any one-finger drag.
     */
    fun beginResize(): Resize? {
        if (bounds == null || (mode != Mode.B && mode != Mode.B1) || bars.any { it.anchored }) return null
        drag = null
        return Resize(scale.target, bars[0].ext.target, bars[1].ext.target, triExt.target)
    }

    /**
     * The whole apparatus [factor] times the size it was at [r], bars and triangle out in
     * proportion, around the red dot. It stops growing where it would no longer fit the page.
     */
    fun resizeTo(r: Resize, factor: Float) {
        if (bounds == null || (mode != Mode.B && mode != Mode.B1)) return
        val s = (r.scale * factor).coerceIn(Cfg.RESIZE_MIN, Cfg.RESIZE_MAX)
        val k = s / r.scale
        val was = listOf(scale.value, bars[0].ext.value, bars[1].ext.value, triExt.value)
        val wasPivot = pivot.target
        scale.snap(s)
        rebuildKin()
        bars[0].ext.snap(r.ext0 * k)
        bars[1].ext.snap(r.ext1 * k)
        triExt.snap(r.triExt * k)
        pivot.target = clampTranslation(pivot.target, targetPose())
        if (!fits(targetPose())) {
            scale.snap(was[0]); rebuildKin()
            bars[0].ext.snap(was[1]); bars[1].ext.snap(was[2]); triExt.snap(was[3])
            pivot.target = wasPivot
        }
        evaluateState()
    }

    // ------------------------------------------------------------------
    // The calipers' width, typed in
    // ------------------------------------------------------------------

    /** The calipers' reading: from one bar's outer face to the other's (workspace units). */
    fun outerGap(pose: Pose = currentPose()): Float = kin.contactDistance(pose, 0) + kin.contactDistance(pose, 1)

    /**
     * Opens or closes the calipers so the bars' outer faces end up [gap] apart, the bars going
     * out evenly either side of the red dot as far as the page lets them (then the other bar
     * takes the rest). From storage it first comes out to the middle of the page; with a bar on
     * a wall it lets go first. Returns the gap it will reach: less than [gap] when the page is
     * too narrow, never less than the closed apparatus's width.
     */
    fun setOuterGap(gap: Float): Float {
        val b = bounds ?: return 0f
        drag = null
        if (mode == Mode.CURSOR) return 0f
        if (mode == Mode.A) comeOut()
        else if (mode == Mode.C || mode == Mode.D) {
            for (bar in bars) if (bar.anchored) unanchor(bar, pull = 0f)
            evaluateState()
        }
        val closed = 2f * (kin.halfSep(1f) + dims.barHalfWidth)
        val extra = (gap - closed).coerceAtLeast(0f)
        fun room(i: Int): Float {
            val axis = Vec2.fromAngle(angle.target) * barDir(i)
            return (b.rayHit(pivot.target, axis).distance - kin.halfSep(1f) - dims.barHalfWidth - 0.5f).coerceAtLeast(0f)
        }
        val m0 = room(0); val m1 = room(1)
        var e0 = extra / 2f; var e1 = extra / 2f
        if (e0 > m0) { e1 += e0 - m0; e0 = m0 }
        if (e1 > m1) { e0 = min(m0, e0 + (e1 - m1)); e1 = m1 }
        // the triangle turned toward a bar would be in the way: it goes back to its resting place
        if (!clearsBars(targetPose().copy(ext0 = e0, ext1 = e1, unfold = 1f))) releaseTriangle()
        bars[0].ext.target = e0
        bars[1].ext.target = e1
        evaluateState()
        return closed + e0 + e1
    }

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    /** Returns true if the press grabbed a part of the apparatus. */
    fun pointerDown(p: Vec2, device: InputDevice): Boolean {
        if (bounds == null) return false
        if (inkTrail) {
            // a new press: the line still catching up ends here
            inkTrail = false
            ink.endStroke(); tipInk.endStroke(); inkSource = null
        }
        tipSnaps.fill(null)
        settledOn = null
        val target = hitTest(p, device) ?: return false
        reachesOut = roams && (mode == Mode.B || mode == Mode.B1) && bounds?.allows(kin.extentPoints(targetPose()) { true }, margin = -0.5f) == false
        if (mode == Mode.A && target != DragTarget.PIVOT) return false
        if (mode == Mode.C && target == DragTarget.TRIANGLE && !arrowFree) return false      // locked in C
        // at rest it is on the line between the red tips, and the pen on it rules that
        if (rulesLevel && target == DragTarget.TRIANGLE && device == InputDevice.STYLUS) {
            drag = DragSession(DragTarget.PIVOT, device, mode, p, pivot.target - p, pivot.target, angle.target, triAngle.target, triExt.target, bars[0].ext.target, bars[1].ext.target, null).also { it.byTip = true }
            return true
        }
        if (mode == Mode.B1 && target == DragTarget.TRIANGLE && device == InputDevice.STYLUS) return false
        // Where the apparatus draws nothing a pen on the triangle is writing, not
        // turning it: in B a pen rotation swung the whole apparatus round and the stroke was lost.
        if (!drawsInk && target == DragTarget.TRIANGLE && device == InputDevice.STYLUS) return false

        val gesture = if (target != DragTarget.TRIANGLE) null else when {
            device == InputDevice.STYLUS -> TriangleGesture.STYLUS
            mode == Mode.B1 && !level -> TriangleGesture.ASSEMBLY
            else -> TriangleGesture.UNDECIDED
        }
        drag = DragSession(
            target, device, mode, p, pivot.target - p, pivot.target,
            angle.target, triAngle.target, triExt.target,
            bars[0].ext.target, bars[1].ext.target, gesture,
        ).also { it.onLine = (target == DragTarget.BAR0 || target == DragTarget.BAR1) && hitTest(p, device, lines = false) == null }
        return true
    }

    /**
     * A second pointer lands while the first holds the red dot still: hold the
     * needle, swing the arm. If it is on the triangle, the press becomes a turn of the triangle
     * round the held dot, as a compass is used: a pen turns it smoothly (and its tip draws, where
     * the tip draws), a finger turns it on the detents (in B.1 the whole assembly turns). The
     * held finger is only holding from then on, so lifting it is never a tap: before this the
     * second touch was ignored and the held dot's lift put everything away. Returns true when it
     * became a turn; the host then follows the second pointer and ignores the first.
     */
    fun spinFromHeldDot(p: Vec2, device: InputDevice): Boolean {
        val held = drag ?: return false
        if (bounds == null || held.target != DragTarget.PIVOT || held.travel >= Cfg.tapSlop(held.device)) return false
        if (mode != Mode.B && mode != Mode.B1 && mode != Mode.D) return false
        if (!drawsInk && device == InputDevice.STYLUS) return false
        if (hitTest(p, device) != DragTarget.TRIANGLE) return false
        val gesture = when {
            mode == Mode.B1 -> TriangleGesture.ASSEMBLY
            device == InputDevice.STYLUS -> TriangleGesture.STYLUS
            else -> TriangleGesture.ROTATIONAL
        }
        drag = DragSession(
            DragTarget.TRIANGLE, device, mode, p, pivot.target - p, pivot.target,
            angle.target, triAngle.target, triExt.target,
            bars[0].ext.target, bars[1].ext.target, gesture,
        ).also { it.travel = Cfg.tapSlop(device) }
        return true
    }

    fun pointerMove(p: Vec2) {
        val d = drag ?: return
        d.travel = max(d.travel, p.distanceTo(d.startPointer))
        // A press on the pivot that hasn't moved TAP_SLOP yet might be a tap, so don't nudge the apparatus.
        if (d.target == DragTarget.PIVOT && d.travel < Cfg.tapSlop(d.device) && pivotPressCanTap(d)) return
        if (d.mode != mode) rebaseline(d, p)
        when (d.target) {
            DragTarget.PIVOT -> movePivot(d, p)
            DragTarget.BAR0 -> moveBar(d, 0, p)
            DragTarget.BAR1 -> moveBar(d, 1, p)
            DragTarget.TRIANGLE -> moveTriangle(d, p)
        }
        evaluateState()
        if (d.mode != mode) rebaseline(d, p)
        moved?.invoke()
    }

    fun pointerUp(velocity: Vec2? = null): Boolean {
        val d = drag
        tipSnaps.fill(null)
        if (d != null && velocity != null && flicksHome(d, velocity)) {
            drag = null
            snapped = null
            homeFlicks++
            goHome()
            return true
        }
        // neither out nor inside out: at rest
        if (small && d?.target == DragTarget.TRIANGLE && abs(triExt.target) < Cfg.TRIANGLE_OUT && tipOn?.invoke() != true) triExt.target = 0f
        drag = null
        snapped = null
        // the red dot lags the pen a little: the line goes on until it has caught up with where the pen lifted
        if (inkSource == InkSource.PIVOT || d?.byTip == true && inkSource != null) inkTrail = true
        if (rules && mode == Mode.B1) { backBetween(); moved?.invoke() }
        if (d != null && d.target == DragTarget.PIVOT && !d.byTip && d.travel < Cfg.tapSlop(d.device) && pivotPressCanTap(d)) {
            // pulled out, a tap puts everything away (the closed apparatus, mid-page; where it
            // [staysOpen], only its legs and arrow go in);
            // closed or in storage, a tap makes it the cursor; a tap on the cursor brings it back.
            when {
                mode != Mode.CURSOR && mode != Mode.A && tapped?.invoke() == true -> {}
                mode == Mode.CURSOR -> toggleCursorMode()
                deployed -> putAway()
                cursorEnabled -> toggleCursorMode()
            }
            if (staysOpen) evaluateState()
            return false
        }
        evaluateState()
        return false
    }

    /**
     * A flick toward storage: the red dot carried (folded, open, or as the cursor)
     * and let go at [velocity] (dp a second) at least [flickHomeSpeed] fast, within
     * [Cfg.FLICK_HOME_CONE_DEGREES] of the way to storage. Not while a leg is on a wall (the dot
     * then swings or slides), not when a pen on the dot is drawing, and not a tap.
     */
    fun flicksHome(velocity: Vec2): Boolean = drag?.let { flicksHome(it, velocity) } ?: false

    private fun flicksHome(d: DragSession, velocity: Vec2): Boolean {
        if (flickHomeSpeed <= 0f || d.target != DragTarget.PIVOT) return false
        if (d.travel < Cfg.tapSlop(d.device) || !pivotPressCanTap(d)) return false
        if (mode != Mode.A && mode != Mode.B && mode != Mode.B1 && mode != Mode.CURSOR) return false
        val b = bounds ?: return false
        if (b.storageContains(pivot.target, Cfg.STORAGE_HYSTERESIS)) return false
        val speed = velocity.length()
        if (speed < flickHomeSpeed) return false
        val toHome = homePosition(b) - pivot.value
        if (toHome.length() < 1f) return false
        val cos = velocity.dot(toHome) / (speed * toHome.length())
        return cos >= kotlin.math.cos(Math.toRadians(Cfg.FLICK_HOME_CONE_DEGREES.toDouble())).toFloat()
    }

    /** A stylus pressed on the pivot in C or D is drawing, so a tap there is a dot of ink, not a mode change. */
    private fun pivotPressCanTap(d: DragSession): Boolean =
        !(d.device == InputDevice.STYLUS && (d.mode == Mode.C || d.mode == Mode.D || (d.mode == Mode.B1 && (Cfg.B1_STYLUS_DRAWS || rules))))

    /** When the state changes mid-drag, the new rules start from where things are now, so nothing jumps. */
    private fun rebaseline(d: DragSession, p: Vec2) {
        d.mode = mode
        d.startPointer = p
        // A carried apparatus keeps the spot you grabbed: if a wall held it back for a moment
        // (leaving storage, say), it catches up with the finger instead of trailing behind for good.
        if (d.target != DragTarget.PIVOT) d.grabOffset = pivot.target - p
        d.startPivot = pivot.target
        d.startAngle = angle.target
        d.startTriAngle = triAngle.target
        d.startTriExt = triExt.target
        d.startExt0 = bars[0].ext.target
        d.startExt1 = bars[1].ext.target
    }

    /**
     * The pen is for writing, so it never moves the bars (in any state); fingers and mouse do. A pen press
     * on a bar falls through to the page.
     */
    fun hitTest(p: Vec2, device: InputDevice = InputDevice.TOUCH, lines: Boolean = true): DragTarget? {
        if (mode == Mode.CURSOR) return if (hitCursor(p)) DragTarget.PIVOT else null
        val pose = currentPose()
        val slop = Cfg.HIT_SLOP
        // an arrow that is inside out lies right beside the ring
        if (inside && p.distanceTo(pose.pivot) > kin.pivotRadius(pose) && distanceToPolygon(kin.triangleVertices(pose), p) <= slop) return DragTarget.TRIANGLE
        if (p.distanceTo(pose.pivot) <= kin.pivotRadius(pose) + slop) return DragTarget.PIVOT
        if (mode == Mode.A) return null
        // The triangle is locked in C, so it must not block grabbing the free bar it may lie across.
        if ((mode != Mode.C || arrowFree) && distanceToPolygon(kin.triangleVertices(pose), p) <= slop) return DragTarget.TRIANGLE
        if (device == InputDevice.STYLUS) return null
        for (i in 0..1) {
            if (distanceToPolygon(barPolygon(i, pose), p) <= slop) return if (i == 0) DragTarget.BAR0 else DragTarget.BAR1
        }
        if (lines) wallLineHit(p, pose)?.let { return if (it == 0) DragTarget.BAR0 else DragTarget.BAR1 }
        return null
    }

    /**
     * A press on the measuring line between the red dot and a leg: that leg, as if
     * the press were on the leg itself. The line never bends or stretches; the leg just moves.
     *  - A leg on a wall: the stretch from its foot to the red dot. Pulled toward the red dot (or
     *    the middle of the page) past [wallReleasePull], the leg lets go and slides in under the
     *    finger, as when the leg itself is pulled. Then nobody has to start a pull right at the
     *    page's edge, where the system's own edge gestures start too.
     *  - A free leg, once the line shows (a leg pulled out): the stretch from the red dot to the
     *    leg's outer face. Sliding along it moves the leg in or out, like dragging the leg, and
     *    out to a wall it lands there as usual.
     * Returns the leg's index, or null. Fingers and mouse only (callers skip the pen).
     */
    fun wallLineHit(p: Vec2, pose: Pose = currentPose()): Int? {
        if (mode != Mode.B && mode != Mode.B1 && mode != Mode.C && mode != Mode.D) return null
        // the line is drawn once a leg is out or on a wall (as in the host's technical lines)
        if (bars.none { it.anchored || it.ext.value > LINE_SHOWS_AT }) return null
        var best: Int? = null
        var bestD = Cfg.WALL_LINE_HIT_SLOP
        for (i in 0..1) {
            // only between the leg and the red dot: past the dot the line belongs to the other leg
            val d = distanceToSegment(p, contactPoint(i, pose), pose.pivot)
            if (d <= bestD) { best = i; bestD = d }
        }
        return best
    }

    /**
     * The outer face of leg [i], from its top to its foot (workspace units): what the calipers
     * measure to. On a wall it is the face lying on the wall.
     */
    fun outerFace(i: Int, pose: Pose = currentPose()): Pair<Vec2, Vec2> {
        val bar = bars[i]
        val side = bar.side
        if (bar.anchored && side != null) {
            val c = kin.anchoredBarCorners(bar.hinge, side, bar.tangentOffset)
            return c[0] to c[3]
        }
        val far = barDir(i) * (kin.halfSep(pose) + pose.ext(i) + dims.barHalfWidth)
        return kin.localToWorkspace(pose, Vec2(far, dims.barTop)) to kin.localToWorkspace(pose, Vec2(far, dims.barBottom))
    }

    /**
     * Leg [i]'s red measuring tip: an equilateral triangle as wide as the leg,
     * pointing down out of the foot, centred under the leg. The calipers measure tip to tip
     * ([tipGap]). [out]: how far it has slid out, 0..1; at 0 it is all inside the leg. Returns
     * the base's two corners, then the point. Only the part past the foot shows (the host clips
     * at [tipClip]).
     */
    fun measuringTip(i: Int, pose: Pose = currentPose(), out: Float = tipMarks.value): List<Vec2> {
        val (foot, down) = tipClip(i, pose)
        val across = down.perpendicular()
        val side = dims.barHalfWidth * 2f * pose.size
        val h = side * kotlin.math.sqrt(3f) / 2f
        val o = foot + down * (h * out - h)
        return listOf(o + across * (side / 2f), o - across * (side / 2f), o + down * h)
    }

    /** The middle of leg [i]'s foot, and the way out of the leg past it: only what lies past the foot is drawn. */
    fun tipClip(i: Int, pose: Pose = currentPose()): Pair<Vec2, Vec2> {
        val (top, foot) = outerFace(i, pose)
        val c = barPolygon(i, pose)
        // corners: the outer face's foot is c[2] (free) or c[3] (on a wall); the foot's edge is c[2]..c[3] either way
        return (c[2] + c[3]) * 0.5f to (foot - top).normalized()
    }

    /**
     * Where leg [i]'s tip measures from on the measuring line: the leg's middle (its outer face,
     * half a leg's width in toward the red dot).
     */
    fun tipPoint(i: Int, pose: Pose = currentPose()): Vec2 {
        val c = contactPoint(i, pose)
        val inward = (pose.pivot - c).normalized()
        return c + inward * (dims.barHalfWidth * pose.size)
    }

    /** The calipers' reading: tip to tip, the middle of one leg to the middle of the other. */
    fun tipGap(pose: Pose = currentPose()): Float = outerGap(pose) - 2f * dims.barHalfWidth * pose.size

    /** Opens or closes the calipers so their tips are [gap] apart (see [setOuterGap]); returns the gap it will reach. */
    fun setTipGap(gap: Float): Float = setOuterGap(gap + 2f * dims.barHalfWidth) - 2f * dims.barHalfWidth

    /**
     * True when the red measuring tips are out: only once the legs are pulled out
     * (State B.1, the calipers open), or a leg is on a wall (C, D). Never closed or folded.
     */
    val outerFacesMarked: Boolean
        get() = visualMode == Mode.B1 || visualMode == Mode.C || visualMode == Mode.D

    // ------------------------------------------------------------------
    // Calipers that settle on lines
    // ------------------------------------------------------------------
    //
    // A finger covers what it's aiming at, so the legs help: the red tips settle on what is near.
    //  - Pulling a leg: its tip runs along one straight track. It stops where the track crosses a
    //    line, or level with a selected curve's widest points or its centre.
    //  - Carrying it all by the red dot: whichever tip is nearer a line settles on it, a crossing,
    //    a line's end or a guide point first.
    // Pulling on past the reach lets go. The ring's own snapping (compass mode) comes first there.

    /** What the tips can settle on now, or null for nothing. */
    var caliperTargets: (() -> CaliperTargets?)? = null

    /** How near, workspace units, a tip must be to settle; 0 turns it off. */
    var caliperSnap = Cfg.CALIPER_SNAP

    private val tipSnaps = arrayOfNulls<TipSnap>(2)

    /** Distances to a guide, and to a point (a crossing, an end, a centre), count this much of a plain line's. */
    private val guidePull = 0.5f
    private val pointPull = 0.4f

    /** What leg [i]'s tip is settled on while it's being moved (for drawing), or null. */
    fun tipSnap(i: Int): TipSnap? = tipSnaps[i]

    /** The point of leg [i]'s red tip, all the way out. */
    private fun tipEnd(i: Int, pose: Pose) = measuringTip(i, pose, out = 1f)[2]

    /** The selected curves' guides for the calipers as they lie now, or none while they aren't out on the page. */
    fun caliperGuides(pose: Pose = currentPose()): List<CaliperTargets.Marks> {
        if (mode != Mode.B && mode != Mode.B1 && mode != Mode.C) return emptyList()
        if (unfold.target < 0.5f) return emptyList()
        return caliperTargets?.invoke()?.marks(Vec2.fromAngle(pose.angle)).orEmpty()
    }

    private fun caliperReach(held: Boolean) = (if (snapping) caliperSnap else 0f) * (if (held) Cfg.SNAP_HOLD else 1f)

    /** Leg [i] is being pulled to [ext]: the extension that puts its tip on what is near, or [ext] when nothing is. */
    private fun settleLeg(i: Int, ext: Float, maxExt: Float): Float {
        val reach = caliperReach(tipSnaps[i] != null)
        tipSnaps[i] = null
        if (caliperSnap <= 0f || !snapping || ext < Cfg.RETRACTED_THRESHOLD) return ext
        val targets = caliperTargets?.invoke() ?: return ext
        val pose = targetPose().withExt(i, ext)
        val tip = tipEnd(i, pose)
        val out = Vec2.fromAngle(pose.angle) * barDir(i)

        // of a guide and a plain line, the guide wins unless the line is much nearer: a curve's own
        // line runs right beside its widest point
        var best: TipSnap? = null; var bestMove = 0f; var bestCost = Float.MAX_VALUE
        fun offer(on: Vec2, guide: Boolean) {
            val move = (on - tip).dot(out)
            val to = ext + move / pose.size
            val cost = abs(move) * (if (guide) guidePull else 1f)
            if (abs(move) > reach || cost >= bestCost || to < Cfg.RETRACTED_THRESHOLD || to > maxExt) return
            if (!clearsBars(targetPose().withExt(i, to))) return
            best = TipSnap(tip + out * move, on, guide); bestMove = move; bestCost = cost
        }
        for (m in targets.marks(Vec2.fromAngle(pose.angle))) {
            offer(m.along.first, true); offer(m.along.second, true)
            m.centre?.let { offer(it, true) }
        }
        for (p in stuff?.invoke().orEmpty()) if (abs((p - tip).dot(out.perpendicular())) <= LEVEL_WIDTH) offer(p, true)
        targets.across(tip - out * reach, tip + out * reach, tip)?.let { offer(it, false) }
        tipSnaps[i] = best
        return ext + bestMove / pose.size
    }

    /** The apparatus is being carried so the red dot would go to [want]: where it goes with a tip settled on something. */
    private fun settleTips(want: Vec2): Vec2 {
        val held = tipSnaps.any { it != null }
        tipSnaps.fill(null)
        if (caliperSnap <= 0f || !snapping || compass && (!level || snapped != null) || mode != Mode.B1) return want
        val targets = caliperTargets?.invoke() ?: return want
        val reach = caliperReach(held)
        val pose = targetPose().copy(pivot = want)
        val axis = Vec2.fromAngle(pose.angle)
        val marks = targets.marks(axis)

        val others = stuff?.invoke().orEmpty()
        var best: Vec2? = null; var bestTip = 0; var bestSnap: TipSnap? = null; var bestCost = Float.MAX_VALUE
        fun offer(i: Int, tip: Vec2, move: Vec2, on: Vec2, guide: Boolean, pull: Float) {
            val cost = move.length() * pull
            if (move.length() > reach || cost >= bestCost) return
            best = move; bestTip = i; bestSnap = TipSnap(tip + move, on, guide); bestCost = cost
        }
        for (i in 0..1) {
            val tip = tipEnd(i, pose)
            for (m in marks) {
                // right on one of the curve's own points
                for (p in listOfNotNull(m.centre, m.along.first, m.along.second, m.across.first, m.across.second, m.longest?.first, m.longest?.second))
                    offer(i, tip, p - tip, p, true, pointPull)
                // or level with where the legs would touch it
                for (p in listOfNotNull(m.along.first, m.along.second, m.centre)) offer(i, tip, axis * (p - tip).dot(axis), p, true, 1f)
            }
            for (p in others) offer(i, tip, p - tip, p, false, pointPull)
            targets.near(tip, reach)?.let { s ->
                val p = Vec2(s.x, s.y)
                offer(i, tip, p - tip, p, false, if (s.kind == LineSnapper.SnapKind.LINE) 1f else pointPull)
            }
        }
        val move = best ?: return want
        tipSnaps[bestTip] = bestSnap
        return want + move
    }

    // ------------------------------------------------------------------
    // Pivot
    // ------------------------------------------------------------------

    private fun movePivot(d: DragSession, p: Vec2) {
        when (mode) {
            Mode.A, Mode.B, Mode.CURSOR -> translate(d, p)
            // compass mode: the pen carries it all (and draws); otherwise a pen slides the red dot along the bars
            Mode.B1 -> if (d.device == InputDevice.STYLUS && (!compass || rules) || rules && slides(d, p)) slideAlongBars(d, p) else translate(d, p)
            Mode.C -> swing(p)
            Mode.D -> slideBetweenHinges(if (d.byTip) p + d.grabOffset else p)
        }
    }

    /** At rest, level with the red tips, between open legs or two walls: the pen on the arrow rules the line they are on. */
    val rulesLevel get() = level && rules && drawsInk && !arrowOut && !arrowFree && (mode == Mode.B1 || mode == Mode.D)

    /** The pen lifted over a leg: its line ends there, and the dot goes back beside the leg. */
    private fun backBetween() {
        val out = if (bars[0].ext.target < 0f) -bars[0].ext.target else if (bars[1].ext.target < 0f) bars[1].ext.target else return
        if (inkSource != null) {
            ink.addPoint(if (inkSource == InkSource.TIP) kin.tip(targetPose()) else pivot.target); ink.endStroke()
            if (tipInk.isOpen) tipInk.endStroke()
            inkSource = null; inkTrail = false
        }
        pivot.target += Vec2.fromAngle(angle.target) * out
        bars[0].ext.target += out; bars[1].ext.target -= out
    }

    /** From its red dot to where it is kept, or null. */
    fun homeFrom(): Vec2? = bounds?.let { homePosition(it) - pivot.value }
    /** A finger on the dot carries it all, open legs or not ([GestureMap]). */
    var carries = false
    /** Whether a finger on the dot slides it along the line between the legs: when it set off along that line, and until it pushes on past a leg, which then goes along with everything. */
    private fun slides(d: DragSession, p: Vec2): Boolean {
        if (carries) return false
        val axis = Vec2.fromAngle(angle.target); val v = p - d.startPointer; val on = v.dot(axis)
        if (d.slides == null) d.slides = abs(on) > abs(v.dot(axis.perpendicular()))
        if (d.slides == true && (on > d.startExt1 + PUSH || on < -d.startExt0 - PUSH)) {
            slideAlongBars(d, p); d.slides = false
        }
        return d.slides == true
    }

    private fun translate(d: DragSession, p: Vec2) {
        val pose = targetPose()
        val want = if (mode == Mode.B || mode == Mode.B1) settleTips(snapTo(p + d.grabOffset)) else p + d.grabOffset
        pivot.target = clampTranslation(want, pose)
        // held back at the page's edge, it isn't on what it settled on after all
        if (pivot.target.distanceTo(want) > 0.5f) tipSnaps.fill(null)
    }

    /**
     * Keeps every free part inside the border: the apparatus stops at the wall (default for Q2).
     * When the storage square lies outside the workspace (as a host may place it), the
     * apparatus may also be anywhere in the corridor between the page and storage, so it can be
     * carried home; whichever place is nearer to where the pointer wants it wins.
     */
    private fun clampTranslation(desired: Vec2, pose: Pose): Vec2 {
        val b = bounds ?: return desired
        // partly out of sight already: only the red dot stays in, or, out itself, it is free
        if (loose && !b.contains(pivot.target, -1f) && !b.corridor.contains(pivot.target, -1f)) return desired
        // carried off the page toward storage, however far its arrow and legs reach, it goes where the hand goes
        if (roams && drag?.target == DragTarget.PIVOT && bars.none { it.anchored } && !b.storageInside && !b.contains(desired) && b.corridor.contains(desired)) return desired
        val local = if (loose) listOf(Vec2.Zero) else kin.extentPoints(pose.copy(pivot = Vec2.Zero)) { !bars[it].anchored }
        val minX = local.minOf { it.x }; val maxX = local.maxOf { it.x }
        val minY = local.minOf { it.y }; val maxY = local.maxOf { it.y }
        fun clampAxis(v: Float, lo: Float, hi: Float) = if (lo <= hi) v.coerceIn(lo, hi) else (lo + hi) / 2f
        fun clampInto(r: Box) = Vec2(
            clampAxis(desired.x, r.left - minX, r.right - maxX),
            clampAxis(desired.y, r.top - minY, r.bottom - maxY),
        )
        val inside = clampInto(b.frame)
        if (b.storageInside) return inside
        // Anchored bars pin the apparatus to the page, so it can't leave through the corridor.
        if (bars.any { it.anchored }) return inside
        val corridor = clampInto(b.corridor)
        return if (corridor.distanceTo(desired) < inside.distanceTo(desired)) corridor else inside
    }

    /** Like [clampTranslation], but on the page only (never the corridor to storage). */
    private fun clampInside(desired: Vec2, pose: Pose): Vec2 {
        val b = bounds ?: return desired
        val local = kin.extentPoints(pose.copy(pivot = Vec2.Zero)) { true }
        fun clampAxis(v: Float, lo: Float, hi: Float) = if (lo <= hi) v.coerceIn(lo, hi) else (lo + hi) / 2f
        return Vec2(
            clampAxis(desired.x, b.left - local.minOf { it.x }, b.right - local.maxOf { it.x }),
            clampAxis(desired.y, b.top - local.minOf { it.y }, b.bottom - local.maxOf { it.y }),
        )
    }

    /** State B.1 stylus: the pivot and triangle slide along the axis; the bars stay where they are. */
    private fun slideAlongBars(d: DragSession, p: Vec2) {
        val axis = Vec2.fromAngle(angle.target)
        // the drawn line goes from red tip to red tip, as long as the reading says; a finger leaves the dot between the legs
        val over = if (rules && d.device == InputDevice.STYLUS) kin.halfSep(1f) else 0f
        val s = (p - d.startPointer).dot(axis).coerceIn(-d.startExt0 - over, d.startExt1 + over)
            .let { s ->
                val middle = (d.startExt1 - d.startExt0) / 2f
                val near = together && d.device != InputDevice.STYLUS && abs(s - middle) < MIDDLE
                if (near && !inMiddle) onMiddle?.invoke()
                inMiddle = near
                if (near) middle else s
            }
        pivot.target = d.startPivot + axis * s
        bars[0].ext.target = d.startExt0 + s
        bars[1].ext.target = d.startExt1 - s
    }

    /** State C: swing on a fixed radius around the hinge, so the pivot traces an arc. */
    private fun swing(p: Vec2) {
        val ai = bars.indexOfFirst { it.anchored }
        if (ai < 0) return
        val h = bars[ai].hinge
        if ((p - h).length() < 1f) return
        val current = (pivot.target - h).angle()
        val desired = (p - h).angle()
        val free = arrowFree
        // a joined arrow is no part of the swing: it reaches for what it is joined to, wherever that is
        val theta = approachAngle(current, desired) { a -> fits(swingPose(ai, a).let { if (free) it.copy(triExt = 0f) else it }) } ?: return
        val pose = swingPose(ai, theta)
        if (!free) triAngle.target = pose.triAngle else if (!arrowOut) triAngle.target = normalizeAngle(triAngle.target + angleDelta(angle.target, pose.angle))
        pivot.target = pose.pivot
        angle.target = pose.angle
    }

    private fun swingPose(ai: Int, theta: Float): Pose {
        val h = bars[ai].hinge
        val pos = h + Vec2.fromAngle(theta) * swingRadius
        // Bar 0 anchored: the axis points from the hinge toward the pivot. Bar 1: the opposite way.
        val axisAngle = if (ai == 0) theta else normalizeAngle(theta + PI_F)
        return targetPose().copy(pivot = pos, angle = axisAngle, triAngle = downFrom(axisAngle))
    }

    /** State D: the carriage runs on the segment between the two real hinges. */
    private fun slideBetweenHinges(p: Vec2) {
        val (start, end) = carriageTrack() ?: return
        val v = end - start
        val len = v.length()
        val u = v.normalized()
        val t = if (len < 1e-3f) 0f else (p - start).dot(u).coerceIn(0f, len)
        pivot.target = start + u * settleCarriage(t, start, u, len)
        angle.target = (bars[1].hinge - bars[0].hinge).angle()
    }

    /** The part of the hinge-to-hinge segment the pivot can reach, with both bars fully retracted at the ends. */
    private fun carriageTrack(): Pair<Vec2, Vec2>? {
        if (!bars[0].anchored || !bars[1].anchored) return null
        val h0 = bars[0].hinge; val h1 = bars[1].hinge
        val v = h1 - h0
        val len = v.length()
        val u = v.normalized()
        // as a ruler it goes on over the legs, to the very edge of the page
        val stop = if (rules) 0f else kin.halfSep(1f) + dims.barHalfWidth
        if (len <= 2 * stop) { val mid = h0 + v * 0.5f; return mid to mid }
        return (h0 + u * stop) to (h1 - u * stop)
    }

    // ------------------------------------------------------------------
    // Bars
    // ------------------------------------------------------------------

    private fun moveBar(d: DragSession, i: Int, p: Vec2) {
        val bar = bars[i]
        if (bar.anchored) {
            // In toward the red dot, or toward the middle of the page, whichever is
            // more: when the line is slanted (C after a swing) the two part ways.
            val moved = p - d.startPointer
            val inward = (pivot.target - bar.hinge).normalized()
            val toMiddle = bounds?.let { b -> (b.frame.let { Vec2((it.left + it.right) / 2f, (it.top + it.bottom) / 2f) } - d.startPointer).normalized() }
            val pull = max(moved.dot(inward), toMiddle?.let { moved.dot(it) } ?: 0f)
            if (pull >= wallReleasePull) {
                wallReleases++
                if (d.onLine) lineReleases++
                unanchor(bar, pull)
                evaluateState()
                rebaseline(d, p)
            }
            return
        }
        val b = bounds ?: return
        val axis = Vec2.fromAngle(angle.target) * barDir(i)
        val desired = (d.startExt(i) + (p - d.startPointer).dot(axis)).coerceAtLeast(0f)
        val hit = b.rayHit(pivot.target, axis)
        val wall = (hit.distance - kin.halfSep(unfold.target) - dims.barHalfWidth).coerceAtLeast(0f)
        // a leg that reaches out of sight isn't on the wall it passes: pulled in under it first, it can go onto it
        val maxExt = if (loose && bar.ext.target > wall + 0.5f) Float.MAX_VALUE else wall
        var ext = min(desired, maxExt)
        // near a line or a guide the red tip settles on it (at the wall, the wall wins)
        if (desired < maxExt) ext = settleLeg(i, ext, maxExt) else tipSnaps[i] = null
        // A bar can't close in on the triangle past its gap.
        val here = bar.ext.target
        // with the dot in the middle the other leg goes along, as far as its wall
        val j = 1 - i; val other = bars[j]; val pair = together && !other.anchored && abs(d.startExt0 - d.startExt1) < 0.5f
        val room = if (!pair) 0f else (b.rayHit(pivot.target, axis * -1f).distance - kin.halfSep(unfold.target) - dims.barHalfWidth).coerceAtLeast(0f)
        fun poseWith(v: Float) = targetPose().withExt(i, v).let { if (pair) it.withExt(j, min(v, room)) else it }
        if (!clearsBars(poseWith(ext))) {
            ext = if (clearsBars(poseWith(here))) approachValue(here, ext) { clearsBars(poseWith(it)) } ?: here else here
        }
        bar.ext.target = ext
        if (pair) { if (d.alone == null) d.alone = other.ext.target; other.ext.target = min(ext, room) }
        if (desired >= maxExt && ext >= maxExt && ext >= Cfg.RETRACTED_THRESHOLD && canAnchor(i, hit)) {
            // on a wall it is one foot's doing: the other leg is back where it was
            if (pair) other.ext.target = d.alone ?: 0f
            anchor(i, hit)
        }
    }

    /** The triangle's locked direction while one bar is anchored (State C): straight up the bars. */
    private fun downFrom(axisAngle: Float) = normalizeAngle(if (level) axisAngle + HALF_PI_F else axisAngle - HALF_PI_F)

    /** Where the triangle rests when it is free (States B and B.1): perpendicular to the axis, the way it folds. */
    private fun homeTriAngle(axisAngle: Float) = normalizeAngle(axisAngle + HALF_PI_F)

    private fun anchoredTangentOffset(i: Int, hit: RayHit): Vec2 {
        val axis = Vec2.fromAngle(angle.target)
        val down = axis.perpendicular() * dims.barCenterOffset
        return hit.side.tangent * down.dot(hit.side.tangent)
    }

    /** Would the triangle still keep its gap if bar [i] laid itself flat on the wall at [hit]? If not, the bar just stops at the wall. */
    private fun canAnchor(i: Int, hit: RayHit): Boolean {
        val bar = bars[i]
        val (wasAnchored, wasSide, wasHinge, wasOffset) = listOf(bar.anchored, bar.side, bar.hinge, bar.tangentOffset)
        bar.anchored = true; bar.side = hit.side; bar.hinge = hit.point; bar.tangentOffset = anchoredTangentOffset(i, hit)
        val pose = if (anchoredCount == 1) targetPose().copy(triAngle = downFrom(angle.target), triExt = 0f) else targetPose()
        val ok = arrowFree || clearsBars(pose)
        bar.anchored = wasAnchored as Boolean; bar.side = wasSide as Side?; bar.hinge = wasHinge as Vec2; bar.tangentOffset = wasOffset as Vec2
        return ok
    }

    private fun anchor(i: Int, hit: RayHit) {
        val bar = bars[i]
        bar.anchored = true
        bar.side = hit.side
        bar.hinge = hit.point
        bar.tangentOffset = anchoredTangentOffset(i, hit)

        if (anchoredCount == 2) {
            // Third body joins: the pivot is already on the hinge line, keep it there.
            slideBetweenHinges(pivot.target)
        } else {
            swingRadius = pivot.target.distanceTo(bar.hinge)
            lockTriangle()
        }
    }

    /**
     * Triangle locks (§6), straight up the bars rather than away from the hinge:
     * pointing along the axis put it right across the free bar. It retracts if it wouldn't fit.
     */
    private fun lockTriangle() {
        if (arrowFree) return
        val locked = downFrom(angle.target)
        triAngle.target = locked
        triExt.target = min(triExt.target, maxTriangleExt(pivot.target, locked))
    }

    /** Its arrow, no longer joined, is locked up the bars again on one wall, and at rest off them. */
    internal fun arrowLeft() { if (mode == Mode.C) lockTriangle() }

    /** Both legs slide in, off whatever wall they are on; the arrow and the dot stay. */
    internal fun legsIn() {
        for (bar in bars) { if (bar.anchored) unanchor(bar, pull = 0f); bar.ext.target = 0f }
        evaluateState()
    }

    /** Pulling an anchored bar inward: the bar comes off the wall by the amount pulled; the pivot stays put. */
    private fun unanchor(bar: Bar, pull: Float) {
        val beside = kin.halfSep(1f) + dims.barHalfWidth
        // the dot was over the leg: beside it again
        if (rules && pivot.target.distanceTo(bar.hinge) < beside) pivot.target = bar.hinge + ((pivot.target - bar.hinge).takeIf { it.length() > 1f } ?: bar.side!!.inward).normalized() * beside
        val dist = pivot.target.distanceTo(bar.hinge)
        bar.anchored = false
        bar.side = null
        val ext = (dist - kin.halfSep(unfold.target) - dims.barHalfWidth - pull).coerceAtLeast(0f)
        bar.ext.target = ext
        bar.ext.value = min(bar.ext.value, ext + pull)
        val other = bars.firstOrNull { it.anchored }
        if (other != null) swingRadius = pivot.target.distanceTo(other.hinge)
    }

    // ------------------------------------------------------------------
    // Triangle
    // ------------------------------------------------------------------

    private fun moveTriangle(d: DragSession, p: Vec2) {
        // between open legs it turns with them, and with [level] it is pulled out from there too
        fun turning(g: TriangleGesture) = if (g == TriangleGesture.ROTATIONAL && mode == Mode.B1 && level) TriangleGesture.ASSEMBLY else g
        d.gesture?.let { g -> changeOfMind?.moved(p, pivot.target, if (g == TriangleGesture.ASSEMBLY && level) TriangleGesture.ROTATIONAL else g) }?.let { g ->
            rebaseline(d, p)
            d.gesture = turning(g)
            evenClicks?.begin(triAngle.target); reachMatch?.clear()
        }
        if (d.gesture != TriangleGesture.STYLUS && d.gesture != TriangleGesture.UNDECIDED && pullTip(d, p)) return
        when (d.gesture) {
            TriangleGesture.STYLUS -> if (mode == Mode.B || mode == Mode.D) rotateTriangleStylus(p)
            TriangleGesture.ASSEMBLY -> rotateAssembly(d, p)
            TriangleGesture.UNDECIDED -> {
                val radialDir = (d.startPointer - d.startPivot).normalized().let {
                    if (it == Vec2.Zero) Vec2.fromAngle(d.startTriAngle) else it
                }
                val g = classifyTriangleGesture(p - d.startPointer, radialDir)
                if (g == TriangleGesture.UNDECIDED) return
                d.gesture = turning(g)        // locked until release (§9)
                changeOfMind?.begin(p); evenClicks?.begin(triAngle.target); reachMatch?.clear()
                moveTriangle(d, p)
            }
            TriangleGesture.RADIAL -> {
                val along = (p - d.startPointer).dot(Vec2.fromAngle(d.startTriAngle))
                val max = maxTriangleExt(pivot.target, triAngle.target)
                // pulled in from further out it stops at rest; pushed on from there it makes small circles
                val least = if (!small || d.startTriExt >= Cfg.TRIANGLE_OUT) 0f else if (inside) shortestExt else -kin.triBase(1f)
                val raw = (d.startTriExt + along).coerceIn(least, max)
                if (level && abs(raw) < Cfg.TRIANGLE_OUT) {
                    if (triExt.target != 0f) onLevel?.invoke()
                    settledOn = null; triExt.target = 0f
                    return
                }
                triExt.target = settleOpening(raw, max)
                if (settledOn == null && triExt.target >= 0f) matchReach(max)
            }
            TriangleGesture.ROTATIONAL -> rotateTriangleDetented(d, p)
            null -> {}
        }
    }

    /** The tip goes with the finger, any way at all, where there is something for it ([tipPull]); the legs turn with it. */
    private fun pullTip(d: DragSession, p: Vec2): Boolean {
        if (mode != Mode.B && mode != Mode.B1 && !(bars.any { it.anchored } && arrowFree)) return false
        val stem = kin.triBase(1f) + dims.triHeight
        var want = d.startPivot + Vec2.fromAngle(d.startTriAngle) * (stem + d.startTriExt) + (p - d.startPointer)
        if (tipPull?.invoke(want) != true) want = aims?.invoke(want) ?: return false
        val v = want - pivot.target
        if (v.length() < (if (inside) PivotChain.SHORTEST else dims.triHeight)) return true
        val by = angleDelta(triAngle.target, v.angle())
        triAngle.target = normalizeAngle(triAngle.target + by); triExt.target = v.length() - stem
        // on a wall the legs hold still
        if (bars.none { it.anchored }) angle.target = normalizeAngle(angle.target + by)
        return true
    }

    /** The arrow clicks where its circle is as large as another, half of it or double. */
    private fun matchReach(most: Float) {
        val m = reachMatch ?: return
        val pose = targetPose()
        val r = kin.tipDistance(pose)
        val to = m.settle(r, this, kin.tipDistance(pose.copy(triExt = Cfg.TRIANGLE_OUT)), kin.tipDistance(pose.copy(triExt = most))) ?: return
        triExt.target = (triExt.target + (to - r) / pose.size).coerceIn(0f, most)
    }

    /** Touch/mouse rotation with detents. In B the bars swing with it (compass). */
    private fun rotateTriangleDetented(d: DragSession, p: Vec2) {
        if ((p - pivot.target).length() < 1f) return
        val snapped = if (snapping) (p - pivot.target).angle().let { evenClicks?.settle(it) ?: snapToDetent(it, Cfg.detentCount(triExt.target)) }
            // no steps: it turns by as much as the finger does
            else normalizeAngle(d.startTriAngle + angleDelta((d.startPointer - d.startPivot).angle(), (p - pivot.target).angle()))
        var pose = targetPose().copy(triAngle = snapped)
        if (mode == Mode.B) pose = pose.copy(angle = d.startAngle + angleDelta(d.startTriAngle, snapped))
        // Default for Q3: touch/mouse retract the triangle to fit at the new angle. The fit is
        // measured against the bars where they will be: in B they turn with the triangle, and
        // measured against where they were a turn of a detent or two made the
        // triangle look as if it hit a bar, so the arrow shot all the way in and the apparatus
        // looked folded up.
        pose = pose.copy(triExt = min(pose.triExt, maxTriangleExt(pose.pivot, snapped, pose.angle)))
        if (!fits(pose)) return
        triAngle.target = pose.triAngle
        triExt.target = pose.triExt
        angle.target = pose.angle
    }

    /** Stylus: radius locked, continuous rotation (default for Q1). Stops at angles where it wouldn't fit. */
    private fun rotateTriangleStylus(p: Vec2) {
        if ((p - pivot.target).length() < 1f) return
        var desired = (p - pivot.target).angle()
        if (Cfg.STYLUS_ROTATION_SNAPS) desired = snapToDetent(desired, Cfg.detentCount(triExt.target))
        val start = triAngle.target
        val startAxis = angle.target
        fun poseAt(a: Float): Pose {
            val base = targetPose().copy(triAngle = a)
            return if (mode == Mode.B) base.copy(angle = startAxis + angleDelta(start, a)) else base
        }
        val a = approachAngle(start, desired) { fits(poseAt(it)) } ?: return
        val pose = poseAt(a)
        triAngle.target = pose.triAngle
        angle.target = pose.angle
    }

    /** State B.1 touch/mouse: bars and triangle rotate together around the pivot. */
    private fun rotateAssembly(d: DragSession, p: Vec2) {
        val from = d.startPointer - d.startPivot
        val to = p - pivot.target
        if (from.length() < 1f || to.length() < 1f) return
        val turned = angleDelta(from.angle(), to.angle())
        val delta = angleDelta(d.startAngle, aimLine(d.startAngle + turned))
        val current = angleDelta(d.startAngle, angle.target)
        fun poseAt(dl: Float) = targetPose().copy(angle = d.startAngle + dl, triAngle = d.startTriAngle + dl)
        val dl = approachValue(current, current + angleDelta(current, delta)) { fits(poseAt(it)) } ?: return
        val pose = poseAt(dl)
        angle.target = pose.angle
        triAngle.target = pose.triAngle
    }

    /** §2: maximum extension comes from the real border along the triangle's direction. */
    fun maxTriangleExt(from: Vec2, direction: Float, axisAngle: Float = angle.target): Float {
        val b = bounds ?: return 0f
        val ray = if (loose) b.width + b.height else b.rayHit(from, Vec2.fromAngle(direction)).distance
        val border = (ray - kin.triBase(1f) - dims.triHeight - Cfg.TRIANGLE_TIP_MARGIN).coerceAtLeast(0f)
        return limitByBars(targetPose().copy(pivot = from, angle = axisAngle, triAngle = direction), border)
    }

    /** The furthest the triangle can slide out in its direction before it would come within its gap of a bar. */
    private fun limitByBars(pose: Pose, limit: Float): Float {
        // Tries every whole extension in turn (0, 1, 2 … limit) and stops before the first that
        // crowds a bar. Sliding the triangle out by 1 moves it pose.size, so it can come at most
        // that much nearer a bar: with c of air against the needed gap, the next (c - need) / size
        // extensions are sure to keep it, and are passed over without testing each one. Same answer
        // as testing them all, a few tests instead of hundreds (this runs for every touch sample
        // while the triangle is pulled or turned).
        val need = requiredGap(pose) - 0.01f
        var c = triangleClearance(pose.copy(triExt = 0f))
        if (c < need) return 0f
        var e = 0f
        while (e < limit) {
            val sure = kotlin.math.floor((c - need - CLEAR_SLACK) / pose.size)
            if (sure >= 1f) {
                e = min(limit, e + sure)
                if (e >= limit) return limit
                c = triangleClearance(pose.copy(triExt = e))
                continue
            }
            val next = min(limit, e + 1f)
            c = triangleClearance(pose.copy(triExt = next))
            if (c < need) return e
            e = next
        }
        return limit
    }

    // ------------------------------------------------------------------
    // Constraint helpers
    // ------------------------------------------------------------------

    fun fits(pose: Pose): Boolean {
        if (!clearsBars(pose)) return false
        val b = bounds ?: return true
        if (loose) return true
        return b.allows(kin.extentPoints(pose) { !bars[it].anchored }, margin = -0.5f)
    }

    /** Goes from [from] toward [to] and returns the furthest angle that's still valid, or null if none. */
    private fun approachAngle(from: Float, to: Float, valid: (Float) -> Boolean): Float? =
        approachValue(from, from + angleDelta(from, to), valid)

    private fun approachValue(from: Float, to: Float, valid: (Float) -> Boolean): Float? {
        if (valid(to)) return to
        var best: Float? = null
        val steps = 48
        for (k in 1..steps) {
            val v = from + (to - from) * k / steps
            if (valid(v)) best = v else break
        }
        return best
    }

    // ------------------------------------------------------------------
    // State machine (§13)
    // ------------------------------------------------------------------

    fun evaluateState() {
        if (mode == Mode.CURSOR) return      // the cursor is dragged anywhere; tapping it is the only way out
        val b = bounds ?: return
        if (mode == Mode.A) {
            if (!b.storageContains(pivot.target, Cfg.STORAGE_HYSTERESIS)) {
                // parked on the page: it stays folded until it's picked up
                if (drag == null && !staysOpen) return
                mode = Mode.B
                unfold.target = 1f
            } else {
                // let go at the edge of storage, it goes all the way in
                if (staysOpen && drag == null) pivot.target = homePosition(b)
                return
            }
        } else if (b.storageContains(pivot.target, -Cfg.STORAGE_HYSTERESIS) &&
            // slid under storage with the page, it isn't put away: it is carried there, or sent
            (!roams || drag?.target == DragTarget.PIVOT || pivot.target.distanceTo(homePosition(b)) < 0.5f)) {
            fold()
            return
        }
        val before = mode
        mode = when (anchoredCount) {
            2 -> Mode.D
            1 -> Mode.C
            else -> if (bars.any { it.ext.target >= Cfg.RETRACTED_THRESHOLD }) Mode.B1 else Mode.B
        }
        if ((before == Mode.C || before == Mode.D) && (mode == Mode.B || mode == Mode.B1)) releaseTriangle()
        // D letting go of one wall: the triangle was free to turn and slide out in D, and C locks it
        // straight up the bars. Without this its target stayed where D left it, so the drawn triangle
        // (forced up each step) could stick out past the page's edge by its whole length.
        if (before == Mode.D && mode == Mode.C) lockTriangle()
    }

    /**
     * The calipers let go of the walls: the triangle was locked to the bars, so send it back to its resting
     * place instead of leaving it wherever the lock ended (it used to stay stuck until a reset in storage).
     */
    private fun releaseTriangle() {
        if (arrowFree) {
            // it stays on what it is joined to, and the legs, free now, turn out of its way
            if (!clearsBars(targetPose())) angle.target = normalizeAngle(triAngle.target - HALF_PI_F)
            return
        }
        val home = homeTriAngle(angle.target)
        triAngle.target = home
        triExt.target = min(triExt.target, maxTriangleExt(pivot.target, home))
    }

    /** Entering storage from any state: release, retract and fold everything. */
    private fun fold() {
        mode = Mode.A
        unfold.target = 0f
        scale.target = 1f
        for (bar in bars) {
            bar.anchored = false
            bar.side = null
            bar.ext.target = 0f
        }
        triExt.target = 0f
        angle.target = 0f
        triAngle.target = HALF_PI_F
        drag?.let { if (it.target == DragTarget.TRIANGLE) it.gesture = null }
    }

    // ------------------------------------------------------------------
    // Physics step (fixed timestep)
    // ------------------------------------------------------------------

    fun step(dt: Float = Cfg.STEP_SECONDS) {
        val w = Cfg.FOLLOW_OMEGA
        val z = Cfg.FOLLOW_ZETA
        pivot.step(dt, w, z)
        angle.step(dt, w, z)
        triAngle.step(dt, w, z)
        triExt.step(dt, w, z)
        turnInside(dt)
        for (bar in bars) bar.ext.step(dt, w, z)
        unfold.step(dt, if (unfold.target >= 0.5f) Cfg.UNFOLD_OMEGA else Cfg.FOLD_OMEGA, Cfg.UNFOLD_ZETA)
        if (scale.target != scale.value || scale.velocity != 0f) {
            scale.step(dt, Cfg.FOLD_OMEGA, 1f)
            if (abs(scale.target - scale.value) < 1e-4f && abs(scale.velocity) < 1e-3f) scale.snap(scale.target)
        }
        if (abs(scale.value - builtScale) > 1e-5f) rebuildKin()
        stepCursor(dt)
        tipMarks.target = if (outerFacesMarked) 1f else 0f
        tipMarks.step(dt, Cfg.UNFOLD_OMEGA, 1f)
        if (abs(tipMarks.target - tipMarks.value) < 1e-3f && abs(tipMarks.velocity) < 1e-3f) tipMarks.snap(tipMarks.target)

        applyConstraints()
        recordInk()
    }

    /** The hinges are rigid: project the moving pivot back onto its allowed path, and derive the angles. */
    private fun applyConstraints() {
        when (mode) {
            Mode.C -> {
                val ai = bars.indexOfFirst { it.anchored }
                val h = bars[ai].hinge
                val radial = (pivot.value - h).normalized().let { if (it == Vec2.Zero) Vec2.fromAngle(triAngle.target) else it }
                pivot.value = h + radial * swingRadius
                pivot.velocity -= radial * pivot.velocity.dot(radial)
                val theta = radial.angle()
                val axisAngle = if (ai == 0) theta else normalizeAngle(theta + PI_F)
                // only the value: the target stays where the swing is going, with the triangle's
                // target to match (snapping it here left the two targets out of step after a long swing)
                angle.value = axisAngle
                angle.velocity = 0f
                if (!arrowFree) { triAngle.value = downFrom(axisAngle); triAngle.velocity = 0f }
            }
            Mode.D -> {
                val (start, end) = carriageTrack() ?: return
                val v = end - start
                val u = v.normalized()
                val t = (pivot.value - start).dot(u).coerceIn(0f, v.length())
                pivot.value = start + u * t
                pivot.velocity = u * pivot.velocity.dot(u)
                angle.snap((bars[1].hinge - bars[0].hinge).angle())
            }
            else -> {}
        }
        for (bar in bars) if (bar.anchored) {
            bar.ext.snap(max(0f, pivot.value.distanceTo(bar.hinge) - kin.halfSep(unfold.value) - dims.barHalfWidth))
        }
    }

    /** The pen lifted off the red dot while it drew: the line goes on until the dot has caught up. */
    private var inkTrail = false

    private fun currentInkSource(): InkSource? {
        if (!drawsInk) { inkTrail = false; return null }
        val d = drag
        if (d == null) {
            if (!inkTrail) return null
            if (pivot.value.distanceTo(pivot.target) < 0.1f && pivot.velocity.length() < 1f) { inkTrail = false; return null }
            return inkSource ?: InkSource.PIVOT
        }
        if (d.byTip) return InkSource.TIP
        if (d.device != InputDevice.STYLUS) return null
        if (rules && mode == Mode.B1 && d.target == DragTarget.PIVOT) return InkSource.PIVOT
        if (quiet && (mode == Mode.B || mode == Mode.B1)) return null
        return when {
            d.target == DragTarget.PIVOT && (mode == Mode.C || mode == Mode.D) -> InkSource.PIVOT
            d.target == DragTarget.PIVOT && mode == Mode.B1 && Cfg.B1_STYLUS_DRAWS -> InkSource.PIVOT
            // compass mode: the pen carrying the ring draws, once it has moved (a tap still puts it away)
            d.target == DragTarget.PIVOT && compass && (mode == Mode.B || mode == Mode.B1) &&
                d.travel >= Cfg.tapSlop(d.device) -> InkSource.PIVOT
            d.target == DragTarget.TRIANGLE && d.gesture == TriangleGesture.STYLUS &&
                (mode == Mode.B || mode == Mode.D) -> InkSource.TIP
            else -> null
        }
    }

    /** Ink follows the real (moving) instrument, not the pointer, so it draws what the apparatus draws. */
    private fun recordInk() {
        val src = currentInkSource()
        // compass mode: the tip draws a copy of what the red ring draws
        val dup = src == InkSource.PIVOT && compass && Cfg.COMPASS_DUPLICATES
        if (src == null) {
            // the line under the pen first, then its copy
            if (inkSource != null) ink.endStroke()
            if (tipInk.isOpen) tipInk.endStroke()
            inkSource = null
            return
        }
        if (!dup && tipInk.isOpen) tipInk.endStroke()
        val pt = when (src) {
            InkSource.PIVOT -> pivot.value
            InkSource.TIP -> kin.tip(currentPose())
        }
        if (src != inkSource) ink.beginStroke(pt) else ink.addPoint(pt)
        if (dup) {
            val tip = kin.tip(currentPose())
            if (!tipInk.isOpen) tipInk.beginStroke(tip) else tipInk.addPoint(tip)
        }
        inkSource = src
    }

    // ------------------------------------------------------------------
    // For rendering
    // ------------------------------------------------------------------

    fun barPolygon(i: Int, pose: Pose = currentPose()): List<Vec2> {
        val bar = bars[i]
        val side = bar.side
        return if (bar.anchored && side != null) kin.anchoredBarCorners(bar.hinge, side, bar.tangentOffset)
        else kin.freeBarCorners(pose, i)
    }

    // ------------------------------------------------------------------
    // Measuring: the bars as calipers
    // ------------------------------------------------------------------

    /**
     * The bars as calipers: each bar's inner face (the side toward the pivot), as a line from the
     * bar's top to its bottom, in workspace units. Null unless the apparatus is out on the page,
     * free (B or B.1, no bar on a wall) and fully open.
     */
    fun jaws(pose: Pose = currentPose()): Pair<Pair<Vec2, Vec2>, Pair<Vec2, Vec2>>? {
        if (!measuring) return null
        fun face(i: Int): Pair<Vec2, Vec2> {
            val near = barDir(i) * (kin.halfSep(pose) + pose.ext(i) - dims.barHalfWidth)
            return kin.localToWorkspace(pose, Vec2(near, dims.barTop)) to kin.localToWorkspace(pose, Vec2(near, dims.barBottom))
        }
        return face(0) to face(1)
    }

    /** True while the bars can be read as calipers (see [jaws]). */
    val measuring: Boolean
        get() = (mode == Mode.B || mode == Mode.B1) && bars.none { it.anchored } && unfold.value > 0.98f

    /** Where the calipers' reading is written: the middle of its text, and the angle it lies at (upright). */
    data class ReadingSpot(val at: Vec2, val angle: Float)

    /**
     * Where the calipers' reading goes: on the measuring line, never round the red
     * ring or the triangle, where it got in the way of handling the apparatus. It lies along the
     * line, upright, just to the side of it away from the triangle, in the open stretch between
     * the ring and a bar's inner face (the longer one). Null while the bars are too close for it
     * to fit there: then it isn't shown. [halfW] and [halfH]: half the text's
     * width and height (workspace units).
     */
    fun readingSpot(pose: Pose, halfW: Float, halfH: Float): ReadingSpot? {
        val axis = Vec2.fromAngle(pose.angle)
        val gap = 4f
        // the open stretch on each side of the ring: from the ring to the bar's inner face
        val from = kin.pivotRadius(pose) + gap
        fun to(i: Int) = (kin.halfSep(pose) + pose.ext(i) - dims.barHalfWidth) * pose.size - gap
        val roomy = (0..1).maxBy { to(it) }
        if (to(roomy) - from < 2f * halfW) return null
        val along = barDir(roomy) * (from + to(roomy)) / 2f
        // upright text along the line
        var a = pose.angle
        while (a > HALF_PI_F + 1e-3f) a -= PI_F
        while (a <= -HALF_PI_F + 1e-3f) a += PI_F
        // the text's own "up", and the side of the line away from the triangle's tip
        val up = Vec2(kotlin.math.sin(a), -kotlin.math.cos(a))
        val towardTip = (kin.tip(pose) - pose.pivot).dot(up) > 0f
        val off = (halfH + 2f) * (if (towardTip) -1f else 1f)
        return ReadingSpot(pose.pivot + axis * along + up * off, a)
    }

    /** The gap between the jaws' inner faces, measured along the bars' axis (workspace units). */
    fun jawGap(pose: Pose = currentPose()): Float =
        (kin.halfSep(pose) * 2f + pose.ext0 + pose.ext1 - dims.barHalfWidth * 2f) * pose.size

    /** Where a bar meets the world: the hinge when anchored, otherwise its outer face on the axis. */
    fun contactPoint(i: Int, pose: Pose = currentPose()): Vec2 =
        if (bars[i].anchored) bars[i].hinge else kin.freeContact(pose, i)

    private companion object {
        /** A finger this much past a leg, dp, pushes it all along. */
        const val PUSH = 12f
        /** This near the middle between the legs, dp, a finger's dot clicks into it. */
        const val MIDDLE = 6f
        /** A leg pulled along stops at a pivot this near its red tip's way, dp. */
        const val LEVEL_WIDTH = 3f
    }
}
