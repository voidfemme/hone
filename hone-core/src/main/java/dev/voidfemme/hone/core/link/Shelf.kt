package dev.voidfemme.hone.core.link

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.wiki.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListMap

/** Hone's pages, for a wiki to be kept the same as. Every call may come from any thread. */
interface Pages {
    /** The pages of yours (not the ones Hone brings along). */
    fun ids(): List<String>
    fun exists(id: String) = id in ids()
    /** Another number whenever page [id] was changed. */
    fun stamp(id: String): Long
    fun load(id: String): Doc?
    /** What a page born here is called, as a file. */
    fun title(d: Doc): String
    fun newId(): String
    /** Puts [now] in place of [was], keeping a copy of how it was; no when the page has changed since (null: it is new). */
    fun put(was: Doc?, now: Doc): Boolean
    /** Off the shelf, where it can be brought back from. */
    fun remove(id: String)
    /** What makes words in a page; [file]: a picture the wiki sent, by its place in the wiki. */
    fun maker(settings: Map<String, String>, file: (String) -> Shelf.Pic?): Maker
    /** Drawing [f] as a picture (PNG). */
    fun picture(f: DocFigure): ByteArray?
}

/**
 * The wiki's folder as the tablet has it: a file for every page. It keeps, for each, the text it last had ([File]s in
 * [dir]), so that what nobody touched stays letter for letter, and tells no computer from another: each says what the
 * file was when it last had it.
 *
 * A look at every page can take minutes, and it waits for the screen when a page is on it. So nothing that the screen
 * asks ([page], [path], [isLeft], [leave]) may wait for a look to end: they go by what is known now.
 */
class Shelf(private val dir: File, private val pages: Pages) {
    /** [ink]: another word whenever one of the page's drawings is another, since its text can stay the same then. */
    class Entry(val id: String, val path: String, val stamp: Long, val hash: String, val age: Int, val left: Boolean, val ink: String = "")
    /** A picture the wiki sent: where the wiki has it, and here. */
    class Pic(val path: String, val file: File)
    sealed class Put {
        class Kept(val text: String, val hash: String) : Put()
        /** Both changed the same words. [here]: the tablet's version that this is about. */
        class Clash(val parts: List<Merge.Part>, val here: String) : Put()
    }

    private val texts = File(dir, "texts").apply { mkdirs() }
    private val files = File(dir, "files")
    private val book = File(dir, "wiki.json")
    private val entries = ConcurrentSkipListMap<String, Entry>()
    /** Pages just left out, or taken in again, that [entries] doesn't say yet. */
    private val leaving = ConcurrentHashMap<String, Boolean>()
    /** How the wiki writes, as its computer said. */
    @Volatile var settings: Map<String, String> = emptyMap(); private set
    private var age = 0

    init {
        runCatching {
            val m = Json.read(book.readText()) as Map<*, *>
            settings = (m["settings"] as Map<*, *>).entries.associate { it.key.toString() to it.value.toString() }
            age = (m["age"] as Double).toInt()
            for (e in m["pages"] as List<*>) (e as Map<*, *>).let { entries[it["id"] as String] = Entry(it["id"] as String, it["path"] as String, (it["stamp"] as String).toLong(), it["hash"] as String, (it["age"] as Double).toInt(), it["left"] == true, it["ink"] as? String ?: "") }
        }
    }
    private fun save() = write(book, Json.write(mapOf("settings" to settings, "age" to age, "pages" to entries.values.map { mapOf("id" to it.id, "path" to it.path, "stamp" to it.stamp.toString(), "hash" to it.hash, "age" to it.age, "left" to it.left, "ink" to it.ink) })))
    private fun write(f: File, s: String) { val t = File(f.path + ".new"); t.writeText(s); if (!t.renameTo(f)) { f.writeText(s); t.delete() } }

    @Synchronized fun settings(new: Map<String, String>) {
        if (new == settings) return
        // written another way, every page is another file: they are looked at again
        if (listOf("syntax", "ext", "signs", "dropped").any { new[it] != settings[it] }) age++
        settings = new; save()
    }

    private val ext get() = "." + (settings["ext"] ?: "md").trimStart('.')
    private fun byPath(p: String) = entries.values.firstOrNull { it.path == p }
    /** The page the wiki has at [path] (without its ending), if it's here. */
    fun page(path: String): String? = (byPath(path + ext) ?: entries.values.firstOrNull { it.path.equals(path + ext, true) })?.id?.takeIf { pages.exists(it) }
    fun path(id: String): String? = entries[id]?.path
    fun isLeft(id: String) = leaving[id] ?: (entries[id]?.left == true)
    /** Whether page [id] stays out of the wiki: its file there stays as it is. True at once; [later] does the part that may wait. */
    fun leave(id: String, out: Boolean, later: (() -> Unit) -> Unit = { it() }) {
        leaving[id] = out
        later { left(id) }
    }
    @Synchronized private fun left(id: String) {
        val out = leaving[id] ?: return   // done already, by one asked for before
        try { val e = entries[id] ?: named(id) ?: return; entries[id] = Entry(e.id, e.path, 0, "", e.age, out); save() } finally { leaving.remove(id, out) }
    }

    private fun style(path: String): Style {
        val at = path.substringBeforeLast('/', "")
        return Style(Syntax.of(settings["syntax"]), settings["signs"]?.takeIf { it.length > 1 } ?: " .oOX", settings["dropped"]?.firstOrNull() ?: '-') { t ->
            if (t.startsWith("#") || Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*").matches(t)) return@Style t
            val to = place(at, t.substringBefore('#').removeSuffix(ext)) ?: return@Style "wiki:$t"
            byPath(to + ext)?.let { WordStyle.docLink(it.id) } ?: "wiki:/$to"
        }
    }
    private fun names(path: String, id: String): Names {
        val at = path.substringBeforeLast('/', "")
        return Names({ l ->
            val doc = WordStyle.linkedDoc(l)
            when {
                doc != null -> entries[doc]?.let { from(at, it.path.removeSuffix(ext)) } ?: "hone:$doc"
                l.startsWith("wiki:/") -> from(at, l.removePrefix("wiki:/"))
                else -> l.removePrefix("wiki:")
            }
        }, { f -> from(at, f.strokes.firstNotNullOfOrNull { it.tags[WikiTags.FILE] } ?: ink(id, f)) })
    }

    /** Why a page can't be had, in [Pages.put]'s words: someone is writing on it. */
    class Busy : Exception("The page is being written on.")
    /** A page kept out of the wiki. */
    class Kept : Exception("This page is left out of the wiki, on the tablet.")

    private fun now(e: Entry): Pair<Doc, WikiPage>? {
        val d = pages.load(e.id) ?: return null
        val t = File(texts, "${e.id}.txt").takeIf { it.isFile }?.readText(); val s = File(texts, "${e.id}.seen").takeIf { it.isFile }?.readText()
        return d to WikiPage.of(d, style(e.path), names(e.path, e.id), t, s)
    }
    private fun keep(e: Entry, stamp: Long, d: Doc, text: String): Entry {
        write(File(texts, "${e.id}.txt"), text); write(File(texts, "${e.id}.seen"), WikiPage.plainly(d, style(e.path), names(e.path, e.id), text))
        return Entry(e.id, e.path, stamp, hash(text), age, e.left, ink(e.id, d)).also { entries[e.id] = it }
    }

    /** A place of its own for a page born on the tablet, or for one given another name there. */
    private fun named(id: String): Entry? {
        val d = pages.load(id) ?: return null
        val e = entries[id]
        val name = clean((if (e != null) d.meta.title else null)?.takeIf { it.isNotBlank() } ?: if (e != null) return e else pages.title(d))
        val folder = if (e == null) "Hone" else e.path.substringBeforeLast('/', "")
        if (e != null && e.path.substringAfterLast('/').removeSuffix(ext) == name) return e
        fun full(n: String) = (if (folder.isEmpty()) "" else "$folder/") + n + ext
        var n = 1; while (entries.values.any { it.id != id && it.path.equals(full(if (n == 1) name else "$name $n"), true) }) n++
        val p = full(if (n == 1) name else "$name $n")
        if (e != null && e.path == p) return e
        if (e != null) { rename(e, p); return entries[id] }
        return Entry(id, p, 0, "", 0, false).also { entries[id] = it }
    }

    /** Page [e] is at [to] from now on, and what linked to it links to it there: in the wiki's own letters, everything else as it was. */
    private fun rename(e: Entry, to: String) {
        val a = e.path.substringBeforeLast('/', ""); val b = to.substringBeforeLast('/', "")
        val texts = ArrayList<Triple<Entry, Pair<Doc, WikiPage>, String>>()
        for (o in entries.values.toList()) {
            if (isLeft(o.id) || !File(this.texts, "${o.id}.txt").isFile || !pages.exists(o.id)) continue
            val own = o.id == e.id; val at = o.path.substringBeforeLast('/', "")
            if (own && a == b) continue
            val (d, p) = now(o) ?: continue
            val ink = p.doc.words.any { WordStyle.linkedDoc(it.style.link ?: "") == e.id && it.main.none { s -> WikiTags.BY in s.tags } }
            val new = WikiText.relink(p.text, style(o.path), ink) { t ->
                if (t.startsWith("#") || Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*").matches(t)) return@relink null
                val name = t.substringBefore('#'); val said = name.endsWith(ext)
                val was = place(at, name.removeSuffix(ext)) ?: return@relink null
                val hit = was + ext == e.path
                if (!hit && !own) return@relink null
                val goes = if (hit) to.removeSuffix(ext) else was
                (if (t.startsWith("/")) "/$goes" else from(if (own) b else at, goes)) + (if (said) ext else "") + t.removePrefix(name)
            }
            if (new != p.text) texts.add(Triple(o, d to p, new))
        }
        entries[e.id] = Entry(e.id, to, 0, "", 0, e.left); age++
        for ((o, dp, new) in texts) {
            val now = entries[o.id]!!; val (d, p) = dp
            val doc = WikiRead.read(p, new, style(now.path), pages.maker(settings) { t -> picture(place(now.path.substringBeforeLast('/', ""), t)) }).doc
            // someone writing on it just now: its links are put right the next time it is looked at
            if (pages.put(d, doc)) keep(now, pages.stamp(o.id), doc, new)
        }
    }

    /** Every page, with the text of the ones that changed since the last look worked out anew. [step]: how many are done, of how many. */
    @Synchronized fun list(step: (Int, Int) -> Unit = { _, _ -> }): List<Entry> {
        val ids = pages.ids(); val here = ids.toSet()
        for (gone in entries.keys.filter { it !in here }) { entries.remove(gone); File(texts, "$gone.txt").delete(); File(texts, "$gone.seen").delete() }
        val stamps = ids.associateWith { pages.stamp(it) }
        val before = age
        for (id in ids) if (entries[id].let { it == null || it.stamp != stamps[id] }) named(id)
        if (age != before) for (id in ids) named(id)
        ids.forEachIndexed { n, id ->
            val e = entries[id] ?: return@forEachIndexed
            if (!isLeft(id) && (e.stamp != stamps[id] || e.age != age)) { now(e)?.let { (d, p) -> keep(e, stamps[id]!!, d, p.text) }; if (n % 50 == 49) save() }
            step(n + 1, ids.size)
        }
        save()
        return entries.values.toList()
    }

    /** Page [path]'s text, and the drawings it shows: where the wiki has each, and what tells one version from another. */
    @Synchronized fun text(path: String): Pair<String, Map<String, String>>? {
        val e = byPath(path) ?: return null; val s = pages.stamp(e.id)
        if (isLeft(e.id)) throw Kept()
        val (d, p) = now(e) ?: return null
        keep(e, s, d, p.text); save()
        val figs = p.blocks.indices.mapNotNull { p.ref(it).figure }.filter { f -> f.strokes.none { WikiTags.FILE in it.tags } }
        return p.text to figs.associate { ink(e.id, it) to version(it) }
    }

    /**
     * The wiki's [path] says [text] now, where it said [base] when it last came from here (null: it never did). What was
     * changed here since stays; [picks] settles words changed on both, if the page still says [here].
     */
    @Synchronized fun put(path: String, base: String?, text: String, picks: List<Merge.Pick> = emptyList(), here: String? = null): Put {
        require(place("", path) == path && path.endsWith(ext)) { "Not a page of this wiki: $path" }
        repeat(5) {
            val e = byPath(path)?.takeIf { pages.exists(it.id) }
            if (e != null && isLeft(e.id)) throw Kept()
            val style = style(path); val make = pages.maker(settings) { t -> picture(place(path.substringBeforeLast('/', ""), t)) }
            if (e == null) {
                val id = pages.newId(); val none = Doc.empty(id)
                val name = path.substringAfterLast('/').removeSuffix(ext)
                val d = WikiRead.read(WikiPage.of(none, style, names(path, id)), text, style, make).doc.let { it.copy(meta = it.meta.copy(title = name)) }
                if (!pages.put(null, d)) return@repeat
                val new = Entry(id, path, 0, "", age, false); entries[id] = new
                val s = keep(new, pages.stamp(id), d, text); save()
                return Put.Kept(text, s.hash)
            }
            val (d, p) = now(e) ?: return@repeat
            val parts = Merge.parts(base ?: p.text, p.text, text).let { if (base == null && p.text != text) listOf(Merge.Part.Clash("", p.text, text)) else it }
            val clash = parts.any { it is Merge.Part.Clash }
            if (clash && (here != hash(p.text) || Merge.text(parts, picks) == null)) return Put.Clash(parts, hash(p.text))
            val out = Merge.text(parts, picks)!!
            val new = if (out == p.text) d else WikiRead.read(p, out, style, make).doc
            if (new !== d && !pages.put(d, new)) return@repeat
            val k = keep(e, pages.stamp(e.id), new, out); save()
            return Put.Kept(out, k.hash)
        }
        throw Busy()
    }

    /** The wiki threw [path] away, when it said [hash]: gone here too, unless it was changed here since. */
    @Synchronized fun remove(path: String, hash: String): Boolean {
        val e = byPath(path) ?: return true
        if (isLeft(e.id)) return false
        if (now(e)?.second?.text?.let { hash(it) } != hash) return false
        pages.remove(e.id); entries.remove(e.id); File(texts, "${e.id}.txt").delete(); File(texts, "${e.id}.seen").delete(); save()
        return true
    }

    /** The wiki calls [from] [to] now. */
    @Synchronized fun move(from: String, to: String): Boolean {
        require(place("", to) == to && to.endsWith(ext)) { "Not a page of this wiki: $to" }
        val e = byPath(from) ?: return false
        if (byPath(to) != null) return false
        val d = pages.load(e.id) ?: return false
        if (!pages.put(d, d.copy(meta = d.meta.copy(title = to.substringAfterLast('/').removeSuffix(ext))))) throw Busy()
        rename(e, to); save()
        return true
    }

    // ---------- pictures ----------

    /** A picture of the wiki's, kept for the pages that show it. */
    @Synchronized fun file(path: String, bytes: ByteArray) {
        require(place("", path) == path) { "Not in this wiki: $path" }
        File(files, path).apply { parentFile?.mkdirs() }.writeBytes(bytes)
    }
    private fun picture(path: String?): Pic? = path?.let { Pic(it, File(files, it)) }?.takeIf { it.file.isFile }

    /** The drawing the wiki has at [path], as it is now. */
    @Synchronized fun drawing(path: String): ByteArray? {
        val id = path.substringAfterLast('/').removeSuffix(".png").toLongOrNull() ?: return null
        val of = path.substringBeforeLast('/').substringAfterLast('/')
        val d = pages.load(of) ?: return null
        return (d.paragraphs.flatMap { it.items } + d.boxes.flatMap { it.items }).firstOrNull { it.id == id && it is DocFigure }?.let { pages.picture(it as DocFigure) }
    }
    private fun ink(id: String, d: Doc) = (d.paragraphs.flatMap { it.items } + d.boxes.flatMap { it.items }).filterIsInstance<DocFigure>().filter { f -> f.strokes.none { WikiTags.FILE in it.tags } }
        .let { l -> if (l.isEmpty()) "" else hash(l.joinToString { ink(id, it) + " " + version(it) }).take(16) }
    private fun ink(id: String, f: DocFigure) = ".hone/ink/$id/${f.id}.png"
    private fun version(f: DocFigure) = hash(f.strokes.joinToString { "${it.id} ${it.points.size} ${it.extent.joinToString()}" })

    companion object {
        fun hash(s: String) = Papers.hex(Papers.sha256(s.toByteArray()))
        /** [name] as a file can have it. */
        fun clean(name: String) = name.replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|#\\[\\]]+"), " ").replace(Regex("\\s+"), " ").trim(' ', '.').take(60).trim().ifEmpty { "Untitled" }
        /** Where [to] is for a page in [folder], from the wiki's top; null when it's outside. */
        fun place(folder: String, to: String): String? {
            val out = ArrayList<String>(); if (!to.startsWith("/")) out.addAll(folder.split('/').filter { it.isNotEmpty() })
            for (p in to.split('/')) when (p) { "", "." -> Unit; ".." -> if (out.isEmpty()) return null else out.removeAt(out.lastIndex); else -> out.add(p) }
            return out.joinToString("/").ifEmpty { null }
        }
        /** How a page in [folder] calls [path]. */
        fun from(folder: String, path: String): String {
            val a = folder.split('/').filter { it.isNotEmpty() }; val b = path.split('/')
            var n = 0; while (n < a.size && n < b.size - 1 && a[n] == b[n]) n++
            return "../".repeat(a.size - n) + b.drop(n).joinToString("/")
        }
    }
}
