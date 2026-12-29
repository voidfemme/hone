package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.headings
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.unreadStarts
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What lists of documents need of each one (name, headings, links, tags, how many to-dos), kept so that
 * finding what to link to, what links here, and what a list gathers from, doesn't read every document in full each time. A document is read again
 * only when its file has changed. Used on the documents' thread only.
 */
object DocBriefs {
    class Link(val target: String, val word: Long, val said: String)
    class Brief(val stamp: Long, val title: String, val heads: List<Pair<Long, String>>, val links: List<Link>,
                /** To-dos open and ticked, and lines whose start isn't read, so whether they are to-dos isn't known. */
                val open: Int = 0, val ticked: Int = 0, val unread: Int = 0, val tags: List<String> = emptyList())

    private var kept: HashMap<String, Brief>? = null

    /** Every document in [ids] with its brief, in order. */
    fun all(store: PageStore, cacheDir: File, ids: List<String>): List<Pair<String, Brief>> {
        val file = File(cacheDir, "doc-briefs-3.json")   // 2: links on drawings too; 3: to-dos and tags
        val map = kept ?: read(file).also { kept = it }
        var changed = false
        val out = ids.map { id ->
            val stamp = store.docModified(id)
            val old = map[id]
            id to if (old != null && stamp > 0 && old.stamp == stamp) old else {
                changed = true
                of(DocIo.load(store, id), stamp).also { map[id] = it }
            }
        }
        if (map.keys.retainAll(ids.toHashSet())) changed = true
        if (changed) runCatching { write(file, map) }
        return out
    }

    /** The documents [d] links to. */
    fun linksOf(d: Doc): Set<String> = links(d).mapTo(HashSet()) { it.target }
    private fun links(d: Doc) = d.words.mapNotNull { w -> WordStyle.linkedDoc(w.style.link)?.let { Link(it, w.id, w.text?.text ?: "…") } } +
        d.items.filterIsInstance<DocFigure>().mapNotNull { f -> WordStyle.linkedDoc(f.link)?.let { Link(it, f.id, if (f.imageFile != null) "a picture" else "a drawing") } }

    private fun of(d: Doc, stamp: Long) = Brief(stamp, d.title(), d.headings().map { it.first.id to it.text },
        links(d), d.everyTodo().count { !it.checked }, d.everyTodo().count { it.checked }, d.unreadStarts(), d.allTags())

    private fun write(file: File, map: Map<String, Brief>) {
        val root = JSONObject()
        for ((id, b) in map) root.put(id, JSONObject().put("stamp", b.stamp).put("title", b.title)
            .put("heads", JSONArray().also { a -> for ((w, t) in b.heads) a.put(JSONArray().put(w).put(t)) })
            .put("links", JSONArray().also { a -> for (l in b.links) a.put(JSONArray().put(l.target).put(l.word).put(l.said)) })
            .put("open", b.open).put("ticked", b.ticked).put("unread", b.unread).put("tags", JSONArray(b.tags)))
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private fun read(file: File): HashMap<String, Brief> = runCatching {
        val root = JSONObject(file.readText())
        val out = HashMap<String, Brief>()
        for (id in root.keys()) {
            val o = root.getJSONObject(id)
            val heads = o.getJSONArray("heads")
            val links = o.getJSONArray("links")
            out[id] = Brief(o.getLong("stamp"), o.getString("title"),
                (0 until heads.length()).map { heads.getJSONArray(it).let { h -> h.getLong(0) to h.getString(1) } },
                (0 until links.length()).map { links.getJSONArray(it).let { l -> Link(l.getString(0), l.getLong(1), l.getString(2)) } },
                o.getInt("open"), o.getInt("ticked"), o.getInt("unread"), o.getJSONArray("tags").let { t -> (0 until t.length()).map { t.getString(it) } })
        }
        out
    }.getOrDefault(HashMap())
}
