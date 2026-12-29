package dev.voidfemme.hone.core

/*
 * Lists that gather. A gathered list is one sentence on the page ("open boxes from every page, sorted
 * by name"), set in a typeface, whose strokes carry what it asks for ([Gather.TAG]). Only the
 * sentence is in the document: it is copied, moved, undone and saved like any other words, and
 * taking it out takes the list out and nothing else. What it finds is put in under it each time the
 * page is laid out ([withGathered]) and is never saved, searched or gathered again.
 */

/** What a gathered list asks for. */
data class GatherSpec(val what: What = What.OPEN, val from: From = From.EVERY, val tag: String? = null, val order: Order = Order.NAME) {
    enum class What(val says: String) { OPEN("open boxes"), TICKED("ticked boxes"), ALL("all boxes") }
    enum class From(val says: String) { EVERY("every page"), LINKED("pages this one links to"), TAGGED("pages tagged"), HERE("this page") }
    enum class Order(val says: String) { NAME("by name"), LATEST("by latest change") }

    fun wants(checked: Boolean) = what == What.ALL || checked == (what == What.TICKED)

    /** The sentence, in pieces; the ones marked can be changed. */
    fun pieces(): List<Pair<String, Boolean>> = listOf(what.says.replaceFirstChar { it.uppercase() } to true, "from" to false,
        (if (from == From.TAGGED) from.says + " " + tag.orEmpty() else from.says) + (if (from == From.HERE) "" else ",") to true) +
        (if (from == From.HERE) emptyList() else listOf("sorted" to false, order.says to true))
    fun sentence(): String = pieces().joinToString(" ") { it.first }
    /** For each word of the sentence, whether it is in a piece that can be changed. */
    fun marks(): List<Boolean> = pieces().flatMap { (t, can) -> t.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { can } }

    fun write(): String = listOf(what.name, from.name, order.name, tag.orEmpty()).joinToString("|")

    companion object {
        /** Null: written by a later Hone, or not one. */
        fun read(s: String?): GatherSpec? {
            val p = s?.split("|", limit = 4)?.takeIf { it.size == 4 } ?: return null
            return GatherSpec(What.entries.firstOrNull { it.name == p[0] } ?: return null, From.entries.firstOrNull { it.name == p[1] } ?: return null,
                p[3].ifEmpty { null }, Order.entries.firstOrNull { it.name == p[2] } ?: return null)
        }
    }
}

/** A gathered list in a document: its sentence's words, and what it asks for. [id] is its first word's. */
class GatherList(val words: List<DocWord>, val spec: GatherSpec) {
    val id: Long get() = words.first().id
    val ids: Set<Long> get() = words.mapTo(LinkedHashSet()) { it.id }
}

object Gather {
    /** On every stroke of a list's sentence: what it asks for ([GatherSpec.write]). */
    const val TAG = "gather"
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

/** [words] (a sentence) as a paragraph of its own: after the to-dos that go on from the one holding [near], or at the end. */
fun Doc.withGather(words: List<DocWord>, near: Long?): Doc {
    var p = near?.let { position(it)?.first } ?: return copy(paragraphs = paragraphs + Paragraph(words))
    while (p + 1 < paragraphs.size && Lists.todo(paragraphs[p + 1].items) != null) p++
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
