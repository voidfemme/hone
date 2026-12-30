package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.*
import kotlin.random.Random
import org.junit.Assert.fail
import org.junit.Test

/**
 * The pivots' and the apparatus's laws, held to by thousands of random gestures (voidfemme, 12/30: "coherent
 * absolutely perfectly predictable rules").
 *
 * 1. A joint is true or it is gone, and only a hand that pulls on it, or what it is part of put away, ends it.
 * 2. A hand moves what it holds: every other dot stays where it is.
 * 3. The page moved and moved back changes nothing.
 * 4. What was can be had back exactly, and from there the same gesture does the same.
 */
class LawTest {
    private val area = WorkspaceBounds(112f, 0f, 900f, 1300f, 16f, 40f, 80f)

    private inner class Table(val seed: Int, val rods: Boolean) {
        val dice = Random(seed); val said = ArrayList<String>()
        val chain = PivotChain().apply { oneJoint = true; branches = true; pulls = true; racks = true; small = true; linkages = rods; spirals = true }
        val e = ApparatusEngine().apply { staysOpen = true; setWorkspace(area); roams = true; rules = true; small = true; together = true; level = true; cursorEnabled = false }
        var riding = false
        val g = Guest(Guest.FIRST, chain, e)
        init { e.moved = { sync() }; e.tapped = { g.tap() != null }; e.tipPull = { g.pulls(it) } }
        fun sync() { g.sync(chain.pivots.any { it.guest == null }, chain.hostTaken, riding); if (g.piece != null || g.free) { chain.host = null; chain.hostDot = null } else { chain.host = e.chainRail(); chain.hostDot = e.pinDot() } }
        fun frame() { e.step(); chain.step(); sync() }
        fun rest() { repeat(600) { frame(); if (e.atRest() && chain.atRest()) return } }
        fun bad(what: String): Nothing { said += stands(); fail("seed $seed${if (rods) " with rods" else ""}: $what\n" + said.takeLast(8).joinToString("\n")); error(what) }
        fun name(id: Int?) = when (id) { PivotChain.HOST, g.id -> g.id; else -> id }

        /** Every joint: which arrow is on which dot (and all the dots on that place), and which circles touch. */
        fun links(): Map<Int, Set<Int>> = chain.pivots.mapNotNull { p -> p.next?.let { n -> name(p.id)!! to (chain.byId(n)?.let { chain.mates(it).map { m -> name(m.id)!! } } ?: listOf(g.id)).toSet() } }.toMap() +
            (chain.hostNext?.let { n -> mapOf(g.id to chain.mates(chain.byId(n)!!).map { it.id }.toSet()) } ?: emptyMap())
        fun meetings(): Set<Set<Int>> = chain.pivots.mapNotNull { p -> p.parent?.let { setOf(name(p.id)!!, name(it)!!) } }.toSet()
        fun dots(): Map<Int, Vec2> = chain.pivots.filter { it.guest == null }.associate { it.id to it.centre.target } + (g.id to e.pivot.target)

        fun kept(was: Map<Int, Set<Int>>, met: Set<Set<Int>>, but: Set<Int>, why: String) {
            val now = links(); for ((a, on) in was) if (a !in but && now[a]?.any { it in on } != true) bad("$why ended the link of $a to $on")
            val m = meetings(); for (x in met) if (x.none { it in but } && x !in m) bad("$why ended the meeting of $x")
        }
        fun still(was: Map<Int, Vec2>, but: Set<Int>, why: String, by: Float = 0.3f) { for ((id, at) in dots()) was[id]?.let { if (id !in but && it.distanceTo(at) > by) bad("$why moved the dot of $id from $it to $at") } }
        /** What is joined is joined: to be seen, not only written down. */
        fun holds(why: String) {
            for (p in chain.pivots) {
                val c = p.centre.value; val t = p.arm.shown.value
                if (!(c.x + c.y + t.x + t.y + chain.radius(p) + chain.angle(p)).isFinite()) bad("$why left ${p.id} nowhere")
                p.next?.let { n -> val to = chain.byId(n)?.centre?.value ?: e.pivot.value; if (t.distanceTo(to) > 0.6f) bad("$why left the arrow of ${p.id} at $t, off its dot at $to") }
            }
            for (j in chain.joints()) for (id in listOf(j.from, j.to)) if (id != PivotChain.HOST) chain.byId(id)?.let { val off = chain.radius(it) - it.centre.value.distanceTo(j.at); if (kotlin.math.abs(off) > 0.6f) bad("$why left the circle of $id $off off its meeting") }
            g.piece?.let { p -> if (p.centre.value.distanceTo(e.pivot.value) > 0.05f) bad("$why split the apparatus from its piece"); if (!p.folded && (p.next != null) && e.kin.tip(e.currentPose()).distanceTo(chain.tip(p)) > 0.6f) bad("$why left the apparatus's arrow off its joint: ${e.kin.tip(e.currentPose())} for ${chain.tip(p)}, ${e.currentPose()}") }
        }

        fun place() = Vec2(200f + dice.nextFloat() * 600f, 200f + dice.nextFloat() * 900f)
        /** Somewhere to go: often onto a dot or a tip. */
        fun goal(from: Vec2, own: Int? = null): Vec2 {
            val spots = (chain.pivots.filter { it.id != own }.flatMap { listOf(it.centre.target, chain.tip(it, true)) } + if (own == g.id) emptyList() else listOf(e.pivot.target, e.kin.tip(e.targetPose()))).ifEmpty { listOf(place()) }
            return when (dice.nextInt(6)) { 0, 1, 2, 3 -> spots.random(dice); 4 -> from + Vec2.fromAngle(dice.nextFloat() * 6.28f) * (dice.nextFloat() * 120f); else -> place() }.let { Vec2(it.x.coerceIn(140f, 890f), it.y.coerceIn(10f, 1290f)) }
        }
        fun way(a: Vec2, b: Vec2, move: (Vec2) -> Unit) { for (i in 1..20) { move(a.lerp(b, i / 20f)); frame() } }

        val pin = ApparatusPin(e)
        init {
            repeat(4) { chain.add(place(), dice.nextFloat() * 6f, 30f + dice.nextFloat() * 80f) }; rest()
            hand(e.pivot.value, place(), "the red dot"); val t = e.kin.tip(e.currentPose()); hand(t, t + (t - e.pivot.value).normalized() * 60f, "the red arrow")
        }
        /** How it all stands, for what went wrong. */
        fun stands() = "    red ${e.mode} ${e.pivot.target} tri ${e.triAngle.target} legs ${e.angle.target} ext ${e.triExt.target} ${e.bars.map { it.ext.target.toInt() to it.anchored }} next of host ${chain.hostNext}; " + chain.pivots.joinToString { p -> "${p.id}@${p.centre.target.x.toInt()},${p.centre.target.y.toInt()} r${chain.radius(p, true).toInt()}" + (p.next?.let { " on $it" } ?: "") + (p.stem?.let { " sits on $it" } ?: "") + (p.parent?.let { " meets $it" } ?: "") + (if (p.folded) " in" else "") }
        fun gesture() {
            said += stands(); val l = links(); val m = meetings(); val d = dots(); val held = chain.pivots.filter { it.guest?.walled == true }.flatMap { chain.mates(it) }.map { it.id }.toSet()
            when (dice.nextInt(14)) {
                0 -> if (chain.pivots.count { it.guest == null } < 6) { val at = place(); said += "a pivot at $at"; chain.add(at, dice.nextFloat() * 6f, 30f + dice.nextFloat() * 80f); rest(); kept(l, m, emptySet(), "a new pivot"); still(d, emptySet(), "a new pivot") }
                1, 2, 3 -> { // a pivot's dot
                    val p = chain.pivots.filter { it.guest == null }.randomOrNull(dice) ?: return; val a = p.centre.value; val h = chain.beginDrag(a, 0f) ?: return
                    val on = chain.mates(h.piece).map { it.id }.toSet(); val b = goal(a, h.piece.id); said += "the ${h.part} of ${h.piece.id} from $a to $b"
                    way(a, b, h::move); chain.inHand = null; rest(); if (h.part != PivotChain.Part.DOT) return
                    // carried off the tip that leads from a wall it comes off it: the only way there is
                    kept(l, m, if (chain.hostNext == null && l[g.id]?.any { it in on } == true && g.piece == null) setOf(g.id) else emptySet(), "carrying the dot of ${h.piece.id}"); still(d, on + chain.mates(h.piece).map { it.id }, "carrying the dot of ${h.piece.id}")
                }
                4, 5, 6 -> { // a pivot's arrow
                    val p = chain.pivots.filter { it.guest == null }.randomOrNull(dice) ?: return; val a = chain.tip(p); val h = chain.Drag(p, PivotChain.Part.TRIANGLE, a); val b = goal(a, p.id); said += "the arrow of ${p.id} from $a to $b"
                    way(a, b, h::move); chain.inHand = null; rest(); kept(l, m, setOf(p.id), "pulling the arrow of ${p.id}"); still(d, emptySet(), "pulling the arrow of ${p.id}")
                }
                7, 8 -> { val a = e.pivot.value; val b = goal(a, g.id); hand(a, b, "the red dot"); kept(l, m, emptySet(), "carrying the red dot"); still(d, held + g.id + (g.piece?.let { q -> chain.mates(q).map { it.id } } ?: emptyList()), "carrying the red dot") }
                9 -> { val a = e.kin.tip(e.currentPose()); val b = goal(a, g.id); val on = held; val arrow = hand(a, b, "the red arrow"); kept(l, m, setOf(g.id), "pulling the apparatus's arrow"); still(d, setOf(g.id) + if (arrow) emptySet() else on, "pulling the apparatus's arrow") }
                10 -> { // a leg to a wall, or off it
                    if (e.bars.any { it.anchored } && dice.nextBoolean()) { said += "a tap on the red dot"; e.pointerDown(e.pivot.value, InputDevice.TOUCH); e.pointerUp(); rest(); kept(l, m, emptySet(), "a tap on the red dot"); still(d, setOf(g.id), "a tap on the red dot"); return }
                    val i = dice.nextInt(2); if (e.bars[i].anchored) return; val leg = e.barPolygon(i).reduce { x, y -> x + y } / 4f; val u = (leg - e.pivot.value).normalized()
                    val arrow = hand(leg, leg + u * 1200f, "leg $i"); kept(l, m, if (arrow) setOf(g.id) else emptySet(), "a foot on a wall"); still(d, setOf(g.id), "a foot on a wall")
                }
                11 -> { // the pen on a line of theirs
                    if (chain.pivots.isEmpty()) return; val p = chain.pivots.random(dice); val a = chain.tip(p)
                    val ride = chain.startLinkedRide(a) ?: chain.rideInside(a) ?: chain.startRide(a) ?: return; val c = chain.centre(p); val r = a - c; val by = dice.nextFloat() * 6f - 3f
                    said += "the pen at the tip of ${p.id}, $a, round by $by"; riding = true
                    for (i in 1..40) { ride.move(c + Vec2.fromAngle(r.angle() + by * i / 40f) * r.length()); frame() }
                    ride.end(); riding = false; rest(); if (ride.points.any { !(it.x + it.y).isFinite() }) bad("the pen drew to nowhere"); kept(l, m, emptySet(), "the pen")
                }
                12 -> { // taken back
                    val at = e.place(); val c = chain.state(); val put = g.piece == null; gesture(); rest(); said += "taken back"
                    val on = e.moved; e.moved = null; e.glideTo(at); chain.restore(c); e.moved = on; g.trust(); sync(); rest(); kept(l, m, emptySet(), "taking back"); still(d, emptySet(), "taking back")
                    if (put == (g.piece == null) && !c.same(chain.state())) bad("taking back left something else")
                }
                else -> page(PageLie(Vec2(dice.nextFloat() * 300f - 150f, dice.nextFloat() * 300f - 150f), if (dice.nextBoolean()) 1f else 0.7f + dice.nextFloat() * 0.8f))
            }
        }
        fun hand(a: Vec2, b: Vec2, what: String): Boolean { said += "$what from $a to $b (${e.mode})"; if (!e.pointerDown(a, InputDevice.TOUCH)) return false; val arrow = e.dragTarget == DragTarget.TRIANGLE; way(a, b) { e.pointerMove(it) }; e.pointerUp(); rest(); said += "  now ${e.mode}"; return arrow }
        fun slide(m: PageLie) { g.hold(); sync(); pin.slide(PageLie(Vec2.Zero), m); chain.slide(m); g.trust(); sync() }
        fun page(m: PageLie) {
            rest(); val l = links(); val met = meetings(); val d = dots(); said += "the page by $m"
            slide(m); rest(); kept(l, met, emptySet(), "the page"); holds("the page")
            for ((id, at) in dots()) if (id != g.id && chain.mates(chain.byId(id)!!).none { it.guest?.walled == true } && m.out(d[id]!!).distanceTo(at) > 0.6f) bad("the page left $id at $at, not ${m.out(d[id]!!)}")
            pin.forget(); slide(m.back); rest(); pin.forget(); still(d, emptySet(), "the page there and back", 0.6f); kept(l, met, emptySet(), "the page back")
        }
    }

    private val runs = System.getenv("LAW")?.split(',')?.map { it.toInt() } ?: (1..(System.getenv("LAWS")?.toInt() ?: 150))
    private val seen = java.util.TreeMap<String, Int>()
    private fun play(rods: Boolean, seeds: Iterable<Int>) {
        val wrong = LinkedHashMap<String, String>(); var n = 0
        for (s in seeds) { val t = Table(s, rods); try { repeat(40) { t.gesture(); n++; t.holds(t.said.lastOrNull() ?: "nothing"); fun c(k: String) { seen.merge(k, 1, Int::plus) }; c("mode " + t.e.mode); c("links " + t.links().size); c("meetings " + t.meetings().size); if (t.chain.holding) c("held"); if (t.links().containsKey(t.g.id)) c("apparatus links") } } catch (x: Throwable) {
            val m = x.message ?: x.toString(); val kind = m.substringAfter(": ").lineSequence().first().replace(Regex("-?[0-9.]+(E-?\\d+)?"), "#"); val c = wrong[kind]; if (c == null || m.length < c.length) wrong[kind] = m } }
        println("LAW $seen")
        if (wrong.isNotEmpty()) fail("${wrong.size} kinds in $n gestures\n" + wrong.values.joinToString("\n\n"))
    }
    @Test fun theLawsHold() = play(false, runs)
    @Test fun theLawsHoldWithRods() = play(true, runs)
}
