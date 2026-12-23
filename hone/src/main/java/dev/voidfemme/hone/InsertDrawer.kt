package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.CellAlign
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.layerOfControl
import dev.voidfemme.hone.core.layers
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkStroke
import kotlin.math.hypot

/** What **insert** pulls out: everything that goes on a page besides writing and drawing. */
class InsertDrawer(private val page: HonePage, private val drawer: () -> Drawer, private val draw: () -> Unit, private val large: () -> Unit, private val changed: () -> Unit) {
    private val c: Context = page.activity
    private fun key(word: String, name: String = word, act: () -> Unit) = WordKey(c, word, name) { act() }
    private fun shut() { drawer().close(); changed() }

    val pulls = Pulls("insert", listOf(
        Quick("picture", section = ::picture),
        Quick("table", section = ::table),
        Quick("link", section = ::link),
        Quick("control", section = ::control),
        Quick("check box", { page.hasChecks(page.target()) }, act = { page.setChecks(page.target()); changed() }),
        Quick("write large", act = { large(); drawer().close() }),
    ), first = 0)

    private fun picture() = listOf(Parts.heading(c, "picture"), Parts.note(c, "At the cursor it goes in the line of text. With no cursor it goes below, and stays where it is."),
        Parts.keys(c, listOf(key("from a file", "picture from a file") { shut(); page.pickPicture() }, key("what was copied", "the copied picture") { shut(); page.pastePicture() })),
        Parts.heading(c, "under the calipers"), Parts.note(c, "Open the legs as wide as the picture should be. It hangs just under them."),
        Parts.keys(c, listOf(key("from a file", "picture from a file, under the calipers") { legs { page.pickUnderLegs() } }, key("what was copied", "the copied picture, under the calipers") { legs { page.pasteUnderLegs() } })))
    private fun legs(then: () -> Unit) { if (page.canPutUnderLegs()) { shut(); then() } else page.host.say("Open the calipers first: pull the legs out, or type a width in tools.") }

    private fun table(): List<View> {
        val found = page.tableCands
        return listOf(Parts.heading(c, "table"), Parts.note(c, "Draw its lines on the page, as straight as you like. Then tap them, and make it a table. Your lines stay yours, and stretch to fit what you write."),
            Parts.keys(c, listOf(key("draw the lines", "draw a table's lines") { shut(); draw() }) +
                (if (found.isEmpty()) emptyList() else listOf(key(if (found.size == 1) "use the lines on the page" else "use the first of ${found.size} on the page", "make a table of the lines on the page") { shut(); page.openTable(found[0]); changed() }))),
            Parts.note(c, "With the cursor in a table, its bar has rows, columns and the rest."))
    }

    private fun link(): List<View> {
        val ids = page.selectedItems().mapTo(LinkedHashSet()) { it.id }
        return listOf(Parts.heading(c, "link")) + (if (ids.isEmpty()) listOf(Parts.note(c, "Select some words or a drawing first. Then a link can go from there to a page, a heading, a file or an address."))
            else LinkKeys(page, ids) { shut() }.views())
    }

    private fun control() = listOf(Parts.heading(c, "control"), Parts.note(c, "It sets a value kept with this page, or one of Hone's own settings. Hold one on the page to change it.")) + listOf(
        ControlKind.SLIDER to "a number, by dragging", ControlKind.SWITCH to "on or off", ControlKind.CHECK to "a box to tick", ControlKind.CHOICE to "one of several", ControlKind.READOUT to "shows a value, and changes nothing").map { (k, about) ->
        PageRow(c, k.word, about, "new ${k.word}") {
            shut()
            val id = page.placeControl(k)
            if (id == null) page.host.say("There is nowhere to put it: the layer is locked or hidden.") else {
                page.bindControl(id, Binding.PageValue(page.freshValueName() ?: "value")); page.selectedControl = id; changed() }
        } }
}

/** Where words or a drawing lead: what there is to choose from, found as it is typed. */
class LinkKeys(private val page: HonePage, private val ids: Set<Long>, private val done: () -> Unit) {
    private val c: Context = page.activity
    private fun to(link: String?) { page.setLink(ids, link); done() }

    fun views(): List<View> {
        val now = page.document.items.firstOrNull { it.id in ids }?.let { i -> (i as? dev.voidfemme.hone.core.DocWord)?.style?.link ?: (i as? dev.voidfemme.hone.core.DocFigure)?.link }
        val out = ArrayList<View>()
        if (now != null) {
            val said = Parts.note(c, "It leads to: ${page.describeLink(now).replaceFirstChar { it.lowercase() }}").apply { setPadding(0, Parts.px(c, 8f), 0, 0) } as android.widget.TextView
            WordStyle.linkedDoc(now)?.let { id -> page.briefs { all -> all.firstOrNull { it.first == id }?.let { said.text = "It leads to: ${it.second.title}" } } }
            if (WordStyle.linkedDoc(now) == null) said.text = "It leads to: $now"
            out.add(said)
            out.add(Parts.keys(c, listOf(WordKey(c, "open", "open the link") { page.openLink(now) }, WordKey(c, "remove", "remove the link") { to(null) })))
        }
        val found = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        var all: List<Pair<String, DocBriefs.Brief>> = emptyList()
        val field = FieldRow(c, "link to", { "" }, { null })
        fun look() {
            val q = field.text.toString().trim()
            found.removeAllViews()
            fun row(title: String, under: String, name: String, act: () -> Unit) = found.addView(PageRow(c, title, under, name, act), LinearLayout.LayoutParams(-1, -2))
            if (Regex("^([a-zA-Z][a-zA-Z0-9+.-]*:\\S+|[^\\s]+\\.[a-zA-Z]{2,}(/\\S*)?)$").matches(q)) row(q, "this address", "link to address: $q") { to(if (Regex("^[^\\s:/]+@[^\\s:/]+$").matches(q)) "mailto:$q" else q) }
            var n = 0
            for ((id, b) in all) {
                if (id != page.document.id && (q.isEmpty() || b.title.contains(q, true)) && n++ < MOST) row(b.title, "a page", "link to page: ${b.title}") { to(WordStyle.docLink(id)) }
                // headings only once something is typed, or for the page that is open
                for ((word, h) in b.heads) if ((if (q.isEmpty()) id == page.document.id else h.contains(q, true)) && n++ < MOST) row(h, "a heading in ${b.title}", "link to heading: $h") { to(WordStyle.docLink(id, word)) }
            }
            if (q.isNotEmpty() && all.none { it.second.title.equals(q, true) }) row(q, "a new page", "link to a new page: $q") { page.linkToNew(ids, q); done() }
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun afterTextChanged(s: Editable) = look()
        })
        page.briefs { all = it; look() }
        out.add(Parts.keys(c, listOf(WordKey(c, "a new page", "link to a new page of these words") { page.linkToNew(ids); done() }, WordKey(c, "a file", "link to a file") { page.linkToFile(ids); done() })))
        out.add(Parts.note(c, "Or type a page's name, a heading, or an address")); out.add(field); out.add(found)
        return out
    }
    private companion object { const val MOST = 12 }
}

/** The keys for tables: while its lines are drawn, and with the cursor in one of its cells. */
class TableKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c: Context = page.activity
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit) { act(); changed() }
    private fun bar(word: String, name: String, act: () -> Unit) = BladeKey(word, view = { key(word, name) { act() } })

    fun lineKeys(): List<BladeKey> {
        val made = page.tableAdding != null
        return listOf(
            bar(if (made) "put the lines in" else "make it a table", if (made) "put the lines in the table" else "make it a table") { page.putIn(); if (made) page.finishAddingLines() else page.makeTable() },
            bar("take a line back", "take the last line back") { page.putIn(); page.undoTableLine() },
            bar("leave it", "leave the lines as they are") { page.endTableEdit() })
    }

    fun part(): List<View> {
        fun at() = page.caretTable()
        fun on(f: (Long, Int) -> Unit) { at()?.let { (id, cell) -> f(id, cell) } ?: page.host.say("Put the cursor in the table first.") }
        fun col() = at()?.let { (id, cell) -> page.table(id)?.let { it.alignOf(cell % it.grid.columns) } }
        val box = { at()?.let { page.floatOf(it.first) } }
        return listOf(
            Parts.keys(c, listOf(key("add a row") { on(page::addRow) }, key("take this row away") { on(page::removeRow) }, key("add a column") { on(page::addColumn) }, key("take this column away") { on(page::removeColumn) })),
            Parts.note(c, "This column's words"),
            Parts.keys(c, listOf("as they suit" to CellAlign.AUTO, "left" to CellAlign.LEFT, "middle" to CellAlign.CENTER, "right" to CellAlign.RIGHT).map { (w, a) ->
                key(w, "column: $w", { col() == a }) { on { id, cell -> page.alignColumn(id, cell % (page.table(id)?.grid?.columns ?: 1), a) } } }),
            SwitchRow(c, "beside the text", "off: between the paragraphs", { box() != null }) { v -> on { id, _ -> page.floatTable(id, v) }; changed() },
            SwitchRow(c, "text goes round the table", "while it stands beside the text", { box()?.wrapText == true }) { v -> box()?.let { page.wrapText(it, v) } ?: page.host.say("Put it beside the text first."); changed() },
            Parts.keys(c, listOf(key("wider", "table wider") { wide(box() != null) { page.widenTable(it, 1.15) } }, key("narrower", "table narrower") { wide(box() != null) { page.widenTable(it, 1 / 1.15) } },
                key("add a missing line") { on { id, _ -> page.addTableLines(id) } }, key("back to a drawing", "turn the table back into a drawing") { on { id, _ -> page.unmakeTable(id) } })))
    }
    private fun wide(beside: Boolean, f: (Long) -> Unit) { if (beside) page.caretTable()?.let { f(it.first) } else page.host.say("In the text a table is as wide as the text. Put it beside the text to change that.") }
}

/** The keys for a control on the page that is held. */
class ControlKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c: Context = page.activity
    private val id: Long? get() = page.selectedControl
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit) { act(); changed() }

    fun keys(): List<BladeKey> = listOf(
        BladeKey("name", part = { listOf(FieldRow(c, "control's name", { id?.let { page.control(it)?.title() } ?: "" }, { v -> id?.let { page.nameControl(it, v) }; changed(); null })) }),
        BladeKey("sets", part = ::sets), BladeKey("kind", part = ::kind),
        BladeKey("layer", part = { listOf(Parts.keys(c, page.document.layers.reversed().map { l -> key(l.name, "to layer: ${l.name}", { id?.let { page.control(it) }?.let { page.document.layerOfControl(it) } == l.id }) { id?.let { page.setControlLayer(it, l.id) } } })) }),
        BladeKey("delete", view = { key("delete", "delete the control") { id?.let { page.deleteControl(it) }; page.selectedControl = null } }),
        BladeKey("done", view = { key("done") { page.selectedControl = null } }))

    private fun bound() = id?.let { page.control(it)?.bind }
    private fun sets(): List<View> {
        val rows = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val field = FieldRow(c, "find a setting", { "" }, { null })
        fun look() {
            rows.removeAllViews(); val q = field.text.toString().trim().replace(' ', '-')
            val all = Settings.all.filter { q.isEmpty() && (bound() as? Binding.Setting)?.key == it.key || q.isNotEmpty() && (it.key.contains(q, true) || it.comment.contains(field.text.toString().trim(), true)) }
            for (s in all.take(8)) rows.addView(PageRow(c, s.key.replace('-', ' ').replace('.', ' '), s.comment, "sets the setting: ${s.key}") { id?.let { page.bindControl(it, Binding.Setting(s.key)) }; changed() }, LinearLayout.LayoutParams(-1, -2))
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun afterTextChanged(s: Editable) = look()
        })
        look()
        return listOf(Parts.note(c, "A value on this page. Controls with the same one move together.").apply { setPadding(0, Parts.px(c, 8f), 0, 0) },
            Parts.keys(c, page.pageValueNames().map { n -> key(n, "sets the value: $n", { (bound() as? Binding.PageValue)?.name == n }) { id?.let { page.bindControl(it, Binding.PageValue(n)) } } } +
                key("a new one", "sets a new value") { id?.let { page.bindControl(it, Binding.PageValue(page.freshValueName() ?: "value")) } }),
            Parts.note(c, "Or one of Hone's settings"), field, rows)
    }

    private fun kind(): List<View> {
        val i = id ?: return emptyList()
        return listOfNotNull(Parts.keys(c, page.controlKinds(i).map { k -> key(k.word, "kind: ${k.word}", { page.control(i)?.kind == k }) { page.setControlKind(i, k) } }),
            if (bound() is Binding.PageValue) Parts.note(c, "What it can be: 0 to 10, 0 to 1 by 0.05, on | off, or words with | between them") else null,
            if (bound() is Binding.PageValue) FieldRow(c, "control's range", { page.controlRange(i) }, { v -> if (page.setControlRange(i, v)) { changed(); null } else "That isn't a range.".also { page.host.say("That isn't a range. Try 0 to 10, or a | b | c.") } }) else null)
    }
}

/** Round the control that is held: drag inside it to move it, or the round handle at its end to stretch it. */
@SuppressLint("ViewConstructor")
class ControlFrame(context: Context, private val page: HonePage) : View(context) {
    private var id: Long? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Ui.dp(context, 10f); private val pad = Ui.dp(context, 8f)
    private var stretching = false; private var x0 = 0f; private var y0 = 0f; private var moving = false
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; visibility = GONE }

    private fun rect(): RectF? = id?.let { page.controlRect(it) }?.let { RectF(it).apply { inset(-pad, -pad) } }
    fun put(control: Long?) { id = control; visibility = if (rect() == null) GONE else VISIBLE; invalidate() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = id ?: return false; val r = rect() ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stretching = hypot(e.x - r.right, e.y - r.centerY()) <= Ui.dp(context, 24f)
                if (!stretching && !r.contains(e.x, e.y)) return false
                x0 = e.x; y0 = e.y; moving = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moving && hypot(e.x - x0, e.y - y0) > Ui.dp(context, 4f)) moving = true
                if (moving) send(i, e, false)
            }
            MotionEvent.ACTION_UP -> if (moving) send(i, e, true)
            MotionEvent.ACTION_CANCEL -> if (moving) { if (stretching) page.stretchControl(i, 0f, true) else page.moveControlBy(i, 0f, 0f, true) }
        }
        invalidate()
        return true
    }
    private fun send(i: Long, e: MotionEvent, done: Boolean) = if (stretching) page.stretchControl(i, e.x - x0, done) else page.moveControlBy(i, e.x - x0, e.y - y0, done)

    override fun onDraw(c: Canvas) {
        val r = rect() ?: return
        p.style = Paint.Style.STROKE; p.strokeWidth = Ui.heavy(context).toFloat(); p.color = Ui.theme.text; c.drawRect(r, p)
        p.style = Paint.Style.FILL; p.color = Ui.theme.signal; c.drawCircle(r.right, r.centerY(), knob, p)
    }
}

/** A place to write in with the pen, larger than the page: the ink, over the two lines that letters stand between. */
@SuppressLint("ViewConstructor")
class Pad(context: Context, prefs: Prefs, private val letterDp: Float, private val changed: () -> Unit = {}) : FrameLayout(context) {
    private val ink = InkCanvas.backends[prefs.backend.coerceIn(0, InkCanvas.backends.lastIndex)].second(context)
    private val p = Paint()
    /** One letter's height here, px, and the line they stand on. */
    val letter get() = Ui.dp(context, letterDp)
    private val base get() = height / 2f + letter / 2
    val strokes: List<InkStroke> get() = ink.strokes

    init {
        setWillNotDraw(false); contentDescription = "write here with the pen"
        ink.view.setBackgroundColor(0); ink.drawWithFinger = false; ink.color = Ui.theme.ink
        ink.listener = dev.voidfemme.ink.InkListener { changed() }
        addView(ink.view, LayoutParams(-1, -1))
    }
    fun width(px: Float) { ink.strokeWidth = px }
    fun follow() { ink.color = Ui.theme.ink; invalidate() }
    fun back() { ink.setStrokes(ink.strokes.dropLast(1)); changed() }
    fun clear() { ink.setStrokes(emptyList()); changed() }
    fun release() = ink.release()

    override fun onDraw(c: Canvas) {
        c.drawColor(HexColor.withAlpha(Ui.theme.page, 0xff))
        val r = Ui.rule(context).toFloat()
        p.color = Ui.theme.text; c.drawRect(0f, base, width.toFloat(), base + r, p)
        p.color = HexColor.withAlpha(Ui.theme.text, 0x50); c.drawRect(0f, base - letter, width.toFloat(), base - letter + r, p)
    }
}

/** **write large**: a few words in a large hand at the foot of the page, which then go in at the cursor in the page's own size. */
@SuppressLint("ViewConstructor")
class WriteLarge(context: Context, private val page: HonePage, private val changed: () -> Unit) : ViewGroup(context) {
    private var card: LinearLayout? = null
    private var pad: Pad? = null
    val isOpen get() = card != null

    fun open() {
        if (isOpen) return
        val pad = Pad(context, page.settings, LETTER)
        this.pad = pad
        card = object : LinearLayout(context) {
            private val p = Paint()
            override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); p.color = Ui.theme.text; c.drawRect(0f, 0f, width.toFloat(), Ui.heavy(context).toFloat(), p) }
        }.apply {
            orientation = LinearLayout.VERTICAL; isClickable = true; setPadding(0, Ui.heavy(context), 0, 0)
            addView(Parts.keys(context, listOf(WordKey(context, "put it in", "put it in the page") { putIn() }, WordKey(context, "take back", "take the last stroke back") { pad.back() },
                WordKey(context, "clear", "clear what is written") { pad.clear() }, WordKey(context, "done", "done writing large") { putIn(); close() })))
            addView(pad, LinearLayout.LayoutParams(-1, Parts.px(context, 208f)))
        }
        addView(card); follow(); changed()
    }

    private fun scale() = page.letterPx / (pad?.letter ?: 1f)

    /** The ink goes in at the cursor (or the end), as if it had been written there in the page's size. */
    private fun putIn() {
        val pad = pad ?: return
        val ink = pad.strokes; if (ink.isEmpty()) return
        val k = scale()
        page.compose(true)
        for (s in ink) page.addStroke(InkStroke(dev.voidfemme.hone.core.PackedPoints.of(s.points.map { it.copy(x = it.x * k + 2 * page.letterPx, y = it.y * k + page.viewHeight / 3) }), Ui.theme.ink, s.width * k, tags = s.tags))
        page.compose(false)
        pad.clear(); changed()
    }

    fun close() { val c = card ?: return; card = null; pad?.release(); pad = null; removeView(c); changed() }

    fun follow() {
        val c = card ?: return
        c.setBackgroundColor(HexColor.withAlpha(Ui.theme.surface, 0xff)); pad?.follow(); pad?.width(Ui.dp(context, page.settings.strokeWidthDp) / scale())
        fun walk(v: View) { if (v is Follows) v.follow(); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(c)
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        card?.measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.AT_MOST))
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { card?.let { it.layout(0, b - t - it.measuredHeight, r - l, b - t) } }
    private companion object { const val LETTER = 48f }
}
