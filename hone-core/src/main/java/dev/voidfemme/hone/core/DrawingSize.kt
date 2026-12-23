package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.Vec2
import kotlin.math.abs

/** What a page's drawings are right at: a letter's height as shown, px ([x]); and that height at no zoom ([letters]: px, or mm on [paper]; 0 when it wasn't kept). */
data class DrawnAt(val x: Double, val letters: Double = 0.0, val paper: Boolean = false)

/**
 * The page is a sheet. A free block's place is kept in letter heights and a drawing's [DocFigure.scale] against its own ink,
 * so both have to be told when a letter's height changes, and it changes for two reasons:
 *
 * - the sheet came nearer or went further (the zoom, a wider screen): everything on it is larger or smaller alike;
 * - the writing was given another size: only the writing changes, and what was drawn stays where it is, as large as it is.
 *
 * [x] is a letter's height as shown now and [letters] at no zoom, as in [DrawnAt]; [margin] and [top] are where the
 * writing starts on a page without paper, in letters.
 */
fun Doc.fitted(x: Double, letters: Double = 0.0, margin: Double = 0.0, top: Double = 0.0): Doc {
    if (x <= 0.0 || !x.isFinite()) return this
    val paper = meta.page != null
    val now = DrawnAt(x, letters, paper)
    val at = meta.drawnAt
    if (at != null) {
        val known = letters > 0 && at.letters > 0 && at.paper == paper
        val text = if (known) letters / at.letters else 1.0
        val near = x / at.x / text
        if (abs(near - 1) < 1e-6 && abs(text - 1) < 1e-6) return if (at.letters == letters && at.paper == paper) this else at(now)
        val d = if (abs(near - 1) < 1e-6) this else scaled { near }
        return (if (abs(text - 1) < 1e-6) d else d.lettered(1 / text, if (paper) 0.0 else margin, if (paper) 0.0 else top)).at(now)
    }
    if (allFigures().isEmpty() && kept.isEmpty() && boxes.isEmpty() && controls.isEmpty()) return this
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
    val sure = drawn.filter { (id, v) -> drawn.any { (o, w) -> o != id && abs(w / v - 1) < 0.01 } }
    if (sure.isEmpty()) return at(now)
    val usual = sure.values.sorted().let { it[it.size / 2] }
    return scaled { f -> x / (sure[f.id] ?: usual) }.at(now)
}

private fun Doc.at(a: DrawnAt) = copy(meta = meta.copy(drawnAt = a))

private fun Doc.scaled(by: (DocFigure) -> Double): Doc {
    fun one(i: DocItem): DocItem = when (i) {
        is DocFigure -> i.copy(scale = i.scale * by(i))
        is DocTable -> i.copy(cells = i.cells.map { c -> c.map(::one) })
        else -> i
    }
    return copy(paragraphs = paragraphs.map { p -> p.copy(items = p.items.map(::one)) }, boxes = boxes.map { b -> b.copy(items = b.items.map(::one)) })
}

/** The same places on the sheet, told in letters [r] times as many: for writing of another size. */
private fun Doc.lettered(r: Double, margin: Double, top: Double): Doc {
    fun across(v: Double) = (margin + v) * r - margin
    fun down(v: Double, foot: Double = 0.0) = (top + foot + v) * r - top - foot
    val corner = Vec2(margin.toFloat(), top.toFloat())
    return copy(
        // a drawing hangs from a line two letters below its block's top; a table from the top itself
        boxes = boxes.map { b ->
            val table = b.items.singleOrNull() is DocTable
            b.copy(x = across(b.x), y = down(b.y, if (table) 0.0 else 2.0), width = if (b.items.all { it is DocFigure }) (b.width - 1.0) * r + 1.0 else b.width)
        },
        frames = frames.map { f -> f.copy(x = f.x * r, y = f.y * r, width = f.width * r) },
        controls = controls.map { c -> c.copy(x = across(c.x), y = down(c.y)) },
        kept = kept.map { k -> k.copy(locus = k.locus.placed(corner, r.toFloat()).placed(corner * -1f, 1f)) },
    )
}
