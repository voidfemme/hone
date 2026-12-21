package dev.voidfemme.hone.core

/**
 * A tiny plain-text config format, the kind you'd keep in ~/.config:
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

    /** One `key = value` line: its 1-based line number, so a reader can say where a mistake is. */
    data class Entry(val line: Int, val key: String, val value: String)

    /** Like [parse], but every entry in order with its line number (a key given twice appears twice). */
    fun entries(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) return@forEachIndexed
            val eq = line.indexOf('=')
            if (eq <= 0) { out += Entry(i + 1, "", line); return@forEachIndexed }   // not a setting: the reader reports it
            val key = line.substring(0, eq).trim().lowercase()
            var value = line.substring(eq + 1).trim()
            Regex("""\s+[#;].*$""").find(value)?.let { value = value.substring(0, it.range.first).trim() }
            out += Entry(i + 1, key, value)
        }
        return out
    }

    /**
     * [text] with the values of [values] written in, keeping everything else as it is: your
     * comments, order, spacing and any trailing comment on the line. Keys [values] has that
     * the text doesn't are added at the end, under [newHeader] (each with its comment from
     * [comments], if any).
     */
    fun update(text: String, values: List<Pair<String, String>>, comments: Map<String, String> = emptyMap(), newHeader: String? = null): String {
        val want = LinkedHashMap<String, String>().apply { values.forEach { (k, v) -> put(k.lowercase(), v) } }
        val seen = HashSet<String>()
        val lines = text.lines().map { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) return@map raw
            val eq = raw.indexOf('=')
            if (eq <= 0) return@map raw
            val key = raw.substring(0, eq).trim().lowercase()
            val v = want[key] ?: return@map raw
            seen += key
            val rest = raw.substring(eq + 1)
            val lead = rest.takeWhile { it == ' ' || it == '\t' }
            val comment = Regex("""\s+[#;].*$""").find(rest.trimStart())?.value ?: ""
            raw.substring(0, eq + 1) + lead.ifEmpty { " " } + v + comment
        }.toMutableList()
        while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.lastIndex)
        val missing = want.keys.filter { it !in seen }
        if (missing.isNotEmpty()) {
            lines += ""
            newHeader?.let { lines += "# $it" }
            val w = missing.maxOf { it.length }
            for (k in missing) lines += k.padEnd(w) + " = " + want.getValue(k) + (comments[k]?.let { "   # $it" } ?: "")
        }
        return lines.joinToString("\n") + "\n"
    }

    // ---- controls written into the file: "letter-size = 12   # [slider] how big writing shows" ----

    private val markerRe = Regex("""\[(slider|switch|check|choice|readout)]\s?""", RegexOption.IGNORE_CASE)

    /** The key of a `key = value` line, or null for a comment, a blank or a line that isn't a setting. */
    fun keyOf(line: String): String? {
        val t = line.trim()
        if (t.isEmpty() || t.startsWith("#") || t.startsWith(";")) return null
        val eq = line.indexOf('=')
        if (eq <= 0) return null
        return line.substring(0, eq).trim().lowercase().takeIf { it.isNotEmpty() }
    }

    /** Where the trailing comment of a setting line starts (its # or ;), or -1. */
    private fun commentStart(line: String): Int {
        val eq = line.indexOf('=')
        if (eq <= 0 || keyOf(line) == null) return -1
        // past the value's first character, so a value like #f7f3ea isn't taken for a comment
        var v = eq + 1
        while (v < line.length && line[v].isWhitespace()) v++
        if (v >= line.length) return -1
        val m = Regex("""\s+[#;]""").find(line, v + 1) ?: return -1
        return m.range.last
    }

    /** The control a setting line asks for in its comment ("# [slider] ..."), if any. */
    fun markerOf(line: String): ControlKind? {
        val c = commentStart(line)
        if (c < 0) return null
        return markerRe.find(line, c)?.let { ControlKind.of(it.groupValues[1]) }
    }

    /**
     * [line] asking for a control of [kind] (null: none) in its comment. The marker goes first
     * in the comment; a line without a comment gets one. Anything else on the line stays.
     */
    fun withMarker(line: String, kind: ControlKind?): String {
        if (keyOf(line) == null) return line
        val c = commentStart(line)
        if (c < 0) return if (kind == null) line else line.trimEnd() + "   # [${kind.word}]"
        val head = line.substring(0, c + 1)
        val rest = line.substring(c + 1).replace(markerRe, "").trimStart()
        return when {
            kind != null -> head + " [${kind.word}]" + (if (rest.isEmpty()) "" else " $rest")
            rest.isEmpty() -> line.substring(0, c).trimEnd()
            else -> "$head $rest"
        }
    }

    /** The value on a setting line, as [entries] would read it. */
    fun valueOf(line: String): String? = if (keyOf(line) == null) null else entries(line).firstOrNull()?.value
}
