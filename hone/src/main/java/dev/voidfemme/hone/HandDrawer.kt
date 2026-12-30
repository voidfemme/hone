package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.voidfemme.hone.core.Examples
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Influence
import dev.voidfemme.hone.core.LetterSample
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.WordSample
import kotlin.math.abs
import kotlin.math.hypot

/** What **hand** pulls out: how your handwriting is read and tidied, and the letters and words Hone has learned from it. */
class HandDrawer(private val page: HonePage, private val drawer: () -> Drawer, private val practice: (Practice.Kind?) -> Unit, private val analyse: () -> Unit, private val changed: () -> Unit) {
    private val c: Context = page.activity
    private fun key(word: String, name: String = word, act: () -> Unit) = WordKey(c, word, name) { act() }
    private fun shut() { drawer().close(); changed() }
    private fun setting(key: String, name: String) = Parts.setting(page, key, name, changed)
    private val letters = LetterBrowser(page, ::aboutLetters) { shut() }
    private val words = WordBrowser(page, ::aboutWords) { look(true, it) }

    val pulls = Pulls("hand", listOf(
        Quick("read now", act = { page.requestRead(manual = true) }),
        Quick("readings", Halves.onOff { page.showText }) { page.showText = !page.showText; changed() },
        Quick("letter edges", Halves.onOff { page.showLetters }) { page.toggleLetters(); changed() },
        Quick("tidying", section = ::tidying),
        Quick("letters", section = ::letters, wide = true),
        Quick("words", section = ::words, wide = true),
        Quick("practice", section = ::practice),
    ), first = 3)

    private fun tidying(): List<View> = listOf(Parts.heading(c, "tidying"), setting("clean-after-pause", "tidy after a pause"),
        setting("cleanup.baseline", "baseline"), setting("cleanup.slant", "slant"), setting("cleanup.size", "size"), setting("cleanup.smoothing", "smoothness"),
        setting("cleanup.spacing", "spacing"), setting("cleanup.pressure", "pressure"), setting("cleanup.even-cells", "even cells"), setting("cleanup.cell-width", "cell width"),
        Parts.heading(c, "what it tidies toward"), setting("pull-toward", "toward"), setting("history-share", "share of your history"), setting("history-half-life", "how fast old writing fades"),
        setting("slant-by-hand", "a slant you choose"), setting("cleanup.slant-offset", "slant added"), setting("word-gap-by-hand", "a word gap you choose"),
        Parts.heading(c, "reading"), setting("read-after-pause", "read after a pause"), setting("spell-guess", "spelling helps guess"), setting("ml-kit", "google's reader"), setting("word-recognizer", "how words are matched"),
        Parts.keys(c, listOf(key("update the models", "update the recognition models") { page.downloadModels() })),
        Parts.heading(c, "late dots and crosses"), setting("hold-words", "words held back"), setting("hold-pause-ms", "held for"), setting("dot-wait-ms", "wait for dots and crosses"))

    /** Out, with the examples of one letter or one word. */
    fun look(letter: Boolean, name: String) {
        val to = if (letter) letters else words; to.pick(name)
        drawer().show(pulls, pulls.quick.indexOfFirst { it?.name?.invoke() == if (letter) "letters" else "words" })
    }

    private fun letters(): List<View> { letters.load(); return listOf(Parts.heading(c, "letters"), letters.detached()) }
    private fun aboutLetters(): List<View> = listOf(
        Parts.heading(c, "how they are shown"), setting("letters-size", "size of the shapes"), SwitchRow(c, "where they disagree", "redder and heavier where your samples differ most", { page.get("letters-heat-map") == "on" }) { page.set("letters-heat-map", if (it) "on" else "off"); letters.load(); words.load() },
        Parts.heading(c, "written alike"), Parts.note(c, "Letters you write the same way teach each other."), Alike(page),
        Parts.heading(c, "learning"), setting("learn-letters", "learn as you write"),
        Parts.keys(c, listOf(key("work out the averages again") { page.library.run({ page.library.rebuildLibrary() }) { r -> page.host.say("${r.getOrDefault(0)} forms, worked out again."); letters.load() } },
            key("export your letters") { page.exportGlyphs() },
            Sure(c, "forget all letters", "forget all letters and words") { page.clearLibrary(); page.library.run({}) { letters.load() } },
            Sure(c, "forget style history", "forget the style history") { page.clearHistory(); page.host.say("The style history is forgotten.") })))

    private fun words(): List<View> { words.load(); return listOf(Parts.heading(c, "words"), words.detached()) }
    private fun aboutWords(): List<View> = listOf(Parts.heading(c, "the word list"), setting("word-list-only", "only words in the list"), Listed(page))

    private fun practice(): List<View> = listOf(Parts.heading(c, "practice"), Parts.note(c, "Copy a line in your own hand, and Hone learns how you write each letter. You check where each one begins before it is kept."),
        Parts.keys(c, listOf("words" to Practice.Kind.WORDS, "sentences" to Practice.Kind.SENTENCES, "numbers" to Practice.Kind.NUMBERS, "punctuation" to Practice.Kind.PUNCTUATION).map { (w, k) -> key(w, "practice $w") { shut(); practice(k) } } + key("return mark", "practice your return mark") { shut(); practice(null) }),
        Parts.heading(c, "analysis"), Parts.note(c, "The rhythm, speed and shape of your writing, as you write."), Parts.keys(c, listOf(key("open the graphs") { shut(); analyse() })))
}

/** Takes itself out of where it was, to be shown again. */
private fun <V : View> V.detached(): V = apply { (parent as? android.view.ViewGroup)?.removeView(this) }

/** One shape of handwriting: a letter or a word, on its line. Where [heat] is high it is redder and heavier. */
@SuppressLint("ViewConstructor")
class ShapeCard(context: Context, name: String, private val paths: List<List<Vec>>, private val heat: List<DoubleArray>?, private val high: Float, private val picked: () -> Boolean, private val act: (() -> Unit)?,
                /** Said under it, quietly: where it was written. */
                private val under: String = "") : View(context), Follows {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val l = paths.minOfOrNull { q -> q.minOfOrNull { it.x } ?: 0.0 } ?: 0.0
    private val r = paths.maxOfOrNull { q -> q.maxOfOrNull { it.x } ?: 1.0 } ?: 1.0
    private val pad = Ui.dp(context, 8f)
    init { contentDescription = name; isFocusable = act != null; if (act != null) { isClickable = true; setOnClickListener { act.invoke(); follow() } } }

    override fun follow() { isSelected = picked(); invalidate() }
    private val said = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = Ui.sp(context, 13f); typeface = Ui.sans }
    private val line = if (under.isEmpty()) 0f else said.descent() - said.ascent() + Ui.dp(context, 4f)
    /** Four letter heights stand in its height, so tall and hanging letters both fit. */
    private val unit get() = (high - 2 * pad) / 3.4f
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(minOf(maxOf(Parts.px(context, 48f), ((r - l) * unit + 2 * pad).toInt(), if (under.isEmpty()) 0 else (minOf(said.measureText(under), Ui.dp(context, 112f)) + 2 * pad).toInt() + 1), MeasureSpec.getSize(w).let { if (it == 0) Int.MAX_VALUE else it }), (high + line).toInt())
    override fun onDraw(c: Canvas) {
        val t = Ui.theme; val rule = Ui.rule(context).toFloat()
        if (isPressed) c.drawColor(HexColor.withAlpha(t.text, 0x30))
        if (isSelected) { p.style = Paint.Style.FILL; p.color = t.selection; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p); p.style = Paint.Style.STROKE; p.strokeWidth = 2 * Ui.heavy(context).toFloat(); p.color = t.text; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p) }
        val base = pad + 2.1f * unit
        p.style = Paint.Style.FILL; p.color = HexColor.withAlpha(t.text, 0x40); c.drawRect(0f, base, width.toFloat(), base + rule, p)
        if (under.isNotEmpty()) { said.color = t.labels; c.drawText(TextUtils.ellipsize(under, said, width - 2 * pad, TextUtils.TruncateAt.END).toString(), pad, high - said.ascent(), said) }
        p.style = Paint.Style.STROKE
        val k = minOf(unit.toDouble(), (width - 2 * pad) / maxOf(r - l, 0.1)).toFloat()
        fun x(v: Vec) = pad + ((v.x - l) * k).toFloat()
        fun y(v: Vec) = base + (v.y * k).toFloat()
        paths.forEachIndexed { i, q ->
            val h = heat?.getOrNull(i); p.color = t.text; p.strokeWidth = Ui.dp(context, 2f)
            if (q.size == 1) { c.drawPoint(x(q[0]), y(q[0]), p); return@forEachIndexed }
            if (h == null || h.size != q.size) { val path = Path(); q.forEachIndexed { j, v -> if (j == 0) path.moveTo(x(v), y(v)) else path.lineTo(x(v), y(v)) }; c.drawPath(path, p) }
            else for (j in 1 until q.size) { val a = h[j].toFloat(); p.color = HexColor.mix(t.text, t.signal, a.toDouble()); p.strokeWidth = Ui.dp(context, 1.5f + 3f * a); c.drawLine(x(q[j - 1]), y(q[j - 1]), x(q[j]), y(q[j]), p) }
        }
    }
    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); invalidate() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); if (act != null) info.className = "android.widget.Button" }
}

/** One name in a list of them: what it is, and how many there are. A red bar stands beside the one that shows. */
@SuppressLint("ViewConstructor")
private class NameCell(context: Context, private val shows: (String) -> Boolean, private val act: (String) -> Unit) : LinearLayout(context), Follows {
    /** It is the one that shows. The list keeps [isSelected] for itself. */
    private var on = false
    private var name = ""; private val a = Parts.words(context, "", 15f); private val b = Parts.words(context, "", 13f, quiet = true); private val p = Paint()
    init {
        gravity = android.view.Gravity.CENTER_VERTICAL; minimumHeight = Parts.px(context, 48f); setPadding(Parts.px(context, 12f), 0, Parts.px(context, 8f), 0); setWillNotDraw(false)
        a.setSingleLine(); a.ellipsize = TextUtils.TruncateAt.END; b.setPadding(Parts.px(context, 4f), 0, 0, 0)
        addView(a, LayoutParams(0, -2, 1f)); addView(b)
        isClickable = true; isFocusable = true; setOnClickListener { Refusals.asked(this); act(name) }
    }
    fun put(what: String, n: String, count: Int) { name = n; a.text = n; b.text = count.toString(); contentDescription = "$what: $n, $count"; follow() }
    override fun follow() {
        val t = Ui.theme; val down = isPressed; on = shows(name)
        setBackgroundColor(if (down) HexColor.withAlpha(t.text, 0xff) else 0)
        a.typeface = if (on) Ui.display else Ui.sansMedium; a.setTextColor(if (down) HexColor.withAlpha(t.page, 0xff) else t.text); b.setTextColor(if (down) HexColor.withAlpha(t.page, 0xff) else t.labels)
        invalidate()
    }
    override fun onDraw(c: Canvas) { super.onDraw(c); if (on && !isPressed) { p.color = Ui.theme.signal; c.drawRect(0f, 0f, 2f * Ui.heavy(context), height.toFloat(), p) } }
    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); follow() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.Button"; info.isSelected = on }
}

/**
 * What has been collected from the writing, by letter or by word. The names stand in a list of
 * their own, and beside it, always in sight, the examples of the one that is chosen: pick some,
 * then delete, move or merge them, or put them back. What is typed over both looks through all of
 * them ([Examples.find]). What else there is to set about them ([about]) takes the examples' place while **more** is lit.
 */
@SuppressLint("ViewConstructor")
abstract class Browser<S : Any>(protected val page: HonePage, private val what: String, private val across: Int, private val wide: Float, private val about: () -> List<View>) : LinearLayout(page.activity), Follows {
    class Group<S>(val average: List<List<Vec>>?, val samples: List<S>, val heat: List<DoubleArray>? = null, val each: List<List<DoubleArray>>? = null)
    /** All that is read for what shows: every name, those found, the one that shows, and its examples. */
    private class Read<S>(val all: List<Pair<String, List<S>>>, val found: List<Examples.Found>, val name: String?, val groups: List<Group<S>>)
    protected val engine get() = page.library
    private val shapes = column(); private val rest = column()
    private val pane = ScrollView(context).apply { isNestedScrollingEnabled = true; addView(LinearLayout(context).apply { orientation = VERTICAL; addView(shapes); addView(rest) }) }
    private var all: List<Pair<String, List<S>>> = emptyList()
    private var found: List<Examples.Found> = emptyList()
    protected var name: String? = null
    private val picked = ArrayList<S>()
    private var gone: List<S> = emptyList()
    private var titles: Map<String, String> = emptyMap()
    private var sizeWas = ""
    private var gen = 0
    private var asked = ""
    private var more = false
    /** The list is to go to the one that shows: it was chosen somewhere else. */
    private var reach = false

    private val cells = object : BaseAdapter() {
        override fun getCount() = found.size
        override fun getItem(i: Int): Any = all[found[i].at].first
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, into: ViewGroup?): View = ((old as? NameCell) ?: NameCell(context, { !more && it == name }) { choose(it) }).apply { val f = found[i]; val (n, ss) = all[f.at]; put(what, n, f.which?.size ?: ss.size) }
    }
    private val names = GridView(context).apply { numColumns = across; adapter = cells; isNestedScrollingEnabled = true; selector = android.graphics.drawable.ColorDrawable(0); contentDescription = "list of $what" }
    private val field = FieldRow(context, "search the $what", { asked }, { null }).apply { keeps = true; hint = "search"; setHintTextColor(Ui.theme.labels) }
    private val wait = Runnable { pane.scrollTo(0, 0); names.setSelection(0); load() }
    private val clear = WordKey(context, "clear", "clear the search") { field.setText("") }
    private val rule = View(context)

    init {
        orientation = VERTICAL
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) {}
            override fun afterTextChanged(s: Editable) { if (s.toString() != asked) { asked = s.toString(); clear.visibility = if (asked.isEmpty()) GONE else VISIBLE; close(); removeCallbacks(wait); postDelayed(wait, 120) } }
        })
        clear.visibility = GONE
        addView(LinearLayout(context).apply { gravity = android.view.Gravity.CENTER_VERTICAL
            addView(field, LayoutParams(0, -2, 1f)); addView(clear); addView(WordKey(context, "more", "more about $what", { more }) { if (more) close() else { more = true; rest.removeAllViews(); about().forEach { rest.addView(it, LayoutParams(-1, -2)) }; side() } }.opening()) }, LayoutParams(-1, -2))
        val m = Parts.px(context, 16f)
        addView(LinearLayout(context).apply {
            addView(names, LayoutParams(Parts.px(context, wide), -1)); addView(rule, LayoutParams(Ui.rule(context), -1)); addView(pane, LayoutParams(0, -1, 1f).apply { leftMargin = m })
        }, LayoutParams(-1, 0, 1f).apply { topMargin = m / 2 })
        side()
    }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }

    /** Where there is no end to the height it could have, it asks for enough to be of use; the drawer then gives it all that is left. */
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) MeasureSpec.makeMeasureSpec(Parts.px(context, 264f), MeasureSpec.EXACTLY) else h)

    /** Every name, with its examples. */
    protected abstract fun list(): List<Pair<String, List<S>>>
    protected abstract fun groups(name: String, heat: Boolean): List<Group<S>>
    protected abstract fun paths(s: S): List<List<Vec>>
    /** The word it was cut from; "" when it is one, or isn't known. */
    protected abstract fun word(s: S): String
    protected abstract fun source(s: S): String
    protected open fun checked(s: S) = false
    protected abstract fun delete(these: List<S>)
    protected abstract fun putBack(these: List<S>)
    protected abstract fun move(these: List<S>, to: String): Int
    protected open fun extra(these: List<S>, into: LinearLayout): List<View> = emptyList()
    /** Under the examples of [name]: where to go from it. */
    protected open fun onward(name: String): List<View> = emptyList()
    /** The title of the page it was written on. */
    private fun on(s: S) = if (source(s) == "prompt") "practice" else titles[source(s)].orEmpty()

    private fun side() { shapes.visibility = if (more) GONE else VISIBLE; rest.visibility = if (more) VISIBLE else GONE; pane.scrollTo(0, 0); cells.notifyDataSetChanged() }
    private fun close() { if (more) { more = false; rest.removeAllViews(); side(); follow() } }
    private fun choose(n: String) { close(); if (n != name) { name = n; pane.scrollTo(0, 0) }; load() }
    /** [n] is what shows next, whatever was searched for. */
    fun pick(n: String) { close(); removeCallbacks(wait); asked = ""; field.setText(""); clear.visibility = GONE; if (n != name) pane.scrollTo(0, 0); name = n; reach = true }

    fun load() {
        page.pageTitles { if (it != titles) { titles = it; if (picked.isEmpty()) read() } }
        read()
    }
    private fun read() {
        gen += 1; val g = gen; val heat = page.get("letters-heat-map") == "on"; val q = asked; val now = name; val high = size()
        engine.run({
            val l = list(); val f = Examples.find(l.map { (n, ss) -> Examples.Of(n, ss.map(::word), ss.map(::on)) }, q)
            val n = now?.takeIf { x -> f.any { l[it.at].first == x } } ?: f.firstOrNull()?.let { l[it.at].first }
            Read(l, f, n, n?.let { groups(it, heat) }.orEmpty())
        }, urgent = true) { r ->
            if (g != gen) return@run
            val x = r.getOrNull() ?: return@run page.host.failed("Couldn't read the $what collected.")
            all = x.all; found = x.found; name = x.name; picked.clear(); sizeWas = high; cells.notifyDataSetChanged(); fill(x.groups)
            if (reach) { reach = false; val i = found.indexOfFirst { all[it.at].first == name }; if (i >= 0) names.post { names.setSelection(maxOf(0, i - 2 * across)) } }
        }
    }
    /** A change to the samples, off the screen's thread; then it all shows as it is now. */
    protected fun change(f: () -> Unit, then: () -> Unit = {}) = engine.run(f) { then(); load() }

    private fun size() = page.get("letters-size").orEmpty()
    /** Out again, it shows the examples. */
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); close() }
    override fun follow() { rule.setBackgroundColor(Ui.theme.text); if (size() != sizeWas && all.isNotEmpty()) { sizeWas = size(); read() } }

    private fun fill(gs: List<Group<S>>) {
        val high = Ui.dp(context, mapOf("s" to 64f, "m" to 88f, "l" to 120f, "xl" to 168f)[sizeWas] ?: 88f)
        shapes.removeAllViews()
        if (gone.isNotEmpty()) shapes.addView(Parts.keys(context, listOf(WordKey(context, "put ${gone.size} back", "put back what was deleted") { val g = gone; gone = emptyList(); change({ putBack(g) }) })))
        val f = found.firstOrNull { all[it.at].first == name }
        if (f == null) { shapes.addView(Parts.note(context, if (all.isEmpty()) "None yet. Practise, or let Hone learn as you write." else "Nothing you have written has “${asked.trim()}” in it, and no page with examples is called that.")); return }
        val (n, mine) = all[f.at]; val some = f.which?.mapTo(java.util.Collections.newSetFromMap(java.util.IdentityHashMap<S, Boolean>())) { mine[it] }
        shapes.addView(Parts.words(context, n, 28f, heavy = true))
        val how = if (mine.size == 1) "example" else "examples"
        shapes.addView(Parts.note(context, when { some == null -> "${mine.size} $how. Press ${if (mine.size == 1) "it to pick it" else "them to pick them"}."; f.by == Examples.By.WORD -> "${some.size} of ${mine.size} $how, from words with “${asked.trim()}”."; else -> "${some.size} of ${mine.size} $how, from pages called “${asked.trim()}”." }))
        gs.forEachIndexed { i, g ->
            val shown = g.samples.withIndex().filter { (_, s) -> some == null || s in some }; if (shown.isEmpty()) return@forEachIndexed
            shapes.addView(Parts.words(context, if (g.average == null) "others" else if (gs.size == 1) "your average" else "form ${i + 1}", 15f, heavy = true).apply { setPadding(0, Parts.px(context, 16f), 0, 0) })
            val bar = LinearLayout(context).apply { orientation = VERTICAL }
            fun act() { bar.removeAllViews(); val these = picked.filter { s -> g.samples.any { it === s } }; if (these.isNotEmpty()) bar(these, bar) }
            val cards = ArrayList<View>()
            g.average?.let { cards.add(ShapeCard(context, "average of $n, form ${i + 1}, from ${g.samples.size}", it, g.heat, high * 1.25f, { false }, null)) }
            for ((k, s) in shown) { val w = word(s); val p = on(s)
                val said = (if (w.isEmpty()) "" else ", from $w") + (if (p.isEmpty()) "" else ", in $p") + if (checked(s)) ", checked" else ""
                cards.add(ShapeCard(context, "sample ${k + 1} of $n, form ${i + 1}$said", paths(s), g.each?.getOrNull(k), high, { picked.any { it === s } }, {
                    if (picked.none { it === s }) picked.add(s) else picked.removeAll { it === s }; act() }, if (f.by == Examples.By.PAGE) p else w.ifEmpty { titles[source(s)].orEmpty() })) }
            shapes.addView(Parts.keys(context, cards)); shapes.addView(bar)
        }
        onward(n).forEach { shapes.addView(it) }
    }

    private fun bar(these: List<S>, into: LinearLayout) {
        val more = LinearLayout(context).apply { orientation = VERTICAL }
        into.addView(Parts.words(context, "${these.size} picked", 13f, quiet = true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
        into.addView(Parts.keys(context, listOf(WordKey(context, "delete", "delete what is picked") { gone = these; change({ delete(these) }) },
            WordKey(context, "move", "move what is picked") { more.removeAllViews(); more.addView(Parts.note(context, "It is really")); more.addView(FieldRow(context, "really is", { name.orEmpty() }, { v ->
                if (v.isNotBlank() && v != name) { var n = 0; engine.run({ n = move(these, v.trim()) }) { if (n > 0) name = v.trim(); if (n > 0) page.host.say("Moved $n.") else page.host.wrong("Those can't go there."); load() } }; null })) }) + extra(these, more)))
        into.addView(more)
    }
}

/** Every letter. */
@SuppressLint("ViewConstructor")
class LetterBrowser(page: HonePage, about: () -> List<View>, private val shut: () -> Unit) : Browser<LetterSample>(page, "letters", 2, 144f, about) {
    override fun list() = engine.libraryStats().keys.sorted().map { it to engine.samplesOf(it) }
    override fun groups(name: String, heat: Boolean): List<Group<LetterSample>> {
        val forms = engine.templates().filter { it.char == name }.map { t ->
            val ss = engine.samplesOfVariant(t); val inf = if (heat && ss.size > 1) Influence.of(t.points, ss.map { it.points }) else null
            Group(listOf(t.points) + t.marks, ss, inf?.let { listOf(it.disagreementHeat) }, inf?.let { i -> val top = i.pointPull.maxOfOrNull { it.maxOrNull() ?: 0.0 }?.takeIf { it > 0 } ?: 1.0; i.pointPull.map { q -> listOf(DoubleArray(q.size) { q[it] / top }) } })
        }
        val rest = engine.samplesOf(name).filter { s -> forms.none { g -> g.samples.any { it === s } } }
        return forms + if (rest.isEmpty()) emptyList() else listOf(Group(null, rest))
    }
    override fun paths(s: LetterSample) = listOf(s.points) + s.marks
    override fun word(s: LetterSample) = s.word
    override fun source(s: LetterSample) = s.source
    override fun checked(s: LetterSample) = s.confirmed
    override fun delete(these: List<LetterSample>) = these.forEach { engine.removeSample(it) }
    override fun putBack(these: List<LetterSample>) { engine.addSamples(these) }
    override fun move(these: List<LetterSample>, to: String) = engine.relabelSamples(these, to)

    override fun extra(these: List<LetterSample>, into: LinearLayout): List<View> = listOf(
        WordKey(context, "merge", "merge what is picked into one") { if (these.size < 2) page.host.wrong("Pick two or more to merge them.") else change({ engine.mergeSamples(these) }) },
        WordKey(context, "its word", "the word it came from") { if (these.size != 1) page.host.wrong("Pick one to see its word.") else origin(these[0], into) })

    /** The word a sample was cut from, with its letter's two ends to move. */
    private fun origin(s: LetterSample, into: LinearLayout) = engine.run({ engine.findOrigin(s) }) { r ->
        into.removeAllViews()
        val o = r.getOrNull() ?: return@run into.addView(Parts.note(context, "Its word can't be found any more: it was merged, or its page or word is gone."))
        var from = o.start; var to = o.end
        val ink = InkBounds(context, "ends of ${s.char}", o.ink.points, o.ink.strokeStart, o.marks.map { m -> m.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }, { listOf(InkBounds.Part(from, to, s.char, true)) }, { listOf(from, to) }) { i, at, _ ->
            if (i == 0) from = at.coerceIn(0, to - 2) else to = at.coerceIn(from + 2, o.ink.size) }
        into.addView(Parts.note(context, "${s.char} ${o.where}. ${o.how} Drag a dot to where the letter begins or ends."))
        into.addView(ink, LayoutParams(-1, Parts.px(context, 168f)))
        into.addView(Parts.keys(context, listOfNotNull(WordKey(context, "keep these ends") { var ok = false; engine.run({ ok = engine.saveTrim(o, from, to) != null }) { if (ok) page.host.say("Cut again.") else page.host.wrong("That is too little ink."); load() } },
            o.docId?.let { id -> WordKey(context, "open its page", "open the page with its word") { page.openAt(id, o.wordId); shut() } })))
    }
}

/** Every whole word. */
@SuppressLint("ViewConstructor")
class WordBrowser(page: HonePage, about: () -> List<View>, private val letter: (String) -> Unit) : Browser<WordSample>(page, "words", 1, 168f, about) {
    override fun list() = engine.wordList().map { (w, _) -> w to engine.wordSamplesOf(w) }
    override fun groups(name: String, heat: Boolean): List<Group<WordSample>> {
        val t = engine.wordTemplateOf(name); val rest = engine.wordSamplesOf(name).filter { s -> t?.second.orEmpty().none { it === s } }
        val whole = t?.let { (a, ss) ->
            val inf = if (heat && ss.size > 1) a.strokes.indices.map { i -> Influence.of(a.strokes[i], ss.map { it.strokes[i] }, null) } else null
            Group(a.strokes, ss, inf?.map { it.disagreementHeat }, inf?.let { l -> val top = l.maxOfOrNull { i -> i.pointPull.maxOfOrNull { it.maxOrNull() ?: 0.0 } ?: 0.0 }?.takeIf { it > 0 } ?: 1.0
                ss.indices.map { k -> l.map { i -> DoubleArray(i.pointPull[k].size) { j -> i.pointPull[k][j] / top } } } })
        }
        return listOfNotNull(whole, if (rest.isEmpty()) null else Group(null, rest))
    }
    override fun paths(s: WordSample) = s.strokes
    override fun word(s: WordSample) = ""
    override fun source(s: WordSample) = s.source
    override fun onward(name: String): List<View> = listOf(LettersOf(page, name, letter))
    override fun delete(these: List<WordSample>) = engine.removeWordSamples(these)
    override fun putBack(these: List<WordSample>) { engine.addWordSamples(these) }
    override fun move(these: List<WordSample>, to: String) = engine.relabelWordSamples(these, to)
}

/** The letters of [text] that have examples of their own, each a key to them. */
@SuppressLint("ViewConstructor")
class LettersOf(page: HonePage, text: String, look: (String) -> Unit) : LinearLayout(page.activity) {
    init {
        orientation = VERTICAL
        page.library.run({ page.library.libraryStats().let { m -> Examples.lettersIn(m.keys, text).map { it to m.getValue(it) } } }, urgent = true) { r ->
            val l = r.getOrNull().orEmpty(); if (l.isEmpty()) return@run
            addView(Parts.words(context, "its letters", 15f, heavy = true).apply { setPadding(0, Parts.px(context, 16f), 0, 0) })
            addView(Parts.keys(context, l.map { (c, n) -> WordKey(context, "$c $n", "letter-forms: $c, $n") { look(c) }.exactly() }))
        }
    }
}

/** Letters written alike: the usual pairs, and any of your own. */
@SuppressLint("ViewConstructor")
private class Alike(private val page: HonePage) : LinearLayout(page.activity) {
    init { orientation = VERTICAL; load() }
    private fun load(): Unit = page.library.run({ val cs = (page.library.libraryStats().keys + Practice.LOOK_ALIKES.flatMap { listOf(it.first, it.second) }).distinct()
        cs.flatMap { a -> page.library.lookAlikes(a).map { b -> if (a < b) a to b else b to a } }.toSet() }) { r ->
        val on = r.getOrNull().orEmpty(); removeAllViews()
        val pairs = Practice.LOOK_ALIKES.map { (a, b) -> if (a < b) a to b else b to a }.let { u -> u + on.filter { it !in u } }
        addView(Parts.keys(context, pairs.map { (a, b) -> WordKey(context, "$a = $b", "written alike: $a and $b", { (a to b) in on }) { set(a, b, (a to b) !in on) }.exactly() }))
        addView(Parts.note(context, "Or two letters of your own, side by side"))
        addView(FieldRow(context, "two letters written alike", { "" }, { v -> val t = v.filter { !it.isWhitespace() && it != '=' }; if (t.length == 2 && t[0] != t[1]) set(t[0].toString(), t[1].toString(), true) else if (t.isNotEmpty()) return@FieldRow "two different letters".also { page.host.say("Type just two different letters.") }; null }))
    }
    private fun set(a: String, b: String, on: Boolean): Unit = page.library.run({ page.library.setLookAlike(a, b, on) }) { load() }
}

/** Your own words in the word list, and the ones lately turned away. */
@SuppressLint("ViewConstructor")
private class Listed(private val page: HonePage) : LinearLayout(page.activity) {
    init { orientation = VERTICAL; load() }
    private fun load(): Unit = page.library.run({ page.library.dictionaryState() }) { r ->
        val (own, away) = r.getOrNull() ?: return@run; removeAllViews()
        fun set(w: String, on: Boolean): Unit = page.library.run({ page.library.setDictionaryWord(w, on) }) { load() }
        addView(Parts.note(context, if (own.isEmpty()) "You have added no words of your own." else "Yours. Press one to take it out."))
        addView(Parts.keys(context, own.map { w -> WordKey(context, w, "take out of the word list: $w", { true }) { set(w, false) }.exactly() }))
        if (away.isNotEmpty()) { addView(Parts.note(context, "Not kept, for not being in the list. Press one to add it.")); addView(Parts.keys(context, away.map { w -> WordKey(context, w, "add to the word list: $w") { set(w, true) }.exactly() })) }
        addView(Parts.note(context, "Add a word")); addView(FieldRow(context, "a word for the list", { "" }, { v -> if (v.isNotBlank()) set(v, true); null }))
    }
}

/** A word's ink in parts, with a round handle at each place where one letter ends and the next begins. */
@SuppressLint("ViewConstructor")
class InkBounds(context: Context, name: String, private val ink: List<Vec>, private val starts: BooleanArray, private val marks: List<List<Vec>>,
                private val parts: () -> List<Part>, private val bounds: () -> List<Int>, private val put: (Int, Int, Vec) -> Unit) : View(context) {
    /** Ink from [start] until [end], what it is, and whether it was found surely. */
    class Part(val start: Int, val end: Int, val label: String, val sure: Boolean)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val all = ink + marks.flatten()
    private val l = all.minOf { it.x }; private val t = all.minOf { it.y }; private val r = all.maxOf { it.x }; private val b = all.maxOf { it.y }
    private val pad = Ui.dp(context, 28f)
    private var held = -1
    init { contentDescription = name }
    private val k get() = minOf((width - 2 * pad) / maxOf(r - l, 1.0), (height - 2 * pad) / maxOf(b - t, 1.0)).coerceAtLeast(0.01)
    /** Where ink point [i] is in this view. */
    fun x(i: Int) = sx(ink[i.coerceIn(0, ink.lastIndex)]); fun y(i: Int) = sy(ink[i.coerceIn(0, ink.lastIndex)])
    private fun sx(v: Vec) = (pad + (v.x - l) * k).toFloat()
    private fun sy(v: Vec) = (pad + (v.y - t) * k).toFloat()
    /** Where its handles are, in this view. */
    fun handles(): List<Pair<Float, Float>> = bounds().map { x(it) to y(it) }
    val widthFor: Float get() = ((r - l) / maxOf(b - t, 1.0)).toFloat()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = bounds().withIndex().minByOrNull { hypot(x(it.value) - e.x, y(it.value) - e.y) }?.takeIf { hypot(x(it.value) - e.x, y(it.value) - e.y) < Ui.dp(context, 32f) }?.index ?: -1
                if (held < 0) return false
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> if (held >= 0) {
                // along the ink from where it is, so it doesn't leap to another pass of the line
                val now = bounds()[held]
                put(held, ink.indices.minBy { hypot(x(it) - e.x, y(it) - e.y) + 0.4f * abs(it - now) }, Vec(l + (e.x - pad) / k, t + (e.y - pad) / k))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held = -1
        }
        invalidate(); return true
    }

    override fun onDraw(c: Canvas) {
        val th = Ui.theme; c.drawColor(HexColor.withAlpha(th.page, 0xff))
        p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(context, 3f); p.color = HexColor.withAlpha(th.text, 0x60)
        fun line(from: Int, to: Int) { for (i in from + 1..minOf(to, ink.lastIndex)) if (!starts[i]) c.drawLine(x(i - 1), y(i - 1), x(i), y(i), p) }
        line(0, ink.lastIndex)
        for (m in marks) for (i in 1 until m.size) c.drawLine(sx(m[i - 1]), sy(m[i - 1]), sx(m[i]), sy(m[i]), p)
        val ps = parts()
        // every other letter is heavier, so neighbours are told apart without colour
        ps.forEachIndexed { i, q -> if (q.end > q.start) { p.color = th.text; p.strokeWidth = Ui.dp(context, if (i % 2 == 0) 4.5f else 2.5f); line(q.start, q.end) } }
        p.style = Paint.Style.FILL; p.typeface = Ui.display; p.textSize = Ui.dp(context, 15f); p.textAlign = Paint.Align.CENTER
        for (q in ps) { p.color = if (q.sure) th.text else th.signal
            val mid = if (q.end > q.start) (q.start until q.end).let { s -> (x(s.first) + x(s.last)) / 2 } else x(q.start)
            c.drawText(if (q.end > q.start) q.label + (if (q.sure) "" else " ?") else "no ${q.label}", mid, height - Ui.dp(context, 6f), p) }
        p.color = th.signal
        for ((i, at) in bounds().withIndex()) c.drawCircle(x(at), y(at), Ui.dp(context, if (i == held) 11f else 7f), p)
    }
}

/** **practice**: a line to copy, a place to write it, and a look at each letter before it is kept. */
@SuppressLint("ViewConstructor")
class PracticeCard(context: Context, private val page: HonePage, changed: () -> Unit) : Low(context, changed) {
    private val practice = Practice(page.library)
    /** What is copied; null: the mark you draw for a return. */
    private var kind: Practice.Kind? = Practice.Kind.WORDS; private var index = 0; private var text = ""
    private var said: TextView? = null; private var room: LinearLayout? = null; private var keys: android.view.ViewGroup? = null; private var pad: Pad? = null

    fun open(k: Practice.Kind?) { if (isOpen) close(); kind = k; practice.refresh { if (isOpen && kind == Practice.Kind.SENTENCES && pad?.strokes?.isEmpty() == true) ask() }; open() }

    override val closes = "done practising"
    override fun make(card: LinearLayout) {
        val m = Parts.px(context, 16f)
        said = Parts.words(context, "", 26f, heavy = true).apply { setPadding(m, m / 2, m, 0); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        keys = Parts.keys(context, emptyList()); room = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        card.addView(said); card.addView(keys); card.addView(room)
        ask()
    }
    private fun key(word: String, name: String = word, act: () -> Unit) = WordKey(context, word, name) { act() }
    private fun bar(vararg k: View) { keys?.removeAllViews(); for (x in k) keys?.addView(x) }

    /** Something to copy, and an empty place to write it. */
    private fun ask(): Unit { text = kind?.let { practice.next(it, index) } ?: "your return mark"; again() }
    private fun again(): Unit {
        practice.clear(); said?.text = text
        val p = Pad(context, page.settings, 40f).also { it.width(Ui.dp(context, page.settings.strokeWidthDp) * 2) }; pad = p
        room?.removeAllViews(); room?.addView(p, LinearLayout.LayoutParams(-1, Parts.px(context, 208f)))
        if (kind == null) return bar(key("keep it", "keep this return mark") { mark() }, key("clear", "clear what is written") { p.clear() }, key("forget them", "forget your return marks") { page.library.run({ page.library.clearReturns() }) { page.host.say("Your return marks are forgotten. The usual ones still work.") } }, Parts.note(context, "Draw the mark you use for a new line, a few times over, keeping each.").apply { setPadding(Parts.px(context, 12f), 0, 0, paddingBottom) })
        bar(key("look at it", "find the letters in it") { look() }, key("clear", "clear what is written") { p.clear() }, key("another", "another line to copy") { index++; ask() })
    }

    private fun mark() {
        val ink = pad?.strokes.orEmpty(); if (ink.isEmpty()) return page.host.needs(pad?.let(Spot::of), "Draw the mark first.")
        practice.checkReturn(ink, Ui.dp(context, 40f).toDouble()) { known, _ -> practice.keepReturn(ink) { n -> page.host.say((if (known) "Known already, and kept. " else "Learned. ") + "$n of yours."); if (isOpen) again() } }
    }

    private fun look(): Unit {
        val ink = pad?.strokes.orEmpty(); if (ink.isEmpty()) { page.host.needs(pad?.let(Spot::of), "Copy the line first."); return }
        bar(Parts.words(context, "finding the letters…", quiet = true).apply { minHeight = Parts.px(context, 48f); gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(Parts.px(context, 12f), 0, 0, 0) }, key("stop") { again() })
        practice.check(ink, text) { ok -> if (isOpen) { if (ok && practice.words.isNotEmpty()) show() else { page.host.wrong("The letters couldn't be found. Writing it larger helps."); again() } } }
    }

    private fun show(): Unit {
        val row = LinearLayout(context); pad = null; room?.removeAllViews()
        for (w in practice.words) if (w.ink.size > 1) {
            val v = InkBounds(context, "letters of ${w.text}", w.ink.points, w.ink.strokeStart, w.ink.marks.orEmpty().map { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } },
                { w.letters.map { InkBounds.Part(it.start, it.end, it.char.toString(), it.status == dev.voidfemme.hone.core.LetterStatus.GOOD) } }, { w.letters.drop(1).map { it.start } }) { i, _, q -> w.moveBoundary(i + 1, q.x, q.y) }
            row.addView(v, LinearLayout.LayoutParams((Ui.dp(context, 152f) * v.widthFor + Ui.dp(context, 56f)).toInt().coerceIn(Parts.px(context, 120f), Parts.px(context, 640f)), Parts.px(context, 208f)))
        }
        room?.addView(android.widget.HorizontalScrollView(context).apply { addView(row) })
        bar(key("keep them", "keep these letters") { practice.accept { n -> if (n == null) page.host.failed("Those couldn't be kept.") else { page.host.say("Kept $n samples."); index++; if (isOpen) ask() } } },
            key("write it again") { again() }, key("another", "another line to copy") { index++; ask() },
            Parts.note(context, "Drag a dot to where one letter ends and the next begins. ? marks a letter that wasn't sure.").apply { setPadding(Parts.px(context, 12f), 0, 0, paddingBottom) })
    }
    override fun close() { practice.clear(); super.close(); pad = null; room = null; said = null; keys = null }
}

/** **analysis**: graphs of ink as it is written. */
@SuppressLint("ViewConstructor")
class AnalysisCard(context: Context, private val page: HonePage, changed: () -> Unit) : Low(context, changed) {
    override val closes = "done with the graphs"
    override fun make(card: LinearLayout) {
        val live = LiveInk(); val view = AnalysisView(context).apply { attach(live); contentDescription = "graphs of the writing" }
        val pad = Pad(context, page.settings, 40f, feed = live::feed).also { it.width(Ui.dp(context, page.settings.strokeWidthDp) * 2) }
        fun set(k: String, v: String) { page.set(k, v); view.settingsChanged(); follow() }
        card.addView(Parts.keys(context, listOf(
            WordKey(context, "position", "graphs of position", { page.get("analysis-graphs") == "position" }) { set("analysis-graphs", "position") }, WordKey(context, "speed", "graphs of speed", { page.get("analysis-graphs") == "speed" }) { set("analysis-graphs", "speed") }) +
            listOf("2", "4", "8", "16").map { n -> WordKey(context, n, "$n harmonics", { page.get("analysis-harmonics") == n }) { set("analysis-harmonics", n) } } +
            Parts.words(context, "harmonics", 13f, quiet = true).apply { minHeight = Parts.px(context, 48f); gravity = android.view.Gravity.CENTER_VERTICAL } +
            listOf(WordKey(context, "clear", "clear the graphs") { pad.clear(); live.clear() })))
        card.addView(pad, LinearLayout.LayoutParams(-1, Parts.px(context, 152f)))
        card.addView(android.widget.ScrollView(context).apply { addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(view, LinearLayout.LayoutParams(-1, Parts.px(context, 500f))); setPadding(Parts.px(context, 12f), 0, Parts.px(context, 12f), 0)
            addView(Parts.setting(page, "analysis-window", "seconds shown") { view.settingsChanged() }) }) }, LinearLayout.LayoutParams(-1, -2, 1f))
    }
}

/** The recogniser's other models, tried on a drawing: gestures, shapes, drawings and emoji. */
@SuppressLint("ViewConstructor")
class TryCard(context: Context, private val page: HonePage, changed: () -> Unit) : Low(context, changed) {
    private var reader: ShapeReader? = null
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var model = ""; private var ready = ""; private var pad: Pad? = null; private var note: TextView? = null
    /** Replaced in tests, where there is no recogniser: what a drawing is taken for. */
    var read: (String, List<dev.voidfemme.ink.InkStroke>, Pair<Float, Float>) -> String = { tag, ink, area ->
        val r = reader ?: ShapeReader().also { reader = it }
        val state = if (ready == tag) "ready" else r.load(tag).also { if (it == "ready") ready = tag }
        if (state != "ready") state else r.read(ink, area).joinToString("     ") { g -> g.text + (g.score?.let { " " + String.format(java.util.Locale.ROOT, "%.2f", it) } ?: "") }.ifEmpty { "nothing it knows" }
    }
    override val closes = "done trying"
    override fun make(card: LinearLayout) {
        val models = ShapeReader.MODELS; if (model.isEmpty()) model = models[0]
        val pad = Pad(context, page.settings, 1f) { look() }.also { it.width(Ui.dp(context, 3f)); it.plain = true }; this.pad = pad
        card.addView(Parts.keys(context, models.map { n -> WordKey(context, n, "try: ${n.lowercase()}", { model == n }) { model = n; follow(); look() } } +
            listOf(WordKey(context, "clear", "clear the drawing") { pad.clear(); note?.text = "" })))
        note = Parts.words(context, "Draw something. The first try of each kind fetches its model.", 20f).apply { val m = Parts.px(context, 12f); setPadding(m, 0, m, m); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        card.addView(note); card.addView(pad, LinearLayout.LayoutParams(-1, Parts.px(context, 256f)))
    }
    private fun look(): Unit {
        val p = pad ?: return; val ink = p.strokes; if (ink.isEmpty()) return
        val area = p.width.toFloat() to p.height.toFloat(); val name = model
        worker.execute { val tag = ShapeReader.tagOf(name); val s = runCatching { read(tag, ink, area) }.getOrElse { "It couldn't be tried: ${it.message}" }; post { if (pad === p && model == name) note?.text = s } }
    }
    override fun close() { super.close(); pad = null; note = null; worker.execute { reader?.close(); reader = null; ready = "" } }
}
