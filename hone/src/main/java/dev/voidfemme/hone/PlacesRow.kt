package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Hubs
import dev.voidfemme.hone.core.WordStyle

/** One place to go: its sign, what it is, and under that the name of the document it leads to. */
@SuppressLint("ViewConstructor")
class PlaceKey(context: Context, private val sign: Sign, what: String, private val go: () -> Unit) : View(context) {
    /** What it is, over the name. */
    var what = what
        private set
    /** The document's name, or (when [leads] is false) why there is none. */
    var place = ""
        private set
    /** There is somewhere to go. If not it is grey, stays in its place, and a press says why. */
    var leads = false
        private set
    private val slop = Ui.dp(context, 8f)
    private val fill = Paint()
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG)

    init { isClickable = true; isFocusable = true; put("", false) }

    fun put(name: String, leads: Boolean, what: String = this.what) {
        if (name == place && leads == this.leads && what == this.what && contentDescription != null) return
        place = name; this.what = what; this.leads = leads; contentDescription = if (name.isEmpty()) what else "$what: $name"; invalidate()
    }

    override fun onDraw(c: Canvas) {
        val t = Ui.theme; val d = resources.displayMetrics.density
        if (isPressed) { fill.color = HexColor.withAlpha(t.text, 0xff); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill) }
        val ink = if (isPressed) HexColor.withAlpha(t.page, 0xff) else if (leads) t.text else t.labels
        Signs.draw(c, sign, 24 * d, height / 2f, d, ink)
        val x = 46 * d; val room = width - x - 6 * d
        // both lines always fit, however large the text
        val small = Ui.sp(context, 12f); val large = Ui.sp(context, 17f)
        val fit = minOf(1f, (height - 4 * d) / ((small + large) * 1.25f))
        type.textSize = small * fit; type.typeface = Ui.sans; type.color = if (isPressed) ink else t.labels
        val top = (height - (small + large) * 1.25f * fit) / 2f
        c.drawText(TextUtils.ellipsize(what.shown(), type, room, TextUtils.TruncateAt.END).toString(), x, top + small * fit, type)
        type.textSize = large * fit; type.typeface = if (leads) Ui.sansMedium else Ui.sans; type.color = ink
        // a longer name is a little smaller before it is cut short
        type.measureText(place).let { if (it > room) type.textSize *= maxOf(0.8f, room / it) }
        c.drawText(TextUtils.ellipsize(place, type, room, TextUtils.TruncateAt.END).toString(), x, top + (small * 1.25f + large) * fit, type)
        if (isFocused) { fill.color = t.link; c.drawRect(0f, height - 4 * d, width.toFloat(), height.toFloat(), fill) }
    }

    override fun onFocusChanged(gain: Boolean, direction: Int, previous: android.graphics.Rect?) { super.onFocusChanged(gain, direction, previous); invalidate() }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Button"
        if (!leads) info.stateDescription = "nothing to do now"
    }

    @Suppress("ClickableViewAccessibility")   // a screen reader's click comes through performClick, below
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val inside = e.x >= -slop && e.y >= -slop && e.x < width + slop && e.y < height + slop
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // the hand that writes at the top of the page may rest here
                if (PalmGuard.Pen.down && e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) return false
                isPressed = true; invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (isPressed && !inside) { isPressed = false; invalidate() }
            MotionEvent.ACTION_UP -> { val was = isPressed; isPressed = false; invalidate(); if (was && inside) performClick() }
            MotionEvent.ACTION_CANCEL -> { isPressed = false; invalidate() }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); Refusals.asked(this); go(); return true }
}

/**
 * The line over the page: back to where you were, the name of this one (pressed, it can be changed),
 * the opening page, and the nearest hub (a page
 * that leads to many others, [Hubs]). Each says which page that is, and never changes place.
 */
@SuppressLint("ViewConstructor")
class PlacesRow(context: Context, private val page: HonePage, private val left: () -> Unit, private val moved: () -> Unit) : ViewGroup(context) {
    private val back = PlaceKey(context, Sign.UNDO, "back to") { if (page.followBack()) left() else page.host.end("There is nothing to go back to.", -1) }
    private val name = PlaceKey(context, Sign.WRITE, "rename this page") { left(); rename() }
    private val index = PlaceKey(context, Sign.INDEX, "opening page") { if (page.isRoot()) page.host.end("This is the opening page.") else { page.openRoot(); left() } }
    private val hub = PlaceKey(context, Sign.HUB, "nearest hub") { near.let { if (it == null) page.host.end("No links lead from here to a page with many links.") else { page.openAt(it); left() } } }
    private val keys = listOf(back, name, index, hub)
    private val paint = Paint()

    /** Every document's name and what it leads to, as last read. */
    private var names: Map<String, String> = emptyMap()
    private var links: Map<String, List<String>> = emptyMap()
    private var near: String? = null
    /** What [names] and [links] were last asked for. */
    private var asked: Any? = null
    private var seen: dev.voidfemme.hone.core.Doc? = null
    private val again = Runnable { tell() }

    init { setWillNotDraw(false); for (k in keys) addView(k) }

    // ---------------------------------------------------------------- the page's name, typed

    /** While the name is typed: the field, and what is beside it, in place of the keys. */
    private var typing: LinearLayout? = null
    private var field: FieldRow? = null
    private var named = ""
    val naming get() = typing != null

    /** The whole line becomes the name of the open page, chosen, with the keyboard up. */
    fun rename() {
        if (naming || !page.ready) return
        named = page.document.id
        val f = FieldRow(context, "name of this page", { page.title() }, { null }).apply {
            keeps = true; setText(if (page.untitled) "" else page.title()); hint = "a name for this page"; setHintTextColor(Ui.theme.labels)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17f); setSelectAllOnFocus(true)
            // over FieldRow's own: this field goes away when it is done
            setOnEditorActionListener { _, action, e ->
                if (action == EditorInfo.IME_ACTION_DONE || e?.keyCode == android.view.KeyEvent.KEYCODE_ENTER) { if (e == null || e.action == android.view.KeyEvent.ACTION_DOWN) endNaming(true); true } else false
            }
        }
        val l = LinearLayout(context).apply { gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(Parts.px(context, 16f), 0, 0, 0) }
        l.addView(f, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        l.addView(WordKey(context, "done", "keep this name") { endNaming(true) }); l.addView(WordKey(context, "never mind", "keep the name it had") { endNaming(false) })
        typing = l; field = f; for (k in keys) k.visibility = GONE; addView(l)
        f.requestFocus(); f.selectAll()
        post { context.getSystemService(InputMethodManager::class.java).showSoftInput(f, 0) }
        moved()
    }

    /** The name goes in, if it is to be [kept] and is another; the keys come back. */
    fun endNaming(kept: Boolean) {
        val l = typing ?: return; val f = field!!; val said = f.text.toString().trim()
        typing = null; field = null
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        f.clearFocus(); removeView(l); for (k in keys) k.visibility = VISIBLE
        if (kept && page.document.id == named && said != page.title() && !(said.isEmpty() && page.untitled)) page.setDetails(said, page.document.meta.notes)
        tell(); moved()
    }

    /** Something may have changed. The documents are only looked through when which one is open, the way back or the opening page has, or [other] has. */
    fun update(other: Any?) {
        for (k in keys) k.invalidate(); invalidate(); field?.follow()
        if (naming && page.document.id != named) endNaming(false)
        val now = listOf(page.document.id, page.wayBack, page.settings.rootDoc, other)
        if (now == asked || page.document.id.isEmpty()) return
        asked = now; tell()
        page.briefs { all ->
            if (asked != now) return@briefs   // asked again meanwhile
            names = all.associate { (id, b) -> id to b.title }; links = all.associate { (id, b) -> id to b.links.map { it.target } }
            tell()
        }
    }

    /** The open document was changed: links just made on it count, once the hand rests. */
    fun changed() {
        if (page.document === seen) return
        seen = page.document; tellName(); removeCallbacks(again); postDelayed(again, REST_MS)
    }

    private fun tellName() = name.put(page.title(), page.ready, if (page.untitled) "name this page" else "rename this page")

    private fun tell() {
        tellName()
        val doc = page.document; val root = page.settings.rootDoc
        val from = page.wayBack
        back.put(if (from == null) "nowhere yet" else names[from] ?: "…", from != null)
        index.put(if (page.isRoot()) "you are here" else names[root] ?: "Index", !page.isRoot())
        // what is on the page now, not what was last saved; until it has been read, what was saved
        val here = if (page.ready) doc.words.mapNotNull { WordStyle.linkedDoc(it.style.link) } + doc.items.filterIsInstance<dev.voidfemme.hone.core.DocFigure>().mapNotNull { WordStyle.linkedDoc(it.link) } else links[doc.id].orEmpty()
        near = if (doc.id in links) Hubs.nearest(doc.id, links + (doc.id to here), setOfNotNull(root)) else null
        hub.put(near?.let { names[it] } ?: "none near", near != null)
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        typing?.measure(MeasureSpec.makeMeasureSpec(measuredWidth - 2 * Ui.rule(context), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight - Ui.rule(context), MeasureSpec.EXACTLY))
        for (i in keys.indices) keys[i].measure(MeasureSpec.makeMeasureSpec(edge(i + 1) - edge(i) - Ui.rule(context), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight - Ui.rule(context), MeasureSpec.EXACTLY))
    }
    /** Where key [i]'s own line stands; the last line is the row's far edge. */
    private fun edge(i: Int) = (measuredWidth - Ui.rule(context)) * i / keys.size
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rule = Ui.rule(context)
        typing?.layout(rule, rule, r - l - rule, b - t)
        for (i in keys.indices) keys[i].layout(edge(i) + rule, rule, edge(i + 1), b - t)
    }
    override fun onDraw(c: Canvas) {
        val rule = Ui.rule(context).toFloat(); paint.color = Ui.theme.text
        c.drawRect(0f, 0f, width.toFloat(), rule, paint)
        for (i in 0..keys.size) if (!naming || i == 0 || i == keys.size) c.drawRect(edge(i).toFloat(), 0f, edge(i) + rule, height.toFloat(), paint)
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(again) }

    companion object {
        private const val REST_MS = 600L
        /** Its height, dp: a key's, and more for larger text. */
        fun heightDp(context: Context) = 48f * context.resources.configuration.fontScale.coerceIn(1f, 1.4f)
    }
}
