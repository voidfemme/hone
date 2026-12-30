package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import dev.voidfemme.hone.core.DocFigure
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The two round handles of the one drawing that is selected: above it to turn it, at its upper
 * right corner to size it. While one is dragged its outline shows how it will be; it is changed
 * once, when the handle is let go.
 */
@SuppressLint("ViewConstructor")
class Handles(context: Context, private val page: HonePage, private val said: (String) -> Unit) : View(context) {
    private var figure: DocFigure? = null
    private val box = RectF()
    private val outline = Path()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Ui.dp(context, 10f); private val reach = Ui.dp(context, 24f); private val stem = Ui.dp(context, 32f)
    private enum class Doing { NOTHING, TURN, SIZE }
    private var doing = Doing.NOTHING
    private var turned = 0f; private var grown = 1f
    private var from = 0f

    init { contentDescription = null; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** The handles are there: for [f], shown at [at] (this view's px). */
    fun put(f: DocFigure?, at: RectF?) {
        if (doing != Doing.NOTHING && f?.id == figure?.id) return
        doing = Doing.NOTHING
        if (f === figure && (at == null || at == box)) return
        figure = f.takeIf { at != null }
        if (at != null) box.set(at)
        visibility = if (figure == null) GONE else VISIBLE
        outline.rewind()
        invalidate()
    }

    /** Where they are, in this view's px. */
    val turnAt: Pair<Float, Float> get() = box.centerX() to (if (box.top - stem > knob) box.top - stem else box.bottom + stem)
    val sizeAt: Pair<Float, Float> get() = box.right to box.top

    private fun draw() {
        val f = figure ?: return
        if (!outline.isEmpty) return
        val pts = f.strokes.flatMap { it.points }; if (pts.isEmpty()) return
        val b = RectF(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
        for (s in f.strokes) s.points.forEachIndexed { i, q -> if (i == 0 || s.filled && q.pressure <= 0f) outline.moveTo(q.x, q.y) else outline.lineTo(q.x, q.y) }
        val k = if (b.width() > b.height()) box.width() / b.width() else box.height() / maxOf(1f, b.height())
        outline.transform(Matrix().apply { setTranslate(-b.centerX(), -b.centerY()); postScale(k, k); postTranslate(box.centerX(), box.centerY()) })
    }

    @SuppressLint("ClickableViewAccessibility")   // the same is on the blade, by keys and typed
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val f = figure ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fun near(at: Pair<Float, Float>) = hypot(e.x - at.first, e.y - at.second) <= reach
                doing = if (near(sizeAt)) Doing.SIZE else if (near(turnAt)) Doing.TURN else return false
                turned = 0f; grown = 1f; from = angle(e); draw()
            }
            MotionEvent.ACTION_MOVE -> {
                if (doing == Doing.TURN) {
                    var a = angle(e) - from; while (a > 180) a -= 360; while (a < -180) a += 360
                    val step = Math.round(a / 15f) * 15f
                    turned = if (page.snapping && abs(a - step) < 3f) step else a
                    said("${turned.roundToInt()}°")
                } else if (doing == Doing.SIZE) {
                    // its lower left corner stays where it is
                    val whole = hypot(box.width(), box.height())
                    grown = (((e.x - box.left) * box.width() + (box.bottom - e.y) * box.height()) / (whole * whole)).coerceIn((DRAWN_LEAST / f.scale).toFloat(), (DRAWN_MOST / f.scale).toFloat())
                    said("${(grown * 100).roundToInt()}%")
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val was = doing; val by = grown; doing = Doing.NOTHING; grown = 1f; invalidate()
                if (was == Doing.TURN && abs(turned) >= 0.5f) page.rotateFigure(f, turned.toDouble())
                if (was == Doing.SIZE && abs(by - 1f) > 0.01f) page.growFigure(f, by.toDouble())
            }
            MotionEvent.ACTION_CANCEL -> { doing = Doing.NOTHING; grown = 1f; said(""); invalidate() }
        }
        return true
    }

    private fun angle(e: MotionEvent) = Math.toDegrees(atan2((e.y - box.centerY()).toDouble(), (e.x - box.centerX()).toDouble())).toFloat()

    override fun onDraw(c: Canvas) {
        if (figure == null) return
        val t = Ui.theme; val r = Ui.rule(context).toFloat()
        p.style = Paint.Style.STROKE; p.strokeWidth = r; p.color = t.text
        if (doing != Doing.NOTHING) {
            c.save()
            if (doing == Doing.TURN) c.rotate(turned, box.centerX(), box.centerY()) else c.scale(grown, grown, box.left, box.bottom)
            p.strokeWidth = if (doing == Doing.SIZE) r / grown else r
            c.drawRect(box, p); c.drawPath(outline, p)
            c.restore(); p.strokeWidth = r
        }
        val (tx, ty) = turnAt
        // the one in hand goes with the outline
        val sx = box.left + box.width() * grown; val sy = box.bottom - box.height() * grown
        if (doing == Doing.SIZE) { p.style = Paint.Style.FILL; p.color = t.signal; c.drawCircle(sx, sy, knob, p); return }
        c.save(); if (doing == Doing.TURN) c.rotate(turned, box.centerX(), box.centerY())
        c.drawLine(tx, if (ty < box.top) box.top else box.bottom, tx, ty, p)
        p.style = Paint.Style.FILL; p.color = t.signal
        c.drawCircle(tx, ty, knob, p); c.restore()
        if (doing == Doing.NOTHING) c.drawCircle(sx, sy, knob, p)
    }
}

/** How small and how large a drawing may be against its own ink: with room for the letter size, which it goes with. */
internal const val DRAWN_LEAST = 0.02
internal const val DRAWN_MOST = 50.0
