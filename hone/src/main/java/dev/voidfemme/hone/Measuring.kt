package dev.voidfemme.hone

import android.graphics.RectF
import java.util.Locale

/** The apparatus as a measuring tool over something other than writing. */
object Measuring {
    /**
     * Calipers over the analysis graphs in [view] when both jaws are on the same graph; elsewhere
     * [otherwise] (for example the gap in letter sizes), or nothing.
     */
    fun measureAnalysis(layer: ApparatusLayer, view: () -> AnalysisView?, otherwise: ((gapPx: Float) -> String?)? = null) {
        layer.measure = { a, b ->
            val v = view()?.takeIf { it.isShown }
            val r = v?.reading(layer.pointIn(v, a), layer.pointIn(v, b))
            r ?: otherwise?.invoke(kotlin.math.hypot(b.x - a.x, b.y - a.y))
        }
        layer.measureArea = { at ->
            val v = view()?.takeIf { it.isShown }
            v?.areaAt(layer.pointIn(v, at))?.let { r ->
                val o = layer.rectOf(v)
                RectF(r.left + o.left, r.top + o.top, r.right + o.left, r.bottom + o.top)
            }
        }
    }

    /** A gap in letter sizes: "2.4 x-heights". */
    fun inLetters(gapPx: Float, xhPx: Float): String? =
        if (xhPx <= 0f) null else String.format(Locale.ROOT, "%.1f x-heights", gapPx / xhPx)
}
