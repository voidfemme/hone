package dev.voidfemme.hone.core

/**
 * Rough expectations about letters before the library knows your hand:
 * width (in x-heights, cursive, connector included) and whether the letter
 * climbs above the x-height or drops below the baseline. These only steer
 * alignment until real samples exist, so they're deliberately loose.
 */
data class LetterPrior(val width: Double, val ascends: Boolean = false, val descends: Boolean = false)

/**
 * Where a punctuation mark or symbol sits: its width, and the heights of its bottom and
 * top above the baseline, all in x-heights (1 = the top of an x; negative is below the line).
 */
data class SymbolPrior(val width: Double, val bottom: Double, val top: Double)

object Letters {
    private val table = HashMap<Char, LetterPrior>()
    private val symbols = LinkedHashMap<Char, SymbolPrior>()

    private fun sym(chars: String, width: Double, bottom: Double, top: Double) {
        for (c in chars) symbols[c] = SymbolPrior(width, bottom, top)
    }

    private fun put(chars: String, width: Double, asc: Boolean = false, desc: Boolean = false) {
        for (c in chars) table[c] = LetterPrior(width, asc, desc)
    }

    init {
        // Latin lowercase
        put("ao", 1.0); put("ce", 0.75); put("s", 0.7); put("r", 0.8); put("i", 0.5)
        put("n", 1.1); put("u", 1.1); put("m", 1.6); put("w", 1.4); put("v", 0.9); put("x", 0.9); put("z", 0.9)
        put("bhk", 1.0, asc = true); put("l", 0.6, asc = true); put("t", 0.6, asc = true); put("d", 1.0, asc = true)
        put("f", 0.7, asc = true, desc = true)
        put("gpqy", 1.0, desc = true); put("j", 0.6, desc = true)
        // Cyrillic lowercase, school cursive (прописи)
        put("аео", 0.9); put("е", 0.75); put("ё", 0.75); put("с", 0.8); put("э", 0.8)
        put("инп", 1.1); put("й", 1.1); put("к", 1.0); put("л", 1.0); put("м", 1.4)
        put("т", 1.6); put("ш", 1.6); put("ж", 1.6); put("ы", 1.4); put("ю", 1.4); put("ъ", 1.2); put("ь", 0.9)
        put("г", 0.8); put("ч", 0.9); put("х", 0.9); put("я", 1.0)
        put("бв", 1.0, asc = true)
        put("дзру", 1.0, desc = true); put("ц", 1.2, desc = true); put("щ", 1.7, desc = true)
        put("ф", 1.2, asc = true, desc = true)

        // ---- punctuation, English and Russian ----
        sym(".", 0.15, 0.0, 0.2); sym("…", 0.9, 0.0, 0.2); sym("·", 0.15, 0.4, 0.6)
        sym(",", 0.2, -0.45, 0.25); sym("‚", 0.2, -0.45, 0.25)
        sym(":", 0.15, 0.0, 1.0); sym(";", 0.2, -0.45, 1.0)
        sym("!", 0.2, 0.0, 1.6); sym("?", 0.6, 0.0, 1.6)
        sym("¡", 0.2, -0.6, 1.0); sym("¿", 0.6, -0.6, 1.0)
        sym("'’‘`´", 0.15, 1.0, 1.6); sym("\"“”", 0.4, 1.0, 1.6); sym("„", 0.4, -0.45, 0.25)
        sym("«»", 0.6, 0.1, 0.9); sym("‹›", 0.35, 0.1, 0.9)
        sym("-‐", 0.45, 0.35, 0.65); sym("–", 0.8, 0.35, 0.65); sym("—", 1.4, 0.35, 0.65); sym("−", 0.7, 0.35, 0.65)
        sym("_", 1.0, -0.3, 0.0)
        sym("()[]", 0.4, -0.5, 1.6); sym("{}", 0.5, -0.5, 1.6)
        sym("/\\", 0.6, -0.4, 1.6); sym("|", 0.1, -0.5, 1.6)
        // ---- code and maths ----
        sym("<>", 0.6, 0.05, 1.0); sym("≤≥", 0.6, -0.2, 1.0)
        sym("+", 0.7, 0.1, 0.95); sym("=", 0.7, 0.25, 0.75); sym("≠", 0.7, 0.05, 0.95); sym("≈~", 0.7, 0.3, 0.75); sym("±", 0.7, 0.0, 1.0)
        sym("*", 0.5, 0.5, 1.4); sym("×", 0.6, 0.15, 0.85); sym("÷", 0.6, 0.05, 0.95); sym("^", 0.5, 0.9, 1.5)
        sym("%", 1.0, 0.0, 1.6); sym("#", 1.0, 0.0, 1.5); sym("&", 1.0, 0.0, 1.6); sym("@", 1.2, -0.4, 1.2)
        sym("$", 0.7, -0.3, 1.8); sym("€₽£", 0.9, 0.0, 1.6); sym("№", 1.6, 0.0, 1.6); sym("§", 0.6, -0.4, 1.6)
        sym("°", 0.3, 1.0, 1.6); sym("²³¹", 0.3, 0.9, 1.7)
        sym("→←", 1.2, 0.2, 0.8); sym("↑↓", 0.5, 0.0, 1.6); sym("∞", 1.2, 0.1, 0.9); sym("√", 1.0, -0.1, 1.7)
        sym("∑", 1.0, -0.2, 1.6); sym("∫", 0.6, -0.6, 1.8); sym("π", 1.0, 0.0, 1.0); sym("∆Δ", 1.0, 0.0, 1.6)
    }

    /** A punctuation mark's or symbol's usual place, or null for letters and digits. */
    fun symbol(c: Char): SymbolPrior? = symbols[c]

    /** Every punctuation mark and symbol this knows, in a sensible order. */
    val SYMBOLS: String get() = symbols.keys.joinToString("")

    /** Not a letter, digit or space: written as its own mark, usually after a pen lift. */
    fun isSymbol(c: Char) = !c.isLetterOrDigit() && !c.isWhitespace()

    fun prior(c: Char): LetterPrior = table[c] ?: when {
        c.isUpperCase() -> LetterPrior(1.4, ascends = true, descends = c in "ДЦЩ")
        c.isDigit() -> LetterPrior(0.9, ascends = true)
        c.isLetter() -> LetterPrior(1.0)
        else -> LetterPrior(0.6)   // punctuation
    }

    // ---------- joins ----------

    enum class Exit { LOW, HIGH }
    enum class Join { LOW, HIGH, LIFT }

    /** Letters whose exit stroke leaves near the top or middle instead of the baseline. */
    private const val HIGH_EXIT = "obvwовбю"
    /** Cyrillic letters that start with a small hook from the baseline. */
    private const val HOOK_ENTRY = "лмя"

    fun exit(c: Char): Exit = if (c.lowercaseChar() in HIGH_EXIT) Exit.HIGH else Exit.LOW

    /**
     * How [a] connects to [b]. After a high exit, hooked letters usually get a
     * pen lift (or a double-back) rather than a straight join.
     */
    fun join(a: Char, b: Char): Join = when {
        !a.isLetter() || !b.isLetter() -> Join.LIFT
        exit(a) == Exit.HIGH && b.lowercaseChar() in HOOK_ENTRY -> Join.LIFT
        exit(a) == Exit.HIGH -> Join.HIGH
        else -> Join.LOW
    }

    fun hasHook(c: Char) = c.lowercaseChar() in HOOK_ENTRY

    /**
     * Letters that carry a separate mark (dot, cross, breve, diaeresis). Capitals often have
     * separate bars (П, Т), and so do digits (a 7's bar, a 4's second stroke).
     */
    fun takesMark(c: Char) = c.lowercaseChar() in "ijtёйїі" || c.isUpperCase() || c.isDigit()
}
