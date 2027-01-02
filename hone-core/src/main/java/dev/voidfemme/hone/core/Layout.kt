package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.max

/** Stroke tags the handwriting code reads and writes. */
object Tags {
    /** "doodle" (pen set to doodle, or marked by hand) or "text" (marked by hand). */
    const val KIND = "kind"
    const val DOODLE = "doodle"
    const val TEXT = "text"
    /** "1" on ink the app made up (repairs, rebuilt words). Never learned from. */
    const val SYNTHETIC = "synthetic"
    /**
     * "1" on a stroke that starts a new word, however close it sits to the one before
     * (words that touch or overlap). Set when ML Kit reads two words in what looked
     * like one, or when you type two words for it.
     */
    const val BREAK = "brk"
    /** "1" on the ink of a line's mark (see [MarginMarks]). */
    const val MARK = "mark"
    /** How words flow around a drawing in the document: one of [Wrap]'s tags. */
    const val WRAP = "wrap"
    /** A drawing's size in the document, as a multiple of its natural size ("1.25"). */
    const val SCALE = "scale"
    /** [KIND] of a line the layout draws for formatting, not ink you wrote (see [DECO]). */
    const val DECOR = "decor"
    /** On a [DECOR] stroke: "underline", "strike", "highlight", "link", "rule" or "quote". */
    const val DECO = "deco"
    /** A colour a stroke keeps whatever the theme (ARGB, as a number): ink you coloured, a highlight. */
    const val INK = "ink"
    /** A colour of the theme's that a stroke has, by its name there ("labels"): it changes with the theme. [INK] goes before it. */
    const val TINT = "tint"
    /** [KIND] of a picture's frame: a rectangle the picture is drawn into (older builds show just the frame). */
    const val PICTURE = "picture"
    /** [KIND] of a filled shape in a drawing: its points are its edge, not a line (see [Fills]; older builds show just the edge). */
    const val FILL = "fill"
    /** On a picture's frame: its file, in the app's images folder. */
    const val IMAGE = "image"
    /** [KIND] of the lines of a table you drew (see [Tables], [DocTable]): ink, not a doodle. */
    const val TABLE = "table"
    /** "1" on ink made from what you typed (it's [SYNTHETIC] too). */
    const val TYPED = "typed"
    /** On typed ink set in a typeface rather than your hand: its name ("serif", "sans", "mono", "cursive"); retyping keeps it. */
    const val FONT = "font"
    /** "1" on a list number or bullet the app added when you started a new item. */
    const val AUTO_MARKER = "autoMarker"
}

fun InkStroke.isDoodle() = tags[Tags.KIND] == Tags.DOODLE
fun InkStroke.isMarkedText() = tags[Tags.KIND] == Tags.TEXT
fun InkStroke.isSynthetic() = tags[Tags.SYNTHETIC] == "1"

/** The strokes that have any ink: one with no points has no place, and whoever asks where it begins has nothing to go by. */
fun List<InkStroke>.inked(): List<InkStroke> = if (none { it.points.isEmpty() }) this else filter { it.points.isNotEmpty() }

/** One word: its main strokes in time order, plus dots and crosses that belong to it. */
class WordGroup(main: List<InkStroke>, minor: List<InkStroke>) {
    val main: List<InkStroke> = main.inked()
    val minor: List<InkStroke> = minor.inked()
    val strokes: List<InkStroke> get() = main + minor
    val ids: Set<Long> = (main + minor).mapTo(HashSet()) { it.id }
    /** Of no ink at all: a spot in the corner, rather than a page that can't be opened for one empty stroke. */
    val box: Box = Box.of(strokes.flatMap { it.points.vecs() }) ?: Box(0.0, 0.0, 0.0, 0.0)
    /** Stable key for storing things about this word (its recognized text, say). */
    val key: String = ids.sorted().joinToString(",")
}

class TextLine(val words: List<WordGroup>, val metrics: LineMetrics) {
    val box: Box = words.map { it.box }.reduce { a, b -> a.union(b) }
}

/**
 * A page split into lines and words, plus what was left alone:
 * doodles, and anything too unusual to be sure it's writing.
 */
class PageLayout(val lines: List<TextLine>, val doodles: List<InkStroke>, val unsure: List<InkStroke>) {
    /** Words in reading order: lines top to bottom, words left to right. */
    val words: List<WordGroup> get() = lines.flatMap { it.words }

    fun lineOf(word: WordGroup): TextLine? = lines.firstOrNull { word in it.words }
    fun wordOf(strokeId: Long): WordGroup? = words.firstOrNull { strokeId in it.ids }
}

data class LayoutParams(
    /** Strokes taller than this many "units" are treated as unsure (probably drawings). */
    val doodleHeight: Double = 4.0,
    /** Gap between strokes that starts a new word, in x-heights. */
    val wordGap: Double = 0.85,
    /**
     * The least the size unit can be, px: about 0.7 of the size you write (x-height). A
     * piece made mostly of dots and crosses (late ones waiting with one word) has a tiny
     * median stroke, and every mark then looked like a letter of its own, a stray ".".
     */
    val minUnit: Double = 0.0,
    /** Marks floating just over a line (quotes, a 5's flag) join it ([Layout.liftMarks]); off only to compare with before. */
    val liftMarks: Boolean = true,
)

object Layout {

    fun analyze(strokes: List<InkStroke>, params: LayoutParams = LayoutParams()): PageLayout {
        val doodles = strokes.filter { it.isDoodle() }
        val rest = strokes.filter { !it.isDoodle() && it.points.isNotEmpty() }
        if (rest.isEmpty()) return PageLayout(emptyList(), doodles, emptyList())

        val boxes = rest.associateWith { Box.of(it.points.vecs())!! }
        val unit = max(sizeUnit(boxes.values.toList()), params.minUnit)

        val unsure = ArrayList<InkStroke>()
        val main = ArrayList<InkStroke>()
        val minor = ArrayList<InkStroke>()
        for (s in rest) {
            val b = boxes.getValue(s)
            when {
                !s.isMarkedText() && b.height > params.doodleHeight * unit && !wordLike(s, b, unit) -> unsure.add(s)
                isMinor(b, unit) -> minor.add(s)   // dots, t-crosses, dashes
                else -> main.add(s)
            }
        }
        // nothing but small marks, and one of them more than a dot (a lone dash, a bullet's "-",
        // a ":" written after a pause): they are writing, not a drawing with no line to sit on
        if (main.isEmpty() && minor.isNotEmpty()) { main.addAll(minor); minor.clear() }

        // ---- lines: find bands of ink by height, then give each stroke to its nearest band
        val core = main.associateWith { median(it.points.map { p -> p.y.toDouble() }) }
        val lifted = HashSet<InkStroke>()
        val groups = findLines(main, core, unit).let { if (params.liftMarks) liftMarks(it, boxes, unit, lifted) else it }

        // ---- dots and crosses join the line they sit above (or within)
        val lineMinors = groups.map { ArrayList<InkStroke>() }
        for (m in minor) {
            val c = boxes.getValue(m)
            var best = -1
            var bestD = Double.MAX_VALUE
            groups.forEachIndexed { gi, g ->
                val gb = g.map { boxes.getValue(it) }.reduce { a, b -> a.union(b) }
                if (c.centerX < gb.minX - unit || c.centerX > gb.maxX + unit) return@forEachIndexed
                val coreY = median(g.map { core.getValue(it) })
                val dy = c.centerY - coreY
                // dots sit above the line they belong to, so distance upward counts less
                val d = if (dy < 0) -dy * 0.6 else dy * 1.4
                if (d < bestD) { bestD = d; best = gi }
            }
            if (best >= 0 && bestD < 2.5 * unit) lineMinors[best].add(m) else unsure.add(m)
        }

        // ---- per line: metrics, then marks written as their own strokes, then words
        val lines = groups.mapIndexed { gi, g ->
            // marks lifted onto this line ([liftMarks]) don't count towards its size or baseline
            val own = g.filter { it !in lifted }.ifEmpty { g }
            var metrics = Metrics.estimate(own.map { it.points.vecs() }, unit)
            val (marks, body) = g.partition { isMark(it, metrics) }
            val letters = if (body.isEmpty()) g else body
            if (marks.isNotEmpty() && body.isNotEmpty()) {
                val measured = letters.filter { it !in lifted }.ifEmpty { letters }
                metrics = Metrics.estimate(measured.map { it.points.vecs() }, unit)   // measured without the marks
            }
            val minors = lineMinors[gi] + if (body.isEmpty()) emptyList() else marks
            TextLine(splitWords(letters, minors, boxes, metrics, params), metrics)
        }.sortedBy { it.metrics.baseline.y(it.box.centerX) }

        return PageLayout(lines, doodles, unsure)
    }

    /**
     * A stroke taller than letters usually are that is still writing: joined-up letters
     * with a loop above and below in one stroke (an "f", "fly", "gh"), which reached 4 to 5
     * x-heights in your writing and went in as a drawing. Most of its ink runs along one
     * band the height of small letters, and it runs across, not up: a drawn circle, box or
     * upright line spreads its ink over its whole height. Very tall strokes stay drawings.
     */
    fun wordLike(s: InkStroke, b: Box, unit: Double): Boolean {
        if (b.height > 7.0 * unit || b.width < 1.2 * unit) return false
        val pts = resampleSpacing(s.points.vecs(), unit * 0.05)
        if (pts.size < 8) return false
        val mid = median(pts.map { it.y })
        val inBand = pts.count { kotlin.math.abs(it.y - mid) <= 0.8 * unit }
        return inBand >= 0.45 * pts.size
    }

    /**
     * Quotation marks, a 5's flag, accents: short strokes written over a line can make a
     * thin band of their own in the profile, and that band became a line of its own, put
     * in before the words it sits over (the quotes of "Type a width" went in as `" "`
     * ahead of all three words). A band of nothing but a few such marks, sitting just
     * above a line of letters (its bottom clear of that line's baseline, and no higher
     * than two of its letters above it, or reaching down past the top of its tallest
     * letters), joins that line. The strokes that moved are
     * added to [lifted].
     */
    internal fun liftMarks(
        groups: List<MutableList<InkStroke>>, boxes: Map<InkStroke, Box>, unit: Double, lifted: MutableSet<InkStroke>,
    ): List<MutableList<InkStroke>> {
        if (groups.size < 2) return groups
        val out = groups.map { ArrayList(it) }
        val metrics = out.map { g -> Metrics.estimate(g.map { it.points.vecs() }, unit) }
        for (gi in out.indices) {
            val g = out[gi]
            if (g.isEmpty() || g.size > 10) continue
            val gb = g.map { boxes.getValue(it) }.reduce { a, b -> a.union(b) }
            var best = -1
            var bestRise = Double.MAX_VALUE
            for (li in out.indices) {
                val l = out[li]
                if (li == gi || l.isEmpty() || l.any { it in lifted }) continue
                val m = metrics[li]
                val u = m.xHeight
                if (u <= 0) continue
                // a line of letters: something on it as tall as a letter
                if (l.none { boxes.getValue(it).height >= 0.6 * u }) continue
                // marks: short, and none spanning more than a letter's height
                if (g.any { s -> boxes.getValue(s).let { it.height > 1.3 * u || it.width > 3.0 * u } } || gb.height > 1.5 * u) continue
                val lb = l.map { boxes.getValue(it) }.reduce { a, b -> a.union(b) }
                if (gb.maxX < lb.minX - 2 * u || gb.minX > lb.maxX + 2 * u) continue
                // how far the marks' bottom sits above that line's baseline: clear of it, not a line higher
                val rise = m.baseline.y(gb.centerX) - gb.maxY
                // or, where one long stroke leaves the baseline unsure (a capital, joined-up letters):
                // the marks reach down past the top of its tallest letters, and stay above their middle
                val mid = median(l.flatMap { st -> st.points.map { it.y.toDouble() } })
                val within = gb.maxY >= lb.minY - 0.5 * u && gb.maxY <= mid - 0.2 * u
                if (!within && (rise < 0.3 * u || rise > 2.0 * u)) continue
                if (gb.maxY > mid) continue
                if (rise < bestRise) { bestRise = rise; best = li }
            }
            if (best < 0) continue
            out[best].addAll(g)
            lifted.addAll(g)
            g.clear()
        }
        return out.filter { it.isNotEmpty() }
    }

    /**
     * Splits writing into lines with a projection profile: how much ink sits at each
     * height. Each line is a dense band, with quieter gaps between lines (only
     * descenders and ascenders reach into them). Every stroke goes to its nearest band,
     * so a tall letter halfway between two lines can't chain them together. A second
     * pass fits each line's slope and reassigns, so gently tilted lines work too.
     */
    private fun findLines(main: List<InkStroke>, core: Map<InkStroke, Double>, unit: Double): List<MutableList<InkStroke>> {
        if (main.isEmpty()) return emptyList()
        val pts = main.flatMap { s -> resampleSpacing(s.points.vecs(), unit * 0.04) }
        val bin = max(unit * 0.03, 0.5)
        val x0 = pts.minOf { it.x }

        // page tilt: the slope that makes the bands sharpest (most ink in the fewest rows)
        fun profileAt(slope: Double): Pair<DoubleArray, Double> {
            val ys = pts.map { it.y - slope * (it.x - x0) }
            val lo = ys.min()
            val n = ((ys.max() - lo) / bin).toInt() + 1
            val hist = DoubleArray(n)
            for (y in ys) hist[((y - lo) / bin).toInt().coerceIn(0, n - 1)] += 1.0
            return gaussianSmooth(hist, unit * 0.08 / bin) to lo
        }
        val tilt = (-12..12).map { it * 0.01 }.maxBy { slope -> profileAt(slope).first.sumOf { it * it } }
        val (profile, minY) = profileAt(tilt)
        val n = profile.size

        // bands: every local maximum above the noise, however little ink it holds (a line
        // can be one short word), then merged unless a real valley separates them or
        // they're too close together to be two lines
        val top = profile.max()
        var peaks = (0 until n).filter { i ->
            profile[i] >= 0.04 * top && (i == 0 || profile[i] >= profile[i - 1]) && (i == n - 1 || profile[i] > profile[i + 1])
        }
        val closest = 0.7 * unit / bin
        var merged = true
        while (merged && peaks.size > 1) {
            merged = false
            for (k in 0 until peaks.lastIndex) {
                val a = peaks[k]
                val b = peaks[k + 1]
                val valley = (a..b).minOf { profile[it] }
                if (valley >= 0.55 * minOf(profile[a], profile[b]) || b - a < closest) {
                    peaks = peaks.filterIndexed { i, _ -> i != (if (profile[a] >= profile[b]) k + 1 else k) }
                    merged = true
                    break
                }
            }
        }
        val centres = peaks.map { minY + (it + 0.5) * bin }.toMutableList()

        // a short line next to a full one can hide in the profile. Within a real line the
        // strokes' middles sit close together, so a big jump between them inside one band
        // means a second line in it: give that part a band of its own.
        val split = 0.8 * unit
        fun level(s: InkStroke): Double {
            val cx = (s.points.minOf { it.x } + s.points.maxOf { it.x }) / 2.0
            return core.getValue(s) - tilt * (cx - x0)
        }
        val firstPass = main.groupBy { s -> centres.indices.minBy { kotlin.math.abs(level(s) - centres[it]) } }
        for ((_, group) in firstPass) {
            val levels = group.map { level(it) }.sorted()
            var from = 0
            for (i in 1..levels.size) {
                if (i == levels.size || levels[i] - levels[i - 1] > split) {
                    val part = levels.subList(from, i)
                    val mid = part[part.size / 2]
                    if (centres.none { kotlin.math.abs(it - mid) < split / 2 }) centres.add(mid)
                    from = i
                }
            }
        }
        centres.sort()

        // first pass: nearest band by height; then refit each line's slope and reassign
        var lines: List<Line> = centres.map { Line(tilt, it - tilt * x0) }
        var assign: Map<InkStroke, Int> = emptyMap()
        repeat(3) {
            assign = main.associateWith { s ->
                val cx = (s.points.minOf { it.x } + s.points.maxOf { it.x }) / 2.0
                lines.indices.minBy { kotlin.math.abs(core.getValue(s) - lines[it].y(cx)) }
            }
            lines = lines.indices.map { li ->
                val members = main.filter { assign[it] == li }
                if (members.size < 2) lines[li]
                else robustLine(members.map { s -> Vec((s.points.minOf { it.x } + s.points.maxOf { it.x }) / 2.0, core.getValue(s)) })
                    ?.takeIf { kotlin.math.abs(it.slope - tilt) < 0.08 } ?: lines[li]
            }
        }
        return lines.indices.map { li -> main.filter { assign[it] == li }.toMutableList() }.filter { it.isNotEmpty() }
    }

    private fun gaussianSmooth(v: DoubleArray, sigma: Double): DoubleArray {
        if (sigma < 0.5) return v.copyOf()
        val r = (3 * sigma).toInt()
        val kernel = DoubleArray(2 * r + 1) { kotlin.math.exp(-((it - r) * (it - r)) / (2 * sigma * sigma)) }
        return DoubleArray(v.size) { i ->
            var sum = 0.0
            for (k in -r..r) { val j = i + k; if (j in v.indices) sum += v[j] * kernel[k + r] }
            sum
        }
    }

    /** One word's [strokes]: its letters' bodies, and the small ones that are dots and crosses, told apart by size. */
    fun parted(strokes: List<InkStroke>): WordGroup {
        val boxes = strokes.associateWith { Box.of(it.points.vecs())!! }; val unit = sizeUnit(boxes.values.toList())
        val (minor, main) = strokes.partition { s -> isMinor(boxes.getValue(s), unit) }
        return if (main.isEmpty()) WordGroup(minor, emptyList()) else WordGroup(main, minor)
    }

    /** Too small to be a letter's body: a dot, a t's cross, a dash. */
    /** The same of a path in the library's own space, where a letter is 1 tall. */
    fun isMinor(path: List<Vec>) = Box.of(path)?.let { isMinor(it, 1.0) } != false
    private fun isMinor(b: Box, unit: Double) = max(b.width, b.height) < 0.45 * unit || b.height < 0.3 * unit && b.width < 2.0 * unit

    /**
     * A rough letter size: the typical height of the bigger strokes. Dots and crosses
     * are left out first, or a short word with a few marks would seem tiny next to
     * its own letters.
     */
    fun sizeUnit(boxes: List<Box>): Double {
        val h = boxes.map { it.height }.filter { it > 0 }
        if (h.isEmpty()) return 20.0
        val big = percentile(h, 75.0)
        val kept = h.filter { it >= 0.25 * big }
        return max(percentile(kept, 60.0), 1.0)
    }

    /**
     * An i-dot, t-cross or accent written as its own stroke: it floats clear of the
     * baseline and is short top to bottom. Every real letter stroke reaches down to
     * the baseline somewhere, however long a cross sweeps.
     */
    fun isMark(s: InkStroke, m: LineMetrics): Boolean {
        if (s.points.isEmpty()) return false
        val heights = s.points.map { p -> m.baseline.y(p.x.toDouble()) - p.y }   // above baseline is positive
        val lowest = heights.min()
        return lowest > 0.4 * m.xHeight && heights.max() - lowest < 0.7 * m.xHeight
    }

    private fun splitWords(
        main: List<InkStroke>, minor: List<InkStroke>, boxes: Map<InkStroke, Box>,
        m: LineMetrics, params: LayoutParams,
    ): List<WordGroup> {
        val sorted = main.sortedBy { boxes.getValue(it).minX }
        val runs = ArrayList<MutableList<InkStroke>>()
        var right = Double.NEGATIVE_INFINITY
        for (s in sorted) {
            // compare after removing slant, so a leaning stroke doesn't fake an overlap
            val left = deslantedMinX(s, m)
            if (runs.isEmpty() || left - right > params.wordGap * m.xHeight || s.tags[Tags.BREAK] == "1") runs.add(ArrayList())
            runs.last().add(s)
            right = max(right, deslantedMaxX(s, m))
        }
        val minorsFor = runs.map { ArrayList<InkStroke>() }
        // a dot or dash well clear of every word (a dash between words, a lone full stop)
        // is a word of its own, not glued onto whichever word happens to be nearest
        val alone = ArrayList<InkStroke>()
        for (d in minor) {
            val cx = deslantedCenterX(d, m)
            fun gap(r: Int): Double {
                val lo = runs[r].minOf { deslantedMinX(it, m) }
                val hi = runs[r].maxOf { deslantedMaxX(it, m) }
                return if (cx in lo..hi) 0.0 else minOf(abs(cx - lo), abs(cx - hi))
            }
            val i = runs.indices.minByOrNull { gap(it) }
            if (i == null || gap(i) > MINOR_REACH * m.xHeight) alone.add(d) else minorsFor[i].add(d)
        }
        val words = runs.mapIndexed { i, r -> WordGroup(r.sortedBy { it.points.first().timeMs }, minorsFor[i]) } +
            alone.map { WordGroup(listOf(it), emptyList()) }
        return words.sortedBy { it.box.minX }
    }

    /** How far (in x-heights, past either end of a word) a dot or cross can sit and still belong to it. */
    const val MINOR_REACH = 1.2

    private fun deslant(p: Vec, m: LineMetrics) = p.x + (p.y - m.baseline.y(p.x)) * m.slantTan
    private fun deslantedMinX(s: InkStroke, m: LineMetrics) = s.points.minOf { deslant(it.vec(), m) }
    private fun deslantedMaxX(s: InkStroke, m: LineMetrics) = s.points.maxOf { deslant(it.vec(), m) }
    private fun deslantedCenterX(s: InkStroke, m: LineMetrics) =
        (deslantedMinX(s, m) + deslantedMaxX(s, m)) / 2
}
