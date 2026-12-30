package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters
import dev.voidfemme.hone.core.apparatus.tutorial.Drawing
import dev.voidfemme.hone.core.apparatus.tutorial.Lesson
import dev.voidfemme.hone.core.apparatus.tutorial.Passage
import dev.voidfemme.hone.core.apparatus.tutorial.Passages
import dev.voidfemme.hone.core.apparatus.tutorial.Reckoning
import dev.voidfemme.hone.core.apparatus.tutorial.Sketch
import dev.voidfemme.hone.core.apparatus.tutorial.Step
import dev.voidfemme.hone.core.apparatus.tutorial.Tracker

/**
 * One construction out of Euclid's Elements, or a part of the calculator you draw yourself ([Reckoning]), followed on the open document: which step it is at,
 * what to say about the last try, and the figure it makes. It has no interface. Begin one with
 * [HonePage.startChapter]; [HonePage.Host.chapterChanged] says when to read it again.
 *
 * It watches the circles and lines really on the page, so a step is met when the line is there,
 * and undoing works. How far it got is kept, with the document it was done on.
 */
class Construction internal constructor(private val page: HonePage, private val prefs: Prefs, val lesson: Lesson, private val docId: String) {
    /** It is part of the calculator, whose steps are done with marks and pivots too. */
    private val reckons = lesson in Reckoning.all
    private val tracker = Tracker(if (reckons) Reckoning.all else Chapters.all)
    /** The experiments its steps count on that are off now. */
    val missing: List<Trial> get() = if (!reckons) emptyList() else NEEDS.filter { !page.settings.tries(it) }
    /** What is on the page now, by id: lines, and marks where they count. */
    private fun there(): Set<Long>? = page.drawnIds()?.let { ids -> if (reckons) ids + page.document.marks.map { it.id } else ids }

    /** The lines that were on the page before the chapter was begun; null until they have been read. */
    private var aside: Set<Long>? = null

    init {
        // saved as: the document, the steps met, the lines set aside
        val was = prefs.chapter(lesson.id)?.split('|')
        if (was != null && was.size == 3 && was[0] == docId) {
            tracker.load(was[1], null)
            aside = was[2].split(',').mapNotNullTo(HashSet()) { it.toLongOrNull() }
        }
        tracker.start(lesson.id)
    }

    val title: String get() = lesson.title
    val steps: List<Step> get() = lesson.steps
    /** The step to do now ([Step.title], [Step.hint]), or null once all are done. */
    val step: Step? get() = tracker.step
    /** Its place in [steps]; past the last one once all are done. */
    val at: Int get() = step?.let { steps.indexOf(it) } ?: steps.size
    val finished: Boolean get() = tracker.lessonDone
    /** What went wrong with the last try at this step, in a sentence; null when there is nothing to say. */
    val said: String? get() = tracker.missed
    /** What to say at the end. */
    val finish: String get() = lesson.finish.orEmpty()
    /** The figure as data: each part with the step that draws it. */
    val sketch: Sketch? get() = lesson.sketch
    /** The construction after this one, or null after the last. */
    val next: Lesson? get() = tracker.nextLesson()

    /**
     * What Euclid says about the figure as it is drawn now: each piece of text with the part of
     * the figure it is about, in [HonePage.apparatus]'s dp, where that part is on the screen now.
     * A new id is a passage that has come in; one that is missing went with its line. The host is
     * told when they come and go; when the page scrolls ([HonePage.Host.shown]) read them again.
     */
    val passages: List<Passage> get() {
        val without = aside ?: return emptyList()
        val at = page.apparatus.engine.bounds ?: return emptyList()
        return Passages.on(lesson.id, page.drawnShapes(without) ?: return emptyList(), at)
    }
    /** The circles and lines that count here, where they are on the screen now, in the apparatus's dp. */
    internal val drawn: Drawing? get() = aside?.let { page.drawnShapes(it) }

    private var passagesTold: List<String> = emptyList()
    private var passagesFor: Drawing? = null

    /** From the first step again. The drawing so far stays on the page but no longer counts. */
    fun startOver() {
        tracker.startOver()
        aside = there()
        save()
        page.host.chapterChanged()
    }

    /** Looks at the apparatus and the page as they are now. True when something here changed. */
    internal fun poll(engine: ApparatusEngine, chain: PivotChain): Boolean {
        val without = aside ?: there()?.also { aside = it; save() } ?: return false
        val shapes = page.drawnShapes(without) ?: return false
        val saidBefore = tracker.missed
        // a pivot is let go before it counts
        if (reckons && page.pivots.inHand) return false
        val met = tracker.frame(engine, chain, page.mmPerPx() * page.activity.resources.displayMetrics.density, if (reckons) shapes.marked(page.marks.places(without)) else shapes)
        if (met != null) save()
        var words = false
        if (shapes !== passagesFor) {
            passagesFor = shapes
            val ids = passages.map { it.id }
            words = ids != passagesTold
            passagesTold = ids
        }
        return met != null || tracker.missed != saidBefore || words
    }

    private fun save() {
        prefs.setChapter(lesson.id, listOf(docId, steps.map { it.id }.filter { it in tracker.done }.joinToString(","), aside.orEmpty().joinToString(",")).joinToString("|"))
    }

    companion object {
        /** Every construction there is, in order. */
        val all: List<Lesson> get() = Chapters.all
        /** The calculator you draw yourself, in order. */
        val reckoning: List<Lesson> get() = Reckoning.all
        private val NEEDS = listOf(Trial.MARKS, Trial.RULER, Trial.LEVEL, Trial.PIN, Trial.ONE)
    }
}
