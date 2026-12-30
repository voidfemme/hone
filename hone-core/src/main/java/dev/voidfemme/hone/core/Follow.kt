package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import java.time.LocalTime
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * What a live drawing follows ([bind]) and what that does to it ([how]). [about], the point it turns about,
 * is in the drawing's own ink's coordinates. [from] and [to]: how far it is turned from how it was drawn, degrees
 * clockwise, at the low and the high end of what it follows. The hands of a clock don't use them: they point at the time.
 */
data class Follow(val bind: Binding, val how: How, val about: Vec? = null, val from: Double = 0.0, val to: Double = 360.0) {
    enum class How { TURN, STRETCH, FILL, FRAME }

    fun write(): String = listOf(how.name, about?.let { "${it.x},${it.y}" }.orEmpty() + (if (from == 0.0 && to == 360.0) "" else ";$from,$to"), bind.encode()).joinToString("|")

    companion object {
        /** Null: written by a later Hone, or not one. */
        fun read(s: String?): Follow? {
            val p = s?.split("|", limit = 3)?.takeIf { it.size == 3 } ?: return null
            fun two(t: String?) = t?.split(",")?.mapNotNull { n -> n.toDoubleOrNull()?.takeIf { it.isFinite() } }?.takeIf { it.size == 2 }
            val at = p[1].split(";"); val turn = two(at.getOrNull(1))
            return Follow(Binding.parse(p[2]), How.entries.firstOrNull { it.name == p[0] } ?: return null, two(at[0])?.let { Vec(it[0], it[1]) }, turn?.get(0) ?: 0.0, turn?.get(1) ?: 360.0)
        }
    }
}

/** What is followed, at a moment: [share] is how far along it is, 0 to 1; [points] is where a hand for it points, degrees clockwise from straight up. */
data class Dial(val share: Double, val points: Double? = null) {
    companion object {
        /**
         * The hands at [t], from the time alone, so nothing can add up to an error. The hour hand creeps from one hour
         * to the next; the minute and second hands go in whole steps. Null: a part of the time that no hand is for.
         */
        fun hand(of: Binding.Time.Of, t: LocalTime): Dial? = when (of) {
            Binding.Time.Of.HOUR -> 30.0 * (t.hour % 12 + t.minute / 60.0)
            Binding.Time.Of.MINUTE -> 6.0 * t.minute
            Binding.Time.Of.SECOND -> 6.0 * t.second
            else -> null
        }?.let { Dial(it / 360.0, it) }

        /** Page value [raw] along [spec]: a switch is all or nothing. */
        fun value(spec: ValueSpec, raw: String?): Dial? = when (spec) {
            is ValueSpec.Number, is ValueSpec.Choice -> Dial(ControlMath.slidFraction(spec, raw))
            ValueSpec.OnOff -> Dial(if (ControlMath.bool(raw)) 1.0 else 0.0)
            ValueSpec.Text -> null
        }

        /** [ticked] boxes of [all]. */
        fun count(ticked: Int, all: Int) = Dial(if (all <= 0) 0.0 else (ticked.toDouble() / all).coerceIn(0.0, 1.0))
    }
}

/** [follow] for the ink [own] (as it is kept, or laid out with [Follow.about] there too): what is the same at every moment is worked out once. */
class Following(val follow: Follow, private val own: List<InkStroke>, private val frames: Int) {
    private val foot: Vec? by lazy { inkBox(own)?.let { Vec(it.centerX, it.maxY) } }
    /** The point it turns about: its foot when nobody said. */
    val about: Vec? get() = follow.about ?: foot
    /** Which way it points as it was drawn: from the point it turns about to the far end of its ink, degrees clockwise from straight up. */
    val drawn: Double by lazy { about?.let { drawnAngle(own, it) } ?: 0.0 }

    /** How it looks when what it follows is at [r]; null (it can't be known, or is gone): as it was drawn. */
    fun at(r: Dial?): Pose {
        if (r == null) return Pose()
        val f = r.share.coerceIn(0.0, 1.0)
        return when (follow.how) {
            Follow.How.TURN -> Pose(turn = r.points?.let { it - drawn } ?: (follow.from + (follow.to - follow.from) * f), about = about ?: return Pose())
            // never quite nothing: a line is left where it stands
            Follow.How.STRETCH -> Pose(tall = maxOf(f, 0.01), about = foot ?: return Pose())
            Follow.How.FILL -> Pose(fill = f)
            // every frame has an equal share; a choice with one word for each frame shows just that one
            Follow.How.FRAME -> Pose(frame = (f * (frames + 1) + 1e-9).toInt().coerceIn(0, frames))
        }
    }

    companion object {
        /** From [o] to the point of [ink] furthest from it, degrees clockwise from straight up. */
        fun drawnAngle(ink: List<InkStroke>, o: Vec): Double {
            val p = furthest(ink, o) ?: return 0.0
            return Math.toDegrees(atan2(p.x - o.x, o.y - p.y))
        }

        private fun furthest(ink: List<InkStroke>, o: Vec): Vec? = ink.flatMap { it.points }.maxByOrNull { hypot(it.x - o.x, it.y - o.y) }?.let { Vec(it.x.toDouble(), it.y.toDouble()) }

        /** The two ends of a long drawing such as a hand: the points of its ink that lie furthest apart, nearly. */
        fun ends(ink: List<InkStroke>): Pair<Vec, Vec>? {
            val b = inkBox(ink) ?: return null
            val a = furthest(ink, Vec(b.centerX, b.centerY)) ?: return null
            return a to (furthest(ink, a) ?: a)
        }

        /** Whether what [b] is round is as wide as it is tall, near enough, like a dial. */
        fun round(b: Box) = b.width > 0 && b.height > 0 && b.width / b.height in 0.75..1.33

        /**
         * Where [ink] would turn if nobody said: about the middle of the dial it was drawn on, when one of its ends is near that,
         * or else about the end nearest the middle of the closest of [others], or else its foot. All in the same coordinates.
         */
        fun turnsAbout(ink: List<InkStroke>, others: List<Box>): Vec? {
            val b = inkBox(ink) ?: return null
            val (p, q) = ends(ink) ?: return null
            fun mid(o: Box) = Vec(o.centerX, o.centerY)
            fun far(a: Vec, o: Vec) = hypot(a.x - o.x, a.y - o.y)
            val near = others.filter { it.minX <= b.maxX && it.maxX >= b.minX && it.minY <= b.maxY && it.maxY >= b.minY }
            // a dial before anything else it touches, such as another hand
            val dial = (near.filter(::round).ifEmpty { near }).minByOrNull { minOf(far(p, mid(it)), far(q, mid(it))) } ?: return if (p.y >= q.y) p else q
            val end = if (far(p, mid(dial)) <= far(q, mid(dial))) p else q
            return if (round(dial) && far(end, mid(dial)) < 0.2 * dial.width) mid(dial) else end
        }
    }
}

/** What of [strokes] shows when they are filled up to [share] of their height, from the bottom: lines are cut where the filling ends. */
internal fun filled(strokes: List<InkStroke>, share: Double): List<InkStroke> {
    val b = inkBox(strokes) ?: return strokes
    if (share <= 0.0) return emptyList()
    val top = (b.maxY - b.height * share).toFloat()
    return strokes.flatMap { s ->
        if (s.points.all { it.y >= top }) return@flatMap listOf(s)
        if (s.filled) {
            // a shape is cut straight across: where an edge goes over the line there is a corner
            val rings = Fills.rings(s).map { r -> r.indices.flatMap { i ->
                val a = r[i]; val c = r[(i + 1) % r.size]
                listOfNotNull(a.takeIf { it.y >= top }, if ((a.y >= top) == (c.y >= top)) null else Vec(a.x + (c.x - a.x) * (top - a.y) / (c.y - a.y), top.toDouble()))
            } }.filter { it.size >= 3 }
            return@flatMap if (rings.isEmpty()) emptyList() else listOf(Fills.stroke(rings, null, s.color, s.tags))
        }
        val out = ArrayList<List<dev.voidfemme.ink.InkPoint>>(); var run = ArrayList<dev.voidfemme.ink.InkPoint>()
        s.points.forEachIndexed { i, p ->
            val a = s.points.getOrNull(i - 1)
            if (a != null && (a.y >= top) != (p.y >= top)) {
                val k = (top - a.y) / (p.y - a.y)
                run.add(p.copy(x = a.x + (p.x - a.x) * k, y = top))
                if (p.y < top) { out.add(run); run = ArrayList() }
            }
            if (p.y >= top) run.add(p)
        }
        if (run.isNotEmpty()) out.add(run)
        out.mapIndexed { i, pts -> InkStroke(pts, s.color, s.width, if (i == 0) s.id else InkStroke.nextId(), s.tags) }
    }
}

/** [laid] (this document's ink as laid out and in the order it is drawn) with every live drawing as [pose] says it looks: for a copy to take elsewhere. */
fun Doc.posed(laid: List<InkStroke>, pose: (DocFigure, Live) -> Pose): List<InkStroke> {
    val figs = liveFigures(); if (figs.isEmpty()) return laid
    val byId = laid.associateBy { it.id }
    /** For each stroke of a live drawing, what stands in its place: all of it for the first, nothing for the rest. */
    val instead = HashMap<Long, List<InkStroke>>()
    for (f in figs) {
        var now = f.strokes.mapNotNull { byId[it.id] }
        if (now.size != f.strokes.size || now.isEmpty()) continue
        val place = FigurePlace.between(f.strokes, now) ?: continue
        val order = laid.withIndex().associate { (i, s) -> s.id to i }
        now = now.sortedBy { order[it.id] }
        for (l in f.live) {
            val own = f.inkOf(l).mapTo(HashSet()) { it.id }
            val mine = now.filter { it.id in own }; if (mine.isEmpty()) continue
            val p = pose(f, l); if (p.still) continue
            val shown = l.moved(place::of, place::of).posed(mine, p.copy(about = p.about?.let(place::of)))
            for (s in mine) instead[s.id] = emptyList()
            instead[mine.first().id] = shown
        }
    }
    return if (instead.isEmpty()) laid else laid.flatMap { s -> instead[s.id] ?: listOf(s) }
}

/** Everything that followed or showed [from] does so with [to]: a value has a new name, or a list's sentence was set again. */
fun Doc.rebound(from: Binding, to: Binding): Doc {
    var d = this
    for (f in liveFigures()) if (f.live.any { it.follow?.bind == from })
        d = d.update(f.id) { x -> (x as DocFigure).copy(live = x.live.map { l -> if (l.follow?.bind == from) l.copy(follow = l.follow.copy(bind = to)) else l }) }
    return if (d.controls.none { it.bind == from }) d else d.copy(controls = d.controls.map { if (it.bind == from) it.copy(bind = to) else it })
}
