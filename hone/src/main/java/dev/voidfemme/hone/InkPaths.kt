package dev.voidfemme.hone

import android.graphics.Paint
import android.graphics.Path
import dev.voidfemme.hone.core.Deco
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.ink.InkStroke

/** Ink as paths with their paints, looking as [PageInk] paints it: for ink that moves, and so isn't in the painted page. */
internal object InkPaths {
    /** Typeface words are filled (one even-odd path per colour, so an o stays open), like the painted page; other ink is stroked. */
    fun of(strokes: List<InkStroke>): List<Pair<Path, Paint>> {
        val out = ArrayList<Pair<Path, Paint>>()
        val fills = LinkedHashMap<Int, Pair<Path, Paint>>()
        for (st in strokes) {
            if (FontInk.isFont(st)) {
                val (p, _) = fills.getOrPut(paintOf(st).color) {
                    Path().apply { fillType = Path.FillType.EVEN_ODD } to Paint(paintOf(st)).apply { style = Paint.Style.FILL_AND_STROKE; strokeWidth *= 0.5f }
                }
                FontInk.addTo(p, st)
            } else if (st.filled) out.add(FillInk.path(st) to paintOf(st).apply { style = Paint.Style.FILL })
            else out.add(pathOf(st) to paintOf(st))
        }
        out.addAll(fills.values)
        return out
    }
    private fun pathOf(st: InkStroke) = Path().apply {
        st.points.forEachIndexed { k, p -> if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        if (st.points.size == 1) lineTo(st.points[0].x + 0.1f, st.points[0].y)
    }
    private fun paintOf(st: InkStroke) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        var pr = 0f
        for (p in st.points) pr += p.pressure
        pr /= maxOf(1, st.points.size)
        strokeWidth = maxOf(1f, st.width * (0.55f + 0.9f * pr.coerceIn(0f, 1f)))
        color = st.tags[Tags.INK]?.toIntOrNull()?.let { HexColor.withAlpha(it, 0xff) }
            ?: if (st.tags[Tags.KIND] == Tags.DOODLE || st.filled) Ui.theme.doodleInk else Ui.theme.ink
        if (st.tags[Deco.MUTED] == "1") alpha = 0x50
    }
}
