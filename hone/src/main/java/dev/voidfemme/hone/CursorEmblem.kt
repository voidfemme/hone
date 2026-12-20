package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.DecelerateInterpolator
import dev.voidfemme.hone.core.HexColor

/**
 * The cursor as it sits in its tray: the Hone emblem (two bars, the red circle, the
 * triangle nib), which folds up when the cursor goes home and relaxes open when it
 * leaves.
 *
 *   folded (in the tray)  the bars pulled in a little, the circle a touch smaller, the
 *                         triangle drawn up so its tip is flush with the bottom of the bars
 *   open (out of the tray) the bars wider, the circle a little bigger (still clear of the
 *                         bars), the triangle slid down between them, ready to pull on
 *
 * No lift and no shadow either way: it only changes shape. Folding is quick and tidy;
 * opening is slower and eases out, each part settling a moment after the one before.
 * Drawn in a 100-unit box, the same proportions as [HoneMark].
 */
class CursorEmblem(context: Context) : View(context) {

    /** 0: folded, 1: open. */
    var openness = 0f
        private set(v) { field = v; invalidate() }

    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nib = Path()

    /** Into the tray: it folds up. */
    fun fold(animate: Boolean = true) = moveTo(0f, animate)
    /** Out of the tray: it relaxes open. */
    fun unfold(animate: Boolean = true) = moveTo(1f, animate)

    private fun moveTo(target: Float, animate: Boolean) {
        anim?.cancel()
        if (!animate) { openness = target; return }
        if (openness == target) return
        val opening = target > openness
        anim = ValueAnimator.ofFloat(openness, target).apply {
            duration = if (opening) UNFOLD_MS else FOLD_MS
            interpolator = DecelerateInterpolator(if (opening) 1.6f else 1.0f)
            addUpdateListener { openness = it.animatedValue as Float }
            start()
        }
        this.opening = opening
    }

    /** Which way it's going: each part's moment depends on it (see [part]). */
    private var opening = true

    /**
     * How far along one part is, for the whole at [t]. Opening: the bars go first, then
     * the circle, then the nib slides down. Folding: the nib comes up first, then the
     * bars and circle close in round it.
     */
    private fun part(t: Float, openFrom: Float, openTo: Float, foldFrom: Float, foldTo: Float): Float {
        val (a, b) = if (opening) openFrom to openTo else foldFrom to foldTo
        return ((t - a) / (b - a)).coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom) / 100f
        if (s <= 0f) return
        val t = openness
        val bars = part(t, 0.0f, 0.65f, 0.25f, 1.0f)
        val ring = part(t, 0.15f, 0.8f, 0.3f, 1.0f)
        val drop = part(t, 0.35f, 1.0f, 0.0f, 0.7f)

        val save = canvas.save()
        canvas.translate(paddingLeft + (width - paddingLeft - paddingRight - 100 * s) / 2f, paddingTop + (height - paddingTop - paddingBottom - 100 * s) / 2f)
        canvas.scale(s, s)
        paint.color = Ui.theme.text
        // bars: 12 wide, 70 tall; their inner edges move from 32/68 (folded) out to 26/74 (open)
        val inner = lerp(FOLD_INNER, OPEN_INNER, bars)
        canvas.drawRect(inner - 12f, 15f, inner, 85f, paint)
        canvas.drawRect(100f - inner, 15f, 112f - inner, 85f, paint)
        // the nib: 24 wide, 29 tall; folded its tip is flush with the bars' bottom (85), open it slides down 6
        val top = lerp(FOLD_NIB_TOP, OPEN_NIB_TOP, drop)
        nib.reset(); nib.moveTo(38f, top); nib.lineTo(62f, top); nib.lineTo(50f, top + 29f); nib.close()
        canvas.drawPath(nib, paint)
        // the circle: r 11 folded, 13.5 open (its edge stays clear of the bars' inner edges)
        paint.color = HexColor.withAlpha(Ui.theme.strong, 0xff)
        canvas.drawCircle(50f, 37f, lerp(FOLD_R, OPEN_R, ring), paint)
        canvas.restoreToCount(save)
    }

    override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    companion object {
        const val FOLD_MS = 220L
        const val UNFOLD_MS = 380L
        const val FOLD_INNER = 32f
        const val OPEN_INNER = 26f
        const val FOLD_R = 11f
        const val OPEN_R = 13.5f
        const val FOLD_NIB_TOP = 56f     // tip at 85, flush with the bars' bottom
        const val OPEN_NIB_TOP = 62f     // tip at 91, below the bars
    }
}
