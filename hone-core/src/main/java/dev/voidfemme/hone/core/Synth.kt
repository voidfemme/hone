package dev.voidfemme.hone.core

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
    fun word(text: String, library: LetterLibrary, words: WordLibrary? = null, variant: (Char) -> Int = { 0 }, vary: kotlin.random.Random? = null): List<List<Vec>>? {
        val paths = ArrayList<List<Vec>>()
        var cursor = 0.0
        for (token in text.split(' ', '\t', '\n').filter { it.isNotEmpty() }) {
            if (paths.isNotEmpty()) cursor += 0.9
            // with variation on, one of your real writings of the word, not their average
            val whole = words?.let { Emoji.drawn(token, it, vary) } ?: words?.let { ws -> inWords(token, library) { if (vary != null) ws.randomSample(it, vary, minSamples = 2)?.strokes else ws.template(it)?.strokes } }
            val made = whole ?: lettersOf(token, library, variant, vary) ?: return null
            val minX = made.flatten().minOf { it.x }
            val shifted = made.map { p -> p.map { Vec(it.x - minX + cursor, it.y) } }
            paths.addAll(shifted)
            cursor = shifted.flatten().maxOf { it.x }
        }
        return paths
    }

    /** [token] as [whole] has it; or, since words are kept without the punctuation round them, its word as [whole] has it between its marks. */
    private fun inWords(token: String, library: LetterLibrary, whole: (String) -> List<List<Vec>>?): List<List<Vec>>? {
        whole(token)?.let { return it }
        val core = WordLibrary.bare(token); if (core.isEmpty() || core == token) return null
        val mid = whole(core) ?: return null; val from = token.indexOf(core)
        val out = ArrayList<List<Vec>>(); var cursor = 0.0
        for (part in listOf(token.substring(0, from), core, token.substring(from + core.length))) {
            if (part.isEmpty()) continue
            val paths = if (part === core) mid else typed(part, library).paths ?: return null
            val x = cursor - paths.minOf { p -> p.minOf { it.x } }
            val set = paths.map { p -> p.map { Vec(it.x + x, it.y) } }; out.addAll(set); cursor = set.maxOf { p -> p.maxOf { it.x } } + 0.12
        }
        return out
    }

    private fun lettersOf(token: String, library: LetterLibrary, variant: (Char) -> Int, vary: kotlin.random.Random? = null): List<List<Vec>>? {
        val paths = ArrayList<MutableList<Vec>>()
        val marks = ArrayList<List<Vec>>()   // dots and crosses, added after the main ink
        var cursor = 0.0
        var prev: Char? = null
        var prevTemplate: Template? = null
        for (c in token) {
            val vs = library.shapes(c.toString())
            if (vs.isEmpty()) return null
            val t = if (vary != null) varied(pick(vs, vary), vary) else vs[variant(c).coerceIn(0, vs.lastIndex)]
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
     * One of your forms of a letter, chosen at random and weighted by how often you write
     * each, so a letter you write two ways comes out both ways instead of always the first.
     */
    fun pick(variants: List<Template>, random: kotlin.random.Random): Template {
        if (variants.size == 1) return variants[0]
        var r = random.nextDouble() * variants.sumOf { it.count.coerceAtLeast(1) }
        for (v in variants) { r -= v.count.coerceAtLeast(1); if (r < 0) return v }
        return variants.last()
    }

    /**
     * A slightly different take on [t]: a little bigger or smaller, a little more or less
     * slanted, as no two real writings of a letter are the same. Marks are left as they are.
     * Changes stay within a few percent, so letters still join up and read the same.
     */
    fun varied(t: Template, random: kotlin.random.Random, amount: Double = 1.0): Template {
        val size = 1 + (random.nextDouble() - 0.5) * 0.10 * amount
        val lean = (random.nextDouble() - 0.5) * 0.12 * amount
        val pts = t.points.map { Vec(it.x * size - it.y * size * lean, it.y * size) }
        return t.copy(points = pts)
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

    /**
     * A punctuation mark for wrapping words ("(", "»", a quote mark), in normalized space:
     * yours from the library when you've written it in Samples, else a plain one. Null
     * for a mark there's no plain version of.
     */
    fun glyph(ch: String, library: LetterLibrary?): List<List<Vec>>? =
        library?.let { lib -> runCatching { word(ch, lib) }.getOrNull()?.takeIf { it.isNotEmpty() } } ?: plainGlyph(ch)

    /** Plain marks for wrapping words, built from curves and lines (normalized: baseline 0, up is negative). */
    fun plainGlyph(ch: String): List<List<Vec>>? {
        fun arc(x0: Double, xMid: Double) = (0..12).map { k ->
            val t = k / 12.0
            val y = -1.75 + 2.4 * t
            Vec(x0 + (xMid - x0) * 4 * t * (1 - t), y)
        }
        fun tick(x: Double) = listOf(Vec(x + 0.06, -1.7), Vec(x, -1.3))
        return when (ch) {
            "(" -> listOf(arc(0.35, 0.0))
            ")" -> listOf(arc(0.0, 0.35))
            "[" -> listOf(listOf(Vec(0.32, -1.75), Vec(0.05, -1.75), Vec(0.05, 0.65), Vec(0.32, 0.65)))
            "]" -> listOf(listOf(Vec(0.0, -1.75), Vec(0.27, -1.75), Vec(0.27, 0.65), Vec(0.0, 0.65)))
            "\"", "“", "”" -> listOf(tick(0.0), tick(0.22))
            "'", "‘", "’" -> listOf(tick(0.0))
            "«" -> listOf(listOf(Vec(0.25, -0.85), Vec(0.0, -0.5), Vec(0.25, -0.15)), listOf(Vec(0.5, -0.85), Vec(0.25, -0.5), Vec(0.5, -0.15)))
            "»" -> listOf(listOf(Vec(0.0, -0.85), Vec(0.25, -0.5), Vec(0.0, -0.15)), listOf(Vec(0.25, -0.85), Vec(0.5, -0.5), Vec(0.25, -0.15)))
            else -> PLAIN[ch]
        }
    }

    private fun ellipse(cx: Double, cy: Double, rx: Double, ry: Double, from: Double = -Math.PI / 2, to: Double = 1.5 * Math.PI, n: Int = 18) =
        (0..n).map { k -> val a = from + (to - from) * k / n; Vec(cx + rx * kotlin.math.cos(a), cy + ry * kotlin.math.sin(a)) }
    private fun pts(vararg v: Double) = (v.indices step 2).map { Vec(v[it], v[it + 1]) }
    private fun dot(x: Double, y: Double) = listOf(Vec(x, y), Vec(x + 0.04, y + 0.03))

    /** Plain digits and punctuation (as tall as capitals), for marks your library doesn't have yet. */
    private val PLAIN: Map<String, List<List<Vec>>> = mapOf(
        "0" to listOf(ellipse(0.32, -0.78, 0.3, 0.78)),
        "1" to listOf(pts(0.05, -1.25, 0.3, -1.56, 0.3, 0.0)),
        "2" to listOf(ellipse(0.32, -1.15, 0.3, 0.38, Math.PI * 1.05, Math.PI * 2.25, 10) + pts(0.02, 0.0, 0.66, 0.0)),
        "3" to listOf(ellipse(0.3, -1.17, 0.27, 0.36, Math.PI * 1.1, Math.PI * 2.5, 10) + ellipse(0.3, -0.42, 0.32, 0.42, -Math.PI * 0.5, Math.PI * 0.9, 12)),
        "4" to listOf(pts(0.48, 0.0, 0.48, -1.56, 0.0, -0.48, 0.68, -0.48)),
        "5" to listOf(pts(0.6, -1.56, 0.14, -1.56, 0.08, -0.9) + ellipse(0.3, -0.45, 0.32, 0.45, -Math.PI * 0.8, Math.PI * 0.9, 12)),
        "6" to listOf(pts(0.55, -1.56, 0.25, -1.1, 0.06, -0.5) + ellipse(0.33, -0.42, 0.28, 0.42, Math.PI, Math.PI * 3.0, 16)),
        "7" to listOf(pts(0.02, -1.56, 0.65, -1.56, 0.22, 0.0)),
        "8" to listOf(ellipse(0.32, -1.18, 0.24, 0.38, Math.PI * 0.5, Math.PI * 2.5, 14) + ellipse(0.32, -0.4, 0.3, 0.4, -Math.PI * 0.5, Math.PI * 1.5, 14)),
        "9" to listOf(ellipse(0.3, -1.12, 0.28, 0.42, 0.0, Math.PI * 2.0, 16) + pts(0.58, -1.12, 0.5, 0.0)),
        "." to listOf(dot(0.05, -0.04)),
        "," to listOf(pts(0.1, -0.08, 0.06, 0.25)),
        ":" to listOf(dot(0.05, -0.85), dot(0.05, -0.04)),
        ";" to listOf(dot(0.07, -0.85), pts(0.1, -0.08, 0.06, 0.25)),
        "-" to listOf(pts(0.0, -0.5, 0.45, -0.5)),
        "–" to listOf(pts(0.0, -0.5, 0.7, -0.5)),
        "—" to listOf(pts(0.0, -0.5, 1.2, -0.5)),
        "!" to listOf(pts(0.1, -1.56, 0.07, -0.45), dot(0.06, -0.04)),
        "?" to listOf(ellipse(0.3, -1.15, 0.28, 0.38, Math.PI * 1.1, Math.PI * 2.4, 10) + pts(0.3, -0.42), dot(0.3, -0.04)),
        "/" to listOf(pts(0.0, 0.1, 0.55, -1.6)),
        "+" to listOf(pts(0.0, -0.55, 0.6, -0.55), pts(0.3, -0.85, 0.3, -0.25)),
        "=" to listOf(pts(0.0, -0.7, 0.6, -0.7), pts(0.0, -0.4, 0.6, -0.4)),
        "%" to listOf(pts(0.0, 0.0, 0.7, -1.56), ellipse(0.12, -1.3, 0.1, 0.18, n = 10), ellipse(0.58, -0.25, 0.1, 0.18, n = 10)),
        "&" to listOf(pts(0.65, 0.0, 0.15, -1.15) + ellipse(0.3, -1.25, 0.16, 0.3, Math.PI * 0.8, Math.PI * 2.2, 8) + pts(0.05, -0.35, 0.25, 0.0, 0.55, -0.45)),
        "#" to listOf(pts(0.2, -1.3, 0.12, 0.0), pts(0.52, -1.3, 0.44, 0.0), pts(0.0, -0.9, 0.68, -0.9), pts(0.0, -0.4, 0.66, -0.4)),
    )

    /** Writings of a word needed before typing uses your whole word rather than its letters (fewer averaged badly). */
    const val WHOLE_WORD_MIN = 5

    /** Examples of a capital needed before typing draws it: with fewer, its form isn't steady yet. */
    const val CAPITAL_MIN = 3

    /**
     * The letter [c] is drawn as: a capital you have fewer than [CAPITAL_MIN] examples of
     * is drawn as its lowercase, since capitals are rare in writing. Anything else, or a
     * capital whose lowercase you haven't written either, as itself.
     */
    fun drawnAs(c: Char, library: LetterLibrary): Char {
        val low = c.lowercaseChar()
        if (low == c || library.shapes(low.toString()).isEmpty()) return c
        val examples = (library.lookAlikes(c.toString()) + c.toString()).sumOf { library.samples(it).size }
        return if (examples >= CAPITAL_MIN) c else low
    }

    /** A typed word in your hand: its pen-down paths (normalized), or the letters your library doesn't have. */
    class Typed(val paths: List<List<Vec>>?, val missing: Set<Char>)

    /**
     * [token] (one word, no spaces) in your handwriting: a whole word you've written often
     * enough, else letter by letter from your forms (and look-alikes'); digits and
     * punctuation you haven't written in Samples come out plain, and a capital with too few
     * examples is drawn in lowercase ([drawnAs]). Letters you've never written are listed in [Typed.missing] instead.
     */
    fun typed(token: String, library: LetterLibrary, words: WordLibrary? = null, vary: kotlin.random.Random? = null, glyphs: GlyphSource? = null): Typed {
        // a whole word of yours only when it's been averaged from enough writings to be steady
        // (with [vary], one real writing of it, chosen at random, rather than their average)
        // (an emoji is never put together from letters: one drawing of yours is enough)
        val whole = words?.let { Emoji.drawn(token, it, vary) } ?: words?.let { ws -> inWords(token, library) { if (vary != null) ws.randomSample(it, vary, minSamples = WHOLE_WORD_MIN)?.strokes else ws.template(it, minSamples = WHOLE_WORD_MIN)?.strokes } }
        whole?.let { return Typed(it, emptySet()) }
        val paths = ArrayList<MutableList<Vec>>()
        val marks = ArrayList<List<Vec>>()
        val missing = LinkedHashSet<Char>()
        var cursor = 0.0
        var prev: Char? = null
        var prevTemplate: Template? = null
        for (ch in token) {
            val c = drawnAs(ch, library)
            val vs = library.shapes(c.toString())
            if (vs.isEmpty()) {
                // a letter you haven't written: a font's, if there is one, else it's missing
                val plain = plainGlyph(c.toString()) ?: glyphs?.invoke(c)?.paths?.takeIf { it.isNotEmpty() }
                if (plain == null) { if (!c.isWhitespace()) missing.add(c); continue }
                val start = if (paths.isEmpty() && marks.isEmpty()) cursor else cursor + 0.12
                val minX = plain.flatten().minOf { it.x }
                val placed = plain.map { p -> p.map { Vec(it.x - minX + start, it.y) }.toMutableList() }
                paths.addAll(placed)
                cursor = placed.flatten().maxOf { it.x }
                prev = null; prevTemplate = null
                continue
            }
            val t = if (vary != null) varied(pick(vs, vary), vary) else vs[0]
            val join = if (prev == null) Letters.Join.LIFT else Letters.join(prev, c)
            // a letter whose ink reaches back left of where it starts (p's stem, j's hook)
            // is moved on so it doesn't land on the letter before
            val reach = t.entry.x - t.points.minOf { it.x }
            val start = if (prevTemplate == null) (if (paths.isEmpty()) cursor + reach else cursor + 0.12 + reach)
                else cursor + 0.04 + maxOf(0.0, reach - 0.12)
            val placed = t.points.map { Vec(it.x - t.entry.x + start, it.y) }
            if (join == Letters.Join.LIFT || paths.isEmpty() || prevTemplate == null) {
                paths.add(placed.toMutableList())
            } else {
                val last = paths.last()
                val bridge = join(last.last(), prevTemplate.exitDir, placed.first(), t.entryDir)
                last.addAll(bridge.drop(1))
                last.addAll(placed.drop(1))
            }
            marks.addAll(if (t.marks.isNotEmpty()) t.marks.map { m -> m.map { Vec(it.x - t.entry.x + start, it.y) } } else marks(c, placed))
            cursor = placed.maxOf { it.x }
            prev = c; prevTemplate = t
        }
        if (missing.isNotEmpty() || paths.isEmpty()) return Typed(null, missing)
        return Typed(paths + marks, emptySet())
    }

    /** One character of a typeface as pen paths (normalized: baseline 0, a letter's height 1, up negative), and how far the next one starts. */
    class Glyph(val paths: List<List<Vec>>, val advance: Double)
    /** Where a typeface's characters come from (the device's fonts, on Android). */
    fun interface GlyphSource {
        fun invoke(c: Char): Glyph?
        /** A whole word as the typeface lays it out (kerning); null: put it together letter by letter. */
        fun word(token: String): Glyph? = null
        /** The typeface's space, in x-heights. */
        fun space(): Double = 0.5
    }

    /** [token] set in a typeface rather than your hand: its characters one after another. Null if a character has no glyph. */
    fun fontWord(token: String, glyphs: GlyphSource): Typed {
        glyphs.word(token)?.let { return Typed(it.paths, emptySet()) }
        val paths = ArrayList<List<Vec>>()
        var x = 0.0
        val missing = LinkedHashSet<Char>()
        for (c in token) {
            val g = glyphs.invoke(c)
            if (g == null) { missing.add(c); continue }
            for (p in g.paths) paths.add(p.map { Vec(it.x + x, it.y) })
            x += g.advance
        }
        if (missing.isNotEmpty() || paths.isEmpty()) return Typed(null, missing)
        return Typed(paths, emptySet())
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
        val fixable = a.letters.filter { needsFix(it) && library.shapes(it.char.toString()).isNotEmpty() }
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
            val vs = library.shapes(l.char.toString())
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
