package dev.voidfemme.hone.core

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * What a font file (.ttf, .otf, or the first font of a .ttc) says about itself. Only its list of
 * tables and the two that name it are read, so a large font costs no more than a small one.
 */
data class FontFile(val family: String, val style: String, val weight: Int, val italic: Boolean,
                    /** One file with many weights in it, drawn on the spot. */
                    val variable: Boolean,
                    /** What a file like it ends in. */
                    val ending: String) {
    /** What it is called: the family, and the style when it isn't the plain one. */
    val name get() = if (style.isEmpty() || style.lowercase() in PLAIN) family else "$family $style"

    companion object {
        private val PLAIN = setOf("regular", "normal", "book", "roman")
        private const val LARGEST_TABLE = 4 shl 20

        /** What [f] is, or null when it isn't a font, or is damaged. */
        fun read(f: File): FontFile? = runCatching { RandomAccessFile(f, "r").use(::read) }.getOrNull()

        private fun read(f: RandomAccessFile): FontFile? {
            fun tag() = ByteArray(4).also(f::readFully).toString(Charsets.ISO_8859_1)
            var kind = tag(); var ending = "ttf"
            if (kind == "ttcf") { ending = "ttc"; f.seek(12); f.seek(f.readInt().toLong() and 0xffffffffL); kind = tag() }
            if (kind == "OTTO") { if (ending == "ttf") ending = "otf" } else if (kind != "\u0000\u0001\u0000\u0000" && kind != "true") return null
            val n = f.readUnsignedShort(); f.skipBytes(6)
            val tables = HashMap<String, Pair<Long, Int>>()
            repeat(n) { val t = tag(); f.readInt(); tables[t] = (f.readInt().toLong() and 0xffffffffL) to f.readInt() }
            // without these there is nothing to draw, or no way from a letter to its drawing
            if ("cmap" !in tables || listOf("glyf", "CFF ", "CFF2").none { it in tables }) return null
            fun table(t: String): ByteBuffer? = tables[t]?.let { (at, size) ->
                if (size !in 1..LARGEST_TABLE || at + size > f.length()) null else ByteArray(size).let { b -> f.seek(at); f.readFully(b); ByteBuffer.wrap(b) } }
            val names = table("name")?.let { runCatching { names(it) }.getOrNull() }.orEmpty()
            val family = names[16] ?: names[1] ?: return null
            val os2 = table("OS/2")?.takeIf { it.limit() >= 64 }
            val style = (if (16 in names) names[17] ?: names[2] else names[2]).orEmpty()
            return FontFile(family, style, os2?.getShort(4)?.toInt()?.takeIf { it in 1..1000 } ?: 400,
                os2 != null && os2.getShort(62).toInt() and 0x201 != 0, "fvar" in tables, ending)
        }

        /** The family's and the style's names, in English where there is a choice, by their numbers in the table. */
        private fun names(b: ByteBuffer): Map<Int, String> {
            fun u(at: Int) = b.getShort(at).toInt() and 0xffff
            val best = HashMap<Int, Pair<Int, String>>(); val from = u(4)
            for (i in 0 until u(2)) {
                val at = 6 + 12 * i; val platform = u(at); val language = u(at + 4); val id = u(at + 6)
                if (id !in setOf(1, 2, 16, 17)) continue
                val how = when { platform == 3 && language == 0x409 -> 4; platform == 3 && language and 0xff == 9 -> 3; platform == 0 -> 2; platform == 3 -> 1; platform == 1 && language == 0 -> 0; else -> continue }
                val start = from + u(at + 10); val size = u(at + 8)
                if (start + size > b.limit() || (best[id]?.first ?: -1) >= how) continue
                val s = String(b.array(), start, size, if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE).filter { !it.isISOControl() }.trim().take(60)
                if (s.isNotEmpty()) best[id] = how to s
            }
            return best.mapValues { it.value.second }
        }

        /** Out of a whole family's files, one of each family: upright, and as near to the regular weight as there is. */
        fun <T> plainest(all: List<Pair<T, FontFile>>): List<Pair<T, FontFile>> = all.groupBy { it.second.family }.values
            .map { l -> l.minWith(compareBy({ it.second.italic }, { kotlin.math.abs(it.second.weight - 400) })) }
    }
}
