package dev.voidfemme.hone.core.link

import dev.voidfemme.hone.core.*
import dev.voidfemme.hone.core.wiki.*
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import java.io.File

/** Pages as Hone has them, without a tablet: words are a line as long as they are. */
class PagesInMemory : Pages {
    val docs = java.util.concurrent.ConcurrentHashMap<String, Doc>(); val stamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
    val removed = ArrayList<Doc>(); var loads = 0; private var n = 0L
    /** Something that happens on the page between looking at it and putting it back, once. */
    var meanwhile: (() -> Unit)? = null
    override fun ids() = docs.keys.sorted()
    override fun stamp(id: String) = stamps[id] ?: 0
    override fun load(id: String): Doc? { loads++; return docs[id] }
    override fun title(d: Doc) = d.title()
    override fun newId() = "doc-%06d".format(docs.size + removed.size + 1)
    @Synchronized override fun put(was: Doc?, now: Doc): Boolean { meanwhile?.let { meanwhile = null; it() }; if (docs[now.id] !== was) return false; set(now); return true }
    @Synchronized fun set(d: Doc) { docs[d.id] = d; stamps[d.id] = ++n }
    override fun remove(id: String) { docs.remove(id)?.let { removed.add(it) } }
    override fun picture(f: DocFigure) = "picture of ${f.id}".toByteArray()
    override fun maker(settings: Map<String, String>, file: (String) -> Shelf.Pic?) = object : Maker {
        override fun word(text: String, how: How, raw: Boolean, like: DocWord?) = word(text, mapOf(WikiTags.BY to WikiTags.WIKI) + (if (raw) mapOf(WikiTags.AS to WikiTags.RAW) else if (how.made) mapOf(WikiTags.AS to WikiTags.HAND) else emptyMap()))
        override fun mend(w: DocWord, text: String) = null
        override fun picture(target: String) = file(target)?.let { DocFigure(Doc.newId(), listOf(ink(3, mapOf(WikiTags.FILE to it.path)))) }
        override fun rule(x0: Double, y0: Double, x1: Double, y1: Double) = InkStroke(listOf(InkPoint(x0.toFloat(), y0.toFloat(), 1f, 0f, 0f, 0), InkPoint(x1.toFloat(), y1.toFloat(), 1f, 0f, 0f, 9)), 0, 4f)
    }
    companion object {
        fun ink(n: Int, tags: Map<String, String> = emptyMap()) = InkStroke(listOf(InkPoint(0f, 60f, 1f, 0f, 0f, 0), InkPoint(20f * n, 100f, 1f, 0f, 0f, 9)), 0, 4f, tags = tags)
        fun word(t: String, tags: Map<String, String> = emptyMap()) = DocWord(Doc.newId(), listOf(ink(t.length, tags)), emptyList(), LineMetrics(Line(0.0, 100.0), 40.0, 0.0, true), WordText(t, null, 1.0, confirmed = true))
        fun page(id: String, vararg lines: String) = Doc.empty(id).copy(paragraphs = lines.map { l -> Paragraph(l.split(' ').map { word(it) }) })
    }
}
