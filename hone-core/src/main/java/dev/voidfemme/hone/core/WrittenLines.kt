package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs

/**
 * Lines that stay apart because of where they were written. Words flow into one paragraph
 * whatever line the pen was on, which suits prose; a list written by hand means something by
 * its lines. Two things say so:
 *
 * - a sign at the start of a line: a dot, a dash, a number, a box ([signs], [mark]);
 * - three short lines or more, one under another from the same place ([column]).
 *
 * One line that stops short says nothing by itself: writing prose, a pen goes back to the left
 * long before the edge about one time in ten. All of it is measured where the pen was
 * ([DocWord.written]), not where the page shows the words.
 */
object WrittenLines {
    /** How far down the next line is, in letters: less is the same line, more is somewhere else. */
    private const val DOWN = 1.5
    private const val FAR_DOWN = 8.0
    /** Lines that start this near one another, in letters, start at the same place. */
    private const val LEVEL = 1.5
    /** A short line ends before this much of the sheet's width. */
    private const val SHORT = 0.6
    /** This many short lines are a list. */
    private const val LINES = 3
    /** Lines written longer apart than this don't belong together. */
    private const val APART_MS = 120_000L

    private class At(val w: DocWord, val box: Box, val from: Long, val to: Long)

    /** Where [item] was written, or null when no pen wrote it. */
    private fun at(item: DocItem): At? {
        val w = item as? DocWord ?: return null
        val s = w.main.filter { it.points.isNotEmpty() && it.tags[Tags.SYNTHETIC] != "1" }
        val b = Box.of(s.flatMap { it.points.vecs() }) ?: return null
        return At(w, b, s.minOf { it.points.first().timeMs }, s.maxOf { it.points.last().timeMs })
    }

    /** Whether the pen went on along the same line from [a] to [b]. */
    private fun along(a: At, b: At, xh: Double) = abs(b.box.centerY - a.box.centerY) < DOWN * xh && b.box.minX > a.box.minX

    /** Whether [items] begin with a sign that starts a line: a bullet, a number, a box. */
    fun sign(items: List<DocItem>): Boolean {
        val w = items.firstOrNull() as? DocWord ?: return false
        if (MarginMarks.isMark(w) || Lists.todo(items) != null) return true
        // a letter and a full stop ("a.") is as often the end of a sentence
        return w.text?.text?.let { Lists.marker(it) }?.let { it.kind != Lists.Kind.LETTER } == true
    }

    /** [doc] with a new paragraph before each of [ids] that is a sign written at the start of a line. */
    fun signs(doc: Doc, ids: Set<Long>, xh: Double): Doc {
        var d = doc
        for (id in ids) {
            val (p, i) = d.position(id) ?: continue
            if (i == 0) continue
            val items = d.paragraphs[p].items
            // the box of a "- []" stays with its dash
            if (!sign(items.subList(i, items.size)) || Lists.todo(items.subList(i - 1, items.size)) != null) continue
            val b = at(items[i]) ?: continue
            val a = at(items[i - 1]) ?: continue
            if (!along(a, b, xh)) d = d.breakBefore(id)
        }
        return d
    }

    /**
     * The words that start each of the short lines ending with the one [id] is on, first line
     * first, when there are enough of them to be a list; else nothing. [width]: the sheet's.
     */
    fun column(doc: Doc, id: Long, xh: Double, width: Double): List<Long> {
        val end = doc.position(id) ?: return emptyList()
        val flat = ArrayList<DocItem>()
        for ((k, p) in doc.paragraphs.withIndex()) if (k <= end.first) flat += if (k < end.first) p.items else p.items.take(end.second + 1)
        // the lines, last first, as far as they were written one after another
        val starts = ArrayList<Long>()
        var word = at(flat.lastOrNull() ?: return emptyList()) ?: return emptyList()
        var right = word.box.maxX
        var below: At? = null
        fun joins(first: At): Boolean {
            if (right > SHORT * width) return false
            val b = below ?: return true
            return abs(first.box.minX - b.box.minX) <= LEVEL * xh && b.box.minX < right
        }
        for (k in flat.lastIndex - 1 downTo 0) {
            val before = at(flat[k])
            val near = before != null && word.from - before.to in -2_000L..APART_MS
            if (near && along(before!!, word, xh)) { word = before; right = maxOf(right, before.box.maxX); continue }
            // [word] starts its line
            if (!joins(word)) return listed(starts)
            starts.add(word.w.id); below = word
            if (!near) return listed(starts)
            if (word.box.centerY - before!!.box.centerY !in DOWN * xh..FAR_DOWN * xh) return listed(starts)
            word = before; right = before.box.maxX
        }
        if (joins(word)) starts.add(word.w.id)
        return listed(starts)
    }

    private fun listed(lastFirst: List<Long>) = if (lastFirst.size >= LINES) lastFirst.reversed() else emptyList()

    /** What [s] is as a sign at the start of a line, by its shape: a bullet, a dash, or null. [xh]: the size you write. */
    fun mark(s: InkStroke, xh: Double): String? {
        val b = Box.of(s.points.vecs()) ?: return null
        return when {
            s.tags[Tags.KIND] == Tags.DOODLE -> null
            maxOf(b.width, b.height) <= 0.35 * xh -> "•"
            Dashes.isDash(listOf(s), emptyList(), xh) -> "-"
            else -> null
        }
    }

    /**
     * Whether a mark at [m] can start a line: no letters of [shown] (everything on screen) stand
     * on its line or have it over them, as an i's dot or a t's cross would be, and it doesn't
     * follow what was [written] there a moment ago, as a full stop would.
     */
    fun startsLine(m: Box, shown: List<Box>, written: List<Box>, xh: Double): Boolean =
        shown.none { b ->
            m.centerY in (b.minY - 0.5 * xh)..(b.maxY + 0.5 * xh) ||
                m.centerX in (b.minX - 0.6 * xh)..(b.maxX + 0.9 * xh) && m.centerY in (b.minY - 1.5 * xh)..(b.maxY + 0.6 * xh)
        } && written.none { b -> m.centerX in (b.minX - 0.3 * xh)..(b.maxX + 3 * xh) && m.centerY in (b.minY - 1.2 * xh)..(b.maxY + 0.4 * xh) }

    /** Whether what was written after mark [m] stands clear of it: the bar of a T, or a dot put before its i, does not. */
    fun clear(m: Box, rest: List<InkStroke>, xh: Double): Boolean = Box.of(rest.flatMap { it.points.vecs() })?.let { it.minX - m.maxX >= 0.2 * xh } ?: true
}
