package dev.voidfemme.hone.core

/*
 * Layers: named stacks of what's on a document, bottom to top.
 *
 * The model, in short:
 *  - A document has a list of layers ([Doc.layers], kept in [DocMeta.layers]), bottom first.
 *    Each has a fixed [DocLayer.id] (never reused, never changed by reordering), a name, and
 *    two switches: visible and locked.
 *  - Text ([Layers.TEXT], id 0) is always there and can't be removed. The flowing text
 *    (every paragraph that isn't in a box of text on paper) is in it, always, at the bottom
 *    of its stack. Drawings in the flow (between words) go with the text: they're in Text.
 *  - Free blocks ([DocBox]: placed drawings, placed words) and boxes of text on paper
 *    ([DocFrame]) each carry a [DocBox.layer] / [DocFrame.layer] and a [DocBox.z] /
 *    [DocFrame.z]: which layer, and how far forward in it. A drawing's layer is the layer of
 *    the block it's placed in (see [Doc.layerOf]); there's one place that says it, never two.
 *  - Draw order ([Doc.stack]): layer by layer, bottom to top; inside a layer, by z, then
 *    boxes of text under free blocks, then earlier in the document's list further back.
 *  - Text flows around a free block only when the block wraps ([DocBox.wrapText]), its layer
 *    is above Text and its layer is shown ([Doc.wrapsText]). Layers under Text are
 *    underlays: drawn behind the writing, never pushing it about.
 *  - Hidden: not drawn, not printed, not exported, not searched ([Doc.withoutHidden]).
 *    Locked: drawn, but the pen and fingers pass through: no selecting, dragging or erasing
 *    ([Doc.isEditable]). Neither changes the document's content.
 *  - Documents made before layers have no list: they read as Text + Drawings, every free
 *    block in Drawings and every box of text in Text, so they look exactly as before.
 *
 * Everything here returns a new [Doc]; nothing changes in place, so Undo keeps working.
 * Ids of a layer are Ints; ids of what's in one (blocks, boxes of text, words, drawings) are
 * the usual Longs.
 */

/** One layer: [id] is fixed for life; [name] is yours. */
data class DocLayer(
    val id: Int,
    val name: String,
    /** Hidden layers aren't drawn, printed, exported or searched. */
    val visible: Boolean = true,
    /** Locked layers are drawn but can't be selected, moved or erased. */
    val locked: Boolean = false,
)

object Layers {
    /** The layer the flowing text is in. Always there. */
    const val TEXT = 0
    /** Where free blocks go by default, and every free block of a document made before layers. */
    const val DRAWINGS = 1

    /** What a document without a list of its own has: Text, then Drawings above it. */
    fun defaults(): List<DocLayer> = listOf(DocLayer(TEXT, "Text"), DocLayer(DRAWINGS, "Drawings"))

    /**
     * [stored] as a usable list: the defaults when empty, each id once (the first wins), and
     * Text put back at the bottom if it went missing.
     */
    fun normalized(stored: List<DocLayer>): List<DocLayer> {
        if (stored.isEmpty()) return defaults()
        val out = stored.distinctBy { it.id }
        return if (out.any { it.id == TEXT }) out else listOf(DocLayer(TEXT, "Text")) + out
    }

    /**
     * The list as one string, for saving: a line per layer, bottom first, "id, shown, locked,
     * name" split by tabs (shown/locked as 1/0). Tabs and line breaks in names become spaces.
     */
    fun encode(layers: List<DocLayer>): String = layers.joinToString("\n") { l ->
        listOf(l.id.toString(), if (l.visible) "1" else "0", if (l.locked) "1" else "0", l.name.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')).joinToString("\t")
    }

    /** Read back from [encode]. Lines it can't read are skipped; empty or null: no list (the defaults). */
    fun decode(s: String?): List<DocLayer> {
        if (s.isNullOrBlank()) return emptyList()
        return s.lines().mapNotNull { line ->
            val p = line.split('\t', limit = 4)
            val id = p.getOrNull(0)?.trim()?.toIntOrNull() ?: return@mapNotNull null
            if (id < 0) return@mapNotNull null
            DocLayer(id, p.getOrNull(3) ?: "", p.getOrNull(1)?.trim() != "0", p.getOrNull(2)?.trim() == "1")
        }.distinctBy { it.id }
    }
}

/** Something with a place in the stack: the flowing text, a free block, or a box of text. */
sealed class Layered {
    abstract val layer: Int

    /** The flowing text (in page layout: writing in no box of text of its own). Always at the bottom of Text. */
    object Flow : Layered() { override val layer: Int get() = Layers.TEXT }

    data class Box(val box: DocBox, override val layer: Int) : Layered()

    data class Frame(val frame: DocFrame, override val layer: Int) : Layered()

    /** The free block's or box of text's id; 0 for the flow. */
    val id: Long get() = when (this) { is Flow -> 0L; is Box -> box.id; is Frame -> frame.id }
}

// ---- reading ----

/** The layers, bottom to top (the defaults for a document that has no list of its own). */
val Doc.layers: List<DocLayer> get() = Layers.normalized(meta.layers)

/** Layer [id], or null. */
fun Doc.layer(id: Int): DocLayer? = layers.firstOrNull { it.id == id }

/** Where layer [id] is in the list, from 0 at the bottom; -1 if there's no such layer. */
fun Doc.layerIndex(id: Int): Int = layers.indexOfFirst { it.id == id }

/** The layer a free block is really in: its own, or (if that's gone) Drawings, or the top layer. */
fun Doc.layerOfBox(b: DocBox): Int = resolve(b.layer, fallback = Layers.DRAWINGS)

/** The layer a box of text is really in: its own, or (if that's gone) Text. */
fun Doc.layerOfFrame(f: DocFrame): Int = resolve(f.layer, fallback = Layers.TEXT)

private fun Doc.resolve(layer: Int, fallback: Int): Int {
    val ls = layers
    return when {
        ls.any { it.id == layer } -> layer
        ls.any { it.id == fallback } -> fallback
        else -> ls.last().id
    }
}

/** Whether the document is on paper, where boxes of text have places (and layers) of their own. */
private val Doc.onPaper: Boolean get() = meta.page != null

/**
 * What [id] sits in: a free block (the id of the block or of something in it), a box of
 * text (its id, or a word, drawing or table in it, on paper), or the flow. Null if there's
 * no such thing in the document.
 */
fun Doc.holderOf(id: Long): Layered? {
    boxOf(id)?.let { return Layered.Box(it, layerOfBox(it)) }
    if (onPaper) {
        frames.firstOrNull { it.id == id }?.let { return Layered.Frame(it, layerOfFrame(it)) }
        frameOf(id)?.let { return Layered.Frame(it, layerOfFrame(it)) }
    }
    if (paragraphs.any { p -> p.items.any { it.id == id || (it is DocTable && it.cellOf(id) >= 0) } }) return Layered.Flow
    return null
}

/** The layer [id] (a word, drawing, table, free block or box of text) is in. Text for anything in the flow or not found. */
fun Doc.layerOf(id: Long): Int = holderOf(id)?.layer ?: Layers.TEXT

/** Everything with a place in the stack, bottom to top: what to draw first comes first. */
fun Doc.stack(): List<Layered> {
    val order = layers.withIndex().associate { (i, l) -> l.id to i }
    val all = ArrayList<Layered>()
    val hasFlow = if (!onPaper) paragraphs.isNotEmpty() else {
        val known = frames.mapTo(HashSet()) { it.id }
        frameIds().any { it !in known }
    }
    if (hasFlow) all.add(Layered.Flow)
    if (onPaper) frames.forEach { all.add(Layered.Frame(it, layerOfFrame(it))) }
    boxes.forEach { all.add(Layered.Box(it, layerOfBox(it))) }
    val frameIndex = frames.withIndex().associate { (i, f) -> f.id to i }
    val boxIndex = boxes.withIndex().associate { (i, b) -> b.id to i }
    return all.sortedWith(compareBy<Layered>(
        { order[it.layer] ?: 0 },
        { when (it) { is Layered.Flow -> Int.MIN_VALUE; is Layered.Box -> it.box.z; is Layered.Frame -> it.frame.z } },
        { when (it) { is Layered.Flow -> 0; is Layered.Frame -> 1; is Layered.Box -> 2 } },
        { when (it) { is Layered.Flow -> 0; is Layered.Frame -> frameIndex[it.id] ?: 0; is Layered.Box -> boxIndex[it.id] ?: 0 } },
    ))
}

/** Layer [layer]'s stack, back to front. */
fun Doc.stackIn(layer: Int): List<Layered> = stack().filter { it.layer == layer }

/**
 * Each box of text's place in the stack, higher nearer the front: page layout lays the front
 * ones out first, and the ones under them go round their writing.
 */
fun Doc.frameRanks(): Map<Long, Int> = stack().filterIsInstance<Layered.Frame>().withIndex().associate { (i, f) -> f.id to i }

/** The highest z in [layer] (free blocks and boxes of text), or -1 when it's empty. */
fun Doc.topZ(layer: Int): Int {
    val zs = boxes.filter { layerOfBox(it) == layer }.map { it.z } + frames.filter { layerOfFrame(it) == layer }.map { it.z }
    return zs.maxOrNull() ?: -1
}

/** Whether text flows around free block [b]: it wraps, its layer is above Text, and its layer is shown. */
fun Doc.wrapsText(b: DocBox): Boolean {
    if (!b.wrapText) return false
    val l = layerOfBox(b)
    return layerIndex(l) > layerIndex(Layers.TEXT) && layer(l)?.visible != false
}

/** Whether [id]'s layer is shown. */
fun Doc.isShown(id: Long): Boolean = layer(layerOf(id))?.visible != false

/** Whether [id]'s layer is locked. */
fun Doc.isLocked(id: Long): Boolean = layer(layerOf(id))?.locked == true

/** Whether the pen and fingers may touch [id]: select, move, erase, rewrite it. Shown and not locked. */
fun Doc.isEditable(id: Long): Boolean = layer(layerOf(id))?.let { it.visible && !it.locked } ?: true

/** Only those of [ids] that can be touched ([isEditable]): filter a selection with it. */
fun Doc.editableOnly(ids: Collection<Long>): Set<Long> = ids.filterTo(LinkedHashSet()) { isEditable(it) }

/**
 * Where a new free block goes: [preferred] if it's a layer that isn't Text, locked or
 * hidden; else the highest such layer; else null (only Text is left, or all the rest are
 * locked or hidden): then [withDrawingLayer] adds one.
 */
fun Doc.newItemLayer(preferred: Int? = null): Int? {
    val ok = layers.filter { it.id != Layers.TEXT && it.visible && !it.locked }
    preferred?.let { p -> ok.firstOrNull { it.id == p }?.let { return it.id } }
    return ok.lastOrNull()?.id
}

/** [newItemLayer], adding a "Drawings" layer on top first when there's nowhere to put a new block. */
fun Doc.withDrawingLayer(preferred: Int? = null): Pair<Doc, Int> {
    newItemLayer(preferred)?.let { return this to it }
    return addLayer("Drawings")
}

// ---- moving things between layers and within one ----

/** The free blocks and boxes of text that hold [ids] (each once; the flow can't move). */
private fun Doc.holders(ids: Collection<Long>): List<Layered> =
    ids.mapNotNull { holderOf(it) }.filter { it !is Layered.Flow }.distinctBy { (it is Layered.Box) to it.id }

/** [entries] given z 0, 1, 2… in that order (a layer's whole stack, back to front). */
private fun Doc.restack(entries: List<Layered>): Doc {
    val bz = HashMap<Long, Int>(); val fz = HashMap<Long, Int>()
    entries.forEachIndexed { i, e -> when (e) { is Layered.Box -> bz[e.id] = i; is Layered.Frame -> fz[e.id] = i; is Layered.Flow -> Unit } }
    return copy(
        boxes = boxes.map { b -> bz[b.id]?.let { b.copy(z = it) } ?: b },
        frames = frames.map { f -> fz[f.id]?.let { f.copy(z = it) } ?: f },
    )
}

/** Each layer holding some of [ids], its stack rearranged by [arrange] (given the stack and which are moving). */
private fun Doc.rearranged(ids: Collection<Long>, arrange: (List<Layered>, Set<Pair<Boolean, Long>>) -> List<Layered>): Doc {
    val moving = holders(ids)
    if (moving.isEmpty()) return this
    val keys = moving.mapTo(HashSet()) { (it is Layered.Box) to it.id }
    var d = this
    for (layer in moving.map { it.layer }.distinct()) {
        val st = d.stackIn(layer).filter { it !is Layered.Flow }
        d = d.restack(arrange(st, keys))
    }
    return d
}

private fun Layered.key() = (this is Layered.Box) to id

/** [ids]' blocks to the front of their layers (keeping their order among themselves). */
fun Doc.toFront(ids: Collection<Long>): Doc = rearranged(ids) { st, keys -> st.filter { it.key() !in keys } + st.filter { it.key() in keys } }

/** [ids]' blocks to the back of their layers (Text's flow stays under everything in Text). */
fun Doc.toBack(ids: Collection<Long>): Doc = rearranged(ids) { st, keys -> st.filter { it.key() in keys } + st.filter { it.key() !in keys } }

/** [ids]' blocks one step forward in their layers: each passes the one just in front of it. */
fun Doc.forward(ids: Collection<Long>): Doc = rearranged(ids) { st, keys ->
    val l = st.toMutableList()
    for (i in l.size - 2 downTo 0) if (l[i].key() in keys && l[i + 1].key() !in keys) { val t = l[i]; l[i] = l[i + 1]; l[i + 1] = t }
    l
}

/** [ids]' blocks one step back in their layers. */
fun Doc.backward(ids: Collection<Long>): Doc = rearranged(ids) { st, keys ->
    val l = st.toMutableList()
    for (i in 1 until l.size) if (l[i].key() in keys && l[i - 1].key() !in keys) { val t = l[i]; l[i] = l[i - 1]; l[i - 1] = t }
    l
}

/**
 * [ids]' blocks (free blocks and boxes of text) moved to [layer], on top of what's there,
 * keeping their order. Words and drawings still in the flow have no block: place them first
 * ([Doc.place]). Nothing happens if there's no layer [layer].
 */
fun Doc.toLayer(ids: Collection<Long>, layer: Int): Doc {
    if (layer(layer) == null) return this
    val st = stack()
    val moving = holders(ids).filter { it.layer != layer }.sortedBy { st.indexOf(it) }
    if (moving.isEmpty()) return this
    var z = topZ(layer)
    val bz = HashMap<Long, Int>(); val fz = HashMap<Long, Int>()
    for (e in moving) { z++; if (e is Layered.Box) bz[e.id] = z else fz[e.id] = z }
    return copy(
        boxes = boxes.map { b -> bz[b.id]?.let { b.copy(layer = layer, z = it) } ?: b },
        frames = frames.map { f -> fz[f.id]?.let { f.copy(layer = layer, z = it) } ?: f },
    )
}

// ---- the layers themselves ----

private fun Doc.withLayers(ls: List<DocLayer>): Doc = copy(meta = meta.copy(layers = ls))

/** A new layer called [name], just above layer [above] (on top when null or not found). Returns the document and its id. */
fun Doc.addLayer(name: String, above: Int? = null): Pair<Doc, Int> {
    val ls = layers.toMutableList()
    // above every id in use, and never Drawings' id again once that's gone (old blocks may name it)
    val id = (ls.maxOf { it.id } + 1).coerceAtLeast(Layers.DRAWINGS + 1)
    val at = above?.let { a -> ls.indexOfFirst { it.id == a } }?.takeIf { it >= 0 }?.plus(1) ?: ls.size
    ls.add(at, DocLayer(id, name))
    return withLayers(ls) to id
}

/** A name for a new layer that no layer has yet: "Layer 3", "Layer 4"… */
fun Doc.newLayerName(): String {
    val names = layers.mapTo(HashSet()) { it.name.lowercase() }
    var n = layers.size + 1
    while ("layer $n" in names) n++
    return "Layer $n"
}

private fun Doc.changeLayer(id: Int, change: (DocLayer) -> DocLayer): Doc {
    val ls = layers
    if (ls.none { it.id == id }) return this
    return withLayers(ls.map { if (it.id == id) change(it) else it })
}

fun Doc.renameLayer(id: Int, name: String): Doc = changeLayer(id) { it.copy(name = name.replace('\n', ' ').replace('\t', ' ').trim()) }

fun Doc.setLayerVisible(id: Int, visible: Boolean): Doc = changeLayer(id) { it.copy(visible = visible) }

fun Doc.setLayerLocked(id: Int, locked: Boolean): Doc = changeLayer(id) { it.copy(locked = locked) }

/** Layer [id] moved to place [index] in the list (0 is the bottom). Text can move too: layers below it are underlays. */
fun Doc.moveLayer(id: Int, index: Int): Doc {
    val ls = layers.toMutableList()
    val from = ls.indexOfFirst { it.id == id }
    if (from < 0) return this
    val l = ls.removeAt(from)
    ls.add(index.coerceIn(0, ls.size), l)
    return withLayers(ls)
}

/** Layer [id] one place up (+1) or down (-1). */
fun Doc.shiftLayer(id: Int, by: Int): Doc = layerIndex(id).let { i -> if (i < 0) this else moveLayer(id, i + by) }

/**
 * Layer [id] merged into the one below it (into the one above, if it's at the bottom): its
 * blocks go there, on top, in their order, and the layer goes. Text can't be merged away;
 * merging a layer into Text puts its blocks in Text, where text doesn't flow around them.
 */
fun Doc.mergeDown(id: Int): Doc {
    if (id == Layers.TEXT) return this
    val ls = layers
    val i = ls.indexOfFirst { it.id == id }
    if (i < 0 || ls.size < 2) return this
    val into = if (i > 0) ls[i - 1].id else ls[1].id
    val members = stackIn(id).map { it.id }
    val moved = toLayer(members, into)
    // its controls go along, on top of what's there
    var z = moved.topControlZ(into)
    val cs = moved.controls.map { c -> if (moved.layerOfControl(c) == id) c.copy(layer = into, z = ++z) else c }
    return moved.copy(controls = cs).withLayers(ls.filter { it.id != id })
}

/**
 * Layer [id] and everything in it gone: its free blocks, and on paper its boxes of text with
 * their writing. (A document that flows keeps all its writing: boxes of text there are only
 * remembered for going back to paper, so they move to Text instead.) Text can't be removed.
 */
fun Doc.removeLayer(id: Int): Doc {
    if (id == Layers.TEXT || layer(id) == null) return this
    val goneBoxes = boxes.filter { layerOfBox(it) == id }.mapTo(HashSet()) { it.id }
    var d = copy(boxes = boxes.filter { it.id !in goneBoxes }, controls = controls.filter { layerOfControl(it) != id })
    val inLayer = frames.filter { layerOfFrame(it) == id }.mapTo(HashSet()) { it.id }
    d = if (onPaper && inLayer.isNotEmpty()) {
        val fids = d.frameIds()
        d.copy(
            paragraphs = d.paragraphs.filterIndexed { i, _ -> fids[i] !in inLayer },
            frames = d.frames.filter { it.id !in inLayer },
        )
    } else d.copy(frames = d.frames.map { if (it.id in inLayer) it.copy(layer = Layers.TEXT, z = d.topZ(Layers.TEXT) + 1) else it })
    return d.withLayers(d.layers.filter { it.id != id })
}

// ---- loading, export ----

/**
 * The document with every block pointing at a layer that exists (free blocks whose layer is
 * gone go to Drawings or the top layer, boxes of text to Text) and the list tidy. A document
 * from before layers comes back unchanged. Use it when loading.
 */
fun Doc.withLayersNormalized(): Doc {
    val fixedBoxes = boxes.map { b -> layerOfBox(b).let { l -> if (l == b.layer) b else b.copy(layer = l) } }
    val fixedFrames = frames.map { f -> layerOfFrame(f).let { l -> if (l == f.layer) f else f.copy(layer = l) } }
    val fixedControls = controls.map { c -> layerOfControl(c).let { l -> if (l == c.layer) c else c.copy(layer = l) } }
    val ls = if (meta.layers.isEmpty()) meta.layers else layers
    if (fixedBoxes == boxes && fixedFrames == frames && fixedControls == controls && ls == meta.layers) return this
    return copy(boxes = fixedBoxes, frames = fixedFrames, controls = fixedControls, meta = meta.copy(layers = ls))
}

/**
 * Only what's on shown layers: for printing, export and search. Hidden free blocks go; on
 * paper, hidden boxes of text go with their writing; a hidden Text takes the flowing text.
 */
fun Doc.withoutHidden(): Doc {
    val hidden = layers.filter { !it.visible }.mapTo(HashSet()) { it.id }
    if (hidden.isEmpty()) return this
    val bs = boxes.filter { layerOfBox(it) !in hidden }
    val textHidden = Layers.TEXT in hidden
    val ps = if (!onPaper) (if (textHidden) emptyList() else paragraphs) else {
        val byId = frames.associateBy { it.id }
        val fids = frameIds()
        paragraphs.filterIndexed { i, _ -> byId[fids[i]]?.let { layerOfFrame(it) !in hidden } ?: !textHidden }
    }
    val fs = if (onPaper) frames.filter { layerOfFrame(it) !in hidden } else frames
    return copy(paragraphs = ps, boxes = bs, frames = fs, controls = controls.filter { layerOfControl(it) !in hidden })
}
