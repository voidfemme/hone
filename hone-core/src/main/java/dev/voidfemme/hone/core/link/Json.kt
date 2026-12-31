package dev.voidfemme.hone.core.link

/** Just enough JSON for two programs to talk: maps, lists, text, numbers, yes and no. */
object Json {
    fun write(v: Any?): String = StringBuilder().also { put(it, v) }.toString()

    private fun put(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is Map<*, *> -> { sb.append('{'); var n = 0; for ((k, x) in v) { if (n++ > 0) sb.append(','); text(sb, k.toString()); sb.append(':'); put(sb, x) }; sb.append('}') }
            is Iterable<*> -> { sb.append('['); var n = 0; for (x in v) { if (n++ > 0) sb.append(','); put(sb, x) }; sb.append(']') }
            is Boolean, is Int, is Long -> sb.append(v)
            is Number -> sb.append(v.toDouble().let { if (it.isFinite()) it else 0.0 })
            else -> text(sb, v.toString())
        }
    }
    private fun text(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> sb.append('\\').append(c)
            c == '\n' -> sb.append("\\n")
            c < ' ' || c == '\u2028' || c == '\u2029' -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }

    /** What [s] holds; an [IllegalArgumentException] when it isn't JSON. */
    fun read(s: String): Any? = Reader(s).run { val v = value(0); blanks(); require(at == s.length) { "more after the end" }; v }

    private class Reader(val s: String) {
        var at = 0
        fun blanks() { while (at < s.length && s[at] in " \t\r\n") at++ }
        private fun next(): Char { require(at < s.length) { "cut short" }; return s[at++] }
        private fun word(w: String, v: Any?): Any? { require(s.startsWith(w, at)) { "not JSON" }; at += w.length; return v }
        fun value(deep: Int): Any? {
            require(deep < 50) { "too deep" }
            blanks(); require(at < s.length) { "cut short" }
            return when (s[at]) {
                '{' -> { at++; val m = LinkedHashMap<String, Any?>(); blanks()
                    if (s.getOrNull(at) == '}') at++ else while (true) { blanks(); require(next() == '"') { "a name" }; val k = text(); blanks(); require(next() == ':') { "a colon" }; m[k] = value(deep + 1); blanks(); val c = next(); if (c == '}') break; require(c == ',') { "a comma" } }
                    m }
                '[' -> { at++; val l = ArrayList<Any?>(); blanks()
                    if (s.getOrNull(at) == ']') at++ else while (true) { l.add(value(deep + 1)); blanks(); val c = next(); if (c == ']') break; require(c == ',') { "a comma" } }
                    l }
                '"' -> { at++; text() }
                't' -> word("true", true); 'f' -> word("false", false); 'n' -> word("null", null)
                else -> { val from = at; while (at < s.length && s[at] in "+-0123456789.eE") at++; s.substring(from, at).toDoubleOrNull() ?: throw IllegalArgumentException("not JSON") }
            }
        }
        private fun text(): String {
            val sb = StringBuilder()
            while (true) when (val c = next()) {
                '"' -> return sb.toString()
                '\\' -> when (val e = next()) {
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                    'u' -> { require(at + 4 <= s.length) { "cut short" }; sb.append(s.substring(at, at + 4).toIntOrNull(16)?.toChar() ?: throw IllegalArgumentException("not JSON")); at += 4 }
                    else -> sb.append(e)
                }
                else -> sb.append(c)
            }
        }
    }
}
