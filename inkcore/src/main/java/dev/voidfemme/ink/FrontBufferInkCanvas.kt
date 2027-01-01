package dev.voidfemme.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.view.MotionEvent
import android.view.View
import androidx.annotation.WorkerThread
import androidx.graphics.lowlatency.LowLatencyCanvasView
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Front-buffered rendering through androidx.graphics' LowLatencyCanvasView.
 *
 * New segments are drawn into a single buffer that the display is already
 * showing, so they appear without waiting for the next frame. When the pen
 * lifts, commit() hands the buffer back to normal View drawing.
 *
 * The buffer keeps what was drawn into it, so each render only adds the new
 * segments. That's also why there's no motion prediction here: a predicted
 * segment can't be erased again from a persistent buffer.
 *
 * If your device's display hardware can't show front-buffered layers, ink
 * here will only appear when you lift the pen. That's the thing this backend tests.
 */
class FrontBufferInkCanvas(context: Context) : InkCanvas {

    private val lowLatency = LowLatencyCanvasView(context)
    override val view: View get() = lowLatency
    override val backendName = "Front buffer (LowLatencyCanvasView)"

    @Volatile override var color = Color.BLACK
    @Volatile override var strokeWidth = 4f * context.resources.displayMetrics.density
    override var drawWithFinger = true
    override var prediction = false   // see class comment
    override var listener: InkListener? = null

    /** Segment queued on the UI thread, drawn on the render thread. */
    private class Segment(val a: InkPoint, val b: InkPoint, val color: Int, val width: Float)

    private val pending = ConcurrentLinkedQueue<Segment>()
    private val committed = CopyOnWriteArrayList<InkStroke>()
    private val live = CopyOnWriteArrayList<InkPoint>()
    @Volatile private var fullRedraw = false

    override val strokes: List<InkStroke> get() = committed.toList()

    private val recorder = StrokeRecorder()

    init {
        lowLatency.setRenderCallback(object : LowLatencyCanvasView.Callback {
            // Each callback runs on its own render thread, so each gets its own painter.
            private val painter = StrokePainter()
            private val whole = StrokePainter()

            @WorkerThread
            override fun onRedrawRequested(canvas: Canvas, width: Int, height: Int) {
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                for (s in committed) whole.stroke(canvas, s)
                // a copy: this is the render thread, and the pen's thread empties [live] when it lifts
                whole.points(canvas, java.util.ArrayList(live), color, strokeWidth)
            }

            @WorkerThread
            override fun onDrawFrontBufferedLayer(canvas: Canvas, width: Int, height: Int) {
                if (fullRedraw) {
                    fullRedraw = false
                    pending.clear()
                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    for (s in committed) painter.stroke(canvas, s)
                    return
                }
                while (true) {
                    val seg = pending.poll() ?: break
                    painter.segment(canvas, seg.a, seg.b, seg.color, seg.width)
                }
            }
        })

        lowLatency.setOnTouchListener { _, e -> onTouch(e) }
    }

    private fun queue(from: Int) {
        val pts = recorder.current
        val c = color
        val w = strokeWidth
        for (i in from until pts.size) {
            val a = if (i == 0) pts[0] else pts[i - 1]
            pending.add(Segment(a, pts[i], c, w))
            live.add(pts[i])
        }
        lowLatency.renderFrontBufferedLayer()
    }

    private fun onTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!StrokeRecorder.accepts(e, drawWithFinger)) return false
                lowLatency.requestUnbufferedDispatch(e)
                live.clear()
                recorder.begin(e)
                queue(0)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!recorder.isActive) return false
                queue(recorder.addAll(e))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!recorder.isActive) return false
                queue(recorder.addAll(e))
                val stroke = recorder.finish(color, strokeWidth)
                committed.add(stroke)
                live.clear()
                // Hand the buffer back to normal drawing. (A cancelled stroke is kept
                // rather than erased: the front buffer can't un-draw it cheaply.)
                lowLatency.commit()
                if (e.actionMasked == MotionEvent.ACTION_UP) listener?.onStroke(stroke)
            }
        }
        return true
    }

    override fun setStrokes(newStrokes: List<InkStroke>) {
        // the ink that is on it already (the app hands back each stroke once it is drawn): nothing to paint
        val same = newStrokes.size == committed.size && committed.indices.all { sameLook(committed[it], newStrokes[it]) }
        committed.clear()
        committed.addAll(newStrokes)
        if (same) return
        live.clear()
        // Repaint the whole buffer through the front-buffer path, then commit it.
        fullRedraw = true
        lowLatency.renderFrontBufferedLayer()
        lowLatency.commit()
    }
}
