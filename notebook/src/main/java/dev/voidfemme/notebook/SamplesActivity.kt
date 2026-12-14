package dev.voidfemme.notebook

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import dev.voidfemme.hand.Aligner
import dev.voidfemme.hand.Form
import dev.voidfemme.hand.LetterMatch
import dev.voidfemme.hand.LetterStatus
import dev.voidfemme.hand.WordAlignment
import dev.voidfemme.hand.WordInk
import dev.voidfemme.hand.WordLibrary
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkListener
import dev.voidfemme.ink.InkStroke
import dev.voidfemme.hand.Box
import dev.voidfemme.hand.SampleText
import dev.voidfemme.hand.Vec
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The starter set: write the word shown, tap Check, nudge any letter boundary
 * that's off by dragging its dot along the ink, then Accept. Accepted letters
 * are ones you've checked by eye, so the library can trust them before it knows
 * your hand. English and Russian prompts are mixed, so there's no switching.
 */
class SamplesActivity : ComponentActivity() {

    companion object {
        /** Every lowercase letter of both alphabets, plus joins worth having (о→л, о→м, в→я...). */
        val PROMPTS = listOf(
            "minimum", "молоко", "the", "что", "quick", "съешь", "brown", "мягких", "fox", "французских",
            "jumps", "булок", "over", "выпей", "lazy", "чаю", "dog", "щука", "hello", "жизнь",
            "awkward", "олень", "pajamas", "ёлка", "rhythm", "ящик", "vexing", "шум", "jinx", "эхо",
            "quiz", "цвет", "bevy", "фильм", "glyph", "объём", "and", "вяз", "with", "мама",
            "zebra", "лампа", "kayak", "тишина", "fuzzy", "мыло", "sixth", "привет", "own", "домой",
        )

        /**
         * Lines with every punctuation mark of English and Russian and the symbols of code
         * and maths, in context (after words, inside brackets, between numbers), so each is
         * learned where it really sits. Short enough to write on one line.
         */
        val SYMBOL_PROMPTS = listOf(
            "Hello, world! How are you?",
            "Привет, мир! Как дела?",
            "«Да», — сказал он. „Нет“…",
            "“Quotes,” ‘single’, 'plain'",
            "and \"double\": fine.",
            "Wait... really?! ¿Sí? ¡Sí!",
            "print(\"x = 1\");",
            "if (a <= b) { c++; }",
            "a[i] = b * 2 + c / 3 - 4;",
            "x² + y³ = r¹ · 2",
            "#include <stdio.h> @user",
            "$5.99 & 10% off",
            "€3, £2, ₽100",
            "50°C ± 2 ≈ 48–52",
            "№ 7, § 3: ok; next — go",
            "~/notes_2026.md | less",
            "C:\\path\\to\\file",
            "3 × 4 ÷ 2 ≠ 5 → ∞",
            "a ≤ b ≥ c, x ← y ↑ ↓",
            "√2, π, ∑, ∫, ∆, Δ",
            "f(x) = {1; 2} ^ n",
            "`code` and ´accent´",
            "‹one› ‚low‘ hy‐phen − 1",
            "Ёлки-палки, ура!",
            "Съешь же ещё этих булок,",
            "да выпей чаю.",
            "The quick brown fox.",
            "0 1 2 3 4 5 6 7 8 9",
        )
    }

    /**
     * Which prompts: words that cover every letter (0), punctuation and symbols (1), or
     * sentences (2): public-domain lines and nonsense, made as you go, picked for the
     * letters and symbols your library has fewest of.
     */
    private var mode = 0
    private val symbols get() = mode == 1
    private val sentences = ArrayList<String>()
    private val prompts: List<String> get() = when (mode) { 1 -> SYMBOL_PROMPTS; 2 -> sentences; else -> PROMPTS }
    private val indexKey get() = when (mode) { 1 -> "symbolPromptIndex"; 2 -> "sentenceIndex"; else -> "promptIndex" }
    /** How many samples the library has of each letter and symbol (to pick sentences by). */
    private var counts: Map<String, Int> = emptyMap()
    private val rnd = kotlin.random.Random(System.currentTimeMillis())

    private fun refreshCounts() = engine.run({ engine.libraryStats() }, name = "engine.library_stats") { r -> r.getOrNull()?.let { counts = it } }

    /** A new sentence, for what the library lacks most. */
    private fun newSentence(): String = SampleText.next(rnd, { c -> counts[c.toString()] ?: 0 }, sentences.takeLast(12))

    private lateinit var engine: Engine
    private lateinit var prefs: Prefs
    private var canvas: InkCanvas? = null
    private lateinit var host: FrameLayout
    private lateinit var cuts: CutView
    private lateinit var prompt: TextView
    private lateinit var info: TextView
    private val strokes = ArrayList<InkStroke>()
    private var index = 0
    private var current: Pair<WordInk, WordAlignment>? = null
    /** One Check or Accept at a time; the buttons wait until it's done. */
    private lateinit var busy: Busy

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Perf.firstFrame(this, "samples")
        engine = Engine.get(this)
        prefs = Prefs(this)
        Ui.theme = prefs.theme
        val sp = getSharedPreferences("notebook", MODE_PRIVATE)
        mode = sp.getInt("samplesMode", if (sp.getBoolean("symbolPrompts", false)) 1 else 0)
        sp.getString("sentencePrompt", null)?.let { sentences.add(it) }
        if (sentences.isEmpty()) sentences.add(SampleText.next(rnd, { 0 }))
        refreshCounts()
        index = if (mode == 2) sentences.lastIndex else sp.getInt(indexKey, 0) % prompts.size

        prompt = TextView(this).apply {
            textSize = 34f; gravity = Gravity.CENTER; setTextColor(Ui.theme.text)
            typeface = Ui.serif
            setPadding(0, Ui.dpi(context, 10f), 0, 0)
        }
        info = Ui.muted(this, "Write the word once, in your normal hand, then tap Check. In the check view, pinch to zoom.").apply { gravity = Gravity.CENTER }
        cuts = CutView(this)
        val cover = BusyOverlay(this)
        host = FrameLayout(this).apply {
            addView(PaperView(context), FrameLayout.LayoutParams(-1, -1))
            addView(cuts, FrameLayout.LayoutParams(-1, -1))
            addView(cover, FrameLayout.LayoutParams(-1, -1))   // stays on top of the canvas added below
        }
        val bar = Ui.bar(this).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 2f))
            addView(Ui.button(context, "‹ Done") { finish() })
            addView(Ui.divider(context))
            addView(Ui.button(context, "Check") { check() })
            addView(Ui.button(context, "Accept") { accept() })
            addView(Ui.button(context, "Redo") { clearInk() })
            addView(Ui.button(context, "Skip") { next() })
            addView(Ui.button(context, "Back") {
                if (mode == 2) { index = maxOf(0, index - 1); clearInk(); showPrompt() }
                else { index = (index - 2 + prompts.size) % prompts.size; next() }
            })
            addView(Ui.divider(context))
            val modeButtons = listOf("Words", "Punctuation & symbols", "Sentences").map { Ui.button(context, it) {} }
            fun pick(m: Int) {
                mode = m
                getSharedPreferences("notebook", MODE_PRIVATE).edit().putInt("samplesMode", m).apply()
                index = if (m == 2) sentences.lastIndex else getSharedPreferences("notebook", MODE_PRIVATE).getInt(indexKey, 0) % prompts.size
                modeButtons.forEachIndexed { i, b -> Ui.setActive(b, i == m) }
                if (m == 2) refreshCounts()
                clearInk(); showPrompt()
            }
            modeButtons.forEachIndexed { i, b ->
                b.setOnClickListener { Perf.input("tap", "button" to b.text.toString()); pick(i) }
                Ui.setActive(b, i == mode)
            }
            addView(Ui.segment(context, *modeButtons.toTypedArray()))
            addView(Ui.divider(context))
            addView(Ui.button(context, "Letters") { startActivity(android.content.Intent(this@SamplesActivity, LibraryActivity::class.java)) })
        }
        busy = Busy(cover, bar)
        val root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(HorizontalScrollView(context).apply { addView(bar) })
            addView(prompt)
            addView(info)
            addView(host, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)

        val c = InkCanvas.backends[prefs.backend.coerceIn(0, InkCanvas.backends.lastIndex)].second(this)
        c.view.setBackgroundColor(Color.TRANSPARENT)
        c.color = Ui.theme.ink
        c.strokeWidth = Ui.dp(this, prefs.strokeWidthDp)
        c.drawWithFinger = false
        c.listener = InkListener { s -> strokes.add(s); cuts.clear() }
        host.addView(c.view, 1, FrameLayout.LayoutParams(-1, -1))   // above the paper, under the check view
        canvas = c
        showPrompt()
    }

    private fun showPrompt() {
        prompt.text = prompts[index]
        // monospaced for symbols, so ' ` ´ and - – — look different
        prompt.typeface = if (mode != 0) android.graphics.Typeface.MONOSPACE else Ui.serif
        prompt.textSize = if (mode != 0) 26f else 34f
        info.text = when (mode) {
            0 -> "Write the word, then Check."
            1 -> "Write the whole line, punctuation and all, then Check."
            else -> "Write the sentence the way you normally would, one line, then Check. Leave a clear gap between words."
        }
        val e = getSharedPreferences("notebook", MODE_PRIVATE).edit().putInt(indexKey, index)
        if (mode == 2) e.putString("sentencePrompt", prompts[index])
        e.apply()
    }

    private fun clearInk() {
        strokes.clear()
        canvas?.clear()
        cuts.clear()
        current = null
    }

    private fun next() {
        if (mode == 2) {
            // past the end: a new sentence, for whatever the library lacks most now
            if (index >= sentences.lastIndex) sentences.add(newSentence())
            index++
        } else index = (index + 1) % prompts.size
        clearInk()
        showPrompt()
    }

    private fun check() {
        if (strokes.isEmpty()) { info.text = "Write the word first, then Check."; return }
        val text = prompts[index]
        val snapshot = ArrayList(strokes)
        busy.run(engine, "Checking…", { engine.alignPrompt(snapshot, text) }, name = "engine.sample_check") { res ->
            val r = res.getOrNull()
            if (r == null) { info.text = "Couldn't measure that. Try writing it a little bigger."; return@run }
            current = r
            cuts.show(r.first, r.second, engine.lastPromptMinor)
            val missing = r.second.letters.filter { it.status == LetterStatus.MISSING }.map { it.char }
            info.text = if (missing.isEmpty())
                "Check the colours: one per letter. Drag a dot along the ink to move a boundary, then Accept."
            else "Couldn't find: ${missing.joinToString()}. Redo, or Accept to keep the letters that were found."
        }
    }

    private fun accept() {
        val (ink, a0) = current ?: return check()
        val a = cuts.edited() ?: a0
        val text = prompts[index]
        busy.run(engine, "Saving…", {
            val letters = Aligner.samples(ink, a, Form.CURSIVE, "prompt", acceptWeak = true, marks = engine.lastPromptMinor)
            // whole-word samples are single words of letters (they're for rebuilding words)
            val oneWord = text.none { it.isWhitespace() || dev.voidfemme.hand.Letters.isSymbol(it) }
            val word = if (a.missingCount == 0 && oneWord) listOf(WordLibrary.sample(ink, text, "prompt", engine.lastPromptMinor)) else emptyList()
            // every accepted line is also kept whole, ink with timing and the text, for later
            engine.recordSample(text, ArrayList(strokes), a, ink)
            engine.addSamples(letters) + engine.addWordSamples(word)
        }) { res ->
            if (mode == 2) refreshCounts()
            next()
            info.text = "Saved ${res.getOrDefault(0)} sample(s) of “$text”. Next: write the word, then Check."
        }
    }

    override fun onResume() {
        super.onResume()
        Perf.resumed()
    }

    override fun onPause() {
        super.onPause()
        engine.flush()   // samples learned here, waiting to be written
        Perf.paused()
    }

    override fun onDestroy() {
        canvas?.release()
        super.onDestroy()
    }

    /**
     * The review after Check: your word scaled to fill the screen, each letter in its
     * own colour, with its dots and accents in the same colour, and a dot at every
     * boundary. One finger or the pen drags a boundary dot, which slides along the ink
     * instead of jumping to a nearby pass of the line. Two fingers pinch to zoom and
     * pan. While a word is showing, this covers the canvas; Redo clears it.
     */
    private class CutView(context: Context) : View(context) {
        private var ink: WordInk? = null
        private var letters: MutableList<LetterMatch> = ArrayList()
        private var text = ""
        private var marks: List<InkStroke> = emptyList()
        /** Distance along the ink to each point, in page px (pen lifts count as distance too). */
        private var arc = DoubleArray(0)
        private var dragging = -1

        // screen = page × scale + offset
        private var scale = 1f
        private var offX = 0f
        private var offY = 0f
        private var focusX = 0f
        private var focusY = 0f

        private val d = resources.displayMetrics.density
        private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = dev.voidfemme.hand.HexColor.withAlpha(Ui.theme.ink, 0x70)
        }
        private val seg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 7 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.theme.text }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18 * d; color = Ui.theme.text }
        private val colors = intArrayOf(Color.argb(150, 230, 80, 80), Color.argb(150, 60, 150, 230), Color.argb(150, 60, 180, 90), Color.argb(150, 200, 140, 30))

        private val zoom = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(det: ScaleGestureDetector): Boolean {
                focusX = det.focusX; focusY = det.focusY
                return true
            }

            override fun onScale(det: ScaleGestureDetector): Boolean {
                // pan with the fingers' midpoint, then zoom around it
                offX += det.focusX - focusX; offY += det.focusY - focusY
                focusX = det.focusX; focusY = det.focusY
                val next = (scale * det.scaleFactor).coerceIn(0.3f, 60f)
                val k = next / scale
                offX = det.focusX - (det.focusX - offX) * k
                offY = det.focusY - (det.focusY - offY) * k
                scale = next
                invalidate()
                return true
            }
        })

        fun show(ink: WordInk, a: WordAlignment, marks: List<InkStroke>) {
            this.ink = ink; this.marks = marks; letters = a.letters.toMutableList(); text = a.text
            arc = DoubleArray(ink.size)
            for (i in 1 until ink.size) arc[i] = arc[i - 1] + ink.points[i].dist(ink.points[i - 1])
            setBackgroundColor(Ui.theme.page)
            fit()
            invalidate()
        }

        fun clear() {
            ink = null; letters.clear(); marks = emptyList()
            setBackgroundColor(Color.TRANSPARENT)
            invalidate()
        }

        fun edited(): WordAlignment? = if (ink == null) null else WordAlignment(text, letters.toList(), emptyList(), 0.0)

        /** Scale the word to fill the view, with a margin. */
        private fun fit() {
            val k = ink ?: return
            if (width == 0 || height == 0) { post { fit(); invalidate() }; return }
            val b = Box.of(k.points + marks.flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return
            val margin = 48 * d
            scale = minOf(
                (width - 2 * margin) / b.width.toFloat().coerceAtLeast(1f),
                (height - 2 * margin) / b.height.toFloat().coerceAtLeast(1f),
            )
            offX = (width - b.width.toFloat() * scale) / 2 - b.minX.toFloat() * scale
            offY = (height - b.height.toFloat() * scale) / 2 - b.minY.toFloat() * scale
        }

        private fun sx(x: Double) = (x * scale + offX).toFloat()
        private fun sy(y: Double) = (y * scale + offY).toFloat()
        private fun at(i: Int): Pair<Float, Float> {
            val p = ink!!.points[i.coerceIn(0, ink!!.size - 1)]
            return sx(p.x) to sy(p.y)
        }

        /** Boundaries between consecutive found letters: index into [letters] of the letter after. */
        private fun boundaries() = (1 until letters.size).filter {
            letters[it].status != LetterStatus.MISSING && letters[it - 1].status != LetterStatus.MISSING
        }

        override fun onDraw(c: Canvas) {
            val k = ink ?: return
            // all of the ink in grey underneath, so a mark with no owner still shows
            var path = Path()
            for (i in 0 until k.size) {
                val (x, y) = at(i)
                if (i == 0 || k.strokeStart[i]) { if (i > 0) c.drawPath(path, inkPaint); path = Path(); path.moveTo(x, y) } else path.lineTo(x, y)
            }
            c.drawPath(path, inkPaint)

            letters.forEachIndexed { n, l ->
                if (l.status == LetterStatus.MISSING || l.end <= l.start) return@forEachIndexed
                val p = Path()
                val (x0, y0) = at(l.start)
                p.moveTo(x0, y0)
                for (i in l.start + 1..minOf(l.end, k.size - 1)) { val (x, y) = at(i); if (k.strokeStart[i]) p.moveTo(x, y) else p.lineTo(x, y) }
                seg.color = colors[n % colors.size]
                c.drawPath(p, seg)
                val top = (l.start..minOf(l.end, k.size - 1)).minBy { k.points[it].y }
                val (tx, ty) = at(top)
                c.drawText(l.char.toString(), tx, ty - 14 * d, label)
            }

            // dots, crosses and accents in their letter's colour
            val owners = Aligner.markOwners(k, WordAlignment(text, letters, emptyList(), 0.0), marks)
            for ((n, ms) in owners) for (m in ms) {
                seg.color = colors[n % colors.size]
                val p = Path()
                m.points.forEachIndexed { i, q -> if (i == 0) p.moveTo(sx(q.x.toDouble()), sy(q.y.toDouble())) else p.lineTo(sx(q.x.toDouble()), sy(q.y.toDouble())) }
                if (m.points.size == 1) p.lineTo(sx(m.points[0].x.toDouble()) + 1, sy(m.points[0].y.toDouble()))
                c.drawPath(p, seg)
            }

            for (b in boundaries()) { val (x, y) = at(letters[b].start); c.drawCircle(x, y, 9 * d, dot) }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val k = ink ?: return false
            zoom.onTouchEvent(e)
            if (e.pointerCount > 1) { dragging = -1; return true }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = boundaries().minByOrNull { b -> at(letters[b].start).let { hypot(it.first - e.x, it.second - e.y) } }
                        ?.takeIf { b -> at(letters[b].start).let { hypot(it.first - e.x, it.second - e.y) } < 28 * d } ?: -1
                }
                MotionEvent.ACTION_MOVE -> if (dragging >= 0) {
                    val lo = letters[dragging - 1].start + 1
                    val hi = letters[dragging].end - 1
                    if (lo <= hi) {
                        val cur = letters[dragging].start
                        val px = (e.x - offX) / scale
                        val py = (e.y - offY) / scale
                        // Nearest to the finger, but travelling along the ink costs half as much
                        // as crossing to another pass of the line, so the dot follows the stroke
                        // through loops and crossings instead of jumping.
                        val i = (lo..hi).minBy { j ->
                            val p = k.points[j]
                            hypot(p.x - px, p.y - py) + 0.5 * abs(arc[j] - arc[cur])
                        }
                        letters[dragging - 1] = letters[dragging - 1].copy(end = i)
                        letters[dragging] = letters[dragging].copy(start = i)
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = -1
            }
            return true   // covers the canvas while a word is being reviewed
        }
    }
}
