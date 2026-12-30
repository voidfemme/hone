package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.StringLoop

/** Reads, out of the instruments as they stand, every path they show. It only looks: nothing in them changes. */
object Loci {
    /** One path: [key] is the same for as long as it is the same part's, wherever that goes. */
    data class Found(val key: String, val name: String, val locus: Locus)

    fun of(engine: ApparatusEngine, chain: PivotChain): List<Found> {
        val out = ArrayList<Found>()
        if (engine.mode != Mode.A && engine.mode != Mode.CURSOR && engine.unfold.target >= 0.5f) {
            // the line between the legs, once one is out
            if (engine.bars.any { it.anchored || it.ext.value > 2f }) {
                val a = engine.contactPoint(0); val b = engine.contactPoint(1)
                if (a.distanceTo(b) > 1f) out += Found("legs", "between the legs", Locus.Line(a, b))
            }
            if (engine.compass || chain.hostJoined || chain.hostNext != null) of(engine.chainRail())?.let { out += Found("apparatus", if (it is Locus.Line) "the arrow's track" else "the apparatus's circle", it) }
        }
        for (p in chain.pivots) if (p.guest == null && !p.folded && !chain.linked(p)) of(chain.railOf(p.id))?.let { out += Found("pivot ${p.id}", "a pivot's circle", it) }
        for (l in chain.leads()) {
            if (chain.isString(l)) { chain.string(l)?.let { out += Found("string ${l.id}", "the string's curve", of(it)) }; continue }
            chain(chain, l)?.let { out += Found("curve ${l.id}", "what the chain draws", it) }
            if (l.id != chain.hostNext && l.guest == null && l.machine == null && !chain.racked(l)) of(chain.leadCircle(l))?.let { out += Found("pivot ${l.id}", "the first circle", it) }
        }
        return out
    }

    private fun of(r: PivotChain.Rail?): Locus? = when (r) {
        is PivotChain.Rail.Circle -> if (r.r > 1f) Locus.Circle(r.c, r.r) else null
        is PivotChain.Rail.Line -> if (r.a.distanceTo(r.b) > 1f) Locus.Line(r.a, r.b) else null
        is dev.voidfemme.hone.core.apparatus.Track, is dev.voidfemme.hone.core.apparatus.Coil, null -> null
    }
    private fun of(s: StringLoop) = Locus.Loop(s.pins, s.length)

    /** What [lead]'s chain draws, or null when it isn't one that turns. */
    fun chain(chain: PivotChain, lead: ChainPivot): Locus.Chain? {
        val g = chain.gearsOf(lead) ?: return null
        if (g.rack != null) return null
        val arms = g.arms.map { Locus.Arm(it.reach.toFloat(), it.angle.toFloat(), it.turns) }
        return Locus.Chain(g.middle, arms, (g.turns ?: PivotChain.MOST_TURNS).toInt(), g.turns != null)
    }
}
