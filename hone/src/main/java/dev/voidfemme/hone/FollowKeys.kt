package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.Follow
import dev.voidfemme.hone.core.GatherList
import dev.voidfemme.hone.core.JoinDrawings
import dev.voidfemme.hone.core.Vec
import kotlin.math.hypot

/** What the ticks of a gathered list are called: by their number too, when there are several. */
private fun ticksOf(lists: List<GatherList>) = lists.mapIndexed { i, l -> Triple(Binding.Count(l.id), if (lists.size == 1) "ticked boxes" else "ticked boxes, list ${i + 1}", l.spec.sentence()) }
private const val ALL_BOXES = "It counts every box on the pages that list gathers from, ticked and not, also those the list leaves out."

/** **follow**: what the selected drawing goes by (the time, a value on the page, a list's ticks), and what that does to it. */
@SuppressLint("ViewConstructor")
class FollowPart(private val page: HonePage, private val figures: () -> List<DocFigure>, private val changed: () -> Unit) : LinearLayout(page.activity), Follows {
    private var made: Any? = null
    init { orientation = VERTICAL; follow() }

    private val fig get() = figures().singleOrNull()
    private val now get() = fig?.let { page.followOf(it) }
    private fun set(f: DocFigure, to: Follow?) { page.setFollow(f, to); changed() }

    /** Another choice may mean other keys: they are made again only then, and never under a field that is being typed in. */
    override fun follow() {
        val f = fig; val n = now
        val shape = listOf(f?.id, f?.strokes?.size, f?.live?.firstOrNull { it.part == null }?.frames?.size, n?.how, n?.bind, page.setNames(), page.gatherLists().map { it.id to it.spec })
        if (shape == made) return
        made = shape
        removeAllViews(); for (v in views()) addView(v, LayoutParams(-1, -2))
    }

    private fun key(word: String, name: String, lit: () -> Boolean, act: () -> Unit) = WordKey(context, word, name, lit) { act() }
    private fun by(word: String, name: String, b: Binding) = key(word, name, { now?.bind == b }) { fig?.let { f -> bind(f, b) } }

    /** It follows [b] from now on. What that does to it stays, or is what is most likely meant: a list's ticks fill, anything else turns. */
    private fun bind(f: DocFigure, b: Binding) {
        val was = page.followOf(f)
        val how = was?.how ?: if (b is Binding.Count) Follow.How.FILL else Follow.How.TURN
        set(f, (was ?: Follow(b, how)).copy(bind = b, about = was?.about ?: page.turnsAbout(f)))
    }

    private fun views(): List<View> {
        val c = context
        fun note(t: String) = Parts.note(c, t).apply { setPadding(0, Parts.px(c, 8f), 0, 0) }
        val f = fig ?: return listOf(note("Select one drawing. What it follows is said for each by itself."))
        if (!page.canFollow(f)) return listOf(note("A picture can't follow anything. A drawing by hand can."))
        val out = ArrayList<View>()
        val several = JoinDrawings.canSplit(f)
        if (several) {
            out.add(note("This is several drawings in one, and they go together. Split it for one of them to go by itself."))
            out.add(Parts.keys(c, listOf(key("split", "split it into its drawings", { false }) { page.splitDrawing(f); changed() })))
        }
        val names = page.setNames(); val lists = ticksOf(page.gatherLists())
        out.add(note("Let it follow the time"))
        out.add(Parts.keys(c, listOf(Binding.Time.Of.HOUR, Binding.Time.Of.MINUTE, Binding.Time.Of.SECOND).map { by(it.word, "follows the ${it.word}", Binding.Time(it)) }))
        if (names.isNotEmpty()) {
            out.add(note("or a value that a control on this page sets"))
            out.add(Parts.keys(c, names.map { by(it, "follows the value: $it", Binding.PageValue(it)).exactly() }))
        }
        if (lists.isNotEmpty()) {
            out.add(note("or how many boxes are ticked"))
            out.add(Parts.keys(c, lists.map { (b, word, says) -> by(word, "follows $word: $says", b) }))
        }
        if (names.isEmpty() && lists.isEmpty()) out.add(note("With a slider or a switch on the page, or a list that gathers boxes, it can follow that too."))
        val n = now ?: return out
        if (n.bind is Binding.Count) out.add(Parts.note(c, ALL_BOXES))
        out.add(note("and it"))
        val frames = f.live.firstOrNull { it.part == null }?.frames.orEmpty().isNotEmpty()
        fun does(word: String, h: Follow.How) = key(word, "it $word", { now?.how == h }) { fig?.let { g -> page.followOf(g)?.let { set(g, it.copy(how = h, about = it.about ?: page.turnsAbout(g))) } } }
        out.add(Parts.keys(c, listOfNotNull(does("turns", Follow.How.TURN), does("stretches", Follow.How.STRETCH), does("fills", Follow.How.FILL), if (frames || n.how == Follow.How.FRAME) does("changes frame", Follow.How.FRAME) else null)))
        when (n.how) {
            Follow.How.TURN -> {
                out.add(Parts.note(c, "Drag the red dot to the point it turns about." + if (n.bind is Binding.Time) " Its far end points at the time, whichever way you drew it." else ""))
                if (n.bind !is Binding.Time) out.add(LinearLayout(c).apply {
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    fun degrees(word: String, name: String, get: (Follow) -> Double, put: (Follow, Double) -> Follow) {
                        addView(Parts.words(c, word), LayoutParams(-2, -2).apply { marginEnd = Parts.px(c, 8f) })
                        addView(FieldRow(c, name, { now?.let(get)?.let { d -> if (d % 1.0 == 0.0) d.toLong().toString() else d.toString() }.orEmpty() }, { v ->
                            val d = v.trimEnd('°', ' ').replace(',', '.').toDoubleOrNull()?.takeIf { it in -3600.0..3600.0 }
                            if (d == null) "That wants a number of degrees.".also(page.host::say) else { fig?.let { g -> page.followOf(g)?.let { set(g, put(it, d)) } }; null }
                        }, numbers = true), LayoutParams(Parts.px(c, 72f), -2).apply { marginEnd = Parts.px(c, 16f) })
                    }
                    degrees("from".shown(), "turned from, degrees", { it.from }) { x, d -> x.copy(from = d) }
                    degrees("to".shown(), "turned to, degrees", { it.to }) { x, d -> x.copy(to = d) }
                    addView(Parts.words(c, "degrees from how you drew it", 13f, quiet = true), LayoutParams(0, -2, 1f))
                })
            }
            Follow.How.STRETCH -> out.add(Parts.note(c, "It stands on its foot and grows to the height you drew."))
            Follow.How.FILL -> out.add(Parts.note(c, "It shows from its foot up."))
            Follow.How.FRAME -> out.add(Parts.note(c, "Its frames are spread evenly over what it follows."))
        }
        out.add(Parts.keys(c, listOf(key("stop following", "stop following", { false }) { fig?.let { set(it, null) } })))
        out.add(Parts.note(c, "While it is selected it lies as you drew it."))
        return out
    }
}

/** For a readout: the time, the date or a list's ticks, instead of a value. */
class ReadoutKeys(private val page: HonePage, private val id: () -> Long?, private val changed: () -> Unit) {
    fun views(): List<View> {
        val c: Context = page.activity
        fun control() = id()?.let { page.control(it) }
        if (control()?.kind != ControlKind.READOUT) return emptyList()
        fun key(word: String, name: String, b: Binding) = WordKey(c, word, name, { control()?.bind == b }) { id()?.let { page.bindControl(it, b) }; changed() }
        val lists = ticksOf(page.gatherLists())
        return listOfNotNull(Parts.note(c, "It shows").apply { setPadding(0, Parts.px(c, 8f), 0, 0) },
            Parts.keys(c, listOf(key("the time", "shows the time", Binding.Time(Binding.Time.Of.NOW)), key("the date", "shows the date", Binding.Time(Binding.Time.Of.DATE))) +
                lists.map { (b, word, says) -> key(word, "shows $word: $says", b) }),
            if (lists.isEmpty()) null else Parts.note(c, ALL_BOXES))
    }
}

/** The red dot: the point the selected drawing turns about, dragged with a finger or the pen. Near the middle of a dial it goes there. */
@SuppressLint("ViewConstructor")
class TurnDot(context: Context, private val page: HonePage, private val said: (String) -> Unit) : View(context) {
    private var figure: DocFigure? = null
    /** Where it is, this view's px. */
    var at: Pair<Float, Float>? = null
        private set
    private var held = false
    private var dx = 0f; private var dy = 0f
    private var onDial = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Ui.dp(context, 10f); private val reach = Ui.dp(context, 28f)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; visibility = GONE }

    /** There for [f] when it turns about a point. Whether it is. */
    fun put(f: DocFigure?): Boolean {
        if (held && f?.id == figure?.id && f != null) { figure = f; return true }
        held = false
        figure = f
        val about = f?.let { page.followOf(it) }?.takeIf { it.how == Follow.How.TURN }?.about
        val to = if (f == null || about == null) null else page.placeOf(f)?.of(about)?.let { it.x.toFloat() to it.y.toFloat() }
        if (to != at) { at = to; invalidate() }
        visibility = if (to == null) GONE else VISIBLE
        return to != null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val f = figure ?: return false; val now = at ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (hypot(e.x - now.first, e.y - now.second) > reach) return false
                held = true; dx = now.first - e.x; dy = now.second - e.y
            }
            MotionEvent.ACTION_MOVE -> if (held) {
                val x = e.x + dx; val y = e.y + dy
                val dial = page.dialAt(f, x, y, Ui.dp(context, 14f))
                if ((dial != null) != onDial) { onDial = dial != null; said(if (onDial) "The middle of the drawing under it." else "") }
                at = dial?.let { it.x.toFloat() to it.y.toFloat() } ?: (x to y)
            }
            MotionEvent.ACTION_UP -> if (held) {
                held = false; onDial = false
                val was = page.followOf(f); val to = page.placeOf(f)?.back(Vec(now.first.toDouble(), now.second.toDouble()))
                if (was != null && to != null) page.setFollow(f, was.copy(about = to))
            }
            MotionEvent.ACTION_CANCEL -> { held = false; onDial = false; put(f) }
        }
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val (x, y) = at ?: return
        p.style = Paint.Style.FILL; p.color = Ui.theme.signal; c.drawCircle(x, y, knob, p)
        // a ring round it, so it isn't taken for a handle
        p.style = Paint.Style.STROKE; p.strokeWidth = Ui.rule(context).toFloat(); p.color = Ui.theme.text; c.drawCircle(x, y, knob * 1.6f, p)
    }
}
