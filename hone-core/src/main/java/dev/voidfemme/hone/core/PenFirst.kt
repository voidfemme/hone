package dev.voidfemme.hone.core

/**
 * The pen comes first. What can wait does, for as long as the pen is moving on the page, the way an
 * audio program keeps everything slow away from the thread that has to have the next sound ready.
 *
 * There are two ways to wait:
 *  - [run]: when the pen has lifted, in the order asked for, one piece at a time. If the pen comes
 *    down again in between, the rest waits again.
 *  - [before]: at the lift, before the line just drawn is taken in. For what would have happened
 *    during that line, and that the line is sorted by (which word was finished before it began).
 *
 * With the pen away nothing waits. A pen that lies still for [STILL] ms holds nothing up, and neither
 * does one whose lift never arrived. All on one thread; [now] is in ms, [post] does something later on that thread.
 */
class PenFirst(private val now: () -> Long, private val post: (Long, () -> Unit) -> Unit) {
    private class Work(val key: Any?, val go: () -> Unit)

    private val queue = ArrayDeque<Work>()
    private val atLift = ArrayDeque<Work>()
    private var down = false
    private var movedAt = 0L
    private var stepping = false
    private var watching = false

    /** The pen is down and moving: this is its time. */
    val busy: Boolean get() = down && now() - movedAt < STILL
    /** How much is waiting. */
    val waiting: Int get() = queue.size + atLift.size

    fun down() { down = true; movedAt = now(); if (waiting > 0) watch() }
    fun moved() { if (down) movedAt = now() }

    /** The pen lifts (or its line is called off): what waited [before] runs now, the rest from the next turn on. */
    fun up() {
        if (!down) return
        down = false
        lift()
        next()
    }

    /**
     * Does [go] now, or when the pen has lifted and what was asked for earlier is done.
     * With a [key], it takes the place of what waits under the same one.
     */
    fun run(key: Any? = null, go: () -> Unit) {
        if (!busy && queue.isEmpty()) go() else later(key, go)
    }

    /** As [run], but never at once: from the next turn on, also with the pen away. */
    fun later(key: Any? = null, go: () -> Unit) {
        if (key != null) queue.removeAll { it.key == key }
        queue.addLast(Work(key, go))
        if (busy) watch() else next()
    }

    /** Does [go] now, or at the lift, before the line that is being drawn goes in. */
    fun before(key: Any? = null, go: () -> Unit) {
        if (!busy) return go()
        if (key != null) atLift.removeAll { it.key == key }
        atLift.addLast(Work(key, go))
        watch()
    }

    /** What waits under [key] isn't wanted any more. */
    fun cancel(key: Any) { queue.removeAll { it.key == key }; atLift.removeAll { it.key == key } }

    /** Everything that waits is done now, and the pen counts as lifted: the screen is going away. */
    fun flush() {
        down = false
        lift()
        while (true) (queue.removeFirstOrNull() ?: return).go()
    }

    private fun lift() { while (true) (atLift.removeFirstOrNull() ?: return).go() }

    private fun next() {
        if (stepping || queue.isEmpty()) return
        stepping = true
        post(0) {
            stepping = false
            if (busy) watch() else { queue.removeFirstOrNull()?.go?.invoke(); next() }
        }
    }

    /** Looks again when the pen could have been still for long enough. */
    private fun watch() {
        if (watching) return
        watching = true
        post((STILL - (now() - movedAt)).coerceAtLeast(1)) {
            watching = false
            if (waiting > 0) { if (busy) watch() else { lift(); next() } }
        }
    }

    companion object {
        /** A pen that hasn't moved for this long, ms, isn't drawing. */
        const val STILL = 1500L
    }
}
