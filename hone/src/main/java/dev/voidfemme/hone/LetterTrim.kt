package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.LetterMatch
import dev.voidfemme.hone.core.LetterSource
import dev.voidfemme.hone.core.LetterStatus
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.WordInk
import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.hypot

/**
 * One letter sample, opened from the Letters page: the words it was written among, and a
 * copy of its word, where its two ends can be moved along the ink the way boundaries move
 * on the Samples page. Save cuts the letter out again from there and puts it in place of
 * the old sample. Flat, like the rest: the page colour, rules, no shadows.
 */
class LetterTrimPanel(
    context: Context,
    private val origin: Engine.LetterOrigin,
    /** Saves [start]..[end]; calls back with what to say (null: it was saved and the panel can close). */
    private val onSave: (Int, Int, (String?) -> Unit) -> Unit,
    private val onOpenDoc: ((String, Long) -> Unit)?,
    private val onClose: () -> Unit,
) : LinearLayout(context) {

    private val trim = TrimView(context)
    private val status: TextView

    init {
        orientation = VERTICAL
        setBackgroundColor(Ui.theme.page)
        isClickable = true   // nothing underneath takes touches meant for the panel
        val s = origin.sample
        val pad = Ui.dpi(context, 14f)
        val title = Ui.label(context, "“${s.char}” from “${s.word.ifEmpty { "?" }}” ${origin.where}", 18f).apply {
            typeface = Ui.serif; setPadding(pad, Ui.dpi(context, 8f), pad, Ui.dpi(context, 2f))
        }
        addView(title)
        // the words around it, as written, with the letter in red
        addView(Ui.muted(context, "Where it was written").apply { setPadding(pad, Ui.dpi(context, 6f), pad, 0) })
        addView(ContextStrip(context, origin), LayoutParams(-1, Ui.dpi(context, 96f)))
        addView(Ui.muted(context, contextText()).apply { setPadding(pad, 0, pad, Ui.dpi(context, 6f)) })
        addView(Ui.rule(context, heavy = true))
        status = Ui.muted(context, help(), 13f).apply { setPadding(pad, Ui.dpi(context, 8f), pad, Ui.dpi(context, 4f)) }
        addView(status)
        addView(trim, LayoutParams(-1, 0, 1f))
        trim.set(origin)
        trim.onChange = { status.text = help() }
        addView(Ui.rule(context, heavy = false))
        val row = Ui.bar(context).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 4f))
            addView(Ui.button(context, "Save letter") { save() }.also { Ui.setActive(it, true) })
            addView(Ui.button(context, "Reset") { trim.set(origin); status.text = help() })
            val doc = origin.docId; val word = origin.wordId
            if (doc != null && word != null && onOpenDoc != null) addView(Ui.button(context, "Open in document") { onOpenDoc.invoke(doc, word) })
            addView(Ui.fill(context))
            addView(Ui.button(context, "Close") { onClose() })
        }
        addView(row)
    }

    private fun contextText(): String {
        val words = origin.context.map { w -> (w.text ?: "…").let { if (w.target) "[$it]" else it } }
        return words.joinToString(" ")
    }

    private fun help(): String {
        return "${origin.how} Drag the two black dots along the ink to where the letter starts and ends; " +
            "Before and After show the sample as kept and as it will be. Save letter replaces it."
    }

    private fun save() {
        val (a, b) = trim.range()
        status.text = "Saving…"
        onSave(a, b) { problem -> if (problem != null) status.text = problem }
    }

    /**
     * The word large, its letters as read now labelled faintly, the sample's letter in the
     * strong colour between two dots that slide along the ink (a pen lift costs nothing,
     * so a dot can hop to the next stroke). Two fingers pinch to zoom and pan. Before and
     * After, top left: the sample as kept, and as Save would keep it.
     */
    class TrimView(context: Context) : View(context) {
        var onChange: (() -> Unit)? = null
        private var ink: WordInk? = null
        private var letters: List<LetterMatch> = emptyList()
        private var focus: Int? = null
        private var marks: List<InkStroke> = emptyList()
        private var before: List<Vec> = emptyList()
        private var beforeMarks: List<List<Vec>> = emptyList()
        private var start = 0
        private var end = 0
        private var arc = DoubleArray(0)
        /** 0: the start dot, 1: the end dot; null: neither. */
        private var dragging: Int? = null
        private var bothUnder = false

        private var scale = 1f
        private var offX = 0f
        private var offY = 0f
        private var focusX = 0f
        private var focusY = 0f

        private val d = resources.displayMetrics.density
        private val greyInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = HexColor.withAlpha(Ui.theme.ink, 0x60)
        }
        private val letterInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 8 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = HexColor.withAlpha(Ui.theme.signal, 0xd0)
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.theme.text }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16 * d; color = Ui.theme.muted; typeface = Ui.serif }
        private val focusLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20 * d; color = Ui.theme.signal; typeface = Ui.serif }
        private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d; color = Ui.theme.muted }
        private val frame = Paint().apply { style = Paint.Style.STROKE; strokeWidth = maxOf(1f, d); color = Ui.theme.labels }
        private val thumbInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.5f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Ui.theme.ink
        }
        private val baseRule = Paint().apply { strokeWidth = maxOf(1f, d * 0.75f); color = HexColor.withAlpha(Ui.theme.labels, 0x80) }

        private val zoom = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(det: ScaleGestureDetector): Boolean { focusX = det.focusX; focusY = det.focusY; return true }
            override fun onScale(det: ScaleGestureDetector): Boolean {
                offX += det.focusX - focusX; offY += det.focusY - focusY
                focusX = det.focusX; focusY = det.focusY
                val next = (scale * det.scaleFactor).coerceIn(0.3f, 60f)
                val k = next / scale
                offX = det.focusX - (det.focusX - offX) * k
                offY = det.focusY - (det.focusY - offY) * k
                scale = next
                invalidate()
                return true
            }
        })

        fun set(o: Engine.LetterOrigin) {
            val k = o.ink
            ink = k
            letters = o.alignment?.letters.orEmpty()
            focus = o.focus
            marks = o.marks
            before = o.sample.points
            beforeMarks = o.sample.marks
            start = o.start.coerceIn(0, k.size - 1)
            end = o.end.coerceIn(start + 1, k.size)
            arc = DoubleArray(k.size)
            for (i in 1 until k.size) arc[i] = arc[i - 1] + if (k.strokeStart[i]) 0.0 else k.points[i].dist(k.points[i - 1])
            fit()
            invalidate()
        }

        fun range(): Pair<Int, Int> = start to end

        /** The point the letter's last ink is at, for cut position [b]. */
        private fun lastOf(b: Int): Int {
            val k = ink ?: return 0
            return (if (b < k.size && !k.strokeStart[b]) b else b - 1).coerceIn(0, k.size - 1)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); fit() }

        private fun fit() {
            val k = ink ?: return
            if (width == 0 || height == 0) return
            val pts = k.points + marks.flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }
            val b = Box.of(pts) ?: return
            val margin = 56 * d
            // room at the top left for Before and After
            val top = thumb() + 24 * d
            scale = minOf((width - 2 * margin) / b.width.toFloat().coerceAtLeast(1f), (height - top - margin) / b.height.toFloat().coerceAtLeast(1f))
            offX = (width - b.width.toFloat() * scale) / 2 - b.minX.toFloat() * scale
            offY = top + (height - top - b.height.toFloat() * scale) / 2 - b.minY.toFloat() * scale
        }

        private fun thumb() = minOf(96 * d, height / 4f)
        private fun sx(x: Double) = (x * scale + offX).toFloat()
        private fun sy(y: Double) = (y * scale + offY).toFloat()
        private fun at(i: Int): Pair<Float, Float> { val q = ink!!.points[i.coerceIn(0, ink!!.size - 1)]; return sx(q.x) to sy(q.y) }

        override fun onDraw(c: Canvas) {
            val k = ink ?: return
            // the whole word, grey
            var path = Path()
            for (i in 0 until k.size) { val (x, y) = at(i); if (i == 0 || k.strokeStart[i]) path.moveTo(x, y) else path.lineTo(x, y) }
            c.drawPath(path, greyInk)
            for (m in marks) {
                path = Path()
                m.points.forEachIndexed { j, q -> if (j == 0) path.moveTo(sx(q.x.toDouble()), sy(q.y.toDouble())) else path.lineTo(sx(q.x.toDouble()), sy(q.y.toDouble())) }
                if (m.points.size == 1) path.lineTo(sx(m.points[0].x.toDouble()) + 1, sy(m.points[0].y.toDouble()))
                c.drawPath(path, greyInk)
            }
            // the other letters as read now, labelled faintly above their ink
            letters.forEachIndexed { i, l ->
                if (i == focus || l.status == LetterStatus.MISSING || l.end <= l.start) return@forEachIndexed
                val top = (l.start..lastOf(l.end)).minBy { k.points[it].y }
                val (tx, ty) = at(top)
                c.drawText(l.char.toString(), tx, ty - 12 * d, label)
            }
            // the letter: start to end along the ink
            path = Path()
            val (x0, y0) = at(start)
            path.moveTo(x0, y0)
            for (i in start + 1..lastOf(end)) { val (x, y) = at(i); if (k.strokeStart[i]) path.moveTo(x, y) else path.lineTo(x, y) }
            c.drawPath(path, letterInk)
            val top = (start..lastOf(end)).minBy { k.points[it].y }
            val (tx, ty) = at(top)
            letters.getOrNull(focus ?: -1)?.let { c.drawText(it.char.toString(), tx, ty - 16 * d, focusLabel) }
            // its ends
            val (ex, ey) = at(lastOf(end))
            c.drawCircle(x0, y0, 10 * d, dot)
            c.drawCircle(ex, ey, 10 * d, dot)
            // before and after, side by side
            val t = thumb()
            val pad = 12 * d
            drawLetter(c, before, beforeMarks, pad, pad, t, "Before")
            val after = LetterSource.cut(k, start, end)
            if (after != null) drawLetter(c, after, emptyList(), pad * 2 + t, pad, t, "After")
        }

        /** A normalized letter (x-heights, baseline 0) in a square at ([x], [y]), with the baseline. */
        private fun drawLetter(c: Canvas, pts: List<Vec>, ms: List<List<Vec>>, x: Float, y: Float, size: Float, name: String) {
            c.drawRect(x, y, x + size, y + size, frame)
            c.drawText(name, x + 4 * d, y + size + 13 * d, small)
            val all = pts + ms.flatten()
            if (all.size < 2) return
            val w = (all.maxOf { it.x } - all.minOf { it.x }).coerceAtLeast(0.5)
            val u = minOf(size * 0.8f / 3.4f, (size * 0.8f / w).toFloat())
            val base = y + size * 0.68f
            val left = x + (size - (w * u).toFloat()) / 2 - (all.minOf { it.x } * u).toFloat()
            c.drawLine(x, base, x + size, base, baseRule)
            for (p in listOf(pts) + ms) {
                val path = Path()
                p.forEachIndexed { i, q -> val px = left + (q.x * u).toFloat(); val py = base + (q.y * u).toFloat(); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
                c.drawPath(path, thumbInk)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val k = ink ?: return false
            zoom.onTouchEvent(e)
            if (e.pointerCount > 1) { dragging = null; bothUnder = false; return true }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val ds = at(start).let { hypot(it.first - e.x, it.second - e.y) }
                    val de = at(lastOf(end)).let { hypot(it.first - e.x, it.second - e.y) }
                    val reach = 32 * d
                    dragging = when {
                        ds > reach && de > reach -> null
                        abs(ds - de) < 3 * d -> null.also { bothUnder = true }   // on top of each other: the first move says which
                        ds < de -> 0
                        else -> 1
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val px = (e.x - offX) / scale
                    val py = (e.y - offY) / scale
                    if (dragging == null && bothUnder) {
                        val target = (0 until k.size).minBy { j -> hypot(k.points[j].x - px, k.points[j].y - py) }
                        dragging = if (target < start) 0 else 1
                        bothUnder = false
                    }
                    val which = dragging ?: return true
                    // nearest to the finger, but travelling along the ink costs half as much as
                    // crossing to another pass of the line, so a dot follows the stroke
                    if (which == 0) {
                        if (end <= 0) return true
                        val cur = start.coerceIn(0, k.size - 1)
                        start = (0 until end).minBy { j -> val q = k.points[j]; hypot(q.x - px, q.y - py) + 0.5 * abs(arc[j] - arc[cur]) }
                    } else {
                        val cur = lastOf(end)
                        end = (start + 1..k.size).minBy { j -> val q = k.points[lastOf(j)]; hypot(q.x - px, q.y - py) + 0.5 * abs(arc[lastOf(j)] - arc[cur]) + if (j == k.size) 0.0 else 1e-6 }
                    }
                    onChange?.invoke()
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = null; bothUnder = false }
            }
            return true
        }
    }

    /**
     * The words around the letter's word, set in a row as you wrote them (each on its own
     * baseline, at its own size), the word in ink and the others faint, the letter in the
     * strong colour. Centred on the word; drag sideways when the row is wider than the screen.
     */
    class ContextStrip(context: Context, private val o: Engine.LetterOrigin) : View(context) {
        private val d = resources.displayMetrics.density
        private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = HexColor.withAlpha(Ui.theme.ink, 0x70)
        }
        private val strong = Paint(faint).apply { color = Ui.theme.ink; strokeWidth = 2.4f * d }
        private val letter = Paint(faint).apply { color = Ui.theme.signal; strokeWidth = 4 * d }
        private val baseRule = Paint().apply { strokeWidth = maxOf(1f, d * 0.75f); color = HexColor.withAlpha(Ui.theme.labels, 0x60) }
        private var shift = 0f
        private var lastX = 0f

        /** Where each word goes: page point to strip point. */
        private class Placed(val w: Engine.ContextWord, val minX: Double, val left: Float, val u: Float)

        private fun place(): Pair<List<Placed>, Float> {
            val unit = height * 0.26f
            var x = 0f
            val out = ArrayList<Placed>()
            for (w in o.context) {
                val pts = (w.main + w.minor).flatMap { it.points }
                if (pts.isEmpty()) continue
                val minX = pts.minOf { it.x.toDouble() }
                val maxX = pts.maxOf { it.x.toDouble() }
                val u = (unit * w.size.coerceIn(0.5, 2.0) / w.metrics.xHeight).toFloat()
                out.add(Placed(w, minX, x, u))
                x += ((maxX - minX) * u).toFloat() + unit * 0.8f
            }
            return out to (x - unit * 0.8f).coerceAtLeast(0f)
        }

        override fun onDraw(c: Canvas) {
            val (placed, total) = place()
            if (placed.isEmpty()) return
            val base = height * 0.66f
            val target = placed.firstOrNull { it.w.target }
            // the word in the middle, unless the row fits anyway
            val mid = target?.let { p -> p.left + ((p.w.main + p.w.minor).flatMap { it.points }.let { pts -> pts.maxOf { it.x.toDouble() } - p.minX } * p.u / 2).toFloat() } ?: (total / 2)
            val origin = if (total <= width - 24 * d) (width - total) / 2 else (width / 2f - mid)
            val ox = origin + shift
            c.drawLine(0f, base, width.toFloat(), base, baseRule)
            for (p in placed) {
                fun tx(x: Double, y: Double) = ox + p.left + ((x - p.minX) * p.u).toFloat()
                fun ty(x: Double, y: Double) = base + ((y - p.w.metrics.baseline.y(x)) * p.u).toFloat()
                val paint = if (p.w.target) strong else faint
                for (s in p.w.main + p.w.minor) {
                    val path = Path()
                    s.points.forEachIndexed { i, q ->
                        val x = tx(q.x.toDouble(), q.y.toDouble()); val y = ty(q.x.toDouble(), q.y.toDouble())
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    if (s.points.size == 1) path.rLineTo(1f, 0f)
                    c.drawPath(path, paint)
                }
                if (p.w.target) {
                    val k = o.ink
                    val last = (if (o.end < k.size && !k.strokeStart[o.end]) o.end else o.end - 1).coerceIn(0, k.size - 1)
                    val path = Path()
                    for (i in o.start.coerceIn(0, k.size - 1)..last) {
                        val q = k.points[i]
                        val x = tx(q.x, q.y); val y = ty(q.x, q.y)
                        if (i == o.start || k.strokeStart[i]) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    c.drawPath(path, letter)
                }
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> lastX = e.x
                MotionEvent.ACTION_MOVE -> { shift += e.x - lastX; lastX = e.x; invalidate() }
            }
            return true
        }
    }
}
