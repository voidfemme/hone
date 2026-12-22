package dev.voidfemme.hone

import android.content.Context
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocItem
import dev.voidfemme.hone.core.DocMeta
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.WordStyle

/**
 * The Hone notes: documents that come with the app (what changed, the questions, one page per
 * piece of work), written as typed words in a typeface, linked to each other and from the Index.
 *
 * They are text files in assets/notes. Each is made once, the first time the app starts after
 * it was added; one you have deleted stays deleted, one you edited is never written over, and
 * your own Index is only filled in if it is still empty.
 */
object HoneNotes {
    /** The pages, in the order the hub lists them. A new page added here appears on the next start. */
    val slugs = listOf(
        "hub", "changelog", "questions", "controls", "tray", "wiki", "tags", "typed", "tables", "text-editing", "fixed-drawings",
        "samples", "recognition", "analysis", "stylus", "apparatus", "apparatus-port", "bauhaus", "triage",
        "apparatus-clearance", "apparatus-tools", "cursor-everywhere", "select-all", "review-apparatus",
        "practice", "open-questions", "gears", "euclid", "euclid1", "euclid2", "euclid3",
    )
    const val HUB = "hub"
    /** The apparatus practice page: the tutorial band shows over it. */
    const val PRACTICE = "practice"
    /** The construction chapter a page belongs to, if it's one of theirs: its band shows over it. */
    fun chapterOf(docId: String): String? =
        dev.voidfemme.hone.core.apparatus.tutorial.Chapters.all.firstOrNull { id(it.id) == docId }?.id

    private const val FONT = "sans"
    private const val MAX_TRIES = 2

    fun id(slug: String) = "hone-notes-$slug"

    /** Whether some page is still to be made (and trying isn't given up on). */
    fun pending(prefs: Prefs, store: PageStore): Boolean =
        tries(prefs) < MAX_TRIES && (slugs.any { it !in prefs.notesMade } || !prefs.notesIndexDone)

    /**
     * Tries at making this set of pages. The count starts again when pages are added: it used to be
     * one count for ever, so after two starts with notes, pages added in a later build were never made.
     */
    private fun tries(prefs: Prefs): Int =
        if (prefs.sp.getInt(TRIED_FOR, -1) == slugs.hashCode()) prefs.notesTries else 0

    private const val TRIED_FOR = "notesTriedFor"

    /** Pages made after the hub was: the hub gets a line for each, at its end, so they can be found. */
    private const val ADDED_LATER = "notesLinkedLate"

    /** One line of a page, as plain words with the link each carries. */
    class Line(val level: Int, val words: List<Pair<String, String?>>)

    /** The page's title and lines, from its text. See assets/notes for the format. */
    fun parse(text: String): Pair<String?, List<Line>> {
        var title: String? = null
        val lines = ArrayList<Line>()
        for (raw in text.lines()) {
            val s = raw.trim()
            if (s.isEmpty()) continue
            if (s.startsWith("title:")) { title = s.removePrefix("title:").trim(); continue }
            val level = when { s.startsWith("## ") -> 2; s.startsWith("# ") -> 1; else -> 0 }
            val body = if (level > 0) s.substring(level + 1) else s
            lines.add(Line(level, words(body)))
        }
        return title to lines
    }

    private val linkRe = Regex("""\[\[([^|\]]+)\|([^\]]+)\]\]""")

    /** [body] split into words; the words inside [[slug|label]] carry a link to that page. */
    fun words(body: String): List<Pair<String, String?>> {
        val out = ArrayList<Pair<String, String?>>()
        var at = 0
        fun plain(t: String) = t.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { out.add(ascii(it) to null) }
        for (m in linkRe.findAll(body)) {
            plain(body.substring(at, m.range.first))
            val link = WordStyle.docLink(id(m.groupValues[1]))
            m.groupValues[2].split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { out.add(ascii(it) to link) }
            at = m.range.last + 1
        }
        plain(body.substring(at))
        return out
    }

    /** The typeface may lack a character; keep to plain ones. */
    private fun ascii(s: String) = s.map { c -> if (c.code in 33..126) c else '?' }.joinToString("")

    /** Worker side. [text] as a document called [docId]; null if its words couldn't be set. */
    private fun build(ctx: Context, engine: Engine, prefs: Prefs, docId: String, text: String): Doc? {
        val (title, lines) = parse(text)
        val xh = Ui.dp(ctx, prefs.docXhDp).toDouble()
        val width = Ui.dp(ctx, prefs.strokeWidthDp) * 0.7f
        val paras = ArrayList<Paragraph>()
        for (line in lines) {
            if (line.words.isEmpty()) continue
            val r = engine.type(line.words.joinToString(" ") { it.first }, xh, 0.0, Ui.theme.ink, width, font = FONT)
            if (r.missing.isNotEmpty() || r.words.size != line.words.size) continue
            val items: List<DocItem> = r.words.mapIndexed { i, w ->
                val link = line.words[i].second
                val head = if (i == 0) line.level else 0
                if (link == null && head == 0) w else w.copy(style = w.style.copy(link = link, heading = head))
            }
            // a gap above each heading, none inside a list
            paras.add(Paragraph(items, blank = if (line.level > 0 && paras.isNotEmpty()) 1 else 0))
        }
        if (paras.isEmpty()) return null
        return Doc.empty(docId).copy(paragraphs = paras, meta = DocMeta(title = title))
    }

    /**
     * Worker side. Makes the pages not made yet, then fills the Index if it is empty. [done] runs
     * on the screen thread, whatever happened.
     */
    fun seed(ctx: Context, engine: Engine, prefs: Prefs, done: () -> Unit) {
        val n = tries(prefs) + 1
        prefs.sp.edit().putInt(TRIED_FOR, slugs.hashCode()).apply()
        prefs.notesTries = n
        engine.run({
            val store = engine.store
            val hubWasMade = HUB in prefs.notesMade
            val madeNow = ArrayList<String>()
            for (slug in slugs) {
                if (slug in prefs.notesMade) continue
                val did = id(slug)
                // never write over a page that is already there
                if (did !in store.docIds()) {
                    val text = ctx.assets.open("notes/$slug.txt").bufferedReader().use { it.readText() }
                    val d = build(ctx, engine, prefs, did, text) ?: continue
                    store.saveDoc(d)
                    madeNow += slug
                }
                prefs.notesMade = prefs.notesMade + slug
            }
            // the hub was made by an earlier build, so it doesn't list these: add them at its end
            // (added to, never rewritten, in case you wrote on it)
            if (hubWasMade) linkFromHub(ctx, engine, prefs, madeNow.filter { it != HUB })
            if (!prefs.notesIndexDone && HUB in prefs.notesMade) {
                val saved = prefs.rootDoc
                val ids = DocIo.ids(store)
                val rootId = saved?.takeIf { it in ids }
                val line = "[[$HUB|Hone notes]] came with the app. They say what changed and what I need you to decide."
                val root = rootId?.let { store.loadDoc(it) }
                if (root == null || root.paragraphs.isEmpty()) {
                    val rid = rootId ?: DocIo.newId(store)
                    val base = root ?: Doc.empty(rid).copy(meta = DocMeta(title = "Index"))
                    val d = build(ctx, engine, prefs, rid, "title: ${base.meta.title ?: "Index"}\n$line")
                    if (d != null) {
                        store.saveDoc(d.copy(created = base.created))
                        prefs.rootDoc = rid
                        prefs.notesIndexDone = true
                    }
                } else prefs.notesIndexDone = true   // yours: left as it is
            }
        }, name = "notes.seed") { done() }
    }

    /** Worker side. A line at the end of the hub for each page in [added] that it doesn't link yet. */
    private fun linkFromHub(ctx: Context, engine: Engine, prefs: Prefs, added: List<String>) {
        val linked = prefs.sp.getStringSet(ADDED_LATER, emptySet()) ?: emptySet()
        val todo = added.filter { it !in linked }
        if (todo.isEmpty()) return
        val store = engine.store
        val hubId = id(HUB)
        if (hubId !in store.docIds()) return      // you deleted it: left deleted
        val hub = runCatching { store.loadDoc(hubId) }.getOrNull() ?: return
        val lines = todo.joinToString("\n") { slug ->
            val title = runCatching { ctx.assets.open("notes/$slug.txt").bufferedReader().use { parse(it.readText()).first } }.getOrNull() ?: slug
            "- [[$slug|$title]]"
        }
        val more = build(ctx, engine, prefs, hubId, "title: added\n## Added later\n$lines") ?: return
        store.saveDoc(hub.copy(paragraphs = hub.paragraphs + more.paragraphs.mapIndexed { i, p -> if (i == 0) p.copy(blank = 1) else p }))
        prefs.sp.edit().putStringSet(ADDED_LATER, linked + todo).apply()
    }
}
