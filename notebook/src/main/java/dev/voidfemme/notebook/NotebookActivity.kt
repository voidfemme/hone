package dev.voidfemme.notebook

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import dev.voidfemme.hand.Box
import dev.voidfemme.hand.Doc
import dev.voidfemme.hand.steadyMetrics
import dev.voidfemme.hand.DocBox
import dev.voidfemme.hand.DocFigure
import dev.voidfemme.hand.DocItem
import dev.voidfemme.hand.DocWord
import dev.voidfemme.hand.DocWrite
import dev.voidfemme.hand.Flow
import dev.voidfemme.hand.Gestures
import dev.voidfemme.hand.Marks
import dev.voidfemme.hand.attachMarks
import dev.voidfemme.hand.tidyStrayMarks
import dev.voidfemme.hand.todos
import dev.voidfemme.hand.headings
import dev.voidfemme.hand.FlowResult
import dev.voidfemme.hand.FlowSettings
import dev.voidfemme.hand.HexColor
import dev.voidfemme.hand.Placed
import dev.voidfemme.hand.Tags
import dev.voidfemme.hand.Where
import dev.voidfemme.hand.Wrap
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkListener
import dev.voidfemme.ink.InkStroke

/**
 * The notebook: a word processor for your handwriting. Each document is paragraphs of
 * your words, flowing to the screen's width; write anywhere and the ink joins the flow
 * where you wrote it. Your ink is kept as you wrote it; cleanup, sizes and repairs are
 * views over it you can change or turn off.
 *
 * Pen writes. Fingers never write: tap or drag to select, drag a selection to place it
 * anywhere, two fingers to scroll and pinch the writing bigger or smaller.
 */
class NotebookActivity : ComponentActivity(), SettingsPanel.Host {

    enum class Mode { PEN, DOODLE, SELECT }

    private lateinit var engine: Engine
    private lateinit var prefs: Prefs
    private var doc: Doc = Doc.empty("doc-000001")
    /** The document being opened (read on the documents' thread): until it arrives nothing is saved, edited or added. */
    private var loading: String? = null
    /** A document whose file couldn't be read: never written over. */
    private var unreadable: String? = null

    private var canvas: InkCanvas? = null
    private lateinit var penFrame: PenFrame
    private lateinit var paper: PaperView
    private lateinit var root: LinearLayout
    private lateinit var cover: BusyOverlay
    private lateinit var wordLayer: OverlayView
    private lateinit var panel: SettingsPanel
    private lateinit var status: TextView
    private lateinit var pageLabel: TextView
    private lateinit var viewButton: TextView
    private lateinit var labelsButton: TextView
    private val modeButtons = HashMap<Mode, TextView>()

    /** Floating menus and cards (the selection menu, Fix text, confirmations). */
    private lateinit var cards: CardLayer
    private lateinit var selectionMenu: LinearLayout
    private var selectionShown: Set<String> = emptySet()

    private var mode = Mode.PEN
    private var showClean = true
    private var peeking = false

    /** How far the document is scrolled, and how tall it is, px. */
    private var scroll = 0f
    private var docHeight = 0f
    /** The layout on screen now: where every word and drawing landed. */
    private var lastFlow: FlowResult? = null

    /** Where new words go in, if you've put the caret somewhere; otherwise after the last word. */
    private var caret: Where? = null
    /** You drew ↵ where nothing follows yet: the next words start a new paragraph. */
    private var breakNext = false

    /** Ink written since the last pause, still where you wrote it (screen coordinates). */
    private val pending = ArrayList<InkStroke>()
    /** While re-writing a selection: the words being replaced, and its Done card. */
    private var rewriting: Set<Long>? = null
    private var closeRewriteCard: (() -> Unit)? = null
    /** Dragging a selection: how far it has moved. */
    private var dragOffset: Pair<Float, Float>? = null

    private var cleaned: Engine.CleanResult? = null
    private var cleanedFor: Doc? = null
    private var cleanGen = 0
    private var reading = false
    /** Recently cleaned documents (the exact version), so switching back needs no waiting. */
    private val recent = LinkedHashMap<String, Pair<Doc, Engine.CleanResult>>()

    private lateinit var busy: Busy
    private lateinit var bgSpinner: ProgressBar
    private lateinit var statusRow: View
    private var bgJobs = 0

    private val handler = Handler(Looper.getMainLooper())
    private val undo = ArrayDeque<Doc>()
    private var replay: Runnable? = null

    private val saveTask = Runnable { save() }
    private val cleanTask = Runnable { requestClean() }
    private val readTask = Runnable { requestRead(manual = false) }
    private val commitTask = Runnable { commitPending() }

    /** The scrollbar, with heading marks; and the outline, a panel of headings that slides in from the left. */
    private lateinit var rail: ScrollRail
    private lateinit var outline: LinearLayout
    private lateinit var outlineList: LinearLayout

    private val back = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            when {
                cards.isOpen -> cards.closeTop()
                outline.visibility == View.VISIBLE -> toggleOutline()
                rewriting != null -> cancelRewrite()
                caret != null -> { caret = null; breakNext = false; status(""); display() }
                panel.visibility == View.VISIBLE -> togglePanel()
                wordLayer.selected.isNotEmpty() -> wordLayer.selected = emptySet()
            }
            updateBack()
        }
    }

    private fun updateBack() {
        back.isEnabled = cards.isOpen || rewriting != null || caret != null || panel.visibility == View.VISIBLE ||
            outline.visibility == View.VISIBLE || wordLayer.selected.isNotEmpty()
    }

    // ======================================================================
    // setup
    // ======================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Perf.start(this, prefs.perfLog)
        Perf.firstFrame(this, "notebook")
        val startup = Perf.begin("startup", cause = null)
        engine = Engine.get(this)
        Ui.theme = prefs.theme
        val converted = Perf.part("convert_pages") { engine.store.convertPages() }
        val ids = DocIo.ids(engine.store)
        val asked = intent?.getStringExtra(HomeActivity.DOC)
        startup.put("docs", ids.size)
        val first = asked ?: prefs.lastPage?.replace("page-", "doc-")?.takeIf { it in ids } ?: ids.lastOrNull() ?: DocIo.newId(engine.store)

        paper = PaperView(this)
        cards = CardLayer(this).apply { onChange = { updateBack() } }
        onBackPressedDispatcher.addCallback(this, back)
        penFrame = PenFrame(this)
        wordLayer = OverlayView(this).apply {
            onSelection = { Perf.input("select", "n" to selected.size, mergeMs = 400); updateSelectionMenu(); updateBack() }
            onLongPress = { Perf.input("long_press"); updateSelectionMenu() }
            onTapEmpty = { x, y -> Perf.input("tap_text"); placeCaret(x, y) }
            onScroll = { dy -> Perf.input("scroll", mergeMs = 500); scroll -= dy; display() }
            onSwipe = { step -> Perf.input("swipe_docs", "step" to step); switchDoc(step) }
            onTapWord = { w -> toggleTodo(w.key) }
            onTwoFinger = { scale, dy -> twoFinger(scale, dy) }
            onDrag = { dx, dy, done -> dragSelection(dx, dy, done) }
            applyTheme(Ui.theme)
        }
        panel = SettingsPanel(this, prefs, this).apply { visibility = View.GONE }
        status = Ui.mono(this, "", 11f).apply { setPadding(Ui.dpi(context, 6f), 0, 0, 0); setSingleLine(true) }
        bgSpinner = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply { visibility = View.GONE }
        cover = BusyOverlay(this)
        rail = ScrollRail(this).apply { onScrollTo = { y -> scroll = y; display() } }
        applyScrollbar()
        docInk = DocInkView(this).apply {
            onShown = { g -> if (awaiting.isNotEmpty() && g >= awaitingUntil) { awaiting = emptyList(); awaitingUntil = 0; drawPending() } }
        }
        outlineList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outline = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dpi(context, 14f)
            setPadding(p, p, p, p)
            visibility = View.GONE
            addView(Ui.row(context,
                Ui.label(context, "Outline", 21f).apply { typeface = Ui.serif; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) },
                Icons.button(context, "close", "Close the outline") { toggleOutline() },
            ))
            addView(android.widget.ScrollView(context).apply { addView(outlineList) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        Ui.panel(outline)

        val content = FrameLayout(this).apply {
            addView(paper, FrameLayout.LayoutParams(-1, -1))
            addView(docInk, FrameLayout.LayoutParams(-1, -1))
            addView(penFrame, FrameLayout.LayoutParams(-1, -1))
            addView(wordLayer, FrameLayout.LayoutParams(-1, -1))
            addView(rail, FrameLayout.LayoutParams(-1, -1))   // takes only finger touches in its strip at the right
            val m = Ui.dpi(context, 12f)
            addView(outline, FrameLayout.LayoutParams(Ui.dpi(context, 340f), -1, Gravity.START).apply { setMargins(m, m, m, m) })
            addView(panel, FrameLayout.LayoutParams(Ui.dpi(context, 420f), -1, Gravity.END).apply { setMargins(m, m, m, m) })
            addView(cards, FrameLayout.LayoutParams(-1, -1))   // cards open over the settings panel too
            addView(cover, FrameLayout.LayoutParams(-1, -1))
        }
        val tools = toolbar()
        selectionMenu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dpi(context, 6f)
            setPadding(p, Ui.dpi(context, 2f), p, Ui.dpi(context, 2f))
            visibility = View.GONE
            isClickable = true
        }
        Ui.panel(selectionMenu)
        cards.addView(selectionMenu, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        busy = Busy(cover, tools, selectionMenu)

        root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(tools) })
            statusRow = Ui.row(context, bgSpinner, status).apply { setPadding(Ui.dpi(context, 16f), 0, Ui.dpi(context, 16f), Ui.dpi(context, 6f)); visibility = View.GONE }
            addView(statusRow)
            addView(View(context).apply { tag = Ui.Role(Ui.Kind.DIVIDER); Ui.style(this) }, LinearLayout.LayoutParams(-1, maxOf(1, Ui.dpi(context, 1f) / 2)))
            addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)

        makeCanvas(prefs.backend)
        setMode(Mode.PEN)
        updatePageLabel()
        penFrame.post { loadDoc(first) }
        engine.prepareModels(download = false) { panel.showModels(it) }
        refreshLibrary()
        if (converted > 0) status("Turned your $converted page(s) into documents. The old pages are kept as they were.")
        Perf.end(startup)
    }

    private fun toolbar() = Ui.bar(this).apply {
        setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 6f), Ui.dpi(context, 10f), Ui.dpi(context, 2f))
        addView(Ui.segment(context,
            Icons.button(context, "home", "All documents") { goHome() },
            Icons.button(context, "prev", "Previous document") { switchDoc(-1) },
            Ui.label(context, "", 15f).also { pageLabel = it; it.typeface = Ui.serif },
            Icons.button(context, "next", "Next document") { switchDoc(+1) },
            Icons.button(context, "add", "New document") { newDoc() },
        ))
        addView(Ui.dot(context))
        addView(Ui.segment(context, *listOf(Mode.PEN to ("pen" to "Write"), Mode.DOODLE to ("doodle" to "Draw"), Mode.SELECT to ("select" to "Select with the pen"))
            .map { (m, ic) -> Icons.button(context, ic.first, ic.second) { setMode(m) }.also { modeButtons[m] = it } }.toTypedArray()))
        addView(Ui.dot(context))
        viewButton = Icons.button(context, "clean", "Cleanup on/off") { toggleClean() }.also { Ui.setActive(it, true) }
        val peek = Icons.button(context, "peek", "Peek at the raw ink (hold)") {}.apply {
            setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { peeking = true; Ui.setActive(this, true); display() }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { peeking = false; Ui.setActive(this, false); display() }
                }
                true
            }
        }
        labelsButton = Icons.button(context, "labels", "Show what words say") { wordLayer.showText = !wordLayer.showText; Ui.setActive(it, wordLayer.showText); wordLayer.invalidate() }
            .also { Ui.setActive(it, true) }
        addView(Ui.segment(context, viewButton, peek, labelsButton,
            Icons.button(context, "outline", "Outline: the document's headings") { toggleOutline() }))
        addView(Ui.dot(context))
        addView(Ui.segment(context,
            Icons.button(context, "read", "Read the document now") { requestRead(manual = true) },
            Icons.button(context, "undo", "Undo") { undoLast() },
            Icons.button(context, "more", "More") { more(it) },
            Icons.button(context, "settings", "Settings") { togglePanel() },
        ))
    }

    /** The less-used actions, tucked away so the toolbar stays calm. */
    private fun more(anchor: View) {
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dpi(context, 6f)
            setPadding(p, p, p, p)
        }
        var close: () -> Unit = {}
        fun item(label: String, checked: Boolean? = null, action: () -> Unit) = list.addView(
            Ui.button(this, (if (checked == true) "✓  " else if (checked == false) "     " else "") + label) { close(); action() }
                .apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL; layoutParams = LinearLayout.LayoutParams(-1, -2) })
        // The dot sits in a full-width holder: a column sized to its content takes its width
        // from its fixed-width children only, unless every child is full width, so a bare
        // 4 dp dot squeezed the whole menu (and every item in it) down to nothing.
        fun gap() = list.addView(FrameLayout(this).apply {
            addView(Ui.dot(context).apply { layoutParams = FrameLayout.LayoutParams(Ui.dpi(context, 4f), Ui.dpi(context, 4f), Gravity.CENTER) })
        }, LinearLayout.LayoutParams(-1, Ui.dpi(this, 16f)))
        item("Tidy stray dots and crosses") { tidyMarks() }
        item("Mark: that was slow") { Perf.mark(); toast("Marked in the timing log") }
        gap()
        item("Letter segments", wordLayer.showLetters) { toggleLetters() }
        item(if (replay == null) "Replay your writing" else "Stop the replay") { toggleReplay() }
        gap()
        item("Write samples") { openSamples() }
        item("Your letters") { openLibrary() }
        item("Gesture tester") { openGestures() }
        gap()
        item("Delete this document…") {
            confirm("Delete this document?", "It goes for good once you leave it; Undo can't bring it back after that.", "Delete") { deleteDoc() }
        }
        val at = IntArray(2); anchor.getLocationInWindow(at)
        val me = IntArray(2); cards.getLocationInWindow(me)
        close = cards.popup(list, (at[0] - me[0]).toFloat() - Ui.dp(this, 180f), Ui.dp(this, 6f))
    }

    private fun makeCanvas(index: Int) {
        canvas?.release()
        penFrame.removeAllViews()
        val c = InkCanvas.backends[index.coerceIn(0, InkCanvas.backends.lastIndex)].second(this)
        c.view.setBackgroundColor(Color.TRANSPARENT)   // the paper shows through
        c.color = if (mode == Mode.DOODLE) Ui.theme.doodleInk else Ui.theme.ink
        c.strokeWidth = Ui.dp(this, prefs.strokeWidthDp)
        c.drawWithFinger = false
        c.listener = InkListener { s -> onStroke(s) }
        penFrame.addView(c.view, FrameLayout.LayoutParams(-1, -1))
        canvas = c
        c.view.post { display() }
    }

    // ======================================================================
    // what's on screen
    // ======================================================================

    /** Every stroke of the document as written, by id. */
    private fun rawStrokes(d: Doc): Map<Long, InkStroke> {
        val out = HashMap<Long, InkStroke>()
        for (item in d.items) when (item) {
            is DocWord -> item.group.strokes.forEach { out[it.id] = it }
            is DocFigure -> item.strokes.forEach { out[it.id] = it }
            is DocBox -> Unit
        }
        return out
    }

    private fun flowSettings(width: Double) = FlowSettings(
        width = width,
        xHeight = Ui.dp(this, prefs.docXhDp).toDouble(),
        lineSpacing = prefs.docLineSpacing.toDouble(),
        margin = prefs.docMargin.toDouble(),
        paragraphGap = prefs.docParagraphGap.toDouble(),
        indent = prefs.docIndent.toDouble(),
    )

    /** The size your writing is measured at, which maps to the document's letter size. */
    private fun sourceXHeight(): Double = cleaned?.target?.xHeight
        ?: doc.words.map { it.metrics.xHeight }.sorted().let { if (it.isEmpty()) Ui.dp(this, prefs.docXhDp).toDouble() else it[it.size / 2] }

    /**
     * The document laid out from its top (no scroll), kept until something it depends on
     * changes. Scrolling and dragging only move ink; writing only adds the new stroke.
     */
    private class Laid(
        val doc: Doc, val cleaned: Engine.CleanResult?, val useClean: Boolean, val settings: FlowSettings,
        val faded: Set<Long>, val theme: Theme, val letters: Boolean,
        val flow: FlowResult, val strokes: List<InkStroke>, val tops: FloatArray, val bottoms: FloatArray,
        val words: List<ShownWord>,
        /** Headings, and where each is from the document's top (px). */
        val headings: List<Pair<Float, dev.voidfemme.hand.Heading>>,
    )
    private var laid: Laid? = null
    /** The document's ink on the canvas now (without ink still waiting to join). */
    /** The document's ink, painted once and slid on scroll (the canvas only has ink in motion). */
    private lateinit var docInk: DocInkView
    private var laidOnLayer: Laid? = null
    /** Ink just added to the document, kept on the canvas where you wrote it until the layer shows it. */
    private var awaiting: List<InkStroke> = emptyList()
    private var awaitingUntil = 0
    /** A selection being dragged, drawn on the canvas where the finger has it. */
    private var dragging: List<InkStroke> = emptyList()
    private var displayPosted = false

    /** Redraws at the next frame; asking again before then costs nothing. */
    private fun display() {
        if (displayPosted) return
        displayPosted = true
        penFrame.postOnAnimation {
            displayPosted = false
            Perf.span("display", burst = true) { span -> displayNow(span) }
        }
    }

    /** Just the ink waiting to join, on top of what's shown: no layout. */
    private fun drawPending() {
        Perf.span("draw_pending", burst = true) { canvas?.setStrokes(awaiting + dragging + pending) }
    }

    private fun displayNow(span: Perf.Span?) {
        val c = canvas ?: return
        val width = c.view.width.takeIf { it > 0 }?.toDouble() ?: return
        val r = cleaned
        val useClean = showClean && !peeking && r != null
        val settings = flowSettings(width)
        val faded = rewriting?.let { ids -> doc.words.filter { it.id in ids }.flatMapTo(HashSet()) { w -> w.group.strokes.map { it.id } } }.orEmpty()
        var l = laid
        if (l == null || l.doc !== doc || l.cleaned !== r || l.useClean != useClean || l.settings != settings ||
            l.faded != faded || l.theme !== Ui.theme || l.letters != wordLayer.showLetters) {
            l = Perf.part("layout") { layOut(settings, r, useClean, faded) }
            laid = l
            span?.put("relayout", 1)
        }
        docHeight = l.flow.height.toFloat()
        val h = c.view.height.toFloat()
        scroll = scroll.coerceIn(0f, maxOf(0f, docHeight - h * 0.5f))
        paper.scroll = scroll

        // the document's ink is a painted layer: a new layout paints it again, a scroll just slides it
        val drag = dragOffset
        val dragged = if (drag != null) selectedStrokeIds() else emptySet()
        if (laidOnLayer !== l) {
            laidOnLayer = l
            val g = docInk.setContent(l.strokes, l.tops, l.bottoms, l.faded, dragged)
            if (awaitingUntil == Int.MAX_VALUE) awaitingUntil = g
        } else {
            docInk.setHidden(dragged)
            // nothing new to wait for
            if (awaitingUntil == Int.MAX_VALUE) { awaiting = emptyList(); awaitingUntil = 0 }
        }
        docInk.setScroll(scroll)
        val dy = -scroll
        dragging = if (drag == null) emptyList() else l.strokes.filter { it.id in dragged }.map { s ->
            s.withPoints(s.points.map { it.copy(x = it.x + drag.first, y = it.y + dy + drag.second) })
        }
        Perf.part("draw") { c.setStrokes(awaiting + dragging + pending) }
        span?.put("strokes", l.strokes.size)

        // where things are on screen, for writing, dragging and selecting
        val ddy = dy.toDouble()
        lastFlow = FlowResult(emptyList(), l.flow.placed.map { Placed(it.key, it.line, it.box.copy(minY = it.box.minY + ddy, maxY = it.box.maxY + ddy)) },
            l.flow.height, l.flow.boxes.mapValues { (_, b) -> b.copy(minY = b.minY + ddy, maxY = b.maxY + ddy) })
        wordLayer.words = Perf.part("overlay") { if (dy == 0f) l.words else l.words.map { it.shifted(dy) } }
        rail.update(docHeight, h, scroll, l.headings)
        if (outline.visibility == View.VISIBLE && outlineFor !== l) fillOutline()
        wordLayer.caret = lastFlow?.let { caretRect(it) }
        // to-do boxes, ticked or not, and the words of ticked items
        lastFlow?.let { f ->
            val at = f.placed.associateBy { it.key }
            fun rect(w: DocWord) = at[w.group.key]?.box?.let { b -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) }
            val todos = doc.todos()
            wordLayer.todos = todos.mapNotNull { t -> rect(t.box)?.let { it to t.checked } }
            wordLayer.struck = todos.filter { it.checked }.flatMap { t -> t.words.mapNotNull { rect(it) } }
        }
        if (caret != null && doc.find(anchorOf(caret!!)) == null) { caret = null; updateBack() }
    }

    private fun layOut(settings: FlowSettings, r: Engine.CleanResult?, useClean: Boolean, faded: Set<Long>): Laid {
        // cleaned ink where there is some (words unchanged since the last cleanup), as written elsewhere
        val shown = HashMap(rawStrokes(doc))
        val frames = HashMap(doc.rawFrames())
        if (useClean) {
            for (s in r!!.strokes) if (shown.containsKey(s.id)) shown[s.id] = s
            frames.putAll(r.frames)
        }
        val flow = Flow.place(doc.toFlow(), shown, frames, settings, sourceXHeight(), r?.target?.wordGap ?: 1.2, 0.0, doc.toBoxes())
        val strokes = themed(flow.strokes, faded)
        val tops = FloatArray(strokes.size)
        val bottoms = FloatArray(strokes.size)
        strokes.forEachIndexed { i, s ->
            var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE
            for (p in s.points) { if (p.y < a) a = p.y; if (p.y > b) b = p.y }
            tops[i] = a; bottoms[i] = b
        }
        val letters = wordLayer.showLetters
        val byId = if (letters) flow.strokes.associateBy { it.id } else emptyMap()
        val words = flow.placed.map { p ->
            val box = RectF(p.box.minX.toFloat(), p.box.minY.toFloat(), p.box.maxX.toFloat(), p.box.maxY.toFloat())
            val w = doc.wordByKey(p.key)
            if (w == null) ShownWord(p.key, -1, box, null, emptyList(), null)
            else ShownWord(p.key, p.line, box, w.text,
                // the points are only needed to draw letter segments
                if (letters) (r?.alignments?.get(p.key)?.first?.strokes?.takeIf { it.isNotEmpty() } ?: w.group.main)
                    .mapNotNull { byId[it.id] }.flatMap { s -> s.points.map { it.x to it.y } } else emptyList(),
                r?.alignments?.get(p.key)?.second)
        }
        val at = flow.placed.associateBy { it.key }
        val headings = doc.headings().mapNotNull { h -> at[h.first.group.key]?.let { p -> p.box.minY.toFloat() to h } }
        return Laid(doc, r, useClean, settings, faded, Ui.theme, letters, flow, strokes, tops, bottoms, words, headings)
    }

    /** Ink in the theme's colours (strokes keep their own colour on disk); [faded] drawn faint. */
    private fun themed(strokes: List<InkStroke>, faded: Set<Long> = emptySet()): List<InkStroke> {
        val t = Ui.theme
        return strokes.map { s ->
            var col = if (s.tags[Tags.KIND] == Tags.DOODLE) t.doodleInk else t.ink
            if (s.id in faded) col = HexColor.withAlpha(col, 0x38)
            if (s.color == col) s else InkStroke(s.points, col, s.width, s.id, s.tags)
        }
    }

    /** Two fingers: pinch resizes the writing, dragging scrolls. */
    private fun twoFinger(scale: Float, dy: Float) {
        Perf.input(if (scale != 1f) "pinch" else "scroll", mergeMs = 500)
        if (scale != 1f) prefs.docXhDp = (prefs.docXhDp * scale).coerceIn(4f, 48f)
        scroll -= dy
        display()
    }

    // ======================================================================
    // writing: ink waits where you wrote it, then joins the document
    // ======================================================================

    private fun onStroke(s: InkStroke) {
        val doodle = mode == Mode.DOODLE || (prefs.buttonDoodles && penFrame.buttonAtDown)
        Perf.input("stroke", "mode" to if (rewriting != null) "rewrite" else if (doodle) "draw" else "write",
            "pts" to s.points.size, "dur_ms" to s.durationMs, "waiting" to pending.size)
        val tagged = if (doodle) s.withPoints(s.points, s.tags + (Tags.KIND to Tags.DOODLE)) else s
        // a dot, cross or punctuation drawn onto a word (not part of something being written) joins that word
        if (rewriting == null && !doodle && (pending.isEmpty() || farFromPending(tagged)) && attachToWord(tagged)) return
        if (rewriting == null && pending.isNotEmpty() && farFromPending(tagged)) commitPending()
        pending.add(tagged)
        drawPending()
        handler.removeCallbacks(commitTask)
        // a rewrite waits for Done; ordinary writing joins the document after a short pause
        if (rewriting == null) handler.postDelayed(commitTask, if (doodle) 1400L else 900L)
    }

    /** A stroke well away from the waiting ink starts a new piece (the waiting one joins first). */
    private fun farFromPending(s: InkStroke): Boolean {
        val b = Box.of(pending.flatMap { p -> p.points.map { dev.voidfemme.hand.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return false
        val n = Box.of(s.points.map { dev.voidfemme.hand.Vec(it.x.toDouble(), it.y.toDouble()) }) ?: return false
        val X = Ui.dp(this, prefs.docXhDp) * 1.0
        val apart = maxOf(n.minX - b.maxX, b.minX - n.maxX)
        val below = n.centerY - b.centerY
        return apart > 4 * X || kotlin.math.abs(below) > 2.2 * X || (s.tags[Tags.KIND] == Tags.DOODLE) != (pending.last().tags[Tags.KIND] == Tags.DOODLE)
    }

    /** The waiting ink joins the document where it was written, sized to fit. */
    private fun commitPending() {
        handler.removeCallbacks(commitTask)
        if (pending.isEmpty() || rewriting != null || loading != null) return
        Perf.span("commit") { span -> span?.put("strokes", pending.size); commitNow() }
    }

    private fun commitNow() {
        val ink = ArrayList(pending)
        pending.clear()
        awaiting = awaiting + ink
        awaitingUntil = Int.MAX_VALUE
        // ↵ at the end of what was written: the strokes before it (if any) go in first
        val xh = sourceXHeight()
        for (n in 1..minOf(3, ink.size)) {
            val tail = ink.takeLast(n)
            if (tail.any { it.tags[Tags.KIND] == Tags.DOODLE }) break
            if (Perf.part("gesture") { Gestures.isReturn(tail, xh) }) {
                val rest = ink.dropLast(n)
                if (rest.isNotEmpty()) placeInk(rest)
                paragraphBreak()
                return
            }
        }
        placeInk(ink)
    }

    /** New ink joins the document: words after the last word (or at the caret), drawings where you drew them. */
    private fun placeInk(ink: List<InkStroke>) {
        val box = Box.of(ink.flatMap { p -> p.points.map { dev.voidfemme.hand.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return display()
        val placed = lastFlow?.placed.orEmpty()
        val X = Ui.dp(this, prefs.docXhDp).toDouble()
        val width = canvas?.view?.width?.toDouble() ?: 1000.0
        val wrap = DocWrite.wrapFor(placed, box, width)
        // keep the screen position, so the document's coordinates stay meaningful
        // only small marks (a period or a comma written after a pause): they follow a word
        val xh = sourceXHeight()
        if (doc.words.isNotEmpty() && ink.all { it.tags[Tags.KIND] != Tags.DOODLE && sizeOf(it) <= 0.6 * xh }) {
            if (!attachWhereWritten(ink)) attachAfter(ink)
            return
        }
        val items = Perf.part("capture") { Doc.capture(shiftedInk(ink, scroll), wrap) }
        Perf.current()?.put("items", items.size)
        if (items.isEmpty()) return display()
        if (items.any { it is DocWord }) {
            val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
            edit {
                doc = when {
                    c != null -> doc.insert(c, items)
                    breakNext -> doc.insert(Where.EndNewParagraph, items)
                    else -> doc.insert(Where.End, items)
                }
                if (breakNext && c != null) doc = doc.breakBefore(items.first().id)
                breakNext = false
                if (c != null) caret = Where.After(items.last().id)   // keep writing on from there
            }
        } else {
            // a drawing goes where you drew it
            val (key, before) = Perf.part("where") { DocWrite.where(placed, box, prefs.docLineSpacing * X) }
            val anchor = key?.let { k -> doc.wordByKey(k)?.id }
            val where = when {
                anchor == null && before -> Where.EndNewParagraph
                anchor == null -> Where.End
                before -> Where.Before(anchor)
                else -> Where.After(anchor)
            }
            edit { doc = doc.insert(where, items) }
        }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
    }

    // ---------- strokes added to words ----------

    private fun boxOf(s: InkStroke) = Box.of(s.points.map { dev.voidfemme.hand.Vec(it.x.toDouble(), it.y.toDouble()) })
    private fun sizeOf(s: InkStroke) = boxOf(s)?.let { maxOf(it.width, it.height) } ?: 0.0

    /**
     * From the screen into [w]'s own ink: where it's shown ([shown]) and where its ink
     * really is are both boxes, so a point keeps its place relative to the word.
     */
    private fun intoWord(s: InkStroke, w: DocWord, shown: Box, shiftX: Double = 0.0): InkStroke {
        val raw = w.group.box
        val sx = if (shown.width > 1) raw.width / shown.width else 1.0
        val sy = if (shown.height > 1) raw.height / shown.height else sx
        return InkStroke(s.points.map { p ->
            p.copy(x = (raw.minX + (p.x - shown.minX) * sx + shiftX).toFloat(), y = (raw.minY + (p.y - shown.minY) * sy).toFloat())
        }, s.color, s.width, s.id, s.tags + (NoteTags.ADDED to System.currentTimeMillis().toString()))
    }

    /** [w] with [added] in its marks, to be read again unless you've confirmed what it says. */
    private fun withAdded(w: DocWord, added: List<InkStroke>) =
        w.copy(minor = w.minor + added, text = w.text?.takeIf { it.confirmed })

    /**
     * A stroke drawn onto a word becomes part of it: the dot or cross the recognizer
     * missed, or punctuation. On the word itself it can be up to a letter and a half
     * big; just before or after it, only small (so a new word written next to it stays
     * a new word). Returns whether [s] was taken.
     */
    private fun attachToWord(s: InkStroke): Boolean {
        val flow = lastFlow ?: return false
        val b = boxOf(s) ?: return false
        val X = Ui.dp(this, prefs.docXhDp).toDouble()
        val big = maxOf(b.width, b.height)
        var best: Pair<DocWord, Box>? = null
        var bestD = Double.MAX_VALUE
        for (p in flow.placed) {
            val w = doc.wordByKey(p.key) ?: continue
            val wx = X * w.size
            val r = p.box
            if (b.centerY < r.minY - 0.4 * wx || b.centerY > r.maxY + 0.4 * wx) continue
            val inside = b.centerX in r.minX..r.maxX
            val beside = b.centerX in (r.minX - 0.6 * wx)..(r.maxX + 0.9 * wx)
            // on the word: up to a letter and a half, or a thin bar (one cross over several t's)
            val bar = b.height <= 0.35 * wx && b.width <= 3.2 * wx
            val ok = (inside && (big <= 1.6 * wx || bar)) || (beside && big <= 0.6 * wx)
            if (!ok) continue
            val d = maxOf(0.0, r.minX - b.centerX, b.centerX - r.maxX) + maxOf(0.0, r.minY - b.centerY, b.centerY - r.maxY)
            if (d < bestD) { bestD = d; best = w to r }
        }
        val (w, shown) = best ?: return attachWhereWritten(listOf(s))
        Perf.input("stroke_onto_word")
        val added = intoWord(s, w, shown)
        edit { doc = doc.update(w.id) { withAdded(it as DocWord, listOf(added)) } }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
        return true
    }

    /** Words written lately (or near the caret): where a late dot or cross most likely belongs. */
    private fun recentWords(): List<DocWord> {
        val flat = doc.paragraphs.flatMap { it.items }
        val at = caret?.let { c -> flat.indexOfFirst { it.id == anchorOf(c) } }?.takeIf { it >= 0 } ?: flat.size
        return flat.subList(maxOf(0, at - 40), minOf(flat.size, at + 20)).filterIsInstance<DocWord>()
    }

    /**
     * A dot or cross added late, where a recent word was written (its ink keeps the
     * place your pen was): it joins that word as written, wherever the word shows now.
     */
    private fun attachWhereWritten(ink: List<InkStroke>): Boolean {
        val raw = shiftedInk(ink, scroll)
        val owner = Marks.ownerOf(raw, recentWords()) ?: return false
        Perf.input("stroke_onto_word", "by" to "where_written")
        val stamp = System.currentTimeMillis().toString()
        edit { doc = doc.attachMarks(owner.id, raw.map { it.withPoints(it.points, it.tags + (NoteTags.ADDED to stamp)) }) }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
        return true
    }

    /**
     * Small marks written away from any word (a period after a pause) follow the word
     * before the caret, or the last word, at the height they were written at next to
     * the nearest line.
     */
    private fun attachAfter(ink: List<InkStroke>) {
        val flow = lastFlow ?: return display()
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        val anchor: DocWord = when (c) {
            is Where.After -> doc.find(c.id) as? DocWord
            is Where.Before -> doc.position(c.id)?.let { (p, i) -> doc.paragraphs[p].items.take(i).lastOrNull { it is DocWord } as? DocWord }
            else -> null
        } ?: doc.paragraphs.flatMap { it.items }.lastOrNull { it is DocWord } as? DocWord ?: doc.words.last()
        val shown = flow.placed.firstOrNull { it.key == anchor.group.key }?.box ?: return display()
        val b = Box.of(ink.flatMap { s -> s.points.map { dev.voidfemme.hand.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return display()
        // its height comes from the line it was written beside
        val near = flow.placed.minByOrNull { p -> maxOf(0.0, p.box.minY - b.centerY, b.centerY - p.box.maxY) }?.box ?: shown
        val dy = (shown.minY - near.minY) * (if (near.height > 1) shown.height / near.height else 1.0)
        // and it goes just after the word
        val X = Ui.dp(this, prefs.docXhDp).toDouble() * anchor.size
        val dx = shown.maxX + 0.25 * X - b.minX
        val moved = ink.map { s -> s.withPoints(s.points.map { it.copy(x = (it.x + dx).toFloat(), y = (it.y + dy).toFloat()) }) }
        val added = moved.map { intoWord(it, anchor, shown) }
        edit { doc = doc.update(anchor.id) { withAdded(it as DocWord, added) } }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
    }

    private fun anchorOf(w: Where): Long = when (w) { is Where.Before -> w.id; is Where.After -> w.id; else -> -1L }

    /** ↵: a paragraph break at the caret, or before the next words if nothing follows. */
    private fun paragraphBreak() {
        Perf.input("return")
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        val next: Long? = when (c) {
            is Where.Before -> c.id
            is Where.After -> doc.position(c.id)?.let { (p, i) -> doc.paragraphs[p].items.getOrNull(i + 1)?.id }
            else -> null
        }
        if (next != null) {
            edit { doc = doc.breakBefore(next) }
            status("↵  New paragraph")
        } else if (doc.items.isNotEmpty()) {
            breakNext = true
            status("↵  The next words start a new paragraph")
            display()
        }
    }

    /** Puts the caret in the gap nearest a tap in the text; a tap away from the text removes it. */
    private fun placeCaret(x: Float, y: Float) {
        val rows = lastFlow?.placed.orEmpty().filter { it.line >= 0 && itemIdForKey(it.key) != null }.groupBy { it.line }.values
        val X = Ui.dp(this, prefs.docXhDp)
        val row = rows.minByOrNull { r ->
            val top = r.minOf { it.box.minY }; val bottom = r.maxOf { it.box.maxY }
            if (y in top..bottom) 0.0 else minOf(kotlin.math.abs(y - top), kotlin.math.abs(y - bottom))
        }
        val far = row == null || run {
            val top = row.minOf { it.box.minY }; val bottom = row.maxOf { it.box.maxY }
            y < top - 1.5 * X || y > bottom + 1.5 * X
        }
        if (far) {
            if (caret != null) status("")
            caret = null; breakNext = false
        } else {
            val sorted = row!!.sortedBy { it.box.minX }
            val next = sorted.firstOrNull { it.box.centerX > x }
            caret = if (next != null) Where.Before(itemIdForKey(next.key)!!) else Where.After(itemIdForKey(sorted.last().key)!!)
            breakNext = false
            status("Writing goes in at the caret. Tap below the text, or Back, to stop.")
        }
        updateBack()
        display()
    }

    /** The word or drawing the flow calls [key]. */
    private fun itemIdForKey(key: String): Long? = doc.wordByKey(key)?.id
        ?: doc.items.firstOrNull { it is DocFigure && Flow.figureKey(it.strokes) == key }?.id

    /** Where the caret is on screen (an I-beam beside its word), or null. */
    private fun caretRect(flow: FlowResult): RectF? {
        val c = caret ?: return null
        val item = doc.find(anchorOf(c)) ?: return null
        val key = when (item) { is DocWord -> item.group.key; is DocFigure -> Flow.figureKey(item.strokes); else -> return null }
        val p = flow.placed.firstOrNull { it.key == key } ?: return null
        val row = flow.placed.filter { it.line == p.line }
        val top = row.minOf { it.box.minY }.toFloat()
        val bottom = row.maxOf { it.box.maxY }.toFloat()
        val X = Ui.dp(this, prefs.docXhDp)
        val x = if (c is Where.Before) p.box.minX.toFloat() - 0.35f * X else p.box.maxX.toFloat() + 0.35f * X
        return RectF(x, top, x, bottom)
    }

    private fun shiftedInk(ink: List<InkStroke>, dy: Float) = ink.map { s -> s.withPoints(s.points.map { it.copy(y = it.y + dy) }) }

    // ======================================================================
    // editing
    // ======================================================================

    /** Wraps a change to the document so it can be undone and everything downstream refreshes. */
    private fun edit(block: () -> Unit) {
        if (loading != null) return
        pushUndo()
        block()
        changed()
        display()
    }

    private fun changed() {
        // new words measured their letter height from their own ink: agree with the rest
        doc = doc.steadyMetrics()
        handler.removeCallbacks(saveTask); handler.postDelayed(saveTask, 1000)
        if (prefs.autoClean || cleaned == null) { handler.removeCallbacks(cleanTask); handler.postDelayed(cleanTask, 300) }
    }

    private fun pushUndo() {
        undo.addLast(doc)
        while (undo.size > 100) undo.removeFirst()
    }

    private fun undoLast() {
        doc = undo.removeLastOrNull() ?: return toast("Nothing to undo")
        changed()
        display()
    }

    private fun setMode(m: Mode) {
        mode = m
        wordLayer.penSelects = m == Mode.SELECT
        modeButtons.forEach { (k, b) -> Ui.setActive(b, k == m) }
        canvas?.color = if (m == Mode.DOODLE) Ui.theme.doodleInk else Ui.theme.ink
    }

    // ======================================================================
    // cleanup and reading (background)
    // ======================================================================

    private fun requestClean() {
        if (loading != null) return
        val d = doc
        recent[d.id]?.let { (rd, r) -> if (rd === d) { cleaned = r; cleanedFor = d; display(); return } }
        val gen = ++cleanGen
        val tuning = prefs.tuning
        background(+1)
        // cleanup is what you're looking at, so it goes ahead of background reading
        engine.run({ engine.clean(d, tuning, wordLayer.showLetters) }, urgent = true, name = "engine.clean") { res ->
            background(-1)
            val r = res.getOrNull() ?: return@run status("Cleanup failed: ${res.exceptionOrNull()?.message}")
            if (gen != cleanGen) return@run
            cleaned = r
            cleanedFor = d
            recent.remove(d.id); recent[d.id] = d to r
            while (recent.size > 4) recent.remove(recent.keys.first())
            panel.showTargets(r.pageTarget, r.target, r.historyPages, r.moved)
            display()
        }
    }

    /**
     * Reads the document's new words. Read (the button) runs behind the spinner; the
     * automatic read after a pause runs quietly and steps aside for anything you start.
     */
    private fun requestRead(manual: Boolean) {
        if (loading != null) { if (manual) toast("Still opening…"); return }
        if (reading) {
            if (manual) toast("Already reading…") else { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
            return
        }
        val d = doc
        val view = canvas?.view
        val area = if (view != null && view.width > 0) view.width.toFloat() to view.height.toFloat() else null
        val learn = prefs.learn
        val work = { engine.read(d, area, learn, yieldToUser = !manual, reread = manual) }
        val done = { res: Result<Engine.ReadResult> -> reading = false; onRead(res, d.id) }
        if (manual) {
            if (!busy.run(engine, "Reading words…", work, name = "engine.read", done = done)) return
        } else {
            background(+1)
            engine.run(work, name = "engine.read.auto") { res -> background(-1); done(res) }
        }
        reading = true
        status("Reading…")
    }

    private fun onRead(res: Result<Engine.ReadResult>, docId: String) {
        val r = res.getOrNull() ?: return status("Reading failed: ${res.exceptionOrNull()?.message}")
        if (docId != doc.id || loading != null) return
        if (engine.modelStatus.values.none { it == "ready" }) {
            panel.showModels(engine.modelStatus)
            return status("Recognition models aren't ready: ${engine.modelStatus}")
        }
        var d = doc
        // only words still there and still unread (you may have typed some meanwhile)
        for ((id, t) in r.texts) d = d.update(id) { item -> if (item is DocWord && item.text?.confirmed != true) item.copy(text = t) else item }
        for ((id, parts) in r.splits) if (d.find(id) != null) d = d.replace(setOf(id), parts)
        // list items read into one paragraph ("1. this 2. that") each start their own
        doc = d.splitLists()
        status("Read ${r.read} word(s)" + (if (r.unsure > 0) ", ${r.unsure} unsure (marked ?)" else "") + ", ${r.handsOff} left alone, learned ${r.learned} sample(s)" +
            (if (r.splits.isNotEmpty()) ", split ${r.splits.size} joined word(s)" else ""))
        panel.showModels(engine.modelStatus)
        refreshLibrary()
        changed()
        display()
        if (r.splits.isNotEmpty() || r.partial) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, if (r.partial) 1500 else 300) }
    }

    /** Counts automatic jobs; the small spinner shows while any are running. */
    private fun background(delta: Int) {
        bgJobs = maxOf(0, bgJobs + delta)
        bgSpinner.visibility = if (bgJobs > 0) View.VISIBLE else View.GONE
        statusRow.visibility = if (status.text.isEmpty() && bgJobs == 0) View.GONE else View.VISIBLE
    }

    private fun toggleClean() {
        showClean = !showClean
        Ui.setActive(viewButton, showClean)
        status(if (showClean) "" else "Showing your ink as written")
        display()
    }

    private fun toggleLetters() {
        wordLayer.showLetters = !wordLayer.showLetters
        recent.clear()
        requestClean()
    }

    // ======================================================================
    // selection
    // ======================================================================

    private fun isDrawing(key: String) = key.startsWith("f:") || key.startsWith("s:")

    /** The document items behind selection keys. */
    private fun selectedItems(): List<DocItem> {
        val keys = wordLayer.selected
        val byKey = HashMap<String, DocItem>()
        for (item in doc.items) when (item) {
            is DocWord -> byKey[item.group.key] = item
            is DocFigure -> byKey[Flow.figureKey(item.strokes)] = item
            is DocBox -> Unit
        }
        return doc.items.filter { item -> keys.any { byKey[it] === item } }
    }

    private fun selectedStrokeIds(): Set<Long> = selectedItems().flatMapTo(HashSet()) { item ->
        when (item) { is DocWord -> item.group.strokes.map { it.id }; is DocFigure -> item.strokes.map { it.id }; else -> emptyList() }
    }

    /**
     * The menu that floats above selected words. Rebuilt for each selection so it only
     * offers what applies.
     */
    private fun fillSelectionMenu() {
        val menu = selectionMenu
        menu.removeAllViews()
        menu.orientation = LinearLayout.HORIZONTAL
        val items = selectedItems()
        if (items.isEmpty()) return
        if (items.size == 1 && items[0] is DocFigure) return fillFigureMenu(items[0] as DocFigure)
        val words = items.filterIsInstance<DocWord>()
        menu.orientation = LinearLayout.VERTICAL
        val row1 = Ui.row(this)
        if (words.isNotEmpty()) row1.addView(Ui.button(this, "Fix text") { askText(words) }.also { Ui.setActive(it, true) })
        // a word the recognizer cut in two: glue it back
        if (words.size >= 2) row1.addView(Ui.button(this, "Join") { joinSelection(words) })
        row1.addView(Ui.button(this, "Rewrite") { startRewrite(words) })
        row1.addView(Ui.button(this, "Copy") { copySelection() })
        row1.addView(Ui.dot(this))
        row1.addView(Ui.button(this, "Smaller") { resize(items, 1 / 1.2) })
        row1.addView(Ui.button(this, "Larger") { resize(items, 1.2) })
        row1.addView(Icons.button(this, "delete", "Delete") { deleteSelection() })
        row1.addView(Icons.button(this, "close", "Done") { wordLayer.selected = emptySet() })
        menu.addView(row1)
        val row2 = Ui.row(this)
        row2.addView(Ui.button(this, "Repair") { repairSelection(rebuild = false) })
        row2.addView(Ui.button(this, "Rebuild") { repairSelection(rebuild = true) })
        if (words.any { it.repaired != null }) row2.addView(Ui.button(this, "Undo repair") { undoRepair() })
        row2.addView(Ui.dot(this))
        val first = items.first()
        val box = doc.boxOf(first.id)
        if (box != null) {
            row2.addView(Ui.button(this, "Back into the text") { unbox(box) })
            row2.addView(Ui.button(this, if (box.wrapText) "In front" else "Wrap text") {
                edit { doc = doc.update(box.id) { (it as DocBox).copy(wrapText = !box.wrapText) } }
                selectionShown = emptySet()
            })
        } else {
            val pos = doc.position(first.id)
            if (pos != null && pos.second > 0) row2.addView(Ui.button(this, "New paragraph here") { edit { doc = doc.breakBefore(first.id) } })
            if (pos != null && pos.second == 0 && pos.first > 0) row2.addView(Ui.button(this, "Join paragraphs") { edit { doc = doc.joinBefore(first.id) } })
        }
        menu.addView(row2)
    }

    /** A drawing: how words flow around it, its size, and where it lives. */
    private fun fillFigureMenu(fig: DocFigure) {
        val menu = selectionMenu
        menu.orientation = LinearLayout.VERTICAL
        fun change(f: (DocFigure) -> DocFigure) { edit { doc = doc.update(fig.id) { f(it as DocFigure) } }; selectionShown = emptySet() }
        menu.addView(Ui.label(this, "Wrap text", 15f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 6f), 0, 0) })
        val choices = listOf(Wrap.BLOCK to "Own line", Wrap.CENTER to "Centered", Wrap.LEFT to "Left", Wrap.RIGHT to "Right", Wrap.INLINE to "In line")
        menu.addView(Ui.row(this, *choices.map { (w, label) ->
            Ui.button(this, label) { change { it.copy(wrap = w) } }.also { Ui.setActive(it, w == fig.wrap) }
        }.toTypedArray()))
        val box = doc.boxOf(fig.id)
        menu.addView(Ui.row(this,
            Ui.label(this, "Size  ${(fig.scale * 100).toInt()}%", 14f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 10f), 0, Ui.dpi(context, 6f), 0) },
            Ui.button(this, "Smaller") { change { it.copy(scale = (it.scale / 1.25).coerceAtLeast(0.2)) } },
            Ui.button(this, "Larger") { change { it.copy(scale = (it.scale * 1.25).coerceAtMost(5.0)) } },
            Ui.button(this, "Reset") { change { it.copy(scale = 1.0) } },
            Ui.dot(this),
            *(if (box != null) arrayOf(Ui.button(this, "Back into the text") { unbox(box) }) else emptyArray()),
            Icons.button(this, "delete", "Delete") { deleteSelection() },
            Icons.button(this, "close", "Done") { wordLayer.selected = emptySet() },
        ))
    }

    /** Shows, hides and moves the selection menu to sit just above (or below) the selection. */
    private fun updateSelectionMenu() {
        val menu = selectionMenu
        val sel = wordLayer.words.filter { it.key in wordLayer.selected }
        if (sel.isEmpty() || rewriting != null || dragOffset != null) {
            if (menu.visibility == View.VISIBLE) menu.animate().alpha(0f).setDuration(100).withEndAction { menu.visibility = View.GONE }.start()
            if (sel.isEmpty()) selectionShown = emptySet()
            return
        }
        if (selectionShown != wordLayer.selected) { fillSelectionMenu(); selectionShown = wordLayer.selected.toSet() }
        val box = RectF(sel[0].box); for (w in sel) box.union(w.box.left, w.box.top); for (w in sel) box.union(w.box.right, w.box.bottom)
        if (menu.visibility != View.VISIBLE) { menu.alpha = 0f; menu.visibility = View.VISIBLE; menu.animate().alpha(1f).setDuration(140).start() }
        menu.post {
            val gap = Ui.dp(this, 14f)
            val above = box.top - menu.height - gap
            val y = if (above > Ui.dp(this, 8f)) above else box.bottom + gap
            cards.place(menu, (box.left + box.right) / 2 - menu.width / 2, y)
        }
    }

    private fun resize(items: List<DocItem>, by: Double) = edit {
        for (item in items) doc = doc.update(item.id) {
            when (it) {
                is DocWord -> it.copy(size = (it.size * by).coerceIn(0.3, 4.0))
                is DocFigure -> it.copy(scale = (it.scale * by).coerceIn(0.2, 5.0))
                else -> it
            }
        }
    }

    /** Drags the selection; on the drop it becomes a free block there (or the block it is moves). */
    private fun dragSelection(dx: Float, dy: Float, done: Boolean) {
        if (!done) { Perf.input("drag", mergeMs = 500); dragOffset = dx to dy; selectionMenu.visibility = View.GONE; display(); return }
        Perf.input("drop")
        dragOffset = null
        val items = selectedItems()
        val sel = wordLayer.words.filter { it.key in wordLayer.selected }
        if (items.isEmpty() || sel.isEmpty() || (dx == 0f && dy == 0f)) { display(); updateSelectionMenu(); return }
        val rect = RectF(sel[0].box); for (w in sel) { rect.union(w.box.left, w.box.top); rect.union(w.box.right, w.box.bottom) }
        val X = Ui.dp(this, prefs.docXhDp).toDouble()
        val left = prefs.docMargin * X
        val ids = items.mapTo(HashSet()) { it.id }
        val box = doc.boxOf(items.first().id)
        edit {
            doc = if (box != null && box.items.map { it.id }.toSet() == ids) doc.moveBox(box.id, box.x + dx / X, box.y + dy / X)
            else {
                // a block's first baseline sits 2 x-heights below its y; tall letters reach ~1.6 above it
                val x = ((rect.left + dx) - left) / X
                val y = ((rect.top + dy + scroll) + 1.6 * X - prefs.docMargin * X - 2.0 * X) / X
                doc.place(ids, x, y, rect.width() / X + 1.0)
            }
        }
        selectionShown = emptySet()
    }

    private fun unbox(box: DocBox) {
        val placed = lastFlow?.placed.orEmpty().filter { p -> box.items.none { item -> item is DocWord && item.group.key == p.key } }
        val r = lastFlow?.boxes?.get(box.id)
        val X = Ui.dp(this, prefs.docXhDp).toDouble()
        val (key, before) = if (r != null) DocWrite.where(placed, r, prefs.docLineSpacing * X) else (null to false)
        val anchor = key?.let { k -> doc.wordByKey(k)?.id }
        edit { doc = doc.unbox(box.id, when { anchor == null -> Where.End; before -> Where.Before(anchor); else -> Where.After(anchor) }) }
        wordLayer.selected = emptySet()
    }

    /** Dots and crosses that ended up as items of their own go back into their words. */
    private fun tidyMarks() {
        val (tidy, n) = Perf.span("tidy_marks") { doc.tidyStrayMarks() }
        if (n == 0) return toast("No stray dots or crosses found")
        wordLayer.selected = emptySet()
        edit { doc = tidy }
        status("Put $n dot(s) and cross(es) back into their words. Undo puts them back out.")
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 800) }
    }

    private fun copySelection() {
        val words = selectedItems().filterIsInstance<DocWord>()
        val text = words.joinToString(" ") { it.text?.text ?: "…" }
        if (words.none { it.text?.text != null }) return toast("Nothing readable selected (try Read first)")
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("handwriting", text))
        toast("Copied: $text")
    }

    private fun deleteSelection() {
        val ids = selectedItems().mapTo(HashSet()) { it.id }
        wordLayer.selected = emptySet()
        edit { doc = doc.remove(ids) }
    }

    // ---------- re-writing a selection ----------

    /** Fades the selected words; what you write next (anywhere) replaces them when you tap Done. */
    private fun startRewrite(words: List<DocWord>) {
        commitPending()
        rewriting = words.mapTo(HashSet()) { it.id }
        wordLayer.selected = emptySet()
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dpi(context, 8f)
            setPadding(p, Ui.dpi(context, 2f), p, Ui.dpi(context, 2f))
            addView(Ui.label(context, "Write the new words anywhere", 15f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 8f), 0, Ui.dpi(context, 8f), 0) })
            addView(Ui.button(context, "Cancel") { cancelRewrite() })
            addView(Ui.button(context, "Done") { finishRewrite() }.also { Ui.setActive(it, true) })
        }
        closeRewriteCard = cards.popup(bar, (cards.width / 2f) - Ui.dp(this, 230f), Ui.dp(this, 10f), dismissOnOutside = false)
        updateBack()
        display()
    }

    private fun finishRewrite() {
        val ids = rewriting ?: return
        val ink = ArrayList(pending)
        pending.clear()
        rewriting = null
        closeRewriteCard?.invoke(); closeRewriteCard = null
        updateBack()
        if (ink.isEmpty()) return display()
        val size = (doc.find(ids.firstOrNull { doc.find(it) != null } ?: 0L) as? DocWord)?.size ?: 1.0
        val items = Doc.capture(shiftedInk(ink, scroll)).map { if (it is DocWord) it.copy(size = size) else it }
        edit { doc = doc.replace(ids, items) }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1200) }
    }

    private fun cancelRewrite() {
        pending.clear()
        rewriting = null
        closeRewriteCard?.invoke(); closeRewriteCard = null
        updateBack()
        display()
    }

    // ---------- text, repairs ----------

    /** Which layout the outline was filled from (so it refreshes when the document changes). */
    private var outlineFor: Laid? = null

    /** Slides the outline in from the left, or back out. */
    private fun toggleOutline() {
        val shift = Ui.dp(this, 40f)
        if (outline.visibility == View.VISIBLE) {
            outline.animate().translationX(-shift).alpha(0f).setDuration(160).withEndAction { outline.visibility = View.GONE; updateBack() }.start()
        } else {
            fillOutline()
            outline.translationX = -shift; outline.alpha = 0f
            outline.visibility = View.VISIBLE
            outline.animate().translationX(0f).alpha(1f).setDuration(200).start()
            updateBack()
        }
    }

    /** The headings, indented by level; a tap scrolls there. */
    private fun fillOutline() {
        val l = laid
        outlineFor = l
        outlineList.removeAllViews()
        val hs = l?.headings.orEmpty()
        if (hs.isEmpty()) {
            outlineList.addView(Ui.muted(this, "No headings yet. Start a paragraph with # (## for a smaller one), or write a short line noticeably bigger than the rest.", 13f)
                .apply { setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 10f), 0, 0) })
            return
        }
        val h = canvas?.view?.height ?: 0
        for ((y, head) in hs) {
            outlineList.addView(Ui.button(this, head.text.ifBlank { "…" }) {
                Perf.input("outline_jump")
                scroll = (y - h * 0.12f).coerceAtLeast(0f)
                display()
            }.apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                typeface = Ui.serif
                textSize = if (head.level <= 1) 17f else 15f
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(Ui.dpi(context, 2f + 16f * (head.level - 1)), Ui.dpi(context, 2f), 0, Ui.dpi(context, 2f)) }
            })
        }
    }

    /** Back to the list of documents (the home page). */
    private fun goHome() {
        save()
        if (intent?.getBooleanExtra(HomeActivity.FROM_HOME, false) == true) finish()
        else { startActivity(Intent(this, HomeActivity::class.java)); finish() }
    }

    /** A tap on a to-do item's box ticks it (or unticks it). Returns whether [key] was a box. */
    private fun toggleTodo(key: String): Boolean {
        val t = doc.todos().firstOrNull { it.box.group.key == key } ?: return false
        Perf.input("todo", "checked" to !t.checked)
        edit { doc = doc.update(t.box.id) { (it as DocWord).copy(checked = !t.checked) } }
        return true
    }

    /**
     * Opens Fix text on the next word the reader left alone (a "?"), after word number
     * [after] (or from the top if there's none after it), scrolled into view.
     */
    private fun fixNextUnknown(after: Int) {
        val ws = doc.words
        // not read, or read without a clear fit, and not checked by you
        fun unknown(w: DocWord) = w.text?.needsLook == true
        val next = ws.drop(after + 1).firstOrNull { unknown(it) } ?: ws.take(maxOf(0, after + 1)).firstOrNull { unknown(it) }
        if (next == null) {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
            return status("No more words marked ?")
        }
        // bring it into view, a third of the way down
        lastFlow?.placed?.firstOrNull { it.key == next.group.key }?.let { p ->
            val h = canvas?.view?.height ?: 0
            if (p.box.minY < 0 || p.box.maxY > h * 0.8) { scroll += (p.box.minY - h / 3.0).toFloat(); display() }
        }
        wordLayer.selected = setOf(next.group.key)
        askText(listOf(next))
    }

    /** Glues the selected words into one (it's read again). */
    private fun joinSelection(words: List<DocWord>) {
        wordLayer.selected = emptySet()
        edit { doc = doc.join(words.mapTo(HashSet()) { it.id }) }
        status("Joined ${words.size} words into one; reading it again")
        handler.removeCallbacks(readTask); handler.postDelayed(readTask, 400)
    }

    /**
     * The card for typing what words really say, with your ink above the field. For
     * several words, they're joined first; typing several words then cuts them where
     * you lifted the pen, so this fixes a wrong split either way.
     */
    private fun askText(ws: List<DocWord>) {
        val w = ws.first()
        val ids = ws.mapTo(LinkedHashSet()) { it.id }
        val all = ws.flatMap { it.group.strokes }
        val ink = cleaned?.strokes?.associateBy { it.id }?.let { byId -> all.map { byId[it.id] ?: it } } ?: all
        val known = ws.mapNotNull { it.text?.text }.joinToString(if (ws.size > 1) " " else "")
        val field = Ui.field(this, known).apply {
            textSize = 22f
            typeface = Ui.serif
            hint = "What it says"
            setSelectAllOnFocus(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(InkPreview(context, ink).apply { background = Ui.rounded(context, HexColor.withAlpha(Ui.theme.text, 0x0c)) },
                LinearLayout.LayoutParams(-1, Ui.dpi(context, 110f)).apply { bottomMargin = Ui.dpi(context, 12f) })
            // what the recognizer offered: a tap puts it in the box
            val alts = if (ws.size == 1) w.text?.alts.orEmpty().map { it.text.trim() }.filter { it.isNotEmpty() && it != known }.distinct() else emptyList()
            if (alts.isNotEmpty()) {
                val chips = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                for (a in alts) chips.addView(Ui.button(context, a) { field.setText(a); field.setSelection(a.length) },
                    LinearLayout.LayoutParams(-2, -2).apply { rightMargin = Ui.dpi(context, 6f) })
                addView(android.widget.HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(chips) },
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dpi(context, 10f) })
            }
            addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(Ui.muted(this@NotebookActivity,
                if (ws.size > 1) "These ${ws.size} words are joined into one; type it as one word to glue them, or several to cut where you lifted the pen."
                else "Typing several words splits it where you lifted the pen.").apply { setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 8f), 0, 0) })
        }
        val ime = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        fun hideKeyboard() = ime.hideSoftInputFromWindow(field.windowToken, 0)
        // where this word is, to find the next "?" after it once this one is saved
        val position = doc.words.indexOfFirst { it.id == w.id }
        /** [next]: then the next word the reader left alone ("?"), for doing a run of them. */
        fun save(next: Boolean = false): Boolean {
            val text = field.text.toString().trim()
            if (text.isEmpty()) { toast("Type what it says"); return false }
            if (!next) hideKeyboard()
            // several words: joined into the first, then fixed as one
            val d = if (ids.size > 1) doc.join(ids) else doc
            busy.run(engine, "Saving…", { engine.correct(d, w.id, text, prefs.learn) }, name = "engine.fix_text") { res ->
                val r = res.getOrNull() ?: return@run
                if (d.id != doc.id) return@run
                r.problem?.let { return@run toast(it) }
                wordLayer.selected = emptySet()
                edit {
                    if (ids.size > 1) doc = doc.join(ids)
                    for ((id, t) in r.texts) doc = doc.update(id) { (it as? DocWord)?.copy(text = t) ?: it }
                    for ((id, parts) in r.splits) doc = doc.replace(setOf(id), parts)
                    doc = doc.splitLists()
                }
                refreshLibrary()
                if (next) fixNextUnknown(position) else hideKeyboard()
            }
            return true
        }
        val close = cards.sheet("What does it say?", body, listOf(
            CardLayer.Action("Cancel") { hideKeyboard(); true },
            CardLayer.Action("Save") { save() },
            CardLayer.Action("Save & next ?", primary = true) { save(next = true) },
        ), onCancel = { hideKeyboard() })
        field.setOnEditorActionListener { _, action, _ ->
            // the keyboard's ✓: save, and on to the next "?"
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { if (save(next = true)) close(); true } else false
        }
        field.post { field.requestFocus(); ime.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
    }

    private fun repairSelection(rebuild: Boolean) {
        val jobs = selectedItems().filterIsInstance<DocWord>().mapNotNull { w -> w.text?.text?.let { w to it } }
        if (jobs.isEmpty()) return toast("Select words that have been read (or fix their text) first")
        busy.run(engine, if (rebuild) "Rebuilding…" else "Repairing…", { jobs.mapNotNull { (w, t) -> if (rebuild) engine.rebuild(w, t) else engine.repair(w, t) } },
            name = if (rebuild) "engine.rebuild" else "engine.repair") { res ->
            val done = res.getOrNull().orEmpty()
            if (done.isEmpty()) return@run status(if (rebuild) "Couldn't rebuild: some letters aren't in your library yet" else "Nothing to repair (or the letters needed aren't in your library yet)")
            edit { for (w in done) doc = doc.update(w.id) { w } }
            wordLayer.selected = emptySet()
            status("${if (rebuild) "Rebuilt" else "Repaired"} ${done.size} word(s). Peek still shows what you wrote.")
        }
    }

    private fun undoRepair() {
        val ids = selectedItems().filterIsInstance<DocWord>().filter { it.repaired != null }.map { it.id }
        if (ids.isEmpty()) return toast("No repaired words selected")
        edit { for (id in ids) doc = doc.update(id) { (it as DocWord).copy(repaired = null) } }
        wordLayer.selected = emptySet()
    }

    // ======================================================================
    // documents
    // ======================================================================

    /** Written on the documents' own thread ([DocIo]), so saving never holds up the screen. */
    private fun save() {
        val d = doc
        if (d.id.isEmpty() || loading != null || d.id == unreadable) return
        prefs.lastPage = d.id
        DocIo.save(engine.store, d) { e -> status("Couldn't save: ${e.message}") }
    }

    private fun docIds(): List<String> = DocIo.ids(engine.store)
    private fun newDocId(): String = DocIo.newId(engine.store)

    private fun recordHistory() {
        if (loading != null) return
        val d = doc
        engine.run({ engine.recordHistory(d) }, name = "engine.history") {}
    }

    /**
     * Opens [id]: the screen is up straight away, empty, and the document is read on the
     * documents' thread (after any save still under way). Reading a big document on the
     * screen thread took seconds and was one of the "isn't responding" causes.
     */
    private fun loadDoc(id: String) {
        loading = id
        doc = Doc.empty(id)
        resetForDoc()
        pageLabel.text = " opening… "
        val cause = Perf.lastInput
        DocIo.run({
            Perf.span("load_doc", cause) { span -> DocIo.load(engine.store, id).also { span?.put("words", it.words.size) } }
        }) { res ->
            if (loading != id || isFinishing) return@run   // another document asked for meanwhile
            loading = null
            val d = res.getOrNull()
            if (d == null) {
                unreadable = id
                status("Couldn't open this document: ${res.exceptionOrNull()?.message}")
            } else {
                // letter heights each word guessed from itself, made to agree (saved soon if any changed)
                doc = d.steadyMetrics()
                if (doc !== d) { handler.removeCallbacks(saveTask); handler.postDelayed(saveTask, 1500) }
            }
            resetForDoc()
            requestClean()
            // anything written while it was opening
            if (pending.isNotEmpty()) { handler.removeCallbacks(commitTask); handler.postDelayed(commitTask, 50) }
        }
    }

    private fun openDoc(id: String) {
        commitPending()
        save(); recordHistory()
        loadDoc(id)
    }

    private fun resetForDoc() {
        laid = null
        undo.clear()
        caret = null
        breakNext = false
        cleaned = null
        cleanedFor = null
        scroll = 0f
        wordLayer.selected = emptySet()
        if (loading == null) updatePageLabel()
        display()
    }

    private fun switchDoc(step: Int) {
        val ids = docIds().ifEmpty { listOf(doc.id) }
        val i = ids.indexOf(doc.id).let { if (it < 0) ids.size else it } + step
        if (i in ids.indices) openDoc(ids[i]) else toast(if (step < 0) "First document" else "Last document (+ makes a new one)")
    }

    private fun newDoc() {
        save()
        openDoc(newDocId())
        save()
    }

    private fun deleteDoc() {
        val id = doc.id
        DocIo.delete(engine.store, id)
        val ids = docIds()
        doc = Doc.empty("")   // don't save the deleted one back
        openDoc(ids.lastOrNull() ?: newDocId())
    }

    private fun updatePageLabel() {
        val ids = docIds()
        val n = ids.indexOf(doc.id).let { if (it < 0) ids.size + 1 else it + 1 }
        pageLabel.text = " $n of ${maxOf(ids.size, n)} "
    }

    // ======================================================================
    // replay
    // ======================================================================

    /** Redraws the document in the order (and roughly the rhythm) you wrote it, at triple speed. */
    private fun toggleReplay() {
        replay?.let { handler.removeCallbacks(it); replay = null; docInk.visibility = View.VISIBLE; display(); return }
        val dy = -scroll
        val strokes = laid?.strokes.orEmpty().filter { it.points.isNotEmpty() }.sortedBy { it.points.first().timeMs }
            .map { s -> s.withPoints(s.points.map { it.copy(y = it.y + dy) }) }
        docInk.visibility = View.INVISIBLE
        if (strokes.isEmpty()) return
        val starts = LongArray(strokes.size)
        var clock = 0L
        var lastEnd: Long? = null
        strokes.forEachIndexed { i, s ->
            val t0 = s.points.first().timeMs
            if (lastEnd != null) clock += (t0 - lastEnd!!).coerceIn(0, 250)
            starts[i] = clock
            clock += s.durationMs
            lastEnd = s.points.last().timeMs
        }
        val began = System.currentTimeMillis()
        val r = object : Runnable {
            override fun run() {
                val now = (System.currentTimeMillis() - began) * 3
                val shown = ArrayList<InkStroke>()
                for (i in strokes.indices) {
                    if (starts[i] > now) break
                    val s = strokes[i]
                    val upTo = s.points.first().timeMs + (now - starts[i])
                    val pts = s.points.filter { it.timeMs <= upTo }
                    if (pts.isNotEmpty()) shown.add(s.withPoints(pts))
                }
                canvas?.setStrokes(themed(shown))
                if (now < clock) handler.postDelayed(this, 16) else { replay = null; handler.postDelayed({ docInk.visibility = View.VISIBLE; display() }, 600) }
            }
        }
        replay = r
        wordLayer.words = emptyList()
        handler.post(r)
    }

    // ======================================================================
    // settings panel host
    // ======================================================================

    private fun togglePanel() {
        val shift = Ui.dp(this, 40f)
        if (panel.visibility == View.VISIBLE) {
            panel.animate().translationX(shift).alpha(0f).setDuration(160).withEndAction { panel.visibility = View.GONE; updateBack() }.start()
        } else {
            panel.refresh(); refreshLibrary()
            panel.translationX = shift; panel.alpha = 0f
            panel.visibility = View.VISIBLE
            panel.animate().translationX(0f).alpha(1f).setDuration(200).start()
            updateBack()
        }
    }

    override fun docChanged() { applyScrollbar(); display() }

    /** The scrollbar where the settings put it (or none). */
    private fun applyScrollbar() {
        val where = prefs.scrollbar
        rail.visibility = if (where == "off") View.GONE else View.VISIBLE
        rail.onLeft = where == "left"
    }

    override fun closeSettings() { if (panel.visibility == View.VISIBLE) togglePanel() }

    override fun themeChanged() {
        laid = null
        rail.applyTheme()
        docInk.applyTheme()
        val t = Ui.theme
        paper.applyTheme(t)
        wordLayer.applyTheme(t)
        cover.applyTheme()
        Ui.restyle(root)
        canvas?.color = if (mode == Mode.DOODLE) t.doodleInk else t.ink
        display()
    }

    /** theme.conf as text: edit it, paste a whole theme in, or copy it out to share. */
    override fun editThemeText() {
        val field = Ui.field(this, Ui.theme.toConf(), monospace = true).apply {
            setSingleLine(false)
            textSize = 13f
            setHorizontallyScrolling(true)
            minLines = 10
            maxLines = 16
            gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        cards.sheet("theme.conf", field, listOf(
            CardLayer.Action("Copy") {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("theme.conf", field.text.toString()))
                toast("Copied theme.conf"); false
            },
            CardLayer.Action("Cancel"),
            CardLayer.Action("Apply", primary = true) {
                val t = Theme.fromConf(field.text.toString(), Ui.theme)
                Ui.theme = t; prefs.theme = t
                panel.refresh()
                themeChanged()
                true
            },
        ))
    }

    override fun timingLogChanged(on: Boolean) {
        Perf.enabled = on
        prefs.perfLog = on
    }

    override fun clearTimingLogs() = confirm("Delete the timing logs?", "This session's log starts over empty.", "Delete") { Perf.clear() }

    override fun openGestures() {
        startActivity(Intent(this, GestureActivity::class.java))
    }

    override fun tuningChanged() {
        recent.clear()
        handler.removeCallbacks(cleanTask)
        handler.postDelayed(cleanTask, 120)
    }

    override fun backendChanged(index: Int) = makeCanvas(index)

    override fun downloadModels() {
        busy.run(engine, "Checking recognition models…\n(the first download is about 20 MB per language)", { engine.prepareModelsNow(download = true) }) { res ->
            val st = res.getOrDefault(mapOf("error" to (res.exceptionOrNull()?.message ?: "?")))
            panel.showModels(st)
            status("Models: " + st.entries.joinToString { "${it.key} ${it.value}" })
        }
    }

    override fun exportGlyphs() {
        val dir = getExternalFilesDir(null) ?: filesDir
        busy.run(engine, "Exporting…", { engine.exportGlyphs(dir) }) { res ->
            res.getOrNull()?.let { status("Exported to ${it.parent} (glyphs.svg, library.tsv, words.tsv)") }
        }
    }

    override fun clearLibrary() = confirm("Forget every letter and word sample?", "Your averages start over from nothing. Documents aren't touched.", "Forget them") {
        busy.run(engine, "Clearing…", { engine.clearLibrary() }) { refreshLibrary() }
    }

    override fun clearHistory() = confirm("Forget your style history?", "Cleanup will pull toward this document alone until history builds up again.", "Forget it") {
        busy.run(engine, "Clearing…", { engine.clearHistory() }) { recent.clear(); requestClean() }
    }

    override fun openSamples() {
        save()
        startActivity(Intent(this, SamplesActivity::class.java))
    }

    override fun openLibrary() {
        startActivity(Intent(this, LibraryActivity::class.java))
    }

    private fun refreshLibrary() {
        engine.run({ engine.libraryStats() to engine.wordStats() }, name = "engine.library_stats") { res ->
            res.getOrNull()?.let { (l, w) -> panel.showLibrary(l, w) }
        }
    }

    // ======================================================================

    override fun onResume() {
        super.onResume()
        Perf.resumed()
        refreshLibrary()
    }

    override fun onPause() {
        super.onPause()
        commitPending()
        handler.removeCallbacks(saveTask)
        if (doc.id.isNotEmpty()) save()
        recordHistory()
        engine.flush()   // learned letters waiting to be written
        Perf.paused()
    }

    override fun onDestroy() {
        replay?.let { handler.removeCallbacks(it) }
        docInk.release()
        canvas?.release()
        super.onDestroy()
    }

    private fun status(s: String) {
        status.text = s
        statusRow.visibility = if (s.isEmpty() && bgJobs == 0) View.GONE else View.VISIBLE
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun confirm(question: String, detail: String? = null, yes: String = "Yes", action: () -> Unit) {
        cards.sheet(question, detail?.let { Ui.muted(this, it, 14f) }, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action(yes, primary = true) { action(); true },
        ))
    }
}
