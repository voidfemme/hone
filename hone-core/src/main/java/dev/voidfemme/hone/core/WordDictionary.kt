package dev.voidfemme.hone.core

/**
 * Which words are worth keeping as whole-word forms: ones in a plain word list, plus
 * the entries you add yourself (names, jargon, words from other languages). Without
 * this, a misread like "ammon" would be kept as a word form of its own.
 */
class WordDictionary(base: Collection<String> = emptyList(), custom: Collection<String> = emptyList()) {
    private val base = HashSet<String>().apply { base.mapNotNullTo(this) { norm(it).ifEmpty { null } } }
    private val custom = LinkedHashSet<String>().apply { custom.mapNotNullTo(this) { norm(it).ifEmpty { null } } }

    val customEntries: List<String> get() = custom.sorted()
    val baseSize: Int get() = base.size
    /** The plain word list's words, for spell-check guesses. */
    fun baseWords(): Collection<String> = base

    /** True when [text] (punctuation around it ignored, capitals ignored) is a known or custom word. */
    fun accepts(text: String): Boolean {
        val w = norm(text)
        if (w.isEmpty()) return false
        if (w in custom || w in base) return true
        // the word lists hold plain forms: "guessing", "jumps", "numbered", "doesnt" are
        // words too when "guess", "jump", "number", "does" are (measured on your word forms:
        // without this, a third of the real words you'd written were turned away)
        return forms(w).any { it in base || it in custom }
    }

    /** Plainer forms [w] may come from: without -s, -es, -ed, -ing, -ly, -er, -est, n't. */
    private fun forms(w: String): List<String> {
        val out = ArrayList<String>()
        val bare = w.replace("'", "").replace("’", "")
        if (bare != w) out.add(bare)
        fun stem(suffix: String, vararg replacements: String) {
            if (bare.length > suffix.length + 1 && bare.endsWith(suffix)) {
                val root = bare.dropLast(suffix.length)
                for (r in replacements) out.add(root + r)
                // a doubled last letter ("stopped", "running")
                if (root.length >= 3 && root[root.length - 1] == root[root.length - 2]) out.add(root.dropLast(1))
            }
        }
        stem("s", ""); stem("es", ""); stem("ies", "y")
        stem("ed", "", "e"); stem("ied", "y"); stem("d", "")
        stem("ing", "", "e")
        stem("ly", ""); stem("ily", "y")
        stem("er", "", "e"); stem("est", "", "e"); stem("iest", "y")
        stem("nt", "", "n")                               // doesnt, didnt, cant, wont
        stem("ive", "", "e"); stem("ion", "", "e"); stem("ness", ""); stem("ment", "")
        return out
    }

    fun isCustom(text: String) = norm(text) in custom

    /** Adds a word of your own; false when it's blank. */
    fun addCustom(text: String): Boolean {
        val w = norm(text)
        if (w.isEmpty()) return false
        custom.add(w)
        return true
    }

    fun removeCustom(text: String) = custom.remove(norm(text))

    fun customTsv(): String = customEntries.joinToString("\n", postfix = if (custom.isEmpty()) "" else "\n")

    companion object {
        /** A word as it's looked up: no punctuation round it, lower case. */
        fun norm(w: String): String = w.trim { !it.isLetterOrDigit() }.lowercase()

        /** One word per line; blank lines and # comments are ignored. */
        fun lines(text: String): List<String> = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
    }
}
