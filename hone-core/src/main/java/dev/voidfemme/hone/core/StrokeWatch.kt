package dev.voidfemme.hone.core

/**
 * Counts the frames the screen missed while the pen drew one line. An audio program counts every
 * time it had no sound ready; this is the same for ink. Times are in ns, all from the same clock,
 * and [period] is how long the screen shows one frame.
 */
class StrokeWatch(private val period: Long) {
    /** [missed]: screen refreshes that came with nothing new. [worst]: the longest wait for a frame, ns, and what the screen thread was [during] it. [late]: the longest a touch waited to be looked at, ms. */
    class Report(val length: Long, val frames: Int, val missed: Int, val worst: Long, val during: String?, val late: Long)

    private var began = 0L
    private var last = 0L
    private var frames = 0
    private var missed = 0
    private var worst = 0L
    private var during: String? = null
    private var late = 0L
    var watching = false
        private set

    fun down(at: Long) {
        watching = true
        began = at; last = at; frames = 0; missed = 0; worst = 0; during = null; late = 0
    }

    /** A touch that happened [ms] ago is only looked at now. */
    fun touch(ms: Long) { if (watching && ms > late) late = ms }

    /** The screen thread starts on the frame of time [at]; since the one before it was busy with [doing]. */
    fun frame(at: Long, doing: String? = null) {
        // the first can be the frame that was already due when the pen came down
        if (!watching || at <= last) return
        gap(at, doing)
        frames++
        last = at
    }

    /** The pen lifts at [at]. Null when it wasn't being watched. */
    fun up(at: Long, doing: String? = null): Report? {
        if (!watching) return null
        watching = false
        if (at > last) gap(at, doing)
        return Report(maxOf(0, at - began), frames, missed, worst, during, late)
    }

    private fun gap(at: Long, doing: String?) {
        val g = at - last
        // from touch to frame, and from frame to lift, is less than a whole one: so it is rounded, never up from nothing
        missed += maxOf(0, ((g + period / 2) / period).toInt() - 1)
        if (g > worst) { worst = g; during = doing }
    }
}
