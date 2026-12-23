package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.tutorial.Event
import dev.voidfemme.hone.core.apparatus.tutorial.Lesson
import dev.voidfemme.hone.core.apparatus.tutorial.Lessons
import dev.voidfemme.hone.core.apparatus.tutorial.Step
import dev.voidfemme.hone.core.apparatus.tutorial.Tracker
import java.util.Locale

/**
 * One practice lesson with the apparatus and the pivots. The engine itself says when a step is
 * met; here is only which step it is at. Any step can be gone back to or passed over. It has no
 * interface: begin one with [HonePage.startPractice]; [HonePage.Host.chapterChanged] says when to read it again.
 */
class LessonRun internal constructor(private val page: HonePage, private val prefs: Prefs, val lesson: Lesson) {
    private val tracker = Tracker(Lessons.all).apply { load(prefs.lessonsDone, prefs.lessonsBest); start(lesson.id) }
    val steps: List<Step> get() = lesson.steps
    /** The step it is at, from 0; past the last one at the end. */
    var at = steps.indexOfFirst { it.id !in tracker.done }.coerceAtLeast(0)
        private set
    val step: Step? get() = steps.getOrNull(at)
    val said: String? get() = tracker.missed
    /** How close the last measured try came: "0.4 mm off", and the best so far. */
    var reading: String? = null
        private set
    val next: Lesson? get() = Lessons.all.getOrNull(Lessons.all.indexOf(lesson) + 1)

    init { go(at) }

    fun go(to: Int) {
        at = to.coerceIn(0, steps.size)
        step?.let { tracker.repeat(it.id) }
    }

    internal fun note(e: Event) = tracker.note(e)

    /** Looks at the instruments as they are now. True when something here changed. */
    internal fun poll(engine: ApparatusEngine, chain: PivotChain): Boolean {
        if (step == null) return false
        val was = tracker.missed
        val met = tracker.frame(engine, chain, page.mmPerPx() * page.activity.resources.displayMetrics.density) ?: return tracker.missed != was
        fun f(v: Double?) = String.format(Locale.ROOT, "%.1f", v ?: 0.0)
        reading = met.reading?.let { "${f(tracker.last[met.id])} ${met.readingUnit}${if (met.readingUnit == "mm") " off" else ""}; the closest so far is ${f(tracker.best[met.id])}" }
        prefs.lessonsDone = tracker.saveDone(); prefs.lessonsBest = tracker.saveBest()
        go(at + 1)
        return true
    }

    companion object {
        val all: List<Lesson> get() = Lessons.all
        /** How many of [lesson]'s steps have been done. */
        fun done(prefs: Prefs, lesson: Lesson): Int { val d = prefs.lessonsDone.orEmpty().split(',').toSet(); return lesson.steps.count { it.id in d } }
    }
}
