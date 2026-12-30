package dev.voidfemme.hone.core

/*
 * What a gathered list (Gather.kt) can find besides to-dos: headings, the lines around links, and the
 * writing a page takes its name from. A list's own sentence is never any of these.
 */

/** A heading with the words you see of it (no "#", no mark from the margin). [go]: where it is. */
class HeadLine(val text: String, val level: Int, val words: List<DocWord>) { val go: Long get() = words.first().id }

/** The headings in the text, in order, lists' sentences left out. */
fun Doc.headLines(): List<HeadLine> = headings().mapNotNull { h ->
    val p = paragraphs[h.paragraph]
    if (Gather.isSentence(p)) return@mapNotNull null
    val ws = p.items.filterIsInstance<DocWord>()
    val seen = ws.drop(ws.indexOfFirst { it.id == h.first.id }.coerceAtLeast(0)).filterNot { MarginMarks.isMark(it) }
    if (seen.isEmpty() || seen.all { w -> w.text?.text?.trim()?.let { t -> t.isNotEmpty() && t.all { it == '#' } } == true }) null else HeadLine(h.text, h.level, seen)
}

/**
 * A link and the writing it is in: [words], with more [before] or [after] them in the paragraph. No words: a
 * drawing links, or ([picture]) a picture. [go]: the first thing in it that links.
 */
class LinkLine(val go: Long, val words: List<DocWord>, val before: Boolean = false, val after: Boolean = false, val picture: Boolean = false)

/** The words shown around a link in a long paragraph, and how many of them come before it. */
private const val AROUND = 14
private const val BEFORE = 5

/** Everything that links to page [target], each with what is written around it: in the text, in tables and in free blocks. */
fun Doc.linkLines(target: String): List<LinkLine> {
    fun DocItem.links() = WordStyle.linkedDoc((this as? DocWord)?.style?.link ?: (this as? DocFigure)?.link) == target
    fun lines(items: List<DocItem>): List<LinkLine> {
        val out = ArrayList<LinkLine>()
        // a box isn't shown: it would look as if it could be ticked
        val ws = items.drop(Lists.todo(items)?.first ?: 0).filterIsInstance<DocWord>().filterNot { MarginMarks.isMark(it) }
        var shown = 0
        for ((i, w) in ws.withIndex()) if (i >= shown && w.links()) {
            val a = if (ws.size <= AROUND) 0 else maxOf(shown, minOf(i - BEFORE, ws.size - AROUND)); val b = minOf(ws.size, a + AROUND)
            out.add(LinkLine(w.id, ws.subList(a, b), a > 0, b < ws.size)); shown = b
        }
        for (f in items) if (f is DocFigure && f.links()) out.add(LinkLine(f.id, emptyList(), picture = f.imageFile != null))
        for (t in items) if (t is DocTable) for (c in t.cells) out.addAll(lines(c))
        return out
    }
    return paragraphs.filterNot { Gather.isSentence(it) }.flatMap { lines(it.items) } + boxes.flatMap { lines(it.items) }
}

/** The words the page takes its name from ([title]); empty when you typed a name, or there are none. */
fun Doc.titleWords(): List<DocWord> {
    if (!meta.title.isNullOrBlank()) return emptyList()
    val h = headings().firstOrNull()?.takeIf { it.text.isNotBlank() && it.text != "…" }
    val ws = if (h != null) headLines().firstOrNull { it.text == h.text }?.words.orEmpty() else words.take(6)
    return if (ws.none { it.text?.text != null } || ws.any { it.main.firstOrNull()?.tags?.containsKey(Gather.TAG) == true }) emptyList() else ws
}

/** Tags written by hand that haven't been read, so what they say isn't known. */
fun Doc.unreadTags(): Int = meta.head.count { it.text == null }
