package dev.voidfemme.ink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor

/**
 * The baseline: a normal hardware-accelerated View.
 *
 *  - requestUnbufferedDispatch() so pen samples arrive as soon as the digitizer
 *    reports them instead of being batched once per frame.
 *  - MotionEventPredictor draws a short segment to where the pen will probably be
 *    at the next frame, hiding most of the remaining lag.
 *  - Finished strokes are baked into a bitmap, so each frame only draws the live stroke,
 *    and of a long one only the last stretch ([SettledInk]).
 */
class PlainInkCanvas(context: Context) : View(context), InkCanvas {

    override val view: View get() = this
    override val backendName = "Plain (unbuffered input + prediction)"
    override var color = Color.BLACK
    override var strokeWidth = 4f * resources.displayMetrics.density
    override var drawWithFinger = true
    override var prediction = true
    override var listener: InkListener? = null

    private val committed = ArrayList<InkStroke>()
    override val strokes: List<InkStroke> get() = committed.toList()

    private val predictor = MotionEventPredictor.newInstance(this)
    private val recorder = StrokeRecorder()
    private val painter = StrokePainter()
    private val predicted = ArrayList<InkPoint>()
    /** The live stroke's beginning, once it is long. */
    private val settled = SettledInk(painter)

    private var bake: Bitmap? = null
    private var bakeCanvas: Canvas? = null

    override fun setStrokes(newStrokes: List<InkStroke>) {
        // the same ink with some more after it (the usual change): only what's new is painted,
        // so ink that is waiting isn't painted all over again for every stroke that joins it
        val had = committed.size
        val more = newStrokes.size >= had && committed.indices.all { sameLook(committed[it], newStrokes[it]) }
        committed.clear()
        committed.addAll(newStrokes)
        if (more && newStrokes.size == had) return
        if (more) bakeCanvas?.let { c -> for (k in had until newStrokes.size) painter.stroke(c, newStrokes[k]) } else rebake()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        bake?.recycle()
        bake = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bakeCanvas = Canvas(it) }
        rebake()
    }

    private fun rebake() {
        val c = bakeCanvas ?: return
        bake?.eraseColor(Color.TRANSPARENT)
        for (s in committed) painter.stroke(c, s)
    }

    override fun onDraw(canvas: Canvas) {
        bake?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        val live = recorder.current
        settled.draw(canvas, color)
        // from the last settled point on, so there is no gap
        painter.points(canvas, if (settled.count == 0) live else live.subList(settled.count - 1, live.size), color, strokeWidth)
        if (predicted.isNotEmpty() && live.isNotEmpty()) {
            var a = live.last()
            for (p in predicted) { painter.segment(canvas, a, p, color, strokeWidth); a = p }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!StrokeRecorder.accepts(e, drawWithFinger)) return false
                requestUnbufferedDispatch(e)
                predictor.record(e)
                settled.clear()
                recorder.begin(e)
                predicted.clear()
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!recorder.isActive) return false
                predictor.record(e)
                recorder.addAll(e)
                settled.settle(recorder.current, strokeWidth, width, height)
                predicted.clear()
                if (prediction) predictor.predict()?.let { p ->
                    val i = p.findPointerIndex(recorder.pointerId)
                    if (i >= 0) {
                        for (h in 0 until p.historySize) predicted.add(StrokeRecorder.historical(p, i, h))
                        predicted.add(StrokeRecorder.currentPoint(p, i))
                    }
                    p.recycle()
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                if (!recorder.isActive) return false
                predictor.record(e)
                recorder.addAll(e)
                val stroke = recorder.finish(color, strokeWidth)
                settled.clear()
                committed.add(stroke)
                bakeCanvas?.let { painter.stroke(it, stroke) }
                predicted.clear()
                invalidate()
                listener?.onStroke(stroke)
            }
            MotionEvent.ACTION_CANCEL -> {
                recorder.cancel()
                settled.clear()
                predicted.clear()
                invalidate()
            }
        }
        return true
    }

    override fun release() {
        settled.release()
        bake?.recycle()
        bake = null
        bakeCanvas = null
    }
}
