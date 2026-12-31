package dev.voidfemme.hone.core.wiki

import dev.voidfemme.hone.core.*
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

/** Pages as wiki text and back: what nobody touched stays as it was, on both sides. */
class WikiTest {
    /** Words are a line as long as they are; ones from the wiki are marked as its. */
    private class Make : Maker {
        fun ink(n: Int, tags: Map<String, String>) = InkStroke(listOf(InkPoint(0f, 60f, 1f, 0f, 0f, 0), InkPoint(20f * n, 100f, 1f, 0f, 0f, 9)), 0, 4f, tags = tags)
        fun word(t: String, tags: Map<String, String> = emptyMap()) = DocWord(Doc.newId(), listOf(ink(t.length, tags)), emptyList(), LineMetrics(Line(0.0, 100.0), 40.0, 0.0, true), WordText(t, null, 1.0, confirmed = true))
        override fun word(text: String, how: How, raw: Boolean, like: DocWord?) =
            word(text, mapOf(WikiTags.BY to WikiTags.WIKI) + (if (raw) mapOf(WikiTags.AS to WikiTags.RAW) else if (how.made) mapOf(WikiTags.AS to WikiTags.HAND) else emptyMap()))
        override fun mend(w: DocWord, text: String) = if (WikiTags.BY !in w.main[0].tags && w.text?.text == null) w.corrected(WordText(text, null, 1.0, confirmed = true)) else null
        override fun picture(target: String) = if (target.endsWith("gone.png")) null else DocFigure(Doc.newId(), listOf(ink(3, mapOf("name" to target))))
        override fun rule(x0: Double, y0: Double, x1: Double, y1: Double) = InkStroke(listOf(InkPoint(x0.toFloat(), y0.toFloat(), 1f, 0f, 0f, 0), InkPoint(x1.toFloat(), y1.toFloat(), 1f, 0f, 0f, 9)), 0, 4f, tags = mapOf(Tags.KIND to Tags.TABLE))
    }
    private val make = Make()
    private val md = Style(Syntax.MARKDOWN); private val wiki = Style(Syntax.WIKI)
    private val names = Names({ it.removePrefix("wiki:") }, { f -> f.strokes[0].tags["name"] ?: "drawing-${f.id}.png" })
    private val empty = Doc.empty("d")

    private fun Doc.text(s: Style, was: String? = null, seen: String? = null) = WikiPage.of(this, s, names, was, seen)
    private fun Doc.plain(s: Style, was: String) = WikiPage.plainly(this, s, names, was)
    private fun String.page(s: Style) = WikiRead.read(empty.text(s), this, s, make).doc
    private fun Doc.edit(s: Style, was: String, to: String) = WikiRead.read(text(s, was, plain(s, was)), to, s, make)
    private fun Doc.says() = paragraphs.map { p -> p.items.filterIsInstance<DocWord>().joinToString(" ") { it.text?.text ?: "…" } }
    private fun Doc.w(s: String) = words.first { it.text?.text == s }

    // ---------- random pages ----------

    private val plain = "the a of ink pages, river stone. walking quietly; under (old) lamps and 12 apples don't stop wonderful hello morning: bread salt".split(' ')
    private fun Random.of(l: List<String>) = l[nextInt(l.size)]
    private fun Random.word(s: Style): String = if (nextInt(6) > 0) of(plain) else of(
        if (s.markdown) listOf("**bold**", "**two bold** words", "*slanted*", "_lean in_", "***both***", "~~gone~~", "<u>under it</u>", ";;by hand;;", "[[Page]]", "[[Some Page|shown so]]", "[a link](Other%20Page)", "https://a.org/b_c", "(https://a.org),", "`code  x`", "\$a b\$", "2*3", "snake_case_x", "...", "#tag", "a_b", "**not closed", "[x]", "…", "<u>**deep**</u>", "==hm==", "!", "* *", "__strong__,", "50%", "a|b", "–")
        else listOf("*bold*", "*two bold* words", "_lean in_", "_*both*_", "~~gone~~", "<u>under it</u>", ";;by hand;;", "[[Page]]", "[[Some Page|shown so]]", "https://a.org/b_c", "`code  x`", "\$a b\$", "2*3", "snake_case_x", "...", "#tag", "a_b", "*not closed", "[x]", "…", "x^2^", ",,low,,", "a = b", "!", "50%", "a|b", "–"))
    private fun Random.line(s: Style, n: Int = 1 + nextInt(9)) = List(n) { word(s) }.joinToString(if (nextInt(15) == 0) "  " else " ")
    private fun Random.wrapped(s: Style, lead: String): String {
        var line = ""; val out = ArrayList<String>()
        repeat(12 + nextInt(30)) { val w = word(s); if (line.length + w.length > 74) { out.add(line); line = w } else line = if (line.isEmpty()) w else "$line $w" }
        return (out + line).joinToString("\n$lead")
    }
    private fun Random.block(s: Style): String = when (nextInt(12)) {
        0 -> (1 + nextInt(5)).let { n -> if (s.markdown) "#".repeat(n) + " " + of(plain) + " " + line(s, 2) + (if (nextInt(4) == 0) " ##" else "") else "=".repeat(n) + " " + of(plain) + " " + line(s, 2) + " " + "=".repeat(n) }
        1, 2 -> List(2 + nextInt(4)) { k -> "    ".repeat(if (k == 0) 0 else nextInt(3)) + of(listOf("- ", "* ", "- ")) + of(plain) + " " + line(s) }.joinToString("\n")
        3 -> of(listOf("  ", "    ", "\t")).let { t -> List(2 + nextInt(5)) { k -> t.repeat(if (k == 0) 0 else nextInt(3)) + "- [" + of(listOf(" ", ".", "o", "O", "X", "-")) + "] " + line(s) }.joinToString("\n") }
        4 -> List(2 + nextInt(3)) { k -> "${k + 1}${if (nextInt(9) == 0) ")" else "."} " + line(s) }.joinToString("\n")
        5 -> if (s.markdown) of(listOf("```python\ndef f(x):\n    return  x * 2\n\nf(3)\n```", "~~~\n- not a list\n~~~", "---", "\$\$\na = b\n\$\$", "<!-- a\nnote -->", "%% a comment"))
             else of(listOf("{{{python\ndef f(x):\n    return  x * 2\n\nf(3)\n}}}", "%title Page", "----", "{{\$\na = b\n}}\$", "%% a comment", "%%+ two\nlines +%%"))
        6 -> List(2 + nextInt(3)) { "|" + List(3) { " " + (if (nextInt(4) == 0) "" else line(s, 1 + nextInt(2)).replace("|", "/")) + " " }.joinToString("|") + "|" }.toMutableList().also { if (s.markdown || nextInt(2) == 0) it.add(1, "|-----|:---:|---|") }.joinToString("\n")
        7 -> if (s.markdown) of(listOf("![a](img/one.png)", "![](gone.png)", "![x y](two%20words.png \"title\")")) else of(listOf("{{img/one.png}}", "{{gone.png|alt}}", "{{file:three.png}}"))
        8 -> "> " + wrapped(s, "> ")
        9 -> "- " + wrapped(s, "  ")
        10 -> wrapped(s, "")
        else -> line(s)
    }
    private fun Random.page(s: Style): String {
        val sb = StringBuilder()
        if (s.markdown && nextInt(6) == 0) sb.append("---\ntitle: A page\ntags: [a]\n---\n")
        if (nextInt(4) == 0) sb.append(":one:two:\n")
        repeat(1 + nextInt(8)) { sb.append("\n".repeat(of(listOf("1", "1", "1", "0", "2")).toInt())).append(block(s)).append(if (nextInt(12) == 0) "  \n" else "\n") }
        return if (nextInt(5) == 0) sb.toString().trimEnd('\n') else sb.toString()
    }
    /** An edit or two, as in an editor: lines moved, taken out, written; words changed. */
    private fun Random.edit(t: String, s: Style): String {
        var ls = t.split('\n').toMutableList()
        repeat(1 + nextInt(3)) {
            val i = nextInt(ls.size)
            when (nextInt(6)) {
                0 -> ls.add(i, block(s))
                1 -> if (ls.size > 1) ls.removeAt(i)
                2 -> { val l = ls.removeAt(i); ls.add(nextInt(ls.size + 1), l) }
                3 -> ls[i] = ls[i].split(' ').toMutableList().also { it.add(nextInt(it.size + 1), word(s)) }.joinToString(" ")
                4 -> ls[i] = ls[i].split(' ').toMutableList().also { it.removeAt(nextInt(it.size)) }.joinToString(" ")
                else -> ls[i] = ls[i].split(' ').toMutableList().also { it[nextInt(it.size)] = word(s) }.joinToString(" ")
            }
            ls = ls.joinToString("\n").split('\n').toMutableList()
        }
        return ls.joinToString("\n")
    }

    private fun each(n: Int, f: (Style, Int) -> Unit) {
        val bad = ArrayList<Throwable>()
        for (s in listOf(md, wiki)) for (seed in 0 until n) try { f(s, seed) } catch (e: Throwable) { bad.add(e) }
        if (bad.isNotEmpty()) throw AssertionError("${bad.size} went wrong. " + bad.minBy { it.message?.length ?: 0 }.message, bad.minBy { it.message?.length ?: 0 })
    }
    private fun keys(t: String, s: Style) = WikiText.parse(t, s).blocks.map { it.key }
    /** That [page], written plainly, says what [t] does. */
    private fun same(what: String, t: String, page: WikiPage, s: Style) {
        val w = WikiText.parse(t, s); val a = w.blocks; val b = page.blocks; val k = a.indices.firstOrNull { a[it].key != b.getOrNull(it)?.key } ?: if (b.size > a.size) a.size else return
        fun at(w: WikiText) = w.blocks.getOrNull(k)?.let { "${it.key}\n${w.text.substring(it.from, it.to)}" }
        throw AssertionError("$what, block $k:\n${at(w)}\n---- is written\n${at(page.wiki)}")
    }

    @Test fun whatIsReadIsWrittenTheSame() {
        each(1200) { s, seed ->
            val t = Random(seed).page(s)
            val d = t.page(s)
            assertEquals("seed $seed ${s.syntax}", t, d.text(s, t, d.plain(s, t)).text)
        }
    }

    @Test fun aPageSaysAllOfItsFile() {
        // but where a sign with no partner stands among others, which can't be said again
        val bad = ArrayList<String>()
        for (s in listOf(md, wiki)) for (seed in 0 until 1200) {
            val r = Random(seed); val t = r.page(s); val to = r.edit(t, s); val e = t.page(s).edit(s, t, to).doc
            try { same("seed $seed ${s.syntax}", to, WikiPage.plain(e, s, names, WikiText.parse(to, s)), s) } catch (x: AssertionError) { bad.add(x.message!!) }
        }
        val clear = bad.filter { "*not closed" !in it }
        assertTrue("${bad.size}, ${clear.size} of them clear: ${clear.sortedBy { it.length }.take(3)}", clear.isEmpty() && bad.size < 60)
    }

    @Test fun anEditInTextIsOnThePage() {
        each(1200) { s, seed ->
            val r = Random(seed); val t = r.page(s); val d = t.page(s); val to = r.edit(t, s)
            val e = d.edit(s, t, to).doc
            assertEquals("seed $seed ${s.syntax}", to, e.text(s, to, e.plain(s, to)).text)
            assertEquals("seed $seed ${s.syntax}: ${e.words.groupBy { it.id }.values.filter { it.size > 1 }.map { it[0].text?.text }} once in\n$to\n---- was\n$t", e.words.size, e.words.map { it.id }.toSet().size)
        }
    }

    @Test fun wordsNobodyTouchedKeepTheirInk() {
        var stay = 0; var all = 0
        for (seed in 0 until 1000) {
            val r = Random(seed); val t = r.page(md); val d = t.page(md); val to = r.edit(t, md)
            val e = d.edit(md, t, to).doc
            val had = d.words.groupingBy { it.text?.text }.eachCount(); val has = e.words.groupingBy { it.text?.text }.eachCount()
            all += has.entries.sumOf { (k, n) -> minOf(n, had[k] ?: 0) }
            val ids = d.words.map { it.id }.toSet(); stay += e.words.count { it.id in ids }
        }
        assertTrue("$stay of $all", stay >= 0.985 * all)
    }

    @Test fun anEditOnThePageChangesOnlyItsLine() {
        each(1000) { s, seed ->
            val r = Random(seed); val t = r.page(s); val d = t.page(s)
            val at = d.paragraphs.indices.filter { i -> d.paragraphs[i].items.count { it is DocWord && !WikiPage.isRaw(it) } > 3 }.ifEmpty { return@each }.let { it[r.nextInt(it.size)] }
            val p = d.paragraphs[at]; val k = 3.coerceAtMost(p.items.size - 1)
            val e = d.copy(paragraphs = d.paragraphs.toMutableList().also { it[at] = p.copy(items = p.items.toMutableList().also { l -> if (r.nextInt(2) == 0) l.removeAt(k) else l.add(k, make.word("added")) }) })
            val out = e.text(s, t, d.plain(s, t)).text
            // as many lines as the paragraph had may be put together anew, no more
            val a = t.split('\n'); val b = out.split('\n')
            val same = Diff.same(a, b).size
            val most = WikiText.parse(t, s).blocks.maxOf { t.substring(it.from, it.to).count { c -> c == '\n' } + 1 }
            assertTrue("seed $seed ${s.syntax}: ${a.size - same} lines\n$t\n----\n$out", a.size - same <= most)
        }
    }

    // ---------- what each thing becomes ----------

    @Test fun aPageOfYoursIsWrittenAsAWikiWould() {
        fun p(vararg s: String, indent: Int = 0, blank: Int = 0) = Paragraph(s.map { make.word(it) }, blank, indent)
        val d = empty.copy(paragraphs = listOf(p("#", "Garden"), p("Two", "words"), p("-", "[]", "water"), p("[x]", "weed", indent = 1), p("[-]", "mow", indent = 1), p("1.", "first"), p("2.", "second"), p("•", "dot")), meta = DocMeta(tags = listOf("green thumb")))
        assertEquals(":green_thumb:\n\n# Garden\n\nTwo words\n\n- [ ] water\n    - [X] weed\n    - [-] mow\n1. first\n2. second\n- dot\n", d.text(md).text)
        assertEquals(":green_thumb:\n\n= Garden =\n\nTwo words\n\n- [ ] water\n    - [X] weed\n    - [-] mow\n1. first\n2. second\n- dot\n", d.text(wiki).text)
        val e = d.edit(md, d.text(md).text, d.text(md).text.replace("[ ] water", "[o] water").replace("Two words", "Two more words").replace("thumb:", "thumb:shed:")).doc
        assertEquals(listOf("# Garden", "Two more words", "- [] water", "[x] weed", "[-] mow", "1. first", "2. second", "• dot"), e.says())
        assertEquals(BoxState.HALF, e.todos()[0].state)
        assertEquals(listOf("green thumb", "shed"), e.allTags())
        for (w in d.words) if (w.text?.text != "[]") assertTrue("${w.text?.text} is the same ink", e.words.any { it === w })
    }

    @Test fun howWordsAreSetGoesBothWays() {
        val t = "a **bold thing** and <u>under</u> it, *leaning* ~~gone~~ [[Page|over there]] ;;by hand;;\n"
        val d = t.page(md)
        assertTrue(d.w("bold").style.bold && d.w("thing").style.bold && !d.w("a").style.bold)
        assertTrue(d.w("under").style.underline); assertTrue(d.w("leaning").style.italic); assertTrue(d.w("gone").style.strike)
        assertEquals("wiki:Page", d.w("over").style.link); assertEquals(WikiTags.HAND, d.w("hand").main[0].tags[WikiTags.AS])
        val e = d.edit(md, t, t.replace("**", "").replace("<u>", "").replace("</u>", "")).doc
        assertTrue(!e.w("bold").style.bold && !e.w("under").style.underline)
        assertEquals("set otherwise, still the same ink", d.w("bold").id, e.w("bold").id)
        val u = d.update(d.w("it,").id) { w -> (w as DocWord).copy(style = w.style.copy(underline = true)) }
        assertEquals(t.replace("<u>under</u> it,", "<u>under it,</u>"), u.text(md, t).text.let { x -> if ("</u> <u>" in x) x.replace("</u> <u>", " ") else x })
    }

    @Test fun aWordNobodyHadReadKeepsItsInkWhenYouSayWhatItIs() {
        val w = make.word("x").copy(text = null)
        val d = empty.copy(paragraphs = listOf(Paragraph(listOf(make.word("one"), w, make.word("three")))))
        assertEquals("one … three\n", d.text(md).text)
        val e = d.edit(md, "one … three\n", "one two three\n")
        assertEquals("two", e.doc.words[1].text?.text); assertEquals(w.id, e.doc.words[1].id); assertEquals(w.main, e.doc.words[1].main); assertEquals(1, e.mended); assertEquals(0, e.made)
    }

    @Test fun tablesGrowAndShrink() {
        val t = "| a | b |\n|---|---|\n| c | d |\n"
        val d = t.page(md); val table = d.paragraphs.single().items.single() as DocTable
        assertEquals(2, table.grid.columns); assertEquals(2, table.grid.rowCount)
        fun cells(d: Doc) = (d.paragraphs.single().items.single() as DocTable).rows().map { r -> r.map { c -> c.joinToString(" ") { it.text?.text ?: "" } } }
        for (to in listOf("| z | y |\n|---|---|\n| a | b |\n| c | d |\n", "| a | n | b |\n|---|---|---|\n| c | m | d |\n", "| n | a | b |\n|---|---|---|\n| m | c | d |\n", "| c | d |\n", "| b |\n|---|\n| d |\n")) {
            val e = d.edit(md, t, to).doc
            assertEquals(WikiText.parse(to, md).blocks.single().rows.map { r -> r.cells.map { c -> c.joinToString(" ") { it.text } } }, cells(e))
            assertEquals(table.id, e.paragraphs.single().items.single().id)
            for (w in d.words) if (" ${w.text?.text} " in to) assertTrue("${w.text?.text} in\n$to", e.words.any { it === w })
        }
    }

    @Test fun numbersSetInBoldAreNoList() {
        val long = "a line that is as long as a line of a paragraph can well be"; val t = "```\n```\n**5. Write it.** $long\n\n**6. Read it.** $long\n"
        val d = t.page(md); val more = d.copy(paragraphs = d.paragraphs + Paragraph(listOf(make.word("new"))))
        assertEquals(t + "\nnew\n", more.text(md, t, d.plain(md, t)).text)
    }

    @Test fun aDrawingStaysAmongItsWords() {
        val fig = DocFigure(Doc.newId(), listOf(make.ink(3, mapOf("name" to "d.png"))))
        val d = empty.copy(paragraphs = listOf(Paragraph(listOf(make.word("left"), fig, make.word("right"))), Paragraph(listOf(make.word("end")))))
        val t = d.text(md).text
        assertEquals("![drawing](d.png)\n\nleft right\n\nend\n", t)
        val e = d.edit(md, t, t.replace("right", "right there")).doc
        assertEquals(listOf(d.paragraphs[0].items[0], fig, d.paragraphs[0].items[2]), e.paragraphs[0].items.take(3)); assertEquals(4, e.paragraphs[0].items.size)
        val moved = d.edit(md, t, "end\n\n![drawing](d.png)\n\nleft right\n").doc
        assertEquals(setOf<DocItem>(fig) + d.words, moved.paragraphs.flatMap { it.items }.toSet())
        assertTrue(d.edit(md, t, "left right\n\nend\n").doc.paragraphs.none { p -> p.items.any { it is DocFigure } })
    }

    // ---------- two edits at once ----------

    @Test fun editsApartGoTogether() {
        val o = "one two three\n\nfour five six\n"
        assertEquals("one 2 three four\n\nfour five 6\n", Merge.text(Merge.parts(o, "one 2 three\n\nfour five 6\n", "one two three four\n\nfour five six\n"), emptyList()))
        val p = Merge.parts("a b c", "a x c", "a y c")
        assertNull(Merge.text(p, emptyList()))
        assertEquals(Merge.Part.Clash("b", "x", "y"), p.single { it is Merge.Part.Clash })
        assertEquals(listOf("a x c", "a y c", "a x y c"), Merge.Pick.entries.map { Merge.text(p, listOf(it)) })
    }

    @Test fun noEditIsLostWhenTwoGoTogether() {
        for (seed in 0 until 1200) {
            val r = Random(seed); val o = r.page(md); val a = r.edit(o, md); val b = r.edit(o, md)
            assertEquals(a, Merge.text(Merge.parts(o, a, o), emptyList())); assertEquals(b, Merge.text(Merge.parts(o, o, b), emptyList()))
            val parts = Merge.parts(o, a, b); val n = parts.count { it is Merge.Part.Clash }
            for (pick in Merge.Pick.entries) assertNotNull(Merge.text(parts, List(n) { pick }))
            // every word only one side has is there, whichever is picked for the rest
            fun bag(t: String) = t.split(Regex("\\s+")).filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
            val both = bag(Merge.text(parts, List(n) { Merge.Pick.BOTH })!!); val was = bag(o)
            for (side in listOf(a, b)) for ((w, c) in bag(side)) if (w !in was) assertTrue("seed $seed: $w", (both[w] ?: 0) > 0)
        }
    }

    @Test fun theShortestDifferenceIsFound() {
        val r = Random(1)
        repeat(2000) {
            val a = List(r.nextInt(12)) { r.nextInt(4) }; val b = List(r.nextInt(12)) { r.nextInt(4) }
            val best = Array(a.size + 1) { IntArray(b.size + 1) }
            for (i in a.indices.reversed()) for (j in b.indices.reversed()) best[i][j] = if (a[i] == b[j]) best[i + 1][j + 1] + 1 else maxOf(best[i + 1][j], best[i][j + 1])
            val s = Diff.same(a, b)
            assertTrue(s.all { (i, j) -> a[i] == b[j] } && s.zipWithNext().all { (x, y) -> x.first < y.first && x.second < y.second })
            assertEquals("$a $b", best[0][0], s.size)
        }
    }
}
