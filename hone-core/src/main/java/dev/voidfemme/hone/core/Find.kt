package dev.voidfemme.hone.core

/**
 * Finding words in a document by what they say: whole words, one or several in a row,
 * by their text as read (words not read yet can't be found). Punctuation stuck to a
 * word ("item," or "(this") doesn't stop it matching, and stays when it's replaced.
 */
object Find {
    /** A match: the words (in order), and the punctuation before the first and after the last. */
    data class Match(val ids: List<Long>, val before: String, val after: String)

    private fun split(t: String): Triple<String, String, String> {
        val a = t.indexOfFirst { it.isLetterOrDigit() }
        if (a < 0) return Triple(t, "", "")
        val b = t.indexOfLast { it.isLetterOrDigit() }
        return Triple(t.substring(0, a), t.substring(a, b + 1), t.substring(b + 1))
    }

    /** [query]'s words (spaces between), as they'll be compared. */
    fun terms(query: String): List<String> = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /**
     * Every place [query] occurs in [doc], in reading order. Words compare without the
     * punctuation around them unless the query has some itself; [matchCase] off ignores
     * capitals (and ё/е stay different).
     */
    fun all(doc: Doc, query: String, matchCase: Boolean = false): List<Match> {
        val q = terms(query)
        if (q.isEmpty()) return emptyList()
        val ws = doc.paragraphs.flatMap { p -> p.items.filterIsInstance<DocWord>() } + doc.boxes.flatMap { b -> b.items.filterIsInstance<DocWord>() }
        fun same(a: String, b: String) = if (matchCase) a == b else a.equals(b, ignoreCase = true)
        val out = ArrayList<Match>()
        var i = 0
        while (i + q.size <= ws.size) {
            val texts = (0 until q.size).map { ws[i + it].text?.text?.trim() }
            if (texts.any { it.isNullOrEmpty() }) { i++; continue }
            var ok = true
            var before = ""
            var after = ""
            for (k in q.indices) {
                val t = texts[k]!!
                val (pre, core, post) = split(t)
                val (qpre, qcore, qpost) = split(q[k])
                // the query's own punctuation has to be there; other punctuation may be
                val coreOk = same(core, qcore) && (qpre.isEmpty() || pre.endsWith(qpre)) && (qpost.isEmpty() || post.startsWith(qpost))
                // inside a phrase, only the ends can carry extra punctuation
                val inner = (k > 0 && pre.removeSuffix(qpre).isNotEmpty()) || (k < q.size - 1 && post.removePrefix(qpost).isNotEmpty())
                if (!coreOk || inner) { ok = false; break }
                if (k == 0) before = pre.removeSuffix(qpre)
                if (k == q.size - 1) after = post.removePrefix(qpost)
            }
            if (ok) { out.add(Match((0 until q.size).map { ws[i + it].id }, before, after)); i += q.size } else i++
        }
        return out
    }

    /** What a match says once replaced with [replacement]: the punctuation around it kept. */
    fun replaced(m: Match, replacement: String): String = (m.before + replacement.trim() + m.after).trim()
}
