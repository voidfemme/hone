package dev.voidfemme.hone.core

/**
 * What document search knows of each document, saved so the first search after starting
 * doesn't have to open every document. A row is used only while its document's file time
 * ([Row.stamp]) is unchanged; otherwise that document is read again, as before.
 */
object SearchIndexFile {
    const val HEADER = "# hone search index v1: id\tfile time\ttitle\ttags\ttext"

    class Row(val id: String, val stamp: Long, val title: String, val tags: String, val text: String)

    fun encode(rows: Collection<Row>): String = buildString {
        append(HEADER).append('\n')
        for (r in rows) {
            append(esc(r.id)).append('\t').append(r.stamp).append('\t').append(esc(r.title)).append('\t')
            append(esc(r.tags)).append('\t').append(esc(r.text)).append('\n')
        }
    }

    /** Rows of [text]; empty if it isn't this format (an older or damaged file is simply not used). */
    fun decode(text: String): List<Row> {
        val lines = text.split('\n')
        if (lines.firstOrNull() != HEADER) return emptyList()
        return lines.drop(1).mapNotNull { l ->
            val f = l.split('\t')
            if (f.size != 5) return@mapNotNull null
            val stamp = f[1].toLongOrNull() ?: return@mapNotNull null
            Row(unesc(f[0]), stamp, unesc(f[2]), unesc(f[3]), unesc(f[4]))
        }
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")
    private fun unesc(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                sb.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; else -> s[i + 1] }); i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }
}
