package dev.voidfemme.hone.core

/*
 * Lists that gather: to-dos here, headings, links and pages in GatherFinds.kt. A gathered list is one sentence on the page ("open boxes from every page, sorted
 * by name"), set in a typeface, whose strokes carry what it asks for ([Gather.TAG]). Only the
 * sentence is in the document: it is copied, moved, undone and saved like any other words, and
 * taking it out takes the list out and nothing else. What it finds is put in under it each time the
 * page is laid out ([withGathered]) and is never saved, searched or gathered again.
 */

/**
 * What a gathered list asks for. [level]: for headings, 1 to 3, or 0 for all of them. [target]: for links, the
 * page they lead to; null for the page the list is on, whichever that is.
 */
data class GatherSpec(val what: What = What.OPEN, val from: From = From.EVERY, val tag: String? = null, val order: Order = Order.NAME,
                      val level: Int = 0, val target: String? = null) {
    enum class What(val says: String) {
        OPEN("open boxes"), TICKED("ticked boxes"), ALL("all boxes"), PAGES("pages"), HEADINGS("headings"), LINKS("links");
        val boxes get() = this <= ALL
        /** Where one of these can be looked for. */
        val froms: List<From> get() = when (this) {
            PAGES -> listOf(From.EVERY, From.LINKED, From.TAGGED)
            LINKS -> listOf(From.EVERY, From.LINKED, From.TAGGED)
            else -> From.entries
        }
    }
    enum class From(val says: String) { EVERY("every page"), LINKED("pages this one links to"), TAGGED("pages tagged"), HERE("this page") }
    enum class Order(val says: String) { NAME("by name"), LATEST("by latest change") }

    fun wants(checked: Boolean) = what == What.ALL || checked == (what == What.TICKED)
    /** Whether a heading of level [l] is one of these; the smallest sizes are taken together. */
    fun takes(l: Int) = level == 0 || l == level || level == SIZES.lastIndex && l > level

    /** The sentence, in pieces; the ones marked can be changed. [title]: what [target] is called. */
    fun pieces(title: String? = null): List<Pair<String, Boolean>> {
        val here = from == From.HERE
        val pages = if (from == From.TAGGED) from.says + " " + tag.orEmpty() else from.says
        val begin: List<Pair<String, Boolean>> = when (what) {
            What.PAGES -> when (from) {
                From.TAGGED -> listOf("Pages" to false, "tagged " + tag.orEmpty() to true)
                From.LINKED -> listOf("Pages" to false, "this one links to" to true)
                else -> listOf("Every page" to true)
            }
            What.LINKS -> listOf("Links to" to false, (if (target == null) "this page" else title ?: "a page that is gone") to true) +
                (if (from == From.EVERY) emptyList() else listOf("from" to false, pages to true))
            else -> listOf((if (what == What.HEADINGS && level > 0) SIZES[level] + " " + what.says else what.says).replaceFirstChar { it.uppercase() } to true, "from" to false, pages to true)
        }
        return if (here) begin else begin.dropLast(1) + (begin.last().first + "," to begin.last().second) + listOf("sorted" to false, order.says to true)
    }
    fun sentence(title: String? = null): String = pieces(title).joinToString(" ") { it.first }
    /** For each word of the sentence, whether it is in a piece that can be changed. */
    fun marks(title: String? = null): List<Boolean> = pieces(title).flatMap { (t, can) -> t.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { can } }

    /** Four parts, as always; what is new about headings and links is said within the first, so an older Hone knows it can't read it. */
    fun write(): String = listOf(what.name + (if (what == What.HEADINGS && level > 0) ":$level" else if (what == What.LINKS && target != null) ":$target" else ""),
        from.name, order.name, tag.orEmpty()).joinToString("|")

    companion object {
        /** What the sizes of headings are called, by level. */
        val SIZES = listOf("all", "large", "middle", "small")

        /** Null: written by a later Hone, or not one. */
        fun read(s: String?): GatherSpec? {
            val p = s?.split("|", limit = 4)?.takeIf { it.size == 4 } ?: return null
            val more = p[0].substringAfter(':', "").ifEmpty { null }
            if (more == null && ':' in p[0]) return null
            val what = What.entries.firstOrNull { it.name == p[0].substringBefore(':') } ?: return null
            val from = From.entries.firstOrNull { it.name == p[1] }?.takeIf { it in what.froms } ?: return null
            val level = if (what == What.HEADINGS && more != null) more.toIntOrNull()?.takeIf { it in 1..SIZES.lastIndex } ?: return null else 0
            if (more != null && what != What.HEADINGS && what != What.LINKS) return null
            return GatherSpec(what, from, p[3].ifEmpty { null }, Order.entries.firstOrNull { it.name == p[2] } ?: return null, level, more.takeIf { what == What.LINKS })
        }
    }
}

/** A gathered list in a document: its sentence's words, and what it asks for. [id] is its first word's. */
class GatherList(val words: List<DocWord>, val spec: GatherSpec) {
    val id: Long get() = words.first().id
    val ids: Set<Long> get() = words.mapTo(LinkedHashSet()) { it.id }
    /** What the sentence calls the page it asks about ([GatherSpec.target]), which may be called something else by now. */
    val said: String? get() = words.first().main.firstOrNull()?.tags?.get(Gather.SAID)
}

object Gather {
    /** On every stroke of a list's sentence: what it asks for ([GatherSpec.write]). */
    const val TAG = "gather"
    /** Beside [TAG]: what the page it asks about was called when the sentence was made. */
    const val SAID = "gather-said"
    /** Whether [p] is a list's sentence, one that only a later Hone can read too. */
    fun isSentence(p: Paragraph) = p.items.any { it is DocWord && it.main.firstOrNull()?.tags?.containsKey(TAG) == true }
    fun specOf(w: DocWord): GatherSpec? = w.main.firstOrNull()?.tags?.get(TAG)?.let { GatherSpec.read(it) }

    /** The list a paragraph is the sentence of, if it is one. */
    fun of(p: Paragraph): GatherList? {
        val ws = p.items.filterIsInstance<DocWord>().filter { specOf(it) != null }
        return if (ws.isEmpty()) null else GatherList(ws, specOf(ws.first())!!)
    }

    private val empty = Regex("^[-–—•*·]?\\s*\\[\\s*]$|^[☐□]$")

    /**
     * The to-dos in a run of [items]: a box starting it and every box after that, each with the words up
     * to the next. In a run that starts with something else only an empty square box counts, since "(v)"
     * in the middle of a sentence is more likely to be just that.
     */
    fun todosIn(items: List<DocItem>, line: Boolean): List<Todo> {
        fun start(i: Int, sure: Boolean): Pair<Int, DocWord>? = Lists.todo(items.subList(i, minOf(items.size, i + 3)))
            ?.takeIf { (n, _) -> !sure || empty.matches(Lists.todoText(items.subList(i, items.size), n)) }
        val first = start(0, false)
        val starts = ArrayList<Triple<Int, Int, DocWord>>()
        var i = 0
        while (i < items.size) {
            val s = if (i == 0) first else start(i, first == null)
            if (s == null) i++ else { starts.add(Triple(i, s.first, s.second)); i += s.first }
        }
        return starts.mapIndexed { k, (at, n, box) ->
            val marker = items.subList(at, at + n).filterIsInstance<DocWord>()
            val words = items.subList(at + n, starts.getOrNull(k + 1)?.first ?: items.size).filterIsInstance<DocWord>()
            Todo(box, words, box.checked ?: Lists.ticked(Lists.todoText(items.subList(at, items.size), n)), marker, line && at == 0)
        }
    }
}

/** The gathered lists in the text, in order. */
fun Doc.gathers(): List<GatherList> = paragraphs.mapNotNull { Gather.of(it) }

/** Every to-do there is: lines of their own, ones run together on a line, ones in tables and in free blocks. */
fun Doc.everyTodo(): List<Todo> = todoList
internal fun Doc.findTodos(): List<Todo> = paragraphs.flatMap { p -> Gather.todosIn(p.items, true) + tablesIn(p.items) } +
    boxes.flatMap { b -> Gather.todosIn(b.items, false) + tablesIn(b.items) }

private fun tablesIn(items: List<DocItem>): List<Todo> = items.filterIsInstance<DocTable>().flatMap { t -> t.cells.flatMap { Gather.todosIn(it, false) } }

/** The to-do whose box is [box] ticked or not. One in the middle of a line gets a line of its own, as its tick is drawn on one. */
fun Doc.ticked(box: Long, on: Boolean): Doc {
    val t = everyTodo().firstOrNull { it.box.id == box } ?: return this
    var d = this
    val at = d.position(t.marker.first().id)
    if (at != null) {
        d = d.breakBefore(t.marker.first().id)
        val p = d.position(t.marker.first().id)!!.first
        val apart = d.copy(paragraphs = listOf(d.paragraphs[p])).splitLists().paragraphs
        if (apart.size > 1) d = d.copy(paragraphs = d.paragraphs.subList(0, p) + apart + d.paragraphs.subList(p + 1, d.paragraphs.size))
    }
    return d.update(box) { (it as DocWord).copy(checked = on) }
}

/** Lines whose first word hasn't been read, so a box starting one can't be known. */
fun Doc.unreadStarts(): Int = paragraphs.count { p -> (p.items.firstOrNull() as? DocWord)?.let { it.text == null && !it.isMade() } == true }

/** [words] (a sentence) as a paragraph of its own: after the one holding [near] (and the to-dos that go on from it, if it is one), or at the end. */
fun Doc.withGather(words: List<DocWord>, near: Long?): Doc {
    var p = near?.let { position(it)?.first } ?: return copy(paragraphs = paragraphs + Paragraph(words))
    if (Gather.todosIn(paragraphs[p].items, true).isNotEmpty()) while (p + 1 < paragraphs.size && Lists.todo(paragraphs[p + 1].items) != null) p++
    val ps = paragraphs.toMutableList()
    ps.add(p + 1, Paragraph(words, frame = ps[p].frame))
    return copy(paragraphs = ps)
}

/** What is written before or after a list's sentence gets a line of its own, so the list stays under the sentence. */
fun Doc.gathersApart(): Doc {
    if (paragraphs.none { Gather.of(it) != null }) return this
    var changed = false
    val out = ArrayList<Paragraph>()
    for (p in paragraphs) {
        val a = p.items.indexOfFirst { it is DocWord && Gather.specOf(it) != null }
        val b = p.items.indexOfLast { it is DocWord && Gather.specOf(it) != null }
        if (a < 0 || a == 0 && b == p.items.lastIndex) { out.add(p); continue }
        changed = true
        if (a > 0) out.add(p.copy(items = p.items.subList(0, a)))
        out.add(Paragraph(p.items.subList(a, b + 1), if (a > 0) 0 else p.blank, p.indent, p.frame))
        if (b < p.items.lastIndex) out.add(Paragraph(p.items.subList(b + 1, p.items.size), 0, p.indent, p.frame))
    }
    return if (changed) copy(paragraphs = out) else this
}

/** The document as it is laid out: under each list's sentence, what it found ([found], by the list's [GatherList.id]). */
fun Doc.withGathered(found: Map<Long, List<Paragraph>>): Doc {
    if (found.isEmpty()) return this
    return copy(paragraphs = paragraphs.flatMap { p -> listOf(p) + (Gather.of(p)?.let { found[it.id] }.orEmpty().map { it.copy(frame = 0) }) })
}
