package dev.voidfemme.hone.core

import java.util.Locale

/**
 * A whole word as you wrote it, normalized like letters (x-heights, baseline at
 * y = 0, upright, x from 0), one path per pen-down. Whole words keep things
 * letters can't: your joins, ligatures and shortcuts in words you write often.
 */
data class WordSample(
    val text: String, val strokes: List<List<Vec>>, val source: String = "", val synthetic: Boolean = false,
    /** What its letters know it by ([LetterSample.of]); "" for one from before they did. */
    val id: String = "",
    /** Which of its marks are which letter; null when that was never kept. */
    val cut: WordCut? = null,
)

/** Your average of a word, from samples written with the same number of pen lifts. */
data class WordTemplate(val text: String, val strokes: List<List<Vec>>, val count: Int)

/** Bumped whenever how word averages are worked out changes, so older kept ones aren't used. */
private const val AVERAGE_FORMAT = 2

/** How far a sample's height may be from the usual one before it was surely measured wrong. */
private const val ODD_SIZE = 1.5

class WordLibrary {
    private val samples = ArrayList<WordSample>()
    private val cache = HashMap<String, WordTemplate?>()

    var maxPerWord = 30
    /** Spacing of stored points along each stroke, in x-heights. */
    val spacing = 0.06

    val size get() = samples.size
    val words: Set<String> get() = samples.mapTo(sortedSetOf()) { it.text }
    fun samples(text: String): List<WordSample> = byText()[text]?.toList() ?: emptyList()

    /** Samples by word, in the order of [samples]; thrown away when anything changes other than an add. */
    private var index: HashMap<String, ArrayList<WordSample>>? = null
    private fun byText() = index ?: HashMap<String, ArrayList<WordSample>>().also { m -> for (s in samples) m.getOrPut(s.text) { ArrayList() }.add(s); index = m }

    fun add(s: WordSample): Boolean = store(s, resampled = false)

    /** [resampled]: points are already at [spacing] (loading from disk), so don't resample again. */
    private fun store(s: WordSample, resampled: Boolean): Boolean {
        if (s.synthetic || !isForm(s.text) || s.strokes.isEmpty() || s.strokes.any { it.size < 2 }) return false
        val kept = if (resampled) s else spaced(s)
        // the same ink again with marks written later: in place of the one without (see [LetterLibrary.add])
        if (!resampled && s.source.isNotEmpty()) {
            val i = samples.indexOfFirst { o -> o.text == s.text && o.source == s.source && o.strokes.size < kept.strokes.size && o.strokes.indices.all { samePath(o.strokes[it], kept.strokes[it]) } }
            if (i >= 0) { samples[i] = kept; index = null; changed(s.text); return true }
        }
        val mine = byText().getOrPut(s.text) { ArrayList() }
        samples.add(kept); mine.add(kept)
        if (mine.size > maxPerWord) { samples.remove(mine.first()); index = null }
        changed(s.text)
        return true
    }

    private fun spaced(s: WordSample): WordSample {
        val now = s.strokes.map { resampleSpacing(it, spacing) }
        return s.copy(strokes = now, cut = s.cut?.takeIf { it.fits(s.strokes) }?.spaced(s.strokes, now))
    }

    /** [new] in the place of [old] (found by identity), or added when that isn't here. What is kept of it, or null when it can't be. */
    fun put(old: WordSample, new: WordSample): WordSample? {
        if (new.synthetic || !isForm(new.text) || new.strokes.isEmpty() || new.strokes.any { it.size < 2 }) return null
        val i = samples.indexOfFirst { it === old }
        if (i < 0) return if (add(new)) samples.last { it.id == new.id } else null
        // its points are spaced already
        samples[i] = new; index = null; changed(old.text); changed(new.text)
        return new
    }

    private val versions = HashMap<String, Int>()
    private fun changed(text: String) { cache.remove(text); versions[text] = (versions[text] ?: 0) + 1; version++ }

    /** Changes each time [text]'s samples do, so what's worked out from them can be kept until then. */
    fun version(text: String): Int = versions[text] ?: 0

    /** Changes each time any word's samples do. */
    var version: Int = 0
        private set

    fun remove(predicate: (WordSample) -> Boolean) {
        // each by itself: two samples that happen to be equal are still two
        val gone = ArrayList<WordSample>()
        samples.removeAll { s -> predicate(s).also { if (it) gone.add(s) } }
        index = null
        gone.forEach { changed(it.text) }
    }

    /**
     * Your average of [text], or null with fewer than [minSamples] samples.
     * Only samples with the most common stroke count are averaged, so a version
     * with an extra pen lift doesn't get blended into the others.
     */
    fun template(text: String, minSamples: Int = 2): WordTemplate? {
        val st = store
        val t = if (st == null) cache.getOrPut(text) { average(text) } else {
            // kept in the bounded cache only (not [cache]), so memory stays within its cap
            val group = group(text) ?: return null
            val key = keys[text]?.takeIf { it.first == version(text) }?.second
                ?: AnalysisCache.Hasher("wordavg", AVERAGE_FORMAT).str(text).also { h -> h.int(group.size); h.int((usualHeight(text) * 1000).toInt()); for (s in group) h.paths(s.strokes) }.key()
                    .also { keys[text] = version(text) to it }
            st.get(key, TemplateCodec) { average(text)!! }
        }
        return t?.takeIf { it.count >= minSamples }
    }

    /** The samples [text] is averaged from: those with the most common stroke count. */
    private fun group(text: String): List<WordSample>? = samples(text).groupBy { it.strokes.size }.maxByOrNull { it.value.size }?.value

    private fun average(text: String): WordTemplate? {
        val group = group(text)?.let { evenSizes(it, usualHeight(text)) } ?: return null
        val leader = group.minBy { a -> group.sumOf { b -> distance(a, b) } }
        val strokes = leader.strokes.indices.map { k -> averageStroke(leader.strokes[k], group.map { it.strokes[k] }) }
        return WordTemplate(text, strokes, group.size)
    }

    /**
     * Where worked-out averages are kept between runs (see [AnalysisCache]); null keeps them
     * all in memory until the word changes, as before. The key is the samples averaged, in order.
     */
    var store: AnalysisCache? = null
    private val keys = HashMap<String, Pair<Int, String>>()

    private object TemplateCodec : AnalysisCache.Codec<WordTemplate> {
        override fun write(v: WordTemplate, out: java.io.DataOutputStream) { out.writeUTF(v.text); AnalysisCache.writePaths(out, v.strokes); out.writeInt(v.count) }
        override fun read(inp: java.io.DataInputStream) = WordTemplate(inp.readUTF(), AnalysisCache.readPaths(inp), inp.readInt())
    }

    /** [these] samples (by identity) kept under [text] instead: for a word that was filed under the wrong text. */
    fun relabel(these: List<WordSample>, text: String, /** Its marks are the same letters' places there. */ keepCut: Boolean = false): Int {
        val group = these.filter { s -> samples.any { it === s } && s.text != text }
        if (group.isEmpty() || !isForm(text)) return 0
        remove { s -> group.any { it === s } }
        var n = 0
        for (s in group) if (store(if (keepCut) s.copy(text = text) else s.copy(text = text, id = "", cut = null), resampled = true)) n++
        return n
    }

    /**
     * One of your actual writings of [text] picked at random (not the average of them),
     * or null with fewer than [minSamples]. Only ones with the most common stroke count,
     * like [template], so a version with an extra pen lift doesn't turn up by accident.
     */
    fun randomSample(text: String, random: kotlin.random.Random, minSamples: Int = 1): WordSample? {
        val group = samples(text).groupBy { it.strokes.size }.maxByOrNull { it.value.size }?.value ?: return null
        return if (group.size >= minSamples) group[random.nextInt(group.size)] else null
    }

    /** The samples [template] averages (those with its stroke count), for weighing each one's part in it. */
    fun samplesOf(template: WordTemplate): List<WordSample> = samples(template.text).filter { it.strokes.size == template.strokes.size }

    /** Mean DTW distance stroke by stroke; infinite when stroke counts differ. */
    fun distance(a: WordSample, b: WordSample): Double {
        if (a.strokes.size != b.strokes.size) return Double.POSITIVE_INFINITY
        return a.strokes.indices.map { Dtw.distance(a.strokes[it], b.strokes[it]) }.average()
    }

    /**
     * [group] with samples far larger or smaller than the rest brought to the usual height. A
     * word measured wrong when it was kept (one "should" stood four times as tall as the
     * others) otherwise pulled the average, and every word rebuilt from it, out of shape.
     */
    private fun evenSizes(group: List<WordSample>, usual: Double): List<WordSample> {
        if (usual <= 0.0) return group
        return group.map { s ->
            val k = usual / maxOf(tall(s), 1e-3)
            if (k in 1 / ODD_SIZE..ODD_SIZE) s else s.copy(strokes = s.strokes.map { st -> st.map { it * k } })
        }
    }

    private fun tall(s: WordSample) = Box.of(s.strokes.flatten())?.height ?: 0.0

    /** How tall you usually write [text], however many pen lifts it took. */
    private fun usualHeight(text: String): Double = median(samples(text).map { tall(it) })

    private fun averageStroke(leader: List<Vec>, members: List<List<Vec>>): List<Vec> {
        val sx = DoubleArray(leader.size)
        val sy = DoubleArray(leader.size)
        val n = IntArray(leader.size)
        for (m in members) {
            // each writing counts once at every point, however many of its own points fall there
            val x = DoubleArray(leader.size); val y = DoubleArray(leader.size); val c = IntArray(leader.size)
            for ((i, j) in Dtw.path(leader, m)) { x[i] += m[j].x; y[i] += m[j].y; c[i]++ }
            for (i in leader.indices) if (c[i] > 0) { sx[i] += x[i] / c[i]; sy[i] += y[i] / c[i]; n[i]++ }
        }
        return leader.indices.map { Vec(sx[it] / n[it], sy[it] / n[it]) }
    }

    // storage: text \t source \t stroke | stroke, each stroke "x,y;x,y;...", then its id and cut if it has them
    fun toTsv(): String = buildString {
        appendLine("# text\tsource\tx,y;x,y|x,y;... (| between pen lifts)\tid (optional)\twhich marks are which letter (optional)")
        for (s in samples) {
            append(s.text.replace("\t", " ")).append('\t').append(s.source.replace("\t", " ")).append('\t')
            s.strokes.forEachIndexed { k, st -> if (k > 0) append('|'); LetterLibrary.appendPath(this, st) }
            if (s.id.isNotEmpty()) append('\t').append(s.id).append('\t').append(s.cut?.encode().orEmpty())
            append('\n')
        }
    }

    companion object {
        /**
         * Whether [text] can be kept as a whole word. A number can't, nor anything with a digit in
         * it (2nd, 10:30): there is no end of them, so each digit is learned as a letter instead. Nor
         * can one with marks before or after it: "hello," is a hello, and is kept as that ([Forms.bare]).
         * An emoji is one drawing, and can. (voidfemme, 1/1)
         */
        fun isForm(text: String): Boolean = text.isNotBlank() && (Emoji.isEmoji(text) || text.none { it.isDigit() } && bare(text) == text)

        /** Whether [text], as written on a page, teaches a whole word: letters, and the apostrophes and hyphens inside it. So "don't" is a word of its own beside "dont". */
        fun isWord(text: String): Boolean = isForm(text) && text.none { it.isWhitespace() || Letters.isSymbol(it) && it !in "'\u2019\u2018-\u2010" }

        private fun outside(c: Char) = c.isWhitespace() || Letters.isSymbol(c) && Character.getType(c).let { it != Character.NON_SPACING_MARK.toInt() && it != Character.COMBINING_SPACING_MARK.toInt() }
        /** [text] without the punctuation round it; what is inside it (don't) stays. Empty when there is nothing else. */
        fun bare(text: String): String = if (Emoji.isEmoji(text)) text else text.trim { outside(it) }
        /** How many of [text]'s characters stand before the word itself. */
        fun before(text: String): Int = text.takeWhile { outside(it) }.count { !it.isWhitespace() }

        /** Whether [text] is more than one character as people count them, so that it names a word and not a letter. */
        fun isSeveral(text: String): Boolean {
            if (text.length < 2 || Emoji.isEmoji(text)) return false
            val b = java.text.BreakIterator.getCharacterInstance(); b.setText(text); b.first(); b.next()
            return b.next() != java.text.BreakIterator.DONE
        }

        /** The lines of a words.tsv that can't be words, as older versions kept them: numbers, and words with punctuation. [fromTsv] passes them by. */
        fun oddLines(text: String): List<String> = text.lineSequence().filter { l -> !l.startsWith("#") && l.substringBefore('\t').let { it.isNotBlank() && !isForm(it) } }.toList()

        fun fromTsv(text: String): WordLibrary = WordLibrary().also { lib -> for (line in text.lineSequence()) sampleOf(line)?.let { lib.store(it, resampled = true) } }

        /** The sample that one line of a words.tsv holds. */
        fun sampleOf(line: String): WordSample? {
            if (line.isBlank() || line.startsWith("#")) return null
            val f = line.split('\t')
            if (f.size < 3) return null
            val path = f[2]
            val strokes = ArrayList<List<Vec>>(2)
            var from = 0
            while (from <= path.length) {
                val bar = path.indexOf('|', from).let { if (it < 0) path.length else it }
                strokes.add(PathText.parse(path, from, bar, strict = false))
                from = bar + 1
            }
            return WordSample(f[0], strokes, f[1], id = f.getOrNull(3).orEmpty(), cut = f.getOrNull(4)?.let { WordCut.decode(it) }?.takeIf { it.fits(strokes) })
        }

        /**
         * A word as a sample: its main ink, then its dots and crosses ([minor], page
         * coordinates) in the same normalized space, so a rebuilt word keeps them.
         * Single-point dots are doubled so they survive as tiny strokes. With [a], where its
         * letters are in [ink], it also keeps which marks are whose, and can be known by them.
         */
        fun sample(ink: WordInk, text: String, source: String, minor: List<dev.voidfemme.ink.InkStroke> = emptyList(), a: WordAlignment? = null): WordSample {
            val strokes = ArrayList<MutableList<Vec>>()
            ink.norm.forEachIndexed { i, v ->
                if (ink.strokeStart[i] || strokes.isEmpty()) strokes.add(ArrayList())
                strokes.last().add(v)
            }
            val main = strokes.filter { it.size >= 2 }
            val marks = minor.sortedBy { it.points.firstOrNull()?.timeMs ?: 0 }.mapNotNull { s ->
                val pts = s.points.map { ink.normalize(it.vec()) }
                when {
                    pts.isEmpty() -> null
                    pts.size == 1 -> listOf(pts[0], pts[0] + Vec(0.01, 0.0))
                    else -> pts
                }
            }
            val plain = WordSample(text, main + marks, source)
            if (a == null || ink.strokes.size != strokes.size) return plain
            // where each ink stroke went, and when it was written
            val went = HashMap<Long, Int>(); val times = ArrayList<Long>()
            ink.strokes.forEachIndexed { k, s -> if (strokes[k].size >= 2) { went[s.id] = times.size; times.add(s.points.first().timeMs) } }
            minor.sortedBy { it.points.firstOrNull()?.timeMs ?: 0 }.forEach { s -> if (s.points.isNotEmpty()) { went[s.id] = times.size; times.add(s.points.first().timeMs) } }
            val cut = WordCut.of(ink, a, minor, plain.strokes, times.indices.sortedBy { times[it] }) { went[it.id] ?: -1 } ?: return plain
            return plain.copy(id = Forms.newId(), cut = cut)
        }
    }
}
