package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Guest
import dev.voidfemme.hone.core.apparatus.Vec2

/**
 * Each apparatus on the page is one of the pivots, wherever a pivot can be (an experiment: [Trial.GUEST]; voidfemme, 12/29).
 * [Guest] keeps the two one; here is when it is one, and who is told. While a practice lesson is on it isn't: the lessons
 * teach how it is joined on its own terms.
 */
class Guests(private val page: HonePage) {
    private val chain get() = page.pivots.chain
    private val all = LinkedHashMap<ApparatusLayer, Guest>()

    var on = false
        private set

    fun turn(to: Boolean) {
        for (t in page.tools) if (t !in all) {
            val g = Guest(Guest.FIRST + all.size, chain, t.engine); all[t] = g
            t.engine.moved = { page.pivots.apparatusMoved() }
            t.engine.tapped = { g.tap()?.also { if (it.isNotEmpty()) page.host.say(it); page.pivots.wake() } != null }
            t.engine.tipPull = { at -> g.pulls(at) }
            t.sweeps = { g.piece?.let { !chain.linked(it) || chain.leadOf(it) === it } ?: true }
            t.fingerIsPivots = { at -> g.coveredAt(Vec2(at.x / page.density, at.y / page.density)) }
        }
        if (to == on) return
        on = to; sync(); page.pivots.apparatusMoved(); page.trials.settled()
    }

    /** Whether [t] is a piece now, or is about to be. */
    fun takes(t: ApparatusLayer) = wanted(t) && all[t]?.let { it.free || it.piece != null } == true
    /** The page is about to move, and [t] has a foot on a wall: what is joined to it goes along, and its arrow reaches after it. */
    fun hold(t: ApparatusLayer) { if (wanted(t)) all[t]?.let { it.hold(); sync() } }
    // on a page with nothing to join it is just the apparatus
    private fun wanted(t: ApparatusLayer) = on && page.practice == null && t in page.tools &&
        (chain.pivots.any { it.guest == null } || page.tools.any { it !== t && all[it]?.free == true })

    private var still = false
    private var lesson = false
    /** How things were joined when a hand took hold of one. */
    private class Before(val guest: Guest, val joints: Int, val links: Int, val folded: Boolean)
    private var before: Before? = null

    /** Puts right whatever moved since the last time, on either side. */
    fun sync() {
        if (still || all.isEmpty()) return
        val taught = page.practice != null; val other = taught != lesson; lesson = taught
        if (before == null) all.values.firstOrNull { it.engine.isHeld }?.let { g -> before = Before(g, chain.joints().size, chain.links().size, g.piece?.folded == true) }
        // what one of them moves may be the other
        for (pass in 0..1) {
            var again = false
            for ((t, g) in all) {
                g.sync(wanted(t), page.hosts(t) && chain.hostTaken, page.pivots.riding)
                if (g.toldEngine) t.wake()
                if (g.toldChain) { page.pivots.wake(); again = true }
            }
            if (!again) break
        }
        before?.takeIf { !it.guest.engine.isHeld }?.let { b -> before = null; b.guest.piece?.let { page.pivots.sayJoined(it, b.joints, b.links, b.folded) } }
        if (other) page.trials.settled()
    }

    /** Undo puts both sides back itself, each to where it stood. */
    fun restoring(both: () -> Unit) { still = true; try { both() } finally { still = false }; trust(); page.pivots.apparatusMoved() }
    /** The page moved with all of them on it. */
    fun trust() { for (g in all.values) g.trust() }

    /** Whether the pen at [at] (the instruments' dp) on [t] is on a line of the pieces that it is one of. */
    fun penRides(t: ApparatusLayer, at: Vec2) = on && all[t]?.penRides(at) == true
}
