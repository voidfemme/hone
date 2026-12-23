package dev.voidfemme.hone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import dev.voidfemme.hone.core.Paper

/**
 * The page under the ink: the page colour, with a paper texture over it that
 * lightens and darkens whatever that colour is, so it reads as paper on cream,
 * grey or a dark page alike.
 */
class PaperView(context: Context) : View(context) {

    private var color = Ui.theme.page
    private var strength = Ui.theme.paper
    private var grain = Ui.theme.grain
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Document scroll, px; the paper moves with the writing. */
    var scroll = 0f
        set(v) { if (field != v) { field = v; invalidate() } }

    var across = 0f
        set(v) { if (field != v) { field = v; invalidate() } }

    init {
        val tile = Paper.tile(TILE, grain = 1.0, fibers = 0.6)
        val bmp = Bitmap.createBitmap(tile, TILE, TILE, Bitmap.Config.ARGB_8888)
        paint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    fun applyTheme(t: Theme) {
        color = t.page
        strength = t.paper
        grain = t.grain
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(color)
        if (strength <= 0.0) return
        val k = (resources.displayMetrics.density * 0.5f * grain.toFloat())
        matrix.setScale(k, k)
        matrix.postTranslate(-across, -scroll)
        paint.shader?.setLocalMatrix(matrix)
        paint.alpha = (strength * 255).toInt().coerceIn(0, 255)
        canvas.drawPaint(paint)
    }

    companion object { const val TILE = 256 }
}
