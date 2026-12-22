package dev.voidfemme.hone

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.widget.EditText

/**
 * Where the apparatus can't be a field's cursor (a system dialog is its own window, out of its
 * reach), Android's own caret and teardrop handles are redrawn in its shapes: a plumb line
 * (triangle, hairline, red circle), and whole red circles for handles. Where the apparatus can, it hides these.
 */
object SystemCursor {
    fun dress(f: EditText) {
        val d = f.resources.displayMetrics.density
        f.textCursorDrawable = Caret(d)
        // a handle's point in the text is at 3/4 of its width (start), 1/4 (end), 1/2 (caret)
        f.setTextSelectHandleLeft(Dot(d, 0.75f))
        f.setTextSelectHandleRight(Dot(d, 0.25f))
        f.setTextSelectHandle(Dot(d, 0.5f))
    }

    private abstract class Flat : Drawable() {
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private class Dot(val d: Float, val at: Float) : Flat() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun getIntrinsicWidth() = (36 * d).toInt()
        override fun getIntrinsicHeight() = (28 * d).toInt()
        override fun draw(canvas: Canvas) {
            paint.color = Ui.theme.signal
            canvas.drawCircle(bounds.left + bounds.width() * at, bounds.top + 9 * d, 8 * d, paint)
        }
    }

    private class Caret(val d: Float) : Flat() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        override fun getIntrinsicWidth() = (6 * d).toInt()
        override fun draw(canvas: Canvas) {
            val x = bounds.exactCenterX()
            val top = bounds.top.toFloat(); val h = bounds.height().toFloat()
            paint.color = Ui.theme.text or (0xff shl 24)
            canvas.drawRect(x - 0.6f * d, top + 6 * d, x + 0.6f * d, top + h - 6 * d, paint)
            path.reset()
            path.moveTo(x - 3 * d, top)
            path.lineTo(x + 3 * d, top)
            path.lineTo(x, top + 5 * d)
            path.close()
            canvas.drawPath(path, paint)
            paint.color = Ui.theme.signal
            canvas.drawCircle(x, top + h - 2.6f * d, 2.6f * d, paint)
        }
    }
}
