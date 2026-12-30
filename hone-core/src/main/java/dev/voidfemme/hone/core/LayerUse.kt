package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/*
 * Layers at work (part 3 of 3): what the screen, the pen, export and search need from the
 * layer model in Layers.kt, as plain functions of a [Doc].
 *
 *  - Hidden layers: lay out and export [Doc.withoutHidden] (it's the same document when
 *    nothing is hidden, so nothing is worked out again).
 *  - Locked (and hidden) layers: the pen and fingers pass through what's on them
 *    ([untouchableKeys], by the keys the layout gives what it places), and an edit that
 *    would change them anyway is refused ([changesLocked]).
 *  - Draw order: the layout's strokes put in the order of [stack] ([inDrawOrder]).
 *  - Writing: [textWritable] says whether new writing can go into the flowing text.
 */

/** Whether new writing can go into the flowing text (or a box of text in Text): Text is shown and not locked. */
fun Doc.textWritable(): Boolean = layer(Layers.TEXT)?.let { it.visible && !it.locked } ?: true

/** The layer each paragraph is in: Text, or on paper its box of text's layer. Same order as [Doc.paragraphs]. */
fun Doc.paragraphLayers(): List<Int> {
    if (meta.page == null || frames.isEmpty()) return List(paragraphs.size) { Layers.TEXT }
    val byId = frames.associateBy { it.id }
    val ids = frameIds()
    return paragraphs.indices.map { i -> byId[ids[i]]?.let { layerOfFrame(it) } ?: Layers.TEXT }
}

/** The keys the layout places [item] under (a table: its own and what's written in it). */
fun layoutKeys(item: DocItem): List<String> = when (item) {
    is DocWord -> listOf(item.group.key)
    is DocFigure -> listOf(Flow.figureKey(item.strokes))
    is DocTable -> listOf(FlowResult.tableKey(item.id)) + item.contents.flatMap { layoutKeys(it) }
    is DocBox -> item.items.flatMap { layoutKeys(it) }
}

/** The ids of layers that can't be touched: locked, or hidden. */
private fun Doc.untouchableLayers(): Set<Int> = layers.filter { it.locked || !it.visible }.mapTo(HashSet()) { it.id }

/**
 * Layout keys ([Placed.key]) of everything on a locked or hidden layer: words, drawings and
 * tables (and what's in their cells). Hit testing skips these.
 * Empty when no layer is locked or hidden.
 */
fun Doc.untouchableKeys(): Set<String> {
    val off = untouchableLayers()
    if (off.isEmpty()) return emptySet()
    val out = HashSet<String>()
    paragraphLayers().forEachIndexed { i, l -> if (l in off) paragraphs[i].items.forEach { out.addAll(layoutKeys(it)) } }
    for (b in boxes) if (layerOfBox(b) in off) b.items.forEach { out.addAll(layoutKeys(it)) }
    return out
}

/**
 * [r] with what's on locked or hidden layers ([keys], from [untouchableKeys]) left out of
 * its placed items and tables: where the pen looks for a word to add a mark to, a line to
 * put the caret on or a table's cell to write in.
 */
fun FlowResult.touchable(keys: Set<String>): FlowResult {
    if (keys.isEmpty()) return this
    return FlowResult(strokes, placed.filter { it.key !in keys }, height, boxes, nextBaseline, nextLeft, lineHeight, baselines,
        tables.filterKeys { FlowResult.tableKey(it) !in keys })
}

/**
 * Whether going from this document to [after] changes something on a locked layer: its
 * free blocks (moved, resized, recoloured, deleted, added to), its boxes of text, or its
 * writing (on paper, a locked box's; in a flowing document, all of it when Text is locked).
 * Changes to the layers themselves (locking, unlocking, removing, merging, reordering) are
 * never refused: when the list of layers changes, this says false.
 */
fun Doc.changesLocked(after: Doc): Boolean {
    if (after === this || meta.layers != after.meta.layers) return false
    val locked = layers.filter { it.locked }.mapTo(HashSet()) { it.id }
    if (locked.isEmpty()) return false
    if (boxes.filter { layerOfBox(it) in locked } != after.boxes.filter { after.layerOfBox(it) in locked }) return true
    // a locked layer's controls stay put (using one changes its value, which lives elsewhere)
    if (controls.filter { layerOfControl(it) in locked } != after.controls.filter { after.layerOfControl(it) in locked }) return true
    if (meta.page != null || after.meta.page != null) {
        if (frames.filter { layerOfFrame(it) in locked } != after.frames.filter { after.layerOfFrame(it) in locked }) return true
    }
    fun lockedWriting(d: Doc): List<List<DocItem>> {
        val ls = d.paragraphLayers()
        return d.paragraphs.filterIndexed { i, _ -> ls[i] in locked }.map { it.items }
    }
    return lockedWriting(this) != lockedWriting(after)
}

/** Each stroke id of what's in the document, and its place in [stack] (0 at the back). */
private fun Doc.strokeRanks(): Map<Long, Int> {
    val st = stack()
    val rankOfBox = HashMap<Long, Int>(); val rankOfFrame = HashMap<Long, Int>()
    var flowRank = 0
    st.forEachIndexed { i, e -> when (e) { is Layered.Flow -> flowRank = i; is Layered.Box -> rankOfBox[e.id] = i; is Layered.Frame -> rankOfFrame[e.id] = i } }
    val out = HashMap<Long, Int>()
    fun mark(item: DocItem, rank: Int) {
        when (item) {
            is DocWord -> item.group.strokes.forEach { out[it.id] = rank }
            is DocFigure -> item.strokes.forEach { out[it.id] = rank }
            is DocTable -> { item.lines.forEach { out[it.id] = rank }; item.contents.forEach { mark(it, rank) } }
            is DocBox -> item.items.forEach { mark(it, rank) }
        }
    }
    val onPaper = meta.page != null
    val fids = if (onPaper) frameIds() else emptyList()
    paragraphs.forEachIndexed { i, p ->
        val r = if (onPaper) rankOfFrame[fids[i]] ?: flowRank else flowRank
        p.items.forEach { mark(it, r) }
    }
    for (b in boxes) b.items.forEach { mark(it, rankOfBox[b.id] ?: flowRank) }
    return out
}

/**
 * [strokes] (as a layout of this document placed them) in draw order: back to front, layer
 * by layer as [stack] says. Lines the layout drew (underlines, highlights, to-do boxes) go
 * with the ink beside them in the list. The same list when it's in that order already.
 */
fun Doc.inDrawOrder(strokes: List<InkStroke>): List<InkStroke> {
    val order = byLayer(strokes)
    if (order.none { Fills.isFill(it) }) return order
    // writing on what is filled goes over it, whatever layer that is on
    val top = Fills.written(order, allFigures().flatMapTo(HashSet()) { f -> f.strokes.map { it.id } })
    return if (top.isEmpty()) order else order.filter { it.id !in top } + order.filter { it.id in top }
}

private fun Doc.byLayer(strokes: List<InkStroke>): List<InkStroke> {
    if (strokes.size < 2 || boxes.isEmpty() && frames.size < 2) return strokes
    val ranks = strokeRanks()
    val r = IntArray(strokes.size) { ranks[strokes[it].id] ?: Int.MIN_VALUE }
    // lines the layout drew: the rank of the next ink in the list (else the last before it)
    var next = Int.MIN_VALUE
    for (i in r.indices.reversed()) if (r[i] == Int.MIN_VALUE) r[i] = next else next = r[i]
    var prev = 0
    for (i in r.indices) if (r[i] == Int.MIN_VALUE) r[i] = prev else prev = r[i]
    var sorted = true
    for (i in 1 until r.size) if (r[i] < r[i - 1]) { sorted = false; break }
    if (sorted) return strokes
    return strokes.indices.sortedWith(compareBy({ r[it] }, { it })).map { strokes[it] }
}
