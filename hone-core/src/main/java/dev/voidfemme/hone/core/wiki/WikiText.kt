package dev.voidfemme.hone.core.wiki

import dev.voidfemme.hone.core.BoxState

/*
 * Wiki text taken apart: lines into blocks, blocks into words, each knowing where in the text it stands, so that
 * text can be put together again with everything nobody touched letter for letter as it was.
 */

enum class Syntax(val ext: String) {
    MARKDOWN("md"), WIKI("wiki");
    companion object { fun of(name: String?) = if (name.equals("default", true) || name.equals("wiki", true) || name.equals("media", true)) WIKI else MARKDOWN }
}

/**
 * How a wiki writes things. [signs]: what stands in a box, from not done to done, and [dropped] for what won't be.
 * [resolve]: what a link's target is, as Hone keeps it ("doc:…" for one of its pages, "wiki:…" for one it hasn't
 * got, else the address itself).
 */
class Style(val syntax: Syntax, val signs: String = " .oOX", val dropped: Char = '-', val resolve: (String) -> String = { if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(it)) it else "wiki:$it" }) {
    val markdown get() = syntax == Syntax.MARKDOWN
    fun sign(s: BoxState): Char = when (s) {
        BoxState.DROPPED -> dropped
        BoxState.OPEN -> signs.first()
        BoxState.DONE -> signs.last()
        else -> { val n = signs.length - 2; if (n <= 0) signs.first() else signs[Math.ceil(s.ordinal * 25 / 100.0 * n).toInt().coerceIn(1, n)] }
    }
    fun state(c: Char): BoxState? = when {
        c == dropped -> BoxState.DROPPED
        c in signs -> BoxState.at(signs.indexOf(c) * 100 / (signs.length - 1).coerceAtLeast(1))
        c == 'x' || c == 'X' -> BoxState.DONE
        else -> null
    }
}

/** How a word is set, as far as the text says. [made]: between ";;", written in your own letters. */
data class How(val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val strike: Boolean = false,
               val made: Boolean = false, val link: String? = null) {
    override fun toString() = listOfNotNull("bold".takeIf { bold }, "italic".takeIf { italic }, "underline".takeIf { underline }, "strike".takeIf { strike }, "made".takeIf { made }, link).joinToString("+")
}

/** A word: what it [text] says and how it is [set]; [from] until [to] is where it stands, signs round it included, and [at] where its first letter is. */
class Tok(val text: String, val set: How, val from: Int, val to: Int, val at: Int) {
    val key: Any get() = text to set
    override fun toString() = text
}

enum class Kind { TEXT, HEADING, ITEM, TODO, QUOTE, TABLE, PICTURE, TAGS, RAW }

/**
 * A paragraph, a line of a list, a table and so on: the text from [from] until [to], its words starting at [body].
 * [level]: a heading's, or how far in a list's line is set. [gap]: how many empty lines are above it.
 */
class Block(val kind: Kind, val from: Int, val to: Int, val body: Int, val toks: List<Tok>, val level: Int = 0, val box: BoxState? = null,
            val marker: String? = null, val rows: List<Row> = emptyList(), val gap: Int = 0) {
    /** A row of a table: its line, and its cells' words. [cellAt]: where each cell stands, between its bars. */
    class Row(val from: Int, val to: Int, val cells: List<List<Tok>>, val cellAt: List<IntRange>) { val key: Any get() = cells.map { c -> c.map { it.key } }.dropLastWhile { it.isEmpty() } }
    /** What it says, however it is written. */
    val key: Any by lazy { if (kind == Kind.TAGS) listOf(kind, toks.map { it.text.lowercase() }.toSet()) else if (kind == Kind.RAW) listOf(kind, toks.map { it.text }) else listOf(kind, level, box, marker, toks.map { it.key }, rows.map { it.key }) }
    val words: List<Tok> get() = if (kind == Kind.TABLE) rows.flatMap { r -> r.cells.flatten() } else toks
}

class WikiText(val text: String, val blocks: List<Block>) {
    companion object {
        /** A line longer than this ran out of room; a shorter one ended there on purpose. */
        const val FULL = 60

        /** An address in Markdown: what would end it is written as a number. */
        private val LINKS = Regex("(`[^`\n]*`)|\\[\\[([^\\]|\n]+?)(\\\\?\\|[^\\]\n]*)?]]|(!?\\[[^\\]\n]*]\\()([^)\n]+)\\)|\\{\\{(?!\\{)([^}|\n]+)")
        /** [text] with every link's target as [other] has it (null: as it was). [shown]: a link that was only its target goes on showing it. */
        fun relink(text: String, style: Style, shown: Boolean, other: (String) -> String?): String {
            var fence: String? = null
            return text.split('\n').joinToString("\n") { l ->
                val t = l.trimStart(); val f = fence
                if (f != null) { if (t.startsWith(f)) fence = null; return@joinToString l }
                if (style.markdown && (t.startsWith("```") || t.startsWith("~~~"))) { fence = t.take(3); return@joinToString l }
                if (!style.markdown && t.startsWith("{{{")) { fence = "}}}"; return@joinToString l }
                LINKS.replace(l) { m ->
                    val (code, wiki, says, before, md, pic) = m.destructured
                    when {
                        code.isNotEmpty() -> null
                        wiki.isNotEmpty() -> other(wiki.trim())?.let { "[[" + it + (says.ifEmpty { if (shown) "|" + wiki.trim() else "" }) + "]]" }
                        md.isNotEmpty() -> { val to = md.trim().substringBefore(" \"").trim('<', '>'); other(spelled(to))?.let { before + md.replace(to, address(it)) + ")" } }
                        else -> other(pic.trim())?.let { "{{$it" }
                    } ?: m.value
                }
            }
        }
        internal fun address(s: String) = s.replace("%", "%25").replace(" ", "%20").replace("(", "%28").replace(")", "%29").let { if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*").matches(it)) it.replace("%25", "%") else it }
        internal fun spelled(s: String) = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*").matches(s)) s else s.replace("%20", " ").replace("%28", "(").replace("%29", ")").replace("%25", "%")

        fun parse(text: String, style: Style): WikiText = WikiText(text, Parser(text, style).blocks())

        private val boxes = "\\[(.)]|\\[()]|\\(\\s?([xXхХ✓✔vV]?)\\s?\\)|([☐☑☒□])"
        internal val todo = Regex("^(\\s*)(?:([-*+•·–—▪●○◦])\\s+)?(?:$boxes)(?=\\s|$)\\s*")
        internal val item = Regex("^(\\s*)([-*+•·–—▪●○◦]|\\d{1,9}[.)]|[A-Za-z]\\)|[ivxlcIVXLC]+\\))(?=\\s|$)\\s*")
        internal val hash = Regex("^(\\s*)(#)(?=\\s)\\s*")
        internal val quote = Regex("^\\s*>\\s?")
        internal val tags = Regex("^\\s*:([^\\s:]+:)+\\s*$")
        internal val row = Regex("^\\s*\\|.*\\|\\s*$")
        internal val rule = Regex("^\\s*\\|(\\s*:?-+:?\\s*\\|)+\\s*$")
        private val mdHead = Regex("^(#{1,6})\\s+(.*?)(\\s+#+)?\\s*$")
        private val wikiHead = Regex("^\\s*(={1,6})\\s*([^=\\s].*?|=.*?[^=\\s].*?)\\s*(={1,6})\\s*$")
        private val address = Regex("(?:https?|ftp|mailto|hone):[^\\s<>|\\])]*[^\\s<>|\\]).,;:!?'\"]")
        private val picture = Regex("^\\s*(?:!\\[[^\\]]*]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)|\\{\\{([^{}|$]+)(?:\\|[^{}]*)?}})\\s*$")
    }

    private class Parser(val t: String, val style: Style) {
        private val md = style.markdown
        private val lines = ArrayList<IntRange>().also { ls -> var s = 0; while (s <= t.length) { val e = t.indexOf('\n', s).let { if (it < 0) t.length else it }; ls.add(s until e); s = e + 1 } }
        private fun text(l: IntRange) = t.substring(l.first, l.last + 1)

        fun blocks(): List<Block> {
            val out = ArrayList<Block>()
            var gap = 0; var i = 0
            val set = ArrayList<Int>()   // how far in the lines of the list going on are set
            fun raw(l: IntRange) { out.add(Block(Kind.RAW, l.first, l.last + 1, l.first, plain(l.first, l.last + 1), gap = gap)); gap = 0 }
            if (md && lines[0].let { text(it).trimEnd() == "---" }) {
                val end = (1 until lines.size).firstOrNull { text(lines[it]).trimEnd().let { l -> l == "---" || l == "..." } }
                if (end != null) while (i <= end) { if (text(lines[i]).isBlank()) gap++ else raw(lines[i]); i++ }
            }
            while (i < lines.size) {
                val l = lines[i]; val s = text(l)
                if (s.isBlank()) { gap++; i++; continue }
                val close = fence(s)
                if (close != null) {
                    val end = (i + 1 until lines.size).firstOrNull { close(text(lines[it])) } ?: lines.lastIndex
                    while (i <= end) { if (text(lines[i]).isBlank()) gap++ else raw(lines[i]); i++ }
                    continue
                }
                if (bare(s)) { raw(l); i++; continue }
                val head = heading(s)
                if (head != null) {
                    val (level, body) = head
                    out.add(Block(Kind.HEADING, l.first, l.last + 1, l.first + body.first, words(l.first + body.first, l.first + body.last + 1), level, gap = gap)); gap = 0; i++; set.clear(); continue
                }
                if (tags.matches(s) && out.all { it.kind == Kind.RAW || it.kind == Kind.HEADING } && out.count { it.kind == Kind.HEADING } <= 1) {
                    out.add(Block(Kind.TAGS, l.first, l.last + 1, l.first, t.substring(l.first, l.last + 1).trim().trim(':').split(':').map { Tok(it, How(), l.first, l.last + 1, l.first) }, gap = gap)); gap = 0; i++; continue
                }
                val pic = picture.find(s)
                if (pic != null) {
                    val target = pic.groupValues[1].ifEmpty { pic.groupValues[2] }.trim().let { if (md) spelled(it) else it }
                    out.add(Block(Kind.PICTURE, l.first, l.last + 1, l.first, listOf(Tok(target, How(), l.first, l.last + 1, l.first)), gap = gap)); gap = 0; i++; continue
                }
                if (row.matches(s) && !rule.matches(s)) {
                    var e = i; while (e + 1 < lines.size && row.matches(text(lines[e + 1]))) e++
                    val rows = (i..e).filter { !rule.matches(text(lines[it])) }.map { cells(lines[it]) }
                    out.add(Block(Kind.TABLE, l.first, lines[e].last + 1, l.first, emptyList(), rows = rows, gap = gap)); gap = 0; i = e + 1; continue
                }
                val q = quote.find(s)
                if (q != null) {
                    var e = i
                    while (e + 1 < lines.size && quote.containsMatchIn(text(lines[e + 1])) && full(text(lines[e]), text(lines[e + 1]).replace(quote, ""))) e++
                    // the ">" of the lines after the first are between words, like the line breaks before them
                    val skip = (i + 1..e).map { k -> lines[k].first until lines[k].first + quote.find(text(lines[k]))!!.value.length }
                    out.add(Block(Kind.QUOTE, l.first, lines[e].last + 1, l.first + q.value.length, words(l.first + q.value.length, lines[e].last + 1, skip), gap = gap)); gap = 0; i = e + 1; continue
                }
                val td = todo.find(s)?.let { m -> val c = (m.groups[3] ?: m.groups[4] ?: m.groups[5] ?: m.groups[6])!!.value
                    val st = if (m.groups[3] != null) style.state(c[0]) else if (c.isBlank() || c[0] in "☐□") BoxState.OPEN else BoxState.DONE
                    st?.let { m to it } }
                val it0 = td?.first ?: item.find(s) ?: if (!md) hash.find(s) else null
                if (it0 != null) {
                    val w = width(it0.groupValues[1])
                    while (set.isNotEmpty() && set.last() >= w) set.removeAt(set.lastIndex)
                    val level = set.size; set.add(w)
                    var e = i
                    while (e + 1 < lines.size) { val n = text(lines[e + 1])
                        if (n.isBlank() || starts(n) || !(width(n.takeWhile { it == ' ' || it == '\t' }) > w || full(text(lines[e]), n))) break
                        e++ }
                    val body = l.first + it0.value.length
                    val mark = it0.groupValues[2].let { m -> if (m.isEmpty() || !m[0].isLetterOrDigit()) "-" else m }
                    out.add(Block(if (td != null) Kind.TODO else Kind.ITEM, l.first, lines[e].last + 1, body, words(body, lines[e].last + 1), level, td?.second, mark, gap = gap)); gap = 0; i = e + 1; continue
                }
                var e = i
                while (e + 1 < lines.size) { val n = text(lines[e + 1]); if (n.isBlank() || starts(n) || !full(text(lines[e]), n)) break; e++ }
                val body = l.first + s.length - s.trimStart().length
                out.add(Block(Kind.TEXT, l.first, lines[e].last + 1, body, words(body, lines[e].last + 1), gap = gap)); gap = 0; i = e + 1
            }
            return out
        }

        private fun width(s: String) = s.fold(0) { n, c -> if (c == '\t') n + 4 else n + 1 }
        /** Whether [line] only ended because [next]'s first word didn't fit on it. */
        private fun full(line: String, next: String) = !line.endsWith("  ") && !line.endsWith("\\") && line.trimEnd().length + 1 + next.trim().takeWhile { !it.isWhitespace() }.length > FULL
        /** Whether [s] begins something of its own. */
        private fun starts(s: String) = fence(s) != null || bare(s) || heading(s) != null || picture.matches(s) || row.matches(s) || quote.containsMatchIn(s) || todo.containsMatchIn(s) || item.containsMatchIn(s) || !md && hash.containsMatchIn(s)

        /** What closes the block kept as it is that [s] opens, if it opens one. */
        private fun fence(s: String): ((String) -> Boolean)? {
            val b = s.trim()
            for (f in listOf("```", "~~~")) if (b.startsWith(f) && !b.drop(3).contains(f)) return { it.trim().startsWith(f) && it.trim().all { c -> c == f[0] } }
            if (b.startsWith("{{{") && !b.contains("}}}")) return { it.trim() == "}}}" }
            if (b.startsWith("{{$") && !b.contains("}}$")) return { it.trim().startsWith("}}$") }
            if (b == "$$") return { it.trim() == "$$" }
            if (b.startsWith("<!--") && !b.contains("-->")) return { it.contains("-->") }
            if (b.startsWith("%%+") && !b.drop(3).contains("+%%")) return { it.contains("+%%") }
            return null
        }
        /** A line kept as it is: a rule, a comment, a setting. */
        private fun bare(s: String): Boolean {
            val b = s.trim()
            return b == ">" || b.startsWith("%%") || Regex("^%(title|date|template|nohtml|toc)\\b.*").matches(b) || b.startsWith("<!--") || rule.matches(s) ||
                (if (md) Regex("^([-*_])\\1{2,}$") else Regex("^-{4,}$")).matches(b)
        }
        private fun heading(s: String): Pair<Int, IntRange>? {
            val m = (if (md) mdHead else wikiHead).find(s) ?: return null
            if (!md && m.groupValues[1].length != m.groupValues[3].length) return null
            val g = m.groups[2]!!
            if (g.value.isBlank()) return null
            return m.groupValues[1].length.coerceAtMost(4) to g.range
        }

        private fun cells(l: IntRange): Block.Row {
            val bars = ArrayList<Int>(); var p = l.first
            while (p <= l.last) {
                when {
                    t[p] == '\\' -> p++
                    t.startsWith("[[", p) -> t.indexOf("]]", p).let { if (it in p..l.last) p = it + 1 }
                    t[p] == '`' -> t.indexOf('`', p + 1).let { if (it in p..l.last) p = it }
                    t[p] == '|' -> bars.add(p)
                }
                p++
            }
            val at = bars.zipWithNext { a, b -> a + 1 until b }
            return Block.Row(l.first, l.last + 1, at.map { words(it.first, it.last + 1) }, at)
        }

        /** Words as they stand, with nothing read into their signs. */
        private fun plain(a: Int, b: Int): List<Tok> {
            val out = ArrayList<Tok>(); var p = a
            while (p < b) { if (t[p].blank()) { p++; continue }; val s = p; while (p < b && !t[p].blank()) p++; out.add(Tok(t.substring(s, p), How(), s, p, s)) }
            return out
        }
        private fun Char.blank() = this == ' ' || this == '\t' || this == '\n' || this == '\r'

        // ---------- what is set within a line ----------

        private fun words(a: Int, b: Int, skip: List<IntRange> = emptyList()): List<Tok> {
            val shown = ArrayList<Int>(); val sets = ArrayList<How>()
            fun show(p: Int, s: How) { if (skip.none { p in it }) { shown.add(p); sets.add(s) } }
            fun word(p: Int) = p in a until b && t[p].isLetterOrDigit()
            fun find(d: String, from: Int, to: Int): Int {
                var p = from
                while (p <= to - d.length) {
                    if (t[p] == '`') { val e = t.indexOf('`', p + 1); if (e in p until to) { p = e + 1; continue } }
                    if (t.startsWith("[[", p)) { val e = t.indexOf("]]", p); if (e in p until to) { p = e + 2; continue } }
                    if (t.startsWith(d, p)) {
                        // a longer run of the same sign closes with its last ones
                        var e = p; while (e < to && t[e] == d[0]) e++
                        val at = e - d.length
                        if (p > from && !t[p - 1].blank() && !word(e) && (e - p == d.length || e - p == 3 && d[0] == '*')) return at
                        p = e; continue
                    }
                    p++
                }
                return -1
            }
            fun go(from: Int, to: Int, s: How) {
                var p = from
                while (p < to) {
                    val c = t[p]
                    if (c == '`') { val e = t.indexOf('`', p + 1); if (e in p until to) { for (k in p..e) show(k, s); p = e + 1; continue } }
                    if (c == '$' && p + 1 < to && !t[p + 1].blank()) { val e = t.indexOf('$', p + 1); if (e in p + 2 until to && !t[e - 1].blank()) { for (k in p..e) show(k, s); p = e + 1; continue } }
                    if (t.startsWith("{{", p)) { val e = t.indexOf("}}", p); if (e in p until to) { for (k in p..e + 1) show(k, s); p = e + 2; continue } }
                    if (s.link == null) {
                        if (t.startsWith("[[", p)) {
                            val e = t.indexOf("]]", p)
                            if (e in p + 3 until to && t.substring(p + 2, e).isNotBlank()) {
                                val bar = t.indexOf('|', p).let { if (it in p until e && it + 1 < e) it else -1 }
                                val target = t.substring(p + 2, if (bar < 0) e else bar).trimEnd('\\').trim()
                                if (target.isNotEmpty()) { val set = s.copy(link = style.resolve(target)); for (k in (if (bar < 0) p + 2 else bar + 1) until e) show(k, set); p = e + 2; continue }
                            }
                        }
                        if (md && c == '[' && (p == a || t[p - 1] != '!')) {
                            val e = t.indexOf("](", p); val f = if (e in p until to) t.indexOf(')', e) else -1
                            if (e > p + 1 && f in p until to && t.indexOf('[', p + 1).let { it < 0 || it > e }) {
                                val target = t.substring(e + 2, f).trim().substringBefore(" \"").trim('<', '>')
                                if (target.isNotEmpty() && t.substring(p + 1, e).isNotBlank()) { go(p + 1, e, s.copy(link = style.resolve(spelled(target)))); p = f + 1; continue }
                            }
                        }
                        if ((c == 'h' || c == 'f' || c == 'm') && !word(p - 1)) {
                            val m = address.matchAt(t, p)
                            if (m != null && m.range.last < to) { val set = s.copy(link = style.resolve(m.value)); for (k in m.range) show(k, set); p = m.range.last + 1; continue }
                        }
                    }
                    if (c == '<' && t.startsWith("<u>", p, true)) {
                        val e = t.indexOf("</u>", p, true)
                        if (e in p + 4 until to) { go(p + 3, e, s.copy(underline = true)); p = e + 4; continue }
                    }
                    var done = false
                    if (!word(p - 1)) for ((d, set) in signs(s)) {
                        if (!t.startsWith(d, p)) continue
                        val q = p + d.length
                        if (q >= to || t[q].blank() || t[q] == d[0] && !(d[0] == '*' && d.length == 2 && t.startsWith("***", p) && !t.startsWith("****", p))) continue
                        val e = find(d, q, to)
                        if (e < 0) continue
                        go(q, e, set); p = e + d.length; done = true; break
                    }
                    if (done) continue
                    show(p, s); p++
                }
            }
            go(a, b, How())
            // a word goes on until a blank that is shown; its signs are the ones between it and the blanks round it
            val out = ArrayList<Tok>(); var i = 0; val seen = shown.toHashSet()
            while (i < shown.size) {
                if (t[shown[i]].blank()) { i++; continue }
                val s = i; while (i < shown.size && !t[shown[i]].blank() && !(i > s && broken(shown[i - 1], shown[i], skip))) i++
                val said = String(CharArray(i - s) { t[shown[s + it]] })
                val most = (s until i).groupingBy { sets[it] }.eachCount().entries.let { g -> g.firstOrNull { e -> e.value == g.maxOf { it.value } }!!.key }
                out.add(Tok(said, most, shown[s], shown[i - 1] + 1, shown[s]))
            }
            return out.mapIndexed { k, w ->
                // what isn't shown beside it, up to a blank that is
                fun its(p: Int) = skip.none { p in it } && t[p] != '\n' && (!t[p].blank() || p !in seen)
                var f = w.from; while (f > (out.getOrNull(k - 1)?.to ?: a) && its(f - 1)) f--
                var e = w.to; while (e < (out.getOrNull(k + 1)?.from ?: b) && its(e)) e++
                Tok(w.text, w.set, f, e, w.at)
            }
        }
        private fun broken(p: Int, q: Int, skip: List<IntRange>) = skip.any { it.first in p..q } || (p + 1 until q).any { t[it] == '\n' }

        private fun signs(s: How): List<Pair<String, How>> = buildList {
            if (!s.bold) { add((if (md) "**" else "*") to s.copy(bold = true)); if (md) add("__" to s.copy(bold = true)) }
            if (!s.italic) { add("_" to s.copy(italic = true)); if (md) add("*" to s.copy(italic = true)) }
            if (!s.strike) add("~~" to s.copy(strike = true))
            if (!s.made) add(";;" to s.copy(made = true))
        }
    }
}
