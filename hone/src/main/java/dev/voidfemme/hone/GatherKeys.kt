package dev.voidfemme.hone

import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.GatherSpec

/** The keys of gathered lists: making one from a box selected, and changing what one asks for by its sentence. */
class GatherKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c = page.activity
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit) { act(); changed() }
    private val spec get() = page.gatherList()?.spec ?: GatherSpec()

    /** A box is selected: everything like it, here or on a page of its own. */
    fun make(): List<View> = listOf(
        Parts.note(c, "A list of every " + (if (page.gatherExample()?.checked == true) "ticked" else "open") + " box in your pages. It stays up to date, and a tick in it ticks the page it came from.").apply { setPadding(0, Parts.px(c, 8f), 0, 0) },
        Parts.keys(c, listOf(key("here", "gather them here") { page.gatherLike(false) }, key("on a new page", "gather them on a new page") { page.gatherLike(true) })))

    fun keys(): List<BladeKey> = listOf(BladeKey("boxes", part = ::what), BladeKey("pages", part = ::from), BladeKey("order", part = ::order),
        BladeKey("take off", view = { key("take off", "take the list off") { page.removeGather() } }), BladeKey("done", view = { key("done") { page.openGather = null } }))

    private fun what() = listOf<View>(Parts.keys(c, GatherSpec.What.entries.map { w -> key(w.says, lit = { spec.what == w }) { page.setGather(spec.copy(what = w)) } }))
    private fun order() = listOf<View>(if (spec.from == GatherSpec.From.HERE) Parts.note(c, "There is one page, so nothing to put in order.")
        else Parts.keys(c, GatherSpec.Order.entries.map { o -> key(o.says, lit = { spec.order == o }) { page.setGather(spec.copy(order = o)) } }))

    private fun from(): List<View> {
        val tags = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        page.allTags { all ->
            tags.removeAllViews()
            tags.addView(Parts.note(c, if (all.isEmpty()) "No page has a tag yet." else "Pages tagged"))
            if (all.isNotEmpty()) tags.addView(Parts.keys(c, all.map { t -> key(t, "pages tagged: $t", { spec.from == GatherSpec.From.TAGGED && spec.tag.equals(t, true) }) { page.setGather(spec.copy(from = GatherSpec.From.TAGGED, tag = t)) }.exactly() }))
        }
        return listOf(Parts.keys(c, listOf(GatherSpec.From.EVERY, GatherSpec.From.LINKED, GatherSpec.From.HERE).map { f -> key(f.says, lit = { spec.from == f }) { page.setGather(spec.copy(from = f, tag = null)) } }), tags)
    }
}
