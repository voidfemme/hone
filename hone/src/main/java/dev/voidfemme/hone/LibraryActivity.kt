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
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.text.Editable
import android.text.TextWatcher
import androidx.activity.ComponentActivity
import dev.voidfemme.hone.core.Influence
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
    private lateinit var moveButton: View
    private lateinit var rebuildButton: View
    private lateinit var wordListButton: View
    private lateinit var sizeButton: TextView
    private lateinit var search: android.widget.EditText
    /** What's typed in the search box: letters whose character or name has it, words that contain it. */
    private var query = ""
    private var allTemplates: List<Template> = emptyList()
    private var allWords: List<Triple<String, Int, List<List<Vec>>>> = emptyList()
    private lateinit var heatButton: TextView
    /** Colour a letter's forms by where its samples disagree, and its samples by how hard each pulls the average. */
    private var heat: Boolean
        get() = Prefs(this).sp.getBoolean("libraryHeat", false)
        set(v) { HoneConf.setLive(filesDir, Prefs(this), "letters-heat-map", if (v) "on" else "off"); if (::controls.isInitialized) controls.refresh() }
    /** Sliders and choices you place over this screen (letters-size, letters-heat-map, or any line of hone.conf). */
    private lateinit var controls: ScreenControls

    private enum class Screen { LETTERS, LETTER, WORDS, WORD }
    private var screen = Screen.LETTERS
    /** The letter or word on show (LETTER, WORD). */
    private var showing: String? = null
    private var templates: List<Template> = emptyList()
    private var samples: List<LetterSample> = emptyList()
    private var wordForms: List<Pair<String, Int>> = emptyList()
    private var wordSamples: List<WordSample> = emptyList()
    private lateinit var sheets: CardLayer
    /** The word list's sheet, while it's open (it redraws itself after a tap on a word). */
    private var closeWordList: (() -> Unit)? = null
    /** Where the grid sits: a letter sample opens over it ([LetterTrimPanel]). */
    private lateinit var gridFrame: FrameLayout
    /** The sample open for trimming, if one is. */
    private var trimPanel: View? = null
    /** What the last delete took, for Undo. */
    private var undoLetters: List<LetterSample> = emptyList()
    private var undoWords: List<WordSample> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Perf.firstFrame(this, "letters")
        engine = Engine.get(this)
        Ui.theme = Prefs(this).theme
        Ui.prepare(this)
        header = Ui.label(this, "", 18f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 16f), Ui.dpi(context, 8f), 0, Ui.dpi(context, 4f)) }
        grid = GlyphGrid(this)
        controls = ScreenControls(this, "letters", Prefs(this), listOf("letters-size", "letters-heat-map")) { key ->
            when (key) {
                "letters-size" -> { grid.size = Prefs(this).sp.getInt("formSize", 1); buttons() }
                "letters-heat-map" -> { Ui.setActive(heatButton, heat); showing?.let { c -> if (screen == Screen.WORD) showWord(c) else if (screen == Screen.LETTER) showLetter(c) } }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (sheets.isOpen) { sheets.closeTop(); return }; if (trimPanel != null) { closeTrim(); return }; if (!controls.back()) { isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true } }
        })
        val bar = Ui.bar(this).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 2f))
            addView(Icons.button(context, "back", "Back") { if (trimPanel != null) closeTrim() else if (grid.editing) stopEditing() else if (screen == Screen.LETTER) showLetters() else if (screen == Screen.WORD) showWords() else finish() })
            addView(Ui.divider(context))
            addView(Ui.button(context, "Letters") { showLetters() })
            addView(Ui.button(context, "Words") { showWords() })
            addView(Ui.divider(context))
            mergeButton = Ui.button(context, "Merge selected") { mergeSelected() }.also { addView(it) }
            undoButton = Ui.button(context, "Undo delete") { undoDelete() }.also { addView(it) }
            deleteAllButton = Ui.button(context, "Delete all of this letter…") { deleteAllShown() }.also { addView(it) }
            lookButton = Ui.button(context, "Looks like…") { askLookAlike() }.also { addView(it) }
            moveButton = Ui.button(context, "Move selected to…") { askMoveSelected() }.also { addView(it) }
            rebuildButton = Ui.button(context, "Rebuild averages") { rebuildAverages() }.also { addView(it) }
            wordListButton = Ui.button(context, "Word list…") { askWordList() }.also { addView(it) }
            sizeButton = Ui.button(context, "") { cycleSize() }.also { addView(it) }
            heatButton = Ui.button(context, "Heat map") { heat = !heat; Ui.setActive(it, heat); showing?.let { c -> if (screen == Screen.WORD) showWord(c) else showLetter(c) } }.also { Ui.setActive(it, heat); addView(it) }
            doneButton = Ui.button(context, "Done editing") { stopEditing() }.also { addView(it) }
            addView(Ui.divider(context))
            addView(controls.key())
        }
        search = Ui.field(this, "").apply {
            hint = "Search letters and words"; setSingleLine(true)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(e: Editable?) { query = e?.toString().orEmpty().trim(); applySearch() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        val cover = BusyOverlay(this)
        busy = Busy(cover, bar)
        val root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(HorizontalScrollView(context).apply { addView(bar) })
            addView(Ui.rule(context, heavy = true))
            addView(header)
            addView(search, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(context, 12f); rightMargin = Ui.dpi(context, 12f) })
            addView(controls.wrap(FrameLayout(context).apply {
                gridFrame = this
                addView(PaperView(context), FrameLayout.LayoutParams(-1, -1))
                addView(ScrollView(context).apply {
                    addView(grid)
                }, FrameLayout.LayoutParams(-1, -1))
                addView(cover, FrameLayout.LayoutParams(-1, -1))
            }), LinearLayout.LayoutParams(-1, 0, 1f))
        }
        // the apparatus lies over the library, folded in its slot: the search box's cursor comes out of it
        // its questions are sheets on this screen, under the apparatus, so the cursor works in them
        sheets = CardLayer(this).apply {
            onChange = {
                if (!isOpen) {
                    getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
                }
            }
        }
        val screenAndSheets = FrameLayout(this).apply {
            addView(root, FrameLayout.LayoutParams(-1, -1))
            addView(sheets, FrameLayout.LayoutParams(-1, -1))
        }
        val (frame, _) = ApparatusDock.around(screenAndSheets)
        setContentView(frame)
        grid.onLongPress = { startEditing() }
        grid.onDelete = { i -> deleteAt(i) }
        grid.size = Prefs(this).sp.getInt("formSize", 1)
        val word = intent.getStringExtra(EXTRA_WORD)
        if (word != null) showWord(word) else showLetters()
    }

    /** How big the thumbnails are: 0 small, 1 medium, 2 large, 3 extra large. */
    private fun cycleSize() {
        grid.size = (grid.size + 1) % 4
        // through hone.conf (letters-size), so the file and any control showing it agree
        HoneConf.setLive(filesDir, Prefs(this), "letters-size", listOf("s", "m", "l", "xl")[grid.size])
        controls.refresh()
        buttons()
    }

    /** Which buttons make sense where. */
    private fun buttons() {
        mergeButton.visibility = if (screen == Screen.LETTER && grid.editing) View.VISIBLE else View.GONE
        Ui.setActive(mergeButton as TextView, grid.selected.size >= 2)
        undoButton.visibility = if (undoLetters.isNotEmpty() || undoWords.isNotEmpty()) View.VISIBLE else View.GONE
        deleteAllButton.visibility = if (screen == Screen.LETTER) View.VISIBLE else View.GONE
        lookButton.visibility = if (screen == Screen.LETTER && !grid.editing) View.VISIBLE else View.GONE
        heatButton.visibility = if ((screen == Screen.LETTER || screen == Screen.WORD) && !grid.editing) View.VISIBLE else View.GONE
        doneButton.visibility = if (grid.editing) View.VISIBLE else View.GONE
        moveButton.visibility = if (grid.editing && (screen == Screen.LETTER || screen == Screen.WORD)) View.VISIBLE else View.GONE
        if (moveButton is TextView) {
            (moveButton as TextView).text = if (screen == Screen.WORD) "Rename selected…" else "Move selected to…"
            Ui.setActive(moveButton as TextView, grid.selected.isNotEmpty())
        }
        rebuildButton.visibility = if (screen == Screen.LETTERS || screen == Screen.WORDS) View.VISIBLE else View.GONE
        wordListButton.visibility = if (screen == Screen.WORDS || screen == Screen.WORD) View.VISIBLE else View.GONE
        sizeButton.text = "Size: " + listOf("S", "M", "L", "XL")[grid.size.coerceIn(0, 3)]
        search.visibility = if (screen == Screen.LETTERS || screen == Screen.WORDS) View.VISIBLE else View.GONE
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
            allTemplates = res.getOrNull().orEmpty().sortedWith(compareBy({ groupOf(it.char) }, { it.char }, { -it.count }))
            renderLetters()
        }
    }

    /** The letters grid for what's typed in the search box (a letter, or part of its name: "cyrillic", "digit"). */
    private fun renderLetters() {
        val q = query.lowercase()
        templates = if (q.isEmpty()) allTemplates else allTemplates.filter { t ->
            t.char.lowercase() == q || describe(t.char).lowercase().contains(q) || (tagOf(t.char)?.lowercase() ?: "").startsWith(q)
        }
        header.text = if (allTemplates.isEmpty()) "No letters yet. The Samples screen is the quickest way to start."
        else if (templates.isEmpty()) "No letter matches “$query”."
        else "Your averages (${templates.size}${if (q.isEmpty()) "" else " of ${allTemplates.size}"} forms), by alphabet. Tap one to see its samples and what it looks like; long-press to edit."
        grid.firstDeletable = 0
        grid.cells = templates.map { t -> GlyphGrid.Cell("${t.char} ×${t.count}", listOf(t.points) + t.marks, emptyList(), tagOf(t.char)) }
        grid.onTap = { i -> if (!grid.editing) templates.getOrNull(i)?.let { showLetter(it.char) } }
        buttons()
    }

    private fun applySearch() {
        when (screen) { Screen.LETTERS -> renderLetters(); Screen.WORDS -> renderWords(); else -> {} }
    }

    private fun showLetter(char: String, note: String? = null) {
        screen = Screen.LETTER; showing = char
        grid.wide = false
        val withHeat = heat
        busy.run(engine, "Loading “$char”…", {
            val ts = engine.templates().filter { it.char == char }
            // which samples each form was averaged from, and how each one pulls it
            val inf = if (withHeat) ts.map { t -> engine.samplesOfVariant(t).let { m -> m to Influence.of(t.points, m.map { it.points }) } } else emptyList()
            Triple(engine.samplesOf(char), ts, engine.lookAlikes(char)) to inf
        }, name = "engine.letter") { res ->
            val (main, influence) = res.getOrNull() ?: return@run
            val (ss, ts, alikes) = main
            samples = ss
            val name = describe(char)
            val shares = if (alikes.isEmpty()) "" else " Shares forms with ${alikes.sorted().joinToString(", ") { "“$it” (${describe(it)})" }}."
            if (!grid.editing) header.text = "“$char”, $name: ${ss.size} sample(s), ${ts.size} form(s).$shares First: all samples over the average. " +
                "Each sample shows the word it came from (✓: you checked it). Tap one to see where it was written and trim it; long-press to edit."
            if (withHeat && !grid.editing) header.text = "“$char” heat map. First: your forms, hot where your samples disagree. " +
                "Then each sample, hot where it sits far from its form; the number is how far it moves the form (in x-heights ÷ 1000) compared with leaving it out."
            // per sample: its form's influence and its index there
            val pullOf = java.util.IdentityHashMap<LetterSample, Pair<Influence, Int>>()
            for ((members, inf) in influence) members.forEachIndexed { k, m -> pullOf[m] = inf to k }
            // one scale for every sample of the letter, so colours compare between them
            val pointTop = influence.flatMap { (_, inf) -> inf.pointPull.map { it.maxOrNull() ?: 0.0 } }.maxOrNull()?.takeIf { it > 0 } ?: 1.0
            val overlay = GlyphGrid.Cell("all", ts.flatMap { listOf(it.points) + it.marks }, ss.flatMap { listOf(it.points) + it.marks },
                heat = if (withHeat) ts.flatMapIndexed { i, t -> listOf(influence.getOrNull(i)?.second?.disagreementHeat) + t.marks.map { null } } else null)
            grid.firstDeletable = 1
            grid.cells = listOf(overlay) + ss.map { s ->
                // the word it was cut from, so a wrongly cut letter shows (older samples only know their page)
                val from = s.word.ifEmpty { s.source }
                val label = if (s.confirmed) "$from ✓" else from
                if (!withHeat) return@map GlyphGrid.Cell(label, listOf(s.points) + s.marks, emptyList())
                val hit = pullOf[s]
                if (hit == null) GlyphGrid.Cell("$label · not in a form", listOf(s.points) + s.marks, emptyList(), heat = listOf(DoubleArray(s.points.size) { 1.0 }) + s.marks.map { null })
                else {
                    val (inf, k) = hit
                    GlyphGrid.Cell(String.format(java.util.Locale.ROOT, "%s · %.1f", label, inf.pull[k] * 1000), listOf(s.points) + s.marks, emptyList(),
                        heat = listOf(inf.pointPull[k].map { it / pointTop }.toDoubleArray()) + s.marks.map { null })
                }
            }
            note?.let { header.text = it + " " + header.text }
            grid.onTap = { i ->
                if (grid.editing && i > 0) { grid.selected = grid.selected.let { if (i in it) it - i else it + i }; buttons() }
                else if (!grid.editing && i > 0) samples.getOrNull(i - 1)?.let { openTrim(it) }
            }
            buttons()
        }
    }

    // ---------------- one sample: where it was written, and trimming it ----------------

    /** Finds the word [s] was cut from and opens it over the grid, to trim. */
    private fun openTrim(s: LetterSample) {
        val char = showing ?: return
        val what = s.word.ifEmpty { s.source }
        busy.run(engine, "Finding “$what”…", { engine.findOrigin(s) }, name = "engine.letter_origin") { res ->
            val o = res.getOrNull()
            if (o == null) {
                header.text = when {
                    s.source == "merged" -> "That one is an average of several samples (Merge), so it has no one word to trim it on."
                    s.word.isEmpty() -> "That sample is older than the app keeping which word a letter came from, so its word can't be found."
                    else -> "Couldn't find “${s.word}” in ${if (s.source == "prompt") "the Samples lines you accepted" else "its document"} any more (deleted, or written over)."
                }
                return@run
            }
            val panel = LetterTrimPanel(this, o,
                onSave = { a, b, say ->
                    busy.run(engine, "Saving “$char”…", { engine.saveTrim(o, a, b) }, name = "engine.save_trim") { r ->
                        if (r.getOrNull() == null) { say("Couldn't save that: pick at least a little ink for the letter."); return@run }
                        closeTrim()
                        showLetter(char, "Saved the trimmed “$char” in place of the old sample (marked ✓).")
                    }
                },
                onOpenDoc = { id, word ->
                    startActivity(android.content.Intent(this, DocActivity::class.java)
                        .putExtra(DocActivity.DOC, id).putExtra(DocActivity.WORD, word)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
                },
                onClose = { closeTrim() },
            )
            // under the busy cover (the frame's last child), over everything else
            gridFrame.addView(panel, gridFrame.childCount - 1, FrameLayout.LayoutParams(-1, -1))
            trimPanel = panel
        }
    }

    private fun closeTrim() {
        trimPanel?.let { gridFrame.removeView(it) }
        trimPanel = null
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
            sheets.sheet("“$c” looks like…", ScrollView(this).apply { addView(body) }, listOf(
                CardLayer.Action("Done"),
                CardLayer.Action("Link typed letter", primary = true) {
                    val o = field.text.toString().trim().take(1)
                    if (o.isNotEmpty() && o != c) busy.run(engine, "Saving…", { engine.setLookAlike(c, o, true) }, name = "engine.set_lookalike") { showLetter(c) }
                    true
                },
            ))
        }
    }

    companion object {
        /** Open on this word's samples (the long-press menu's Word form). */
        const val EXTRA_WORD = "word"

        /** Pairs that are written alike: the same in print in both alphabets, and Russian cursive's twins. */
        private val LOOK_ALIKES = listOf(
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

    private fun confirmDelete(question: String, delete: () -> Unit) {
        sheets.sheet(question, null, listOf(CardLayer.Action("Keep"), CardLayer.Action("Delete", primary = true) { delete(); true }))
    }

    private fun deleteAllShown() {
        val c = showing ?: return
        confirmDelete("Delete every sample of “$c”?") {
            val gone = samples
            busy.run(engine, "Deleting…", { engine.removeLetter(c) }) { undoLetters = gone; undoWords = emptyList(); showLetters() }
        }
    }

    // ---------------- words ----------------

    private fun showWords() {
        screen = Screen.WORDS; showing = null
        grid.editing = false; grid.selected = emptySet(); grid.wide = true
        busy.run(engine, "Loading your words…", {
            engine.wordList().map { (w, n) -> Triple(w, n, engine.wordSamplesOf(w).lastOrNull()?.strokes.orEmpty()) }
        }, name = "engine.words") { res ->
            allWords = res.getOrNull().orEmpty()
            renderWords()
        }
    }

    private fun renderWords() {
        val q = query.lowercase()
        val ws = if (q.isEmpty()) allWords else allWords.filter { it.first.lowercase().contains(q) }
        wordForms = ws.map { it.first to it.second }
        header.text = if (allWords.isEmpty()) "No whole words yet: words you write cleanly or check are kept here, to rebuild words from."
        else if (ws.isEmpty()) "No word contains “$query”."
        else "Your whole words (${ws.size}${if (q.isEmpty()) "" else " of ${allWords.size}"}), most written first. Tap one to see its samples; long-press to edit."
        grid.firstDeletable = 0
        grid.cells = ws.map { (w, n, strokes) -> GlyphGrid.Cell("$w ×$n", strokes, emptyList(), tagOfWord(w)) }
        grid.onTap = { i -> if (!grid.editing) wordForms.getOrNull(i)?.let { showWord(it.first) } }
        buttons()
    }

    private fun showWord(text: String) {
        screen = Screen.WORD; showing = text
        grid.wide = true
        val withHeat = heat
        busy.run(engine, "Loading “$text”…", {
            val avg = if (withHeat) engine.wordTemplateOf(text) else null
            // per stroke of the average: how each of its samples pulls it
            val inf = avg?.let { (t, members) -> t.strokes.indices.map { k -> Influence.of(t.strokes[k], members.map { it.strokes[k] }, resampleTo = null) } }
            Triple(engine.wordSamplesOf(text), avg, inf)
        }, name = "engine.word") { res ->
            val (ws, avg, inf) = res.getOrNull() ?: Triple(emptyList(), null, null)
            wordSamples = ws
            if (!grid.editing) header.text = if (wordSamples.isEmpty()) "No samples of “$text” yet. Words are kept when they read cleanly and are in the word list (Word list… adds your own)."
                else "“$text”: ${wordSamples.size} sample(s). Long-press to edit; there you can select samples and rename them."
            grid.firstDeletable = 0
            if (withHeat && avg != null && inf != null) {
                val (t, members) = avg
                if (!grid.editing) header.text = "“$text” heat map. First: your average, hot where your samples disagree " +
                    "Then each sample, hot where it sits far from the average; the number is how far it moves the average (x-heights ÷ 1000). Samples with a different number of pen lifts aren't in it."
                val top = inf.flatMap { i -> i.pointPull.map { it.maxOrNull() ?: 0.0 } }.maxOrNull()?.takeIf { it > 0 } ?: 1.0
                val at = java.util.IdentityHashMap<dev.voidfemme.hone.core.WordSample, Int>()
                members.forEachIndexed { k, m -> at[m] = k }
                grid.firstDeletable = 1
                grid.cells = listOf(GlyphGrid.Cell("average ×${t.count}", t.strokes, emptyList(), heat = inf.map { it.disagreementHeat })) + wordSamples.map { s ->
                    val k = at[s] ?: return@map GlyphGrid.Cell("${s.source} · not in the average", s.strokes, emptyList())
                    val pull = inf.map { it.pull[k] }.average()
                    GlyphGrid.Cell(String.format(java.util.Locale.ROOT, "%s · %.1f", s.source, pull * 1000), s.strokes, emptyList(),
                        heat = inf.map { i -> i.pointPull[k].map { it / top }.toDoubleArray() })
                }
            } else grid.cells = wordSamples.map { s -> GlyphGrid.Cell(s.source, s.strokes, emptyList()) }
            // the heat map's average (cell 0) can't be selected; samples start at firstDeletable
            grid.onTap = { i -> if (grid.editing && i >= grid.firstDeletable) { grid.selected = grid.selected.let { if (i in it) it - i else it + i }; buttons() } }
            buttons()
        }
    }

    // ---------------- moving, rebuilding, the word list ----------------

    /** File the selected samples under another letter (or, for words, another text). */
    private fun askMoveSelected() {
        if (grid.selected.isEmpty()) { header.text = "Tap the samples to move first."; return }
        val field = Ui.field(this, "")
        val word = screen == Screen.WORD
        val move = move@{
                val target = field.text.toString().trim().let { if (word) it else it.take(1) }
                if (target.isEmpty()) return@move
                if (word) {
                    val chosen = grid.selected.mapNotNull { wordSamples.getOrNull(it - grid.firstDeletable) }
                    val from = showing ?: return@move
                    busy.run(engine, "Moving…", { engine.relabelWordSamples(chosen, target) }, name = "engine.relabel_words") { res ->
                        grid.selected = emptySet(); header.text = "Moved ${res.getOrDefault(0)} sample(s) to “$target”."
                        showWord(if (wordSamples.size > chosen.size) from else target)
                    }
                } else {
                    val chosen = grid.selected.mapNotNull { samples.getOrNull(it - 1) }
                    val from = showing ?: return@move
                    busy.run(engine, "Moving…", { engine.relabelSamples(chosen, target) }, name = "engine.relabel") { res ->
                        grid.selected = emptySet(); header.text = "Moved ${res.getOrDefault(0)} sample(s) to “$target”."
                        showLetter(from)
                    }
                }
        }
        sheets.sheet(if (word) "Rename ${grid.selected.size} sample(s) to…" else "Move ${grid.selected.size} sample(s) to letter…", field, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Move", primary = true) { move(); true },
        ))
        field.requestFocus()
    }

    /** Average everything again from the samples: for after deleting or moving a lot. */
    private fun rebuildAverages() {
        busy.run(engine, "Rebuilding averages…", { engine.rebuildLibrary() }, name = "engine.rebuild_library") { res ->
            val n = res.getOrDefault(0)
            if (screen == Screen.WORDS) showWords() else showLetters()
            header.text = "Averages rebuilt from your samples: $n letter form(s)."
        }
    }

    /** Which words get kept as whole-word forms: the on/off switch, your own entries, and recent clean words that were turned away. */
    private fun askWordList() {
        busy.run(engine, "Loading…", { engine.dictionaryState() }, name = "engine.dictionary") { res ->
            val (mine, turned) = res.getOrNull() ?: return@run
            val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            body.addView(Ui.check(this, "Only keep words that are in the word list", engine.dictionaryOnly) { engine.dictionaryOnly = it })
            body.addView(Ui.muted(this, "Stops misreadings (like “ammon”) from becoming word forms. English and Russian lists are built in; add your own words below."))
            val field = Ui.field(this, "").apply { hint = "Add a word" }
            body.addView(field)
            fun chips(title: String, words: List<String>, on: Boolean) {
                if (words.isEmpty()) return
                body.addView(Ui.muted(this, title).apply { setPadding(0, Ui.dpi(context, 10f), 0, 0) })
                val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                for (w in words.take(20)) wrap.addView(Ui.button(this, if (on) "+  $w" else "×  $w") {
                    busy.run(engine, "Saving…", { engine.setDictionaryWord(w, on) }, name = "engine.dictionary_set") { askWordList() }
                })
                body.addView(wrap)
            }
            chips("Turned away lately (tap to add):", turned, true)
            chips("Your own words (tap to remove):", mine, false)
            closeWordList?.invoke()
            closeWordList = sheets.sheet("Word list", ScrollView(this).apply { addView(body) }, listOf(
                CardLayer.Action("Done"),
                CardLayer.Action("Add word", primary = true) {
                    val w = field.text.toString().trim()
                    if (w.isNotEmpty()) busy.run(engine, "Saving…", { engine.setDictionaryWord(w, true) }, name = "engine.dictionary_set") { header.text = "Added “$w” to your words." }
                    true
                },
            ))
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
                confirmDelete("Delete this form of “${t.char}” and the ${t.count} sample(s) it was averaged from?") {
                        busy.run(engine, "Deleting…", { val gone = engine.samplesOfVariant(t); engine.removeVariant(t); gone }) { res ->
                            undoLetters = res.getOrNull().orEmpty(); undoWords = emptyList()
                            showLetters(); grid.editing = true; buttons()
                        }
                }
            }
            Screen.WORDS -> {
                val (w, n) = wordForms.getOrNull(i) ?: return
                confirmDelete("Delete all $n sample(s) of “$w”?") {
                        busy.run(engine, "Deleting…", { val gone = engine.wordSamplesOf(w); engine.removeWordSamples(gone); gone }) { res ->
                            undoWords = res.getOrNull().orEmpty(); undoLetters = emptyList()
                            showWords(); grid.editing = true; buttons()
                        }
                }
            }
            Screen.WORD -> {
                // with the heat map on, the average comes first and isn't a sample
                val s = wordSamples.getOrNull(i - grid.firstDeletable) ?: return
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
        /** [heat]: per path (matching [paths]), per point 0..1 to colour it cool to hot; null draws it plainly. */
        class Cell(val label: String, val paths: List<List<Vec>>, val ghosts: List<List<Vec>>, val tag: String? = null, val heat: List<DoubleArray?>? = null)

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
        /** Taller cells for whole words, so they read at a useful size. */
        /** 0 small to 3 extra large: the thumbnails' size (words were too small to read at the old one). */
        var size = 1
            set(v) { field = v; requestLayout(); invalidate() }
        private val sizeK get() = floatArrayOf(0.8f, 1f, 1.35f, 1.8f)[size.coerceIn(0, 3)]
        private val cellH get() = (if (wide) 230 else 130) * d * sizeK
        private val cellW get() = if (wide) 2.6f * cellH else cellH
        private val guide = Paint().apply { color = dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.labels, 0x50); strokeWidth = 1 * d }
        private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3 * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = Ui.theme.ink
        }
        private val hot = Paint(bold)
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

        /** 0 cool blue, through amber, to 1 red. */
        private fun heatColor(v: Double): Int {
            val t = v.coerceIn(0.0, 1.0)
            val (a, b, f) = if (t < 0.5) Triple(0xff3b6fd1.toInt(), 0xffe0a030.toInt(), t * 2) else Triple(0xffe0a030.toInt(), 0xffd63031.toInt(), t * 2 - 1)
            return dev.voidfemme.hone.core.HexColor.mix(a, b, f)
        }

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
            // ascender, the deepest descender and (letters) the widest form all fit
            if (measured !== cells) measureCells()
            val up = maxOf(1.6, highest)
            val down = maxOf(0.6, lowest)
            // whole words: sized to fit most of them, so one long word doesn't shrink every
            // other one; a form wider than that gets a smaller scale of its own
            val widths = sortedWidths
            val typical = if (wide && widths.isNotEmpty()) widths[((widths.size - 1) * 0.8).toInt()] else widths.lastOrNull() ?: 0.0
            val widest = maxOf(1.2, typical)
            val pad = 10 * d
            val labelRoom = 20 * d
            val scale = minOf((cellH - 2 * pad - labelRoom) / (up + down), (cellW - 2 * pad) / widest).toFloat()
            // only the rows on screen, and half a screen either side: thousands of words were all drawn each time
            if (!getLocalVisibleRect(seen)) seen.set(0, 0, width, height)
            val spare = seen.height() / 2
            drawnTop = seen.top - spare; drawnBottom = seen.bottom + spare
            val first = maxOf(0, (drawnTop / cellH).toInt() * cols)
            val last = minOf(cells.size - 1, ((drawnBottom / cellH).toInt() + 1) * cols - 1)
            for (i in first..last) {
                val cl = cells[i]
                val own = own[i]
                val cs = if (own * scale > cellW - 2 * pad) ((cellW - 2 * pad) / own).toFloat() else scale
                val left = (i % cols) * cellW
                val top = (i / cols) * cellH
                val save = c.save()
                c.clipRect(left, top, left + cellW, top + cellH)
                if (i in selected) c.drawRect(left, top, left + cellW, top + cellH, pick)
                val ox = left + pad
                val base = top + pad + (up * cs).toFloat()
                c.drawLine(left + 6 * d, base, left + cellW - 6 * d, base, guide)
                c.drawLine(left + 6 * d, base - cs, left + cellW - 6 * d, base - cs, guide)
                for (p in cl.ghosts) c.drawPath(path(p, ox, base, cs), ghost)
                cl.paths.forEachIndexed { k, p ->
                    val h = cl.heat?.getOrNull(k)
                    if (h == null || h.size != p.size) c.drawPath(path(p, ox, base, cs), bold)
                    else for (j in 1 until p.size) {
                        hot.color = heatColor((h[j - 1] + h[j]) / 2)
                        c.drawLine(ox + p[j - 1].x.toFloat() * cs, base + p[j - 1].y.toFloat() * cs, ox + p[j].x.toFloat() * cs, base + p[j].y.toFloat() * cs, hot)
                    }
                }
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

        private var measured: List<Cell>? = null
        private var own = DoubleArray(0)
        private var sortedWidths: List<Double> = emptyList()
        private var highest = 0.0
        private var lowest = 0.0
        private val seen = android.graphics.Rect()
        private var drawnTop = 0
        private var drawnBottom = 0

        private fun measureCells() {
            measured = cells
            highest = 0.0; lowest = 0.0
            own = DoubleArray(cells.size) { i ->
                var w = 0.0
                for (p in cells[i].paths + cells[i].ghosts) for (v in p) { if (v.x > w) w = v.x; if (-v.y > highest) highest = -v.y; if (v.y > lowest) lowest = v.y }
                w
            }
            sortedWidths = own.sorted()
        }

        /** Draws again once scrolling reaches the edge of what was drawn. */
        private val scrolled = android.view.ViewTreeObserver.OnScrollChangedListener {
            if (getLocalVisibleRect(seen) && (seen.top < drawnTop && drawnTop > 0 || seen.bottom > drawnBottom && drawnBottom < height)) invalidate()
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnScrollChangedListener(scrolled) }
        override fun onDetachedFromWindow() { viewTreeObserver.removeOnScrollChangedListener(scrolled); super.onDetachedFromWindow() }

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
