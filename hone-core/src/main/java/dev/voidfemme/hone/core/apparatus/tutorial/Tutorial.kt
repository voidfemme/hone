package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import kotlin.math.abs

/**
 * The apparatus tutorial (voidfemme, 12/21): small goals on a practice page, met with the real
 * apparatus. Each step is data (a line of [Lessons]); the engine is the referee: a step's [Step.goal]
 * reads the engine's own state, and its [Step.demo] plays the gesture on a headless engine, so the
 * tests fail as soon as a step and the code stop agreeing.
 *
 * To teach a new component: add it to [Feature], then add a step that names it. The coverage
 * test fails until both are there.
 */
enum class Feature {
    UNFOLD, PAGE_WRITING, CURSOR, FLICK_HOME,
    CALIPERS, MEASURE, TYPED_WIDTH, CLOSE, RESIZE,
    TRIANGLE, COMPASS_CIRCLE, SNAP, TIP_COPY,
    WALL_ANCHOR, OUTER_FACES, WALL_ARC, TWO_WALLS, RULED_LINE, LINE_PULL,
    PIVOT_PLACE, PIVOT_MEET, COMPOUND_CURVE, APPARATUS_PIVOT,
    PIVOT_LINK, GEAR_CURVE, GEAR_SPEED, STRING_ELLIPSE,
}

/** A finished lesson's mark on the practice page's title line. */
enum class Stamp { DOT, BAR, TRIANGLE, SQUARE, RING }

/** Things a snapshot of the engine can't show: what happened since the last frame. */
sealed class Event {
    object CursorIn : Event()
    object CursorOut : Event()
    /** A line the apparatus drew ([mode] when it ended; [pivot] where the red dot was). */
    class Ink(val points: List<Vec2>, val mode: Mode, val pivot: Vec2) : Event()
    /** Compass mode: the triangle's tip drew its copy. */
    object TipCopy : Event()
    /** A line written on the page itself (not by the apparatus); the host reports it. */
    object PageStroke : Event()
    /** The calipers' width was typed in; the host reports it, with the width it asked for (workspace units). */
    class WidthTyped(val gap: Float) : Event()
    /** A leg let go of a wall; [byLine] when it was pulled by its measuring line. */
    class LetGo(val byLine: Boolean) : Event()
    /** The red dot was flicked toward the tray and the apparatus flew home. */
    object FlickHome : Event()
    /** A pen stroke rode the pivots' rails; [path] is the rails it was handed along. */
    class Ride(val path: List<Int>) : Event()
}

/** What a goal can see this frame. [mmPerUnit]: millimetres in one workspace unit (dp). */
class Observation(
    val engine: ApparatusEngine,
    val chain: PivotChain?,
    val mmPerUnit: Double,
    val events: List<Event>,
    /** The circles and lines on the page, for the chapters; empty where the host doesn't read them. */
    val drawing: Drawing = Drawing.NONE,
) {
    val mode get() = engine.mode
    inline fun <reified T : Event> any(test: (T) -> Boolean = { true }) = events.any { it is T && test(it) }
    /**
     * The calipers' reading in mm, while they measure: tip to tip, the same length the reading on
     * the measuring line shows and a typed width sets (voidfemme, 12/21: the legs read tip to tip).
     */
    val widthMm: Double? get() = caliperGap?.let { it * mmPerUnit }
    /** The calipers' width in workspace units (tip to tip), where they're heading, or null while they can't be read. */
    val caliperGap: Float? get() = if (engine.measuring) engine.tipGap(engine.targetPose()) else null
}

/** A step's own memory while it is the current step (a goal in two parts, say). Fresh for each try. */
class Memo {
    val flags = HashSet<String>()
    fun mark(flag: String) = flags.add(flag)
    fun has(flag: String) = flag in flags
    /** A number to remember from one frame to a later one (the width that was typed, say). */
    var value: Float? = null
}

/**
 * One goal. [pen]: it needs a pen (a phone without one skips it or says [fingerHint]).
 * [reading]: for a precision goal, how far off the result was (shown like a ruler's reading,
 * smaller is closer), taken on the frame the goal is met; [readingUnit] labels it.
 * [miss]: what to say when something was drawn or let go of and the goal still isn't met, or
 * null to say nothing.
 */
class Step(
    val id: String,
    val features: Set<Feature>,
    val title: String,
    val hint: String,
    val pen: Boolean = false,
    val fingerHint: String? = null,
    val reading: ((Observation) -> Double?)? = null,
    val readingUnit: String = "mm",
    val goal: (Observation, Memo) -> Boolean,
    val demo: Rig.() -> Unit,
    val miss: (Observation) -> String? = { null },
)

/**
 * [inOrder]: a construction ([Chapters]): each step builds on the one before, so it is done from
 * the start or not at all. [finish]: what to say at the end. [sketch]: its small picture.
 */
class Lesson(
    val id: String, val title: String, val stamp: Stamp, val steps: List<Step>,
    val inOrder: Boolean = false, val finish: String? = null, val sketch: Sketch? = null,
)

/** How far round [c] a line goes, in degrees (both ways add up as one turn: the most it travels either way). */
fun sweepDegrees(points: List<Vec2>, c: Vec2): Double {
    var total = 0.0
    var most = 0.0
    for ((a, b) in points.zipWithNext()) {
        if (a.distanceTo(c) < 1e-3f || b.distanceTo(c) < 1e-3f) continue
        total += angleDelta((a - c).angle(), (b - c).angle())
        most = maxOf(most, abs(total))
    }
    return Math.toDegrees(most)
}

/** The farthest any point is from the straight line through the first and last points. */
fun straightness(points: List<Vec2>): Float {
    if (points.size < 2) return 0f
    val a = points.first(); val b = points.last()
    val u = (b - a).normalized()
    if (u == Vec2.Zero) return Float.MAX_VALUE
    return points.maxOf { p -> abs((p - a).x * u.y - (p - a).y * u.x) }
}

/**
 * Follows a person through the lessons. The host calls [frame] once a frame with the engine
 * (and the pivots, if the page has them) and [note] for what only it can see; [frame] returns
 * the step that was met on that frame, if one was.
 */
class Tracker(val lessons: List<Lesson> = Lessons.all) {
    val done = LinkedHashSet<String>()
    /**
     * Steps passed over with skip (voidfemme, 12/21: after any update to the apparatus the tutorial
     * shows up, with a skip button). A step neither done nor skipped is new: a build that adds
     * steps brings the tutorial up for those.
     */
    val skipped = LinkedHashSet<String>()
    /** Every line the tutorial does, for the (voluntary) beta data: "met calipers.measure 0.42", "skip ...". */
    var onLog: ((String) -> Unit)? = null
    /** Closest reading per precision step. */
    val best = HashMap<String, Double>()
    /** The last reading, per step, for the strip to show after a lift. */
    val last = HashMap<String, Double>()

    var lesson: Lesson = lessons.first()
        private set
    /** A step asked for again (a tap on its square), even though it's done. */
    private var again: String? = null

    val step: Step? get() = again?.let { id -> lesson.steps.firstOrNull { it.id == id } } ?: lesson.steps.firstOrNull { it.id !in done }
    val lessonDone: Boolean get() = lesson.steps.all { it.id in done }
    fun stamps(): List<Stamp> = lessons.filter { l -> l.steps.all { it.id in done } }.map { it.stamp }

    /** What to say about the last try at this step, when it didn't meet the goal (see [Step.miss]). */
    var missed: String? = null
        private set
    private var linesSeen = -1
    private var heldSeen = false

    private var memo = Memo()
    private var memoFor: String? = null
    private val pending = ArrayList<Event>()

    // what the last frame saw, so changes become events
    private var lastMode: Mode? = null
    private var inkSeen = -1L
    private var tipSeen = -1L
    private var releasesSeen = -1L
    private var lineReleasesSeen = -1L
    private var flicksSeen = -1L

    fun start(lessonId: String) {
        lesson = lessons.firstOrNull { it.id == lessonId } ?: return
        again = null
        missed = null
        linesSeen = -1
        memoFor = null
        onLog?.invoke("lesson ${lesson.id}")
    }

    private val allSteps get() = lessons.flatMap { it.steps }

    /** Steps neither met nor skipped, in lesson order. */
    fun newSteps(): List<Step> = allSteps.filter { it.id !in done && it.id !in skipped }

    /** Skip: every new step is passed over (they stay on the practice page, to do any time). */
    fun skipNew() {
        val ids = newSteps().map { it.id }
        skipped += ids
        onLog?.invoke("skip " + ids.joinToString(","))
    }

    /** Opens on the first lesson with a new step in it (for the band that comes up after an update). */
    fun resumeNew(): Boolean {
        val s = newSteps().firstOrNull() ?: return false
        lesson = lessons.first { l -> l.steps.any { it.id == s.id } }
        again = null
        memoFor = null
        return true
    }

    /** Does step [id] of this lesson again, done or not. */
    fun repeat(id: String) {
        if (lesson.inOrder) return
        if (lesson.steps.any { it.id == id }) { again = id; memoFor = null; onLog?.invoke("again $id") }
    }

    /** A chapter done over from its first step (the host sees to it that the old drawing no longer counts). */
    fun startOver() {
        done -= lesson.steps.map { it.id }.toSet()
        again = null; memoFor = null; missed = null; linesSeen = -1
        onLog?.invoke("over ${lesson.id}")
    }

    /** The lesson after this one, or null at the end. */
    fun nextLesson(): Lesson? = lessons.getOrNull(lessons.indexOf(lesson) + 1)

    fun note(e: Event) { pending += e }

    fun frame(engine: ApparatusEngine, chain: PivotChain?, mmPerUnit: Double, drawing: Drawing = Drawing.NONE): Step? {
        val mode = engine.mode
        val was = lastMode
        if (was != null && was != mode) {
            if (mode == Mode.CURSOR) pending += Event.CursorIn
            if (was == Mode.CURSOR) pending += Event.CursorOut
        }
        lastMode = mode
        if (inkSeen >= 0 && engine.ink.ended != inkSeen) pending += Event.Ink(engine.ink.lastEnded, mode, engine.pivot.value)
        inkSeen = engine.ink.ended
        if (tipSeen >= 0 && engine.tipInk.ended != tipSeen) pending += Event.TipCopy
        tipSeen = engine.tipInk.ended
        if (releasesSeen >= 0 && engine.wallReleases != releasesSeen) pending += Event.LetGo(byLine = engine.lineReleases != lineReleasesSeen)
        releasesSeen = engine.wallReleases
        lineReleasesSeen = engine.lineReleases
        if (flicksSeen >= 0 && engine.homeFlicks != flicksSeen) pending += Event.FlickHome
        flicksSeen = engine.homeFlicks

        val events = pending.toList()
        pending.clear()
        // a line more on the page, or a part let go of: a try at the step
        val tried = (linesSeen >= 0 && drawing.count > linesSeen) || (heldSeen && !engine.isHeld)
        linesSeen = drawing.count
        heldSeen = engine.isHeld
        val s = step ?: return null
        if (memoFor != s.id) { memo = Memo(); memoFor = s.id }
        val o = Observation(engine, chain, mmPerUnit, events, drawing)
        if (!s.goal(o, memo)) {
            if (tried) missed = s.miss(o)
            return null
        }
        missed = null
        s.reading?.invoke(o)?.let { r ->
            last[s.id] = r
            if (r < (best[s.id] ?: Double.MAX_VALUE)) best[s.id] = r
        }
        done += s.id
        onLog?.invoke("met ${s.id}" + (s.reading?.let { _ -> last[s.id]?.let { " " + String.format(java.util.Locale.ROOT, "%.2f", it) } } ?: ""))
        again = null
        memoFor = null
        return s
    }

    // ---------- saving: two plain strings for the host's prefs ----------

    fun saveDone(): String = done.joinToString(",")
    fun saveBest(): String = best.entries.joinToString(";") { "${it.key}=${it.value}" }
    fun saveSkipped(): String = skipped.joinToString(",")

    fun load(doneText: String?, bestText: String?, skippedText: String? = null) {
        val known = lessons.flatMap { l -> l.steps.map { it.id } }.toSet()
        doneText?.split(',')?.map { it.trim() }?.filter { it in known }?.let { done += it }
        skippedText?.split(',')?.map { it.trim() }?.filter { it in known }?.let { skipped += it }
        bestText?.split(';')?.forEach { kv ->
            val (k, v) = kv.split('=', limit = 2).takeIf { it.size == 2 } ?: return@forEach
            v.toDoubleOrNull()?.let { if (k in known) best[k] = it }
        }
    }

    /** The first lesson with something left, for opening the page. */
    fun resume() {
        lesson = lessons.firstOrNull { l -> l.steps.any { it.id !in done } } ?: lessons.first()
        again = null
        memoFor = null
    }
}
