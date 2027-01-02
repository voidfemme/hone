package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocBox
import dev.voidfemme.hone.core.DocTable
import dev.voidfemme.hone.core.TableGrid
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.DocItem
import dev.voidfemme.hone.core.DocMeta
import dev.voidfemme.hone.core.withLayersNormalized
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.LetterLibrary
import dev.voidfemme.hone.core.Line
import dev.voidfemme.hone.core.LineMetrics
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.WordText
import dev.voidfemme.hone.core.Vocabulary
import dev.voidfemme.hone.core.Wrap
import dev.voidfemme.hone.core.StyleHistory
import dev.voidfemme.hone.core.WordLibrary
import dev.voidfemme.hone.core.InkCodec
import dev.voidfemme.hone.core.Packed
import dev.voidfemme.hone.core.Reading
import dev.voidfemme.hone.core.SafeFile
import dev.voidfemme.hone.core.inked
import dev.voidfemme.ink.InkJson
import dev.voidfemme.ink.InkStroke
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Extra stroke tags the app uses (hone-core's are in [dev.voidfemme.hone.core.Tags]). */
object NoteTags {
    /**
     * On original ink replaced by a repair: the key of the word that was repaired.
     * Raw view still shows it; clean view hides it; undoing the repair clears it.
     */
    const val HIDDEN = "hidden"
    /** On synthetic strokes: the key of the word they repaired, so a repair can be undone. */
    const val REPAIR_OF = "repairOf"
    /** On a stroke you drew onto a word afterwards (a dot, a cross, punctuation): when, in ms. */
    const val ADDED = "added"
    /** On a mark the app added around words: the mark, "(" or "»". Unwrap takes these off. */
    const val WRAP = "wrap"
}

fun InkStroke.isHidden() = tags.containsKey(NoteTags.HIDDEN)

/** What's known about a word's text (now kept in the handwriting core, with the documents). */
typealias WordInfo = dev.voidfemme.hone.core.WordText

/** One page: raw strokes (the truth) and what's known about its words. */
class Page(val id: String, val created: Long) {
    val strokes = ArrayList<InkStroke>()
    /** By [dev.voidfemme.hone.core.WordGroup.key]. */
    val words = HashMap<String, WordInfo>()

    fun replace(stroke: InkStroke) {
        val i = strokes.indexOfFirst { it.id == stroke.id }
        if (i >= 0) strokes[i] = stroke
    }
}

/**
 * Files under the app's private folder:
 *   docs/<id>.json       one document each: paragraphs of words (each with its ink as
 *                        written and its line measurements), drawings and free blocks
 *   pages/<id>.json      the old free-form pages, kept untouched after converting
 *   library.tsv          every letter sample (see LetterLibrary)
 *   words.tsv            whole-word samples (see WordLibrary)
 *   words-aside.tsv      what older versions kept as whole words and no longer are (numbers, words whose punctuation can't be cut off), set aside: nothing reads them
 *   style-history.tsv    your measured style per page
 * All plain text, so `adb pull` and a script can read them.
 */
class PageStore(root: File, /** Whether documents, checkpoints and words.tsv are written gzipped. */ val compress: () -> Boolean = { true },
                /** Whether old daily checkpoints are thinned by age (see Thinning). */ val thin: () -> Boolean = { false },
                /** Whether each word's encoded ink is kept for the next save: not for who saves one page after another. */ private val keepsInk: Boolean = true) {
    private val base = root
    private val pagesDir = File(root, "pages").apply { mkdirs() }
    private val docsDir = File(root, "docs").apply { mkdirs() }
    private val libraryFile = File(root, "library.tsv")
    private val historyFile = File(root, "style-history.tsv")
    private val wordsFile = File(root, "words.tsv")
    private val lookAlikesFile = File(root, "lookalikes.tsv")
    private val vocabFile = File(root, "vocab.tsv")
    /** What the recognizer read and what you corrected it to, counted (see Misreads). */
    private val misreadsFile = File(root, "misreads.tsv")

    init { for (d in listOf(root, docsDir, pagesDir)) SafeFile.sweep(d) }

    /** What went wrong with a file and what was done about it, for the page to say once. */
    val news = java.util.concurrent.ConcurrentLinkedQueue<String>()

    private fun sparesDir() = File(base, "spare")
    /**
     * What [read] makes of [f], or null where there is none yet. A file that can't be read is put
     * aside (never written over) and the copy from a day or so before is used, or null again:
     * one bad file must not stop every page from being read and tidied.
     */
    private fun <T : Any> learned(f: File, what: String, read: (File) -> T): T? {
        if (!f.isFile) return null
        fun whole(x: File): T? = try { if (x.length() == 0L) null else read(x) } catch (e: Exception) { if (!damage(e)) throw e; android.util.Log.e("HONE_STORE", "${x.name} can't be read", e); null }
        whole(f)?.let { return it }
        val aside = File(File(base, "damaged").apply { mkdirs() }, "${f.name}.${System.currentTimeMillis()}")
        if (!f.renameTo(aside)) SafeFile.copy(f, aside)
        val spare = File(sparesDir(), f.name)
        val then = if (spare.isFile) whole(spare) else null
        if (then != null) SafeFile.copy(spare, f)
        news.add(if (then != null) "The file of $what was damaged, so the copy from ${day(spare.lastModified())} is used." else "The file of $what was damaged, so it starts again. The damaged file is kept.")
        return then
    }
    private fun day(at: Long) = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(at))
    /** Whether [e] says that the file itself is broken, rather than that it couldn't be got at now. */
    private fun damage(e: Throwable) = e is org.json.JSONException || e is java.util.zip.ZipException || e is java.io.EOFException || e is RuntimeException

    /** Writes [f], one of the files of what Hone has learned. As it was is kept too, once a day. */
    private fun keep(f: File, text: String, packed: Boolean = false) {
        val spare = File(sparesDir(), f.name)
        if (f.length() > 0 && System.currentTimeMillis() - spare.lastModified() > 20 * 3_600_000L) runCatching { SafeFile.copy(f, spare) }
        val t = text.ifEmpty { "\n" }   // nothing in it is not the same as a file cut off at the start
        if (packed) Packed.write(f, t, compress()) else SafeFile.write(f, t)
    }
    /** Return marks you drew as samples, as shapes (see Gestures.shape), one per line. */
    private val returnsFile = File(root, "returns.tsv")
    /** The last laid-out document of each page, from an early version. Safe to delete. */
    /** Where an early version kept finished layouts; no longer used, cleared on converting. */
    private val docCacheDir = File(root, "doc-cache")


    fun pageIds(): List<String> =
        pagesDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().map { it.name.removeSuffix(".json") }.sorted()

    fun newPageId(): String = "page-%06d".format((pageIds().mapNotNull { it.removePrefix("page-").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    fun load(id: String): Page {
        val f = File(pagesDir, "$id.json")
        val page = Page(id, System.currentTimeMillis())
        if (!f.isFile) return page
        val root = JSONObject(f.readText())
        val p = Page(id, root.optLong("created", f.lastModified()))
        p.strokes.addAll(InkJson.decode(root.getJSONObject("ink").toString()))
        val words = root.optJSONArray("words") ?: JSONArray()
        for (i in 0 until words.length()) {
            val w = words.getJSONObject(i)
            p.words[w.getString("key")] = WordInfo(
                if (w.isNull("text")) null else w.getString("text"),
                if (w.isNull("lang")) null else w.getString("lang"),
                w.optDouble("score", 0.0),
                w.optBoolean("confirmed", false),
            )
        }
        return p
    }

    fun save(page: Page) {
        val words = JSONArray()
        for ((k, w) in page.words) words.put(JSONObject().apply {
            put("key", k)
            put("text", w.text ?: JSONObject.NULL)
            put("lang", w.language ?: JSONObject.NULL)
            put("score", w.score)
            put("confirmed", w.confirmed)
        })
        val root = JSONObject()
            .put("format", "voidfemme-hone-page")
            .put("version", 1)
            .put("id", page.id)
            .put("created", page.created)
            .put("ink", JSONObject(InkJson.encode(page.strokes)))
            .put("words", words)
        SafeFile.write(File(pagesDir, "${page.id}.json"), root.toString())
    }

    fun delete(id: String) { File(pagesDir, "$id.json").delete(); File(docCacheDir, "$id.json").delete() }

    fun loadLibrary(): LetterLibrary = (learned(libraryFile, "your letters") { LetterLibrary.fromTsv(it.readText()) } ?: LetterLibrary()).also { lib ->
        learned(lookAlikesFile, "letters you write alike") { lib.loadLookAlikes(it.readText()) }
    }
    fun saveLibrary(lib: LetterLibrary) {
        keep(libraryFile, lib.toTsv())
        // letters you write the same way (kept apart, so older builds just don't see them)
        if (lib.lookAlikePairs().isNotEmpty() || lookAlikesFile.isFile) keep(lookAlikesFile, lib.lookAlikesTsv())
    }

    fun loadWords(): WordLibrary = learned(wordsFile, "your words") { f ->
        val text = Packed.read(f)
        setAside(WordLibrary.oddLines(text))
        WordLibrary.fromTsv(text)
    } ?: WordLibrary()
    private val asideFile = File(root, "words-aside.tsv")
    private fun aside() = learned(asideFile, "words set aside") { f -> Packed.read(f).lines().filter { it.isNotBlank() } } ?: emptyList()
    /** The lines of words.tsv that aren't words, as it stands. They are set aside already. */
    fun oddWords(): List<String> = if (wordsFile.isFile) WordLibrary.oddLines(Packed.read(wordsFile)) else emptyList()
    /** [lines] have become words after all. */
    fun notAside(lines: Collection<String>) = synchronized(PageStore::class.java) { val had = aside(); val left = had - lines.toSet(); if (left.size < had.size) writeAside(left) }
    private fun writeAside(l: List<String>) { if (l.isEmpty()) asideFile.delete() else Packed.write(asideFile, l.joinToString("") { it + "\n" }, compress()) }
    /** What isn't a word: its ink is put by before the next [saveWords] leaves it out. The page's and the wiki's thread may both come here. */
    private fun setAside(lines: List<String>) {
        if (lines.isEmpty()) return
        synchronized(PageStore::class.java) {
            val had = aside(); val all = (had + lines).distinct()
            if (all.size > had.size) writeAside(all)
        }
    }
    /** Worker side. For when everything learned is forgotten. */
    fun forgetAside() { for (f in listOf(asideFile, libraryFile, lookAlikesFile, wordsFile)) { f.delete(); File(sparesDir(), f.name).delete() } }
    fun saveWords(w: WordLibrary) = keep(wordsFile, w.toTsv(), packed = true)

    /** Adds one line to another file of the corpus folder (files/corpus/[name]). */
    fun appendCorpusFile(name: String, line: String) {
        val dir = File(base, "corpus").apply { mkdirs() }
        File(dir, name).appendText(line.replace('\n', ' ') + "\n")
    }

    /** The samples corpus (files/corpus/samples.jsonl), a line per accepted sample line, oldest first. */
    fun corpusLines(): List<String> = File(File(base, "corpus"), "samples.jsonl").let { f -> if (f.isFile) f.readLines().filter { it.isNotBlank() } else emptyList() }

    /** Adds one line to the samples corpus (files/corpus/samples.jsonl). */
    fun appendCorpus(line: String) {
        val dir = File(base, "corpus").apply { mkdirs() }
        File(dir, "samples.jsonl").appendText(line.replace('\n', ' ') + "\n")
    }

    /** Your vocabulary (words and word pairs you write), or null before there is one. */
    fun loadVocabulary(): Vocabulary? = learned(vocabFile, "your vocabulary") { Vocabulary.fromTsv(it.readText()) }
    fun saveVocabulary(v: Vocabulary) = keep(vocabFile, v.toTsv())

    /** Your misreads (see [dev.voidfemme.hone.core.Misreads]), or null before there are any. */
    fun loadMisreads(): dev.voidfemme.hone.core.Misreads? = learned(misreadsFile, "your corrections") { dev.voidfemme.hone.core.Misreads.fromTsv(it.readText()) }
    fun saveMisreads(m: dev.voidfemme.hone.core.Misreads) = keep(misreadsFile, m.toTsv())

    fun loadReturns(): List<List<dev.voidfemme.hone.core.Vec>> = if (!returnsFile.isFile) emptyList() else
        returnsFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            line.split(';').mapNotNull { p -> p.split(',').takeIf { it.size == 2 }?.let { (x, y) -> x.toDoubleOrNull()?.let { a -> y.toDoubleOrNull()?.let { b -> dev.voidfemme.hone.core.Vec(a, b) } } } }
        }.filter { it.size >= 4 }

    fun saveReturns(shapes: List<List<dev.voidfemme.hone.core.Vec>>) = SafeFile.write(returnsFile, buildString {
        appendLine("# return marks: x,y;x,y;... (box from 0 to 1)")
        for (s in shapes) { LetterLibrary.appendPath(this, s); append('\n') }
    })

    fun loadHistory(): StyleHistory = learned(historyFile, "your style") { StyleHistory.fromTsv(it.readText()) } ?: StyleHistory()
    fun saveHistory(h: StyleHistory) = keep(historyFile, h.toTsv())

    // ---------------- documents ----------------

    fun docIds(): List<String> =
        docsDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().map { it.name.removeSuffix(".json") }.sorted()

    /** Whether [id]'s file is there. Asked of the file itself: a list of the folder made while a file is being replaced can miss it. */
    fun hasDoc(id: String): Boolean = File(docsDir, "$id.json").isFile

    fun newDocId(): String = "doc-%06d".format((docIds().mapNotNull { it.removePrefix("doc-").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    fun loadDoc(id: String): Doc {
        val f = File(docsDir, "$id.json")
        if (!f.isFile) return Doc.empty(id)
        return loadDocFile(f)
    }

    /**
     * [id]'s document, and where its file is damaged the newest checkpoint of it that isn't:
     * the damaged file is kept in files/damaged, and what happened is in [news].
     */
    fun loadOrRescue(id: String): Doc = try { loadDoc(id) } catch (e: Exception) {
        if (!damage(e)) throw e
        val good = checkpoints(id).firstNotNullOfOrNull { c -> runCatching { loadCheckpoint(c, id) }.getOrNull()?.let { c to it } } ?: throw e
        val f = File(docsDir, "$id.json")
        SafeFile.copy(f, File(File(base, "damaged").apply { mkdirs() }, "$id.${System.currentTimeMillis()}.json"))
        saveDoc(good.second)
        android.util.Log.e("HONE_STORE", "$id can't be read", e)
        news.add("This page's file was damaged, so this is its copy from ${day(good.first.at)}. The damaged file is kept.")
        good.second
    }

    /** The document saved in [f], wherever that is. */
    fun readDoc(f: File): Doc = loadDocFile(f)

    private fun loadDocFile(f: File, id: String = f.name.removeSuffix(".json")): Doc {
        val root = Perf.part("read") { JSONObject(dev.voidfemme.hone.core.Packed.read(f)) }
        val paras = root.getJSONArray("paragraphs")
        val boxes = root.optJSONArray("boxes") ?: JSONArray()
        return Doc(
            id, root.optLong("created", f.lastModified()),
            (0 until paras.length()).map { i -> paras.getJSONObject(i).let { o -> Paragraph(items(o.getJSONArray("items")), o.optInt("blank", 0), o.optInt("indent", 0), o.optLong("frame", 0L)) } }.filter { it.items.isNotEmpty() },
            (0 until boxes.length()).map { i ->
                val b = boxes.getJSONObject(i)
                DocBox(b.getLong("id"), items(b.getJSONArray("items")), b.getDouble("x"), b.getDouble("y"), b.getDouble("width"), b.optBoolean("wrapText", true), b.optInt("page", 0),
                    b.optInt("layer", dev.voidfemme.hone.core.Layers.DRAWINGS), b.optInt("z", 0))
            },
            root.optJSONObject("meta")?.let { m ->
                val tags = m.optJSONArray("tags")
                DocMeta(
                    if (m.isNull("title")) null else m.optString("title"),
                    if (tags == null) emptyList() else (0 until tags.length()).map { tags.getString(it) },
                    m.optString("notes", ""),
                    m.optJSONArray("head")?.let { items(it).filterIsInstance<DocWord>() } ?: emptyList(),
                    if (m.isNull("page")) null else dev.voidfemme.hone.core.PageSetup.decode(m.optString("page", "")),
                    // layers, bottom first (absent: Text and Drawings)
                    dev.voidfemme.hone.core.Layers.decode(if (m.isNull("layers")) null else m.optString("layers", "")),
                    // values its controls set, by name
                    dev.voidfemme.hone.core.PageValues.decode(if (m.isNull("values")) null else m.optString("values", "")),
                    // the letter size the drawings' sizes are true at (absent: saved before it was kept)
                    if (m.has("drawnAt")) dev.voidfemme.hone.core.DrawnAt(m.getDouble("drawnAt"), m.optDouble("letters", 0.0), m.optBoolean("onPaper", false)) else null,
                )
            } ?: DocMeta(),
            (root.optJSONArray("frames") ?: JSONArray()).let { fs ->
                (0 until fs.length()).map { i ->
                    val f = fs.getJSONObject(i)
                    dev.voidfemme.hone.core.DocFrame(f.getLong("id"), f.optInt("page", 0), f.getDouble("x"), f.getDouble("y"), f.getDouble("width"),
                        f.optInt("layer", dev.voidfemme.hone.core.Layers.TEXT), f.optInt("z", 0))
                }
            },
            // sliders, switches and the like placed on it
            dev.voidfemme.hone.core.ControlCodec.decode(if (root.isNull("controls")) null else root.optString("controls", "")),
            dev.voidfemme.hone.core.KeptLines.decode(if (root.isNull("kept")) null else root.optString("kept", "")),
            dev.voidfemme.hone.core.apparatus.PageMarks.decode(if (root.isNull("marks")) null else root.optString("marks", "")),
        ).withLayersNormalized()
            .let { d -> dev.voidfemme.hone.core.TypedText.refresh(d) { FontGlyphs.source(it) } }
    }

    /** When [id] was last written (ms), or 0. */
    fun docModified(id: String): Long = File(docsDir, "$id.json").lastModified()

    // ---------------- small pictures of documents ----------------

    private val thumbsDir = File(base, "thumbs")

    /** The cached picture of [id] as it was at [stamp] (its file's time), if there is one. */
    fun thumb(id: String, stamp: Long): File = File(thumbsDir.apply { mkdirs() }, "$id-$stamp-z.png")   // -z: zoomed to the writing

    /** Whether [id] is saved with its ink spelled out point by point (before the packed format). */
    fun isOldFormat(id: String): Boolean = runCatching {
        dev.voidfemme.hone.core.Packed.head(File(docsDir, "$id.json"), 160).contains("\"version\":1,")
    }.getOrDefault(false)

    /** Forgets every cached picture of [id] (an older one goes when a newer is made). */
    fun deleteThumb(id: String) { thumbsDir.listFiles { f -> f.name.startsWith("$id-") }?.forEach { it.delete() } }

    /**
     * Writes [doc]. Built as text in one pass (building JSON objects first and printing them
     * went over every ink point three times, and on a full page took seconds). Each word's
     * encoded ink is kept until that word's ink changes, so most saves only write it out.
     * Safe to call off the screen thread: a document never changes once made.
     */
    fun saveDoc(doc: Doc) {
        val sb = StringBuilder(64 * 1024)
        Perf.part("encode") {
            sb.append("{\"format\":\"voidfemme-hone-doc\",\"version\":2,\"id\":"); str(sb, doc.id)
            sb.append(",\"created\":").append(doc.created).append(",\"paragraphs\":[")
            doc.paragraphs.forEachIndexed { i, p ->
                if (i > 0) sb.append(',')
                sb.append("{\"items\":"); items(sb, p.items)
                if (p.blank > 0) sb.append(",\"blank\":").append(p.blank)
                if (p.indent > 0) sb.append(",\"indent\":").append(p.indent)
                if (p.frame != 0L) sb.append(",\"frame\":").append(p.frame)
                sb.append('}')
            }
            sb.append("],\"boxes\":[")
            doc.boxes.forEachIndexed { i, b ->
                if (i > 0) sb.append(',')
                sb.append("{\"id\":").append(b.id).append(",\"x\":").append(fin(b.x)).append(",\"y\":").append(fin(b.y))
                    .append(",\"width\":").append(fin(b.width)).append(",\"wrapText\":").append(b.wrapText)
                if (b.page != 0) sb.append(",\"page\":").append(b.page)
                if (b.layer != dev.voidfemme.hone.core.Layers.DRAWINGS) sb.append(",\"layer\":").append(b.layer)
                if (b.z != 0) sb.append(",\"z\":").append(b.z)
                sb.append(",\"items\":")
                items(sb, b.items); sb.append('}')
            }
            sb.append("]")
            // page layout: its boxes of text, where they sit on the pages
            if (doc.frames.isNotEmpty()) {
                sb.append(",\"frames\":[")
                doc.frames.forEachIndexed { i, f ->
                    if (i > 0) sb.append(',')
                    sb.append("{\"id\":").append(f.id).append(",\"page\":").append(f.page).append(",\"x\":").append(fin(f.x))
                        .append(",\"y\":").append(fin(f.y)).append(",\"width\":").append(fin(f.width))
                    if (f.layer != dev.voidfemme.hone.core.Layers.TEXT) sb.append(",\"layer\":").append(f.layer)
                    if (f.z != 0) sb.append(",\"z\":").append(f.z)
                    sb.append('}')
                }
                sb.append("]")
            }
            // sliders, switches and the like placed on it (one a line)
            if (doc.controls.isNotEmpty()) { sb.append(",\"controls\":"); str(sb, dev.voidfemme.hone.core.ControlCodec.encode(doc.controls)) }
            // construction lines kept with it (absent: none)
            if (doc.kept.isNotEmpty()) { sb.append(",\"kept\":"); str(sb, dev.voidfemme.hone.core.KeptLines.encode(doc.kept)) }
            if (doc.marks.isNotEmpty()) { sb.append(",\"marks\":"); str(sb, dev.voidfemme.hone.core.apparatus.PageMarks.encode(doc.marks)) }
            // what you've said about it: title, tags, notes
            val m = doc.meta
            sb.append(",\"meta\":{\"title\":"); str(sb, m.title)
            sb.append(",\"tags\":[")
            m.tags.forEachIndexed { i, t -> if (i > 0) sb.append(','); str(sb, t) }
            sb.append("],\"notes\":"); str(sb, m.notes)
            // the tags you wrote by hand
            if (m.head.isNotEmpty()) { sb.append(",\"head\":"); items(sb, m.head) }
            // laid out on pages: the paper (absent: it flows)
            m.page?.let { sb.append(",\"page\":"); str(sb, it.encode()) }
            // layers, bottom first (absent: the usual Text and Drawings)
            if (m.layers.isNotEmpty()) { sb.append(",\"layers\":"); str(sb, dev.voidfemme.hone.core.Layers.encode(m.layers)) }
            // values its controls set (absent: none)
            if (m.values.isNotEmpty()) { sb.append(",\"values\":"); str(sb, dev.voidfemme.hone.core.PageValues.encode(m.values)) }
            m.drawnAt?.let { sb.append(",\"drawnAt\":").append(it.x).append(",\"letters\":").append(it.letters).append(",\"onPaper\":").append(it.paper) }
            sb.append("}}")
        }
        Perf.current()?.put("bytes", sb.length)
        Perf.part("write") { dev.voidfemme.hone.core.Packed.write(File(docsDir, "${doc.id}.json"), sb.toString(), compress()) }
        // forget words that are gone
        if (inkCache.size > doc.words.size + 64) {
            val live = doc.items.mapTo(HashSet()) { it.id }
            inkCache.keys.retainAll(live)
        }
    }

    private class EncodedInk(val strokes: List<InkStroke>, val json: String)
    /** Each item's ink as JSON, by item id and kind ("main", "minor", "repaired", "figure"). */
    private val inkCache = java.util.concurrent.ConcurrentHashMap<Long, MutableMap<String, EncodedInk>>()

    /** Packed (see InkCodec), as a JSON string: a tenth of the size of spelled-out points, and quick to read. */
    private fun inkJson(id: Long, kind: String, strokes: List<InkStroke>): String {
        if (!keepsInk) return "\"" + InkCodec.encode(strokes) + "\""
        val forItem = inkCache.getOrPut(id) { java.util.concurrent.ConcurrentHashMap() }
        forItem[kind]?.let { if (it.strokes === strokes) return it.json }
        val json = Perf.part("encode_ink") { "\"" + InkCodec.encode(strokes) + "\"" }
        forItem[kind] = EncodedInk(strokes, json)
        return json
    }

    private fun items(sb: StringBuilder, list: List<DocItem>) {
        sb.append('[')
        var first = true
        for (item in list) {
            if (item is DocBox) continue   // boxes are saved at the top level
            if (!first) sb.append(',')
            first = false
            when (item) {
                is DocWord -> {
                    val m = item.metrics
                    sb.append("{\"type\":\"word\",\"id\":").append(item.id)
                    sb.append(",\"ink\":").append(inkJson(item.id, "main", item.main))
                    sb.append(",\"minor\":").append(inkJson(item.id, "minor", item.minor))
                    sb.append(",\"baseline\":[").append(fin(m.baseline.slope)).append(',').append(fin(m.baseline.intercept)).append(']')
                    sb.append(",\"xHeight\":").append(fin(m.xHeight)).append(",\"slant\":").append(fin(m.slant))
                    sb.append(",\"confident\":").append(m.confident).append(",\"size\":").append(fin(item.size))
                    item.repaired?.let {
                        sb.append(",\"repaired\":").append(inkJson(item.id, "repaired", it)).append(",\"repairKeepsMarks\":").append(item.repairKeepsMarks)
                    }
                    item.checked?.let { sb.append(",\"checked\":").append(it) }
                    item.box?.let { sb.append(",\"box\":"); str(sb, it.sign.toString()) }
                    item.firstRead?.let { sb.append(",\"firstRead\":"); str(sb, it) }
                    if (!item.style.plain) { sb.append(",\"style\":"); style(sb, item.style) }
                    item.text?.let { t ->
                        sb.append(",\"text\":{\"text\":"); str(sb, t.text)
                        sb.append(",\"lang\":"); str(sb, t.language)
                        sb.append(",\"score\":").append(fin(t.score)).append(",\"confirmed\":").append(t.confirmed)
                        if (t.unsure) sb.append(",\"unsure\":true")
                        // what the recognizer offered: [text, language, rank], best first
                        if (t.alts.isNotEmpty()) {
                            sb.append(",\"alts\":[")
                            t.alts.forEachIndexed { k, r ->
                                if (k > 0) sb.append(',')
                                sb.append('['); str(sb, r.text); sb.append(','); str(sb, r.language); sb.append(',').append(r.rank).append(']')
                            }
                            sb.append(']')
                        }
                        sb.append('}')
                    }
                    sb.append('}')
                }
                is DocFigure -> {
                    sb.append("{\"type\":\"figure\",\"id\":").append(item.id)
                    sb.append(",\"ink\":").append(inkJson(item.id, "figure", item.strokes))
                    sb.append(",\"wrap\":"); str(sb, item.wrap.tag)
                    sb.append(",\"scale\":").append(fin(item.scale))
                    item.link?.let { sb.append(",\"link\":"); str(sb, it) }
                    if (item.live.isNotEmpty()) {
                        sb.append(",\"live\":[")
                        item.live.forEachIndexed { k, l ->
                            sb.append(if (k > 0) ",{" else "{").append("\"frames\":[")
                            l.frames.forEachIndexed { n, f -> if (n > 0) sb.append(','); sb.append(inkJson(item.id, "frame ${l.part} $n", f)) }
                            sb.append(']')
                            l.part?.let { sb.append(",\"part\":"); str(sb, it) }
                            l.follow?.let { sb.append(",\"follow\":"); str(sb, it.write()) }
                            if (l.frames.isNotEmpty()) { sb.append(",\"plays\":"); str(sb, l.turning.write()) }
                            sb.append('}')
                        }
                        sb.append(']')
                    }
                    sb.append('}')
                }
                is DocTable -> {
                    // a table: your lines, the grid they make, and each cell's words
                    sb.append("{\"type\":\"table\",\"id\":").append(item.id)
                    sb.append(",\"ink\":").append(inkJson(item.id, "table", item.lines))
                    sb.append(",\"cols\":[").append(item.grid.cols.joinToString(",") { fin(it).toString() }).append(']')
                    sb.append(",\"rows\":[").append(item.grid.rows.joinToString(",") { fin(it).toString() }).append(']')
                    if (item.align.isNotEmpty()) sb.append(",\"align\":[").append(item.align.joinToString(",")).append(']')
                    sb.append(",\"xHeight\":").append(fin(item.xHeight)).append(",\"cells\":[")
                    item.cells.forEachIndexed { k, c -> if (k > 0) sb.append(','); items(sb, c) }
                    sb.append("]}")
                }
                is DocBox -> Unit
            }
        }
        sb.append(']')
    }

    /** A JSON string (or null), escaped. */
    private fun str(sb: StringBuilder, v: String?) {
        if (v == null) { sb.append("null"); return }
        sb.append('"')
        for (c in v) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' || c == '\u2028' || c == '\u2029' -> sb.append("\\u").append(Integer.toHexString(c.code).padStart(4, '0'))
            else -> sb.append(c)
        }
        sb.append('"')
    }

    fun deleteDoc(id: String) = File(docsDir, "$id.json").delete()

    // ---------------- deleted documents, kept a while ----------------

    private val goneDir = File(root, "deleted")

    /** A deleted document still kept: its file is named for when it was deleted. */
    data class Gone(val id: String, val at: Long, val file: File)

    fun discarded(): List<Gone> = goneDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
        val p = f.name.removeSuffix(".json").split('@'); p.getOrNull(1)?.toLongOrNull()?.let { Gone(p[0], it, f) }
    }.sortedByDescending { it.at }

    /** [id] taken off the shelf and kept. An empty one that was never saved just goes. */
    fun discardDoc(id: String, now: Long = System.currentTimeMillis()) {
        val f = File(docsDir, "$id.json"); if (!f.isFile) return
        goneDir.mkdirs()
        discarded().filter { it.id == id }.forEach { it.file.delete() }
        f.renameTo(File(goneDir, "$id@$now.json"))
    }
    fun restoreDoc(id: String) { discarded().firstOrNull { it.id == id }?.let { it.file.renameTo(File(docsDir, "$id.json")) } }
    /** For good: the document and its checkpoints. */
    fun forgetDoc(id: String) { discarded().filter { it.id == id }.forEach { it.file.delete() }; if (!File(docsDir, "$id.json").isFile) deleteCheckpoints(id) }
    fun forgetOld(days: Int, now: Long = System.currentTimeMillis()) = discarded().filter { now - it.at > days * 86_400_000L }.forEach { forgetDoc(it.id) }
    fun loadGone(g: Gone): Doc = loadDocFile(g.file)

    // ---------------- where each document lies on the map ----------------

    private val placesFile = File(root, "map.tsv")
    fun loadPlaces(): Map<String, dev.voidfemme.hone.core.MapPlaces.Cell> = if (placesFile.isFile) dev.voidfemme.hone.core.MapPlaces.decode(placesFile.readText()) else emptyMap()
    fun savePlaces(at: Map<String, dev.voidfemme.hone.core.MapPlaces.Cell>) = SafeFile.write(placesFile, dev.voidfemme.hone.core.MapPlaces.encode(at))

    // ---------------- pictures ----------------

    private val imagesDir = File(root, "images")

    /** Where a picture's file lives. */
    fun imageFile(name: String) = File(imagesDir, name)

    /** A picture copied in from [input] (its [ext] the file type): its new file's name. */
    fun addImage(input: java.io.InputStream, ext: String): String {
        imagesDir.mkdirs()
        val name = java.util.UUID.randomUUID().toString().take(12) + "." + ext
        SafeFile.copy(input, File(imagesDir, name))
        return name
    }

    // ---------------- checkpoints: saved copies of a document to go back to ----------------

    private val checkpointsDir = File(root, "checkpoints")

    /** A saved copy of a document: when, and its file. [note]: what it was for ("before restoring"). */
    data class Checkpoint(val docId: String, val at: Long, val file: File, val note: String)

    /** [docId]'s checkpoints, newest first. */
    fun checkpoints(docId: String): List<Checkpoint> =
        File(checkpointsDir, docId).listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            val parts = f.name.removeSuffix(".json").split('_', limit = 2)
            parts[0].toLongOrNull()?.let { Checkpoint(docId, it, f, parts.getOrNull(1)?.replace('-', ' ') ?: "") }
        }.sortedByDescending { it.at }

    /**
     * The document as it's saved now, copied as a checkpoint (the file itself, so it opens
     * exactly as it was). Keeps the newest [keep]. Null if it hasn't been saved yet.
     */
    fun saveCheckpoint(docId: String, note: String = "", keep: Int = 40): Checkpoint? {
        val src = File(docsDir, "$docId.json")
        if (!src.isFile) return null
        val dir = File(checkpointsDir, docId).apply { mkdirs() }
        val at = System.currentTimeMillis()
        val tag = note.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30)
        val f = File(dir, if (tag.isEmpty()) "$at.json" else "${at}_$tag.json")
        SafeFile.copy(src, f)
        checkpoints(docId).drop(keep).forEach { it.file.delete() }
        thinCheckpoints(docId)
        return Checkpoint(docId, at, f, note)
    }

    /** A checkpoint opened as a document (with [asId] as its id). */
    fun loadCheckpoint(c: Checkpoint, asId: String): Doc = loadDocFile(c.file, asId)

    /** Documents and checkpoints not yet in the form the compress-files setting asks for. */
    fun unpackedFiles(): List<File> {
        val on = compress()
        val all = docsDir.listFiles().orEmpty().toList() + checkpointsDir.listFiles().orEmpty().flatMap { it.listFiles().orEmpty().toList() }
        return all.filter { it.name.endsWith(".json") && !it.name.startsWith(".") && runCatching { dev.voidfemme.hone.core.Packed.isGzip(it) != on }.getOrDefault(false) }
    }

    fun repack(f: File) = dev.voidfemme.hone.core.Packed.convert(f, compress())

    /** Drops old daily copies, if asked to. Ones saved by hand or before restoring always stay. */
    fun thinCheckpoints(docId: String) {
        if (!thin()) return
        val daily = checkpoints(docId).filter { it.note == "daily" }
        val gone = dev.voidfemme.hone.core.Thinning.drop(daily.map { it.at }, System.currentTimeMillis())
        daily.filter { it.at in gone }.forEach { it.file.delete() }
    }

    fun thinAllCheckpoints() = checkpointsDir.listFiles().orEmpty().forEach { thinCheckpoints(it.name) }

    fun deleteCheckpoints(docId: String) { File(checkpointsDir, docId).deleteRecursively() }

    /**
     * The first time, turns every old page into a document (paragraphs found the way an early
     * version found them). The pages themselves stay as they were. Returns how many.
     */
    fun convertPages(): Int {
        if (docIds().isNotEmpty()) return 0
        docCacheDir.deleteRecursively()
        var n = 0
        for (pid in pageIds()) {
            val page = load(pid)
            val visible = page.strokes.filter { !it.isHidden() }
            val doc = Doc.fromPage(pid.replace("page-", "doc-"), page.created, visible) { key -> page.words[key] }
            saveDoc(doc)
            n++
        }
        return n
    }

    /** JSON can't hold NaN or infinity; a broken measurement saves as 0 rather than failing the save. */
    private fun fin(d: Double) = if (d.isFinite()) d else 0.0
    /** Ink as saved: packed (a string), or spelled out (an object, from files before the packed format). */
    private fun strokes(o: Any?): List<InkStroke> = when (o) {
        is String -> InkCodec.decode(o).inked()
        is JSONObject -> InkJson.decode(o.toString()).inked()
        else -> emptyList()
    }.let { thinFont(it) }

    /**
     * Words set in a typeface used to be saved with a point every few pixels: a long typed page
     * ran the phone out of memory. Those strokes are thinned as they are read (within half a pixel).
     */
    private fun thinFont(list: List<InkStroke>): List<InkStroke> {
        if (list.none { it.points.size >= 24 && it.tags[dev.voidfemme.hone.core.Tags.FONT] != null }) return list
        return list.map { st ->
            if (st.points.size < 24 || st.tags[dev.voidfemme.hone.core.Tags.FONT] == null || dev.voidfemme.hone.core.TypedText.FACE in st.tags) st
            else InkStroke(thin(st.points, 0.5f), st.color, st.width, st.id, st.tags)
        }
    }

    private fun thin(pts: List<dev.voidfemme.ink.InkPoint>, eps: Float): List<dev.voidfemme.ink.InkPoint> {
        val keep = BooleanArray(pts.size)
        keep[0] = true; keep[pts.lastIndex] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, pts.lastIndex))
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var far = -1; var fd = eps
            val dx = pts[b].x - pts[a].x; val dy = pts[b].y - pts[a].y
            val len = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            for (i in a + 1 until b) {
                val d = if (len < 1e-6f) Math.hypot((pts[i].x - pts[a].x).toDouble(), (pts[i].y - pts[a].y).toDouble()).toFloat()
                    else Math.abs(dy * (pts[i].x - pts[a].x) - dx * (pts[i].y - pts[a].y)) / len
                if (d > fd) { fd = d; far = i }
            }
            if (far >= 0) { keep[far] = true; stack.addLast(intArrayOf(a, far)); stack.addLast(intArrayOf(far, b)) }
        }
        return pts.filterIndexed { i, _ -> keep[i] }
    }

    private fun wordText(o: JSONObject): WordText {
        val alts = o.optJSONArray("alts")?.let { a ->
            (0 until a.length()).mapNotNull { k -> a.optJSONArray(k)?.let { r -> Reading(r.optString(0), r.optString(1), r.optInt(2)) } }
        }.orEmpty()
        return WordText(if (o.isNull("text")) null else o.getString("text"), if (o.isNull("lang")) null else o.getString("lang"),
            o.optDouble("score", 0.0), o.optBoolean("confirmed", false), o.optBoolean("unsure", false), alts)
    }

    /** Only what's set; older builds ignore the field and show the words plain. */
    private fun style(sb: StringBuilder, s: WordStyle) {
        sb.append('{')
        var n = 0
        fun key(k: String) { if (n++ > 0) sb.append(','); sb.append('"').append(k).append("\":") }
        if (s.bold) { key("b"); sb.append(1) }
        if (s.italic) { key("i"); sb.append(1) }
        if (s.underline) { key("u"); sb.append(1) }
        if (s.strike) { key("s"); sb.append(1) }
        s.ink?.let { key("ink"); sb.append(it) }
        s.highlight?.let { key("hl"); sb.append(it) }
        s.link?.let { key("link"); str(sb, it) }
        if (s.quote) { key("q"); sb.append(1) }
        if (s.notHeading) { key("nh"); sb.append(1) }
        if (s.heading > 0) { key("h"); sb.append(s.heading) }
        sb.append('}')
    }

    private fun style(o: JSONObject) = WordStyle(
        bold = o.optInt("b") == 1, italic = o.optInt("i") == 1, underline = o.optInt("u") == 1, strike = o.optInt("s") == 1,
        ink = if (o.has("ink")) o.optInt("ink") else null, highlight = if (o.has("hl")) o.optInt("hl") else null,
        link = if (o.has("link") && !o.isNull("link")) o.optString("link") else null,
        quote = o.optInt("q") == 1, notHeading = o.optInt("nh") == 1, heading = o.optInt("h"),
    )

    private fun items(a: JSONArray): List<DocItem> = (0 until a.length()).mapNotNull { i ->
        val o = a.getJSONObject(i)
        when (o.optString("type")) {
            "word" -> {
                val b = o.getJSONArray("baseline")
                val t = o.optJSONObject("text")
                DocWord(
                    o.getLong("id"), strokes(o.opt("ink")), strokes(o.opt("minor")),
                    LineMetrics(Line(b.getDouble(0), b.getDouble(1)), o.getDouble("xHeight"), o.getDouble("slant"), o.optBoolean("confident", true)),
                    t?.let { wordText(it) },
                    o.optDouble("size", 1.0),
                    o.opt("repaired")?.takeIf { it != JSONObject.NULL }?.let { strokes(it) },
                    o.optBoolean("repairKeepsMarks", true),
                    if (o.has("checked")) o.optBoolean("checked", false) else null,
                    if (o.isNull("firstRead")) null else o.optString("firstRead"),
                    o.optJSONObject("style")?.let { style(it) } ?: WordStyle.NONE,
                    o.optString("box").singleOrNull()?.let { dev.voidfemme.hone.core.BoxState.of(it) },
                )
            }
            "figure" -> DocFigure(o.getLong("id"), strokes(o.opt("ink")), Wrap.of(o.optString("wrap")), o.optDouble("scale", 1.0),
                if (o.isNull("link")) null else o.optString("link").takeIf { it.isNotEmpty() },
                o.optJSONArray("live")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { l ->
                    val fs = l.optJSONArray("frames") ?: JSONArray()
                    dev.voidfemme.hone.core.Live(if (l.isNull("part")) null else l.optString("part"), dev.voidfemme.hone.core.Follow.read(if (l.isNull("follow")) null else l.optString("follow")), (0 until fs.length()).map { strokes(fs.get(it)) },
                        dev.voidfemme.hone.core.Turning.read(if (l.isNull("plays")) null else l.optString("plays")))
                }.filter { !it.isNothing } }.orEmpty())
            "table" -> {
                fun nums(a: JSONArray) = (0 until a.length()).map { a.getDouble(it) }
                val grid = TableGrid(nums(o.getJSONArray("cols")), nums(o.getJSONArray("rows")))
                val cs = o.optJSONArray("cells") ?: JSONArray()
                val cells = (0 until grid.cellCount).map { k -> cs.optJSONArray(k)?.let { items(it) } ?: emptyList() }
                if (grid.columns < 1 || grid.rowCount < 1) null
                else DocTable(o.getLong("id"), strokes(o.opt("ink")), grid, cells, o.optDouble("xHeight", 30.0),
                    o.optJSONArray("align")?.let { al -> (0 until al.length()).map { al.getInt(it) } } ?: emptyList())
            }
            else -> null
        }
    }
}
