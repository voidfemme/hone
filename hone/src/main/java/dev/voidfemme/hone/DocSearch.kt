package dev.voidfemme.hone

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.SearchIndexFile
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.toPlainText
import dev.voidfemme.hone.core.withoutHidden
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Finding a document: the search sheet that replaces the home page. A field, and under it
 * the documents that match (pinned first, then by how well they match, then newest), each
 * with a line of what matched. A tap opens one; the pin keeps it at the top when the
 * field is empty. If nothing is titled what you typed, the first row creates it.
 */
class DocSearch(
    private val activity: DocActivity,
    private val cards: CardLayer,
    private val engine: Engine,
    private val prefs: Prefs,
    private val current: () -> Doc,
    private val open: (String) -> Unit,
    private val create: (String) -> Unit,
) {
    /** What the search knows of one document. */
    class Entry(val id: String, val stamp: Long, val title: String, val tags: String, val text: String) {
        val lower = text.lowercase()
    }

    private fun currentId() = current().id

    /** Words of a query, lowercase; every one must be somewhere in the document. */
    private fun terms(q: String) = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** 0 = no match; higher is better. Title beats tag beats body; a title that starts with the query beats one that contains it. */
    internal fun score(e: Entry, ts: List<String>): Int {
        if (ts.isEmpty()) return 1
        val title = e.title.lowercase()
        var total = 0
        for (t in ts) {
            val s = when {
                title.startsWith(t) -> 50
                title.contains(t) -> 30
                e.tags.contains(t) -> 20
                e.lower.contains(t) -> 10
                else -> return 0
            }
            total += s
        }
        return total
    }

    private fun snippet(e: Entry, ts: List<String>): String {
        val t = ts.firstOrNull { e.lower.contains(it) && !e.title.lowercase().contains(it) } ?: return ""
        val at = e.lower.indexOf(t)
        val a = (at - 24).coerceAtLeast(0)
        val b = (at + t.length + 40).coerceAtMost(e.text.length)
        return (if (a > 0) "…" else "") + e.text.substring(a, b).replace('\n', ' ') + (if (b < e.text.length) "…" else "")
    }

    fun show() {
        val field = Ui.field(activity, "").apply {
            hint = "Search titles, tags, words"
            textSize = 17f
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroller = ScrollView(activity).apply { addView(list) }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(scroller, LinearLayout.LayoutParams(-1, Ui.dpi(activity, 360f)).apply { topMargin = Ui.dpi(activity, 8f) })
        }
        var close: () -> Unit = {}
        var all: List<Entry> = Cache.entries.values.toList()
        var ready = false

        fun render() {
            list.removeAllViews()
            val q = field.text.toString().trim()
            val ts = terms(q)
            val pinned = prefs.pinned
            val here = currentId()
            val hits = all.map { it to score(it, ts) }.filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<Entry, Int>> { it.first.id in pinned }.thenByDescending { it.second }.thenByDescending { it.first.stamp })
            if (q.isNotEmpty() && all.none { it.title.equals(q, ignoreCase = true) }) {
                list.addView(Ui.button(activity, "＋ New document “$q”") { close(); create(q) }.also { Ui.setActive(it, true) },
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dpi(activity, 6f) })
            }
            if (!ready && hits.isEmpty()) list.addView(Ui.muted(activity, "Looking through your documents…"))
            else if (hits.isEmpty()) list.addView(Ui.muted(activity, if (all.isEmpty()) "Nothing written yet" else "Nothing matches"))
            for ((e, _) in hits.take(60)) {
                val pin = Icons.button(activity, "pin", if (e.id in pinned) "Unpin" else "Pin") {
                    prefs.pinned = if (e.id in prefs.pinned) prefs.pinned - e.id else prefs.pinned + e.id
                    render()
                }.also { Ui.setActive(it, e.id in pinned) }
                val sn = snippet(e, ts)
                val textCol = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Ui.label(activity, e.title + if (e.id == here) "  (open now)" else "", 17f).apply { typeface = Ui.letter; setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END })
                    addView(Ui.muted(activity, listOf(day(e.stamp), e.tags.takeIf { it.isNotBlank() }).filterNotNull().joinToString("  ·  "), 11f))
                    if (sn.isNotEmpty()) addView(Ui.muted(activity, sn, 12f).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                    isClickable = true
                    setOnClickListener { close(); open(e.id) }
                    setPadding(Ui.dpi(activity, 6f), Ui.dpi(activity, 4f), Ui.dpi(activity, 6f), Ui.dpi(activity, 4f))
                }
                list.addView(Ui.row(activity, textCol.also { it.layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }, pin).apply { gravity = Gravity.CENTER_VERTICAL })
            }
        }

        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { render() }
        })
        // Enter opens the best match (or creates the document, if nothing is called that)
        field.setOnEditorActionListener { _, _, _ ->
            val q = field.text.toString().trim()
            val best = all.map { it to score(it, terms(q)) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
            when {
                q.isEmpty() -> {}
                best != null -> { close(); open(best.id) }
                else -> { close(); create(q) }
            }
            true
        }
        close = cards.sheet("Documents", body, listOf(
            CardLayer.Action("New document") { create(""); true },
            CardLayer.Action("Close"),
        ))
        render()
        field.post { field.requestFocus(); (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(field, 0) }

        // after any save already asked for; only documents that changed since are read again
        val store = engine.store
        val open = current()
        val here = open.id
        val saved = File(activity.cacheDir, "search-index.tsv")
        // the first time since starting: what was found last run, shown at once
        if (Cache.entries.isEmpty()) DocIo.run({
            if (Cache.entries.isEmpty()) Cache.entries = runCatching { SearchIndexFile.decode(saved.readText()) }.getOrDefault(emptyList())
                .associate { r -> r.id to Entry(r.id, r.stamp, r.title, r.tags, r.text) }
            Cache.entries
        }) { r -> r.getOrNull()?.takeIf { it.isNotEmpty() && !ready }?.let { all = it.values.toList(); render() } }
        DocIo.run({
            val before = Cache.entries
            val fresh = LinkedHashMap<String, Entry>()
            for (id in DocIo.ids(store)) {
                val stamp = store.docModified(id)
                val old = Cache.entries[id]
                // the open document is taken as it is on screen, not read from its file again
                fresh[id] = if (id == here && open.paragraphs.isNotEmpty()) index(open, if (stamp > 0) stamp else System.currentTimeMillis())
                else if (old != null && old.stamp == stamp && id != here) old else {
                    val d = DocIo.load(store, id)
                    index(d, if (stamp > 0) stamp else System.currentTimeMillis())
                }
            }
            // saved for next time when anything changed (the open document is always read again,
            // so this compares what it says, not which object)
            val same = fresh.size == before.size && fresh.all { (id, e) -> before[id]?.let { o -> o === e || (o.stamp == e.stamp && o.title == e.title && o.tags == e.tags && o.text == e.text) } == true }
            if (!same) runCatching {
                val tmp = File(saved.parentFile, saved.name + ".tmp")
                tmp.writeText(SearchIndexFile.encode(fresh.values.map { SearchIndexFile.Row(it.id, it.stamp, it.title, it.tags, it.text) }))
                if (!tmp.renameTo(saved)) { saved.delete(); tmp.renameTo(saved) }
            }
            Cache.entries = fresh
            fresh
        }) { r ->
            r.getOrNull()?.let { Cache.entries = it; all = it.values.toList() }
            ready = true
            render()
        }
    }

    private fun index(d: Doc, stamp: Long) = Entry(d.id, stamp, d.title(), d.allTags().joinToString(" ").lowercase(), d.title() + "\n" + d.meta.notes + "\n" + d.withoutHidden().toPlainText())   // hidden layers aren't searched

    private fun day(ms: Long): String {
        val f = DateFormat.getDateInstance(DateFormat.MEDIUM)
        val today = f.format(Date())
        val d = f.format(Date(ms))
        return if (d == today) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms)) else d
    }

    /** What was found last time, so the sheet has something to show the moment it opens. */
    private object Cache { @Volatile var entries: Map<String, Entry> = emptyMap() }
}
