package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Tilt
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.canTip
import dev.voidfemme.hone.core.apparatus.tip

/**
 * Tipping a pivot's triangle (an experiment; voidfemme, 12/29): hold it with a finger until it clicks, and
 * slide away. The triangle points at the finger, finer the further off that is, and stays as it is when the finger lifts.
 * Lifted without a slide it goes on to the next one: right, left, outward.
 */
class Tipping(private val pivots: PivotLayer, private val neat: () -> Boolean) {
    private var piece: ChainPivot? = null
    private var from = Vec2.Zero
    private var was = 0f
    private var slid = false
    /** It has clicked: the finger tips the triangle now, and pulls the arrow no more. */
    var on = false
        private set
    private val chain get() = pivots.chain
    private val click = Runnable { piece?.let { on = true; was = it.tilt; slid = false; pivots.onCue?.invoke(Cue(CueKind.UNFOLD)); pivots.onSay?.invoke("Slide to tip the triangle, or lift for the next way") } }

    fun began(d: PivotChain.Drag?, at: Vec2) {
        drop()
        if (d == null || d.part != PivotChain.Part.TRIANGLE || !chain.canTip(d.piece)) return
        piece = d.piece; from = at; pivots.postDelayed(click, HOLD)
    }

    /** The arrow of [p] is tipped from now on by the finger at [at], held or not. */
    fun seize(p: ChainPivot, at: Vec2): Boolean {
        drop(); if (!chain.canTip(p)) return false
        piece = p; from = at; click.run(); return true
    }

    /** The finger is at [at], [far] from where it came down. Whether it is tipping. */
    fun moved(at: Vec2, far: Boolean): Boolean {
        val p = piece ?: return false
        if (!on) { if (far) drop() else from = at; return false }
        val v = at - from; if (!slid && v.length() < START) return true
        slid = true; if (v.length() < 1f) return true
        val to = Tilt.settle(angleDelta(chain.angle(p), v.angle()), neat(), v.length())
        if (to == p.tilt) return true
        chain.tip(p, to)
        if (neat() && (to == 0f || Tilt.growth(to).let { g -> g < 8f && kotlin.math.abs(g * 2 - Math.round(g * 2)) < 1e-3f })) pivots.onCue?.invoke(Cue(CueKind.RATIO, listOf(Tilt.growth(to).toDouble())))
        pivots.onSay?.invoke(Tilt.words(to))
        return true
    }

    /** The finger lifted, or ([cancel]) was called off. */
    fun lifted(cancel: Boolean) {
        val p = piece
        if (on && p != null) {
            if (cancel) chain.tip(p, was)
            else if (!slid) { chain.tip(p, Tilt.next(was)); pivots.onCue?.invoke(Cue(CueKind.RATIO, listOf(Tilt.growth(p.tilt).toDouble()))) }
            if (!cancel) pivots.onSay?.invoke(Tilt.words(p.tilt))
        }
        drop()
    }
    private fun drop() { pivots.removeCallbacks(click); piece = null; on = false }

    private companion object {
        /** How long, ms, the arrow is held. */
        const val HOLD = 450L
        /** This far, dp, is a slide. */
        const val START = 8f
    }
}
