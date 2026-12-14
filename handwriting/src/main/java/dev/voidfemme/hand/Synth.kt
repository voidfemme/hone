package dev.voidfemme.hand

/**
 * Making ink from your letter library: joins, morphs, repairs of flubbed or
 * missing letters, and whole words rebuilt from text. Everything made here is
 * synthetic and must be tagged so it never goes back into the library.
 */
object Synth {

    /** Cubic curve leaving [p0] heading [d0] and arriving at [p1] heading [d1]. */
    fun join(p0: Vec, d0: Vec, p1: Vec, d1: Vec, n: Int = 12): List<Vec> {
        val len = p0.dist(p1)
        val c0 = p0 + d0.normalized() * (len / 3)
        val c1 = p1 - d1.normalized() * (len / 3)
        return (0..n).map { k ->
            val t = k.toDouble() / n
            val u = 1 - t
            p0 * (u * u * u) + c0 * (3 * u * u * t) + c1 * (3 * u * t * t) + p1 * (t * t * t)
        }
    }

    /**
     * Blend from one path to another, point by point after resampling both.
     * t = 0 gives [from], 1 gives [to]. For a repair, morph a straight line
     * into your letter at t = 1; in-between values are for animation.
     */
    fun morph(from: List<Vec>, to: List<Vec>, t: Double, n: Int = Shape.N): List<Vec> {
        val a = resample(from, n)
        val b = resample(to, n)
        return a.indices.map { lerp(a[it], b[it], t) }
    }

    /** A straight segment, as the starting point of a morph. */
    fun line(a: Vec, b: Vec, n: Int = Shape.N) = (0 until n).map { lerp(a, b, it / (n - 1.0)) }

    /**
     * [text] in your handwriting, in normalized space (x-heights, baseline at y = 0),
     * as pen-down paths. Words you've written often enough come from [words] as a
     * whole; the rest are built letter by letter. Null if a needed letter is unknown.
     * [variant] picks which of your letter variants to use (default: the most common).
     */
    fun word(text: String, library: LetterLibrary, words: WordLibrary? = null, variant: (Char) -> Int = { 0 }): List<List<Vec>>? {
        val paths = ArrayList<List<Vec>>()
        var cursor = 0.0
        for (token in text.split(' ', '\t', '\n').filter { it.isNotEmpty() }) {
            if (paths.isNotEmpty()) cursor += 0.9
            val whole = words?.template(token)
            val made = whole?.strokes ?: lettersOf(token, library, variant) ?: return null
            val minX = made.flatten().minOf { it.x }
            val shifted = made.map { p -> p.map { Vec(it.x - minX + cursor, it.y) } }
            paths.addAll(shifted)
            cursor = shifted.flatten().maxOf { it.x }
        }
        return paths
    }

    private fun lettersOf(token: String, library: LetterLibrary, variant: (Char) -> Int): List<List<Vec>>? {
        val paths = ArrayList<MutableList<Vec>>()
        val marks = ArrayList<List<Vec>>()   // dots and crosses, added after the main ink
        var cursor = 0.0
        var prev: Char? = null
        var prevTemplate: Template? = null
        for (c in token) {
            val vs = library.variants(c.toString())
            if (vs.isEmpty()) return null
            val t = vs[variant(c).coerceIn(0, vs.lastIndex)]
            val join = if (prev == null) Letters.Join.LIFT else Letters.join(prev, c)
            val start = if (prevTemplate == null) cursor else cursor + 0.04
            val placed = t.points.map { Vec(it.x - t.entry.x + start, it.y) }
            if (join == Letters.Join.LIFT || paths.isEmpty()) {
                paths.add(placed.toMutableList())
            } else {
                val last = paths.last()
                val bridge = join(last.last(), prevTemplate!!.exitDir, placed.first(), t.entryDir)
                last.addAll(bridge.drop(1))
                last.addAll(placed.drop(1))
            }
            // your own dots and crosses if the library has them, plain ones otherwise
            marks.addAll(if (t.marks.isNotEmpty()) t.marks.map { m -> m.map { Vec(it.x - t.entry.x + start, it.y) } } else marks(c, placed))
            cursor = placed.maxOf { it.x }
            prev = c; prevTemplate = t
        }
        return paths + marks
    }

    /**
     * Dots and crosses for a letter built from the library. Letter samples are
     * main ink only, so these are added in a plain style: i/j dots, the t bar,
     * ё's two dots and й's breve.
     */
    fun marks(c: Char, letter: List<Vec>): List<List<Vec>> {
        if (letter.isEmpty()) return emptyList()
        val top = letter.minBy { it.y }
        val left = letter.minOf { it.x }
        val right = letter.maxOf { it.x }
        val mid = (left + right) / 2
        fun dot(x: Double, y: Double) = listOf(Vec(x, y), Vec(x + 0.03, y + 0.02))
        return when (c) {
            'i', 'j' -> listOf(dot(top.x + 0.08, -1.55))
            't' -> listOf(listOf(Vec(top.x - 0.25, -1.05), Vec(top.x + 0.3, -1.1)))
            'ё' -> listOf(dot(mid - 0.12, -1.35), dot(mid + 0.12, -1.35))
            'й' -> listOf((0..8).map { k -> val a = Math.PI * k / 8; Vec(mid - 0.18 * kotlin.math.cos(a), -1.3 + 0.12 * kotlin.math.sin(a)) })
            else -> emptyList()
        }
    }

    /** Result of repairing a word: new main ink (page coordinates, pen-down paths) and which letters were remade. */
    data class Repair(val paths: List<List<Vec>>, val remade: List<LetterMatch>)

    /**
     * Rebuilds the main ink of a word with flubbed ([badShape] or worse) and missing
     * letters replaced by your averages. Good letters keep their original ink; later
     * letters slide right to make room. Null when nothing needs (or can get) repair.
     */
    fun repair(ink: WordInk, a: WordAlignment, library: LetterLibrary, badShape: Double = 0.35): Repair? {
        fun needsFix(l: LetterMatch) = l.status == LetterStatus.MISSING || (l.shapeDistance ?: 0.0) > badShape
        val fixable = a.letters.filter { needsFix(it) && library.variants(it.char.toString()).isNotEmpty() }
        if (fixable.isEmpty()) return null

        val paths = ArrayList<MutableList<Vec>>()
        val newMarks = ArrayList<List<Vec>>()   // marks for letters that were missing entirely
        var dx = 0.0
        var lastDir = Vec(1.0, 0.0)
        val remade = ArrayList<LetterMatch>()

        fun add(points: List<Vec>, newStroke: Boolean, bridgeFrom: Vec?) {
            if (points.isEmpty()) return
            if (newStroke || paths.isEmpty()) { paths.add(points.toMutableList()); return }
            val last = paths.last()
            if (bridgeFrom != null && last.last().dist(points.first()) > 0.02) {
                last.addAll(join(last.last(), lastDir, points.first(), bridgeFrom).drop(1))
            }
            last.addAll(points.drop(if (last.last().dist(points.first()) < 1e-9) 1 else 0))
        }

        // ink before the first letter (rare: an extra entry flourish)
        val firstStart = a.letters.firstOrNull { it.status != LetterStatus.MISSING }?.start ?: 0
        if (firstStart > 0) splitByStrokes(ink, 0, firstStart).forEach { p -> add(p, newStroke = true, bridgeFrom = null) }

        var cursor = 0.0
        for (l in a.letters) {
            val vs = library.variants(l.char.toString())
            if (needsFix(l) && vs.isNotEmpty()) {
                val t = vs.first()
                val oldWidth = if (l.status == LetterStatus.MISSING) 0.0 else Shape.width(ink.segment(l.start, l.end))
                val start = if (paths.isEmpty()) cursor else paths.last().last().x + 0.02
                val placed = t.points.map { Vec(it.x - t.entry.x + start, it.y) }
                add(placed, newStroke = false, bridgeFrom = t.entryDir)
                if (l.status == LetterStatus.MISSING) {
                    // a flubbed letter keeps its own dot or cross; a missing one needs one made
                    newMarks.addAll(if (t.marks.isNotEmpty()) t.marks.map { m -> m.map { Vec(it.x - t.entry.x + start, it.y) } } else marks(l.char, placed))
                }
                lastDir = t.exitDir
                dx += placed.maxOf { it.x } - start - oldWidth
                cursor = placed.maxOf { it.x }
                remade.add(l)
            } else if (l.status != LetterStatus.MISSING) {
                val pieces = splitByStrokes(ink, l.start, l.end).map { p -> p.map { Vec(it.x + dx, it.y) } }
                pieces.forEachIndexed { i, p ->
                    val penLift = i > 0 || ink.strokeStart.getOrElse(l.start) { false }
                    add(p, newStroke = penLift, bridgeFrom = if (i == 0 && remade.lastOrNull() != null) directionAt(p, 0, 0.2) else null)
                }
                paths.lastOrNull()?.let { if (it.size >= 2) lastDir = directionAt(it, it.lastIndex, 0.2) }
                cursor = paths.lastOrNull()?.maxOf { it.x } ?: cursor
            }
        }
        // trailing ink after the last letter (exit flourish)
        val lastEnd = a.letters.lastOrNull { it.status != LetterStatus.MISSING }?.end ?: ink.size
        if (lastEnd < ink.size) splitByStrokes(ink, lastEnd, ink.size).forEach { p -> add(p.map { Vec(it.x + dx, it.y) }, false, null) }

        return Repair((paths + newMarks).map { p -> p.map { ink.toPage(it) } }, remade)
    }

    /** The normalized points between two cuts, split where the pen was lifted. */
    private fun splitByStrokes(ink: WordInk, a: Int, b: Int): List<List<Vec>> {
        val seg = ink.segment(a, b)
        val out = ArrayList<MutableList<Vec>>()
        seg.forEachIndexed { k, v ->
            val i = a + k
            if (out.isEmpty() || (k > 0 && ink.strokeStart[i])) out.add(ArrayList())
            out.last().add(v)
        }
        return out.filter { it.size >= 1 }
    }

    /** Places normalized paths on the page with a given baseline, x-height and slant. */
    fun toPage(paths: List<List<Vec>>, originX: Double, baseline: Line, xHeight: Double, slantTan: Double): List<List<Vec>> =
        paths.map { Shape.place(it, originX, baseline, xHeight, slantTan) }
}
