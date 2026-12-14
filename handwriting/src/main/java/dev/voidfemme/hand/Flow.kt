package dev.voidfemme.hand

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
)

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
sealed class FlowItem {
    /** A word; [size] scales it (1 = the document's letter size). */
    class Word(val group: WordGroup, val size: Double = 1.0) : FlowItem()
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
    class Paragraph(val items: List<FlowItem>, val markerItems: Int = 0, val hanging: Boolean = false) : FlowBlock() {
        val listItem get() = markerItems > 0
        val words: List<WordGroup> get() = items.filterIsInstance<FlowItem.Word>().map { it.group }
    }
    /** A drawing on its own line ([Wrap.BLOCK] or [Wrap.CENTER]). */
    class Figure(val strokes: List<InkStroke>, val wrap: Wrap = Wrap.BLOCK, val scale: Double = 1.0) : FlowBlock()
}

/**
 * Words or drawings placed freely at ([x], [y]) x-heights from the top-left margin,
 * laid out within [width] x-heights. With [wrapText], lines beside it make room.
 */
class FlowBox(val items: List<FlowItem>, val x: Double, val y: Double, val width: Double, val wrapText: Boolean, val id: Long = 0)

/** Where something landed in the document. Words keep their key; a drawing is "f:<id>,<id>,...". */
class Placed(val key: String, val line: Int, val box: Box)

class FlowResult(
    val strokes: List<InkStroke>,
    val placed: List<Placed>,
    /** Total document height, px (for scrolling). */
    val height: Double,
    /** Where each free block landed (by its id), on screen. */
    val boxes: Map<Long, Box> = emptyMap(),
)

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
            val box = Box.of(strokes.flatMap { it.points.vecs() }) ?: return@mapNotNull null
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

    /** A drawing floated to one side, taking up room that lines beside it go around. */
    private class Floater(val minX: Double, val maxX: Double, val minY: Double, val maxY: Double, val left: Boolean)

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
    ): FlowResult {
        val X = settings.xHeight
        val s = X / sourceXHeight
        val left = settings.margin * X
        val right = maxOf(settings.width - settings.margin * X, left + 4 * X)
        val gap = (settings.wordGap ?: wordGapXh) * X
        val out = ArrayList<InkStroke>()
        val placed = ArrayList<Placed>()
        val clearance = 0.25 * X
        val floatGap = 0.8 * X

        // top of the free space below everything placed so far (document coordinates)
        var cursor = settings.margin * X
        // ink already placed that new lines must clear: the last line, and any floats
        var above: List<Box> = emptyList()
        val floats = ArrayList<Floater>()
        /** Free blocks that wrap text: always in the way, wherever the flow has got to. */
        val fixed = ArrayList<Floater>()
        var line = 0
        var first = true

        /** The room a line has between [top] and [bottom], once floats beside it take theirs. */
        fun room(top: Double, bottom: Double): Pair<Double, Double> {
            var l = left
            var r = right
            for (f in floats + fixed) if (f.maxY > top && f.minY < bottom) { if (f.left) l = maxOf(l, f.maxX + floatGap) else r = minOf(r, f.minX - floatGap) }
            return l to r
        }

        fun placeStrokes(strokes: List<InkStroke>, k: Double, fromX: Double, fromY: Double, toX: Double, toY: Double, key: String, lineNo: Int): Box? {
            val moved = strokes.map { st -> move(st, k, fromX, fromY, toX, toY - scroll) }
            out.addAll(moved)
            val b = Box.of(moved.flatMap { it.points.vecs() }) ?: return null
            placed.add(Placed(key, lineNo, b))
            return b.copy(minY = b.minY + scroll, maxY = b.maxY + scroll)
        }

        /** How big a drawing comes out: page scale times its own size setting, never wider than [maxWidth]. */
        fun figureScale(box: Box, scale: Double, maxWidth: Double) =
            (s * scale).let { k -> if (box.width * k > maxWidth) maxWidth / maxOf(box.width, 1e-6) else k }

        /** Puts a drawing on its own line, below everything so far and clear of any floats. */
        fun placeBlock(strokes0: List<InkStroke>, wrap: Wrap, scale: Double) {
            val strokes = strokes0.mapNotNull { shown[it.id] }
            val box = Box.of(strokes.flatMap { it.points.vecs() }) ?: return
            val k = figureScale(box, scale, right - left)
            var top = cursor + (if (first) 0.0 else settings.paragraphGap * X)
            top = maxOf(top, floats.maxOfOrNull { it.maxY + 0.4 * X } ?: top)
            val w = box.width * k
            val x = if (wrap == Wrap.CENTER) left + (right - left - w) / 2 else left
            for (b in above) if (b.maxX > x && b.minX < x + w) top = maxOf(top, b.maxY + clearance)
            repeat(fixed.size) { for (f in fixed) if (f.maxX > x && f.minX < x + w && f.maxY > top && f.minY < top + box.height * k) top = f.maxY + 0.4 * X }
            val b = placeStrokes(strokes, k, box.minX, box.minY, x, top, figureKey(strokes0), -1)
            above = listOfNotNull(b)
            floats.clear()
            cursor = top + box.height * k + 0.6 * X
            first = false
        }

        // free blocks first: they stay where you put them, and the flow goes around them
        val boxRects = HashMap<Long, Box>()
        for ((bi, fb) in boxes.withIndex()) {
            val bx = left + fb.x * X
            val bw = maxOf(fb.width * X, 2 * X)
            var bl = settings.margin * X + fb.y * X + 2.0 * X
            var cx = bx
            val rects = ArrayList<Box>()
            var rowItems = 0
            for (item in fb.items) {
                val (strokes, box, baseY, k, key) = when (item) {
                    is FlowItem.Word -> {
                        val st = item.group.strokes.mapNotNull { shown[it.id] }
                        val b = Box.of(st.flatMap { it.points.vecs() }) ?: continue
                        val fr = frames[item.group.key] ?: WordFrame(b.maxY - 0.3 * sourceXHeight, sourceXHeight)
                        Item5(st, b, fr.baseline, s * item.size, item.group.key)
                    }
                    is FlowItem.Figure -> {
                        val st = item.strokes.mapNotNull { shown[it.id] }
                        val b = Box.of(st.flatMap { it.points.vecs() }) ?: continue
                        Item5(st, b, b.maxY, minOf(s * item.scale, 2.6 * X * item.scale / maxOf(b.height, 1e-6)), figureKey(item.strokes))
                    }
                }
                val w = box.width * k
                if (rowItems > 0 && cx + w > bx + bw) { bl += settings.lineSpacing * X; cx = bx; rowItems = 0 }
                placeStrokes(strokes, k, box.minX, baseY, cx, bl, key, -100 - bi)?.let { rects.add(it) }
                cx += w + gap
                rowItems++
            }
            val r = rects.reduceOrNull { a, b -> a.union(b) } ?: continue
            boxRects[fb.id] = r.copy(minY = r.minY - scroll, maxY = r.maxY - scroll)
            if (fb.wrapText) fixed.add(Floater(r.minX - 0.3 * X, r.maxX + 0.3 * X, r.minY - 0.3 * X, r.maxY + 0.3 * X, r.centerX < (left + right) / 2))
        }

        for (block in blocks) {
            when (block) {
                is FlowBlock.Figure -> placeBlock(block.strokes, block.wrap, block.scale)
                is FlowBlock.Paragraph -> {
                    // one line at a time: the room depends on which floats are beside it
                    class Item(val key: String, val strokes: List<InkStroke>, val box: Box, val baseY: Double, val k: Double, var x: Double = 0.0)
                    var baseline = cursor + 2.0 * X + (if (first) 0.0 else settings.paragraphGap * X)
                    var row = ArrayList<Item>()
                    var bounds = room(baseline - 2.2 * X, baseline + 1.2 * X)
                    // list items: no first-line indent; every line after the marker hangs past it
                    var hang = if (block.hanging) 2.2 * X else 0.0
                    var x = bounds.first + if (block.listItem) 0.0 else if (block.hanging) hang else settings.indent * X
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
                        val placedRow = ArrayList<Box>()
                        for (it in row) placeStrokes(it.strokes, it.k, it.box.minX, it.baseY, it.x, baseline, it.key, line)?.let { b -> placedRow.add(b) }
                        above = placedRow + floats.map { f -> Box(f.minX, f.minY, f.maxX, f.maxY) }
                        lastBaseline = baseline
                        line++
                        any = true
                        row = ArrayList()
                        baseline += settings.lineSpacing * X
                        bounds = room(baseline - 2.2 * X, baseline + 1.2 * X)
                        x = bounds.first + hang
                    }

                    /** Moves the next line below whichever float is in the way. */
                    fun skipPastFloat(): Boolean {
                        val blocking = (floats + fixed).filter { it.maxY > baseline - 2.2 * X && it.minY < baseline + 1.2 * X }
                        if (blocking.isEmpty()) return false
                        baseline = blocking.minOf { it.maxY } + 2.4 * X
                        bounds = room(baseline - 2.2 * X, baseline + 1.2 * X)
                        x = bounds.first + hang
                        return true
                    }

                    for (item in block.items) {
                        val it: Item = when (item) {
                            is FlowItem.Word -> {
                                val strokes = item.group.strokes.mapNotNull { shown[it.id] }
                                val box = Box.of(strokes.flatMap { it.points.vecs() }) ?: continue
                                val frame = frames[item.group.key] ?: WordFrame(box.maxY - 0.3 * sourceXHeight, sourceXHeight)
                                Item(item.group.key, strokes, box, frame.baseline, s * item.size)
                            }
                            is FlowItem.Figure -> {
                                val strokes = item.strokes.mapNotNull { shown[it.id] }
                                val box = Box.of(strokes.flatMap { it.points.vecs() }) ?: continue
                                if (item.wrap == Wrap.INLINE) {
                                    // sits on the baseline like a word, no taller than a few lines
                                    val k = minOf(figureScale(box, item.scale, right - left), 2.6 * X * item.scale / maxOf(box.height, 1e-6))
                                    Item(figureKey(item.strokes), strokes, box, box.maxY, k)
                                } else {
                                    // floats start level with the next line and push the lines beside them in
                                    finishRow()
                                    val k = figureScale(box, item.scale, 0.6 * (right - left))
                                    val w = box.width * k
                                    val top = baseline - 2.0 * X
                                    val fx = if (item.wrap == Wrap.LEFT) left else right - w
                                    placeStrokes(strokes, k, box.minX, box.minY, fx, top, figureKey(item.strokes), -1)
                                    floats.add(Floater(fx, fx + w, top, top + box.height * k, item.wrap == Wrap.LEFT))
                                    bounds = room(baseline - 2.2 * X, baseline + 1.2 * X)
                                    x = bounds.first
                                    any = true
                                    continue
                                }
                            }
                        }
                        val width = it.box.width * it.k
                        if (row.isNotEmpty() && x + width > bounds.second) finishRow()
                        // too narrow beside a float even for one word: go below the float
                        while (row.isEmpty() && x + width > bounds.second && skipPastFloat()) Unit
                        it.x = x
                        row.add(it)
                        x += width + gap
                        placedItems++
                        // after a list marker, the text (and every later line) starts at least 2 letters in
                        if (block.listItem && placedItems == block.markerItems) {
                            hang = maxOf(x - bounds.first, 2.2 * X)
                            x = bounds.first + hang
                        }
                    }
                    finishRow()
                    if (!any) continue
                    cursor = lastBaseline + (settings.lineSpacing - 2.0) * X
                    first = false
                }
            }
        }
        val bottom = maxOf(cursor, (floats + fixed).maxOfOrNull { it.maxY } ?: cursor)
        return FlowResult(out, placed, bottom + settings.margin * X, boxRects)
    }

    /** Scales [st] by [k] about (fromX, fromY) and puts that point at (toX, toY). */
    private fun move(st: InkStroke, k: Double, fromX: Double, fromY: Double, toX: Double, toY: Double): InkStroke {
        val pts = st.points.map { p ->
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
