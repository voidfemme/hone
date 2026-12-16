package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import dev.voidfemme.hone.core.LetterSample
import dev.voidfemme.hone.core.Script
import dev.voidfemme.hone.core.Template
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.WordSample
import kotlin.math.hypot

/**
 * Your letters and words. Letters: every averaged form in a grid; tap one to see the
 * samples behind it, drawn over each other with the average in bold, each labelled with
 * the word it came from, so a letter cut out of the wrong place is easy to spot. Words:
 * the whole words you've written often, the same way.
 *
 * Long-press anywhere in a grid to edit: each form gets a red × in its corner to delete
 * it (Undo brings it back), and among one letter's samples you can tap several and Merge
 * them into one. Bad samples skew the average and can throw off how other words get
 * split, so this is where to weed them out.
 */
class LibraryActivity : ComponentActivity() {

    private lateinit var engine: Engine
    private lateinit var header: TextView
    private lateinit var grid: GlyphGrid
    private lateinit var busy: Busy
    private lateinit var mergeButton: View
    private lateinit var undoButton: View
    private lateinit var deleteAllButton: View
    private lateinit var doneButton: View
    private lateinit var lookButton: View

    private enum class Screen { LETTERS, LETTER, WORDS, WORD }
    private var screen = Screen.LETTERS
    /** The letter or word on show (LETTER, WORD). */
    private var showing: String? = null
    private var templates: List<Template> = emptyList()
    private var samples: List<LetterSample> = emptyList()
    private var wordForms: List<Pair<String, Int>> = emptyList()
    private var wordSamples: List<WordSample> = emptyList()
    /** What the last delete took, for Undo. */
    private var undoLetters: List<LetterSample> = emptyList()
    private var undoWords: List<WordSample> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Perf.firstFrame(this, "letters")
        engine = Engine.get(this)
        Ui.theme = Prefs(this).theme
        header = Ui.label(this, "", 18f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 16f), Ui.dpi(context, 8f), 0, Ui.dpi(context, 4f)) }
        grid = GlyphGrid(this)
        val bar = Ui.bar(this).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 2f))
            addView(Ui.button(context, "‹ Back") { if (grid.editing) stopEditing() else if (screen == Screen.LETTER) showLetters() else if (screen == Screen.WORD) showWords() else finish() })
            addView(Ui.divider(context))
            addView(Ui.button(context, "Letters") { showLetters() })
            addView(Ui.button(context, "Words") { showWords() })
            addView(Ui.divider(context))
            mergeButton = Ui.button(context, "Merge selected") { mergeSelected() }.also { addView(it) }
            undoButton = Ui.button(context, "Undo delete") { undoDelete() }.also { addView(it) }
            deleteAllButton = Ui.button(context, "Delete all of this letter…") { deleteAllShown() }.also { addView(it) }
            lookButton = Ui.button(context, "Looks like…") { askLookAlike() }.also { addView(it) }
            doneButton = Ui.button(context, "Done editing") { stopEditing() }.also { addView(it) }
        }
        val cover = BusyOverlay(this)
        busy = Busy(cover, bar)
        val root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(HorizontalScrollView(context).apply { addView(bar) })
            addView(header)
            addView(FrameLayout(context).apply {
                addView(PaperView(context), FrameLayout.LayoutParams(-1, -1))
                addView(ScrollView(context).apply {
                    addView(grid)
                }, FrameLayout.LayoutParams(-1, -1))
                addView(cover, FrameLayout.LayoutParams(-1, -1))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
        grid.onLongPress = { startEditing() }
        grid.onDelete = { i -> deleteAt(i) }
        showLetters()
    }

    /** Which buttons make sense where. */
    private fun buttons() {
        mergeButton.visibility = if (screen == Screen.LETTER && grid.editing) View.VISIBLE else View.GONE
        Ui.setActive(mergeButton as TextView, grid.selected.size >= 2)
        undoButton.visibility = if (undoLetters.isNotEmpty() || undoWords.isNotEmpty()) View.VISIBLE else View.GONE
        deleteAllButton.visibility = if (screen == Screen.LETTER) View.VISIBLE else View.GONE
        lookButton.visibility = if (screen == Screen.LETTER && !grid.editing) View.VISIBLE else View.GONE
        doneButton.visibility = if (grid.editing) View.VISIBLE else View.GONE
    }

    private fun startEditing() {
        grid.editing = true
        grid.selected = emptySet()
        header.text = when (screen) {
            Screen.LETTER -> "Editing “$showing”: tap × to delete a sample. Tap samples to select them, then Merge selected to make them one."
            Screen.LETTERS -> "Editing: tap × to delete a form and every sample it was averaged from."
            Screen.WORDS -> "Editing: tap × to delete every sample of a word."
            Screen.WORD -> "Editing “$showing”: tap × to delete a sample."
        }
        buttons()
    }

    private fun stopEditing() {
        grid.editing = false
        grid.selected = emptySet()
        when (screen) {
            Screen.LETTERS -> showLetters()
            Screen.LETTER -> showLetter(showing ?: return showLetters())
            Screen.WORDS -> showWords()
            Screen.WORD -> showWord(showing ?: return showWords())
        }
    }

    // ---------------- letters ----------------

    private fun showLetters() {
        screen = Screen.LETTERS; showing = null
        grid.editing = false; grid.selected = emptySet(); grid.wide = false
        busy.run(engine, "Loading your letters…", { engine.templates() }, name = "engine.letters") { res ->
            // grouped by alphabet (Latin, Cyrillic, digits, marks), each letter's forms together
            templates = res.getOrNull().orEmpty().sortedWith(compareBy({ groupOf(it.char) }, { it.char }, { -it.count }))
            header.text = if (templates.isEmpty()) "No letters yet. The Samples screen is the quickest way to start."
            else "Your averages (${templates.size} forms), by alphabet. Tap one to see its samples and what it looks like; long-press to edit."
            grid.firstDeletable = 0
            grid.cells = templates.map { t -> GlyphGrid.Cell("${t.char} ×${t.count}", listOf(t.points) + t.marks, emptyList(), tagOf(t.char)) }
            grid.onTap = { i -> if (!grid.editing) templates.getOrNull(i)?.let { showLetter(it.char) } }
            buttons()
        }
    }

    private fun showLetter(char: String) {
        screen = Screen.LETTER; showing = char
        grid.wide = false
        busy.run(engine, "Loading “$char”…", { Triple(engine.samplesOf(char), engine.templates().filter { it.char == char }, engine.lookAlikes(char)) }, name = "engine.letter") { res ->
            val (ss, ts, alikes) = res.getOrNull() ?: return@run
            samples = ss
            val name = describe(char)
            val shares = if (alikes.isEmpty()) "" else " Shares forms with ${alikes.sorted().joinToString(", ") { "“$it” (${describe(it)})" }}."
            if (!grid.editing) header.text = "“$char”, $name: ${ss.size} sample(s), ${ts.size} form(s).$shares First: all samples over the average. " +
                "Each sample shows the word it came from (✓: you checked it). Long-press to edit."
            val overlay = GlyphGrid.Cell("all", ts.flatMap { listOf(it.points) + it.marks }, ss.flatMap { listOf(it.points) + it.marks })
            grid.firstDeletable = 1
            grid.cells = listOf(overlay) + ss.map { s ->
                // the word it was cut from, so a wrongly cut letter shows (older samples only know their page)
                val from = s.word.ifEmpty { s.source }
                GlyphGrid.Cell(if (s.confirmed) "$from ✓" else from, listOf(s.points) + s.marks, emptyList())
            }
            grid.onTap = { i -> if (grid.editing && i > 0) { grid.selected = grid.selected.let { if (i in it) it - i else it + i }; buttons() } }
            buttons()
        }
    }

    // ---------------- alphabets and look-alikes ----------------

    /** Where a character sorts: Latin letters, Cyrillic, digits, then marks and the rest. */
    private fun groupOf(c: String): Int {
        val ch = c.firstOrNull() ?: return 9
        return when {
            ch.isDigit() -> 2
            !ch.isLetter() -> 3
            else -> when (Script.of(ch)) { Script.LATIN -> 0; Script.CYRILLIC -> 1; else -> 4 }
        }
    }

    private fun tagOf(c: String): String? {
        val ch = c.firstOrNull() ?: return null
        return when {
            ch.isDigit() -> "Digit"
            !ch.isLetter() -> "Mark"
            else -> when (Script.of(ch)) { Script.LATIN -> "Latin"; Script.CYRILLIC -> "Cyrillic"; else -> null }
        }
    }

    private fun tagOfWord(w: String): String? {
        val scripts = w.filter { it.isLetter() }.map { Script.of(it) }.toSet()
        return when {
            scripts.size > 1 -> "Mixed"
            scripts.isEmpty() -> null
            else -> tagOf(w.first { it.isLetter() }.toString())
        }
    }

    /** "Cyrillic small letter es": what a character is, so look-alikes can be told apart. */
    private fun describe(c: String): String = c.firstOrNull()?.let { ch ->
        Character.getName(ch.code)?.lowercase()?.replaceFirstChar { it.uppercase() }
    } ?: c

    /** Letters [c] is likely written like: the same shape in the other alphabet, or in cursive. */
    private fun suggestionsFor(c: String): List<String> = LOOK_ALIKES.filter { (a, b) -> a == c || b == c }.map { (a, b) -> if (a == c) b else a }.distinct()

    /** Link the letter on show with ones you write the same way, or unlink them. */
    private fun askLookAlike() {
        val c = showing ?: return
        busy.run(engine, "Loading…", { engine.lookAlikes(c) }, name = "engine.lookalikes") { res ->
            val linked = res.getOrNull().orEmpty().toMutableSet()
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val field = Ui.field(this, "").apply { hint = "Or type a letter" }
            fun row(o: String) = Ui.check(this, "“$o”, ${describe(o)}", o in linked) { on ->
                if (on) linked.add(o) else linked.remove(o)
                busy.run(engine, "Saving…", { engine.setLookAlike(c, o, on) }, name = "engine.set_lookalike") { showLetter(c) }
            }
            val shown = (suggestionsFor(c) + linked).distinct()
            for (o in shown) list.addView(row(o))
            if (shown.isEmpty()) list.addView(Ui.muted(this, "No usual look-alikes for this one; type any letter below."))
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.muted(context, "Letters you write the same way lend each other their forms, for reading and for writing. Their samples stay apart, and each still reads as itself.")
                    .apply { setPadding(0, 0, 0, Ui.dpi(context, 10f)) })
                addView(list)
                addView(field, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(context, 10f) })
            }
            Ui.dialog(this).setTitle("“$c” looks like…").setView(body)
                .setPositiveButton("Link typed letter") { _, _ ->
                    val o = field.text.toString().trim().take(1)
                    if (o.isNotEmpty() && o != c) busy.run(engine, "Saving…", { engine.setLookAlike(c, o, true) }, name = "engine.set_lookalike") { showLetter(c) }
                }
                .setNegativeButton("Done", null)
                .show()
        }
    }

    private companion object {
        /** Pairs that are written alike: the same in print in both alphabets, and Russian cursive's twins. */
        val LOOK_ALIKES = listOf(
            "a" to "а", "c" to "с", "e" to "е", "o" to "о", "p" to "р", "x" to "х", "y" to "у",
            "A" to "А", "B" to "В", "C" to "С", "E" to "Е", "H" to "Н", "K" to "К", "M" to "М", "O" to "О", "P" to "Р", "T" to "Т", "X" to "Х",
            // in cursive
            "m" to "т", "u" to "и", "n" to "п", "g" to "д",
        )
    }

    private fun mergeSelected() {
        val chosen = grid.selected.mapNotNull { samples.getOrNull(it - 1) }
        if (chosen.size < 2) return
        val c = showing ?: return
        busy.run(engine, "Merging…", { engine.mergeSamples(chosen) }, name = "engine.merge") { res ->
            grid.selected = emptySet()
            header.text = if (res.getOrNull() != null) "Merged ${chosen.size} samples of “$c” into one." else "Couldn't merge those."
            showLetter(c)
        }
    }

    private fun deleteAllShown() {
        val c = showing ?: return
        Ui.dialog(this)
            .setMessage("Delete every sample of “$c”?")
            .setPositiveButton("Delete") { _, _ ->
                val gone = samples
                busy.run(engine, "Deleting…", { engine.removeLetter(c) }) { undoLetters = gone; undoWords = emptyList(); showLetters() }
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    // ---------------- words ----------------

    private fun showWords() {
        screen = Screen.WORDS; showing = null
        grid.editing = false; grid.selected = emptySet(); grid.wide = true
        busy.run(engine, "Loading your words…", {
            engine.wordList().map { (w, n) -> Triple(w, n, engine.wordSamplesOf(w).lastOrNull()?.strokes.orEmpty()) }
        }, name = "engine.words") { res ->
            val ws = res.getOrNull().orEmpty()
            wordForms = ws.map { it.first to it.second }
            header.text = if (ws.isEmpty()) "No whole words yet: words you write cleanly or check are kept here, to rebuild words from."
            else "Your whole words (${ws.size}), most written first. Tap one to see its samples; long-press to edit."
            grid.firstDeletable = 0
            grid.cells = ws.map { (w, n, strokes) -> GlyphGrid.Cell("$w ×$n", strokes, emptyList(), tagOfWord(w)) }
            grid.onTap = { i -> if (!grid.editing) wordForms.getOrNull(i)?.let { showWord(it.first) } }
            buttons()
        }
    }

    private fun showWord(text: String) {
        screen = Screen.WORD; showing = text
        grid.wide = true
        busy.run(engine, "Loading “$text”…", { engine.wordSamplesOf(text) }, name = "engine.word") { res ->
            wordSamples = res.getOrNull().orEmpty()
            if (!grid.editing) header.text = "“$text”: ${wordSamples.size} sample(s). Long-press to edit."
            grid.firstDeletable = 0
            grid.cells = wordSamples.map { s -> GlyphGrid.Cell(s.source, s.strokes, emptyList()) }
            grid.onTap = null
            buttons()
        }
    }

    // ---------------- deleting and undoing ----------------

    private fun deleteAt(i: Int) {
        when (screen) {
            Screen.LETTER -> {
                val s = samples.getOrNull(i - 1) ?: return
                busy.run(engine, "Deleting…", { engine.removeSample(s) }) {
                    undoLetters = listOf(s); undoWords = emptyList()
                    grid.selected = emptySet()
                    showLetter(s.char)
                }
            }
            Screen.LETTERS -> {
                val t = templates.getOrNull(i) ?: return
                Ui.dialog(this)
                    .setMessage("Delete this form of “${t.char}” and the ${t.count} sample(s) it was averaged from?")
                    .setPositiveButton("Delete") { _, _ ->
                        busy.run(engine, "Deleting…", { val gone = engine.samplesOfVariant(t); engine.removeVariant(t); gone }) { res ->
                            undoLetters = res.getOrNull().orEmpty(); undoWords = emptyList()
                            showLetters(); grid.editing = true; buttons()
                        }
                    }
                    .setNegativeButton("Keep", null)
                    .show()
            }
            Screen.WORDS -> {
                val (w, n) = wordForms.getOrNull(i) ?: return
                Ui.dialog(this)
                    .setMessage("Delete all $n sample(s) of “$w”?")
                    .setPositiveButton("Delete") { _, _ ->
                        busy.run(engine, "Deleting…", { val gone = engine.wordSamplesOf(w); engine.removeWordSamples(gone); gone }) { res ->
                            undoWords = res.getOrNull().orEmpty(); undoLetters = emptyList()
                            showWords(); grid.editing = true; buttons()
                        }
                    }
                    .setNegativeButton("Keep", null)
                    .show()
            }
            Screen.WORD -> {
                val s = wordSamples.getOrNull(i) ?: return
                busy.run(engine, "Deleting…", { engine.removeWordSamples(listOf(s)) }) {
                    undoWords = listOf(s); undoLetters = emptyList()
                    showWord(s.text)
                }
            }
        }
    }

    private fun undoDelete() {
        val ls = undoLetters
        val ws = undoWords
        busy.run(engine, "Putting it back…", { engine.addSamples(ls) + engine.addWordSamples(ws) }, name = "engine.undo_delete") {
            undoLetters = emptyList(); undoWords = emptyList()
            header.text = "Put back."
            when (screen) {
                Screen.LETTER -> showLetter(showing ?: return@run showLetters())
                Screen.LETTERS -> showLetters()
                Screen.WORDS -> showWords()
                Screen.WORD -> showWord(showing ?: return@run showWords())
            }
        }
    }

    /**
     * A grid of drawings in normalized space (x-heights, baseline at 0). Each cell shows
     * a faint baseline and x-height line, bold paths, and optional grey "ghost" paths
     * underneath. While [editing], cells from [firstDeletable] on have a red × in their
     * top-right corner ([onDelete]), and [selected] ones are tinted.
     */
    class GlyphGrid(context: Context) : View(context) {
        /** [tag]: a small chip in the corner saying what alphabet it's from ("Latin", "Cyrillic"). */
        class Cell(val label: String, val paths: List<List<Vec>>, val ghosts: List<List<Vec>>, val tag: String? = null)

        var cells: List<Cell> = emptyList()
            set(v) { field = v; requestLayout(); invalidate() }
        var onTap: ((Int) -> Unit)? = null
        var onLongPress: ((Int) -> Unit)? = null
        var onDelete: ((Int) -> Unit)? = null
        var editing = false
            set(v) { field = v; invalidate() }
        var selected: Set<Int> = emptySet()
            set(v) { field = v; invalidate() }
        var firstDeletable = 0
        /** Wide cells, for whole words. */
        var wide = false
            set(v) { field = v; requestLayout(); invalidate() }

        private val d = resources.displayMetrics.density
        private val cellH = 130 * d
        private val cellW get() = if (wide) 2.6f * cellH else cellH
        private val guide = Paint().apply { color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.labels, 0x50); strokeWidth = 1 * d }
        private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = Ui.theme.ink
        }
        private val ghost = Paint(bold).apply { strokeWidth = 1.5f * d; color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.ink, 0x5a) }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * d; color = Ui.theme.labels; typeface = Ui.serif }
        private val pick = Paint().apply { color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.accent, 0x40) }
        private val chipText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d; typeface = Ui.serif }
        private val chipBack = Paint(Paint.ANTI_ALIAS_FLAG)
        private val xBack = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(214, 48, 49) }
        private val xMark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 2.5f * d; strokeCap = Paint.Cap.ROUND }
        /** The × button's radius, and how far its centre sits in from the cell's corner. */
        private val xr = 11 * d
        private val xin = 16 * d

        private fun columns() = maxOf(1, (width / cellW).toInt())

        private companion object {
            val TAG_TINTS = mapOf("Latin" to 0xff2e7d9a.toInt(), "Cyrillic" to 0xffb5562a.toInt(), "Digit" to 0xff5a8a3a.toInt(),
                "Mark" to 0xff8a6a9a.toInt(), "Mixed" to 0xff9a8a3a.toInt())
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = View.MeasureSpec.getSize(widthMeasureSpec)
            val cols = maxOf(1, (w / cellW).toInt())
            val rows = (cells.size + cols - 1) / cols
            setMeasuredDimension(w, maxOf(1, (rows * cellH).toInt()))
        }

        override fun onDraw(c: Canvas) {
            val cols = columns()
            // one scale for every cell, so forms stay comparable, chosen so the tallest
            // ascender, the deepest descender and the widest form all fit
            val all = cells.flatMap { it.paths + it.ghosts }.flatten()
            val up = maxOf(1.6, all.maxOfOrNull { -it.y } ?: 1.6)
            val down = maxOf(0.6, all.maxOfOrNull { it.y } ?: 0.6)
            val widest = maxOf(1.2, all.maxOfOrNull { it.x } ?: 1.2)
            val pad = 10 * d
            val labelRoom = 20 * d
            val scale = minOf((cellH - 2 * pad - labelRoom) / (up + down), (cellW - 2 * pad) / widest).toFloat()
            cells.forEachIndexed { i, cl ->
                val left = (i % cols) * cellW
                val top = (i / cols) * cellH
                val save = c.save()
                c.clipRect(left, top, left + cellW, top + cellH)
                if (i in selected) c.drawRect(left, top, left + cellW, top + cellH, pick)
                val ox = left + pad
                val base = top + pad + (up * scale).toFloat()
                c.drawLine(left + 6 * d, base, left + cellW - 6 * d, base, guide)
                c.drawLine(left + 6 * d, base - scale, left + cellW - 6 * d, base - scale, guide)
                for (p in cl.ghosts) c.drawPath(path(p, ox, base, scale), ghost)
                for (p in cl.paths) c.drawPath(path(p, ox, base, scale), bold)
                c.drawText(cl.label, left + 8 * d, top + cellH - 7 * d, text)
                cl.tag?.let { tag ->
                    // each alphabet its own tint of the theme, so they tell apart at a glance
                    val hue = TAG_TINTS[tag] ?: 0
                    val col = dev.voidfemme.hone.core.HexColor.mix(Ui.theme.accent, hue, 0.45)
                    chipBack.color = dev.voidfemme.hone.core.HexColor.withAlpha(col, 0x38)
                    chipText.color = dev.voidfemme.hone.core.HexColor.withAlpha(dev.voidfemme.hone.core.HexColor.mix(Ui.theme.text, col, 0.4), 0xff)
                    val w = chipText.measureText(tag) + 10 * d
                    c.drawRoundRect(left + 6 * d, top + 6 * d, left + 6 * d + w, top + 22 * d, 8 * d, 8 * d, chipBack)
                    c.drawText(tag, left + 11 * d, top + 18 * d, chipText)
                }
                if (editing && i >= firstDeletable) {
                    val cx = left + cellW - xin; val cy = top + xin
                    c.drawCircle(cx, cy, xr, xBack)
                    val k = xr * 0.45f
                    c.drawLine(cx - k, cy - k, cx + k, cy + k, xMark)
                    c.drawLine(cx - k, cy + k, cx + k, cy - k, xMark)
                }
                c.restoreToCount(save)
            }
        }

        private fun path(pts: List<Vec>, ox: Float, base: Float, scale: Float) = Path().apply {
            pts.forEachIndexed { k, v ->
                val x = ox + v.x.toFloat() * scale
                val y = base + v.y.toFloat() * scale
                if (k == 0) moveTo(x, y) else lineTo(x, y)
            }
        }

        private var downX = 0f
        private var downY = 0f
        private var downAt = 0L

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downAt = e.eventTime }
                MotionEvent.ACTION_UP -> {
                    if (hypot(e.x - downX, e.y - downY) > ViewConfiguration.get(context).scaledTouchSlop) return true
                    val col = (downX / cellW).toInt()
                    if (col >= columns()) return true
                    val i = (downY / cellH).toInt() * columns() + col
                    if (i !in cells.indices) return true
                    // the × in the corner, a little bigger than it looks
                    val cx = col * cellW + cellW - xin
                    val cy = (i / columns()) * cellH + xin
                    if (editing && i >= firstDeletable && hypot(downX - cx, downY - cy) <= xr * 1.8f) { onDelete?.invoke(i); return true }
                    if (e.eventTime - downAt >= ViewConfiguration.getLongPressTimeout()) onLongPress?.invoke(i) else onTap?.invoke(i)
                }
            }
            return true
        }
    }
}
