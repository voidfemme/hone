package dev.voidfemme.hone

import android.graphics.RectF
import android.widget.FrameLayout
import java.util.Locale

/**
 * The apparatus on a page that isn't the document: Samples and Ink analysis. Here it's a ruler,
 * not a pen or a cursor.
 *
 *  - It rests folded in a slot drawn on the page, bottom left (the same square the tray uses), and
 *    is pulled out by its red pivot as usual.
 *  - The red dot keeps its one job: a tap on it is cursor mode, which needs text. These pages have
 *    none of their own, so the tap puts the cursor in the nearest text field (the library's search,
 *    the gesture page's tag), and does nothing where there's no field. It's never given another job.
 *  - A text field that takes focus gets the apparatus as its cursor, out of the slot (see ApparatusLayer).
 *  - The pen never draws with it here (there's no document to keep the line), and never moves the bars.
 *  - Out and free, the bars are calipers: pull one out with a finger and the host reads the gap
 *    between their inner faces in its own units ([measure]), with hairlines across a graph.
 *  - [sizeGuide]: the bars carry the Samples size guides at the document's letter size.
 */
object ApparatusDock {

    /** Puts an apparatus over [frame] (added last, so it lies over everything in it) and returns it. */
    fun attach(frame: FrameLayout): ApparatusLayer {
        val layer = ApparatusLayer(frame.context)
        val d = frame.resources.displayMetrics.density
        layer.drawSlot = true
        layer.engine.cursorEnabled = false
        // no text of its own: the red dot's tap puts the cursor in a text field on the page, if there is one
        layer.hostCursor = { false }
        layer.engine.drawsInk = false
        // put away, it goes back to its slot rather than the middle of the samples or the graph
        layer.engine.parkOnPage = false
        layer.pageRect = { if (layer.width > 0) RectF(0f, 0f, layer.width.toFloat(), layer.height.toFloat()) else null }
        layer.trayRect = {
            if (layer.width <= 0) null else {
                val size = ApparatusLayer.traySizeDp(frame.context) * d
                val inset = 16f * d
                RectF(inset, layer.height - inset - size, inset + size, layer.height - inset)
            }
        }
        frame.addView(layer, FrameLayout.LayoutParams(-1, -1))
        return layer
    }

    /**
     * [root] in a frame with an apparatus over all of it: a whole screen whose text fields get the
     * apparatus as their cursor. The frame takes the system bars' and the keyboard's room as its
     * padding, so [root] and the apparatus's slot stay clear of them. Set the frame as the content view.
     */
    fun around(root: android.view.View): Pair<FrameLayout, ApparatusLayer> {
        val frame = FrameLayout(root.context)
        frame.addView(root, FrameLayout.LayoutParams(-1, -1))
        frame.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            v.setPadding(i.left, i.top, i.right, maxOf(i.bottom, insets.getInsets(android.view.WindowInsets.Type.ime()).bottom))
            android.view.WindowInsets.CONSUMED
        }
        return frame to attach(frame)
    }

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
