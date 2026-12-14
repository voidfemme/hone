package dev.voidfemme.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.brush.StockBrushes
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import androidx.input.motionprediction.MotionEventPredictor

/**
 * Jetpack Ink: InProgressStrokesView draws the live stroke (front-buffered
 * internally) with the stock pressure-pen brush. When a stroke finishes, Ink
 * hands over a Stroke object, which a plain View underneath draws from then on.
 *
 * Strokes passed to setStrokes() have no Ink Stroke behind them, so they're
 * drawn by the library's own StrokePainter and look slightly different.
 */
class JetpackInkCanvas(context: Context) : FrameLayout(context), InkCanvas {

    override val view: View get() = this
    override val backendName = "Jetpack Ink (InProgressStrokesView)"
    override var color = Color.BLACK
    override var strokeWidth = 4f * resources.displayMetrics.density
    override var drawWithFinger = true
    override var prediction = true
    override var listener: InkListener? = null

    private val committed = ArrayList<InkStroke>()
    override val strokes: List<InkStroke> get() = committed.toList()

    /** Our stroke id -> Ink's own Stroke, for strokes drawn on this canvas. */
    private val inkStrokes = HashMap<Long, Stroke>()
    /** Ink's in-progress id -> our stroke id, until Ink reports the stroke finished. */
    private val pendingIds = HashMap<InProgressStrokeId, Long>()

    private val renderer = CanvasStrokeRenderer.create()
    private val painter = StrokePainter()
    private val identity = Matrix()

    private val finishedView = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            for (s in committed) {
                val ink = inkStrokes[s.id]
                if (ink != null) renderer.draw(canvas, ink, identity) else painter.stroke(canvas, s)
            }
        }
    }
    private val inProgress = InProgressStrokesView(context)

    private val predictor = MotionEventPredictor.newInstance(this)
    private val recorder = StrokeRecorder()
    private var strokeId: InProgressStrokeId? = null

    init {
        addView(finishedView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(inProgress, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        inProgress.addFinishedStrokesListener(object : InProgressStrokesFinishedListener {
            override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
                for ((id, stroke) in strokes) {
                    pendingIds.remove(id)?.let { ours -> inkStrokes[ours] = stroke }
                }
                finishedView.invalidate()
                inProgress.removeFinishedStrokes(strokes.keys)
            }
        })
    }

    private fun brush() = Brush.createWithColorIntArgb(
        family = StockBrushes.pressurePen(),
        colorIntArgb = color,
        size = strokeWidth,
        epsilon = 0.1f,
    )

    // Take every touch ourselves; the children only draw.
    override fun onInterceptTouchEvent(ev: MotionEvent) = true

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!StrokeRecorder.accepts(e, drawWithFinger)) return false
                requestUnbufferedDispatch(e)
                predictor.record(e)
                recorder.begin(e)
                strokeId = inProgress.startStroke(e, recorder.pointerId, brush())
            }
            MotionEvent.ACTION_MOVE -> {
                val id = strokeId ?: return false
                predictor.record(e)
                recorder.addAll(e)
                val predicted = if (prediction) predictor.predict() else null
                try {
                    inProgress.addToStroke(e, recorder.pointerId, id, predicted)
                } finally {
                    predicted?.recycle()
                }
            }
            MotionEvent.ACTION_UP -> {
                val id = strokeId ?: return false
                predictor.record(e)
                recorder.addAll(e)
                val pointer = recorder.pointerId
                val stroke = recorder.finish(color, strokeWidth)
                pendingIds[id] = stroke.id
                committed.add(stroke)
                inProgress.finishStroke(e, pointer, id)
                strokeId = null
                listener?.onStroke(stroke)
            }
            MotionEvent.ACTION_CANCEL -> {
                strokeId?.let { inProgress.cancelStroke(it, e) }
                strokeId = null
                recorder.cancel()
            }
        }
        return true
    }

    override fun setStrokes(newStrokes: List<InkStroke>) {
        // Keep Ink's own rendering only for strokes that come back unchanged.
        // A replaced stroke (same id, new points) is drawn by StrokePainter instead.
        val oldById = committed.associateBy { it.id }
        val newById = newStrokes.associateBy { it.id }
        inkStrokes.keys.retainAll { id -> newById[id]?.points === oldById[id]?.points && newById[id] != null }
        committed.clear()
        committed.addAll(newStrokes)
        finishedView.invalidate()
    }
}
