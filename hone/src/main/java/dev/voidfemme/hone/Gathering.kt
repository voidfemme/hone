package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.GatherSpec
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.Todo
import dev.voidfemme.hone.core.WordFrame
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.changesLocked
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.gathers
import dev.voidfemme.hone.core.ticked
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.withGathered
import dev.voidfemme.ink.InkStroke

/**
 * What the open page's gathered lists found (core Gather.kt), and that laid out under their sentences.
 * Pages are read on the documents' thread and their writing tidied on the engine's; nothing here is saved.
 */
class Gathering(private val page: HonePage, private val engine: Engine, private val shown: () -> Unit) {
    /** One to-do found: [doc] null is the open page. */
    private class Item(val doc: String?, val todo: Todo, val usual: Double)
    private class Source(val id: String, val title: String, val items: List<Item>)
    private class Found(val sources: List<Source>, val unread: Int, /** Boxes ticked, and all, on each page it looks at, whether or not the list shows them. */ val boxes: Map<String, Pair<Int, Int>>)

    /** What a spot in a list does: a box ticks, words and titles go where they came from. */
    sealed class Spot {
        class Box(val doc: String?, val box: Long, val checked: Boolean) : Spot()
        class Go(val doc: String?, val word: Long?) : Spot()
        object Rest : Spot()
    }
    /** The open page as laid out: [doc] with the lists filled, ink and frames of theirs to show, and what each thing in them does. */
    class Filled(val doc: Doc, val ink: Map<Long, InkStroke>, val frames: Map<String, WordFrame>, val spots: Map<String, Spot>)

    /** Goes up whenever a list would look different with the page itself unchanged. */
    var version = 0
        private set
    private var asked: Set<GatherSpec> = emptySet()
    private var found: Map<GatherSpec, Found> = emptyMap()
    private var typed: Map<String, List<DocWord>> = emptyMap()
    private var tidy: Map<Long, InkStroke> = emptyMap()
    private var tidyFrames: Map<String, WordFrame> = emptyMap()
    private var round = 0
    private var openings = 0
    /** Ticked or not by you while this page is open, whatever was read before: by page and box, since a page made from a checkpoint has the same boxes. */
    private val ticks = HashMap<Pair<String, Long>, Boolean>()
    /** Shown since the page was opened: a box you tick stays where it is, faint, until you come back. */
    private val kept = HashSet<Triple<GatherSpec, String?, Long>>()

    /** Another page is open. */
    fun opened() { round++; openings++; asked = emptySet(); found = emptyMap(); ticks.clear(); kept.clear(); copies.clear(); inks.clear(); filled = null; version++ }

    /** Looks again when the lists on [doc] ask for something else than what was found. */
    fun check(doc: Doc) {
        val now = doc.gathers().mapTo(LinkedHashSet()) { it.spec }
        if (now == asked) return
        kept.retainAll { it.first in now }
        look(doc, now)
    }
    /** Other pages may have changed: looks again. */
    fun again(doc: Doc) { asked = emptySet(); check(doc) }

    private fun look(doc: Doc, specs: Set<GatherSpec>) {
        asked = specs
        val mine = ++round
        if (specs.isEmpty()) { found = emptyMap(); version++; return }
        val here = doc.id; val links = DocBriefs.linksOf(doc)
        DocIo.run({
            val all = DocBriefs.all(engine.store, page.activity.cacheDir, DocIo.ids(engine.store)).filter { it.first != here }
            val read = HashMap<String, List<Item>>()
            specs.associateWith { s ->
                val from = all.filter { (id, b) -> when (s.from) {
                    GatherSpec.From.EVERY -> true
                    GatherSpec.From.LINKED -> id in links
                    GatherSpec.From.TAGGED -> b.tags.any { it.equals(s.tag, true) }
                    GatherSpec.From.HERE -> false
                } }
                val sorted = if (s.order == GatherSpec.Order.LATEST) from.sortedByDescending { it.second.stamp } else from.sortedBy { it.second.title.lowercase() }
                Found(sorted.filter { (_, b) -> (if (s.what != GatherSpec.What.TICKED) b.open else 0) + (if (s.what != GatherSpec.What.OPEN) b.ticked else 0) > 0 }.map { (id, b) ->
                    Source(id, b.title, read.getOrPut(id) { runCatching { items(DocIo.load(engine.store, id), id) }.getOrDefault(emptyList()) }) }, sorted.count { it.second.unread > 0 },
                    from.associate { (id, b) -> id to (b.ticked to b.ticked + b.open) })
            }
        }) { r ->
            val got = r.getOrNull() ?: return@run
            if (mine != round) return@run
            val style = page.typeStyle(); val font = page.settings.typeFont.takeIf { it != "hand" } ?: "sans"
            val width = maxOf(0.5f, style.width * page.settings.typeWeight)
            val titles = (got.values.flatMap { f -> f.sources.map { short(it.title) } + unread(f.unread) } + HERE + NONE).filter { it.isNotEmpty() }.toSet()
            val words = got.values.flatMap { f -> f.sources.flatMap { s -> s.items.flatMap { it.todo.words } } }.distinctBy { it.id }
            engine.run({
                val set = titles.associateWith { t ->
                    val first = engine.type(t, style.xh, style.slant, style.color, width, font = font)
                    // a sign the typeface hasn't got is left out, not the whole name
                    (if (first.missing.isEmpty()) first else t.filter { c -> c !in first.missing.joinToString("") }.takeIf { it.isNotBlank() }?.let { engine.type(it, style.xh, style.slant, style.color, width, font = font) })?.words.orEmpty()
                }
                set to engine.tidy(words, page.settings.tuning)
            }, name = "engine.gather") { e ->
                val (set, t) = e.getOrNull() ?: return@run
                if (mine != round) return@run
                found = got; typed = set; tidy = t.first; tidyFrames = t.second
                version++; shown()
            }
        }
    }

    private fun short(t: String): String { val w = t.split(' '); return if (w.size > 8) w.take(8).joinToString(" ") + "…" else t }
    private fun unread(n: Int) = when (n) { 0 -> ""; 1 -> "1 page has lines that aren't read yet"; else -> "$n pages have lines that aren't read yet" }
    private fun usual(d: Doc) = d.words.map { it.metrics.xHeight }.sorted().let { if (it.isEmpty()) 1.0 else it[it.size / 2] }
    private fun items(d: Doc, id: String?): List<Item> { val u = usual(d); return d.everyTodo().map { Item(id, it, u) } }

    /** Ink in a list goes under ids of its own, the same ones each time, so nothing on the page is there twice. */
    private class Copy(val from: DocWord, val word: DocWord)
    private val copies = HashMap<Pair<Long, Long>, Copy>()
    private val inks = HashMap<Long, Pair<InkStroke, InkStroke>>()
    private var filled: Filled? = null
    private var filledFor: List<Any?> = emptyList()

    private fun copyOf(list: Long, w: DocWord): Copy {
        val at = list to w.id
        copies[at]?.let { if (it.from === w || it.from.group.key == w.group.key && it.from.style == w.style && it.from.text == w.text) return it }
        fun own(s: InkStroke) = InkStroke(s.points, s.color, s.width, tags = s.tags)
        val g = w.group
        return Copy(w, w.copy(id = Doc.newId(), main = g.main.map(::own), minor = g.minor.map(::own), repaired = null)).also { copies[at] = it }
    }

    /**
     * [d] with its lists filled. [clean]: the page's own tidied writing, when it is shown tidied; [usual]: how tall
     * letters are on this page, so that writing from a page where they were bigger comes out as big as the rest.
     */
    fun fill(d: Doc, clean: Engine.CleanResult?, usual: Double): Filled {
        val lists = if (asked.isEmpty()) emptyList() else d.gathers()
        if (lists.isEmpty()) return Filled(d, emptyMap(), emptyMap(), emptyMap())
        filled?.let { f -> if (filledFor.size == 4 && filledFor[0] === d && filledFor[1] === clean && filledFor[2] == usual && filledFor[3] == version) return f }
        val own = items(d, null)
        val ownInk = if (clean == null || own.isEmpty()) emptyMap() else { val ids = own.flatMapTo(HashSet()) { i -> i.todo.words.flatMap { w -> w.group.strokes.map { it.id } } }; clean.strokes.filter { it.id in ids }.associateBy { it.id } }
        val ink = HashMap<Long, InkStroke>(); val frames = HashMap<String, WordFrame>(); val spots = HashMap<String, Spot>()

        fun put(list: Long, w: DocWord, item: Item, checked: Boolean, spot: Spot, box: Boolean): DocWord {
            val c = copyOf(list + (item.doc?.hashCode() ?: 0) * 31L, w)
            var frame = WordFrame(w.metrics.baseline.y(w.group.box.centerX), w.metrics.xHeight)
            if (clean != null) {
                val mine = item.doc == null
                w.group.strokes.zip(c.word.group.strokes).forEach { (a, b) ->
                    (if (mine) ownInk[a.id] else tidy[a.id])?.let { t -> ink[b.id] = inks[b.id]?.takeIf { it.first === t }?.second ?: InkStroke(t.points, b.color, b.width, b.id, b.tags).also { inks[b.id] = t to it } }
                }
                (if (mine) clean.frames[w.group.key] else tidyFrames[w.group.key])?.let { frame = it }
            }
            // as big beside this page's writing as it is beside its own
            val typeface = dev.voidfemme.hone.core.TypedText.isTypeface(w.main)
            val size = if (typeface) w.size else w.size * (w.metrics.xHeight / item.usual).coerceIn(0.6, 1.6) * usual / maxOf(frame.xHeight, 1e-6)
            val out = c.word.copy(size = size, checked = if (box) checked else null, style = w.style.copy(link = null, heading = 0, quote = false))
            frames[out.group.key] = frame; spots[out.group.key] = spot
            return out
        }
        fun say(list: Long, t: String, spot: Spot, style: WordStyle, size: Double = 1.0): Paragraph? {
            val ws = typed[t].orEmpty().map { w -> copyOf(list + t.hashCode() * 31L, w).word.copy(style = style, size = size) }
            for (w in ws) spots[w.group.key] = spot
            return if (ws.isEmpty()) null else Paragraph(ws)
        }
        val under = lists.associate { l ->
            val s = l.spec; val f = found[s] ?: return@associate l.id to emptyList<Paragraph>()   // all of it at once, when it has been found
            val out = ArrayList<Paragraph>()
            fun part(items: List<Item>, title: Paragraph?) {
                val lines = items.mapNotNull { i ->
                    val t = i.todo; val on = if (i.doc == null) t.checked else ticks[i.doc to t.box.id] ?: t.checked; val at = Triple(s, i.doc, t.box.id)
                    if (s.wants(on)) kept.add(at) else if (at !in kept) return@mapNotNull null
                    val spot = Spot.Box(i.doc, t.box.id, on)
                    Paragraph(t.marker.map { put(l.id, it, i, on, spot, it.id == t.box.id) } + t.words.map { put(l.id, it, i, on, Spot.Go(i.doc, it.id), false) })
                }
                if (lines.isNotEmpty()) { title?.let { out.add(it) }; out.addAll(lines) }
            }
            // this page's own come first, as they are now
            part(own.takeIf { looksHere(s, d) }.orEmpty(),
                if (s.from == GatherSpec.From.HERE) null else say(l.id, HERE, Spot.Rest, WordStyle(bold = true)))
            for (src in f.sources) part(src.items, say(l.id + src.id.hashCode(), short(src.title), Spot.Go(src.id, null), WordStyle(bold = true, link = WordStyle.docLink(src.id))))
            if (out.isEmpty()) say(l.id, NONE, Spot.Rest, WordStyle.NONE)?.let { out.add(it) }
            if (f.unread > 0) say(l.id, unread(f.unread), Spot.Rest, WordStyle(italic = true), 0.8)?.let { out.add(it) }
            l.id to out
        }
        return Filled(d.withGathered(under), ink, frames, spots).also { filled = it; filledFor = listOf(d, clean, usual, version) }
    }

    private fun looksHere(s: GatherSpec, d: Doc) = s.from == GatherSpec.From.EVERY || s.from == GatherSpec.From.HERE || s.from == GatherSpec.From.TAGGED && d.allTags().any { it.equals(s.tag, true) }

    private var counted: Map<Long, Pair<Int, Int>> = emptyMap()
    private var countedFor: Pair<Doc, Int>? = null
    /**
     * How many of the boxes on the pages that list [list] of [d] looks at are ticked, and how many there are: all of
     * them, also when the list only shows the open ones, or ticking one would only make the list shorter. Null: the
     * list is gone, or hasn't been looked for yet.
     */
    fun count(d: Doc, list: Long): Pair<Int, Int>? {
        val now = countedFor
        if (now == null || now.first !== d || now.second != version) {
            countedFor = d to version
            counted = d.gathers().mapNotNull { l ->
                val f = found[l.spec] ?: return@mapNotNull null
                val mine = if (looksHere(l.spec, d)) d.everyTodo() else emptyList()
                var ticked = mine.count { it.checked } + f.boxes.values.sumOf { it.first }
                // what was ticked from here since those pages were read
                for (src in f.sources) for (i in src.items) { val on = ticks[src.id to i.todo.box.id] ?: continue; if (on != i.todo.checked) ticked += if (on) 1 else -1 }
                l.id to (ticked to mine.size + f.boxes.values.sumOf { it.second })
            }.toMap()
        }
        return counted[list]
    }

    /** A box on another page ticked or not, there and here. */
    fun tick(doc: String, box: Long, on: Boolean) {
        val at = doc to box; val was = ticks[at]
        ticks[at] = on; version++; shown()
        val mine = openings
        DocIo.run({
            if (DocIo.open == doc) error("It's open")
            if (!DocIo.exists(engine.store, doc)) error("That page isn't there any more")
            val d = DocIo.load(engine.store, doc)
            val t = d.ticked(box, on)
            if (t === d) error("That box isn't there any more")
            if (d.changesLocked(t)) error("That's on a locked layer of “${d.title()}”")
            // on this thread, so what is read next is this
            DocIo.save(engine.store, t) { page.host.say("Couldn't save the tick: ${it.message}") }
        }) { r ->
            r.exceptionOrNull()?.let { e ->
                page.host.say("Not ticked. ${e.message}.")
                if (mine == openings) { if (was == null) ticks.remove(at) else ticks[at] = was; version++; shown() }
            }
        }
    }

    private companion object {
        const val HERE = "This page"
        const val NONE = "Nothing found."
    }
}
