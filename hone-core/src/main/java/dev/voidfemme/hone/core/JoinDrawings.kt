package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/**
 * Joining drawings: several drawings become one, with one size, one place and one wrap,
 * and you move, resize, recolour or delete them together afterwards. Each stroke keeps
 * its own ink and colour; only the drawing around them is shared.
 */
object JoinDrawings {
    /**
     * On each stroke of a joined drawing: which part it came from, "0", "1"… in the order
     * joined. A part that was itself joined keeps its own parts after a dot ("1.0", "1.1"),
     * so Split takes apart the last join only.
     */
    const val PART = "part"

    /** Pictures are an image behind a frame stroke, so they can't take part. */
    fun canJoin(figs: List<DocFigure>): Boolean = figs.size >= 2 && figs.all { it.imageFile == null && it.strokes.isNotEmpty() }

    /**
     * One drawing from [figs] (in the order given; the first sets the size and wrap), each
     * laid where it is shown now: [shown] is each one's box on the page, same order. The
     * strokes are moved and scaled into the first drawing's ink coordinates, so the joined
     * drawing, at the first one's size, shows every part exactly where and how big it was.
     */
    fun join(figs: List<DocFigure>, shown: List<Box>): DocFigure? {
        if (!canJoin(figs) || shown.size != figs.size) return null
        val ref = figs[0]
        val refInk = inkBox(ref.strokes) ?: return null
        val refShown = shown[0]
        val out = ArrayList<InkStroke>()
        val live = ArrayList<Live>()
        for ((i, f) in figs.withIndex()) {
            val ink = inkBox(f.strokes) ?: continue
            val k = f.scale / ref.scale
            val dx = refInk.minX + (shown[i].minX - refShown.minX) / ref.scale
            val dy = refInk.minY + (shown[i].minY - refShown.minY) / ref.scale
            fun moved(st: InkStroke) = st.points.map { p -> p.copy(x = (dx + (p.x - ink.minX) * k).toFloat(), y = (dy + (p.y - ink.minY) * k).toFloat()) }
            // what moved by itself goes on doing so, inside the joined drawing
            f.live.mapTo(live) { l -> l.moved({ InkStroke(moved(it), it.color, (it.width * k).toFloat(), it.id, it.tags) }) { p -> Vec(dx + (p.x - ink.minX) * k, dy + (p.y - ink.minY) * k) }.inside(i.toString()) }
            for (st in f.strokes) {
                val pts = moved(st)
                val part = st.tags[PART]?.let { "$i.$it" } ?: i.toString()
                out.add(InkStroke(pts, st.color, (st.width * k).toFloat(), st.id, st.tags + (PART to part)))
            }
        }
        return DocFigure(Doc.newId(), out, ref.wrap, ref.scale, live = live)
    }

    /** The union of [boxes]: where the joined drawing is shown. */
    fun union(boxes: List<Box>): Box = boxes.reduce { a, b -> a.union(b) }

    /** The parts [fig]'s strokes came from (by [PART], last join only), in order; empty when it wasn't joined. */
    private fun partKeys(fig: DocFigure): List<String> =
        fig.strokes.mapNotNull { it.tags[PART]?.substringBefore('.') }.distinct().sortedWith(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }))

    /** Whether [fig] was joined from two or more drawings, so Split can take it apart. */
    fun canSplit(fig: DocFigure): Boolean = fig.imageFile == null && partKeys(fig).size >= 2

    /**
     * [fig] taken apart into the drawings it was last joined from, each with the box it takes
     * up now inside [shown] (where [fig] is shown), so each part stays exactly where and as
     * big as it is. Parts get [fig]'s size setting and wrap, and new ids; strokes keep theirs.
     * A stroke with no part (there shouldn't be any) goes with the first part. Null if [fig]
     * wasn't joined.
     */
    fun split(fig: DocFigure, shown: Box): List<Pair<DocFigure, Box>>? {
        val keys = partKeys(fig)
        if (keys.size < 2 || fig.imageFile != null) return null
        val ink = inkBox(fig.strokes) ?: return null
        val groups = LinkedHashMap<String, MutableList<InkStroke>>()
        keys.forEach { groups[it] = ArrayList() }
        for (st in fig.strokes) {
            val tag = st.tags[PART]
            val key = tag?.substringBefore('.') ?: keys[0]
            val inner = tag?.substringAfter('.', "")
            val tags = if (inner.isNullOrEmpty()) st.tags - PART - Detailing.DETAIL else st.tags + (PART to inner)
            groups.getValue(key).add(st.withPoints(st.points, tags))
        }
        // ink units to screen: as the layout drew the whole drawing
        val kx = if (ink.width > 1e-9) shown.width / ink.width else if (ink.height > 1e-9) shown.height / ink.height else 1.0
        val ky = if (ink.height > 1e-9) shown.height / ink.height else kx
        // the frames of all of it are pictures of all of it: they stay with the first part, and aren't there once for each
        val first = groups.entries.first { it.value.isNotEmpty() }.key
        return groups.entries.filter { it.value.isNotEmpty() }.mapNotNull { (key, sts) ->
            val b = inkBox(sts) ?: return@mapNotNull null
            DocFigure(Doc.newId(), sts, fig.wrap, fig.scale, live = fig.live.mapNotNull { (if (it.part == null && key != first) it.copy(frames = emptyList()) else it).outside(key)?.takeIf { l -> !l.isNothing } }) to
                Box(shown.minX + (b.minX - ink.minX) * kx, shown.minY + (b.minY - ink.minY) * ky,
                    shown.minX + (b.maxX - ink.minX) * kx, shown.minY + (b.maxY - ink.minY) * ky)
        }.takeIf { it.size >= 2 }
    }
}

/**
 * [ids] (drawings) joined into one. The result is [Doc] without them and the joined
 * drawing, not yet inserted: the caller puts it where the parts were. Null if they can't be joined.
 */
fun Doc.withJoined(ids: List<Long>, shown: Map<Long, Box>): Pair<Doc, DocFigure>? {
    val figs = ids.mapNotNull { id -> find(id) as? DocFigure }
    if (figs.size != ids.size) return null
    val boxes = figs.map { shown[it.id] ?: return null }
    val joined = JoinDrawings.join(figs, boxes) ?: return null
    return remove(ids.toSet()) to joined
}

/**
 * Joined drawing [id] taken apart ([JoinDrawings.split]): the document without it, and its
 * parts with where each shows now (from [shown], the joined drawing's box), not yet
 * inserted: the caller puts each where it shows. Null if it isn't a joined drawing.
 */
fun Doc.withSplit(id: Long, shown: Box): Pair<Doc, List<Pair<DocFigure, Box>>>? {
    val fig = find(id) as? DocFigure ?: return null
    val parts = JoinDrawings.split(fig, shown) ?: return null
    return remove(setOf(id)) to parts
}
