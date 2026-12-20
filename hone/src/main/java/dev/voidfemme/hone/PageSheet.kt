package dev.voidfemme.hone

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import dev.voidfemme.hone.core.inDrawOrder
import dev.voidfemme.hone.core.withoutHidden
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.Deco
import dev.voidfemme.hone.core.FlowSettings
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocBox
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocTable
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.PageFlow
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.PageSize
import dev.voidfemme.hone.core.PageSizes
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.isDecor
import dev.voidfemme.ink.InkStroke
import java.io.File
import java.io.OutputStream
import java.util.Locale

/**
 * Page layout's settings and output, kept apart from the document screen so a later design
 * can replace them: the paper sizes file, the page sheet (flowing or on paper, which paper,
 * which way round, margins, letter size), and PDF export at the paper's real size.
 */
object PageSheet {
    /** pages.conf: your paper sizes, beside theme.conf. Written with the built-in sizes the first time it's read. */
    fun sizesFile(filesDir: File) = File(filesDir, "pages.conf")

    fun loadSizes(filesDir: File): List<PageSize> {
        val f = sizesFile(filesDir)
        if (!f.isFile) runCatching { f.writeText(PageSizes.defaultFile()) }
        return PageSizes.all(runCatching { f.readText() }.getOrNull())
    }

    /**
     * The page sheet's body. [current] is the document's paper (null: it flows); [letterMm]
     * the letter size to start from when it first goes onto paper (so your writing keeps its
     * size on screen). [result] gives what's chosen: null for flowing.
     */
    class Body(val view: View, val result: () -> PageSetup?)

    fun body(c: Context, current: PageSetup?, sizes: List<PageSize>, letterMm: Double, onSizesFile: () -> Unit): Body {
        var onPaper = current != null
        var setup = current ?: PageSetup.of(sizes.firstOrNull() ?: PageSizes.A4, letterMm = letterMm)
        val root = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun label(s: String) = Ui.muted(c, s, 12f).apply { setPadding(Ui.dpi(c, 2f), Ui.dpi(c, 10f), 0, Ui.dpi(c, 2f)) }
        val summary = Ui.muted(c, "", 13f).apply { setPadding(Ui.dpi(c, 2f), Ui.dpi(c, 10f), 0, 0) }

        val modeRow = Ui.row(c)
        val paperPart = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val sizeRows = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val turnRow = Ui.row(c)
        val width = Ui.field(c, PageSizes.num(setup.widthMm)).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL; minEms = 4 }
        val height = Ui.field(c, PageSizes.num(setup.heightMm)).apply { inputType = width.inputType; minEms = 4 }
        val margin = Ui.field(c, PageSizes.num(setup.marginMm)).apply { inputType = width.inputType; minEms = 3 }
        val letter = Ui.field(c, String.format(Locale.ROOT, "%.1f", setup.letterMm)).apply { inputType = width.inputType; minEms = 3 }

        fun num(f: android.widget.EditText, fallback: Double) = f.text.toString().replace(',', '.').toDoubleOrNull() ?: fallback
        /** What the fields say, read into [setup]. */
        fun read() {
            val custom = setup.size == CUSTOM
            setup = setup.copy(
                widthMm = if (custom) num(width, setup.widthMm).coerceIn(20.0, 2000.0) else setup.widthMm,
                heightMm = if (custom) num(height, setup.heightMm).coerceIn(20.0, 2000.0) else setup.heightMm,
                marginMm = num(margin, setup.marginMm).coerceIn(0.0, 100.0),
                letterMm = num(letter, setup.letterMm).coerceIn(1.0, 20.0),
            )
        }
        lateinit var refresh: () -> Unit
        refresh = {
            modeRow.removeAllViews()
            modeRow.addView(Ui.button(c, "Flowing") { read(); onPaper = false; refresh() }.also { Ui.setActive(it, !onPaper) })
            modeRow.addView(Ui.button(c, "On pages") { read(); onPaper = true; refresh() }.also { Ui.setActive(it, onPaper) })
            paperPart.visibility = if (onPaper) View.VISIBLE else View.GONE
            sizeRows.removeAllViews()
            // the sizes as keys, four to a row
            (sizes.map { it.name } + CUSTOM).chunked(4).forEach { names ->
                val row = Ui.row(c)
                for (n in names) row.addView(Ui.button(c, n) {
                    read()
                    val s = sizes.firstOrNull { it.name == n }
                    setup = if (s != null) setup.copy(size = s.name, widthMm = s.widthMm, heightMm = s.heightMm) else setup.copy(size = CUSTOM)
                    width.setText(PageSizes.num(setup.widthMm)); height.setText(PageSizes.num(setup.heightMm))
                    refresh()
                }.also { Ui.setActive(it, setup.size == n) })
                sizeRows.addView(row)
            }
            val custom = setup.size == CUSTOM
            width.isEnabled = custom; height.isEnabled = custom
            turnRow.removeAllViews()
            turnRow.addView(Ui.button(c, "Portrait") { read(); setup = setup.copy(landscape = false); refresh() }.also { Ui.setActive(it, !setup.landscape) })
            turnRow.addView(Ui.button(c, "Landscape") { read(); setup = setup.copy(landscape = true); refresh() }.also { Ui.setActive(it, setup.landscape) })
            read()
            summary.text = if (!onPaper) "Writing wraps at the screen's width, like a web page."
                else setup.describe() + String.format(Locale.ROOT, " · about %.0f letters across, %.0f lines a page", setup.contentWidthXh, setup.contentHeightXh / 3.4)
        }
        root.addView(modeRow)
        paperPart.addView(label("Paper"))
        paperPart.addView(sizeRows)
        paperPart.addView(Ui.row(c, width, Ui.label(c, " × ", 14f), height, Ui.label(c, " mm", 14f)).apply { gravity = Gravity.CENTER_VERTICAL })
        paperPart.addView(turnRow)
        paperPart.addView(label("Margins (mm) · letter height on paper (mm)"))
        paperPart.addView(Ui.row(c, margin, Ui.label(c, "  ·  ", 14f), letter))
        paperPart.addView(Ui.button(c, "Paper sizes file…") { onSizesFile() }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        root.addView(paperPart)
        root.addView(summary)
        refresh()
        return Body(root) { read(); if (onPaper) setup else null }
    }

    const val CUSTOM = "Custom"

    /**
     * [doc] (on paper) as a PDF at the paper's real size, one PDF page per page, to [out].
     * Your ink as written (like the SVG), in its own colours (black where it had the theme's).
     */
    // hidden layers aren't printed
    fun writePdf(doc: Doc, out: OutputStream) = writeShownPdf(doc.withoutHidden(), out)

    private fun writeShownPdf(doc: Doc, out: OutputStream) {
        val setup = doc.meta.page ?: return
        val shown = HashMap<Long, InkStroke>()
        for (item in doc.items) when (item) {
            is DocWord -> item.group.strokes.forEach { shown[it.id] = it }
            is DocFigure -> item.strokes.forEach { shown[it.id] = it }
            is DocTable -> item.lines.forEach { shown[it.id] = it }
            is DocBox -> Unit
        }
        // one letter in points (1/72 inch): the PDF's own unit, so its pages come out at the paper's size
        val X = setup.letterMm * 72.0 / 25.4
        val usual = doc.words.map { it.metrics.xHeight }.sorted().let { if (it.isEmpty()) X else it[it.size / 2] }
        val r = PageFlow.place(doc, shown, doc.rawFrames(), FlowSettings(width = 0.0, xHeight = X), 0.0, 0.0, usual, 1.2)
        val w = (setup.paperWidthMm * 72.0 / 25.4).toInt()
        val h = (setup.paperHeightMm * 72.0 / 25.4).toInt()
        val pdf = PdfDocument()
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        // the last page is the empty one kept for writing on: left out
        val pages = (r.sheets.size - 1).coerceAtLeast(1)
        // back to front, layer by layer
        val drawn = doc.inDrawOrder(r.flow.strokes)
        for (n in 0 until pages) {
            val top = r.breaks.pageTop(n).toFloat()
            val bottom = top + r.breaks.height.toFloat()
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, n + 1).create())
            val cv = page.canvas
            cv.translate(0f, -top)
            for (s in drawn) {
                if (s.points.isEmpty()) continue
                var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE
                for (p in s.points) { if (p.y < a) a = p.y; if (p.y > b) b = p.y }
                if (b < top - X || a > bottom + X) continue
                val kind = s.tags[Tags.DECO]
                val ink = s.tags[Tags.INK]?.toIntOrNull()
                if (kind == Deco.HIGHLIGHT || kind == Deco.BAND) {
                    val p0 = s.points.first(); val p1 = s.points.last()
                    fill.color = if (kind == Deco.BAND) 0x12000000 else (ink ?: 0x66ffd54f)
                    cv.drawRect(minOf(p0.x, p1.x), minOf(p0.y, p1.y) - s.width / 2, maxOf(p0.x, p1.x), maxOf(p0.y, p1.y) + s.width / 2, fill)
                    continue
                }
                pen.color = ink ?: 0xff1a1a1a.toInt()
                if (s.tags[Deco.MUTED] == "1") pen.alpha = 0x59
                pen.strokeWidth = if (s.isDecor()) s.width else maxOf(0.3f, s.width)
                val path = Path()
                path.moveTo(s.points[0].x, s.points[0].y)
                for (i in 1 until s.points.size) path.lineTo(s.points[i].x, s.points[i].y)
                if (s.points.size == 1) path.lineTo(s.points[0].x + 0.1f, s.points[0].y)
                cv.drawPath(path, pen)
            }
            pdf.finishPage(page)
        }
        pdf.writeTo(out)
        pdf.close()
    }
}
