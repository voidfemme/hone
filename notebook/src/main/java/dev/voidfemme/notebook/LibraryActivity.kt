package dev.voidfemme.notebook

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import dev.voidfemme.hand.LetterSample
import dev.voidfemme.hand.Template
import dev.voidfemme.hand.Vec
import kotlin.math.hypot

/**
 * Your letters: every averaged variant in a grid. Tap one to see the samples behind
 * it, drawn over each other with the average in bold; long-press a sample to delete
 * it. Bad samples (cut in the wrong place, or from a flubbed word) skew the average
 * and can throw off how other words get split, so this is where to weed them out.
 */
class LibraryActivity : ComponentActivity() {

    private lateinit var engine: Engine
    private lateinit var header: TextView
    private lateinit var grid: GlyphGrid
    private lateinit var busy: Busy
    private var showing: String? = null   // null = the overview; else one character's samples
    private var samples: List<LetterSample> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Perf.firstFrame(this, "letters")
        engine = Engine.get(this)
        Ui.theme = Prefs(this).theme
        header = Ui.label(this, "", 18f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 16f), Ui.dpi(context, 8f), 0, Ui.dpi(context, 4f)) }
        grid = GlyphGrid(this)
        val bar = Ui.bar(this).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 2f))
            addView(Ui.button(context, "‹ Back") { finish() })
            addView(Ui.divider(context))
            addView(Ui.button(context, "All letters") { showOverview() })
            addView(Ui.button(context, "Delete all of this letter…") { deleteAllShown() })
        }
        val cover = BusyOverlay(this)
        busy = Busy(cover, bar)
        val root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(HorizontalScrollView(context).apply { addView(bar) })
            addView(header)
            addView(FrameLayout(context).apply {
                addView(PaperView(context), FrameLayout.LayoutParams(-1, -1))
                addView(ScrollView(context).apply {
                    addView(grid)
                }, FrameLayout.LayoutParams(-1, -1))
                addView(cover, FrameLayout.LayoutParams(-1, -1))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
        showOverview()
    }

    private fun showOverview() {
        showing = null
        busy.run(engine, "Loading your letters…", { engine.templates() }, name = "engine.letters") { res ->
            val ts = res.getOrNull().orEmpty()
            header.text = if (ts.isEmpty()) "No letters yet. The Samples screen is the quickest way to start."
            else "Your averages (${ts.size} variants). Tap one to see its samples."
            grid.cells = ts.map { t -> GlyphGrid.Cell("${t.char} ×${t.count}", listOf(t.points) + t.marks, emptyList()) }
            grid.onTap = { i -> ts.getOrNull(i)?.let { showLetter(it.char) } }
            grid.onLongPress = null
        }
    }

    private fun showLetter(char: String) {
        showing = char
        busy.run(engine, "Loading “$char”…", { engine.samplesOf(char) to engine.templates().filter { it.char == char } }, name = "engine.letter") { res ->
            val (ss, ts) = res.getOrNull() ?: return@run
            samples = ss
            header.text = "“$char”: ${ss.size} sample(s), ${ts.size} variant(s). First: all samples over the average. " +
                "Long-press a sample to delete it."
            val overlay = GlyphGrid.Cell("all", ts.flatMap { listOf(it.points) + it.marks }, ss.flatMap { listOf(it.points) + it.marks })
            grid.cells = listOf(overlay) + ss.map { s ->
                GlyphGrid.Cell(if (s.confirmed) "${s.source} ✓" else s.source, listOf(s.points) + s.marks, emptyList())
            }
            grid.onTap = null
            grid.onLongPress = { i -> if (i > 0) samples.getOrNull(i - 1)?.let { confirmDelete(it) } }
        }
    }

    private fun confirmDelete(s: LetterSample) {
        Ui.dialog(this)
            .setMessage("Delete this sample of “${s.char}”? The average is rebuilt without it.")
            .setPositiveButton("Delete") { _, _ ->
                busy.run(engine, "Deleting…", { engine.removeSample(s) }) { showLetter(s.char) }
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun deleteAllShown() {
        val c = showing ?: return
        Ui.dialog(this)
            .setMessage("Delete every sample of “$c”?")
            .setPositiveButton("Delete") { _, _ -> busy.run(engine, "Deleting…", { engine.removeLetter(c) }) { showOverview() } }
            .setNegativeButton("Keep", null)
            .show()
    }

    /**
     * A grid of letter drawings in normalized space (x-heights, baseline at 0).
     * Each cell shows a faint baseline and x-height line, bold paths, and optional
     * grey "ghost" paths underneath.
     */
    class GlyphGrid(context: Context) : View(context) {
        class Cell(val label: String, val paths: List<List<Vec>>, val ghosts: List<List<Vec>>)

        var cells: List<Cell> = emptyList()
            set(v) { field = v; requestLayout(); invalidate() }
        var onTap: ((Int) -> Unit)? = null
        var onLongPress: ((Int) -> Unit)? = null

        private val d = resources.displayMetrics.density
        private val cell = 130 * d
        private val guide = Paint().apply { color = dev.voidfemme.hand.HexColor.withAlpha(Ui.theme.labels, 0x50); strokeWidth = 1 * d }
        private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = Ui.theme.ink
        }
        private val ghost = Paint(bold).apply { strokeWidth = 1.5f * d; color = dev.voidfemme.hand.HexColor.withAlpha(Ui.theme.ink, 0x5a) }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * d; color = Ui.theme.labels; typeface = Ui.serif }

        private fun columns() = maxOf(1, (width / cell).toInt())

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = View.MeasureSpec.getSize(widthMeasureSpec)
            val cols = maxOf(1, (w / cell).toInt())
            val rows = (cells.size + cols - 1) / cols
            setMeasuredDimension(w, maxOf(1, (rows * cell).toInt()))
        }

        override fun onDraw(c: Canvas) {
            val cols = columns()
            // one scale for every cell, so letters stay comparable, chosen so the tallest
            // ascender, the deepest descender and the widest letter all fit
            val all = cells.flatMap { it.paths + it.ghosts }.flatten()
            val up = maxOf(1.6, all.maxOfOrNull { -it.y } ?: 1.6)
            val down = maxOf(0.6, all.maxOfOrNull { it.y } ?: 0.6)
            val wide = maxOf(1.2, all.maxOfOrNull { it.x } ?: 1.2)
            val pad = 10 * d
            val labelRoom = 20 * d
            val scale = minOf((cell - 2 * pad - labelRoom) / (up + down), (cell - 2 * pad) / wide).toFloat()
            cells.forEachIndexed { i, cl ->
                val left = (i % cols) * cell
                val top = (i / cols) * cell
                val save = c.save()
                c.clipRect(left, top, left + cell, top + cell)
                val ox = left + pad
                val base = top + pad + (up * scale).toFloat()
                c.drawLine(left + 6 * d, base, left + cell - 6 * d, base, guide)
                c.drawLine(left + 6 * d, base - scale, left + cell - 6 * d, base - scale, guide)
                for (p in cl.ghosts) c.drawPath(path(p, ox, base, scale), ghost)
                for (p in cl.paths) c.drawPath(path(p, ox, base, scale), bold)
                c.drawText(cl.label, left + 8 * d, top + cell - 7 * d, text)
                c.restoreToCount(save)
            }
        }

        private fun path(pts: List<Vec>, ox: Float, base: Float, scale: Float) = Path().apply {
            pts.forEachIndexed { k, v ->
                val x = ox + v.x.toFloat() * scale
                val y = base + v.y.toFloat() * scale
                if (k == 0) moveTo(x, y) else lineTo(x, y)
            }
        }

        private var downX = 0f
        private var downY = 0f
        private var downAt = 0L

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downAt = e.eventTime }
                MotionEvent.ACTION_UP -> {
                    if (hypot(e.x - downX, e.y - downY) > ViewConfiguration.get(context).scaledTouchSlop) return true
                    val i = (downY / cell).toInt() * columns() + (downX / cell).toInt()
                    if (i !in cells.indices) return true
                    if (e.eventTime - downAt >= ViewConfiguration.getLongPressTimeout()) onLongPress?.invoke(i) else onTap?.invoke(i)
                }
            }
            return true
        }
    }
}
