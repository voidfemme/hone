package dev.voidfemme.hone.core.link

import dev.voidfemme.hone.core.*
import java.io.File

/**
 * A tablet that isn't one, for the plugin's own tests (vimwiki-hone/test): Hone's end as it is, with pages in memory.
 * Each line on its input is something you do on the tablet, words apart by tabs; each gets a line of JSON back.
 */
object TabletForTests {
    @JvmStatic fun main(args: Array<String>) {
        val pages = PagesInMemory(); val shelf = Shelf(File(args[0], "shelf"), pages)
        var theme = "Bauhaus" to "mode = light\npage = #f3f0e7ff\naccent = #d4281cff"; var palettes = Palettes(); var themes = emptyMap<String, String>()
        val link = Link(File(args[0], "link"), shelf, { "Test tablet" }, { mapOf("name" to theme.first, "conf" to theme.second) }, object : Link.Kit {
            override fun palettes() = palettes.format()
            override fun palettes(text: String) { palettes = palettes.with(Palettes.parse(text)) }
            override fun themes(all: Map<String, String>) { themes = all }
        })
        link.start()
        var shown = ""; link.open = { shown = it; true }
        fun at(path: String) = shelf.list().first { it.path == path }.id
        fun doc(path: String) = pages.docs[at(path)]!!
        fun change(d: Doc) { pages.set(d); link.tell() }
        println(Json.write(mapOf("port" to link.port))); System.out.flush()
        for (l in generateSequence(::readLine)) {
            val a = l.split('\t')
            val r: Any? = try { when (a[0]) {
                "pairing" -> { link.pairing = true; null }
                "digits" -> link.asking?.digits
                "yes" -> { link.say(true); null }
                "no" -> { link.say(false); null }
                "forget" -> { link.computers.forEach(link::forget); null }
                "word" -> { val d = doc(a[1]); val w = d.words.first { it.text?.text == a[2] }; change(d.copy(paragraphs = d.paragraphs.map { p -> p.copy(items = p.items.map { if (it.id == w.id) PagesInMemory.word(a[3]) else it }) })); null }
                "write" -> { val d = doc(a[1]); change(d.copy(paragraphs = d.paragraphs + Paragraph(a[2].split(' ').map { PagesInMemory.word(it) }))); null }
                "draw" -> { val d = doc(a[1]); change(d.copy(paragraphs = d.paragraphs + Paragraph(listOf(DocFigure(Doc.newId(), listOf(PagesInMemory.ink(4))))))); null }
                "redraw" -> { val d = doc(a[1]); change(d.copy(paragraphs = d.paragraphs.map { p -> p.copy(items = p.items.map { if (it is DocFigure) it.copy(strokes = listOf(PagesInMemory.ink(9))) else it }) })); null }
                "new" -> { val id = pages.newId(); val p = PagesInMemory.page(id, a[2]); change(p.copy(meta = p.meta.copy(title = a[1]))); null }
                "title" -> { val d = doc(a[1]); change(d.copy(meta = d.meta.copy(title = a[2]))); null }
                "delete" -> { pages.remove(at(a[1])); link.tell(); null }
                "leave" -> { shelf.leave(at(a[1]), a[2] == "out"); null }
                "theme" -> { theme = a[1] to a[2].replace(';', '\n'); link.tell(); null }
                "palettes" -> { palettes = Palettes.parse(a[1].replace(';', '\n')); null }
                "now" -> { link.tell(sync = true); null }
                "text" -> shelf.text(a[1])?.first
                "ink" -> doc(a[1]).words.count { it.main[0].tags.isEmpty() }
                "pages" -> shelf.list().map { it.path }.sorted()
                "removed" -> pages.removed.size
                "shown" -> shelf.path(shown)
                "themes" -> themes.keys.sorted()
                "kept" -> palettes.format()
                else -> "what is ${a[0]}?"
            } } catch (e: Exception) { mapOf("error" to e.toString()) }
            println(Json.write(mapOf("is" to r))); System.out.flush()
        }
        link.stop(); System.exit(0)
    }
}
