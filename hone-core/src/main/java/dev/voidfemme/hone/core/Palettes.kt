package dev.voidfemme.hone.core

import kotlin.math.cbrt
import kotlin.math.pow

/** Names for colours: the one in the list that looks most like it. [lines] are `name,#rrggbb`. */
class ColourNames(lines: Sequence<String>) {
    private val names = ArrayList<String>()
    private val labs: DoubleArray

    init {
        val found = ArrayList<DoubleArray>()
        for (l in lines) {
            val at = l.lastIndexOf(','); if (at < 1) continue
            val c = HexColor.parse(l.substring(at + 1)) ?: continue
            names.add(l.substring(0, at)); found.add(lab(c))
        }
        labs = DoubleArray(found.size * 3) { found[it / 3][it % 3] }
    }

    val size get() = names.size

    fun of(argb: Int): String? {
        val q = lab(argb); var best = -1; var least = Double.MAX_VALUE
        for (i in names.indices) {
            val l = labs[3 * i] - q[0]; val a = labs[3 * i + 1] - q[1]; val b = labs[3 * i + 2] - q[2]
            val d = l * l + a * a + b * b
            if (d < least) { least = d; best = i }
        }
        return names.getOrNull(best)
    }

    private companion object {
        /** Oklab, where a distance is about how different two colours look (Björn Ottosson, 2020). */
        fun lab(c: Int): DoubleArray {
            fun ch(shift: Int): Double { val v = ((c shr shift) and 0xff) / 255.0; return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
            val r = ch(16); val g = ch(8); val b = ch(0)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            return doubleArrayOf(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)
        }
    }
}

/** A colour kept in a palette. [name]: what the person calls it, or null while the list's name will do. */
data class Kept(val argb: Int, val name: String? = null)

data class Palette(val name: String, val colours: List<Kept> = emptyList())

/** All the palettes, and which one colours are kept in ([now]). It never changes: each thing done gives a new one. */
data class Palettes(val all: List<Palette> = emptyList(), val now: Int = 0) {
    val current: Palette? get() = all.getOrNull(now)

    fun choose(i: Int) = if (i in all.indices) copy(now = i) else this

    /** A new one, last, and chosen. */
    fun add(colours: List<Int> = emptyList()): Palettes {
        val taken = all.mapTo(HashSet()) { it.name }
        val name = generateSequence(1) { it + 1 }.map { "palette $it" }.first { it !in taken }
        return Palettes(all + Palette(name, colours.distinctBy { it and 0xffffff }.map { Kept(solid(it)) }), all.size)
    }
    fun remove(i: Int) = if (i !in all.indices) this else Palettes(all.filterIndexed { k, _ -> k != i }, (if (now > i) now - 1 else now).coerceIn(0, maxOf(0, all.size - 2)))
    fun rename(i: Int, name: String): Palettes { val n = line(name); return if (n.isEmpty()) this else change(i) { it.copy(name = n) } }

    /** [argb] kept in the one chosen, or in a first one when there is none. One that is there already only takes the name. */
    fun keep(argb: Int, name: String? = null): Palettes {
        val at = if (all.isEmpty()) add() else this; val c = solid(argb)
        val i = at.current!!.colours.indexOfFirst { it.argb == c }
        return if (i >= 0) (if (name == null) at else at.call(at.now, i, name)) else at.change(at.now) { it.copy(colours = it.colours + Kept(c, said(name))) }
    }
    /** Every one of [colours] that isn't there yet. */
    fun addTo(i: Int, colours: List<Int>) = change(i) { p -> p.copy(colours = p.colours + colours.map(::solid).distinct().filter { c -> p.colours.none { it.argb == c } }.map { Kept(it) }) }
    /** One more, even if it is there twice: it is about to be changed. */
    fun another(i: Int, argb: Int) = change(i) { it.copy(colours = it.colours + Kept(solid(argb))) }
    fun drop(i: Int, k: Int) = change(i) { p -> p.copy(colours = p.colours.filterIndexed { j, _ -> j != k }) }
    fun recolour(i: Int, k: Int, argb: Int) = one(i, k) { it.copy(argb = solid(argb)) }
    /** Called [name]; an empty one gives it back to the list. */
    fun call(i: Int, k: Int, name: String) = one(i, k) { it.copy(name = said(name)) }

    private fun change(i: Int, how: (Palette) -> Palette) = copy(all = all.mapIndexed { k, p -> if (k == i) how(p) else p })
    private fun one(i: Int, k: Int, how: (Kept) -> Kept) = change(i) { p -> p.copy(colours = p.colours.mapIndexed { j, c -> if (j == k) how(c) else c }) }

    /** As text a person can read: `= name`, and under it a line for each colour, `#rrggbb` and what it is called. */
    fun format(): String = all.joinToString("\n") { p -> (listOf("= ${p.name}") + p.colours.map { HexColor.format(it.argb) + (it.name?.let { n -> " $n" } ?: "") }).joinToString("\n") }

    /** With those of [other]: one of the same name is as it is there, new ones come last. */
    fun with(other: Palettes) = copy(all = all.map { p -> other.all.lastOrNull { it.name == p.name } ?: p } + other.all.filter { p -> all.none { it.name == p.name } }.distinctBy { it.name })

    companion object {
        private fun solid(c: Int) = HexColor.withAlpha(c, 0xff)
        private fun line(s: String) = s.replace(Regex("\\s+"), " ").trim()
        private fun said(s: String?) = s?.let(::line)?.takeIf { it.isNotEmpty() }

        /** Back from [format]; a line that can't be read is passed over. */
        fun parse(text: String, now: Int = 0): Palettes {
            val out = ArrayList<Palette>()
            for (l in text.lines()) {
                if (l.startsWith("= ")) { out.add(Palette(line(l.drop(2)))); continue }
                val c = HexColor.parse(l.substringBefore(' ')) ?: continue
                val p = out.removeLastOrNull() ?: continue
                out.add(p.copy(colours = p.colours + Kept(solid(c), said(l.substringAfter(' ', "")))))
            }
            return Palettes(out, now.coerceIn(0, maxOf(0, out.size - 1)))
        }
    }
}
