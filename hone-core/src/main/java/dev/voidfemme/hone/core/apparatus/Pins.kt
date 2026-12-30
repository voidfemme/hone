package dev.voidfemme.hone.core.apparatus

import kotlin.math.max

/*
 * Pivots as pins in the page (an experiment; voidfemme, 12/29): the instruments keep their places on
 * the glass, and when the page moves or is magnified under them they are carried along with it.
 */

/**
 * Where the page lies in the instruments' view: a place p on the page (dp, at its own size) is seen
 * at p * [k] + [at]. The same thing also says how to get from one such view to another ([to]).
 */
data class PageLie(val at: Vec2, val k: Float = 1f) {
    /** Where the page's place [p] is seen. */
    fun out(p: Vec2) = p * k + at
    /** The page's place seen at [q]. */
    fun into(q: Vec2) = (q - at) / k
    /** What carries everything seen with this lie to where it is seen with [o]. */
    fun to(o: PageLie): PageLie { val r = o.k / k; return PageLie(o.at - at * r, r) }
    val back: PageLie get() = PageLie(-at / k, 1f / k)
}

/** Every piece carried along by [m], the ones on their way somewhere too: nothing glides, meets or parts. A dot that is held to the glass stays, and the arrows to it and from it give. */
fun PivotChain.slide(m: PageLie) {
    for (p in pivots) {
        if (held(p)) { if (p.next != null) p.freeLength *= m.k; p.spot *= m.k; continue }
        carry(p.centre, m); carry(p.arm.shown, m)
        p.freeLength *= m.k; p.spot = if (p.touch == null) p.spot * m.k else m.out(p.spot); p.pole = m.out(p.pole)
        p.loop = p.loop?.times(m.k)
    }
    if (!holding) return
    turnThrough()
    // an arrow that a held dot has the other end of is there at once
    for (p in pivots) if (p.next != null) p.arm.shown.snap(tip(p))
}
/** Some dot is held to the glass by an apparatus on a wall. */
val PivotChain.holding: Boolean get() = pivots.any { it.guest?.walled == true }

internal fun carry(f: Vec2Follower, m: PageLie) { f.value = m.out(f.value); f.target = m.out(f.target); f.velocity = f.velocity * m.k }

/** The same pieces, seen through [m]. */
fun ChainState.through(m: PageLie) = ChainState(pieces.map { it.copy(at = m.out(it.at), spot = it.spot * m.k, length = it.length * m.k, loop = it.loop?.times(m.k)) }, hostNext)

/** Without the apparatus: what was joined to it stands free. */
fun ChainState.alone(): ChainState {
    val here = pieces.filter { it.id < Guest.FIRST }; val ids = here.mapTo(HashSet()) { it.id }
    fun Int?.stays() = takeIf { it != null && (it < PivotChain.HOST || it in ids) }
    // a string that went round an apparatus's dot is loose
    fun whole(p: ChainState.Piece): Boolean { var at = p; repeat(pieces.size) { val n = at.next ?: return true; at = here.firstOrNull { it.id == n } ?: return false }; return true }
    return ChainState(here.map { p -> p.copy(parent = p.parent.stays(), next = p.next.stays(), stem = p.stem.stays(), hold = p.hold.stays(), rim = p.rim.stays(), touch = p.touch.stays(), loop = p.loop.takeIf { whole(p) }) }, null)
}

val ChainState.empty get() = pieces.isEmpty()

/** Everything that joins the pieces to the apparatus comes apart. Whether there was anything. */
fun PivotChain.partFromHost(): Boolean {
    val met = pivots.filter { it.parent == PivotChain.HOST }; val linked = links().filter { it.from == PivotChain.HOST || it.to == PivotChain.HOST }
    met.forEach { part(it) }; linked.forEach { part(it) }
    return met.isNotEmpty() || linked.isNotEmpty()
}

/**
 * One apparatus that lies on the page while no foot of it is on a wall. Its dot goes where the page goes; magnified, its arrow's
 * tip and its legs stay on what they were on, and its own parts keep their size. What they stand on is
 * remembered on the page, so magnifying and back again leaves it exactly as it was.
 */
class ApparatusPin(val engine: ApparatusEngine) {
    /** On the page: the dot, how far the arrow's tip and the middle of each leg are from it (null: that one is in). */
    private class Stand(val dot: Vec2, val reach: Float?, val legs: List<Float?>)
    private var stand: Stand? = null
    /** What the engine was told for it: anything else since is a hand's doing. */
    private var told: List<Any> = emptyList()
    private fun now(): List<Any> = with(engine) { listOf(pivot.target, triExt.target, bars[0].ext.target, bars[1].ext.target) }

    /** It lies on the page: out, and no foot on a wall. */
    val free: Boolean get() = (engine.mode == Mode.B || engine.mode == Mode.B1) && engine.bars.none { it.anchored }

    fun forget() { stand = null }

    private fun read(lie: PageLie): Stand {
        val now = now()
        stand?.takeIf { told == now }?.let { return it }
        val p = engine.targetPose()
        return Stand(lie.into(p.pivot), p.triExt.takeIf { engine.arrowOut }?.let { (it + stem(engine.kin)) / lie.k },
            List(2) { i -> p.ext(i).takeIf { it >= ApparatusConfig.RETRACTED_THRESHOLD }?.let { (it + engine.kin.halfSep(1f)) / lie.k } }).also { stand = it; told = now }
    }

    /** The page lay as [from] says, and now as [to]. */
    fun slide(from: PageLie, to: PageLie) {
        if (!free) { forget(); return }
        val s = read(from); val e = engine
        carry(e.pivot, from.to(to)); e.pivot.target = to.out(s.dot)
        fun set(f: Follower, v: Float) { val by = v - f.target; f.target = v; f.value = max(0f, f.value + by) }
        if (from.k != to.k) {
            s.reach?.let { r -> e.triExt.let { f -> val v = out(r * to.k - stem(e.kin), e.small); val by = v - f.target; f.target = v; f.value = if (v < 0f) f.value + by else max(0f, f.value + by) } }
            for (i in 0..1) s.legs[i]?.let { set(e.bars[i].ext, max(ApparatusConfig.RETRACTED_THRESHOLD, it * to.k - e.kin.halfSep(1f))) }
        }
        told = now()
    }

    /** Where it is ([ApparatusEngine.place]), on the page while it lies there: the same however the page is moved. */
    fun place(lie: PageLie): ApparatusEngine.Place {
        val p = engine.place()
        if (!free || p.kind != ApparatusEngine.Place.Kind.OUT) return p
        val s = read(lie); val kin = engine.kin
        return p.on(p.pose.copy(pivot = s.dot, triExt = s.reach?.minus(stem(kin)) ?: p.pose.triExt,
            ext0 = s.legs[0]?.minus(kin.halfSep(1f)) ?: p.pose.ext0, ext1 = s.legs[1]?.minus(kin.halfSep(1f)) ?: p.pose.ext1), listOf(s.reach != null, s.legs[0] != null, s.legs[1] != null))
    }

    companion object {
        /** An arrow that is out stays out, one way or, for a [small] circle, the other. */
        private fun out(ext: Float, small: Boolean) = if (small && ext < 0f) minOf(-ApparatusConfig.TRIANGLE_OUT, ext) else max(ApparatusConfig.TRIANGLE_OUT, ext)
        private fun stem(kin: ApparatusKinematics) = kin.triBase(1f) + kin.dims.triHeight
        private fun ApparatusEngine.Place.on(pose: Pose, out: List<Boolean>?) = ApparatusEngine.Place(kind, mode, pose, anchors, scale, dimsScale, bounds, out)

        /** A place taken with [place], on the glass again as the page lies now. */
        fun seen(p: ApparatusEngine.Place, lie: PageLie, small: Boolean = false, level: Boolean = false): ApparatusEngine.Place {
            val out = p.outOnPage ?: return p
            val kin = ApparatusKinematics(ApparatusDims(p.dimsScale, level)); val q = p.pose
            fun leg(i: Int) = if (out[i + 1]) max(ApparatusConfig.RETRACTED_THRESHOLD, (q.ext(i) + kin.halfSep(1f)) * lie.k - kin.halfSep(1f)) else q.ext(i)
            return p.on(q.copy(pivot = lie.out(q.pivot), triExt = if (out[0]) out((q.triExt + stem(kin)) * lie.k - stem(kin), small) else q.triExt, ext0 = leg(0), ext1 = leg(1)), null)
        }
    }
}

/** The sign at the frame's edge for something out of sight: where its tip is, which way it points, and how long it is. */
class EdgeMark(val at: Vec2, val angle: Float, val size: Float) {
    companion object {
        const val INSET = 6f
        const val LEAST = 9f
        const val MOST = 24f
        /** How far off (dp) a sign has lost most of what makes it larger than the smallest. */
        const val FAR = 600f

        /** The sign for [p] in a frame from ([left], [top]) to ([right], [bottom]), on the way to it from the middle; null while it is in sight. The nearer, the larger. */
        fun of(p: Vec2, left: Float, top: Float, right: Float, bottom: Float): EdgeMark? {
            if (p.x in left..right && p.y in top..bottom) return null
            val mid = Vec2((left + right) / 2, (top + bottom) / 2); val v = p - mid
            val w = (right - left) / 2 - INSET; val h = (bottom - top) / 2 - INSET
            if (w <= 0f || h <= 0f) return null
            val t = minOf(if (v.x == 0f) Float.MAX_VALUE else w / kotlin.math.abs(v.x), if (v.y == 0f) Float.MAX_VALUE else h / kotlin.math.abs(v.y))
            val off = Vec2(p.x - p.x.coerceIn(left, right), p.y - p.y.coerceIn(top, bottom)).length()
            return EdgeMark(mid + v * t, v.angle(), LEAST + (MOST - LEAST) * kotlin.math.exp(-off / FAR))
        }
    }
}
