package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/**
 * Which parts of a painted page have to be painted again when its ink changes: like a game's
 * dirty rectangles. A word added at the end of a page touches one line of it, so only that much
 * is painted, not everything on screen.
 */
object Damage {
    /** A stretch of the page (px), left to right and top to bottom. */
    class Band(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val area: Float get() = (right - left) * (bottom - top)
        override fun toString() = "($left, $top)-($right, $bottom)"
    }

    /** The ink of one layout, as it is painted: strokes in [hidden] not at all, those in [faded] faint. */
    class Page(val strokes: List<InkStroke>, val tops: FloatArray, val bottoms: FloatArray, val faded: Set<Long>, val hidden: Set<Long>,
               /** Strokes painted among the coloured ones, where their order shows. */ val piled: Set<Long> = emptySet(),
               /** Stretches of strokes left unpainted, by stroke, as [Rubbing.joined] gives them: what the eraser has taken so far. */
               val gone: Map<Long, List<ClosedRange<Double>>> = emptyMap(),
               /** What it has taken of filled shapes, by stroke. */ val cut: Map<Long, Cut> = emptyMap())

    /** The eraser's way over a filled shape: [way] is x and y of both ends of each piece of it, [r] half the eraser's size. A rub only ever adds to it. */
    class Cut(val way: FloatArray, val r: Float)

    /**
     * The bands between [top] and [bottom] that look different in [new] than in [old], none
     * overlapping, or null when the whole stretch should be painted again (the strokes changed
     * places in the pile, or an id is used twice, so they can't be told apart).
     */
    fun bands(old: Page, new: Page, top: Float, bottom: Float): List<Band>? {
        val before = HashMap<Long, Int>()
        for (i in old.strokes.indices) if (seen(old, i, top, bottom)) if (before.put(old.strokes[i].id, i) != null) return null
        val changed = ArrayList<Band>()
        // colours lie over each other in order; ink in one colour looks the same in any
        var last = -1
        val after = HashSet<Long>()
        for (i in new.strokes.indices) {
            if (!seen(new, i, top, bottom)) continue
            val s = new.strokes[i]
            if (!after.add(s.id)) return null
            val j = before.remove(s.id)
            if (j == null) { changed += box(new, i); continue }
            if (Tags.INK in s.tags || s.tags[Tags.KIND] == Tags.PICTURE || s.id in new.piled) { if (j < last) return null; last = j }
            if (s.id in new.faded != s.id in old.faded || !same(old.strokes[j], s)) { changed += box(old, j); changed += box(new, i) }
            else if (old.cut[s.id] !== new.cut[s.id]) {
                val a = old.cut[s.id]; val b = new.cut[s.id]
                val long = if ((a?.way?.size ?: 0) > (b?.way?.size ?: 0)) a!! else b!!
                val same = if (a == null || b == null) 0 else minOf(a.way.size, b.way.size)
                for (k in same until long.way.size step 4) { val v = long.way; val o = long.r + 2
                    changed += Band(minOf(v[k], v[k + 2]) - o, minOf(v[k + 1], v[k + 3]) - o, maxOf(v[k], v[k + 2]) + o, maxOf(v[k + 1], v[k + 3]) + o) }
            }
            else if (old.gone !== new.gone) {
                // only where more of it has gone, or some of it is back
                val was = old.gone[s.id].orEmpty(); val now = new.gone[s.id].orEmpty()
                if (was !== now) for (r in Rubbing.without(now, was) + Rubbing.without(was, now)) changed += box(s, r)
            }
        }
        for (j in before.values) changed += box(old, j)
        return merge(changed, top, bottom)
    }

    /** Whether stroke [i] shows anywhere between [top] and [bottom]. */
    private fun seen(p: Page, i: Int, top: Float, bottom: Float): Boolean {
        val s = p.strokes[i]
        return s.id !in p.hidden && p.bottoms[i] >= top - room(s) && p.tops[i] <= bottom + room(s) && s.points.isNotEmpty()
    }

    private fun box(p: Page, i: Int): Band {
        val s = p.strokes[i]
        val room = room(s)
        return Band(s.extent[0] - room, p.tops[i] - room, s.extent[2] + room, p.bottoms[i] + room)
    }

    /** Round the stretch [r] of [s]. */
    private fun box(s: InkStroke, r: ClosedRange<Double>): Band {
        var a = Float.POSITIVE_INFINITY; var b = a; var c = Float.NEGATIVE_INFINITY; var d = c
        for (p in Rubbing.stretch(s.points, r.start, r.endInclusive)) { if (p.x < a) a = p.x; if (p.x > c) c = p.x; if (p.y < b) b = p.y; if (p.y > d) d = p.y }
        val room = room(s)
        return Band(a - room, b - room, c + room, d + room)
    }

    /** How far past its points a stroke's ink can reach: half its line at the heaviest, and the soft edge. */
    fun room(s: InkStroke): Float = maxOf(s.width, 2f) + 3f

    private fun same(a: InkStroke, b: InkStroke): Boolean =
        a === b || a.width == b.width && a.color == b.color && samePoints(a.points, b.points) && a.tags == b.tags

    private fun samePoints(a: List<InkPoint>, b: List<InkPoint>): Boolean {
        if (a === b) return true
        // a layout hands back the same list for ink that hasn't moved; only the few lines it draws itself are made each time
        if (a.size != b.size || a.size > 8) return false
        return a.indices.all { a[it].x == b[it].x && a[it].y == b[it].y && a[it].pressure == b[it].pressure }
    }

    /** Boxes one above another become one band, so nothing is painted twice. Whole px, and only between [top] and [bottom]. */
    fun merge(boxes: List<Band>, top: Float, bottom: Float): List<Band> {
        val out = ArrayList<Band>()
        for (b in boxes.filter { it.bottom > top && it.top < bottom }.sortedBy { it.top }) {
            val c = Band(floor(b.left), floor(maxOf(b.top, top)), ceil(b.right), ceil(minOf(b.bottom, bottom)))
            val o = out.lastOrNull()
            if (o != null && c.top <= o.bottom) out[out.lastIndex] = Band(minOf(o.left, c.left), o.top, maxOf(o.right, c.right), maxOf(o.bottom, c.bottom))
            else out += c
        }
        return out
    }

    private fun floor(v: Float) = kotlin.math.floor(v)
    private fun ceil(v: Float) = kotlin.math.ceil(v)
}
