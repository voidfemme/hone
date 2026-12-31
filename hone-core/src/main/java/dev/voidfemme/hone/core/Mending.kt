package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/** Handwriting that is said to say something else, and may keep its ink: it had been misread, or only what ends it changed. */
object Mending {
    private const val ENDS = ".,;:!?)…\"'”’"

    /**
     * [w] saying [text], or null when its ink can't be that. [write]: strokes of your letters for a word's end, given the
     * letters' height, their lean and the pen's width, standing on height 0.
     */
    fun mend(w: DocWord, text: String, write: (String, Double, Double, Float) -> List<InkStroke>?): DocWord? {
        val t = w.text; val was = t?.text?.trim()
        fun read() = w.corrected(WordText(text, t?.language, 1.0, confirmed = true))
        if (was.isNullOrEmpty() || !t.confirmed && t.alts.any { it.text == text }) return read()
        if (w.repaired != null) return if (!t.confirmed && near(was, text)) read() else null
        val stem = text.trimEnd { it in ENDS }; val old = was.trimEnd { it in ENDS }
        if (stem.isNotEmpty() && stem == old && stem != text || old == text) {
            val gone = was.drop(old.length); val new = text.drop(stem.length)
            val bare = if (gone.isEmpty()) w else without(w, gone) ?: return if (!t.confirmed) read() else null
            if (new.isEmpty()) return bare.copy(text = t.copy(text = text, alts = emptyList()))
            val x = w.metrics.xHeight; val by = bare.main.filter { !it.isSynthetic() }.map { it.width }.ifEmpty { return null }.average().toFloat()
            val end = write(new, x, w.metrics.slant, by)?.takeIf { it.isNotEmpty() } ?: return null
            val right = bare.main.maxOf { it.extent[2] } + 0.12 * x - end.minOf { it.extent[0] }
            val y = w.metrics.baseline.y(right)
            return bare.copy(main = bare.main + end.map { s -> s.withPoints(s.points.map { it.copy(x = (it.x + right).toFloat(), y = (it.y + y).toFloat()) }, s.tags) }, text = t.copy(text = text, confirmed = true, alts = emptyList()))
        }
        return if (!t.confirmed && near(was, text)) read() else null
    }

    /** [w] without its last sign, when that was one small stroke of its own at the end. */
    private fun without(w: DocWord, gone: String): DocWord? {
        if (gone.length != 1 || gone[0] !in ".,'’" || w.main.size + w.minor.size < 2) return null
        val x = w.metrics.xHeight
        val last = (w.main + w.minor).maxBy { it.extent[0] }; val e = last.extent
        val rest = (w.main + w.minor).filter { it !== last }
        val low = gone[0] in ".,"
        if (e[2] - e[0] > 0.6 * x || e[3] - e[1] > 0.9 * x || e[0] < rest.maxOf { it.extent[2] } - 0.25 * x) return null
        val base = w.metrics.baseline.y(e[0].toDouble())
        if (low && e[1] < base - 0.6 * x || !low && e[3] > base - 0.6 * x) return null
        return w.copy(main = w.main.filter { it !== last }.ifEmpty { return null }, minor = w.minor.filter { it !== last })
    }

    /** A letter or two apart: more likely one word misread than another word. */
    private fun near(a: String, b: String): Boolean {
        val d = IntArray(b.length + 1) { it }
        for (i in a.indices) { var up = d[0]; d[0] = i + 1; for (j in b.indices) { val n = minOf(d[j + 1] + 1, d[j] + 1, up + if (a[i] == b[j]) 0 else 1); up = d[j + 1]; d[j + 1] = n } }
        return d[b.length] <= maxOf(1, maxOf(a.length, b.length) / 3)
    }
}
