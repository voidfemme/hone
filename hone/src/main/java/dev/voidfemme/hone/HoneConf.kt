package dev.voidfemme.hone

import dev.voidfemme.hone.core.Conf
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.TargetSource
import dev.voidfemme.hone.core.ValueSpec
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
        /** The values it takes, for a control bound to it; null: read from the comment's brackets. */
        spec: ValueSpec? = null,
    ) {
        val spec: ValueSpec = spec ?: ValueSpec.fromComment(comment)
    }

    enum class Effect { NONE, LAYOUT, CLEANUP, PALM, RENDERER, TIMING, CACHE }

    /**
     * What a setter returns when the value went in. Not null: `x?.let { set(it); null } ?: "why"`
     * always gave "why" (let's null fell through to the elvis), so every good value read as a
     * mistake. A setter returns null or [OK] for done, anything else is what was wrong.
     */
    private const val OK = ""

    /** A setter's answer: null when the value went in, else what was wrong with it. */
    private fun problem(answer: String?): String? = answer?.takeIf { it.isNotEmpty() }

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
        Setting(key, "$comment (on | off)", { onOff(get(it)) }, { p, v -> bool(v)?.let { set(p, it); OK } ?: "on or off" }, effect)

    private fun floatSetting(key: String, comment: String, min: Double, max: Double, get: (Prefs) -> Float, set: (Prefs, Float) -> Unit, effect: Effect = Effect.LAYOUT) =
        Setting(key, "$comment (${f(min)} to ${f(max)})", { f(get(it)) }, { p, v -> num(v, min, max)?.let { set(p, it.toFloat()); OK } ?: "a number from ${f(min)} to ${f(max)}" }, effect)

    private fun cleanup(key: String, comment: String, get: (Tuning) -> Double, set: (Tuning, Double) -> Tuning, min: Double = 0.0, max: Double = 1.0) =
        Setting(key, "$comment (${f(min)} to ${f(max)})", { f(get(it.tuning)) },
            { p, v -> num(v, min, max)?.let { p.tuning = set(p.tuning, it); OK } ?: "a number from ${f(min)} to ${f(max)}" }, Effect.CLEANUP)

    private val fonts = listOf("hand", "serif", "sans", "mono", "cursive")

    val settings: List<Setting> = listOf(
        // ---- the page
        floatSetting("letter-size", "how big writing shows, dp (stretching the cursor sets it too)", 4.0, 48.0, { it.docXhDp }, { p, v -> p.docXhDp = v }),
        floatSetting("line-spacing", "baseline to baseline, in letter heights", 2.2, 6.0, { it.docLineSpacing }, { p, v -> p.docLineSpacing = v }),
        floatSetting("margins", "side and top margins, in letter heights", 0.5, 8.0, { it.docMargin }, { p, v -> p.docMargin = v }),
        Setting("text-width", "fixed width of the text in letter heights; 0 fills the screen (0, or 8 to 90)", { f(it.docColumn) },
            { p, v -> num(v, 0.0, 90.0)?.let { p.docColumn = if (it < 8) 0f else it.toFloat(); OK } ?: "0, or a number from 8 to 90" }),
        floatSetting("paragraph-gap", "extra space between paragraphs, in letter heights", 0.0, 4.0, { it.docParagraphGap }, { p, v -> p.docParagraphGap = v }),
        floatSetting("first-line-indent", "in letter heights", 0.0, 6.0, { it.docIndent }, { p, v -> p.docIndent = v }),
        boolSetting("ruled-lines", "faint lines at each line of writing, like a notebook", { it.ruled }, { p, v -> p.ruled = v }),
        boolSetting("gesture-margin", "show the margin where up and down strokes add empty lines", { it.showMargin }, { p, v -> p.showMargin = v }),
        Setting("scrollbar", "where the scrollbar sits (right | left | off)", { it.scrollbar },
            { p, v -> v.lowercase().takeIf { it in setOf("right", "left", "off") }?.let { p.scrollbar = it; OK } ?: "right, left or off" }),
        boolSetting("glide", "words glide into place instead of jumping", { it.animate }, { p, v -> p.animate = v }, Effect.NONE),
        // ---- writing
        boolSetting("auto-number", "return at the end of a list item writes the next number", { it.autoNumber }, { p, v -> p.autoNumber = v }, Effect.NONE),
        boolSetting("word-list-only", "keep and type whole-word forms only for words in the word list", { it.dictionaryOnly }, { p, v -> p.dictionaryOnly = v }, Effect.NONE),
        Setting("word-recognizer", "how your whole words are recognized: elastic (move-split-merge matching, the most accurate), direction (pen direction edit distance, faster) or dtw (shape warping, the earlier one)",
            { it.wordRecognizer },
            { p, v -> v.lowercase().takeIf { it in dev.voidfemme.hone.core.WordRecognizers.names }?.let { p.wordRecognizer = it; OK } ?: "elastic, direction or dtw" },
            Effect.NONE, ValueSpec.Choice(dev.voidfemme.hone.core.WordRecognizers.names.map { ValueSpec.Option(it) })),
        boolSetting("ml-kit", "use Google's ML Kit to read handwriting; off leaves only your own samples, so words you have fewer than 3 samples of mostly stay unread", { it.mlKit }, { p, v -> p.mlKit = v }, Effect.NONE),
        boolSetting("spell-guess", "spell check when guessing misread words (word list and words you've added)", { it.spellGuess }, { p, v -> p.spellGuess = v }, Effect.NONE),
        boolSetting("vary-typed-letters", "typed words use a different take of each letter", { it.sp.getBoolean("typedVariation", true) }, { p, v -> p.sp.edit().putBoolean("typedVariation", v).apply() }, Effect.NONE),
        Setting("type-font", "how typed words are set (${fonts.joinToString(" | ")})", { it.typeFont },
            { p, v -> v.lowercase().takeIf { it in fonts }?.let { p.typeFont = it; OK } ?: fonts.joinToString(", ") }, Effect.NONE),
        floatSetting("type-weight", "extra weight of typeface words, 0 = the typeface exactly (applies to words typed from now on)", 0.0, 2.0, { it.typeWeight }, { p, v -> p.typeWeight = v }, Effect.NONE),
        Setting("draw-ink", "colour of new drawings (theme, or #rrggbb)", { p -> p.drawInk?.let { "#" + String.format(Locale.ROOT, "%06x", it and 0xffffff) } ?: "theme" },
            { p, v -> if (v.lowercase() == "theme") { p.drawInk = null; null } else HexColor.parse(v)?.let { p.drawInk = HexColor.withAlpha(it, 0xff); OK } ?: "theme, or a colour like #3d7bd9" }, Effect.NONE),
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
        floatSetting("palm-size", "a touch wider than this, mm, is a resting hand and never moves the page, 0 turns this off", 0.0, 60.0,
            { it.palmMm }, { p, v -> p.palmMm = v }, Effect.PALM),
        Setting("page-moves", "how fingers move the page: one finger or two, two fingers only, or never, scrollbar only (free | two-fingers | locked)",
            { it.pageMoves },
            { p, v -> PageMoves.of(v)?.let { p.pageMoves = it.word; OK } ?: "free, two-fingers or locked" }, Effect.PALM),
        Setting("dot-wait-ms", "extra wait for i dots and t crosses, ms; 0 turns it off (0 to 3000)", { it.markWaitMs.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..3000 }?.let { p.markWaitMs = it; OK } ?: "a whole number from 0 to 3000" }, Effect.NONE, ValueSpec.Number(0.0, 3000.0, whole = true)),
        // the apparatus
        floatSetting("cursor-min-height", "the cursor is never drawn shorter than this, dp, however small the text; 0 = exactly the text's height", 0.0, 64.0,
            { it.cursorMinDp }, { p, v -> p.cursorMinDp = v }, Effect.NONE),
        boolSetting("cursor-blink", "the resting cursor blinks, like a text caret", { it.cursorBlink }, { p, v -> p.cursorBlink = v }, Effect.NONE),
        floatSetting("wall-pull", "how far, dp, you pull a leg on a wall (or its measuring line) toward the red dot or the middle of the page before it lets go", 4.0, 60.0,
            { it.wallPullDp }, { p, v -> p.wallPullDp = v }, Effect.NONE),
        boolSetting("snapping", "the apparatus settles on crossings, lines and circles, and turns in steps; off, it goes exactly where you put it (the tray's snap key)",
            { it.snapping }, { p, v -> p.snapping = v }, Effect.NONE),
        floatSetting("caliper-snap", "the calipers' red tips settle on lines, edges and a selected curve's guides this near, dp; 0 turns it off", 0.0, 24.0,
            { it.caliperSnapDp }, { p, v -> p.caliperSnapDp = v }, Effect.NONE),
        floatSetting("flick-home", "flick the red dot toward the tray at least this fast, dp a second, and the apparatus flies home; lower is easier, 0 turns it off", 0.0, 6000.0,
            { it.flickHomeSpeed }, { p, v -> p.flickHomeSpeed = v }, Effect.NONE),
        Setting("sound-volume", "how loud the apparatus and the pivots are; 0 is silent, and so is a muted tablet (0 to 100)", { it.soundVolume.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..100 }?.let { p.soundVolume = it; OK } ?: "a whole number from 0 to 100" }, Effect.NONE, ValueSpec.Number(0.0, 100.0, whole = true)),
        boolSetting("vibration", "the apparatus and the pivots vibrate when they click together, on tablets that can", { it.haptics }, { p, v -> p.haptics = v }, Effect.NONE),
        // words kept on screen where you wrote them, so a late dot or cross still finds its word
        Setting("hold-words", "words kept on screen before they go into the document; 0 turns it off (0 to 6)", { it.holdWords.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..6 }?.let { p.holdWords = it; OK } ?: "a whole number from 0 to 6" }, Effect.NONE, ValueSpec.Number(0.0, 6.0, whole = true)),
        Setting("hold-pause-ms", "after a pause this long, ms, all the kept words go in (1500 to 30000)", { it.holdPauseMs.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 1500..30000 }?.let { p.holdPauseMs = it; OK } ?: "a whole number from 1500 to 30000" }, Effect.NONE, ValueSpec.Number(1500.0, 30000.0, whole = true)),
        // ---- ink analysis and your letters (a tap there, or a control placed there, sets these too)
        Setting("analysis-graphs", "what the ink analysis graphs show (position | speed)",
            { if (it.sp.getInt(AnalysisView.CHANNEL, 0) == 1) "speed" else "position" },
            { p, v -> when (v.lowercase()) { "position" -> 0; "speed" -> 1; else -> null }?.let { p.sp.edit().putInt(AnalysisView.CHANNEL, it).apply(); OK } ?: "position or speed" }, Effect.NONE),
        Setting("analysis-harmonics", "harmonics that rebuild your ink in the Fourier part (2 | 4 | 8 | 16)",
            { (it.sp.getInt(AnalysisView.HARMONICS, 8).takeIf { h -> h in AnalysisView.HARMONIC_CHOICES } ?: 8).toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in AnalysisView.HARMONIC_CHOICES }?.let { p.sp.edit().putInt(AnalysisView.HARMONICS, it).apply(); OK } ?: "2, 4, 8 or 16" }, Effect.NONE),
        floatSetting("analysis-window", "seconds of writing the analysis graphs show", 1.0, 20.0,
            { it.sp.getFloat(AnalysisView.WINDOW, 4f) }, { p, v -> p.sp.edit().putFloat(AnalysisView.WINDOW, v).apply() }, Effect.NONE),
        Setting("letters-size", "how big forms show on the letters and words pages (s | m | l | xl)",
            { listOf("s", "m", "l", "xl")[it.sp.getInt("formSize", 1).coerceIn(0, 3)] },
            { p, v -> listOf("s", "m", "l", "xl").indexOf(v.lowercase()).takeIf { it >= 0 }?.let { p.sp.edit().putInt("formSize", it).apply(); OK } ?: "s, m, l or xl" }, Effect.NONE),
        boolSetting("letters-heat-map", "letters and words pages: colour forms by where your samples disagree",
            { it.sp.getBoolean("libraryHeat", false) }, { p, v -> p.sp.edit().putBoolean("libraryHeat", v).apply() }, Effect.NONE),
        Setting("renderer", "how ink is drawn (${InkCanvas.backends.mapIndexed { i, b -> "$i ${b.first}" }.joinToString(" | ")})", { it.backend.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in InkCanvas.backends.indices }?.let { p.backend = it; OK } ?: "a number from 0 to ${InkCanvas.backends.lastIndex}" }, Effect.RENDERER),
        // worked-out letter forms, word averages, alignments: kept so they aren't worked out again
        boolSetting("analysis-cache", "keep worked-out letter forms, word averages and alignments between runs; results are the same either way, only faster",
            { it.analysisCache }, { p, v -> p.analysisCache = v }, Effect.CACHE),
        Setting("analysis-cache-ram-mb", "memory those may take, MB; 0 keeps them on storage only (0 to 64)", { it.analysisCacheRamMb.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..64 }?.let { p.analysisCacheRamMb = it; OK } ?: "a whole number from 0 to 64" }, Effect.CACHE, ValueSpec.Number(0.0, 64.0, whole = true)),
        Setting("analysis-cache-disk-mb", "storage those may take, MB; 0 keeps nothing between runs (0 to 512)", { it.analysisCacheDiskMb.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..512 }?.let { p.analysisCacheDiskMb = it; OK } ?: "a whole number from 0 to 512" }, Effect.CACHE, ValueSpec.Number(0.0, 512.0, whole = true)),
        boolSetting("compress-files", "store documents, checkpoints and word samples compressed (existing files change over when the app next starts)", { it.compressFiles }, { p, v -> p.compressFiles = v }, Effect.NONE),
        boolSetting("thin-checkpoints", "delete old daily checkpoints: all kept for 7 days, then weekly to 2 months, then monthly (back up first; done when the app starts)", { it.thinCheckpoints }, { p, v -> p.thinCheckpoints = v }, Effect.NONE),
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
            { p, v -> TargetSource.entries.firstOrNull { it.name.equals(v, true) }?.let { s -> p.tuning = p.tuning.copy(target = p.tuning.target.copy(source = s)); OK } ?: "page, history or blend" }, Effect.CLEANUP),
        cleanup("history-share", "in blend: how much history counts", { it.target.historyWeight }, { t, v -> t.copy(target = t.target.copy(historyWeight = v)) }),
        cleanup("history-half-life", "days until old writing counts half", { it.target.halfLifeDays }, { t, v -> t.copy(target = t.target.copy(halfLifeDays = v)) }, 3.0, 180.0),
        Setting("slant-by-hand", "pull toward this slant in degrees, or off (off, or -10 to 45)", { p -> p.tuning.target.manualSlantDeg?.let { f(it) } ?: "off" },
            { p, v -> if (bool(v) == false) { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualSlantDeg = null)); null }
                else num(v, -10.0, 45.0)?.let { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualSlantDeg = it)); OK } ?: "off, or a number from -10 to 45" }, Effect.CLEANUP),
        Setting("word-gap-by-hand", "pull toward this word gap in letter heights, or off (off, or 0.3 to 3)", { p -> p.tuning.target.manualWordGap?.let { f(it) } ?: "off" },
            { p, v -> if (bool(v) == false) { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualWordGap = null)); null }
                else num(v, 0.3, 3.0)?.let { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualWordGap = it)); OK } ?: "off, or a number from 0.3 to 3" }, Effect.CLEANUP),
    )

    private val byKey = settings.associateBy { it.key }

    private val header = listOf(
        "hone.conf: Hone's settings. Change a value, then save (the strip under this page).",
        "One setting a line:  key = value   # a comment",
        "Letter size also follows the cursor: stretch it taller or shorter.",
        "[slider] [switch] [check] [choice] or [readout] first in a line's comment puts that control under it: it sets the value live.",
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
            val err = problem(s.set(prefs, e.value))
            if (err != null) { problems += "line ${e.line}: ${e.key} wants $err"; continue }
            if (s.get(prefs) != before) changed += s
        }
        runCatching { file(dir).writeText(text) }.onFailure { problems += "couldn't save the file: ${it.message}" }
        return Result(changed, problems)
    }

    fun setting(key: String): Setting? = byKey[key.lowercase()]

    /** Setting [key]'s value now, as the file writes it. */
    fun value(prefs: Prefs, key: String): String? = byKey[key.lowercase()]?.get?.invoke(prefs)

    /**
     * One setting changed live (by a control): checked and applied now. With [write], its line
     * of the file on disk gets the value too, every other line left as it is (a slider writes
     * once, when you let go). [Result.changed] has it when the value is different now.
     */
    fun setLive(dir: File, prefs: Prefs, key: String, value: String, write: Boolean = true): Result {
        val s = byKey[key.lowercase()] ?: return Result(emptyList(), listOf("no setting called $key"))
        val before = s.get(prefs)
        problem(s.set(prefs, value))?.let { return Result(emptyList(), listOf("$key wants $it")) }
        val now = s.get(prefs)
        val problems = if (write) writeLine(dir, prefs, s.key) { Conf.update(it, listOf(s.key to now)) } else emptyList()
        return Result(if (now == before) emptyList() else listOf(s), problems)
    }

    /** Setting [key]'s line in the file on disk asks for a control of [kind] (null: none), as the settings page shows it. */
    fun markLive(dir: File, prefs: Prefs, key: String, kind: dev.voidfemme.hone.core.ControlKind?): List<String> =
        writeLine(dir, prefs, key) { text -> text.lines().joinToString("\n") { l -> if (Conf.keyOf(l) == key.lowercase()) Conf.withMarker(l, kind) else l } }

    /** The lines that get a control the first time the settings page opens with controls: a start, to see how they work. */
    private val seeded = listOf(
        "letter-size" to dev.voidfemme.hone.core.ControlKind.SLIDER,
        "line-spacing" to dev.voidfemme.hone.core.ControlKind.SLIDER,
        "stroke-width" to dev.voidfemme.hone.core.ControlKind.SLIDER,
        "ruled-lines" to dev.voidfemme.hone.core.ControlKind.SWITCH,
        "grid" to dev.voidfemme.hone.core.ControlKind.SWITCH,
        "scrollbar" to dev.voidfemme.hone.core.ControlKind.CHOICE,
    )

    /** Once: a few lines of the file ask for a control ([seeded]), where they don't already say something else. */
    fun seedControls(dir: File, prefs: Prefs) {
        if (prefs.sp.getBoolean("confControlsSeeded", false)) return
        prefs.sp.edit().putBoolean("confControlsSeeded", true).apply()
        val f = file(dir)
        val have = runCatching { f.readText() }.getOrNull()
        val base = if (have.isNullOrBlank()) text(dir, prefs) else have
        if (base.lines().any { Conf.markerOf(it) != null }) return
        val want = seeded.toMap()
        runCatching { f.writeText(base.lines().joinToString("\n") { l -> Conf.keyOf(l)?.let { want[it] }?.let { Conf.withMarker(l, it) } ?: l }) }
    }

    /** The file on disk (made fresh if there isn't one) changed by [change]. */
    private fun writeLine(dir: File, prefs: Prefs, key: String, change: (String) -> String): List<String> {
        val f = file(dir)
        val have = runCatching { f.readText() }.getOrNull()
        // a file without this setting yet gets it (and any other missing one) first
        val base = if (have.isNullOrBlank()) text(dir, prefs) else if (have.lines().none { Conf.keyOf(it) == key.lowercase() }) text(dir, prefs) else have
        return runCatching { f.writeText(change(base)) }.exceptionOrNull()?.let { listOf("couldn't save the file: ${it.message}") }.orEmpty()
    }

    /** At start: a hone.conf edited outside the app (over adb, say) wins over what was stored. */
    fun load(dir: File, prefs: Prefs) {
        val f = file(dir)
        if (!f.exists()) return
        val text = runCatching { f.readText() }.getOrNull() ?: return
        for (e in Conf.entries(text)) byKey[e.key]?.set?.invoke(prefs, e.value)
    }
}
