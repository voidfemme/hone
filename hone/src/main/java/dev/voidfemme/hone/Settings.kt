package dev.voidfemme.hone

import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.TargetSource
import dev.voidfemme.hone.core.ValueSpec
import dev.voidfemme.ink.InkCanvas
import java.util.Locale

/**
 * Every setting there is, by key: what it does, the values it takes ([Setting.spec]), its value
 * now, and how to set it. The values are kept in [Prefs]. Set one through [HonePage.set], so what
 * it touches follows. (Colours and type are the [Theme].)
 */
object Settings {

    /** One setting: its key, what it does (ending in the values it takes), how to read it out of [Prefs] and put it back. */
    class Setting(
        val key: String,
        val comment: String,
        val get: (Prefs) -> String,
        /** Puts [v] in; returns null when it worked, or what was wrong with it. */
        val set: (Prefs, String) -> String?,
        /** What has to happen after it changes. */
        val effect: Effect = Effect.LAYOUT,
        /** The values it takes; null: read from the brackets that end [comment]. */
        spec: ValueSpec? = null,
        /** Choices there are besides, which come and go. */
        private val more: (() -> List<ValueSpec.Option>)? = null,
    ) {
        private val always: ValueSpec = spec ?: ValueSpec.fromDescription(comment)
        val spec: ValueSpec get() = if (more != null && always is ValueSpec.Choice) ValueSpec.Choice(always.options + more.invoke()) else always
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

    val all: List<Setting> = listOf(
        boolSetting("analysis-cache", "keep worked-out letter forms, word averages and alignments between runs; results are the same either way, only faster",
            { it.analysisCache }, { p, v -> p.analysisCache = v }, Effect.CACHE),
        Setting("analysis-cache-disk-mb", "storage those may take, MB; 0 keeps nothing between runs (0 to 512)", { it.analysisCacheDiskMb.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..512 }?.let { p.analysisCacheDiskMb = it; OK } ?: "a whole number from 0 to 512" }, Effect.CACHE, ValueSpec.Number(0.0, 512.0, whole = true)),
        Setting("analysis-cache-ram-mb", "memory those may take, MB; 0 keeps them on storage only (0 to 64)", { it.analysisCacheRamMb.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..64 }?.let { p.analysisCacheRamMb = it; OK } ?: "a whole number from 0 to 64" }, Effect.CACHE, ValueSpec.Number(0.0, 64.0, whole = true)),
        Setting("analysis-graphs", "what the ink analysis graphs show (position | speed)",
            { if (it.sp.getInt(AnalysisView.CHANNEL, 0) == 1) "speed" else "position" },
            { p, v -> when (v.lowercase()) { "position" -> 0; "speed" -> 1; else -> null }?.let { p.sp.edit().putInt(AnalysisView.CHANNEL, it).apply(); OK } ?: "position or speed" }, Effect.NONE),
        Setting("analysis-harmonics", "harmonics that rebuild your ink in the Fourier part (2 | 4 | 8 | 16)",
            { (it.sp.getInt(AnalysisView.HARMONICS, 8).takeIf { h -> h in AnalysisView.HARMONIC_CHOICES } ?: 8).toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in AnalysisView.HARMONIC_CHOICES }?.let { p.sp.edit().putInt(AnalysisView.HARMONICS, it).apply(); OK } ?: "2, 4, 8 or 16" }, Effect.NONE),
        floatSetting("analysis-window", "seconds of writing the analysis graphs show", 1.0, 20.0,
            { it.sp.getFloat(AnalysisView.WINDOW, 4f) }, { p, v -> p.sp.edit().putFloat(AnalysisView.WINDOW, v).apply() }, Effect.NONE),
        boolSetting("auto-number", "return at the end of a list item writes the next number", { it.autoNumber }, { p, v -> p.autoNumber = v }, Effect.NONE),
        floatSetting("caliper-snap", "the calipers' red tips settle on lines, edges and a selected curve's guides this near, dp; 0 turns it off", 0.0, 24.0,
            { it.caliperSnapDp }, { p, v -> p.caliperSnapDp = v }, Effect.NONE),
        boolSetting("clean-after-pause", "tidy the document after a pause in writing", { it.autoClean }, { p, v -> p.autoClean = v }, Effect.NONE),
        cleanup("cleanup.baseline", "how hard cleanup straightens the baseline", { it.cleanup.baseline }, { t, v -> t.copy(cleanup = t.cleanup.copy(baseline = v)) }),
        cleanup("cleanup.cell-width", "grid cell width, in letter heights", { it.cleanup.cellWidth }, { t, v -> t.copy(cleanup = t.cleanup.copy(cellWidth = v)) }, 0.7, 2.2),
        cleanup("cleanup.even-cells", "letters in even cells (grid mode sets 1)", { it.cleanup.monospace }, { t, v -> t.copy(cleanup = t.cleanup.copy(monospace = v)) }),
        cleanup("cleanup.pressure", "how much it evens out pressure", { it.cleanup.pressure }, { t, v -> t.copy(cleanup = t.cleanup.copy(pressure = v)) }),
        cleanup("cleanup.size", "how hard it evens letter size", { it.cleanup.size }, { t, v -> t.copy(cleanup = t.cleanup.copy(size = v)) }),
        cleanup("cleanup.slant", "how hard it evens the slant", { it.cleanup.slant }, { t, v -> t.copy(cleanup = t.cleanup.copy(slant = v)) }),
        cleanup("cleanup.slant-offset", "degrees added to the slant it pulls toward", { it.cleanup.slantOffsetDeg }, { t, v -> t.copy(cleanup = t.cleanup.copy(slantOffsetDeg = v)) }, -20.0, 20.0),
        cleanup("cleanup.smoothing", "how much it smooths strokes", { it.cleanup.smoothing }, { t, v -> t.copy(cleanup = t.cleanup.copy(smoothing = v)) }),
        cleanup("cleanup.spacing", "how hard it evens word spacing", { it.cleanup.spacing }, { t, v -> t.copy(cleanup = t.cleanup.copy(spacing = v)) }),
        boolSetting("compress-files", "store documents, checkpoints and word samples compressed (existing files change over when the app next starts)", { it.compressFiles }, { p, v -> p.compressFiles = v }, Effect.NONE),
        boolSetting("cursor-blink", "the resting cursor blinks, like a text caret", { it.cursorBlink }, { p, v -> p.cursorBlink = v }, Effect.NONE),
        floatSetting("cursor-min-height", "the cursor is never drawn shorter than this, dp, however small the text; 0 = exactly the text's height", 0.0, 64.0,
            { it.cursorMinDp }, { p, v -> p.cursorMinDp = v }, Effect.NONE),
        Setting("dot-wait-ms", "extra wait for i dots and t crosses, ms; 0 turns it off (0 to 3000)", { it.markWaitMs.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..3000 }?.let { p.markWaitMs = it; OK } ?: "a whole number from 0 to 3000" }, Effect.NONE, ValueSpec.Number(0.0, 3000.0, whole = true)),
        boolSetting("details-join", "what you draw by hand on a drawing becomes part of it, on top; split takes it off again", { it.detailsJoin }, { p, v -> p.detailsJoin = v }, Effect.NONE),
        Setting("draw-ink", "colour of new drawings (theme, or #rrggbb)", { p -> p.drawInk?.let { "#" + String.format(Locale.ROOT, "%06x", it and 0xffffff) } ?: "theme" },
            { p, v -> if (v.lowercase() == "theme") { p.drawInk = null; null } else HexColor.parse(v)?.let { p.drawInk = HexColor.withAlpha(it, 0xff); OK } ?: "theme, or a colour like #3d7bd9" }, Effect.NONE),
        floatSetting("first-line-indent", "in letter heights", 0.0, 6.0, { it.docIndent }, { p, v -> p.docIndent = v }),
        floatSetting("flick-home", "flick the red dot of the apparatus or a pivot toward its place on the rail at least this fast, dp a second, and it flies home; lower is easier, 0 turns it off", 0.0, 6000.0,
            { it.flickHomeSpeed }, { p, v -> p.flickHomeSpeed = v }, Effect.NONE),
        Setting("frames-through", "earlier frames that show through, faint, while you draw one of a flip book (0 | 1 | 2 | 3)", { it.framesThrough.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..3 }?.let { p.framesThrough = it; OK } ?: "a whole number from 0 to 3" }, Effect.NONE),
        boolSetting("glide", "words glide into place instead of jumping", { it.animate }, { p, v -> p.animate = v }, Effect.NONE),
        boolSetting("grid", "grid mode: words on an even grid, sums line up", { it.gridMode },
            { p, v -> p.gridMode = v; val t = p.tuning; if (v && t.cleanup.monospace == 0.0) p.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 1.0)); if (!v) p.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 0.0)) }, Effect.CLEANUP),
        boolSetting("grid-squares", "grid mode: show the squares on the page", { it.gridSquares }, { p, v -> p.gridSquares = v }),
        cleanup("history-half-life", "days until old writing counts half", { it.target.halfLifeDays }, { t, v -> t.copy(target = t.target.copy(halfLifeDays = v)) }, 3.0, 180.0),
        cleanup("history-share", "in blend: how much history counts", { it.target.historyWeight }, { t, v -> t.copy(target = t.target.copy(historyWeight = v)) }),
        boolSetting("start-on-index", "otherwise Hone opens where you left off", { it.startOnIndex }, { p, v -> p.startOnIndex = v }, Effect.NONE),
        boolSetting("hold-page", "one finger on the page doesn't move it; two fingers still do", { it.holdPage }, { p, v -> p.holdPage = v }, Effect.NONE),
        Setting("hold-pause-ms", "after a pause this long, ms, all the kept words go in (1500 to 30000)", { it.holdPauseMs.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 1500..30000 }?.let { p.holdPauseMs = it; OK } ?: "a whole number from 1500 to 30000" }, Effect.NONE, ValueSpec.Number(1500.0, 30000.0, whole = true)),
        Setting("hold-words", "words kept on screen before they go into the document; 0 turns it off (0 to 6)", { it.holdWords.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..6 }?.let { p.holdWords = it; OK } ?: "a whole number from 0 to 6" }, Effect.NONE, ValueSpec.Number(0.0, 6.0, whole = true)),
        boolSetting("learn-letters", "learn your letters as you write (from words that read cleanly)", { it.learn }, { p, v -> p.learn = v }, Effect.NONE),
        boolSetting("lines-as-written", "a dot, dash, number or box starts a line where you write it, three short lines stay three lines, and ↵ can be drawn", { it.linesAsWritten }, { p, v -> p.linesAsWritten = v }, Effect.NONE),
        floatSetting("letter-size", "how big writing shows, dp", 4.0, 48.0, { it.docXhDp }, { p, v -> p.docXhDp = v }),
        boolSetting("left-handed", "you write with your left hand, so the rail stands on the right", { it.leftHanded }, { p, v -> p.leftHanded = v }, Effect.NONE),
        boolSetting("letters-heat-map", "colour the forms of your letters and words by where your samples disagree",
            { it.sp.getBoolean("libraryHeat", false) }, { p, v -> p.sp.edit().putBoolean("libraryHeat", v).apply() }, Effect.NONE),
        Setting("letters-size", "how big the forms of your letters and words are shown (s | m | l | xl)",
            { listOf("s", "m", "l", "xl")[it.sp.getInt("formSize", 1).coerceIn(0, 3)] },
            { p, v -> listOf("s", "m", "l", "xl").indexOf(v.lowercase()).takeIf { it >= 0 }?.let { p.sp.edit().putInt("formSize", it).apply(); OK } ?: "s, m, l or xl" }, Effect.NONE),
        floatSetting("line-spacing", "baseline to baseline, in letter heights", 2.2, 6.0, { it.docLineSpacing }, { p, v -> p.docLineSpacing = v }),
        boolSetting("marks-margin", "a margin on the left where any small sign is its line's mark; hidden, it takes no room and marks stand in front of their lines", { it.marksMargin }, { p, v -> p.marksMargin = v }),
        floatSetting("margins", "side and top margins, in letter heights", 0.5, 8.0, { it.docMargin }, { p, v -> p.docMargin = v }),
        boolSetting("ml-kit", "use Google's ML Kit to read handwriting; off leaves only your own samples, so words you have fewer than 3 samples of mostly stay unread", { it.mlKit }, { p, v -> p.mlKit = v }, Effect.NONE),
        boolSetting("palm-guard", "ignore fingers on the page while the pen is near", { it.palmGuard }, { p, v -> p.palmGuard = v }, Effect.PALM),
        floatSetting("palm-size", "a touch wider than this, mm, is a resting hand and is ignored, 0 turns this off", 0.0, 60.0,
            { it.palmMm }, { p, v -> p.palmMm = v }, Effect.PALM),
        floatSetting("paragraph-gap", "extra space between paragraphs, in letter heights", 0.0, 4.0, { it.docParagraphGap }, { p, v -> p.docParagraphGap = v }),
        Setting("pull-toward", "what cleanup pulls toward (page | history | blend)", { it.tuning.target.source.name.lowercase() },
            { p, v -> TargetSource.entries.firstOrNull { it.name.equals(v, true) }?.let { s -> p.tuning = p.tuning.copy(target = p.tuning.target.copy(source = s)); OK } ?: "page, history or blend" }, Effect.CLEANUP),
        boolSetting("read-after-pause", "read your words after a pause in writing", { it.autoRead }, { p, v -> p.autoRead = v }, Effect.NONE),
        Setting("renderer", "how ink is drawn (${InkCanvas.backends.mapIndexed { i, b -> "$i ${b.first}" }.joinToString(" | ")})", { it.backend.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in InkCanvas.backends.indices }?.let { p.backend = it; OK } ?: "a number from 0 to ${InkCanvas.backends.lastIndex}" }, Effect.RENDERER),
        boolSetting("ruled-lines", "faint lines at each line of writing", { it.ruled }, { p, v -> p.ruled = v }),
        Setting("slant-by-hand", "pull toward this slant in degrees, or off (off, or -10 to 45)", { p -> p.tuning.target.manualSlantDeg?.let { f(it) } ?: "off" },
            { p, v -> if (bool(v) == false) { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualSlantDeg = null)); null }
                else num(v, -10.0, 45.0)?.let { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualSlantDeg = it)); OK } ?: "off, or a number from -10 to 45" }, Effect.CLEANUP),
        Setting("sound-volume", "how loud the apparatus, the pivots and what can't be done are; 0 is silent, and so is a muted tablet (0 to 100)", { it.soundVolume.toString() },
            { p, v -> v.toIntOrNull()?.takeIf { it in 0..100 }?.let { p.soundVolume = it; OK } ?: "a whole number from 0 to 100" }, Effect.NONE, ValueSpec.Number(0.0, 100.0, whole = true)),
        boolSetting("spell-guess", "spell check when guessing misread words (word list and words you've added)", { it.spellGuess }, { p, v -> p.spellGuess = v }, Effect.NONE),
        boolSetting("read-construction", "tap a circle, track or curve the instruments show and its measures come out; keep it as a thin dashed line, which is never ink, or ink it", { it.readConstruction }, { p, v -> p.readConstruction = v }, Effect.NONE),
        boolSetting("show-construction", "show the lines of construction kept with a page, and settle on them", { it.showConstruction }, { p, v -> p.showConstruction = v }, Effect.NONE),
        boolSetting("snapping", "the apparatus settles on crossings, ends, lines and circles and turns in steps, and a pivot's speed ring clicks; off, everything goes exactly where you put it",
            { it.snapping }, { p, v -> p.snapping = v }, Effect.NONE),
        floatSetting("eraser-size", "how wide the eraser is, dp", 4.0, 60.0, { it.eraserDp }, { p, v -> p.eraserDp = v }, Effect.NONE),
        floatSetting("fill-gap", "how wide a gap in a shape's outline fill still closes, dp", 0.0, 60.0, { it.fillGapDp }, { p, v -> p.fillGapDp = v }, Effect.NONE),
        boolSetting("show-refusals", "when something can't be done, what refused moves or lights up, and points to what would work; off, the line under the page says so and nothing else does", { it.showsRefusals }, { p, v -> p.showsRefusals = v }, Effect.NONE),
        floatSetting("stroke-width", "width of your pen's line, dp", 0.5, 12.0, { it.strokeWidthDp }, { p, v -> p.strokeWidthDp = v }, Effect.RENDERER),
        Setting("text-width", "fixed width of the text in letter heights; 0 fills the screen (0, or 8 to 90)", { f(it.docColumn) },
            { p, v -> num(v, 0.0, 90.0)?.let { p.docColumn = if (it < 8) 0f else it.toFloat(); OK } ?: "0, or a number from 8 to 90" }),
        boolSetting("thin-checkpoints", "delete old daily checkpoints: all kept for 7 days, then weekly to 2 months, then monthly (back up first; done when the app starts)", { it.thinCheckpoints }, { p, v -> p.thinCheckpoints = v }, Effect.NONE),
        boolSetting("timing-log", "keep a timing log in files/perf/ to find what's slow", { it.perfLog }, { p, v -> p.perfLog = v }, Effect.TIMING),
        Setting("type-font", "how typed words are set (${fonts.joinToString(" | ")})", { it.typeFont },
            { p, v -> v.lowercase().takeIf { it in fonts || Fonts.has(it) }?.let { p.typeFont = it; OK } ?: "${fonts.joinToString(", ")}, or a font you added" }, Effect.NONE,
            more = { Fonts.all.map { ValueSpec.Option(it.id, it.name) } }),
        floatSetting("type-weight", "extra weight of typeface words, 0 = the typeface exactly (applies to words typed from now on)", 0.0, 2.0, { it.typeWeight }, { p, v -> p.typeWeight = v }, Effect.NONE),
        boolSetting("vary-typed-letters", "typed words use a different take of each letter", { it.sp.getBoolean("typedVariation", true) }, { p, v -> p.sp.edit().putBoolean("typedVariation", v).apply() }, Effect.NONE),
        boolSetting("vibration", "the apparatus and the pivots vibrate when they click together, on tablets that can", { it.haptics }, { p, v -> p.haptics = v }, Effect.NONE),
        floatSetting("wall-pull", "how far, dp, you pull a leg on a wall (or its measuring line) toward the red dot or the middle of the page before it lets go", 4.0, 60.0,
            { it.wallPullDp }, { p, v -> p.wallPullDp = v }, Effect.NONE),
        Setting("word-gap-by-hand", "pull toward this word gap in letter heights, or off (off, or 0.3 to 3)", { p -> p.tuning.target.manualWordGap?.let { f(it) } ?: "off" },
            { p, v -> if (bool(v) == false) { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualWordGap = null)); null }
                else num(v, 0.3, 3.0)?.let { p.tuning = p.tuning.copy(target = p.tuning.target.copy(manualWordGap = it)); OK } ?: "off, or a number from 0.3 to 3" }, Effect.CLEANUP),
        boolSetting("word-list-only", "keep and type whole-word forms only for words in the word list", { it.dictionaryOnly }, { p, v -> p.dictionaryOnly = v }, Effect.NONE),
        Setting("word-recognizer", "how your whole words are recognized: elastic (move-split-merge matching, the most accurate), direction (pen direction edit distance, faster) or dtw (shape warping, the earlier one)",
            { it.wordRecognizer },
            { p, v -> v.lowercase().takeIf { it in dev.voidfemme.hone.core.WordRecognizers.names }?.let { p.wordRecognizer = it; OK } ?: "elastic, direction or dtw" },
            Effect.NONE, ValueSpec.Choice(dev.voidfemme.hone.core.WordRecognizers.names.map { ValueSpec.Option(it) })),
    ) + Trial.entries.map { t -> boolSetting(t.key, t.does, { it.tries(t) }, { p, v -> p.sp.edit().putBoolean(t.key, v).apply() }, Effect.NONE) }

    private val byKey = all.associateBy { it.key }

    fun setting(key: String): Setting? = byKey[key.lowercase()]

    /** Setting [key]'s value now, as written. */
    fun value(prefs: Prefs, key: String): String? = byKey[key.lowercase()]?.get?.invoke(prefs)

    /** Sets [key] to [value]. Null when it went in, or what was wrong with it. */
    fun set(prefs: Prefs, key: String, value: String): String? {
        val s = byKey[key.lowercase()] ?: return "no setting called $key"
        return problem(s.set(prefs, value))?.let { "$key wants $it" }
    }
}
