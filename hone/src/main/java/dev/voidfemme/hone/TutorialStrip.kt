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
import dev.voidfemme.hone.core.apparatus.tutorial.Event
import dev.voidfemme.hone.core.apparatus.tutorial.Lesson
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
 * Everything it does is written to tutorial-log.txt in the app's files, for beta data that
 * people choose to share; nothing is sent from here.
 *
 * The host calls [poll] on its frames (and after it [note]s something only it can see).
 */
class TutorialStrip(
    context: Context,
    private val prefs: Prefs,
    val practice: Boolean,
    private val onDone: () -> Unit = {},
) : LinearLayout(context) {
    val tracker = Tracker()

    companion object {
        private const val HOLD_MS = 900L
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

    private val handler = Handler(Looper.getMainLooper())
    private val lessonName = Ui.label(context, "", 12f, bold = true)
    private val title = Ui.label(context, "", 17f, bold = true)
    private val hint = Ui.label(context, "", 14f)
    private val reading = Ui.muted(context, "", 12f)
    private val squares = Squares(context)
    private val skip = Ui.label(context, "skip", 13f, bold = true).apply {
        setPadding(Ui.dpi(context, 12f), Ui.dpi(context, 12f), Ui.dpi(context, 4f), Ui.dpi(context, 12f))
        minHeight = Ui.dpi(context, 48f)
        gravity = Gravity.CENTER
        contentDescription = "Skip the tutorial"
    }
    /** The step just met stays up a moment with its square filled, then the next one shows. */
    private var showing: Step? = null
    private var holdUntil = 0L

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Ui.theme.page)
        setPadding(Ui.dpi(context, 14f), Ui.dpi(context, 6f), Ui.dpi(context, 10f), Ui.dpi(context, 6f))
        tracker.load(prefs.tutorialDone, prefs.tutorialBest, prefs.tutorialSkipped)
        val logFile = java.io.File(context.filesDir, LOG_FILE)
        tracker.onLog = { line ->
            runCatching { logFile.appendText(java.time.Instant.now().toString() + " " + line + "\n") }
        }
        if (practice || !tracker.resumeNew()) tracker.resume()
        tracker.onLog?.invoke(if (practice) "open practice" else "open new")
        val words = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(lessonName)
            addView(title)
            addView(hint)
            addView(reading)
        }
        addView(words, LayoutParams(0, -2, 1f))
        addView(squares, LayoutParams(-2, Ui.dpi(context, 44f)))
        if (!practice) {
            addView(skip, LayoutParams(-2, -2))
            skip.setOnClickListener {
                tracker.skipNew()
                prefs.tutorialSkipped = tracker.saveSkipped()
                onDone()
            }
        }
        // the lesson's name: on to the next lesson (round to the first after the last)
        lessonName.setOnClickListener {
            tracker.start((tracker.nextLesson() ?: tracker.lessons.first()).id)
            showing = null; refresh()
        }
        refresh()
    }

    fun note(e: Event) { tracker.note(e); poll() }

    fun poll() {
        val e = engine() ?: return
        val met = tracker.frame(e, chain(), mmPerUnit()) ?: return
        prefs.tutorialDone = tracker.saveDone()
        prefs.tutorialBest = tracker.saveBest()
        showing = met
        holdUntil = System.currentTimeMillis() + HOLD_MS
        refresh()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            showing = null
            // came up for new steps: once none is left, it goes
            if (!practice && tracker.newSteps().isEmpty()) onDone()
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
        when {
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
        squares.lesson = lesson
        squares.current = s?.id
        squares.requestLayout()
        squares.invalidate()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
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
                if (i != null) { tracker.repeat(l.steps[i].id); showing = null; refresh() }
            }
            return true
        }
    }
}
