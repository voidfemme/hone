package dev.voidfemme.hone

import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.GatherSpec

/** The keys of gathered lists: making one from what is selected ([GatherOffers]), and changing what one asks for by its sentence. */
class GatherKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c = page.activity
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit) { act(); changed() }
    private val spec get() = page.gatherList()?.spec ?: GatherSpec()

    private var had: GatherSpec.What? = null
    /** The list tapped is of another kind than the last, so it has other keys. */
    fun turned(): Boolean { val w = spec.what; val new = had != null && (if (w.boxes) had?.boxes != true else had != w); had = w; return new }

    /** What is selected is an example of something: everything like it, here or on a page of its own. */
    fun make(): List<View> = page.gatherOffers().flatMap { o ->
        listOf(Parts.note(c, o.about).apply { setPadding(0, Parts.px(c, 8f), 0, 0) }, Parts.keys(c, o.ways.map { w -> key(w.word, w.name) { page.gather(w.spec, o.near, w.apart) } }))
    }

    fun keys(): List<BladeKey> = when (spec.what) {
        GatherSpec.What.HEADINGS -> listOf(BladeKey("headings", part = ::sizes), BladeKey("pages", part = ::from), BladeKey("order", part = ::order))
        GatherSpec.What.LINKS -> listOf(BladeKey("links", part = ::links), BladeKey("pages", part = ::from), BladeKey("order", part = ::order))
        GatherSpec.What.PAGES -> listOf(BladeKey("pages", part = ::from), BladeKey("order", part = ::order))
        else -> listOf(BladeKey("boxes", part = ::what), BladeKey("pages", part = ::from), BladeKey("order", part = ::order))
    } + BladeKey("take off", view = { key("take off", "take the list off") { page.removeGather() } })

    private fun what() = listOf<View>(Parts.keys(c, GatherSpec.What.entries.filter { it.boxes }.map { w -> key(w.says, lit = { spec.what == w }) { page.setGather(spec.copy(what = w)) } }))
    private fun sizes() = listOf<View>(Parts.keys(c, GatherSpec.SIZES.mapIndexed { n, w -> key(w, "$w headings", { spec.level == n }) { page.setGather(spec.copy(level = n)) } }))
    private fun order() = listOf<View>(if (spec.from == GatherSpec.From.HERE) Parts.note(c, "There is one page, so nothing to put in order.")
        else Parts.keys(c, GatherSpec.Order.entries.map { o -> key(o.says, lit = { spec.order == o }) { page.setGather(spec.copy(order = o)) } }))

    /** The page whose links are gathered: this one, the one asked about, or any this one links to. */
    private fun links(): List<View> {
        val pages = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val near = (listOfNotNull(spec.target) + DocBriefs.linksOf(page.document)).distinct() - page.document.id
        page.briefs { all ->
            val there = near.mapNotNull { id -> all.firstOrNull { it.first == id }?.let { id to it.second.title } }.take(MOST)
            pages.removeAllViews()
            if (there.isNotEmpty()) pages.addView(Parts.keys(c, there.map { (id, t) -> key(Gathering.short(t), "links to: $t", { spec.target == id }) { page.setGather(spec.copy(target = id)) }.exactly() }))
        }
        return listOf(Parts.note(c, "Links to"), Parts.keys(c, listOf(key("this page", "links to: this page", { spec.target == null }) { page.setGather(spec.copy(target = null)) })), pages)
    }

    private fun from(): List<View> {
        val tags = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        page.allTags { all ->
            tags.removeAllViews()
            tags.addView(Parts.note(c, if (all.isEmpty()) "No page has a tag yet." else "Pages tagged"))
            if (all.isNotEmpty()) tags.addView(Parts.keys(c, all.map { t -> key(t, "pages tagged: $t", { spec.from == GatherSpec.From.TAGGED && spec.tag.equals(t, true) }) { page.setGather(spec.copy(from = GatherSpec.From.TAGGED, tag = t)) }.exactly() }))
        }
        return listOf(Parts.keys(c, spec.what.froms.filter { it != GatherSpec.From.TAGGED }.map { f -> key(f.says, lit = { spec.from == f }) { page.setGather(spec.copy(from = f, tag = null)) } }), tags)
    }
    private companion object { const val MOST = 12 }
}
