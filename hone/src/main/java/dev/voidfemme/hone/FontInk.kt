package dev.voidfemme.hone

import android.graphics.Path
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.ink.InkStroke

/**
 * Typed words set in a typeface are ink whose strokes are the glyphs' outlines (one closed
 * contour per stroke). They are painted filled, not stroked, so the letters have the typeface's
 * own weight. The contours of a word go into one [Path] so counters (the hole in an o) stay open.
 */
object FontInk {
    fun isFont(st: InkStroke) = st.tags.containsKey(Tags.FONT) && st.points.size > 2

    /** [st]'s outline, closed, shifted up by [top]. */
    fun addTo(path: Path, st: InkStroke, top: Float = 0f) {
        st.points.forEachIndexed { k, p -> if (k == 0) path.moveTo(p.x, p.y - top) else path.lineTo(p.x, p.y - top) }
        path.close()
    }
}
