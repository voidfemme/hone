package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.Damage
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.FigurePlace
import dev.voidfemme.hone.core.Follow
import dev.voidfemme.hone.core.Following
import dev.voidfemme.hone.core.Live
import dev.voidfemme.hone.core.Pose
import dev.voidfemme.hone.core.Rubbing
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.inkBox
import dev.voidfemme.hone.core.inkOf
import dev.voidfemme.ink.InkStroke

/** One frame's ink as laid out. The same one goes on from layout to layout while neither it nor its place changes, so its paths are made once. */
class FrameInk(internal val own: List<InkStroke>, val ink: List<InkStroke>) {
    internal val paths by lazy { InkPaths.of(ink) }
    val box: Box? by lazy { inkBox(ink) }
}

/**
 * One live part of a drawing as laid out (document px, from the page's top). [base] is its own ink there, [frames] its others.
 */
class LiveShown(val figure: DocFigure, val key: String, val live: Live, val place: FigurePlace, val base: List<InkStroke>, val frames: List<FrameInk>) {
    /** What it does with what it follows, worked out from its own ink. */
    val following: Following? by lazy { live.follow?.let { Following(it, figure.inkOf(live), live.frames.size) } }
    private val first by lazy { InkPaths.of(base) }
    fun ink(frame: Int): List<InkStroke> = frames.getOrNull(frame - 1)?.ink ?: base
    internal fun paths(frame: Int) = frames.getOrNull(frame - 1)?.paths ?: first
    /** From where its ink lies to where [pose] shows it, document px. */
    fun matrix(pose: Pose) = Matrix().apply {
        val o = pose.about?.let { place.of(it) } ?: return@apply
        postTranslate(-o.x.toFloat(), -o.y.toFloat()); postScale(pose.wide.toFloat(), pose.tall.toFloat()); postRotate(pose.turn.toFloat()); postTranslate(o.x.toFloat(), o.y.toFloat())
    }
    /** All it can cover, whatever its pose: its frames, and all the way round the point it turns about. */
    val reach: Box? by lazy {
        val b = (listOf(inkBox(base)) + frames.map { it.box }).filterNotNull().reduceOrNull { a, c -> a.union(c) } ?: return@lazy null
        val o = (live.follow?.about ?: following?.takeIf { it.follow.how == Follow.How.TURN }?.about)?.let { place.of(it) } ?: return@lazy b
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
class LiveLayer(context: Context, /** How each looks now. */ private val pose: (LiveShown) -> Pose,
                /** How many frames before the one that shows are faint beneath it. */ private val through: (LiveShown) -> Int = { 0 }) : View(context) {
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
    /** And of filled shapes. */
    var cut: Map<Long, Damage.Cut> = emptyMap()
        set(v) { if (field != v) { field = v; if (v.isNotEmpty()) blooms = blooms.filter { it.first.stroke !in v }; invalidate() } }

    /** What is being filled in the live drawings, each with the fill it goes over when that had another colour. */
    private var blooms = emptyList<Pair<Bloom, InkStroke?>>()
    /** [to] is about to be shown, at [zoom]: those of [waiting] that fill something in it spread there; one whose fill has changed since is over. */
    internal fun bloom(waiting: List<Bloom>, to: List<Entry>, zoom: Float) {
        if (waiting.isEmpty() && blooms.isEmpty()) return
        fun fills(l: List<Entry>) = l.flatMap { e -> e.live?.let { s -> s.base + s.frames.flatMap { f -> f.ink } } ?: e.strokes }.filter { it.filled }.associateBy { it.id }
        val new = fills(to); blooms = blooms.filter { (b, _) -> !b.over() && b.holds(new[b.stroke], zoom) }
        if (waiting.isEmpty()) return
        val was = fills(entries); val dp = Ui.dp(context, 1f)
        for (b in waiting) {
            val st = new[b.stroke]?.takeIf { it.tags[Tags.INK] == b.ink } ?: continue
            b.live = true; blooms = blooms + (b to was[b.stroke])
            worker.execute { val s = runCatching { Bloom.spread(st, b.fromX, b.fromY, zoom, null, null, dp) }.getOrNull(); post { if (s != null) b.begin(s) else blooms = blooms.filter { it.first !== b }; invalidate() } }
        }
    }
    private var scroll = 0f; private var across = 0f
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun setScroll(s: Float, x: Float) { if (s != scroll || x != across) { scroll = s; across = x; if (entries.isNotEmpty()) invalidate() } }

    private fun left(ink: List<InkStroke>) = ink.flatMap { s ->
        if (s.id in hidden) emptyList() else gone[s.id]?.let { g -> Rubbing.kept(s.points.size, g).map { r -> s.withPoints(Rubbing.stretch(s.points, r.start, r.endInclusive), s.tags) } } ?: listOf(s) }

    /** [ink] without what the eraser has taken of it so far. */
    private fun drawLeft(c: Canvas, ink: List<InkStroke>) {
        for (s in left(ink)) {
            val k = cut[s.id]
            if (k != null) c.saveLayer(null, null)
            fun draw(st: InkStroke) { for ((path, paint) in InkPaths.of(listOf(st))) c.drawPath(path, paint) }
            val b = blooms.firstOrNull { it.first.stroke == s.id }
            if (b == null) draw(s) else { b.second?.let(::draw); b.first.seep(c) { draw(s) } }
            if (k != null) { FillInk.rub(c, k, 0f, 0f); c.restore() }
        }
    }

    override fun onDraw(c: Canvas) {
        if (entries.isEmpty()) return
        blooms = blooms.filterNot { it.first.over() }
        if (blooms.isNotEmpty()) postInvalidateOnAnimation()
        fun blooming(s: InkStroke) = blooms.any { it.first.stroke == s.id }
        c.save(); c.translate(-across, -scroll)
        for (e in entries) {
            val touched = e.ids.any { it in hidden || it in gone || it in cut }
            val l = e.live
            if (l == null) { if (touched || blooms.isNotEmpty() && e.strokes.any(::blooming)) drawLeft(c, e.strokes) else for ((path, paint) in e.paths) c.drawPath(path, paint); continue }
            val p = pose(l)
            // the furthest back first, and the faintest
            for (n in minOf(through(l), p.frame) downTo 1) {
                val b = inkBox(l.ink(p.frame - n)) ?: continue; val room = l.base.maxOf { it.width } * 2 + 4f
                c.saveLayerAlpha(b.minX.toFloat() - room, b.minY.toFloat() - room, b.maxX.toFloat() + room, b.maxY.toFloat() + room, FAINT[(n - 1).coerceAtMost(FAINT.lastIndex)])
                for ((path, paint) in l.paths(p.frame - n)) c.drawPath(path, paint)
                c.restore()
            }
            c.save()
            c.concat(l.matrix(p))
            if (p.fill < 1.0) inkBox(l.ink(p.frame))?.let { b ->
                val room = 4f; val top = (b.maxY - b.height * p.fill.coerceAtLeast(0.0)).toFloat()
                c.clipRect(b.minX.toFloat() - room, top, b.maxX.toFloat() + room, b.maxY.toFloat() + room)
            }
            val rubbed = (gone.isNotEmpty() || cut.isNotEmpty()) && l.ink(p.frame).any { it.id in gone || it.id in cut }
            val filling = blooms.isNotEmpty() && l.ink(p.frame).any(::blooming)
            if (rubbed || filling || touched && p.frame == 0) drawLeft(c, l.ink(p.frame)) else if (!touched) for ((path, paint) in l.paths(p.frame)) c.drawPath(path, paint)
            c.restore()
        }
        c.restore()
    }

    private companion object {
        val worker: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "bloom").apply { isDaemon = true } }
        /** How much of the frame before shows through, of the one before that, and so on, out of 255. */
        val FAINT = intArrayOf(0x60, 0x3c, 0x24)
    }
}
