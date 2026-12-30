package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocTags
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.GatherSpec
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.headLines

/** Everything like what is selected: [about] says what it is an example of, [ways] where it can be gathered. The list goes in after [near]. */
class GatherOffer(val about: String, val near: Long, val ways: List<Way>) {
    /** One key. [apart]: the name of the new page it goes on; null: here. */
    class Way(val word: String, val name: String, val spec: GatherSpec, val apart: String? = null)
}

/** What the words selected are examples of: a to-do, a heading, a link to one of your pages, a tag. One can be several. */
object GatherOffers {
    fun of(d: Doc, picked: List<DocWord>, tagsInUse: Set<String>): List<GatherOffer> {
        if (picked.isEmpty()) return emptyList()
        val ids = picked.mapTo(HashSet()) { it.id }
        val out = ArrayList<GatherOffer>()
        fun two(about: String, near: Long, spec: GatherSpec, named: String, what: String, apart: GatherSpec = spec) =
            GatherOffer(about, near, listOf(GatherOffer.Way("here", "gather $what here", spec), GatherOffer.Way("on a new page", "gather $what on a new page", apart, named)))
        d.everyTodo().firstOrNull { t -> t.marker.any { it.id in ids } || t.words.any { it.id in ids } }?.let { t ->
            out.add(two("A list of every " + (if (t.checked) "ticked" else "open") + " box in your pages. It stays up to date, and a tick in it ticks the page it came from.",
                t.marker.first().id, GatherSpec(if (t.checked) GatherSpec.What.TICKED else GatherSpec.What.OPEN), if (t.checked) "Ticked to-dos" else "Open to-dos", "them"))
        }
        // all of what is selected is in one heading
        d.headLines().firstOrNull { h -> h.words.map { it.id }.containsAll(ids) }?.let { h ->
            val every = GatherSpec(GatherSpec.What.HEADINGS)
            out.add(GatherOffer("A list of headings. It stays up to date, and tapping one goes to it.", h.go, listOf(
                GatherOffer.Way("this page's", "gather this page's headings here", every.copy(from = GatherSpec.From.HERE)),
                GatherOffer.Way("every page's", "gather every page's headings here", every),
                GatherOffer.Way("every page's, on a new page", "gather every page's headings on a new page", every, "Headings"))))
        }
        // all of it leads to one page
        picked.map { WordStyle.linkedDoc(it.style.link) }.distinct().singleOrNull()?.let { to ->
            val links = GatherSpec(GatherSpec.What.LINKS, target = to)
            out.add(two(if (to == d.id) "A list of everything that links to this page." else "A list of everything that links to the page this leads to.",
                picked[0].id, if (to == d.id) links.copy(target = null) else links, "Links", "links to it", links))
        }
        val said = DocTags.clean(picked.joinToString(" ") { it.text?.text ?: "" })
        if (said.isNotEmpty() && (said.lowercase() in tagsInUse || d.allTags().any { it.equals(said, true) }))
            out.add(two("“$said” is a tag. A list of the pages that have it.", picked[0].id, GatherSpec(GatherSpec.What.PAGES, GatherSpec.From.TAGGED, said), "Tagged $said", "the pages tagged $said"))
        return out
    }
}
