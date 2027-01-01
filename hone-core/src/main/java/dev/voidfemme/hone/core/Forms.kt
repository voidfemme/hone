package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/**
 * The letters and the whole words kept, as what they are: parts of each other. A word knows which
 * of its marks are which letter ([WordSample.cut]), and each letter cut from it knows the word and
 * its place there ([LetterSample.of], [LetterSample.at]). Cutting one again changes all.
 */
class Forms(private val letters: LetterLibrary, private val words: WordLibrary) {

    /** [w] with its marks shared out: as it was kept, or, for one kept before that was, as it reads r. Null: it can't be read as letters. */
    fun recording(w: WordSample): Recording? {
        w.cut?.takeIf { it.fits(w.strokes) }?.let { return Recording(w.text, w.strokes, it) }
        return propose(w)
    }

    private fun propose(w: WordSample): Recording? {
        if (w.strokes.isEmpty() || w.strokes.any { it.isEmpty() } || w.text.isBlank() || Emoji.isEmoji(w.text)) return null
        // as ink again, a letter's height tall and one stroke after the other
        val ink = w.strokes.mapIndexed { k, s -> InkStroke(s.mapIndexed { i, v -> InkPoint((v.x * TALL).toFloat(), (v.y * TALL).toFloat(), 0.5f, 0f, 0f, k * 100_000L + i) }, 0, 1f) }
        val group = Layout.parted(ink)
        val m = LineMetrics(Line(0.0, 0.0), TALL, 0.0, true)
        val wi = WordInk.forText(group, m, w.text)
        val a = Aligner.align(wi, w.text, letters, Aligner.PROMPT)
        val cut = WordCut.of(wi, a, wi.marks ?: group.minor, w.strokes, w.strokes.indices.toList()) { s -> ink.indexOfFirst { it.id == s.id } } ?: return null
        return Recording(w.text, w.strokes, cut)
    }

    /** The sample kept of each letter of [w], whose marks are shared out as [r] says; null where there is none. */
    fun kept(w: WordSample, r: Recording): List<LetterSample?> {
        if (w.id.isNotEmpty()) return r.letters.indices.map { i -> letters.samples(r.letters[i].toString()).firstOrNull { it.of == w.id && it.at == i } }
        // from before they knew each other: the same word from the same place, and all but the same shape
        val taken = java.util.IdentityHashMap<LetterSample, Boolean>()
        return r.letters.mapIndexed { i, c ->
            val (p, _) = r.letter(i) ?: return@mapIndexed null
            letters.samples(c.toString()).filter { it.of.isEmpty() && it.word == w.text && it.source == w.source && it !in taken }
                .map { it to LetterSource.gap(it.points, p) }.minByOrNull { it.second }?.takeIf { it.second < NEAR }?.first?.also { taken[it] = true }
        }
    }

    /** The word [s] was cut from, if it is still kept, and which of its letters it is. */
    fun wordOf(s: LetterSample): Pair<WordSample, Int>? {
        if (s.of.isNotEmpty()) words.samples(s.word).firstOrNull { it.id == s.of }?.let { w -> if (s.at in w.text.filter { !it.isWhitespace() }.indices) return w to s.at }
        if (s.of.isNotEmpty() || s.word.isEmpty()) return null
        for (w in words.samples(s.word)) if (w.id.isEmpty() && w.source == s.source) { val r = recording(w) ?: continue; val i = kept(w, r).indexOfFirst { it === s }; if (i >= 0) return w to i }
        return null
    }

    /** What [keep] did: the word as it is now, and how many letters are new, were changed, and went. */
    class Kept(val word: WordSample, val added: Int, val changed: Int, val gone: Int)

    /**
     * [w] (kept already, or new) with its marks as in [r], checked by you: the word, and with it
     * each of its letters that this changes. One whose ink stays the same keeps its own sample; one
     * left without ink loses it. [known]: samples that are surely its letters, by their places.
     * Without [asWord] a word not kept yet stays out, and only its letters are. [teach]: letters
     * that no sample was kept of, and that this doesn't change, are kept too; [skip] are not.
     */
    fun keep(w: WordSample, r: Recording, known: Map<Int, LetterSample> = emptyMap(), asWord: Boolean = true, teach: Boolean = true, skip: Set<Int> = emptySet()): Kept? {
        val was = recording(w)
        val mine = (if (was == null) r.letters.map { null } else kept(w, was)).mapIndexed { i, s -> known[i] ?: s }
        val whole = asWord || words.samples(w.text).any { it === w }
        val id = if (whole) w.id.ifEmpty { newId() } else ""
        val word = w.copy(strokes = r.strokes, id = id, cut = r.cut)
        val stored = if (whole) words.put(w, word) ?: return null else word
        var added = 0; var changed = 0; var gone = 0
        for (i in r.letters.indices) {
            if (i in skip) continue
            val old = mine.getOrNull(i); val cut = r.letter(i); val before = was?.letter(i)
            if (cut == null) { if (old != null) { letters.remove { it === old }; gone++ }; continue }
            val kept = old != null && i !in known && before != null; val same = kept && before == cut   // what it doesn't change stays to the point
            val s = LetterSample(old?.char ?: r.letters[i].toString(), old?.form ?: Form.CURSIVE, if (kept && before!!.first == cut.first) old!!.points else cut.first, confirmed = true, source = w.source,
                marks = if (kept && before!!.second == cut.second) old!!.marks else cut.second, word = if (r.letters.size == 1 && !whole) old?.word.orEmpty() else w.text, of = id, at = i)
            if (old != null && letters.replace(old, s)) { if (!same) changed++ } else if (old == null && (teach || before != cut) && letters.add(s)) added++
        }
        return Kept(stored, added, changed, gone)
    }

    /**
     * [these] words kept under [text] instead, and their letters with them: where the two have as
     * many letters, each that differs goes to its own; otherwise word and letters part. How many moved.
     */
    fun relabel(these: List<WordSample>, text: String): Int {
        val n = text.count { !it.isWhitespace() }; var moved = 0
        for (w in these) {
            val fits = w.cut != null && w.text.count { !it.isWhitespace() } == n && !Emoji.isEmoji(text)
            if (words.relabel(listOf(w), text, keepCut = fits) == 0) continue
            moved++
            if (w.id.isEmpty()) continue
            val to = text.filter { !it.isWhitespace() }
            for (s in letters.all().filter { it.of == w.id }) letters.replace(s, if (fits) s.copy(char = to[s.at].toString(), word = text) else s.copy(of = "", at = -1))
        }
        return moved
    }

    companion object {
        /** How far apart, in letter heights, a letter and the ink it would be cut from may be and still be the same. */
        private const val NEAR = 0.12
        private const val TALL = 100.0
        fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
    }
}
