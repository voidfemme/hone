package dev.voidfemme.hone.core

import java.util.Locale

enum class Script {
    LATIN, CYRILLIC, OTHER;

    companion object {
        fun of(ch: Char): Script = when (Character.UnicodeScript.of(ch.code)) {
            Character.UnicodeScript.LATIN -> LATIN
            Character.UnicodeScript.CYRILLIC -> CYRILLIC
            else -> OTHER
        }

        /** The script most letters of [text] belong to. */
        fun of(text: String): Script =
            text.filter { it.isLetter() }.groupingBy { of(it) }.eachCount().maxByOrNull { it.value }?.key ?: OTHER
    }
}

enum class Form { CURSIVE, PRINT }

/**
 * One letter as you actually wrote it, normalized (see [Shape.normalize]).
 * Only raw ink goes in: synthetic letters are refused, so the library never learns from itself.
 */
data class LetterSample(
    val char: String,
    val form: Form,
    val points: List<Vec>,
    /** You checked it by eye (prompted samples) rather than it being learned silently. */
    val confirmed: Boolean,
    /** Where it came from, e.g. "page-3" or "prompt". */
    val source: String = "",
    val synthetic: Boolean = false,
    /** Dots, crosses and accents of this letter, in the same normalized frame as [points]. */
    val marks: List<List<Vec>> = emptyList(),
    /** The word it was written in ("common"), so you can see whether it was cut out right; empty for older samples. */
    val word: String = "",
    /** The whole word kept with it ([WordSample.id]) and which of its letters this is; "" when there is none. */
    val of: String = "",
    val at: Int = -1,
) {
    val script: Script get() = Script.of(char.first())
}

/**
 * An averaged letter shape: one consistent way you write a character.
 * [spread] is how far your samples typically sit from the average (DTW), so
 * "does this look like my a?" can be judged against how consistent your a's are.
 */
data class Template(
    val char: String, val form: Form, val points: List<Vec>, val count: Int, val spread: Double = 0.0,
    /** Your averaged dots and crosses for this variant; empty if the letter has none. */
    val marks: List<List<Vec>> = emptyList(),
) {
    val entry: Vec get() = points.first()
    val exit: Vec get() = points.last()
    val entryDir: Vec get() = directionAt(points, 0, 0.25)
    val exitDir: Vec get() = directionAt(points, points.lastIndex, 0.25)
    val width: Double get() = Shape.width(points)

    /** For comparing against ink quickly; worked out on first use. */
    val features: Array<DoubleArray> by lazy { Dtw.prepare(points) }

    /** [features] of the path scaled to [Shape.DIGIT_HEIGHT] tall, for digits. */
    val heightFeatures: Array<DoubleArray> by lazy { Dtw.prepare(Shape.toHeight(points)) }

    /** This variant's width at [Shape.DIGIT_HEIGHT] tall. */
    val heightWidth: Double get() = Shape.width(Shape.toHeight(points))
}

/** Whether two paths are the very same ink (a mark added to a word can move its measured baseline by a hair). */
internal fun samePath(a: List<Vec>, b: List<Vec>): Boolean =
    a.size == b.size && a.indices.all { kotlin.math.abs(a[it].x - b[it].x) < 0.01 && kotlin.math.abs(a[it].y - b[it].y) < 0.01 }

/**
 * Every letter sample you've written, kept individually so averages can be rebuilt
 * or bad samples thrown out later. Averages are computed per *variant*: if you
 * write two kinds of r, they're averaged separately rather than into a blend.
 */
class LetterLibrary {
    private val samples = ArrayList<LetterSample>()
    private val cache = HashMap<String, List<Template>>()

    /** How different two samples can be (DTW, x-heights) and still count as one variant. */
    var variantThreshold = 0.22

    /** Keeps the newest this many samples per character. */
    var maxPerChar = 60

    val size: Int get() = samples.size

    /** Goes up whenever samples are added or removed, so other caches know to refresh. */
    var version = 0
        private set
    val chars: Set<String> get() = samples.mapTo(sortedSetOf()) { it.char }
    fun all(): List<LetterSample> = samples.toList()

    /** False (and nothing stored) for synthetic or degenerate samples. */
    fun add(s: LetterSample): Boolean {
        if (s.synthetic || s.points.size < 2 || s.char.isEmpty()) return false
        // the same ink again, now with its dot or cross (written after the word was read): it
        // takes the place of the sample without, or your averages would lose their dots
        if (s.marks.isNotEmpty() && s.source.isNotEmpty()) {
            val i = samples.indexOfFirst { it.char == s.char && it.source == s.source && it.word == s.word && it.marks.size < s.marks.size && samePath(it.points, s.points) }
            if (i >= 0) { samples[i] = s; cache.remove(s.char); version++; return true }
        }
        samples.add(s)
        val mine = samples.filter { it.char == s.char }
        if (mine.size > maxPerChar) samples.remove(mine.first())
        cache.remove(s.char)
        version++
        return true
    }

    fun remove(predicate: (LetterSample) -> Boolean) {
        // each by itself: two samples that happen to be equal are still two
        val gone = ArrayList<LetterSample>()
        samples.removeAll { s -> predicate(s).also { if (it) gone.add(s) } }
        gone.forEach { cache.remove(it.char) }
        if (gone.isNotEmpty()) version++
    }

    fun samples(char: String): List<LetterSample> = samples.filter { it.char == char }

    /**
     * [old] (found by identity) swapped for [new] in the same place, so nothing else moves
     * or drops out (a trimmed letter). False when [old] isn't there or [new] can't be kept.
     */
    fun replace(old: LetterSample, new: LetterSample): Boolean {
        if (new.synthetic || new.points.size < 2 || new.char.isEmpty()) return false
        val i = samples.indexOfFirst { it === old }
        if (i < 0) return false
        samples[i] = new
        cache.remove(old.char); cache.remove(new.char)
        version++
        return true
    }

    /**
     * [these] samples (all of one letter) replaced by a single one, their average, which
     * counts as checked by you. For several takes of a form that's really one way you
     * write the letter. Returns the new sample, or null when there's nothing to merge.
     */
    fun merge(these: List<LetterSample>): LetterSample? {
        val group = these.filter { s -> samples.any { it === s } }
        if (group.size < 2 || group.map { it.char }.distinct().size != 1) return null
        val first = group.first()
        val avg = average(group.map { resample(it.points, Shape.N) })
        val words = group.map { it.word }.filter { it.isNotEmpty() }.distinct()
        val merged = LetterSample(first.char, first.form, avg, confirmed = true, source = "merged",
            marks = averageMarks(group.map { it.marks }),
            word = words.take(3).joinToString(", ") + if (words.size > 3) ", …" else "")
        remove { s -> group.any { it === s } }
        add(merged)
        return merged
    }

    /**
     * Averages worked out again from the samples, from scratch: for after a lot of
     * deleting or moving, so no form lingers from samples that are gone. Returns how
     * many forms there are now.
     */
    fun rebuild(): Int {
        cache.clear(); pairwise.clear(); shapeCache.clear(); members.clear()
        // worked out from scratch means from scratch: kept results are dropped too
        store?.clear("letters")
        version++
        return chars.sumOf { variants(it).size }
    }

    /**
     * [these] samples (found by identity) filed under [char] instead: for a letter cut
     * out and labelled wrong. They count as checked by you. Returns how many moved.
     */
    fun relabel(these: List<LetterSample>, char: String): Int {
        val group = these.filter { s -> samples.any { it === s } && s.char != char }
        if (group.isEmpty() || char.isEmpty()) return 0
        remove { s -> group.any { it === s } }
        var n = 0
        for (s in group) if (add(s.copy(char = char, confirmed = true, of = "", at = -1))) n++   // no longer that word's letter
        return n
    }

    /** Variants of [char], most common first. Empty if you've never written it. */
    fun variants(char: String): List<Template> = cache.getOrPut(char) { cachedVariants(samples(char)) }

    /**
     * Where worked-out variants are kept between runs (see [AnalysisCache]); null works
     * everything out each time, as before. The key is the letter's samples themselves, in
     * order, and [variantThreshold], so the result is the same either way.
     */
    var store: AnalysisCache? = null

    private class Kept(val form: Form, val points: List<Vec>, val count: Int, val spread: Double, val marks: List<List<Vec>>, val members: IntArray)

    private object KeptCodec : AnalysisCache.Codec<List<Kept>> {
        override fun write(v: List<Kept>, out: java.io.DataOutputStream) {
            out.writeInt(v.size)
            for (k in v) {
                out.writeInt(k.form.ordinal); AnalysisCache.writeVecs(out, k.points); out.writeInt(k.count); out.writeDouble(k.spread)
                AnalysisCache.writePaths(out, k.marks)
                out.writeInt(k.members.size); for (m in k.members) out.writeInt(m)
            }
        }
        override fun read(inp: java.io.DataInputStream): List<Kept> = List(inp.readInt().also { require(it in 0..10_000) }) {
            val form = Form.entries[inp.readInt()]
            val pts = AnalysisCache.readVecs(inp); val count = inp.readInt(); val spread = inp.readDouble()
            val marks = AnalysisCache.readPaths(inp)
            Kept(form, pts, count, spread, marks, IntArray(inp.readInt().also { require(it in 0..100_000) }) { inp.readInt() })
        }
    }

    /** Bumped whenever how variants are worked out changes, so older kept results aren't used. */
    private val VARIANTS_FORMAT = 1

    private fun cachedVariants(list: List<LetterSample>): List<Template> {
        val st = store
        if (st == null || list.isEmpty()) return buildVariants(list)
        val h = AnalysisCache.Hasher("letters", VARIANTS_FORMAT).str(list.first().char).double(variantThreshold).int(list.size)
        for (s in list) { h.int(s.form.ordinal); h.vecs(s.points); h.paths(s.marks) }
        var built: List<Template>? = null
        val kept = st.get(h.key(), KeptCodec) {
            val ts = buildVariants(list)
            built = ts
            val at = java.util.IdentityHashMap<LetterSample, Int>()
            list.forEachIndexed { i, s -> at[s] = i }
            ts.map { t -> Kept(t.form, t.points, t.count, t.spread, t.marks, members[t].orEmpty().map { at.getValue(it) }.toIntArray()) }
        }
        built?.let { return it }
        // from the cache: the same variants, made again, each with the samples it came from
        members.keys.removeAll { it.char == list.first().char }
        return kept.map { k ->
            Template(list.first().char, k.form, k.points, k.count, k.spread, k.marks).also { t -> members[t] = k.members.map { list[it] } }
        }
    }

    /**
     * Everything about [char]'s forms that reading compares ink against ([shapes]): what
     * a cached alignment of a word with [char] in it depends on. Same until they change.
     */
    fun shapesSignature(char: String): ByteArray {
        if (sigVersion != version) { sigs.clear(); sigVersion = version }
        return sigs.getOrPut(char) {
            val h = AnalysisCache.Hasher("shapes", 1).str(char)
            val ts = shapes(char)
            h.int(ts.size)
            for (t in ts) { h.str(t.char); h.int(t.form.ordinal); h.vecs(t.points); h.int(t.count); h.double(t.spread); h.paths(t.marks) }
            h.digest()
        }
    }
    private val sigs = HashMap<String, ByteArray>()
    private var sigVersion = -1

    // ---------------- look-alikes ----------------

    /**
     * Letters you write the same way, though they're different letters (Latin c and
     * Cyrillic с, or cursive т and m). Each borrows the other's forms when matching and
     * drawing ([shapes]); their samples stay apart, and a letter still reads as itself.
     */
    private val links = HashMap<String, MutableSet<String>>()
    private val shapeCache = HashMap<String, List<Template>>()
    private var shapeVersion = -1

    /** What [char] is linked to, besides itself. */
    fun lookAlikes(char: String): Set<String> = links[char].orEmpty()

    /** Every link, each pair once (a before b). */
    fun lookAlikePairs(): List<Pair<String, String>> =
        links.flatMap { (a, bs) -> bs.filter { a < it }.map { a to it } }.sortedWith(compareBy({ it.first }, { it.second }))

    fun link(a: String, b: String) {
        if (a == b || a.isEmpty() || b.isEmpty()) return
        links.getOrPut(a) { HashSet() }.add(b)
        links.getOrPut(b) { HashSet() }.add(a)
        shapeCache.clear(); sigs.clear()
    }

    fun unlink(a: String, b: String) {
        links[a]?.remove(b); links[b]?.remove(a)
        if (links[a]?.isEmpty() == true) links.remove(a)
        if (links[b]?.isEmpty() == true) links.remove(b)
        shapeCache.clear(); sigs.clear()
    }

    /**
     * The forms to match or draw [char] with: its own variants, then those of the letters
     * it's linked to (labelled as [char], so they count as it). Just its own when it has
     * no links.
     */
    fun shapes(char: String): List<Template> {
        val others = links[char]
        if (others.isNullOrEmpty()) return variants(char)
        if (shapeVersion != version) { shapeCache.clear(); shapeVersion = version }
        return shapeCache.getOrPut(char) {
            variants(char) + others.sorted().flatMap { o -> variants(o).map { it.copy(char = char) } }
        }
    }

    /** The links as text: a pair per line. */
    fun lookAlikesTsv(): String = buildString {
        append("# letters written the same way: they share forms\n")
        for ((a, b) in lookAlikePairs()) append(a).append('\t').append(b).append('\n')
    }

    fun loadLookAlikes(tsv: String) {
        links.clear(); shapeCache.clear(); sigs.clear()
        for (line in tsv.lines()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val f = line.split('\t')
            if (f.size >= 2) link(f[0], f[1])
        }
    }

    /**
     * Per character and form: the samples last averaged, their resampled paths and
     * features, and every distance between them. Learning one sample only adds its own
     * row and column; the rest are the same numbers, so they're kept instead of being
     * worked out again (that was most of the time spent reading, once letters had 60).
     */
    private class Pairwise(val members: List<LetterSample>, val group: List<List<Vec>>, val feats: List<Array<DoubleArray>>, val d: Array<DoubleArray>)
    private val pairwise = HashMap<String, Pairwise>()

    /** The samples each variant was averaged from (by the variant object [variants] handed out). */
    private val members = java.util.IdentityHashMap<Template, List<LetterSample>>()

    /** The samples [t] was averaged from; empty if it's not one of the current variants. */
    fun samplesOf(t: Template): List<LetterSample> { variants(t.char); return members[t].orEmpty() }

    private fun pairwise(key: String, members: List<LetterSample>): Pairwise {
        val old = pairwise[key]
        val at = java.util.IdentityHashMap<LetterSample, Int>()
        old?.members?.forEachIndexed { i, s -> at[s] = i }
        val oldIndex = IntArray(members.size) { k -> at[members[k]] ?: -1 }
        val group = members.indices.map { k -> if (oldIndex[k] >= 0) old!!.group[oldIndex[k]] else resample(members[k].points, Shape.N) }
        val feats = members.indices.map { k -> if (oldIndex[k] >= 0) old!!.feats[oldIndex[k]] else Dtw.prepare(group[k]) }
        val d = Array(members.size) { i ->
            val oi = oldIndex[i]
            DoubleArray(members.size) { j ->
                val oj = oldIndex[j]
                if (oi >= 0 && oj >= 0) old!!.d[oi][oj] else Dtw.distance(feats[i], feats[j])
            }
        }
        return Pairwise(members, group, feats, d).also { pairwise[key] = it }
    }

    private fun buildVariants(list: List<LetterSample>): List<Template> {
        if (list.isEmpty()) return emptyList()
        members.keys.removeAll { it.char == list.first().char }   // this letter's old variants are gone
        val out = ArrayList<Template>()
        for (form in Form.entries) {
            val members = list.filter { it.form == form }
            if (members.isEmpty()) { pairwise.remove(list.first().char + "\u0000" + form.name); continue }
            // every pairwise distance once, from features worked out once per sample
            val pw = pairwise(list.first().char + "\u0000" + form.name, members)
            val group = pw.group
            val feats = pw.feats
            val d = pw.d
            // leader clustering, most central samples first so leaders are typical ones
            val central = group.indices.sortedBy { i -> group.indices.sumOf { j -> d[i][j] } }
            val clusters = ArrayList<MutableList<Int>>()
            for (i in central) {
                val home = clusters.minByOrNull { d[it.first()][i] }
                if (home != null && d[home.first()][i] < variantThreshold) home.add(i)
                else clusters.add(mutableListOf(i))
            }
            // a variant needs some support unless it's the only one
            val minSize = maxOf(2, (group.size * 0.15).toInt())
            val kept = clusters.filter { it.size >= minSize }.ifEmpty { listOf(clusters.maxBy { it.size }) }
            for (c in kept) {
                val avg = average(c.map { group[it] })
                val fAvg = Dtw.prepare(avg)
                val spread = if (c.size < 2) 0.0 else c.map { Dtw.distance(fAvg, feats[it]) }.average()
                val t = Template(list.first().char, form, avg, c.size, spread, averageMarks(c.map { members[it].marks }))
                this.members[t] = c.map { members[it] }
                out.add(t)
            }
        }
        return out.sortedByDescending { it.count }
    }

    /**
     * Averages marks across samples that have the most common number of them
     * (marks matched up left to right). Empty if most samples have none.
     */
    private fun averageMarks(all: List<List<List<Vec>>>): List<List<Vec>> {
        val counts = all.groupingBy { it.size }.eachCount()
        val k = counts.maxByOrNull { it.value }?.key ?: return emptyList()
        // a mark is part of the letter only when most samples have it (one stray dot isn't)
        if (k == 0 || counts.getValue(k) * 2 <= all.size) return emptyList()
        val same = all.filter { it.size == k }.map { ms -> ms.sortedBy { m -> m.sumOf { it.x } / m.size } }
        return (0 until k).map { j ->
            val rs = same.map { resample(it[j], 8) }
            (0 until 8).map { i -> Vec(rs.sumOf { it[i].x } / rs.size, rs.sumOf { it[i].y } / rs.size) }
        }
    }

    /**
     * DTW barycenter averaging, one pass: warp each member onto the leader, then average.
     * Pivots (sharp turns) are matched pivot to pivot: each member's own turn point is
     * averaged with the leader's, rather than everything near it, so averages keep their
     * corners instead of rounding them off. The result is spaced with the pivots kept.
     */
    private fun average(members: List<List<Vec>>): List<Vec> {
        val leader = members.first()
        if (members.size == 1) return leader
        val span = 0.1
        val sharp = Math.toRadians(55.0)
        val pivots = corners(leader, span, sharp)
        val sx = DoubleArray(leader.size)
        val sy = DoubleArray(leader.size)
        val n = IntArray(leader.size)
        val px = DoubleArray(leader.size)
        val py = DoubleArray(leader.size)
        val pn = IntArray(leader.size)
        for (m in members) {
            val path = Dtw.path(leader, m)
            for ((i, j) in path) { sx[i] += m[j].x; sy[i] += m[j].y; n[i]++ }
            if (pivots.isEmpty()) continue
            // where each of the member's own pivots landed on the leader
            val onLeader = IntArray(m.size) { -1 }
            for ((i, j) in path) onLeader[j] = i
            val matched = HashMap<Int, Int>()
            for (c in corners(m, span, sharp)) {
                val li = onLeader[c].takeIf { it >= 0 } ?: continue
                val pivot = pivots.minBy { kotlin.math.abs(it - li) }
                if (kotlin.math.abs(pivot - li) > 3) continue
                val prev = matched[pivot]
                if (prev == null || kotlin.math.abs(onLeader[prev] - pivot) > kotlin.math.abs(li - pivot)) matched[pivot] = c
            }
            for (pivot in pivots) {
                // a member with no matching turn there falls back to what lined up with it
                val j = matched[pivot]
                if (j != null) { px[pivot] += m[j].x; py[pivot] += m[j].y; pn[pivot]++ }
            }
        }
        val avg = leader.indices.map { i ->
            if (pn[i] * 2 > members.size) Vec(px[i] / pn[i], py[i] / pn[i]) else Vec(sx[i] / n[i], sy[i] / n[i])
        }
        return resampleKeepingCorners(avg, Shape.N, span, sharp)
    }

    // ---------- storage: one sample per line, tab separated, easy to read with anything ----------

    fun toTsv(): String = buildString {
        appendLine("# char\tform\tconfirmed\tsource\tx,y;x,y;...\tmarks: x,y;...|x,y;... (optional)\tword it came from (optional)\twhich kept word, and which of its letters (optional)")
        for (s in samples) {
            append(escape(s.char)).append('\t').append(s.form.name).append('\t')
            append(if (s.confirmed) 1 else 0).append('\t').append(escape(s.source)).append('\t')
            appendPath(this, s.points)
            if (s.marks.isNotEmpty() || s.word.isNotEmpty()) {
                append('\t')
                s.marks.forEachIndexed { k, m -> if (k > 0) append('|'); appendPath(this, m) }
            }
            // the word it came from, last, where versions that don't know it ignore it
            if (s.word.isNotEmpty()) append('\t').append(escape(s.word))
            // and which letter of which kept word it is
            if (s.word.isNotEmpty() && s.of.isNotEmpty()) append('\t').append(s.of).append(':').append(s.at)
            append('\n')
        }
    }

    companion object {
        /** x,y;x,y;... with 4 decimals, written without String.format (which is slow on Android). */
        fun appendPath(sb: StringBuilder, path: List<Vec>) {
            path.forEachIndexed { i, p ->
                if (i > 0) sb.append(';')
                appendNum(sb, p.x); sb.append(','); appendNum(sb, p.y)
            }
        }

        /** [v] rounded to 4 decimals, like "%.4f". */
        fun appendNum(sb: StringBuilder, v: Double) {
            if (v.isNaN() || v.isInfinite()) { sb.append("0.0000"); return }
            val n = Math.round(kotlin.math.abs(v) * 10000.0)
            if (v < 0 && n != 0L) sb.append('-')
            sb.append(n / 10000).append('.')
            val frac = (n % 10000).toInt()
            if (frac < 1000) sb.append('0')
            if (frac < 100) sb.append('0')
            if (frac < 10) sb.append('0')
            sb.append(frac)
        }

        fun fromTsv(text: String): LetterLibrary {
            val lib = LetterLibrary()
            for (line in text.lineSequence()) {
                if (line.isBlank() || line.startsWith("#")) continue
                val f = line.split('\t')
                if (f.size < 5) continue
                val pts = parsePath(f[4])
                val marks = f.getOrNull(5)?.takeIf { it.isNotBlank() }?.split('|')?.map { parsePath(it) }?.filter { it.size >= 2 }.orEmpty()
                val form = runCatching { Form.valueOf(f[1]) }.getOrDefault(Form.CURSIVE)
                val at = f.getOrNull(7)?.substringAfter(':', "")?.toIntOrNull()
                lib.add(LetterSample(unescape(f[0]), form, pts, f[2] == "1", unescape(f[3]), marks = marks, word = f.getOrNull(6)?.let { unescape(it) }.orEmpty(),
                    of = if (at == null) "" else f[7].substringBefore(':'), at = at ?: -1))
            }
            return lib
        }

        private fun parsePath(s: String): List<Vec> = PathText.parse(s, 0, s.length, strict = true)

        private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
        private fun unescape(s: String): String {
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    sb.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] }); i += 2
                } else { sb.append(c); i++ }
            }
            return sb.toString()
        }
    }
}
