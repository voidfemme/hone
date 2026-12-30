package dev.voidfemme.hone

import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import dev.voidfemme.hone.core.inDrawOrder
import dev.voidfemme.hone.core.withoutHidden
import dev.voidfemme.hone.core.Deco
import dev.voidfemme.hone.core.FlowSettings
import dev.voidfemme.hone.core.Live
import dev.voidfemme.hone.core.Look
import dev.voidfemme.hone.core.Pose
import dev.voidfemme.hone.core.posed
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.fitted
import dev.voidfemme.hone.core.DocBox
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocTable
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.PageFlow
import dev.voidfemme.hone.core.PageSize
import dev.voidfemme.hone.core.PageSizes
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.isDecor
import dev.voidfemme.ink.InkStroke
import java.io.File
import java.io.OutputStream

/** Your own paper sizes, and a document on paper as a PDF at the paper's real size. */
object PaperFiles {
    private fun sizesFile(filesDir: File) = File(filesDir, "paper-sizes.txt")

    /** Every paper size: the built-in ones, and yours. */
    fun loadSizes(filesDir: File): List<PageSize> = PageSizes.all(runCatching { sizesFile(filesDir).readText() }.getOrNull())

    /** Keeps a size of your own, upright, in mm. One of the same name is replaced. */
    fun addSize(filesDir: File, name: String, widthMm: Double, heightMm: Double) {
        val f = sizesFile(filesDir)
        if (!f.isFile) f.writeText(PageSizes.defaultFile())
        f.appendText("${name.filter { it != '=' && it != '#' && it != '\n' }.trim()} = ${PageSizes.num(widthMm)} x ${PageSizes.num(heightMm)} mm\n")
    }

    /**
     * [doc] (on paper) as a PDF at the paper's real size, one PDF page per page, to [out].
     * Your ink as written (like the SVG), in its own colours (black where it had the theme's).
     */
    // hidden layers aren't printed; pictures come from [images] (the app's picture folder)
    fun writePdf(doc: Doc, out: OutputStream, images: File? = null, /** How each live drawing looks at the moment of the copy. */ pose: (DocFigure, Live) -> Pose = { _, _ -> Pose() }) = writeShownPdf(doc.withoutHidden(), out, images, pose)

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

    private fun writeShownPdf(doc: Doc, out: OutputStream, images: File?, pose: (DocFigure, Live) -> Pose) {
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
        val r = PageFlow.place(doc.fitted(X), shown, doc.rawFrames(), FlowSettings(width = 0.0, xHeight = X), 0.0, 0.0, usual, 1.2)
        val w = (setup.paperWidthMm * 72.0 / 25.4).toInt()
        val h = (setup.paperHeightMm * 72.0 / 25.4).toInt()
        val pdf = PdfDocument()
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
        // the last page is the empty one kept for writing on: left out
        val pages = (r.sheets.size - 1).coerceAtLeast(1)
        // back to front, layer by layer
        val drawn = doc.posed(doc.inDrawOrder(r.flow.strokes), pose)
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
                if (s.filled) {
                    fill.color = s.tags[Tags.INK]?.toIntOrNull()?.let { it or 0xff000000.toInt() } ?: 0xff1a1a1a.toInt()
                    cv.drawPath(FillInk.path(s), fill)
                    continue
                }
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
