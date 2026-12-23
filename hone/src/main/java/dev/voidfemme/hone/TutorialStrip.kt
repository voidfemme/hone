package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters
import dev.voidfemme.hone.core.apparatus.tutorial.Drawing
import dev.voidfemme.hone.core.apparatus.tutorial.Event
import dev.voidfemme.hone.core.apparatus.tutorial.Lesson
import dev.voidfemme.hone.core.apparatus.tutorial.Mark
import dev.voidfemme.hone.core.apparatus.tutorial.Stamp
import dev.voidfemme.hone.core.apparatus.tutorial.Step
import dev.voidfemme.hone.core.apparatus.tutorial.Tracker
import java.util.Locale

/**
 * The tutorial's band (voidfemme, 12/21): the lesson's name, one goal, and a
 * square for each step that fills signal red when the apparatus sees it done. Flat: paper, black
 * type, one red, square corners, no shadow. It only watches; it never moves the apparatus.
 *
 * It shows in two ways: always over the practice page ([practice]); and over any page when this
 * build has steps you haven't met or skipped (after any update to the apparatus, voidfemme 12/21),
 * with a skip word that passes them all over and takes the band away ([onDone]).
 *
 * Over a [chapter]'s page it shows that chapter instead (voidfemme, 12/22: constructions out of
 * Euclid), with a small picture of the figure: what is drawn so far in ink, this step in red.
 *
 * Everything it does is written to tutorial-log.txt in the app's files, for beta data that
 * people choose to share; nothing is sent from here.
 *
 * The host calls [poll] on its frames (and after it [note]s something only it can see).
 */
class TutorialStrip(
    context: Context,
    private val prefs: Prefs,
    val practice: Boolean,
    /** Over a construction chapter's page: that chapter's id ([Chapters]). */
    val chapter: String? = null,
    private val onDone: () -> Unit = {},
    /** Finished and put away (voidfemme, 12/22), over the practice page or a chapter's. */
    private val onClose: () -> Unit = {},
) : LinearLayout(context) {
    val tracker = if (chapter != null) Tracker(Chapters.all) else Tracker()

    companion object {
        private const val HOLD_MS = 900L
        /** As long as the notes under a chapter's instruction get. */
        private const val LONGEST_NOTE = "That circle is a different size. Undo it, set the arrow back to the first circle, and go round again."
        const val LOG_FILE = "tutorial-log.txt"
        /** Whether this build has steps you haven't met or skipped. */
        fun hasNew(prefs: Prefs): Boolean =
            Tracker().apply { load(prefs.tutorialDone, prefs.tutorialBest, prefs.tutorialSkipped) }.newSteps().isNotEmpty()
    }

    /** Where to look: the apparatus, the pivots, and mm in one workspace unit (dp). */
    var engine: () -> ApparatusEngine? = { null }
    var chain: () -> PivotChain? = { null }
    var mmPerUnit: () -> Double = { 25.4 / 160.0 }
    /** Phones without a pen (voidfemme's phone design): steps that need one use their finger wording. */
    var penSeen: () -> Boolean = { true }

    /** The circles and lines on the page, for a chapter's goals. */
    var drawing: () -> Drawing = { Drawing.NONE }
    /** A chapter is started over: what is on the page already no longer counts. */
    var onStartOver: () -> Unit = {}
    /** On to another chapter, which is another page. */
    var onChapter: (String) -> Unit = {}

    private val handler = Handler(Looper.getMainLooper())
    private val lessonName = Ui.label(context, "", 12f, bold = true)
    private val title = Ui.label(context, "", 17f, bold = true)
    private val hint = Ui.label(context, "", 14f)
    private val reading = Ui.muted(context, "", 12f)
    private val squares = Squares(context)
    private val picture = Picture(context)
    private val skip = Ui.label(context, "skip", 13f, bold = true).apply {
        setPadding(Ui.dpi(context, 12f), Ui.dpi(context, 12f), Ui.dpi(context, 4f), Ui.dpi(context, 12f))
        minHeight = Ui.dpi(context, 48f)
        gravity = Gravity.CENTER
        contentDescription = "Skip the tutorial"
    }
    /** There from the start but only shown at the end, so the words beside it never rewrap. */
    private val close = Ui.label(context, "close", 13f, bold = true).apply {
        setPadding(Ui.dpi(context, 12f), Ui.dpi(context, 12f), Ui.dpi(context, 4f), Ui.dpi(context, 12f))
        minHeight = Ui.dpi(context, 48f)
        gravity = Gravity.CENTER
        contentDescription = "Close the tutorial"
        visibility = INVISIBLE
    }
    /** The step just met stays up a moment with its square filled, then the next one shows. */
    private var showing: Step? = null
    private var holdUntil = 0L
    private var snappingShown = true

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Ui.theme.page)
        setPadding(Ui.dpi(context, 14f), Ui.dpi(context, 6f), Ui.dpi(context, 10f), Ui.dpi(context, 6f))
        if (chapter != null) tracker.load(prefs.chaptersDone, null)
        else tracker.load(prefs.tutorialDone, prefs.tutorialBest, prefs.tutorialSkipped)
        val logFile = java.io.File(context.filesDir, LOG_FILE)
        tracker.onLog = { line ->
            runCatching { logFile.appendText(java.time.Instant.now().toString() + " " + line + "\n") }
        }
        if (chapter != null) tracker.start(chapter)
        else if (practice || !tracker.resumeNew()) tracker.resume()
        tracker.onLog?.invoke(if (chapter != null) "open $chapter" else if (practice) "open practice" else "open new")
        val words = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(lessonName)
            addView(title)
            addView(hint)
            addView(reading)
        }
        if (chapter != null) addView(picture, LayoutParams(Ui.dpi(context, 116f), Ui.dpi(context, 104f)).apply { marginEnd = Ui.dpi(context, 14f) })
        addView(words, LayoutParams(0, -2, 1f))
        addView(squares, LayoutParams(-2, Ui.dpi(context, 44f)))
        if (!practice && chapter == null) {
            addView(skip, LayoutParams(-2, -2))
            skip.setOnClickListener {
                tracker.skipNew()
                prefs.tutorialSkipped = tracker.saveSkipped()
                onDone()
            }
        }
        if (practice || chapter != null) {
            addView(close, LayoutParams(-2, -2))
            close.setOnClickListener { tracker.onLog?.invoke("close ${tracker.lesson.id}"); onClose() }
        }
        // the lesson's name: on to the next lesson (round to the first after the last)
        lessonName.setOnClickListener {
            if (chapter != null) {
                onChapter((tracker.nextLesson() ?: tracker.lessons.first()).id)
                return@setOnClickListener
            }
            tracker.start((tracker.nextLesson() ?: tracker.lessons.first()).id)
            showing = null; refresh()
        }
        refresh()
    }

    /** The width and lesson the words' room was last worked out for. */
    private var roomFor: Pair<Int, Lesson>? = null

    /**
     * The band keeps one height for the whole lesson: tall enough for its longest instruction.
     * It pushes the page down, so if it grew or shrank from step to step the page would move
     * under an apparatus already set on a crossing.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val lesson = tracker.lesson
        if (roomFor != w to lesson) {
            roomFor = w to lesson
            val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            squares.measure(free, free)
            var room = w - paddingLeft - paddingRight - squares.measuredWidth
            if (chapter != null) (picture.layoutParams as LayoutParams).let { room -= it.width + it.marginEnd }
            if (skip.parent === this) { skip.measure(free, free); room -= skip.measuredWidth }
            if (close.parent === this) { close.measure(free, free); room -= close.measuredWidth }
            fun tallest(like: android.widget.TextView, texts: List<String>): Int {
                val layoutW = (room - like.paddingLeft - like.paddingRight).coerceAtLeast(1)
                return texts.maxOf { t ->
                    android.text.StaticLayout.Builder.obtain(t, 0, t.length, like.paint, layoutW)
                        .setLineSpacing(like.lineSpacingExtra, like.lineSpacingMultiplier).setIncludePad(like.includeFontPadding).build().height
                } + like.paddingTop + like.paddingBottom
            }
            hint.minimumHeight = tallest(hint, lesson.steps.map { it.hint } + listOf(doneText(lesson)))
            hint.minHeight = hint.minimumHeight
            // and a line under it for what went wrong, there from the start
            if (chapter != null) reading.minHeight = tallest(reading, listOf(LONGEST_NOTE))
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun doneText(lesson: Lesson): String = lesson.finish.orEmpty() +
        (tracker.nextLesson()?.let { " Next: ${it.title}. Tap the chapter's name." } ?: "") + " To do this one again, tap the first square."

    fun note(e: Event) { tracker.note(e); poll() }

    fun poll() {
        val e = engine() ?: return
        val saidBefore = tracker.missed
        val met = tracker.frame(e, chain(), mmPerUnit(), if (chapter != null) drawing() else Drawing.NONE)
        if (met == null) {
            if (chapter != null && (tracker.missed != saidBefore || snappingShown != e.snapping)) refresh()
            return
        }
        if (chapter != null) prefs.chaptersDone = tracker.saveDone()
        else {
            prefs.tutorialDone = tracker.saveDone()
            prefs.tutorialBest = tracker.saveBest()
        }
        showing = met
        holdUntil = System.currentTimeMillis() + HOLD_MS
        refresh()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            showing = null
            // came up for new steps: once none is left, it goes
            if (chapter != null) refresh()
            else if (!practice && tracker.newSteps().isEmpty()) onDone()
            else {
                if (!practice && tracker.lessonDone) tracker.resumeNew()
                refresh()
            }
        }, HOLD_MS)
    }

    private fun refresh() {
        val lesson = tracker.lesson
        val s = showing ?: tracker.step
        lessonName.text = lesson.title.lowercase(Locale.getDefault()) + "  ›"
        lessonName.setTextColor(Ui.theme.muted)
        skip.setTextColor(Ui.theme.text)
        close.setTextColor(Ui.theme.text)
        close.visibility = if (s == null) VISIBLE else INVISIBLE
        when {
            s == null && chapter != null -> {
                title.text = "Done"
                hint.text = doneText(lesson)
            }
            s == null -> {
                title.text = "Lesson done"
                hint.text = tracker.nextLesson()?.let { "Tap the lesson's name for the next one: ${it.title}." } ?: "Every lesson is done. Tap a square to try a goal again."
            }
            else -> {
                title.text = s.title + if (s === showing) "  ✓" else ""
                hint.text = if (s.pen && !penSeen()) s.fingerHint ?: (s.hint + " (This one needs a pen.)") else s.hint
            }
        }
        val r = s?.let { tracker.last[it.id] }
        val b = s?.let { tracker.best[it.id] }
        reading.text = if (r == null) "" else
            String.format(Locale.getDefault(), "%.1f %s · closest %.1f", r, s.readingUnit, b ?: r)
        reading.visibility = if (r == null) GONE else VISIBLE
        if (chapter != null) {
            val snaps = engine()?.snapping != false
            snappingShown = snaps
            reading.text = tracker.missed?.takeIf { showing == null } ?: if (snaps || s == null) "" else "Snapping is off, so nothing settles by itself. The snap key in the tray turns it on."
            reading.visibility = VISIBLE
            picture.lesson = lesson
            picture.step = s?.let { lesson.steps.indexOf(it) } ?: lesson.steps.size
            picture.invalidate()
        }
        squares.lesson = lesson
        squares.current = s?.id
        squares.requestLayout()
        squares.invalidate()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    /** The [Chapters] figure as it grows: ink for what is drawn, red for this step; finished, the shape is filled in. */
    private inner class Picture(c: Context) : View(c) {
        var lesson: Lesson? = null
        var step = 0
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.BUTT }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val sk = lesson?.sketch ?: return
            // the whole figure fits from the start, so nothing moves as it grows
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            fun take(x: Float, y: Float, r: Float = 0f) { x0 = minOf(x0, x - r); x1 = maxOf(x1, x + r); y0 = minOf(y0, y - r); y1 = maxOf(y1, y + r) }
            for (m in sk.marks) when (m) {
                is Mark.Circle -> take(m.c.x, m.c.y, m.r)
                is Mark.Line -> { take(m.a.x, m.a.y); take(m.b.x, m.b.y) }
                is Mark.Dot -> take(m.at.x, m.at.y)
            }
            val pad = Ui.dp(context, 4f)
            val k = minOf((width - 2 * pad) / (x1 - x0), (height - 2 * pad) / (y1 - y0))
            fun x(v: Float) = width / 2f + (v - (x0 + x1) / 2f) * k
            fun y(v: Float) = height / 2f + (v - (y0 + y1) / 2f) * k
            val done = step >= (lesson?.steps?.size ?: 0)
            if (done && sk.shape.isNotEmpty()) {
                path.reset()
                sk.shape.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.x), y(p.y)) else path.lineTo(x(p.x), y(p.y)) }
                path.close()
                pen.style = Paint.Style.FILL; pen.color = Ui.theme.signal
                canvas.drawPath(path, pen)
            }
            for (now in listOf(false, true)) for (m in sk.marks) {
                if (m.step > step || (m.step == step) != now) continue
                pen.color = if (now) Ui.theme.signal else Ui.theme.text
                pen.style = Paint.Style.STROKE
                pen.strokeWidth = Ui.dp(context, if (now) 2f else 1f)
                when (m) {
                    is Mark.Circle -> canvas.drawCircle(x(m.c.x), y(m.c.y), m.r * k, pen)
                    is Mark.Line -> canvas.drawLine(x(m.a.x), y(m.a.y), x(m.b.x), y(m.b.y), pen)
                    // only where the dot goes now
                    is Mark.Dot -> if (now) { pen.style = Paint.Style.FILL; canvas.drawCircle(x(m.at.x), y(m.at.y), Ui.dp(context, 3.5f), pen) }
                }
            }
        }
    }

    /** One square per step (filled when met, the current one ringed in red), then a stamp per finished lesson. */
    private inner class Squares(c: Context) : View(c) {
        var lesson: Lesson? = null
        var current: String? = null
        private val side = Ui.dp(c, 14f)
        private val gap = Ui.dp(c, 6f)
        private val line = Ui.dp(c, 1.5f)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = line }
        private val path = Path()

        private fun stepCount() = lesson?.steps?.size ?: 0
        private fun stampCount() = tracker.stamps().size

        override fun onMeasure(w: Int, h: Int) {
            val n = stepCount()
            val stamps = stampCount()
            val width = n * side + (n - 1).coerceAtLeast(0) * gap + if (stamps > 0) gap * 3 + stamps * (side + gap) else 0f
            setMeasuredDimension((width + Ui.dp(context, 8f)).toInt(), resolveSize(Ui.dpi(context, 44f), h))
        }

        private fun squareLeft(i: Int) = Ui.dp(context, 4f) + i * (side + gap)

        override fun onDraw(canvas: Canvas) {
            val l = lesson ?: return
            val top = (height - side) / 2f
            val ink = Ui.theme.text
            val red = Ui.theme.signal
            l.steps.forEachIndexed { i, st ->
                val x = squareLeft(i)
                val met = st.id in tracker.done
                if (met) { fill.color = red; canvas.drawRect(x, top, x + side, top + side, fill) }
                stroke.color = if (st.id == current) red else ink
                canvas.drawRect(x + line / 2, top + line / 2, x + side - line / 2, top + side - line / 2, stroke)
            }
            // the stamps: one plain shape per finished lesson, in ink
            var x = squareLeft(l.steps.size) + gap * 2
            fill.color = ink
            for (s in tracker.stamps()) {
                val cx = x + side / 2; val cy = top + side / 2
                when (s) {
                    Stamp.DOT -> canvas.drawCircle(cx, cy, side / 2, fill)
                    Stamp.RING -> { stroke.color = ink; canvas.drawCircle(cx, cy, side / 2 - line, stroke) }
                    Stamp.SQUARE -> canvas.drawRect(x, top, x + side, top + side, fill)
                    Stamp.BAR -> canvas.drawRect(x, cy - side / 6, x + side, cy + side / 6, fill)
                    Stamp.TRIANGLE -> {
                        path.reset(); path.moveTo(cx, top); path.lineTo(x + side, top + side); path.lineTo(x, top + side); path.close()
                        canvas.drawPath(path, fill)
                    }
                }
                x += side + gap
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                val l = lesson ?: return true
                val i = l.steps.indices.firstOrNull { e.x >= squareLeft(it) - gap / 2 && e.x <= squareLeft(it) + side + gap / 2 }
                if (chapter != null) {
                    // each step builds on the last: a chapter starts over from its first square or not at all
                    if (i == 0) { onStartOver(); tracker.startOver(); prefs.chaptersDone = tracker.saveDone(); showing = null; refresh() }
                } else if (i != null) { tracker.repeat(l.steps[i].id); showing = null; refresh() }
            }
            return true
        }
    }
}
