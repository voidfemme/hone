package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.hypot

/**
 * The margin for marks: a strip left of the writing where anything small is the mark of the line
 * beside it. Which sign it is doesn't matter, so a sign of your own does as well as a dot, and
 * writing over one only adds to its ink. A dot, a dash, a circle and a box are known by their
 * shape, because lists and to-dos use them.
 *
 * A mark is the first word of its paragraph, tagged [Tags.MARK]. The margin is only where marks
 * are drawn ([FlowSettings.strip]): hidden, they stand in front of their lines like any bullet.
 */
object MarginMarks {
    /** How much further in the writing starts while the margin shows, in letters. */
    const val STRIP = 2.5
    /** The rule stands this far left of the writing, in letters. */
    const val RULE = 0.9
    /** A mark is no taller or wider than this, in letters as you write them. */
    const val MOST = 2.2

    fun isMark(item: DocItem?): Boolean = item is DocWord && item.main.any { it.tags[Tags.MARK] == "1" }

    /** What [ink] says as a mark, by its shape; its text is null for any other sign. */
    fun says(ink: List<InkStroke>, xh: Double): WordText = WordText(when {
        ink.isEmpty() -> null
        box(ink) -> "☐"
        ink.size > 1 -> null
        circle(ink[0]) -> "○"
        else -> WrittenLines.mark(ink[0], xh)
    }, null, 1.0, confirmed = true)

    /**
     * Whether [s] is made over a to-do's [box], as shown: a tick, which turns at its lowest point in the box
     * and may run well out of it, or one line of a cross or a scribble, mostly in it.
     */
    fun ticks(s: InkStroke, box: Box): Boolean {
        val ps = even(s); val b = Box.of(ps) ?: return false
        val side = box.height
        if (side <= 0 || b.height > 3 * side || b.width > 3.5 * side) return false
        val near = box.expand(0.2 * side)
        val inside = ps.count { it.x in near.minX..near.maxX && it.y in near.minY..near.maxY } / ps.size.toDouble()
        if (inside >= 0.6) return maxOf(b.width, b.height) >= 0.35 * side
        val turn = ps.indices.maxBy { ps[it].y }; val foot = ps[turn]
        // down into the box, then up and away to the right, further than it came
        return inside >= 0.2 && foot.x in near.minX..near.maxX && foot.y in near.minY..near.maxY + 0.2 * side &&
            ps[0].x < foot.x + 0.2 * side && ps[0].y < foot.y - 0.1 * side && ps.last().x > foot.x + 0.3 * side && ps.last().y < foot.y - 0.5 * side
    }

    /** Whether [ink], made over a to-do's [box], is one level line through it: it won't be done. */
    fun drops(ink: List<InkStroke>, box: Box): Boolean {
        val s = ink.singleOrNull() ?: return false
        val ps = even(s); val b = Box.of(ps) ?: return false
        val side = box.height
        return side > 0 && b.width >= 0.4 * side && b.width <= 3 * side && b.height <= 0.25 * b.width &&
            b.centerY in box.minY + 0.15 * side..box.maxY - 0.1 * side && ps.zipWithNext().sumOf { (p, q) -> hypot(q.x - p.x, q.y - p.y) } < 1.4 * b.width
    }

    /** Four sides, and all four corners. */
    private fun box(ink: List<InkStroke>): Boolean {
        val ps = ink.flatMap { even(it) }
        val b = Box.of(ps) ?: return false
        val size = maxOf(b.width, b.height)
        if (size <= 0 || minOf(b.width, b.height) < 0.55 * size) return false
        val near = 0.17 * size
        val onEdge = ps.count { minOf(it.x - b.minX, b.maxX - it.x, it.y - b.minY, b.maxY - it.y) <= near }
        if (onEdge < 0.9 * ps.size) return false
        val corners = listOf(Vec(b.minX, b.minY), Vec(b.maxX, b.minY), Vec(b.maxX, b.maxY), Vec(b.minX, b.maxY))
        if (corners.any { c -> ps.none { hypot(it.x - c.x, it.y - c.y) <= near } }) return false
        // each side is drawn, not only its ends
        val m = 0.25
        fun across(t: Double) = t in b.minX + m * b.width..b.maxX - m * b.width
        fun down(t: Double) = t in b.minY + m * b.height..b.maxY - m * b.height
        return ps.any { across(it.x) && it.y - b.minY <= near } && ps.any { across(it.x) && b.maxY - it.y <= near } &&
            ps.any { down(it.y) && it.x - b.minX <= near } && ps.any { down(it.y) && b.maxX - it.x <= near }
    }

    private fun circle(s: InkStroke): Boolean {
        val ps = even(s)
        val b = Box.of(ps) ?: return false
        val size = maxOf(b.width, b.height)
        if (size <= 0 || minOf(b.width, b.height) < 0.7 * size || hypot(ps.first().x - ps.last().x, ps.first().y - ps.last().y) > 0.3 * size) return false
        return ps.all { hypot((it.x - b.centerX) / b.width, (it.y - b.centerY) / b.height) in 0.36..0.64 }
    }

    /** Points evenly along [s], however fast the pen went. */
    private fun even(s: InkStroke): List<Vec> = s.points.vecs().let { if (it.size < 2) it else resample(it, 48) }

    /** [ink] as a mark: a word of its own. [xh]: the size you write. */
    fun word(ink: List<InkStroke>, xh: Double): DocWord? {
        val b = Box.of(ink.flatMap { it.points.vecs() }) ?: return null
        val says = says(ink, xh)
        // a dot or a dash stands half a letter up, as in the middle of small letters; a sign stands on the line
        val foot = if (says.text == "•" || says.text == "-") b.centerY + 0.5 * xh else b.maxY
        return DocWord(Doc.newId(), ink.map { it.withPoints(it.points, it.tags + (Tags.MARK to "1")) }, emptyList(), LineMetrics(Line(0.0, foot), xh, 0.0, false), says)
    }
}

/** [mark] put in front of the line that starts with [at], which begins a paragraph from now on. */
fun Doc.marked(at: Long, mark: DocWord): Doc = breakBefore(at).insert(Where.Before(at), listOf(mark))

/** [ink] (in the mark's own coordinates) written over mark [id]: the sign it was, and more. */
fun Doc.remarked(id: Long, ink: List<InkStroke>): Doc = update(id) { i ->
    val w = i as? DocWord ?: return@update i
    val all = w.main + ink.map { it.withPoints(it.points, it.tags + (Tags.MARK to "1")) }
    w.copy(main = all, text = MarginMarks.says(all, w.metrics.xHeight), checked = null, box = null, repaired = null)
}
