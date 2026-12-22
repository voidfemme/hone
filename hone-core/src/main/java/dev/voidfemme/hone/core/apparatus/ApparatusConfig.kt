package dev.voidfemme.hone.core.apparatus

/**
 * Tunable numbers. Distances are workspace units (dp, about 1 px on a 1x screen).
 * Values marked DEFAULT stand in for decisions the spec leaves open; see OPEN_QUESTIONS.md.
 */
object ApparatusConfig {
    // From the spec
    const val ANCHOR_RELEASE_PULL = 10f       // §6, §7: pull an anchored bar inward this far to release it
    const val GESTURE_THRESHOLD = 10f         // §9: drag this far before classifying a triangle gesture
    const val TANGENT_RATIO = 1.4f            // §9: tangential > 1.4 x radial => rotational

    // DEFAULT (§14): bar extension at or above this counts as deployed (open).
    const val RETRACTED_THRESHOLD = 12f

    // DEFAULT (§14): triangle extension where detents go 4 -> 6 -> 12.
    const val DETENT_MID_EXTENSION = 60f
    const val DETENT_HIGH_EXTENSION = 130f

    // DEFAULT (Q1): stylus rotation of the triangle is continuous so it draws arcs; detents are for touch/mouse.
    const val STYLUS_ROTATION_SNAPS = false

    // DEFAULT (Q6): stylus sliding the carriage in State B.1 does not draw.
    const val B1_STYLUS_DRAWS = false

    // Storage hysteresis: leave when the pivot is this far outside the square, re-enter this far inside it.
    const val STORAGE_HYSTERESIS = 8f

    // DEFAULT (voidfemme, 12/21): let go of the red dot moving toward the tray at least this fast (dp a
    // second) and it flies home. A relaxed drag lets go at a few hundred dp/s; a flick is 1500+.
    // hone.conf's flick-home sets it; 0 turns it off.
    const val FLICK_HOME_SPEED = 1200f
    // ...and within this many degrees of the straight way to the tray.
    const val FLICK_HOME_CONE_DEGREES = 35f

    // Extra grab radius around parts, for fingers.
    const val HIT_SLOP = 6f

    // DEFAULT (voidfemme, 12/21): a leg on a wall comes off when the measuring line between its foot
    // and the red dot is pulled toward the red dot (finger or mouse; the pen writes). The line is
    // a hairline, so a finger may land this far either side of it.
    const val WALL_LINE_HIT_SLOP = 10f

    // Gap kept between the triangle tip and the border at full extension.
    const val TRIANGLE_TIP_MARGIN = 2f

    // Dynamics: a lightly damped follower. Higher omega = tighter; zeta < 1 = slightly loose.
    const val STEP_SECONDS = 1f / 60f
    const val FOLLOW_OMEGA = 32f
    const val FOLLOW_ZETA = 0.85f
    const val UNFOLD_OMEGA = 14f
    const val UNFOLD_ZETA = 1f
    // Folding back into the tray is quicker and tidier than opening (the tray emblem's 220 ms vs 380 ms).
    const val FOLD_OMEGA = 22f

    // DEFAULT (cursor mode): the cursor (bar plus dropped triangle) is this tall, in dp. The host app
    // should call ApparatusEngine.setTextHeight with the page's real line height.
    const val CURSOR_TEXT_HEIGHT = 28f
    const val CURSOR_SECONDS = 1.1f      // whole enter (or exit) animation
    const val TAP_SLOP = 4f              // a press that moves less than this is a tap (pen, mouse)
    const val TOUCH_TAP_SLOP = 8f        // fingers wobble more: Android's own touch slop is about 8 dp

    fun tapSlop(device: InputDevice) = if (device == InputDevice.TOUCH) TOUCH_TAP_SLOP else TAP_SLOP
    const val CURSOR_HIT_SLOP = 14f      // the cursor is small, so it gets a generous touch area

    // A tap on the red dot puts things away when the triangle is out at least this far (or a bar is out, or on a wall).
    const val TRIANGLE_OUT = 6f

    // Compass mode (triangle out): the tip draws a copy of the pen's line on the red ring.
    const val COMPASS_DUPLICATES = true
    // Snapping: the ring settles on lines within its own radius; once on one, it holds on to this many times that.
    const val SNAP_HOLD = 1.25f

    // DEFAULT (voidfemme, 12/22): the calipers' red tips settle on lines and guides this near, dp.
    // hone.conf's caliper-snap sets it; 0 turns it off.
    const val CALIPER_SNAP = 8f

    // DEFAULT (voidfemme, 12/22): the thin line settles through a place on the page (a crossing, a line's
    // end, a circle's middle) when it passes within this many dp and degrees of it. Places right
    // beside the red dot would swing it wildly, so they don't count.
    const val AIM_REACH = 9f
    const val AIM_DEGREES = 5f
    const val AIM_NEAREST = 24f
    // The compass's opening settles where its circle would go through a place within this many dp.
    const val OPENING_REACH = 6f
    // On two walls the dot stops on a place within this many dp along the track, and this near to it.
    const val TRACK_REACH = 6f
    const val TRACK_WIDTH = 2.5f

    // The red dot, carried with the arrow in, settles on a crossing or a line's end this near, dp.
    const val DOT_REACH = 9f

    // Two-finger resize: how small and how big the apparatus can be, against its tray size.
    const val RESIZE_MIN = 0.5f
    const val RESIZE_MAX = 4f

    fun detentCount(triangleExtension: Float): Int = when {
        triangleExtension >= DETENT_HIGH_EXTENSION -> 12
        triangleExtension >= DETENT_MID_EXTENSION -> 6
        else -> 4
    }
}
