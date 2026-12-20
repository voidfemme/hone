package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Line icons drawn in code on a 24-unit grid (no image files, so they stay sharp at
 * any size and take the theme's text colour). Paths use absolute M L H V C Q Z.
 */
object Icons {

    class Icon(val paths: List<String>, val dots: List<Triple<Float, Float, Float>> = emptyList(), val rings: List<Triple<Float, Float, Float>> = emptyList())

    val all: Map<String, Icon> = mapOf(
        "prev" to Icon(listOf("M15 5 L8 12 L15 19")),
        "next" to Icon(listOf("M9 5 L16 12 L9 19")),
        "add" to Icon(listOf("M12 5 V19", "M5 12 H19")),
        // a fountain-pen nib, point down-left
        "pen" to Icon(listOf("M4 20 L6.5 12.5 L15 4 C16.5 2.5 21.5 7.5 20 9 L11.5 17.5 Z", "M4 20 L9.2 14.8", "M13 6 L18 11"), dots = listOf(Triple(10f, 14f, 1.1f))),
        // a looping swirl
        "doodle" to Icon(listOf("M3 17 C6 17 8 14 8 11 C8 8 5.5 7.5 5 9.5 C4.5 12 8 14 11 13 C14 12 14.5 8 17 7.5 C19.5 7 21 9.5 19.5 11.5")),
        "select" to Icon(listOf("M4 9 V4 H9", "M15 4 H20 V9", "M20 15 V20 H15", "M9 20 H4 V15")),
        "page" to Icon(listOf("M6 3 H14 L19 8 V21 H6 Z", "M14 3 V8 H19", "M8.5 14 C10 11.5 11 16 12.5 13.5 C14 11 15 15 16.5 13")),
        "doc" to Icon(listOf("M5 6 H19", "M5 10 H19", "M5 14 H19", "M5 18 H13")),
        // tidying: an uneven line, set straight below it
        "clean" to Icon(listOf("M4 7 C6.5 3.5 8.5 10 11.5 6.5 C14.5 3 16.5 9.5 20 6", "M12 10.5 V15", "M9.5 12.5 L12 15 L14.5 12.5", "M4 19 H20")),
        "peek" to Icon(listOf("M2 12 C5 6.5 8.5 5 12 5 C15.5 5 19 6.5 22 12 C19 17.5 15.5 19 12 19 C8.5 19 5 17.5 2 12 Z"), rings = listOf(Triple(12f, 12f, 3f))),
        "read" to Icon(listOf("M3 18 L7.5 6 L12 18", "M4.7 13.5 H10.3", "M15 9 H21", "M15 13 H21", "M15 17 H19")),
        "labels" to Icon(listOf("M3 12 V4 H11 L20 13 L13 20 Z"), dots = listOf(Triple(7.5f, 8f, 1.4f))),
        "undo" to Icon(listOf("M9 13 L4 8 L9 3", "M4 8 H14 C17.3 8 20 10.7 20 14 C20 17.3 17.3 20 14 20 H10")),
        // an I-beam with its drop: the cursor
        "caret" to Icon(listOf("M12 3 V15", "M9 3 H15", "M9 15 H15", "M12 15 L9.8 18.5 A2.6 2.6 0 1 0 14.2 18.5 Z")),
        // a magnifying glass
        "find" to Icon(listOf("M15.5 15.5 L20.5 20.5"), rings = listOf(Triple(10.5f, 10.5f, 6f))),
        // a keyboard
        "type" to Icon(listOf("M3 7 H21 V17 H3 Z", "M7.5 14 H16.5"), dots = listOf(Triple(6.5f, 10.2f, 0.9f), Triple(10f, 10.2f, 0.9f), Triple(13.5f, 10.2f, 0.9f), Triple(17f, 10.2f, 0.9f))),
        "more" to Icon(emptyList(), dots = listOf(Triple(5.5f, 12f, 1.7f), Triple(12f, 12f, 1.7f), Triple(18.5f, 12f, 1.7f))),
        "settings" to Icon(listOf("M4 7 H6.5", "M11.5 7 H20", "M4 17 H12.5", "M17.5 17 H20"), rings = listOf(Triple(9f, 7f, 2.5f), Triple(15f, 17f, 2.5f))),
        "copy" to Icon(listOf("M8 8 H19 V20 H8 Z", "M5 16 V4 H16")),
        "text" to Icon(listOf("M5 6 V4 H19 V6", "M12 4 V20", "M9 20 H15")),
        "repair" to Icon(listOf("M4 20 L13 11", "M13 11 C11.5 7.5 14 4 18 5 L15.5 7.5 L16.5 9.5 L18.5 10.5 L21 8 C22 12 18.5 14.5 15 13 Z")),
        "rebuild" to Icon(listOf("M20 12 C20 16.4 16.4 20 12 20 C8.6 20 5.8 18 4.6 15", "M4 12 C4 7.6 7.6 4 12 4 C15.4 4 18.2 6 19.4 9", "M19.5 4 V9 H14.5", "M4.5 20 V15 H9.5")),
        "unrepair" to Icon(listOf("M9 13 L4 8 L9 3", "M4 8 H14 C17.3 8 20 10.7 20 14 C20 17.3 17.3 20 14 20 H10"), dots = listOf(Triple(14f, 14f, 1.5f))),
        "markdoodle" to Icon(listOf("M3 15 C5 6 9 6 10 12 C11 18 14 18 15.5 12 C17 6 20 7 21 10", "M4 21 H20")),
        "marktext" to Icon(listOf("M4 17 L8 6 L12 17", "M5.5 13 H10.5", "M14 17 C14 12 20 12 20 17 C20 15 20 13 18 12", "M4 21 H20")),
        "delete" to Icon(listOf("M4 7 H20", "M9 7 V4 H15 V7", "M6 7 L7 20 H17 L18 7", "M10 11 V16", "M14 11 V16")),
        "done" to Icon(listOf("M5 12.5 L10 17.5 L19 6.5")),
        "close" to Icon(listOf("M6.5 6.5 L17.5 17.5", "M17.5 6.5 L6.5 17.5")),
        "back" to Icon(listOf("M15 5 L8 12 L15 19")),
        // headings and the lines under them, indented
        "outline" to Icon(listOf("M8 6 H20", "M11 11 H20", "M11 15 H20", "M8 19 H20"), dots = listOf(Triple(4.5f, 6f, 1.3f), Triple(4.5f, 19f, 1.3f))),
        // four documents in a grid
        "home" to Icon(listOf("M4 4 H10 V10 H4 Z", "M14 4 H20 V10 H14 Z", "M4 14 H10 V20 H4 Z", "M14 14 H20 V20 H14 Z")),
        "tag" to Icon(listOf("M3 12 V4 H11 L20 13 L13 20 Z"), dots = listOf(Triple(7.5f, 8f, 1.4f))),
        "export" to Icon(listOf("M12 15 V3", "M7 8 L12 3 L17 8", "M5 13 V20 H19 V13")),
        // a pin
        "pin" to Icon(listOf("M9 4 H15 L14 11 L17 14 H7 L10 11 Z", "M12 14 V21")),
        "edit" to Icon(listOf("M4 20 H8 L19 9 L15 5 L4 16 Z", "M13 7 L17 11")),
    )

    /** An icon button: a key like [Ui.button], with the icon instead of text and its name on long-press. */
    fun button(c: Context, icon: String, name: String, onClick: (TextView) -> Unit): TextView =
        IconButton(c, all.getValue(icon)).apply {
            contentDescription = name
            tooltipText = name
            setOnClickListener { Perf.input("tap", "button" to name); onClick(this) }
            tag = Ui.Role(Ui.Kind.BUTTON)
            val p = Ui.dpi(c, 9f)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(Ui.dpi(c, 44f), Ui.dpi(c, 44f)).apply { setMargins(Ui.dpi(c, 1f), Ui.dpi(c, 4f), Ui.dpi(c, 1f), Ui.dpi(c, 4f)) }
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

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val size = minOf(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom).toFloat()
            if (size <= 0) return
            val k = size / 24f
            val save = canvas.save()
            canvas.translate((width - size) / 2f, (height - size) / 2f)
            canvas.scale(k, k)
            stroke.color = currentTextColor
            stroke.strokeWidth = 1.7f
            fill.color = currentTextColor
            for (p in paths) canvas.drawPath(p, stroke)
            for ((x, y, r) in icon.rings) canvas.drawCircle(x, y, r, stroke)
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
