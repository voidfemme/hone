package dev.voidfemme.notebook

import dev.voidfemme.hand.Doc
import dev.voidfemme.hand.DocBox
import dev.voidfemme.hand.DocFigure
import dev.voidfemme.hand.DocItem
import dev.voidfemme.hand.DocMeta
import dev.voidfemme.hand.DocWord
import dev.voidfemme.hand.LetterLibrary
import dev.voidfemme.hand.Line
import dev.voidfemme.hand.LineMetrics
import dev.voidfemme.hand.Paragraph
import dev.voidfemme.hand.WordText
import dev.voidfemme.hand.Vocabulary
import dev.voidfemme.hand.Wrap
import dev.voidfemme.hand.StyleHistory
import dev.voidfemme.hand.WordLibrary
import dev.voidfemme.hand.InkCodec
import dev.voidfemme.hand.Reading
import dev.voidfemme.ink.InkJson
import dev.voidfemme.ink.InkStroke
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Extra stroke tags the notebook uses (the handwriting module's are in [dev.voidfemme.hand.Tags]). */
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
}

fun InkStroke.isHidden() = tags.containsKey(NoteTags.HIDDEN)

/** What's known about a word's text (now kept in the handwriting core, with the documents). */
typealias WordInfo = dev.voidfemme.hand.WordText

/** One page: raw strokes (the truth) and what's known about its words. */
class Page(val id: String, val created: Long) {
    val strokes = ArrayList<InkStroke>()
    /** By [dev.voidfemme.hand.WordGroup.key]. */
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
 *   style-history.tsv    your measured style per page
 * All plain text, so `adb pull` and a script can read them.
 */
class PageStore(root: File) {
    private val base = root
    private val pagesDir = File(root, "pages").apply { mkdirs() }
    private val docsDir = File(root, "docs").apply { mkdirs() }
    private val libraryFile = File(root, "library.tsv")
    private val historyFile = File(root, "style-history.tsv")
    private val wordsFile = File(root, "words.tsv")
    private val vocabFile = File(root, "vocab.tsv")
    /** The last laid-out document of each page, so Doc view opens instantly. Safe to delete. */
    /** Where the old Doc view kept its finished layouts; no longer used, cleared on converting. */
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
            .put("format", "voidfemme-notebook-page")
            .put("version", 1)
            .put("id", page.id)
            .put("created", page.created)
            .put("ink", JSONObject(InkJson.encode(page.strokes)))
            .put("words", words)
        atomicWrite(File(pagesDir, "${page.id}.json"), root.toString())
    }

    fun delete(id: String) { File(pagesDir, "$id.json").delete(); File(docCacheDir, "$id.json").delete() }

    fun loadLibrary(): LetterLibrary = if (libraryFile.isFile) LetterLibrary.fromTsv(libraryFile.readText()) else LetterLibrary()
    fun saveLibrary(lib: LetterLibrary) = atomicWrite(libraryFile, lib.toTsv())

    fun loadWords(): WordLibrary = if (wordsFile.isFile) WordLibrary.fromTsv(wordsFile.readText()) else WordLibrary()
    fun saveWords(w: WordLibrary) = atomicWrite(wordsFile, w.toTsv())

    /** Adds one line to the samples corpus (files/corpus/samples.jsonl). */
    fun appendCorpus(line: String) {
        val dir = File(base, "corpus").apply { mkdirs() }
        File(dir, "samples.jsonl").appendText(line.replace('\n', ' ') + "\n")
    }

    /** Your vocabulary (words and word pairs you write), or null before there is one. */
    fun loadVocabulary(): Vocabulary? = if (vocabFile.isFile) Vocabulary.fromTsv(vocabFile.readText()) else null
    fun saveVocabulary(v: Vocabulary) = atomicWrite(vocabFile, v.toTsv())

    fun loadHistory(): StyleHistory = if (historyFile.isFile) StyleHistory.fromTsv(historyFile.readText()) else StyleHistory()
    fun saveHistory(h: StyleHistory) = atomicWrite(historyFile, h.toTsv())

    /** Write to a temp file then rename, so a crash mid-save never leaves half a page. */
    private fun atomicWrite(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    // ---------------- documents ----------------

    fun docIds(): List<String> =
        docsDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().map { it.name.removeSuffix(".json") }.sorted()

    fun newDocId(): String = "doc-%06d".format((docIds().mapNotNull { it.removePrefix("doc-").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    fun loadDoc(id: String): Doc {
        val f = File(docsDir, "$id.json")
        if (!f.isFile) return Doc.empty(id)
        val root = Perf.part("read") { JSONObject(f.readText()) }
        val paras = root.getJSONArray("paragraphs")
        val boxes = root.optJSONArray("boxes") ?: JSONArray()
        return Doc(
            id, root.optLong("created", f.lastModified()),
            (0 until paras.length()).map { i -> Paragraph(items(paras.getJSONObject(i).getJSONArray("items"))) }.filter { it.items.isNotEmpty() },
            (0 until boxes.length()).map { i ->
                val b = boxes.getJSONObject(i)
                DocBox(b.getLong("id"), items(b.getJSONArray("items")), b.getDouble("x"), b.getDouble("y"), b.getDouble("width"), b.optBoolean("wrapText", true))
            },
            root.optJSONObject("meta")?.let { m ->
                val tags = m.optJSONArray("tags")
                DocMeta(
                    if (m.isNull("title")) null else m.optString("title"),
                    if (tags == null) emptyList() else (0 until tags.length()).map { tags.getString(it) },
                    m.optString("notes", ""),
                )
            } ?: DocMeta(),
        )
    }

    /** When [id] was last written (ms), or 0. */
    fun docModified(id: String): Long = File(docsDir, "$id.json").lastModified()

    // ---------------- thumbnails for the home page ----------------

    private val thumbsDir = File(base, "thumbs")

    /** The cached picture of [id] as it was at [stamp] (its file's time), if there is one. */
    fun thumb(id: String, stamp: Long): File = File(thumbsDir.apply { mkdirs() }, "$id-$stamp.png")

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
            sb.append("{\"format\":\"voidfemme-notebook-doc\",\"version\":2,\"id\":"); str(sb, doc.id)
            sb.append(",\"created\":").append(doc.created).append(",\"paragraphs\":[")
            doc.paragraphs.forEachIndexed { i, p ->
                if (i > 0) sb.append(',')
                sb.append("{\"items\":"); items(sb, p.items); sb.append('}')
            }
            sb.append("],\"boxes\":[")
            doc.boxes.forEachIndexed { i, b ->
                if (i > 0) sb.append(',')
                sb.append("{\"id\":").append(b.id).append(",\"x\":").append(fin(b.x)).append(",\"y\":").append(fin(b.y))
                    .append(",\"width\":").append(fin(b.width)).append(",\"wrapText\":").append(b.wrapText).append(",\"items\":")
                items(sb, b.items); sb.append('}')
            }
            sb.append("]")
            // what you've said about it: title, tags, notes
            val m = doc.meta
            sb.append(",\"meta\":{\"title\":"); str(sb, m.title)
            sb.append(",\"tags\":[")
            m.tags.forEachIndexed { i, t -> if (i > 0) sb.append(','); str(sb, t) }
            sb.append("],\"notes\":"); str(sb, m.notes)
            sb.append("}}")
        }
        Perf.current()?.put("bytes", sb.length)
        Perf.part("write") { atomicWrite(File(docsDir, "${doc.id}.json"), sb.toString()) }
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
                    sb.append(",\"scale\":").append(fin(item.scale)).append('}')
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

    /**
     * The first time, turns every old page into a document (paragraphs found the way Doc
     * view found them). The pages themselves stay as they were. Returns how many.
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
        is String -> InkCodec.decode(o)
        is JSONObject -> InkJson.decode(o.toString())
        else -> emptyList()
    }

    private fun wordText(o: JSONObject): WordText {
        val alts = o.optJSONArray("alts")?.let { a ->
            (0 until a.length()).mapNotNull { k -> a.optJSONArray(k)?.let { r -> Reading(r.optString(0), r.optString(1), r.optInt(2)) } }
        }.orEmpty()
        return WordText(if (o.isNull("text")) null else o.getString("text"), if (o.isNull("lang")) null else o.getString("lang"),
            o.optDouble("score", 0.0), o.optBoolean("confirmed", false), o.optBoolean("unsure", false), alts)
    }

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
                )
            }
            "figure" -> DocFigure(o.getLong("id"), strokes(o.opt("ink")), Wrap.of(o.optString("wrap")), o.optDouble("scale", 1.0))
            else -> null
        }
    }
}
