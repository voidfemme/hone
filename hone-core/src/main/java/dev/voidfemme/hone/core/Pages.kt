package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Page layout: a document can flow (words wrap at the screen's width, the way it always has)
 * or sit on sheets of paper. On paper, everything has a place of its own: writing goes in
 * boxes of text ([DocFrame]) where you wrote it, each wrapping its own words, and drawings
 * stay where you drew them ([DocBox] with a page). A box of text that runs past the foot of
 * a page carries on at the top of the next.
 */

/** A paper size, upright: [widthMm] across, [heightMm] down. */
data class PageSize(val name: String, val widthMm: Double, val heightMm: Double)

object PageSizes {
    val A3 = PageSize("A3", 297.0, 420.0)
    val A4 = PageSize("A4", 210.0, 297.0)
    val A5 = PageSize("A5", 148.0, 210.0)
    val LETTER = PageSize("Letter", 215.9, 279.4)
    val LEGAL = PageSize("Legal", 215.9, 355.6)
    val builtIn = listOf(A4, A5, A3, LETTER, LEGAL)

    /** The sizes file, as written the first time: the built-in sizes, and how to add your own. */
    fun defaultFile(): String = buildString {
        appendLine("# Paper sizes for page layout, one per line: name = width x height, in mm (or add \"in\" for inches).")
        appendLine("# Upright (portrait); landscape turns them. Lines starting with # are notes. Add your own below.")
        for (s in builtIn) appendLine("${s.name} = ${num(s.widthMm)} x ${num(s.heightMm)} mm")
        appendLine("# Index card = 127 x 76.2 mm")
        appendLine("# Square = 200 x 200 mm")
    }

    /** Sizes from a sizes file ([defaultFile]'s format); lines it can't read are skipped. Later lines with a name already seen win. */
    fun parse(text: String): List<PageSize> {
        val out = LinkedHashMap<String, PageSize>()
        for (raw in text.lines()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty() || '=' !in line) continue
            val name = line.substringBefore('=').trim()
            if (name.isEmpty()) continue
            val (w, h) = size(line.substringAfter('=')) ?: continue
            out[name.lowercase(Locale.ROOT)] = PageSize(name, w, h)
        }
        return out.values.toList()
    }

    /** "210 x 297", "8.5 x 11 in", "21 × 29.7 cm": width and height in mm, or null. */
    fun size(text: String): Pair<Double, Double>? {
        val t = text.trim().lowercase(Locale.ROOT)
        val unit = when {
            t.endsWith("in") || t.endsWith("\"") -> 25.4
            t.endsWith("cm") -> 10.0
            else -> 1.0
        }
        val nums = Regex("[0-9]+(?:[.,][0-9]+)?").findAll(t).map { it.value.replace(',', '.').toDouble() }.toList()
        if (nums.size != 2) return null
        val w = nums[0] * unit; val h = nums[1] * unit
        if (w < 20.0 || h < 20.0 || w > 2000.0 || h > 2000.0) return null
        return w to h
    }

    /** The built-in sizes with [file]'s (yours win by name), the built-in ones first. */
    fun all(file: String?): List<PageSize> {
        val mine = file?.let { parse(it) }.orEmpty()
        val byName = LinkedHashMap<String, PageSize>()
        for (s in builtIn + mine) byName[s.name.lowercase(Locale.ROOT)] = s
        return byName.values.toList()
    }

    fun num(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(Locale.ROOT, "%.1f", v)
}

/**
 * The paper a document is laid out on: [size] (a name from [PageSizes], or "Custom") of
 * [widthMm] by [heightMm] upright, turned when [landscape]; [marginMm] all round; and
 * [letterMm], how tall a small letter (an x-height) of your writing comes out on paper.
 * The document's own measures are in letters, so it's that which says how much fits a page.
 */
data class PageSetup(
    val size: String = PageSizes.A4.name,
    val widthMm: Double = PageSizes.A4.widthMm,
    val heightMm: Double = PageSizes.A4.heightMm,
    val landscape: Boolean = false,
    val marginMm: Double = 18.0,
    val letterMm: Double = 4.0,
) {
    /** Across and down, as the paper lies. */
    val paperWidthMm: Double get() = if (landscape) heightMm else widthMm
    val paperHeightMm: Double get() = if (landscape) widthMm else heightMm

    /** The same in letters (x-heights). */
    val widthXh: Double get() = paperWidthMm / letterMm
    val heightXh: Double get() = paperHeightMm / letterMm
    val marginXh: Double get() = marginMm / letterMm
    /** How far down one page's writing area runs, in letters. */
    val contentHeightXh: Double get() = max(heightXh - 2 * marginXh, 4.0)
    val contentWidthXh: Double get() = max(widthXh - 2 * marginXh, 4.0)

    /** "A4 · 210 × 297 mm · upright" */
    fun describe(): String = "$size · ${PageSizes.num(paperWidthMm)} × ${PageSizes.num(paperHeightMm)} mm · ${if (landscape) "landscape" else "portrait"}"

    fun encode(): String = listOf(size.replace(";", ","), num(widthMm), num(heightMm), if (landscape) "landscape" else "portrait", num(marginMm), num(letterMm)).joinToString(";")

    companion object {
        private fun num(v: Double) = String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')

        fun of(size: PageSize, landscape: Boolean = false, marginMm: Double = 18.0, letterMm: Double = 4.0) =
            PageSetup(size.name, size.widthMm, size.heightMm, landscape, marginMm, letterMm)

        /** Read back from [encode]; null if it isn't one. */
        fun decode(s: String?): PageSetup? {
            if (s.isNullOrBlank()) return null
            val p = s.split(';')
            if (p.size < 6) return null
            val w = p[1].toDoubleOrNull() ?: return null
            val h = p[2].toDoubleOrNull() ?: return null
            val m = p[4].toDoubleOrNull() ?: return null
            val l = p[5].toDoubleOrNull() ?: return null
            if (w <= 0 || h <= 0 || l <= 0) return null
            return PageSetup(p[0], w, h, p[3] == "landscape", m.coerceAtLeast(0.0), l)
        }
    }
}

/**
 * A box of text in page layout: on [page] (from 0), its top-left corner [x], [y] letters
 * (x-heights) from the page's top-left corner, [width] letters wide. Its paragraphs are the
 * document's paragraphs that name it ([Paragraph.frame]); it's as tall as they are.
 */
data class DocFrame(
    val id: Long, val page: Int, val x: Double, val y: Double, val width: Double,
    /** The layer it's in ([DocLayer.id]); boxes of text start in Text. See Layers.kt. */
    val layer: Int = Layers.TEXT,
    /** Its place in its layer's stack: higher is nearer the front. Ties: earlier in [Doc.frames] is further back. */
    val z: Int = 0,
)

/** Each paragraph's box of text: its own, or the one of the paragraph before it (0: none yet, the main box). */
fun Doc.frameIds(): List<Long> {
    var current = 0L
    return paragraphs.map { p -> if (p.frame != 0L) current = p.frame; current }
}

/** The box of text item [id] is in (a word in a table's cell: the table's), or null. */
fun Doc.frameOf(id: Long): DocFrame? {
    val ids = frameIds()
    val p = paragraphs.indexOfFirst { para -> para.items.any { it.id == id || (it is DocTable && it.cellOf(id) >= 0) } }
    if (p < 0) return null
    return frames.firstOrNull { it.id == ids[p] }
}

/** What's written in box of text [frame], in order (tables as themselves). */
fun Doc.frameItems(frame: Long): List<DocItem> {
    val ids = frameIds()
    return paragraphs.filterIndexed { i, _ -> ids[i] == frame }.flatMap { it.items }
}

/**
 * Every paragraph naming its box of text, and boxes no paragraph is in any more gone: after
 * an edit, a new paragraph stays in the box it was made in, whatever happens around it later.
 * Only in page layout; this same document when nothing changes.
 */
fun Doc.fixFrames(): Doc {
    if (meta.page == null) return this
    val ids = frameIds()
    val missing = paragraphs.withIndex().any { (i, p) -> p.frame != ids[i] }
    val used = ids.toSet()
    val unused = frames.any { it.id !in used }
    if (!missing && !unused) return this
    return copy(
        paragraphs = if (missing) paragraphs.mapIndexed { i, p -> if (p.frame == ids[i]) p else p.copy(frame = ids[i]) } else paragraphs,
        frames = if (unused) frames.filter { it.id in used } else frames,
    )
}

/** The boxes of text as you'd read them: page by page, top to bottom, then left to right. */
fun Doc.framesInReadingOrder(): List<DocFrame> = frames.sortedWith(compareBy({ it.page }, { it.y }, { it.x }))

/** The paragraphs in reading order (box by box, see [framesInReadingOrder]); for text and export. */
fun Doc.inReadingOrder(): Doc {
    if (frames.isEmpty()) return this
    val ids = frameIds()
    val rank = framesInReadingOrder().withIndex().associate { (i, f) -> f.id to i }
    val order = paragraphs.indices.sortedWith(compareBy({ rank[ids[it]] ?: -1 }, { it }))
    if (order == paragraphs.indices.toList()) return this
    return copy(paragraphs = order.map { paragraphs[it] })
}

/**
 * The document laid out on [setup]'s paper. Where it flowed, all its writing goes in one box
 * of text inside the margins, carried from page to page (so it looks as it did, broken into
 * pages), and drawings you placed keep their spot, measured from the margin as before. A
 * document that was on paper before keeps its boxes where they were.
 */
fun Doc.toPageLayout(setup: PageSetup): Doc {
    if (meta.page != null) return copy(meta = meta.copy(page = setup))
    val ids = frameIds()
    val known = frames.map { it.id }.toSet()
    var d = this
    var fs = frames
    // writing that's in no box yet (all of it, the first time): one box inside the margins
    if (ids.any { it == 0L || it !in known }) {
        val main = DocFrame(Doc.newId(), 0, setup.marginXh, setup.marginXh, setup.contentWidthXh)
        fs = fs + main
        d = d.copy(paragraphs = paragraphs.mapIndexed { i, p -> if (ids[i] == 0L || ids[i] !in known) p.copy(frame = main.id) else p.copy(frame = ids[i]) })
    }
    // placed drawings: their place in the flow (from the margin) onto the pages
    val ch = setup.contentHeightXh
    val boxes = d.boxes.map { b ->
        val page = max(0, Math.floor(b.y / ch).toInt())
        b.copy(page = page, x = setup.marginXh + b.x, y = setup.marginXh + (b.y - page * ch))
    }
    return d.copy(boxes = boxes, frames = fs, meta = meta.copy(page = setup))
}

/**
 * The document flowing again: its paragraphs in reading order (box by box), placed drawings
 * at about the spot they had on the pages. The boxes of text are kept, so going back to the
 * same paper puts everything back where it was.
 */
fun Doc.toFlowing(): Doc {
    val setup = meta.page ?: return this
    val d = inReadingOrder()
    val ch = setup.contentHeightXh
    val boxes = d.boxes.map { b -> b.copy(page = 0, x = max(0.0, b.x - setup.marginXh), y = max(0.0, b.page * ch + b.y - setup.marginXh)) }
    return d.copy(boxes = boxes, meta = meta.copy(page = null))
}

/** A new box of text [frame] holding [items] as its first paragraph, on top of its layer (its z is set). */
fun Doc.addFrame(frame: DocFrame, items: List<DocItem>): Doc {
    if (items.isEmpty()) return this
    // a new box of text goes on top of its layer (z: see Layers.kt)
    val f = frame.copy(z = topZ(layerOfFrame(frame)) + 1)
    return copy(frames = frames + f, paragraphs = paragraphs + Paragraph(items, frame = f.id))
}

/** Takes [ids] out of wherever they are and starts a new box of text [frame] with them. */
fun Doc.toNewFrame(ids: Set<Long>, frame: DocFrame): Doc {
    val moving = items.filter { it.id in ids && (tableOf(it.id)?.let { t -> t.id == it.id } ?: true) }
    if (moving.isEmpty()) return this
    return remove(ids).addFrame(frame, moving)
}

fun Doc.moveFrame(id: Long, page: Int, x: Double, y: Double): Doc =
    copy(frames = frames.map { if (it.id == id) it.copy(page = max(0, page), x = x, y = y) else it })

fun Doc.resizeFrame(id: Long, width: Double): Doc =
    copy(frames = frames.map { if (it.id == id) it.copy(width = max(3.0, width)) else it })

/** Moves a placed drawing (page layout: onto [page], from its top-left corner). */
fun Doc.moveBoxTo(id: Long, page: Int, x: Double, y: Double): Doc =
    copy(boxes = boxes.map { if (it.id == id) it.copy(page = max(0, page), x = x, y = y) else it })

/** The document laid out on pages: [flow] as one, the sheets of paper, and each box of text's room. */
class PagedResult(
    val flow: FlowResult,
    /** Each page's paper (px). */
    val sheets: List<Box>,
    /** Where each box of text's writing landed (px), by id; from its top-left corner, at least a line tall. */
    val frames: Map<Long, Box>,
    val breaks: PageBreaks,
    /** The pages' left edge and one letter, px: to turn spots on screen into places on a page. */
    val sheetLeft: Double,
    val xHeight: Double,
) {
    /** A spot (px, unscrolled) as (page, letters from its left, letters from its top). */
    fun onPage(x: Double, y: Double): Triple<Int, Double, Double> {
        val n = breaks.pageAt(y).coerceAtMost(sheets.lastIndex.coerceAtLeast(0))
        return Triple(n, (x - sheetLeft) / xHeight, (y - breaks.pageTop(n)) / xHeight)
    }

    /** The box of text whose room holds (x, y) px, or that the spot is just below (within [below] px); the nearest. */
    fun frameAt(x: Double, y: Double, below: Double): Long? = frames.entries
        .filter { (_, b) -> x >= b.minX - xHeight && x <= b.maxX + xHeight && y >= b.minY - 0.5 * xHeight && y <= b.maxY + below }
        .minByOrNull { (_, b) -> if (y <= b.maxY) 0.0 else y - b.maxY }?.key
}

object PageFlow {
    /** Room between pages, in letters. */
    const val GAP_XH = 1.5

    /** The pages for paper [setup] at [xHeight] px a letter, the first page's top edge at [first]. */
    fun breaks(setup: PageSetup, xHeight: Double, first: Double): PageBreaks {
        val h = setup.heightXh * xHeight
        val m = setup.marginXh * xHeight
        return PageBreaks(first, h + GAP_XH * xHeight, h, m, h - m)
    }

    /**
     * Lays [doc] out on its paper ([DocMeta.page]), each page [base]'s letter size
     * ([FlowSettings.xHeight]) times the paper's width in letters across, its left edge at
     * [sheetLeft] px and the first page's top at [first] px. Line spacing, paragraph gaps,
     * indents and grid come from [base]; margins are the paper's. Free blocks go first,
     * then each box of text, its lines going round free blocks that wrap text and round the
     * writing of boxes made after it (a box you write or drop onto others sits on top, and
     * they make room). Always one empty page more than is written on, to go on writing.
     */
    fun place(
        doc: Doc,
        shown: Map<Long, InkStroke>,
        frames: Map<String, WordFrame>,
        base: FlowSettings,
        sheetLeft: Double,
        first: Double,
        sourceXHeight: Double,
        wordGapXh: Double,
        cache: FlowCache? = null,
    ): PagedResult {
        val setup = doc.meta.page ?: PageSetup()
        val X = base.xHeight
        val breaks = breaks(setup, X, first)
        val pageW = setup.widthXh * X
        cache?.let { it.next = HashMap(); it.reused = 0; it.made = 0 }
        val plain = base.copy(width = pageW, margin = 0.0, topExtra = 0.0, originX = sheetLeft, originY = first, pages = null)

        // placed drawings and words, each on its page
        val flowBoxes = doc.toBoxes().zip(doc.boxes).map { (fb, b) ->
            FlowBox(fb.items, b.x, (breaks.pageTop(b.page) - first) / X + b.y, b.width, doc.wrapsText(b), fb.id, fb.table)
        }
        val boxed = if (flowBoxes.isEmpty()) null else
            Flow.place(emptyList(), shown, frames, plain, sourceXHeight, wordGapXh, 0.0, flowBoxes, cache, continueCache = true)
        val strokes = ArrayList<InkStroke>()
        val placed = ArrayList<Placed>()
        val baselines = ArrayList<Double>()
        val tables = HashMap<Long, TableGrid>()
        boxed?.let { strokes.addAll(it.strokes); placed.addAll(it.placed); tables.putAll(it.tables) }
        val boxRects = boxed?.boxes.orEmpty()
        val obstacles = doc.boxes.filter { doc.wrapsText(it) }.mapNotNull { boxRects[it.id] }

        // each box of text, its paragraphs together
        val ids = doc.frameIds()
        val byId = doc.frames.associateBy { it.id }
        val main = DocFrame(0L, 0, setup.marginXh, setup.marginXh, setup.contentWidthXh)
        val groups = LinkedHashMap<Long, MutableList<Paragraph>>()
        doc.paragraphs.forEachIndexed { i, p -> groups.getOrPut(if (byId.containsKey(ids[i])) ids[i] else 0L) { ArrayList() }.add(p) }
        val lastFrame = ids.lastOrNull()?.let { if (byId.containsKey(it)) it else 0L }
        val frameRects = HashMap<Long, Box>()
        var lines = 0
        var next = breaks.pageTop(0) + breaks.contentTop + 2.0 * X
        var nextLeft = sheetLeft + setup.marginXh * X
        // boxes nearer the front (higher layer, then higher in its layer: by default the ones
        // made later) are laid out first, and the boxes under them go round their writing
        val rank = doc.frameRanks()
        val results = HashMap<Long, FlowResult>()
        val inkOf = ArrayList<Box>()
        for (id in groups.keys.sortedByDescending { rank[it] ?: -1 }) {
            val f = byId[id] ?: main
            val ox = sheetLeft + f.x * X
            val oy = breaks.pageTop(f.page) + f.y * X
            val w = f.width * X
            val settings = base.copy(width = w, margin = 0.0, topExtra = 0.0, originX = ox, originY = oy, pages = breaks)
            val near = (obstacles + inkOf).filter { it.maxX > ox && it.minX < ox + w }
            val r = Flow.place(doc.flowOf(groups.getValue(id)), shown, frames, settings, sourceXHeight, wordGapXh, 0.0, emptyList(), cache, near, continueCache = true)
            results[id] = r
            val ink = r.placed.map { it.box }.reduceOrNull { a, b -> a.union(b) }
            ink?.let { inkOf.add(it) }
            val room = Box(ox, oy, ox + w, oy + 2.6 * X)
            frameRects[id] = ink?.let { Box(ox, oy, ox + w, max(it.maxY, room.maxY)) } ?: room
        }
        // in reading order of the paragraphs again
        for (id in groups.keys) {
            val r = results.getValue(id)
            strokes.addAll(r.strokes)
            var most = -1
            for (p in r.placed) {
                if (p.line >= 0) { most = max(most, p.line); placed.add(Placed(p.key, p.line + lines, p.box, p.anchorY)) } else placed.add(p)
            }
            lines += most + 1
            baselines.addAll(r.baselines)
            tables.putAll(r.tables)
            if (id == lastFrame) { next = r.nextBaseline; nextLeft = r.nextLeft }
        }
        cache?.let { it.last = it.next; it.next = HashMap() }

        // as many pages as are written on, and one more
        var used = -1
        for (b in frameRects.values + boxRects.values) used = max(used, breaks.pageAt(b.maxY - 1.0))
        for (f in doc.frames) used = max(used, f.page)
        for (b in doc.boxes) used = max(used, b.page)
        val count = if (used < 0) 1 else used + 2
        val sheets = (0 until count).map { n -> Box(sheetLeft, breaks.pageTop(n), sheetLeft + pageW, breaks.pageTop(n) + breaks.height) }
        val flow = FlowResult(strokes, placed, breaks.pageTop(count), boxRects, next, nextLeft, base.lineSpacing * X, baselines, tables)
        return PagedResult(flow, sheets, frameRects, breaks, sheetLeft, X)
    }

    /**
     * Where a box of text for writing whose first baseline is at [baseline] and whose ink
     * starts at [left] px goes: that line's page, its top two letters above the baseline,
     * as wide as there's room to the right margin (or, past it, to the paper's edge).
     */
    fun frameFor(r: PagedResult, setup: PageSetup, left: Double, baseline: Double): DocFrame {
        val (page, x, y) = r.onPage(left, baseline - 1.0 * r.xHeight)
        val top = y - 1.0
        val toMargin = setup.widthXh - setup.marginXh - x
        val width = if (toMargin >= 8.0) toMargin else max(4.0, setup.widthXh - x - 0.5)
        return DocFrame(Doc.newId(), page, x.coerceIn(0.0, max(0.0, setup.widthXh - 4.0)), max(0.0, top), width)
    }
}
