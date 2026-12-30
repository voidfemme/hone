package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

/*
 * Undo and redo for the instruments' own moves (an experiment): where the apparatus and every
 * pivot stood, taken when a hand lets go. Going back, the parts glide there as if carried.
 */

/** Every pivot as it stands: places, reaches, meetings, links and speeds. */
class ChainState internal constructor(internal val pieces: List<Piece>, internal val hostNext: Int?) {
    internal data class Piece(
        val id: Int, val at: Vec2, val angle: Float, val length: Float, val parent: Int?, val side: Int, val beyond: Boolean?,
        val next: Int?, val speed: Speed, val reverse: Boolean, val folded: Boolean, val loop: Double?, val machine: Machine?, val phase: Double, val stem: Int?, val hold: Int?,
        val rim: Int? = null, val rimAt: Double = 0.0, val rimIn: Boolean = false, val touch: Int? = null, val tilt: Float = 0f, val spot: Vec2 = Vec2.Zero,
    )

    /** Whether they stand as in [o], but for less than anyone can see. */
    fun same(o: ChainState): Boolean = hostNext == o.hostNext && pieces.size == o.pieces.size && pieces.sortedBy { it.id }.zip(o.pieces.sortedBy { it.id }).all { (a, b) ->
        a.at.distanceTo(b.at) < NEAR && abs(angleDelta(a.angle, b.angle)) * maxOf(a.length, 1f) < NEAR && abs(a.length - b.length) < NEAR &&
            (a.loop == null) == (b.loop == null) && abs((a.loop ?: 0.0) - (b.loop ?: 0.0)) < NEAR &&
            abs(a.tilt - b.tilt) < 0.005f && a.copy(tilt = b.tilt, spot = b.spot, at = b.at, angle = b.angle, length = b.length, beyond = b.beyond, loop = b.loop, phase = b.phase, rimAt = b.rimAt) == b
    }
    internal companion object { const val NEAR = 0.5f }
}

/** Whether the apparatus stands the same in both, but for less than anyone can see. */
fun ApparatusEngine.Place.same(o: ApparatusEngine.Place): Boolean {
    val a = pose; val b = o.pose
    return kind == o.kind && a.pivot.distanceTo(b.pivot) < ChainState.NEAR && (kind != ApparatusEngine.Place.Kind.OUT ||
        mode == o.mode && abs(angleDelta(a.angle, b.angle)) < 0.005f && abs(angleDelta(a.triAngle, b.triAngle)) < 0.005f &&
        abs(a.triExt - b.triExt) < ChainState.NEAR && abs(a.ext0 - b.ext0) < ChainState.NEAR && abs(a.ext1 - b.ext1) < ChainState.NEAR &&
        abs(scale - o.scale) < 0.005f && anchors.map { it?.side } == o.anchors.map { it?.side })
}

/** Whether they were taken on the same page area: a turned tablet moves the instruments, and that is no move of the hand's. */
fun ApparatusEngine.Place.sameRoom(o: ApparatusEngine.Place): Boolean = bounds == o.bounds

/**
 * The instruments' moves, in one line with the page's own changes: [top] is the page's latest
 * change (any object that is its own only while it is the latest), so undo always takes back
 * whichever of the two came last.
 */
class Moves(private val top: () -> Any?, private val topAhead: () -> Any?) {
    /** [second]: where the second apparatus stood, while there is one. */
    class State(val place: ApparatusEngine.Place, val chain: ChainState, val second: ApparatusEngine.Place? = null) {
        fun same(o: State) = place.same(o.place) && chain.same(o.chain) && (second == null || o.second == null || second.same(o.second))
    }
    /** [ink]: the move drew, too, so one undo takes back both. [first]: the move is taken back before its ink. */
    private class Entry(val state: State, val mark: Any?, val ink: Boolean, val first: Boolean)

    private val past = ArrayDeque<Entry>()
    private val ahead = ArrayDeque<Entry>()
    private var last: State? = null
    private var lastTop: Any? = null

    val canUndo get() = past.lastOrNull()?.let { due(it, top()) } == true
    val canRedo get() = ahead.lastOrNull()?.let { due(it, topAhead()) } == true
    /** Something of theirs is left to take back at all. */
    val any get() = past.isNotEmpty()

    private fun due(e: Entry, top: Any?) = top == null || e.mark === top

    /** The hand is off, and they stand as [now]. [drew]: it drew a line on the way. */
    fun note(now: State, drew: Boolean) {
        val was = last; val t = top()
        last = now
        val inked = drew && t !== lastTop
        lastTop = t
        if (was == null || !was.place.sameRoom(now.place) || was.same(now)) return
        past += Entry(was, t, drew, first = inked)
        while (past.size > MOST) past.removeFirst()
        ahead.clear()
    }

    /** Whether [now] is a move to note: they stand otherwise than they last did. */
    fun moved(now: State): Boolean = last?.let { it.place.sameRoom(now.place) && !it.same(now) } == true

    /** The page changed: what was undone can't come back. */
    fun changed() { ahead.clear() }
    /** They stand as [now], and no hand did it: nothing to take back. */
    fun settle(now: State) { last = now }
    fun forget() { past.clear(); ahead.clear(); last = null }

    /** One step back. [page] takes back the page's latest change (false: there was none). False when nothing was left. */
    fun undo(go: (State) -> Unit, page: () -> Boolean): Boolean = step(past, ahead, top, topAhead, go, page)
    fun redo(go: (State) -> Unit, page: () -> Boolean): Boolean = step(ahead, past, topAhead, top, go, page)

    private fun step(from: ArrayDeque<Entry>, to: ArrayDeque<Entry>, top: () -> Any?, other: () -> Any?, go: (State) -> Unit, page: () -> Boolean): Boolean {
        fun move(e: Entry) {
            from.removeLast()
            last?.let { to += Entry(it, other(), e.ink, !e.first) }
            last = e.state; go(e.state)
        }
        val e = from.lastOrNull()
        if (e != null && due(e, top())) { move(e); if (e.ink && e.first) page(); lastTop = this.top(); return true }
        if (!page()) return false
        // its ink went first: the move that drew it goes with it
        from.lastOrNull()?.let { if (it.ink && !it.first && it.mark === top()) move(it) }
        lastTop = this.top()
        return true
    }
    private companion object { const val MOST = 100 }
}

/** Every pivot as it stands now (where it is going, not on the way there). */
fun PivotChain.state() = ChainState(pivots.map { p ->
    ChainState.Piece(p.id, p.centre.target, angle(p, true), radius(p, true), p.parent, p.side, p.beyond, p.next, p.speed, p.reverse, p.folded, p.loop, p.machine, p.phase, p.stem, p.hold, p.rim, p.rimAt, p.rimIn, p.touch, p.tilt, if (p.parent == null) Vec2.Zero else p.spot)
}, hostNext)

/** Back to [s]: pieces that are still there glide, others appear or go. */
fun PivotChain.restore(s: ChainState) {
    put(s.pieces.map { o ->
        val p = byId(o.id) ?: ChainPivot(o.id, o.at, o.angle, o.length)
        p.centre.target = o.at; p.arm.angle = o.angle; p.freeLength = o.length
        p.parent = o.parent; p.side = o.side; p.beyond = o.beyond; p.next = o.next
        p.speed = o.speed; p.reverse = o.reverse; p.folded = o.folded; p.loop = o.loop; p.machine = o.machine; p.phase = o.phase; p.stem = o.stem; p.hold = o.hold; p.rim = o.rim; p.rimAt = o.rimAt; p.rimIn = o.rimIn; p.touch = o.touch; p.tilt = o.tilt; p.spot = o.spot
        p
    }, s.hostNext)
}
