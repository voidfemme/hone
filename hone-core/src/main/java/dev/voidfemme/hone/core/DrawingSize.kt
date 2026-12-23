package dev.voidfemme.hone.core

import kotlin.math.abs

/**
 * Drawings go with the page. A free block's place is kept in letter heights, but a drawing's [DocFigure.scale] is
 * against its own ink, so when the letter size changed the places spread and the drawings didn't: lines that met came apart.
 * [DocMeta.drawnAt] is the letter size, px, the scales are true at. Laid out at another, every drawing is made larger or
 * smaller by the same ratio, so a figure is the same figure at any size.
 */
fun Doc.fitted(x: Double): Doc {
    if (x <= 0.0 || !x.isFinite()) return this
    val at = meta.drawnAt
    if (at != null) return if (abs(at / x - 1) < 1e-6) this else scaled { x / at }.at(x)
    if (allFigures().isEmpty()) return this
    // saved before this was kept: a block is as wide as its drawing was, and a letter more, so it still tells the size it was drawn at
    val drawn = HashMap<Long, Double>()
    for (b in boxes) {
        val f = b.items.singleOrNull() as? DocFigure ?: continue
        if (f.scale != 1.0 || b.width < 1.05) continue
        val w = Box.of(f.strokes.flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } })?.width ?: continue
        val was = w / (b.width - 1.0)
        if (was > x / 12 && was < x * 12) drawn[f.id] = was
    }
    // only a size two drawings agree on: a turned one keeps the width it had
    fun agreed(id: Long, v: Double) = drawn.any { (o, w) -> o != id && abs(w / v - 1) < 0.01 }
    val sure = drawn.filter { (id, v) -> agreed(id, v) }
    if (sure.isEmpty()) return at(x)
    val usual = sure.values.sorted().let { it[it.size / 2] }
    return scaled { f -> x / (sure[f.id] ?: usual) }.at(x)
}

private fun Doc.at(x: Double) = copy(meta = meta.copy(drawnAt = x))

private fun Doc.scaled(by: (DocFigure) -> Double): Doc {
    fun one(i: DocItem): DocItem = when (i) {
        is DocFigure -> i.copy(scale = i.scale * by(i))
        is DocTable -> i.copy(cells = i.cells.map { c -> c.map(::one) })
        else -> i
    }
    return copy(paragraphs = paragraphs.map { p -> p.copy(items = p.items.map(::one)) }, boxes = boxes.map { b -> b.copy(items = b.items.map(::one)) })
}
