package dev.voidfemme.hone

import android.content.Context
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.ControlCodec
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.DocControl
import java.io.File

/**
 * Controls placed on a screen that isn't a document (ink analysis, your letters and words).
 *
 * They float over the screen where you put them (they don't scroll with it) and set lines
 * of hone.conf, live. They're kept in files/controls/[name].txt, one a line, the same way
 * a document keeps its own. A "controls" key in the screen's bar opens the strip of pieces:
 * tap one to put it in the middle, or drag it up onto the screen. Hold a control to pick it
 * up (then drag it, stretch it by its round handle, or delete it from the strip).
 */
class ScreenControls(
    private val context: Context,
    private val name: String,
    private val prefs: Prefs,
    /** Settings to offer first when binding: the ones this screen shows. */
    private val first: List<String>,
    /** A setting changed (by a control here): the screen shows it. */
    private val changed: (key: String) -> Unit,
) {
    val layer = ControlLayer(context)
    private val strip = StripHost(context)
    private val cards = CardLayer(context)
    private val file = File(File(context.filesDir, "controls").apply { mkdirs() }, "$name.txt")
    private var list: List<DocControl> = runCatching { ControlCodec.decode(file.readText()) }.getOrDefault(emptyList())
    private val unit = Ui.dp(context, UNIT_DP)
    /** While moving or stretching: the controls as they were. */
    private var before: List<DocControl>? = null
    private var open = false

    /** [content] with the controls over it, the strip along its bottom and room for the binding sheet. */
    fun wrap(content: View): FrameLayout = FrameLayout(context).apply {
        addView(content, FrameLayout.LayoutParams(-1, -1))
        addView(layer, FrameLayout.LayoutParams(-1, -1))
        addView(strip, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        addView(cards, FrameLayout.LayoutParams(-1, -1))
        layer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> refresh() }
    }

    /** The key for the screen's bar: opens and closes the strip of pieces. */
    fun key(): View = Ui.button(context, "controls") { toggle() }.also { k ->
        k.contentDescription = "Place sliders, switches and choices that set hone.conf"
        keyView = k
    }
    private var keyView: View? = null

    init {
        layer.onSet = { s, v, done -> set(s.control, v, done) }
        layer.onPick = { s -> if (s == null) drop() else pick(s.id) }
        layer.onMove = { s, dx, dy, done -> edit(s.id, done) { it.copy(x = it.x + dx / unit, y = it.y + dy / unit) } }
        layer.onStretch = { s, dw, done -> edit(s.id, done) { it.copy(width = maxOf(Ui.dp(context, ControlLayer.minWidthDp(it.kind)) / unit.toDouble(), it.width + dw / unit)) } }
        layer.onUnbound = { s -> askBind(s.id) }
        refresh()
    }

    fun toggle() {
        open = !open
        strip.put(StripHost.Slot.KEY, if (open) piecesStrip() else null)
        (keyView as? android.widget.TextView)?.let { Ui.setActive(it, open) }
    }

    /** The values may have changed elsewhere (a tap on the screen itself): the controls follow. */
    fun refresh() {
        layer.controls = list.map { c ->
            val key = (c.bind as? Binding.ConfLine)?.key
            val spec = key?.let { ControlKit.confSpec(it) } ?: dev.voidfemme.hone.core.ValueSpec.Text
            val w = maxOf(c.width.toFloat() * unit, Ui.dp(context, ControlLayer.minWidthDp(c.kind)))
            val r = RectF(c.x.toFloat() * unit, c.y.toFloat() * unit, c.x.toFloat() * unit + w, c.y.toFloat() * unit + Ui.dp(context, ControlLayer.HEIGHT_DP))
            ControlLayer.Shown(c, r, spec, key?.let { HoneConf.value(prefs, it) }, c.title())
        }
    }

    private fun save() {
        runCatching { if (list.isEmpty()) file.delete() else file.writeText(ControlCodec.encode(list) + "\n") }
        refresh()
    }

    private fun set(c: DocControl, v: String, done: Boolean) {
        val key = (c.bind as? Binding.ConfLine)?.key ?: return
        val r = HoneConf.setLive(context.filesDir, prefs, key, v, write = done)
        if (r.problems.isNotEmpty()) strip.status(r.problems.joinToString("; "))
        else if (done) strip.status("$key = ${HoneConf.value(prefs, key)}   (hone.conf)", 2500)
        changed(key)
        refresh()
    }

    private fun edit(id: Long, done: Boolean, change: (DocControl) -> DocControl) {
        val base = before ?: list.also { before = it }
        list = base.map { if (it.id == id) change(it) else it }
        if (done) { before = null; save() } else refresh()
    }

    private fun piecesStrip(): View = StripHost.lines(context, "controls",
        ControlKit.pieces(context, { kind -> place(kind, null, null) }, { kind, x, y, done, cancelled -> carry(kind, x, y, done, cancelled) }) +
            listOf(Ui.muted(context, "they set lines of hone.conf", 13f).apply { setPadding(Ui.dpi(context, 10f), 0, 0, 0) }))

    private fun place(kind: ControlKind, x: Float?, y: Float?) {
        val w = maxOf(DocControl.defaultWidth(kind).toFloat() * Ui.dp(context, 14f), Ui.dp(context, ControlLayer.minWidthDp(kind)))
        val px = (x ?: (layer.width - w) / 2f).coerceIn(0f, maxOf(0f, layer.width - w))
        val py = (y ?: layer.height / 3f).coerceIn(0f, maxOf(0f, layer.height - Ui.dp(context, ControlLayer.HEIGHT_DP)))
        val c = DocControl(System.nanoTime(), kind, Binding.None, (px / unit).toDouble(), (py / unit).toDouble(), (w / unit).toDouble())
        list = list + c
        save()
        layer.selected = c.id
        pick(c.id)
        askBind(c.id)
    }

    private fun carry(kind: ControlKind, rawX: Float, rawY: Float, done: Boolean, cancelled: Boolean) {
        val loc = IntArray(2); layer.getLocationOnScreen(loc)
        val x = rawX - loc[0]; val y = rawY - loc[1]
        val w = maxOf(DocControl.defaultWidth(kind).toFloat() * Ui.dp(context, 14f), Ui.dp(context, ControlLayer.minWidthDp(kind)))
        val h = Ui.dp(context, ControlLayer.HEIGHT_DP)
        val r = RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        if (!done) { layer.ghost = kind to r; return }
        layer.ghost = null
        if (!cancelled && y >= 0 && y <= layer.height) place(kind, r.left, r.top)
    }

    private fun pick(id: Long) {
        val c = list.firstOrNull { it.id == id } ?: return
        val spec = (c.bind as? Binding.ConfLine)?.key?.let { ControlKit.confSpec(it) }
        strip.put(StripHost.Slot.TASK, StripHost.lines(context, c.kind.word, listOf(
            Ui.button(context, "sets…") { askBind(id) },
            Ui.button(context, "delete") { list = list.filter { it.id != id }; layer.selected = null; drop(); save() },
            Ui.button(context, "done") { layer.selected = null; drop() },
        ), ControlKit.kinds.filter { spec == null || spec.fits(it) }.map { k ->
            Ui.button(context, k.word) { list = list.map { if (it.id == id) it.copy(kind = k) else it }; save(); pick(id) }.also { if (k == c.kind) Ui.setActive(it, true) }
        }))
    }

    private fun drop() { strip.put(StripHost.Slot.TASK, null) }

    private fun askBind(id: Long) {
        val c = list.firstOrNull { it.id == id } ?: return
        var close: (() -> Unit)? = null
        val body = ControlKit.bindList(context, c.kind, null, null, c.bind, first) { b ->
            close?.invoke()
            val spec = (b as? Binding.ConfLine)?.key?.let { ControlKit.confSpec(it) }
            list = list.map { if (it.id == id) it.copy(bind = b, kind = if (spec == null || spec.fits(it.kind)) it.kind else spec.bestKind()) else it }
            save()
            pick(id)
        }
        close = cards.sheet("what this ${c.kind.word} sets", body, listOf(CardLayer.Action("cancel")))
    }

    /** Back: closes what's open here first. True if it did. */
    fun back(): Boolean = when {
        cards.isOpen -> { cards.closeTop(); true }
        layer.selected != null -> { layer.selected = null; drop(); true }
        open -> { toggle(); true }
        else -> false
    }

    companion object {
        /** Where a control sits and how wide, in steps of this many dp. */
        const val UNIT_DP = 8f
    }
}
