package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.ColourNames
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Kept
import dev.voidfemme.hone.core.Palettes
import kotlin.math.roundToInt

/** The list of names colours are called by, read once, away from the screen's thread. */
object Named {
    @Volatile private var names: ColourNames? = null
    private var waiting: ArrayList<() -> Unit>? = null

    /** What the list calls [argb], or null while it is still being read; then [later] is told. */
    fun of(c: Context, argb: Int, later: () -> Unit): String? {
        names?.let { return it.of(argb) }
        waiting?.let { it.add(later); return null }
        waiting = arrayListOf(later)
        val assets = c.applicationContext.assets; val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread {
            val read = runCatching { assets.open("colours/names.csv").bufferedReader().useLines { ColourNames(it) } }.getOrElse { ColourNames(emptySequence()) }
            names = read
            main.post { val all = waiting.orEmpty(); waiting = null; all.forEach { it() } }
        }.start()
        return null
    }
}

/** As high as a key: being on a single line undoes the height a field asks for itself. */
private fun FieldRow.tall() = apply { minimumHeight = Parts.px(context, 48f) }

/** While a colour is picked: what it is called, the key that keeps it, and the colours of the chosen palette to take. */
@SuppressLint("ViewConstructor")
class KeptColours(private val page: HonePage, private val now: () -> Int, private val take: (Int) -> Unit) : LinearLayout(page.activity), Follows {
    private var palettes: Palettes
        get() = page.settings.palettes
        set(v) { page.settings.palettes = v }
    /** The colour the name stands for. It goes with the one picked, and a name being typed goes in before it does. */
    private var colour = solid()
    /** What was typed, for the very colour it was typed for. */
    private var typed: Kept? = null
    private var made: Palettes? = null
    private val name = FieldRow(context, "name of the colour", { own() ?: Named.of(context, colour) { if (isAttachedToWindow) follow() }.orEmpty() }, { call(it); null }).tall()
    private val byHone = Parts.words(context, "named by Hone, until you type your own", 13f, quiet = true)
    private val keep = WordKey(context, "keep", "keep the colour", { mine() != null }) {
        name.clearFocus(); val had = palettes.current
        if (mine() == null) put(palettes.keep(colour, own())) else page.host.say("It is in ${had?.name} already.")
    }
    private val rest = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(name, LayoutParams(0, -2, 1f)); addView(keep, LayoutParams(-2, -2).apply { marginStart = Parts.px(context, 8f) })
        }, LayoutParams(-1, -2))
        addView(byHone); addView(rest, LayoutParams(-1, -2).apply { topMargin = Parts.px(context, 8f) })
        follow()
    }

    private fun solid() = HexColor.withAlpha(now(), 0xff)
    private fun mine() = palettes.current?.colours?.firstOrNull { it.argb == colour }
    private fun own() = mine().let { if (it != null) it.name else typed?.takeIf { t -> t.argb == colour }?.name }

    /** Typed: it is called that where it is kept already, or once it is. */
    private fun call(s: String) {
        val k = palettes.current?.colours?.indexOfFirst { it.argb == colour } ?: -1
        if (k >= 0) put(palettes.call(palettes.now, k, s)) else { typed = Kept(colour, s.takeIf { it.isNotBlank() }); follow() }
    }
    private fun put(p: Palettes) { palettes = p; follow() }

    override fun follow() {
        if (colour != solid()) { if (name.isFocused) name.finish(); colour = solid() }
        name.follow(); keep.follow()
        // its place stays, so nothing under it jumps while a finger moves
        byHone.visibility = if (own() == null) VISIBLE else INVISIBLE
        val p = palettes; if (p != made) { made = p; make(p) }
    }

    private fun make(p: Palettes) {
        rest.removeAllViews()
        rest.addView(Parts.keys(context, p.all.mapIndexed { i, one -> WordKey(context, one.name, "palette: ${one.name}", { palettes.now == i }) { put(palettes.choose(i)) }.exactly() } +
            WordKey(context, "new palette") { put(palettes.add()) }), LayoutParams(-1, -2))
        val colours = p.current?.colours.orEmpty()
        if (colours.isNotEmpty()) rest.addView(Parts.keys(context, colours.map { k -> ColourSquare(context, k.argb, "use ${k.name ?: HexColor.format(k.argb)}") { take(k.argb) } }), LayoutParams(-1, -2))
    }
}

/** Every palette: its name and a strip of its colours, and under the open one all there is to do with it. */
@SuppressLint("ViewConstructor")
class PaletteList(private val page: HonePage, private val changed: () -> Unit) : LinearLayout(page.activity) {
    private var palettes: Palettes
        get() = page.settings.palettes
        set(v) { page.settings.palettes = v }
    private var open = if (palettes.all.isEmpty()) -1 else palettes.now
    /** The colour of the open one that the compass is out for. */
    private var picking = -1

    init { orientation = VERTICAL; make() }

    /** Does [how] to them. A name being typed goes in first, while it still stands for the same one. */
    private fun put(open: Int = this.open, picking: Int = -1, how: (Palettes) -> Palettes = { it }) {
        findFocus()?.clearFocus()
        this.open = open; this.picking = picking; palettes = how(palettes); make(); changed()
    }
    private fun row(v: View, above: Float = 0f, at: Int = -1) = addView(v, at, LayoutParams(-1, -2).apply { topMargin = Parts.px(context, above) })
    private fun name(i: Int) = palettes.all[i].name.let { n -> WordKey(context, n, "open palette: $n", { open == i }) { put(if (open == i) -1 else i) { it.choose(i) } }.exactly().opening() }

    private fun make() {
        removeAllViews()
        val all = palettes.all
        if (all.isEmpty()) row(Parts.note(context, "Colours to keep together. They are there wherever a colour is picked."))
        for ((i, p) in all.withIndex()) {
            val strip = Strip(context) { palettes.all.getOrNull(i)?.colours.orEmpty() }
            row(name(i), if (i == 0) 0f else 16f); row(strip)
            if (open == i) one(i, p.colours, strip)
        }
        row(Parts.keys(context, listOf(WordKey(context, "new palette") { put(palettes.all.size) { it.add() } })), 16f)
    }

    private fun one(i: Int, colours: List<Kept>, strip: View) {
        val head = getChildAt(childCount - 2)
        row(FieldRow(context, "name of the palette", { palettes.all.getOrNull(i)?.name.orEmpty() }, { s ->
            palettes = palettes.rename(i, s)
            // only its key is made again: another name may be typed in by now
            post { val at = indexOfChild(head); if (at >= 0 && isAttachedToWindow) { removeViewAt(at); row(name(i), if (i == 0) 0f else 16f, at) } }
            null
        }).tall(), 8f)
        colours.forEachIndexed { k, c -> colour(i, k, c, strip) }
        row(Parts.keys(context, listOf(
            WordKey(context, "add a colour") { put(picking = palettes.all[i].colours.size) { it.another(i, page.penColour(HonePage.Mode.DOODLE)) } },
            WordKey(context, "from this page", "add the colours on this page") {
                val had = palettes.all[i].colours.size; put { it.addTo(i, page.coloursUsed(24)) }
                if (palettes.all[i].colours.size == had) page.host.say("Nothing on this page that isn't here already.")
            },
            Sure(context, "delete palette", "delete the palette") { put(-1) { it.remove(i) } })))
    }

    private fun colour(i: Int, k: Int, c: Kept, strip: View) {
        fun kept() = palettes.all.getOrNull(i)?.colours?.getOrNull(k) ?: c
        var picker: ColourPicker? = null
        // the compass's own, which is ahead of what is kept while a finger is on it
        fun now() = HexColor.withAlpha(picker?.now ?: kept().argb, 0xff)
        val called = c.name ?: HexColor.format(c.argb)
        val square = ColourSquare(context, ::now, "change $called", { picking == k }) { put(picking = if (picking == k) -1 else k) }
        lateinit var name: FieldRow
        name = FieldRow(context, "name of $called", { kept().name ?: Named.of(context, now()) { if (name.isAttachedToWindow) name.follow() }.orEmpty() }, { palettes = palettes.call(i, k, it); null }).tall()
        val figures = Parts.words(context, HexColor.format(c.argb), 13f, quiet = true).apply { maxLines = 1 }
        row(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            val wide = LayoutParams(0, -2, 1f).apply { marginStart = Parts.px(context, 8f) }
            addView(square)
            // beside large text there is no room for both, and the name matters more
            if (resources.configuration.fontScale > 1.3f) addView(Parts.column(context, name, figures), wide)
            else { addView(name, wide); addView(figures, LayoutParams(-2, -2).apply { marginStart = Parts.px(context, 12f) }) }
            addView(CloseKey(context, "take out $called") { put { it.drop(i, k) } }, LayoutParams(Parts.px(context, 48f), -2))
        })
        if (picking != k) return
        val p = ColourPicker(page, { kept().argb }, { v -> palettes = palettes.recolour(i, k, v); strip.invalidate() }, used = false, palettes = false) {
            square.invalidate(); figures.text = HexColor.format(now()); name.follow()
        }
        picker = p; row(p)
        post { if (p.isAttachedToWindow) p.requestRectangleOnScreen(android.graphics.Rect(0, -square.height, p.width, p.height)) }
    }

    /** A palette's colours side by side, as flat fields. */
    private class Strip(context: Context, private val get: () -> List<Kept>) : View(context) {
        private val p = Paint()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), Parts.px(context, 28f))
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = Ui.rule(context).toFloat(); val all = get()
            for ((i, k) in all.withIndex()) { p.color = k.argb; c.drawRect((w * i / all.size).roundToInt().toFloat(), 0f, (w * (i + 1) / all.size).roundToInt().toFloat(), h, p) }
            p.color = HexColor.withAlpha(Ui.theme.text, 0xff)
            c.drawRect(0f, 0f, w, r, p); c.drawRect(0f, h - r, w, h, p); c.drawRect(0f, 0f, r, h, p); c.drawRect(w - r, 0f, w, h, p)
        }
    }
}
