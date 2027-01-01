package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Lists
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.headings

/**
 * The keys that say how words are set: the same ones in the **text** drawer and on the blade.
 * They act on what is selected, or on the paragraph the cursor is in.
 */
class TextKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c: Context get() = page.activity

    fun act(what: (Set<Long>) -> Unit) {
        val ids = page.target()
        if (ids.isEmpty()) page.host.needs(Spot.SELECT, "Select some words first, or put the cursor in a paragraph.") else { what(ids); changed() }
    }
    private fun words(): List<DocWord> { val ids = page.target(); return if (ids.isEmpty()) emptyList() else page.document.words.filter { it.id in ids } }
    private fun all(f: (WordStyle) -> Boolean): Boolean { val w = words(); return w.isNotEmpty() && w.all { f(it.style) } }

    val bold = { all { it.bold } }; val italic = { all { it.italic } }; val underline = { all { it.underline } }; val strike = { all { it.strike } }
    fun setBold() = act { ids -> val on = !bold(); page.style(ids) { it.copy(bold = on) } }
    fun setItalic() = act { ids -> val on = !italic(); page.style(ids) { it.copy(italic = on) } }
    fun setUnderline() = act { ids -> val on = !underline(); page.style(ids) { it.copy(underline = on) } }

    fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit, false, act)
    private fun switch(word: String, on: () -> Boolean, name: String = word, act: () -> Unit): WordKey = SplitKey(c, word, name, Halves.onOff(on), act)
    /** On the blade there is only room for the words. */
    fun shortMarks() = listOf(key("bold", lit = bold, act = ::setBold), key("italic", lit = italic, act = ::setItalic), key("underline", lit = underline, act = ::setUnderline))
    fun marks() = listOf(switch("bold", bold, act = ::setBold), switch("italic", italic, act = ::setItalic), switch("underline", underline, act = ::setUnderline))

    fun inks(): List<View> = HonePage.INKS.map { (colour, name) ->
        InkKey(c, name.lowercase(), "ink: ${name.lowercase()}", { colour ?: Ui.theme.ink }, { all { it.ink == colour } }) { act { ids -> page.style(ids) { it.copy(ink = colour) } } }
    }
    fun highlights(): List<View> = HonePage.HIGHLIGHTS.map { (colour, name) ->
        InkKey(c, name.lowercase(), "mark: ${name.lowercase()}", { colour ?: 0 }, { all { it.highlight == colour } }) { act { ids -> page.style(ids) { it.copy(highlight = colour) } } }
    }

    private fun level(): Int {
        val there = page.document.paragraphsOf(page.target()).flatMapTo(HashSet()) { p -> p.items.map { it.id } }
        return page.document.headings().firstOrNull { it.first.id in there }?.level ?: 0
    }
    fun headings(): List<View> = listOf("plain text" to 0, "large" to 1, "middle" to 2, "small" to 3).map { (word, n) ->
        key(word, if (n == 0) "plain text" else "heading: $word", { page.target().isNotEmpty() && level() == n }) { act { page.heading(it, n) } }
    }

    private fun list(kind: Lists.Kind): Boolean { val ps = page.document.paragraphsOf(page.target()); return ps.isNotEmpty() && ps.all { Lists.markerOf(it)?.second?.kind == kind } }
    fun lists(): List<View> = listOf(
        key("bullets", "bulleted list", { list(Lists.Kind.BULLET) }) { act { page.setList(it, Lists.Kind.BULLET) } },
        key("numbers", "numbered list", { list(Lists.Kind.NUMBER) }) { act { page.setList(it, Lists.Kind.NUMBER) } },
        switch("check boxes", { page.hasChecks(page.target()) }, "check box items") { page.setChecks(page.target()); changed() })
    fun paragraph(): List<View> = listOf(
        switch("quote", { all { it.quote } }) { act { page.quote(it) } },
        key("further in", "indent more") { act { page.indent(it, 1) } },
        key("further out", "indent less") { act { page.indent(it, -1) } })
    fun rest(): List<View> = listOf(
        switch("strike through", strike) { act { ids -> val on = !strike(); page.style(ids) { it.copy(strike = on) } } },
        key("clear all", "clear all formatting") { act { page.clearStyle(it) } })

    fun fonts(name: String, lit: (String) -> Boolean, set: (String) -> Unit): List<View> = page.fonts.map { (id, word) -> key(if (Fonts.isId(id)) word else word.lowercase(), "$name: ${if (Fonts.isId(id)) word else word.lowercase()}", { lit(id) }) { set(id); changed() }.apply { if (Fonts.isId(id)) exactly() } }
}

/** What **text** pulls out. */
class TextDrawer(private val page: HonePage, private val type: () -> Unit, private val changed: () -> Unit) {
    private val c = page.activity
    private val keys = TextKeys(page, changed)
    private fun part(name: String, at: String) = Quick(name, section = ::everything, at = at)

    val pulls = Pulls("text", listOf(
        Quick("bold", Halves.onOff(keys.bold), keys::setBold), Quick("italic", Halves.onOff(keys.italic), keys::setItalic), Quick("underline", Halves.onOff(keys.underline), keys::setUnderline),
        part("ink", "ink"), part("mark", "mark"), part("heading", "heading"), part("list", "list"),
    ), first = 3)

    private fun everything(): List<View> {
        fun head(s: String) = Parts.heading(c, s).apply { tag = s }
        return listOf(
            head("ink"), Parts.keys(c, keys.inks()),
            head("mark"), Parts.keys(c, keys.highlights()),
            head("heading"), Parts.keys(c, keys.headings()),
            head("list"), Parts.keys(c, keys.lists()), Parts.setting(page, "marks-margin", "margin for marks", changed), Parts.setting(page, "lines-as-written", "lines stay as written", changed), Parts.setting(page, "auto-number", "number the next item", changed),
            Parts.heading(c, "text size"),
            if (page.document.meta.page == null) Parts.setting(page, "letter-size", "text size", changed) else Parts.note(c, "On paper it is set in page, paper: letters on paper."),
            Parts.heading(c, "paragraph"), Parts.keys(c, keys.paragraph()),
            Parts.heading(c, "more"), Parts.keys(c, keys.rest()),
            Parts.heading(c, "typed words"), Parts.keys(c, listOf(keys.key("type", "type with the keyboard") { type() })),
            Parts.note(c, "What you type next is set in"), Living(c, { Fonts.version }) { listOf(Parts.keys(c, keys.fonts("typed words", { page.typeFont == it }) { page.typeFont = it } + keys.key("add a font") { page.chooseFonts() })) },
            Parts.setting(page, "vary-typed-letters", "vary the letters", changed), Parts.setting(page, "type-weight", "weight", changed),
        )
    }
}

/** A key with a colour: a square of it before its name. */
@SuppressLint("ViewConstructor")
open class InkKey(context: Context, word: String, name: String, private val colour: () -> Int, lit: () -> Boolean, act: () -> Unit) : WordKey(context, word, name, lit, false, act) {
    private val p = Paint()
    init { setPadding(Parts.px(context, 38f), 0, Parts.px(context, 12f), 0) }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = Ui.dp(context, 18f); val l = Ui.dp(context, 12f); val t = (height - s) / 2; val r = Ui.rule(context).toFloat()
        p.style = Paint.Style.FILL; p.color = HexColor.withAlpha(Ui.theme.page, 0xff); c.drawRect(l, t, l + s, t + s, p)
        p.color = colour(); c.drawRect(l, t, l + s, t + s, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = r; p.color = currentTextColor; c.drawRect(l, t, l + s, t + s, p)
    }
}

/** A key that goes on doing it while it is held. */
@SuppressLint("ViewConstructor")
class RepeatKey(context: Context, word: String, name: String, private val tick: () -> Unit, private val act: () -> Unit) : WordKey(context, word, name, { false }, false, act) {
    private var ran = false
    private val again = object : Runnable { override fun run() { ran = true; act(); tick(); postDelayed(this, 90) } }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { ran = false; isPressed = true; postDelayed(again, ViewConfiguration.getLongPressTimeout().toLong()) }
            MotionEvent.ACTION_MOVE -> if (e.x < 0 || e.x > width || e.y < 0 || e.y > height) { removeCallbacks(again); isPressed = false }
            MotionEvent.ACTION_UP -> { removeCallbacks(again); val on = isPressed; isPressed = false; if (on && !ran) performClick() }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(again); isPressed = false }
        }
        return true
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(again) }
}
