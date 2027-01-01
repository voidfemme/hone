package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/** How a flowing document is laid out. Lengths in x-heights unless marked px. */
data class FlowSettings(
    /** Width of the document view, px. */
    val width: Double,
    /** Letter size in the document, px. Shrinking words = lowering this. */
    val xHeight: Double = 40.0,
    /** Baseline to baseline. */
    val lineSpacing: Double = 3.4,
    /** Left, right and top margin. */
    val margin: Double = 2.0,
    /** Gap between words; null uses your own measured gap. */
    val wordGap: Double? = null,
    /** Extra space between paragraphs. */
    val paragraphGap: Double = 1.2,
    /** First-line indent of each paragraph. */
    val indent: Double = 0.0,
    /** Room above the first line, on top of the margin. */
    val topExtra: Double = 1.5,
    /**
     * Grid mode: the width of a grid cell, in x-heights (null: off). Words start on the
     * grid and take whole cells, so what's written lines up down the page; lines of
     * numbers one after another (a sum) line up on the right.
     */
    val grid: Double? = null,
    /** Page layout: where this box of text's left and top edges are, px (its margins are inside). */
    val originX: Double = 0.0,
    val originY: Double = 0.0,
    /** Page layout: the pages lines go down onto; a line that would cross a page's foot goes on to the next. */
    val pages: PageBreaks? = null,
    /** The margin for marks shows: the writing starts this much further in, and a list's markers stand in that room ([MarginMarks]). 0: hidden. */
    val strip: Double = 0.0,
) {
    /** Where the writing starts, px from the left. */
    val start get() = originX + (margin + strip) * xHeight
    /** Where the margin's rule stands. */
    val rule get() = start - MarginMarks.RULE * xHeight
    /** Where the writing area starts, px from the top. */
    val top get() = (margin + topExtra) * xHeight
}

/**
 * Pages one under another, for [Flow.place] to break lines between: the first page's top
 * edge at [first], each [stride] px below the last, [height] px tall, writing from
 * [contentTop] to [contentBottom] px down from a page's top edge.
 */
data class PageBreaks(val first: Double, val stride: Double, val height: Double, val contentTop: Double, val contentBottom: Double) {
    /** The page (from 0) that [y] is on or just above. */
    fun pageAt(y: Double): Int = maxOf(0, kotlin.math.floor((y - first) / stride).toInt())
    fun pageTop(n: Int): Double = first + n * stride

    /**
     * How far down something from [top] to [bottom] has to go to sit on a page: nothing if
     * it does; to the next page's writing area if it would cross the foot of the writing area
     * (or, starting below that, a footer, the page's bottom edge) or starts between pages.
     */
    fun shift(top: Double, bottom: Double): Double {
        val n = pageAt(top)
        val pt = pageTop(n)
        val a = top - pt
        val b = bottom - pt
        if (bottom - top > contentBottom - contentTop) return if (a > height) pageTop(n + 1) + contentTop - top else 0.0
        val limit = if (a < contentBottom) contentBottom else height
        return if (b > limit + 1e-6 || a > height) pageTop(n + 1) + contentTop - top else 0.0
    }
}

/**
 * How words flow around a drawing in the document, like an image in a word processor.
 * Stored on the drawing's strokes (see [Tags.WRAP]).
 */
enum class Wrap(val tag: String) {
    /** Decide from where you drew it: beside text wraps on that side, otherwise its own line. */
    AUTO("auto"),
    /** Its own line, at the left margin. */
    BLOCK("block"),
    /** Its own line, centred. */
    CENTER("center"),
    /** At the left margin, with words flowing down its right side. */
    LEFT("left"),
    /** At the right margin, with words flowing down its left side. */
    RIGHT("right"),
    /** In the sentence, like a big word. */
    INLINE("inline");

    val floats get() = this == LEFT || this == RIGHT

    companion object {
        fun of(tag: String?) = entries.firstOrNull { it.tag == tag } ?: AUTO
    }
}

/** One thing in a paragraph: a word, or a drawing that sits among the words. */
/**
 * How a word is drawn beyond its ink, from its [WordStyle]: heavier, slanted, with a line
 * under or through it, a colour, a highlight behind it, a link's mark.
 */
data class Look(
    val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val strike: Boolean = false,
    val ink: Int? = null, val highlight: Int? = null, val link: Boolean = false,
    /** A to-do's marker: 1 its box, 2 ticked, 3 a further piece of it (drawn as part of the first); 0 not one. */
    val todo: Int = 0,
    /** The to-do had a dash before its box ("- [ ]"). */
    val todoDash: Boolean = false,
    /** Drawn faint: the words of a ticked to-do. */
    val muted: Boolean = false,
    /** How far the to-do is, on its marker. */
    val box: BoxState = BoxState.OPEN,
) {
    companion object {
        val PLAIN = Look()
        /** How much heavier bold ink is. */
        const val BOLD_WIDTH = 1.7
        /** How far italic leans: x moves this much per unit of height above the baseline. */
        const val ITALIC_LEAN = 0.25

        /** A word's look from its style; a heading's words are bold. */
        fun of(s: WordStyle, heading: Boolean = false) =
            Look(s.bold || heading, s.italic, s.underline, s.strike, s.ink, s.highlight, s.link != null)

        /** How much bigger a heading of [level] is drawn (1 is the biggest); 0: not a heading. */
        fun headingScale(level: Int) = when (level) { 0 -> 1.0; 1 -> 1.5; 2 -> 1.3; 3 -> 1.15; else -> 1.05 }
    }
}

/** The kinds of line the layout draws for formatting ([Tags.DECO]). */
object Deco {
    const val UNDERLINE = "underline"
    const val STRIKE = "strike"
    const val HIGHLIGHT = "highlight"
    const val LINK = "link"
    const val QUOTE = "quote"
    /** One Tab's width, in x-heights. */
    const val TAB_STOP = 2.6
    const val BAND = "band"
    /** On a [BAND]: the heading's level. */
    const val LEVEL = "level"
    /** On a word's own stroke: drawn bold (heavier than written). */
    const val BOLD = "bold"
    /** On a stroke: drawn faint (a ticked to-do's line). */
    const val MUTED = "muted"
    /** A to-do's dash and box, drawn neat. */
    const val TODO = "todo"
    /** The tick in a ticked to-do's box. */
    const val TICK = "tick"
    /** What shows in the box of a to-do that is partly done, or dropped. */
    const val PART = "part"
    val ALL = listOf(UNDERLINE, STRIKE, HIGHLIGHT, LINK, QUOTE, BAND, TODO, TICK, PART)
}

/** A line the layout drew for formatting, not ink you wrote. */
fun InkStroke.isDecor() = tags[Tags.KIND] == Tags.DECOR

sealed class FlowItem {
    /** A word; [size] scales it (1 = the document's letter size); [look]: how it's set. */
    class Word(val group: WordGroup, val size: Double = 1.0, val look: Look = Look.PLAIN,
               /** It reads as a number: lined up on the right in a table's cell, and in sums in grid mode. */
               val number: Boolean = false) : FlowItem()
    /** A drawing floated to one side ([Wrap.LEFT], [Wrap.RIGHT]) or sitting in the line ([Wrap.INLINE]). */
    class Figure(val strokes: List<InkStroke>, val wrap: Wrap, val scale: Double) : FlowItem()
}

/** A piece of the document in reading order. */
sealed class FlowBlock {
    /**
     * [markerItems]: a list item whose first that many items are its marker ("1.", or
     * "-" and "[]"); the marker starts at the margin and the rest hangs past it, every
     * line. [hanging]: the rest of a list item (after a drawing on its own line), indented to match.
     */
    class Paragraph(val items: List<FlowItem>, val markerItems: Int = 0, val hanging: Boolean = false,
                    /** Empty lines above it. */
                    val blankLines: Int = 0,
                    /** A heading's level (1 is the top), 0 for ordinary text. */
                    val heading: Int = 0,
                    /** A block quote: set in, with a rule beside it. */
                    val quote: Boolean = false,
                    /** Tab levels in: the whole paragraph, every line, sits this far from the margin. */
                    val indent: Int = 0) : FlowBlock() {
        val listItem get() = markerItems > 0
        val words: List<WordGroup> get() = items.filterIsInstance<FlowItem.Word>().map { it.group }
    }
    /** A drawing on its own line ([Wrap.BLOCK] or [Wrap.CENTER]). */
    class Figure(val strokes: List<InkStroke>, val wrap: Wrap = Wrap.BLOCK, val scale: Double = 1.0, val blankLines: Int = 0) : FlowBlock()
    /**
     * A table you drew, on its own lines: your [lines] (drawn where [grid] is), and the words
     * in each cell, row by row from the top left. Each cell wraps its own words.
     */
    class Table(val id: Long, val lines: List<InkStroke>, val grid: TableGrid, val cells: List<List<FlowItem>>, val blankLines: Int = 0,
                /** Each column's [CellAlign]. */
                val align: List<Int> = emptyList()) : FlowBlock()
}

/**
 * Words or drawings placed freely at ([x], [y]) x-heights from the top-left margin,
 * laid out within [width] x-heights. With [wrapText], lines beside it make room.
 */
class FlowBox(val items: List<FlowItem>, val x: Double, val y: Double, val width: Double, val wrapText: Boolean, val id: Long = 0,
              /** A table floating here (the block is only this table): its top-left corner is at ([x], [y]), at most [width] wide. */
              val table: FlowBlock.Table? = null)

/** Where something landed in the document. Words keep their key; a drawing is "f:<id>,<id>,...". */
/** [anchorY]: where its own baseline went, on screen (a drawing's top). */
class Placed(val key: String, val line: Int, val box: Box, val anchorY: Double = box.maxY)

class FlowResult(
    val strokes: List<InkStroke>,
    val placed: List<Placed>,
    /** Total document height, px (for scrolling). */
    val height: Double,
    /** Where each free block landed (by its id), on screen. */
    val boxes: Map<Long, Box> = emptyMap(),
    /** Where a new paragraph at the end would start: its first baseline and left edge, on screen. */
    val nextBaseline: Double = 0.0,
    val nextLeft: Double = 0.0,
    /** One line's height (baseline to baseline), px. */
    val lineHeight: Double = 0.0,
    /** Where every line of words sits (its baseline), on screen, top to bottom: for ruled paper. */
    val baselines: List<Double> = emptyList(),
    /** Where each table's grid landed (by its id), on screen. */
    val tables: Map<Long, TableGrid> = emptyMap(),
) {
    /** The table key of [id] in [placed]. */
    companion object { fun tableKey(id: Long) = "t:$id" }
}

/**
 * Strokes [Flow.place] already moved, kept for the next layout. A word whose ink and
 * position haven't changed gets the very same moved strokes back instead of new
 * copies of all its points, so laying a long document out again after a small edit
 * only moves what moved. One cache per view; it keeps only what the last layout used.
 */
class FlowCache {
    internal class Moved(val src: InkStroke, val k: Double, val fromX: Double, val fromY: Double, val toX: Double, val toY: Double, val out: InkStroke)
    internal var last = HashMap<Long, Moved>()
    internal var next = HashMap<Long, Moved>()
    /** Moves reused and made in the last layout, for timing logs. */
    var reused = 0; internal set
    var made = 0; internal set
}

/**
 * Reflows a page into a document: words become boxes of ink that wrap at the view's
 * width and can be shrunk or grown, like letters in a word processor, and drawings
 * sit on their own lines or have the words flow around them. Your ink is only scaled
 * and moved, never redrawn.
 */
object Flow {

    /** The key of a drawing made of [strokes], as [Placed] uses it. */
    fun figureKey(strokes: List<InkStroke>) = "f:" + strokes.map { it.id }.sorted().joinToString(",")

    /**
     * Splits a page into paragraphs and drawings, in reading order. A new paragraph
     * starts after a clearly bigger gap between lines than usual, or at an indented line.
     * Drawings that float or sit in a line join the paragraph they're beside.
     */
    fun blocks(layout: PageLayout): List<FlowBlock> {
        val lines = layout.lines.sortedBy { it.metrics.baseline.y(it.box.centerX) }
        val loose = layout.doodles + layout.unsure
        if (lines.isEmpty() && loose.isEmpty()) return emptyList()
        val xh = if (lines.isEmpty()) 40.0 else median(lines.map { it.metrics.xHeight })

        // drawings: loose strokes that touch (within an x-height) belong together
        val textLeft = lines.minOfOrNull { it.box.minX }
        val textRight = lines.maxOfOrNull { it.box.maxX }
        class Fig(val strokes: List<InkStroke>, val box: Box, val wrap: Wrap, val scale: Double)
        val figures = cluster(loose, xh).mapNotNull { strokes ->
            val box = inkBox(strokes) ?: return@mapNotNull null
            val chosen = Wrap.of(strokes.firstNotNullOfOrNull { it.tags[Tags.WRAP] })
            val scale = strokes.firstNotNullOfOrNull { it.tags[Tags.SCALE]?.toDoubleOrNull() } ?: 1.0
            Fig(strokes, box, if (chosen != Wrap.AUTO) chosen else autoWrap(box, lines, textLeft, textRight), scale)
        }

        // reading order: lines by baseline; floating drawings where they start, others by their middle
        val events = lines.map { it.metrics.baseline.y(it.box.centerX) to (it as Any) } +
            figures.map { f -> (if (f.wrap.floats || f.wrap == Wrap.INLINE) f.box.minY else f.box.centerY) to (f as Any) }
        val ordered = events.sortedBy { it.first }

        val baselines = lines.map { it.metrics.baseline.y(it.box.centerX) }
        val gaps = baselines.zipWithNext { a, b -> (b - a) / xh }
        val usual = if (gaps.size >= 2) median(gaps) else null
        val left = lines.map { it.box.minX }.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 4] }

        val out = ArrayList<FlowBlock>()
        var current = ArrayList<FlowItem>()
        var prevBaseline: Double? = null
        fun endParagraph() { if (current.isNotEmpty()) { out.add(FlowBlock.Paragraph(current)); current = ArrayList() } }
        for ((y, item) in ordered) {
            when (item) {
                is TextLine -> {
                    val gap = prevBaseline?.let { (y - it) / xh }
                    val bigGap = gap != null && (if (usual != null) gap > maxOf(usual * 1.6, usual + 1.5) else gap > 5.5)
                    val indented = lines.size > 1 && item.box.minX - left > 2.0 * xh
                    // a drawing floated beside the paragraph shouldn't make its text look indented
                    val besideFloat = current.any { it is FlowItem.Figure && it.wrap.floats }
                    if (bigGap || (indented && !besideFloat)) endParagraph()
                    current.addAll(item.words.sortedBy { it.box.minX }.map { FlowItem.Word(it) })
                    prevBaseline = y
                }
                is Fig -> {
                    if (item.wrap.floats || item.wrap == Wrap.INLINE) {
                        current.add(FlowItem.Figure(item.strokes, item.wrap, item.scale))
                    } else {
                        endParagraph()
                        out.add(FlowBlock.Figure(item.strokes, item.wrap, item.scale))
                        prevBaseline = null
                    }
                }
            }
        }
        endParagraph()
        return out
    }

    /**
     * Where a drawing goes when you haven't said: beside lines of text, it floats on the
     * side you drew it; between paragraphs, its own line (centred if you drew it centred).
     */
    private fun autoWrap(box: Box, lines: List<TextLine>, textLeft: Double?, textRight: Double?): Wrap {
        if (lines.isEmpty() || textLeft == null || textRight == null) return Wrap.BLOCK
        val beside = lines.filter { l ->
            val overlap = minOf(box.maxY, l.box.maxY) - maxOf(box.minY, l.box.minY)
            overlap > 0.3 * minOf(box.height, l.box.height) && (l.box.maxX < box.minX + 0.2 * box.width || l.box.minX > box.maxX - 0.2 * box.width)
        }
        val centre = (textLeft + textRight) / 2
        if (beside.isNotEmpty()) return if (box.centerX < centre) Wrap.LEFT else Wrap.RIGHT
        return if (kotlin.math.abs(box.centerX - centre) < 0.12 * (textRight - textLeft)) Wrap.CENTER else Wrap.BLOCK
    }

    private data class Item5(val strokes: List<InkStroke>, val box: Box, val baseY: Double, val k: Double, val key: String)

    /** A drawing floated to one side, taking up room that lines beside it go around. One placed freely has no side: see [LEAST]. */
    private class Floater(val minX: Double, val maxX: Double, val minY: Double, val maxY: Double, val left: Boolean = false)

    /**
     * The least room, in letters, that a paragraph too long for one line there takes beside a drawing.
     * Writing starts from the left, so it keeps to the left of a drawing that leaves it this much, or
     * all it needs; else it goes to the next room along. The page's width has no part in it: turning
     * the tablet must not send words to the drawing's other side (voidfemme, 12/29).
     */
    private const val LEAST = 8.0

    /**
     * Lays [blocks] out at [settings]. [shown] holds the strokes as currently drawn
     * (cleaned or raw) by id; [frames] each word's baseline and x-height in those
     * strokes. [sourceXHeight] is the page's letter size (it maps to settings.xHeight,
     * so words keep their sizes relative to each other); [wordGapXh] your own gap.
     * Everything is shifted up by [scroll] px.
     */
    fun place(
        blocks: List<FlowBlock>,
        shown: Map<Long, InkStroke>,
        frames: Map<String, WordFrame>,
        settings: FlowSettings,
        sourceXHeight: Double,
        wordGapXh: Double,
        scroll: Double = 0.0,
        boxes: List<FlowBox> = emptyList(),
        cache: FlowCache? = null,
        /** Page layout: things on the page the lines go around (px, unscrolled), the side they're on by their middle. */
        obstacles: List<Box> = emptyList(),
        /** Page layout: one of several boxes laid out in turn, sharing [cache] (see [PageFlow]); the cache is turned over by the caller. */
        continueCache: Boolean = false,
    ): FlowResult {
        if (!continueCache) cache?.let { it.next = HashMap(); it.reused = 0; it.made = 0 }
        val X = settings.xHeight
        val s = X / sourceXHeight
        // what was placed freely stands where it is on the sheet, whether the margin for marks shows or not
        val sheetLeft = settings.originX + settings.margin * X
        val left = settings.start
        val right = maxOf(settings.originX + settings.width - settings.margin * X, left + 4 * X)
        val pages = settings.pages
        val cell = (settings.grid ?: 0.0) * X
        val gap = if (cell > 0) cell else (settings.wordGap ?: wordGapXh) * X
        // a typeface's words are all exactly the letter size; your writing keeps its sizes relative to each other
        fun scaleOf(strokes: List<InkStroke>, frame: WordFrame?): Double =
            if (frame != null && TypedText.isTypeface(strokes)) X / maxOf(frame.xHeight, 1e-6) else s
        fun natural(w: FlowItem.Word): Double = if (TypedText.isTypeface(w.group.strokes)) w.size
            else (frames[w.group.key]?.xHeight ?: sourceXHeight) / sourceXHeight * w.size
        /** [box] of the word [key]'s ink, or on the grid the squares its digits stand in. */
        fun seat(key: String, box: Box): Box = frames[key]?.takeIf { cell > 0 && it.from != null && it.to != null }?.let { box.copy(minX = it.from!!, maxX = it.to!!) } ?: box
        val out = ArrayList<InkStroke>()
        val placed = ArrayList<Placed>()
        val clearance = 0.25 * X
        val floatGap = 0.8 * X

        // top of the free space below everything placed so far (document coordinates)
        val top = settings.originY + settings.top
        var cursor = top
        // ink already placed that new lines must clear: the last line, and any floats
        // the first line's tall letters stay below the top too
        var above: List<Box> = listOf(Box(-1e9, top - 1.0, 1e9, top - 0.25 * X))
        val floats = ArrayList<Floater>()
        /** Free blocks that wrap text: always in the way, wherever the flow has got to. */
        val fixed = ArrayList<Floater>()
        fun goRound(b: Box) = fixed.add(Floater(b.minX - 0.3 * X, b.maxX + 0.3 * X, b.minY - 0.3 * X, b.maxY + 0.3 * X))
        for (o in obstacles) goRound(o)
        var line = 0
        var first = true
        val lineBaselines = ArrayList<Double>()
        var lastBandBottom = -Double.MAX_VALUE

        /** The room a line has between [top] and [bottom], once what is beside it takes its own. [need]: how wide its whole paragraph is on one line. */
        fun room(top: Double, bottom: Double, need: () -> Double): Pair<Double, Double> {
            var l = left
            var r = right
            for (f in floats) if (f.maxY > top && f.minY < bottom) { if (f.left) l = maxOf(l, f.maxX + floatGap) else r = minOf(r, f.minX - floatGap) }
            val beside = fixed.filter { it.maxY > top && it.minY < bottom && it.maxX + floatGap > l && it.minX - floatGap < r }
            if (beside.isEmpty()) return l to r
            // the rooms between them, from the left
            val rooms = ArrayList<Pair<Double, Double>>()
            var at = l
            for (f in beside.sortedBy { it.minX }) { if (f.minX - floatGap > at) rooms.add(at to f.minX - floatGap); at = maxOf(at, f.maxX + floatGap) }
            if (at < r) rooms.add(at to r)
            return rooms.firstOrNull { (a, b) -> b - a >= LEAST * X || b - a >= need() } ?: rooms.maxByOrNull { (a, b) -> b - a } ?: (l to l)
        }

        fun placeStrokes(strokes: List<InkStroke>, k: Double, fromX: Double, fromY: Double, toX: Double, toY: Double, key: String, lineNo: Int, srcBox: Box? = null,
                         look: Look = Look.PLAIN): Box? {
            val ty = toY - scroll
            for (st in strokes) {
                val moved = if (cache != null) cachedMove(cache, st, k, fromX, fromY, toX, ty) else move(st, k, fromX, fromY, toX, ty)
                out.add(if (look == Look.PLAIN) moved else styled(moved, look, ty))
            }
            val src = srcBox ?: inkBox(strokes) ?: return null
            // the moved points' box, worked out from the source box: the same floats
            // the points get, since rounding to float keeps their order (k > 0)
            fun mx(v: Double) = (toX + (v - fromX) * k).toFloat().toDouble()
            fun my(v: Double) = (ty + (v - fromY) * k).toFloat().toDouble()
            var b = Box(mx(src.minX), my(src.minY), mx(src.maxX), my(src.maxY))
            // slanted: the top leans right, anything below the line left
            if (look.italic) b = b.copy(minX = b.minX + (ty - b.maxY) * Look.ITALIC_LEAN, maxX = b.maxX + (ty - b.minY) * Look.ITALIC_LEAN)
            placed.add(Placed(key, lineNo, b, ty))
            return b.copy(minY = b.minY + scroll, maxY = b.maxY + scroll)
        }

        /**
         * A to-do's "- [ ]" at ([x], [baseline]), letters [sz] tall, drawn neat in your pen's
         * weight, with a tick when it's done. A further piece of the marker ([Look.todo] 3)
         * shares the first's box, so a tap anywhere on it finds it.
         */
        var todoBox: Box? = null
        fun placeTodo(look: Look, strokes: List<InkStroke>, sz: Double, x: Double, baseline: Double, key: String, lineNo: Int): Box? {
            val y = baseline - scroll
            if (look.todo == 3) { todoBox?.let { placed.add(Placed(key, lineNo, it, y)) }; return null }
            val pen = (strokes.map { it.width.toDouble() }.average().takeIf { it.isFinite() } ?: (0.09 * sz)).coerceIn(0.05 * sz, 0.16 * sz)
            val tags = if (look.muted) mapOf(Deco.MUTED to "1") else emptyMap()
            var bx = x
            if (look.todoDash) {
                out.add(decor(Deco.TODO, key, 0, x + 0.05 * sz, x + 0.6 * sz, y - 0.6 * sz, pen, null).withTags(tags))
                bx = x + 0.95 * sz
            }
            // as tall as a capital, sitting a little below the line like a bracket does
            val top = y - 1.45 * sz; val bot = y + 0.25 * sz
            val l = bx; val r = bx + 1.35 * sz; val lip = 0.28 * sz
            out.add(decorPath(Deco.TODO, key, 1, listOf(Vec(l + lip, top), Vec(l, top), Vec(l, bot), Vec(l + lip, bot)), pen, tags))
            out.add(decorPath(Deco.TODO, key, 2, listOf(Vec(r - lip, top), Vec(r, top), Vec(r, bot), Vec(r - lip, bot)), pen, tags))
            if (look.todo == 2) out.add(decorPath(Deco.TICK, key, 3,
                listOf(Vec(l + 0.25 * sz, y - 0.6 * sz), Vec(l + 0.58 * sz, y - 0.08 * sz), Vec(r + 0.25 * sz, y - 1.75 * sz)), pen * 1.15, emptyMap()))
            // partly done: the box fills up from its foot, a bar at a time; dropped: one line through the middle
            val bars = when (look.box) { BoxState.SOME -> 1; BoxState.HALF -> 2; BoxState.MOST -> 3; else -> 0 }
            for (i in 0 until bars) out.add(decor(Deco.PART, key, 3 + i, l + 0.36 * sz, r - 0.36 * sz, bot - (0.36 + 0.46 * i) * sz, 0.24 * sz, null).withTags(tags))
            if (look.box == BoxState.DROPPED) out.add(decor(Deco.PART, key, 3, l - 0.12 * sz, r + 0.12 * sz, (top + bot) / 2, pen * 1.15, null).withTags(tags))
            val b = Box(x, top - pen, r + pen, bot + pen)
            todoBox = b
            placed.add(Placed(key, lineNo, b, y))
            return b.copy(minY = b.minY + scroll, maxY = b.maxY + scroll)
        }

        /**
         * How big a drawing comes out: its own size setting ([Doc.fitted] has made it go with the letter size). Never
         * the page's width, a cell's room or the line height: only you resize a drawing.
         */
        fun figureScale(@Suppress("UNUSED_PARAMETER") box: Box, scale: Double, @Suppress("UNUSED_PARAMETER") maxWidth: Double) = scale

        /** Puts a drawing on its own line, below everything so far and clear of any floats. */
        fun placeBlock(strokes0: List<InkStroke>, wrap: Wrap, scale: Double, blankLines: Int = 0) {
            val strokes = strokes0.mapNotNull { shown[it.id] }
            val box = inkBox(strokes) ?: return
            val k = figureScale(box, scale, right - left)
            var top = cursor + (if (first) 0.0 else settings.paragraphGap * X) + blankLines * settings.lineSpacing * X
            top = maxOf(top, floats.maxOfOrNull { it.maxY + 0.4 * X } ?: top)
            val w = box.width * k
            val x = if (wrap == Wrap.CENTER) left + (right - left - w) / 2 else left
            for (b in above) if (b.maxX > x && b.minX < x + w) top = maxOf(top, b.maxY + clearance)
            repeat(fixed.size) { for (f in fixed) if (f.maxX > x && f.minX < x + w && f.maxY > top && f.minY < top + box.height * k) top = f.maxY + 0.4 * X }
            if (pages != null) top += pages.shift(top, top + box.height * k)
            val b = placeStrokes(strokes, k, box.minX, box.minY, x, top, figureKey(strokes0), -1, box)
            above = listOfNotNull(b)
            floats.clear()
            cursor = top + box.height * k + 0.6 * X
            first = false
        }

        /**
         * A table on its own lines. Its columns keep the widths you drew (all narrowed
         * together if that's wider than the page); each cell wraps its words within its
         * column, a word too wide for its column shrinks to fit, and a row grows taller
         * for whatever is written in it. Your lines stretch with the cells.
         */
        val tableGrids = HashMap<Long, TableGrid>()
        fun placeTable(t: FlowBlock.Table, float: Box? = null): Box? {
            val g = t.grid
            if (g.columns < 1 || g.rowCount < 1) return null
            // floating: ([float].minX, minY) is its corner and its width the most it may take; it leaves the flow alone
            val lft = float?.minX ?: left
            val rgt = float?.maxX ?: right
            val srcW = maxOf(g.cols.last() - g.cols.first(), 1e-6)
            val k = minOf(s, (rgt - lft) / srcW)
            val shrink = k / s
            val pad = 0.4 * X * shrink
            val wordGap = gap * shrink
            var top = float?.minY ?: (cursor + (if (first) 0.0 else settings.paragraphGap * X) + t.blankLines * settings.lineSpacing * X)
            val colX = g.cols.map { lft + (it - g.cols.first()) * k }
            val w = colX.last() - colX.first()
            if (float == null) {
                top = maxOf(top, floats.maxOfOrNull { it.maxY + 0.4 * X } ?: top)
                for (b in above) if (b.maxX > lft && b.minX < lft + w) top = maxOf(top, b.maxY + clearance)
                repeat(fixed.size) { for (f in fixed) if (f.maxX > lft && f.minX < lft + w && f.maxY > top && f.minY < top + (g.rows.last() - g.rows.first()) * k) top = f.maxY + 0.4 * X }
            }

            // each cell's words in lines
            class CellItem(val key: String, val strokes: List<InkStroke>, val box: Box, val baseY: Double, val k: Double, val look: Look, val number: Boolean) {
                val width get() = box.width * k
                val up get() = maxOf(0.0, (baseY - box.minY) * k)
                val down get() = maxOf(0.0, (box.maxY - baseY) * k)
            }
            class CellLine(val items: List<CellItem>) {
                val up get() = items.maxOfOrNull { it.up } ?: 0.0
                val down get() = items.maxOfOrNull { it.down } ?: 0.0
            }
            val cellLines = t.cells.mapIndexed { i, items ->
                val c = i % g.columns
                val room = maxOf(colX[c + 1] - colX[c] - 2 * pad, 0.5 * X)
                val lines = ArrayList<MutableList<CellItem>>()
                var x = 0.0
                for (item in items) {
                    val ci = when (item) {
                        is FlowItem.Word -> {
                            val st = item.group.strokes.mapNotNull { shown[it.id] }
                            val b = seat(item.group.key, inkBox(st) ?: continue)
                            val fr = frames[item.group.key] ?: WordFrame(b.maxY - 0.3 * sourceXHeight, sourceXHeight)
                            // a word wider than its column shrinks to fit it
                            val kw = minOf(scaleOf(st, fr) * item.size * shrink, room / maxOf(b.width, 1e-6))
                            CellItem(item.group.key, st, b, fr.baseline, kw, item.look, item.number)
                        }
                        is FlowItem.Figure -> {
                            val st = item.strokes.mapNotNull { shown[it.id] }
                            val b = inkBox(st) ?: continue
                            val kf = item.scale
                            CellItem(figureKey(item.strokes), st, b, b.maxY, kf, Look.PLAIN, false)
                        }
                    }
                    if (lines.isEmpty() || (lines.last().isNotEmpty() && x + ci.width > room)) { lines.add(ArrayList()); x = 0.0 }
                    lines.last().add(ci)
                    x += ci.width + wordGap
                }
                lines.map { CellLine(it) }
            }
            // how tall each cell's writing is, its lines baseline to baseline
            val step = 0.8 * settings.lineSpacing * X * shrink
            fun baselines(lines: List<CellLine>): List<Double> {
                val out = ArrayList<Double>()
                var y = 0.0
                for ((n, l) in lines.withIndex()) {
                    y = if (n == 0) maxOf(l.up, 1.0 * X * shrink) else maxOf(y + step, y + lines[n - 1].down + l.up + 0.25 * X * shrink)
                    out.add(y)
                }
                return out
            }
            val cellBase = cellLines.map { baselines(it) }
            val cellHeight = cellLines.mapIndexed { i, ls -> if (ls.isEmpty()) 0.0 else cellBase[i].last() + maxOf(ls.last().down, 0.45 * X * shrink) }
            val rowY = ArrayList<Double>()
            rowY.add(top)
            for (r in 0 until g.rowCount) {
                val drawn = (g.rows[r + 1] - g.rows[r]) * k
                val need = (0 until g.columns).maxOf { c -> cellHeight.getOrElse(r * g.columns + c) { 0.0 } } + 2 * pad
                rowY.add(rowY.last() + maxOf(drawn, need))
            }
            if (pages != null && float == null) {
                val d = pages.shift(rowY.first(), rowY.last())
                if (d > 0) for (i in rowY.indices) rowY[i] += d
            }
            val ty = rowY.map { it - scroll }
            // your lines, stretched to the cells (lft edge and first row edge at their new place)
            val to = TableGrid(colX, ty)
            val lines = t.lines.map { shown[it.id] ?: it }
            val warped = Tables.warp(lines, g, to, k, band = 0.6 * sourceXHeight)
            out.addAll(warped)
            // what's written in each cell: in the middle of its row, numbers on the rgt
            for ((i, ls) in cellLines.withIndex()) {
                if (ls.isEmpty()) continue
                val r = i / g.columns; val c = i % g.columns
                val rowTop = rowY[r]; val rowH = rowY[r + 1] - rowY[r]
                val offset = maxOf(pad, (rowH - cellHeight[i]) / 2)
                val numeric = ls.all { l -> l.items.all { it.number } }
                for ((n, l) in ls.withIndex()) {
                    val bl = rowTop + offset + cellBase[i][n]
                    val lineW = l.items.sumOf { it.width } + (l.items.size - 1) * wordGap
                    val a = t.align.getOrElse(c) { CellAlign.AUTO }
                    var x = when {
                        a == CellAlign.RIGHT || (a == CellAlign.AUTO && numeric) -> colX[c + 1] - pad - lineW
                        a == CellAlign.CENTER -> (colX[c] + colX[c + 1] - lineW) / 2
                        else -> colX[c] + pad
                    }
                    for (it in l.items) {
                        placeStrokes(it.strokes, it.k, it.box.minX, it.baseY, x, bl, it.key, if (float != null) -100 else line, it.box, it.look)
                        x += it.width + wordGap
                    }
                    line++
                }
            }
            val box = Box(colX.first(), rowY.first(), colX.last(), rowY.last())
            val shownBox = inkBox(warped)?.union(box.copy(minY = box.minY - scroll, maxY = box.maxY - scroll)) ?: box.copy(minY = box.minY - scroll, maxY = box.maxY - scroll)
            placed.add(Placed(FlowResult.tableKey(t.id), -1, shownBox, shownBox.minY))
            tableGrids[t.id] = to
            if (float != null) return Box(colX.first(), rowY.first(), colX.last(), rowY.last())
            above = listOf(shownBox.copy(minY = shownBox.minY + scroll, maxY = shownBox.maxY + scroll))
            floats.clear()
            cursor = maxOf(rowY.last(), shownBox.maxY + scroll) + 0.6 * X
            first = false
            return null
        }

        // free blocks first: they stay where you put them, and the flow goes around them
        val boxRects = HashMap<Long, Box>()
        for ((bi, fb) in boxes.withIndex()) {
            if (fb.table != null) {
                // a table floating like a text box: it keeps its corner, and the lines beside it make room
                val r = placeTable(fb.table, Box(sheetLeft + fb.x * X, top + fb.y * X, sheetLeft + fb.x * X + maxOf(fb.width * X, 3 * X), 0.0)) ?: continue
                boxRects[fb.id] = r.copy(minY = r.minY - scroll, maxY = r.maxY - scroll)
                if (fb.wrapText) goRound(r)
                continue
            }
            val bx = sheetLeft + fb.x * X
            val bw = maxOf(fb.width * X, 2 * X)
            var bl = top + fb.y * X + 2.0 * X
            var cx = bx
            val rects = ArrayList<Box>()
            var rowItems = 0
            for (item in fb.items) {
                val (strokes, box, baseY, k, key) = when (item) {
                    is FlowItem.Word -> {
                        val st = item.group.strokes.mapNotNull { shown[it.id] }
                        val b = inkBox(st) ?: continue
                        val fr = frames[item.group.key] ?: WordFrame(b.maxY - 0.3 * sourceXHeight, sourceXHeight)
                        Item5(st, b, fr.baseline, s * item.size, item.group.key)
                    }
                    is FlowItem.Figure -> {
                        val st = item.strokes.mapNotNull { shown[it.id] }
                        val b = inkBox(st) ?: continue
                        Item5(st, b, b.maxY, item.scale, figureKey(item.strokes))
                    }
                }
                val w = box.width * k
                if (rowItems > 0 && cx + w > bx + bw) { bl += settings.lineSpacing * X; cx = bx; rowItems = 0 }
                placeStrokes(strokes, k, box.minX, baseY, cx, bl, key, -100 - bi, box, if ((item as? FlowItem.Word)?.look?.muted == true) Look(muted = true) else Look.PLAIN)?.let { rects.add(it) }
                cx += w + gap
                rowItems++
            }
            val r = rects.reduceOrNull { a, b -> a.union(b) } ?: continue
            boxRects[fb.id] = r.copy(minY = r.minY - scroll, maxY = r.maxY - scroll)
            if (fb.wrapText) goRound(r)
        }

        // a heading's band goes on under a drawing that lies past the margin (on paper, the sheet ends it)
        val bandRight = maxOf(right, if (pages == null) boxRects.values.maxOfOrNull { it.maxX } ?: right else right) + 0.3 * X
        // a to-do list's boxes are all one size: as big as the list's writing
        val todoScales = HashMap<Int, Double>()
        run {
            val inRun = ArrayList<Int>()
            fun close() {
                val sizes = inRun.flatMap { i -> (blocks[i] as FlowBlock.Paragraph).items.filterIsInstance<FlowItem.Word>().filter { it.look.todo == 0 } }
                    .map { w -> natural(w) }.sorted()
                val scale = if (sizes.isEmpty()) 1.0 else sizes[sizes.size / 2].coerceIn(0.6, 2.5)
                for (i in inRun) todoScales[i] = scale
                inRun.clear()
            }
            blocks.forEachIndexed { i, b ->
                val isTodo = b is FlowBlock.Paragraph && (b.items.firstOrNull() as? FlowItem.Word)?.look?.todo?.let { it != 0 } == true
                if (isTodo || (b is FlowBlock.Paragraph && b.hanging && inRun.isNotEmpty())) inRun.add(i) else close()
            }
            close()
        }
        /** How wide [item] comes out in a line of text, px; null if it has no ink. */
        fun widthOf(item: FlowItem, block: Int = -1): Double? = when (item) {
            is FlowItem.Word -> if (item.look.todo != 0) todoWidth(item.look, X * (todoScales[block] ?: 1.0)) else inkBox(item.group.strokes.mapNotNull { shown[it.id] })?.let { seat(item.group.key, it).width * scaleOf(item.group.strokes, frames[item.group.key]) * item.size }
            is FlowItem.Figure -> inkBox(item.strokes.mapNotNull { shown[it.id] })?.let { b ->
                b.width * figureScale(b, item.scale, right - left)
            }
        }
        // a list keeps one indent all the way down: its widest marker sets it, and
        // narrower markers ("9." beside "10.") line up on the right
        val markerWidth = HashMap<Int, Double>()
        val listHang = HashMap<Int, Double>()
        run {
            val inRun = ArrayList<Int>()
            fun close() {
                val widest = inRun.maxOfOrNull { markerWidth[it] ?: 0.0 } ?: 0.0
                for (i in inRun) listHang[i] = maxOf(widest, 2.2 * X)
                inRun.clear()
            }
            blocks.forEachIndexed { i, b ->
                if (b is FlowBlock.Paragraph && (b.listItem || (b.hanging && inRun.isNotEmpty()))) {
                    if (b.listItem) markerWidth[i] = b.items.take(b.markerItems).sumOf { m ->
                        if ((m as? FlowItem.Word)?.look?.todo == 3) 0.0 else (widthOf(m, i) ?: 0.0) + gap
                    }
                    inRun.add(i)
                } else close()
            }
            close()
        }

        /** In grid mode: [v] moved on to the next grid line (counted from the left margin). */
        fun snap(v: Double) = if (cell <= 0) v else left + kotlin.math.ceil((v - left) / cell - 1e-6) * cell
        /** How wide [w] comes out in grid mode: whole cells. */
        fun cells(w: Double) = if (cell <= 0) w else kotlin.math.ceil(w / cell - 1e-6) * cell
        // grid mode: a sum (lines of nothing but numbers, one after another, a drawn line
        // between them allowed) lines up on the right, so units sit under units
        val sumRight = HashMap<Int, Double>()
        val sumWidth = HashMap<Int, Double>()
        if (cell > 0) {
            val run = ArrayList<Int>()
            fun close() {
                if (run.size >= 2) {
                    val right = run.maxOf { left + (blocks[it] as FlowBlock.Paragraph).indent.coerceIn(0, 8) * Deco.TAB_STOP * X + sumWidth.getValue(it) }
                    for (i in run) sumRight[i] = snap(right)
                }
                run.clear()
            }
            blocks.forEachIndexed { i, b ->
                when {
                    b is FlowBlock.Paragraph && b.items.isNotEmpty() && b.items.all { it is FlowItem.Word && it.number } -> {
                        val ws = b.items.map { widthOf(it, i) ?: 0.0 }
                        val w = ws.sumOf { cells(it) } + (ws.size - 1) * cell
                        if (w <= right - left) { sumWidth[i] = w; run.add(i) } else close()
                    }
                    // the line under a sum, drawn flat
                    b is FlowBlock.Figure && run.isNotEmpty() && (inkBox(b.strokes)?.let { it.height < 0.8 * sourceXHeight } == true) -> Unit
                    else -> close()
                }
            }
            close()
        }

        // how wide each paragraph is on one line; a list's items all count as its widest, so that a drawing doesn't part them
        val needs = HashMap<Int, Double>()
        fun boostOf(b: FlowBlock.Paragraph): Pair<Double, Double> {
            if (b.heading == 0) return 1.0 to 1.0
            val size = b.items.filterIsInstance<FlowItem.Word>().map { natural(it) }.sorted().let { if (it.isEmpty()) 1.0 else it[it.size / 2] }
            return size to maxOf(1.0, Look.headingScale(b.heading) / maxOf(size, 1e-6))
        }
        fun ownNeed(i: Int, b: FlowBlock.Paragraph): Double {
            val inMargin = settings.strip > 0 && (b.listItem || b.hanging) && b.indent == 0 && !b.quote
            val boost = boostOf(b).second
            val items = if (b.listItem) b.items.drop(b.markerItems) else b.items
            val words = items.filterNot { it is FlowItem.Figure && it.wrap != Wrap.INLINE }.mapNotNull { widthOf(it, i) }
            val start = b.indent.coerceIn(0, 8) * Deco.TAB_STOP * X + (if (b.quote) 2.4 * X else 0.0) +
                (if (b.listItem || b.hanging) { if (inMargin) 0.0 else (listHang[i] ?: 2.2 * X) + gap } else if (b.heading == 0 && !b.quote) settings.indent * X else 0.0)
            return start + words.sumOf { cells(it * boost) } + maxOf(0, words.size - 1) * gap + cell + 0.1 * X
        }
        fun needOf(i: Int): Double = needs[i] ?: run {
            fun listed(k: Int) = (blocks.getOrNull(k) as? FlowBlock.Paragraph)?.let { it.listItem || it.hanging } == true
            var a = i; var z = i
            if (listed(i)) { while (listed(a - 1)) a--; while (listed(z + 1)) z++ }
            val most = (a..z).maxOf { ownNeed(it, blocks[it] as FlowBlock.Paragraph) }
            for (k in a..z) needs[k] = most
            most
        }

        for ((blockNo, block) in blocks.withIndex()) {
            when (block) {
                is FlowBlock.Figure -> placeBlock(block.strokes, block.wrap, block.scale, block.blankLines)
                is FlowBlock.Table -> placeTable(block)
                is FlowBlock.Paragraph -> {
                    // one line at a time: the room depends on which floats are beside it
                    class Item(val key: String, val strokes: List<InkStroke>, val box: Box, val baseY: Double, val k: Double, var x: Double = 0.0,
                               val look: Look = Look.PLAIN, val size: Double = 1.0)
                    val heading = block.heading
                    // a heading comes out at least [Look.headingScale] times the usual letter size;
                    // one you already wrote big (or made larger) stays as it is
                    val (natural, boost) = boostOf(block)
                    val hs = if (heading == 0) 1.0 else natural * boost
                    // how big the writing of a to-do is (its marker's drawn to match)
                    val todoScale = todoScales[blockNo] ?: 1.0
                    var baseline = cursor + 2.0 * X + (if (first) 0.0 else settings.paragraphGap * X) + block.blankLines * settings.lineSpacing * X +
                        (if (heading > 0) (boost - 1) * 1.4 * X else 0.0)
                    var row = ArrayList<Item>()
                    // a block quote sits in from both sides, beside a rule
                    val inset = if (block.quote) 1.6 * X else 0.0
                    fun roomIn(top: Double, bottom: Double) = room(top, bottom) { needOf(blockNo) }.let { (l, r) -> (l + inset) to (r - inset / 2) }
                    var bounds = roomIn(baseline - 2.2 * X, baseline + 1.2 * X)
                    // list items: no first-line indent; every line after the marker hangs past it,
                    // as far as the list's widest marker
                    val listIndent = listHang[blockNo]
                    val tabs = block.indent.coerceIn(0, 8) * Deco.TAB_STOP * X
                    var hang = (if (block.hanging) listIndent ?: (2.2 * X) else 0.0) + tabs
                    // the marker stands in the margin for marks, and the writing starts where every line does
                    val inMargin = settings.strip > 0 && (block.listItem || block.hanging) && tabs == 0.0 && !block.quote
                    if (inMargin) hang = 0.0
                    var x = if (inMargin && block.listItem) maxOf(settings.originX + 0.3 * X, settings.rule - 0.35 * X - ((markerWidth[blockNo] ?: gap) - gap)) else bounds.first + when {
                        block.listItem -> (listIndent ?: 0.0) - (markerWidth[blockNo] ?: listIndent ?: 0.0) + tabs
                        block.hanging -> hang
                        heading > 0 || block.quote -> tabs
                        else -> settings.indent * X + tabs
                    }.coerceAtLeast(0.0)
                    // part of a sum in grid mode: in from the left so it ends where the others do
                    sumRight[blockNo]?.let { r -> x = maxOf(x, r - sumWidth.getValue(blockNo)) }
                    val firstBaseline = baseline
                    // a heading's band: one, behind all its lines, added once they're placed
                    var bandKey: String? = null
                    var bandAt = 0
                    val linesBefore = lineBaselines.size
                    var firstLineBaseline = baseline
                    var inkTop = Double.MAX_VALUE
                    var inkBottom = -Double.MAX_VALUE
                    var placedItems = 0
                    var lastBaseline = baseline
                    var any = false

                    fun finishRow() {
                        if (row.isEmpty()) return
                        // drop the line just far enough that its tall letters clear the ink above
                        var need = baseline
                        for (it in row) {
                            val up = (it.baseY - it.box.minY) * it.k
                            val from = it.x; val to = it.x + it.box.width * it.k
                            for (b in above) if (b.maxX > from && b.minX < to) need = maxOf(need, b.maxY + clearance + up)
                        }
                        baseline = need
                        // page layout: a line that would cross the page's foot starts the next page
                        if (pages != null) {
                            val up = row.maxOf { (it.baseY - it.box.minY) * it.k }
                            val down = row.maxOf { (it.box.maxY - it.baseY) * it.k }
                            baseline += pages.shift(baseline - maxOf(up, 1.6 * X), baseline + maxOf(down, 0.4 * X))
                        }
                        val placedRow = ArrayList<Box>()
                        val decorAt = out.size
                        for (it in row) {
                            val b = if (it.look.todo != 0) placeTodo(it.look, it.strokes, X * it.size, it.x, baseline, it.key, line)
                                else placeStrokes(it.strokes, it.k, it.box.minX, it.baseY, it.x, baseline, it.key, line, it.box, it.look)
                            b?.let { placedRow.add(it) }
                        }
                        // lines under, through and behind words; a heading's band
                        val y = baseline - scroll
                        if (heading > 0) {
                            if (bandKey == null) { bandKey = row[0].key; bandAt = decorAt }
                            for (b in placedRow) { inkTop = minOf(inkTop, b.minY); inkBottom = maxOf(inkBottom, b.maxY) }
                        }
                        for ((n, it) in row.withIndex()) {
                            val lk = it.look
                            if (lk == Look.PLAIN) continue
                            val nextLook = row.getOrNull(n + 1)?.look
                            val x0 = it.x
                            val x1 = it.x + it.box.width * it.k
                            // the line runs on under the gap to the next word when that one has it too
                            fun goesOn(has: (Look) -> Boolean) = nextLook != null && has(nextLook) && has(lk)
                            fun end(has: (Look) -> Boolean) = if (goesOn(has)) row[n + 1].x else x1
                            val sz = it.size
                            val pen = 0.11 * X * sz * (if (lk.bold) 1.3 else 1.0)
                            if (lk.highlight != null) {
                                // joined to the next word's without overlapping it (overlaps would show darker)
                                val on = goesOn { l -> l.highlight == lk.highlight }
                                val start = x0 - 0.15 * X
                                out.add(decor(Deco.HIGHLIGHT, it.key, 0, start, if (on) row[n + 1].x - 0.15 * X else x1 + 0.15 * X, y - 0.5 * X * sz, 1.9 * X * sz, lk.highlight))
                            }
                            if (lk.underline) out.add(decor(Deco.UNDERLINE, it.key, 1, x0, end { l -> l.underline }, y + 0.32 * X * sz, pen, lk.ink))
                            if (lk.strike) out.add(decor(Deco.STRIKE, it.key, 2, x0, end { l -> l.strike }, y - 0.5 * X * sz, pen, lk.ink))
                            if (lk.link) out.add(decor(Deco.LINK, it.key, 3, x0, end { l -> l.link }, y + (if (lk.underline) 0.55 else 0.32) * X * sz, pen * 0.8, null))
                        }
                        // the highlights and bands behind the ink
                        if (out.size > decorAt) {
                            val added = out.subList(decorAt, out.size)
                            val (behind, front) = added.partition { it.tags[Tags.DECO] == Deco.HIGHLIGHT || it.tags[Tags.DECO] == Deco.BAND }
                            val sorted = behind + front
                            added.clear(); out.addAll(sorted)
                        }
                        if (lineBaselines.size == linesBefore) firstLineBaseline = baseline
                        lineBaselines.add(y)
                        above = placedRow + floats.map { f -> Box(f.minX, f.minY, f.maxX, f.maxY) }
                        lastBaseline = baseline
                        line++
                        any = true
                        row = ArrayList()
                        baseline += settings.lineSpacing * X * (if (heading > 0) maxOf(1.0, boost * 0.85) else 1.0)
                        bounds = roomIn(baseline - 2.2 * X, baseline + 1.2 * X)
                        x = bounds.first + hang
                    }

                    /** Moves the next line below whichever float is in the way. */
                    fun skipPastFloat(): Boolean {
                        val blocking = (floats + fixed).filter { it.maxY > baseline - 2.2 * X && it.minY < baseline + 1.2 * X }
                        if (blocking.isEmpty()) return false
                        baseline = blocking.minOf { it.maxY } + 2.4 * X
                        bounds = roomIn(baseline - 2.2 * X, baseline + 1.2 * X)
                        x = bounds.first + hang
                        return true
                    }

                    for (item in block.items) {
                        val it: Item = when (item) {
                            is FlowItem.Word -> {
                                val strokes = item.group.strokes.mapNotNull { shown[it.id] }
                                if (item.look.todo != 0) {
                                    // a to-do's "- [ ]": drawn neat, as wide as it always is, as big as the item's writing
                                    val k = s * item.size
                                    val sz = X * todoScale
                                    Item(item.group.key, strokes, Box(0.0, -1.6 * sz / k, todoWidth(item.look, sz) / k, 0.35 * sz / k), 0.0, k, look = item.look, size = todoScale)
                                } else {
                                val box = seat(item.group.key, inkBox(strokes) ?: continue)
                                val frame = frames[item.group.key] ?: WordFrame(box.maxY - 0.3 * sourceXHeight, sourceXHeight)
                                Item(item.group.key, strokes, box, frame.baseline, scaleOf(strokes, frame) * item.size * boost, look = item.look, size = item.size * boost)
                                }
                            }
                            is FlowItem.Figure -> {
                                val strokes = item.strokes.mapNotNull { shown[it.id] }
                                val box = inkBox(strokes) ?: continue
                                if (item.wrap == Wrap.INLINE) {
                                    // sits on the baseline like a word, no taller than a few lines
                                    val k = figureScale(box, item.scale, right - left)
                                    Item(figureKey(item.strokes), strokes, box, box.maxY, k)
                                } else {
                                    // floats start level with the next line and push the lines beside them in
                                    finishRow()
                                    val k = figureScale(box, item.scale, 0.6 * (right - left))
                                    val w = box.width * k
                                    val top = baseline - 2.0 * X
                                    val fx = if (item.wrap == Wrap.LEFT) left else right - w
                                    placeStrokes(strokes, k, box.minX, box.minY, fx, top, figureKey(item.strokes), -1, box)
                                    floats.add(Floater(fx, fx + w, top, top + box.height * k, item.wrap == Wrap.LEFT))
                                    bounds = roomIn(baseline - 2.2 * X, baseline + 1.2 * X)
                                    x = bounds.first
                                    any = true
                                    continue
                                }
                            }
                        }
                        val width = it.box.width * it.k
                        if (row.isNotEmpty() && snap(x) + width > bounds.second) finishRow()
                        // too narrow beside a float even for one word: go below the float
                        while (row.isEmpty() && snap(x) + width > bounds.second && skipPastFloat()) Unit
                        it.x = if (it.look.todo == 3 || inMargin && block.listItem && placedItems < block.markerItems) x else snap(x)
                        row.add(it)
                        // a further piece of a to-do's marker is drawn with the first: no gap of its own
                        // after a typeface's word, its own space
                        val space = if (cell > 0) null else it.strokes.firstOrNull()?.tags?.get(TypedText.GAP)?.toDoubleOrNull()
                        x = it.x + (if (it.look.todo == 3) width else cells(width)) + if (it.look.todo == 3) 0.0 else space?.let { g -> g * X * it.size } ?: gap
                        placedItems++
                        // after a list marker, the text (and every later line) starts at least 2 letters in
                        if (block.listItem && placedItems == block.markerItems) {
                            if (!inMargin) hang = maxOf(x - bounds.first, listIndent ?: 2.2 * X)
                            x = bounds.first + hang
                        }
                    }
                    finishRow()
                    if (!any) continue
                    bandKey?.let { k ->
                        // around the ink, within reason (a long tail or a tall flourish doesn't stretch it far)
                        var top = (inkTop - 0.3 * X).coerceIn(firstLineBaseline - 3.2 * X * hs, firstLineBaseline - 2.0 * X * hs) - scroll
                        val bottom = (inkBottom + 0.3 * X).coerceIn(lastBaseline + 0.6 * X * hs, lastBaseline + 1.4 * X * hs) - scroll
                        // headings one after another: bands meet, never overlap (that shows darker)
                        top = maxOf(top, lastBandBottom)
                        lastBandBottom = bottom
                        out.add(bandAt, decor(Deco.BAND, k, 0, left - 0.5 * X, bandRight, (top + bottom) / 2, bottom - top, null, heading.toString()))
                    }
                    // a block quote's rule, down the left of its lines
                    if (block.quote) {
                        val rx = bounds.first - inset + 0.55 * X
                        out.add(decor(Deco.QUOTE, "q$blockNo", 0, rx, rx, firstBaseline - 1.5 * X - scroll, 0.14 * X, null, to = lastBaseline + 0.5 * X - scroll))
                    }
                    cursor = lastBaseline + (settings.lineSpacing - 2.0) * X
                    first = false
                }
            }
        }
        if (!continueCache) cache?.let { it.last = it.next; it.next = HashMap() }
        val bottom = maxOf(cursor, (floats + fixed).maxOfOrNull { it.maxY } ?: cursor)
        val next = cursor + 2.0 * X + (if (first) 0.0 else settings.paragraphGap * X)
        return FlowResult(out, placed, bottom + settings.margin * X, boxRects, next - scroll, left + settings.indent * X, settings.lineSpacing * X, lineBaselines, tableGrids)
    }

    /**
     * A placed stroke drawn as [look] says: heavier for bold, leaning for italic (about
     * the line at [baseY], on screen), and in its own colour.
     */
    fun styled(st: InkStroke, look: Look, baseY: Double): InkStroke {
        val pts = if (!look.italic) st.points else st.points.map { p ->
            p.copy(x = (p.x + (baseY - p.y) * Look.ITALIC_LEAN).toFloat())
        }
        var tags = if (look.ink != null) st.tags + (Tags.INK to look.ink.toString()) else st.tags
        if (look.bold) tags = tags + (Deco.BOLD to "1")
        if (look.muted) tags = tags + (Deco.MUTED to "1")
        return InkStroke(pts, st.color, if (look.bold) (st.width * Look.BOLD_WIDTH).toFloat() else st.width, st.id, tags)
    }

    /**
     * A line the layout draws: under, through or behind a word, beside a quote, behind a
     * heading. From ([x0], [y]) to ([x1], [to] or [y]), [width] px thick. Its id is
     * negative and made from [key], [kind] and [n], so it's the same each layout and never
     * one of your strokes.
     */
    fun decor(kind: String, key: String, n: Int, x0: Double, x1: Double, y: Double, width: Double, color: Int?, level: String? = null, to: Double = y): InkStroke {
        val k = Deco.ALL.indexOf(kind).coerceAtLeast(0)
        val id = -(((key.hashCode().toLong() and 0xffffffffL) shl 8) + k * 16L + n) - 1
        val tags = HashMap<String, String>()
        tags[Tags.KIND] = Tags.DECOR
        tags[Tags.DECO] = kind
        if (color != null) tags[Tags.INK] = color.toString()
        if (level != null) tags[Deco.LEVEL] = level
        val pts = listOf(InkPoint(x0.toFloat(), y.toFloat(), 0.5f, 0f, 0f, 0L), InkPoint(x1.toFloat(), to.toFloat(), 0.5f, 0f, 0f, 1L))
        return InkStroke(pts, color ?: 0xff000000.toInt(), width.toFloat(), id, tags)
    }

    /** How wide a to-do's marker is drawn: with its dash or without, for letters [sz] tall. */
    fun todoWidth(look: Look, sz: Double) = when (look.todo) { 0, 3 -> 0.0; else -> (if (look.todoDash) 2.35 else 1.4) * sz }

    /** A drawn line through [pts] (on screen), like [decor]. */
    fun decorPath(kind: String, key: String, n: Int, pts: List<Vec>, width: Double, extra: Map<String, String>): InkStroke {
        val d = decor(kind, key, n, pts.first().x, pts.last().x, pts.first().y, width, null, to = pts.last().y)
        return InkStroke(pts.mapIndexed { i, v -> InkPoint(v.x.toFloat(), v.y.toFloat(), 0.5f, 0f, 0f, i.toLong()) }, d.color, d.width, d.id, d.tags + extra)
    }

    private fun InkStroke.withTags(extra: Map<String, String>) = if (extra.isEmpty()) this else InkStroke(points, color, width, id, tags + extra)

    /** Nearer than this, px, is the same place: it comes from counting, not from anything moving. */
    private const val SAME = 0.01

    /** [move], or the stroke the last layout made from this very stroke with the same move. */
    private fun cachedMove(cache: FlowCache, st: InkStroke, k: Double, fromX: Double, fromY: Double, toX: Double, toY: Double): InkStroke {
        val m = cache.last[st.id]
        // where its ink ends up is what counts: a drawing that grew lies by another corner, but its lines are where they were
        if (m != null && m.src === st && m.k == k && kotlin.math.abs(toX - fromX * k - (m.toX - m.fromX * k)) < SAME && kotlin.math.abs(toY - fromY * k - (m.toY - m.fromY * k)) < SAME) {
            cache.reused++
            cache.next[st.id] = m   // as it was first moved, so that many small differences don't add up
            return m.out
        }
        cache.made++
        return move(st, k, fromX, fromY, toX, toY).also { cache.next[st.id] = FlowCache.Moved(st, k, fromX, fromY, toX, toY, it) }
    }

    /** Scales [st] by [k] about (fromX, fromY) and puts that point at (toX, toY). */
    private fun move(st: InkStroke, k: Double, fromX: Double, fromY: Double, toX: Double, toY: Double): InkStroke {
        // long strokes (typeface letters, long scribbles) are moved lazily: see MovedPoints
        val pts = if (st.points.size >= 12) MovedPoints(st.points, k, fromX, fromY, toX, toY) else st.points.map { p ->
            p.copy(x = (toX + (p.x - fromX) * k).toFloat(), y = (toY + (p.y - fromY) * k).toFloat())
        }
        return InkStroke(pts, st.color, (st.width * k).toFloat(), st.id, st.tags)
    }

    private fun cluster(strokes: List<InkStroke>, xh: Double): List<List<InkStroke>> {
        val boxes = strokes.map { s -> Box.of(s.points.vecs())?.expand(xh) }
        val parent = IntArray(strokes.size) { it }
        fun find(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; return r }
        for (i in strokes.indices) for (j in i + 1 until strokes.size) {
            val a = boxes[i] ?: continue
            val b = boxes[j] ?: continue
            if (a.minX <= b.maxX && b.minX <= a.maxX && a.minY <= b.maxY && b.minY <= a.maxY) parent[find(i)] = find(j)
        }
        return strokes.indices.groupBy { find(it) }.values.map { ids -> ids.map { strokes[it] } }
    }
}
