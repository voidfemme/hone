package dev.voidfemme.hone

import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.Drift
import dev.voidfemme.hone.core.apparatus.PageLie
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Track
import dev.voidfemme.hone.core.apparatus.Vec2

/**
 * While the pen draws along pivots that are partly out of sight, the page goes along ([Drift] says how far; an experiment:
 * [Trial.FOLLOW], for pivots that are pins in the page; voidfemme, 12/29).
 *
 * The page slides at once, but the pivots, the apparatus and the line keep their places until the pen lifts: only what is
 * drawn of them is [gone] further on, and the pen is that much further on for them. Then everything gets its new place in one go,
 * and after that the line goes in.
 */
class Alongside(private val page: HonePage) : PivotLayer.Slide {
    private val chain get() = page.pivots.chain
    private var now: Drift? = null
    private var along = true

    /** The pen is on a line that the page may follow: the pins wait for their new places. */
    override val riding get() = now != null
    override val gone: Vec2 get() = now?.gone ?: Vec2.Zero

    override fun began(r: PivotChain.PenRide, at: Vec2) {
        now = null
        if (!page.pins.on || !page.still || page.tools.any { it.inHand }) return
        // on a wall the apparatus stays where it is, so what hangs on it can't go along
        if (!page.pins.free(page.hostTool) && chain.hostTaken) return
        val v = page.viewRect() ?: return; val d = page.density
        val (rails, all) = rails(r); if (rails.isEmpty()) return
        now = Drift(Box((v.left / d).toDouble(), (v.top / d).toDouble(), (v.right / d).toDouble(), (v.bottom / d).toDouble()), page.slideRoom()).also { it.rails(rails, always = all); it.pen(at, along) }
    }

    /** What the pen can come to from where it is, and whether it counts though its dots are all in sight. */
    private fun rails(r: PivotChain.PenRide): Pair<List<Drift.Rail>, Boolean> {
        along = true
        return when (r) {
            is PivotChain.StringRide -> string(r.lead.id) to false
            is PivotChain.GearRide -> {
                val round = chain.leadCircle(r.lead)
                if (r.arm == 0 && r.lead.machine == null && round != null) listOf(circle(r.on, round)) to false
                else {
                    // an arrow pulled along the curve itself, which turns this way and that: only the slow slide at the edge
                    along = false
                    val c = r.gears.curve()
                    val xy = (0 until c.size / 2).map { Vec2(c[2 * it], c[2 * it + 1]) }
                    listOfNotNull(box(xy)?.let { Drift.Rail(r.lead.id, it, chain.centre(r.lead)) }) to true
                }
            }
            else -> met(r.on) to false
        }
    }

    private fun box(p: List<Vec2>): Box? = if (p.isEmpty()) null else Box(p.minOf { it.x }.toDouble(), p.minOf { it.y }.toDouble(), p.maxOf { it.x }.toDouble(), p.maxOf { it.y }.toDouble())
    private fun circle(id: Int, c: PivotChain.Rail.Circle) = Drift.Rail(id, Box((c.c.x - c.r).toDouble(), (c.c.y - c.r).toDouble(), (c.c.x + c.r).toDouble(), (c.c.y + c.r).toDouble()), c.c)
    /** An ellipse, once for each of its pins. */
    private fun string(lead: Int): List<Drift.Rail> {
        val l = chain.byId(lead) ?: return emptyList(); val b = box(chain.string(l)?.outline ?: return emptyList()) ?: return emptyList()
        return chain.pins(l).mapIndexed { i, p -> Drift.Rail(PINS - 100 * lead - i, b, p) }
    }

    /** Everything that meets, from the rail [start] on. */
    private fun met(start: Int): List<Drift.Rail> {
        val js = chain.joints(); val seen = linkedSetOf(start); val next = arrayListOf(start)
        while (next.isNotEmpty()) { val at = next.removeAt(next.lastIndex); for (j in js) { val o = if (j.from == at) j.to else if (j.to == at) j.from else continue; if (seen.add(o)) next += o } }
        return seen.flatMap { id ->
            val lead = if (id < PivotChain.HOST) chain.tracks?.lead(id) else null
            if (lead != null) return@flatMap string(lead)
            when (val r = chain.railOf(id)) {
                is PivotChain.Rail.Circle -> listOf(circle(id, r))
                // a line on the page has no dot: its middle stands for one. One that goes on for ever ends nowhere to go to
                // a spiral goes on out: as far as its next turn
                is dev.voidfemme.hone.core.apparatus.Coil -> listOfNotNull(box(r.outline())?.let { Drift.Rail(id, it, r.c) })
                is Track -> if (r.open) emptyList() else box(r.way.span.toList().map { it + r.off })!!.let { b -> listOf(Drift.Rail(id, b, Vec2(b.centerX.toFloat(), b.centerY.toFloat()))) }
                else -> emptyList()
            }
        }
    }

    override fun pen(at: Vec2) { val f = now ?: return; page.slide(f.pen(at, along)) }
    override fun frame(dt: Float): Boolean { val f = now ?: return false; val by = f.step(dt); if (by == Vec2.Zero) return false; page.slide(by); return true }

    override fun lifted(): PageLie? {
        val f = now ?: return null
        now = null
        if (f.gone == Vec2.Zero) return null
        val was = page.pins.lie
        page.slid()
        return was.to(page.pins.lie)
    }

    /** Another page is open: there is nothing left to follow. */
    fun drop() { if (now != null) { now = null; page.slid(false) } }

    private companion object { const val PINS = -1_000_000 }
}
