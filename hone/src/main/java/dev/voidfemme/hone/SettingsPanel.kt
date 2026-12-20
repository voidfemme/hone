package dev.voidfemme.hone

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.view.Gravity
import android.widget.TextView
import dev.voidfemme.hone.core.StyleTarget
import dev.voidfemme.hone.core.TargetSource
import dev.voidfemme.ink.InkCanvas
import java.util.Locale

/**
 * The settings panel. Strengths say how hard cleanup pulls; the target says what it
 * pulls toward: this document alone, your history, or a blend. A, B and C are quick
 * slots: long-press to store the current tuning, tap to switch to it.
 *
 * Controls that can't do anything in the current state are dimmed, with a line
 * saying what they're waiting for.
 */
class SettingsPanel(
    context: Context,
    private val prefs: Prefs,
    private val host: Host,
) : LinearLayout(context) {

    interface Host {
        fun tuningChanged()
        fun docChanged()
        fun themeChanged()
        fun editThemeText()
        fun closeSettings()
        fun backendChanged(index: Int)
        fun downloadModels()
        fun exportGlyphs()
        fun clearLibrary()
        fun clearHistory()
        fun openSamples()
        fun openLibrary()
        fun openGestures()
        fun timingLogChanged(on: Boolean)
        fun clearTimingLogs()
        /** The palm guard was turned on or off. */
        fun palmGuardChanged(on: Boolean) {}
    }

    /** The sections, each its own page behind a tab. */
    private val tabs = linkedMapOf(
        "Writing" to page(), "Document" to page(), "Look" to page(), "Letters" to page(), "App" to page(),
    )
    private val tabButtons = LinkedHashMap<String, TextView>()
    private val scroller = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
    /** The section being built (sections add their controls to it). */
    private var col: LinearLayout = tabs.values.first()

    private val targetInfo = Ui.mono(context, "")
    private val libraryInfo = Ui.muted(context, "")
    private val modelInfo = Ui.mono(context, "")
    private val sourceButtons = ArrayList<TextView>()
    private val backendButtons = ArrayList<TextView>()
    private val scrollbarButtons = ArrayList<Pair<String, TextView>>()
    private val modeButtons = ArrayList<TextView>()
    private val fontButtons = ArrayList<Pair<String, TextView>>()
    private var lowerCheck: android.widget.CheckBox? = null
    private val chips = ArrayList<Pair<Theme, ThemeChip>>()
    private val setters = ArrayList<() -> Unit>()
    private val colorSetters = ArrayList<() -> Unit>()

    // rows that depend on other settings
    private lateinit var cellRow: View
    private lateinit var blendRow: View
    private lateinit var halfLifeRow: View
    private lateinit var slantRow: View
    private lateinit var gapRow: View

    private var t: Tuning
        get() = prefs.tuning
        set(v) { prefs.tuning = v; refreshEnabled(); host.tuningChanged() }

    private var th: Theme
        get() = Ui.theme
        set(v) { Ui.theme = v; prefs.theme = v; host.themeChanged() }

    private fun page() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dpi(context, 18f)
        setPadding(p, 0, p, p)
    }

    init {
        orientation = VERTICAL
        Ui.panel(this)
        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpi(context, 18f), Ui.dpi(context, 20f), Ui.dpi(context, 8f), 0)
            addView(Ui.title(context, "Settings"), LayoutParams(0, -2, 1f))
            addView(Icons.button(context, "close", "Close settings") { host.closeSettings() })
        }
        addView(top)
        val tabRow = Ui.segment(context, *tabs.keys.map { name ->
            Ui.button(context, name) { showTab(name) }.apply { textSize = 13f; setPadding(Ui.dpi(context, 10f), paddingTop, Ui.dpi(context, 10f), paddingBottom) }
                .also { tabButtons[name] = it }
        }.toTypedArray())
        addView(android.widget.HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(tabRow) },
            LayoutParams(-2, -2).apply { setMargins(Ui.dpi(context, 12f), Ui.dpi(context, 4f), Ui.dpi(context, 12f), Ui.dpi(context, 2f)) })
        addView(scroller, LayoutParams(-1, 0, 1f))
        build()
        showTab(lastTab)
    }

    private fun showTab(name: String) {
        lastTab = name
        scroller.removeAllViews()
        scroller.addView(tabs.getValue(name))
        scroller.scrollTo(0, 0)
        tabButtons.forEach { (k, b) -> Ui.setActive(b, k == name) }
    }

    private fun use(tab: String) { col = tabs.getValue(tab) }

    private fun section(name: String) = col.addView(Ui.header(context, name))
    private fun note(text: String) = col.addView(Ui.muted(context, text))

    private fun strength(name: String, get: (Tuning) -> Double, set: (Tuning, Double) -> Tuning): View {
        val (row, setter) = Ui.slider(context, name, 0.0, 1.0, get(t)) { v -> t = set(t, v) }
        col.addView(row)
        setters.add { setter(get(t)) }
        return row
    }

    private fun docSlider(name: String, min: Double, max: Double, get: () -> Float, set: (Float) -> Unit, fmt: String) {
        val (row, setter) = Ui.slider(context, name, min, max, get().toDouble(), { String.format(Locale.ROOT, fmt, it) }) { v ->
            set(v.toFloat()); host.docChanged()
        }
        col.addView(row)
        setters.add { setter(get().toDouble()) }
    }

    private fun build() {
        // ------------------------------------------------------------ cleanup
        use("Writing")
        section("How hard to pull")
        strength("Baseline", { it.cleanup.baseline }) { x, v -> x.copy(cleanup = x.cleanup.copy(baseline = v)) }
        strength("Slant", { it.cleanup.slant }) { x, v -> x.copy(cleanup = x.cleanup.copy(slant = v)) }
        strength("Size", { it.cleanup.size }) { x, v -> x.copy(cleanup = x.cleanup.copy(size = v)) }
        strength("Smoothing", { it.cleanup.smoothing }) { x, v -> x.copy(cleanup = x.cleanup.copy(smoothing = v)) }
        strength("Word spacing", { it.cleanup.spacing }) { x, v -> x.copy(cleanup = x.cleanup.copy(spacing = v)) }
        strength("Even out pressure", { it.cleanup.pressure }) { x, v -> x.copy(cleanup = x.cleanup.copy(pressure = v)) }
        note("Pressure only shows if the renderer draws thicker where you press harder.")
        col.addView(Ui.check(context, "Grid mode: words on an even grid, sums line up", prefs.gridMode) { on ->
            prefs.gridMode = on
            // letters in even cells too, fully, unless you'd already set how much
            if (on && t.cleanup.monospace == 0.0) t = t.copy(cleanup = t.cleanup.copy(monospace = 1.0))
            if (!on) t = t.copy(cleanup = t.cleanup.copy(monospace = 0.0))
            refresh(); host.docChanged()
        })
        strength("Letters in even cells", { it.cleanup.monospace }) { x, v -> x.copy(cleanup = x.cleanup.copy(monospace = v)) }
        note("Grid mode puts words on a grid of the cell width below, so columns of figures line up; lines of nothing but numbers line up on the right, like a sum. Letters move into even cells once a word has been read.")
        Ui.slider(context, "Cell width", 0.7, 2.2, t.cleanup.cellWidth, { String.format(Locale.ROOT, "%.2f xh", it) }) { v ->
            t = t.copy(cleanup = t.cleanup.copy(cellWidth = v))
        }.let { (row, s) -> col.addView(row); setters.add { s(t.cleanup.cellWidth) }; cellRow = row }
        Ui.slider(context, "Slant offset", -20.0, 20.0, t.cleanup.slantOffsetDeg, { String.format(Locale.ROOT, "%+.0f°", it) }) { v ->
            t = t.copy(cleanup = t.cleanup.copy(slantOffsetDeg = v))
        }.let { (row, s) -> col.addView(row); setters.add { s(t.cleanup.slantOffsetDeg) } }

        section("Pull toward")
        col.addView(Ui.row(context, *TargetSource.entries.map { src ->
            Ui.button(context, when (src) { TargetSource.PAGE -> "This document"; TargetSource.HISTORY -> "History"; TargetSource.BLEND -> "Blend" }) {
                t = t.copy(target = t.target.copy(source = src)); refresh()
            }.also { sourceButtons.add(it) }
        }.toTypedArray()))
        Ui.slider(context, "History share", 0.0, 1.0, t.target.historyWeight) { v ->
            t = t.copy(target = t.target.copy(historyWeight = v))
        }.let { (row, s) -> col.addView(row); setters.add { s(t.target.historyWeight) }; blendRow = row }
        Ui.slider(context, "History half-life", 3.0, 180.0, t.target.halfLifeDays, { String.format(Locale.ROOT, "%.0f d", it) }) { v ->
            t = t.copy(target = t.target.copy(halfLifeDays = v))
        }.let { (row, s) -> col.addView(row); setters.add { s(t.target.halfLifeDays) }; halfLifeRow = row }
        note("History share works in Blend; half-life in History and Blend.")

        // manual overrides: a checkbox switches each on, the slider sets it
        val slantSlider = Ui.slider(context, "Slant", -10.0, 45.0, t.target.manualSlantDeg ?: 15.0, { String.format(Locale.ROOT, "%.0f°", it) }) { v ->
            if (t.target.manualSlantDeg != null) t = t.copy(target = t.target.copy(manualSlantDeg = v))
        }
        col.addView(Ui.check(context, "Set slant by hand", t.target.manualSlantDeg != null) { on ->
            t = t.copy(target = t.target.copy(manualSlantDeg = if (on) 15.0 else null)); if (on) slantSlider.second(15.0)
        })
        col.addView(slantSlider.first.also { slantRow = it })
        val gapSlider = Ui.slider(context, "Word gap", 0.3, 3.0, t.target.manualWordGap ?: 1.2, { String.format(Locale.ROOT, "%.2f xh", it) }) { v ->
            if (t.target.manualWordGap != null) t = t.copy(target = t.target.copy(manualWordGap = v))
        }
        col.addView(Ui.check(context, "Set word gap by hand", t.target.manualWordGap != null) { on ->
            t = t.copy(target = t.target.copy(manualWordGap = if (on) 1.2 else null)); if (on) gapSlider.second(1.2)
        })
        col.addView(gapSlider.first.also { gapRow = it })
        col.addView(targetInfo)

        section("Compare")
        note("Long-press a slot to store the current tuning, tap it to switch.")
        col.addView(Ui.row(context, *listOf("A", "B", "C").map { name ->
            Ui.button(context, name) {
                prefs.slot(name)?.let { s -> prefs.tuning = s; refresh(); host.tuningChanged() }
            }.apply {
                setOnLongClickListener {
                    prefs.saveSlot(name, prefs.tuning)
                    text = "$name ✓"
                    true
                }
                if (prefs.slot(name) != null) text = "$name ✓"
            }
        }.toTypedArray(), Ui.button(context, "Defaults") { prefs.tuning = Tuning(); refresh(); host.tuningChanged() }))

        // ------------------------------------------------------------ document
        use("Document")
        section("Document view")
        note("Two fingers on the document: pinch to resize the writing, drag to scroll.")
        docSlider("Letter size", 4.0, 48.0, { prefs.docXhDp }, { prefs.docXhDp = it }, "%.0f dp")
        docSlider("Line spacing", 2.2, 6.0, { prefs.docLineSpacing }, { prefs.docLineSpacing = it }, "%.1f xh")
        docSlider("Margins", 0.5, 8.0, { prefs.docMargin }, { prefs.docMargin = it }, "%.1f xh")
        docSlider("Fixed text width (0 fills the screen)", 0.0, 90.0, { prefs.docColumn }, { prefs.docColumn = if (it < 8f) 0f else it }, "%.0f xh")
        docSlider("Paragraph gap", 0.0, 4.0, { prefs.docParagraphGap }, { prefs.docParagraphGap = it }, "%.1f xh")
        docSlider("First-line indent", 0.0, 6.0, { prefs.docIndent }, { prefs.docIndent = it }, "%.1f xh")
        col.addView(Ui.check(context, "Ruled lines, like a notebook", prefs.ruled) { prefs.ruled = it; host.docChanged() })
        col.addView(Ui.check(context, "Number the next list item for me", prefs.autoNumber) { prefs.autoNumber = it })
        col.addView(Ui.check(context, "Vary typed handwriting (a different take of each letter)", prefs.sp.getBoolean("typedVariation", true)) { prefs.sp.edit().putBoolean("typedVariation", it).apply() })
        col.addView(Ui.check(context, "Words glide into place", prefs.animate) { prefs.animate = it })
        col.addView(Ui.check(context, "Use the word list (keep and type only words that are in it)", prefs.dictionaryOnly) { prefs.dictionaryOnly = it })
        note("Typed words: in your hand, or set in a typeface (serif, sans, mono, cursive). Pick it beside the typing field.")
        col.addView(Ui.check(context, "Show the gesture margin (↑ ↓ for an empty line)", prefs.showMargin) { prefs.showMargin = it; host.docChanged() })

        section("Scrollbar")
        col.addView(Ui.segment(context, *listOf("left" to "Left", "right" to "Right", "off" to "Off").map { (key, name) ->
            Ui.button(context, name) { prefs.scrollbar = key; refresh(); host.docChanged() }.also { scrollbarButtons.add(key to it) }
        }.toTypedArray()))
        col.addView(Ui.muted(context, "A finger on the scrollbar's edge strip drags it; the pen writes there as anywhere."))

        // ------------------------------------------------------------ look
        use("Look")
        section("Themes")
        val chipRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        for ((name, preset) in Theme.presets) {
            val chip = ThemeChip(context, preset, name) { th = preset.copy(grain = th.grain); refreshTheme() }
            chips.add(preset to chip)
            chipRow.addView(chip, LayoutParams(Ui.dpi(context, 78f), Ui.dpi(context, 96f)).apply { setMargins(0, Ui.dpi(context, 4f), Ui.dpi(context, 8f), Ui.dpi(context, 4f)) })
        }
        col.addView(android.widget.HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(chipRow) })
        col.addView(Ui.segment(context,
            Ui.button(context, "Light") { th = Theme.fromSeed(th.seed, false, th); refreshTheme() }.also { modeButtons.add(it) },
            Ui.button(context, "Dark") { th = Theme.fromSeed(th.seed, true, th); refreshTheme() }.also { modeButtons.add(it) },
        ))
        Ui.colorRow(context, "Seed colour", th.seed) { c -> th = Theme.fromSeed(c, th.dark, th); refreshTheme(skipSeed = true) }
            .let { (row, s) -> col.addView(row); colorSetters.add { s(th.seed) } }
        col.addView(Ui.muted(context, "Light, Dark and the seed make a whole palette from one colour."))

        section("Paper")
        Ui.slider(context, "Texture", 0.0, 1.0, th.paper) { v -> th = th.copy(paper = v) }
            .let { (row, s) -> col.addView(row); colorSetters.add { s(th.paper) } }
        Ui.slider(context, "Grain", 0.5, 3.0, th.grain, { String.format(Locale.ROOT, "%.2f", it) }) { v -> th = th.copy(grain = v) }
            .let { (row, s) -> col.addView(row); colorSetters.add { s(th.grain) } }
        Ui.slider(context, "Corner rounding", 0.0, 28.0, th.radius, { String.format(Locale.ROOT, "%.0f dp", it) }) { v -> th = th.copy(radius = v) }
            .let { (row, s) -> col.addView(row); colorSetters.add { s(th.radius) } }

        section("Type and lines")
        col.addView(Ui.segment(context, *listOf("jost" to "Jost (geometric)", "system" to "System").map { (key, name) ->
            Ui.button(context, name) { th = th.copy(font = key); refreshTheme() }.also { fontButtons.add(key to it) }
        }.toTypedArray()))
        col.addView(Ui.check(context, "Lowercase keys, menus and titles", th.lowercase) { th = th.copy(lowercase = it) }
            .also { lowerCheck = it })
        Ui.slider(context, "Line weight", 0.5, 4.0, th.rule, { String.format(Locale.ROOT, "%.1f dp", it) }) { v -> th = th.copy(rule = v) }
            .let { (row, s) -> col.addView(row); colorSetters.add { s(th.rule) } }
        col.addView(Ui.muted(context, "Frames and rules use the line weight; the heavy bars between groups are twice it. " +
            "Some changes show fully the next time a screen opens."))

        section("Custom colours")
        val custom = LinearLayout(context).apply { orientation = VERTICAL; visibility = View.GONE }
        col.addView(Ui.button(context, "Show the colours  ▾") { b ->
            val open = custom.visibility != View.VISIBLE
            custom.visibility = if (open) View.VISIBLE else View.GONE
            b.text = if (open) "Hide the colours  ▴" else "Show the colours  ▾"
        }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        col.addView(custom)
        custom.addView(Ui.muted(context, "#RRGGBBAA, alpha last (#RRGGBB is opaque)."))
        val names = mapOf("page" to "Page", "ink" to "Ink", "doodle" to "Doodle ink", "chrome" to "Toolbar", "surface" to "Panels",
            "text" to "Text", "accent" to "Accent (active)", "labels" to "Word labels", "selection" to "Selection", "link" to "Links")
        for ((key, _) in th.colors()) {
            Ui.colorRow(context, names[key] ?: key, th.colors().first { it.first == key }.second) { c -> th = th.with(key, c) }
                .let { (row, s) -> custom.addView(row); colorSetters.add { s(th.colors().first { it.first == key }.second) } }
        }
        col.addView(Ui.row(context, Ui.button(context, "Edit theme.conf…") { host.editThemeText() }))
        col.addView(Ui.mono(context, prefs.themeFile.absolutePath, 11f))

        // ------------------------------------------------------------ everything else
        use("App")
        section("Behaviour")
        col.addView(Ui.check(context, "Read words after a pause", prefs.autoRead) { prefs.autoRead = it })
        col.addView(Ui.check(context, "Re-clean after a pause", prefs.autoClean) { prefs.autoClean = it })
        col.addView(Ui.check(context, "Learn letters as you write", prefs.learn) { prefs.learn = it })
        col.addView(Ui.check(context, "Pen side button draws doodles", prefs.buttonDoodles) { prefs.buttonDoodles = it })
        col.addView(Ui.check(context, "Ignore fingers on the page while the pen is near", prefs.palmGuard) { prefs.palmGuard = it; host.palmGuardChanged(it) })
        col.addView(Ui.check(context, "Wait a little longer for i dots and t crosses", prefs.markWaitMs > 0) { prefs.markWaitMs = if (it) 700 else 0 })

        section("Timing log")
        col.addView(Ui.muted(context, "Records what you do, the work it sets off and how long each part takes, to find what's slow. " +
            "More ▸ Mark: that was slow drops a marker in it.", 12f))
        col.addView(Ui.check(context, "Keep a timing log", prefs.perfLog) { host.timingLogChanged(it) })
        col.addView(Ui.row(context, Ui.button(context, "Delete timing logs…") { host.clearTimingLogs() }))
        col.addView(Ui.mono(context, "files/perf/ (newest 12 sessions)", 11f))

        use("Letters")
        section("Your letters")
        col.addView(libraryInfo)
        col.addView(Ui.row(context,
            Ui.button(context, "Write samples") { host.openSamples() },
            Ui.button(context, "View letters") { host.openLibrary() },
            Ui.button(context, "Export sheet") { host.exportGlyphs() },
        ))
        col.addView(Ui.row(context,
            Ui.button(context, "Clear letters…") { host.clearLibrary() },
            Ui.button(context, "Clear history…") { host.clearHistory() },
        ))

        section("Recognition (ML Kit)")
        col.addView(modelInfo)
        col.addView(Ui.row(context,
            Ui.button(context, "Download / check models") { host.downloadModels() },
            Ui.button(context, "Ink analysis") { host.openGestures() },
        ))

        use("App")
        section("Renderer")
        col.addView(Ui.row(context, *InkCanvas.backends.mapIndexed { i, (name, _) ->
            Ui.button(context, name) { prefs.backend = i; refresh(); host.backendChanged(i) }.also { backendButtons.add(it) }
        }.toTypedArray()))
        refresh()
    }

    /** Move every control to match the stored settings. */
    fun refresh() {
        setters.forEach { it() }
        TargetSource.entries.forEachIndexed { i, s -> Ui.setActive(sourceButtons[i], t.target.source == s) }
        backendButtons.forEachIndexed { i, b -> Ui.setActive(b, prefs.backend == i) }
        scrollbarButtons.forEach { (key, b) -> Ui.setActive(b, prefs.scrollbar == key) }
        refreshTheme()
        refreshEnabled()
    }

    private fun refreshTheme(skipSeed: Boolean = false) {
        colorSetters.forEachIndexed { i, s -> if (!(skipSeed && i == 0)) s() }
        chips.forEach { (preset, chip) -> Ui.setActive(chip, preset.colors() == th.colors()) }
        Ui.setActive(modeButtons[0], !th.dark)
        Ui.setActive(modeButtons[1], th.dark)
        fontButtons.forEach { (key, b) -> Ui.setActive(b, th.font == key) }
        lowerCheck?.let { if (it.isChecked != th.lowercase) it.isChecked = th.lowercase }
    }

    private fun refreshEnabled() {
        val x = t
        Ui.enable(cellRow, x.cleanup.monospace > 0 || prefs.gridMode)
        Ui.enable(blendRow, x.target.source == TargetSource.BLEND)
        Ui.enable(halfLifeRow, x.target.source != TargetSource.PAGE)
        Ui.enable(slantRow, x.target.manualSlantDeg != null)
        Ui.enable(gapRow, x.target.manualWordGap != null)
    }

    fun showTargets(page: StyleTarget?, active: StyleTarget?, historyPages: Int, moved: Double) {
        fun d(s: StyleTarget?) = s?.let {
            String.format(Locale.ROOT, "slant %5.1f°  xh %3.0fpx  gap %.2f", Math.toDegrees(it.slant), it.xHeight, it.wordGap)
        } ?: "—"
        targetInfo.text = "doc     ${d(page)}\ntarget  ${d(active)}\nhistory $historyPages document(s)\n" +
            String.format(Locale.ROOT, "moved   %.1f%% of a letter height on average", moved * 100)
    }

    fun showLibrary(letters: Map<String, Int>, words: Map<String, Int>) {
        val l = if (letters.isEmpty()) "none yet" else letters.entries.joinToString("  ") { "${it.key}×${it.value}" }
        val w = if (words.isEmpty()) "none yet" else words.entries.sortedByDescending { it.value }.take(30).joinToString("  ") { "${it.key}×${it.value}" }
        libraryInfo.text = "Letters: $l\n\nWhole words (2+ samples): $w"
    }

    fun showModels(status: Map<String, String>) {
        modelInfo.text = if (status.isEmpty()) "not checked yet" else status.entries.joinToString("\n") { "${it.key.padEnd(6)} ${it.value}" }
    }
}

/** A theme preset as a little card: its page with a line of ink, a doodle dot and an accent bar, named below. */
class ThemeChip(context: Context, private val theme: Theme, name: String, onPick: () -> Unit) : TextView(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND
    }

    init {
        tag = Ui.Role(Ui.Kind.BUTTON)
        text = name
        textSize = 12f
        typeface = Ui.serif
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        setPadding(0, 0, 0, Ui.dpi(context, 6f))
        contentDescription = "$name theme"
        setOnClickListener { Perf.input("tap", "button" to "theme:$name"); onPick() }
        Ui.style(this)
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val l = 8 * d; val tp = 8 * d; val r = width - 8 * d; val b = height - 28 * d
        val rad = theme.radius.toFloat() * d * 0.6f
        // the chip shows its theme's line weight and type too: a ruled frame and a bar under the bars
        val frame = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; color = theme.text; strokeWidth = theme.rule.toFloat() * d }
        paint.color = theme.page
        canvas.drawRoundRect(l, tp, r, b, rad, rad, paint)
        paint.color = theme.chrome
        canvas.drawRoundRect(l, tp, r, tp + 10 * d, rad, rad, paint)
        canvas.drawRoundRect(l, tp, r, b, rad, rad, frame)
        line.color = theme.ink; line.strokeWidth = 2 * d
        val y = (tp + b) / 2 + 4 * d
        val p = android.graphics.Path().apply {
            moveTo(l + 8 * d, y); cubicTo(l + 16 * d, y - 12 * d, l + 22 * d, y + 8 * d, l + 30 * d, y - 4 * d)
            cubicTo(l + 36 * d, y - 12 * d, l + 42 * d, y + 6 * d, r - 10 * d, y - 6 * d)
        }
        canvas.drawPath(p, line)
        paint.color = theme.doodleInk
        canvas.drawCircle(r - 12 * d, tp + 20 * d, 4 * d, paint)
        paint.color = dev.voidfemme.hone.core.HexColor.withAlpha(theme.accent, 0xff)
        canvas.drawRoundRect(l + 8 * d, b - 10 * d, l + 30 * d, b - 5 * d, 3 * d, 3 * d, paint)
    }
}

private var lastTab = "Writing"
