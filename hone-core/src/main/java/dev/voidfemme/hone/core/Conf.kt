package dev.voidfemme.hone.core

/**
 * A tiny plain-text format of keys and values, for what is stored as text:
 *
 *     # comments start with a hash at the start of a line
 *     page   = #f7f3ea
 *     ink    = #1d1b22cc     # alpha last
 *     paper  = 0.6
 *
 * Keys are case-insensitive; unknown keys are kept and ignored by whoever reads them.
 * A "#" only starts a comment at the start of a line or after whitespace that follows
 * a value, so colours like #f7f3ea are safe.
 */
object Conf {

    fun parse(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim().lowercase()
            var value = line.substring(eq + 1).trim()
            // strip a trailing comment: whitespace, then # or ;
            Regex("""\s+[#;].*$""").find(value)?.let { value = value.substring(0, it.range.first).trim() }
            if (key.isNotEmpty()) out[key] = value
        }
        return out
    }

    /** Lines of `key = value`, padded so the values line up, under an optional header comment. */
    fun format(entries: List<Pair<String, String>>, header: List<String> = emptyList()): String {
        val w = entries.maxOfOrNull { it.first.length } ?: 0
        return (header.map { "# $it" } + (if (header.isEmpty()) emptyList() else listOf("")) +
            entries.map { (k, v) -> k.padEnd(w) + " = " + v }).joinToString("\n") + "\n"
    }
}
