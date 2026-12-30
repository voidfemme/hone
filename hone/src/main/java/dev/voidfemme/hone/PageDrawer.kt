package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import dev.voidfemme.hone.core.ControlMath
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.PageSize
import dev.voidfemme.hone.core.GatherSpec
import dev.voidfemme.hone.core.PageSizes
import dev.voidfemme.hone.core.ValueSpec
import java.text.DateFormat
import java.util.Date

/** What **page** pulls out: this page as a whole. */
class PageDrawer(private val page: HonePage, private val drawer: () -> Drawer, private val find: () -> Unit, private val changed: () -> Unit) {
    private val c: Context = page.activity
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit) { act() }
    private fun shut() { drawer().close(); changed() }
    private fun setting(key: String, name: String) = Parts.setting(page, key, name, changed)

    val pulls = Pulls("page", listOf(
        Quick("find", act = { find(); drawer().close() }),
        Quick("headings", section = ::headings),
        Quick("title, tags", section = ::title),
        Quick("as written", Halves.onOff { !page.showClean }) { page.toggleClean(); changed() },
        Quick("history", section = ::history),
        Quick("paper", section = ::paper),
        Quick("export", section = ::export),
    ), first = 1)

    private fun headings(): List<View> {
        val out = arrayListOf(Parts.heading(c, "headings"))
        val all = page.headings()
        if (all.isEmpty()) out.add(Parts.note(c, "None yet. Put the cursor in a line and choose heading in text."))
        for ((y, h) in all) out.add(PageRow(c, h.text, "", "go to heading: ${h.text}") { page.scrollTo(y - 2 * page.letterPx); shut() }
            .apply { setPadding(paddingLeft + Parts.px(c, 24f) * (h.level - 1).coerceIn(0, 3), paddingTop, paddingRight, paddingBottom) })
        val here = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        page.graph { g ->
            val from = g.into[page.document.id].orEmpty()
            if (from.isEmpty()) here.addView(Parts.note(c, "Nothing links here yet."))
            for (id in from) here.addView(PageRow(c, g.title(id), "", "links here: ${g.title(id)}") { page.openAt(id); shut() }, LinearLayout.LayoutParams(-1, -2))
            if (from.isNotEmpty()) here.addView(Parts.keys(c, listOf(key("gather them here", "gather what links here") { page.gatherHere(GatherSpec(GatherSpec.What.LINKS)); shut() })))
        }
        out.add(Parts.heading(c, "links here")); out.add(here)
        return out
    }

    // ---------------------------------------------------------------- title, tags, notes

    private fun title(): List<View> {
        val meta = { page.document.meta }
        val pad = Pad(c, page.settings, 28f)
        pad.width(Ui.dp(c, page.settings.strokeWidthDp) * 1.5f)
        val tags = Living(c, { page.tags().map { it.label to it.word } }) {
            page.tags().map { t -> LinearLayout(c).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                addView(FieldRow(c, "tag: ${t.label}", { t.label }, { v -> if (v.isBlank()) page.removeTag(t) else page.renameTag(t, v); changed(); null }), LinearLayout.LayoutParams(0, -2, 1f))
                addView(key("gather", "gather the pages tagged: ${t.label}") { page.gatherHere(GatherSpec(GatherSpec.What.PAGES, GatherSpec.From.TAGGED, t.label)); shut() })
                addView(key("remove", "remove tag: ${t.label}") { page.removeTag(t); changed() })
            } }
        }
        return listOf(Parts.heading(c, "title"),
            Parts.note(c, "Left empty, it is the first heading or the first words."),
            FieldRow(c, "title", { meta().title ?: "" }, { v -> page.setDetails(v, meta().notes); changed(); null }).apply { hint = page.title(); setHintTextColor(Ui.theme.labels) },
            Parts.heading(c, "tags"), tags,
            Parts.note(c, "Type a new one"), FieldRow(c, "a new tag", { "" }, { v -> page.addTags(v); changed(); null }),
            Parts.note(c, "Or write it with the pen"), pad.tall(104f),
            Parts.keys(c, listOf(key("add it", "add the written tag") { if (pad.strokes.isEmpty()) page.host.needs(Spot.of(pad), "Write a tag first.") else { page.writeTags(pad.strokes); pad.clear(); changed() } },
                key("clear", "clear the written tag") { pad.clear() })),
            Parts.heading(c, "notes"), Parts.note(c, "About the page. They are not on it."), LongField(c, "notes about the page", { meta().notes }) { v -> page.setDetails(meta().title, v); changed() })
    }

    // ---------------------------------------------------------------- history and care

    private fun history(): List<View> {
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun load() = page.checkpoints { all ->
            list.removeAllViews()
            if (all.isEmpty()) list.addView(Parts.note(c, "None yet."))
            val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            for (x in all) { val at = df.format(Date(x.at))
                list.addView(Parts.column(c, Parts.words(c, at), Parts.words(c, x.note, 13f, quiet = true), Parts.keys(c, listOf(
                    key("open a copy", "open a copy from $at") { page.openCheckpointCopy(x); shut() },
                    key("put it back", "put the page back to $at") { page.restoreCheckpoint(x); shut() }))), LinearLayout.LayoutParams(-1, -2)) }
        }
        load()
        return listOf(Parts.heading(c, "history"), Parts.note(c, "A copy is kept each day the page changes, and before one is put back."),
            Parts.keys(c, listOf(key("keep a copy now") { page.saveCheckpoint { kept -> if (kept) page.host.say("Kept.") else page.host.end("There is nothing to keep yet."); load() } })), list,
            Parts.heading(c, "care"),
            Parts.keys(c, listOf(key("replay the writing") { shut(); page.toggleReplay() }, key("tidy stray marks") { page.tidyMarks(); changed() })),
            Parts.note(c, "Hold this to see your ink as you wrote it"), HoldKey(c, "as written", "hold: as written") { page.peek(it) })
    }

    // ---------------------------------------------------------------- paper and measures

    private fun put(p: PageSetup?) { page.setPaper(p); changed(); drawer().remake() }
    private fun paper(): List<View> {
        val now = page.document.meta.page
        fun on(s: PageSize) = put(now?.copy(size = s.name, widthMm = s.widthMm, heightMm = s.heightMm) ?: PageSetup.of(s, letterMm = page.letterMmFor(s.widthMm)))
        val out = arrayListOf(Parts.heading(c, "paper"),
            Parts.keys(c, listOf(key("without end", "a page without end", { now == null }) { put(null) }) + page.paperSizes().map { s -> key(s.name, "paper: ${s.name}", { now?.size == s.name }) { on(s) }.exactly() }))
        if (now != null) {
            out.add(Parts.keys(c, listOf(key("upright", lit = { !now.landscape }) { put(now.copy(landscape = false)) }, key("sideways", lit = { now.landscape }) { put(now.copy(landscape = true)) })))
            out.add(measure("paper margin", "mm", 0.0, 60.0, { page.document.meta.page?.marginMm ?: 0.0 }) { v -> page.document.meta.page?.let { page.setPaper(it.copy(marginMm = v)) } })
            out.add(measure("letters on paper", "height of a small letter, mm", 1.5, 10.0, { page.document.meta.page?.letterMm ?: 4.0 }) { v -> page.document.meta.page?.let { page.setPaper(it.copy(letterMm = v)) } })
        }
        val name = FieldRow(c, "paper's name", { "" }, { null }).hinted("name"); val size = FieldRow(c, "paper's size", { "" }, { null }).hinted("size")
        out.add(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL
            addView(Parts.note(c, "A size of your own: its name, and its size, like 200 x 250 mm or 8 x 10 in"))
            addView(Keeps(name)); addView(Keeps(size))
            addView(Parts.keys(c, listOf(key("keep this size", "keep this paper size") {
                val mm = PageSizes.size(size.text.toString()); val n = name.text.toString().trim()
                if (mm == null || n.isEmpty()) page.host.needs(Spot.of(if (n.isEmpty()) name else size), "It needs a name and a size, like 200 x 250 mm.") else { page.addPaperSize(n, mm.first, mm.second); drawer().remake() }
            })))
        })
        out.add(Parts.heading(c, "zoom")); out.add(Parts.note(c, "Two fingers apart or together. Nothing on the page changes."))
        out.add(Parts.keys(c, listOf(key("closer") { page.zoomTo(page.zoom * 1.5f) }, key("further") { page.zoomTo(page.zoom / 1.5f) }, key("fit the width", lit = { page.fitsWidth }) { page.fitWidth() })))
        out.add(Parts.heading(c, "measures"))
        for ((k, n) in listOf("text-width" to "text width", "margins" to "margins", "line-spacing" to "line spacing", "paragraph-gap" to "paragraph gap", "first-line-indent" to "first line indent")) out.add(setting(k, n))
        out.add(Parts.heading(c, "lines and squares"))
        for ((k, n) in listOf("marks-margin" to "margin for marks", "ruled-lines" to "ruled lines", "grid" to "grid", "grid-squares" to "show the squares")) out.add(setting(k, n))
        return out
    }

    /** A measure of the paper itself: the page is laid out again when the finger lets go. */
    private fun measure(name: String, about: String, min: Double, max: Double, get: () -> Double, set: (Double) -> Unit): View {
        val spec = ValueSpec.Number(min, max); var held: Double? = null
        return RangeRow(c, name, about, spec, { ControlMath.format(spec, held ?: get()) }, { v, done ->
            val n = v.toDoubleOrNull()
            if (n == null || n !in min..max) "from $min to $max".also { page.host.say("$name goes $it") } else { if (done) { held = null; if (n != get()) { set(n); changed() } } else held = n; null }
        })
    }

    // ---------------------------------------------------------------- export

    private fun export(): List<View> {
        fun row(word: String, about: String, how: HonePage.Export) = Parts.column(c, Parts.words(c, word), Parts.words(c, about, 13f, quiet = true),
            Parts.keys(c, listOf(key("share", "share as $word") { page.share(how); shut() }, key("save", "save as $word") { page.saveCopy(how); shut() })))
        return listOf(Parts.heading(c, "export"), row("markdown", "words, headings, lists and links, for notes and websites", HonePage.Export.MARKDOWN),
            row("plain text", "the words alone", HonePage.Export.TEXT), row("svg", "your handwriting, as a drawing", HonePage.Export.SVG),
            Parts.column(c, Parts.words(c, "pdf"), Parts.words(c, if (page.document.meta.page == null) "for printing. The page has to be on paper first: choose a size under paper." else "for printing, at the paper's own size", 13f, quiet = true),
                Parts.keys(c, listOf(key("save", "save as pdf") { if (page.document.meta.page == null) page.host.needs(Spot.PAPER, "Choose a paper size first, under paper.") else { page.exportPdf(); shut() } }))))
    }
}

/** A field whose text stays as typed when it is left, to be used together with others. */
@SuppressLint("ViewConstructor")
private class Keeps(field: FieldRow) : LinearLayout(field.context) { init { field.setOnEditorActionListener { v, _, _ -> v.focusSearch(View.FOCUS_DOWN)?.requestFocus() ?: false }; field.keeps = true; addView(field, LayoutParams(-1, -2)) } }

private fun FieldRow.hinted(word: String) = apply { hint = word; setHintTextColor(Ui.theme.labels) }

/** Rows made again whenever what they show ([key]) has changed. */
@SuppressLint("ViewConstructor")
class Living(context: Context, private val key: () -> Any?, private val make: () -> List<View>) : LinearLayout(context), Follows {
    private var had: Any? = Unit
    init { orientation = VERTICAL; follow() }
    override fun follow() {
        val k = key(); if (k == had) return
        had = k; removeAllViews(); for (v in make()) addView(v, LayoutParams(-1, -2))
    }
}

/** A field of several lines. Return begins a new one; it goes in when the field is left. */
@SuppressLint("ViewConstructor")
class LongField(context: Context, name: String, get: () -> String, set: (String) -> Unit) : FieldRow(context, name, get, { set(it); null }) {
    init {
        setOnEditorActionListener(null)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        isSingleLine = false; minLines = 3; gravity = android.view.Gravity.TOP
        typeface = Ui.sans
    }
}

/** A key that works only while it is held. */
@SuppressLint("ViewConstructor")
class HoldKey(context: Context, word: String, name: String, private val hold: (Boolean) -> Unit) : WordKey(context, word, name, act = {}) {
    private var on = false
    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); if (pressed != on) { on = pressed; hold(pressed) } }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); if (on) { on = false; hold(false) } }
}

/** Something at the foot of the page while it is used: a bar on its upper edge, and the page above it as it was. */
@SuppressLint("ViewConstructor")
abstract class Low(context: Context, protected val changed: () -> Unit) : ViewGroup(context), Follows {
    private var card: LinearLayout? = null
    val isOpen get() = card != null
    protected abstract fun make(card: LinearLayout)
    /** What its cross is called. */
    protected open val closes = "close"

    open fun open() {
        if (isOpen) return
        val c = object : LinearLayout(context) {
            private val p = Paint()
            override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); p.color = Ui.theme.text; c.drawRect(0f, 0f, width.toFloat(), Ui.heavy(context).toFloat(), p) }
        }.apply { orientation = LinearLayout.VERTICAL; isClickable = true; setPadding(0, Ui.heavy(context), 0, 0) }
        make(c)
        // the cross stands beside whatever comes first
        val first = c.getChildAt(0); val lp = first.layoutParams as LinearLayout.LayoutParams; c.removeViewAt(0)
        c.addView(LinearLayout(context).apply {
            addView(first, LinearLayout.LayoutParams(0, lp.height, 1f).apply { setMargins(lp.leftMargin, lp.topMargin, 0, lp.bottomMargin) })
            addView(CloseKey(context, closes) { close() }, LinearLayout.LayoutParams(Parts.px(context, 48f), Parts.px(context, 48f)))
        }, 0, LinearLayout.LayoutParams(-1, -2))
        card = c; addView(c); follow(); changed()
    }

    open fun close() {
        val c = card ?: return
        c.findFocus()?.clearFocus()
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        card = null; removeView(c); changed()
    }

    override fun follow() {
        val c = card ?: return
        c.setBackgroundColor(HexColor.withAlpha(Ui.theme.surface, 0xff))
        fun walk(v: View) { if (v is Follows) v.follow(); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(c)
    }

    /** Covered by the keyboard. */
    var covered = 0
        set(v) { if (v != field) { field = v; requestLayout() } }
    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        card?.measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(maxOf(0, measuredHeight - covered), MeasureSpec.AT_MOST))
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { val low = b - t - covered; card?.let { it.layout(0, low - it.measuredHeight, r - l, low) } }
}

/** **find**: a word on this page, one match after another, and another in its place. */
@SuppressLint("ViewConstructor")
class FindBar(context: Context, private val page: HonePage, changed: () -> Unit) : Low(context, changed) {
    private var asked = ""; private var instead = ""; private var exact = false
    private lateinit var field: FieldRow
    private lateinit var other: FieldRow
    private var count: TextView? = null
    private fun look() { page.find(asked, exact); tell() }
    private fun tell() { count?.text = if (asked.isBlank()) "" else if (page.found == 0) "not on this page" else "${page.foundAt + 1} of ${page.found}" }
    private fun replace(ink: Boolean, all: Boolean) { instead = other.text.toString().trim(); page.replaceFound(instead, ink, all); changed() }

    override val closes = "done finding"
    override fun make(card: LinearLayout) {
        fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(context, word, name, lit) { act(); follow() }
        val m = Parts.px(context, 12f)
        val n = (Parts.note(context, "") as TextView).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; setPadding(m, 0, m, 0); minHeight = Parts.px(context, 48f); gravity = android.view.Gravity.CENTER_VERTICAL }
        count = n
        field = FieldRow(context, "find on this page", { asked }, { null }).apply { keeps = true; hinted("find") }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun afterTextChanged(s: Editable) { if (s.toString() != asked) { asked = s.toString(); look() } }
        })
        field.setOnEditorActionListener { _, _, e -> if (e == null || e.action == android.view.KeyEvent.ACTION_DOWN) { page.stepFind(1); tell() }; true }
        fun side(v: View) = LinearLayout.LayoutParams(-1, -2).apply { setMargins(m, 0, m, 0); card.addView(v, this) }
        side(field)
        card.addView(Parts.keys(context, listOf(key("previous", "previous match") { page.stepFind(-1) }, key("next", "next match") { page.stepFind(1) },
            key("capitals", "match capitals", { exact }) { exact = !exact; look() }, n)))
        other = FieldRow(context, "put in its place", { instead }, { null }).apply { keeps = true; hinted("put in its place") }
        side(other)
        card.addView(Parts.keys(context, listOf(key("this one", "replace this one") { replace(false, false) }, key("all", "replace all of them") { replace(false, true) }) +
            (if (page.canPaste) listOf(key("this one, with what you copied", "replace this one with the copied handwriting") { replace(true, false) }, key("all, with what you copied", "replace all with the copied handwriting") { replace(true, true) }) else emptyList())))
    }

    override fun open() {
        super.open(); look()
        field.requestFocus(); field.selectAll()
        context.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0)
    }
    override fun close() { if (isOpen) { count = null; page.endFind() }; super.close() }
    override fun follow() { super.follow(); tell() }
}
