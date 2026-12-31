package dev.voidfemme.hone.core.wiki

/**
 * Patterns that read a wiki's text the same on the tablet as on a computer, where the tests run. Android's are another
 * kind (ICU): it refuses a "}" that closes nothing, and to it "\s" is also the space that doesn't break, and "\d" any
 * script's digits. So [rx] spells those out.
 */
internal fun rx(p: String): Regex {
    val out = StringBuilder(); var set = false; var i = 0
    while (i < p.length) {
        val c = p[i]
        if (c == '\\') {
            val n = p[i + 1]; i += 2
            when (n) {
                's' -> out.append(if (set) SPACES else "[$SPACES]")
                'S' -> { require(!set) { "\\S in a set: $p" }; out.append("[^$SPACES]") }
                'd' -> out.append(if (set) "0-9" else "[0-9]")
                'D', 'w', 'W', 'b', 'B' -> throw IllegalArgumentException("\\$n isn't the same everywhere: $p")
                else -> out.append(c).append(n)
            }
            continue
        }
        if (!set && c == '{') {
            val end = p.indexOf('}', i)
            require(end > 0 && p.substring(i + 1, end).all { it.isDigit() || it == ',' }) { "A { of its own: $p" }
            out.append(p, i, end + 1); i = end + 1; continue
        }
        if (!set && c == '}') out.append('\\')
        if (!set && c == '[') { set = true; out.append(c); i++; if (i < p.length && p[i] == '^') { out.append('^'); i++ }; continue }
        if (set && c == ']') set = false
        out.append(c); i++
    }
    return Regex(out.toString())
}
private const val SPACES = " \\t\\n\\x0B\\f\\r"
