package dev.voidfemme.hone.core.wiki

import dev.voidfemme.hone.core.*
import dev.voidfemme.ink.InkStroke
import java.util.IdentityHashMap

/** Makes what a wiki brings to a page. */
interface Maker {
    /** A new word saying [text], as it is asked for in [how]; [raw]: in a line kept letter for letter. [like]: a word where it goes, or instead of which it comes. */
    fun word(text: String, how: How, raw: Boolean, like: DocWord?): DocWord
    /** Handwritten [w] saying [text] now, its ink kept: it had been misread, or only a comma was added. Null: a new word is needed. */
    fun mend(w: DocWord, text: String): DocWord?
    /** The picture a page calls [target], or null when there's none here. */
    fun picture(target: String): DocFigure?
    /** A table's straight lines: each from one point to another. */
    fun rule(x0: Double, y0: Double, x1: Double, y1: Double): InkStroke
}

/** A page after an edit made in its text: how many words [kept] their ink, were [mended], or are [made] new. */
class Decoded(val doc: Doc, val kept: Int, val mended: Int, val made: Int)

object WikiRead {
    /** [page] with its text now being [text]. Whatever still says the same stays the ink it was, wherever it went. */
    fun read(page: WikiPage, text: String, style: Style, make: Maker): Decoded {
        if (text == page.text) return Decoded(page.doc, page.doc.words.size, 0, 0)
        return Reading(page, WikiText.parse(text, style), make).run()
    }

    private class Reading(val page: WikiPage, val to: WikiText, val make: Maker) {
        val doc = page.doc
        val was = page.blocks; val now = to.blocks
        val partner = pair(was, now)
        /** The old word each new one is. */
        val got = IdentityHashMap<Tok, Tok>()
        /** The old word each new one stands in place of. */
        val instead = IdentityHashMap<Tok, Tok>()
        val used: MutableSet<Tok> = java.util.Collections.newSetFromMap(IdentityHashMap())
        val rawToks: MutableSet<Tok> = java.util.Collections.newSetFromMap(IdentityHashMap())
        var kept = 0; var mended = 0; var made = 0
        val usual = doc.words.map { it.metrics.xHeight * it.size }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
            ?.let { m -> doc.words.minByOrNull { w -> kotlin.math.abs(w.metrics.xHeight * w.size - m) } }

        fun words(b: Block) = if (b.kind == Kind.PICTURE || b.kind == Kind.TAGS) emptyList() else b.words

        fun match() {
            for (b in now) if (b.kind == Kind.RAW) rawToks.addAll(b.toks)
            fun take(o: Tok, n: Tok) { got[n] = o; used.add(o) }
            val pairs = now.indices.mapNotNull { j -> partner[j].takeIf { it >= 0 }?.let { words(was[it]) to words(now[j]) } }
            val holes = ArrayList<Pair<List<Tok>, List<Tok>>>()
            for ((a, b) in pairs) {
                val same = Diff.same(a.map { it.text }, b.map { it.text })
                for ((i, j) in same) take(a[i], b[j])
                for ((g, h) in gaps(same, a.size, b.size)) if (g.count() == h.count()) holes.add(a.slice(g) to b.slice(h))
            }
            moved(::take)
            for ((a, b) in holes) for ((x, y) in a.zip(b)) if (x !in used && got[y] == null) { instead[y] = x; used.add(x) }
        }

        /** Words that went somewhere else on the page, together or one that there is only one of. */
        private fun moved(take: (Tok, Tok) -> Unit) {
            // null between blocks, so that a run stays in one
            fun left(bs: List<Block>, gone: (Tok) -> Boolean) = bs.flatMap { b -> listOf<Tok?>(null) + words(b).map { t -> t.takeIf { !gone(it) } } } + null
            val a = left(was) { it in used }; val b = left(now) { got[it] != null }
            val at = HashMap<String, ArrayList<Int>>(); a.forEachIndexed { i, t -> if (t != null) at.getOrPut(t.text) { ArrayList() }.add(i) }
            val many = HashMap<String, Int>(); for (t in b) if (t != null) many.merge(t.text, 1, Int::plus)
            val runs = ArrayList<Triple<Int, Int, Int>>()
            for (j in b.indices) { val t = b[j] ?: continue
                for (i in at[t.text].orEmpty().take(50)) {
                    if (i > 0 && j > 0 && b[j - 1] != null && a[i - 1]?.text == b[j - 1]?.text) continue
                    var n = 0; while (i + n < a.size && j + n < b.size && a[i + n] != null && b[j + n] != null && a[i + n]!!.text == b[j + n]!!.text) n++
                    val whole = a[i - 1] == null && a[i + n] == null && b[j - 1] == null && b[j + n] == null
                    if (n > 1 || whole || t.text.length > 3 && at[t.text]!!.size == 1 && many[t.text] == 1) runs.add(Triple(n, i, j))
                } }
            for ((n, i, j) in runs.sortedByDescending { it.first }) for (k in 0 until n) { val x = a[i + k]!!; val y = b[j + k]!!; if (x !in used && got[y] == null) take(x, y) }
        }

        /** The page's word for [t]; [like]: one beside it. */
        fun word(t: Tok, like: DocWord?, heading: Boolean = false): DocWord {
            val raw = t in rawToks
            val o = got[t] ?: instead[t]; val w = o?.let { page.word(it) }
            if (o != null && w != null) {
                val said = o.text == t.text
                val same = (if (said) w else if (WikiPage.isRaw(w) || o.set.made) null else make.mend(w, t.text)) ?.takeIf { raw || o.set.made == t.set.made }
                if (same != null) {
                    if (said) kept++ else mended++
                    val a = o.set; val b = t.set; val s = same.style
                    var out = same
                    if (a != b) out = out.copy(style = s.copy(
                        bold = if (a.bold != b.bold) b.bold else s.bold, italic = if (a.italic != b.italic) b.italic else s.italic,
                        underline = if (a.underline != b.underline) b.underline else s.underline, strike = if (a.strike != b.strike) b.strike else s.strike,
                        link = if (a.link != b.link) b.link else s.link))
                    if (raw != WikiPage.isRaw(out)) out = out.copy(main = out.main.map { k -> InkStroke(k.points, k.color, k.width, k.id, if (raw) k.tags + (WikiTags.AS to WikiTags.RAW) else k.tags - WikiTags.AS) })
                    return out
                }
            }
            made++
            val near = w ?: like
            // a word in a heading is as big as the heading, one put in its place elsewhere isn't
            return make.word(t.text, t.set, raw, near ?: usual).let { n -> n.copy(style = n.style.copy(bold = t.set.bold, italic = t.set.italic, underline = t.set.underline, strike = t.set.strike, link = t.set.link)) }
        }

        fun line(ts: List<Tok>): List<DocWord> {
            val near = ts.firstNotNullOfOrNull { t -> (got[t])?.let { page.word(it) } }
            var last = near
            return ts.map { t -> word(t, last).also { last = it } }
        }

        /** One paragraph coming about: the page's [src], or a new one, with [figs], then [words]. */
        private inner class Out(val src: Int, val first: Int) { val figs = ArrayList<DocItem>(); var words: List<DocWord>? = null; var indent: Int? = null; var changed = false; var blocks = 0 }

        fun run(): Decoded {
            match()
            val outs = ArrayList<Out>()
            val sets = ArrayList<Int>()
            var boxes = doc.boxes
            val perPara = HashMap<Int, Int>(); for (i in was.indices) page.ref(i).para.let { if (it >= 0) perPara.merge(it, 1, Int::plus) }
            for (j in now.indices) {
                val b = now[j]; val i = partner[j]
                if (b.kind == Kind.TAGS) continue
                val ref = if (i >= 0) page.ref(i) else null
                val o = if (i >= 0) was[i] else null
                val same = o != null && o.key == b.key
                if (ref?.table != null && ref.para < 0) {
                    if (!same) { val t = table(ref.table, o!!, b); boxes = boxes.map { x -> if (x.items.singleOrNull()?.id == ref.table.id) x.copy(items = listOf(t)) else x } }
                    continue
                }
                val src = ref?.para ?: -1
                val thing = b.kind == Kind.TABLE || b.kind == Kind.PICTURE && (ref?.figure != null || o == null || !same)
                var cur = outs.lastOrNull()
                if (cur == null || src < 0 || cur.src != src || cur.words != null) { cur = Out(src, j); outs.add(cur) }
                cur.blocks++
                if (!same) cur.changed = true
                if (b.kind == Kind.TABLE) { cur.figs.add(if (ref?.table != null) (if (same) ref.table else table(ref.table, o!!, b)) else newTable(b)); continue }
                if (thing) {
                    val target = b.toks[0].text
                    val fig = if (same) ref!!.figure else was.indices.firstOrNull { was[it].kind == Kind.PICTURE && was[it].toks[0].text == target && page.ref(it).figure != null && it !in partner }?.let { page.ref(it).figure } ?: make.picture(target)
                    if (fig != null) { cur.figs.add(fig); continue }
                    // nothing to show: its line, as it is
                    cur.words = to.text.substring(b.from, b.to).trim().split(Regex("\\s+")).map { made++; make.word(it, How(), true, usual) }
                    continue
                }
                if (same && src >= 0) { cur.words = doc.paragraphs[src].items.filterIsInstance<DocWord>(); kept += cur.words!!.size; if (b.kind == Kind.ITEM || b.kind == Kind.TODO) cur.indent = set(sets, b.level, doc.paragraphs[src].indent); continue }
                cur.words = text(b, o, ref)
                cur.indent = when (b.kind) {
                    Kind.ITEM, Kind.TODO -> set(sets, b.level, if (o != null && o.level == b.level && src >= 0 && (o.kind == Kind.ITEM || o.kind == Kind.TODO)) doc.paragraphs[src].indent else null)
                    Kind.RAW -> if (o?.kind == Kind.RAW && src >= 0) doc.paragraphs[src].indent else to.text.substring(b.from, b.to).takeWhile { it == ' ' || it == '\t' }.fold(0) { n, c -> if (c == '\t') n + 4 else n + 1 } / 4
                    else -> if (o != null && (o.kind == b.kind || o.kind != Kind.ITEM && o.kind != Kind.TODO && o.kind != Kind.RAW)) null else 0
                }
            }
            // a free table that is gone from the text is gone from the page
            for (i in was.indices) page.ref(i).let { r -> if (r.table != null && r.para < 0 && i !in partner) boxes = boxes.filter { it.items.singleOrNull()?.id != r.table.id } }

            val out = ArrayList<Paragraph>()
            // paragraphs that say nothing in text stay after the one they are after
            val silent = doc.paragraphs.indices.filter { it !in perPara }
            fun quiet(after: Int) { var k = after + 1; while (k in silent) { out.add(doc.paragraphs[k]); k++ } }
            val seen = HashSet<Int>()
            quiet(-1)
            for (c in outs) {
                val p = doc.paragraphs.getOrNull(c.src)
                val again = p != null && !seen.add(c.src)
                val gap = blanks(now, c.first).let { g -> val i = partner[c.first]; if (p != null && !again && i >= 0 && g == blanks(was, i)) p.blank else g }
                val indent = c.indent ?: p?.indent ?: 0
                val whole = p != null && !again && !c.changed && c.blocks == perPara[c.src]
                out.add(if (whole) p!!.copy(blank = gap, indent = indent) else Paragraph(items(p, c), gap, indent, p?.frame ?: out.lastOrNull()?.frame ?: doc.paragraphs.firstOrNull()?.frame ?: 0))
                if (p != null && !again) quiet(c.src)
            }
            for (k in silent) if (out.none { it === doc.paragraphs[k] }) out.add(doc.paragraphs[k])
            return Decoded(doc.copy(paragraphs = out, boxes = boxes, meta = tags()), kept, mended, made)
        }

        /** How far in, in tabs, a line of a list goes to be [level] deep under the ones before it: as [mine], if that does it. */
        private fun set(sets: ArrayList<Int>, level: Int, mine: Int?): Int {
            val over = sets.getOrNull(level - 1) ?: -1; val beside = sets.getOrNull(level)
            val at = mine?.takeIf { it > over && (beside == null || it <= beside) } ?: beside ?: (over + 1)
            while (sets.isNotEmpty() && sets.last() >= at) sets.removeAt(sets.lastIndex)
            sets.add(at); return at
        }

        /** Its drawings where they were among the words. */
        private fun items(p: Paragraph?, c: Out): List<DocItem> {
            val ws = c.words.orEmpty(); val at = ws.map { it.id }.toSet()
            val after = LinkedHashMap<Long, ArrayList<DocItem>>(); val first = ArrayList<DocItem>()
            for (f in c.figs) {
                val k = p?.items?.indexOfFirst { it.id == f.id } ?: -1
                val before = if (k < 0) null else p!!.items.take(k).lastOrNull { it is DocWord && it.id in at }
                if (before == null) first.add(f) else after.getOrPut(before.id) { ArrayList() }.add(f)
            }
            return first + ws.flatMap { listOf<DocItem>(it) + after[it.id].orEmpty() }
        }

        /** The words of block [b], which was [o]: its number, box or "#" first. */
        private fun text(b: Block, o: Block?, ref: Ref?): List<DocWord> {
            var ws = line(b.toks)
            val old = ref?.marks.orEmpty()
            val signs = old.filter { MarginMarks.isMark(it) && it.text?.text == null }
            fun make(s: String) = make.word(s, How(), false, ws.firstOrNull() ?: usual).let { w -> w.copy(main = w.main.map { k -> InkStroke(k.points, k.color, k.width, k.id, k.tags + (Tags.AUTO_MARKER to "1")) }) }
            var marks: List<DocWord> = when (b.kind) {
                Kind.TODO -> {
                    val mine = if (o?.kind == Kind.TODO && old.isNotEmpty()) old else signs + make("[]").boxed(BoxState.OPEN)
                    val state = BoxState.of(mine.last(), Lists.todoText(mine, mine.size))
                    if (state == b.box) mine else mine.dropLast(1) + mine.last().boxed(b.box!!)
                }
                Kind.ITEM -> if (o?.kind == Kind.ITEM && o.marker == b.marker && old.isNotEmpty()) old else signs + make(b.marker!!)
                Kind.HEADING -> if (o?.kind == Kind.HEADING) old else signs
                else -> signs
            }
            val quote = b.kind == Kind.QUOTE
            ws = ws.mapIndexed { k, w ->
                var s = w.style.copy(quote = quote, heading = 0)
                if (k == 0 && b.kind == Kind.HEADING) {
                    val hashes = marks.sumOf { m -> m.text?.text?.trim()?.takeIf { t -> t.isNotEmpty() && t.all { it == '#' } }?.length ?: 0 }.coerceAtMost(4)
                    s = s.copy(heading = if (hashes == b.level) 0 else b.level, notHeading = w.text?.text?.startsWith("#") == true)
                } else if (k == 0 && marks.size == signs.size && b.kind != Kind.RAW) s = s.copy(notHeading = o?.kind == Kind.HEADING || w.text?.text?.startsWith("#") == true)
                if (s == w.style) w else w.copy(style = s)
            }
            if (b.kind == Kind.RAW) marks = emptyList()
            return marks + ws
        }

        private fun table(t: DocTable, o: Block, b: Block): DocTable {
            var out = t
            fun cells(b: Block, c: Int) = b.rows.map { r -> r.cells.getOrNull(c).orEmpty().map { it.text } }
            fun wide(b: Block) = b.rows.maxOf { it.cells.size }
            // rows, then columns: which of the new ones were there
            val rows = Diff.same(o.rows.map { it.key }, b.rows.map { it.key }).toMutableList().also { s -> for ((g, h) in gaps(s.toList(), o.rows.size, b.rows.size)) s.addAll(g.zip(h)); s.sortBy { it.first } }
            val both = rows.map { it.first } to rows.map { it.second }
            val cols = Diff.same((0 until wide(o)).map { c -> cells(o, c).slice(both.first) }, (0 until wide(b)).map { c -> cells(b, c).slice(both.second) }).toMutableList()
                .also { s -> for ((g, h) in gaps(s.toList(), wide(o), wide(b))) s.addAll(g.zip(h)); s.sortBy { it.first } }
            fun fit(same: List<Pair<Int, Int>>, had: Int, want: Int, column: Boolean) {
                val stay = same.map { it.first }.toSet(); val there = same.map { it.second }.toSet()
                // new ones first: the last row can't be taken away
                val at = ArrayList((0 until had).map { it })
                for (n in 0 until want) if (n !in there) {
                    val before = same.lastOrNull { it.second < n }?.first
                    var k = if (before == null) 0 else at.indexOf(before) + 1
                    while (before != null && k < at.size && at[k] == -1) k++
                    if (before == null) while (k < at.size && at[k] == -1) k++
                    if (k == 0) {
                        // above the first: one under it, and what it said moves down
                        out = out.withAdded(0, column)
                        val g = out.grid
                        val cs = out.cells.toMutableList()
                        if (column) for (r in 0 until g.rowCount) { cs[r * g.columns + 1] = cs[r * g.columns]; cs[r * g.columns] = emptyList() }
                        else for (c in 0 until g.columns) { cs[g.columns + c] = cs[c]; cs[c] = emptyList() }
                        out = out.copy(cells = cs)
                    } else out = out.withAdded(k - 1, column)
                    at.add(k, -1)
                }
                for (k in at.indices.reversed()) if (at[k] >= 0 && at[k] !in stay) out = out.without(k, column)
            }
            fit(rows, o.rows.size, b.rows.size, false); fit(cols, wide(o), wide(b), true)
            val things = out.cells.map { c -> c.filter { it !is DocWord } }
            return out.copy(cells = out.cells.indices.map { k -> line(b.rows.getOrNull(k / out.grid.columns)?.cells?.getOrNull(k % out.grid.columns).orEmpty()) + things[k] })
        }

        private fun newTable(b: Block): DocTable {
            val xh = usual?.let { it.metrics.xHeight * it.size } ?: 40.0
            val n = b.rows.maxOf { it.cells.size }.coerceAtLeast(1)
            val wide = (0 until n).map { c -> b.rows.maxOf { r -> r.cells.getOrNull(c).orEmpty().maxOfOrNull { it.text.length } ?: 0 }.coerceIn(3, 12) * 0.9 * xh + 2 * xh }
            val x = wide.runningFold(0.0) { a, w -> a + w }; val y = (0..b.rows.size).map { it * 3.0 * xh }
            val lines = x.map { make.rule(it, y.first(), it, y.last()) } + y.map { make.rule(x.first(), it, x.last(), it) }
            return DocTable.of(lines, TableGrid(x, y), xh).let { t -> t.copy(cells = t.cells.indices.map { k -> line(b.rows[k / n].cells.getOrNull(k % n).orEmpty()) }) }
        }

        private fun tags(): DocMeta {
            fun said(bs: List<Block>) = bs.firstOrNull { it.kind == Kind.TAGS }?.toks?.map { it.text }.orEmpty()
            val a = said(was); val b = said(now)
            val gone = a.map { it.lowercase() }.toSet() - b.map { it.lowercase() }.toSet(); val new = b.filter { t -> a.none { it.equals(t, true) } }.distinctBy { it.lowercase() }
            if (gone.isEmpty() && new.isEmpty()) return doc.meta
            fun goes(t: String?) = t != null && WikiPage.tag(DocTags.clean(t)).lowercase() in gone
            return doc.meta.copy(tags = doc.meta.tags.filter { !goes(it) } + new, head = doc.meta.head.filter { !goes(DocTags.of(it)) })
        }
    }
}
