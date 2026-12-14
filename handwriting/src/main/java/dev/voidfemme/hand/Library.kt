package dev.voidfemme.hand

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
}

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
        samples.add(s)
        val mine = samples.filter { it.char == s.char }
        if (mine.size > maxPerChar) samples.remove(mine.first())
        cache.remove(s.char)
        version++
        return true
    }

    fun remove(predicate: (LetterSample) -> Boolean) {
        val gone = samples.filter(predicate)
        samples.removeAll(gone.toSet())
        gone.forEach { cache.remove(it.char) }
        if (gone.isNotEmpty()) version++
    }

    fun samples(char: String): List<LetterSample> = samples.filter { it.char == char }

    /** Variants of [char], most common first. Empty if you've never written it. */
    fun variants(char: String): List<Template> = cache.getOrPut(char) { buildVariants(samples(char)) }

    private fun buildVariants(list: List<LetterSample>): List<Template> {
        if (list.isEmpty()) return emptyList()
        val out = ArrayList<Template>()
        for (form in Form.entries) {
            val members = list.filter { it.form == form }
            if (members.isEmpty()) continue
            val group = members.map { resample(it.points, Shape.N) }
            // every pairwise distance once, from features worked out once per sample
            val feats = group.map { Dtw.prepare(it) }
            val d = Array(group.size) { i -> DoubleArray(group.size) { j -> Dtw.distance(feats[i], feats[j]) } }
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
                out.add(Template(list.first().char, form, avg, c.size, spread, averageMarks(c.map { members[it].marks })))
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
        appendLine("# char\tform\tconfirmed\tsource\tx,y;x,y;...\tmarks: x,y;...|x,y;... (optional)")
        for (s in samples) {
            append(escape(s.char)).append('\t').append(s.form.name).append('\t')
            append(if (s.confirmed) 1 else 0).append('\t').append(escape(s.source)).append('\t')
            appendPath(this, s.points)
            if (s.marks.isNotEmpty()) {
                append('\t')
                s.marks.forEachIndexed { k, m -> if (k > 0) append('|'); appendPath(this, m) }
            }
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
                lib.add(LetterSample(unescape(f[0]), form, pts, f[2] == "1", unescape(f[3]), marks = marks))
            }
            return lib
        }

        private fun parsePath(s: String): List<Vec> = s.split(';').mapNotNull { pair ->
            val xy = pair.split(',')
            val x = xy.getOrNull(0)?.toDoubleOrNull()
            val y = xy.getOrNull(1)?.toDoubleOrNull()
            if (xy.size != 2 || x == null || y == null) null else Vec(x, y)
        }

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
