package dev.voidfemme.hone

/** When a finger touch is a hand, as [PalmGuard] decides it (kept apart so tests can check it). */
object PalmRules {
    /**
     * How wide (mm) a touch can get before it's called a hand. A thumb pressed flat
     * is wider than a fingertip, so while two fingers are down together the limit is half again as wide.
     */
    fun limitMm(palmMm: Float, fingersGoing: Int) = if (fingersGoing >= 2) palmMm * 1.5f else palmMm

    /** Widest a fingertip gets (mm); wider is a thumb pressed flat, a knuckle or a hand. */
    const val FINGERTIP_MM = 12f
    /** While the pen hovers, two fingertips must land within this long of each other to go through. */
    const val PAIR_MS = 250L

    /**
     * A finger held back only because the pen is near, joined by a second finger: two
     * fingertips landing together are meant (the other hand, or with the pen held up out of the way), not a
     * resting hand, so both go through.
     * Just after the pen left, any two finger-sized touches go; while the pen hovers, only two
     * fingertips landing within [PAIR_MS] of each other. Never while the pen touches the glass,
     * when either touch is hand-sized, or while the apparatus is in hand.
     */
    fun releaseOnSecondFinger(heldForPen: Int, heldOtherwise: Int, passing: Int,
                              penHovering: Boolean, penDown: Boolean, newIsPalm: Boolean, apparatusHeld: Boolean,
                              bothFingertips: Boolean = true, apartMs: Long = 0L): Boolean {
        if (heldForPen != 1 || heldOtherwise != 0 || passing != 0) return false
        if (penDown || newIsPalm || apparatusHeld) return false
        return !penHovering || (bothFingertips && apartMs <= PAIR_MS)
    }
}
