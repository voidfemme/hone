package dev.voidfemme.hone.core

import java.util.Locale
import kotlin.math.max

/**
 * Selecting handwriting like text: a drag from one word to another selects
 * everything between them in reading order, the way a text editor would.
 */
object Selection {

    /** The word under (or nearest) [p], within [maxDist] px. */
    fun wordAt(layout: PageLayout, p: Vec, maxDist: Double): WordGroup? =
        layout.words.minByOrNull { it.box.distanceTo(p) }?.takeIf { it.box.distanceTo(p) <= maxDist }

    /** Every word from the one at [a] to the one at [b], inclusive, in reading order. */
    fun between(layout: PageLayout, a: Vec, b: Vec, maxDist: Double): List<WordGroup> {
        val words = layout.words
        val wa = wordAt(layout, a, maxDist) ?: return emptyList()
        val wb = wordAt(layout, b, maxDist) ?: return listOf(wa)
        val i = words.indexOf(wa)
        val j = words.indexOf(wb)
        return words.subList(minOf(i, j), max(i, j) + 1).toList()
    }

    /**
     * The selection as plain text, a space between words and a newline between lines.
     * Words with no recognized text become "…" so the gap is visible.
     */
    fun text(layout: PageLayout, selected: List<WordGroup>, textOf: (WordGroup) -> String?): String {
        val set = selected.toSet()
        return layout.lines.mapNotNull { line ->
            line.words.filter { it in set }.takeIf { it.isNotEmpty() }?.joinToString(" ") { textOf(it) ?: "…" }
        }.joinToString("\n")
    }
}

/** Your letter averages as an SVG sheet, for eyeballing the library or tracing a font. */
object GlyphSheet {
    fun svg(library: LetterLibrary, cell: Double = 120.0, columns: Int = 8): String {
        val templates = library.chars.flatMap { library.variants(it) }
        val rows = (templates.size + columns - 1) / columns
        val sb = StringBuilder()
        sb.append(String.format(Locale.ROOT,
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%.0f\" height=\"%.0f\" viewBox=\"0 0 %.0f %.0f\">\n",
            cell * columns, cell * rows, cell * columns, cell * rows))
        sb.append("<rect width=\"100%\" height=\"100%\" fill=\"white\"/>\n")
        val scale = cell / 3.2   // a cell holds 3.2 x-heights
        templates.forEachIndexed { i, t ->
            val ox = (i % columns) * cell + cell * 0.2
            val oy = (i / columns) * cell + cell * 0.62   // baseline
            sb.append(String.format(Locale.ROOT,
                "<line x1=\"%.1f\" y1=\"%.1f\" x2=\"%.1f\" y2=\"%.1f\" stroke=\"#cde\" stroke-width=\"1\"/>\n",
                ox - cell * 0.15, oy, ox + cell * 0.75, oy))
            val d = t.points.mapIndexed { k, p ->
                String.format(Locale.ROOT, "%s%.1f %.1f", if (k == 0) "M" else "L", ox + p.x * scale, oy + p.y * scale)
            }.joinToString(" ")
            sb.append("<path d=\"$d\" fill=\"none\" stroke=\"black\" stroke-width=\"2.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>\n")
            sb.append(String.format(Locale.ROOT,
                "<text x=\"%.1f\" y=\"%.1f\" font-family=\"monospace\" font-size=\"13\" fill=\"#888\">%s ×%d</text>\n",
                ox - cell * 0.12, (i / columns) * cell + cell * 0.95, xml(t.char), t.count))
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
