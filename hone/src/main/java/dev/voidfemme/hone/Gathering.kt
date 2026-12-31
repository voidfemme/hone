package dev.voidfemme.hone

import dev.voidfemme.hone.core.BoxState
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.GatherSpec
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.Todo
import dev.voidfemme.hone.core.WordFrame
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.boxed
import dev.voidfemme.hone.core.boxesChanged
import dev.voidfemme.hone.core.changesLocked
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.gathers
import dev.voidfemme.hone.core.headLines
import dev.voidfemme.hone.core.linkLines
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.titleWords
import dev.voidfemme.hone.core.withGathered
import dev.voidfemme.ink.InkStroke

/**
 * What the open page's gathered lists found (core Gather.kt), and that laid out under their sentences.
 * Pages are read on the documents' thread and their writing tidied on the engine's; nothing here is saved.
 */
class Gathering(private val page: HonePage, private val engine: Engine, private val shown: () -> Unit) {
    /**
     * One thing found: a to-do, or [words] that go to [go]. [doc] null is the open page. [level]: a heading's.
     * [before], [after]: the paragraph goes on there. [says]: what is said in its place when it has no words of its own.
     */
    private class Item(val doc: String?, val usual: Double, val todo: Todo?, val words: List<DocWord>, val go: Long? = null, val level: Int = 0,
                       val links: String? = null, val before: Boolean = false, val after: Boolean = false, val says: String? = null) {
        val same: Boolean get() = level > 0   // as big as the writing around the list, however large it was written
    }
    private class Source(val id: String, val title: String, val items: List<Item>)
    /** [title]: what the page asked about is called; null when it isn't there. [notes]: what can't be known yet. */
    private class Found(val sources: List<Source>, val notes: List<String>, val title: String?, /** Boxes ticked, and all, on each page it looks at, whether or not the list shows them. */ val boxes: Map<String, Pair<Int, Int>>)
    /** What a list needs of which pages, before they are read. */
    private class Plan(val spec: GatherSpec, val from: List<Pair<String, DocBriefs.Brief>>, val notes: List<String>, val title: String?, /** Boxes ticked, and all, on each page it looks at, whether or not the list shows them. */ val boxes: Map<String, Pair<Int, Int>>)

    /** What a spot in a list does: a box ticks, words and titles go where they came from. */
    sealed class Spot {
        class Box(val doc: String?, val box: Long, val state: BoxState) : Spot() { val checked get() = state == BoxState.DONE }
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
    private var askedLinks: Set<String> = emptySet()
    /** What was read of other pages for the last lists, by page and what was looked for, good for as long as the page's file is the same. Documents' thread only. */
    private var read: HashMap<Pair<String, String>, Pair<Long, List<Item>>> = HashMap()
    private var openings = 0
    /** Ticked or not by you while this page is open, whatever was read before: by page and box, since a page made from a checkpoint has the same boxes. */
    private val ticks = HashMap<Pair<String, Long>, BoxState>()
    /** Shown since the page was opened: a box you tick stays where it is, faint, until you come back. */
    private val kept = HashSet<Triple<GatherSpec, String?, Long>>()

    /** Another page is open. */
    fun opened() {
        round++; openings++; asked = emptySet(); found = emptyMap(); ticks.clear(); kept.clear(); copies.clear(); inks.clear(); filled = null; version++
        if (DocBriefs.tagsInUse != null) page.briefs {}   // the page just left may have a new tag
    }

    /** Looks again when the lists on [doc] ask for something else than what was found. */
    fun check(doc: Doc) {
        val now = doc.gathers().mapTo(LinkedHashSet()) { it.spec }
        // a list of the pages this one links to follows its links as well
        val links = if (now.any { it.from == GatherSpec.From.LINKED }) DocBriefs.linksOf(doc) else emptySet()
        if (now == asked && links == askedLinks) return
        askedLinks = links
        kept.retainAll { it.first in now }
        look(doc, now)
    }
    /** Other pages may have changed: looks again. */
    fun again(doc: Doc) { if (asked.isNotEmpty()) { asked = emptySet(); check(doc) } }

    private fun look(doc: Doc, specs: Set<GatherSpec>) {
        asked = specs
        val mine = ++round
        if (specs.isEmpty()) { found = emptyMap(); version++; return }
        val here = doc.id; val links = askedLinks
        val said = doc.gathers().mapNotNullTo(HashSet()) { it.said }
        DocIo.run({
            val every = DocBriefs.all(engine.store, page.activity.cacheDir, DocIo.ids(engine.store))
            val all = every.filter { it.first != here }
            specs.map { s ->
                val from = all.filter { (id, b) -> when (s.from) {
                    GatherSpec.From.EVERY -> true
                    GatherSpec.From.LINKED -> id in links
                    GatherSpec.From.TAGGED -> b.tags.any { it.equals(s.tag, true) }
                    GatherSpec.From.HERE -> false
                } }
                val sorted = if (s.order == GatherSpec.Order.LATEST) from.sortedByDescending { it.second.stamp } else from.sortedBy { it.second.title.lowercase() }
                val lines = if (s.what.boxes || s.what == GatherSpec.What.HEADINGS) sorted.count { it.second.unread > 0 } else 0
                val tags = if (s.from == GatherSpec.From.TAGGED) all.count { it.second.unreadTags > 0 } else 0
                Plan(s, sorted.filter { (id, b) -> when (s.what) {
                    GatherSpec.What.OPEN -> b.open > 0
                    GatherSpec.What.TICKED -> b.ticked > 0
                    GatherSpec.What.ALL -> b.open + b.ticked > 0
                    GatherSpec.What.PAGES -> true
                    GatherSpec.What.HEADINGS -> b.levels.any(s::takes)
                    GatherSpec.What.LINKS -> (s.target ?: here).let { t -> t != id && b.links.any { it.target == t } }
                } }, listOf(unread(lines), unreadTags(tags)).filter { it.isNotEmpty() }, every.firstOrNull { it.first == s.target }?.second?.title,
                    if (s.what.boxes) from.associate { (id, b) -> id to (b.ticked to b.ticked + b.open) } else emptyMap())
            }
        }) { r -> r.getOrNull()?.let { if (mine == round) reading(mine, here, it, said) } }
    }

    /** Reads what [plans] ask of other pages, a few at a time: a page being opened or saved meanwhile doesn't wait for all of it. */
    private fun reading(mine: Int, here: String, plans: List<Plan>, said: Set<String>) {
        class One(val at: Pair<String, String>, val brief: DocBriefs.Brief, val spec: GatherSpec)
        val todo = plans.flatMap { p -> p.from.map { (id, b) -> One(id to kind(p.spec, here), b, p.spec) } }.distinctBy { it.at }
        val got = HashMap<Pair<String, String>, Pair<Long, List<Item>>>()
        fun some(first: Int) {
            DocIo.run({
                val until = System.nanoTime() + READ_NS; var i = first
                while (i < todo.size && (i == first || System.nanoTime() < until)) {
                    val o = todo[i++]; val (id, _) = o.at
                    got[o.at] = read[o.at]?.takeIf { it.first == o.brief.stamp && o.brief.stamp > 0 } ?: (o.brief.stamp to
                        // a page whose name was typed needn't be opened for it
                        if (o.spec.what == GatherSpec.What.PAGES && !o.brief.inkTitle) emptyList() else runCatching { items(DocIo.load(engine.store, id), id, o.spec, here) }.getOrDefault(emptyList()))
                }
                if (i >= todo.size) read = got
                i
            }) { r ->
                if (mine != round) return@run
                val next = r.getOrNull() ?: return@run
                if (next < todo.size) some(next)
                else setting(mine, plans.associate { p -> p.spec to Found(p.from.map { (id, b) -> Source(id, b.title, got.getValue(id to kind(p.spec, here)).second) }, p.notes, p.title, p.boxes) }, said)
            }
        }
        some(0)
    }

    /** What was found is set and tidied, and only then shown. */
    private fun setting(mine: Int, got: Map<GatherSpec, Found>, said: Set<String>) {
        val style = page.typeStyle(); val font = page.settings.typeFont.takeIf { it != "hand" } ?: "sans"
        val width = maxOf(0.5f, style.width * page.settings.typeWeight)
        val items = got.values.flatMap { f -> f.sources.flatMap { it.items } }
        val titles = (got.flatMap { (s, f) -> f.sources.map { short(it.title) } + f.notes + nothing(s) + said.mapNotNull { about(s, f, it) } } +
            items.mapNotNull { it.says } + HERE + MORE + A_DRAWING + A_PICTURE).filter { it.isNotEmpty() }.toSet()
        val words = items.flatMap { it.words }.distinctBy { it.id }
        engine.run({
            val set = titles.associateWith { t ->
                val first = engine.type(t, style.xh, style.slant, style.color, width, font = font)
                // a sign the typeface hasn't got is left out, not the whole name
                (if (first.missing.isEmpty()) first else t.filter { c -> c !in first.missing }.takeIf { it.isNotBlank() }?.let { engine.type(it, style.xh, style.slant, style.color, width, font = font) })?.words.orEmpty()
            }
            set to engine.tidy(words, page.settings.tuning)
        }, name = "engine.gather") { e ->
            val (set, t) = e.getOrNull() ?: return@run
            if (mine != round) return@run
            found = got; typed = set; tidy = t.first; tidyFrames = t.second
            version++; shown()
        }
    }

    private fun unread(n: Int) = when (n) { 0 -> ""; 1 -> "1 page has lines that aren't read yet"; else -> "$n pages have lines that aren't read yet" }
    private fun unreadTags(n: Int) = when (n) { 0 -> ""; 1 -> "1 page has a tag that isn't read yet"; else -> "$n pages have tags that aren't read yet" }
    /** What is said when nothing was found. */
    private fun nothing(s: GatherSpec) = when (s.what) {
        GatherSpec.What.HEADINGS -> "No headings found."
        GatherSpec.What.LINKS -> if (s.target == null) "No other page links here yet." else "No links found."
        GatherSpec.What.PAGES -> when (s.from) { GatherSpec.From.TAGGED -> "No other page has this tag."; GatherSpec.From.LINKED -> "This page links to no other yet."; else -> "There is no other page yet." }
        else -> "Nothing found."
    }
    /** What became of the page a list asks about, since its sentence called it [said]; null when nothing did. */
    private fun about(s: GatherSpec, f: Found, said: String?): String? = when {
        s.target == null || said == null -> null
        f.title == null -> "That page isn't there any more."
        short(f.title) != said -> "It is called “${short(f.title)}” now."
        else -> null
    }
    private fun usual(d: Doc) = d.words.map { it.metrics.xHeight }.sorted().let { if (it.isEmpty()) 1.0 else it[it.size / 2] }
    /** What is looked for on a page, whatever else a list asks: lists that ask for the same share what was read. */
    private fun kind(s: GatherSpec, here: String) = when { s.what.boxes -> "boxes"; s.what == GatherSpec.What.LINKS -> "links to ${s.target ?: here}"; else -> s.what.name }
    /** What [s] asks for on [d], which is page [id] (null: the open one). [here]: the open page. */
    private fun items(d: Doc, id: String?, s: GatherSpec, here: String): List<Item> {
        val u = usual(d)
        return when (s.what) {
            GatherSpec.What.HEADINGS -> d.headLines().map { h -> Item(id, u, null, h.words, h.go, h.level) }
            GatherSpec.What.LINKS -> { val t = s.target ?: here
                if (d.id == t) emptyList() else d.linkLines(t).map { l -> Item(id, u, null, l.words, l.go, links = t, before = l.before, after = l.after, says = if (l.words.isNotEmpty()) null else if (l.picture) A_PICTURE else A_DRAWING) } }
            GatherSpec.What.PAGES -> d.titleWords().takeIf { it.isNotEmpty() && id != null }?.let { listOf(Item(id, u, null, it, level = 1)) }.orEmpty()
            else -> d.everyTodo().map { Item(id, u, it, it.words) }
        }
    }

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
        val owns = lists.map { it.spec }.distinct().associateWith { s ->
            if (s.from == GatherSpec.From.LINKED || s.from == GatherSpec.From.TAGGED && d.allTags().none { it.equals(s.tag, true) }) emptyList() else items(d, null, s, d.id) }
        val own = owns.values.flatten()
        val ownInk = if (clean == null || own.isEmpty()) emptyMap() else { val ids = own.flatMapTo(HashSet()) { i -> i.words.flatMap { w -> w.group.strokes.map { it.id } } }; clean.strokes.filter { it.id in ids }.associateBy { it.id } }
        val ink = HashMap<Long, InkStroke>(); val frames = HashMap<String, WordFrame>(); val spots = HashMap<String, Spot>()

        fun put(list: Long, w: DocWord, item: Item, state: BoxState?, spot: Spot): DocWord {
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
            val own = if (item.same) 1.0 else w.size
            val size = if (typeface) own else own * (if (item.same) 1.0 else (w.metrics.xHeight / item.usual).coerceIn(0.6, 1.6)) * usual / maxOf(frame.xHeight, 1e-6)
            // of its links only the ones asked about show; a "#" that starts it makes no heading here
            val link = w.style.link?.takeIf { item.links != null && WordStyle.linkedDoc(it) == item.links }
            val out = c.word.let { if (state == null) it.copy(checked = null, box = null) else it.boxed(state) }.copy(size = size, style = w.style.copy(link = link, heading = 0, quote = false, notHeading = item.todo == null || w.style.notHeading))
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
                val top = items.minOfOrNull { it.level } ?: 0
                val lines = items.mapNotNull { i ->
                    val t = i.todo
                    if (t == null) {
                        val go = Spot.Go(i.doc, i.go); val at = l.id + (i.go ?: 0) * 31L + i.doc.hashCode()
                        fun more(end: Long) = say(at + end, MORE, go, WordStyle.NONE)?.items.orEmpty()
                        i.says?.let { return@mapNotNull say(at, it, go, WordStyle(italic = true, link = i.links?.let { t -> WordStyle.docLink(t) })) }
                        // lines under the largest of them are set in, by how much smaller they are
                        return@mapNotNull Paragraph((if (i.before) more(1) else emptyList()) + i.words.map { put(l.id, it, i, null, go) } + (if (i.after) more(2) else emptyList()), indent = i.level - top)
                    }
                    val on = if (i.doc == null) t.state else ticks[i.doc to t.box.id] ?: t.state; val at = Triple(s, i.doc, t.box.id)
                    if (s.wants(on)) kept.add(at) else if (at !in kept) return@mapNotNull null
                    val spot = Spot.Box(i.doc, t.box.id, on)
                    Paragraph(t.marker.map { put(l.id, it, i, on.takeIf { _ -> it.id == t.box.id }, spot) } + t.words.map { put(l.id, it, i, null, Spot.Go(i.doc, it.id)) })
                }
                if (lines.isNotEmpty()) { title?.let { out.add(it) }; out.addAll(lines) }
            }
            // this page's own come first, as they are now
            part(owns.getValue(s).filter { it.todo != null || s.what != GatherSpec.What.HEADINGS || s.takes(it.level) },
                if (s.from == GatherSpec.From.HERE) null else say(l.id, HERE, Spot.Rest, WordStyle(bold = true)))
            for (src in f.sources) if (s.what == GatherSpec.What.PAGES) {
                // each a line of its own: its name as it is written there, or typed
                if (src.items.isNotEmpty()) part(src.items, null) else say(l.id + src.id.hashCode(), short(src.title), Spot.Go(src.id, null), WordStyle(link = WordStyle.docLink(src.id)))?.let { out.add(it) }
            } else part(src.items.filter { s.what != GatherSpec.What.HEADINGS || s.takes(it.level) }, say(l.id + src.id.hashCode(), short(src.title), Spot.Go(src.id, null), WordStyle(bold = true, link = WordStyle.docLink(src.id))))
            if (out.isEmpty()) say(l.id, nothing(s), Spot.Rest, WordStyle.NONE)?.let { out.add(it) }
            for (n in f.notes) say(l.id, n, Spot.Rest, WordStyle(italic = true), 0.8)?.let { out.add(it) }
            about(s, f, l.said)?.let { n -> say(l.id, n, Spot.Rest, WordStyle(italic = true), 0.8)?.let { out.add(0, it) } }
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
                if (!l.spec.what.boxes) return@mapNotNull null   // headings and links have nothing to tick
                val f = found[l.spec] ?: return@mapNotNull null
                val mine = if (looksHere(l.spec, d)) d.everyTodo().filter { it.state != BoxState.DROPPED } else emptyList()
                var ticked = mine.count { it.checked } + f.boxes.values.sumOf { it.first }
                // what was ticked from here since those pages were read
                for (src in f.sources) for (i in src.items) { val t = i.todo ?: continue; val on = ticks[src.id to t.box.id]?.let { it == BoxState.DONE } ?: continue; if (on != t.checked) ticked += if (on) 1 else -1 }
                l.id to (ticked to mine.size + f.boxes.values.sumOf { it.second })
            }.toMap()
        }
        return counted[list]
    }

    /** What boxes on another page were before one was ticked from here, known once that is done. */
    class Was { @Volatile var states: Map<Long, BoxState>? = null }

    /**
     * [box] on page [doc] set to [to], there and here, and [change] is all that does to that page: boxes under it and
     * above it go with it. [was] is told what they were.
     */
    fun set(doc: String, box: Long, to: BoxState, was: Was, change: (Doc) -> Doc) {
        val at = doc to box; val before = ticks[at]
        ticks[at] = to; version++; shown()
        val mine = openings
        DocIo.run({
            if (DocIo.open == doc) error("It's open")
            if (!DocIo.exists(engine.store, doc)) error("That page isn't there any more")
            val d = DocIo.load(engine.store, doc)
            val t = change(d)
            if (t === d) error("That box isn't there any more")
            if (d.changesLocked(t)) error("That's on a locked layer of “${d.title()}”")
            was.states = t.boxesChanged(d)
            // on this thread, so what is read next is this
            DocIo.save(engine.store, t) { page.host.failed("Couldn't save the tick: ${it.message}") }
            d.boxesChanged(t)
        }) { r ->
            if (mine == openings) r.getOrNull()?.filterKeys { it != box }?.takeIf { it.isNotEmpty() }?.let { others ->
                for ((b, s) in others) ticks[doc to b] = s
                version++; shown()
            }
            r.exceptionOrNull()?.let { e ->
                page.host.failed("Not ticked. ${e.message}.")
                if (mine == openings) { if (before == null) ticks.remove(at) else ticks[at] = before; version++; shown() }
            }
        }
    }

    companion object {
        /** A page's name, cut to what fits on a line. */
        fun short(t: String): String { val w = t.split(' '); return if (w.size > 8) w.take(8).joinToString(" ") + "…" else t }
        private const val HERE = "This page"
        private const val MORE = "…"
        private const val A_DRAWING = "a drawing"
        private const val A_PICTURE = "a picture"
        /** How long pages are read for at a time before the documents' thread is anyone's again. */
        private const val READ_NS = 30_000_000L
    }
}
