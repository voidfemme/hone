package dev.voidfemme.hone

import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.LinearLayout

/** What **map** pulls out: where this page stands among the others, and every way to another one. */
class MapDrawer(private val page: HonePage, private val drawer: () -> Drawer, private val changed: () -> Unit) {
    private val c = page.activity

    val pulls = Pulls("map", listOf(
        Quick("here", section = ::here),
        Quick("back", act = { if (!page.followBack()) page.host.end("There is nothing to go back to.", -1) else drawer().close() }),
        Quick("find", section = ::find),
        Quick("new", act = { page.openNew(""); drawer().close() }),
        Quick("index", act = { if (page.isRoot()) page.host.end("This is the opening page.") else { page.openRoot(); drawer().close() } }),
        Quick("whole", section = ::whole, wide = true),
        Quick("loose", section = ::loose),
    ), first = 0)

    private fun go(id: String, word: Long? = null) { if (id != page.document.id || word != null) page.openAt(id, word); drawer().close() }
    private fun list() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.put(vararg v: View) { for (x in v) addView(x, LinearLayout.LayoutParams(-1, -2)) }

    // ---------------------------------------------------------------- here

    private fun here(): List<View> {
        val about = list()
        lateinit var map: MapView
        lateinit var load: (String) -> Unit
        fun tell(id: String) { about.removeAllViews(); about(map.graph, id, about, { map.centre(it, slide = true); tell(it) }, { load(it) }) }
        load = { id: String -> page.graph { g -> val at = id.takeIf { it in g.pages } ?: page.document.id; map.show(g, at); tell(at) } }
        map = MapView(c, false, { page.document.id }, ::tell, ::go) { id, to -> page.placeOnMap(id, to) { load(map.middle) } }
        load(page.document.id)
        return listOf(android.widget.Space(c).apply { minimumHeight = Parts.px(c, 24f) }, map, about)
    }

    /** The page in the middle of the map: what can be done with it, what links to it, where it leads. */
    private fun about(g: Graph, id: String, into: LinearLayout, walk: (String) -> Unit, again: (String) -> Unit) {
        val from = g.into[id].orEmpty(); val to = g.out[id].orEmpty()
        val name = list()
        into.put(Parts.words(c, g.title(id), 20f, heavy = true).apply { setPadding(0, Parts.px(c, 12f), 0, 0); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE },
            Parts.keys(c, listOf(
                WordKey(c, "open", "open ${g.title(id)}") { go(id) },
                WordKey(c, "pin", "pin ${g.title(id)}", { id in page.settings.pinned }) { page.pin(id, id !in page.settings.pinned) },
                WordKey(c, "opening page", "make ${g.title(id)} the opening page", { page.isRoot(id) }) { page.setRoot(id) },
                WordKey(c, "rename", "rename ${g.title(id)}") {
                    if (name.childCount > 0) name.removeAllViews()
                    else FieldRow(c, "name of ${g.title(id)}", { g.title(id) }, { v -> page.rename(id, v) { again(id) }; null }).also { f ->
                        name.put(f); f.requestFocus(); f.selectAll()
                        f.post { c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) }
                    }
                },
                Sure(c, "delete", "delete ${g.title(id)}") { page.deleteDoc(id); page.host.say("Deleted. It is kept for 30 days, under loose."); drawer().remake() })), name)
        if (from.isNotEmpty()) into.put(Parts.note(c, if (from.size == 1) "Deleted, it would leave one page's link leading nowhere." else "Deleted, it would leave links on ${from.size} pages leading nowhere."))
        into.put(Parts.heading(c, "links here"))
        if (from.isEmpty()) into.put(Parts.note(c, "Nothing links here yet."))
        for (f in from) into.put(row(g.title(f), g.pages.getValue(f).links.filter { it.target == id }.joinToString(" · ") { it.said }, "links here: ${g.title(f)}") { walk(f) })
        if (from.isNotEmpty() && id == page.document.id) into.put(Parts.keys(c, listOf(WordKey(c, "gather them here", "gather what links here") { page.gatherHere(dev.voidfemme.hone.core.GatherSpec(dev.voidfemme.hone.core.GatherSpec.What.LINKS)); drawer().close() })))
        into.put(Parts.heading(c, "leads to"))
        if (to.isEmpty()) into.put(Parts.note(c, "No links on it yet. Select words and press link to make a page of them."))
        for (t in to) into.put(row(g.title(t), "", "leads to: ${g.title(t)}") { walk(t) })
        into.put(Parts.heading(c, "in order"), Parts.keys(c, listOf(
            WordKey(c, "previous", "previous page") { if (page.stepDoc(-1)) drawer().close() else page.host.end("This is the first page.", -1) },
            WordKey(c, "next", "next page") { if (page.stepDoc(1)) drawer().close() else page.host.end("This is the last page.", 1) })),
            Parts.setting(page, "start-on-index", "start on the opening page"),
            WordKey(c, "what changed in hone") { page.openChanges(); drawer().close() })
    }

    /** A page as a line of text, with a quieter one under it. */
    private fun row(title: String, under: String, name: String, act: () -> Unit) = PageRow(c, title, under, name, act)

    // ---------------------------------------------------------------- find

    private var asked = ""
    private fun find(): List<View> {
        val found = list()
        lateinit var field: FieldRow
        fun look() = page.search(asked) { hits, complete ->
            if (!found.isAttachedToWindow && found.childCount > 0) return@search
            found.removeAllViews()
            if (hits.isEmpty() && complete) found.put(Parts.note(c, "Nothing has that in its title, tags or words."))
            for (h in hits.take(MOST)) found.put(row(h.title, listOf(if (h.pinned) "pinned" else "", h.snippet, h.tags).filter { it.isNotEmpty() }.joinToString("  ·  "), "found: ${h.title}") { go(h.id) })
            if (hits.size > MOST) found.put(Parts.note(c, "${hits.size - MOST} more. Another word narrows it."))
        }
        field = FieldRow(c, "find a page", { asked }, { asked = it; null })
        val wait = Runnable { look() }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun afterTextChanged(s: Editable) { if (s.toString() != asked) { asked = s.toString(); field.removeCallbacks(wait); field.postDelayed(wait, 120) } }
        })
        look()
        return listOf(Parts.heading(c, "find a page"), Parts.note(c, "Its title, a tag, or any of its words."), field, found)
    }

    // ---------------------------------------------------------------- whole, loose

    private fun whole(): List<View> {
        lateinit var map: MapView
        fun load() = page.graph { g -> map.show(g, map.middle.takeIf { it in g.pages } ?: page.document.id) }
        map = MapView(c, true, { page.document.id }, {}, ::go) { id, to -> page.placeOnMap(id, to) { load() } }
        load()
        return listOf(Parts.heading(c, "the whole map"), Parts.note(c, "Press a page to bring it to the middle, and again to open it. Hold one to move it. Two fingers bring the map nearer."), map)
    }

    private fun loose(): List<View> {
        val pages = list(); val gone = list()
        page.graph { g ->
            val l = g.pages.keys.filter { g.into[it].isNullOrEmpty() && !page.isRoot(it) }
            if (l.isEmpty()) pages.put(Parts.note(c, "Something links to every page."))
            for (id in l) pages.put(row(g.title(id), "", "loose: ${g.title(id)}") { go(id) })
        }
        page.deletedDocs { all ->
            if (all.isEmpty()) gone.put(Parts.note(c, "Nothing. Deleted pages are kept here for 30 days."))
            for (x in all) gone.put(Parts.column(c, Parts.words(c, x.title), Parts.words(c, if (x.days <= 1) "goes tomorrow" else "goes in ${x.days} days", 13f, quiet = true), Parts.keys(c, listOf(
                WordKey(c, "put back", "put back ${x.title}") { page.restoreDoc(x.id) { drawer().remake() } },
                Sure(c, "delete for good", "delete ${x.title} for good") { page.forgetDoc(x.id) { drawer().remake() } }))))
        }
        return listOf(Parts.heading(c, "loose pages"), Parts.note(c, "No page links to these."), pages, Parts.heading(c, "deleted"), gone)
    }

    private companion object { const val MOST = 60 }
}
