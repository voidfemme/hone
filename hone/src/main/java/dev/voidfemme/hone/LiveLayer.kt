package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.FigurePlace
import dev.voidfemme.hone.core.Following
import dev.voidfemme.hone.core.Live
import dev.voidfemme.hone.core.Pose
import dev.voidfemme.hone.core.Rubbing
import dev.voidfemme.hone.core.inkBox
import dev.voidfemme.hone.core.inkOf
import dev.voidfemme.ink.InkStroke

/**
 * One live part of a drawing as laid out (document px, from the page's top). [base] is its own ink there, [frames] its others.
 */
class LiveShown(val figure: DocFigure, val key: String, val live: Live, val place: FigurePlace, val base: List<InkStroke>, val frames: List<List<InkStroke>>) {
    /** What it does with what it follows, worked out from its own ink. */
    val following: Following? by lazy { live.follow?.let { Following(it, figure.inkOf(live), live.frames.size) } }
    private val drawn = HashMap<Int, List<Pair<Path, Paint>>>()
    fun ink(frame: Int): List<InkStroke> = frames.getOrNull(frame - 1) ?: base
    internal fun paths(frame: Int) = drawn.getOrPut(if (frame in 1..frames.size) frame else 0) { InkPaths.of(ink(frame)) }
    /** From where its ink lies to where [pose] shows it, document px. */
    fun matrix(pose: Pose) = Matrix().apply {
        val o = pose.about?.let { place.of(it) } ?: return@apply
        postTranslate(-o.x.toFloat(), -o.y.toFloat()); postScale(pose.wide.toFloat(), pose.tall.toFloat()); postRotate(pose.turn.toFloat()); postTranslate(o.x.toFloat(), o.y.toFloat())
    }
    /** All it can cover, whatever its pose: its frames, and all the way round the point it turns about. */
    val reach: Box? by lazy {
        val b = (listOf(base) + frames).mapNotNull { inkBox(it) }.reduceOrNull { a, c -> a.union(c) } ?: return@lazy null
        val o = live.follow?.about?.let { place.of(it) } ?: return@lazy b
        val r = listOf(b.minX to b.minY, b.maxX to b.minY, b.minX to b.maxY, b.maxX to b.maxY).maxOf { (x, y) -> kotlin.math.hypot(x - o.x, y - o.y) }
        Box(o.x - r, o.y - r, o.x + r, o.y + r)
    }
}

/**
 * The live drawings, over the painted page, which leaves them out. A new pose costs drawing them
 * again here and nothing else: no layout, no painting of the page. What lies over a live drawing is
 * drawn here too, so their order stays.
 */
@Suppress("ViewConstructor")
class LiveLayer(context: Context, /** How each looks now. */ private val pose: (LiveShown) -> Pose) : View(context) {
    /** In the order they are drawn: a live part, or ink that only lies over one. */
    internal class Entry(val live: LiveShown?, val ids: Set<Long>, val strokes: List<InkStroke>) { val paths by lazy { InkPaths.of(strokes) } }
    internal var entries: List<Entry> = emptyList()
        set(v) { if (field !== v) { field = v; invalidate() } }
    /** Strokes shown elsewhere just now, such as what is being dragged. */
    var hidden: Set<Long> = emptySet()
        set(v) { if (field != v) { field = v; invalidate() } }
    /** What the eraser has taken so far, as [DocInkView.setGone]. */
    var gone: Map<Long, List<ClosedRange<Double>>> = emptyMap()
        set(v) { if (field != v) { field = v; invalidate() } }
    private var scroll = 0f; private var across = 0f
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun setScroll(s: Float, x: Float) { if (s != scroll || x != across) { scroll = s; across = x; if (entries.isNotEmpty()) invalidate() } }

    private fun left(ink: List<InkStroke>) = ink.flatMap { s ->
        if (s.id in hidden) emptyList() else gone[s.id]?.let { g -> Rubbing.kept(s.points.size, g).map { r -> s.withPoints(Rubbing.stretch(s.points, r.start, r.endInclusive), s.tags) } } ?: listOf(s) }

    override fun onDraw(c: Canvas) {
        if (entries.isEmpty()) return
        c.save(); c.translate(-across, -scroll)
        for (e in entries) {
            val touched = e.ids.any { it in hidden || it in gone }
            val l = e.live
            if (l == null) { for ((path, paint) in if (touched) InkPaths.of(left(e.strokes)) else e.paths) c.drawPath(path, paint); continue }
            val p = pose(l)
            c.save()
            c.concat(l.matrix(p))
            if (p.fill < 1.0) inkBox(l.ink(p.frame))?.let { b ->
                val room = 4f; val top = (b.maxY - b.height * p.fill.coerceAtLeast(0.0)).toFloat()
                c.clipRect(b.minX.toFloat() - room, top, b.maxX.toFloat() + room, b.maxY.toFloat() + room)
            }
            for ((path, paint) in if (touched && p.frame == 0) InkPaths.of(left(l.base)) else if (touched) emptyList() else l.paths(p.frame)) c.drawPath(path, paint)
            c.restore()
        }
        c.restore()
    }
}
