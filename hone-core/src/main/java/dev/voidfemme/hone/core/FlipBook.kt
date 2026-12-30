package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.floor

/*
 * Flip books: a drawing, or a part of a joined one, with more frames than its own ink, which is the
 * first of them. Frames are counted from 0 here and lie in [Live.frames] from 1 on. The rest of the
 * page has no part in it: another drawing, or another part of the same one, is never changed by a frame.
 */

/** How a flip book plays: [fps] frames a second, and there and back ([sway]) or through once from the first to the last. */
data class Turning(val fps: Double = 12.0, val sway: Boolean = true) {
    fun write() = "$fps ${if (sway) "back" else "once"}"
    companion object {
        const val SLOWEST = 1.0
        const val FASTEST = 30.0
        /** What [write] made; anything it can't make out is as it is for a new one. */
        fun read(s: String?): Turning {
            val p = s?.split(' ').orEmpty(); val d = Turning()
            return Turning(p.getOrNull(0)?.toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(SLOWEST, FASTEST) ?: d.fps, when (p.getOrNull(1)) { "once" -> false; "back" -> true; else -> d.sway })
        }
    }
}

/**
 * A flip book of [count] frames set going: which frame shows is worked out from the time since it was,
 * so a slow screen leaves frames out and never falls behind. [speed] times as fast as it is set to,
 * [rounds] times through, beginning at step [from] of a round. It ends on the first frame, at rest.
 */
data class Play(val count: Int, val how: Turning = Turning(), val speed: Double = 1.0, val rounds: Int = 1, val from: Int = 0) {
    /** The steps from the first frame to the first frame again. */
    val round: Int get() = if (count <= 1) 0 else if (how.sway) 2 * (count - 1) else count
    private val end: Int get() = round * (rounds + if (from > 0) 1 else 0)
    /** The first frame shows already, so the next one is there at once. */
    private fun step(ms: Long): Long = from + 1L + floor(maxOf(0L, ms) * how.fps * speed / 1000.0).toLong()
    /** The frame that shows [ms] after it was set going; null once it is over. */
    fun frame(ms: Long): Int? {
        val s = step(ms)
        if (s >= end) return null
        val k = (s % round).toInt()
        return if (k < count) k else round - k
    }
    /** Flicked again [ms] after it was set going: on from where it is, faster, and as many rounds more as the new flick is worth. */
    fun again(ms: Long, flick: Play): Play = if (frame(ms) == null) flick
        else flick.copy(speed = minOf(MOST, speed + flick.speed / 2), from = (step(ms) % round).toInt())

    companion object {
        const val LEAST = 0.5
        const val MOST = 2.0
        /** A flick this fast, dp a second, plays it at its own speed. */
        private const val PLAIN = 1600.0
        /** Set going by a flick at [speed] dp a second: a harder one is faster and goes on for longer. */
        fun flicked(count: Int, how: Turning, speed: Double): Play {
            val s = if (speed.isNaN()) LEAST else (speed / PLAIN).coerceIn(LEAST, MOST)
            return Play(count, how, s, if (s < 0.8) 1 else if (s < 1.5) 2 else 3)
        }
    }
}

/** What is done to the frames of [part] of [fig] (null: all of it). Each gives the drawing as it is then, or null where it can't be done. */
class FlipBook(val fig: DocFigure, val part: String?) {
    /** What is kept of it; with no frame but the drawing itself, nothing is yet. */
    val live: Live = fig.live.firstOrNull { it.part == part } ?: Live(part)
    val count: Int get() = live.frames.size + 1
    private val own get() = fig.strokes.filter(live::governs)
    fun ink(at: Int): List<InkStroke> = if (at == 0) own else live.frames.getOrNull(at - 1).orEmpty()
    private fun with(l: Live, strokes: List<InkStroke> = fig.strokes) =
        fig.copy(strokes = strokes, live = fig.live.filter { it.part != part } + listOfNotNull(l.takeIf { !it.isNothing }))

    /** A new frame after frame [at]: empty, or ([copy]) as that one is. */
    fun added(at: Int, copy: Boolean): DocFigure = with(live.copy(frames = live.frames.toMutableList().apply {
        add(at.coerceIn(0, size), if (copy) ink(at).map { InkStroke(it.points, it.color, it.width, InkStroke.nextId(), it.tags - JoinDrawings.PART - Detailing.DETAIL) } else emptyList())
    }))

    /** [frames] in place of the frames there are, the first of them the drawing's own ink; null when that one is empty, for a drawing is something. */
    private fun all(frames: List<List<InkStroke>>): DocFigure? {
        val first = frames.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val rest = live.copy(frames = frames.drop(1).map { f -> f.map { it.withPoints(it.points, it.tags - JoinDrawings.PART - Detailing.DETAIL) } })
        if (first === own || first.map { it.id } == own.map { it.id }) return with(rest)
        val at = fig.strokes.indexOfFirst(live::governs).coerceAtLeast(0)
        return with(rest, fig.strokes.filterNot(live::governs).toMutableList().apply { addAll(at.coerceAtMost(size), first.map(::owned)) })
    }

    /** A stroke as the drawing's own: it says which part it is in, if the drawing has parts. */
    private fun owned(s: InkStroke): InkStroke {
        if (part != null && live.governs(s)) return s
        val p = part ?: fig.strokes.firstNotNullOfOrNull { it.tags[JoinDrawings.PART] }?.takeIf { s.tags[JoinDrawings.PART] == null } ?: return s
        return s.withPoints(s.points, s.tags + (JoinDrawings.PART to p))
    }
    private fun frames() = listOf(own) + live.frames

    /** Without frame [at]. The first can go when the one after it has something in it; the only one can't. */
    fun taken(at: Int): DocFigure? = if (count < 2 || at !in 0 until count) null else all(frames().filterIndexed { i, _ -> i != at })

    /** Frame [at] and the one [by] further on, each in the other's place. */
    fun moved(at: Int, by: Int): DocFigure? {
        val to = at + by
        if (at !in 0 until count || to !in 0 until count) return null
        return all(frames().toMutableList().apply { val f = this[at]; this[at] = this[to]; this[to] = f })
    }

    /** [ink], in the drawing's own coordinates, added to frame [at], on top. */
    fun inked(at: Int, ink: List<InkStroke>): DocFigure {
        if (at > 0) return with(live.copy(frames = live.frames.mapIndexed { i, f -> if (i == at - 1) f + ink else f }))
        val last = fig.strokes.indexOfLast(live::governs)
        return fig.copy(strokes = fig.strokes.toMutableList().apply { addAll(if (last < 0) size else last + 1, ink.map(::owned)) })
    }

    /** [s], in the drawing's own coordinates, put into frame [at] just over its stroke [over]; null: under all of them. */
    fun put(at: Int, s: InkStroke, over: Long?): DocFigure {
        if (at > 0) return with(live.copy(frames = live.frames.mapIndexed { i, f -> if (i != at - 1) f else f.toMutableList().apply { add(indexOfFirst { it.id == over } + 1, s.withPoints(s.points, s.tags - JoinDrawings.PART - Detailing.DETAIL)) } }))
        val i = if (over == null) fig.strokes.indexOfFirst(live::governs).coerceAtLeast(0) else fig.strokes.indexOfFirst { it.id == over } + 1
        return fig.copy(strokes = fig.strokes.toMutableList().apply { add(i, owned(s)) })
    }
    /** Stroke [id] of frame [at] as [to] makes it. */
    fun repainted(at: Int, id: Long, to: (InkStroke) -> InkStroke): DocFigure {
        fun all(l: List<InkStroke>) = l.map { if (it.id == id) to(it) else it }
        return if (at == 0) fig.copy(strokes = all(fig.strokes)) else with(live.copy(frames = live.frames.mapIndexed { i, f -> if (i == at - 1) all(f) else f }))
    }

    /**
     * Frame [at] without the stretches in [gone] (by stroke id). With nothing left of the first frame the next
     * one that has something in it is the first; null when none has and nothing else is left of the drawing.
     * [cut]: what is left of the filled shapes it went over, as in [Doc.rubbed].
     */
    fun rubbed(at: Int, gone: Map<Long, List<ClosedRange<Double>>>, cut: Map<Long, InkStroke?> = emptyMap()): DocFigure? {
        val left = ink(at).associate { s -> s.id to (if (s.id in cut) listOfNotNull(cut[s.id]) else gone[s.id]?.let { Rubbing.left(s, it) } ?: listOf(s)) }
        if (at > 0) return with(live.copy(frames = live.frames.mapIndexed { i, f -> if (i == at - 1) left.values.flatten() else f }))
        // each stroke's pieces go where it was, so what lay over it still does
        if (left.values.any { it.isNotEmpty() }) return fig.copy(strokes = fig.strokes.flatMap { left[it.id] ?: listOf(it) })
        all(live.frames.dropWhile { it.isEmpty() })?.let { return it }
        val rest = fig.strokes.filterNot(live::governs)
        return if (rest.isEmpty()) null else fig.copy(strokes = rest, live = fig.live.filter { l -> l.part != part && rest.any(l::governs) })
    }

    /** How it plays, kept with it once it has a frame to play. */
    fun plays(how: Turning): DocFigure = with(live.copy(turning = how))

    companion object {
        /** The parts of [fig] that have frames; one that is null is all of it. */
        fun parts(fig: DocFigure): List<String?> = fig.live.filter { it.frames.isNotEmpty() }.map { it.part }

        /** The frame to go to when undo or redo made [was] into [now]: the one that changed; where one went, the one before it. Null: none did. */
        fun changed(was: List<List<InkStroke>>, now: List<List<InkStroke>>): Int? {
            fun same(a: List<InkStroke>?, b: List<InkStroke>?) = a != null && b != null && a.size == b.size && a.indices.all { a[it].id == b[it].id }
            val i = (0 until maxOf(was.size, now.size)).firstOrNull { !same(was.getOrNull(it), now.getOrNull(it)) } ?: return null
            return (if (now.size < was.size) i - 1 else i).coerceIn(0, maxOf(0, now.size - 1))
        }
    }
}

/**
 * Drawing [id] with its ink as in [to]. A drawing lies by its ink's lower left corner, so its block moves
 * as far as that corner did, and what was there stays put. [xh]: a letter's height on the page now, px.
 */
fun Doc.redrawn(id: Long, to: DocFigure, xh: Double): Doc {
    val was = (find(id) as? DocFigure)?.let { inkBox(it.strokes) }; val now = inkBox(to.strokes)
    val b = boxOf(id)?.takeIf { it.items.size == 1 }
    val d = update(id) { to }
    if (b == null || was == null || now == null || xh <= 0) return d
    if (was == now) return d
    return d.update(b.id) { x -> (x as DocBox).copy(x = b.x + (now.minX - was.minX) * to.scale / xh, y = b.y + (now.maxY - was.maxY) * to.scale / xh, width = now.width * to.scale / xh + 1.0) }
}
