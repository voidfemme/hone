package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/**
 * Words set in a typeface. They look exactly as the typeface lays them out (no slant, cleanup
 * or re-sizing of your writing's) and are edited a character at a time, like any text editor.
 */
object TypedText {
    /** On typeface strokes made from the glyphs as they are (older ones were leaned and rounded). */
    const val FACE = "face"
    const val FACE_NOW = "2"
    /** The typeface's space, in x-heights. */
    const val GAP = "gap"

    /** Where the text cursor is: before character [index] of word [word]; [spaced]: a space typed after its end. */
    data class Spot(val word: Long, val index: Int, val spaced: Boolean = false)

    fun isTypeface(strokes: List<InkStroke>) = strokes.isNotEmpty() && strokes.all { Tags.FONT in it.tags }
    fun isTypeface(w: DocWord) = isTypeface(w.main) && w.text?.text != null
    fun faceOf(w: DocWord): String = w.main.firstOrNull()?.tags?.get(Tags.FONT) ?: "serif"

    fun tags(glyphs: Synth.GlyphSource) = mapOf(FACE to FACE_NOW, GAP to "%.3f".format(java.util.Locale.ROOT, glyphs.space()))

    /** [old] saying [text], set afresh from its typeface on the same line. */
    fun set(old: DocWord, text: String, glyphs: Synth.GlyphSource): DocWord? {
        val norm = Synth.fontWord(text, glyphs).paths ?: return null
        val proto = old.main.first()
        val x = old.main.minOf { s -> s.points.minOf { it.x } }.toDouble()
        val xh = old.metrics.xHeight
        val baseline = Line(0.0, old.metrics.baseline.y(x))
        val minX = norm.flatten().minOf { it.x }
        var t = proto.points.first().timeMs
        val tags = proto.tags + tags(glyphs)
        val strokes = Synth.toPage(norm.map { p -> p.map { Vec(it.x - minX, it.y) } }, x, baseline, xh, 0.0)
            .filter { it.size > 1 }
            .map { path -> InkStroke(path.map { InkPoint(it.x.toFloat(), it.y.toFloat(), 0.55f, 0f, 0f, t++) }, proto.color, proto.width, tags = tags) }
        if (strokes.isEmpty()) return null
        return old.copy(main = strokes, minor = emptyList(), metrics = LineMetrics(baseline, xh, 0.0, true),
            text = WordText(text, old.text?.language, 1.0, confirmed = true), repaired = null)
    }

    /** [doc] with typeface words saved by earlier versions set afresh. */
    fun refresh(doc: Doc, glyphs: (String) -> Synth.GlyphSource): Doc = mapRows(doc) { row ->
        row.map { item ->
            if (item is DocWord && isTypeface(item) && item.main.any { it.tags[FACE] != FACE_NOW })
                set(item, item.text!!.text!!, glyphs(faceOf(item))) ?: item
            else item
        }
    }

    /** Every run of items in [doc] (paragraphs, boxes, table cells) passed through [f]. */
    private fun mapRows(doc: Doc, f: (List<DocItem>) -> List<DocItem>): Doc {
        var changed = false
        fun row(items: List<DocItem>): List<DocItem> {
            val tabled = items.map { item ->
                if (item !is DocTable) return@map item
                var t: DocTable = item
                for (c in item.cells.indices) {
                    val new = row(t.cells[c])
                    if (new !== t.cells[c]) t = t.withCell(c, new)
                }
                t
            }
            val out = f(tabled)
            if (out.size == items.size && out.indices.all { out[it] === items[it] }) return items
            changed = true
            return out
        }
        val ps = doc.paragraphs.map { p -> row(p.items).let { if (it === p.items) p else p.copy(items = it) } }
        val bs = doc.boxes.map { b -> row(b.items).let { if (it === b.items) b else b.copy(items = it) } }
        return if (changed) doc.copy(paragraphs = ps, boxes = bs) else doc
    }

    /** The run of items holding [id]. */
    fun rowOf(doc: Doc, id: Long): List<DocItem>? {
        for (row in doc.paragraphs.map { it.items } + doc.boxes.map { it.items }) {
            if (row.any { it.id == id }) return row
            for (t in row.filterIsInstance<DocTable>()) t.cells.firstOrNull { c -> c.any { it.id == id } }?.let { return it }
        }
        return null
    }

    fun word(doc: Doc, id: Long): DocWord? = rowOf(doc, id)?.firstOrNull { it.id == id } as? DocWord

    /** The typeface word next to [id] on its line, [by] -1 before it or 1 after. */
    fun neighbour(doc: Doc, id: Long, by: Int): DocWord? {
        val row = rowOf(doc, id) ?: return null
        return (row.getOrNull(row.indexOfFirst { it.id == id } + by) as? DocWord)?.takeIf { isTypeface(it) }
    }

    private fun swap(doc: Doc, id: Long, new: List<DocItem>): Doc =
        mapRows(doc) { row -> if (row.none { it.id == id }) row else row.flatMap { if (it.id == id) new else listOf(it) } }

    /** [c] (not a space) typed at [at]. Null if the spot's word is gone. */
    fun type(doc: Doc, at: Spot, c: Char, glyphs: (String) -> Synth.GlyphSource): Pair<Doc, Spot>? {
        val w = word(doc, at.word) ?: return null
        val g = glyphs(faceOf(w))
        val text = w.text?.text ?: return null
        if (at.spaced) {
            val new = set(w.copy(id = Doc.newId(), checked = null, box = null), c.toString(), g) ?: return null
            return doc.insert(Where.After(w.id), listOf(new)) to Spot(new.id, 1)
        }
        val i = at.index.coerceIn(0, text.length)
        val new = set(w, text.substring(0, i) + c + text.substring(i), g) ?: return null
        return swap(doc, w.id, listOf(new)) to Spot(w.id, i + 1)
    }

    /** A space at [at]: inside a word it becomes two; at its end the next character starts a new one. */
    fun space(doc: Doc, at: Spot, glyphs: (String) -> Synth.GlyphSource): Pair<Doc, Spot> {
        val w = word(doc, at.word) ?: return doc to at
        val text = w.text?.text ?: return doc to at
        if (at.spaced || at.index <= 0) return doc to at
        if (at.index >= text.length) return doc to at.copy(index = text.length, spaced = true)
        val g = glyphs(faceOf(w))
        val left = set(w, text.substring(0, at.index), g) ?: return doc to at
        val right = set(w.copy(id = Doc.newId(), checked = null, box = null), text.substring(at.index), g) ?: return doc to at
        return swap(doc, w.id, listOf(left, right)) to Spot(right.id, 0)
    }

    /**
     * Backspace ([behind]) or Delete at [at]. Returns null when there's no character there to take
     * (the edge of the typed text), so the caller does what it does for handwriting. The spot
     * is null when the word went and no typed word is left beside it.
     */
    fun delete(doc: Doc, at: Spot, behind: Boolean, glyphs: (String) -> Synth.GlyphSource): Pair<Doc, Spot?>? {
        val w = word(doc, at.word) ?: return null
        val text = w.text?.text ?: return null
        if (at.spaced) {
            if (behind) return doc to at.copy(spaced = false)
            val next = neighbour(doc, w.id, 1) ?: return null
            return delete(doc, Spot(next.id, 0), false, glyphs)
        }
        val i = if (behind) at.index - 1 else at.index
        if (i in text.indices) {
            val left = text.removeRange(i, i + 1)
            if (left.isEmpty()) {
                val prev = neighbour(doc, w.id, -1)
                val next = neighbour(doc, w.id, 1)
                val spot = prev?.let { Spot(it.id, it.text!!.text!!.length, true) } ?: next?.let { Spot(it.id, 0) }
                return doc.remove(setOf(w.id)) to spot
            }
            val new = set(w, left, glyphs(faceOf(w))) ?: return null
            return swap(doc, w.id, listOf(new)) to Spot(w.id, i)
        }
        // at a word's edge: the space goes, and the two words become one
        val a = if (behind) neighbour(doc, w.id, -1) ?: return null else w
        val b = if (behind) w else neighbour(doc, w.id, 1) ?: return null
        val first = a.text!!.text!!
        val joined = set(a, first + b.text!!.text!!, glyphs(faceOf(a))) ?: return null
        return swap(doc, a.id, listOf(joined)).remove(setOf(b.id)) to Spot(a.id, first.length)
    }
}
