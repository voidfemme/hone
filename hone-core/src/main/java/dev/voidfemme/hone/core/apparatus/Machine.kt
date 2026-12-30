package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * A whole chain of gears folded into one pivot (an experiment): a dot, a tip, and the curve its
 * tip draws round the dot instead of a circle. Because it is again a dot, a tip and a path, it
 * can stand anywhere a plain pivot can: lead a chain, be led in one, or be folded into another.
 *
 * [all] are its arms, the first turning once for each turn of the lead; [count] of them are in use
 * (a machine made from ink keeps the ones that would bring it closer).
 */
class Machine(val name: String, val all: List<Arm>, count: Int = all.size) {
    /** One arm: how long, where it points at the start, and its turns ([num]/[den], below zero the other way) for each turn of the lead. */
    data class Arm(val reach: Double, val angle: Double, val num: Long, val den: Long) { val turns get() = num.toDouble() / den }

    val count = count.coerceIn(1, max(1, all.size))
    val arms: List<Arm> = all.take(this.count)
    /** The furthest its tip could be from its dot. */
    val most = arms.sumOf { it.reach }

    /** Turns of its first arm before the curve closes. */
    fun turns(): Int = (Speed.closingTurns(arms.map { Speed.of(abs(it.num), it.den) }, PivotChain.MOST_TURNS) ?: PivotChain.MOST_TURNS).toInt()

    fun named(n: String) = Machine(n, all, count)
    fun with(n: Int) = Machine(name, all, n)

    /** The tip from the dot after the lead has turned [t]: how far and which way. */
    fun tip(t: Double): Polar {
        var x = 0.0; var y = 0.0
        for (a in arms) { x += a.reach * cos(a.angle + a.turns * t); y += a.reach * sin(a.angle + a.turns * t) }
        return Polar(hypot(x, y), atan2(y, x))
    }
    class Polar(val far: Double, val angle: Double)

    /** The turn nearest [t], or a better one, where the arrow is long enough to take hold of. */
    fun rest(t: Double): Double {
        val turns = (Speed.closingTurns(arms.map { Speed.of(abs(it.num), it.den) }, PivotChain.MOST_TURNS) ?: PivotChain.MOST_TURNS) * 2 * PI
        if (tip(t).far >= SHORT * most) return t
        val n = 720
        // on from where it is, the first place that will do; failing that, the longest there is
        for (k in 1..n) { val u = t + turns * k / n; if (tip(u).far >= SHORT * most) return u }
        return turns * (0..n).maxBy { k -> tip(turns * k / n).far } / n
    }

    override fun equals(other: Any?) = other is Machine && other.name == name && other.count == count && other.all == all
    override fun hashCode() = all.hashCode() * 31 + count

    companion object {
        /** An arrow shorter than this part of the longest is hard to take hold of. */
        const val SHORT = 0.3
        /** The most arms a machine may have. */
        const val MOST_ARMS = 40

        fun encode(ms: List<Machine>): String = ms.joinToString("\n") { m ->
            m.name.replace(Regex("[\\n\\t]"), " ") + "\t" + m.count + "\t" + m.all.joinToString(" ") { "${it.reach},${it.angle},${it.num},${it.den}" }
        }

        /** What [text] holds; one that can't be read is passed over. */
        fun decode(text: String?): List<Machine> = text.orEmpty().lines().mapNotNull { l ->
            runCatching {
                val (name, count, arms) = l.split('\t')
                Machine(name, arms.split(' ').map { a ->
                    val (r, g, n, d) = a.split(',')
                    Arm(r.toDouble().also { require(it.isFinite() && it >= 0) }, g.toDouble().also { require(it.isFinite()) }, n.toLong().also { require(it != 0L) }, d.toLong().also { require(it > 0) })
                }.also { require(it.isNotEmpty() && it.size <= MOST_ARMS) }, count.toInt())
            }.getOrNull()
        }
    }
}

/** Chains of gears folded into one pivot, and opened again. */
object Folding {
    /** Why [lead]'s chain can't be folded into one pivot: null when it can. */
    fun refusal(chain: PivotChain, lead: ChainPivot): String? {
        val g = chain.gearsOf(lead)
        return when {
            lead.id == chain.hostNext -> "The apparatus leads this chain: only a chain that a pivot leads folds into one"
            g == null || g.turning.isEmpty() -> ""
            chain.from(lead).any { it.guest != null } -> "The apparatus is part of this chain: only a chain of pivots folds into one"
            chain.allGears(lead).size > 1 -> "This chain has more than one tip that draws: only a single line of pivots folds into one"
            g.arms.size > Machine.MOST_ARMS -> "That is more arms than one pivot can hold"
            else -> null
        }
    }

    /** [lead]'s chain as one pivot in its place, or null when it can't be. */
    fun fold(chain: PivotChain, lead: ChainPivot, name: String): ChainPivot? {
        if (refusal(chain, lead) != null) return null
        val m = Machine(name, chain.gearsOf(lead)!!.arms)
        val at = lead.centre.target
        val gone = chain.from(lead).map { it.id }.toSet()
        val p = chain.add(at)
        p.machine = m; p.pose(1.0, 0.0, m.rest(0.0))
        p.centre.snap(at); p.arm.shown.snap(chain.tip(p))
        chain.put(chain.pivots.filter { it.id !in gone }, chain.hostNext)
        return p
    }

    /** One more [m] with its dot at [at], as large as it was made. */
    fun place(chain: PivotChain, m: Machine, at: Vec2): ChainPivot =
        chain.add(at).also { it.machine = m; it.pose(1.0, 0.0, m.rest(0.0)); it.arm.shown.snap(chain.tip(it)) }

    /** [p] opened into the pivots it is made of, where they stand now. It keeps its place in its chain. */
    fun open(chain: PivotChain, p: ChainPivot): List<ChainPivot> {
        val m = p.machine ?: return emptyList()
        val (k, turn) = p.scaleAndTurn(chain.radius(p, true).toDouble(), chain.angle(p, true).toDouble())
        val t = p.phase; val first = m.arms[0]
        val led = chain.isGear(p); val next = p.next
        var at = p.centre.target
        p.machine = null; p.next = null
        p.hold = null
        val out = m.arms.mapIndexed { i, a ->
            val q = if (i == 0) p else chain.add(at)
            q.centre.snap(at)
            val g = a.angle + turn + a.turns * t
            q.arm.angle = normalizeAngle(Math.IEEEremainder(g, 2 * PI).toFloat()); q.freeLength = (a.reach * k).toFloat()
            // against the lead's turn; the first of them is the lead itself unless something led it
            val own = Speed.of(abs(a.num), a.den)
            if (led) { if (i > 0) { q.speed = p.speed * own; q.reverse = p.reverse xor (a.num < 0) } }
            else if (i > 0) { q.speed = own / Speed.of(abs(first.num), first.den); q.reverse = (a.num < 0) != (first.num < 0) }
            at += Vec2((a.reach * k * cos(g)).toFloat(), (a.reach * k * sin(g)).toFloat())
            q
        }
        if (led) { p.speed = p.speed * Speed.of(abs(first.num), first.den); if (first.num < 0) p.reverse = !p.reverse }
        for (i in 0 until out.lastIndex) out[i].next = out[i + 1].id
        out.last().next = next
        chain.settleNow()
        return out
    }
}

/** How much larger [this] machine stands than it was made, and how far it is turned, from its arrow as it is. */
internal fun ChainPivot.scaleAndTurn(radius: Double, angle: Double): Pair<Double, Double> {
    val o = machine!!.tip(phase)
    return radius / max(o.far, 1e-6) to angle - o.angle
}

/** Its arrow where [k] times the machine, turned by [turn], has it after the lead has turned [t]. */
internal fun ChainPivot.pose(k: Double, turn: Double, t: Double) {
    val o = machine!!.tip(t)
    phase = t; freeLength = (o.far * k).toFloat(); arm.angle = normalizeAngle(Math.IEEEremainder(o.angle + turn, 2 * PI).toFloat())
}

internal operator fun Speed.times(o: Speed) = Speed.of(num * o.num, den * o.den)
internal operator fun Speed.div(o: Speed) = Speed.of(num * o.den, den * o.num)

/** A closed line drawn by hand, made into the chain of gears that draws it: its Fourier series, an arm to each term. */
object InkMachine {
    /** [machine] with its dot at [middle]. */
    class Made(val machine: Machine, val middle: Vec2)

    /** Whether [line]'s ends meet, near enough for the hand that drew it. */
    fun closed(line: List<Vec2>): Boolean = line.size >= 8 && line.zipWithNext { a, b -> a.distanceTo(b) }.sum().let { it > 40f && line.first().distanceTo(line.last()) < max(24f, it * 0.12f) }

    /** The machine that draws [line], with as few arms as come within [near] dp of it (or the most it may have); null when the line isn't closed. */
    fun of(line: List<Vec2>, name: String, near: Double = 3.0): Made? {
        if (!closed(line)) return null
        val path = (line + line.first()).map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) }
        val s = dev.voidfemme.hone.core.Spectrum.of(path, k = Machine.MOST_ARMS / 2 + 4, samples = 512, open = false) ?: return null
        val middle = s.harmonics.first { it.frequency == 0 }
        var hs = s.harmonics.filter { it.frequency != 0 }
        // the lead turns once, so the larger of the two arms that do comes first; the pen goes the way that makes it so
        val on = hs.first { it.frequency == 1 }; val back = hs.first { it.frequency == -1 }
        val flip = back.magnitude > on.magnitude
        val lead = if (flip) back else on
        if (lead.magnitude < 1.0) return null
        hs = listOf(lead) + (hs - lead).sortedByDescending { it.magnitude }
        val arms = hs.filter { it === lead || it.magnitude > 0.05 }.take(Machine.MOST_ARMS)
            .map { Machine.Arm(it.magnitude, it.phase, if (flip) -it.frequency.toLong() else it.frequency.toLong(), 1) }
        val c = Vec2(middle.re.toFloat(), middle.im.toFloat())
        val all = Machine(name, arms)
        val count = (2..arms.size).firstOrNull { stray(all.with(it), c, line) <= near } ?: arms.size
        return Made(all.with(count), c)
    }

    /** The furthest the curve [m] draws from [middle] is from [line], dp. */
    fun stray(m: Machine, middle: Vec2, line: List<Vec2>): Double {
        val shut = line + line.first()
        return (0 until 180).maxOf { k ->
            val p = m.tip(2 * PI * k / 180); val x = middle.x + p.far * cos(p.angle); val y = middle.y + p.far * sin(p.angle)
            var best = Double.MAX_VALUE
            for (i in 0 until shut.lastIndex) {
                val a = shut[i]; val b = shut[i + 1]; val ux = (b.x - a.x).toDouble(); val uy = (b.y - a.y).toDouble()
                val l = ux * ux + uy * uy
                val t = if (l < 1e-9) 0.0 else (((x - a.x) * ux + (y - a.y) * uy) / l).coerceIn(0.0, 1.0)
                best = minOf(best, hypot(a.x + ux * t - x, a.y + uy * t - y))
            }
            best
        }
    }
}

/** Another number of arms for a folded chain, as large and turned as it is. */
fun ChainPivot.useArms(n: Int) { val m = machine ?: return; change(m.with(n)) }
fun ChainPivot.callIt(name: String) { machine = (machine ?: return).named(name) }
private fun ChainPivot.change(m: Machine) {
    // measured where the lead has it, not at the tip, which moves as arms come and go
    val (k, turn) = scaleAndTurn(freeLength.toDouble(), arm.angle.toDouble())
    machine = m; pose(k, turn, m.rest(phase))
}
