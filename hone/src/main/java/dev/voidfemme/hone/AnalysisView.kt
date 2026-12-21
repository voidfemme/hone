package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Motion
import dev.voidfemme.hone.core.Rhythm
import dev.voidfemme.hone.core.Spectrum
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.ink.InkPoint
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

/**
 * Collects pen samples straight from touch events as they arrive, so analysis can run
 * while a stroke is still being written (the canvas only reports finished strokes).
 * Feed it from [PenFrame.onMotion]. Fingers are ignored unless [fingers] says otherwise,
 * matching the canvas.
 */
class LiveInk(private val fingers: () -> Boolean = { false }) {
    private val done = ArrayList<List<InkPoint>>()
    private var current: ArrayList<InkPoint>? = null
    private var pointer = -1

    /** Start a new take at the next pen-down (e.g. after a drawing was recognized). */
    var resetOnNextDown = false

    /** Called after every event that added ink; [ended] when a stroke just finished. */
    var onChange: ((ended: Boolean) -> Unit)? = null

    /** Every stroke of the current take, the one being written last. */
    fun strokes(): List<List<InkPoint>> = current?.let { done + listOf(it.toList()) } ?: done.toList()

    val writing: Boolean get() = current != null

    fun clear() { done.clear(); current = null; pointer = -1; onChange?.invoke(true) }

    fun feed(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val tool = e.getToolType(0)
                if (tool != MotionEvent.TOOL_TYPE_STYLUS && tool != MotionEvent.TOOL_TYPE_ERASER && !fingers()) return
                if (resetOnNextDown) { done.clear(); resetOnNextDown = false }
                pointer = e.getPointerId(0)
                current = ArrayList<InkPoint>().also { add(e, it) }
                onChange?.invoke(false)
            }
            MotionEvent.ACTION_MOVE -> {
                val c = current ?: return
                add(e, c)
                onChange?.invoke(false)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val c = current ?: return
                if (e.getPointerId(e.actionIndex) != pointer) return
                add(e, c)
                if (c.size >= 2) done.add(c)
                current = null; pointer = -1
                onChange?.invoke(true)
            }
            MotionEvent.ACTION_CANCEL -> { current = null; pointer = -1; onChange?.invoke(true) }
        }
    }

    private fun add(e: MotionEvent, to: ArrayList<InkPoint>) {
        val i = e.findPointerIndex(pointer)
        if (i < 0) return
        for (h in 0 until e.historySize) {
            to.add(InkPoint(e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalPressure(i, h), 0f, 0f, e.getHistoricalEventTime(h)))
        }
        to.add(InkPoint(e.getX(i), e.getY(i), e.getPressure(i), 0f, 0f, e.eventTime))
    }
}

/**
 * Live handwriting analysis, redrawn as you write:
 *  - f(t), f'(t), f''(t): pen position, velocity and acceleration over time, x and y
 *    (or speed and its rate of change; tap the graphs to switch). Pen-up stretches are faded.
 *  - Fourier: how strong each frequency is in the shape (1 = the overall loop, higher =
 *    finer detail), and the ink rebuilt from only the first few (tap to change how many).
 *  - Rhythm: the up-down writing rate and how far the sideways motion leads it, plus how
 *    that phase drifts across the take; a jump there can mean a change of style.
 */
class AnalysisView(context: Context) : View(context) {
    private var live: LiveInk? = null
    private var motion: Motion? = null
    private var spectrum: Spectrum? = null
    private var penPath: List<Vec> = emptyList()
    private var rhythm: List<Rhythm> = emptyList()
    private var track: Rhythm.Track? = null
    private var overall: Rhythm? = null
    private var dirty = true

    // what it shows is three lines of hone.conf (analysis-graphs, -harmonics, -window): a tap here or a control sets them
    private val prefs = Prefs(context)
    /** 0: x and y; 1: speed. */
    private val channel: Int get() = if (prefs.sp.getInt(CHANNEL, 0) == 1) 1 else 0
    private val harmonics: Int get() = prefs.sp.getInt(HARMONICS, 8).takeIf { it in HARMONIC_CHOICES } ?: 8

    /** Seconds of the most recent writing to show in the time graphs. */
    val windowS: Double get() = prefs.sp.getFloat(WINDOW, 4f).toDouble().coerceIn(1.0, 20.0)

    /** Told when a tap here changed one of its settings (so controls showing it follow). */
    var onSettings: (() -> Unit)? = null

    /** A setting it shows changed (from a control): drawn again. */
    fun settingsChanged() { dirty = true; invalidate() }

    companion object {
        const val CHANNEL = "analysisChannel"
        const val HARMONICS = "analysisHarmonics"
        const val WINDOW = "analysisWindowS"
        val HARMONIC_CHOICES = listOf(2, 4, 8, 16)
    }

    /**
     * What each graph shows, where, as last drawn (this view's px), so the apparatus can be laid
     * over them as calipers: [seconds] maps an x to a time, [harmonic] to a harmonic number.
     */
    private class Area(val rect: RectF, val seconds: ((Float) -> Double)? = null, val harmonic: ((Float) -> Int)? = null)
    private val areas = ArrayList<Area>()

    /** The graph under [p] (this view's px), a little taller than drawn so the jaws' middles still count. */
    private fun areaFor(p: PointF): Area? = areas.firstOrNull { a ->
        p.x >= a.rect.left && p.x <= a.rect.right && p.y >= a.rect.top - 24 * d && p.y <= a.rect.bottom + 24 * d
    }

    /** The graph under [p], this view's px (where the apparatus's hairlines reach). */
    fun areaAt(p: PointF): RectF? = areaFor(p)?.rect

    /** After each redraw (the graphs changed under anything laid over them). */
    var onRedrawn: (() -> Unit)? = null

    /**
     * The apparatus's jaws [a] and [b] (this view's px) read on the graph they're both over: a
     * stretch of time (and the rate it would repeat at) or a run of harmonics. Null when they're not
     * on the same graph.
     */
    fun reading(a: PointF, b: PointF): String? {
        val ga = areaFor(a) ?: return null
        if (areaFor(b) !== ga) return null
        ga.seconds?.let { f ->
            val dt = abs(f(b.x) - f(a.x))
            if (dt < 1e-4) return "0 s"
            return String.format(Locale.ROOT, "%.2f s  ·  %.1f Hz", dt, 1.0 / dt)
        }
        ga.harmonic?.let { f ->
            val lo = minOf(f(a.x), f(b.x)); val hi = maxOf(f(a.x), f(b.x))
            return if (lo == hi) "harmonic $lo" else "harmonics $lo to $hi  (${hi - lo + 1})"
        }
        return null
    }

    fun attach(ink: LiveInk) {
        live = ink
        ink.onChange = { ended ->
            dirty = true
            if (ended) updateRhythm()
            postInvalidateOnAnimation()
        }
    }

    private val d = resources.displayMetrics.density
    private val xColor get() = HexColor.mix(Ui.theme.accent, 0xff2e7d9a.toInt(), 0.5)
    private val yColor get() = HexColor.mix(Ui.theme.accent, 0xffc0562a.toInt(), 0.5)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; strokeJoin = Paint.Join.ROUND }
    private val axis = Paint().apply { strokeWidth = 1 * d }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fade = Paint()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, resolveSize((470 * d).toInt(), heightMeasureSpec))
    }

    private fun recompute() {
        if (!dirty) return
        dirty = false
        val strokes = live?.strokes().orEmpty()
        val last = strokes.lastOrNull()?.lastOrNull()?.timeMs
        // only the recent stretch, so a long take stays quick to redraw
        val recent = if (last == null) strokes else strokes.mapNotNull { s -> s.filter { last - it.timeMs <= windowS * 1000 }.takeIf { it.size >= 2 } }
        motion = Motion.of(recent)
        penPath = strokes.flatten().map { Vec(it.x.toDouble(), it.y.toDouble()) }
        spectrum = if (penPath.size >= 4) Spectrum.of(penPath, k = 16) else null
    }

    /** Rhythm is heavier; worked out when a stroke ends, not every frame. */
    private fun updateRhythm() {
        val m = Motion.of(live?.strokes().orEmpty())
        overall = m?.let { Rhythm.at(it) }
        // windows the new stroke doesn't reach are kept from last time (they come out the same)
        val t = m?.let { Rhythm.track(it, 0.6, 0.1, track) }
        track = t
        rhythm = t?.list.orEmpty()
    }

    override fun onDraw(c: Canvas) {
        recompute()
        areas.clear()
        val pad = 8 * d
        val w = width - 2 * pad
        label.color = Ui.theme.text
        axis.color = HexColor.withAlpha(Ui.theme.text, 0x40)
        fade.color = HexColor.withAlpha(Ui.theme.text, 0x14)
        var top = pad
        val gh = 70 * d
        val m = motion
        val names = if (channel == 0) listOf("f(t)  position", "f′(t)  velocity", "f″(t)  acceleration")
        else listOf("|f′(t)|  speed", "d|f′|/dt", "|f″(t)|  acceleration")
        for (row in 0 until 3) {
            c.drawText(names[row] + if (row == 0) (if (channel == 0) "   — x  — y" else "") else "", pad, top + 11 * d, label)
            if (row == 0 && channel == 0) {
                // colour key
                val kx = pad + label.measureText(names[0] + "   ")
                bar.color = xColor; c.drawRect(kx, top + 4 * d, kx + 8 * d, top + 10 * d, bar)
                val ky = kx + label.measureText("— x  ")
                bar.color = yColor; c.drawRect(ky, top + 4 * d, ky + 8 * d, top + 10 * d, bar)
            }
            val gt = top + 15 * d
            c.drawLine(pad, gt + gh / 2, pad + w, gt + gh / 2, axis)
            if (m != null && m.size > 1) {
                val times = m.t
                areas += Area(RectF(pad, gt, pad + w, gt + gh), seconds = { x ->
                    val i = ((x - pad) / w * (times.size - 1)).coerceIn(0f, (times.size - 1).toFloat())
                    val k = i.toInt().coerceAtMost(times.size - 2).coerceAtLeast(0)
                    if (times.size < 2) 0.0 else times[k] + (times[k + 1] - times[k]) * (i - k)
                })
                // pen-up stretches shaded
                var k = 0
                while (k < m.size) {
                    if (!m.penDown[k]) {
                        val a = k
                        while (k < m.size && !m.penDown[k]) k++
                        c.drawRect(pad + w * a / (m.size - 1), gt, pad + w * (k - 1) / (m.size - 1), gt + gh, fade)
                    } else k++
                }
                val series: List<Pair<DoubleArray, Int>> = if (channel == 0) when (row) {
                    0 -> listOf(centered(m.x) to xColor, centered(m.y) to yColor)
                    1 -> listOf(m.vx to xColor, m.vy to yColor)
                    else -> listOf(m.ax to xColor, m.ay to yColor)
                } else {
                    val sp = DoubleArray(m.size) { m.speed(it) }
                    when (row) {
                        0 -> listOf(sp to xColor)
                        1 -> listOf(Motion.derivative(sp, m.t[1] - m.t[0]) to xColor)
                        else -> listOf(DoubleArray(m.size) { m.accel(it) } to yColor)
                    }
                }
                // one scale per graph, shared by x and y, so their sizes compare
                val peak = series.maxOf { (v, _) -> v.maxOf { abs(it) } }.takeIf { it > 1e-9 } ?: 1.0
                for ((v, col) in series) {
                    line.color = col
                    val p = Path()
                    for (i in v.indices) {
                        val px = pad + w * i / (v.size - 1)
                        val py = gt + gh / 2 - (v[i] / peak * gh / 2 * 0.92).toFloat()
                        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                    }
                    c.drawPath(p, line)
                }
                c.drawText(String.format(Locale.ROOT, "±%s   %.1fs", short(peak) + unit(row), m.duration), pad + w - 110 * d, gt + gh - 2 * d, label)
            }
            top = gt + gh + 6 * d
        }

        // ---- Fourier: spectrum bars on the left, rebuilt ink on the right ----
        val k = harmonics
        val s = spectrum
        val ft = top + 4 * d
        c.drawText(if (s == null) "Fourier: write something" else String.format(Locale.ROOT, "Fourier   first %d hold %.0f%% of the shape   (tap)", k, 100 * s.energyUpTo(k)), pad, ft + 11 * d, label)
        val bt = ft + 16 * d
        val bh = 80 * d
        val half = w / 2 - 4 * d
        if (s != null) {
            val prof = s.profile()
            val bw = half / prof.size
            areas += Area(RectF(pad, bt, pad + half, bt + bh), harmonic = { x -> (((x - pad) / bw).toInt() + 1).coerceIn(1, prof.size) })
            for (i in prof.indices) {
                bar.color = if (i < k) Ui.theme.strong else HexColor.withAlpha(Ui.theme.text, 0x50)
                val h = (prof[i] * bh).toFloat()
                c.drawRect(pad + i * bw + 1 * d, bt + bh - h, pad + (i + 1) * bw - 1 * d, bt + bh, bar)
            }
            c.drawText("1", pad, bt + bh + 11 * d, label)
            c.drawText("${prof.size}", pad + half - label.measureText("${prof.size}"), bt + bh + 11 * d, label)
            // the ink in grey, the k-harmonic version over it
            val left = pad + half + 8 * d
            fit(c, listOf(penPath to HexColor.withAlpha(Ui.theme.text, 0x50), s.rebuild(k, 128) to Ui.theme.strong), left, bt, half, bh)
        }

        // ---- rhythm ----
        val rt = bt + bh + 18 * d
        val r = overall
        c.drawText(if (r == null) "Rhythm: needs about a second of writing" else
            String.format(Locale.ROOT, "Rhythm   %.1f Hz up-down, sideways leads by %.0f°", r.frequencyHz, Math.toDegrees(r.relativePhase)), pad, rt + 11 * d, label)
        val tt = rt + 16 * d
        val th = 50 * d
        c.drawLine(pad, tt + th / 2, pad + w, tt + th / 2, axis)
        if (rhythm.size > 1) {
            // relative phase over time, -180°..180°
            line.color = Ui.theme.strong
            val t0 = rhythm.first().time; val t1 = max(rhythm.last().time, t0 + 1e-6)
            areas += Area(RectF(pad, tt, pad + w, tt + th), seconds = { x -> t0 + (t1 - t0) * ((x - pad) / w).coerceIn(0f, 1f) })
            val p = Path()
            rhythm.forEachIndexed { i, q ->
                val px = pad + (w * (q.time - t0) / (t1 - t0)).toFloat()
                val py = tt + th / 2 - (q.relativePhase / PI * th / 2).toFloat()
                if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
            }
            c.drawPath(p, line)
            c.drawText("phase over the take", pad, tt + th + 11 * d, label)
        }
        onRedrawn?.invoke()
    }

    private fun centered(v: DoubleArray): DoubleArray { val mean = v.average(); return DoubleArray(v.size) { v[it] - mean } }
    private fun unit(row: Int) = when (row) { 0 -> if (channel == 0) " px" else " px/s"; 1 -> if (channel == 0) " px/s" else " px/s²"; else -> " px/s²" }
    private fun short(v: Double) = when { v >= 1e6 -> String.format(Locale.ROOT, "%.1fM", v / 1e6); v >= 1e3 -> String.format(Locale.ROOT, "%.1fk", v / 1e3); else -> String.format(Locale.ROOT, "%.0f", v) }

    /** Draws paths scaled together into a box, keeping proportions. */
    private fun fit(c: Canvas, paths: List<Pair<List<Vec>, Int>>, left: Float, top: Float, w: Float, h: Float) {
        val all = paths.flatMap { it.first }
        if (all.size < 2) return
        val minX = all.minOf { it.x }; val maxX = all.maxOf { it.x }
        val minY = all.minOf { it.y }; val maxY = all.maxOf { it.y }
        val sc = minOf(w / max(1e-6, maxX - minX), h / max(1e-6, maxY - minY)).toFloat()
        val ox = left + (w - ((maxX - minX) * sc).toFloat()) / 2
        val oy = top + (h - ((maxY - minY) * sc).toFloat()) / 2
        for ((pts, col) in paths) {
            line.color = col
            val p = Path()
            pts.forEachIndexed { i, v ->
                val px = ox + ((v.x - minX) * sc).toFloat(); val py = oy + ((v.y - minY) * sc).toFloat()
                if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
            }
            c.drawPath(p, line)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            // the graphs switch channel; the Fourier part changes how many harmonics rebuild the ink
            // (through hone.conf, so the file and any control showing them agree)
            if (e.y < 3 * 91 * d) HoneConf.setLive(context.filesDir, prefs, "analysis-graphs", if (channel == 0) "speed" else "position")
            else HoneConf.setLive(context.filesDir, prefs, "analysis-harmonics", HARMONIC_CHOICES[(HARMONIC_CHOICES.indexOf(harmonics) + 1) % HARMONIC_CHOICES.size].toString())
            onSettings?.invoke()
            dirty = true
            invalidate()
        }
        return true
    }

    init { setBackgroundColor(Color.TRANSPARENT) }
}
