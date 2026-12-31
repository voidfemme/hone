package dev.voidfemme.hone.core.wiki

import dev.voidfemme.hone.core.BoxState
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocTable
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.Lists
import dev.voidfemme.hone.core.MarginMarks
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.headings

/** Tags on the ink of words that came from a wiki. */
object WikiTags {
    /** What made this word: "wiki" for one typed in the wiki's editor. */
    const val BY = "by"
    const val WIKI = "wiki"
    /** "raw" on words of a line kept letter for letter (code, a comment); "hand" on ones asked for in your letters. */
    const val AS = "wiki-as"
    const val RAW = "raw"
    const val HAND = "hand"
    /** On a picture's frame: which of the wiki's files it is. */
    const val FILE = "wiki-file"
}

/** What a page calls other things: [target] writes a word's link (null: nothing to call it), [picture] the file a drawing or picture is shown as. */
class Names(val target: (String) -> String?, val picture: (DocFigure) -> String)

/** What a block of a page's text stands for in the page. */
class Ref(val para: Int, val marks: List<DocWord> = emptyList(), val figure: DocFigure? = null, val table: DocTable? = null)

/** A page of Hone as wiki text: [text], taken apart, and what each block and word of it is on the page. */
class WikiPage private constructor(val doc: Doc, val wiki: WikiText, private val refs: List<Ref>, private val words: java.util.IdentityHashMap<Tok, DocWord>) {
    val text get() = wiki.text
    val blocks get() = wiki.blocks
    fun ref(block: Int): Ref = refs[block]
    fun word(t: Tok): DocWord? = words[t]

    companion object {
        /**
         * [doc] as text. [was]: the page's file as it is; what still says the same stays in it letter for letter, and
         * only what changed on the page is written anew. [seen]: the page written plainly ([plainly]) when [was] was made
         * or read, which tells what changed since even where the file is written in a way a page can't say again.
         */
        fun of(doc: Doc, style: Style, names: Names, was: String? = null, seen: String? = null): WikiPage {
            val old = was?.takeIf { it.isNotBlank() }?.let { WikiText.parse(it, style) }
            val fresh = plain(doc, style, names, old)
            if (old == null) return if (was != null && fresh.blocks.isEmpty()) WikiPage(doc, WikiText.parse(was, style), fresh.refs, fresh.words) else fresh
            val then = seen?.let { WikiText.parse(it, style).blocks.map { b -> b.key } }?.takeIf { it.size == old.blocks.size } ?: old.blocks.map { it.key }
            val wiki = Patch(old, then, fresh, style, names).text() ?: return fresh
            // what each word is goes over by order: both say the same, only written differently
            val at = java.util.IdentityHashMap<Tok, DocWord>()
            for ((a, b) in fresh.blocks.zip(wiki.blocks)) {
                val x = a.words; val y = b.words
                val same = if (x.size == y.size) x.indices.map { it to it } else Diff.same(x.map { it.text }, y.map { it.text })
                for ((i, j) in same) fresh.words[x[i]]?.let { at[y[j]] = it }
            }
            return WikiPage(doc, wiki, fresh.refs, at)
        }

        /** [doc] written anew, to keep beside its file (see [of]); [was]: the file. */
        fun plainly(doc: Doc, style: Style, names: Names, was: String): String = plain(doc, style, names, WikiText.parse(was, style)).text

        /** [doc] written anew, only its tags where [old] has them. */
        internal fun plain(doc: Doc, style: Style, names: Names, old: WikiText?): WikiPage {
            val tags = old?.blocks?.indexOfFirst { it.kind == Kind.TAGS } ?: -1
            // after what a page says about itself between two "---"
            fun bar(p: Paragraph) = (p.items.singleOrNull() as? DocWord)?.let { isRaw(it) && it.text?.text == "---" } == true
            val first = if (style.markdown && doc.paragraphs.firstOrNull()?.let { bar(it) } == true) doc.paragraphs.drop(1).indexOfFirst { bar(it) }.let { if (it < 0) 0 else it + 2 } else 0
            return Writing(doc, style, names, if (tags >= 0) tags else first, old?.blocks?.getOrNull(tags)?.toks?.map { it.text.lowercase() }.orEmpty()).page()
        }

        internal fun said(w: DocWord): String = w.text?.text?.trim()?.replace(Regex("\\s+"), "\u00a0")?.ifEmpty { null } ?: "…"
        internal fun isRaw(w: DocWord) = w.main.firstOrNull()?.tags?.get(WikiTags.AS) == WikiTags.RAW
        internal fun isHand(w: DocWord) = w.main.firstOrNull()?.tags.let { t -> t != null && (t[WikiTags.AS] == WikiTags.HAND || t[Tags.TYPED] == "1" && Tags.FONT !in t && Tags.AUTO_MARKER !in t) }
        internal fun how(w: DocWord) = How(w.style.bold, w.style.italic, w.style.underline, w.style.strike, isHand(w), w.style.link)
        /** [all] with the signs round it that set it as [h]. */
        internal fun dress(all: String, h: How, names: Names, style: Style, cell: Boolean, other: Boolean = false, brackets: Boolean = false): String {
            val open = ArrayList<Pair<String, String>>()
            if (h.underline) open.add("<u>" to "</u>")
            val b = if (!style.markdown) "*" else if (other) "__" else "**"; val it0 = if (style.markdown && !other) "*" else "_"
            if (h.bold) open.add(b to b)
            if (h.italic) open.add(it0 to it0)
            if (h.strike) open.add("~~" to "~~")
            if (h.made) open.add(";;" to ";;")
            val target = h.link?.let { names.target(it) }
            val address = target != null && Regex("^(https?|ftp|mailto|hone):.*").matches(target)
            if (target != null && all == target) { if (!address) open.add("[[" to "]]") }
            else if (target != null && address && all.trim('(', ')', '.', ',', ';', ':', '!', '?', '\'', '"') == target) Unit
            else if (target != null) open.add(if (style.markdown && !brackets) "[" to "](" + WikiText.address(target) + ")" else "[[" + target + (if (cell) "\\|" else "|") to "]]")
            return open.joinToString("") { it.first } + all + open.reversed().joinToString("") { it.second }
        }
        /** A tag as a wiki can have it. */
        fun tag(s: String) = s.trim().replace(Regex("[\\s:]+"), "_")
    }

    /** The page written plainly, one block after another. */
    private class Writing(val doc: Doc, val style: Style, val names: Names, val tagsAt: Int, val tagsWere: List<String>) {
        val sb = StringBuilder()
        val starts = ArrayList<Pair<Int, Ref>>()
        val at = java.util.TreeMap<Int, DocWord>()
        private var count = 0
        private var last = Kind.TEXT

        private fun begin(kind: Kind, ref: Ref, blank: Int) {
            if (count == tagsAt && kind != Kind.TAGS) tags()
            if (count > 0) {
                val together = listy(last) && listy(kind) || last == Kind.RAW && kind == Kind.RAW
                sb.append('\n').append("\n".repeat((if (together) 0 else 1) + blank))
            } else sb.append("\n".repeat(blank))
            count++; last = kind
            starts.add(sb.length to ref)
        }
        private fun listy(k: Kind) = k == Kind.ITEM || k == Kind.TODO
        private var tagged = false
        private fun tags() {
            if (tagged) return; tagged = true
            val all = doc.allTags().map { tag(it) }.filter { it.isNotEmpty() }.sortedBy { t -> tagsWere.indexOf(t.lowercase()).let { if (it < 0) tagsWere.size else it } }
            if (all.isNotEmpty()) { begin(Kind.TAGS, Ref(-1), 0); sb.append(':').append(all.joinToString(":")).append(':') }
        }

        fun page(): WikiPage {
            // a page's biggest writing makes a heading, but not what came from a wiki as something else
            val heads = doc.headings().associateBy { it.paragraph }.filter { (i, h) -> doc.headingMark(doc.paragraphs[i]) != null || h.first.main.none { WikiTags.BY in it.tags } && !h.first.style.notHeading }
            doc.paragraphs.forEachIndexed { i, p -> paragraph(i, p, heads[i]) }
            for (b in doc.boxes) (b.items.singleOrNull() as? DocTable)?.let { table(it, -1, 0) }
            tags()
            if (sb.isNotEmpty()) sb.append('\n')
            val wiki = WikiText.parse(sb.toString(), style)
            val by = starts.toMap()
            val words = java.util.IdentityHashMap<Tok, DocWord>()
            val given = HashSet<Long>()   // a sign that was read as a word of its own is no word of the page
            val refs = wiki.blocks.map { b ->
                val r = by[b.from] ?: Ref(-1)
                for (t in b.words) at.floorEntry(t.at)?.takeIf { it.key >= b.from && given.add(it.value.id) }?.let { words[t] = it.value }
                // a number or a bullet that was written out: the word before the first of the text
                if (b.kind == Kind.ITEM && r.marks.none { said(it) != "…" }) Ref(r.para, r.marks + at.subMap(b.from, b.body).values.toList()) else r
            }
            return WikiPage(doc, wiki, refs, words)
        }

        private fun paragraph(i: Int, p: Paragraph, h: dev.voidfemme.hone.core.Heading?) {
            var blank = p.blank
            for (f in p.items) {
                if (f is DocFigure) {
                    begin(Kind.PICTURE, Ref(i, figure = f), blank); blank = 0
                    val name = names.picture(f)
                    if (style.markdown) sb.append("![").append(if (f.imageFile != null) "picture" else "drawing").append("](").append(WikiText.address(name)).append(')')
                    else sb.append("{{").append(name).append("}}")
                } else if (f is DocTable) { table(f, i, blank); blank = 0 }
            }
            val ws = p.items.filterIsInstance<DocWord>()
            if (ws.isEmpty()) return
            if (ws.all { isRaw(it) }) {
                begin(Kind.RAW, Ref(i), blank); sb.append("    ".repeat(p.indent))
                ws.forEachIndexed { k, w -> if (k > 0) sb.append(' '); put(w, said(w)) }
                return
            }
            // a sign of your own in the margin says nothing in text
            val sign = if (MarginMarks.isMark(ws[0]) && ws[0].text?.text == null) 1 else 0
            val quote = ws[0].style.quote
            val todo = if (quote) null else Lists.todo(p.items)
            if (h != null) {
                val from = ws.indexOf(h.first).coerceAtLeast(0)
                val stuck = ws[from].text?.text?.let { t -> t.startsWith("#") && t.any { it != '#' } } == true
                begin(Kind.HEADING, Ref(i, ws.take(from)), blank)
                val bar = (if (style.markdown) "#" else "=").repeat(h.level)
                sb.append(bar).append(' '); line(ws.drop(from), drop = stuck); if (!style.markdown) sb.append(' ').append(bar)
            } else if (todo != null) {
                val state = BoxState.of(todo.second, Lists.todoText(p.items, todo.first))
                begin(Kind.TODO, Ref(i, ws.take(todo.first)), blank)
                sb.append("    ".repeat(p.indent)).append("- [").append(style.sign(state)).append(']')
                if (ws.size > todo.first) { sb.append(' '); line(ws.drop(todo.first)) }
            } else {
                val m = ws.getOrNull(sign)?.text?.text?.takeIf { !quote }?.let { Lists.marker(it) }
                val bullet = m?.kind == Lists.Kind.BULLET
                // "**1. one**" is no list to a wiki
                val item = !quote && (bullet || ws.getOrNull(sign)?.takeIf { how(it) == How() }?.text?.text?.let { WikiText.item.matches(it.trim() + " ") } == true)
                begin(if (item) Kind.ITEM else if (quote) Kind.QUOTE else Kind.TEXT, Ref(i, if (bullet) ws.take(sign + 1) else ws.take(sign)), blank)
                if (item) sb.append("    ".repeat(p.indent))
                if (quote) sb.append("> ")
                if (bullet) { sb.append('-'); if (ws.size > sign + 1) { sb.append(' '); line(ws.drop(sign + 1)) } }
                else line(ws.drop(sign).ifEmpty { ws })
            }
        }

        private fun table(t: DocTable, para: Int, blank: Int) {
            begin(Kind.TABLE, Ref(para, table = t), blank)
            for (r in 0 until t.grid.rowCount) {
                if (r > 0) sb.append('\n')
                sb.append('|')
                for (c in 0 until t.grid.columns) {
                    sb.append(' '); val ws = t.cells.getOrElse(r * t.grid.columns + c) { emptyList() }.filterIsInstance<DocWord>()
                    line(ws, cell = true); sb.append(if (ws.isEmpty()) "|" else " |")
                }
                if (r == 0) sb.append("\n|").append("---|".repeat(t.grid.columns))
            }
        }

        private fun put(w: DocWord, said: String) { at[sb.length] = w; sb.append(said) }

        /** [ws] with their signs, each run set alike marked once, if that says what is meant: a stray sign among the words can go with one of these. */
        private fun line(ws: List<DocWord>, cell: Boolean = false, drop: Boolean = false) {
            if (ws.isEmpty()) return
            val texts = ws.mapIndexed { k, w -> said(w).let { if (drop && k == 0) it.trimStart('#') else it }.let { if (cell) it.replace("|", "\\|") else it } }
            val hows = ws.map { how(it) }
            fun put(runs: Boolean, other: Boolean): Pair<String, IntArray> {
                val out = StringBuilder(); val at = IntArray(ws.size); var i = 0
                while (i < ws.size) {
                    var j = i + 1; while (runs && j < ws.size && hows[j] == hows[i]) j++
                    if (i > 0) out.append(' ')
                    val all = texts.subList(i, j).joinToString(" "); val d = dress(all, hows[i], names, style, cell, other)
                    // a link's words come after its address in a wiki, before it in Markdown
                    var k = out.length + (if (style.markdown || hows[i].link == null) d.indexOf(all) else d.lastIndexOf(all))
                    for (n in i until j) { at[n] = k; k += texts[n].length + 1 }
                    out.append(d); i = j
                }
                return out.toString() to at
            }
            val meant = ws.indices.map { texts[it].replace("\\|", "|") to hows[it] }
            val ways = sequenceOf(true to false, true to true, false to false, false to true).map { (r, o) -> put(r, o) }
            val (s, at) = ways.firstOrNull { (s, _) -> WikiText.parse("x $s", style).blocks.singleOrNull()?.toks?.drop(1)?.map { it.text.replace("\\|", "|") to it.set } == meant } ?: ways.first()
            for (n in ws.indices) this.at[sb.length + at[n]] = ws[n]
            sb.append(s)
        }
    }

    /** [fresh] written the way [old] has it. */
    private class Patch(val old: WikiText, val then: List<Any>, val fresh: WikiPage, val style: Style, val names: Names) {
        private val was = old.blocks; private val now = fresh.blocks
        private val partner = pair(was, now, then)
        /** Its links are the wiki's own, not Markdown's. */
        private val brackets = "[[" in old.text && !Regex("[^!]\\[[^\\[\\]]*]\\(").containsMatchIn(old.text)
        private val asWas = BooleanArray(now.size)
        private val unit: String = was.filter { it.kind == Kind.ITEM || it.kind == Kind.TODO }.let { l ->
            l.firstOrNull { it.level == 1 }?.let { b -> val i = indent(b); val up = l.takeWhile { it !== b }.lastOrNull { it.level == 0 }?.let { indent(it) } ?: ""; i.removePrefix(up).ifEmpty { null } } ?: "    " }
        private fun indent(b: Block) = old.text.substring(b.from, b.to).takeWhile { it == ' ' || it == '\t' }

        fun text(): WikiText? {
            if (then == now.map { it.key } && now.indices.all { spaced(it, it) }) return old
            for (loose in listOf(false, true)) {
                val t = WikiText.parse(put(loose), style)
                if (t.blocks.size == now.size && now.indices.all { t.blocks[it].key == (if (asWas[it]) was[partner[it]].key else now[it].key) }) return t
            }
            return null
        }

        /** Whether the empty lines above old block [o] are what the page has above [n]. */
        private fun spaced(o: Int, n: Int): Boolean {
            val para = fresh.ref(n).para
            if (para < 0 || n > 0 && fresh.ref(n - 1).para == para) return true
            return fresh.doc.paragraphs[para].blank == blanks(was, o)
        }

        private fun put(loose: Boolean): String {
            val sb = StringBuilder()
            for (n in now.indices) {
                val o = partner[n]
                val follows = o >= 0 && (if (n == 0) o == 0 else partner[n - 1] == o - 1 && o > 0)
                if (follows && !loose && spaced(o, n)) sb.append(old.text, if (o == 0) 0 else was[o - 1].to, was[o].from)
                else if (n > 0) sb.append("\n".repeat(1 + now[n].gap))
                sb.append(block(n))
            }
            // how the file ended
            if (now.isNotEmpty()) sb.append(if (was.isEmpty()) "\n" else old.text.substring(was.last().to))
            return sb.toString()
        }

        private fun plain(n: Int) = fresh.text.substring(now[n].from, now[n].to)

        private fun block(n: Int): String {
            val b = now[n]; val o = partner[n].takeIf { it >= 0 }?.let { was[it] }
            if (o != null && then[partner[n]] == b.key) { asWas[n] = true; return old.text.substring(o.from, o.to) }
            if (b.kind == Kind.TABLE && o?.kind == Kind.TABLE) return table(o, n)
            if (b.kind == Kind.RAW && o?.kind == Kind.RAW) return indent(o) + (words(o, b) ?: plain(n).trimStart())
            fun ok(s: String) = WikiText.parse(s, style).blocks.singleOrNull()?.let { p -> p.kind == b.kind && p.toks.map { it.key } == b.toks.map { it.key } && p.box == b.box && p.marker == b.marker && (b.kind != Kind.HEADING || p.level == b.level) } == true
            val head = head(n, o)
            if (o != null && b.kind != Kind.RAW && o.kind != Kind.RAW) words(o, b)?.let { w ->
                val tail = if (b.kind == Kind.HEADING && o.kind == Kind.HEADING && o.level == b.level) old.text.substring(maxOf(o.body, o.toks.lastOrNull()?.to ?: o.body), o.to) else plainTail(n)
                (head + w + tail).let { if (ok(it)) return it }
            }
            // written anew, as wide as it was
            val body = fresh.text.substring(b.body, b.to)
            val lines = if (o == null || b.kind == Kind.HEADING || b.kind == Kind.RAW) 1 else old.text.substring(o.from, o.to).count { it == '\n' } + 1
            if (lines > 1) {
                val wide = old.text.substring(o!!.from, o.to).lines().maxOf { it.length }
                val lead = if (b.kind == Kind.QUOTE) "> " else if (b.kind == Kind.TEXT) "" else " ".repeat(head.length)
                val out = StringBuilder(head); var at = head.length
                for (w in body.split(' ')) { if (at > head.length && at + 1 + w.length > wide) { out.append('\n').append(lead); at = lead.length } else if (at > head.length) { out.append(' '); at++ }; out.append(w); at += w.length }
                out.toString().let { if (ok(it)) return it }
            }
            (head + body).let { if (ok(it)) return it }
            return plain(n)
        }

        private fun plainTail(n: Int): String { val b = now[n]; return if (b.kind == Kind.HEADING && !style.markdown) " " + "=".repeat(b.level) else "" }

        /** What stands before the words of block [n]: as it was before the same kind of line, its box and number as they are now. */
        private fun head(n: Int, o: Block?): String {
            val b = now[n]
            val fresh0 = fresh.text.substring(b.from, b.body)
            if (b.kind != Kind.ITEM && b.kind != Kind.TODO) return if (o != null && o.kind == b.kind && o.level == b.level) old.text.substring(o.from, o.body) else fresh0
            val like = o?.takeIf { it.kind == b.kind && it.level == b.level } ?: (listOf(n - 1, n + 1, n - 2, n + 2).filter { it in now.indices && now[it].kind == b.kind && now[it].level == b.level && partner[it] >= 0 }
                .map { was[partner[it]] }.firstOrNull { it.kind == b.kind && it.level == b.level && (it.marker == "-") == (b.marker == "-") })
            if (like == null) return unit.repeat(b.level) + fresh0.trimStart(' ')
            var h = old.text.substring(like.from, like.body)
            if (h.isNotEmpty() && !h.last().isWhitespace() && b.toks.isNotEmpty()) h += " "
            if (like.marker != b.marker) h = if (b.marker == "-" || like.marker == "-") indent(like) + fresh0.trimStart(' ') else h.replaceFirst(like.marker!!, b.marker!!)
            if (like.box != b.box) h = Regex("\\[.?]|\\(\\s?.?\\s?\\)|[☐☑☒□]").replace(h) { "[" + style.sign(b.box!!) + "]" }
            return h
        }

        /** The words of [o] with what changed put in, or null where that can't be done a word at a time. */
        private fun words(o: Block, b: Block): String? {
            if (o.toks.isEmpty() || b.toks.isEmpty()) return null
            val same = Diff.same(o.toks.map { it.key }, b.toks.map { it.key })
            val from = IntArray(b.toks.size) { -1 }; for ((i, j) in same) from[j] = i
            // one word for another, set alike
            for ((g, h) in gaps(same, o.toks.size, b.toks.size)) if (g.count() == h.count()) for ((i, j) in g.zip(h)) if (o.toks[i].set == b.toks[j].set) from[j] = i
            fun alone(raw: String, ts: List<Tok>) = WikiText.parse("x $raw", style).blocks.singleOrNull()?.toks?.drop(1)?.map { it.key } == ts.map { it.key }
            fun dressed(ts: List<Tok>): String = ts.joinToString(" ") { it.text }.let { all -> dress(all, ts[0].set, names, style, false, brackets = brackets).let { d -> if (alone(d, ts)) d else dress(all, ts[0].set, names, style, false, true) } }
            val sb = StringBuilder()
            var j = 0; var before: How? = null
            fun add(raw: String, set: How) {
                // "**one** **two**" is "**one two**"
                val signs = if (set == before && set.link == null) dress("\n", set, names, style, false).split('\n') else emptyList()
                if (sb.isNotEmpty() && signs.size == 2 && signs[0].isNotEmpty() && sb.endsWith(signs[1] + " ") && raw.startsWith(signs[0])) { sb.setLength(sb.length - 1 - signs[1].length); sb.append(' ').append(raw, signs[0].length, raw.length) } else sb.append(raw)
                before = set
            }
            while (j < b.toks.size) {
                // as many as stood together
                var k = j + 1
                while (k < b.toks.size && from[j] >= 0 && from[k] == from[k - 1] + 1) k++
                if (j > 0) sb.append(' ')
                val ts = b.toks.subList(j, k)
                if (from[j] < 0) {
                    if (ts[0].set.link != null) while (k < b.toks.size && from[k] < 0 && b.toks[k].set == ts[0].set) k++
                    add(dressed(b.toks.subList(j, k)), ts[0].set)
                } else {
                    val were = o.toks.subList(from[j], from[j] + ts.size)
                    fun said(w: Tok, t: Tok): String? { val raw = old.text.substring(w.from, w.to); return if (w.text == t.text) raw else if (raw.contains(w.text)) raw.replaceFirst(w.text, t.text) else null }
                    val whole = StringBuilder()
                    for ((n, t) in ts.withIndex()) { if (n > 0) whole.append(old.text, were[n - 1].to, were[n].from); whole.append(said(were[n], t) ?: dress(t.text, t.set, names, style, false)) }
                    if (b.kind == Kind.RAW || alone(whole.toString().replace(Regex("\n\\s*>?\\s*"), " "), ts)) { sb.append(whole); before = null }
                    else {
                        var n = 0
                        while (n < ts.size) {
                            if (n > 0) sb.append(old.text, were[n - 1].to, were[n].from)
                            val t = ts[n]
                            // a link is one, however many words it has
                            var m = n + 1; if (t.set.link != null) while (m < ts.size && ts[m].set == t.set) m++
                            val run = ts.subList(n, m)
                            val raw = if (m == n + 1) said(were[n], t) else old.text.substring(were[n].from, were[m - 1].to).takeIf { (n until m).all { were[it].text == ts[it].text } }
                            add(raw?.takeIf { alone(it, run) } ?: dressed(run), t.set)
                            n = m
                        }
                    }
                }
                j = k
            }
            return sb.toString()
        }

        private fun table(o: Block, n: Int): String {
            val b = now[n]
            val lines = old.text.substring(o.from, o.to).split('\n')
            val rule = lines.indexOfFirst { WikiText.rule.matches(it) }
            val cols = b.rows.maxOf { it.cells.size }
            val same = Diff.same(o.rows.map { it.key }, b.rows.map { it.key })
            val from = IntArray(b.rows.size) { -1 }; for ((i, j) in same) from[j] = i
            for ((g, h) in gaps(same, o.rows.size, b.rows.size)) for ((i, j) in g.zip(h)) from[j] = i
            val wide = o.rows.all { it.cells.size == cols }
            val width = IntArray(cols) { c -> o.rows.mapNotNull { it.cellAt.getOrNull(c) }.maxOfOrNull { it.last - it.first + 1 } ?: 5 }
            val out = b.rows.indices.map { j ->
                val r = b.rows[j]; val i = from[j]
                if (i >= 0 && o.rows[i].key == r.key) return@map old.text.substring(o.rows[i].from, o.rows[i].to)
                val lead = if (i >= 0) old.text.substring(o.rows[i].from, o.rows[i].cellAt.firstOrNull()?.first?.minus(1) ?: o.rows[i].from) else ""
                lead + "|" + (0 until cols).joinToString("|") { c ->
                    val new = r.cells.getOrNull(c).orEmpty(); val was = if (i >= 0) o.rows[i].cells.getOrNull(c) else null
                    if (was != null && was.map { it.key } == new.map { it.key }) old.text.substring(o.rows[i].cellAt[c].first, o.rows[i].cellAt[c].last + 1)
                    else (" " + r.cellAt.getOrNull(c)?.let { fresh.text.substring(it.first, it.last + 1).trim() }.orEmpty() + " ").padEnd(width[c])
                } + "|"
            }.toMutableList()
            if (rule >= 0) out.add(1.coerceAtMost(out.size), if (wide) lines[rule] else "|" + "---|".repeat(cols))
            return out.joinToString("\n")
        }
    }
}

/** What lies between the pairs in [same], in both lists ([a] and [b] long). */
internal fun gaps(same: List<Pair<Int, Int>>, a: Int, b: Int): List<Pair<IntRange, IntRange>> {
    val out = ArrayList<Pair<IntRange, IntRange>>(); var x = 0; var y = 0
    for ((i, j) in same + (a to b)) { if (i > x || j > y) out.add((x until i) to (y until j)); x = i + 1; y = j + 1 }
    return out
}

/** How many empty lines the paragraph of block [i] has above it, beyond the one that parts them. */
internal fun blanks(bs: List<Block>, i: Int): Int = if (i == 0 || bs[i].kind == Kind.RAW && bs[i - 1].kind == Kind.RAW) bs[i].gap else maxOf(0, bs[i].gap - 1)

/** For each block of [new], the one of [old] it is, or was; -1 for none. [said]: what the old ones said, where that isn't their own key. */
internal fun pair(old: List<Block>, new: List<Block>, said: List<Any> = old.map { it.key }): IntArray {
    val out = IntArray(new.size) { -1 }; val taken = BooleanArray(old.size)
    val same = Diff.same(said, new.map { it.key })
    for ((i, j) in same) { out[j] = i; taken[i] = true }
    fun like(a: Block, b: Block): Double {
        val x = a.words.map { it.text }; val y = b.words.map { it.text }
        if (x.isEmpty() && y.isEmpty()) return 1.0
        return 2.0 * Diff.same(x, y).size / (x.size + y.size)
    }
    fun plain(k: Kind) = k != Kind.TABLE && k != Kind.PICTURE && k != Kind.RAW && k != Kind.TAGS
    // what was moved whole
    val left = HashMap<Any, ArrayDeque<Int>>(); for (i in old.indices) if (!taken[i] && old[i].words.isNotEmpty()) left.getOrPut(said[i]) { ArrayDeque() }.add(i)
    for (j in new.indices) if (out[j] < 0) left[new[j].key]?.removeFirstOrNull()?.let { out[j] = it; taken[it] = true }
    // what was changed where it stands
    for ((g, h) in gaps(same, old.size, new.size)) {
        val a = g.filter { !taken[it] }; val b = h.filter { out[it] < 0 }
        if (a.size == b.size && a.zip(b).all { (i, j) -> old[i].kind == new[j].kind || plain(old[i].kind) && plain(new[j].kind) && like(old[i], new[j]) >= 0.5 }) {
            for ((i, j) in a.zip(b)) { out[j] = i; taken[i] = true }
            continue
        }
        var from = 0
        for (j in b) {
            val best = (from until a.size).filter { old[a[it]].kind == new[j].kind || plain(old[a[it]].kind) && plain(new[j].kind) }.map { it to like(old[a[it]], new[j]) }.maxByOrNull { it.second } ?: continue
            if (best.second < 0.4 || b.any { k -> k > j && like(old[a[best.first]], new[k]) > best.second }) continue
            out[j] = a[best.first]; taken[a[best.first]] = true; from = best.first + 1
        }
    }
    return out
}
