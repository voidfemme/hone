package dev.voidfemme.hone

import android.graphics.Canvas
import android.graphics.Paint
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.centred
import dev.voidfemme.hone.core.apparatus.half
import dev.voidfemme.hone.core.apparatus.halfSpot
import dev.voidfemme.hone.core.apparatus.halfTick
import dev.voidfemme.hone.core.apparatus.radiansToDegrees

/** Where the red dot is between the open legs ([Trial.HALVES]): a tick on each half while they are equal, or each half's length, in the unit the calipers' width is typed in. */
class HalvesView(private val length: (px: Float) -> String) {
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f }
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 11f }

    /** What is written on each half, or nulls while the dot is in the middle, or the legs aren't out. */
    fun words(t: ApparatusLayer): List<String?> {
        val e = t.engine
        if (e.mode != Mode.B1 || e.centred()) return listOf(null, null)
        val d = t.resources.displayMetrics.density
        return List(2) { i -> length(e.half(i) * d) }
    }

    fun draw(canvas: Canvas, t: ApparatusLayer) {
        val e = t.engine
        if (e.mode != Mode.B1 || !e.measuring || e.techFade < 0.5f) return
        val color = HexColor.withAlpha(Ui.theme.text, 0xff)
        if (e.centred()) {
            tick.color = color
            for (i in 0..1) { val (a, b) = e.halfTick(i); canvas.drawLine(a.x, a.y, b.x, b.y, tick) }
            return
        }
        word.color = color; word.typeface = Ui.sans
        val fm = word.fontMetrics; val h = (fm.descent - fm.ascent) / 2f
        words(t).forEachIndexed { i, s ->
            if (s == null) return@forEachIndexed
            val at = e.halfSpot(i, word.measureText(s) / 2f, h)
            canvas.save(); canvas.translate(at.at.x, at.at.y); canvas.rotate(radiansToDegrees(at.angle)); canvas.drawText(s, 0f, -(fm.ascent + fm.descent) / 2f, word); canvas.restore()
        }
    }
}
