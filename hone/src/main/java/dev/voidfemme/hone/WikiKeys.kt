package dev.voidfemme.hone

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import java.text.DateFormat
import java.util.Date

/** The part of settings about the wiki on your computer. */
class WikiKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c = page.activity
    private val wiki = Wiki.of(c)

    /** What it all depends on: shown anew when any of it changes. */
    private fun now() = listOf(wiki.on, wiki.link?.pairing, wiki.link?.asking?.digits, wiki.link?.computers, wiki.link?.says, page.settings.wikiOn, wiki.shelf.isLeft(page.document.id))

    fun parts(): List<View> {
        val all = Living(c, ::now, ::make)
        val follow = { all.follow() }
        wiki.changed = follow
        all.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            // nobody new is let in once the page that says so is gone
            override fun onViewDetachedFromWindow(v: View) { wiki.link?.pairing = false; if (wiki.changed === follow) wiki.changed = {} }
        })
        return listOf(Parts.heading(c, "wiki on your computer"), all)
    }

    private fun turn(on: Boolean) {
        page.settings.wikiOn = on
        if (on) {
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) c.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            WikiService.start(c)
        } else { WikiService.stop(c); wiki.stop() }
        changed()
    }

    private fun make(): List<View> {
        val out = ArrayList<View>()
        out.add(SwitchRow(c, "sync with a wiki", "lets Neovim, with vimwiki, open and change your pages over your own network", { page.settings.wikiOn }) { turn(it) })
        val l = wiki.link
        if (!page.settings.wikiOn) return out
        if (l == null) { out.add(Parts.note(c, "Starting.")); return out }
        val q = l.asking?.takeIf { it.digits != null }
        when {
            q != null -> {
                out.add(Parts.words(c, "Does ${q.name} show the same number?").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
                out.add(Parts.words(c, q.digits!!.chunked(3).joinToString(" "), 34f, heavy = true).apply { contentDescription = q.digits!!.toList().joinToString(" ") })
                out.add(Parts.keys(c, listOf(WordKey(c, "the same", "the numbers are the same") { l.say(true) }, WordKey(c, "not the same", "the numbers are not the same") { l.say(false) })))
            }
            l.pairing -> {
                out.add(Parts.note(c, "In Neovim, type :Hone pair. If it doesn't find this tablet by itself, add this address:"))
                out.add(Parts.words(c, wiki.address() ?: "This tablet isn't on a network.", 20f, heavy = true))
                out.add(Parts.keys(c, listOf(WordKey(c, "stop pairing") { l.pairing = false; changed() })))
            }
            else -> out.add(Parts.keys(c, listOfNotNull(WordKey(c, "pair a computer") { l.pairing = true; changed() },
                if (l.computers.isEmpty()) null else WordKey(c, "sync now", "ask the computer to sync now") { l.tell(sync = true); page.host.say("Asked. Neovim has to be open.") })))
        }
        for (k in l.computers) out.add(LinearLayout(c).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(Parts.words(c, "${k.name}, since ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(k.since))}"), LinearLayout.LayoutParams(0, -2, 1f))
            addView(Sure(c, "forget", "forget ${k.name}") { l.forget(k) })
        })
        if (l.says.isNotEmpty()) out.add(Parts.note(c, l.says).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
        if (l.computers.isNotEmpty() && page.document.id != page.settings.changesDoc) {
            val id = page.document.id
            out.add(SwitchRow(c, "this page in the wiki", "a page left out stays as it is on both", { !wiki.shelf.isLeft(id) }) { wiki.shelf.leave(id, !it); changed() })
        }
        return out
    }
}
