package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.apparatus.Calipers
import dev.voidfemme.hone.core.DocLayer
import dev.voidfemme.hone.core.apparatus.LengthUnit
import dev.voidfemme.hone.core.Layers
import dev.voidfemme.hone.core.layers

/** What **tools** pulls out: learning the instruments, setting them, and what the pen draws with and on. */
class ToolsDrawer(private val page: HonePage, private val drawer: () -> Drawer, private val changed: () -> Unit) {
    private val c: Context = page.activity
    private fun setting(key: String, name: String) = Parts.setting(page, key, name, changed)
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit) { act(); changed() }
    private fun head(s: String) = Parts.heading(c, s).apply { tag = s }

    val pulls = Pulls("tools", listOf(
        Quick("lessons", section = ::lessons),
        Quick("width", section = ::width),
        Quick("fold away", act = { page.foldAway(); changed() }),
        Quick("colour", section = ::pen, at = "colour"),
        Quick("palettes", section = { listOf(head("palettes"), PaletteList(page, changed)) }),
        Quick("layers", section = ::layers),
        Quick("snapping", Halves.onOff { page.snapping }) { page.snapping = !page.snapping; page.host.say(if (page.snapping) "The instruments settle on lines and crossings, and turn in steps." else "Everything goes exactly where you put it."); changed() },
    ), first = 0)

    private fun lessons(): List<View> {
        val out = arrayListOf(head("Euclid"), Parts.note(c, "Constructions from the Elements, done with the apparatus on this page. His words come as you draw."))
        fun rows(all: List<dev.voidfemme.hone.core.apparatus.tutorial.Lesson>) { for (l in all) {
            val was = page.settings.chapter(l.id)?.split('|')?.takeIf { it.size == 3 && it[0] == page.document.id }
            out.add(LessonRow(c, l, was?.get(1)?.split(',')?.count { it.isNotEmpty() } ?: 0) { if (page.startChapter(l.id) != null) drawer().close() else page.host.end("The page is still opening.") })
        } }
        rows(Construction.all)
        out.add(head("draw your own calculator")); out.add(Parts.note(c, "Crosses and a line on this page, and the instruments reckon on them.")); rows(Construction.reckoning)
        out.add(head("the instruments")); out.add(Parts.note(c, "Short lessons with the apparatus and the pivots."))
        for (l in LessonRun.all) out.add(LessonRow(c, l, LessonRun.done(page.settings, l)) { page.startPractice(l.id); drawer().close() })
        return out
    }

    private fun width(): List<View> {
        fun set(v: String): String? = if (page.setCaliperWidth(v)) { changed(); null } else "a number, such as 5 cm".also { page.host.say("A width is a number, with px, mm, cm or in after it.") }
        return listOf(head("calipers"),
            Parts.column(c, Parts.words(c, "width".shown()), Parts.note(c, "From tip to tip, such as 5 cm. Typing one opens them."), FieldRow(c, "calipers' width", { page.caliperWidth() }, ::set)),
            Parts.column(c, Parts.words(c, "a plain number is in".shown()), Parts.keys(c, LengthUnit.entries.map { u -> val n = u.label; key(n, "read in $n", { page.caliperUnit == u }) { page.caliperUnit = u } })),
            setting("caliper-snap", "settle on lines this near"),
            head("pivots"), Parts.keys(c, listOf(key("put all pivots back") { page.pivots.putAllAway() })),
            head("marks"), Parts.note(c, "Tap a red tip of the calipers with the pen to leave a cross to settle on."), Parts.keys(c, listOf(key("take all marks away") { page.changeMarks { emptyList() } })),
            *experiments().toTypedArray())
    }

    /** Things to try, each off until it is turned on here. */
    private fun experiments(): List<View> = listOf(head("experiments"),
        setting("read-construction", "read construction"),
        setting("show-construction", "show the lines kept"),
        Parts.keys(c, listOf(Sure(c, "take all kept lines away", "take all kept lines away") { page.removeAllKept(); changed() }))) +
        Trial.entries.map { setting(it.key, it.label) }

    private fun pen(): List<View> = listOf(
        head("colour"), Parts.note(c, "For new drawings, what you fill, and the instruments' lines."),
        Parts.keys(c, HonePage.INKS.map { (v, name) -> InkKey(c, name.lowercase(), "draw in: ${name.lowercase()}", { v ?: Ui.theme.doodleInk }, { page.settings.drawInk == v }) { page.set("draw-ink", v?.let(::hex) ?: "theme"); changed() } }),
        ColourRow(page, "another", { page.penColour(HonePage.Mode.DOODLE) }) { page.set("draw-ink", hex(it)); changed() },
        head("line"), Sample(c), setting("stroke-width", "width of the pen's line"), setting("eraser-size", "width of the eraser"),
        head("fill"), Parts.note(c, "Tap inside a shape with the pen. Outlines needn't quite meet."), setting("fill-gap", "closes gaps up to"),
        head("drawings"), setting("details-join", "details join their drawing"),
        head("the instruments"),
        setting("snapping", "settle, and turn in steps"), setting("wall-pull", "pull to leave the page's edge"), setting("flick-home", "flick to fly home"),
        head("cursor"), setting("cursor-blink", "blink"), setting("cursor-min-height", "never shorter than"))

    private fun hex(v: Int) = "#%06x".format(java.util.Locale.ROOT, v and 0xffffff)

    /** A line as the pen draws it now. */
    private inner class Sample(c: Context) : View(c), Follows {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { minimumHeight = Parts.px(c, 48f); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), minimumHeight)
        override fun onDraw(c: Canvas) {
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            p.color = page.penColour(HonePage.Mode.DOODLE); p.strokeWidth = Ui.dp(context, page.settings.strokeWidthDp)
            c.drawLine(p.strokeWidth, height / 2f, width / 2f, height / 2f, p)
        }
        override fun follow() = invalidate()
    }

    // ---------------------------------------------------------------- layers

    private fun remake() { changed(); drawer().remake() }

    private fun layers(): List<View> {
        val out = arrayListOf(head("layers"), Parts.note(c, "The first is in front. New drawings go in the lit one."))
        val ls = page.document.layers; val many = page.layerCounts()
        for (l in ls.reversed()) {
            val on = page.activeLayer == l.id
            out.add(LinearLayout(c).apply {
                addView(WordKey(c, l.name, "draw in layer: ${l.name}", { page.activeLayer == l.id }) { page.activeLayer = l.id; remake() }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(WordKey(c, if (l.visible) "shown" else "hidden", if (l.visible) "hide layer: ${l.name}" else "show layer: ${l.name}") { page.showLayer(l.id, !l.visible); remake() })
                addView(WordKey(c, if (l.locked) "locked" else "free", if (l.locked) "unlock layer: ${l.name}" else "lock layer: ${l.name}") { page.lockLayer(l.id, !l.locked); remake() })
            })
            if (on) out.add(one(l, ls, many[l.id] ?: 0))
        }
        out.add(Parts.keys(c, listOf(WordKey(c, "new layer") { page.addLayer(); remake() })))
        return out
    }

    /** What can be done with the layer drawings go in now. */
    private fun one(l: DocLayer, ls: List<DocLayer>, things: Int): View {
        val at = ls.indexOf(l)
        val keys = listOfNotNull(
            if (at < ls.lastIndex) WordKey(c, "forward", "layer forward") { page.moveLayer(l.id, 1); remake() } else null,
            if (at > 0) WordKey(c, "backward", "layer backward") { page.moveLayer(l.id, -1); remake() } else null,
            if (l.id != Layers.TEXT && at > 0) WordKey(c, "merge down", "merge into the layer behind") { page.mergeLayerDown(l.id); remake() } else null,
            if (l.id != Layers.TEXT) Sure(c, "delete", "delete layer: ${l.name}") { page.removeLayer(l.id); remake() } else null)
        return Parts.column(c, FieldRow(c, "layer's name", { page.document.layers.firstOrNull { it.id == l.id }?.name ?: "" }, { v -> if (v != l.name) { page.nameLayer(l.id, v); drawer().post { remake() } }; null }),
            Parts.note(c, if (l.id == Layers.TEXT) "Your writing is always in this one." else if (things == 1) "1 thing on it" else "$things things on it"), Parts.keys(c, keys))
            .apply { setPadding(Parts.px(c, 24f), 0, 0, Parts.px(c, 8f)) }
    }
}
