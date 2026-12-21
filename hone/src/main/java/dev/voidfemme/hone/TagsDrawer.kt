package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/**
 * The tags section of a document: a drawer that pulls down from the top of the page,
 * usually hidden. Write tags in it with the pen (one word each, read like the rest of your
 * writing), or type them with "Aa". Each tag is a chip: tap one to change or remove it.
 *
 * It only shows and collects; [DocActivity] keeps the words and reads them.
 */
class TagsDrawer(context: Context) : FrameLayout(context) {
    /** A tag shown as a chip: [word] set when it was written (its id), else it was typed. */
    class Chip(val label: String, val word: Long?)

    /** Strokes the pen finished (after a short pause), in this view's pixels. */
    var onWritten: (List<InkStroke>) -> Unit = {}
    var onChip: (Chip) -> Unit = {}
    var onType: () -> Unit = {}
    var onClosed: () -> Unit = {}

    private val chips = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val writing = Writing(context)
    private val full = Ui.dpi(context, 226f)
    /** 0 (hidden) to 1 (open). */
    var openness = 0f
        private set
    val isOpen get() = openness >= 1f

    init {
        isClickable = true
        val p = Ui.dpi(context, 14f)
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(p, Ui.dpi(context, 8f), p, Ui.dpi(context, 6f))
            addView(Ui.row(context,
                Ui.title(context, "Tags", 20f).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) },
                Ui.button(context, "Aa") { onType() }.apply { contentDescription = "Type a tag" },
                Icons.button(context, "close", "Close the tags") { close() },
            ))
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(chips) },
                LinearLayout.LayoutParams(-1, Ui.dpi(context, 40f)))
            addView(writing, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = Ui.dpi(context, 4f) })
        }
        addView(col, LayoutParams(-1, -1))
        Ui.panel(this)
        visibility = GONE
    }

    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(full, MeasureSpec.EXACTLY))

    /** The tag chips and the ink you wrote (for showing it back where you wrote it). */
    fun show(tags: List<Chip>, ink: List<DocWord>) {
        chips.removeAllViews()
        if (tags.isEmpty()) chips.addView(Ui.muted(context, "No tags yet. Write one below, a word each.", 13f))
        for (t in tags) chips.addView(Ui.button(context, "#" + t.label) { onChip(t) },
            LinearLayout.LayoutParams(-2, -2).apply { rightMargin = Ui.dpi(context, 6f) })
        writing.words = ink
        writing.invalidate()
    }

    /** Follows a pull, [px] drawn out from the top (a drag, so no animation); [settle] after the finger lets go. */
    fun pullTo(px: Float) {
        setOpenness((px / full).coerceIn(0f, 1f))
    }

    /** Let go: it stays open only if it was drawn more than halfway out. */
    fun settle() { if (openness > 0.5f) open() else if (openness > 0f) close() }

    fun open() = animateTo(1f)

    fun close() { animateTo(0f); onClosed() }

    fun toggle() = if (openness > 0.5f) close() else open()

    private fun animateTo(v: Float) {
        val from = openness
        if (from == v) return
        visibility = VISIBLE
        android.animation.ValueAnimator.ofFloat(from, v).apply {
            duration = 200
            addUpdateListener { setOpenness(it.animatedValue as Float) }
        }.start()
    }

    private fun setOpenness(v: Float) {
        openness = v
        visibility = if (v <= 0f) GONE else VISIBLE
        translationY = -full * (1f - v)
    }

    /** Where you write: shows the words already written, collects new strokes, and hands them on after a pause. */
    private class Writing(c: Context) : View(c) {
        var words: List<DocWord> = emptyList()
        private val pending = ArrayList<InkStroke>()
        private var current: ArrayList<InkPoint>? = null
        private var lastPen = 0L
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private val hint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val commit = Runnable {
            if (pending.isEmpty()) return@Runnable
            val s = ArrayList(pending); pending.clear()
            (parent?.parent as? TagsDrawer)?.onWritten?.invoke(s)
        }

        init { background = Ui.rounded(c, HexColor.withAlpha(Ui.theme.text, 0x0c)) }

        private fun path(p: List<InkPoint>) = Path().also { path ->
            p.forEachIndexed { i, q -> if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
            if (p.size == 1) path.lineTo(p[0].x + 0.5f, p[0].y)
        }

        override fun onDraw(c: Canvas) {
            paint.strokeWidth = Ui.dp(context, 2.4f)
            paint.color = Ui.theme.ink
            for (w in words) for (s in w.main + w.minor) c.drawPath(path(s.points), paint)
            for (s in pending) c.drawPath(path(s.points), paint)
            current?.let { c.drawPath(path(it), paint) }
            if (words.isEmpty() && pending.isEmpty() && current == null) {
                hint.color = HexColor.withAlpha(Ui.theme.text, 0x70); hint.textSize = Ui.dp(context, 14f); hint.typeface = Ui.serif
                c.drawText("write tags here", Ui.dp(context, 14f), height / 2f, hint)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val tool = e.getToolType(0)
            val pen = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
            val now = System.currentTimeMillis()
            if (pen) lastPen = now
            // a finger writes only if no pen has been near lately (a resting palm isn't ink)
            else if (now - lastPen < 3000) return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    removeCallbacks(commit)
                    current = arrayListOf(point(e))
                }
                MotionEvent.ACTION_MOVE -> { current?.let { for (i in 0 until e.historySize) it.add(InkPoint(e.getHistoricalX(i), e.getHistoricalY(i), 0.5f, 0f, 0f, e.getHistoricalEventTime(i))); it.add(point(e)) }; invalidate() }
                MotionEvent.ACTION_UP -> {
                    current?.let { pts -> pending.add(InkStroke(pts, Ui.theme.ink, Ui.dp(context, 2.4f))) }
                    current = null
                    postDelayed(commit, 900)   // a pause ends the word (a dot or cross still joins it)
                    invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { current = null; invalidate() }
            }
            return true
        }

        private fun point(e: MotionEvent) = InkPoint(e.x, e.y, e.pressure.coerceIn(0f, 1f), 0f, 0f, e.eventTime)
    }
}
