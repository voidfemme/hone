package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.ApparatusPin
import dev.voidfemme.hone.core.apparatus.ChainState
import dev.voidfemme.hone.core.apparatus.EdgeMark
import dev.voidfemme.hone.core.apparatus.PageLie
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.alone
import dev.voidfemme.hone.core.apparatus.empty
import dev.voidfemme.hone.core.apparatus.holding
import dev.voidfemme.hone.core.apparatus.partFromHost
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.slide
import dev.voidfemme.hone.core.apparatus.state
import dev.voidfemme.hone.core.apparatus.through

/**
 * The pivots are pins in the page, and an apparatus lies on it, unless a foot is on a wall: then it stays on the glass
 * (an experiment: [Trial.PIN]; voidfemme, 12/29). They keep their places in the window, as ever, and [follow] carries them
 * along whenever the page is shown elsewhere or at another size. What is out of sight has a sign at the page's edge.
 */
class Pins(private val page: HonePage) : PivotLayer.Edge {
    private val chain get() = page.pivots.chain
    private val held = HashMap<ApparatusLayer, ApparatusPin>()
    private fun pin(t: ApparatusLayer) = held.getOrPut(t) { ApparatusPin(t.engine) }

    var on = false
        private set
    /** Where the page lies, as the instruments last knew it. */
    var lie = PageLie(Vec2.Zero)
        private set

    fun turn(to: Boolean) {
        for (t in page.tools) { t.engine.roams = to; t.within = if (to) { -> cut(t) } else null; t.slid = if (to) { -> if (pin(t).free) page.follows.gone else Vec2.Zero } else null }
        page.pivots.pinned = to; page.pivots.edge = if (to) this else null
        if (to == on) return
        on = to; docId = null
        if (to) { page.pageLie()?.let { lie = it }; docId = page.document.id; held.clear() } else {
            // nothing stays where it can't be reached
            glide?.cancel()
            val v = view()
            if (v != null) for (p in chain.pivots.toList()) if (p.guest == null) { val c = p.centre.target; if (!has(v, c)) chain.moveDot(p, Vec2(c.x.coerceIn(v.left, v.right), c.y.coerceIn(v.top, v.bottom))) }
            for (t in page.tools) { t.engine.allInSight(); if (pin(t).free && v != null && !has(v, t.engine.pivot.target)) t.engine.goHome(); t.wake() }
            page.pivots.wake()
        }
        page.trials.moves?.forget()
    }

    // ---------- along with the page ----------

    private var docId: String? = null
    /** The pins of the other documents, where they stand on their pages, while the app runs. */
    private val elsewhere = HashMap<String, ChainState>()
    private var coming = false

    /** The page is shown elsewhere, larger, or is another one: the pins go with it. */
    fun follow() {
        if (!on) return
        // the pen is on their rails, and the page goes along with it: they get their places when it lifts
        if (page.follows.riding) { if (docId == page.document.id) return; page.follows.drop() }
        val to = page.pageLie() ?: return
        val id = page.document.id
        if (docId != id) { leave(); docId = id; coming = true }
        if (!page.opened) { lie = to; return }
        if (coming) {
            coming = false; lie = to
            elsewhere.remove(id)?.let { chain.restore(it.through(to)); chain.settleNow() }
            page.trials.moves?.forget(); page.trials.note(); page.pivots.wake()
            return
        }
        if (to == lie) return
        val m = lie.to(to)
        // on a wall it doesn't go along: the arrows between it and the pivots give; where it isn't one of them, what hangs on it can't be in both places
        if (!pin(page.hostTool).free) page.guests.hold(page.hostTool)
        val parted = !pin(page.hostTool).free && chain.partFromHost()
        for (t in page.tools) pin(t).slide(lie, to)
        chain.slide(m); lie = to
        page.guests.trust()
        page.pivots.apparatusMoved(); page.pivots.tracksMoved(); page.pivots.invalidate()
        for (t in page.tools) t.invalidate()
        // the arrows to a held dot gave: no hand did that, so there is nothing to undo
        if (chain.holding) { page.pivots.wake(); page.trials.settled() }
        if (parted) { page.host.say("The pivots went with the page. The apparatus stays on its wall."); page.trials.settled() }
    }

    private fun leave() {
        docId?.let { id -> val s = chain.state().alone().through(lie.back); if (s.empty) elsewhere.remove(id) else elsewhere[id] = s }
        page.pivots.letGo(); chain.clear(); page.pivots.invalidate(); glide?.cancel()
        // the apparatus is one thing, on whichever page is open: where you see it, or, out of sight, back in its place
        val v = view()
        for (t in page.tools) { val p = pin(t); p.forget(); if (p.free && v != null && !has(v, t.engine.pivot.target)) { t.engine.goHome(); t.wake() } }
    }

    // ---------- undo keeps places on the page, so moving the page is no move of theirs ----------

    fun place(t: ApparatusLayer): ApparatusEngine.Place = if (on) pin(t).place(lie) else t.engine.place()
    fun seen(p: ApparatusEngine.Place): ApparatusEngine.Place = if (on) ApparatusPin.seen(p, lie, page.apparatus.engine.small, page.apparatus.engine.level) else p
    fun pieces(): ChainState = chain.state().let { if (on) it.through(lie.back) else it }
    fun seen(s: ChainState): ChainState = if (on) s.through(lie) else s

    // ---------- out of sight ----------

    private fun has(v: RectF, p: Vec2) = p.x >= v.left && p.x <= v.right && p.y >= v.top && p.y <= v.bottom
    /** The page's part of the window, dp. */
    private fun view(): RectF? { val d = page.density; return page.viewRect()?.let { RectF(it.left / d, it.top / d, it.right / d, it.bottom / d) } }
    /** Whether [p] (the instruments' dp) is where the page shows; always, while they aren't pins. */
    fun sees(p: Vec2) = !on || view()?.let { has(it, p - page.follows.gone) } != false
    /** Whether [t] lies on the page. */
    fun free(t: ApparatusLayer) = pin(t).free

    /** What an apparatus is cut off at: the page's edge, but whole on its way to and from the rail. */
    private fun cut(t: ApparatusLayer): RectF? {
        val e = t.engine
        if (!pin(t).free) return null
        val here = if (e.isHeld) e.reachesOut && sees(e.pivot.value) else e.pivot.value.distanceTo(e.pivot.target) < 1f
        return if (here) page.viewRect()?.apply { val o = page.follows.gone; offset(o.x * page.density, o.y * page.density) } else null
    }

    private class Sign(val mark: EdgeMark, val off: Float, val at: () -> Vec2?, val legs: Boolean)
    private fun signs(): List<Sign> {
        val v = view() ?: return emptyList(); val gone = page.follows.gone; val out = ArrayList<Sign>()
        fun add(p: Vec2, legs: Boolean, at: () -> Vec2?) { EdgeMark.of(p - gone, v.left, v.top, v.right, v.bottom)?.let { out += Sign(it, (p - gone).distanceTo(it.at), at, legs) } }
        for (p in chain.pivots) if (p.guest == null && !page.pivots.holds(p)) add(p.centre.value, false) { p.centre.value.takeIf { chain.byId(p.id) != null } }
        for (t in page.tools) { val e = t.engine; if (pin(t).free && !e.isHeld) add(e.pivot.value, true) { e.pivot.value.takeIf { pin(t).free } } }
        // the nearest, the largest, on top
        return out.sortedByDescending { it.off }
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f; strokeJoin = Paint.Join.MITER }
    private val path = Path()

    /** A red triangle for each, pointing to it; the apparatus's has its two legs beside it. */
    override fun draw(canvas: Canvas) {
        val t = Ui.theme
        for (s in signs()) {
            val l = s.mark.size; val h = l * 0.55f
            canvas.save(); canvas.translate(s.mark.at.x, s.mark.at.y); canvas.rotate(Math.toDegrees(s.mark.angle.toDouble()).toFloat())
            path.rewind(); path.moveTo(0f, 0f); path.lineTo(-l, -h); path.lineTo(-l, h); path.close()
            if (s.legs) for (k in intArrayOf(-1, 1)) { val y = k * (h + l * 0.28f); path.addRect(-l, y - l * 0.12f, 0f, y + l * 0.12f, Path.Direction.CW) }
            rim.color = HexColor.withAlpha(t.page, 0xff); canvas.drawPath(path, rim)
            fill.color = t.signal; canvas.drawPath(path, fill)
            canvas.restore()
        }
    }

    override fun down() { glide?.cancel() }
    override fun tap(at: Vec2): (() -> Unit)? =
        signs().map { it to (it.mark.at - Vec2.fromAngle(it.mark.angle) * (it.mark.size / 2)).distanceTo(at) }.filter { it.second <= 24f }.minByOrNull { it.second }?.let { (s, _) -> { bring(s.at) } }

    // ---------- back into sight ----------

    private var glide: ValueAnimator? = null
    /** The page slides until what [at] says is well inside the view. */
    private fun bring(at: () -> Vec2?) {
        glide?.cancel()
        val v = view() ?: return; val p = at() ?: return
        val x = minOf(ROOM, v.width() / 4); val y = minOf(ROOM, v.height() / 4)
        val by = p - Vec2(p.x.coerceIn(v.left + x, v.right - x), p.y.coerceIn(v.top + y, v.bottom - y))
        var gone = 0f
        glide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 350
            addUpdateListener { a -> val f = a.animatedValue as Float; page.scrollBy(by.y * (f - gone) * page.density, by.x * (f - gone) * page.density); gone = f }
            // magnified, the page may not go as far as that: then all of its width is shown
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var off = false
                override fun onAnimationCancel(a: android.animation.Animator) { off = true }
                override fun onAnimationEnd(a: android.animation.Animator) { if (!off) page.surface.postOnAnimation { at()?.let { if (!sees(it) && !page.fitsWidth) page.fitWidth() } } }
            })
            start()
        }
    }

    private companion object { const val ROOM = 160f }
}
