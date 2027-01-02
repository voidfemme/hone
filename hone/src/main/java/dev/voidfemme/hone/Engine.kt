package dev.voidfemme.hone

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.voidfemme.hone.core.Aligner
import dev.voidfemme.hone.core.AnalysisCache
import dev.voidfemme.hone.core.CachedAnalysis
import dev.voidfemme.hone.core.Cleanup
import dev.voidfemme.hone.core.FlowBox
import dev.voidfemme.hone.core.shownReading
import dev.voidfemme.hone.core.Spelling
import dev.voidfemme.hone.core.Dashes
import dev.voidfemme.hone.core.Lists
import dev.voidfemme.hone.core.LeadIn
import dev.voidfemme.hone.core.PromptWords
import dev.voidfemme.hone.core.Gestures
import dev.voidfemme.hone.core.splitAt
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.TextLine
import dev.voidfemme.hone.core.WordText
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.CleanupSettings
import dev.voidfemme.hone.core.Flow
import dev.voidfemme.hone.core.FlowBlock
import dev.voidfemme.hone.core.Form
import dev.voidfemme.hone.core.GlyphSheet
import dev.voidfemme.hone.core.Layout
import dev.voidfemme.hone.core.LetterLibrary
import dev.voidfemme.hone.core.Vocabulary
import dev.voidfemme.hone.core.Reading
import dev.voidfemme.hone.core.ReadContext
import dev.voidfemme.hone.core.Letters
import dev.voidfemme.hone.core.LetterSample
import dev.voidfemme.hone.core.WordDictionary
import dev.voidfemme.hone.core.WordMatch
import dev.voidfemme.hone.core.Emoji
import dev.voidfemme.hone.core.WordRecognizer
import dev.voidfemme.hone.core.WordRecognizers
import dev.voidfemme.hone.core.Misreads
import dev.voidfemme.hone.core.LineMetrics
import dev.voidfemme.hone.core.Monospace
import dev.voidfemme.hone.core.PageLayout
import dev.voidfemme.hone.core.Reader
import dev.voidfemme.hone.core.Script
import dev.voidfemme.hone.core.Splitter
import dev.voidfemme.hone.core.StyleHistory
import dev.voidfemme.hone.core.StyleSample
import dev.voidfemme.hone.core.StyleTarget
import dev.voidfemme.hone.core.Synth
import dev.voidfemme.hone.core.Typing
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.Targets
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.WordAlignment
import dev.voidfemme.hone.core.WordFrame
import dev.voidfemme.hone.core.WordGroup
import dev.voidfemme.hone.core.WordInk
import dev.voidfemme.hone.core.WordLibrary
import dev.voidfemme.hone.core.WordSample
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import java.io.File
import java.util.concurrent.Executors

/**
 * All the slow work, on one background thread: analysis, cleanup, reading,
 * learning, repairs. The letter library and style history live only on that
 * thread, so nothing races over them. One instance per app process.
 */
class Engine private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val settings get() = appContext.getSharedPreferences("hone", Context.MODE_PRIVATE)

    val store = PageStore(context.filesDir,
        compress = { context.getSharedPreferences("hone", Context.MODE_PRIVATE).getBoolean("compressFiles", true) },
        thin = { context.getSharedPreferences("hone", Context.MODE_PRIVATE).getBoolean("thinCheckpoints", false) })
    /**
     * One worker, two kinds of job: ones you started (urgent) always go before automatic
     * ones (reading after a pause), whatever order they were asked for in.
     */
    private val seq = java.util.concurrent.atomic.AtomicLong()
    private class Job(val urgent: Boolean, val order: Long, val body: () -> Unit) : Runnable, Comparable<Job> {
        override fun run() = body()
        override fun compareTo(other: Job): Int =
            if (urgent != other.urgent) (if (urgent) -1 else 1) else order.compareTo(other.order)
    }
    private val worker = java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
        java.util.concurrent.PriorityBlockingQueue<Runnable>()) { r -> Thread(r, "hone-engine").apply { priority = Thread.NORM_PRIORITY - 1 } }

    /** How many urgent jobs are waiting; a long automatic read stops early to let them in. */
    private val urgentWaiting = java.util.concurrent.atomic.AtomicInteger()
    private val main = Handler(Looper.getMainLooper())
    private val reader = InkReader()

    // worker-thread only
    private var lib: LetterLibrary? = null
    private var hist: StyleHistory? = null
    private var wordLib: WordLibrary? = null
    private fun library() = lib ?: Perf.part("load.library") { store.loadLibrary() }.also { it.store = analysisCache; lib = it; if (it.chars.any { c -> WordLibrary.isSeveral(c) }) words() }
    private fun words() = wordLib ?: Perf.part("load.words") { store.loadWords() }.also { it.store = analysisCache; wordLib = it; settle() }

    /**
     * What older versions kept is put where it belongs: words that had punctuation round them under the
     * word alone, and letters named with more than one under words. What can't be stays set aside, or a letter.
     */
    private fun settle() {
        val l = library(); val w = words(); val f = dev.voidfemme.hone.core.Forms(l, w); var n = 0
        for (c in l.chars.filter { WordLibrary.isSeveral(it) }) n += f.toWords(l.samples(c), c)
        val done = Perf.part("settle.words") { store.oddWords().filter { line -> line.substringBefore('\t').none { it.isDigit() } && WordLibrary.sampleOf(line)?.let { s -> runCatching { f.keepBare(s) }.getOrDefault(false) } == true } }
        if (done.isNotEmpty()) store.notAside(done)
        if (n + done.size > 0) libraryChanged()
    }

    /**
     * Worked-out letter forms, word averages, alignments and whole-word centres, kept between
     * runs (see [AnalysisCache]): in the app's cache folder, so Android may clear it when
     * storage is short, which only means working them out again. Sizes from the settings.
     */
    val analysisCache: AnalysisCache = AnalysisCache(File(context.cacheDir, "analysis")).also { applyCacheSettings(it) }

    private fun applyCacheSettings(c: AnalysisCache) {
        val sp = settings
        c.enabled = sp.getBoolean(Prefs.ANALYSIS_CACHE, true)
        c.ramBytes = sp.getInt(Prefs.ANALYSIS_CACHE_RAM_MB, Prefs.ANALYSIS_CACHE_RAM_DEFAULT).toLong() shl 20
        c.diskBytes = sp.getInt(Prefs.ANALYSIS_CACHE_DISK_MB, Prefs.ANALYSIS_CACHE_DISK_DEFAULT).toLong() shl 20
    }

    /** After the cache's settings change. */
    fun cacheSettingsChanged() = applyCacheSettings(analysisCache)

    // worker-thread only: your word samples ready for whole-word matching, made again when they change
    // (it keeps up with the library itself, word by word)
    private var wordIndex: WordRecognizer? = null
    private var wordIndexOf: WordLibrary? = null
    private fun wordIndex(): WordRecognizer {
        val w = words()
        val name = wordRecognizerName
        wordIndex?.let { if (wordIndexOf === w && it.name == name) return it }
        return WordRecognizers.create(name, w).also { wordIndex = it; wordIndexOf = w }
    }

    // worker-thread only: the emoji you've defined, ready to be recognized
    private var emojiIndex: dev.voidfemme.hone.core.Emoji.Index? = null
    private var emojiIndexOf: WordLibrary? = null
    private fun emojiIndex(): dev.voidfemme.hone.core.Emoji.Index {
        val w = words()
        emojiIndex?.let { if (emojiIndexOf === w) return it }
        return dev.voidfemme.hone.core.Emoji.Index(w).also { emojiIndex = it; emojiIndexOf = w }
    }

    /** Which whole-word recognizer reads your words (the `word-recognizer` setting); see [WordRecognizers.names]. */
    var wordRecognizerName: String
        get() = settings.getString("wordRecognizer", WordRecognizers.DEFAULT)?.takeIf { it in WordRecognizers.names } ?: WordRecognizers.DEFAULT
        set(v) = settings.edit().putString("wordRecognizer", v).apply()
    private fun history() = hist ?: Perf.part("load.history") { store.loadHistory() }.also { hist = it }

    // worker-thread only: the last page analysed, so cleanup, reading and the rest don't
    // each work out the same layout again
    private var layoutKey = 0L
    private var layoutVal: PageLayout? = null

    private fun layoutOf(strokes: List<InkStroke>): PageLayout {
        val h = fingerprint(strokes)
        layoutVal?.let { if (h == layoutKey) return it }
        return Layout.analyze(strokes).also { layoutKey = h; layoutVal = it }
    }

    /** What an alignment depends on: the text, the line it sits on, and the library as it is now. */
    private data class AlignSig(val text: String, val metrics: LineMetrics, val library: Int, val version: Int)
    /** [forms]: of the letters it was lined up with ([CachedAnalysis.formsKey]), once it was asked for. */
    private class Aligned(val sig: AlignSig, val of: Pair<WordInk, WordAlignment>, val forms: String?)
    private val alignments = HashMap<String, Aligned>()

    /** How many words a cleanup may align again just because the library has grown (see [alignCached]). */
    private var staleBudget = 0

    /**
     * A word's alignment, reused until its text or its line changes. The library grows with
     * every word read, and treating that as a change aligned every word in the document again
     * on the next cleanup (a minute, on a long one); now a few of those are brought up to date
     * each cleanup instead.
     */
    private fun alignCached(w: WordGroup, metrics: LineMetrics, text: String): Pair<WordInk, WordAlignment> {
        val lib = library()
        val sig = AlignSig(text, metrics, System.identityHashCode(lib), lib.version)
        // kept between runs, filed under everything aligning reads (the ink, the line, the text,
        // and the forms of just these letters), so a kept one is what aligning again would give
        val cache = analysisCache
        val key by lazy { if (cache.enabled) CachedAnalysis.alignKey(w, metrics, text, lib) else null }
        val forms = CachedAnalysis.formsKey(text, lib)
        alignments[w.key]?.let { a ->
            val s = a.sig; val r = a.of
            if (s == sig) return r
            if (s.copy(version = sig.version) == sig) {
                if (a.forms == forms) return keepAlignment(w, sig, r, forms)
                // the library grew, but maybe not in these letters: then the kept one is current
                val k = key
                if (k != null && cache.has(k)) {
                    val ink = WordInk.forText(w, metrics, text)
                    return keepAlignment(w, sig, ink to cache.get(k, CachedAnalysis.AlignmentCodec) { Aligner.align(ink, text, lib) }, forms)
                }
                if (staleBudget <= 0) return r; staleBudget--
            }
        }
        val ink = WordInk.forText(w, metrics, text)
        val k = key
        val r = ink to (if (k != null) cache.get(k, CachedAnalysis.AlignmentCodec) { Aligner.align(ink, text, lib) } else Aligner.align(ink, text, lib))
        return keepAlignment(w, sig, r, forms)
    }

    private fun keepAlignment(w: WordGroup, sig: AlignSig, r: Pair<WordInk, WordAlignment>, forms: String?): Pair<WordInk, WordAlignment> {
        if (alignments.size > 4000) alignments.clear()
        alignments[w.key] = Aligned(sig, r, forms)
        return r
    }

    /** UI thread: called with what shows a finished job, to do it when it suits. Null: at once. */
    var whenReady: ((() -> Unit) -> Unit)? = null

    /**
     * Runs [work] on the worker and hands the result to [done] on the UI thread. [name]
     * is what the timing log calls it; the log also records what you did that set it off.
     */
    fun <T> run(work: () -> T, urgent: Boolean = false, name: String = "job", done: (Result<T>) -> Unit) {
        if (urgent) urgentWaiting.incrementAndGet()
        val job = Perf.job(name)
        worker.execute(Job(urgent, seq.incrementAndGet()) {
            if (urgent) urgentWaiting.decrementAndGet()
            val span = Perf.startJob(job)
            span?.put("urgent", if (urgent) 1 else null)
            val r = runCatching(work)
            r.exceptionOrNull()?.let { Log.e("HandEngine", "background job failed", it); span?.put("error", it.javaClass.simpleName) }
            Perf.workDone(span)
            main.post { val show = { Perf.applyResult(span) { done(r) } }; whenReady?.invoke(show) ?: show() }
        })
    }

    // ---------------- saving, a moment later ----------------
    // Learning changes the libraries often; writing them out every time made saving a
    // word slow. Changes are written once things go quiet, and always on flush().

    private var libraryDirty = false
    private var vocabDirty = false
    private val saveSoon = Runnable { run({ saveNow() }, name = "engine.save") {} }

    /** Worker side: the letter or word library changed; write it out shortly. */
    private fun libraryChanged() {
        libraryDirty = true
        saveLater()
    }

    /** Worker side: the vocabulary changed; write it out shortly. */
    private fun vocabChanged() {
        vocabDirty = true
        saveLater()
    }

    /**
     * The libraries are written 15 s after the last change (and whenever you leave the app):
     * every confirmed word changes them, and writing them every few seconds while you worked
     * through a page was most of the engine's saving.
     */
    private fun saveLater() {
        main.removeCallbacks(saveSoon)
        main.postDelayed(saveSoon, 15_000)
    }

    private fun saveNow() {
        var wrong: Throwable? = null
        // one that can't be written doesn't keep the others from it, and is still to be written: tried again in a while
        fun write(what: () -> Unit): Boolean = try { what(); false } catch (e: Exception) { wrong = wrong ?: e; true }
        if (libraryDirty) libraryDirty = write {
            lib?.let { Perf.part("save.library") { store.saveLibrary(it) } }
            wordLib?.let { Perf.part("save.words") { store.saveWords(it) } }
        }
        if (vocabDirty) vocabDirty = write { vocab?.let { Perf.part("save.vocab") { store.saveVocabulary(it) } } }
        if (misreadsDirty) misreadsDirty = write { misreadsVal?.let { Perf.part("save.misreads") { store.saveMisreads(it) } } }
        wrong?.let { saveLater(); throw it }
    }

    // worker-thread only: your vocabulary, for context-aware reading
    private var vocab: Vocabulary? = null
    private fun vocabulary(): Vocabulary = vocab ?: Perf.part("load.vocab") { store.loadVocabulary() ?: seedVocabulary() }.also { vocab = it }

    /** The first time: every word already in your documents (confirmed ones count most). */
    private fun seedVocabulary(): Vocabulary {
        val v = Vocabulary()
        for (id in store.docIds()) {
            val d = runCatching { store.loadDoc(id) }.getOrNull() ?: continue
            var prev: String? = null
            for (w in d.words) {
                val wt = w.text
                val t = wt?.text
                if (wt != null && t != null) v.add(t, prev, if (wt.confirmed) 3.0 else 0.5)
                prev = t
            }
        }
        vocabChanged()
        return v
    }

    // worker-thread only: how the recognizer misreads your hand, from your corrections
    private var misreadsVal: Misreads? = null
    private var misreadsDirty = false
    private fun misreads(): Misreads = misreadsVal ?: Perf.part("load.misreads") { store.loadMisreads() ?: seedMisreads() }.also { misreadsVal = it }

    /** The first time: every word you've corrected already, from what it showed before. */
    private fun seedMisreads(): Misreads {
        val m = Misreads()
        for (id in store.docIds()) {
            val d = runCatching { store.loadDoc(id) }.getOrNull() ?: continue
            for (w in d.words) {
                val t = w.text ?: continue
                val text = t.text ?: continue
                if (!t.confirmed) continue
                Misreads.learnFrom(w.firstRead, t.alts, text)?.let { (r, mt) -> m.add(r, mt) }
            }
        }
        misreadsDirty = true
        saveLater()
        return m
    }

    /**
     * Worker side. What another Hone learned, from its files unpacked in [from], added to what is
     * here ([BringIn.learned]). What is in memory is written out first and read again after.
     */
    fun bringIn(from: File, ids: Map<String, String>): Pair<Int, Int> {
        saveNow()
        return BringIn.learned(from, appContext.filesDir, ids, store.compress()).also {
            lib = null; wordLib = null; hist = null; vocab = null; misreadsVal = null; dict = null; returnsLoaded = false; wordIndex = null; wordIndexOf = null
            loadReturns()
        }
    }

    /** Worker side. Everything learned is in its files when this returns. */
    fun writeOut() = saveNow()

    /** Writes any pending changes now (when you leave the app). */
    fun flush() {
        main.removeCallbacks(saveSoon)
        run({ saveNow() }, urgent = true, name = "engine.save") {}
    }

    // ---------------- recognition models ----------------

    @Volatile var modelStatus: Map<String, String> = emptyMap()
        private set

    /** Worker side. Checks (and with [download], fetches) the models; blocks until done. */
    fun prepareModelsNow(download: Boolean): Map<String, String> = reader.prepare(download).also { modelStatus = it }

    /** Checks (and with [download], fetches) the English and Russian models. */
    fun prepareModels(download: Boolean, done: (Map<String, String>) -> Unit) =
        run({ reader.prepare(download).also { modelStatus = it } }, name = "engine.models") { done(it.getOrDefault(mapOf("error" to (it.exceptionOrNull()?.message ?: "?")))) }

    // ---------------- cleanup ----------------

    class CleanResult(
        /** Every word's and drawing's strokes, cleaned. */
        val strokes: List<InkStroke>,
        val layout: PageLayout,
        val pageTarget: StyleTarget?,
        val target: StyleTarget?,
        val alignments: Map<String, Pair<WordInk, WordAlignment>>,
        val historyPages: Int,
        /** Each word's baseline and size in the cleaned strokes, and as written. */
        val frames: Map<String, WordFrame> = emptyMap(),
        val rawFrames: Map<String, WordFrame> = emptyMap(),
        /** Paragraphs and drawings in reading order, and free blocks. */
        val blocks: List<FlowBlock> = emptyList(),
        val boxes: List<FlowBox> = emptyList(),
        /** How far cleanup moved the ink on average, in x-heights. */
        val moved: Double = 0.0,
        /** Words something went wrong with: left as they were written, rather than the page with them. */
        val leftAlone: Set<Long> = emptySet(),
    )

    // worker-thread only: each word as last cleaned, and what it was cleaned toward
    private class CleanedWord(val word: DocWord, val cautious: Boolean, val strokes: List<InkStroke>, val frame: WordFrame?)
    private val cleanedWords = HashMap<Long, CleanedWord>()
    /** Each word as last put in its cells, and everything that depends on: most of a page is the same from one cleanup to the next. */
    private class Celled(val from: List<InkStroke>, val letters: WordAlignment, val how: List<Any?>, val to: Map<Long, InkStroke>)
    private val celled = HashMap<Long, Celled>()
    private var cleanSettings: CleanupSettings? = null
    private var cleanTarget: StyleTarget? = null

    /** Targets this close clean words indistinguishably, so earlier cleanups can be kept. */
    private fun closeTo(a: StyleTarget, b: StyleTarget?): Boolean = b != null &&
        kotlin.math.abs(a.xHeight - b.xHeight) <= 0.02 * b.xHeight &&
        kotlin.math.abs(a.slant - b.slant) <= Math.toRadians(0.75) &&
        kotlin.math.abs(a.wordGap - b.wordGap) <= 0.05 &&
        kotlin.math.abs(a.pressure - b.pressure) <= 0.03

    /** Worker side. Cleans every word of [doc] toward your average, each on its own measured line. */
    fun clean(doc: Doc, tuning: Tuning, wantAlignments: Boolean, /** How wide the page's squares are, in letter heights, in grid mode. */ grid: Double? = null): CleanResult {
        val layout = Perf.part("layout") { doc.layout() }
        val visible = layout.lines.flatMap { l -> l.words.flatMap { it.strokes } } + layout.doodles
        // typeface words aren't your writing: they don't count toward your average, and are never cleaned
        val fontKeys = doc.words.filter { dev.voidfemme.hone.core.TypedText.isTypeface(it.main) }.mapTo(HashSet()) { it.group.key }
        val pageTarget = Perf.part("target") {
            Cleanup.target(if (fontKeys.isEmpty()) layout else PageLayout(layout.lines.mapNotNull { l ->
                l.words.filter { it.key !in fontKeys }.takeIf { it.isNotEmpty() }?.let { TextLine(it, l.metrics) }
            }, emptyList(), emptyList()))
        }
        val resolved = Targets.resolve(pageTarget, history(), tuning.target, System.currentTimeMillis())
        // words not read, or read without a clear fit: tidied gently, never reshaped by a guess
        val cautious = doc.words.filter { it.text?.let { t -> t.handsOff || (t.unsure && !t.confirmed) } == true }.mapTo(HashSet()) { it.group.key }

        val left = HashSet<Long>()
        fun <T> orLeave(w: DocWord, step: String, work: () -> T): T? = try { work() } catch (e: Exception) { Log.e("HONE_CLEANUP", "word ${w.id} left as written, at $step", e); left.add(w.id); null }

        // Each word is cleaned on its own (given the target), so words cleaned before are
        // kept and only new or changed ones are cleaned. All of them are cleaned again only
        // when the settings change or the target moves noticeably (early on, as your
        // style is still being measured).
        if (resolved == null || tuning.cleanup != cleanSettings || !closeTo(resolved, cleanTarget)) {
            cleanedWords.clear()
            cleanSettings = tuning.cleanup
            cleanTarget = resolved
        }
        val target = cleanTarget
        val todo = doc.words.filter { w ->
            if (w.group.key in fontKeys) return@filter false
            val c = cleanedWords[w.id]
            c == null || c.word !== w || c.cautious != (w.group.key in cautious)
        }
        if (todo.isNotEmpty()) {
            val subFrames = HashMap<String, WordFrame>()
            val out = Perf.part("cleanup") {
                tidied(todo, tuning.cleanup, target, cautious, subFrames) { w, e -> Log.e("HONE_CLEANUP", "word ${w.id} left as written, at cleanup", e); left.add(w.id) }
            }.associateBy { it.id }
            for (w in todo) cleanedWords[w.id] = CleanedWord(w, w.group.key in cautious,
                w.group.strokes.map { st -> val c = out[st.id]; if (c == null || c === st) st else c.withPoints(dev.voidfemme.hone.core.PackedPoints.of(c.points)) }, subFrames[w.group.key])
        }
        if (cleanedWords.size > doc.words.size + 200) { val live = doc.words.mapTo(HashSet()) { it.id }; cleanedWords.keys.retainAll(live) }
        val frames = HashMap<String, WordFrame>()
        val byId = HashMap<Long, InkStroke>()
        for (w in doc.words) cleanedWords[w.id]?.let { c -> for (st in c.strokes) byId[st.id] = st; c.frame?.let { frames[w.group.key] = it } }
        var cleaned = visible.map { byId[it.id] ?: it }
        Perf.current()?.put("words", doc.words.size)?.put("cleaned", todo.size)?.put("strokes", visible.size)?.put("points", visible.sumOf { it.points.size })

        val aligns = HashMap<String, Pair<WordInk, WordAlignment>>()
        staleBudget = 12
        // numbers digit by digit, once the writing round them is tidied
        val set = Perf.part("digits") { digits(doc.words, fontKeys, cautious, byId, frames, tuning.cleanup, target, grid, held = true) { w, e -> Log.e("HONE_CLEANUP", "number ${w.id} left as written", e); left.add(w.id) } }
        if (set.isNotEmpty()) cleaned = cleaned.map { set[it.id] ?: it }
        if (wantAlignments || tuning.cleanup.monospace > 0) {
            for (w in doc.words) {
                // letter boundaries on a long page took minutes, with every other screen waiting behind:
                // when something else is asked for, stop here (what's done is kept for next time)
                if (tuning.cleanup.monospace == 0.0 && urgentWaiting.get() > 0) break
                val text = w.text?.text ?: continue
                if (w.group.key in fontKeys) continue
                Perf.part("align") { orLeave(w, "align") { alignCached(w.group, w.metrics, text) } }?.let { aligns[w.group.key] = it }
            }
            // how the analysis cache is doing, for the timing log
            analysisCache.let { c -> Perf.current()?.put("cache_ram_kb", c.ramUsedBytes / 1024)?.put("cache_hits", c.ramHits + c.diskHits)?.put("cache_misses", c.misses) }
        }
        if (tuning.cleanup.monospace > 0) {
            val byId = cleaned.associateBy { it.id }
            val moved = HashMap<Long, InkStroke>()
            for (w in doc.words) {
                // a number has its squares already
                if (w.group.key in fontKeys || frames[w.group.key]?.from != null) continue
                // letters guessed at are left where they are, and one letter height for the whole page keeps the cells equal
                val (ink, letters) = aligns[w.group.key]?.takeIf { w.group.key !in cautious } ?: continue
                val from = w.group.strokes.map { byId[it.id] ?: it }
                val how = listOf(tuning.cleanup.cellWidth, tuning.cleanup.monospace, w.metrics, target?.xHeight)
                val had = celled[w.id]?.takeIf { c -> c.letters === letters && c.how == how && c.from.size == from.size && from.indices.all { c.from[it] === from[it] } }
                val to = had?.to ?: Perf.part("cells") { orLeave(w, "cells") { Monospace.applyLine(listOf(Monospace.LineWord(w.group, letters, ink.strokes)), byId, tuning.cleanup.cellWidth, tuning.cleanup.monospace, w.metrics, target?.xHeight) } } ?: continue
                if (had == null) celled[w.id] = Celled(from, letters, how, to)
                moved.putAll(to)
            }
            if (celled.size > doc.words.size + 200) { val live = doc.words.mapTo(HashSet()) { it.id }; celled.keys.retainAll(live) }
            cleaned = cleaned.map { moved[it.id] ?: it }
            Perf.current()?.put("monospace", 1)
        }
        var dist = 0.0
        var n = 0
        for (i in visible.indices) for (j in 0 until minOf(visible[i].points.size, cleaned[i].points.size)) {
            val p = visible[i].points[j]; val q = cleaned[i].points[j]
            dist += kotlin.math.hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble()); n++
        }
        val moved = if (n == 0 || target == null) 0.0 else dist / n / target.xHeight
        return CleanResult(cleaned, layout, pageTarget, target, aligns, history().samples.size, frames, doc.rawFrames(), doc.toFlow(), doc.toBoxes(), moved, left)
    }

    /** The strokes of [words], each word cleaned by itself. Where one goes wrong, [wrong] is told and that one stays as written. */
    private fun tidied(words: List<DocWord>, how: CleanupSettings, target: StyleTarget?, cautious: Set<String>, frames: MutableMap<String, WordFrame>, wrong: (DocWord, Exception) -> Unit): List<InkStroke> {
        fun these(ws: List<DocWord>) = Cleanup.apply(ws.flatMap { it.group.strokes }, how, PageLayout(ws.map { TextLine(listOf(it.group), it.metrics) }, emptyList(), emptyList()), target, cautious, frames)
        return try { these(words) } catch (e: Exception) {
            frames.clear()
            words.flatMap { w -> try { these(listOf(w)) } catch (e: Exception) { wrong(w, e); w.group.strokes } }
        }
    }

    /** Worker side. [words] of other pages tidied toward what this page is tidied toward: their strokes by id, and frames by key. */
    fun tidy(words: List<DocWord>, tuning: Tuning): Pair<Map<Long, InkStroke>, Map<String, WordFrame>> {
        val target = cleanTarget ?: Targets.resolve(null, history(), tuning.target, System.currentTimeMillis()) ?: return emptyMap<Long, InkStroke>() to emptyMap()
        val yours = words.filter { !dev.voidfemme.hone.core.TypedText.isTypeface(it.main) }
        if (yours.isEmpty()) return emptyMap<Long, InkStroke>() to emptyMap()
        val cautious = yours.filter { it.text?.let { t -> t.handsOff || (t.unsure && !t.confirmed) } == true }.mapTo(HashSet()) { it.group.key }
        val frames = HashMap<String, WordFrame>()
        val out = tidied(yours, tuning.cleanup, target, cautious, frames) { w, e -> Log.e("HONE_CLEANUP", "word ${w.id} left as written", e) }
        val byId = out.associateBy { it.id }
        return byId + digits(yours, emptySet(), cautious, byId, frames, tuning.cleanup, target, null, held = false) to frames
    }

    /** A number as its digits were last set, and what that was worked out from. */
    private class SetNumber(val of: List<InkStroke?>, val found: Any?, val base: Double, val tall: Double, val cell: Double?, val settings: CleanupSettings, val result: dev.voidfemme.hone.core.Digits.Number.Set?)
    private val setNumbers = HashMap<Long, SetNumber>()
    /** How tall digits are on the page; kept until it is clearly otherwise, so that one more digit doesn't move them all. */
    private var digitHeight = 0.0

    /**
     * Worker side. The digits of the numbers among [words], matched to each other (see
     * [dev.voidfemme.hone.core.Digits]): their strokes by id. [now] are the strokes tidied so far; [frames] learns
     * where each number stands on the [grid]. [held]: these are the page's own words, kept for next time.
     */
    private fun digits(words: List<DocWord>, fontKeys: Set<String>, cautious: Set<String>, now: Map<Long, InkStroke>, frames: MutableMap<String, WordFrame>, settings: CleanupSettings, target: StyleTarget?, grid: Double?, held: Boolean,
                       /** Told of a word it goes wrong on, which stays as it is. */ wrong: (DocWord, Exception) -> Unit = { w, e -> Log.e("HONE_CLEANUP", "number ${w.id} left alone", e) }): Map<Long, InkStroke> {
        val rules = dev.voidfemme.hone.core.Digits
        val even = rules.eager(settings.size)
        if (words.isEmpty() || even == 0.0 && grid == null) return emptyMap()
        // a page of nothing but numbers has no average of its own: then the size it is shown by ([HonePage.sourceXHeight])
        val letter = target?.xHeight ?: words.map { it.metrics.xHeight }.sorted().let { it[it.size / 2] }
        val found = HashMap<Long, Any?>()
        fun plain(w: DocWord) = w.group.key !in fontKeys && w.group.key !in cautious
        val numbers = words.map { w ->
            val text = w.text?.text?.trim() ?: return@map null
            if (!plain(w) || !(rules.hasDigit(text) || dev.voidfemme.hone.core.Numbers.isSumPart(text))) null
            else try { dev.voidfemme.hone.core.Digits.Number.of(w.group, text) { alignCached(w.group, w.metrics, text).also { found[w.id] = it.second } } } catch (e: Exception) { wrong(w, e); null }
        }
        val heights = numbers.flatMap { it?.heights.orEmpty() }
        if (heights.isEmpty()) return emptyMap()
        var usual = dev.voidfemme.hone.core.median(heights)
        if (held) { if (kotlin.math.abs(usual - digitHeight) <= 0.03 * digitHeight) usual = digitHeight else digitHeight = usual }
        val tall = rules.tall(numbers, usual, settings.size)
        val out = HashMap<Long, InkStroke>()
        for ((i, w) in words.withIndex()) {
            val n = numbers[i] ?: continue; val t = tall[i] ?: continue; val f = frames[w.group.key] ?: WordFrame(w.metrics.baseline.y(w.group.box.centerX), w.metrics.xHeight)
            val cell = grid?.takeIf { dev.voidfemme.hone.core.Numbers.isSumPart(w.text?.text) }?.let { it * letter / w.size }
            val of = w.group.strokes.map { now[it.id] }
            val had = setNumbers[w.id]?.takeIf { held && it.found === found[w.id] && it.base == f.baseline && it.tall == t && it.cell == cell && it.settings == settings && it.of.size == of.size && it.of.indices.all { k -> it.of[k] === of[k] } }
            val set = had ?: try { SetNumber(of, found[w.id], f.baseline, t, cell, settings, n.set(now, f.baseline, t, even, rules.eager(settings.baseline), cell)) } catch (e: Exception) { wrong(w, e); continue }
            if (held) setNumbers[w.id] = set
            val r = set.result ?: continue
            for (st in r.strokes) out[st.id] = st
            if (r.from != null) frames[w.group.key] = f.copy(from = r.from, to = r.to)
        }
        if (held && setNumbers.size > words.size + 200) { val live = words.mapTo(HashSet()) { it.id }; setNumbers.keys.retainAll(live) }
        return out
    }

    // ---------------- reading and learning ----------------

    class ReadResult(
        /** What each word (by id) says. */
        val texts: Map<Long, WordText>,
        val learned: Int, val read: Int, val handsOff: Int,
        /** Words (by id) that turned out to be several touching ones, already cut apart. */
        val splits: Map<Long, List<DocWord>> = emptyMap(),
        /** Stopped early to let something you asked for go first; the rest is read next time. */
        val partial: Boolean = false,
        /** Read, but without a clear fit (shown with a "?"). */
        val unsure: Int = 0,
        /** Words reading went wrong on: still unread, and the rest of the page is read. */
        val failed: Int = 0,
    )

    /**
     * Worker side. Reads every word of [doc] that has no text yet, English and Russian side
     * by side, lets alignment pick the reading your ink supports, and learns GOOD letters.
     */
    /**
     * [reread]: also read once more the words still marked "?" (not read, or read without a
     * clear fit) that you haven't confirmed, as when reading is asked for; reading after a pause
     * only reads new words.
     */
    fun read(doc: Doc, area: Pair<Float, Float>?, learn: Boolean, yieldToUser: Boolean = false, reread: Boolean = false): ReadResult {
        val useMlKit = mlKit   // one answer for the whole read
        if (useMlKit && reader.readyLanguages.isEmpty()) modelStatus = reader.prepare(download = true)
        if (useMlKit && reader.readyLanguages.isEmpty()) return ReadResult(emptyMap(), 0, 0, 0)
        val out = HashMap<Long, WordText>()
        val splits = HashMap<Long, List<DocWord>>()
        val pre = HashMap<String, String>()   // text so far, per language
        var lastScript: Script? = null
        // once a document has enough words, its main script is preferred over the last word's
        // (so short English words like "to" stop reading as Russian)
        val scripts = doc.words.mapNotNull { it.text?.text?.let { t -> Script.of(t) } }.filter { it != Script.OTHER }
        val mainScript = scripts.groupingBy { it }.eachCount().maxByOrNull { it.value }
            ?.takeIf { scripts.size >= 6 && it.value >= 0.75 * scripts.size }?.key
        var read = 0
        var handsOff = 0
        var unsure = 0
        var partial = false
        // learned samples are added once the whole read is done, so averages rebuild once
        val newLetters = ArrayList<LetterSample>()
        val newWords = ArrayList<WordSample>()

        // context: the words around each one (as read so far), where its paragraph starts and ends
        val order = doc.words
        val textOf = HashMap<Long, String?>()
        for (w in order) textOf[w.id] = w.text?.text
        val starts = HashSet<Long>()
        val afterAuto = HashSet<Long>()
        val ends = HashSet<Long>()
        for (p in doc.paragraphs) {
            val ws = p.items.filterIsInstance<DocWord>()
            ws.firstOrNull()?.let { starts.add(it.id) }
            // after the bullet or number the app wrote for you: a dash you write is that line's own bullet
            if (ws.size >= 2 && Lists.placedByApp(ws[0])) afterAuto.add(ws[1].id)
            ws.lastOrNull()?.let { ends.add(it.id) }
        }
        val vocab = vocabulary()
        fun contextAt(i: Int) = ReadContext(
            prev = order.getOrNull(i - 1)?.let { textOf[it.id] }, next = order.getOrNull(i + 1)?.let { textOf[it.id] },
            paragraphStart = order[i].id in starts, paragraphEnd = order[i].id in ends, vocabulary = vocab,
        )
        /** The numbered list item the last paragraph started with, if it did: its number says the next one's. */
        var listMarker: Lists.Marker? = null
        val numbered = HashSet<Long>()
        /** The bullet the last paragraph started with, if it did: a dash starting the next one is the same. */
        var bulletMarker: String? = null
        /** Words whose readings differ only in punctuation or capitals: looked at again once their neighbours are read. */
        class Again(val i: Int, val scored: List<Reader.Scored>, val guessed: Set<String>)
        // debug builds: what each word was offered and scored, logged once its final reading is known
        val trail = HashMap<Long, Pair<List<Reading>, List<Reader.Scored>>>()
        val again = ArrayList<Again>()
        fun core(t: String) = t.filter { it.isLetterOrDigit() }.lowercase()

        // a word it goes wrong on is skipped, not the page with it. All of them going wrong is another matter: that is said
        var failed = 0
        var wrong: Exception? = null
        fun orSkip(w: DocWord, work: () -> WordText?): WordText? = try { work() } catch (e: Exception) { Log.e("HONE_READ", "word ${w.id} left unread", e); failed++; wrong = wrong ?: e; null }

        for ((i, w) in order.withIndex()) {
            val known = w.text?.takeUnless { reread && it.needsLook }
            if (known == null && yieldToUser && urgentWaiting.get() > 0) { partial = true; break }
            val read0 = known ?: orSkip(w) word@{
                read++
                val g = w.group
                // a drawing you defined as an emoji is that emoji; letters are never weighed against it
                Perf.part("emoji") { emojiIndex().read(g.strokes) }?.let { (t, d) -> return@word WordText(t, null, d, alts = w.text?.alts.orEmpty()) }
                // also read without the lead-in your cursive starts words with ("ammon" was "common")
                val trimmed = LeadIn.trim(g.strokes, w.metrics.xHeight)
                val readings = if (useMlKit) reader.read(g.strokes, pre, area, trimmed) else emptyList()
                val ink = WordInk.from(g, w.metrics)
                val lib = library()
                val symbolInk = { WordInk.withSymbols(g, w.metrics) }
                // the likely readings only: aligning every guess in both languages was most of the reading time
                val short0 = Reader.shortlist(readings, mainScript ?: lastScript)
                // what you corrected these readings to before ("d" was your "I"), and your own
                // words this ink looks most like as a whole (your "the", "to", "and")
                val words = wordIndex()
                val near = Perf.part("wordmatch") { words.nearest(ink) }.filterNot { (t, _) -> Emoji.isEmoji(t) }.map { (t, _) -> Reading(t, languageOf(t) ?: "en-US", 1) }
                val short = (short0 + misreads().readings(short0) + near).distinctBy { it.text }
                // words of yours it may have meant, when it read none it knows ("ammon" for "common")
                val guesses = Perf.part("spelling") { Spelling.guesses(short, vocab, dictionary = if (spellGuess) dictionary() else null) }
                val guessed = guesses.mapTo(HashSet()) { it.text }
                Perf.current()?.let { it.put("guesses", ((it.fields["guesses"] as? Int) ?: 0) + guesses.size) }
                val scored = Perf.part("choose") {
                    Reader.score(ink, short + guesses, lib, preferScript = mainScript ?: lastScript,
                        preferFactor = if (mainScript != null) 0.7 else 0.85, symbolInk = symbolInk, words = words)
                }
                trail[w.id] = readings to scored
                val choice = Spelling.pick(scored, guessed, contextAt(i))
                if (choice != null && choice.reading.text in guessed) Perf.current()?.let { it.put("guessed", ((it.fields["guessed"] as? Int) ?: 0) + 1) }
                if (choice != null && scored.map { it.reading.text.trim() }.distinct().count { core(it) == core(choice.reading.text) } >= 2) {
                    again.add(Again(i, scored, guessed))
                }
                Perf.current()?.let { it.put("readings", ((it.fields["readings"] as? Int) ?: 0) + readings.size) }
                // nothing fits clearly as one word: maybe it's two that touch ("to check"), when
                // the recognizer thought so too (a spaced reading among its first guesses)
                val spaced = readings.filter { it.text.trim().contains(' ') }.sortedBy { it.rank }
                val trySplit = w.repaired == null && (choice == null || (!choice.sure && spaced.any { it.rank == 0 }))
                val split = if (!trySplit) null else spaced.take(3)
                    .firstNotNullOfOrNull { r ->
                        val texts = r.text.trim().split(Regex("\\s+"))
                        if (texts.size in 2..4) Perf.part("split") { Splitter.breaks(g, w.metrics, texts, library()) } else null
                    }
                if (split != null) {
                    splits[w.id] = w.splitAt(split)
                    null
                } else if (choice == null) {
                    handsOff++
                    // without ML Kit, reading again must not blank a word that already says something
                    w.text?.takeIf { !useMlKit && it.text != null } ?: WordText(null, null, 0.0, alts = altsOf(readings))
                } else {
                    // only clear fits teach the library: an unsure guess may be the wrong word
                    // nor do spelling guesses, nor a list number that was read as a letter ("t." for "1.")
                    val guess = choice.reading.text in guessed
                    val misreadNumber = w.id in starts && Lists.repairNumber(choice.reading.text, listMarker) != choice.reading.text
                    if (learn && choice.sure && w.metrics.confident && w.repaired == null && !guess && !misreadNumber && !Dashes.isDash(g.strokes, g.minor, w.metrics.xHeight) && w.group.strokes.none { it.isSyntheticStroke() }) {
                        val used = choice.ink ?: ink
                        val (ls, ws) = Perf.part("samples") { samplesFrom(used, choice.alignment, doc.id, confirmed = false, minor = used.marks ?: g.minor) }
                        newLetters.addAll(ls); ws?.let { newWords.add(it) }
                    }
                    if (!choice.sure) unsure++
                    WordText(choice.reading.text, choice.reading.language, choice.score, unsure = !choice.sure, alts = (listOfNotNull(choice.suggestion) + altsOf(readings)).distinctBy { it.text.trim() })
                }
            } ?: continue
            var info = read0
            if (w.id in starts) {
                // a list's number read as a letter ("t." for "1."): its number, from the item before
                val t = info.text
                val fixed = if (known == null && t != null) Lists.repairNumber(t, listMarker) else t
                if (fixed != t) {
                    info = info.copy(text = fixed, language = "en-US")
                    numbered.add(w.id)
                    Perf.current()?.put("listNumber", 1)
                }
                listMarker = fixed?.let { Lists.marker(it) }?.takeIf { it.kind == Lists.Kind.NUMBER }
            }
            // a lone flat stroke is a dash, whatever the reader made of it ("l", "1", nothing): a bullet at the start of a paragraph
            if (known == null) {
                val dash = Dashes.repair(info.text, w.group.strokes, w.group.minor, w.metrics.xHeight, w.id in starts || w.id in afterAuto, bulletMarker)
                if (dash != null) {
                    info = WordText(dash, "en-US", 0.0, unsure = false, alts = info.alts)
                    Perf.current()?.put("dashes", ((Perf.current()?.fields?.get("dashes") as? Int) ?: 0) + 1)
                }
            }
            if (w.id in starts) bulletMarker = info.text?.let { Lists.marker(it) }?.takeIf { it.kind == Lists.Kind.BULLET }?.style
            if (known == null) out[w.id] = info
            textOf[w.id] = info.text
            info.text?.let { t ->
                val lang = info.language ?: ""
                pre[lang] = (pre[lang].orEmpty() + " " + t).takeLast(40)
                lastScript = Script.of(t)
            }
        }
        if (failed > 0 && failed == read) wrong?.let { throw it }
        // a second look, now the words on both sides are read: "lists." or "lists," or "Lists"?
        Perf.part("context") {
            for (a in again) {
                val w = order[a.i]
                if (w.id in numbered) continue
                val before = out[w.id] ?: continue
                // the same alignments, weighed again now the words on both sides are known
                val c = Spelling.pick(a.scored, a.guessed, contextAt(a.i)) ?: continue
                if (c.reading.text != before.text) {
                    out[w.id] = WordText(c.reading.text, c.reading.language, c.score, unsure = !c.sure, alts = before.alts)
                    textOf[w.id] = c.reading.text
                    Perf.current()?.let { it.put("recontext", ((it.fields["recontext"] as? Int) ?: 0) + 1) }
                }
            }
        }
        for ((id, t) in trail) {
            val word = order.firstOrNull { it.id == id } ?: continue
            val info = out[id] ?: continue
            RecognitionLog.read(store, doc.id, word, MATCHER, t.first, t.second, info.text, info.unsure)
        }
        // Only what you type or confirm joins your vocabulary: readings the reader was
        // sure of used to count a little, and its mistakes ("ammon", "rumbers") stuck.

        var learned = 0
        Perf.part("learn") {
            for (s in newLetters) if (library().add(s)) learned++
            for (s in newWords) if (words().add(s)) learned++
        }
        if (learned > 0) libraryChanged()
        Perf.current()?.put("words", doc.words.size)?.put("read", read)?.put("left_alone", handsOff)?.put("unsure", unsure)?.put("split", splits.size)
            ?.put("learned", learned)?.put("partial", if (partial) 1 else null)
        return ReadResult(out, learned, read, handsOff, splits, partial, unsure, failed)
    }

    /** What the recognizer offered, kept with the word: its first guesses in each language, best first. */
    private fun altsOf(readings: List<Reading>): List<Reading> =
        readings.sortedWith(compareBy({ it.rank }, { it.language })).distinctBy { it.text.trim() }.take(8)

    /**
     * Letters: only GOOD ones. Whole word: when it reads cleanly (most letters GOOD,
     * none missing), or when you confirmed the text and nothing is missing.
     */
    private fun learnFrom(ink: WordInk, a: WordAlignment, source: String, confirmed: Boolean, minor: List<InkStroke>): Int {
        val (letters, word) = samplesFrom(ink, a, source, confirmed, minor)
        var n = 0
        for (s in letters) if (library().add(s)) n++
        if (word != null && words().add(word)) n++
        return n
    }

    /** What a word would teach: its GOOD letters, and the whole word when it reads cleanly. */
    private fun samplesFrom(ink: WordInk, found: WordAlignment, source: String, confirmed: Boolean, minor: List<InkStroke>): Pair<List<LetterSample>, WordSample?> {
        val a = if (confirmed) dev.voidfemme.hone.core.Digits.apart(ink, found) else found
        // rubbed ink isn't the whole of its letters
        if ((ink.strokes + minor).any { it.tags[dev.voidfemme.hone.core.Rubbing.CUT] == "1" }) return emptyList<LetterSample>() to null
        // a digit you have no example of yet can't look like one: when you said what it is, and it stands apart, it is the first
        val sure = if (!confirmed || a.text.none { it.isDigit() }) a else a.copy(letters = a.letters.map { l ->
            if (l.char.isDigit() && l.status == dev.voidfemme.hone.core.LetterStatus.WEAK && l.shapeDistance == null && ink.strokeStart.getOrElse(l.start) { true } && ink.strokeStart.getOrElse(l.end) { true }) l.copy(status = dev.voidfemme.hone.core.LetterStatus.GOOD) else l })
        val letters = Aligner.samples(ink, sure, Form.CURSIVE, source, marks = minor, confirmed = confirmed)
        // whole-word samples are for rebuilding words: letters only, no numbers, and the punctuation round them cut off
        val clean = a.missingCount == 0 && (confirmed || a.goodFraction >= 0.8) && WordLibrary.bare(a.text).let { t -> WordLibrary.isForm(t) && t.none { Letters.isSymbol(it) } } &&
            // a word you typed or confirmed is a word whatever the list says; the list guards against misreads
            (confirmed || keepsAsWordForm(a.text))
        val said = if (clean) WordLibrary.sample(ink, a.text, source, minor, a) else null
        val word = said?.let { forms().bare(it) }
        if (word != null && word.text != a.text) {
            val lead = WordLibrary.before(a.text); val its = lead until lead + word.text.length
            return letters.map { if (it.at in its) it.copy(word = word.text, of = word.id, at = it.at - lead) else it } to word
        }
        // its letters know it, so that cutting one again changes the others
        return (if (word == null || word.id.isEmpty()) letters else letters.map { it.copy(of = word.id) }) to word
    }

    /**
     * Worker side. You typed what a word really says. Stores it as
     * confirmed and learns from it; returns the new info.
     */
    /** What saving a word's text did: the text of each word (by id), and any split. */
    class CorrectResult(val texts: Map<Long, WordText>, val splits: Map<Long, List<DocWord>> = emptyMap(), val problem: String? = null)

    /**
     * Worker side. Keeps the ink of [ws], each of which says an emoji, among your whole words as
     * how you draw it: this is what defines an emoji. [xHeight] is the usual letter height on the
     * page. Returns the emoji kept, one for each word that taught something.
     */
    fun keepEmoji(docId: String, ws: List<DocWord>, xHeight: Double): List<String> {
        val kept = ws.mapNotNull { w -> w.text?.text?.trim()?.takeIf { t -> keepEmoji(docId, w, t, xHeight) } }
        if (kept.isNotEmpty()) libraryChanged()
        return kept
    }

    private fun keepEmoji(docId: String, w: DocWord, text: String, xHeight: Double): Boolean {
        if (!Emoji.isEmoji(text)) return false
        // your own ink, whole: not made by the app, not partly rubbed out
        val g = w.written
        if (g.strokes.any { it.isSyntheticStroke() || it.tags[dev.voidfemme.hone.core.Rubbing.CUT] == "1" }) return false
        val name = Emoji.known(text, words()) ?: text
        val s = Emoji.sample(g.strokes, name, xHeight, docId) ?: return false
        // the same drawing again teaches nothing new
        val had = words().samples(name).any { o -> o.source == docId && o.strokes.size == s.strokes.size && dev.voidfemme.hone.core.Emoji.same(o, s) }
        return !had && words().add(s)
    }

    /** Worker side. How many drawings you've kept of the emoji [text]. */
    fun emojiKept(text: String): Int = Emoji.known(text, words())?.let { words().samples(it).size } ?: 0

    private fun languageOf(text: String) = when (Script.of(text)) { Script.CYRILLIC -> "ru"; Script.LATIN -> "en-US"; else -> null }

    /**
     * Worker side. You typed what a word really says. Stores it as confirmed and learns
     * from it. Several words cut the ink apart at its pen lifts to match.
     */
    fun correct(doc: Doc, wordId: Long, text: String, learn: Boolean): CorrectResult {
        val w = doc.find(wordId) as? DocWord ?: return CorrectResult(emptyMap(), problem = "That word isn't there any more")
        val texts = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        // what you typed is your vocabulary, counting most
        run {
            val v = vocabulary()
            var prev = doc.words.indexOfFirst { it.id == wordId }.let { i -> doc.words.getOrNull(i - 1)?.text?.text }
            for (t in texts) { v.add(t, prev, 3.0); prev = t }
            vocabChanged()
        }
        // ink the app made (typed, marks it drew) teaches nothing
        val made = w.group.strokes.any { it.isSyntheticStroke() }
        // what it showed, and what you meant: next time it reads that, your word is offered too
        if (texts.size <= 1) {
            Misreads.learnFrom(w.shownReading(), w.text?.alts.orEmpty(), text.trim())?.let { (r, m) ->
                if (misreads().add(r, m)) { misreadsDirty = true; saveLater() }
            }
        }
        if (texts.size <= 1) {
            val t = text.trim()
            if (learn && w.repaired == null && !made) {
                val ink = WordInk.forText(w.group, w.metrics, t)
                val a = Perf.part("align") { Aligner.align(ink, t, library()) }
                if (Perf.part("learn") { learnFrom(ink, a, doc.id, confirmed = true, minor = ink.marks ?: w.minor) } > 0) libraryChanged()
            }
            // an emoji you've defined before: this drawing of it is another example
            if (learn && Emoji.known(t, words()) != null && keepEmoji(doc.id, w, t, dev.voidfemme.hone.core.median(doc.words.map { it.metrics.xHeight }))) libraryChanged()
            logCorrection(doc.id, w, listOf(t))
            return CorrectResult(mapOf(wordId to WordText(t, languageOf(t), 0.0, confirmed = true, alts = w.text?.alts.orEmpty())))
        }
        val cuts = Perf.part("split") { Splitter.breaks(w.written, w.metrics, texts, library()) }
            ?: return CorrectResult(emptyMap(), problem = "Couldn't split it into ${texts.size} words: they're joined in one stroke with no pen lift between them")
        val parts = w.splitAt(cuts)
        if (parts.size != texts.size) return CorrectResult(emptyMap(), problem = "The split came out as ${parts.size} words, not ${texts.size}")
        val before = w.shownReading()
        logCorrection(doc.id, w, texts)
        val named = parts.mapIndexed { k, p -> p.copy(text = WordText(texts[k], languageOf(texts[k]), 0.0, confirmed = true), firstRead = before) }
        var learned = 0
        if (learn && !made) for (p in named) {
            val ink = WordInk.forText(p.group, p.metrics, p.text!!.text!!)
            val a = Perf.part("align") { Aligner.align(ink, p.text!!.text!!, library()) }
            learned += Perf.part("learn") { learnFrom(ink, a, doc.id, confirmed = true, minor = ink.marks ?: p.minor) }
        }
        if (learned > 0) libraryChanged()
        return CorrectResult(emptyMap(), mapOf(wordId to named))
    }

    /** Worker side. Records the document's measured style (as you wrote it) into your history. */
    fun recordHistory(doc: Doc) {
        val layout = PageLayout(doc.words.filter { it.repaired == null }.map { TextLine(listOf(it.written), it.metrics) }, emptyList(), emptyList())
        val t = Cleanup.target(layout) ?: return
        history().record(doc.id, StyleSample(System.currentTimeMillis(), t, layout.words.size))
        store.saveHistory(history())
    }

    // ---------------- prompted samples ----------------

    /** Worker side. Aligns a prompted word against what it should say. */
    fun alignPrompt(strokes: List<InkStroke>, text: String): Pair<WordInk, WordAlignment>? {
        val layout = Layout.analyze(strokes.map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TEXT)) })
        // a prompt is one word, however the analysis split it into lines and words
        val main = layout.lines.flatMap { l -> l.words.flatMap { it.main } }.sortedBy { it.points.first().timeMs }
        if (main.isEmpty()) return null
        val minor = layout.lines.flatMap { l -> l.words.flatMap { it.minor } } + layout.unsure
        val unit = Layout.sizeUnit(main.map { s -> dev.voidfemme.hone.core.Box.of(s.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) })!! })
        val metrics = dev.voidfemme.hone.core.Metrics.estimate(main.map { s -> s.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }, unit, fallback = layout.lines.first().metrics)
        // a line of several words: each written word against its word of the text, when the
        // line was written as that many words (faster and surer than one long alignment)
        if (text.any { it.isWhitespace() }) {
            val words = layout.lines.flatMap { it.words }
            Perf.part("align_line") { Aligner.alignLine(words, metrics, text, library()) }?.let { r ->
                lastPromptMinor = r.first.marks ?: minor
                Perf.current()?.put("by", "word")
                return r
            }
        }
        val best = Aligner.alignBest(WordGroup(main, minor), metrics, text, library())
        // the small strokes that are dots and crosses (the rest are punctuation, part of the ink)
        lastPromptMinor = best.first.marks ?: minor
        return best
    }

    /**
     * Worker side. A sample line checked word by word, so the first word can be looked at
     * while the rest are still being worked out. The ink is shared out over the prompt's
     * words ([PromptWords]); each word is aligned on its own and laid out ([Bench]) for [onWord] on the
     * UI thread as (its index, how many words, its ink and alignment) as soon as it's done.
     * Stops early once [cancelled] says so. A line that can't be shared out, or a single
     * word, is aligned whole and comes back as one part. Null when there's no ink.
     */
    fun alignPromptWords(
        strokes: List<InkStroke>, text: String, cancelled: () -> Boolean,
        onWord: (Int, Int, Bench?) -> Unit,
    ): List<Pair<WordInk, WordAlignment>>? {
        val tokens = dev.voidfemme.hone.core.PromptWords.tokens(text)
        Perf.current()?.put("words", tokens.size)
        return Perf.part("align_words") {
            dev.voidfemme.hone.core.PromptLine.align(strokes, text, library(), cancelled) { k, n, r -> val b = benchOf(r.first, r.second, "prompt"); main.post { onWord(k, n, b) } }
        }
    }

    /**
     * Worker side. Keeps an accepted sample whole: the strokes as you wrote them (with
     * their timing), the text, and where each letter landed. One JSON object per line in
     * files/corpus/samples.jsonl, for training something on your own hand one day.
     */
    fun recordSample(text: String, strokes: List<InkStroke>, a: WordAlignment, ink: WordInk) {
        val letters = org.json.JSONArray()
        for (l in a.letters) {
            // which strokes and points each letter covers, by stroke id and point index in that stroke
            letters.put(org.json.JSONArray().put(l.char.toString()).put(l.textIndex).put(l.start).put(l.end).put(l.status.name))
        }
        val line = org.json.JSONObject()
            .put("t", System.currentTimeMillis())
            .put("text", text)
            .put("ink", org.json.JSONObject(dev.voidfemme.ink.InkJson.encode(strokes)))
            .put("order", org.json.JSONArray().apply { for (s in ink.strokes) put(s.id) })
            .put("letters", letters)
        Perf.part("corpus") { store.appendCorpus(line.toString()) }
    }

    /** Dots and crosses of the last prompt, so its whole-word sample keeps them. */
    @Volatile var lastPromptMinor: List<InkStroke> = emptyList()
        private set

    /** Worker side. Stores checked samples; returns how many were added. */
    fun addSamples(samples: List<LetterSample>): Int {
        var n = 0
        for (s in samples) if (library().add(s)) n++
        if (n > 0) libraryChanged()
        return n
    }

    /** Worker side. Stores checked whole-word samples; returns how many were added. */
    fun addWordSamples(samples: List<dev.voidfemme.hone.core.WordSample>): Int {
        var n = 0
        for (s in samples) if (words().add(s)) n++
        if (n > 0) libraryChanged()
        return n
    }

    fun libraryStats(): Map<String, Int> = library().chars.associateWith { library().samples(it).size }

    /** Worker side. Every averaged variant, letter by letter. */
    fun templates(): List<dev.voidfemme.hone.core.Template> = library().chars.flatMap { library().variants(it) }

    /** Worker side. The individual samples behind one letter, oldest first. */
    fun samplesOf(char: String): List<LetterSample> = library().samples(char)

    /** Worker side. Deletes one sample (the same object [samplesOf] handed out). */
    fun removeSample(s: LetterSample) {
        library().remove { it === s }
        libraryChanged()
    }

    /** Worker side. Deletes every sample of one letter. */
    fun removeLetter(char: String) {
        library().remove { it.char == char }
        libraryChanged()
    }

    /** Worker side. The samples an averaged variant was made from. */
    fun samplesOfVariant(t: dev.voidfemme.hone.core.Template): List<LetterSample> = library().samplesOf(t)

    /** Worker side. Deletes every sample an averaged variant was made from. */
    fun removeVariant(t: dev.voidfemme.hone.core.Template): Int {
        val ss = library().samplesOf(t)
        library().remove { s -> ss.any { it === s } }
        libraryChanged()
        return ss.size
    }

    /** Worker side. [these] samples of one letter replaced by their average (see [LetterLibrary.merge]). */
    fun mergeSamples(these: List<LetterSample>): LetterSample? = library().merge(these)?.also { libraryChanged() }

    // ---------------- trimming a letter sample ----------------

    /** One word of a letter's context: its ink as written, and whether it's the word the letter came from. */
    class ContextWord(val main: List<InkStroke>, val minor: List<InkStroke>, val metrics: LineMetrics, val size: Double, val text: String?, val target: Boolean)

    /**
     * Where a letter sample came from, found again ([findOrigin]): the word's ink, where the
     * letter sits in it ([start], [end]; [exact] when that's the very ink it was cut from),
     * the word's letters as read now (for labels; [focus] is the sample's), and the words
     * around it.
     */
    class LetterOrigin(
        val sample: LetterSample,
        val ink: WordInk,
        val alignment: WordAlignment?,
        val focus: Int?,
        val start: Int,
        val end: Int,
        val exact: Boolean,
        val marks: List<InkStroke>,
        /** The document it's in, and the word there (null for a practice line). */
        val docId: String?,
        val wordId: Long?,
        /** "in “Title”" or "in a practice line: “the line”". */
        val where: String,
        val context: List<ContextWord>,
        /** How it was found, said plainly, for when it isn't the very ink. */
        val how: String = "",
    )

    /**
     * Worker side. The word [s] was cut from, found again: in its document (by the word's text,
     * then any word), or among the practice lines you accepted. Null when it can't be found
     * (an older sample that doesn't know its word, a merged one, a deleted document or word).
     */
    fun findOrigin(s: LetterSample): LetterOrigin? = Perf.part("letter_origin") {
        when {
            s.source.startsWith("doc-") -> originInDoc(s)
            s.source == "prompt" || s.source == BY_HAND -> originInSamples(s)
            else -> null
        }
    }

    private fun originInDoc(s: LetterSample): LetterOrigin? {
        val doc = runCatching { DocIo.load(store, s.source) }.getOrNull() ?: return null
        val order = doc.words
        fun inks(w: DocWord): List<WordInk> = listOf(WordInk.from(w.written, w.metrics), WordInk.withSymbols(w.written, w.metrics)).distinctBy { it.points }
        val same = order.indices.filter { i -> s.word.isNotEmpty() && order[i].text?.text?.let { it == s.word || WordLibrary.bare(it) == s.word } == true }
        val rest = order.indices.filter { it !in same && order[it].main.none { st -> st.isSyntheticStroke() } }
        val LS = dev.voidfemme.hone.core.LetterSource
        var hit: Triple<Int, WordInk, dev.voidfemme.hone.core.LetterSource.Spot>? = null
        fun closest(among: List<Int>, loose: Double) {
            for (i in among) for (ink in inks(order[i])) {
                val spot = LS.locate(s.points, ink, loose) ?: continue
                if (hit == null || spot.distance < hit!!.third.distance) hit = Triple(i, ink, spot)
            }
        }
        // the very ink first, in words that say the same; then in any word (its text was corrected since)
        loop@ for (i in same + rest) for (ink in inks(order[i])) {
            val spot = LS.locate(s.points, ink, loose = 0.0) ?: continue
            hit = Triple(i, ink, spot); break@loop
        }
        // the word measured again since: the closest letter-shaped stretch of a word that says
        // the same, then (stricter) of any word
        if (hit == null) closest(same, 0.2)
        if (hit == null) closest(rest, 0.12)
        // or that word read again now, and its letter
        if (hit == null) for (i in same) {
            val ink = inks(order[i]).first()
            val a = runCatching { Aligner.align(ink, s.word, library()) }.getOrNull() ?: continue
            val l = a.letters.firstOrNull { it.char.toString() == s.char && it.status != dev.voidfemme.hone.core.LetterStatus.MISSING && it.end > it.start } ?: continue
            hit = Triple(i, ink, dev.voidfemme.hone.core.LetterSource.Spot(l.start, l.end, false, Double.MAX_VALUE)); break
        }
        val (at, ink, spot) = hit ?: return null
        val w = order[at]
        val text = w.text?.text?.takeIf { it.isNotBlank() } ?: s.word
        val a = if (text.isEmpty()) null else runCatching { Aligner.align(ink, text, library()) }.getOrNull()
        val focus = a?.let { dev.voidfemme.hone.core.LetterSource.letterAt(it.letters, s.char, spot) }
        // the paragraph each word is in, so the context stops at its edges
        val para = HashMap<Long, Int>()
        doc.paragraphs.forEachIndexed { k, p -> p.items.forEach { if (it is DocWord) para[it.id] = k } }
        val range = dev.voidfemme.hone.core.LetterSource.around(order.size, at, 5) { i -> para[order[i].id] ?: -1 }
        val context = range.map { i -> val o = order[i]; ContextWord(o.written.main, o.written.minor, o.metrics, o.size, o.text?.text, i == at) }
        val title = doc.title()
        val how = when {
            spot.exact -> "This is the very ink it was cut from."
            spot.distance == Double.MAX_VALUE -> "Its exact ink wasn't found (the word was measured again since), so this is where “${s.char}” is read in it now: check it."
            w.text?.text != s.word -> "Its word isn't in the document as “${s.word}” any more; this is the closest-looking stretch in “${w.text?.text ?: "?"}”: check it's the right place."
            else -> "Its exact ink wasn't found (the word was measured again since), so this is the closest-looking stretch: check it."
        }
        return LetterOrigin(s, ink, a, focus, spot.start, spot.end, spot.exact, ink.marks ?: w.written.minor, doc.id, w.id, "in “$title”", context, how)
    }

    private fun originInSamples(s: LetterSample): LetterOrigin? {
        if (s.word.isEmpty()) return null
        // newest first; only lines with the word in them, and not too many (each is aligned again)
        val lines = store.corpusLines().asReversed().asSequence().mapNotNull { runCatching { org.json.JSONObject(it) }.getOrNull() }
            .filter { o -> dev.voidfemme.hone.core.PromptWords.tokens(o.optString("text")).contains(s.word) }.take(12)
        val LS = dev.voidfemme.hone.core.LetterSource
        // every word of those lines that says the same: (line, its words, which word)
        class Cand(val text: String, val parts: List<Pair<WordInk, WordAlignment>>, val k: Int)
        val cands = ArrayList<Cand>()
        for (o in lines) {
            val text = o.optString("text")
            val strokes = runCatching { dev.voidfemme.ink.InkJson.decode(o.getJSONObject("ink").toString()) }.getOrNull() ?: continue
            val parts = runCatching { dev.voidfemme.hone.core.PromptLine.align(strokes, text, library()) }.getOrNull() ?: continue
            parts.forEachIndexed { k, p -> if (p.second.text == s.word) cands.add(Cand(text, parts, k)) }
        }
        var hit: Pair<Cand, dev.voidfemme.hone.core.LetterSource.Spot>? = null
        // the very ink, then the closest-looking stretch (the line is shared out a little differently now), then the letter as read now
        for (c in cands) { val sp = LS.locate(s.points, c.parts[c.k].first, loose = 0.0) ?: continue; hit = c to sp; break }
        if (hit == null) for (c in cands) {
            val sp = LS.locate(s.points, c.parts[c.k].first) ?: continue
            if (hit == null || sp.distance < hit.second.distance) hit = c to sp
        }
        if (hit == null) for (c in cands) {
            val l = c.parts[c.k].second.letters.firstOrNull { it.char.toString() == s.char && it.status != dev.voidfemme.hone.core.LetterStatus.MISSING && it.end > it.start } ?: continue
            hit = c to dev.voidfemme.hone.core.LetterSource.Spot(l.start, l.end, false, Double.MAX_VALUE); break
        }
        val (c, spot) = hit ?: return null
        val (ink, a) = c.parts[c.k]
        val focus = LS.letterAt(a.letters, s.char, spot)
        // the line's other words as context
        val context = c.parts.mapIndexed { j, (wi, wa) -> ContextWord(wi.strokes, wi.marks.orEmpty(), wi.metrics, 1.0, wa.text, j == c.k) }
        val how = when {
            spot.exact -> "This is the very ink it was cut from."
            spot.distance == Double.MAX_VALUE -> "Its exact ink wasn't found (the line is shared out into words a little differently now), so this is where “${s.char}” is read in it now: check it."
            else -> "Its exact ink wasn't found (the line is shared out into words a little differently now), so this is the closest-looking stretch: check it."
        }
        return LetterOrigin(s, ink, a, focus, spot.start, spot.end, spot.exact, ink.marks.orEmpty(), null, null, "in a practice line: “${c.text}”", context, how)
    }

    // ---------------- a word and its letters ----------------

    private fun forms() = dev.voidfemme.hone.core.Forms(library(), words())

    /**
     * A word laid out with its strokes in the order written, and whose each of them is, to be set
     * right: [recording] is how it is now. [focus] is the letter it was opened from; [unsure] are
     * letters whose place isn't sure, and of them [guessed] were not found at all.
     */
    class Bench(
        val word: dev.voidfemme.hone.core.WordSample, val recording: dev.voidfemme.hone.core.Recording, val focus: Int? = null, val unsure: Set<Int> = emptySet(), val guessed: Set<Int> = emptySet(),
        internal val known: Map<Int, LetterSample> = emptyMap(), internal val asWord: Boolean = true, internal val teach: Boolean = false,
        /** The page it is written on, and the word there. */
        val docId: String? = null, val wordId: Long? = null,
        /** What there is to say about it. */
        val note: String = "",
        /** The ink it was made of, for the record of what was written. */
        internal val ink: Pair<WordInk, WordAlignment>? = null,
    ) {
        /** It is a letter by itself: there is no word around it. */
        val alone get() = !asWord && recording.letters.size == 1 && ink == null
    }

    /** Worker side. One of the whole words kept, to be set right; null when its letters can't be told apart. */
    fun benchOf(w: dev.voidfemme.hone.core.WordSample): Bench? = forms().recording(w)?.let { r -> val (f, new) = r.filled(); Bench(w, f, unsure = new, guessed = new, docId = w.source.takeIf { it.startsWith("doc-") }) }

    /** Worker side. The word [s] was cut from, with [s] as its focus: the one kept with it, or found again in its page or practice line; else the letter by itself. */
    fun benchOf(s: LetterSample): Bench = Perf.part("letter_bench") {
        val doc = s.source.takeIf { it.startsWith("doc-") }
        forms().wordOf(s)?.let { (w, i) -> benchOf(w)?.let { b -> return@part Bench(w, b.recording, i, b.unsure, b.guessed, mapOf(i to s), docId = doc) } }
        findOrigin(s)?.let { o -> fromOrigin(o)?.let { return@part it } }
        val strokes = listOf(s.points) + s.marks; val at = strokes.runningFold(0) { n, p -> n + p.size }.dropLast(1)
        val word = dev.voidfemme.hone.core.WordSample(s.char, strokes, s.source, cut = dev.voidfemme.hone.core.WordCut(strokes.indices.toList(), at, at.map { setOf(0) }))
        Bench(word, dev.voidfemme.hone.core.Recording(s.char.take(1), strokes, word.cut!!), 0, known = mapOf(0 to s), asWord = false,
            note = if (s.word.isEmpty()) "" else "Its word can't be found any more: it was merged, or its page or word is gone. This is the letter by itself.")
    }

    private fun fromOrigin(o: LetterOrigin): Bench? {
        val a0 = o.alignment ?: return null; val focus = o.focus ?: return null
        val a = a0.copy(letters = dev.voidfemme.hone.core.LetterSource.withFocus(a0.letters, focus, o.start, o.end))
        val w = WordLibrary.sample(o.ink, a.text, o.sample.source, o.marks, a).copy(id = ""); val cut = w.cut ?: return null
        return Bench(w, dev.voidfemme.hone.core.Recording(w.text, w.strokes, cut), focus, known = mapOf(focus to o.sample), asWord = false, docId = o.docId, wordId = o.wordId, note = "${o.sample.char} ${o.where}. ${o.how}")
    }

    /** Worker side. A word just written, its letters found as well as they can be; [found] is where they are in [ink]. Null when that can't be said at all. */
    fun benchOf(ink: WordInk, found: WordAlignment, source: String): Bench? {
        val a = dev.voidfemme.hone.core.Digits.apart(ink, found)
        val w = WordLibrary.sample(ink, a.text, source, ink.marks.orEmpty(), a).copy(id = ""); val cut = w.cut ?: return null
        val (r, new) = dev.voidfemme.hone.core.Recording(a.text, w.strokes, cut).filled()
        val weak = a.letters.indices.filter { a.letters[it].status != dev.voidfemme.hone.core.LetterStatus.GOOD }
        return Bench(w.copy(cut = r.cut), r, unsure = new + weak, guessed = new, asWord = WordLibrary.bare(a.text).let { t -> WordLibrary.isForm(t) && t.none { it.isWhitespace() || Letters.isSymbol(it) } }, teach = true, ink = ink to a)
    }

    /** Worker side. [text], written by hand in [strokes] as an example of it; null when its letters can't be found at all. */
    fun benchOf(strokes: List<InkStroke>, text: String): Bench? =
        dev.voidfemme.hone.core.PromptLine.align(strokes, text, library())?.singleOrNull()?.let { (ink, a) -> benchOf(ink, a, BY_HAND) }

    /** Worker side. One letter written by itself, standing on the line at [base] in letters [xHeight] tall. Whether it was kept. */
    fun keepLetter(strokes: List<InkStroke>, char: String, base: Double, xHeight: Double): Boolean {
        // as upright as your writing would make it
        val lean = history().average(System.currentTimeMillis(), 30.0)?.slant ?: 0.0
        val m = LineMetrics(dev.voidfemme.hone.core.Line(0.0, base), xHeight, lean, true)
        val g = Layout.parted(strokes); val w = WordLibrary.sample(WordInk.from(g, m), char, BY_HAND, g.minor)
        if (w.strokes.isEmpty()) return false
        val n = forms().keep(w, dev.voidfemme.hone.core.Recording(char, w.strokes, dev.voidfemme.hone.core.WordCut(w.strokes.indices.toList(), listOf(0), listOf(setOf(0)))), asWord = false)?.added ?: 0
        if (n > 0) libraryChanged()
        return n > 0
    }

    /** Worker side. [b] as [r] now has it: the word, and every letter that this changes. [skip]: letters whose place is still a guess stay out, and with any of them so does a word not kept before. */
    fun keep(b: Bench, r: dev.voidfemme.hone.core.Recording, skip: Set<Int> = emptySet()): dev.voidfemme.hone.core.Forms.Kept? =
        forms().keep(b.word, r, b.known, b.asWord && skip.isEmpty() && r.letters.indices.all { r.body(it) != null }, b.teach, skip)?.also { libraryChanged() }

    /** Where each letter of [b]'s ink is as [r] has it, for the record: from its first point to its last. */
    fun lettersOf(b: Bench, r: dev.voidfemme.hone.core.Recording): WordAlignment? {
        val (ink, a) = b.ink ?: return null
        val strokeOf = b.word.strokes.withIndex().associate { (k, s) -> System.identityHashCode(s) to k }
        // the word's first strokes are the ink's, in its order; its marks follow them
        val first = ArrayList<Int>(); var n = 0; for (s in ink.strokes) { if (s.points.size >= 2) first.add(n); n += s.points.size }
        return a.copy(letters = a.letters.mapIndexed { i, l ->
            val p = r.body(i) ?: return@mapIndexed l.copy(status = dev.voidfemme.hone.core.LetterStatus.MISSING, end = l.start)
            val at = (r.start(p) until r.end(p)).mapNotNull { q -> val k = r.strokeAt(q); first.getOrNull(strokeOf[System.identityHashCode(r.strokes[r.cut.order[k]])] ?: -1)?.plus(q - r.begins[k]) }
            if (at.isEmpty()) l else l.copy(start = at.min(), end = at.max() + 1, status = if (l.status == dev.voidfemme.hone.core.LetterStatus.MISSING) dev.voidfemme.hone.core.LetterStatus.WEAK else l.status)
        })
    }

    /** Worker side. Every whole word you've written samples of, with how many, most first. */
    fun wordList(): List<Pair<String, Int>> = words().words.map { it to words().samples(it).size }.sortedWith(compareBy({ -it.second }, { it.first }))

    /** Worker side. The samples behind one whole word, oldest first. */
    fun wordSamplesOf(text: String): List<dev.voidfemme.hone.core.WordSample> = words().samples(text)

    /** Worker side. The averaged word and the samples it was averaged from; null with fewer than two. */
    fun wordTemplateOf(text: String): Pair<dev.voidfemme.hone.core.WordTemplate, List<dev.voidfemme.hone.core.WordSample>>? =
        words().template(text)?.let { it to words().samplesOf(it) }

    /** Worker side. Deletes whole-word samples (the same objects [wordSamplesOf] handed out). */
    fun removeWordSamples(these: List<dev.voidfemme.hone.core.WordSample>) {
        words().remove { s -> these.any { it === s } }
        libraryChanged()
    }

    /** Return marks you drew as samples: the check also takes ones like these. */
    @Volatile var learnedReturns: List<List<Vec>> = emptyList()
        private set
    private var returnsLoaded = false

    /** Worker side. Loads [learnedReturns] once. */
    fun loadReturns(): List<List<Vec>> {
        if (!returnsLoaded) { learnedReturns = store.loadReturns(); returnsLoaded = true }
        return learnedReturns
    }

    /** Worker side. Keeps one more return mark you drew; returns how many there are now. */
    fun addReturn(strokes: List<InkStroke>): Int {
        val shape = Gestures.shape(strokes) ?: return loadReturns().size
        // the newest 24 are plenty, and keep up with how you draw it now
        learnedReturns = (loadReturns() + listOf(shape)).takeLast(24)
        store.saveReturns(learnedReturns)
        return learnedReturns.size
    }

    /** Worker side. Forgets the return marks you drew. */
    fun clearReturns() { learnedReturns = emptyList(); returnsLoaded = true; store.saveReturns(emptyList()) }

    /** Whole words with at least two samples (usable as averages). */
    fun wordStats(): Map<String, Int> = words().words.associateWith { words().samples(it).size }.filterValues { it >= 2 }

    fun clearLibrary() {
        library().remove { true }
        words().remove { true }
        store.forgetAside()
        libraryChanged()
    }

    fun clearHistory() {
        hist = StyleHistory()
        store.saveHistory(hist!!)
    }

    fun exportGlyphs(dir: File): File {
        val f = File(dir, "glyphs.svg")
        f.writeText(GlyphSheet.svg(library()))
        File(dir, "library.tsv").writeText(library().toTsv())
        File(dir, "words.tsv").writeText(words().toTsv())
        return f
    }

    // ---------------- repairs ----------------

    /** Worker side. [w] with its flubbed or missing letters redrawn from your averages, or null. */
    fun repair(w: DocWord, text: String): DocWord? {
        val g = w.written
        val ink = WordInk.from(g, w.metrics)
        // only the letters are redrawn; punctuation is small strokes kept as written
        val letters = text.filter { !Letters.isSymbol(it) }
        val a = Perf.part("align") { Aligner.align(ink, letters, library()) }
        val r = Perf.part("synth") { Synth.repair(ink, a, library()) } ?: return null
        return w.copy(repaired = toStrokes(r.paths, g, w.id.toString()), repairKeepsMarks = true)
    }

    /** Worker side. [w] rewritten whole from your library (for words too far gone to patch), or null. */
    fun rebuild(w: DocWord, text: String): DocWord? {
        val g = w.written
        val paths = Perf.part("synth") { Synth.word(text, library(), words()) } ?: return null
        val ink = WordInk.from(g, w.metrics)
        val m = w.metrics
        val placed = Synth.toPage(paths, ink.originX, m.baseline, m.xHeight, m.slantTan)
        return w.copy(repaired = toStrokes(placed, g, w.id.toString()), repairKeepsMarks = false)
    }

    /**
     * Worker side. [first] with [open] drawn just before it and [last] with [close] just
     * after (the same word when it's one), in your letters if you've written those marks
     * as samples, plain ones otherwise. Their texts gain the marks. Null if there's no
     * way to draw one of them.
     */
    fun wrap(first: DocWord, last: DocWord, open: String, close: String): Pair<DocWord, DocWord>? {
        val lib = runCatching { library() }.getOrNull()
        fun mark(w: DocWord, ch: String, before: Boolean): List<InkStroke>? {
            val paths = Synth.glyph(ch, lib) ?: return null
            val minX = paths.flatten().minOf { it.x }
            val width = paths.flatten().maxOf { it.x } - minX
            val norm = paths.map { p -> p.map { Vec(it.x - minX, it.y) } }
            val m = w.metrics
            val box = w.group.box
            val xh = m.xHeight
            val x = if (before) box.minX - (width + 0.18) * xh else box.maxX + 0.15 * xh
            val placed = Synth.toPage(norm, x, m.baseline, xh, m.slantTan)
            val proto = w.group.main.firstOrNull() ?: w.group.strokes.firstOrNull() ?: return null
            var t = proto.points.first().timeMs
            return placed.filter { it.size >= 2 }.map { path ->
                InkStroke(path.map { v -> InkPoint(v.x.toFloat(), v.y.toFloat(), 0.6f, 0f, 0f, t.also { t += 8 }) }, proto.color, proto.width,
                    tags = mapOf(Tags.SYNTHETIC to "1", NoteTags.WRAP to ch, NoteTags.ADDED to System.currentTimeMillis().toString()))
            }
        }
        val a = mark(first, open, before = true) ?: return null
        val b = mark(last, close, before = false) ?: return null
        fun withText(w: DocWord, f: (String) -> String) = w.text?.let { tx -> tx.text?.let { t -> tx.copy(text = f(t)) } ?: tx }
        return if (first.id == last.id) {
            val w = first.copy(minor = first.minor + a + b, text = withText(first) { open + it + close })
            w to w
        } else {
            first.copy(minor = first.minor + a, text = withText(first) { open + it }) to
                last.copy(minor = last.minor + b, text = withText(last) { it + close })
        }
    }

    // ---------------- the word list, and what you changed ----------------

    private var dict: WordDictionary? = null

    /** Worker side. The base word lists (English and Russian) and your own entries. */
    private fun dictionary(): WordDictionary = dict ?: Perf.part("load.dictionary") {
        val base = ArrayList<String>()
        for (name in listOf("words_en.txt", "words_ru.txt")) runCatching {
            appContext.assets.open(name).bufferedReader().use { base.addAll(WordDictionary.lines(it.readText())) }
        }
        val f = java.io.File(appContext.filesDir, "custom-words.txt")
        WordDictionary(base, if (f.isFile) WordDictionary.lines(f.readText()) else emptyList())
    }.also { dict = it }

    private fun saveDictionary() {
        dev.voidfemme.hone.core.SafeFile.write(java.io.File(appContext.filesDir, "custom-words.txt"), dictionary().customTsv())
    }

    /** Whether ML Kit reads words too (the ml-kit setting). Off: only your own samples. */
    var mlKit: Boolean
        get() = settings.getBoolean("mlKit", true)
        set(v) = settings.edit().putBoolean("mlKit", v).apply()

    /** Spell check: misread words are guessed from the word list and your added words too (on unless you turn it off). */
    var spellGuess: Boolean
        get() = settings.getBoolean("spellGuess", true)
        set(v) = settings.edit().putBoolean("spellGuess", v).apply()

    /** Whole-word forms are only kept for words in the dictionary (or ones you added), unless you turn that off. */
    var dictionaryOnly: Boolean
        get() = settings.getBoolean("dictionaryOnly", true)
        set(v) = settings.edit().putBoolean("dictionaryOnly", v).apply()

    /** Words that read cleanly but weren't kept for not being in the dictionary, newest last, so you can add them. */
    private val notKept = LinkedHashSet<String>()

    private fun keepsAsWordForm(text: String): Boolean {
        if (!dictionaryOnly) return true
        if (dictionary().accepts(text)) return true
        val w = WordDictionary.norm(text)
        if (w.isNotEmpty()) { notKept.remove(w); notKept.add(w); while (notKept.size > 40) notKept.remove(notKept.first()) }
        return false
    }

    /** Worker side. Your own entries, and the clean words that were turned away, newest first. */
    fun dictionaryState(): Pair<List<String>, List<String>> = dictionary().customEntries to notKept.toList().asReversed()

    /** Worker side. Adds (or removes) a word of your own. */
    fun setDictionaryWord(word: String, on: Boolean) {
        if (on) dictionary().addCustom(word) else dictionary().removeCustom(word)
        notKept.remove(WordDictionary.norm(word))
        saveDictionary()
    }

    /**
     * Worker side. Keeps what you changed a word to, with what the app first read it as
     * and what it offered, one line per change in files/corpus/corrections.jsonl: the raw
     * material for seeing which of your words get misread and how.
     */
    /** Which matcher produced a reading, for the debug recognition log: a plain string, another matcher sets its own. */
    private val MATCHER: String get() = (if (mlKit) "mlkit+" else "") + "align+$wordRecognizerName"

    private fun logCorrection(docId: String, w: DocWord, now: List<String>) {
        val line = org.json.JSONObject()
            .put("t", System.currentTimeMillis())
            .put("doc", docId)
            .put("word", w.id)
            .put("firstRead", w.shownReading() ?: org.json.JSONObject.NULL)
            .put("wasConfirmed", w.text?.confirmed == true)
            .put("wasText", w.text?.text ?: org.json.JSONObject.NULL)
            .put("alts", org.json.JSONArray(w.text?.alts.orEmpty().map { it.text }))
            .put("now", org.json.JSONArray(now))
        runCatching { store.appendCorpusFile("corrections.jsonl", line.toString()) }
        RecognitionLog.label(store, docId, w, now)
    }

    /** Worker side. Every average worked out again from the samples ([LetterLibrary.rebuild]); the number of forms. */
    fun rebuildLibrary(): Int = library().rebuild().also { libraryChanged() }

    /** Worker side. Letter samples filed under [char] instead. */
    fun relabelSamples(these: List<LetterSample>, char: String): Int = (if (WordLibrary.isSeveral(char)) forms().toWords(these, char) else library().relabel(these, char)).also { if (it > 0) libraryChanged() }

    /** Worker side. Word samples filed under [text] instead. */
    fun relabelWordSamples(these: List<dev.voidfemme.hone.core.WordSample>, text: String): Int = forms().relabel(these, text).also { if (it > 0) libraryChanged() }

    // ---------------- typing in your hand, look-alikes ----------------

    private var typedRow = 0

    /**
     * Worker side. [text] as words in your hand, letters [xHeight] tall leaning [slant],
     * in [color] and [width] ([Typing.words]); [mark] tags their strokes.
     */
    fun type(text: String, xHeight: Double, slant: Double, color: Int, width: Float, mark: Map<String, String> = emptyMap(), font: String? = null): Typing.Result {
        // each typed line's ink in a row of its own, far from anything written
        val baseY = -1.0e6 + (typedRow++ % 2000) * xHeight * 6
        // each typing a little different, unless you turned that off
        val vary = if (settings.getBoolean("typedVariation", true)) kotlin.random.Random(System.nanoTime()) else null
        // set in a typeface of the device's when asked; otherwise it fills in letters you haven't written
        return Typing.words(text, library(), words(), xHeight, slant, color, width, baseY, ::languageOf, mark + (if (font != null) mapOf(Tags.FONT to font) else emptyMap()), vary,
            glyphs = FontGlyphs.source(font ?: "serif"), fontOnly = font != null)
    }

    /** Worker side. What [char] is linked to. */
    fun lookAlikes(char: String): Set<String> = library().lookAlikes(char)

    /** Worker side. Links [a] and [b] as written the same way ([on]), or unlinks them. */
    fun setLookAlike(a: String, b: String, on: Boolean) {
        if (on) library().link(a, b) else library().unlink(a, b)
        libraryChanged()
    }

    private fun toStrokes(paths: List<List<Vec>>, w: WordGroup, key: String): List<InkStroke> {
        val proto = w.main.first()
        val pressure = w.main.flatMap { s -> s.points.map { it.pressure } }.average().toFloat()
        var t = proto.points.first().timeMs
        return paths.filter { it.size >= 2 }.map { path ->
            InkStroke(
                path.map { v -> InkPoint(v.x.toFloat(), v.y.toFloat(), pressure, 0f, 0f, t.also { t += 8 }) },
                proto.color, proto.width,
                tags = mapOf(Tags.SYNTHETIC to "1", NoteTags.REPAIR_OF to key),
            )
        }
    }

    companion object {
        /** Where an example comes from that was written in the letters' or words' own drawer. */
        const val BY_HAND = "hand"

        /** Changes whenever the strokes do (added, removed, moved, retagged). */
        fun fingerprint(strokes: List<InkStroke>): Long {
            var h = 1125899906842597L
            for (s in strokes) {
                h = 31 * h + s.id
                h = 31 * h + s.points.size
                h = 31 * h + s.tags.hashCode()
                s.points.firstOrNull()?.let { h = 31 * h + it.x.toRawBits(); h = 31 * h + it.y.toRawBits() }
                s.points.lastOrNull()?.let { h = 31 * h + it.x.toRawBits(); h = 31 * h + it.y.toRawBits() }
            }
            return h
        }

        @Volatile private var instance: Engine? = null
        fun get(context: Context): Engine = instance ?: synchronized(this) {
            instance ?: Engine(context.applicationContext).also { instance = it }
        }
    }
}

fun InkStroke.isSyntheticStroke() = tags[Tags.SYNTHETIC] == "1"
