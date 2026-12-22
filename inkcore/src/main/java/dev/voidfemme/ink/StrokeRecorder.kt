package dev.voidfemme.ink

import android.view.MotionEvent

/**
 * Collects every sample of one pointer, including the "historical" samples
 * Android packs into each MOVE event, so no digitizer point is lost.
 */
internal class StrokeRecorder {
    private val points = ArrayList<InkPoint>()

    var pointerId = -1
        private set
    val isActive get() = pointerId != -1
    val current: List<InkPoint> get() = points

    fun begin(e: MotionEvent) {
        pointerId = e.getPointerId(e.actionIndex)
        points.clear()
        addAll(e)
    }

    /** Appends all new samples for our pointer; returns the index of the first new one. */
    fun addAll(e: MotionEvent): Int {
        val start = points.size
        val i = e.findPointerIndex(pointerId)
        if (i < 0) return start
        for (h in 0 until e.historySize) points.add(historical(e, i, h))
        points.add(currentPoint(e, i))
        return start
    }

    fun finish(color: Int, width: Float): InkStroke {
        val stroke = InkStroke(points.toList(), color, width)
        cancel()
        return stroke
    }

    fun cancel() {
        pointerId = -1
        points.clear()
    }

    companion object {
        fun currentPoint(e: MotionEvent, i: Int) = InkPoint(
            e.getX(i), e.getY(i), e.getPressure(i),
            e.getAxisValue(MotionEvent.AXIS_TILT, i), e.getOrientation(i), e.eventTime,
        )

        fun historical(e: MotionEvent, i: Int, h: Int) = InkPoint(
            e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalPressure(i, h),
            e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h), e.getHistoricalOrientation(i, h),
            e.getHistoricalEventTime(h),
        )

        /** Stylus and eraser always draw; fingers and mice only when allowed. */
        fun accepts(e: MotionEvent, drawWithFinger: Boolean): Boolean {
            val tool = e.getToolType(e.actionIndex)
            return tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER || drawWithFinger
        }
    }
}
