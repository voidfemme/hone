package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Icons constructed from the emblem's forms on a 24-unit grid: squares, circles,
 * triangles and bars, a 2-unit stroke with square ends. They are built, not drawn
 * from objects (no pens, keyboards or trash cans), and each form keeps its job:
 * a filled triangle points, a filled circle is a handle, a filled square is "here".
 * No image files, so they stay sharp at any size and take the key's text colour.
 * Paths use absolute M L H V C Q Z; [Icon.fills] are filled, [Icon.arcs] are
 * (cx, cy, r, start°, sweep°) with 0° at three o'clock, clockwise.
 */
object Icons {

    class Icon(
        val paths: List<String>,
        val dots: List<Triple<Float, Float, Float>> = emptyList(),
        val rings: List<Triple<Float, Float, Float>> = emptyList(),
        val fills: List<String> = emptyList(),
        val arcs: List<FloatArray> = emptyList(),
    )

    private fun sq(x: Float, y: Float, w: Float, h: Float = w) = "M$x $y H${x + w} V${y + h} H$x Z"

    val all: Map<String, Icon> = mapOf(
        // direction: solid triangles
        "prev" to Icon(emptyList(), fills = listOf("M15.5 5 L7.5 12 L15.5 19 Z")),
        "next" to Icon(emptyList(), fills = listOf("M8.5 5 L16.5 12 L8.5 19 Z")),
        "back" to Icon(emptyList(), fills = listOf("M15.5 5 L7.5 12 L15.5 19 Z")),
        "add" to Icon(listOf("M12 4 V20", "M4 12 H20")),
        // write: the emblem's nib, with its slit and breather hole
        "pen" to Icon(listOf("M5.5 3.5 H18.5 L12 21 Z", "M12 13.5 V21"), dots = listOf(Triple(12f, 10.5f, 2f))),
        // draw: a free line, two half circles
        "doodle" to Icon(emptyList(), arcs = listOf(floatArrayOf(7.5f, 13f, 4.5f, 180f, 180f), floatArrayOf(16.5f, 13f, 4.5f, 180f, -180f))),
        // snapping: two lines and the point where they cross
        "snap" to Icon(listOf("M4 4 L20 20", "M20 4 L4 20"), dots = listOf(Triple(12f, 12f, 4.5f))),
        "select" to Icon(listOf("M4 9 V4 H9", "M15 4 H20 V9", "M20 15 V20 H15", "M9 20 H4 V15")),
        "page" to Icon(listOf("M6 3 H14 L19 8 V21 H6 Z", "M14 3 V8 H19")),
        "doc" to Icon(listOf("M5 6 H19", "M5 10 H19", "M5 14 H19", "M5 18 H13")),
        // cleanup: an uneven line, set straight as a bar below it
        "clean" to Icon(listOf("M3 8 L6.5 4.5 L10 8 L13.5 4.5 L17 8 L20.5 4.5"), fills = listOf("M9 11 H15 L12 14 Z", sq(3f, 16.5f, 18f, 3.5f))),
        // peek: an open eye, a ring with its point
        "peek" to Icon(emptyList(), dots = listOf(Triple(12f, 12f, 2.8f)), rings = listOf(Triple(12f, 12f, 8.5f))),
        // what words say: a small a over a line of ink
        "labels" to Icon(listOf("M11 4 V10.4", "M3 19.5 L6 16 L9 19.5 L12 16 L15 19.5 L18 16 L21 19.5"), rings = listOf(Triple(7.8f, 7.2f, 3.2f))),
        // read now: the eye over lines of writing
        "read" to Icon(listOf("M3 14 H21", "M3 20 H15"), dots = listOf(Triple(12f, 6f, 3.4f))),
        "undo" to Icon(listOf("M8.5 9 H15", "M15 21 H8"), fills = listOf("M3 9 L9 4 V14 Z"), arcs = listOf(floatArrayOf(15f, 15f, 6f, -90f, 180f))),
        // the cursor: a bar on its nib
        "caret" to Icon(listOf("M12 3 V14"), fills = listOf("M8.5 14 H15.5 L12 20.5 Z")),
        // search the documents: a lens and its handle
        "search" to Icon(listOf("M14.5 14.5 L21 21"), rings = listOf(Triple(9.5f, 9.5f, 6.2f))),
        // find in this document: the lens inside the page's square
        "find" to Icon(listOf("M3 3 H21 V21 H3 Z", "M13.8 13.8 L17.5 17.5"), rings = listOf(Triple(10.5f, 10.5f, 4.2f))),
        // type: Bayer's universal a, a circle and its stem
        "type" to Icon(listOf("M16.5 6.5 V17.5"), rings = listOf(Triple(10.8f, 12f, 5.5f))),
        "more" to Icon(emptyList(), fills = listOf(sq(3f, 10f, 4f), sq(10f, 10f, 4f), sq(17f, 10f, 4f))),
        // settings: two tracks with their handles
        "settings" to Icon(listOf("M3 7 H21", "M3 17 H21"), dots = listOf(Triple(9f, 7f, 3.2f), Triple(15f, 17f, 3.2f))),
        "copy" to Icon(listOf("M8 8 H20 V20 H8 Z", "M4 16 V4 H16")),
        "text" to Icon(listOf("M5 6 V4 H19 V6", "M12 4 V20", "M9 20 H15")),
        "repair" to Icon(listOf("M4 20 L13 11", "M13 11 C11.5 7.5 14 4 18 5 L15.5 7.5 L16.5 9.5 L18.5 10.5 L21 8 C22 12 18.5 14.5 15 13 Z")),
        "rebuild" to Icon(listOf("M19.5 4 V9 H14.5", "M4.5 20 V15 H9.5"), arcs = listOf(floatArrayOf(12f, 12f, 8f, 160f, 175f), floatArrayOf(12f, 12f, 8f, -20f, 175f))),
        "unrepair" to Icon(listOf("M8.5 9 H15", "M15 21 H8"), dots = listOf(Triple(15f, 15f, 1.6f)), fills = listOf("M3 9 L9 4 V14 Z"), arcs = listOf(floatArrayOf(15f, 15f, 6f, -90f, 180f))),
        "markdoodle" to Icon(listOf("M3 15 C5 6 9 6 10 12 C11 18 14 18 15.5 12 C17 6 20 7 21 10", "M4 21 H20")),
        "marktext" to Icon(listOf("M4 17 L8 6 L12 17", "M5.5 13 H10.5", "M17.5 11 V17", "M4 21 H20"), rings = listOf(Triple(15.5f, 14.5f, 2.5f))),
        "delete" to Icon(listOf("M4 4 H20 V20 H4 Z", "M8.5 8.5 L15.5 15.5", "M15.5 8.5 L8.5 15.5")),
        "done" to Icon(listOf("M4 12.5 L9.5 18 L20 6")),
        "close" to Icon(listOf("M5.5 5.5 L18.5 18.5", "M18.5 5.5 L5.5 18.5")),
        // headings and the lines under them, each marked by a square
        "outline" to Icon(listOf("M10 6 H21", "M13 12 H21", "M10 18 H21"), fills = listOf(sq(3f, 4f, 4f), sq(7f, 10.5f, 3f), sq(3f, 16f, 4f))),
        // the index: the collection, with the one you start from filled
        "home" to Icon(listOf(sq(13.5f, 4f, 6.5f), sq(4f, 13.5f, 6.5f), sq(13.5f, 13.5f, 6.5f)), fills = listOf(sq(4f, 4f, 6.5f))),
        "tag" to Icon(listOf("M3 12 V4 H11 L20 13 L13 20 Z"), dots = listOf(Triple(7.5f, 8f, 1.6f))),
        "export" to Icon(listOf("M12 9 V16", "M4 20.5 H20"), fills = listOf("M12 3 L18 9.5 H6 Z")),
        // a pin: a handle on its shaft
        "pin" to Icon(listOf("M12 12 V21"), dots = listOf(Triple(12f, 7.5f, 4.5f))),
        "edit" to Icon(listOf("M19.5 4.5 L9 15"), fills = listOf("M5 19 L6.8 13.2 L10.8 17.2 Z")),
        // the bottom bar's keys
        "tabout" to Icon(listOf("M4 5 V19", "M11 12 H21"), fills = listOf("M12.5 6.5 L6.5 12 L12.5 17.5 Z")),
        "tabin" to Icon(listOf("M20 5 V19", "M3 12 H13"), fills = listOf("M11.5 6.5 L17.5 12 L11.5 17.5 Z")),
        "delback" to Icon(listOf("M8.5 5 H21 V19 H8.5 L2.5 12 Z", "M11.5 9 L17.5 15", "M17.5 9 L11.5 15")),
        "delfwd" to Icon(listOf("M15.5 5 H3 V19 H15.5 L21.5 12 Z", "M6.5 9 L12.5 15", "M12.5 9 L6.5 15")),
        "return" to Icon(listOf("M19.5 4 V14 H9"), fills = listOf("M10 8.5 L3.5 14 L10 19.5 Z")),
        // the tray's keys: a heading is the emblem's H; a list, bullets as squares; a table, a ruled grid; a link, two rings joined
        "head" to Icon(listOf("M6 4 V20", "M18 4 V20", "M6 12 H18")),
        "list" to Icon(listOf("M10 6 H21", "M10 12 H21", "M10 18 H21"), fills = listOf(sq(3f, 4.5f, 3f), sq(3f, 10.5f, 3f), sq(3f, 16.5f, 3f))),
        "table" to Icon(listOf("M3 4 H21 V20 H3 Z", "M3 10 H21", "M3 15 H21", "M10 4 V20")),
        "link" to Icon(listOf("M9.5 12 H14.5"), rings = listOf(Triple(6f, 12f, 3.5f), Triple(18f, 12f, 3.5f))),
    )

    /** An icon button: a key like [Ui.button], with the icon instead of text and its name on long-press. */
    fun button(c: Context, icon: String, name: String, onClick: (TextView) -> Unit): TextView =
        IconButton(c, all.getValue(icon)).apply {
            contentDescription = name
            tooltipText = name
            setOnClickListener { Perf.input("tap", "button" to name); onClick(this) }
            tag = Ui.Role(Ui.Kind.BUTTON)
            val p = Ui.dpi(c, 11f)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(Ui.dpi(c, 48f), Ui.dpi(c, 48f)).apply { setMargins(0, Ui.dpi(c, 4f), 0, Ui.dpi(c, 4f)) }
            gravity = Gravity.CENTER
            Ui.style(this)
        }

    /** A TextView so the theme styles it like any button; it draws its icon in the text colour. */
    class IconButton(context: Context, private val icon: Icon) : TextView(context) {
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE; strokeJoin = Paint.Join.MITER
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val paths = icon.paths.map { parse(it) }
        private val fills = icon.fills.map { parse(it) }
        private val arc = android.graphics.RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val size = minOf(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom).toFloat()
            if (size <= 0) return
            val k = size / 24f
            val save = canvas.save()
            canvas.translate((width - size) / 2f, (height - size) / 2f)
            canvas.scale(k, k)
            stroke.color = currentTextColor
            stroke.strokeWidth = 2f
            fill.color = currentTextColor
            for (p in paths) canvas.drawPath(p, stroke)
            for ((x, y, r) in icon.rings) canvas.drawCircle(x, y, r, stroke)
            for (a in icon.arcs) { arc.set(a[0] - a[2], a[1] - a[2], a[0] + a[2], a[1] + a[2]); canvas.drawArc(arc, a[3], a[4], false, stroke) }
            for (p in fills) canvas.drawPath(p, fill)
            for ((x, y, r) in icon.dots) canvas.drawCircle(x, y, r, fill)
            canvas.restoreToCount(save)
        }
    }

    /** Absolute-only SVG path data: M, L, H, V, C, Q, Z (A is skipped). */
    fun parse(d: String): Path {
        val p = Path()
        val tokens = Regex("[MLHVCQZA]|-?\\d*\\.?\\d+").findAll(d).map { it.value }.toList()
        var i = 0
        var cx = 0f; var cy = 0f
        var cmd = 'M'
        fun num() = tokens[i++].toFloat()
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.length == 1 && t[0].isLetter()) { cmd = t[0]; i++; if (cmd == 'Z') { p.close(); continue } }
            when (cmd) {
                'M' -> { cx = num(); cy = num(); p.moveTo(cx, cy); cmd = 'L' }
                'L' -> { cx = num(); cy = num(); p.lineTo(cx, cy) }
                'H' -> { cx = num(); p.lineTo(cx, cy) }
                'V' -> { cy = num(); p.lineTo(cx, cy) }
                'C' -> { val a = num(); val b = num(); val c = num(); val e = num(); cx = num(); cy = num(); p.cubicTo(a, b, c, e, cx, cy) }
                'Q' -> { val a = num(); val b = num(); cx = num(); cy = num(); p.quadTo(a, b, cx, cy) }
                'A' -> { repeat(5) { num() }; cx = num(); cy = num() }
                else -> i++
            }
        }
        return p
    }
}
