package dev.voidfemme.hone.core

import kotlin.math.ln

/**
 * Your own words: how often you've written each, and each pair in a row. Readings you
 * confirmed (Fix text, samples) count most; ones the reader was sure of count a little.
 * Used to favour, among readings the ink fits about as well, the one you'd likely write.
 */
class Vocabulary {
    private val words = HashMap<String, Double>()
    private val pairs = HashMap<String, Double>()

    val size get() = words.size

    /** The word as counted: lowercase, without tags like <u> or the punctuation around it. */
    fun norm(text: String): String = text.replace(TAG, "").trim { !it.isLetterOrDigit() }.lowercase()

    fun add(text: String, prev: String?, weight: Double) {
        val w = norm(text)
        if (w.isEmpty() || w.any { it.isWhitespace() }) return
        words[w] = (words[w] ?: 0.0) + weight
        val p = prev?.let { norm(it) }?.takeIf { it.isNotEmpty() } ?: return
        val key = "$p $w"
        pairs[key] = (pairs[key] ?: 0.0) + weight
    }

    fun count(text: String) = words[norm(text)] ?: 0.0
    /** Every word counted, with its count. */
    fun entries(): Map<String, Double> = words
    fun pairCount(prev: String, text: String) = pairs["${norm(prev)} ${norm(text)}"] ?: 0.0

    /**
     * What a reading's score is multiplied by: 1 for a word you've never written, less the
     * more you have (and less again after the word before it). Never below 0.6, so the
     * ink still decides when it clearly fits something else.
     */
    fun factor(text: String, prev: String?): Double {
        val w = norm(text)
        if (w.isEmpty()) return 1.0
        val uni = words[w] ?: 0.0
        val bi = prev?.let { pairs["${norm(it)} $w"] } ?: 0.0
        return maxOf(0.6, 1.0 / (1.0 + 0.12 * ln(1.0 + uni) + 0.3 * ln(1.0 + bi)))
    }

    /** Tab-separated: "w", word, count / "p", first, second, count. */
    fun toTsv(): String = buildString {
        for ((w, c) in words) append("w\t").append(w).append('\t').append(c).append('\n')
        for ((k, c) in pairs) { val (a, b) = k.split(' ', limit = 2); append("p\t").append(a).append('\t').append(b).append('\t').append(c).append('\n') }
    }

    companion object {
        /** An HTML-style tag, as typed around words for underlining ("<u>care</u>"). */
        private val TAG = Regex("</?[A-Za-z][A-Za-z0-9]*>")
        /** What older versions kept of a tagged word: the tags' outer "<" and ">" trimmed off ("u>or</u"). */
        private val CUT_TAG = Regex("^[A-Za-z][A-Za-z0-9]*>|</[A-Za-z][A-Za-z0-9]*$")
        private fun repaired(w: String) = if (w.contains('>') || w.contains('<')) w.replace(CUT_TAG, "") else w

        /**
         * Reads [toTsv]'s format. Older files get tidied as they load: words are counted
         * again without tags ("u>or</u" was "or"), and anything below 1 goes, since only
         * readings you never confirmed counted that little.
         */
        fun fromTsv(text: String): Vocabulary {
            val v = Vocabulary()
            for (line in text.lineSequence()) {
                val f = line.split('\t')
                when {
                    f.size == 3 && f[0] == "w" -> f[2].toDoubleOrNull()?.let { c ->
                        val w = v.norm(repaired(f[1]))
                        if (c >= 1.0 && w.isNotEmpty() && w.none { it.isWhitespace() }) v.words[w] = (v.words[w] ?: 0.0) + c
                    }
                    f.size == 4 && f[0] == "p" -> f[3].toDoubleOrNull()?.let { c ->
                        val a = v.norm(repaired(f[1])); val b = v.norm(repaired(f[2]))
                        if (c >= 1.0 && a.isNotEmpty() && b.isNotEmpty() && (a + b).none { it.isWhitespace() }) v.pairs["$a $b"] = (v.pairs["$a $b"] ?: 0.0) + c
                    }
                }
            }
            return v
        }
    }
}

/**
 * What's around a word being read: the words before and after it (as read so far), and
 * whether it starts or ends its paragraph.
 */
data class ReadContext(
    val prev: String? = null,
    val next: String? = null,
    val paragraphStart: Boolean = false,
    val paragraphEnd: Boolean = false,
    val vocabulary: Vocabulary? = null,
)

/**
 * Punctuation and capitals from context: a sentence's end is followed by a capital, a
 * comma by a small letter, a paragraph usually ends a sentence, a list item starts with
 * its marker. Only ever nudges: the ink and the recognizer decide most of it.
 */
object Punctuation {
    private const val ENDS = ".!?…"
    private const val PAUSES = ",;:"

    /** First letter, or null when the word doesn't start with one. */
    private fun firstLetter(t: String) = t.firstOrNull { it.isLetterOrDigit() }?.takeIf { it.isLetter() }

    /** "I" (and "Я") are capitals anywhere, so they say nothing about a sentence. */
    private fun capitalSays(t: String): Boolean? {
        val core = t.trim { !it.isLetterOrDigit() }
        if (core == "I" || core == "Я" || core.startsWith("I'") || core.startsWith("I’")) return null
        return firstLetter(t)?.isUpperCase()
    }

    private fun lastMark(t: String): Char? = t.trimEnd().lastOrNull()?.takeIf { !it.isLetterOrDigit() && !it.isWhitespace() }
        ?.let { c -> if (c in "\"”’'»)]") t.trimEnd().dropLast(1).lastOrNull()?.takeIf { it in ENDS + PAUSES } ?: c else c }

    /** What a reading's score is multiplied by, given what's around it. Below 1 favours it. */
    fun factor(text: String, c: ReadContext): Double {
        val t = text.trim()
        if (t.isEmpty()) return 1.0
        var f = 1.0
        val mark = lastMark(t)
        val nextCap = c.next?.let { capitalSays(it) }
        when {
            mark != null && mark in ENDS -> {
                if (nextCap == true) f *= 0.85
                if (nextCap == false) f *= 1.2
                if (c.next == null && c.paragraphEnd) f *= 0.9
            }
            mark != null && mark in PAUSES -> {
                if (nextCap == false) f *= 0.92
                if (nextCap == true) f *= 1.12
                if (c.next == null && c.paragraphEnd) f *= 1.1
            }
        }
        // a capital after a sentence's end, and not after a comma
        val prevMark = c.prev?.let { lastMark(it) }
        val cap = capitalSays(t)
        if (prevMark != null && prevMark in ENDS) { if (cap == true) f *= 0.9; if (cap == false) f *= 1.1 }
        if (prevMark != null && prevMark in PAUSES && cap == true) f *= 1.05
        // a list item starts with its marker
        // (numbers most: "1." and "I." look alike, and numbered lists are far more common;
        // a lone I or l as a lettered list's marker gets nothing, being so like a 1)
        if (c.paragraphStart) Lists.marker(t)?.let { m ->
            f *= when {
                m.kind == Lists.Kind.NUMBER -> 0.75
                m.kind == Lists.Kind.LETTER && t.trim().trimStart('(').firstOrNull() in setOf('I', 'l') -> 1.0
                else -> 0.85
            }
        }
        return f
    }
}
