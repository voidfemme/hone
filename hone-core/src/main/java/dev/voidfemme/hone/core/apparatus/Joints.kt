package dev.voidfemme.hone.core.apparatus

/*
 * One joint at a time (an experiment, PivotChain.oneJoint). Every place where pivots are joined is
 * a pin. Carrying a dot moves that one place: the arms that reach it or start from it stretch and
 * swing, and every other dot, and a chain's last tip, stay where they are. To carry a whole chain,
 * take it by an arm, or by the red mark on it ([Carry]).
 *
 * Circles that meet tip to tip share a tangent, so a dot can't move without the joints on its
 * circle sliding. They give way on the side where the fewest others hang ([yields]).
 */

/** Puts the place of [p]'s dot at [to], or as near it as the arms and the string allow. */
internal fun PivotChain.moveJoint(p: ChainPivot, to: Vec2) {
    val was = p.centre.target
    if (was.distanceTo(to) < 1e-5f) return
    if (!linked(p)) yields(p)
    val here = mates(p)
    // the arrow that ends nowhere keeps its tip where it is
    val held = if (linked(p)) here.filter { it.next == null && !it.folded && it.machine == null && it.touch == null }.map { it to tip(it, true) } else emptyList()
    val ends = (reaching(p).map { it.centre.target to it.least } + here.mapNotNull { q -> linkedTip(q, true)?.let { it to q.least } } + held.map { it.second to it.first.least }).distinct()
    val lead = leadOf(p)
    // a string that rests on a circle has no length of its own to keep to
    val length = lead.loop?.takeIf { lead.rim == null && isString(lead) }
    val moving = from(lead).map { it in here }
    val pins = if (length == null) emptyList() else pins(lead, true)
    fun fits(x: Vec2) = length == null || StringLoop.fits(pins.mapIndexed { i, q -> if (moving.getOrNull(i) == true) x else q }, length)
    fun ok(x: Vec2) = fits(x) && ends.all { (e, least) -> x.distanceTo(e).let { it >= least - 0.01f || it >= was.distanceTo(e) } }
    // past what they allow it slides along the edge of it, as a pin held by a real string would
    var x = to
    val rest = pins.filterIndexed { i, _ -> moving.getOrNull(i) != true }
    repeat(6) {
        if (ok(x)) return@repeat
        for ((e, least) in ends) if (x.distanceTo(e) < least) {
            val out = (x - e).takeIf { it.length() > 1e-3f } ?: (was - e)
            x = e + out.normalized() * least
        }
        if (!fits(x) && rest.isNotEmpty()) {
            val m = rest.reduce(Vec2::plus) * (1f / rest.size)
            if (fits(m)) x = furthest(m, x, ::fits)
        }
    }
    if (!ok(x)) x = furthest(was, to, ::ok)
    carry(here, x - was)
    for ((q, t) in held) (t - q.centre.target).let { v ->
        q.arm.angle = v.angle(); q.freeLength = maxOf(q.least, v.length()); q.stays = t
    }
    turnThrough()
}

/** The furthest place from [a] toward [b] that is still [ok]. */
private fun furthest(a: Vec2, b: Vec2, ok: (Vec2) -> Boolean): Vec2 {
    var lo = 0f; var hi = 1f
    repeat(20) { val m = (lo + hi) / 2; if (ok(a.lerp(b, m))) lo = m else hi = m }
    return a.lerp(b, lo)
}

/**
 * Before [p]'s dot moves among circles that meet tip to tip: it hangs off the neighbour with the
 * most others on its side, so that side stays exactly as it is and [p]'s own circle gives way.
 * Nothing looks any different for it.
 */
private fun PivotChain.yields(p: ChainPivot) {
    val near = pivots.filter { it.parent == p.id } + listOfNotNull(byId(p.parent))
    if (p.parent.let { it != null && it <= PivotChain.HOST }) return
    if (near.isEmpty()) { restsOn(p); return }
    fun count(from: ChainPivot, but: ChainPivot): Int =
        1 + (pivots.filter { it.parent == from.id } + listOfNotNull(byId(from.parent))).filter { it !== but }.sumOf { count(it, from) }
    val best = near.maxByOrNull { count(it, p) * 2 + (if (it.id == p.parent) 1 else 0) }!!
    if (best.id == p.parent) return
    // the way up from it to the piece that hangs off none, turned round
    val way = arrayListOf(best); while (way.size <= pivots.size) way += byId(way.last().parent) ?: break
    if (way.last().parent != null) return
    val at = joints(true).filter { j -> way.any { it.id == j.from } }.associate { it.from to it.at }
    val r = way.map { radius(it, true) }
    if (r.any { it < PivotChain.MIN_RADIUS } || way.dropLast(1).any { it.id !in at }) return
    val had = way.map { Triple(it.parent, it.side, it.beyond) }; val free = way.map { it.freeLength }
    way[0].parent = null; way[0].beyond = null; way[0].freeLength = r[0]
    for (i in 1 until way.size) {
        val q = way[i]; val up = way[i - 1]; val j = at[up.id]!!
        val c = PivotChain.Rail.Circle(up.centre.target, r[i - 1])
        q.parent = up.id; q.beyond = null; q.freeLength = r[i]
        q.side = c.sides.minByOrNull { c.meet(q.centre.target, it)!!.distanceTo(j) }!!
    }
    if (way.indices.any { kotlin.math.abs(radius(way[it], true) - r[it]) > 0.2f })
        way.forEachIndexed { i, q -> q.parent = had[i].first; q.side = had[i].second; q.beyond = had[i].third; q.freeLength = free[i] }
}

/** A whole chain in hand, by one of its arms or a mark on it: everything joined to it goes along, just as it stands. */
class Carry internal constructor(private val chain: PivotChain, val pieces: List<ChainPivot>, private var last: Vec2) {
    fun move(at: Vec2) { chain.carry(pieces, at - last, rigid = true); last = at; chain.turnThrough() }
}

/** All that is joined to [p] by links, meetings and strings, or null when the apparatus is part of it (that holds it where it is). */
fun PivotChain.whole(p: ChainPivot): List<ChainPivot>? {
    val out = LinkedHashSet<ChainPivot>(); val todo = ArrayDeque<ChainPivot>(); todo += p
    while (todo.isNotEmpty()) {
        val a = todo.removeFirst(); if (!out.add(a)) continue
        if (a.next == PivotChain.HOST || a.parent == PivotChain.HOST || a.id == hostNext || a.guest?.walled == true) return null
        todo += web(a); todo += pivots.filter { it.parent == a.id || it.rim == a.id || it.touch == a.id }
        byId(a.parent)?.let { todo += it }; byId(a.rim)?.let { todo += it }
        for (t in listOfNotNull(a.parent, a.touch)) if (t < PivotChain.HOST) byId(tracks?.lead(t) ?: tracks?.turns(t))?.let { todo += it } else byId(t)?.let { todo += it }
        for (t in listOfNotNull(tracks?.loop(a.id)?.id, tracks?.curve(a.id))) todo += pivots.filter { it.parent == t || it.touch == t }
    }
    return out.toList()
}

/** Takes hold at [at] of all that [p] is joined to, or null when it can't be carried. */
fun PivotChain.carryWhole(p: ChainPivot, at: Vec2): Carry? = if (!oneJoint) null else whole(p)?.let { Carry(this, it, at) }

/** The joined piece whose arm (between its dot and its tip) is under [at], or null. */
fun PivotChain.armAt(at: Vec2, reach: Float = PivotChain.HIT_SLOP): ChainPivot? = if (!oneJoint) null else
    pivots.filter { p -> !p.folded && p.machine == null && (linked(p) || meets(p)) }
        .map { it to distanceToSegment(at, it.centre.value, tip(it)) }.filter { it.second <= reach }.minByOrNull { it.second }?.first
