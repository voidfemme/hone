package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/**
 * Formatting typed as HTML tags around words ("<u>NOT</u>", "<b>really very</b>"):
 * the tags come off the text and the words get the style instead. A tag with its
 * "<" or ">" lost (as recognizers and older builds left them: "u>or</u") still counts,
 * at the start or end of a word.
 */
object Styling {
    /** A word without its tags, and the styles they gave it ("u", "b", "i", "s"). */
    data class Token(val text: String, val flags: Set<Char>)

    private val NAMES = mapOf("u" to 'u', "b" to 'b', "strong" to 'b', "i" to 'i', "em" to 'i', "s" to 's', "del" to 's', "strike" to 's')
    private val OPEN = Regex("^<?(u|b|i|s|em|strong|del|strike)>", RegexOption.IGNORE_CASE)
    private val CLOSE = Regex("</(u|b|i|s|em|strong|del|strike)>?$", RegexOption.IGNORE_CASE)

    /** [words] in order, a tag opened on one word lasting until it's closed. */
    fun parse(words: List<String>): List<Token> {
        val open = HashSet<Char>()
        return words.map { w0 ->
            var w = w0
            // opening tags at the start (several: "<b><i>word")
            while (true) {
                val m = OPEN.find(w) ?: break
                if (m.value.length == w.length) break   // a tag alone is just text
                open.add(NAMES.getValue(m.groupValues[1].lowercase()))
                w = w.substring(m.value.length)
            }
            val closing = HashSet<Char>()
            while (true) {
                val m = CLOSE.find(w) ?: break
                if (m.value.length == w.length) break
                closing.add(NAMES.getValue(m.groupValues[1].lowercase()))
                w = w.substring(0, w.length - m.value.length)
            }
            val t = Token(w, open + closing)
            open.removeAll(closing)
            t
        }
    }

    /** Whether [text] has any formatting tags in it. */
    fun hasTags(text: String) = parse(text.split(' ').filter { it.isNotEmpty() }).let { ts -> ts.any { it.flags.isNotEmpty() } }

    /** [s] with [flags] added (only added: tags never take a style away). */
    fun apply(s: WordStyle, flags: Set<Char>) = s.copy(
        underline = s.underline || 'u' in flags, bold = s.bold || 'b' in flags,
        italic = s.italic || 'i' in flags, strike = s.strike || 's' in flags,
    )
}

/**
 * Words whose text carries formatting tags (typed in before formatting existed)
 * get the style and lose the tags; this same document when there are none.
 */
fun Doc.tagsToStyles(): Doc {
    var changed = false
    fun fix(items: List<DocItem>): List<DocItem> {
        // what a wiki says between signs of its own is just what it says
        val ws = items.filterIsInstance<DocWord>().filter { w -> w.main.none { dev.voidfemme.hone.core.wiki.WikiTags.BY in it.tags } }
        if (ws.none { w -> w.text?.text?.let { it.contains('>') } == true }) return items
        val tokens = Styling.parse(ws.map { it.text?.text ?: "" })
        val byId = HashMap<Long, DocWord>()
        ws.forEachIndexed { i, w ->
            val t = tokens[i]
            val text = w.text ?: return@forEachIndexed
            if (t.flags.isEmpty() && t.text == text.text) return@forEachIndexed
            changed = true
            byId[w.id] = w.copy(text = text.copy(text = t.text), style = Styling.apply(w.style, t.flags))
        }
        return if (byId.isEmpty()) items else items.map { byId[it.id] ?: it }
    }
    val ps = paragraphs.map { p -> fix(p.items).let { if (it === p.items) p else p.copy(items = it) } }
    val bs = boxes.map { b -> fix(b.items).let { if (it === b.items) b else b.copy(items = it) } }
    return if (changed) copy(paragraphs = ps, boxes = bs) else this
}

/** Lines drawn by hand under words, to underline them. */
object Underlines {
    /**
     * Whether [s] (its box [b]) is drawn like an underline: long, flat and fairly straight,
     * at least a little over a letter wide, for letters [xh] tall.
     */
    fun looksLike(s: InkStroke, b: Box, xh: Double): Boolean {
        if (b.width < 1.2 * xh || b.height > 0.45 * xh || b.height > 0.25 * b.width) return false
        var len = 0.0
        for (i in 1 until s.points.size) {
            val a = s.points[i - 1]; val c = s.points[i]
            len += kotlin.math.hypot((c.x - a.x).toDouble(), (c.y - a.y).toDouble())
        }
        // back and forth (a scribble, a crossing-out) is something else
        return len <= 1.6 * b.width
    }

    /** Whether a line across [line] runs under most of a word in [word]. */
    fun covers(line: Box, word: Box): Boolean {
        val overlap = minOf(line.maxX, word.maxX) - maxOf(line.minX, word.minX)
        return word.width > 0 && overlap >= 0.6 * word.width
    }
}
