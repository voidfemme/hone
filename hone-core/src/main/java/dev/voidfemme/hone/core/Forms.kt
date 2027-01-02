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

    /**
     * [w] without the punctuation round it, by where that is in its ink; null when that can't be told, or
     * when nothing that can be a word is left. It is not kept yet.
     */
    fun bare(w: WordSample): WordSample? {
        val text = WordLibrary.bare(w.text); if (text.isEmpty() || !WordLibrary.isForm(text)) return null
        if (text == w.text) return w
        val from = WordLibrary.before(w.text); val n = text.count { !it.isWhitespace() }
        val r = recording(w)?.only(from until from + n) ?: return null
        return WordSample(text, r.strokes, w.source, id = w.id.ifEmpty { newId() }, cut = r.cut)
    }

    /** [w], kept with its punctuation by an older version, kept as the word it is, with its letters. False, and nothing done, when it can't be, or when that would push another example out. */
    fun keepBare(w: WordSample): Boolean {
        val b = bare(w) ?: return false
        if (words.samples(b.text).size >= words.maxPerWord || !words.add(b)) return false
        for (s in around(w)) if (letters.samples(s.char).size < letters.maxPerChar) letters.add(s)
        if (w.id.isNotEmpty()) { val lead = WordLibrary.before(w.text); val n = b.text.count { !it.isWhitespace() }
            for (s in letters.all().filter { it.of == w.id }) letters.replace(s, if (s.at - lead in 0 until n) s.copy(word = b.text, at = s.at - lead) else s.copy(of = "", at = -1)) }
        return true
    }

    /** The marks round the word in [w], each a sample of its own: "hello-" is a hello and a dash. Those whose ink can't be told apart are left out. */
    private fun around(w: WordSample): List<LetterSample> {
        val r = recording(w) ?: return emptyList()
        return r.letters.indices.filter { Letters.isSymbol(r.letters[it]) }.mapNotNull { i -> r.letter(i)?.let { (p, m) -> LetterSample(r.letters[i].toString(), Form.CURSIVE, p, confirmed = false, source = w.source, marks = m, word = w.text) } }
    }

    /** [w] is one mark and nothing else, kept as a word by an older version: it is kept among the letters. */
    fun keepMark(w: WordSample): Boolean {
        if (w.text.length != 1 || !Letters.isSymbol(w.text[0]) || w.strokes.isEmpty() || letters.samples(w.text).size >= letters.maxPerChar) return false
        return letters.add(LetterSample(w.text, Form.CURSIVE, w.strokes[0], confirmed = false, source = w.source, marks = w.strokes.drop(1)))
    }

    /** The letter sample [s] as what it really is, the several letters of [text], to be shared out among them. Null when that can't be told at all. */
    fun several(s: LetterSample, text: String): Pair<WordSample, Recording>? {
        val w = WordSample(text, listOf(s.points) + s.marks, s.source)
        return recording(w)?.let { w to it.settled() }
    }

    /** What [keep] did: the word as it is now, and how many letters are new, were changed, and went. */
    class Kept(val word: WordSample, val added: Int, val changed: Int, val gone: Int)

    /**
     * [w] (kept already, or new) with its marks as in [r], checked by you: the word, and with it
     * each of its letters that this changes. One whose ink stays the same keeps its own sample; one
     * left without ink loses it. [known]: samples that are surely its letters, by their places.
     * Without [asWord] a word not kept yet stays out, and only its letters are; so does a number always.
     * The punctuation round a word is cut off it, and kept among the letters. [teach]: letters
     * that no sample was kept of, and that this doesn't change, are kept too; [skip] are not.
     */
    fun keep(w: WordSample, r: Recording, known: Map<Int, LetterSample> = emptyMap(), asWord: Boolean = true, teach: Boolean = true, skip: Set<Int> = emptySet(), /** The word it was all written in, when [w] is only some letters of it. */ within: String? = null): Kept? {
        val was = recording(w)
        val mine = (if (was == null) r.letters.map { null } else kept(w, was)).mapIndexed { i, s -> known[i] ?: s }
        val whole = WordLibrary.isForm(w.text) && (asWord || words.samples(w.text).any { it === w })
        val id = if (whole) w.id.ifEmpty { newId() } else ""
        val word = w.copy(strokes = r.strokes, id = id, cut = r.cut)
        val stored = if (whole) words.put(w, word) ?: return null else word
        // the same word without its punctuation, whose letters belong to that
        val lead = WordLibrary.before(w.text)
        val core = if (whole || !asWord) null else bare(word.copy(id = ""))?.takeIf { words.add(it) }
        val its = core?.let { lead until lead + it.text.count { c -> !c.isWhitespace() } }
        var added = 0; var changed = 0; var gone = 0
        for (i in r.letters.indices) {
            if (i in skip) continue
            val old = mine.getOrNull(i); val cut = r.letter(i); val before = was?.letter(i)
            if (cut == null) { if (old != null) { letters.remove { it === old }; gone++ }; continue }
            val kept = old != null && i !in known && before != null; val same = kept && before == cut   // what it doesn't change stays to the point
            val s = LetterSample(old?.char ?: r.letters[i].toString(), old?.form ?: Form.CURSIVE, if (kept && before!!.first == cut.first) old!!.points else cut.first, confirmed = true, source = w.source,
                marks = if (kept && before!!.second == cut.second) old!!.marks else cut.second, word = if (within != null) within else if (r.letters.size == 1 && !whole) old?.word.orEmpty() else if (its != null && i in its) core.text else w.text, of = if (its != null && i in its) core.id else id, at = if (its != null) (if (i in its) i - lead else -1) else i)
            if (old != null && letters.replace(old, s)) { if (!same) changed++ } else if (old == null && (teach || before != cut) && letters.add(s)) added++
        }
        return Kept(stored, added, changed, gone)
    }

    /**
     * [these] words kept under [to] instead (without any punctuation round it), and their letters with them: where the two have as
     * many letters, each that differs goes to its own; otherwise word and letters part. How many moved.
     */
    fun relabel(these: List<WordSample>, to: String): Int {
        val text = WordLibrary.bare(to)
        if (!WordLibrary.isForm(text)) return 0
        val n = text.count { !it.isWhitespace() }; var moved = 0
        for (w in these) {
            val fits = w.cut != null && w.text.count { !it.isWhitespace() } == n && !Emoji.isEmoji(text)
            if (words.relabel(listOf(w), text, keepCut = fits) == 0) continue
            moved++
            if (w.id.isEmpty()) continue
            val said = text.filter { !it.isWhitespace() }
            for (s in letters.all().filter { it.of == w.id }) letters.replace(s, if (fits) s.copy(char = said[s.at].toString(), word = text) else s.copy(of = "", at = -1))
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
