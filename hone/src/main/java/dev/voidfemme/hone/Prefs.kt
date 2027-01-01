package dev.voidfemme.hone

import dev.voidfemme.hone.core.Palettes
import android.content.Context
import dev.voidfemme.hone.core.CleanupSettings
import dev.voidfemme.hone.core.TargetChoice
import dev.voidfemme.hone.core.TargetSource
import org.json.JSONObject

/** Everything adjustable, kept together so it can be saved to a slot (A/B) and compared. */
data class Tuning(
    val cleanup: CleanupSettings = CleanupSettings(),
    val target: TargetChoice = TargetChoice(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("baseline", cleanup.baseline); put("slant", cleanup.slant); put("size", cleanup.size)
        put("smoothing", cleanup.smoothing); put("spacing", cleanup.spacing); put("pressure", cleanup.pressure)
        put("slantOffsetDeg", cleanup.slantOffsetDeg); put("monospace", cleanup.monospace); put("cellWidth", cleanup.cellWidth)
        put("source", target.source.name); put("historyWeight", target.historyWeight); put("halfLifeDays", target.halfLifeDays)
        target.manualSlantDeg?.let { put("manualSlantDeg", it) }
        target.manualWordGap?.let { put("manualWordGap", it) }
    }

    companion object {
        fun fromJson(o: JSONObject): Tuning {
            val d = CleanupSettings()
            val t = TargetChoice()
            return Tuning(
                CleanupSettings(
                    baseline = o.optDouble("baseline", d.baseline), slant = o.optDouble("slant", d.slant),
                    size = o.optDouble("size", d.size), smoothing = o.optDouble("smoothing", d.smoothing),
                    spacing = o.optDouble("spacing", d.spacing), pressure = o.optDouble("pressure", d.pressure),
                    slantOffsetDeg = o.optDouble("slantOffsetDeg", d.slantOffsetDeg),
                    monospace = o.optDouble("monospace", d.monospace), cellWidth = o.optDouble("cellWidth", d.cellWidth),
                ),
                TargetChoice(
                    source = runCatching { TargetSource.valueOf(o.optString("source")) }.getOrDefault(t.source),
                    historyWeight = o.optDouble("historyWeight", t.historyWeight),
                    halfLifeDays = o.optDouble("halfLifeDays", t.halfLifeDays),
                    manualSlantDeg = if (o.has("manualSlantDeg")) o.getDouble("manualSlantDeg") else null,
                    manualWordGap = if (o.has("manualWordGap")) o.getDouble("manualWordGap") else null,
                ),
            )
        }
    }
}

class Prefs(context: Context) {
    /** The stored values themselves. */
    val sp = context.getSharedPreferences("hone", Context.MODE_PRIVATE)
    private val filesDir = context.filesDir.also(Fonts::open)

    /** Colours and type. */
    var theme: Theme
        get() = Theme.load(filesDir)
        set(v) = Theme.save(filesDir, v)

    /** How typed words are set: a typeface ("serif", "sans", "mono", "cursive"; plain sans unless you choose), the id of a font of yours ([Fonts]), or "hand" to write them in your letters. */
    var typeFont: String
        get() = (sp.getString("typeFont", "sans") ?: "sans").let { if (Fonts.isId(it) && !Fonts.has(it)) "sans" else it }
        set(v) = sp.edit().putString("typeFont", v).apply()

    /** How heavy typeface words are drawn beyond the typeface's own weight, as a fraction of the pen width (0 = the typeface exactly). Applies to words typed after the change. */
    var typeWeight: Float
        get() = sp.getFloat("typeWeight", 0.4f)
        set(v) = sp.edit().putFloat("typeWeight", v).apply()

    /** Ask Google's ML Kit what a word says, as well as Hone's own matching. */
    var mlKit: Boolean
        get() = sp.getBoolean("mlKit", true)
        set(v) = sp.edit().putBoolean("mlKit", v).apply()

    /** Whole-word forms are only kept for words in the word list (on unless you turn it off). */
    var dictionaryOnly: Boolean
        get() = sp.getBoolean("dictionaryOnly", true)
        set(v) = sp.edit().putBoolean("dictionaryOnly", v).apply()

    /** Guess misread words from a spelling list (the bundled word list and your own words), not only from words you've used. */
    var spellGuess: Boolean
        get() = sp.getBoolean("spellGuess", true)
        set(v) = sp.edit().putBoolean("spellGuess", v).apply()

    /** Documents, checkpoints and word samples are stored gzipped. */
    var compressFiles: Boolean
        get() = sp.getBoolean("compressFiles", true)
        set(v) = sp.edit().putBoolean("compressFiles", v).apply()

    /** Old daily checkpoints are thinned by age. Off until you have a backup and turn it on. */
    var thinCheckpoints: Boolean
        get() = sp.getBoolean("thinCheckpoints", false)
        set(v) = sp.edit().putBoolean("thinCheckpoints", v).apply()

    /** Whole-word recognizer ([dev.voidfemme.hone.core.WordRecognizers.names]). */
    var wordRecognizer: String
        get() = sp.getString("wordRecognizer", dev.voidfemme.hone.core.WordRecognizers.DEFAULT) ?: dev.voidfemme.hone.core.WordRecognizers.DEFAULT
        set(v) = sp.edit().putString("wordRecognizer", v).apply()

    /** Letter size (x-height) in the document, dp. */
    var docXhDp: Float
        get() = sp.getFloat("docXhDp", 14f)
        set(v) = sp.edit().putFloat("docXhDp", v).apply()
    /** Baseline to baseline, in x-heights. */
    var docLineSpacing: Float
        get() = sp.getFloat("docLineSpacing", 3.4f)
        set(v) = sp.edit().putFloat("docLineSpacing", v).apply()

    /** Fixed text width, in x-heights: 0 wraps to the screen, more keeps lines to this width (the same wherever it's shown). */
    var docColumn: Float
        get() = sp.getFloat("docColumn", 0f)
        set(v) = sp.edit().putFloat("docColumn", v).apply()

    /** Side and top margins, in x-heights. */
    var docMargin: Float
        get() = sp.getFloat("docMargin", 2.5f)
        set(v) = sp.edit().putFloat("docMargin", v).apply()

    /** The writing hand is the left one: the rail stands on the right. */
    var leftHanded: Boolean
        get() = sp.getBoolean("leftHanded", false)
        set(v) = sp.edit().putBoolean("leftHanded", v).apply()

    /** One finger on the page doesn't move it (two still do). */
    var holdPage: Boolean
        get() = sp.getBoolean("holdPage", false)
        set(v) = sp.edit().putBoolean("holdPage", v).apply()

    /** A computer you paired may keep a wiki the same as your pages ([Wiki]). */
    var wikiOn: Boolean
        get() = sp.getBoolean("wikiOn", false)
        set(v) = sp.edit().putBoolean("wikiOn", v).apply()

    /** The app opens on the opening document, not where you were. */
    var startOnIndex: Boolean
        get() = sp.getBoolean("startOnIndex", false)
        set(v) = sp.edit().putBoolean("startOnIndex", v).apply()

    /** The document of notes about what changed, and how many of [Changes.all] are in it. */
    var changesDoc: String?
        get() = sp.getString("changesDoc", null)
        set(v) = sp.edit().putString("changesDoc", v).apply()
    var changesTold: Int
        get() = sp.getInt("changesTold", 0)
        set(v) = sp.edit().putInt("changesTold", v).apply()

    /** The document last open. */
    var lastDoc: String?
        get() = sp.getString("lastDoc", null)
        set(v) = sp.edit().putString("lastDoc", v).apply()

    /** The way back from [lastDoc] ([HonePage.way]), kept when the app is closed. */
    var way: List<String>
        get() = sp.getString("way", null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        set(v) = sp.edit().putString("way", v.joinToString("\n")).apply()

    /** Extra space between paragraphs, in x-heights. */
    var docParagraphGap: Float
        get() = sp.getFloat("docParagraphGap", 1.2f)
        set(v) = sp.edit().putFloat("docParagraphGap", v).apply()

    /** First-line indent, in x-heights. */
    var docIndent: Float
        get() = sp.getFloat("docIndent", 0f)
        set(v) = sp.edit().putFloat("docIndent", v).apply()

    var tuning: Tuning
        get() = sp.getString("tuning", null)?.let { runCatching { Tuning.fromJson(JSONObject(it)) }.getOrNull() } ?: Tuning()
        set(v) = sp.edit().putString("tuning", v.toJson().toString()).apply()

    fun slot(name: String): Tuning? = sp.getString("slot-$name", null)?.let { runCatching { Tuning.fromJson(JSONObject(it)) }.getOrNull() }
    fun saveSlot(name: String, t: Tuning) = sp.edit().putString("slot-$name", t.toJson().toString()).apply()

    var backend: Int
        get() = sp.getInt("backend", 0)
        set(v) = sp.edit().putInt("backend", v).apply()

    /** Keep a timing log in files/perf/ (see Perf). */
    var perfLog: Boolean
        get() = sp.getBoolean("perfLog", true)
        set(v) = sp.edit().putBoolean("perfLog", v).apply()

    /** Keep worked-out handwriting analysis between runs (see [dev.voidfemme.hone.core.AnalysisCache]). */
    var analysisCache: Boolean
        get() = sp.getBoolean(ANALYSIS_CACHE, true)
        set(v) = sp.edit().putBoolean(ANALYSIS_CACHE, v).apply()
    /** Memory it may hold, MB. */
    var analysisCacheRamMb: Int
        get() = sp.getInt(ANALYSIS_CACHE_RAM_MB, ANALYSIS_CACHE_RAM_DEFAULT)
        set(v) = sp.edit().putInt(ANALYSIS_CACHE_RAM_MB, v.coerceIn(0, 64)).apply()
    /** Storage it may use, MB. */
    var analysisCacheDiskMb: Int
        get() = sp.getInt(ANALYSIS_CACHE_DISK_MB, ANALYSIS_CACHE_DISK_DEFAULT)
        set(v) = sp.edit().putInt(ANALYSIS_CACHE_DISK_MB, v.coerceIn(0, 512)).apply()

    companion object {
        const val ANALYSIS_CACHE = "analysisCache"
        const val ANALYSIS_CACHE_RAM_MB = "analysisCacheRamMb"
        const val ANALYSIS_CACHE_DISK_MB = "analysisCacheDiskMb"
        const val ANALYSIS_CACHE_RAM_DEFAULT = 8
        const val ANALYSIS_CACHE_DISK_DEFAULT = 64
    }

    var lastPage: String?
        get() = sp.getString("lastPage", null)
        set(v) = sp.edit().putString("lastPage", v).apply()

    /** The root document: the one the others can be reached from. */
    var rootDoc: String?
        get() = sp.getString("rootDoc", null)
        set(v) = sp.edit().putString("rootDoc", v).apply()

    /** Pinned documents: they come first in a search. */
    var pinned: Set<String>
        get() = sp.getStringSet("pinnedDocs", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("pinnedDocs", v.toSet()).apply()

    /** Learn letters as you write (only from words that read cleanly). */
    var learn: Boolean
        get() = sp.getBoolean("learn", true)
        set(v) = sp.edit().putBoolean("learn", v).apply()

    /** Words glide into place (from where you wrote them, or where they were) instead of jumping. */
    var animate: Boolean
        get() = sp.getBoolean("animate", true)
        set(v) = sp.edit().putBoolean("animate", v).apply()

    /**
     * Grid mode: words start on an even grid and take whole cells, numbers in a sum line up
     * on the right, the page shows faint squares, and read words' letters go in even cells.
     */
    var gridMode: Boolean
        get() = sp.getBoolean("gridMode", false)
        set(v) = sp.edit().putBoolean("gridMode", v).apply()

    /** ↵ at the end of a list item starts the next with its number (or bullet) written in. */
    var autoNumber: Boolean
        get() = sp.getBoolean("autoNumber", true)
        set(v) = sp.edit().putBoolean("autoNumber", v).apply()

    /** What is drawn on a drawing becomes part of it ([dev.voidfemme.hone.core.Detailing]). */
    var detailsJoin: Boolean
        get() = sp.getBoolean("detailsJoin", true)
        set(v) = sp.edit().putBoolean("detailsJoin", v).apply()

    /** Lines that start with a sign, short lines under one another and a drawn ↵ keep their lines ([dev.voidfemme.hone.core.WrittenLines]). */
    var linesAsWritten: Boolean
        get() = sp.getBoolean("linesAsWritten", true)
        set(v) = sp.edit().putBoolean("linesAsWritten", v).apply()

    /** The margin for marks shows ([dev.voidfemme.hone.core.MarginMarks]). Hidden, marks stand in front of their lines. */
    var marksMargin: Boolean
        get() = sp.getBoolean("marksMargin", true)
        set(v) = sp.edit().putBoolean("marksMargin", v).apply()

    /** Grid mode: the squares shown on the page (the grid is there either way). */
    var gridSquares: Boolean
        get() = sp.getBoolean("gridSquares", true)
        set(v) = sp.edit().putBoolean("gridSquares", v).apply()

    /** Faint lines on the page at each line of writing. */
    var ruled: Boolean
        get() = sp.getBoolean("ruled", false)
        set(v) = sp.edit().putBoolean("ruled", v).apply()

    /** Read words with ML Kit automatically after a pause in writing. */
    var autoRead: Boolean
        get() = sp.getBoolean("autoRead", true)
        set(v) = sp.edit().putBoolean("autoRead", v).apply()

    /** Re-clean the document after a pause in writing (otherwise only when asked). */
    var autoClean: Boolean
        get() = sp.getBoolean("autoClean", true)
        set(v) = sp.edit().putBoolean("autoClean", v).apply()

    /** How many earlier frames of a flip book show through while one is drawn. */
    var framesThrough: Int
        get() = sp.getInt("framesThrough", 1)
        set(v) = sp.edit().putInt("framesThrough", v.coerceIn(0, 3)).apply()

    /** The widest gap in an outline that filling it closes. */
    var fillGapDp: Float
        get() = sp.getFloat("fillGapDp", 14f)
        set(v) = sp.edit().putFloat("fillGapDp", v.coerceIn(0f, 60f)).apply()

    var eraserDp: Float
        get() = sp.getFloat("eraserDp", 14f)
        set(v) = sp.edit().putFloat("eraserDp", v.coerceIn(4f, 60f)).apply()

    var strokeWidthDp: Float
        get() = sp.getFloat("width", 3f)
        set(v) = sp.edit().putFloat("width", v).apply()

    /** Ignore fingers on the page while the pen is near the screen (a resting palm does nothing). */
    var palmGuard: Boolean
        get() = sp.getBoolean("palmGuard", true)
        set(v) = sp.edit().putBoolean("palmGuard", v).apply()

    /** A flick of the apparatus's or a pivot's red dot toward its storage this fast, dp a second, sends it home; 0 is off. */
    var flickHomeSpeed: Float
        get() = sp.getFloat("flickHomeSpeed", dev.voidfemme.hone.core.apparatus.ApparatusConfig.FLICK_HOME_SPEED)
        set(v) = sp.edit().putFloat("flickHomeSpeed", if (v <= 0f) 0f else v.coerceIn(300f, 6000f)).apply()

    /** How loud the apparatus and the pivots are, 0 (silent) to 100. */
    var soundVolume: Int
        get() = sp.getInt("soundVolume", 40)
        set(v) = sp.edit().putInt("soundVolume", v.coerceIn(0, 100)).apply()

    /** What can't be done is shown where it was asked for, not only said ([Refusals]). */
    var showsRefusals: Boolean
        get() = sp.getBoolean("showsRefusals", true)
        set(v) = sp.edit().putBoolean("showsRefusals", v).apply()

    /** The apparatus and the pivots vibrate too. */
    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) = sp.edit().putBoolean("haptics", v).apply()

    /** The resting cursor blinks. */
    var cursorBlink: Boolean
        get() = sp.getBoolean("cursorBlink", true)
        set(v) = sp.edit().putBoolean("cursorBlink", v).apply()

    /** The cursor is never shorter than this, dp. */
    var cursorMinDp: Float
        get() = sp.getFloat("cursorMinDp", 32f)
        set(v) = sp.edit().putFloat("cursorMinDp", v.coerceIn(0f, 64f)).apply()

    /** How far, dp, a leg on a wall (or its measuring line) is pulled in before it lets go. */
    var wallPullDp: Float
        get() = sp.getFloat("wallPullDp", dev.voidfemme.hone.core.apparatus.ApparatusConfig.ANCHOR_RELEASE_PULL)
        set(v) = sp.edit().putFloat("wallPullDp", v.coerceIn(4f, 60f)).apply()

    /** The gesture map as it was changed ([GestureMap][dev.voidfemme.hone.core.apparatus.GestureMap]). */
    var gestures: dev.voidfemme.hone.core.apparatus.GestureMap
        get() = dev.voidfemme.hone.core.apparatus.GestureMap.decode(sp.getString("gesture-map", "").orEmpty())
        set(v) { sp.edit().putString("gesture-map", v.encode()).apply() }
    /** The apparatus and the pivots settling on what is drawn and turning in steps: all on or all off. */
    var snapping: Boolean
        get() = sp.getBoolean("snapping", true)
        set(v) = sp.edit().putBoolean("snapping", v).apply()

    /** Experiment: a finger on a line of construction reads it, and it can be kept. */
    var readConstruction: Boolean
        get() = sp.getBoolean("readConstruction", false)
        set(v) = sp.edit().putBoolean("readConstruction", v).apply()
    /** The kept lines of construction are shown, and settled on. */
    var showConstruction: Boolean
        get() = sp.getBoolean("showConstruction", true)
        set(v) = sp.edit().putBoolean("showConstruction", v).apply()

    /** How far a construction chapter has got, as [Construction] keeps it. */
    fun chapter(id: String): String? = sp.getString("chapter.$id", null)
    /** The practice lessons' steps done, and how close the closest try came. */
    var lessonsDone: String?
        get() = sp.getString("lessons.done", null)
        set(v) = sp.edit().putString("lessons.done", v).apply()
    var lessonsBest: String?
        get() = sp.getString("lessons.best", null)
        set(v) = sp.edit().putString("lessons.best", v).apply()
    fun setChapter(id: String, v: String) = sp.edit().putString("chapter.$id", v).apply()

    /** How near, dp, the calipers' red tips settle on lines and guides; 0 is off. */
    var caliperSnapDp: Float
        get() = sp.getFloat("caliperSnapDp", dev.voidfemme.hone.core.apparatus.ApparatusConfig.CALIPER_SNAP)
        set(v) = sp.edit().putFloat("caliperSnapDp", v.coerceIn(0f, 24f)).apply()

    /** A touch wider than this many mm is a hand, never a finger (0: touch size not used). */
    var palmMm: Float
        get() = sp.getFloat("palmMm", 18f)
        set(v) = sp.edit().putFloat("palmMm", v).apply()

    /**
     * Extra time to wait before writing joins the document when its last letters look like
     * an i, j or t still waiting for a dot or a cross (ms; 0 turns it off).
     */
    var markWaitMs: Int
        get() = sp.getInt("markWaitMs", 700)
        set(v) = sp.edit().putInt("markWaitMs", v).apply()

    /**
     * How many words (pieces of writing, each ended by a short pause) stay on screen where
     * you wrote them before going into the document, so a dot or cross added a word or two
     * later still lands on its word (0: each goes in after its pause, as before).
     */
    var holdWords: Int
        get() = sp.getInt("holdWords", 3)
        set(v) = sp.edit().putInt("holdWords", v.coerceIn(0, 6)).apply()

    /** The pause after which everything held on screen goes in (ms). */
    var holdPauseMs: Int
        get() = sp.getInt("holdPauseMs", 5000)
        set(v) = sp.edit().putInt("holdPauseMs", v.coerceIn(1500, 30000)).apply()

    /** The colour new drawings are made in (ARGB); null: the theme's drawing ink. */
    var drawInk: Int?
        get() = if (sp.contains("drawInk")) sp.getInt("drawInk", 0) else null
        set(v) { sp.edit().apply { if (v == null) remove("drawInk") else putInt("drawInk", v) }.apply() }

    private var read: Triple<String, Int, Palettes>? = null
    /** Colours kept together, by name; they go into a backup with everything else here. */
    var palettes: Palettes
        get() {
            val s = sp.getString("palettes", "")!!; val now = sp.getInt("paletteNow", 0)
            // read out of its text once: it is asked for under a moving finger
            read?.let { (t, n, p) -> if (t == s && n == now) return p }
            return Palettes.parse(s, now).also { read = Triple(s, now, it) }
        }
        set(v) = sp.edit().putString("palettes", v.format()).putInt("paletteNow", v.now).apply()
}
