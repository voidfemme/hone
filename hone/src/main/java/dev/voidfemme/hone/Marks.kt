package dev.voidfemme.hone

import android.graphics.Canvas
import android.graphics.Paint
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Locus
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.PageMark
import dev.voidfemme.hone.core.apparatus.PageMarks
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.prickPoint

/**
 * The marks on the open page ([Trial.MARKS]): a tap of the pen on a red tip of the calipers makes one where the tip points,
 * and another there takes it away. The red dot, the red tips, the pivots' dots and every arrow settle on them.
 */
class Marks(private val page: HonePage) {
    /** The marks there are, while the experiment is on. */
    val shown: List<PageMark> get() = if (page.settings.tries(Trial.MARKS)) page.document.marks else emptyList()

    /** Where they are now, the instruments' dp. */
    fun places(): List<Vec2> = shown.mapNotNull { m -> page.markPlace(m)?.let { page.onTools(it) } }
    /** Those that are not in [aside]. */
    fun places(aside: Set<Long>): List<Vec2> = shown.filter { it.id !in aside }.mapNotNull { m -> page.markPlace(m)?.let { page.onTools(it) } }
    /** Where something carried to [p] settles, or null. */
    fun near(p: Vec2): Vec2? = if (!page.snapping || shown.isEmpty()) null else PageMarks.near(places(), p)

    /** The pen tapped the red tip of leg [i]. */
    fun prick(t: ApparatusLayer, i: Int) {
        val at = t.engine.prickPoint(i)
        val there = PageMarks.near(places(), at, SAME)
        if (there != null) { val gone = shown.filter { m -> page.markPlace(m)?.let { page.onTools(it) } == there }.mapTo(HashSet()) { it.id }; page.changeMarks { ms -> ms.filter { it.id !in gone } } }
        else { val (sheet, p) = page.offTools(at) ?: return; page.changeMarks { it + PageMark(Doc.newId(), sheet, p) } }
        page.feel?.cue(Cue(CueKind.RATIO, listOf(if (there == null) 2.0 else 1.0)))
    }

    /** Each as two lines so short that their crossing is all there is to settle on, in the ink's px. */
    fun crosses(of: List<PageMark>, at: (PageMark) -> Vec2): List<Locus> = of.flatMap { m -> val p = at(m); listOf(Locus.Line(p - Vec2(TINY, 0f), p + Vec2(TINY, 0f)), Locus.Line(p - Vec2(0f, TINY), p + Vec2(0f, TINY))) }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    /** Over everything on the page, as large however near the page is: a red cross, edged with the page's colour so that it shows on any ink. */
    fun draw(c: Canvas, d: Float) {
        for (m in shown) {
            val p = page.markPlace(m) ?: break; val a = ARM * d
            for ((color, w, more) in listOf(Triple(Ui.theme.page, 4f, 1.25f), Triple(Ui.theme.signal, 1.5f, 0f))) {
                line.color = HexColor.withAlpha(color, 0xff); line.strokeWidth = w * d; val e = a + more * d
                c.drawLine(p.x - e, p.y, p.x + e, p.y, line); c.drawLine(p.x, p.y - e, p.x, p.y + e, line)
            }
        }
    }

    private companion object {
        /** Half its size, dp. */
        const val ARM = 7f
        /** A tip this near a mark, dp, is on it. */
        const val SAME = 2f
        const val TINY = 0.5f
    }
}
