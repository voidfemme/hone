package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import kotlin.math.hypot

/**
 * A word's ink, big, to change with the pen: tap a stroke to take it out (it goes faint;
 * tap again to keep it), drag across strokes with the eraser end to take them out, or
 * write to add strokes. [removed] and [added] hold the changes, added strokes in the
 * same coordinates as the word's own ink.
 */
class InkEditView(context: Context, private val strokes: List<InkStroke>) : View(context) {
    val removed = LinkedHashSet<Long>()
    val added = ArrayList<InkStroke>()
    /** Called after each change (for a "changed" note, say). */
    var onChange: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    // the view's scale and offset, fixed once it has a size, so added ink lines up with the word
    private var k = 1f
    private var ox = 0f
    private var oy = 0f
    private var fixed = false
    private var current: ArrayList<InkPoint>? = null
    private var erasing = false
    private var downX = 0f
    private var downY = 0f

    val changed get() = removed.isNotEmpty() || added.isNotEmpty()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val pts = strokes.flatMap { it.points }
        if (pts.isEmpty() || w <= 0 || h <= 0) return
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        val pad = Ui.dp(context, 16f)
        k = minOf((w - 2 * pad) / maxOf(1f, maxX - minX), (h - 2 * pad) / maxOf(1f, maxY - minY), 2.4f)
        ox = (w - (maxX - minX) * k) / 2 - minX * k
        oy = (h - (maxY - minY) * k) / 2 - minY * k
        fixed = true
    }

    private fun draw(c: Canvas, s: List<InkPoint>) {
        if (s.isEmpty()) return
        val path = Path()
        s.forEachIndexed { i, p -> if (i == 0) path.moveTo(ox + p.x * k, oy + p.y * k) else path.lineTo(ox + p.x * k, oy + p.y * k) }
        if (s.size == 1) path.lineTo(ox + s[0].x * k + 0.5f, oy + s[0].y * k)
        c.drawPath(path, paint)
    }

    override fun onDraw(c: Canvas) {
        paint.strokeWidth = Ui.dp(context, 2.6f)
        for (s in strokes) {
            paint.color = if (s.id in removed) HexColor.withAlpha(Ui.theme.ink, 0x30) else Ui.theme.ink
            draw(c, s.points)
        }
        paint.color = Ui.theme.strong
        for (s in added) draw(c, s.points)
        current?.let { draw(c, it) }
    }

    /** The stroke nearest ([x], [y]) on screen, if one passes close by. */
    private fun strokeAt(x: Float, y: Float, reach: Float): InkStroke? = strokes.minByOrNull { s ->
        s.points.minOf { p -> hypot(ox + p.x * k - x, oy + p.y * k - y) }
    }?.takeIf { s -> s.points.minOf { p -> hypot(ox + p.x * k - x, oy + p.y * k - y) } < reach }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!fixed) return false
        val tool = e.getToolType(0)
        val raw = { InkPoint((e.x - ox) / k, (e.y - oy) / k, e.pressure.coerceIn(0f, 1f), 0f, 0f, System.currentTimeMillis()) }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = e.x; downY = e.y
                erasing = tool == MotionEvent.TOOL_TYPE_ERASER
                if (erasing) eraseAt(e.x, e.y) else current = arrayListOf(raw())
            }
            MotionEvent.ACTION_MOVE -> {
                if (erasing) eraseAt(e.x, e.y) else current?.add(raw())
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val pts = current
                current = null
                if (!erasing && pts != null) {
                    if (hypot(e.x - downX, e.y - downY) < Ui.dp(context, 6f) && pts.size < 12) {
                        // a tap: that stroke out, or back in
                        strokeAt(e.x, e.y, Ui.dp(context, 14f))?.let { s -> if (!removed.remove(s.id)) removed.add(s.id) }
                    } else {
                        val proto = strokes.firstOrNull()
                        added.add(InkStroke(pts, proto?.color ?: Ui.theme.ink, proto?.width ?: 3f))
                    }
                    onChange?.invoke()
                }
                erasing = false
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { current = null; erasing = false; invalidate() }
        }
        return true
    }

    private fun eraseAt(x: Float, y: Float) {
        val s = strokeAt(x, y, Ui.dp(context, 10f)) ?: return
        if (removed.add(s.id)) { onChange?.invoke(); invalidate() }
    }
}
