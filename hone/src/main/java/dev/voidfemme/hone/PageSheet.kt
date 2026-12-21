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
import dev.voidfemme.hone.core.Look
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
        // first time on paper: a US locale starts on Letter, everywhere else on the first size in the file
        val start = (if (Locale.getDefault().country == "US") sizes.firstOrNull { it.name == "Letter" } else null) ?: sizes.firstOrNull() ?: PageSizes.A4
        var setup = current ?: PageSetup.of(start, letterMm = letterMm)
        val root = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun label(s: String) = Ui.muted(c, s, 12f).apply { setPadding(Ui.dpi(c, 2f), Ui.dpi(c, 12f), 0, Ui.dpi(c, 2f)) }
        val summary = Ui.muted(c, "", 13f).apply { setPadding(Ui.dpi(c, 2f), Ui.dpi(c, 8f), 0, 0) }
        val preview = PagePreview(c)

        val modeRow = Ui.row(c)
        val paperPart = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val sizeRows = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val customRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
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
            read()
            modeRow.removeAllViews()
            modeRow.addView(Ui.button(c, "Flowing") { read(); onPaper = false; refresh() }.also { Ui.setActive(it, !onPaper) })
            modeRow.addView(Ui.button(c, "On paper") { read(); onPaper = true; refresh() }.also { Ui.setActive(it, onPaper) })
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
            // width and height are only there to type into when the size is Custom
            customRow.visibility = if (setup.size == CUSTOM) View.VISIBLE else View.GONE
            turnRow.removeAllViews()
            turnRow.addView(Ui.button(c, "Upright") { read(); setup = setup.copy(landscape = false); refresh() }.also { Ui.setActive(it, !setup.landscape) })
            turnRow.addView(Ui.button(c, "Sideways") { read(); setup = setup.copy(landscape = true); refresh() }.also { Ui.setActive(it, setup.landscape) })
            preview.show(setup)
            preview.visibility = if (onPaper) View.VISIBLE else View.GONE
            summary.text = if (!onPaper) "Flowing: writing wraps at the screen's width, like a web page, and there are no pages."
                else setup.describe() + String.format(Locale.ROOT, "\nAbout %.0f letters across and %.0f lines to a page.", setup.contentWidthXh, setup.contentHeightXh / 3.4)
        }
        // the paper drawn as you type, so a number that is wrong shows
        for (f in listOf(width, height, margin, letter)) f.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { read(); preview.show(setup) }
        })
        root.addView(Ui.label(c, "Do you want pages?", 15f))
        root.addView(modeRow)
        paperPart.addView(label("Paper size"))
        paperPart.addView(sizeRows)
        customRow.addView(width); customRow.addView(Ui.label(c, " × ", 14f)); customRow.addView(height); customRow.addView(Ui.label(c, " mm  (width × height)", 13f))
        paperPart.addView(customRow)
        paperPart.addView(label("Which way up"))
        paperPart.addView(turnRow)
        paperPart.addView(label("Margin around the writing"))
        paperPart.addView(Ui.row(c, margin, Ui.label(c, " mm", 14f)).apply { gravity = Gravity.CENTER_VERTICAL })
        paperPart.addView(label("Size of your writing on paper: height of a small letter (4 is usual handwriting)"))
        paperPart.addView(Ui.row(c, letter, Ui.label(c, " mm", 14f)).apply { gravity = Gravity.CENTER_VERTICAL })
        paperPart.addView(Ui.button(c, "Add your own sizes…") { onSizesFile() }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        root.addView(preview, LinearLayout.LayoutParams(-1, Ui.dpi(c, 150f)).apply { topMargin = Ui.dpi(c, 8f) })
        root.addView(paperPart)
        root.addView(summary)
        refresh()
        return Body(root) { read(); if (onPaper) setup else null }
    }

    /** The paper to scale, with its margin as a thin box inside: flat, no shadow. */
    class PagePreview(c: Context) : View(c) {
        private var setup: PageSetup? = null
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun show(s: PageSetup) { setup = s; invalidate() }
        override fun onDraw(canvas: android.graphics.Canvas) {
            val s = setup ?: return
            val pw = s.paperWidthMm.toFloat(); val ph = s.paperHeightMm.toFloat()
            val pad = Ui.dp(context, 8f)
            val k = minOf((width - 2 * pad) / pw, (height - 2 * pad) / ph)
            val w = pw * k; val h = ph * k
            val l = (width - w) / 2f; val t = (height - h) / 2f
            paint.style = Paint.Style.FILL; paint.color = Ui.theme.page
            canvas.drawRect(l, t, l + w, t + h, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = Ui.dp(context, 2f); paint.color = Ui.theme.ink
            canvas.drawRect(l, t, l + w, t + h, paint)
            val m = (s.marginMm.toFloat() * k).coerceAtMost(minOf(w, h) / 2.2f)
            paint.strokeWidth = Ui.dp(context, 1f); paint.color = Ui.theme.accent
            canvas.drawRect(l + m, t + m, l + w - m, t + h - m, paint)
        }
    }

    const val CUSTOM = "Custom"

    /**
     * [doc] (on paper) as a PDF at the paper's real size, one PDF page per page, to [out].
     * Your ink as written (like the SVG), in its own colours (black where it had the theme's).
     */
    // hidden layers aren't printed; pictures come from [images] (the app's picture folder)
    fun writePdf(doc: Doc, out: OutputStream, images: File? = null) = writeShownPdf(doc.withoutHidden(), out, images)

    /** Picture [name] from [dir], decoded at about [w] × [h] px (not much more: a PDF page is small). */
    private fun pictureFor(dir: File?, name: String?, w: Int, h: Int): android.graphics.Bitmap? {
        if (dir == null || name == null || w <= 0 || h <= 0) return null
        val f = File(dir, name)
        if (!f.isFile) return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
        return android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun writeShownPdf(doc: Doc, out: OutputStream, images: File?) {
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
        val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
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
            // typeface words are filled: their contours gathered into one path per colour run
            var fontRun: Path? = null
            val fontPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL_AND_STROKE; strokeJoin = Paint.Join.ROUND; strokeWidth = (X * 0.09 * 0.2).toFloat() }
            var fontColor = 0
            fun flushFont() { fontRun?.let { fontPaint.color = fontColor; cv.drawPath(it, fontPaint) }; fontRun = null }
            for (s in drawn) {
                if (s.points.isEmpty()) continue
                if (FontInk.isFont(s) && s.tags[Tags.KIND] != Tags.PICTURE) {
                    val col = s.tags[Tags.INK]?.toIntOrNull()?.let { it or 0xff000000.toInt() } ?: 0xff1a1a1a.toInt()
                    if (fontRun != null && col != fontColor) flushFont()
                    if (fontRun == null) { fontRun = Path().apply { fillType = Path.FillType.EVEN_ODD }; fontColor = col }
                    FontInk.addTo(fontRun!!, s)
                    continue
                }
                flushFont()
                var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE
                for (p in s.points) { if (p.y < a) a = p.y; if (p.y > b) b = p.y }
                if (b < top - X || a > bottom + X) continue
                // a picture: the picture itself in its frame (as on screen and in the SVG), not its frame's outline
                if (s.tags[Tags.KIND] == Tags.PICTURE) {
                    var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE
                    for (p in s.points) { if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x }
                    // the frame may be turned: the picture drawn upright into it, then turned about its middle (as on screen)
                    val pf = dev.voidfemme.hone.core.FigureRotate.pictureFrame(s)
                    val dst = if (pf != null) android.graphics.RectF(pf.cx - pf.w / 2, pf.cy - pf.h / 2, pf.cx + pf.w / 2, pf.cy + pf.h / 2)
                        else android.graphics.RectF(x0, a, x1, b)
                    // about 200 dpi: points are 1/72 inch
                    pictureFor(images, s.tags[Tags.IMAGE], (dst.width() * 2.8f).toInt(), (dst.height() * 2.8f).toInt())?.let { bmp ->
                        cv.save()
                        if (pf != null && pf.angle != 0f) cv.rotate(Math.toDegrees(pf.angle.toDouble()).toFloat(), dst.centerX(), dst.centerY())
                        cv.drawBitmap(bmp, null, dst, picturePaint)
                        cv.restore()
                        bmp.recycle()
                    }
                    continue
                }
                val kind = s.tags[Tags.DECO]
                // colours as stored may have no alpha (as on screen: always opaque)
                val ink = s.tags[Tags.INK]?.toIntOrNull()
                if (kind == Deco.HIGHLIGHT || kind == Deco.BAND) {
                    val p0 = s.points.first(); val p1 = s.points.last()
                    fill.color = if (kind == Deco.BAND) 0x12000000 else (ink ?: 0x66ffd54f)
                    cv.drawRect(minOf(p0.x, p1.x), minOf(p0.y, p1.y) - s.width / 2, maxOf(p0.x, p1.x), maxOf(p0.y, p1.y) + s.width / 2, fill)
                    continue
                }
                pen.color = ink?.let { it or 0xff000000.toInt() } ?: 0xff1a1a1a.toInt()
                if (s.tags[Deco.MUTED] == "1") pen.alpha = 0x59
                // writing as heavy for its size as in the SVG export: a stroke's own width is in the
                // pixels it was written in, far too heavy at a letter of a few points
                pen.strokeWidth = if (s.isDecor()) s.width else (X * 0.09 * (if (s.tags[Deco.BOLD] == "1") Look.BOLD_WIDTH else 1.0)).toFloat()
                val path = Path()
                path.moveTo(s.points[0].x, s.points[0].y)
                for (i in 1 until s.points.size) path.lineTo(s.points[i].x, s.points[i].y)
                if (s.points.size == 1) path.lineTo(s.points[0].x + 0.1f, s.points[0].y)
                cv.drawPath(path, pen)
            }
            flushFont()
            pdf.finishPage(page)
        }
        pdf.writeTo(out)
        pdf.close()
    }
}
