package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.LetterStatus
import dev.voidfemme.hone.core.WordAlignment
import kotlin.math.hypot

/** A word as drawn on screen right now (clean or raw positions). */
class ShownWord(
    val key: String,
    val line: Int,
    val box: RectF,
    val info: WordInfo?,
    /** The word's main points in the order alignment indexes them, in screen coordinates. */
    val mainPoints: List<Pair<Float, Float>>,
    val alignment: WordAlignment?,
) {
    /** A drawing or a picture, not a word. */
    val drawing: Boolean get() = key.startsWith("f:")

    /** The same word [dy] px further down the screen. */
    fun shifted(dx: Float, dy: Float) = ShownWord(key, line, RectF(box.left + dx, box.top + dy, box.right + dx, box.bottom + dy), info,
        if (mainPoints.isEmpty()) mainPoints else mainPoints.map { it.first + dx to it.second + dy }, alignment)
}

/**
 * Over the ink: what is known about it. Recognized text, letter segments, the selection, what a
 * search found, ticks and tables. It only draws and answers questions ([wordAt]); it takes no
 * touches, they all go through to the ink below. Whoever shows the page decides what a touch does.
 */
class WordLayer(context: Context) : View(context) {

    /** Every word on screen. A word that is gone leaves the selection. */
    var words: List<ShownWord> = emptyList()
        set(v) {
            field = v
            // only words that are gone leave the selection (and only then is it a change)
            if (selected.isNotEmpty()) {
                val keys = v.mapTo(HashSet()) { it.key }
                if (!keys.containsAll(selected)) selected = selected.filterTo(HashSet()) { it in keys }
            }
            invalidate()
        }

    /** What each word was read as, over it. */
    var showText = true
    /** Each word's letters, coloured one by one. */
    var showLetters = false

    /** Keys of words and drawings on a locked or hidden layer: never found by [wordAt], never selected. */
    var passThrough: Set<String> = emptySet()
        set(v) {
            if (v == field) return
            field = v
            // locked while selected: it leaves the selection
            if (selected.any { it in v }) selected = selected.filterTo(HashSet()) { it !in v }
        }

    /** Whether a drawing is shown somewhere else than where it lies: [wordAt] doesn't find it there. */
    var away: (String) -> Boolean = { false }

    var selected: Set<String> = emptySet()
        set(v) { val keep = if (passThrough.isEmpty() || v.none { it in passThrough }) v else v.filterTo(HashSet()) { it !in passThrough }; field = keep; onSelection?.invoke(keep); invalidate() }
    var onSelection: ((Set<String>) -> Unit)? = null
    /** Drawings' own colour is being picked: the mark on the selected ones would tint it, so it is left off. */
    var showsInk = false
        set(v) { if (v != field) { field = v; invalidate() } }

    /** To-do boxes on screen and whether each is ticked, or else dropped; and the words of ticked items, struck through. */
    var todos: List<Pair<RectF, Boolean>> = emptyList()
        set(v) { field = v; invalidate() }
    var struck: List<RectF> = emptyList()
        set(v) { field = v; invalidate() }
    /** Words a search found (each match's box), and which one is current (-1: none). */
    var found: List<RectF> = emptyList()
        set(v) { field = v; invalidate() }
    var foundCurrent = -1
        set(v) { field = v; invalidate() }

    /** Where new writing goes in: x, and the line's top and bottom. [LooseCursor] shows it. */
    var caret: RectF? = null
        set(v) { field = v; invalidate() }

    /** A faint ¶ where a new paragraph will start: x, baseline, and its height (px). */
    var pilcrow: Triple<Float, Float, Float>? = null
        set(v) { if (v != field) { field = v; invalidate() } }

    /** Tables found among the drawings (on screen), framed faintly; [tablesActive]: one is being edited. */
    var tables: List<RectF> = emptyList()
        set(v) { field = v; invalidate() }
    var tablesActive = false

    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * density }
    private val offPaint = Paint(textPaint).apply { color = Color.rgb(200, 110, 60) }
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pilcrowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3.2f * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val strikePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2f * density; strokeCap = Paint.Cap.ROUND }
    private val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5 * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val charPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * density }
    private val missPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED; strokeWidth = 3 * density }
    private val palette = intArrayOf(Color.argb(110, 40, 170, 90), Color.argb(110, 40, 110, 220), Color.argb(110, 160, 60, 200))

    init { applyTheme(Ui.theme) }

    fun applyTheme(t: Theme) {
        textPaint.color = t.labels
        textPaint.typeface = Ui.serif
        offPaint.typeface = Ui.serif
        selPaint.color = t.selection
        pilcrowPaint.color = HexColor.withAlpha(t.text, 0x3a)
        pilcrowPaint.typeface = Ui.serif
        tickPaint.color = t.strong
        strikePaint.color = HexColor.withAlpha(t.muted, 0xb0)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        for (r in tables) {
            framePaint.color = if (tablesActive) Ui.theme.signal else HexColor.withAlpha(Ui.theme.text, 0x40)
            framePaint.strokeWidth = Ui.rule(context).toFloat()
            val pad = 6 * density
            canvas.drawRect(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad, framePaint)
        }
        found.forEachIndexed { i, b ->
            val t = Ui.theme
            foundPaint.color = HexColor.withAlpha(t.selection, if (i == foundCurrent) 0x99 else 0x55)
            canvas.drawRect(b.left - 5 * density, b.top - 4 * density, b.right + 5 * density, b.bottom + 4 * density, foundPaint)
            if (i == foundCurrent) {
                framePaint.color = t.signal; framePaint.strokeWidth = Ui.heavy(context).toFloat()
                canvas.drawRect(b.left - 5 * density, b.top - 4 * density, b.right + 5 * density, b.bottom + 4 * density, framePaint)
            }
        }
        // ticked to-do items: a tick in the box (over its right part, past any "-"), a line through the words
        for ((b, ticked) in todos) {
            if (!ticked) { canvas.drawLine(b.left - 0.05f * b.width(), b.centerY(), b.right + 0.05f * b.width(), b.centerY(), tickPaint); continue }
            val h = b.height()
            val w = minOf(b.width(), h * 1.1f)
            val l = b.right - w
            val path = Path().apply {
                moveTo(l + 0.12f * w, b.top + 0.55f * h)
                lineTo(l + 0.42f * w, b.top + 0.85f * h)
                lineTo(l + 0.95f * w, b.top + 0.05f * h)
            }
            canvas.drawPath(path, tickPaint)
        }
        for (r in struck) {
            val y = r.top + 0.58f * r.height()
            canvas.drawLine(r.left - 2 * density, y, r.right + 2 * density, y, strikePaint)
        }
        pilcrow?.let { (x, y, size) ->
            pilcrowPaint.textSize = size
            canvas.drawText("¶", x, y, pilcrowPaint)
        }
        for (w in words) {
            if (w.key in selected && !(w.drawing && (showsInk || drawnRound(canvas, w)))) canvas.drawRect(w.box.left - 6, w.box.top - 6, w.box.right + 6, w.box.bottom + 6, selPaint)
            if (showText) {
                val t = when {
                    w.info == null -> null
                    w.info.handsOff -> "?"
                    w.info.confirmed -> w.info.text + " ✓"
                    w.info.unsure -> w.info.text + " ?"
                    else -> w.info.text
                }
                if (t != null) canvas.drawText(t, w.box.left, w.box.top - 6 * density, if (w.info?.needsLook == true) offPaint else textPaint)
            }
            if (showLetters) drawLetters(canvas, w)
        }
    }

    private fun drawLetters(canvas: Canvas, w: ShownWord) {
        val a = w.alignment ?: return
        val pts = w.mainPoints
        a.letters.forEachIndexed { k, l ->
            if (l.status == LetterStatus.MISSING) {
                val p = pts.getOrNull(l.start.coerceAtMost(pts.size - 1)) ?: return@forEachIndexed
                canvas.drawLine(p.first, p.second + 4 * density, p.first, p.second + 18 * density, missPaint)
                charPaint.color = Color.RED
                canvas.drawText("${l.char}?", p.first - 4 * density, p.second + 32 * density, charPaint)
                return@forEachIndexed
            }
            val end = minOf(l.end + 1, pts.size)
            if (l.start >= end) return@forEachIndexed
            val path = Path()
            path.moveTo(pts[l.start].first, pts[l.start].second)
            for (i in l.start + 1 until end) path.lineTo(pts[i].first, pts[i].second)
            segPaint.color = if (l.status == LetterStatus.GOOD) palette[k % palette.size] else Color.argb(120, 240, 140, 20)
            canvas.drawPath(path, segPaint)
            val top = (l.start until end).minBy { pts[it].second }
            charPaint.color = if (l.status == LetterStatus.GOOD) Color.rgb(30, 120, 60) else Color.rgb(200, 110, 20)
            canvas.drawText(l.char.toString(), pts[top].first, pts[top].second - 4 * density, charPaint)
        }
    }

    /** A drawing's ink ([ShownWord.key]) in the document's px, and where the document's corner is now: what is chosen is marked along its lines. */
    var inkPath: ((String) -> Path?)? = null
    var inkAt: () -> android.graphics.PointF = { android.graphics.PointF() }
    /** How far a spot is from a drawing's ink. */
    var inkDistance: ((String, Float, Float) -> Float)? = null

    private fun drawnRound(canvas: Canvas, w: ShownWord): Boolean {
        val p = inkPath?.invoke(w.key) ?: return false
        val at = inkAt()
        roundPaint.color = selPaint.color
        canvas.save(); canvas.translate(at.x, at.y); canvas.drawPath(p, roundPaint); canvas.restore()
        return true
    }
    private val roundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 12 * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    /**
     * The word or drawing at or near (x, y), if any. Drawings lie over each other and their boxes are mostly
     * empty: of those here it is the one whose ink is nearest, and a word comes before a drawing unless the spot is on the drawing's line.
     */
    fun wordAt(x: Float, y: Float): ShownWord? {
        val maxD = 40 * density
        val pass = passThrough
        val free = words.filter { it.key !in pass && !(it.drawing && away(it.key)) }
        var here = free.filter { it.box.contains(x, y) }
        // on a drawing, a thin one over it, such as a hand on a clock's face, is hit from a little beside it
        if (here.isNotEmpty() && here.all { it.drawing }) { val near = 8 * density; here = free.filter { it.box.contains(x, y) || it.drawing && dist(it.box, x, y) <= near } }
        if (here.any { it.drawing } && here.size > 1) {
            // the last of the equally near is the one in front
            val far = inkDistance ?: { _, _, _ -> 0f }
            val drawn = here.filter { it.drawing }.map { it to far(it.key, x, y) }.reduce { a, b -> if (b.second <= a.second) b else a }
            return here.firstOrNull { !it.drawing }?.takeIf { drawn.second > 6 * density } ?: drawn.first
        }
        return free.minByOrNull { dist(it.box, x, y) }?.takeIf { dist(it.box, x, y) <= maxD }
    }

    private fun dist(b: RectF, x: Float, y: Float): Float {
        val dx = maxOf(0f, b.left - x, x - b.right)
        val dy = maxOf(0f, b.top - y, y - b.bottom)
        return hypot(dx, dy)
    }

    /** The selected words' text, a space between words and a newline between lines. */
    fun selectedText(): String = words.filter { it.key in selected }.groupBy { it.line }.toSortedMap().values
        .joinToString("\n") { ws -> ws.joinToString(" ") { it.info?.text ?: "…" } }
}

/** Android's flag for a pointer its palm rejection took back (MotionEvent.FLAG_CANCELED, API 33). */
const val FLAG_CANCELED = 0x20
