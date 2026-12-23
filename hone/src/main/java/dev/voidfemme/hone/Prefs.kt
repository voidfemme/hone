package dev.voidfemme.hone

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
    /** The settings file itself, for screens with settings of their own (export choices). */
    val sp = context.getSharedPreferences("hone", Context.MODE_PRIVATE)
    private val filesDir = context.filesDir

    /** Lives in theme.conf in the app's files folder, as plain text you can edit or share. */
    var theme: Theme
        get() = Theme.load(filesDir)
        set(v) = Theme.save(filesDir, v)

    val themeFile get() = Theme.file(filesDir)

    // ---- the flowing document view


    /** Letter size (x-height) in the document, dp. */
    /** How typed words are set: a typeface ("serif", "sans", "mono", "cursive"; plain sans unless you choose), or "hand" to write them in your letters. */
    var typeFont: String
        get() = sp.getString("typeFont", "sans") ?: "sans"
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

    var docXhDp: Float
        get() = sp.getFloat("docXhDp", 14f)
        set(v) = sp.edit().putFloat("docXhDp", v).apply()
    /** Text size of the settings files when opened as a page, sp (drawing the cursor's foot there sets it). */
    var confTextSp: Float
        get() = sp.getFloat("confTextSp", 14f)
        set(v) = sp.edit().putFloat("confTextSp", v).apply()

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

    /** Extra space between paragraphs, in x-heights. */
    var docParagraphGap: Float
        get() = sp.getFloat("docParagraphGap", 1.2f)
        set(v) = sp.edit().putFloat("docParagraphGap", v).apply()

    /** First-line indent, in x-heights. */
    var docIndent: Float
        get() = sp.getFloat("docIndent", 0f)
        set(v) = sp.edit().putFloat("docIndent", v).apply()

    /** The gesture tester's last model tag. */
    var gestureTag: String?
        get() = sp.getString("gestureTag", null)
        set(v) = sp.edit().putString("gestureTag", v).apply()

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

    /** The root document: what the app opens on, and the home button goes to. */
    var rootDoc: String?
        get() = sp.getString("rootDoc", null)
        set(v) = sp.edit().putString("rootDoc", v).apply()

    /** The Hone notes pages already made (see HoneNotes), how many times making them was tried, and whether the Index was dealt with. */
    /** The construction chapters' steps met. Kept apart from the lessons', which drop ids they don't know. */
    var chaptersDone: String
        get() = sp.getString("chaptersDone", "") ?: ""
        set(v) = sp.edit().putString("chaptersDone", v).apply()

    /** Tutorial pages whose finished band was put away with "close" (slugs, comma-separated). */
    var tutorialClosed: Set<String>
        get() = sp.getString("tutorialClosed", "").orEmpty().split(',').filter { it.isNotEmpty() }.toSet()
        set(v) = sp.edit().putString("tutorialClosed", v.joinToString(",")).apply()

    /** The apparatus tutorial: steps met (ids, comma-separated) and closest readings ("id=mm;..."). */
    var tutorialDone: String
        get() = sp.getString("tutorialDone", "") ?: ""
        set(v) = sp.edit().putString("tutorialDone", v).apply()
    var tutorialBest: String
        get() = sp.getString("tutorialBest", "") ?: ""
        set(v) = sp.edit().putString("tutorialBest", v).apply()
    var tutorialSkipped: String
        get() = sp.getString("tutorialSkipped", "") ?: ""
        set(v) = sp.edit().putString("tutorialSkipped", v).apply()

    var notesMade: Set<String>
        get() = sp.getStringSet("notesMade", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("notesMade", v.toSet()).apply()
    var notesTries: Int
        get() = sp.getInt("notesTries", 0)
        set(v) = sp.edit().putInt("notesTries", v).apply()
    var notesIndexDone: Boolean
        get() = sp.getBoolean("notesIndexDone", false)
        set(v) = sp.edit().putBoolean("notesIndexDone", v).apply()

    /** Documents pinned to the top of the document search. */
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

    /** A faint line and wash marking the margin where gestures (↑ ↓) go. */
    var showMargin: Boolean
        get() = sp.getBoolean("showMargin", true)
        set(v) = sp.edit().putBoolean("showMargin", v).apply()

    /** Grid mode: the squares shown on the page, like a grid notebook's (the grid is there either way). */
    var gridSquares: Boolean
        get() = sp.getBoolean("gridSquares", true)
        set(v) = sp.edit().putBoolean("gridSquares", v).apply()

    /** Faint lines on the page, like a notebook's, at each line of writing. */
    var ruled: Boolean
        get() = sp.getBoolean("ruled", false)
        set(v) = sp.edit().putBoolean("ruled", v).apply()

    /** Read words with ML Kit automatically after a pause in writing. */
    var autoRead: Boolean
        get() = sp.getBoolean("autoRead", true)
        set(v) = sp.edit().putBoolean("autoRead", v).apply()

    /** Re-clean the document after a pause in writing (otherwise only when you tap Clean). */
    var autoClean: Boolean
        get() = sp.getBoolean("autoClean", true)
        set(v) = sp.edit().putBoolean("autoClean", v).apply()

    var strokeWidthDp: Float
        get() = sp.getFloat("width", 3f)
        set(v) = sp.edit().putFloat("width", v).apply()

    /** The document's scrollbar: "right", "left" or "off". */
    var scrollbar: String
        get() = sp.getString("scrollbar", "right") ?: "right"
        set(v) = sp.edit().putString("scrollbar", v).apply()

    /** Where the S Pen's side button sends a stroke: true = doodle. */
    var buttonDoodles: Boolean
        get() = sp.getBoolean("buttonDoodles", false)
        set(v) = sp.edit().putBoolean("buttonDoodles", v).apply()

    /** Ignore fingers on the page while the pen is near the screen (a resting palm can't scroll, zoom or swipe). */
    var palmGuard: Boolean
        get() = sp.getBoolean("palmGuard", true)
        set(v) = sp.edit().putBoolean("palmGuard", v).apply()

    /** A touch wider than this many mm is a hand, never a finger (0: touch size not used). */
    /** How far, dp, a leg on a wall (or its measuring line) is pulled in before it lets go. */
    /** A flick of the red dot toward the tray this fast, dp a second, sends it home; 0 is off (voidfemme, 12/21). */
    var flickHomeSpeed: Float
        get() = sp.getFloat("flickHomeSpeed", dev.voidfemme.hone.core.apparatus.ApparatusConfig.FLICK_HOME_SPEED)
        set(v) = sp.edit().putFloat("flickHomeSpeed", if (v <= 0f) 0f else v.coerceIn(300f, 6000f)).apply()

    /** How loud the apparatus and the pivots are, 0 (silent) to 100. */
    var soundVolume: Int
        get() = sp.getInt("soundVolume", 40)
        set(v) = sp.edit().putInt("soundVolume", v.coerceIn(0, 100)).apply()

    /** The apparatus and the pivots vibrate too. */
    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) = sp.edit().putBoolean("haptics", v).apply()

    var cursorBlink: Boolean
        get() = sp.getBoolean("cursorBlink", true)
        set(v) = sp.edit().putBoolean("cursorBlink", v).apply()

    var cursorMinDp: Float
        get() = sp.getFloat("cursorMinDp", 32f)
        set(v) = sp.edit().putFloat("cursorMinDp", v.coerceIn(0f, 64f)).apply()

    var wallPullDp: Float
        get() = sp.getFloat("wallPullDp", dev.voidfemme.hone.core.apparatus.ApparatusConfig.ANCHOR_RELEASE_PULL)
        set(v) = sp.edit().putFloat("wallPullDp", v.coerceIn(4f, 60f)).apply()

    /** The tray's snap key (voidfemme, 12/22): settling on drawn lines, and turning in steps, all on or all off. */
    var snapping: Boolean
        get() = sp.getBoolean("snapping", true)
        set(v) = sp.edit().putBoolean("snapping", v).apply()

    /** How near, dp, the calipers' red tips settle on lines and guides; 0 is off (voidfemme, 12/22). */
    var caliperSnapDp: Float
        get() = sp.getFloat("caliperSnapDp", dev.voidfemme.hone.core.apparatus.ApparatusConfig.CALIPER_SNAP)
        set(v) = sp.edit().putFloat("caliperSnapDp", v.coerceIn(0f, 24f)).apply()

    var palmMm: Float
        get() = sp.getFloat("palmMm", 18f)
        set(v) = sp.edit().putFloat("palmMm", v).apply()

    /** How fingers move the page: "free", "two-fingers" or "locked" ([PageMoves]). */
    var pageMoves: String
        get() = sp.getString("pageMoves", "two-fingers") ?: "two-fingers"
        set(v) = sp.edit().putString("pageMoves", v).apply()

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
}
