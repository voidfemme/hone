package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.cos
import kotlin.math.sin

/*
 * Live drawings: a drawing (or a part of a joined one) that turns, stretches or changes frame
 * without the page being edited. What is saved is the drawing as it was drawn, what it follows and
 * the other frames. How it looks at a moment is a [Pose], worked out when it is shown and never kept.
 */

/**
 * What makes a drawing, or [part] of it, live. [part] is what its strokes say in [JoinDrawings.PART]
 * ("1", or "1.0" for a part of a part); null is the whole drawing. [frames] are the drawings after
 * the first, which is the drawing's own ink; they are in the same coordinates as that ink.
 */
data class Live(val part: String? = null, val follow: Follow? = null, val frames: List<List<InkStroke>> = emptyList(),
                /** How its frames play when it is flicked (FlipBook.kt). */ val turning: Turning = Turning()) {
    val isNothing get() = follow == null && frames.isEmpty()
    fun governs(s: InkStroke): Boolean = part == null || s.tags[JoinDrawings.PART].let { it == part || it?.startsWith("$part.") == true }
    /** The same once its drawing is part [i] of another. */
    fun inside(i: String) = copy(part = if (part == null) i else "$i.$part")
    /** The same once part [i] is a drawing of its own; null when it belongs to another part. */
    fun outside(i: String): Live? = when { part == null || part == i -> copy(part = null); part.startsWith("$i.") -> copy(part = part.removePrefix("$i.")); else -> null }
    /** Its other frames and the point it turns about moved the way the drawing's own ink is. */
    fun moved(ink: (InkStroke) -> InkStroke, point: (Vec) -> Vec) = copy(follow = follow?.let { f -> f.copy(about = f.about?.let(point)) }, frames = frames.map { it.map(ink) })
}

/** How a live drawing looks at a moment, in its own ink's coordinates. [turn]: degrees clockwise about [about]. [fill]: how much shows, from the bottom, 0 to 1. */
data class Pose(val frame: Int = 0, val turn: Double = 0.0, val about: Vec? = null, val wide: Double = 1.0, val tall: Double = 1.0, val fill: Double = 1.0) {
    val still get() = frame == 0 && turn == 0.0 && wide == 1.0 && tall == 1.0 && fill == 1.0
    fun of(p: Vec): Vec {
        val o = about ?: return p
        val a = Math.toRadians(turn); val x = (p.x - o.x) * wide; val y = (p.y - o.y) * tall
        return Vec(o.x + x * cos(a) - y * sin(a), o.y + x * sin(a) + y * cos(a))
    }
}

/** From a drawing's own ink to where it is laid out: [k] times as large, and moved. */
class FigurePlace(val k: Double, val dx: Double, val dy: Double) {
    fun of(p: Vec) = Vec(p.x * k + dx, p.y * k + dy)
    fun back(p: Vec) = Vec((p.x - dx) / k, (p.y - dy) / k)
    fun of(s: InkStroke) = InkStroke(s.points.map { it.copy(x = (it.x * k + dx).toFloat(), y = (it.y * k + dy).toFloat()) }, s.color, (s.width * k).toFloat(), s.id, s.tags)
    companion object {
        /** From the same strokes, [own] as they are kept and [laid] as they are laid out. */
        fun between(own: List<InkStroke>, laid: List<InkStroke>): FigurePlace? {
            val a = inkBox(own) ?: return null; val b = inkBox(laid) ?: return null
            val k = if (maxOf(a.width, a.height) < 1e-6) 1.0 else if (a.width > a.height) b.width / a.width else b.height / a.height
            return FigurePlace(k, b.minX - a.minX * k, b.minY - a.minY * k)
        }
    }
}

/** [strokes] (the drawing's own) as they look in [pose]: for what is not a screen, such as an export. */
fun Live.posed(strokes: List<InkStroke>, pose: Pose): List<InkStroke> {
    if (pose.still) return strokes
    val whole = if (pose.frame in 1..frames.size) frames[pose.frame - 1] else strokes.filter(::governs)
    val mine = if (pose.fill < 1.0) filled(whole, pose.fill) else whole
    val shown = mine.map { s -> InkStroke(s.points.map { p -> pose.of(Vec(p.x.toDouble(), p.y.toDouble())).let { p.copy(x = it.x.toFloat(), y = it.y.toFloat()) } }, s.color, s.width, s.id, s.tags) }
    return strokes.filterNot(::governs) + shown
}

/** The ink of this drawing that [l] moves: all it governs but what a part of it moves by itself. */
fun DocFigure.inkOf(l: Live): List<InkStroke> = strokes.filter { s -> l.governs(s) && live.none { o -> o !== l && o.part != null && (l.part == null || o.part.startsWith("${l.part}.")) && o.governs(s) } }
/** The document's live drawings. */
fun Doc.liveFigures(): List<DocFigure> = allFigures().filter { it.live.isNotEmpty() }
/** [part] of drawing [id] made live as [to] says; null, or nothing, makes it an ordinary drawing again. */
fun Doc.withLive(id: Long, part: String?, to: Live?): Doc = update(id) { f ->
    (f as? DocFigure)?.let { d -> d.copy(live = d.live.filter { it.part != part } + listOfNotNull(to?.takeIf { !it.isNothing }?.copy(part = part))) } ?: f
}
