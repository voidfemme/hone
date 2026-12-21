package dev.voidfemme.hone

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
import dev.voidfemme.hone.core.Aligner
import dev.voidfemme.hone.core.Gestures
import dev.voidfemme.hone.core.Form
import dev.voidfemme.hone.core.LetterMatch
import dev.voidfemme.hone.core.LetterStatus
import dev.voidfemme.hone.core.WordAlignment
import dev.voidfemme.hone.core.WordInk
import dev.voidfemme.hone.core.WordLibrary
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkListener
import dev.voidfemme.ink.InkStroke
import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.SampleText
import dev.voidfemme.hone.core.Vec
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The starter set: write the word shown, tap Check, nudge any letter boundary
 * that's off by dragging its dot along the ink, then Accept. Accepted letters
 * are ones you've checked by eye, so the library can trust them before it knows
 * your hand. English and Russian prompts are mixed, so there's no switching.
 *
 * A line is checked word by word, in order: each word shows as soon as it's done, so
 * you can fix the first while the rest are still being worked out. The last section
 * is your return mark, drawn a few times so the document knows how you write it.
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

        /**
         * Numbers as you write them: every digit, numbers of several digits (each digit's own
         * strokes, a 4 or a 7 often two), list numbers ("1." "10."), and numbers among symbols.
         */
        val NUMBER_PROMPTS = listOf(
            "0 1 2 3 4 5 6 7 8 9",
            "1. 2. 3. 4. 5.",
            "6. 7. 8. 9. 10.",
            "11) 12) 13) 20)",
            "10 25 47 100 365",
            "7 77 777 4 44 444",
            "3.14 2.718 1,000",
            "12:30 7:45 23:59",
            "2026-12-14",
            "1st 2nd 3rd 4th",
            "(555) 123-4567",
            "1/2 3/4 5/8",
            "x = 42, y = -17",
            "1984 1066 2001",
            "$12.50 €8 ₽300 99%",
            "86 68 89 98 69",
            "№ 42, § 7, # 13",
        )
    }

    /**
     * Which prompts: words that cover every letter (0), punctuation and symbols (1),
     * sentences (2): public-domain lines and nonsense, made as you go, picked for the
     * letters and symbols your library has fewest of, numbers (3), or your return mark (4).
     */
    private var mode = 0
    private val sentences = ArrayList<String>()
    private val returnPrompt = listOf("↵")
    private val prompts: List<String> get() = when (mode) { 1 -> SYMBOL_PROMPTS; 2 -> sentences; 3 -> NUMBER_PROMPTS; 4 -> returnPrompt; else -> PROMPTS }
    private val indexKey get() = when (mode) { 1 -> "symbolPromptIndex"; 2 -> "sentenceIndex"; 3 -> "numberPromptIndex"; 4 -> "returnPromptIndex"; else -> "promptIndex" }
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
    /** Baseline, x-height and ascender lines to write against (see [GuideView]). */
    private lateinit var guides: GuideView
    private lateinit var prompt: TextView
    private lateinit var info: TextView
    private val strokes = ArrayList<InkStroke>()
    private var index = 0
    /** The words checked so far, in order, and how many there will be (0 before a Check). */
    private val checked = ArrayList<Pair<WordInk, WordAlignment>>()
    private var expected = 0
    /** Which Check is current; a Redo, Skip or new Check makes older ones stop and be ignored. */
    private val checkGen = java.util.concurrent.atomic.AtomicInteger()
    private var checking = false
    /** Accept, and the return-mark section, wait until they're done. */
    private lateinit var busy: Busy
    /** Live analysis of what you're writing (f(t), Fourier, rhythm); shown with the Analysis button. */
    private val live = LiveInk()
    private lateinit var analysis: View
    private var analysisView: AnalysisView? = null
    /** The apparatus, here a ruler: size guides on its bars, calipers over the analysis graphs. */
    private lateinit var apparatus: ApparatusLayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Perf.firstFrame(this, "samples")
        engine = Engine.get(this)
        prefs = Prefs(this)
        Ui.theme = prefs.theme
        Ui.prepare(this)
        val sp = getSharedPreferences("hone", MODE_PRIVATE)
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
        info = Ui.muted(this, "Write the word once, in your normal hand, between the guide lines (letters like a, e, o as tall as the x-height line), then tap Check. In the check view, pinch to zoom.").apply { gravity = Gravity.CENTER }
        cuts = CutView(this)
        guides = GuideView(this, Ui.dp(this, prefs.docXhDp).toFloat()).apply { visibility = if (sp.getBoolean("sampleGuides", true)) View.VISIBLE else View.GONE }
        val cover = BusyOverlay(this)
        analysis = Ui.panel(android.widget.ScrollView(this).apply {
            val p = Ui.dpi(context, 10f)
            addView(AnalysisView(context).also { it.attach(live); it.setPadding(p, p, p, p); analysisView = it })
        }).apply { visibility = if (getSharedPreferences("hone", MODE_PRIVATE).getBoolean("samplesAnalysis", false)) View.VISIBLE else View.GONE }
        // a resting palm doesn't zoom the check view or move boundaries while the pen is near
        host = PalmGuard(this).apply {
            guarding = prefs.palmGuard
            onMotion = { e -> live.feed(e) }
            addView(PaperView(context), FrameLayout.LayoutParams(-1, -1))
            addView(guides, FrameLayout.LayoutParams(-1, -1))
            addView(cuts, FrameLayout.LayoutParams(-1, -1))
            val m = Ui.dpi(context, 12f)
            addView(analysis, FrameLayout.LayoutParams(Ui.dpi(context, 340f), -2, Gravity.END or Gravity.TOP).apply { setMargins(m, m, m, m) })
            addView(cover, FrameLayout.LayoutParams(-1, -1))   // stays on top of the canvas added below
        }
        val bar = Ui.bar(this).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 2f))
            addView(Icons.button(context, "back", "Done") { finish() })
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
            val modeButtons = listOf("Words", "Punctuation & symbols", "Sentences", "Numbers", "Return ↵").map { Ui.button(context, it) {} }
            fun pick(m: Int) {
                mode = m
                getSharedPreferences("hone", MODE_PRIVATE).edit().putInt("samplesMode", m).apply()
                index = if (m == 2) sentences.lastIndex else getSharedPreferences("hone", MODE_PRIVATE).getInt(indexKey, 0) % prompts.size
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
            addView(Ui.button(context, "Guides") {
                val on = guides.visibility != View.VISIBLE
                guides.visibility = if (on) View.VISIBLE else View.GONE
                sp.edit().putBoolean("sampleGuides", on).apply()
            })
            addView(Ui.button(context, "Letters") { startActivity(android.content.Intent(this@SamplesActivity, LibraryActivity::class.java)) })
            addView(Ui.button(context, "Analysis") { b ->
                val on = analysis.visibility != View.VISIBLE
                analysis.visibility = if (on) View.VISIBLE else View.GONE
                Ui.setActive(b, on)
                getSharedPreferences("hone", MODE_PRIVATE).edit().putBoolean("samplesAnalysis", on).apply()
            }.also { Ui.setActive(it, analysis.visibility == View.VISIBLE) })
        }
        busy = Busy(cover, bar)
        val root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(HorizontalScrollView(context).apply { addView(bar) })
            addView(prompt)
            addView(info)
            addView(Ui.rule(context, heavy = true).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = Ui.dpi(context, 8f) })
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
        host.addView(c.view, 2, FrameLayout.LayoutParams(-1, -1))   // above the paper and guides, under the check view
        canvas = c
        // the apparatus over all of it: its bars carry the guides at your letter size, and read
        // the analysis graphs (or, elsewhere, a gap in x-heights) as calipers
        val xhPx = Ui.dp(this, prefs.docXhDp).toFloat()
        apparatus = ApparatusDock.attach(host).apply {
            sizeGuide = { xhPx }
            ApparatusDock.measureAnalysis(this, { analysisView }) { gap -> ApparatusDock.inLetters(gap, xhPx) }
        }
        analysisView?.onRedrawn = { apparatus.invalidate() }
        showPrompt()
    }

    private fun showPrompt() {
        prompt.text = prompts[index]
        // monospaced for symbols, so ' ` ´ and - – — look different
        prompt.typeface = if (mode == 1 || mode == 3) android.graphics.Typeface.MONOSPACE else Ui.serif
        prompt.textSize = when (mode) { 0 -> 34f; 4 -> 44f; else -> 26f }
        info.text = when (mode) {
            0 -> "Write the word, then Check."
            1 -> "Write the whole line, punctuation and all, then Check."
            3 -> "Write the numbers the way you normally would, one line, then Check."
            4 -> "Draw your return mark once (down, then left, with its arrowhead), then Check. A few of these, one at a time, teach the document how you draw it."
            else -> "Write the sentence the way you normally would, one line, then Check. Leave a clear gap between words."
        }
        val e = getSharedPreferences("hone", MODE_PRIVATE).edit().putInt(indexKey, index)
        if (mode == 2) e.putString("sentencePrompt", prompts[index])
        e.apply()
    }

    private fun clearInk() {
        checkGen.incrementAndGet()   // a Check still running stops, and its words are ignored
        checking = false
        strokes.clear()
        canvas?.clear()
        live.clear()
        cuts.clear()
        checked.clear()
        expected = 0
    }

    private fun next() {
        if (mode == 2) {
            // past the end: a new sentence, for whatever the library lacks most now
            if (index >= sentences.lastIndex) sentences.add(newSentence())
            index++
        } else if (mode != 4) index = (index + 1) % prompts.size
        clearInk()
        showPrompt()
    }

    private fun check() {
        if (strokes.isEmpty()) { info.text = if (mode == 4) "Draw the return mark first, then Check." else "Write the word first, then Check."; return }
        if (mode == 4) return checkReturn()
        val text = prompts[index]
        val snapshot = ArrayList(strokes)
        val gen = checkGen.incrementAndGet()
        checking = true
        checked.clear()
        expected = 0
        cuts.start(snapshot)
        info.text = "Checking…"
        engine.run({
            engine.alignPromptWords(snapshot, text, { checkGen.get() != gen }) { k, n, r ->
                if (checkGen.get() != gen) return@alignPromptWords
                checked.add(r)
                expected = n
                cuts.add(r.first, r.second)
                info.text = if (k + 1 < n) "Word ${k + 1} of $n is ready: you can fix its boundaries while the rest are checked."
                else summary()
            }
        }, urgent = true, name = "engine.sample_check") { res ->
            if (checkGen.get() != gen) return@run
            checking = false
            if (res.getOrNull() == null) { info.text = "Couldn't measure that. Try writing it a little bigger."; return@run }
            info.text = summary()
        }
    }

    /** What the check found, once every word is in. */
    private fun summary(): String {
        val missing = cuts.edited().flatMap { (_, a) -> a.letters.filter { it.status == LetterStatus.MISSING }.map { it.char } }
        return if (missing.isEmpty())
            "Check the colours: one per letter. Drag a dot along the ink to move a boundary (it can hop to the next stroke), then Accept."
        else "Couldn't find: ${missing.joinToString()}. Its dot sits where it should be; drag it to give it its ink, or Accept to keep the letters that were found."
    }

    /** The return-mark section: is this already taken for a return? */
    private fun checkReturn() {
        val snapshot = ArrayList(strokes)
        val xh = Ui.dp(this, prefs.docXhDp).toDouble()
        busy.run(engine, "Checking…", { engine.loadReturns(); Gestures.isReturn(snapshot, xh, engine.learnedReturns) to engine.learnedReturns.size }, name = "engine.return_check") { res ->
            val (ok, n) = res.getOrNull() ?: return@run
            info.text = (if (ok) "That already counts as a return mark. " else "That isn't taken for a return mark yet. ") +
                "Accept keeps it as one of yours ($n so far); Redo draws it again."
        }
    }

    private fun accept() {
        if (mode == 4) return acceptReturn()
        if (checking) { info.text = "Still checking word ${checked.size + 1} of ${maxOf(expected, checked.size + 1)}. Accept once it's done."; return }
        val parts = cuts.edited()
        if (parts.isEmpty()) return check()
        val text = prompts[index]
        val all = ArrayList(strokes)
        val minor = parts.map { (ink, _) -> ink.marks ?: emptyList() }
        busy.run(engine, "Saving…", {
            var n = 0
            parts.forEachIndexed { k, (ink, a) ->
                val letters = Aligner.samples(ink, a, Form.CURSIVE, "prompt", acceptWeak = true, marks = minor[k])
                // whole-word samples are single words of letters (they're for rebuilding words)
                val oneWord = a.text.isNotEmpty() && a.text.none { it.isWhitespace() || dev.voidfemme.hone.core.Letters.isSymbol(it) }
                val word = if (a.missingCount == 0 && oneWord) listOf(WordLibrary.sample(ink, a.text, "prompt", minor[k])) else emptyList()
                n += engine.addSamples(letters) + engine.addWordSamples(word)
            }
            // every accepted line is also kept whole, ink with timing and the text, for later
            val (ink, a) = if (parts.size == 1) parts[0] else Aligner.joinParts(parts, text, parts[0].first.metrics)
            engine.recordSample(text, all, a, ink)
            n
        }) { res ->
            if (mode == 2) refreshCounts()
            next()
            info.text = "Saved ${res.getOrDefault(0)} sample(s) of “$text”. Next: write it, then Check."
        }
    }

    private fun acceptReturn() {
        val snapshot = ArrayList(strokes)
        busy.run(engine, "Saving…", { engine.addReturn(snapshot) }, name = "engine.return_add") { res ->
            clearInk()
            info.text = "Kept (${res.getOrDefault(0)} of your return marks so far). Draw another, or go back to writing: a few is plenty."
        }
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        if (::host.isInitialized) (host as? PalmGuard)?.onHover(ev)
        return super.dispatchGenericMotionEvent(ev)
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
     * Size guides behind the writing area: a baseline, an x-height line and lines for
     * ascenders and descenders, at the size your document letters use (Settings). Writing
     * the same size against them each time teaches the app how big your marks are
     * relative to each other: a tall l against a short e, a descender against a baseline.
     * Drawn under the ink, and ignored by touches.
     */
    private class GuideView(context: Context, private val xh: Float) : View(context) {
        private val d = resources.displayMetrics.density
        private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.5f * d; color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.labels, 0x90) }
        private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 1f * d; color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.labels, 0x50)
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d; color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.labels, 0xa0); typeface = Ui.serif }

        override fun onDraw(c: Canvas) {
            // the lines never take more than a fifth of the height each, so they fit a small screen too
            val u = minOf(xh, height / 6f)
            val y0 = height * 0.62f
            fun line(y: Float, p: Paint, label: String) {
                c.drawLine(0f, y, width.toFloat(), y, p)
                c.drawText(label, 8 * d, y - 3 * d, text)
            }
            line(y0 - 2f * u, faint, "ascenders, capitals")
            line(y0 - u, faint, "x-height: a e o n")
            line(y0, base, "baseline")
            line(y0 + u, faint, "descenders: g y p")
        }

        override fun onTouchEvent(e: MotionEvent) = false
    }

    /**
     * The review after Check: your line scaled to fill the screen, each letter in its own
     * colour, with its dots and accents in the same colour, and a dot at every boundary.
     * Words arrive one at a time ([add]) and can be worked on as soon as they show.
     * One finger or the pen drags a boundary dot, which slides along the ink instead of
     * jumping to a nearby pass of the line, and can hop across a pen lift to the next
     * stroke. A letter that wasn't found has its dot where it should start: drag it to
     * give it ink. Two fingers pinch to zoom and pan. While a line is showing, this covers
     * the canvas; Redo clears it.
     */
    private class CutView(context: Context) : View(context) {
        /** One word of the line: its ink, text, letters (edited in place) and marks. */
        private class Part(val ink: WordInk, val text: String, val letters: MutableList<LetterMatch>, val marks: List<InkStroke>, val arc: DoubleArray)

        private val parts = ArrayList<Part>()
        /** Every stroke of the line, drawn faintly under the words as they arrive. */
        private var all: List<InkStroke> = emptyList()
        private var showing = false
        /** The boundary being dragged: (part, letter after it); candidates when dots sit on top of each other. */
        private var dragging: Pair<Int, Int>? = null
        private var stacked: List<Pair<Int, Int>> = emptyList()

        // screen = page × scale + offset
        private var scale = 1f
        private var offX = 0f
        private var offY = 0f
        private var focusX = 0f
        private var focusY = 0f

        private val d = resources.displayMetrics.density
        private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.ink, 0x70)
        }
        private val seg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 7 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.theme.text }
        private val missingDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d; color = Ui.theme.text }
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

        /** A new Check of [strokes]: the line fills the view; its words come in with [add]. */
        fun start(strokes: List<InkStroke>) {
            parts.clear(); all = strokes; showing = true; dragging = null
            setBackgroundColor(Ui.theme.page)
            fit()
            invalidate()
        }

        /** The next word of the line, checked. */
        fun add(ink: WordInk, a: WordAlignment) {
            // distance along the ink, where a pen lift costs nothing: a dot moves on to the
            // next stroke as easily as along this one
            val arc = DoubleArray(ink.size)
            for (i in 1 until ink.size) arc[i] = arc[i - 1] + if (ink.strokeStart[i]) 0.0 else ink.points[i].dist(ink.points[i - 1])
            parts.add(Part(ink, a.text, a.letters.toMutableList(), ink.marks ?: emptyList(), arc))
            invalidate()
        }

        fun clear() {
            parts.clear(); all = emptyList(); showing = false; dragging = null
            setBackgroundColor(Color.TRANSPARENT)
            invalidate()
        }

        /** Each word as you left it. */
        fun edited(): List<Pair<WordInk, WordAlignment>> = parts.map { p -> p.ink to WordAlignment(p.text, p.letters.toList(), emptyList(), 0.0) }

        /** Scale the line to fill the view, with a margin. */
        private fun fit() {
            if (all.isEmpty()) return
            if (width == 0 || height == 0) { post { fit(); invalidate() }; return }
            val b = Box.of(all.flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return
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
        private fun at(p: Part, i: Int): Pair<Float, Float> {
            val q = p.ink.points[i.coerceIn(0, p.ink.size - 1)]
            return sx(q.x) to sy(q.y)
        }

        /** Every boundary: (part, index of the letter after it), between any two letters, found or not. */
        private fun boundaries() = parts.indices.flatMap { k -> (1 until parts[k].letters.size).map { k to it } }

        /** The point a boundary sits at. */
        private fun where(b: Pair<Int, Int>) = at(parts[b.first], parts[b.first].letters[b.second].start)

        /** How far a boundary may go: from just after the start of the letter before it to just before the end of the one after. */
        private fun range(b: Pair<Int, Int>): IntRange {
            val ls = parts[b.first].letters
            val before = ls[b.second - 1]
            val after = ls[b.second]
            val lo = before.start + if (before.status == LetterStatus.MISSING) 0 else 1
            val hi = after.end - if (after.status == LetterStatus.MISSING) 0 else 1
            // a letter not found at the end of the word starts (and ends) one past its last point:
            // dragging toward it ran off the ink (the crash on Check). Only real points.
            val last = parts[b.first].ink.size - 1
            return maxOf(0, lo)..minOf(hi, last)
        }

        override fun onDraw(c: Canvas) {
            if (!showing) return
            // all of the ink in grey underneath, so a word still being checked, or a mark with no owner, still shows
            for (st in all) {
                val path = Path()
                st.points.forEachIndexed { i, q -> if (i == 0) path.moveTo(sx(q.x.toDouble()), sy(q.y.toDouble())) else path.lineTo(sx(q.x.toDouble()), sy(q.y.toDouble())) }
                c.drawPath(path, inkPaint)
            }
            var n = 0
            for (p in parts) {
                val k = p.ink
                val first = n
                p.letters.forEach { l ->
                    val col = colors[n++ % colors.size]
                    if (l.status == LetterStatus.MISSING || l.end <= l.start) return@forEach
                    val path = Path()
                    val (x0, y0) = at(p, l.start)
                    path.moveTo(x0, y0)
                    for (i in l.start + 1..minOf(l.end, k.size - 1)) { val (x, y) = at(p, i); if (k.strokeStart[i]) path.moveTo(x, y) else path.lineTo(x, y) }
                    seg.color = col
                    c.drawPath(path, seg)
                    val top = (l.start..minOf(l.end, k.size - 1)).minBy { k.points[it].y }
                    val (tx, ty) = at(p, top)
                    c.drawText(l.char.toString(), tx, ty - 14 * d, label)
                }
                // dots, crosses and accents in their letter's colour
                val owners = Aligner.markOwners(k, WordAlignment(p.text, p.letters, emptyList(), 0.0), p.marks)
                for ((i, ms) in owners) for (m in ms) {
                    seg.color = colors[(first + i) % colors.size]
                    val path = Path()
                    m.points.forEachIndexed { j, q -> if (j == 0) path.moveTo(sx(q.x.toDouble()), sy(q.y.toDouble())) else path.lineTo(sx(q.x.toDouble()), sy(q.y.toDouble())) }
                    if (m.points.size == 1) path.lineTo(sx(m.points[0].x.toDouble()) + 1, sy(m.points[0].y.toDouble()))
                    c.drawPath(path, seg)
                }
            }
            for (b in boundaries()) {
                val (x, y) = where(b)
                val l = parts[b.first].letters[b.second]
                // a letter not found yet: a ring with its letter, at the place it should start
                if (l.status == LetterStatus.MISSING) { c.drawCircle(x, y, 11 * d, missingDot); c.drawText(l.char.toString(), x + 12 * d, y + 22 * d, label) }
                else c.drawCircle(x, y, 9 * d, dot)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!showing) return false
            zoom.onTouchEvent(e)
            if (e.pointerCount > 1) { dragging = null; stacked = emptyList(); return true }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val near = boundaries().map { b -> b to where(b).let { hypot(it.first - e.x, it.second - e.y) } }.filter { it.second < 28 * d }
                    val best = near.minByOrNull { it.second }
                    // dots on top of each other (a letter that wasn't found): which one goes depends on the first move
                    stacked = if (best == null) emptyList() else near.filter { abs(it.second - best.second) < 3 * d }.map { it.first }
                    dragging = if (stacked.size == 1) stacked[0] else null
                }
                MotionEvent.ACTION_MOVE -> {
                    val px = (e.x - offX) / scale
                    val py = (e.y - offY) / scale
                    if (dragging == null && stacked.isNotEmpty()) {
                        // the one of the stacked dots that can move toward the finger
                        val p = parts[stacked[0].first]
                        val cur = p.letters[stacked[0].second].start
                        if (p.ink.size == 0) return true
                        val target = (0 until p.ink.size).minBy { j -> hypot(p.ink.points[j].x - px, p.ink.points[j].y - py) }
                        dragging = stacked.firstOrNull { b -> if (target < cur) range(b).first < cur else range(b).last > cur } ?: stacked[0]
                    }
                    val b = dragging ?: return true
                    val p = parts[b.first]
                    val r = range(b)
                    if (r.first <= r.last) {
                        val cur = p.letters[b.second].start.coerceIn(0, p.ink.size - 1)
                        // Nearest to the finger, but travelling along the ink costs half as much
                        // as crossing to another pass of the line, so the dot follows the stroke
                        // through loops and crossings instead of jumping (a pen lift costs nothing).
                        val i = r.minBy { j ->
                            val q = p.ink.points[j]
                            hypot(q.x - px, q.y - py) + 0.5 * abs(p.arc[j] - p.arc[cur])
                        }
                        p.letters[b.second - 1] = settle(p.letters[b.second - 1].copy(end = i))
                        p.letters[b.second] = settle(p.letters[b.second].copy(start = i))
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = null; stacked = emptyList() }
            }
            return true   // covers the canvas while a line is being reviewed
        }

        /** A letter given ink is found (you checked it by eye); one left with none is missing. */
        private fun settle(l: LetterMatch): LetterMatch = when {
            l.end > l.start && l.status == LetterStatus.MISSING -> l.copy(status = LetterStatus.WEAK)
            l.end <= l.start -> l.copy(status = LetterStatus.MISSING, end = l.start)
            else -> l
        }
    }
}
