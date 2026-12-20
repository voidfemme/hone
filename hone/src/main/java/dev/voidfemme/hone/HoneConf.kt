package dev.voidfemme.hone

import dev.voidfemme.hone.core.Conf
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.TargetSource
import dev.voidfemme.ink.InkCanvas
import java.io.File
import java.util.Locale

/**
 * Hone's settings as one plain text file, files/hone.conf: there is no settings screen.
 *
 * The file is opened as a page from the tray (book ▸ more ▸ settings) and applied when
 * you save it. The letter size also changes live, by stretching the cursor; everything
 * else is a line here. Colours and type live in theme.conf, paper sizes in pages.conf.
 *
 * The values themselves stay in [Prefs] (so nothing else in the app changes); this file
 * is how you read and set them. When it's opened, the current values are written into
 * your copy in place, keeping your comments and order, and any setting it doesn't have
 * yet is added at the end. On save, each line is checked: a mistake is reported by its
 * line number and that line is skipped, the rest apply.
 */
object HoneConf {

    const val NAME = "hone.conf"

    fun file(dir: File) = File(dir, NAME)

    /** One line of the file: its key, what it does, how to read it out of [Prefs] and put it back. */
    class Setting(
        val key: String,
        val comment: String,
        val get: (Prefs) -> String,
        /** Puts [v] in; returns null when it worked, or what was wrong with it. */
        val set: (Prefs, String) -> String?,
        /** What has to happen after it changes. */
        val effect: Effect = Effect.LAYOUT,
    )

    enum class Effect { NONE, LAYOUT, CLEANUP, PALM, RENDERER, TIMING }

    private fun f(v: Double) = String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')
    private fun f(v: Float) = f(v.toDouble())
    private fun onOff(b: Boolean) = if (b) "on" else "off"

    private fun bool(v: String): Boolean? = when (v.lowercase()) {
        "on", "yes", "true", "1" -> true
        "off", "no", "false", "0" -> false
        else -> null
    }

    private fun num(v: String, min: Double, max: Double): Double? = v.toDoubleOrNull()?.takeIf { it in min..max }

    private fun boolSetting(key: String, comment: String, get: (Prefs) -> Boolean, set: (Prefs, Boolean) -> Unit, effect: Effect = Effect.LAYOUT) =
        Setting(key, "$comment (on | off)", { onOff(get(it)) }, { p, v -> bool(v)?.let { set(p, it); null } ?: "on or off" }, effect)

    private fun floatSetting(key: String, comment: String, min: Double, max: Double, get: (Prefs) -> Float, set: (Prefs, Float) -> Unit, effect: Effect = Effect.LAYOUT) =
        Setting(key, "$comment (${f(min)} to ${f(max)})", { f(get(it)) }, { p, v -> num(v, min, max)?.let { set(p, it.toFloat()); null } ?: "a number from ${f(min)} to ${f(max)}" }, effect)

    private fun cleanup(key: String, comment: String, get: (Tuning) -> Double, set: (Tuning, Double) -> Tuning, min: Double = 0.0, max: Double = 1.0) =
        Setting(key, "$comment (${f(min)} to ${f(max)})", { f(get(it.tuning)) },
            { p, v -> num(v, min, max)?.let { p.tuning = set(p.tuning, it); null } ?: "a number from ${f(min)} to ${f(max)}" }, Effect.CLEANUP)

    private val fonts = listOf("hand", "serif", "sans", "mono", "cursive")

    val settings: List<Setting> = listOf(
        // ---- the page
        floatSetting("letter-size", "how big writing shows, dp (stretching the cursor sets it too)", 4.0, 48.0, { it.docXhDp }, { p, v -> p.docXhDp = v }),
        floatSetting("line-spacing", "baseline to baseline, in letter heights", 2.2, 6.0, { it.docLineSpacing }, { p, v -> p.docLineSpacing = v }),
        floatSetting("margins", "side and top margins, in letter heights", 0.5, 8.0, { it.docMargin }, { p, v -> p.docMargin = v }),
        Setting("text-width", "fixed width of the text in letter heights; 0 fills the screen (0, or 8 to 90)", { f(it.docColumn) },
            { p, v -> num(v, 0.0, 90.0)?.let { p.docColumn = if (it < 8) 0f else it.toFloat(); null } ?: "0, or a number from 8 to 90" }),
        floatSetting("paragraph-gap", "extra space between paragraphs, in letter heights", 0.0, 4.0, { it.docParagraphGap }, { p, v -> p.docParagraphGap = v }),
        floatSetting("first-line-indent", "in letter heights", 0.0, 6.0, { it.docIndent }, { p, v -> p.docIndent = v }),
        boolSetting("ruled-lines", "faint lines at each line of writing, like a notebook", { it.ruled }, { p, v -> p.ruled = v }),
        boolSetting("gesture-margin", "show the margin where up and down strokes add empty lines", { it.showMargin }, { p, v -> p.showMargin = v }),
        Setting("scrollbar", "where the scrollbar sits (right | left | off)", { it.scrollbar },
            { p, v -> v.lowercase().takeIf { it in setOf("right", "left", "off") }?.let { p.scrollbar = it; null } ?: "right, left or off" }),
        boolSetting("glide", "words glide into place instead of jumping", { it.animate }, { p, v -> p.animate = v }, Effect.NONE),
        // ---- writing
        boolSetting("auto-number", "return at the end of a list item writes the next number", { it.autoNumber }, { p, v -> p.autoNumber = v }, Effect.NONE),
        boolSetting("word-list-only", "keep and type whole-word forms only for words in the word list", { it.dictionaryOnly }, { p, v -> p.dictionaryOnly = v }, Effect.NONE),
        boolSetting("spell-guess", "spell check when guessing misread words (word list and words you've added)", { it.spellGuess }, { p, v -> p.spellGuess = v }, Effect.NONE),
        boolSetting("vary-typed-letters", "typed words use a different take of each letter", { it.sp.getBoolean("typedVariation", true) }, { p, v -> p.sp.edit().putBoolean("typedVariation", v).apply() }, Effect.NONE),
        Setting("type-font", "how typed words are set (${fonts.joinToString(" | ")})", { it.typeFont },
            { p, v -> v.lowercase().takeIf { it in fonts }?.let { p.typeFont = it; null } ?: fonts.joinToString(", ") }, Effect.NONE),
        Setting("draw-ink", "colour of new drawings (theme, or #rrggbb)", { p -> p.drawInk?.let { "#" + String.format(Locale.ROOT, "%06x", it and 0xffffff) } ?: "theme" },
            { p, v -> if (v.lowercase() == "theme") { p.drawInk = null; null } else HexColor.parse(v)?.let { p.drawInk = HexColor.withAlpha(it, 0xff); null } ?: "theme, or a colour like #3d7bd9" }, Effect.NONE),
        floatSetting("stroke-width", "width of your pen's line, dp", 0.5, 12.0, { it.strokeWidthDp }, { p, v -> p.strokeWidthDp = v }, Effect.RENDERER),
        boolSetting("grid", "grid mode: words on an even grid, sums line up (the table key toggles it too)", { it.gridMode },
            { p, v -> p.gridMode = v; val t = p.tuning; if (v && t.cleanup.monospace == 0.0) p.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 1.0)); if (!v) p.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 0.0)) }, Effect.CLEANUP),
        boolSetting("grid-squares", "grid mode: show the squares on the page, like a grid notebook's", { it.gridSquares }, { p, v -> p.gridSquares = v }),
        // ---- behaviour
        boolSetting("read-after-pause", "read your words after a pause in writing", { it.autoRead }, { p, v -> p.autoRead = v }, Effect.NONE),
        boolSetting("clean-after-pause", "tidy the document after a pause in writing", { it.autoClean }, { p, v -> p.autoClean = v }, Effect.NONE),
        boolSetting("learn-letters", "learn your letters as you write (from words that read cleanly)", { it.learn }, { p, v -> p.learn = v }, Effect.NONE),
        boolSetting("side-button-draws", "the pen's side button draws instead of writes", { it.buttonDoodles }, { p, v -> p.buttonDoodles = v }, Effect.NONE),
        boolSetting("palm-guard", "ignore fingers on the page while the pen is near", { it.palmGuard }, { p, v -> p.palmGuard = v }, Effect.PALM),
        Setting("dot-wait-ms", "extra wait for i dots and t crosses, ms; 0 turns it off (0 to 3000)", { it.markWaitMs.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..3000 }?.let { p.markWaitMs = it; null } ?: "a whole number from 0 to 3000" }, Effect.NONE),
        // words kept on screen where you wrote them, so a late dot or cross still finds its word
        Setting("hold-words", "words kept on screen before they go into the document; 0 turns it off (0 to 6)", { it.holdWords.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..6 }?.let { p.holdWords = it; null } ?: "a whole number from 0 to 6" }, Effect.NONE),
        Setting("hold-pause-ms", "after a pause this long, ms, all the kept words go in (1500 to 30000)", { it.holdPauseMs.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 1500..30000 }?.let { p.holdPauseMs = it; null } ?: "a whole number from 1500 to 30000" }, Effect.NONE),
        Setting("renderer", "how ink is drawn (${InkCanvas.backends.mapIndexed { i, b -> "$i ${b.first}" }.joinToString(" | ")})", { it.backend.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in InkCanvas.backends.indices }?.let { p.backend = it; null } ?: "a number from 0 to ${InkCanvas.backends.lastIndex}" }, Effect.RENDERER),
        boolSetting("timing-log", "keep a timing log in files/perf/ to find what's slow", { it.perfLog }, { p, v -> p.perfLog = v }, Effect.TIMING),
        // ---- cleanup: how hard it pulls, and toward what
        cleanup("cleanup.baseline", "how hard cleanup straightens the baseline", { it.cleanup.baseline }, { t, v -> t.copy(cleanup = t.cleanup.copy(baseline = v)) }),
        cleanup("cleanup.slant", "how hard it evens the slant", { it.cleanup.slant }, { t, v -> t.copy(cleanup = t.cleanup.copy(slant = v)) }),
        cleanup("cleanup.size", "how hard it evens letter size", { it.cleanup.size }, { t, v -> t.copy(cleanup = t.cleanup.copy(size = v)) }),
        cleanup("cleanup.smoothing", "how much it smooths strokes", { it.cleanup.smoothing }, { t, v -> t.copy(cleanup = t.cleanup.copy(smoothing = v)) }),
        cleanup("cleanup.spacing", "how hard it evens word spacing", { it.cleanup.spacing }, { t, v -> t.copy(cleanup = t.cleanup.copy(spacing = v)) }),
        cleanup("cleanup.pressure", "how much it evens out pressure", { it.cleanup.pressure }, { t, v -> t.copy(cleanup = t.cleanup.copy(pressure = v)) }),
        cleanup("cleanup.even-cells", "letters in even cells (grid mode sets 1)", { it.cleanup.monospace }, { t, v -> t.copy(cleanup = t.cleanup.copy(monospace = v)) }),
        cleanup("cleanup.cell-width", "grid cell width, in letter heights", { it.cleanup.cellWidth }, { t, v -> t.copy(cleanup = t.cleanup.copy(cellWidth = v)) }, 0.7, 2.2),
        cleanup("cleanup.slant-offset", "degrees added to the slant it pulls toward", { it.cleanup.slantOffsetDeg }, { t, v -> t.copy(cleanup = t.cleanup.copy(slantOffsetDeg = v)) }, -20.0, 20.0),
        Setting("pull-toward", "what cleanup pulls toward (page | history | blend)", { it.tuning.target.source.name.lowercase() },
            { p, v -> TargetSource.entries.firstOrNull { it.name.equals(v, true) }?.let { s -> p.tuning = p.tuning.copy(target = p.tuning.target.copy(source = s)); null } ?: "page, history or blend" }, Effect.CLEANUP),
        cleanup("history-share", "in blend: how much history counts", { it.target.historyWeight }, { t, v -> t.copy(target = t.target.copy(historyWeight = v)) }),
        cleanup("history-half-life", "days until old writing counts half", { it.target.halfLifeDays }, { t, v -> t.copy(target = t.target.copy(halfLifeDays = v)) }, 3.0, 180.0),
        Setting("slant-by-hand", "pull toward this slant in degrees, or off (off, or -10 to 45)", { p -> p.tuning.target.manualSlantDeg?.let { f(it) } ?: "off" },
            { p, v -> if (bool(v) == false) { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualSlantDeg = null)); null }
                else num(v, -10.0, 45.0)?.let { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualSlantDeg = it)); null } ?: "off, or a number from -10 to 45" }, Effect.CLEANUP),
        Setting("word-gap-by-hand", "pull toward this word gap in letter heights, or off (off, or 0.3 to 3)", { p -> p.tuning.target.manualWordGap?.let { f(it) } ?: "off" },
            { p, v -> if (bool(v) == false) { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualWordGap = null)); null }
                else num(v, 0.3, 3.0)?.let { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualWordGap = it)); null } ?: "off, or a number from 0.3 to 3" }, Effect.CLEANUP),
    )

    private val byKey = settings.associateBy { it.key }

    private val header = listOf(
        "hone.conf: Hone's settings. Change a value, then save (the strip under this page).",
        "One setting a line:  key = value   # a comment",
        "Letter size also follows the cursor: stretch it taller or shorter.",
        "Colours and type: theme.conf.  Paper sizes: pages.conf.  (Both under more.)",
    )

    /** The file as it should read now: your copy with today's values written in (made fresh the first time). */
    fun text(dir: File, prefs: Prefs): String {
        val f = file(dir)
        val values = settings.map { it.key to it.get(prefs) }
        val have = runCatching { f.readText() }.getOrNull()
        if (have.isNullOrBlank()) {
            val w = settings.maxOf { it.key.length }
            return (header.map { "# $it" } + "" + settings.map { s -> s.key.padEnd(w) + " = " + s.get(prefs).padEnd(6) + "   # " + s.comment })
                .joinToString("\n") + "\n"
        }
        return Conf.update(have, values, settings.associate { it.key to it.comment }, newHeader = "new settings")
    }

    /** What saving did: which settings changed (and so what must happen), and each mistake, by line. */
    class Result(val changed: List<Setting>, val problems: List<String>) {
        val effects: Set<Effect> get() = changed.mapTo(HashSet()) { it.effect }
    }

    /** Checks and applies [text] to [prefs], and keeps it as the file. */
    fun apply(dir: File, prefs: Prefs, text: String): Result {
        val changed = ArrayList<Setting>()
        val problems = ArrayList<String>()
        for (e in Conf.entries(text)) {
            if (e.key.isEmpty()) { problems += "line ${e.line}: not a setting (key = value)"; continue }
            val s = byKey[e.key]
            if (s == null) { problems += "line ${e.line}: no setting called ${e.key}"; continue }
            val before = s.get(prefs)
            val err = s.set(prefs, e.value)
            if (err != null) { problems += "line ${e.line}: ${e.key} wants $err"; continue }
            if (s.get(prefs) != before) changed += s
        }
        runCatching { file(dir).writeText(text) }.onFailure { problems += "couldn't save the file: ${it.message}" }
        return Result(changed, problems)
    }

    /** At start: a hone.conf edited outside the app (over adb, say) wins over what was stored. */
    fun load(dir: File, prefs: Prefs) {
        val f = file(dir)
        if (!f.exists()) return
        val text = runCatching { f.readText() }.getOrNull() ?: return
        for (e in Conf.entries(text)) byKey[e.key]?.set?.invoke(prefs, e.value)
    }
}
