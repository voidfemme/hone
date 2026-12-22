package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.SearchIndexFile
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.toPlainText
import dev.voidfemme.hone.core.withoutHidden
import java.io.File

/**
 * Finding a document by its title, its tags or its words. An index of every document is kept
 * between runs; only documents that changed since are read again.
 */
object DocSearch {
    /** One document found: a line of what matched, and when it was last changed. */
    class Hit(val id: String, val title: String, val tags: String, val snippet: String, val stamp: Long, val pinned: Boolean)

    /** What the search knows of one document. */
    class Entry(val id: String, val stamp: Long, val title: String, val tags: String, val text: String) {
        val lower = text.lowercase()
    }

    /** Words of a query, lowercase; every one must be somewhere in the document. */
    private fun terms(q: String) = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** 0 = no match; higher is better. Title beats tag beats body; a title that starts with the query beats one that contains it. */
    fun score(e: Entry, ts: List<String>): Int {
        if (ts.isEmpty()) return 1
        val title = e.title.lowercase()
        var total = 0
        for (t in ts) {
            val s = when {
                title.startsWith(t) -> 50
                title.contains(t) -> 30
                e.tags.contains(t) -> 20
                e.lower.contains(t) -> 10
                else -> return 0
            }
            total += s
        }
        return total
    }

    private fun snippet(e: Entry, ts: List<String>): String {
        val t = ts.firstOrNull { e.lower.contains(it) && !e.title.lowercase().contains(it) } ?: return ""
        val at = e.lower.indexOf(t)
        val a = (at - 24).coerceAtLeast(0)
        val b = (at + t.length + 40).coerceAtMost(e.text.length)
        return (if (a > 0) "…" else "") + e.text.substring(a, b).replace('\n', ' ') + (if (b < e.text.length) "…" else "")
    }

    /** The documents in [all] that match [query]: pinned first, then by how well they match, then newest. */
    fun rank(all: Collection<Entry>, query: String, pinned: Set<String>): List<Hit> {
        val ts = terms(query)
        return all.map { it to score(it, ts) }.filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Entry, Int>> { it.first.id in pinned }.thenByDescending { it.second }.thenByDescending { it.first.stamp })
            .map { (e, _) -> Hit(e.id, e.title, e.tags, snippet(e, ts), e.stamp, e.id in pinned) }
    }

    /**
     * Every document that matches [query] (all of them when it's empty). [open] is taken as it is
     * now, not from its file. [done] is called on the main thread, at once with what is already
     * known (complete = false) and again when every changed document has been read.
     */
    fun find(store: PageStore, cacheDir: File, open: Doc, pinned: Set<String>, query: String, done: (hits: List<Hit>, complete: Boolean) -> Unit) {
        if (known.isNotEmpty()) done(rank(known.values, query, pinned), false)
        DocIo.run({ update(store, File(cacheDir, "search-index.tsv"), open) }) { r ->
            done(rank((r.getOrNull() ?: known).values, query, pinned), true)
        }
    }

    /** Documents' thread. The index brought up to date, and saved when it changed. */
    fun update(store: PageStore, saved: File, open: Doc): Map<String, Entry> {
        if (known.isEmpty()) known = runCatching { SearchIndexFile.decode(saved.readText()) }.getOrDefault(emptyList())
            .associate { r -> r.id to Entry(r.id, r.stamp, r.title, r.tags, r.text) }
        val before = known
        val fresh = LinkedHashMap<String, Entry>()
        for (id in DocIo.ids(store)) {
            val stamp = store.docModified(id)
            val old = before[id]
            fresh[id] = if (id == open.id && open.paragraphs.isNotEmpty()) index(open, if (stamp > 0) stamp else System.currentTimeMillis())
            else if (old != null && old.stamp == stamp && id != open.id) old
            else index(DocIo.load(store, id), if (stamp > 0) stamp else System.currentTimeMillis())
        }
        // saved for next time when anything changed (the open document is always read again,
        // so this compares what it says, not which object)
        val same = fresh.size == before.size && fresh.all { (id, e) -> before[id]?.let { o -> o === e || (o.stamp == e.stamp && o.title == e.title && o.tags == e.tags && o.text == e.text) } == true }
        if (!same) runCatching {
            val tmp = File(saved.parentFile, saved.name + ".tmp")
            tmp.writeText(SearchIndexFile.encode(fresh.values.map { SearchIndexFile.Row(it.id, it.stamp, it.title, it.tags, it.text) }))
            if (!tmp.renameTo(saved)) { saved.delete(); tmp.renameTo(saved) }
        }
        known = fresh
        return fresh
    }

    private fun index(d: Doc, stamp: Long) = Entry(d.id, stamp, d.title(), d.allTags().joinToString(" ").lowercase(), d.title() + "\n" + d.meta.notes + "\n" + d.withoutHidden().toPlainText())   // hidden layers aren't searched

    @Volatile private var known: Map<String, Entry> = emptyMap()
}
