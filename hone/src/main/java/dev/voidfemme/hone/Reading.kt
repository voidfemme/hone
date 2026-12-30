package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.TextView
import dev.voidfemme.hone.core.KeptLine
import dev.voidfemme.hone.core.Loci
import dev.voidfemme.hone.core.Locus
import dev.voidfemme.hone.core.apparatus.Calipers
import dev.voidfemme.hone.core.apparatus.Vec2
import java.util.Locale
import kotlin.math.roundToInt

/** x, y, x, y… along it. */
internal fun Locus.xy(): FloatArray { val p = points(); return FloatArray(p.size * 2) { i -> p[i / 2].let { if (i % 2 == 0) it.x else it.y } } }

/** Where [l] (the apparatus's dp) is on the page, px, no further than the page goes. */
internal fun readBox(page: HonePage, l: Locus): RectF {
    val d = page.activity.resources.displayMetrics.density; val s = page.surface
    val p = l.points(12f, 1.0)
    val r = RectF(p.minOf { it.x } * d - s.left, p.minOf { it.y } * d - s.top, p.maxOf { it.x } * d - s.left, p.maxOf { it.y } * d - s.top)
    return RectF(r.left, r.top.coerceIn(0f, s.height.toFloat()), r.right, r.bottom.coerceIn(0f, s.height.toFloat()))
}

/** What a line of construction measures, in words. */
class Measures(private val page: HonePage) {
    private val d = page.activity.resources.displayMetrics.density
    fun length(dp: Double) = Calipers.format(dp * d, page.caliperUnit, page.mmPerPx())
    private fun number(v: Double) = String.format(Locale.ROOT, "%.1f", v).removeSuffix(".0")
    private fun slope(l: Locus.Line): String = l.slope.let { val a = number(kotlin.math.abs(it)); if (a == "0") "level" else if (a == "90") "upright" else if (it > 0) "$a° up to the right" else "$a° down to the right" }

    /** The one or two that matter most. */
    fun short(l: Locus): String = when (l) {
        is Locus.Circle -> "radius ${length(l.r.toDouble())}"
        is Locus.Line -> "${length(l.length)}, ${slope(l)}"
        is Locus.Chain -> "${length(l.length)} long"
        is Locus.Loop -> l.halves?.let { (a, b) -> "${length(2 * a)} by ${length(2 * b)}" } ?: "${length(l.length)} round"
    }

    fun all(l: Locus, others: List<Loci.Found>): List<Pair<String, String>> {
        val own = when (l) {
            is Locus.Circle -> listOf("radius" to length(l.r.toDouble()), "across" to length(2.0 * l.r), "all the way round" to length(l.length))
            is Locus.Line -> listOf("length" to length(l.length), "lies" to slope(l))
            is Locus.Chain -> listOf("length" to length(l.length), "arrows" to l.arms.size.toString(),
                if (l.closed) "closes after" to (if (l.turns == 1) "1 turn" else "${l.turns} turns") else "shown for" to "${l.turns} turns: it has not closed")
            is Locus.Loop -> listOfNotNull(l.halves?.let { "the long way across" to length(2 * it.first) }, l.halves?.let { "the short way across" to length(2 * it.second) }, "all the way round" to length(l.length), "string" to length(l.long))
        }
        val n = others.sumOf { l.meets(it.locus).size }
        return own + ("meets other construction" to if (n == 0) "nowhere" else if (n == 1) "at 1 place" else "at $n places")
    }
}

/** Under the fingers and over the ink: the kept lines, thin and dashed, and the line being read, red, with its middle and where it meets the others. */
@SuppressLint("ViewConstructor")
class ReadLayer(context: Context, private val page: HonePage, private val moved: () -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private var shown: Loci.Found? = null
    private var others: List<Loci.Found> = emptyList()
    private var marks: List<Vec2> = emptyList()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private class Dashes(val of: KeptLine, val k: Float, val xy: FloatArray)
    private val dashes = HashMap<Long, Dashes>()

    private var going = false
    /** Every frame while something is read, and only then. */
    private val frame = object : Runnable { override fun run() { going = false; if (isAttachedToWindow) { look(); if (page.readKey != null) next() } } }
    private fun next() { if (!going) { going = true; postOnAnimation(frame) } }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(frame); going = false }

    /** Something may have changed: what is read is looked at again, now and for as long as it is read. */
    fun update() { invalidate(); if (page.readKey != null || shown != null) next() }

    /** The reading goes with the part it belongs to, and is let go when that has gone. */
    private fun look() {
        if (page.readKey == null) { if (shown != null) { shown = null; others = emptyList(); invalidate() }; return }
        val all = page.construction(); val now = all.firstOrNull { it.key == page.readKey }
        if (now == null) { shown = null; page.readKey = null; invalidate(); return }
        val rest = all.filter { it.key != now.key }
        if (now == shown && rest == others) return
        shown = now; others = rest
        marks = rest.flatMap { now.locus.meets(it.locus) }
        path.rewind()
        now.locus.points(2f).forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        invalidate(); moved()
    }

    override fun onDraw(c: Canvas) {
        val kept = page.keptShown
        if (kept.isEmpty()) dashes.clear() else dashes.keys.retainAll(kept.mapTo(HashSet()) { it.id })
        line.color = Ui.theme.muted; line.strokeWidth = d
        for (k in kept) {
            val (scale, at) = page.keptPlace(k) ?: break
            val on = dashes[k.id]?.takeIf { it.of === k && it.k == scale } ?: Dashes(k, scale, k.locus.placed(Vec2.Zero, scale).dashes(5 * d, 4 * d)).also { dashes[k.id] = it }
            c.save(); c.translate(at.x, at.y); c.drawLines(on.xy, line); c.restore()
        }
        page.marks.draw(c, d)
        val s = shown ?: return
        c.save(); c.translate(-left - page.surface.left.toFloat(), -top - page.surface.top.toFloat()); c.scale(d, d)
        line.color = Ui.theme.signal; line.strokeWidth = 2f
        c.drawPath(path, line)
        (s.locus as? Locus.Circle)?.let { c.drawLine(it.c.x - 6f, it.c.y, it.c.x + 6f, it.c.y, line); c.drawLine(it.c.x, it.c.y - 6f, it.c.x, it.c.y + 6f, line) }
        for (p in marks) { c.drawLine(p.x - 5f, p.y - 5f, p.x + 5f, p.y + 5f, line); c.drawLine(p.x - 5f, p.y + 5f, p.x + 5f, p.y - 5f, line) }
        c.restore()
    }
}

/** What the blade holds for a line of construction. */
class ReadKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c = page.activity
    private val measures = Measures(page)

    /** Words that follow what they are about. */
    @SuppressLint("ViewConstructor", "AppCompatCustomView")
    private class Says(c: Context, private val what: () -> String) : TextView(c), Follows {
        init {
            typeface = Ui.sans; textSize = 15f; gravity = android.view.Gravity.CENTER_VERTICAL; minHeight = Parts.px(c, 48f)
            val p = Parts.px(c, 12f); setPadding(p, 0, p, 0); follow()
        }
        override fun follow() { setTextColor(Ui.theme.text); val t = what(); if (t.isNotEmpty() && t != text.toString()) { text = t; contentDescription = t } }
    }

    private fun key(word: String, name: String, act: () -> Unit) = BladeKey(word, view = { WordKey(c, word, name) { act(); changed() } })

    fun keys(): List<BladeKey> {
        val kept = page.readKept() != null
        val out = arrayListOf(BladeKey("", view = { Says(c) { page.read()?.let { it.name.replaceFirstChar { f -> f.uppercase() } + ": " + measures.short(it.locus) }.orEmpty() } }))
        if (!kept) out += key("keep", "keep it as a construction line") { page.keepRead() }
        out += key("ink it", "draw it in ink") { page.inkRead() }
        out += BladeKey("measures", part = ::all)
        if (kept) {
            if (page.readKept()?.locus.let { it is Locus.Circle || it is Locus.Line }) out += BladeKey("change", part = ::change)
            out += key("hide all", "hide all construction lines") { page.set("show-construction", "off"); page.readKey = null; page.host.say("Hidden. Show them again in tools, width.") }
            out += key("take away", "take this line away") { page.removeRead() }
        }
        return out
    }

    private fun all(): List<View> {
        fun now() = page.read()?.let { r -> measures.all(r.locus, page.construction().filter { it.key != r.key }) }.orEmpty()
        return now().indices.map { i -> Says(c) { now().getOrNull(i)?.let { (a, b) -> "${a.replaceFirstChar { f -> f.uppercase() }}: $b" }.orEmpty() } } +
            Parts.keys(c, dev.voidfemme.hone.core.apparatus.LengthUnit.entries.map { u -> WordKey(c, u.label, "read in ${u.label}", { page.caliperUnit == u }) { page.caliperUnit = u; changed() } })
    }

    private fun change(): List<View> {
        val round = page.readKept()?.locus is Locus.Circle; val name = if (round) "radius" else "length"
        fun now() = when (val l = page.read()?.locus) { is Locus.Circle -> measures.length(l.r.toDouble()); is Locus.Line -> measures.length(l.length); else -> "" }
        return listOf(Parts.note(c, if (round) "Its radius, such as 3 cm. The middle stays." else "Its length, such as 5 cm. The end it began at stays."),
            FieldRow(c, "its $name", ::now, { v -> if (page.resizeRead(v)) { changed(); null } else "a number, such as 5 cm".also { page.host.say("A $name is a number, with px, mm, cm or in after it.") } }))
    }
}
