package dev.voidfemme.hone.core.apparatus

/*
 * Marks pricked with the calipers (an experiment; voidfemme, 12/29: "always drawn on top of everything else, and acts as a
 * snapping point for pivots and apparatuses, but also never just joins a drawing or writing"). A mark is a place on the
 * page and no ink: nothing reads it, moves it or prints it.
 */

/** One mark: where it is in letter heights, from the corner writing starts at, or from its sheet's own corner, as a line of construction is. */
data class PageMark(val id: Long, val page: Int, val at: Vec2)

object PageMarks {
    fun encode(ms: List<PageMark>): String = ms.joinToString("\n") { "${it.id} ${it.page} ${it.at.x} ${it.at.y}" }
    /** What [text] holds; a mark that can't be read is passed over. */
    fun decode(text: String?): List<PageMark> = text.orEmpty().lines().mapNotNull { s ->
        runCatching { val w = s.trim().split(' '); PageMark(w[0].toLong(), w[1].toInt(), Vec2(w[2].toFloat(), w[3].toFloat()).also { require((it.x + it.y).isFinite()) }) }.getOrNull()
    }
    /** How near (dp) something is let go or carried to settle on a mark. */
    const val REACH = PivotChain.JOIN_REACH
    /** The mark of [all] that something at [p] settles on, or null. */
    fun near(all: List<Vec2>, p: Vec2, reach: Float = REACH): Vec2? = all.minByOrNull { it.distanceTo(p) }?.takeIf { it.distanceTo(p) <= reach }
}

/** Where leg [i]'s red tip points to. */
fun ApparatusEngine.prickPoint(i: Int, pose: Pose = targetPose()): Vec2 = measuringTip(i, pose, 1f)[2]

/** The leg whose red tip is under the pen at [p], or null. The dot and the arrow are the pen's before that. */
fun ApparatusEngine.redTipAt(p: Vec2, slop: Float = 5f): Int? =
    if (!outerFacesMarked || tipMarks.value < 0.9f || hitTest(p, InputDevice.STYLUS) != null) null
    else (0..1).filter { distanceToPolygon(measuringTip(it), p) <= slop }.minByOrNull { prickPoint(it).distanceTo(p) }
