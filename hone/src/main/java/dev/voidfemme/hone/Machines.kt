package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.ChainState
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.Folding
import dev.voidfemme.hone.core.apparatus.InkMachine
import dev.voidfemme.hone.core.apparatus.Machine
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.callIt
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.state
import dev.voidfemme.hone.core.apparatus.useArms
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Chains folded into one pivot (an experiment): folding one by holding its last tip on its first
 * dot, the ones kept on the rail beside the plain pivot, and their names, which open their keys.
 */
class Machines(private val page: HonePage) : PivotLayer.Hand {
    private val chain get() = page.pivots.chain
    private val prefs get() = page.settings
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 13f }

    // ---------- the ones kept ----------

    private var read: String? = null
    private var kept: List<Machine> = emptyList()
    /** The folded chains kept on the rail, the one there to pull out first. */
    val shelf: List<Machine> get() { val s = prefs.sp.getString("machines", "").orEmpty(); if (s != read) { read = s; kept = Machine.decode(s) }; return kept }
    private fun keep(l: List<Machine>) { prefs.sp.edit().putString("machines", Machine.encode(l)).apply(); page.host.changed(); page.pivots.invalidate() }
    fun bringFront(m: Machine) = keep(listOf(m) + (shelf - m))
    fun takeAway(m: Machine) = keep(shelf - m)
    fun onShelf(m: Machine) = m in shelf
    /** Keeps [m]; one of the same name makes way for it. */
    fun store(m: Machine) = keep(listOf(m) + shelf.filter { it.name != m.name })
    fun rename(m: Machine, name: String) = keep(shelf.map { if (it == m) it.named(name) else it })
    fun freeName(base: String = "curve") = (1..9999).map { "$base $it" }.first { n -> shelf.none { it.name == n } && chain.pivots.none { it.machine?.name == n } }

    // ---------- folding: the last tip held on the first dot ----------

    private var before: ChainState? = null
    private var since = 0L
    private var over: ChainPivot? = null

    override fun began(d: PivotChain.Drag?) { before = d?.let { chain.state() }; leave() }
    override fun moved(d: PivotChain.Drag, at: Vec2) {
        val p = d.piece
        val lead = chain.leadOf(p)
        val there = d.part == PivotChain.Part.TRIANGLE && lead !== p && p.next == null && !p.folded && lead.id != chain.hostNext && chain.from(lead).none { it.guest != null } && lead.centre.target.distanceTo(chain.tip(p, true)) <= REACH
        if (!there) { leave(); return }
        if (over !== lead) { leave(); over = lead; since = android.os.SystemClock.uptimeMillis(); page.pivots.postDelayed(done, HOLD); page.host.say("Hold it here to fold the chain into one pivot.") }
    }
    override fun lifted() {
        // let go too soon: the arrow goes back, rather than staying under the first dot
        if (over != null) before?.let { chain.restore(it) }
        leave(); before = null
    }
    private val done = Runnable { over?.let(::fold) }
    private fun leave() { over = null; page.pivots.removeCallbacks(done) }

    /** The chain [p] is in, folded at once, without its last tip on its first dot. */
    fun foldNow(p: ChainPivot) {
        val lead = chain.leadOf(p)
        if (lead === chain.from(lead).last()) { page.host.wrong("A chain of two or more folds.", at = page.dotOf(p)); return }
        before = null; fold(lead)
    }
    private fun fold(lead: ChainPivot) {
        leave()
        // the arrow was pulled to the first dot to say so: it folds as it was
        before?.let { chain.restore(it); chain.settleNow() }
        Folding.refusal(chain, lead)?.let { page.pivots.letGo(); if (it.isNotEmpty()) page.host.wrong("$it.", at = page.dotOf(lead)); return }
        val p = Folding.fold(chain, lead, freeName()) ?: return page.pivots.letGo()
        page.feel?.cue(Cue(CueKind.FOLD))
        if (prefs.haptics) page.pivots.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
        store(p.machine!!)
        page.pivots.letGo()
        page.host.say("Folded into one pivot, ${p.machine!!.name}. It is on the rail too.")
    }

    // ---------- ink into a machine ----------

    /** The closed line that is selected, as the machine that draws it, in its place. False: there was none. */
    fun ofInk(lines: List<List<Vec2>>): Boolean {
        val l = lines.filter { InkMachine.closed(it) }.maxByOrNull { l -> l.zipWithNext { a, b -> a.distanceTo(b) }.sum() } ?: return false
        val m = InkMachine.of(l, freeName("ink")) ?: return false
        val p = Folding.place(chain, m.machine, m.middle)
        page.selection = emptySet(); page.pivots.wake(); page.trials.note()
        page.host.machineTapped(p)
        page.host.say("${m.machine.count} arms draw it, within ${stray(m.machine, m.middle, l)}. Go round it with the pen.")
        lastInk = Triple(p.id, m.middle, l)
        return true
    }
    /** The ink the latest one was made from, for saying how close it comes. */
    private var lastInk: Triple<Int, Vec2, List<Vec2>>? = null
    private fun stray(m: Machine, at: Vec2, l: List<Vec2>) = String.format(java.util.Locale.ROOT, "%.1f dp", InkMachine.stray(m, at, l))
    fun useArms(p: ChainPivot, n: Int) {
        val m = p.machine ?: return
        if (n !in 1..m.all.size) { page.host.end(if (n < 1) "One arm is the fewest." else "These are all the arms it has.", if (n < 1) -1 else 1); return }
        p.useArms(n); page.pivots.wake()
        val ink = lastInk?.takeIf { it.first == p.id && it.second.distanceTo(p.centre.target) < 0.5f }
        page.host.say("${if (n == 1) "1 arm" else "$n arms"}${ink?.let { ", within ${stray(p.machine!!, it.second, it.third)}" }.orEmpty()}.")
    }

    // ---------- what shows ----------

    /** Where a folded chain's name stands: under its dot, or over it when the number is there. */
    private fun nameAt(p: ChainPivot): Vec2 {
        val c = p.centre.value
        val busy = arrayListOf(chain.angle(p)); chain.before(p)?.let { busy += (it.centre.value - c).angle() }
        if (chain.isGear(p)) busy += (chain.numberAt(p) - c).angle()
        val a = listOf(PI / 2, -PI / 2, 0.25 * PI, 0.75 * PI, -0.25 * PI, -0.75 * PI).map { it.toFloat() }.maxByOrNull { a -> minOf(0.9f, busy.minOf { abs(angleDelta(it, a)) }) }!!
        return c + Vec2.fromAngle(a) * 34f
    }
    /** The corners of all that [p]'s chain draws, so its keys stand clear of it. */
    fun reach(p: ChainPivot): List<Vec2> {
        val c = chain.gearsOf(chain.leadOf(p))?.curve(12f) ?: return emptyList(); val n = c.size / 2
        return listOf(Vec2((0 until n).minOf { c[2 * it] }, (0 until n).minOf { c[2 * it + 1] }), Vec2((0 until n).maxOf { c[2 * it] }, (0 until n).maxOf { c[2 * it + 1] }))
    }

    /** The folded chain whose name is under [at]. */
    fun named(at: Vec2): ChainPivot? = chain.pivots.lastOrNull { p -> p.machine != null && nameAt(p).let { abs(at.x - it.x) <= 32f && abs(at.y - it.y) <= 16f } }

    fun draw(c: Canvas) {
        word.color = HexColor.withAlpha(Ui.theme.text, 0xff); word.typeface = Ui.sans
        line.color = word.color; line.strokeWidth = 1.25f
        for (p in chain.pivots) if (page.pins.sees(p.centre.value)) p.machine?.let { m ->
            // a ring round its dot: more than one arm in here
            c.drawCircle(p.centre.value.x, p.centre.value.y, PivotChain.DOT_RADIUS + 3f, line)
            val at = nameAt(p); c.drawText(m.name, at.x, at.y - (word.ascent() + word.descent()) / 2f, word)
        }
        over?.let { l ->
            val k = ((android.os.SystemClock.uptimeMillis() - since) / HOLD.toFloat()).coerceIn(0f, 1f); line.strokeWidth = 3f; val r = PivotChain.DOT_RADIUS + 7f; val o = l.centre.value
            c.drawArc(o.x - r, o.y - r, o.x + r, o.y + r, -90f, 360f * k, false, line)
        }
        val m = shelf.firstOrNull() ?: return; val r = page.shelfRect() ?: return
        val d = page.activity.resources.displayMetrics.density
        // the rail stays where it is, also while the page slides under the pen
        val o = page.follows.gone
        c.save(); c.translate(r.centerX() / d + o.x, r.centerY() / d + o.y)
        val s = picture(m, 22f); c.drawPath(s.path, line.apply { strokeWidth = 1f })
        fill.color = HexColor.withAlpha(Ui.theme.text, 0xff)
        val g = s.tip.angle(); c.save(); c.translate(s.tip.x, s.tip.y); c.rotate(Math.toDegrees(g.toDouble()).toFloat())
        head.rewind(); head.moveTo(0f, 0f); head.lineTo(-11f, -4.5f); head.lineTo(-11f, 4.5f); head.close(); c.drawPath(head, fill); c.restore()
        fill.color = Ui.theme.signal; c.drawCircle(0f, 0f, 4.5f, fill); c.restore()
    }
    private val head = Path()

    class Small(val path: Path, val tip: Vec2)
    private val pictures = HashMap<Machine, Small>()
    /** What [m] draws, small enough to stand in a circle [r] large. */
    fun picture(m: Machine, r: Float): Small = pictures.getOrPut(m) {
        if (pictures.size > 60) pictures.clear()
        val turns = m.turns(); val n = 160 * turns.coerceAtMost(8); val k = r / m.most
        val p = Path()
        for (i in 0..n) { val o = m.tip(2 * PI * turns * i / n); val x = (o.far * k * cos(o.angle)).toFloat(); val y = (o.far * k * sin(o.angle)).toFloat(); if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        val o = m.tip(m.rest(0.0)); Small(p, Vec2((o.far * k * cos(o.angle)).toFloat(), (o.far * k * sin(o.angle)).toFloat()))
    }

    companion object {
        const val REACH = 12f
        /** How long, ms, the tip is held on the first dot. */
        const val HOLD = 600L
    }
}

/** What the blade holds for a folded chain on the page, and for the ones on the rail. */
@SuppressLint("ViewConstructor")
class MachineKeys(private val page: HonePage, private val tick: () -> Unit, private val done: () -> Unit, private val changed: () -> Unit) {
    private val c = page.activity
    private val made get() = page.trials.machines
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = BladeKey(word, view = { WordKey(c, word, name, lit) { act(); changed() } })
    private fun name(what: String, get: () -> String, set: (String) -> Unit) = BladeKey("", view = {
        FieldRow(c, what, get, { v -> val n = v.trim().take(24); if (n.isEmpty()) "a name".also { page.host.say("It needs a name.") } else { set(n); changed(); null } })
            .also { it.minWidth = Parts.px(c, 104f); it.setPadding(Parts.px(c, 12f), 0, 0, 0) } })

    fun placed(p: ChainPivot): List<BladeKey> {
        val out = arrayListOf(name("this pivot's name", { p.machine?.name.orEmpty() }) { n ->
            val was = p.machine; p.callIt(n); if (was != null && made.onShelf(was)) made.rename(was, n); page.pivots.invalidate() })
        if (page.pivots.chain.isGear(p)) out += key("speed", "type its speed") { page.host.speedTapped(p) }
        if ((p.machine?.all?.size ?: 0) > 1) {
            out += BladeKey("fewer arms", view = { RepeatKey(c, "fewer arms", "fewer arms", tick) { p.machine?.let { made.useArms(p, it.count - 1) }; changed() } })
            out += BladeKey("more arms", view = { RepeatKey(c, "more arms", "more arms", tick) { p.machine?.let { made.useArms(p, it.count + 1) }; changed() } })
        }
        out += key("open", "open it into its pivots") {
            Folding.open(page.pivots.chain, p); done(); page.pivots.wake(); page.trials.note(); page.host.say("Opened. Hold its last tip on its first dot to fold it again.") }
        out += key("keep", "keep it on the rail", { p.machine?.let { made.onShelf(it) } == true }) { p.machine?.let { made.store(it); page.host.say("${it.name} is on the rail, beside the plain pivot.") } }
        return out
    }

    fun shelf(): List<BladeKey> = listOf(
        name("its name", { made.shelf.firstOrNull()?.name.orEmpty() }) { n -> made.shelf.firstOrNull()?.let { made.rename(it, n) } },
        BladeKey("all", part = { listOf(Parts.note(c, "The one lit is on the rail to pull out."), Parts.keys(c, made.shelf.map { m -> WordKey(c, m.name, "pull out ${m.name}", { made.shelf.firstOrNull() == m }) { made.bringFront(m); changed() } })) }),
        BladeKey("take away", view = { Sure(c, "take away", "take it off the rail") { made.shelf.firstOrNull()?.let { made.takeAway(it) }; if (made.shelf.isEmpty()) done(); changed() } }))
}
