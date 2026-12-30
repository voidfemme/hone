package dev.voidfemme.hone.core.apparatus

/**
 * The apparatus's proportions, in a 100 x 100 viewbox (unchanged from the original drawing).
 * One viewbox unit = storage square size / 100, so the compact apparatus fills its storage square.
 */
object ApparatusGeometry {
    // Canonical coordinate system
    const val VIEWBOX_SIZE = 100f

    // Vertical bars
    const val BAR_LEFT_X = 18f
    const val BAR_RIGHT_X = 70f
    const val BAR_TOP_Y = 15f
    const val BAR_WIDTH = 12f
    const val BAR_HEIGHT = 70f

    // Pivot
    const val PIVOT_CENTER_X = 50f
    const val PIVOT_CENTER_Y = 37f
    const val PIVOT_RADIUS = 12f

    // Nib
    const val NIB_LEFT_X = 38f
    const val NIB_RIGHT_X = 62f
    const val NIB_BASE_Y = 55f
    const val NIB_TIP_X = 50f
    const val NIB_TIP_Y = 84f

    // Unfolding (new): how far the bars widen and the triangle drops when leaving storage.
    const val OPEN_BAR_WIDEN = 4f
    const val TRIANGLE_DROP = 10f
    // The red circle grows this much (radius) when it leaves storage: 12 -> 14, still clear of the bars' inner edges (24 away when open).
    const val OPEN_PIVOT_GROW = 2f

    // The rule: the triangle never touches or crosses a bar. It always keeps at least this much
    // air from both bars (the compact stored pose has 8 units, the open pose 12, so this only ever
    // bites when the triangle is turned toward a bar or a bar is flat on a wall).
    const val TRIANGLE_BAR_GAP = 3f

    // The text cursor's thin form ("twice as thin as it is now", with more room for the
    // text to its left): the closed bars, the red dot and the triangle all keep this share of their
    // width (12 units across instead of 24), and the red dot rides up to the top of the bars.
    const val CURSOR_SLIM = 0.5f
}

/**
 * The same proportions measured from the red pivot (the apparatus's local origin), in dp.
 * Local x runs along the bar axis; local y runs down the bars.
 */
/** [level]: open and at rest, the triangle's tip is on the line between the legs' red tips. */
class ApparatusDims(val scale: Float, val level: Boolean = false) {
    private fun u(v: Float) = v * scale

    val barHalfWidth = u(ApparatusGeometry.BAR_WIDTH / 2f)                                         // 6
    val barTop = u(ApparatusGeometry.BAR_TOP_Y - ApparatusGeometry.PIVOT_CENTER_Y)                    // -22
    val barBottom = u(ApparatusGeometry.BAR_TOP_Y + ApparatusGeometry.BAR_HEIGHT - ApparatusGeometry.PIVOT_CENTER_Y) // +48
    val barCenterOffset = (barTop + barBottom) / 2f                                                   // +13

    /** Pivot to bar centre along the axis: 50 - (18 + 6) = 26. */
    val compactHalfSep = u(ApparatusGeometry.PIVOT_CENTER_X - (ApparatusGeometry.BAR_LEFT_X + ApparatusGeometry.BAR_WIDTH / 2f))
    val openHalfSep = compactHalfSep + u(ApparatusGeometry.OPEN_BAR_WIDEN)

    val pivotRadius = u(ApparatusGeometry.PIVOT_RADIUS)
    val openPivotRadius = u(ApparatusGeometry.PIVOT_RADIUS + ApparatusGeometry.OPEN_PIVOT_GROW)

    val triHalfBase = u(ApparatusGeometry.NIB_RIGHT_X - ApparatusGeometry.NIB_TIP_X)                  // 12
    val triHeight = u(ApparatusGeometry.NIB_TIP_Y - ApparatusGeometry.NIB_BASE_Y)                     // 29
    val triCompactBase = u(ApparatusGeometry.NIB_BASE_Y - ApparatusGeometry.PIVOT_CENTER_Y)           // 18
    val triOpenBase = if (level) barBottom + barHalfWidth * kotlin.math.sqrt(3f) - triHeight else triCompactBase + u(ApparatusGeometry.TRIANGLE_DROP)

    /** The air the triangle keeps from both bars, always. */
    val triBarGap = u(ApparatusGeometry.TRIANGLE_BAR_GAP)

    /** Where the pivot sits inside the storage square when compact. */
    val homeX = u(ApparatusGeometry.PIVOT_CENTER_X)
    val homeY = u(ApparatusGeometry.PIVOT_CENTER_Y)
}
