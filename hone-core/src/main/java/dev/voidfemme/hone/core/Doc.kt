package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import java.util.concurrent.atomic.AtomicLong

/** What's known about a word's text: read by the recognizer (checked by alignment), or typed by you. */
data class WordText(
    /** Null when no reading fit the ink: the word is left alone (no repairs, no learning). */
    val text: String?,
    val language: String?,
    val score: Double,
    /** You typed or confirmed this text yourself. */
    val confirmed: Boolean = false,
    /** The best reading, but not a clear fit: shown with a "?" and visited by "next ?"; never learned from. */
    val unsure: Boolean = false,
    /** What the recognizer offered, best first (for picking from in Fix text, and for checking its guesses later). */
    val alts: List<Reading> = emptyList(),
) {
    val handsOff get() = text == null
    /** Worth a look from you: not read, or read without a clear fit, and not confirmed. */
    val needsLook get() = !confirmed && (text == null || unsure)
}

/**
 * How a word is set beyond its ink: bold (heavier), italic (slanted), underlined, struck
 * through, its ink colour and a highlight behind it (ARGB; null follows the theme), a
 * link ("doc:<id>" for one of your documents, else a web address), part of a quote
 * (block quote). [notHeading]: a "#" that's really something else, left showing.
 */
data class WordStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val ink: Int? = null,
    val highlight: Int? = null,
    val link: String? = null,
    val quote: Boolean = false,
    val notHeading: Boolean = false,
    /** On a paragraph's first word: the paragraph is a heading of this level (1 is the top), set directly. */
    val heading: Int = 0,
) {
    val plain get() = this == NONE

    companion object {
        val NONE = WordStyle()
        /** A link to one of your documents, or (with [word]) to a spot in it. */
        fun docLink(id: String, word: Long? = null) = "doc:$id" + (word?.let { "#w$it" } ?: "")
        /** The document a link goes to, if it's to one of yours. */
        fun linkedDoc(link: String?) = link?.takeIf { it.startsWith("doc:") }?.removePrefix("doc:")?.substringBefore('#')
        /** The word a link to a spot in one of your documents goes to. */
        fun linkedWord(link: String?) = link?.takeIf { it.startsWith("doc:") }?.substringAfter('#', "")?.removePrefix("w")?.toLongOrNull()
    }
}

/** A paragraph set as a heading: its [level] (1 is the top) and the "#" words that made it one ("#", or "# #"), which aren't shown. */
data class HeadingMark(val level: Int, val markers: List<DocWord>)

/** One thing in a document. Ids stay the same through edits, so a word can be found again. */
sealed class DocItem {
    abstract val id: Long
}

/**
 * A handwritten word: its ink exactly as you wrote it, and the line measurements
 * taken then (baseline, x-height, slant), in the same coordinates as the ink. The
 * document scales and moves it into place; the ink itself never changes.
 */
data class DocWord(
    override val id: Long,
    val main: List<InkStroke>,
    /** Dots, crosses and accents written as their own strokes. */
    val minor: List<InkStroke>,
    val metrics: LineMetrics,
    val text: WordText? = null,
    /** Size in the document, as a multiple of normal (headings, small print). */
    val size: Double = 1.0,
    /** Ink made from your letter library to replace this word's (Repair, Rebuild); null shows yours. */
    val repaired: List<InkStroke>? = null,
    /** A repair keeps your dots and crosses; a rebuild draws its own. */
    val repairKeepsMarks: Boolean = true,
    /** On a to-do item's box: ticked (true) or not (false) by tapping it; null: as read ([x] is ticked). */
    val checked: Boolean? = null,
    /**
     * What the app read here before you first corrected it ("?" if it hadn't read it),
     * with pieces you joined read one after another ("w ill u"). Kept for checking how
     * reading does on your writing; nothing else uses it.
     */
    val firstRead: String? = null,
    /** Bold, italic, underline, colours, a link (see [WordStyle]). */
    val style: WordStyle = WordStyle.NONE,
    /** On a to-do item's box that is neither open nor ticked: how far it is, or that it was dropped (see [boxed]). */
    val box: BoxState? = null,
) : DocItem() {
    // Worked out once per word (a word never changes; edits make a new one). Making a
    // WordGroup measures every point, and the screen asks for these on every redraw.

    /** The strokes shown (repair if there is one) as a word for layout, reading and cleanup. */
    val group: WordGroup by lazy { repaired?.let { WordGroup(it, if (repairKeepsMarks) minor else emptyList()) } ?: WordGroup(main, minor) }
    /** As written, whatever repairs say. */
    val written: WordGroup by lazy { if (repaired == null) group else WordGroup(main, minor) }
}

/** What this word showed before you changed it, for [DocWord.firstRead]: null if you'd already confirmed it. */
fun DocWord.shownReading(): String? = firstRead ?: text.let { t -> if (t == null || !t.confirmed) t?.text ?: "?" else null }

/**
 * This word with text you typed or confirmed: remembers what it read before
 * ([DocWord.firstRead]) and keeps the recognizer's guesses for its ink.
 */
fun DocWord.corrected(t: WordText): DocWord =
    copy(text = if (t.alts.isEmpty() && text?.alts?.isNotEmpty() == true) t.copy(alts = text.alts) else t, firstRead = shownReading())

/** A drawing, kept whole, with words flowing around it as [wrap] says. */
data class DocFigure(
    override val id: Long,
    val strokes: List<InkStroke>,
    val wrap: Wrap = Wrap.BLOCK,
    val scale: Double = 1.0,
    /** Where tapping the drawing goes (the same kinds of address as a linked word's), or null. */
    val link: String? = null,
    /** What moves of it, and how (Live.kt); empty for a drawing that only lies there. */
    val live: List<Live> = emptyList(),
) : DocItem() {
    /** A picture's file (in the images folder), when this is a picture rather than a drawing. */
    val imageFile: String? get() = strokes.firstOrNull { it.tags[Tags.KIND] == Tags.PICTURE }?.tags?.get(Tags.IMAGE)

    companion object {
        /**
         * A picture as a document item: a frame [width] × [height] (in the units of your
         * writing, as if drawn at ([x], [y])) that the picture fills. It lays out like any
         * drawing, and moves, resizes and wraps the same way.
         */
        fun picture(file: String, width: Double, height: Double, x: Double = 0.0, y: Double = 0.0, color: Int = 0xff000000.toInt()): DocFigure {
            val t = System.currentTimeMillis()
            val corners = listOf(x to y, x + width to y, x + width to y + height, x to y + height, x to y)
            val pts = corners.mapIndexed { i, (px, py) -> dev.voidfemme.ink.InkPoint(px.toFloat(), py.toFloat(), 0.5f, 0f, 0f, t + i) }
            val frame = InkStroke(pts, color, 1f, tags = mapOf(Tags.KIND to Tags.PICTURE, Tags.IMAGE to file))
            return DocFigure(Doc.newId(), listOf(frame), Wrap.BLOCK, 1.0)
        }
    }
}

/** [blank]: empty lines above it (returns written one after another), beyond the usual gap. */
/** The most Tab levels a paragraph is set in. */
const val MAX_INDENT = 8

/**
 * [indent]: Tab levels the paragraph is set in (0 is at the margin).
 * [frame]: in page layout, the box of text ([DocFrame]) it's set in; 0 means the same box
 * as the paragraph before it (see [Doc.frameIds]). Flowing documents keep it but don't use it.
 */
data class Paragraph(val items: List<DocItem>, val blank: Int = 0, val indent: Int = 0, val frame: Long = 0)

/**
 * Words or drawings you placed freely, out of the flow, like a text box. Position and
 * width are in x-heights of the document's letter size, from the top-left margin, so
 * the block keeps its place relative to the text when you resize the writing.
 * With [wrapText] the text flows around it; without, it sits in front.
 */
data class DocBox(
    override val id: Long,
    val items: List<DocItem>,
    val x: Double,
    val y: Double,
    val width: Double,
    val wrapText: Boolean = true,
    /** In page layout: the page it's on (from 0), and [x], [y] are from that page's top-left corner. */
    val page: Int = 0,
    /** The layer it's in ([DocLayer.id]); free blocks start in Drawings. See Layers.kt. */
    val layer: Int = Layers.DRAWINGS,
    /** Its place in its layer's stack: higher is nearer the front. Ties: earlier in [Doc.boxes] is further back. */
    val z: Int = 0,
) : DocItem()

/**
 * A table you drew: its lines as you drew them ([lines], in the coordinates you drew them
 * in), the grid they make there ([grid]), and what's written in each cell, row by row from
 * the top left. Each cell wraps its own words; the layout stretches your lines to fit.
 * [xHeight]: the letter height it was drawn at, for working the grid out again.
 */
data class DocTable(
    override val id: Long,
    val lines: List<InkStroke>,
    val grid: TableGrid,
    val cells: List<List<DocItem>>,
    val xHeight: Double,
    /** How each column's writing sits across its cells ([CellAlign]); a column not listed is [CellAlign.AUTO]. */
    val align: List<Int> = emptyList(),
) : DocItem() {
    /** How column [c] is aligned. */
    fun alignOf(c: Int): Int = align.getOrElse(c) { CellAlign.AUTO }

    /** Column [c] aligned [a] (a [CellAlign]). */
    fun withAlign(c: Int, a: Int): DocTable {
        if (c !in 0 until grid.columns) return this
        val list = MutableList(grid.columns) { alignOf(it) }
        list[c] = a
        return copy(align = if (list.all { it == CellAlign.AUTO }) emptyList() else list)
    }

    /** Everything written in it, cell by cell. */
    val contents: List<DocItem> get() = cells.flatten()

    /** The cell holding [id], or -1. */
    fun cellOf(id: Long): Int = cells.indexOfFirst { c -> c.any { it.id == id } }

    fun withCell(i: Int, items: List<DocItem>) = copy(cells = cells.mapIndexed { j, c -> if (j == i) items else c })

    /**
     * With [more] lines added (ones the first look missed): the grid worked out again from
     * all of them, and what's written kept in the cell it was in (or the nearest one).
     */
    fun withLines(more: List<InkStroke>): DocTable {
        val all = lines + more
        val g = Tables.gridOfLines(all, xHeight) ?: return copy(lines = all)
        val to = Tables.rehome(grid, g)
        val cs = List(g.cellCount) { ArrayList<DocItem>() }
        cells.forEachIndexed { i, items -> cs[to.getOrElse(i) { cs.size - 1 }.coerceIn(0, cs.size - 1)].addAll(items) }
        return copy(lines = all, grid = g, cells = cs)
    }

    /**
     * A new empty row under row [r] (as tall as it), or a new column right of column [r]
     * (as wide) when [column]. Row [r] stretches to twice its size and a copy of its
     * bottom (or right) line, in your hand, divides it: everything else just moves along.
     */
    fun withAdded(r: Int, column: Boolean = false): DocTable {
        val edges = if (column) grid.cols else grid.rows
        if (r !in 0 until edges.size - 1) return this
        val h = edges[r + 1] - edges[r]
        val moved = edges.mapIndexed { i, e -> if (i <= r) e else e + h }
        val to = if (column) TableGrid(moved, grid.rows) else TableGrid(grid.cols, moved)
        val other = if (column) grid.rows else grid.cols
        val divider = Tables.trace(lines, !column, edges[r + 1], other.first(), other.last(), 0.7 * xHeight)
        val newEdges = edges.take(r + 2) + moved.drop(r + 1)
        val g = if (column) TableGrid(newEdges, grid.rows) else TableGrid(grid.cols, newEdges)
        val n = grid.columns
        val cs = ArrayList<List<DocItem>>()
        if (column) {
            for (row in 0 until grid.rowCount) for (c in 0..n) cs.add(when { c <= r -> cells[row * n + c]; c == r + 1 -> emptyList(); else -> cells[row * n + c - 1] })
        } else {
            cs.addAll(cells.subList(0, (r + 1) * n)); repeat(n) { cs.add(emptyList()) }; cs.addAll(cells.subList((r + 1) * n, cells.size))
        }
        val al = if (!column || align.isEmpty()) align else List(grid.columns + 1) { c -> when { c <= r -> alignOf(c); else -> alignOf(c - 1) } }
        return copy(lines = Tables.warp(lines, grid, to, 1.0, band = 0.6 * xHeight) + divider, grid = g, cells = cs, align = al)
    }

    /**
     * Without row [r] (or column [r] when [column]): its lines fold onto the ones beside it,
     * and what was written in it goes with it (undo brings it back). The last row or column stays.
     */
    fun without(r: Int, column: Boolean = false): DocTable {
        val edges = if (column) grid.cols else grid.rows
        if (edges.size <= 2 || r !in 0 until edges.size - 1) return this
        val h = edges[r + 1] - edges[r]
        val moved = edges.mapIndexed { i, e -> if (i <= r) e else e - h }
        val to = if (column) TableGrid(moved, grid.rows) else TableGrid(grid.cols, moved)
        val newEdges = moved.filterIndexed { i, _ -> i != r + 1 }
        val g = if (column) TableGrid(newEdges, grid.rows) else TableGrid(grid.cols, newEdges)
        val n = grid.columns
        val cs = ArrayList<List<DocItem>>()
        for (row in 0 until grid.rowCount) for (c in 0 until n) {
            if (if (column) c == r else row == r) continue
            cs.add(cells[row * n + c])
        }
        val al = if (!column || align.isEmpty()) align else (0 until grid.columns).filter { it != r }.map { alignOf(it) }
        return copy(lines = Tables.warp(lines, grid, to, 1.0, band = 0.6 * xHeight), grid = g, cells = cs, align = al)
    }

    companion object {
        /** A new, empty table from lines you drew. */
        fun of(lines: List<InkStroke>, grid: TableGrid, xHeight: Double) =
            DocTable(Doc.newId(), lines, grid, List(grid.cellCount) { emptyList() }, xHeight)
    }
}

/** [items] with [f] applied to the cells of any table among them. */
private fun cellsMapped(items: List<DocItem>, f: (List<DocItem>) -> List<DocItem>): List<DocItem> =
    if (items.none { it is DocTable }) items else items.map { if (it is DocTable) it.copy(cells = it.cells.map(f)) else it }

/** Where to put something: before an item, after one, or at the end in a new paragraph. */
sealed class Where {
    data class Before(val id: Long) : Where()
    data class After(val id: Long) : Where()
    object End : Where()
    object EndNewParagraph : Where()
    /** In cell [cell] of table [table], after what's there: the caret in an empty cell. */
    data class InCell(val table: Long, val cell: Int) : Where()
}

/**
 * A handwritten document: paragraphs of words and drawings, in reading order. Every
 * edit returns a new document, so keeping old ones is all Undo needs.
 */
/** What you've said about a document: its title (null: from its first heading or words), tags, and notes. */
data class DocMeta(
    val title: String? = null,
    /** Tags you typed (Details). */
    val tags: List<String> = emptyList(),
    val notes: String = "",
    /** The tags section: words written as tags, kept apart from the page's own writing. One word, one tag. */
    val head: List<DocWord> = emptyList(),
    /** Page layout: the paper it's laid out on. Null: it flows, wrapping at the screen's width. */
    val page: PageSetup? = null,
    /**
     * The layers, bottom to top. Empty means the usual two ([Layers.defaults]: Text, then
     * Drawings), which is what every document made before layers has. Read it through
     * [Doc.layers], never directly.
     */
    val layers: List<DocLayer> = emptyList(),
    /** Values kept with the page, by name: what its controls ([Doc.controls]) set. See Controls.kt. */
    val values: Map<String, String> = emptyMap(),
    /** What the drawings' sizes and places are true at; null in documents saved before it was kept. See [fitted]. */
    val drawnAt: DrawnAt? = null,
)

/** What a tag looks like: no leading "#", no stray commas, no spaces round it. */
object DocTags {
    fun clean(s: String): String = s.trim().trimStart('#').trim(',', ';', ' ').trim()

    /** The tag a written word says, or null if it isn't read yet or says nothing. */
    fun of(w: DocWord): String? = w.text?.text?.let { clean(it) }?.takeIf { it.isNotEmpty() && it != "…" && it != "?" }

    /** [typed] and the words in [head], each once (capitals don't make a second one), in that order. */
    fun combine(typed: List<String>, head: List<DocWord>): List<String> =
        (typed.map { clean(it) } + head.mapNotNull { of(it) }).filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    /** Tags in a typed line: split at commas and "#". */
    fun split(line: String): List<String> = line.split(',', '#', '\n').map { clean(it) }.filter { it.isNotEmpty() }
}

/** Every tag of this document: typed and written, each once. */
fun Doc.allTags(): List<String> = DocTags.combine(meta.tags, meta.head)

data class Doc(
    val id: String, val created: Long, val paragraphs: List<Paragraph>, val boxes: List<DocBox> = emptyList(),
    val meta: DocMeta = DocMeta(),
    /** Page layout's boxes of text, where they sit on the pages. Kept when it flows, for going back. */
    val frames: List<DocFrame> = emptyList(),
    /** Sliders, switches and the like placed on the page (Controls.kt). */
    val controls: List<DocControl> = emptyList(),
    /** Lines of construction kept with it: measured and settled on, never ink (Locus.kt). */
    val kept: List<KeptLine> = emptyList(),
    /** Marks pricked with the calipers: settled on, never ink (apparatus/Marks.kt). */
    val marks: List<dev.voidfemme.hone.core.apparatus.PageMark> = emptyList(),
) {

    /** Every word and drawing: the flow in reading order, then free blocks' contents. */
    // A document never changes (edits make a new one), so what's worked out from it is kept.
    val items: List<DocItem> by lazy {
        paragraphs.flatMap { p -> p.items.flatMap { if (it is DocTable) listOf(it) + it.contents else listOf(it) } } +
            boxes.flatMap { b -> b.items.flatMap { if (it is DocTable) listOf(it) + it.contents else listOf(it) } }
    }
    /** The tables, in reading order, then the ones floating in free blocks. */
    val tables: List<DocTable> by lazy {
        paragraphs.flatMap { p -> p.items.filterIsInstance<DocTable>() } + boxes.flatMap { b -> b.items.filterIsInstance<DocTable>() }
    }

    /** The free block that is just table [id] (a table floating beside the text), if it is one. */
    fun floatOf(id: Long): DocBox? = boxes.firstOrNull { b -> b.items.size == 1 && (b.items[0] as? DocTable)?.id == id }

    /**
     * Table [id], out of the flow, floating at ([x], [y]) x-heights (see [DocBox]) at most [width]
     * wide, in [layer] (null: where new drawings go). The text wraps round it. A table already
     * floating is just moved.
     */
    fun floatTable(id: Long, x: Double, y: Double, width: Double, wrapText: Boolean = true, layer: Int? = null): Doc {
        floatOf(id)?.let { return moveBox(it.id, x, y) }
        if (paragraphs.none { p -> p.items.any { it.id == id && it is DocTable } }) return this
        return place(setOf(id), x, y, width, wrapText, layer)
    }

    /** Floating table [id] back in the flow, in a paragraph of its own before the paragraph holding [before] (the end when null). */
    fun sinkTable(id: Long, before: Long? = null): Doc {
        val box = floatOf(id) ?: return this
        val d = copy(boxes = boxes.filter { it.id != box.id })
        val ps = d.paragraphs.toMutableList()
        val at = before?.let { b -> ps.indexOfFirst { p -> p.items.any { it.id == b || (it is DocTable && it.cellOf(b) >= 0) } } } ?: -1
        if (at < 0) ps.add(Paragraph(box.items)) else ps.add(at, Paragraph(box.items, frame = ps[at].frame))
        return d.copy(paragraphs = ps)
    }

    /** The table [id] is written in (or is), if any. */
    fun tableOf(id: Long): DocTable? = tables.firstOrNull { t -> t.id == id || t.cellOf(id) >= 0 }

    /**
     * Table (or drawing) [id] moved to a paragraph of its own, before the paragraph that
     * holds [before] (at the end when null): dragging a table up or down the page.
     */
    fun moveBlock(id: Long, before: Long?): Doc {
        val item = paragraphs.flatMap { it.items }.firstOrNull { it.id == id } ?: return this
        if (before == id) return this
        val d = remove(setOf(id))
        val at = before?.let { b -> d.paragraphs.indexOfFirst { p -> p.items.any { it.id == b || (it is DocTable && it.cellOf(b) >= 0) } } } ?: -1
        val ps = d.paragraphs.toMutableList()
        if (at < 0) ps.add(Paragraph(listOf(item))) else ps.add(at, Paragraph(listOf(item), frame = ps[at].frame))
        return d.copy(paragraphs = ps)
    }

    /** Table [id] back to the drawing it was made from, what was written in it in a paragraph after it. */
    fun unmakeTable(id: Long, keepLines: Boolean = true): Doc {
        val t = tables.firstOrNull { it.id == id } ?: return this
        val fig = if (keepLines) listOf(DocFigure(newId(), t.lines, Wrap.BLOCK)) else emptyList()
        val words = t.contents
        var d = this
        if (words.isNotEmpty()) d = d.insert(Where.After(id), words).breakBefore(words.first().id)
        d = if (fig.isEmpty()) d.remove(setOf(id)) else d.replace(setOf(id), fig)
        return d
    }

    /** [new] written into cell [cell] of table [table], after what's there. */
    fun addToCell(table: Long, cell: Int, new: List<DocItem>): Doc = update(table) { t ->
        t as DocTable
        if (cell !in t.cells.indices) t else t.withCell(cell, t.cells[cell] + new)
    }
    /** [everyTodo], looked for once: it is asked for at every tap and selection. */
    internal val todoList: List<Todo> by lazy { findTodos() }
    val words: List<DocWord> by lazy { items.filterIsInstance<DocWord>() }
    private val byKey: Map<String, DocWord> by lazy { words.associateBy { it.group.key } }

    /** The word whose shown strokes have this key (as the flow and the screen name words). */
    fun wordByKey(key: String): DocWord? = byKey[key]

    /** The free block holding [id], if it's in one. */
    fun boxOf(id: Long): DocBox? = boxes.firstOrNull { b -> b.id == id || b.items.any { it.id == id || (it is DocTable && it.cellOf(id) >= 0) } }

    fun find(id: Long): DocItem? = items.firstOrNull { it.id == id }

    /** (paragraph, index) of an item, or null. */
    fun position(id: Long): Pair<Int, Int>? {
        paragraphs.forEachIndexed { p, para -> para.items.indexOfFirst { it.id == id }.let { if (it >= 0) return p to it } }
        return null
    }

    fun insert(where: Where, new: List<DocItem>): Doc {
        if (new.isEmpty()) return this
        // next to something in a free block: into that block
        if (where is Where.InCell) return addToCell(where.table, where.cell, new)
        val anchor = when (where) { is Where.Before -> where.id; is Where.After -> where.id; else -> null }
        // next to something in a table's cell: into that cell
        if (anchor != null) tables.firstOrNull { it.cellOf(anchor) >= 0 }?.let { t ->
            val c = t.cellOf(anchor)
            val list = t.cells[c].toMutableList()
            val i = list.indexOfFirst { it.id == anchor }
            list.addAll(if (where is Where.Before) i else i + 1, new)
            return update(t.id) { t.withCell(c, list) }
        }
        boxes.firstOrNull { b -> b.items.any { it.id == anchor } }?.let { box ->
            val list = box.items.toMutableList()
            val i = list.indexOfFirst { it.id == anchor }
            list.addAll(if (where is Where.Before) i else i + 1, new)
            return copy(boxes = boxes.map { if (it.id == box.id) it.copy(items = list) else it })
        }
        val ps = paragraphs.map { it.items.toMutableList() }.toMutableList()
        val blanks = paragraphs.map { it.blank }.toMutableList()
        val tabs = paragraphs.map { it.indent }.toMutableList()
        val boxIds = paragraphs.map { it.frame }.toMutableList()
        when (where) {
            is Where.Before -> position(where.id)?.let { (p, i) -> ps[p].addAll(i, new) } ?: return insert(Where.End, new)
            is Where.After -> position(where.id)?.let { (p, i) -> ps[p].addAll(i + 1, new) } ?: return insert(Where.End, new)
            Where.End -> if (ps.isEmpty()) { ps.add(new.toMutableList()); blanks.add(0); tabs.add(0); boxIds.add(0) } else ps.last().addAll(new)
            Where.EndNewParagraph -> { ps.add(new.toMutableList()); blanks.add(0); tabs.add(0); boxIds.add(0) }
            is Where.InCell -> Unit
        }
        return copy(paragraphs = ps.mapIndexed { i, it -> Paragraph(it, blanks[i], tabs[i], boxIds[i]) })
    }

    /** A new paragraph of [new] at the end, with [blank] empty lines above it. */
    fun appendParagraph(new: List<DocItem>, blank: Int): Doc {
        if (new.isEmpty()) return this
        return copy(paragraphs = paragraphs + Paragraph(new, maxOf(0, blank)))
    }

    /** Changes the empty lines above the paragraph that starts with [id] (never below none). */
    fun addBlank(id: Long, delta: Int): Doc {
        val (p, i) = position(id) ?: return this
        if (i != 0) return this
        val para = paragraphs[p]
        val b = maxOf(0, para.blank + delta)
        if (b == para.blank) return this
        return copy(paragraphs = paragraphs.toMutableList().also { it[p] = para.copy(blank = b) })
    }

    /** Paragraph [p] set in one Tab level more ([delta] 1) or fewer (-1), between 0 and [MAX_INDENT]. */
    fun withIndent(p: Int, delta: Int): Doc {
        val para = paragraphs.getOrNull(p) ?: return this
        val n = (para.indent + delta).coerceIn(0, MAX_INDENT)
        if (n == para.indent) return this
        return copy(paragraphs = paragraphs.toMutableList().also { it[p] = para.copy(indent = n) })
    }

    /**
     * Paragraph [p] joined onto the end of the one before it (what Backspace does at a
     * paragraph's start). Its empty lines above go first, one at a time, so this only
     * joins once there are none. Returns this if there's nothing to join.
     */
    fun joinWithPrevious(p: Int): Doc {
        if (p <= 0 || p >= paragraphs.size) return this
        val a = paragraphs[p - 1]; val b = paragraphs[p]
        val ps = paragraphs.toMutableList()
        ps[p - 1] = a.copy(items = a.items + b.items)
        ps.removeAt(p)
        return copy(paragraphs = ps)
    }

    /** Without these items. Paragraphs left empty go too. */
    fun remove(ids: Set<Long>): Doc = copy(
        paragraphs = paragraphs.map { p -> p.copy(items = cellsMapped(p.items.filter { it.id !in ids }) { c -> c.filter { it.id !in ids } }) }.filter { it.items.isNotEmpty() },
        boxes = boxes.filter { it.id !in ids }.map { b -> b.copy(items = cellsMapped(b.items.filter { it.id !in ids }) { c -> c.filter { it.id !in ids } }) }.filter { it.items.isNotEmpty() },
    )

    /** Puts [new] where the first of [ids] was and removes all of [ids] (rewriting a selection). */
    fun replace(ids: Set<Long>, new: List<DocItem>): Doc {
        val first = items.firstOrNull { it.id in ids } ?: return insert(Where.End, new)
        return insert(Where.Before(first.id), new).remove(ids)
    }

    /**
     * [new] words, written or typed in place of [ids], dressed as the words they replace:
     * the first replaced word's link, marks, colours and quote go on every new word, and
     * its heading (kept on a paragraph's first word) on the first. Rewriting a linked or
     * bold word, or a heading's first word, used to drop all that.
     */
    fun styledLike(ids: Set<Long>, new: List<DocItem>): List<DocItem> {
        val old = items.firstOrNull { it.id in ids && it is DocWord } as DocWord? ?: return new
        val s = old.style
        if (s.plain) return new
        val rest = s.copy(heading = 0, notHeading = false)
        var first = true
        return new.map { item ->
            if (item !is DocWord) item
            else item.copy(style = if (first) s else rest).also { first = false }
        }
    }

    /** Moves [ids] (kept in their order) to [where], which must not be one of them. */
    fun move(ids: Set<Long>, where: Where): Doc {
        val moving = items.filter { it.id in ids }
        if (moving.isEmpty()) return this
        if (where is Where.Before && where.id in ids || where is Where.After && where.id in ids) return this
        return remove(ids).insert(where, moving)
    }

    fun update(id: Long, change: (DocItem) -> DocItem): Doc = copy(
        paragraphs = paragraphs.map { p -> p.copy(items = cellsMapped(p.items.map { if (it.id == id) change(it) else it }) { c -> c.map { if (it.id == id) change(it) else it } }) },
        boxes = boxes.map { b -> if (b.id == id) change(b) as DocBox else b.copy(items = cellsMapped(b.items.map { if (it.id == id) change(it) else it }) { c -> c.map { if (it.id == id) change(it) else it } }) },
    )

    /**
     * The things in [now] (by id) as they are there, the rest untouched. A table's lines and what is written in
     * its cells can both be in it. Not for blocks themselves.
     */
    fun updateAll(now: Map<Long, DocItem>): Doc {
        if (now.isEmpty()) return this
        // a table in [now] still has its old cells
        fun of(l: List<DocItem>): List<DocItem> = cellsMapped(if (l.none { it.id in now }) l else l.map { now[it.id] ?: it }) { c -> if (c.none { it.id in now }) c else c.map { now[it.id] ?: it } }
        return copy(paragraphs = paragraphs.map { p -> p.copy(items = of(p.items)) }, boxes = boxes.map { b -> b.copy(items = of(b.items)) })
    }

    /**
     * Paragraph [p] made a heading of [level] (1 to 4), or ordinary text with 0. A paragraph
     * started with "#" keeps its "#" hidden for a heading; made ordinary text, the "#" shows.
     */
    fun withHeading(p: Paragraph, level: Int): Doc {
        val words = p.items.filterIsInstance<DocWord>()
        if (words.isEmpty()) return this
        val marks = p.items.takeWhile { m -> m is DocWord && (m.text?.text?.trim()?.let { t -> t.isNotEmpty() && t.length <= 6 && t.all { it == '#' } } == true) }
            .map { it.id }.toSet()
        val first = p.items.drop(marks.size).firstOrNull { it is DocWord }?.id ?: return this
        var d = styled(marks) { it.copy(notHeading = level == 0) }
        d = d.styled(setOf(first)) { it.copy(heading = level) }
        // a level set on the "#" itself (before there was a word after it) goes
        return d.styled(marks) { it.copy(heading = 0) }
    }

    /** The paragraphs holding any of [ids]. */
    fun paragraphsOf(ids: Set<Long>): List<Paragraph> = paragraphs.filter { p -> p.items.any { it.id in ids } }

    /**
     * List numbers the app added that you then wrote yourself ("3." after its "3."):
     * the added one goes. Also when you wrote something else there that isn't a marker
     * on its own, the added marker stays. Returns this document when there's nothing to do.
     */
    fun dropDoubledMarkers(): Doc {
        val gone = HashSet<Long>()
        for (p in paragraphs) {
            val a = p.items.getOrNull(0) as? DocWord ?: continue
            if (!Lists.placedByApp(a)) continue
            val b = p.items.getOrNull(1) as? DocWord ?: continue
            val t = b.text?.text ?: continue
            if (Lists.marker(t) != null || Lists.todo(p.items.drop(1)) != null) gone.add(a.id)
        }
        return if (gone.isEmpty()) this else remove(gone)
    }

    /**
     * The list around paragraph [from] numbered straight through: starting from the
     * numbered item just before it (or [from] itself), every following item of the same
     * kind that has the wrong number, and what it should say. Empty when it's right.
     */
    /**
     * The paragraph a list item at [p] follows at its own level: the one just above it, past
     * any tabbed in deeper (a sub-list between two items). Null at the top, or when the
     * paragraph above is tabbed out less (the item starts a sub-list).
     */
    fun listAbove(p: Int): Int? {
        if (p !in paragraphs.indices) return null
        val level = paragraphs[p].indent
        var i = p - 1
        while (i >= 0 && paragraphs[i].indent > level) i--
        return i.takeIf { it >= 0 && paragraphs[it].indent == level }
    }

    fun renumberPlan(from: Int): List<Pair<DocWord, String>> {
        if (from !in paragraphs.indices) return emptyList()
        var start = from
        // a list only counts its own level: items tabbed in deeper (a sub-list) are skipped, and
        // one tabbed out (back to the parent list) ends it
        val level = paragraphs[from].indent
        listAbove(from)?.let { above -> if (Lists.markerOf(paragraphs[above])?.second?.kind?.let { it != Lists.Kind.BULLET } == true) start = above }
        val first = Lists.markerOf(paragraphs[start])?.second ?: return emptyList()
        if (first.kind == Lists.Kind.BULLET) return emptyList()
        val out = ArrayList<Pair<DocWord, String>>()
        var expected = first
        for (i in start + 1 until paragraphs.size) {
            if (paragraphs[i].indent > level) continue
            if (paragraphs[i].indent < level) break
            val (w, m) = Lists.markerOf(paragraphs[i]) ?: break
            if (m.kind != first.kind) break
            expected = Lists.next(expected)!!.copy(style = m.style)
            if (m.value != expected.value) out.add(w to Lists.text(expected))
        }
        return out
    }

    /**
     * Each numbered or lettered list in the flow: its items' paragraph indices in order, at
     * its own level (a tabbed-in sub-list is a list of its own). Bulleted lists aren't counted.
     */
    fun numberedLists(): List<List<Int>> {
        val taken = HashSet<Int>()
        val out = ArrayList<List<Int>>()
        for (start in paragraphs.indices) {
            if (start in taken) continue
            val first = Lists.markerOf(paragraphs[start])?.second ?: continue
            if (first.kind == Lists.Kind.BULLET) continue
            val level = paragraphs[start].indent
            val list = arrayListOf(start)
            for (i in start + 1 until paragraphs.size) {
                if (paragraphs[i].indent > level) continue
                if (paragraphs[i].indent < level) break
                val m = Lists.markerOf(paragraphs[i])?.second ?: break
                if (m.kind != first.kind) break
                list.add(i)
            }
            taken.addAll(list)
            out.add(list)
        }
        return out
    }

    /**
     * What [shiftListNumbers] did: the document with your own numbers moved to where they now
     * belong, and the list numbers it still has to write ([toWrite]: the marker word there now,
     * and what it should say), for places none of your numbers fits.
     */
    data class ListShift(val doc: Doc, val toWrite: List<Pair<Long, String>>)

    /**
     * After an edit that took items out of a list, put new ones in, or moved them ([before] is
     * the document as it was): every item from the first that changed place counts on again.
     * The numbers you wrote stay in their places down the list and the items move past them:
     * the item that is now third gets your "3." (from wherever it now is, or from the item
     * that was taken out). Only a place with none of your numbers for it (the end of a list
     * that grew) is left in [ListShift.toWrite]. Items added only at the end, a list that was
     * split off another, and lists the edit didn't touch keep the numbers they have.
     */
    fun shiftListNumbers(before: Doc): ListShift {
        if (before.paragraphs === paragraphs) return ListShift(this, emptyList())
        val lists = numberedLists()
        if (lists.isEmpty()) return ListShift(this, emptyList())
        val beforeLists = before.numberedLists()
        // where each item was: any of its paragraph's items, to its (list, place)
        val was = HashMap<Long, Pair<Int, Int>>()
        beforeLists.forEachIndexed { li, l -> l.forEachIndexed { o, p -> for (it in before.paragraphs[p].items) was[it.id] = li to o } }
        val now = HashMap<Long, Pair<Int, Int>>()
        lists.forEachIndexed { li, l -> l.forEachIndexed { o, p -> for (it in paragraphs[p].items) now[it.id] = li to o } }
        fun placeOf(map: Map<Long, Pair<Int, Int>>, p: Paragraph) = p.items.firstNotNullOfOrNull { map[it.id] }
        val here = words.mapTo(HashSet()) { it.id }

        val swaps = HashMap<Long, DocWord>()
        val toWrite = ArrayList<Pair<Long, String>>()
        lists.forEachIndexed { li, list ->
            val marks = list.map { Lists.markerOf(paragraphs[it])!! }
            val kind = marks[0].second.kind
            val from = list.map { placeOf(was, paragraphs[it]) }
            // the first item that's new or has moved up or down
            val k = from.indices.firstOrNull { j -> from[j]?.second != j } ?: return@forEachIndexed
            // only new items at the end: the numbers on them are as you wrote them
            if ((k until list.size).all { from[it] == null }) return@forEachIndexed
            // the lists this one was made from
            val sources = from.mapNotNull { it?.first }.toSet()
            val start = if (k > 0) marks[k - 1].second.value + 1 else {
                val src = from[0]?.first
                if (src == null) marks[0].second.value
                else {
                    val head = beforeLists[src][0]
                    val headNow = placeOf(now, before.paragraphs[head])
                    // a list split off the one above it keeps its numbers
                    if (headNow != null && headNow.first != li) return@forEachIndexed
                    Lists.markerOf(before.paragraphs[head])?.second?.value ?: marks[0].second.value
                }
            }
            // your numbers for this list: on its items now, and on items the edit took out
            val pool = ArrayList<Pair<DocWord, Lists.Marker>>()
            for (j in k until list.size) pool.add(marks[j])
            for (s in sources) for (p in beforeLists[s]) {
                val (w, m) = Lists.markerOf(before.paragraphs[p]) ?: continue
                if (w.id !in here && m.kind == kind) pool.add(w to m)
            }
            val used = HashSet<Long>()
            for (j in k until list.size) {
                val (slot, m) = marks[j]
                val value = start + (j - k)
                val pick = pool.filter { (w, pm) -> pm.value == value && w.id !in used }
                    .minWithOrNull(compareBy<Pair<DocWord, Lists.Marker>>({ if (Lists.typedByApp(it.first)) 1 else 0 }, { if (it.first.id == slot.id) 0 else 1 }, { if (it.second.style == m.style) 0 else 1 }))
                when {
                    pick != null -> { used.add(pick.first.id); if (pick.first.id != slot.id) swaps[slot.id] = movedMarker(pick.first, slot) }
                    m.value != value -> toWrite.add(slot.id to Lists.text(Lists.Marker(kind, value, m.style)))
                }
            }
        }
        if (swaps.isEmpty()) return ListShift(this, toWrite)
        var d = this
        for ((id, w) in swaps) d = d.update(id) { w }
        return ListShift(d, toWrite)
    }

    /** Your number [ink] put in place of [slot]: its ink (with new stroke ids) and reading, [slot]'s size and style. */
    private fun movedMarker(ink: DocWord, slot: DocWord): DocWord {
        fun fresh(ss: List<InkStroke>) = ss.map {
            val tags = if (it.tags[Tags.AUTO_MARKER] == "1") it.tags else it.tags + (Tags.AUTO_MARKER to Lists.MOVED)
            InkStroke(it.points, it.color, it.width, InkStroke.nextId(), tags)
        }
        return ink.copy(id = newId(), main = fresh(ink.main), minor = fresh(ink.minor), repaired = ink.repaired?.let { fresh(it) },
            size = slot.size, style = slot.style, checked = null, box = null)
    }

    /**
     * [clip] (paragraphs, as copied) put in at [where]: copies with new ids, the first
     * paragraph's items joining the one at [where], the rest as paragraphs after it.
     * Returns the document and the index of the paragraph the paste started in.
     */
    fun paste(clip: List<List<DocItem>>, where: Where): Pair<Doc, Int> {
        val copies = clip.map { items -> items.mapNotNull { copyOf(it) } }.filter { it.isNotEmpty() }
        if (copies.isEmpty()) return this to -1
        var d = insert(where, copies.flatten())
        for (para in copies.drop(1)) d = d.breakBefore(para.first().id)
        // copied from the start of a paragraph, at the start of one: a paragraph of its own
        val p = d.position(copies.first().first().id)?.first ?: -1
        return d to p
    }

    /** [item] with new ids, its strokes too (stroke ids must be unique in a document). */
    private fun copyOf(item: DocItem): DocItem? {
        fun fresh(ss: List<InkStroke>) = ss.map { InkStroke(it.points, it.color, it.width, InkStroke.nextId(), it.tags) }
        return when (item) {
            is DocWord -> item.copy(id = newId(), main = fresh(item.main), minor = fresh(item.minor), repaired = item.repaired?.let { fresh(it) })
            is DocFigure -> item.copy(id = newId(), strokes = fresh(item.strokes), live = item.live.map { l -> l.copy(frames = l.frames.map { fresh(it) }) })
            is DocBox -> null
            is DocTable -> item.copy(id = newId(), lines = fresh(item.lines), cells = item.cells.map { c -> c.mapNotNull { copyOf(it) } })
        }
    }

    /** The words [ids] with their style changed by [change]. */
    fun styled(ids: Set<Long>, change: (WordStyle) -> WordStyle): Doc = copy(
        paragraphs = paragraphs.map { p -> p.copy(items = cellsMapped(p.items) { c -> c.map { if (it is DocWord && it.id in ids) it.copy(style = change(it.style)) else it } }
            .map { if (it is DocWord && it.id in ids) it.copy(style = change(it.style)) else it }) },
        boxes = boxes.map { b -> b.copy(items = cellsMapped(b.items) { c -> c.map { if (it is DocWord && it.id in ids) it.copy(style = change(it.style)) else it } }
            .map { if (it is DocWord && it.id in ids) it.copy(style = change(it.style)) else it }) },
    )

    /**
     * Paragraph [p] as a heading: when it starts with a "#" word ("##" = 2) that word is
     * its [HeadingMark.marker] and isn't shown (the rest is set as the heading); or its
     * first word was made a heading directly. Null for ordinary text.
     */
    fun headingMark(p: Paragraph): HeadingMark? {
        if (p.items.size > 1 && MarginMarks.isMark(p.items[0])) return headingMark(p.copy(items = p.items.drop(1)))
        val w = p.items.firstOrNull() as? DocWord ?: return null
        // "#", "##", or "#" written twice as two words
        val marks = p.items.takeWhile { m ->
            val t = (m as? DocWord)?.text?.text?.trim()
            m is DocWord && !m.style.notHeading && t != null && t.isNotEmpty() && t.length <= 6 && t.all { it == '#' }
        }.map { it as DocWord }
        if (marks.isNotEmpty() && p.items.size > marks.size) {
            // a level set directly, on the first word you can see, wins over the "#"s
            val picked = (p.items[marks.size] as? DocWord)?.style?.heading ?: 0
            return HeadingMark((if (picked > 0) picked else marks.sumOf { (it.text?.text ?: "").trim().length }).coerceAtMost(4), marks)
        }
        if (w.style.heading > 0) return HeadingMark(w.style.heading.coerceAtMost(4), emptyList())
        return null
    }


    /**
     * Glues the words [ids] into one, where the first of them is, with their ink in the
     * order you wrote it: for a word the recognizer cut in two. It's read again.
     */
    fun join(ids: Set<Long>): Doc {
        val ws = words.filter { it.id in ids }
        if (ws.size < 2) return this
        val first = ws.first()
        val joined = first.copy(
            main = ws.flatMap { it.main }.sortedBy { it.points.firstOrNull()?.timeMs ?: 0L },
            minor = ws.flatMap { it.minor },
            text = null, repaired = null, repairKeepsMarks = true,
            firstRead = ws.joinToString(" ") { it.shownReading() ?: it.text?.text ?: "?" },
        )
        return update(first.id) { joined }.remove(ids - first.id)
    }

    /**
     * List items that ended up in one paragraph ("1. this 2. that") each start their own:
     * a paragraph that starts with a numbered or lettered marker is split before the
     * next marker in the sequence.
     */
    fun splitLists(): Doc {
        val out = ArrayList<Paragraph>()
        var changed = false
        for (p in paragraphs) {
            var rest = p.items
            var blank = p.blank   // the empty lines stay above the first part
            while (true) {
                // to-do items: each "-[]" starts the next
                if (Lists.todo(rest) != null) {
                    val after = Lists.todo(rest)!!.first
                    val at = (after until rest.size).firstOrNull { Lists.todo(rest.subList(it, rest.size)) != null } ?: break
                    out.add(Paragraph(rest.subList(0, at), blank, p.indent, p.frame)); blank = 0
                    rest = rest.subList(at, rest.size)
                    changed = true
                    continue
                }
                val m = (rest.firstOrNull() as? DocWord)?.text?.text?.let { Lists.marker(it) } ?: break
                val next = Lists.next(m) ?: break
                val at = rest.indexOfFirst { it is DocWord && it !== rest[0] && it.text?.text?.let { t -> Lists.marker(t) } == next }
                if (at <= 0) break
                out.add(Paragraph(rest.subList(0, at), blank, p.indent, p.frame)); blank = 0
                rest = rest.subList(at, rest.size)
                changed = true
            }
            out.add(if (rest === p.items) p else Paragraph(rest, blank, p.indent, p.frame))
        }
        return if (changed) copy(paragraphs = out) else this
    }

    /**
     * Takes [ids] out of wherever they are and puts them in a new free block, on top of
     * [layer]'s stack. [layer] null: the layer of the free block the first of them was in,
     * or else where new drawings go ([newItemLayer], adding a
     * Drawings layer if there's none to put it in).
     */
    fun place(ids: Set<Long>, x: Double, y: Double, width: Double, wrapText: Boolean = true, layer: Int? = null): Doc {
        val moving = items.filter { it.id in ids }
        if (moving.isEmpty()) return this
        val own = layer?.takeIf { l -> layers.any { it.id == l } } ?: boxOf(moving.first().id)?.let { layerOfBox(it) }
        val (base, into) = if (own != null) this to own else withDrawingLayer()
        val rest = base.remove(ids)
        return rest.copy(boxes = rest.boxes + DocBox(newId(), moving, x, y, width, wrapText, layer = into, z = rest.topZ(into) + 1))
    }

    /** Drawings still in the flow (not in a free block or a table's cell), by id. */
    fun flowFigures(): List<DocFigure> = paragraphs.flatMap { p -> p.items.filterIsInstance<DocFigure>() }

    /**
     * Pins every drawing in the flow at the spot [spots] gives for it (a free block there,
     * text still flowing around it), so it keeps that place and size from now on. Drawings
     * without a spot stay in the flow.
     */
    fun pinFigures(spots: Map<Long, FigureSpot>): Doc {
        var d = this
        for (f in flowFigures()) {
            val s = spots[f.id] ?: continue
            d = d.place(setOf(f.id), s.x, s.y, s.width)
        }
        return d
    }

    /** Moves a free block. */
    fun moveBox(id: Long, x: Double, y: Double): Doc =
        copy(boxes = boxes.map { if (it.id == id) it.copy(x = x, y = y) else it })

    /** Returns a free block's contents to the flow at [where]; drawings come back in the line, as you asked. */
    fun unbox(id: Long, where: Where): Doc {
        val box = boxes.firstOrNull { it.id == id } ?: return this
        val back = box.items.map { if (it is DocFigure) it.copy(wrap = Wrap.INLINE) else it }
        return copy(boxes = boxes.filter { it.id != id }).insert(where, back)
    }

    /** Every drawing, wherever it lives (flow, free block, table cell). */
    fun allFigures(): List<DocFigure> {
        val out = ArrayList<DocFigure>()
        fun scan(items: List<DocItem>) { for (i in items) when (i) { is DocFigure -> out.add(i); is DocTable -> i.cells.forEach { scan(it) }; is DocBox -> scan(i.items); else -> Unit } }
        paragraphs.forEach { scan(it.items) }
        scan(boxes)
        return out
    }

    /** The drawing whose [Flow.figureKey] is [key], or null. */
    fun figureByKey(key: String): DocFigure? = allFigures().firstOrNull { Flow.figureKey(it.strokes) == key }

    /** [link] set (or taken off with null) on the words and drawings [ids]. */
    fun linked(ids: Set<Long>, link: String?): Doc {
        val d = styled(ids) { it.copy(link = link) }
        var out = d
        for (f in d.allFigures()) if (f.id in ids) out = out.update(f.id) { (it as DocFigure).copy(link = link) }
        return out
    }

    /** Starts a new paragraph at [id] (it and what follows move into it), [blank] empty lines down. */
    fun breakBefore(id: Long, blank: Int = 0): Doc {
        val (p, i) = position(id) ?: return this
        if (i == 0) return if (blank > 0) addBlank(id, blank) else this
        val ps = paragraphs.toMutableList()
        val items = ps[p].items
        ps[p] = ps[p].copy(items = items.subList(0, i))
        ps.add(p + 1, Paragraph(items.subList(i, items.size), blank, ps[p].indent, ps[p].frame))
        return copy(paragraphs = ps)
    }

    /** Joins the paragraph holding [id] onto the one before it. */
    fun joinBefore(id: Long): Doc {
        val (p, _) = position(id) ?: return this
        if (p == 0) return this
        val ps = paragraphs.toMutableList()
        ps[p - 1] = ps[p - 1].copy(items = ps[p - 1].items + ps[p].items)
        ps.removeAt(p)
        return copy(paragraphs = ps)
    }

    /**
     * The document as the flow lays it out. Drawings on their own line ([Wrap.BLOCK],
     * [Wrap.CENTER]) sit between the parts of the paragraph around them; floating and
     * in-line ones stay in it.
     */
    fun toFlow(): List<FlowBlock> = flow
    private val flow: List<FlowBlock> by lazy { flowOf(paragraphs) }

    /** [ps] (some of this document's paragraphs) as the flow lays them out: one box of text in page layout. */
    fun flowOf(ps: List<Paragraph>): List<FlowBlock> {
        val out = ArrayList<FlowBlock>()
        for (p in ps) {
            var run = ArrayList<FlowItem>()
            // a list item: its marker sits out at the margin, the text hangs past it
            val markerWords = Lists.todo(p.items)?.first
                ?: if (MarginMarks.isMark(p.items.firstOrNull()) || (p.items.firstOrNull() as? DocWord)?.text?.text?.let { Lists.marker(it) } != null) 1 else 0
            val listItem = markerWords > 0
            // "#" starting it: a heading, set bigger and bold, its "#" not shown
            val heading = headingMark(p)
            val level = heading?.level ?: 0
            val quote = p.items.any { it is DocWord } && p.items.all { it !is DocWord || it.style.quote }
            // a to-do: its "- [ ]" drawn neat at your letter size, a ticked one's line muted
            val todo = Lists.todo(p.items)
            val todoIds = todo?.let { (n, _) -> p.items.take(n).map { it.id }.toSet() }.orEmpty()
            val state = todo?.let { (n, w) -> BoxState.of(w, Lists.todoText(p.items, n)) } ?: BoxState.OPEN
            val faint = state.closed
            val dash = todo != null && Lists.todoText(p.items, todo.first).firstOrNull()?.let { it in "-–—•*" } == true
            var firstRun = true
            // the paragraph's empty lines go above whatever comes first in it
            var blank = p.blank
            fun close() {
                if (run.isEmpty()) return
                out.add(FlowBlock.Paragraph(run, markerItems = if (listItem && firstRun) markerWords else 0, hanging = listItem && !firstRun, blankLines = blank,
                    heading = level, quote = quote, indent = p.indent))
                blank = 0
                firstRun = false
                run = ArrayList()
            }
            for (item in p.items) when (item) {
                is DocBox -> Unit
                is DocTable -> {
                    // a table: its own block, between the parts of the paragraph around it
                    close()
                    out.add(tableBlock(item, blank))
                    blank = 0
                }
                is DocWord -> if (heading == null || heading.markers.none { it === item }) run.add(FlowItem.Word(item.group, item.size,
                    Look.of(item.style, heading = level > 0).let { lk ->
                        when {
                            item.id in todoIds -> lk.copy(todo = if (item.id == p.items.first().id) (if (state == BoxState.DONE) 2 else 1) else 3, todoDash = dash, muted = faint, box = state)
                            faint -> lk.copy(muted = true)
                            else -> lk
                        }
                    }, number = Numbers.isSumPart(item.text?.text)))
                is DocFigure -> {
                    val wrap = if (item.wrap == Wrap.AUTO) Wrap.BLOCK else item.wrap
                    if (wrap.floats || wrap == Wrap.INLINE) run.add(FlowItem.Figure(item.strokes, wrap, item.scale))
                    else {
                        close()
                        out.add(FlowBlock.Figure(item.strokes, wrap, item.scale, blankLines = blank))
                        blank = 0
                    }
                }
            }
            close()
        }
        return out
    }

    /** Free blocks, for the flow to place and wrap text around. */
    fun toBoxes(): List<FlowBox> = flowBoxes
    private val flowBoxes: List<FlowBox> by lazy { boxes.map { b ->
        val table = b.items.singleOrNull() as? DocTable
        val done = doneIn(b.items)
        FlowBox(b.items.map { item ->
            when (item) {
                is DocWord -> FlowItem.Word(item.group, item.size, Look.of(item.style).copy(muted = item.id in done))
                is DocFigure -> FlowItem.Figure(item.strokes, Wrap.INLINE, item.scale)
                is DocBox -> FlowItem.Figure(emptyList(), Wrap.INLINE, 1.0)
                is DocTable -> FlowItem.Figure(emptyList(), Wrap.INLINE, 1.0)
            }
        }, b.x, b.y, b.width, wrapsText(b), b.id, table?.let { tableBlock(it, 0) })
    } }

    /** Table [t] as the flow lays it out, [blank] empty lines above it. */
    private fun tableBlock(t: DocTable, blank: Int) = FlowBlock.Table(t.id, t.lines, t.grid, t.cells.map { c -> val done = doneIn(c); c.mapNotNull { flowItemOf(it, done) } }, blankLines = blank,
        align = List(t.grid.columns) { t.alignOf(it) })

    /** The words of the ticked to-dos in a cell or a free block: drawn faint, as on a line. */
    private fun doneIn(items: List<DocItem>): Set<Long> = Gather.todosIn(items, false).filter { it.state.closed }.flatMapTo(HashSet()) { t -> t.words.map { it.id } }

    /** A word or drawing in a table's cell, as the flow lays it out. */
    private fun flowItemOf(item: DocItem, done: Set<Long>): FlowItem? = when (item) {
        is DocWord -> FlowItem.Word(item.group, item.size, Look.of(item.style).let { if (item.id in done) it.copy(muted = true) else it }, number = Numbers.isSumPart(item.text?.text))
        is DocFigure -> FlowItem.Figure(item.strokes, Wrap.INLINE, item.scale)
        else -> null
    }

    /** Every word as its own line, measured as written, plus the drawings: what cleanup works on. */
    fun layout(): PageLayout = PageLayout(
        words.map { TextLine(listOf(it.group), it.metrics) },
        items.filterIsInstance<DocFigure>().flatMap { it.strokes },
        emptyList(),
    )

    /** Each word's baseline and size in its ink as written, for showing it before cleanup. */
    fun rawFrames(): Map<String, WordFrame> = rawWordFrames
    private val rawWordFrames: Map<String, WordFrame> by lazy {
        words.associate { w ->
            val g = w.group
            g.key to WordFrame(w.metrics.baseline.y(g.box.centerX), w.metrics.xHeight)
        }
    }

    companion object {
        private val counter = AtomicLong(System.currentTimeMillis() shl 8)
        fun newId(): Long = counter.incrementAndGet()

        fun empty(id: String, created: Long = System.currentTimeMillis()) = Doc(id, created, emptyList())

        /**
         * Words and drawings in freshly written ink, in reading order. Each word keeps the
         * measurements of the line it was written on. Strokes tagged as doodles, or too
         * big to be letters, become drawings with [wrap].
         */
        fun capture(strokes: List<InkStroke>, wrap: Wrap = Wrap.BLOCK, texts: (WordGroup) -> WordText? = { null }, params: LayoutParams = LayoutParams()): List<DocItem> {
            val layout = Layout.analyze(strokes, params)
            val out = ArrayList<DocItem>()
            for (line in layout.lines) for (w in line.words.sortedBy { it.box.minX }) {
                out.add(DocWord(newId(), w.main, w.minor, line.metrics, texts(w)))
            }
            val loose = layout.doodles + layout.unsure
            if (loose.isNotEmpty()) out.add(DocFigure(newId(), loose, wrap))
            return out
        }

        /**
         * A whole page as a document: paragraphs found the way the flowing view finds
         * them, drawings kept with the wrap they had there. [texts] gives what was known
         * about each word (by its key on the page).
         */
        fun fromPage(id: String, created: Long, strokes: List<InkStroke>, texts: (String) -> WordText?): Doc {
            val layout = Layout.analyze(strokes)
            val paragraphs = ArrayList<Paragraph>()
            for (block in Flow.blocks(layout)) when (block) {
                is FlowBlock.Paragraph -> paragraphs.add(Paragraph(block.items.map { item ->
                    when (item) {
                        is FlowItem.Word -> {
                            val metrics = layout.lineOf(item.group)?.metrics ?: Metrics.estimate(item.group.main.map { it.points.vecs() }, 40.0)
                            DocWord(newId(), item.group.main, item.group.minor, metrics, texts(item.group.key))
                        }
                        is FlowItem.Figure -> DocFigure(newId(), item.strokes, item.wrap, item.scale)
                    }
                }))
                is FlowBlock.Figure -> paragraphs.add(Paragraph(listOf(DocFigure(newId(), block.strokes, block.wrap, block.scale))))
                is FlowBlock.Table -> Unit
            }
            return Doc(id, created, paragraphs)
        }
    }
}

/** Cuts a word into several at the strokes that start new words ([breaks]); dots go to the nearest part. */
fun DocWord.splitAt(breaks: Collection<InkStroke>): List<DocWord> {
    val starts = breaks.mapTo(HashSet()) { it.id }
    val sorted = main.sortedBy { s -> s.points.minOf { it.x } }
    val parts = ArrayList<MutableList<InkStroke>>()
    for (s in sorted) { if (parts.isEmpty() || s.id in starts) parts.add(ArrayList()); parts.last().add(s) }
    if (parts.size < 2) return listOf(this)
    val boxes = parts.map { p -> Box.of(p.flatMap { it.points.vecs() })!! }
    val minors = parts.map { ArrayList<InkStroke>() }
    for (m in minor) {
        val cx = m.points.map { it.x.toDouble() }.average()
        val i = boxes.indices.minBy { k -> val b = boxes[k]; if (cx in b.minX..b.maxX) 0.0 else minOf(kotlin.math.abs(cx - b.minX), kotlin.math.abs(cx - b.maxX)) }
        minors[i].add(m)
    }
    return parts.mapIndexed { i, p -> DocWord(Doc.newId(), p.sortedBy { it.points.first().timeMs }, minors[i], metrics, null, size, firstRead = firstRead, style = style) }
}

/**
 * Where ink written into the flowing document belongs, from where it was written
 * relative to the words on screen ([placed], in screen coordinates).
 */
object DocWrite {
    /**
     * Where a drawing whose ink fills [ink] on the page (document coordinates) sits as a free
     * block: from the left margin and from the top ([top]), in x-heights ([xh]) of the
     * document's letters, so its bottom edge lands exactly where it is now.
     */
    fun figureSpot(ink: Box, left: Double, top: Double, xh: Double) =
        FigureSpot((ink.minX - left) / xh, (ink.maxY - top - 2.0 * xh) / xh, ink.width / xh + 1.0)


    /**
     * The insertion point for ink at [ink]: after the word to its left on the line it
     * was written on, before that line's first word if it's left of everything, at the
     * end if below everything (in a new paragraph if well below).
     */
    fun where(placed: List<Placed>, ink: Box, lineHeight: Double): Pair<String?, Boolean> {
        val words = placed.filter { !it.key.startsWith("f:") }
        if (words.isEmpty()) return null to false
        val rows = words.groupBy { it.line }.toSortedMap().values.map { r -> r.sortedBy { it.box.minX } }
        val bottom = words.maxOf { it.box.maxY }
        if (ink.minY > bottom + 1.5 * lineHeight) return null to true          // a new paragraph at the end
        // the row whose middle band is nearest the ink's middle
        val mid = (ink.minY + ink.maxY) / 2
        val row = rows.minBy { r -> kotlin.math.abs((r.minOf { it.box.minY } + r.maxOf { it.box.maxY }) / 2 - mid) }
        val left = row.lastOrNull { it.box.centerX < ink.minX }
        return if (left != null) left.key to false else row.first().key to true   // (key, before?)
    }

    /**
     * How a drawing drawn at [ink] should sit: beside lines of text, it floats on that
     * side; otherwise its own line, centred if drawn near the middle of [width].
     */
    fun wrapFor(placed: List<Placed>, ink: Box, width: Double): Wrap {
        val beside = placed.filter { p -> !p.key.startsWith("f:") && p.box.maxY > ink.minY && p.box.minY < ink.maxY }
        if (beside.isNotEmpty()) return if (ink.centerX < width / 2) Wrap.LEFT else Wrap.RIGHT
        return if (kotlin.math.abs(ink.centerX - width / 2) < 0.12 * width) Wrap.CENTER else Wrap.BLOCK
    }
}

/**
 * Dots, crosses, ticks and accents, and which word they belong to. Measured on the ink
 * as written (where your pen actually was), not where the document shows the word now.
 */
object Marks {
    /** Every stroke small next to letters [xh] tall: a dot, a tick, a short bar. */
    fun small(strokes: List<InkStroke>, xh: Double): Boolean = strokes.isNotEmpty() && strokes.all { s ->
        val b = Box.of(s.points.vecs()) ?: return@all true
        // a dot or tick; or a thin bar, which can cross two or three t's at once
        maxOf(b.width, b.height) <= 0.5 * xh || (b.height <= 0.3 * xh && b.width <= 3.0 * xh)
    }

    /**
     * The word among [words] that [strokes] were written onto or just beside (above it,
     * as far as an i's dot goes), or null. The closest wins.
     */
    fun ownerOf(strokes: List<InkStroke>, words: List<DocWord>): DocWord? {
        val b = Box.of(strokes.flatMap { it.points.vecs() }) ?: return null
        var best: DocWord? = null
        var bestD = Double.MAX_VALUE
        for (w in words) {
            val xh = w.metrics.xHeight
            if (!small(strokes, xh)) continue
            val r = w.written.box
            val cx = b.centerX
            val cy = b.centerY
            if (cx < r.minX - 0.2 * xh || cx > r.maxX + 0.35 * xh || cy < r.minY - 1.2 * xh || cy > r.maxY + 0.4 * xh) continue
            val d = maxOf(0.0, r.minX - cx, cx - r.maxX) + 0.25 * maxOf(0.0, r.minY - cy, cy - r.maxY) + 1e-3 * kotlin.math.abs(cx - r.centerX)
            if (d < bestD) { bestD = d; best = w }
        }
        return best
    }
}

/** [marks] added to word [owner]'s dots and crosses; it's read again unless you confirmed its text. */
fun Doc.attachMarks(owner: Long, marks: List<InkStroke>): Doc = update(owner) { item ->
    val w = item as? DocWord ?: return@update item
    w.copy(minor = w.minor + marks, text = w.text?.takeIf { it.confirmed })
}

/**
 * Small items that are really a word's dots and crosses, written after the word had
 * already joined the document: each with its word. Only words within [reach] items count.
 * Items you've confirmed as letters are left alone.
 */
fun Doc.strayMarks(reach: Int = 30): List<Pair<DocWord, DocWord>> {
    val flat = paragraphs.flatMap { it.items }
    val stray = HashSet<Long>()
    val found = ArrayList<Pair<DocWord, DocWord>>()
    for ((i, item) in flat.withIndex()) {
        if (item !is DocWord) continue
        if (item.text?.confirmed == true && item.text.text?.any { it.isLetterOrDigit() } == true) continue
        val strokes = item.written.strokes
        val near = flat.subList(maxOf(0, i - reach), minOf(flat.size, i + reach + 1))
            .filterIsInstance<DocWord>().filter { it.id != item.id && it.id !in stray && !Marks.small(it.written.strokes, it.metrics.xHeight) }
        val owner = Marks.ownerOf(strokes, near) ?: continue
        stray.add(item.id)
        found.add(item to owner)
    }
    return found
}

/** Moves every stray dot and cross ([strayMarks]) back into its word. Returns the new document and how many. */
fun Doc.tidyStrayMarks(): Pair<Doc, Int> {
    val pairs = strayMarks()
    var d = this
    for ((s, owner) in pairs) d = d.remove(setOf(s.id)).attachMarks(owner.id, s.written.strokes)
    return d to pairs.size
}

/** List markers: "1." "2)" "(3)" "a." "б)" for ordered lists, "-" "•" "*" for bullets. */
object Lists {
    enum class Kind { NUMBER, LETTER, BULLET }
    data class Marker(val kind: Kind, val value: Int, val style: String)

    private val number = Regex("^\\(?(\\d{1,3})([.):])$")
    private val letter = Regex("^\\(?([a-zA-Zа-яА-ЯёЁ])([.)])$")
    private const val BULLETS = "-–—•*·▪●○◦"

    /** [text] as a list marker, or null. */
    fun marker(text: String): Marker? {
        val t = text.trim()
        number.find(t)?.let { m -> return Marker(Kind.NUMBER, m.groupValues[1].toInt(), (if (t.startsWith("(")) "(" else "") + m.groupValues[2]) }
        letter.find(t)?.let { m ->
            val c = m.groupValues[1][0]
            return Marker(Kind.LETTER, c.code, (if (t.startsWith("(")) "(" else "") + m.groupValues[2] + (if (c.isUpperCase()) "A" else "a"))
        }
        if (t.length == 1 && t[0] in BULLETS) return Marker(Kind.BULLET, 0, t)
        return null
    }

    /** Partly done, or dropped, as vimwiki has it: only in square brackets, since "(o)" may be anything. */
    private const val PART = "^[-–•*]?\\s*\\[\\s*[.oOоО–—-]\\s*]$"
    private val todoFull = Regex("^[-–•*]?\\s*[\\[(]\\s*([xXхХ✓✔vV]?)\\s*[\\])]$|^[☐☑☒□]$|$PART")
    private val misreadBox = Regex("^[-–•*]?[\\[(][xXхХ✓✔vV]?[JjlI1|]$")
    private val box = Regex("^[\\[(]\\s*([xXхХ✓✔vV]?)\\s*[\\])]$|^[☐☑☒□]$|$PART")

    /**
     * A to-do item's start among [items]: "-[]" or "[ ]" or "☐" as one word, or a "-"
     * followed by "[]". Returns how many words the marker takes and the box's word.
     */
    fun todo(items: List<DocItem>): Pair<Int, DocWord>? {
        val a = items.getOrNull(0) as? DocWord ?: return null
        val ta = a.text?.text?.trim() ?: return null
        if (todoFull.matches(ta)) return 1 to a
        val b = items.getOrNull(1) as? DocWord ?: return null
        val tb = b.text?.text?.trim() ?: return null
        if (ta.length == 1 && ta[0] in BULLETS && box.matches(tb)) return 2 to b
        // read in pieces where the pen lifted: "-[" "]", "-" "[" "]", "[" "x]"
        for (n in 2..3) {
            val ws = items.take(n).map { (it as? DocWord)?.text?.text?.trim() ?: return null }
            if (ws.size < n || ws.any { it.isEmpty() || it.length > 3 }) return null
            val joined = ws.joinToString("")
            // the closing bracket is often read as a J, l or 1 ("[ J")
            if (todoFull.matches(joined) || misreadBox.matches(joined)) return n to (items[n - 1] as DocWord)
        }
        return null
    }

    /** What the first [n] words of a to-do say, run together ("-[x]"). */
    fun todoText(items: List<DocItem>, n: Int): String = items.take(n).joinToString("") { (it as? DocWord)?.text?.text?.trim() ?: "" }

    /** Whether a to-do box as read is ticked: [x], [✓], ☑. */
    fun ticked(text: String?): Boolean = text != null && (text.any { it in "xXхХ✓✔vV☑☒" })

    /** Your 1 can read as these, with its foot or flag ("t." for "1."). */
    private const val ONE_LIKE = "tlIi1|/!jJ7"

    /**
     * A paragraph's first word as read, put right when it's surely a misread list number:
     * one character and a "." or ")" ("t." "I)"), right after list item [previous] (a
     * number), is that list's next number; with no numbered list going, one shaped like
     * a 1 starts one. Anything else comes back as it was.
     */
    fun repairNumber(text: String, previous: Marker?): String {
        val t = text.trim()
        if (t.length != 2 || t[1] !in ".)" || !t[0].isLetterOrDigit()) return text
        if (number.matches(t)) return text
        val prev = previous?.takeIf { it.kind == Kind.NUMBER }
        return when {
            prev != null -> "${prev.value + 1}${t[1]}"
            t[0] in ONE_LIKE -> "1${t[1]}"
            else -> text
        }
    }

    /** [Tags.AUTO_MARKER] on a number of yours the app moved to another item (see [Doc.shiftListNumbers]). */
    const val MOVED = "moved"

    /** A marker the app wrote for you in typed ink. */
    fun typedByApp(w: DocWord): Boolean = w.main.any { it.tags[Tags.AUTO_MARKER] == "1" }

    /** A marker the app put there: written for you, or one of yours it moved from another item. */
    fun placedByApp(w: DocWord): Boolean = w.main.any { it.tags[Tags.AUTO_MARKER] == "1" || it.tags[Tags.AUTO_MARKER] == MOVED }

    /** The marker that comes after [m] (2. after 1., b) after a)), or null for bullets. */
    fun next(m: Marker): Marker? = when (m.kind) {
        Kind.NUMBER, Kind.LETTER -> m.copy(value = m.value + 1)
        Kind.BULLET -> null
    }

    /** [m] written out: "4.", "(c)", "-". */
    fun text(m: Marker): String = when (m.kind) {
        Kind.NUMBER -> (if (m.style.startsWith("(")) "(" else "") + m.value + m.style.trimStart('(')
        Kind.LETTER -> (if (m.style.startsWith("(")) "(" else "") + m.value.toChar() + m.style.trimStart('(').dropLast(1)
        Kind.BULLET -> m.style
    }

    /** The marker the item after one starting with [m] gets: the next number or letter, the same bullet. */
    fun following(m: Marker): String = text(next(m) ?: m)

    /** Paragraph [p]'s list marker word and what it says, if it starts with one (not a to-do). */
    fun markerOf(p: Paragraph): Pair<DocWord, Marker>? {
        val w = p.items.firstOrNull() as? DocWord ?: return null
        if (todo(p.items) != null) return null
        return w.text?.text?.let { marker(it) }?.let { w to it }
    }
}

/**
 * A to-do item: its box (the word that's "[]" or "-[]"), its words, and whether it's ticked. [marker]: every word its
 * box was read as. [line]: it starts a line of the text, where its box is drawn neat.
 */
data class Todo(val box: DocWord, val words: List<DocWord>, val checked: Boolean, val marker: List<DocWord> = listOf(box), val line: Boolean = true,
                val state: BoxState = if (checked) BoxState.DONE else BoxState.OPEN) {
    /** Still to be done, or partly. */
    val open get() = !state.closed
}

/** Every to-do item you can tick where it stands, in order: lines of the text, then ones in tables and free blocks. */
fun Doc.todos(): List<Todo> = everyTodo().filter { it.line || position(it.box.id) == null }

/** A heading: its paragraph, the paragraph's first word (where it is), what it says, and its level (1 is top). */
data class Heading(val paragraph: Int, val first: DocWord, val text: String, val level: Int)

/**
 * The document's headings: paragraphs starting with "#" ("##" for a subheading, and so
 * on), or short paragraphs (8 words or fewer) written noticeably bigger than the rest.
 */
fun Doc.headings(): List<Heading> {
    fun size(w: DocWord) = w.metrics.xHeight * w.size
    val all = words.map { size(it) }.sorted()
    val usual = if (all.size >= 6) all[all.size / 2] else 0.0
    val out = ArrayList<Heading>()
    paragraphs.forEachIndexed { i, p ->
        val ws = p.items.filterIsInstance<DocWord>()
        if (ws.isEmpty()) return@forEachIndexed
        val texts = ws.map { it.text?.text }
        val first = texts[0]?.trim()
        val mark = headingMark(p)
        if (mark != null) {
            // its first word you can see: where it is
            val shown = mark.markers.size
            out.add(Heading(i, ws[shown], texts.drop(shown).joinToString(" ") { it ?: "…" }.trim(), mark.level))
            return@forEachIndexed
        }
        if (first != null && first.startsWith("#") && !ws[0].style.notHeading) {
            val level = first.takeWhile { it == '#' }.length.coerceIn(1, 4)
            // "#" written as its own word, or stuck to the first word
            val words = (if (first.all { it == '#' }) texts.drop(1) else listOf(first.trimStart('#')) + texts.drop(1))
            out.add(Heading(i, ws[0], words.joinToString(" ") { it ?: "…" }.trim(), level))
            return@forEachIndexed
        }
        if (usual > 0 && ws.size <= 8) {
            val mine = ws.map { size(it) }.sorted()[ws.size / 2]
            if (mine >= 1.35 * usual) out.add(Heading(i, ws[0], texts.joinToString(" ") { it ?: "…" }, if (mine >= 1.8 * usual) 1 else 2))
        }
    }
    // with only bigger writing to go on, the biggest are the top level
    return out
}

// ---------------------------------------------------------------- titles and export

/** The title: yours if you gave one, else the first heading, else the first few words. */
fun Doc.title(): String = meta.title?.takeIf { it.isNotBlank() }
    ?: headings().firstOrNull()?.text?.takeIf { it.isNotBlank() && it != "…" }
    ?: words.take(6).mapNotNull { it.text?.text }.joinToString(" ").takeIf { it.isNotBlank() }
    ?: "Untitled"

/** Tables floating beside the text, as paragraphs of their own after it: how exports (which only read the flow) see them. */
fun Doc.withFloatingTablesAtTheEnd(): Doc {
    val floating = boxes.filter { b -> b.items.size == 1 && b.items[0] is DocTable }
    if (floating.isEmpty()) return this
    return copy(paragraphs = paragraphs + floating.map { Paragraph(it.items, blank = 1) }, boxes = boxes - floating.toSet())
}

/** Everything the document says, as plain text: a paragraph per line, "…" for words not read. */
fun Doc.toPlainText(): String = withFloatingTablesAtTheEnd().paragraphs.withIndex().joinToString("") { (i, p) ->
    // a blank line between paragraphs, and one more for each empty line you left
    (if (i > 0) "\n\n" + "\n".repeat(p.blank) else "") +
        p.items.joinToString(" ") { item ->
            when (item) {
                is DocWord -> item.text?.text ?: "…"
                // a table: a line per row, its cells apart by tabs
                is DocTable -> "\n" + item.rows().joinToString("\n") { row -> row.joinToString("\t") { c -> c.joinToString(" ") { it.text?.text ?: "…" } } } + "\n"
                else -> null
            } ?: ""
        }.replace(Regex(" +"), " ").trim()
}

private fun yamlString(s: String): String =
    if (s.isNotEmpty() && s.all { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' } && !s.startsWith(" ") && !s.endsWith(" ")) s
    else "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

/** The text as [toPlainText], with a "Tags:" line first when there are any. */
fun Doc.toPlainTextWithTags(): String = allTags().let { t -> if (t.isEmpty()) "" else "Tags: " + t.joinToString(", ") + "\n\n" } + toPlainText()

/** A table's words, row by row, cell by cell. */
fun DocTable.rows(): List<List<List<DocWord>>> =
    (0 until grid.rowCount).map { r -> (0 until grid.columns).map { c -> cells.getOrElse(r * grid.columns + c) { emptyList() }.filterIsInstance<DocWord>() } }

/**
 * The document as Markdown: headings as #, list items and to-dos as Markdown lists
 * ("- [ ]", "- [x]"), the rest as paragraphs. Drawings are left out (see [toSvg]).
 *
 * Markdown squashes several blank lines into one, so with [html] each empty line you left
 * between paragraphs becomes a `<br>` line (most Markdown viewers show it); without, the
 * output is plain Markdown and they collapse.
 *
 * Bold, italic and struck words come out as `**`, `*` and `~~`; with [html], underlined
 * ones in `<u>`, highlighted in `<mark>` and coloured ones in a coloured `<span>`. Links
 * to the web stay links; a link to another document goes to the file [linkTo] names for
 * it (null: just the words). Block quotes start with "> ".
 */
fun Doc.toMarkdown(html: Boolean = true, linkTo: (String) -> String? = { null }, imageTo: (String) -> String? = { it }, frontMatter: Boolean = false): String =
    withFloatingTablesAtTheEnd().markdownOf(html, linkTo, imageTo, frontMatter)

private fun Doc.markdownOf(html: Boolean, linkTo: (String) -> String?, imageTo: (String) -> String?, frontMatter: Boolean): String {
    val heads = headings().associateBy { it.paragraph }
    val out = ArrayList<String>()
    // the tags section leads the file as front matter (title, tags, notes), the way static sites and notes apps read it
    if (frontMatter) {
        val tags = allTags()
        if (tags.isNotEmpty() || meta.notes.isNotBlank() || !meta.title.isNullOrBlank()) {
            out.add("---")
            out.add("title: " + yamlString(title()))
            if (tags.isNotEmpty()) out.add("tags: [" + tags.joinToString(", ") { yamlString(it) } + "]")
            if (meta.notes.isNotBlank()) out.add("notes: " + yamlString(meta.notes.trim()))
            out.add("---")
        }
    }
    var inList = false
    paragraphs.forEachIndexed { i, p ->
        // pictures: as images, by the file [imageTo] names for each
        for (f in p.items.filterIsInstance<DocFigure>()) {
            val name = f.imageFile?.let(imageTo) ?: continue
            if (out.isNotEmpty()) out.add("")
            out.add("![](${name.replace(" ", "%20")})")
            inList = false
        }
        // tables: as Markdown tables, the first row the header
        for (t in p.items.filterIsInstance<DocTable>()) {
            if (out.isNotEmpty()) out.add("")
            val rows = t.rows().map { row -> row.map { c -> Markdown.words(c, html, linkTo).replace("|", "\\|").ifBlank { " " } } }
            rows.forEachIndexed { r, row ->
                out.add("| " + row.joinToString(" | ") + " |")
                if (r == 0) out.add("|" + row.joinToString("|") { "---" } + "|")
            }
            inList = false
        }
        val ws = p.items.filterIsInstance<DocWord>()
        if (ws.isEmpty()) return@forEachIndexed
        fun text(from: Int) = Markdown.words(ws.drop(from), html, linkTo)
        val h = heads[i]
        val todo = Lists.todo(p.items)
        val marker = ws[0].text?.text?.let { Lists.marker(it) }
        val line = when {
            h != null -> "#".repeat(h.level) + " " + text(ws.indexOf(h.first).coerceAtLeast(0))
            todo != null -> "- [" + (if (todo.second.checked ?: Lists.ticked(Lists.todoText(p.items, todo.first))) "x" else " ") + "] " + text(todo.first)
            marker != null && marker.kind == Lists.Kind.BULLET -> "- " + text(1)
            marker != null -> (ws[0].text?.text ?: "").trim() + " " + text(1)
            else -> text(0)
        }.let { if (h == null && ws.all { it.style.quote }) "> $it" else it }
        val listy = h == null && (todo != null || marker != null)
        if (html && p.blank > 0 && out.isNotEmpty()) {
            repeat(p.blank) { out.add(""); out.add("<br>") }
            inList = false
        }
        // list items stay together; everything else gets a blank line around it
        if (out.isNotEmpty() && !(listy && inList && p.blank == 0)) out.add("")
        out.add(line)
        inList = listy
    }
    return out.joinToString("\n") + "\n"
}

/**
 * What a link goes to. A link is one string: "doc:<id>" (or "doc:<id>#w<word>" for a
 * spot) for your own documents, and any address otherwise; Android opens those with
 * whatever app takes them, so nothing here has to know every kind.
 */
object Links {
    enum class Kind { DOC, PLACE, FILE, WEB, MAIL, PHONE, MAP, OTHER }

    fun kind(link: String): Kind {
        val l = link.trim()
        val scheme = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(l)?.groupValues?.get(1)?.lowercase()
        return when (scheme) {
            "doc" -> if (WordStyle.linkedWord(l) != null) Kind.PLACE else Kind.DOC
            "content", "file" -> Kind.FILE
            "http", "https", null -> Kind.WEB
            "mailto" -> Kind.MAIL
            "tel", "sms" -> Kind.PHONE
            "geo" -> Kind.MAP
            else -> Kind.OTHER
        }
    }

    /** A few words saying what kind of link it is (not colour alone: words). */
    fun describe(link: String): String = when (kind(link)) {
        Kind.DOC -> "Your document"
        Kind.PLACE -> "A spot in your document"
        Kind.FILE -> "A file"
        Kind.WEB -> "A web page"
        Kind.MAIL -> "An email address"
        Kind.PHONE -> "A phone number"
        Kind.MAP -> "A place on a map"
        Kind.OTHER -> "A link for another app (" + link.substringBefore(':') + ")"
    }

    /** An address to open: a bare "example.com" becomes https; anything with a scheme stays. */
    fun address(link: String): String {
        val l = link.trim()
        return if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(l)) l else "https://$l"
    }
}

/** Words in this document linking to document [id] (anywhere in it), in reading order. */
fun Doc.linksTo(id: String): List<DocWord> = words.filter { WordStyle.linkedDoc(it.style.link) == id }

/**
 * Your documents as a small website: a page each (the handwriting as SVG, its links
 * working, the read text beside it for screen readers and searching, and what links
 * there), plus an index. Plain HTML and CSS, no scripts, so any static host serves it.
 */
object Site {
    /** The colours a page uses (CSS colours). */
    data class Colours(val page: String, val ink: String, val accent: String)

    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun style(c: Colours) = """
        :root { color-scheme: light dark; }
        body { margin: 0; background: ${c.page}; color: ${c.ink}; font: 17px/1.5 Georgia, "Times New Roman", serif; }
        main { max-width: 960px; margin: 0 auto; padding: 24px 20px 64px; }
        header { display: flex; gap: 16px; align-items: baseline; border-bottom: 1px solid ${c.ink}33; padding-bottom: 8px; margin-bottom: 20px; }
        header a { color: ${c.accent}; }
        h1 { font-size: 22px; font-weight: normal; margin: 0; flex: 1; }
        svg { width: 100%; height: auto; display: block; }
        svg a path { stroke: ${c.accent}; }
        details { margin-top: 28px; border-top: 1px solid ${c.ink}22; padding-top: 12px; }
        summary { cursor: pointer; color: ${c.accent}; }
        .text { white-space: pre-wrap; }
        .tags span { margin-right: 10px; opacity: .7; font-size: 14px; }
        nav.back { margin-top: 24px; font-size: 15px; }
        nav.back a, ul.pages a { color: ${c.accent}; }
        ul.pages { list-style: none; padding: 0; }
        ul.pages li { padding: 6px 0; border-bottom: 1px solid ${c.ink}1a; }
        ul.pages span { opacity: .6; font-size: 14px; margin-left: 8px; }
    """.trimIndent()

    /** One page. [svg] from [Doc.toSvg]; [text] the read text; [backlinks]: (page file, title) of pages linking here. */
    fun page(title: String, svg: String, text: String, backlinks: List<Pair<String, String>>, notebook: String, c: Colours, tags: List<String> = emptyList()): String = buildString {
        append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
        if (tags.isNotEmpty()) append("<meta name=\"keywords\" content=\"").append(esc(tags.joinToString(", "))).append("\">\n")
        append("<title>").append(esc(title)).append(" · ").append(esc(notebook)).append("</title>\n<style>\n").append(style(c)).append("\n</style>\n</head>\n<body>\n<main>\n")
        append("<header><h1>").append(esc(title)).append("</h1><a href=\"index.html\">").append(esc(notebook)).append("</a></header>\n")
        append("<div role=\"img\" aria-label=\"").append(esc(title)).append(", handwritten\">\n").append(svg.substringAfter("?>").trim()).append("\n</div>\n")
        if (tags.isNotEmpty()) append("<p class=\"tags\">").append(tags.joinToString(" ") { "<span>#" + esc(it) + "</span>" }).append("</p>\n")
        append("<details><summary>The text of this page</summary><p class=\"text\">").append(esc(text.trim())).append("</p></details>\n")
        if (backlinks.isNotEmpty()) {
            append("<nav class=\"back\" aria-label=\"Pages linking here\">Linking here: ")
            append(backlinks.joinToString(" · ") { (f, t) -> "<a href=\"" + esc(f) + "\">" + esc(t) + "</a>" })
            append("</nav>\n")
        }
        append("</main>\n</body>\n</html>\n")
    }

    /** The index: every page, with when it was written. */
    fun index(notebook: String, pages: List<Triple<String, String, String>>, c: Colours): String = buildString {
        append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
        append("<title>").append(esc(notebook)).append("</title>\n<style>\n").append(style(c)).append("\n</style>\n</head>\n<body>\n<main>\n")
        append("<header><h1>").append(esc(notebook)).append("</h1></header>\n<ul class=\"pages\">\n")
        for ((file, title, date) in pages) append("<li><a href=\"").append(esc(file)).append("\">").append(esc(title)).append("</a><span>").append(esc(date)).append("</span></li>\n")
        append("</ul>\n</main>\n</body>\n</html>\n")
    }

    /** A file name for a page: letters, digits, dashes. */
    fun fileName(title: String, id: String): String =
        title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(50).ifEmpty { id } + ".html"
}

/** Words with their formatting, as Markdown. */
object Markdown {
    /** [ws] as one line of Markdown, runs of the same formatting marked once. */
    fun words(ws: List<DocWord>, html: Boolean, linkTo: (String) -> String?): String {
        val out = StringBuilder()
        var i = 0
        while (i < ws.size) {
            val st = ws[i].style
            var j = i + 1
            while (j < ws.size && same(ws[j].style, st)) j++
            if (out.isNotEmpty()) out.append(' ')
            out.append(run(ws.subList(i, j).joinToString(" ") { it.text?.text ?: "…" }, st, html, linkTo))
            i = j
        }
        return out.toString()
    }

    private fun same(a: WordStyle, b: WordStyle) =
        a.bold == b.bold && a.italic == b.italic && a.underline == b.underline && a.strike == b.strike &&
            a.ink == b.ink && a.highlight == b.highlight && a.link == b.link

    private fun run(text: String, s: WordStyle, html: Boolean, linkTo: (String) -> String?): String {
        var t = text
        if (s.strike) t = "~~$t~~"
        t = when {
            s.bold && s.italic -> "***$t***"
            s.bold -> "**$t**"
            s.italic -> "*$t*"
            else -> t
        }
        if (html) {
            if (s.underline) t = "<u>$t</u>"
            s.ink?.let { t = "<span style=\"color:${css(it)}\">$t</span>" }
            s.highlight?.let { t = "<mark style=\"background:${css(it)}\">$t</mark>" }
        }
        val target = s.link?.let { l -> WordStyle.linkedDoc(l)?.let { linkTo(it)?.replace(" ", "%20") } ?: l.takeIf { WordStyle.linkedDoc(l) == null } }
        if (target != null) t = "[$t]($target)"
        return t
    }

    /** #rrggbb, alpha dropped. */
    fun css(argb: Int) = "#" + Integer.toHexString(argb and 0xffffff).padStart(6, '0')
}

/**
 * The ink, laid out as the document reads, as an SVG drawing [width] px wide with
 * letters about [xHeight] px tall, in [color] (#RRGGBB). Your ink as written; cleanup
 * isn't applied.
 */
/**
 * The ink as an SVG. For a web page: [linkTo] turns a word's link into an address (null
 * leaves it plain), [imageTo] a picture's file into one (null: just its frame), and the
 * words in [anchors] get an id ("w" + word id) for links to that spot.
 */
fun Doc.toSvg(width: Double = 900.0, xHeight: Double = 16.0, color: String = "#1a1a1a",
              linkTo: ((String) -> String?)? = null, imageTo: ((String) -> String?)? = null, anchors: Set<Long> = emptySet(),
              /** How each live drawing looks at the moment of the copy. */ pose: (DocFigure, Live) -> Pose = { _, _ -> Pose() }): String =
    // hidden layers aren't exported
    withoutHidden().svgOfShown(width, xHeight, color, linkTo, imageTo, anchors, pose)

private fun Doc.svgOfShown(width: Double, xHeight: Double, color: String,
                           linkTo: ((String) -> String?)?, imageTo: ((String) -> String?)?, anchors: Set<Long>, pose: (DocFigure, Live) -> Pose): String {
    val shown = HashMap<Long, InkStroke>()
    for (item in items) when (item) {
        is DocWord -> item.group.strokes.forEach { shown[it.id] = it }
        is DocFigure -> item.strokes.forEach { shown[it.id] = it }
        is DocBox -> Unit
        is DocTable -> item.lines.forEach { shown[it.id] = it }
    }
    val usual = words.map { it.metrics.xHeight }.sorted().let { if (it.isEmpty()) xHeight else it[it.size / 2] }
    val page = meta.page
    if (page != null) {
        // on paper: the pages one under another, at their real size (in mm), each a white sheet
        val pr = PageFlow.place(fitted(xHeight), shown, rawFrames(), FlowSettings(width = 0.0, xHeight = xHeight), 0.0, 0.0, usual, 1.2)
        val w = pr.sheets.first().width
        val mm = page.letterMm / xHeight
        val sb = StringBuilder()
        fun n(v: Double) = "%.1f".format(java.util.Locale.ROOT, v)
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(n(w * mm)).append("mm\" height=\"").append(n(pr.flow.height * mm))
            .append("mm\" viewBox=\"0 0 ").append(n(w)).append(' ').append(n(pr.flow.height)).append("\">\n")
        for (sh in pr.sheets) sb.append("<rect x=\"").append(n(sh.minX)).append("\" y=\"").append(n(sh.minY)).append("\" width=\"").append(n(sh.width))
            .append("\" height=\"").append(n(sh.height)).append("\" fill=\"#ffffff\" stroke=\"#999999\" stroke-width=\"0.5\"/>\n")
        return svgInk(sb, pr.flow, xHeight, color, linkTo, imageTo, anchors, pose)
    }
    val r = fitted(xHeight).let { Flow.place(it.toFlow(), shown, rawFrames(), FlowSettings(width = width, xHeight = xHeight), usual, 1.2, 0.0, it.toBoxes()) }
    val sb = StringBuilder()
    sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(width.toInt()).append("\" height=\"").append(r.height.toInt())
        .append("\" viewBox=\"0 0 ").append(width.toInt()).append(' ').append(r.height.toInt()).append("\">\n")
    return svgInk(sb, r, xHeight, color, linkTo, imageTo, anchors, pose)
}

/** The ink of layout [r] into [sb] (an open <svg>), and the SVG closed. */
private fun Doc.svgInk(sb: StringBuilder, laid: FlowResult, xHeight: Double, color: String,
                       linkTo: ((String) -> String?)?, imageTo: ((String) -> String?)?, anchors: Set<Long>, pose: (DocFigure, Live) -> Pose): String {
    // back to front, layer by layer
    val r = posed(inDrawOrder(laid.strokes), pose).let { st -> if (st === laid.strokes) laid else
        FlowResult(st, laid.placed, laid.height, laid.boxes, laid.nextBaseline, laid.nextLeft, laid.lineHeight, laid.baselines, laid.tables) }
    sb.append("<g fill=\"none\" stroke=\"").append(color).append("\" stroke-width=\"").append("%.2f".format(java.util.Locale.ROOT, xHeight * 0.09))
        .append("\" stroke-linecap=\"round\" stroke-linejoin=\"round\">\n")
    fun f(v: Float) = "%.1f".format(java.util.Locale.ROOT, v)
    // highlights and heading bands behind everything, as filled boxes
    for (s in r.strokes) {
        val kind = s.tags[Tags.DECO] ?: continue
        if (kind != Deco.HIGHLIGHT && kind != Deco.BAND) continue
        val a = s.points.first(); val b = s.points.last(); val h = s.width
        val fill = if (kind == Deco.BAND) "fill=\"$color\" fill-opacity=\"0.07\"" else {
            val c = s.tags[Tags.INK]?.toIntOrNull() ?: 0x66ffd54f
            "fill=\"${Markdown.css(c)}\" fill-opacity=\"0.4\""
        }
        sb.append("<rect x=\"").append(f(minOf(a.x, b.x))).append("\" y=\"").append(f(minOf(a.y, b.y) - h / 2)).append("\" width=\"")
            .append(f(kotlin.math.abs(b.x - a.x))).append("\" height=\"").append(f(kotlin.math.abs(b.y - a.y) + h)).append("\" stroke=\"none\" ").append(fill).append("/>\n")
    }
    // which word each stroke is part of: for links and anchors
    val wordOf = HashMap<Long, DocWord>()
    if (linkTo != null || anchors.isNotEmpty()) for (w in words) for (st in w.group.strokes) wordOf[st.id] = w
    fun esc(s: String) = s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
    var openHref: String? = null
    var openAnchor: Long? = null
    // typeface words are filled, not stroked: their contours gathered into one path (counters stay open)
    var fontD: StringBuilder? = null
    var fontInk: String? = null
    fun flushFont() {
        fontD?.let { sb.append("<path fill=\"").append(fontInk ?: color).append("\" stroke=\"").append(fontInk ?: color).append("\" fill-rule=\"evenodd\" stroke-width=\"").append("%.2f".format(java.util.Locale.ROOT, xHeight * 0.09 * 0.2)).append("\" d=\"").append(it).append("\"/>\n") }
        fontD = null
    }
    fun closeA() { flushFont(); if (openHref != null) { sb.append("</a>\n"); openHref = null } }
    fun closeG() { if (openAnchor != null) { closeA(); sb.append("</g>\n"); openAnchor = null } }
    for (s in r.strokes) {
        if (s.points.isEmpty()) continue
        val kind = s.tags[Tags.DECO]
        if (kind == Deco.HIGHLIGHT || kind == Deco.BAND) continue
        // a picture: the picture itself, in its frame
        if (s.tags[Tags.KIND] == Tags.PICTURE) {
            val href = s.tags[Tags.IMAGE]?.let { f -> imageTo?.invoke(f) }
            if (href != null) {
                val pf = FigureRotate.pictureFrame(s)
                val xs = s.points.map { it.x }; val ys = s.points.map { it.y }
                closeG()
                if (pf != null) {
                    sb.append("<image href=\"").append(esc(href)).append("\" x=\"").append(f(pf.cx - pf.w / 2)).append("\" y=\"").append(f(pf.cy - pf.h / 2))
                        .append("\" width=\"").append(f(pf.w)).append("\" height=\"").append(f(pf.h)).append("\" preserveAspectRatio=\"none\"")
                    if (pf.angle != 0f) sb.append(" transform=\"rotate(").append(f(Math.toDegrees(pf.angle.toDouble()).toFloat())).append(' ').append(f(pf.cx)).append(' ').append(f(pf.cy)).append(")\"")
                    sb.append("/>\n")
                    continue
                }
                sb.append("<image href=\"").append(esc(href)).append("\" x=\"").append(f(xs.min())).append("\" y=\"").append(f(ys.min()))
                    .append("\" width=\"").append(f(xs.max() - xs.min())).append("\" height=\"").append(f(ys.max() - ys.min())).append("\" preserveAspectRatio=\"none\"/>\n")
                continue
            }
        }
        val w = wordOf[s.id]
        val anchor = w?.id?.takeIf { it in anchors }
        if (anchor != openAnchor) { closeG(); if (anchor != null) { sb.append("<g id=\"w").append(anchor).append("\">\n"); openAnchor = anchor } }
        val href = w?.style?.link?.let { l -> linkTo?.invoke(l) }
        if (href != openHref) { closeA(); if (href != null) { sb.append("<a href=\"").append(esc(href)).append("\">\n"); openHref = href } }
        if (s.tags.containsKey(Tags.FONT) && s.points.size > 2) {
            val ci = s.tags[Tags.INK]?.toIntOrNull()?.let { Markdown.css(it) }
            if (fontD != null && ci != fontInk) flushFont()
            if (fontD == null) { fontD = StringBuilder(); fontInk = ci }
            s.points.forEachIndexed { i, p -> fontD!!.append(if (i == 0) 'M' else 'L').append("%.1f".format(java.util.Locale.ROOT, p.x)).append(' ').append("%.1f".format(java.util.Locale.ROOT, p.y)).append(' ') }
            fontD!!.append("Z ")
            continue
        }
        flushFont()
        if (Fills.isFill(s)) {
            sb.append("<path stroke=\"none\" fill-rule=\"evenodd\" fill=\"").append(s.tags[Tags.INK]?.toIntOrNull()?.let { Markdown.css(it) } ?: color).append("\" d=\"")
            for (r in Fills.rings(s)) { r.forEachIndexed { i, v -> sb.append(if (i == 0) 'M' else 'L').append(f(v.x.toFloat())).append(' ').append(f(v.y.toFloat())).append(' ') }; sb.append("Z ") }
            sb.append("\"/>\n")
            continue
        }
        sb.append("<path")
        s.tags[Tags.INK]?.toIntOrNull()?.let { sb.append(" stroke=\"").append(Markdown.css(it)).append('"') }
        if (s.tags[Deco.MUTED] == "1") sb.append(" stroke-opacity=\"0.35\"")
        if (s.isDecor() || s.tags[Deco.BOLD] == "1") sb.append(" stroke-width=\"").append("%.2f".format(java.util.Locale.ROOT, if (s.isDecor()) s.width.toDouble() else xHeight * 0.09 * Look.BOLD_WIDTH)).append('"')
        if (kind == Deco.LINK) sb.append(" stroke-dasharray=\"").append(f(s.width * 2.5f)).append(' ').append(f(s.width * 2f)).append('"')
        sb.append(" d=\"")
        s.points.forEachIndexed { i, p ->
            sb.append(if (i == 0) 'M' else 'L').append("%.1f".format(java.util.Locale.ROOT, p.x)).append(' ').append("%.1f".format(java.util.Locale.ROOT, p.y)).append(' ')
        }
        if (s.points.size == 1) sb.append("l0.1 0")
        sb.append("\"/>\n")
    }
    closeG(); closeA(); flushFont()
    sb.append("</g>\n</svg>\n")
    return sb.toString()
}

/**
 * Letter heights that agree with the writing around them. Each word measured its own
 * x-height when it was written, from its ink alone, and a word of mostly tall letters
 * ("all", "still") came out at its ascenders, one of only small letters ("we", "an") or a
 * lone mark (".", "—") at a fraction: in your documents they ran from 1 px to 117 px
 * around a usual 27 to 31. Reading then couldn't fit the letters (so one letter won, or
 * nothing did) and the document drew those words at the wrong size.
 *
 * A word whose height is under 0.8 or over 1.6 times its paragraph's usual (the
 * document's, in paragraphs of fewer than three words) takes the usual height. Its
 * baseline comes from the word just before it when it sits right beside that one (a mark
 * written after a word, a word written in the same go); otherwise it goes where a band one
 * letter tall holds the most of its ink. Words within the range, so headings written
 * larger throughout, are left as they are.
 *
 * A word on a line steeper than anyone writes ([Metrics.STEEPEST]) was measured by its tail:
 * it is measured again, so documents from before that was put right mend themselves.
 * Returns this same document when nothing changes.
 */
fun Doc.steadyMetrics(): Doc {
    val all = words
    if (all.size < 3) return this
    val docUsual = median(all.map { it.metrics.xHeight })
    var changed = false
    fun steady(items: List<DocItem>): List<DocItem> {
        val ws = items.filterIsInstance<DocWord>()
        val usual = if (ws.size >= 3) median(ws.map { it.metrics.xHeight }) else docUsual
        if (usual <= 0.0 || ws.isEmpty()) return items
        val tilt = median(ws.map { it.metrics.baseline.slope }).coerceIn(-Metrics.STEEPEST, Metrics.STEEPEST)
        var prev: DocWord? = null
        var any = false
        val out = items.map { item ->
            if (item !is DocWord) return@map item
            val ratio = item.metrics.xHeight / usual
            val steep = Steady.steep(item, tilt)
            val w = if (!steep && ratio in 0.8..1.6 || TypedText.isTypeface(item.main)) item else {
                val m = if (steep) Steady.level(item, usual, tilt, prev) else Steady.fit(item, usual, prev)
                if (m == item.metrics) item else { any = true; item.copy(metrics = m) }
            }
            prev = w
            w
        }
        if (any) changed = true
        return if (any) out else items
    }
    val ps = paragraphs.map { p -> steady(p.items).let { if (it === p.items) p else p.copy(items = it) } }
    val bs = boxes.map { b -> steady(b.items).let { if (it === b.items) b else b.copy(items = it) } }
    return if (changed) copy(paragraphs = ps, boxes = bs) else this
}

object Steady {
    /** Whether [w] is said to stand on a line nobody writes on, beside words that lean [tilt]. */
    fun steep(w: DocWord, tilt: Double): Boolean = w.metrics.baseline.slope.let {
        kotlin.math.abs(it) > Metrics.STEEPEST && kotlin.math.abs(it - tilt) > 0.3
    }

    /** [w]'s line measured again, as one people write on; as [fit] has it when its ink alone can't tell. */
    fun level(w: DocWord, usual: Double, tilt: Double, prev: DocWord?): LineMetrics {
        val m = Metrics.estimate(w.main.map { it.points.vecs() }, usual * 2, fallback = w.metrics.copy(baseline = Line(tilt, 0.0), xHeight = usual))
        if (m.confident && m.xHeight / usual in 0.8..1.6) return m
        return fit(w.copy(metrics = m.copy(baseline = Line(tilt, w.main.flatMap { it.points.vecs() }.maxOfOrNull { it.y - tilt * it.x } ?: 0.0))), usual, prev)
    }

    /** [w]'s line, at letter height [usual]: beside [prev] (its line), or where its ink is densest. */
    fun fit(w: DocWord, usual: Double, prev: DocWord?): LineMetrics {
        val pts = (w.main + w.minor).flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }
        if (pts.isEmpty()) return w.metrics.copy(xHeight = usual)
        if (prev != null && beside(prev, pts, usual)) return prev.metrics.copy(confident = w.metrics.confident)
        return band(w.metrics.copy(xHeight = usual), pts)
    }

    /** Whether ink [pts] starts just after [prev] ends, on its line. */
    private fun beside(prev: DocWord, pts: List<Vec>, usual: Double): Boolean {
        val pp = prev.main.flatMap { it.points }
        if (pp.isEmpty()) return false
        val right = pp.maxOf { it.x.toDouble() }
        val left = pts.minOf { it.x }
        val gap = left - right
        if (gap < -1.0 * usual || gap > 3.0 * usual) return false
        val m = prev.metrics
        // the ink's middle within the line's reach (descenders below, capitals and quotes above)
        val mid = pts.map { m.baseline.y(it.x) - it.y }.let { (it.min() + it.max()) / 2 }
        return mid > -1.2 * m.xHeight && mid < 2.6 * m.xHeight
    }

    /** The baseline (keeping its slope) under the band one x-height tall that holds the most ink. */
    fun band(m: LineMetrics, pts: List<Vec>): LineMetrics {
        val xh = m.xHeight
        val v = pts.map { m.baseline.y(it.x) - it.y }   // height above the current baseline
        val lo = v.min()
        val hi = v.max()
        val step = xh / 20
        var bestN = -1
        var first = 0.0
        var last = 0.0
        var b = lo - xh
        while (b <= hi + step) {
            val n = v.count { it >= b && it <= b + xh }
            if (n > bestN) { bestN = n; first = b; last = b } else if (n == bestN) last = b
            b += step
        }
        // a run of equally good places (a small mark fits anywhere in a band): the middle of it
        val shift = (first + last) / 2
        return m.copy(baseline = Line(m.baseline.slope, m.baseline.intercept - shift))
    }
}

/** Where a drawing is pinned: a free block's x, y and width, in x-heights. */
data class FigureSpot(val x: Double, val y: Double, val width: Double)
