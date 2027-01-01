package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Recording
import dev.voidfemme.hone.core.Taut
import dev.voidfemme.hone.core.Vec
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * A word, and under it its strokes pulled straight and laid in a tray in the order they were
 * written. One slider for the whole word, with a red boundary for every place where one letter
 * ends and the next begins; each clicks where the pen was lifted.
 *
 * A stroke slid sideways was written sooner or later than it was. Pulled up to a letter it is
 * added to that one too, and an arrow says so; again, and it lets go. Only letters written before
 * it can have it. Pulled down, out of the tray, it is gone. A tap chooses a stretch ([picked]).
 * Everything can also be done without a drag, by the keys that [CutDesk] gives a chosen stretch.
 */
@SuppressLint("ViewConstructor")
class StrokeSlider(context: Context, name: String, first: Recording, unsure: Set<Int>, private val focus: Int?,
                   private val say: (String) -> Unit, private val click: () -> Unit, private val changed: () -> Unit) : View(context), Follows {
    /** The word as it is now. */
    var now: Recording = first
        private set
    /** Letters whose place isn't sure, until one of their boundaries is moved. */
    var unsure: Set<Int> = unsure
        private set
    /** The stretch that is chosen; -1: none. */
    var picked = -1
        private set
    private class Was(val r: Recording, val unsure: Set<Int>, val picked: Int)
    private val past = ArrayList<Was>()
    val canUndo get() = past.isNotEmpty()

    /** One stroke: its length along it, its colour, and where it is in the tray. */
    private class Strand(val points: List<Vec>, val which: Int) {
        val s = FloatArray(points.size).also { for (i in 1 until it.size) it[i] = it[i - 1] + points[i].dist(points[i - 1]).toFloat() }
        val long = maxOf(s.last(), 0.05f)
        var x = Float.NaN
        var frames: List<FloatArray>? = null
    }
    private val strands = java.util.IdentityHashMap<List<Vec>, Strand>().also { m -> first.strokes.forEachIndexed { i, s -> m[s] = Strand(s, i) } }
    /** Flat print colours of the theme, by turns, so that neighbours differ. Never red: that is the boundaries'. */
    private val Strand.color get() = Ui.theme.let { t -> HexColor.withAlpha(when (which % 4) { 0 -> t.link; 1 -> t.selection; 2 -> t.text; else -> t.labels }, 0xff) }
    private fun strand(r: Recording, place: Int) = strands.getValue(r.strokes[r.cut.order[place]])

    /** What the finger or pen has hold of. */
    private class Hold(val x0: Float, val y0: Float) {
        var x = x0; var y = y0; var boundary = -1; var off = 0f
        var place = -1; var piece = -1; var how = How.NONE; var left = 0f; var to = -1
    }
    private enum class How { NONE, SIDE, LINK, OUT }
    private var hold: Hold? = null
    /** As it looks while something is held; let go, it is what [now] becomes. */
    private var shown: Recording = first

    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val all = first.strokes.flatten()
    private val l = all.minOf { it.x }; private val t = all.minOf { it.y }; private val w = all.maxOf { it.x } - l; private val h = all.maxOf { it.y } - t
    init { contentDescription = name; isFocusable = true }

    // ---------------- where things are ----------------

    private fun dp(v: Float) = Ui.dp(context, v)
    private val knobs get() = height - dp(26f)
    private val tray get() = knobs - dp(60f)
    private val names get() = tray - dp(98f)
    private val side = dp(20f); private val gap = dp(14f)
    private val scale get() = minOf((width - dp(48f)) / maxOf(w, 0.1).toFloat(), (names - dp(52f)) / maxOf(h, 0.1).toFloat(), dp(72f)).coerceAtLeast(1f)
    private fun inkX(v: Vec) = width / 2f + ((v.x - l - w / 2) * scale).toFloat()
    private fun inkY(v: Vec) = (names - dp(28f)) / 2f + ((v.y - t - h / 2) * scale).toFloat()

    /** Each stroke's place in the tray: where it begins, and how wide it is. None is too short to take hold of. */
    private fun slots(r: Recording): List<Pair<Float, Float>> {
        val ss = r.begins.indices.map { strand(r, it) }; val room = width - 2 * side - gap * (ss.size - 1)
        val least = minOf(dp(44f), room / ss.size * 0.8f); val rest = maxOf(0f, room - least * ss.size); val sum = ss.sumOf { it.long.toDouble() }.toFloat()
        var x = side
        return ss.map { s -> val wide = least + rest * s.long / sum; (x to wide).also { x += wide + gap } }
    }
    /** Where point [i] of the writing is along the tray; where a stroke begins it is in the gap before it. */
    private fun x(r: Recording, z: List<Pair<Float, Float>>, i: Int): Float {
        if (i >= r.size) return z.last().let { it.first + it.second }
        val k = r.strokeAt(i); val s = strand(r, k); val at = i - r.begins[k]
        return if (at == 0 && k > 0) z[k].first - gap / 2 else z[k].first + z[k].second * s.s[at] / s.long
    }
    private fun middle(r: Recording, z: List<Pair<Float, Float>>, piece: Int) = (x(r, z, r.start(piece)) + x(r, z, r.end(piece))) / 2
    private fun nameX(r: Recording, z: List<Pair<Float, Float>>, letter: Int) = r.body(letter)?.let { middle(r, z, it) } ?: (side + (width - 2 * side) * (letter + 0.5f) / r.letters.size)

    /** Where the boundary before [piece], a stretch of the slider, and a letter's name can be touched, in this view. */
    fun boundary(piece: Int): Pair<Float, Float> = x(now, slots(now), now.start(piece)) to knobs
    fun stretch(piece: Int): Pair<Float, Float> = middle(now, slots(now), piece) to tray
    fun name(letter: Int): Pair<Float, Float> = nameX(now, slots(now), letter) to names
    /** Where a boundary lands on the slider when it stands before point [i]. */
    fun along(i: Int): Float = x(now, slots(now), i)

    // ---------------- changing it ----------------

    private fun put(r: Recording, unsure: Set<Int> = this.unsure, pick: Int = picked) {
        past.add(Was(now, this.unsure, picked)); now = r; shown = r; this.unsure = unsure; picked = pick; changed(); invalidate()
    }
    fun undo() { val b = past.removeLastOrNull() ?: return; now = b.r; shown = b.r; unsure = b.unsure; picked = b.picked; changed(); invalidate() }
    fun asItWas() { if (past.isNotEmpty()) { val b = past[0]; put(b.r, b.unsure, -1) } }
    fun pick(piece: Int) { picked = piece; changed(); invalidate() }

    /** The stretch of [r] that stretch [piece] of [now] is in once its strokes stand otherwise; -1: it is gone. */
    private fun same(r: Recording, piece: Int): Int {
        if (piece < 0) return -1
        val k = now.strokeAt(now.start(piece)); val s = now.strokes[now.cut.order[k]]; val at = r.cut.order.indexOfFirst { r.strokes[it] === s }
        return if (at < 0) -1 else r.pieceAt(r.begins[at] + now.start(piece) - now.begins[k])
    }
    private fun ties(r: Recording, letter: Int) = (0 until r.pieces).filter { letter in r.owners(it) && it != r.body(letter) }.flatMap { q -> (r.strokeAt(r.start(q))..r.strokeAt(r.end(q) - 1)).map { System.identityHashCode(r.strokes[r.cut.order[it]]) } }.toSet()
    private fun reordered(r: Recording) {
        val lost = now.letters.indices.filter { i -> !ties(r, i).containsAll(ties(now, i)) }
        put(r, pick = same(r, picked))
        if (lost.isNotEmpty()) say("It was written before the ${lost.joinToString(" and the ") { now.letters[it].toString() }} now, so it lets go.")
    }

    /** The stretch chosen: its stroke written one place sooner (-1) or later (1). */
    fun shift(by: Int) { val k = strokeOfPicked() ?: return; if (k + by !in now.begins.indices) say(if (by < 0) "It is the first already." else "It is the last already.") else reordered(now.rearranged(k, k + by)) }
    fun takeOut() { take(strokeOfPicked() ?: return) }
    private fun take(place: Int) { if (now.strokes.size < 2) say("The only stroke stays.") else { val r = now.without(place); put(r, pick = -1); say("Taken out. Undo puts it back.") } }
    private fun strokeOfPicked() = if (picked < 0) null else now.strokeAt(now.start(picked))
    fun cutInTwo() { if (picked < 0) return; val r = now.divided(picked); if (r === now) say("There is too little of it to cut.") else put(r, pick = picked + 1) }
    fun join() { if (picked < 1) say("Nothing stands before it.") else put(now.joined(picked), pick = picked - 1) }

    /** [piece] is [letter]'s too, or no longer, or a word on why it can't be. */
    fun tie(piece: Int, letter: Int) {
        val c = now.letters[letter]; val body = now.body(letter)
        if (body == piece) return say("This is the $c itself.")
        if (now.later(piece, letter)) return say("The $c was written later. A stroke can only be added to what was there before it.")
        val had = letter in now.owners(piece); val r = now.linked(piece, letter); put(r, if (body == null) unsure - letter else unsure, piece)
        if (body == null) return say("The $c has ink now.")
        click(); val n = r.owners(piece).count { r.body(it) != piece }
        say(if (had) "It lets go of the $c." else if (n > 1) "Added to the $c. It belongs to $n letters now." else "Added to the $c.")
    }

    // ---------------- touch ----------------

    private fun point(x: Float, r: Recording, z: List<Pair<Float, Float>>, among: IntRange, detent: Float): Int =
        among.minBy { abs(x(r, z, it) - x) - if (it in r.lifts) detent else 0f }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { finish(); hold = grab(e.x, e.y) ?: return false; if (hold!!.boundary >= 0 || hold!!.place >= 0) parent.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> hold?.let { drag(it, e.x, e.y) }
            MotionEvent.ACTION_UP -> hold?.let { drag(it, e.x, e.y); hold = null; drop(it) }
            MotionEvent.ACTION_CANCEL -> { hold = null; shown = now }
        }
        invalidate(); return true
    }

    private fun grab(x: Float, y: Float): Hold? {
        val z = slots(now); val g = Hold(x, y)
        if (y > tray + dp(30f)) {
            g.boundary = (1 until now.pieces).minByOrNull { abs(x(now, z, now.start(it)) - x) }?.takeIf { abs(x(now, z, now.start(it)) - x) < dp(32f) } ?: return null
            g.off = x(now, z, now.start(g.boundary)) - x; return g
        }
        if (y > tray - dp(36f)) {
            g.place = z.indices.firstOrNull { x >= z[it].first - gap / 2 && x <= z[it].first + z[it].second + gap / 2 } ?: return null
            val b = now.begins[g.place]; g.piece = now.pieceAt(point(x, now, z, b until b + strand(now, g.place).points.size, 0f)); g.left = z[g.place].first; return g
        }
        if (y > names - dp(28f) && y < names + dp(16f)) { val i = nearest(x, z) ?: return null; g.piece = now.body(i) ?: return null; return g }
        if (y < names - dp(28f)) { g.piece = at(x, y) ?: return null; return g }
        return null
    }
    private fun nearest(x: Float, z: List<Pair<Float, Float>>) = now.letters.indices.minByOrNull { abs(nameX(now, z, it) - x) }?.takeIf { abs(nameX(now, z, it) - x) < dp(40f) }
    /** The stretch whose ink is at a place on the word. */
    private fun at(x: Float, y: Float): Int? { val q = now.points.indices.minBy { hypot(inkX(now.points[it]) - x, inkY(now.points[it]) - y) }; return now.pieceAt(q).takeIf { hypot(inkX(now.points[q]) - x, inkY(now.points[q]) - y) < dp(20f) } }

    private fun drag(g: Hold, x: Float, y: Float) {
        g.x = x; g.y = y
        if (g.boundary >= 0) {
            val room = now.room(g.boundary); if (room.isEmpty()) return
            val to = point(x + g.off, now, slots(now), room, dp(10f))
            if (to != shown.start(g.boundary)) { shown = now.moved(g.boundary, to); if (to in now.lifts) click() }
            return
        }
        if (g.place < 0) return
        val dx = x - g.x0; val dy = y - g.y0
        if (g.how == How.NONE) { if (hypot(dx, dy) < dp(10f)) return; g.how = if (abs(dx) > abs(dy)) How.SIDE else if (dy < 0) How.LINK else How.OUT }
        // once it has left the tray it isn't being slid, and the order is as it was
        g.how = if (y < tray - dp(34f)) How.LINK else if (y > tray + dp(44f)) How.OUT else How.SIDE
        g.to = -1; val z = slots(now)
        when (g.how) {
            How.SIDE -> {
                val mine = z[g.place].second; val c = g.left + dx + mine / 2; var at = side; var to = 0
                for (k in z.indices) if (k != g.place) { if (at + z[k].second / 2 + (mine + gap) / 2 < c) to++; at += z[k].second + gap }
                val r = now.rearranged(g.place, to); if (r.cut.order != shown.cut.order) { shown = r; click() }
            }
            How.LINK -> { shown = now; if (y < names + dp(50f)) g.to = nearest(x, z) ?: -1 }
            else -> shown = now
        }
    }

    private fun drop(g: Hold) {
        val r = shown; shown = now
        if (g.boundary >= 0) { if (r !== now) put(r, unsure - r.owners(g.boundary) - r.owners(g.boundary - 1)); return }
        when (g.how) {
            How.NONE -> pick(if (g.piece == picked) -1 else g.piece)
            How.SIDE -> if (r !== now && r.cut.order != now.cut.order) { picked = g.piece; reordered(r) }
            How.LINK -> if (g.to >= 0) tie(g.piece, g.to)
            How.OUT -> if (g.y - tray > dp(44f)) take(g.place)
        }
    }

    // ---------------- how it looks ----------------

    /** When the strings began to be pulled; 0: not yet, -1: long ago. */
    private var began = 0L
    private var last = 0L
    private fun finish() { if (began >= 0) { began = -1; strands.values.forEach { it.frames = null } } }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh); strands.values.forEach { it.x = Float.NaN }
        if (w == 0 || h == 0 || began != 0L) return finish()
        if (!ValueAnimator.areAnimatorsEnabled()) return finish()
        began = Long.MAX_VALUE
        // where each goes from and to is known here; how it gets there is worked out beside the screen
        val z = slots(now); val y = tray.toDouble()
        val jobs = z.indices.map { k -> val s = strand(now, k); Triple(s, s.points.map { Vec(inkX(it).toDouble(), inkY(it).toDouble()) }, z[k]) }
        kotlin.concurrent.thread(name = "hone-taut") {
            for ((s, from, to) in jobs) { val f = Taut.frames(from, Vec(to.first.toDouble(), y), Vec((to.first + to.second).toDouble(), y)); post { if (began > 0) s.frames = f } }
            post { if (began == Long.MAX_VALUE) { began = SystemClock.uptimeMillis(); invalidate() } }
        }
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); finish() }
    override fun follow() = invalidate()

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, color: Int, wide: Float) { p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = wide; p.strokeCap = Paint.Cap.BUTT; canvas.drawLine(x0, y0, x1, y1, p); p.strokeCap = Paint.Cap.ROUND }
    private fun dot(x: Float, y: Float, r: Float, color: Int) { p.style = Paint.Style.FILL; p.color = color; canvas.drawCircle(x, y, r, p) }
    private lateinit var canvas: Canvas

    /** The part of stroke [k] from [from] until [to] (its own points), where it was written. */
    private fun ink(s: Strand, from: Int, to: Int, color: Int, wide: Float) {
        path.rewind(); for (i in from until to) { val v = s.points[i]; if (i == from) path.moveTo(inkX(v), inkY(v)) else path.lineTo(inkX(v), inkY(v)) }
        p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = wide; canvas.drawPath(path, p)
    }

    /** The string [s], [since] seconds after it began to be pulled: slack, and then straight. */
    private fun string(s: Strand, since: Float, wide: Float, lift: Float, fat: Float, color: Int) {
        val f = s.frames; val x0 = s.x; val y = tray
        path.rewind()
        if (f != null && since < PULL) {
            val at = (since / PULL).coerceAtLeast(0f) * Taut.STEPS; val i = at.toInt().coerceAtMost(Taut.STEPS - 1); val u = at - i; val a = f[i]; val b = f[i + 1]
            for (j in 0 until Taut.POINTS) { val px = a[2 * j] + (b[2 * j] - a[2 * j]) * u; val py = a[2 * j + 1] + (b[2 * j + 1] - a[2 * j + 1]) * u; if (j == 0) path.moveTo(px, py) else path.lineTo(px, py) }
        } else { path.moveTo(x0, y + lift); path.lineTo(x0 + wide, y + lift) }
        p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = fat; p.strokeCap = Paint.Cap.BUTT; canvas.drawPath(path, p); p.strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(c: Canvas) {
        canvas = c; val th = Ui.theme; val text = HexColor.withAlpha(th.text, 0xff); val r = shown; val g = hold; val time = SystemClock.uptimeMillis()
        val rule = Ui.rule(context).toFloat()
        for (y in listOf(tray - dp(27f), tray + dp(27f))) line(0f, y, width.toFloat(), y, text, rule)
        val z = slots(r); val since = if (began < 0) 1e6f else if (began == 0L || began == Long.MAX_VALUE) 0f else (time - began) / 1000f
        val end = REST + z.lastIndex * EACH + PULL; var busy = began == Long.MAX_VALUE || since < end
        val ease = 1 - exp(-(time - last).coerceIn(0, 50) / 40f); last = time
        val steady = since >= end
        // what stands out on the word: what is held or chosen, with the letters it belongs to; or else the letter this is about
        val on = when { !steady -> -1; g != null && g.how != How.NONE && g.how != How.SIDE -> g.piece; g != null -> -1; else -> picked }
        val loud: Set<Int>? = when { on in 0 until r.pieces -> setOf(on) + r.owners(on).mapNotNull { r.body(it) }; steady && focus != null && g == null -> (0 until r.pieces).filter { focus in r.owners(it) }.toSet(); else -> null }

        for (k in z.indices) {
            val s = strand(r, k); val b = r.begins[k]; val u = since - REST - k * EACH
            if (loud == null || u < 0) ink(s, 0, s.points.size, if (u < 0) s.color else HexColor.withAlpha(s.color, 0x90), dp(4f))
            else for (q in r.pieceAt(b)..r.pieceAt(b + s.points.size - 1)) ink(s, maxOf(r.start(q), b) - b, minOf(r.end(q) + 1, b + s.points.size) - b, if (q in loud) s.color else HexColor.withAlpha(s.color, 0x40), if (q == on) dp(6.5f) else dp(4f))
        }
        // what is chosen is marked, like anything that is
        if (on >= 0 && on < r.pieces) { p.style = Paint.Style.FILL; p.color = th.selection; c.drawRect(x(r, z, r.start(on)), tray - dp(26f), x(r, z, r.end(on)), tray + dp(26f), p) }
        for (k in z.indices) {
            val s = strand(r, k); val held = g != null && g.place >= 0 && s === strand(now, g.place)
            if (s.x.isNaN() || !ValueAnimator.areAnimatorsEnabled()) s.x = z[k].first
            if (held && g!!.how == How.SIDE) s.x = g.left + g.x - g.x0
            else if (abs(z[k].first - s.x) > 0.5f) { s.x += (z[k].first - s.x) * ease; busy = true } else s.x = z[k].first
            val u = since - REST - k * EACH; val lift = if (held && g!!.how == How.OUT) maxOf(0f, g.y - g.y0) else 0f
            if (lift > 0 && g!!.y - tray > dp(44f)) { p.style = Paint.Style.STROKE; p.strokeWidth = rule; p.color = text; c.drawRect(s.x, tray + lift - dp(6f), s.x + z[k].second, tray + lift + dp(6f), p) }   // empty: let go here, it is gone
            else if (u >= 0) string(s, u, z[k].second, lift, dp(12f), s.color)
        }
        if (steady) marks(r, z, g, on, text)
        if (busy) postInvalidateOnAnimation() else if (began > 0) finish()
    }

    private fun marks(r: Recording, z: List<Pair<Float, Float>>, g: Hold?, on: Int, text: Int) {
        val th = Ui.theme; val c = canvas; val top = tray - dp(40f); val signal = th.signal; val arrow = HexColor.withAlpha(th.link, 0xff)
        p.textAlign = Paint.Align.CENTER
        val bodies = r.letters.indices.map { r.body(it) }
        r.letters.forEachIndexed { i, ch ->
            val x = nameX(r, z, i); val b = bodies[i]
            if (b != null) { line(x(r, z, r.start(b)) + dp(4f), top, x(r, z, r.end(b)) - dp(4f), top, text, (if (b == on) 3f else 1.5f) * Ui.heavy(context)); line(x, top, x, names + dp(18f), text, Ui.rule(context).toFloat()) }
            p.style = Paint.Style.FILL; p.typeface = Ui.display; p.textSize = minOf(Ui.sp(context, 20f), dp(28f)); val doubt = i in unsure
            p.color = if (g?.to == i) signal else text
            c.drawText(if (doubt) "$ch ?" else ch.toString(), x, names + dp(9f), p)
            if (i == focus) { p.color = text; c.drawRect(x - dp(10f), names + dp(13f), x + dp(10f), names + dp(16f), p) }
            if (b == null) { p.typeface = Ui.sans; p.textSize = dp(13f); p.color = text; c.drawText("no ink", x, names + dp(28f), p) }
        }
        // from what was written later, an arrow to each letter that it is added to
        for (q in 0 until r.pieces) {
            val x = middle(r, z, q)
            for (i in r.owners(q)) if (bodies[i] != q) {
                val to = nameX(r, z, i); val a = if (on < 0 || on == q) arrow else HexColor.withAlpha(arrow, 0x60)
                path.rewind(); path.moveTo(x, tray - dp(9f)); path.cubicTo(x, names - dp(56f), to, names - dp(72f), to, names - dp(24f))
                p.style = Paint.Style.STROKE; p.strokeWidth = dp(if (on == q) 4f else 2.5f); p.color = a; c.drawPath(path, p)
                path.rewind(); path.moveTo(to, names - dp(14f)); path.lineTo(to - dp(6f), names - dp(26f)); path.lineTo(to + dp(6f), names - dp(26f)); path.close()
                p.style = Paint.Style.FILL; c.drawPath(path, p)
            }
            if (r.owners(q).isEmpty()) { p.style = Paint.Style.FILL; p.typeface = Ui.sans; p.textSize = dp(13f); p.color = text; c.drawText("no letter yet", x, tray - dp(34f), p) }
            if (q == on && g == null) { p.style = Paint.Style.STROKE; p.strokeWidth = dp(2f); p.color = text; c.drawRect(x(r, z, r.start(q)) + dp(2f), tray - dp(14f), x(r, z, r.end(q)) - dp(2f), tray + dp(14f), p) }
        }
        for (q in 1 until r.pieces) {
            val x = x(r, z, r.start(q)); val held = g?.boundary == q; val v = r.points[r.start(q)]
            line(x, tray - dp(27f), x, knobs, text, Ui.rule(context).toFloat()); dot(x, knobs, dp(if (held) 14f else 11f), signal)
            dot(inkX(v), inkY(v), dp(if (held) 8f else 3.5f), signal)
        }
        if (g != null && g.how == How.LINK) { path.rewind(); path.moveTo(g.x0, tray); path.quadTo(g.x0, g.y, g.x, g.y); p.style = Paint.Style.STROKE; p.strokeWidth = dp(3f); p.color = arrow; c.drawPath(path, p) }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.text = now.letters.indices.joinToString(". ") { i -> val n = (0 until now.pieces).count { i in now.owners(it) }; "${now.letters[i]}: " + when (n) { 0 -> "no ink"; 1 -> "one stretch"; else -> "$n stretches" } }
    }

    private companion object {
        /** Seconds: before the first is pulled, from one to the next, and while each is pulled. Taut, it is still at once. */
        const val REST = 0.15f; const val EACH = 0.16f; const val PULL = 0.42f
    }
}
