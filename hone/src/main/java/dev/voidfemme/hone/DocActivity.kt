package dev.voidfemme.hone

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
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.util.TypedValueCompat
import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.corrected
import dev.voidfemme.hone.core.steadyMetrics
import dev.voidfemme.hone.core.TypedText
import dev.voidfemme.hone.core.DocBox
import dev.voidfemme.hone.core.addLayer
import dev.voidfemme.hone.core.holderOf
import dev.voidfemme.hone.core.layer
import dev.voidfemme.hone.core.layers
import dev.voidfemme.hone.core.layerIndex
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.hone.core.mergeDown
import dev.voidfemme.hone.core.newItemLayer
import dev.voidfemme.hone.core.newLayerName
import dev.voidfemme.hone.core.removeLayer
import dev.voidfemme.hone.core.renameLayer
import dev.voidfemme.hone.core.setLayerLocked
import dev.voidfemme.hone.core.setLayerVisible
import dev.voidfemme.hone.core.shiftLayer
import dev.voidfemme.hone.core.stack
import dev.voidfemme.hone.core.toBack
import dev.voidfemme.hone.core.toFront
import dev.voidfemme.hone.core.toLayer
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.JoinDrawings
import dev.voidfemme.hone.core.withJoined
import dev.voidfemme.hone.core.Tables
import dev.voidfemme.hone.core.DocTable
import dev.voidfemme.hone.core.CellAlign
import dev.voidfemme.hone.core.TableGrid
import dev.voidfemme.hone.core.inkBox
import dev.voidfemme.hone.core.DocMeta
import dev.voidfemme.hone.core.DocItem
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.DocWrite
import dev.voidfemme.hone.core.apparatus.Calipers
import dev.voidfemme.hone.core.apparatus.LengthUnit
import dev.voidfemme.hone.core.Flow
import dev.voidfemme.hone.core.Dashes
import dev.voidfemme.hone.core.Gestures
import dev.voidfemme.hone.core.HeldWords
import dev.voidfemme.hone.core.QuoteMarks
import dev.voidfemme.hone.core.vecs
import dev.voidfemme.hone.core.Marks
import dev.voidfemme.hone.core.attachMarks
import dev.voidfemme.hone.core.tidyStrayMarks
import dev.voidfemme.hone.core.todos
import dev.voidfemme.hone.core.headings
import dev.voidfemme.hone.core.FlowResult
import dev.voidfemme.hone.core.FlowCache
import dev.voidfemme.hone.core.FlowSettings
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Placed
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.Where
import dev.voidfemme.hone.core.Wrap
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.Styling
import dev.voidfemme.hone.core.Underlines
import dev.voidfemme.hone.core.tagsToStyles
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.WordText
import dev.voidfemme.hone.core.toSvg
import dev.voidfemme.hone.core.Layers
import dev.voidfemme.hone.core.newItemLayer
import dev.voidfemme.hone.core.withDrawingLayer
import dev.voidfemme.hone.core.isEditable
import dev.voidfemme.hone.core.withoutHidden
import dev.voidfemme.hone.core.textWritable
import dev.voidfemme.hone.core.untouchableKeys
import dev.voidfemme.hone.core.touchable
import dev.voidfemme.hone.core.inDrawOrder
import dev.voidfemme.hone.core.changesLocked
import dev.voidfemme.hone.core.withSplit
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.hone.core.DocFrame
import dev.voidfemme.hone.core.PageFlow
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.PagedResult
import dev.voidfemme.hone.core.addFrame
import dev.voidfemme.hone.core.fixFrames
import dev.voidfemme.hone.core.frameItems
import dev.voidfemme.hone.core.frameOf
import dev.voidfemme.hone.core.inReadingOrder
import dev.voidfemme.hone.core.moveBoxTo
import dev.voidfemme.hone.core.moveFrame
import dev.voidfemme.hone.core.resizeFrame
import dev.voidfemme.hone.core.toFlowing
import dev.voidfemme.hone.core.toNewFrame
import dev.voidfemme.hone.core.toPageLayout
import dev.voidfemme.hone.core.toMarkdown
import dev.voidfemme.hone.core.toPlainTextWithTags
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.DocTags
import dev.voidfemme.hone.core.Lists
import dev.voidfemme.hone.core.MAX_INDENT
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.Typing
import dev.voidfemme.hone.core.isMade
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.Conf
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.ControlMath
import dev.voidfemme.hone.core.DocControl
import dev.voidfemme.hone.core.PageValues
import dev.voidfemme.hone.core.ValueSpec
import dev.voidfemme.hone.core.control
import dev.voidfemme.hone.core.controlMovable
import dev.voidfemme.hone.core.layerOfControl
import dev.voidfemme.hone.core.moveControl
import dev.voidfemme.hone.core.removeControl
import dev.voidfemme.hone.core.shownControls
import dev.voidfemme.hone.core.updateControl
import dev.voidfemme.hone.core.value
import dev.voidfemme.hone.core.withControl
import dev.voidfemme.hone.core.withValue
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkListener
import dev.voidfemme.ink.InkStroke

/**
 * Hone's document screen: a word processor for your handwriting. Each document is paragraphs of
 * your words, flowing to the screen's width; write anywhere and the ink joins the flow
 * where you wrote it. Your ink is kept as you wrote it; cleanup, sizes and repairs are
 * views over it you can change or turn off.
 *
 * Pen writes. Fingers never write: tap or drag to select, drag a selection to place it
 * anywhere, two fingers to scroll and pinch the writing bigger or smaller.
 */
class DocActivity : ComponentActivity() {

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
    private lateinit var pageGuard: PalmGuard
    private lateinit var paper: PaperView
    private lateinit var root: LinearLayout

    /** The apparatus tutorial's band, over the practice page only (null elsewhere). */
    private var tutorial: TutorialStrip? = null
    private lateinit var cover: BusyOverlay
    private lateinit var wordLayer: OverlayView
    /** The Hone apparatus over the whole screen: folded in the tray, the instrument on the page, or the cursor. */
    private lateinit var apparatus: ApparatusLayer
    /** The chained pivots (dot and triangle pieces from the tray's well), just under the apparatus. */
    private lateinit var pivots: PivotLayer
    /** "3 of 12": shown in the page key's strip. */
    private lateinit var pageLabel: TextView
    /** The tray under the page: the apparatus's slot and the keys (see [trayRows]). */
    private lateinit var tray: TrayView
    /** The band above the tray: a pressed key's strip, the selection's, the cursor's, or a task's. */
    private lateinit var strip: StripHost
    /** The key whose strip is open, if any. */
    private var openKey: String? = null
    /** A settings file open as a page (hone.conf, theme.conf, pages.conf), over the document. */
    private var confPage: View? = null
    private var confBar: View? = null
    /** Sliders, switches and the like placed on the page (over the words, under the scrollbar). */
    private lateinit var controlLayer: ControlLayer
    /** The picked-up control's strip. */
    private var controlBar: View? = null
    /** While a control is used or moved: the document before, for Undo once it's let go. */
    private var controlBefore: Doc? = null
    /** Page values set by a slider still being dragged (they go into the document when it's let go). */
    private val draggedValues = HashMap<String, String>()
    private var confField: EditText? = null
    /** The recognition models' state, for the more strip. */
    private var modelStatus: Map<String, String> = emptyMap()

    /** Floating menus and cards (the selection menu, Fix text, confirmations). */
    private lateinit var cards: CardLayer
    private lateinit var selectionMenu: LinearLayout
    /** The selection menu as the strip shows it: one band, scrolling sideways when it's wide. */
    private lateinit var selectionStrip: View
    private var selectionShown: Set<String> = emptySet()
    /** The selection menu shows Format's choices instead of the usual ones. */
    private var formatOpen = false
    /** The selection menu is showing the list of layers to send the selection to. */
    private var layerPickOpen = false
    /**
     * The layer new drawings (and words written while Text is locked) go in, when it can
     * take them; otherwise the top layer that can ([newItemLayer]). The layer panel sets it.
     * UI state, not in the document.
     */
    private var activeLayer = dev.voidfemme.hone.core.Layers.DRAWINGS

    /** Ink copied (by paragraph), for pasting; whether it began at a paragraph's start; how many words. */
    private class InkClip(val paragraphs: List<List<DocItem>>, val startsParagraph: Boolean, val words: Int)

    private var mode = Mode.PEN
    private var showClean = true
    private var peeking = false

    /** How far the document is scrolled, and how tall it is, px. */
    private var scroll = 0f
    private var docHeight = 0f
    /** The layout on screen now: where every word and drawing landed. */
    private var lastFlow: FlowResult? = null
    /** [lastFlow] without what's on locked or hidden layers: where the pen looks for words, lines and cells to write into. */
    private var touchFlow: FlowResult? = null
    private var untouchable: Set<String> = emptySet()
    private var untouchableFor: Doc? = null
    private var shownDocCache: Doc? = null
    private var shownDocFor: Doc? = null

    /** Where something new goes now: [activeLayer] if it's usable, else the top usable layer (null: place() adds one). */
    private fun newBlockLayer(): Int? = doc.newItemLayer(activeLayer)

    /** The document as shown: without its hidden layers (the same document when none is hidden). */
    private fun shownDoc(): Doc {
        if (shownDocFor !== doc) { shownDocFor = doc; shownDocCache = doc.withoutHidden() }
        return shownDocCache ?: doc
    }

    /** Where new words go in, if you've put the caret somewhere; otherwise after the last word. */
    private var caret: Where? = null
    /** You drew ↵ where nothing follows yet: the next words start a new paragraph. */
    /**
     * Returns written with nothing after them yet: the next words start a new paragraph,
     * with one empty line above it for each return past the first.
     */
    private var returns = 0

    /** Ink written since the last pause, still where you wrote it (screen coordinates). */
    private val pending = ArrayList<InkStroke>()
    /**
     * Writing already finished (each piece ended by a short pause), held on screen where
     * you wrote it until its dots and crosses are in: the oldest piece goes in once more
     * than Prefs.holdWords wait, all of them after a longer pause ([HeldWords]).
     */
    private val held = ArrayList<MutableList<InkStroke>>()
    private fun heldInk(): List<InkStroke> = if (held.isEmpty()) emptyList() else held.flatten()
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
    private var bgJobs = 0

    private val handler = Handler(Looper.getMainLooper())
    private val undo = ArrayDeque<Doc>()
    private var replay: Runnable? = null

    private val saveTask = Runnable { save() }
    private val cleanTask = Runnable { requestClean() }
    private val readTask = Runnable { requestRead(manual = false) }
    private lateinit var tagsDrawer: TagsDrawer
    /** How far a finger has pulled down past the top of the page, in this gesture (px). */
    private var tagPull = 0f
    /** The meta the drawer shows now (it's redrawn when the document's changes, whoever changed it). */
    private var tagsShown: DocMeta? = null
    private val commitTask = Runnable { commitPending() }
    private val settleTask = Runnable { settlePending() }

    /** The scrollbar, with heading marks; and the outline, a panel of headings that slides in from the left. */
    private lateinit var rail: ScrollRail
    private lateinit var outline: LinearLayout
    private lateinit var outlineList: LinearLayout

    private val back = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            when {
                cards.isOpen -> cards.closeTop()
                ::controlLayer.isInitialized && controlLayer.selected != null -> dropControl()
                confPage != null -> closeConf()
                openKey != null -> closeKey()
                findOpen -> closeFind()
                typeBar != null -> closeTypeBar()
                tableBar != null -> endTableEdit()
                outline.visibility == View.VISIBLE -> toggleOutline()
                rewriting != null -> cancelRewrite()
                caret != null -> { putInWriting(); caret = null; returns = 0; status(""); display() }
                // after following a link: back to where you were
                trail.isNotEmpty() && wordLayer.selected.isEmpty() -> followBack()
                wordLayer.selected.isNotEmpty() -> wordLayer.selected = emptySet()
            }
            updateBack()
        }
    }

    private fun updateBack() {
        back.isEnabled = cards.isOpen || confPage != null || (::controlLayer.isInitialized && controlLayer.selected != null) || openKey != null || findOpen || typeBar != null || tableBar != null ||
            rewriting != null || caret != null || trail.isNotEmpty() || outline.visibility == View.VISIBLE || wordLayer.selected.isNotEmpty()
        syncTray()
        syncCursorStrip()
        markKeys()
    }

    // ======================================================================
    // setup
    // ======================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        // hone.conf, if you edited it outside the app, wins over what was stored
        HoneConf.load(filesDir, prefs)
        Perf.start(this, prefs.perfLog)
        Perf.firstFrame(this, "doc")
        val startup = Perf.begin("startup", cause = null)
        engine = Engine.get(this)
        // the Hone notes are made the first time (a moment, in a typeface), then the screen starts again
        if (HoneNotes.pending(prefs, engine.store)) {
            Ui.theme = prefs.theme
            Ui.prepare(this)
            setContentView(TextView(this).apply {
                text = "setting up the Hone notes…"; gravity = Gravity.CENTER; textSize = 18f
                setTextColor(Ui.theme.text); setBackgroundColor(Ui.theme.page)
            })
            makingNotes = true
            HoneNotes.seed(this, engine, prefs) { if (!isFinishing) recreate() }
            return
        }
        // the return marks you drew on the Samples page, for telling your returns apart
        engine.run({ engine.loadReturns() }, name = "engine.returns") {}
        Ui.theme = prefs.theme
        Ui.prepare(this)
        val converted = Perf.part("convert_pages") { engine.store.convertPages() }
        val ids = DocIo.ids(engine.store)
        val asked = intent?.getStringExtra(DOC)
        startup.put("docs", ids.size)
        // once the app is up: files still in the other form (see compress-files) change over
        android.os.Handler(mainLooper).postDelayed({ DocIo.repack(engine.store) }, 8000)
        // the app opens on the root document (the index of the wiki), every time
        val first = asked ?: rootId(ids)

        paper = PaperView(this)
        // another card or menu opening puts the selection menu away; it comes back when that closes
        cards = CardLayer(this).apply { onChange = { updateBack(); if (::selectionMenu.isInitialized) updateSelectionMenu() } }
        onBackPressedDispatcher.addCallback(this, back)
        penFrame = PenFrame(this)
        wordLayer = OverlayView(this).apply {
            onSelection = { if (selected.isNotEmpty()) putInWriting(); Perf.input("select", "n" to selected.size, mergeMs = 400); updateSelectionMenu(); updateBack() }
            onLongPress = { Perf.input("long_press"); updateSelectionMenu() }
            onTapEmpty = { x, y -> putInWriting(); if (!tapTable(x, y)) { Perf.input("tap_text"); placeCaret(x, y); apparatus.pageTookCaret() } }
            onCaretDrag = { x, y, done -> dropCaret(x, y, done) }
            onCaretTap = { x, y -> caretMenu(x, y) }
            onScroll = { dy -> Perf.input("scroll", mergeMs = 500); userScroll(dy) }
            onScrollEnd = { endTagPull() }
            onSwipe = { step -> Perf.input("swipe_docs", "step" to step); switchDoc(step) }
            onTapWord = { w -> putInWriting(); tapLink(w.key) || toggleTodo(w.key) || tapTypedText(w.key) }
            onTwoFinger = { scale, dy, fx, fy -> twoFinger(scale, dy, fx, fy) }
            onTwoFingerEnd = { pinchDone() }
            onTouchStart = { touchStartScroll = scroll }
            onTouchCancelled = { touchCalledOff() }
            pageMoves = PageMoves.of(prefs.pageMoves) ?: PageMoves.FREE
            onDrag = { dx, dy, done -> dragSelection(dx, dy, done) }
            onTableDrag = { id, dx, dy, done -> dragTable(id, dx, dy, done) }
            onTableHandle = { id -> tapHandle(id) }
            applyTheme(Ui.theme)
        }
        controlLayer = pageControls()
        pageLabel = Ui.label(this, "", 15f).apply { typeface = Ui.serif; minWidth = Ui.dpi(context, 64f); gravity = Gravity.CENTER }
        strip = StripHost(this).apply { onChange = { markKeys() } }
        cover = BusyOverlay(this)
        rail = ScrollRail(this).apply { onScrollTo = { y -> scroll = y; display() } }
        applyScrollbar()
        figureWords = FigureWords(this)
        docInk = DocInkView(this).apply {
            imagesDir = engine.store.imageFile("x").parentFile
            onShown = { g -> if (awaiting.isNotEmpty() && g >= awaitingUntil) { awaiting = emptyList(); awaitingUntil = 0; drawPending() } }
        }
        outlineList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outline = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dpi(context, 14f)
            setPadding(p, p, p, p)
            visibility = View.GONE
            addView(Ui.row(context,
                Ui.title(context, "Outline", 24f).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) },
                Icons.button(context, "close", "Close the outline") { toggleOutline() },
            ))
            addView(android.widget.ScrollView(context).apply { addView(outlineList) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        Ui.panel(outline)

        tagsDrawer = TagsDrawer(this).apply {
            onWritten = { writeTags(it) }
            onChip = { editTag(it) }
            onType = { typeTag() }
        }
        content = FrameLayout(this).apply {
            // the page's layers, inside a guard that keeps a resting palm off them while the pen is near
            pageGuard = PalmGuard(context).apply {
                guarding = prefs.palmGuard
                palmMm = prefs.palmMm
                // the pen near: a page still coasting from a swipe stops, so it holds still to be written on
                onPen = { wordLayer.stopFling() }
                // a hand on the apparatus: another finger landing on the page doesn't slide it
                holdFingers = { (::apparatus.isInitialized && apparatus.inHand) || (::pivots.isInitialized && pivots.inHand) }
                addView(paper, FrameLayout.LayoutParams(-1, -1))
                addView(docInk, FrameLayout.LayoutParams(-1, -1))
                addView(figureWords, FrameLayout.LayoutParams(-1, -1))   // over the ink, under everything that is touched
                addView(penFrame, FrameLayout.LayoutParams(-1, -1))
                addView(wordLayer, FrameLayout.LayoutParams(-1, -1))
                addView(controlLayer, FrameLayout.LayoutParams(-1, -1))   // takes only touches on a control
                addView(rail, FrameLayout.LayoutParams(-1, -1))   // takes only finger touches in its strip at the right
            }
            addView(pageGuard, FrameLayout.LayoutParams(-1, -1))
            addView(tagsDrawer, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))   // pulls down over the top of the page
            // the outline and the strip rise from the tray, along the bottom edge of the page
            addView(outline, FrameLayout.LayoutParams(-1, Ui.dpi(context, 320f), Gravity.BOTTOM))
            addView(strip, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            addView(cards, FrameLayout.LayoutParams(-1, -1))
            addView(cover, FrameLayout.LayoutParams(-1, -1))
        }
        selectionMenu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 2f), Ui.dpi(context, 6f), Ui.dpi(context, 2f))
            isClickable = true
        }
        selectionStrip = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(selectionMenu) }
        tray = TrayView(this, Ui.dpi(this, ApparatusLayer.traySizeDp(this)), trayRows())
        busy = Busy(cover, tray, selectionMenu)

        // while writing: the page, the apparatus and its tray. Nothing else.
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
            // a heavy rule: the tray is ruled off the page, like the margin of a printed sheet
            addView(Ui.rule(context, heavy = true))
            addView(tray, LinearLayout.LayoutParams(-1, -2))
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                // the keyboard lifts the page and the tray (the window doesn't resize itself)
                v.setPadding(i.left, i.top, i.right, maxOf(i.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom))
                keyboardUp = insets.getInsets(WindowInsets.Type.ime()).bottom > i.bottom
                fitTutorial()
                WindowInsets.CONSUMED
            }
        }
        apparatus = apparatusLayer()
        pivots = pivotLayer()
        // the apparatus lies over everything (page and bars), so it can be carried from the tray onto the page;
        // the chained pivots lie just under it, over the page and the tray, for the same reason
        setContentView(FrameLayout(this).apply {
            addView(root, FrameLayout.LayoutParams(-1, -1))
            addView(pivots, FrameLayout.LayoutParams(-1, -1))
            addView(apparatus, FrameLayout.LayoutParams(-1, -1))
        })

        makeCanvas(prefs.backend)
        setMode(Mode.PEN)
        updatePageLabel()
        // opened at a word (a letter's "Open in document" on the Letters page)
        intent?.getLongExtra(WORD, -1L)?.takeIf { it >= 0 && asked != null }?.let { jumpTo = it }
        penFrame.post { loadDoc(first) }
        engine.prepareModels(download = false) { modelStatus = it }
        refreshLibrary()
        if (converted > 0) status("Turned your $converted page(s) into documents. The old pages are kept as they were.")
        Perf.end(startup)
    }

    // ======================================================================
    // the tray: the only chrome while you write
    // ======================================================================

    /**
     * The keys, in four groups of three, two groups to a row (the upright tablet's layout):
     *
     *   write  ink · type · draw        shape  head · list · table     tool  snap
     *   find   look · link · tags       book   page · undo · more
     *
     * write and shape are what you reach for while writing, so they sit on the top row,
     * nearest the page; find and book are for getting around. Each group keeps one job.
     * Ink and draw are the pen's modes; the rest open a strip above the tray (undo just undoes).
     */
    private fun trayRows(): List<List<TrayGroup>> {
        fun k(id: String, word: String, icon: String, name: String) = TrayKey(id, word, icon, name) { tapKey(id) }
        return listOf(
            listOf(
                TrayGroup("write", listOf(
                    k("ink", "ink", "pen", "Write with the pen (tap again: select, how ink shows, read now)"),
                    k("type", "type", "type", "Type: plain sans by default, or in your hand (the font key beside the field)"),
                    k("draw", "draw", "doodle", "Draw (tap again: colours, pictures)"),
                )),
                TrayGroup("shape", listOf(
                    k("head", "head", "head", "Headings and quotes, for the cursor's paragraph or the selection"),
                    k("list", "list", "list", "Lists and indents"),
                    k("table", "table", "table", "Tables and grid mode"),
                )),
                TrayGroup("tool", listOf(
                    k("snap", "snap", "snap", "Snapping: things settle on crossings and lines, and turn in steps. Tap to turn it off or on"),
                )),
            ),
            listOf(
                TrayGroup("find", listOf(
                    k("look", "look", "search", "Search your documents, find in this one, the outline"),
                    k("link", "link", "link", "Links: the index, back, links to here"),
                    k("tags", "tags", "tag", "Tags (or pull the page down)"),
                )),
                TrayGroup("book", listOf(
                    k("page", "page", "page", "This document: the others, a new one, details, paper, export"),
                    k("undo", "undo", "undo", "Undo"),
                    k("more", "more", "more", "Settings, your letters, analysis, the Hone notes"),
                )),
            ),
        )
    }

    private val keyIds = listOf("ink", "type", "draw", "head", "list", "table", "look", "link", "tags", "page", "undo", "more", "snap")

    /** A key in the tray was pressed. */
    private fun tapKey(id: String) {
        // the switch changes nothing else: what is open or being written stays as it is
        if (id == "snap") return toggleSnapping()
        putInWriting()
        when (id) {
            // the pen's modes: the first tap switches, the next opens the mode's strip
            "ink" -> if (mode == Mode.PEN || mode == Mode.SELECT) toggleKey("ink") else { setMode(Mode.PEN); closeKey() }
            "draw" -> if (mode == Mode.DOODLE) toggleKey("draw") else { setMode(Mode.DOODLE); closeKey() }
            "type" -> { closeKey(); if (typeBar != null) closeTypeBar() else typeButton() }
            "tags" -> { closeKey(); scroll = 0f; display(); tagsDrawer.toggle(); handler.postDelayed({ markKeys() }, 350) }
            "undo" -> undoLast()
            else -> toggleKey(id)
        }
        markKeys()
    }

    /** The one switch for everything that settles or steps by itself (voidfemme, 12/22), on the tray's snap key. */
    private fun toggleSnapping() {
        prefs.snapping = !prefs.snapping
        showSnapping()
        status(if (prefs.snapping) "Snapping is on: things settle on crossings and lines, and turn in steps" else "Snapping is off: everything goes exactly where you put it")
    }

    private fun showSnapping() {
        if (::apparatus.isInitialized) { apparatus.engine.snapping = prefs.snapping; apparatus.wake() }
        if (::pivots.isInitialized) pivots.chain.ringClicks = prefs.snapping
        markKeys()
        tutorial?.poll()
    }

    private fun toggleKey(id: String) = if (openKey == id) closeKey() else openKeyStrip(id)

    private fun openKeyStrip(id: String) {
        openKey = id
        strip.put(StripHost.Slot.KEY, keyStrip(id))
        updateBack()
    }

    private fun closeKey() {
        if (openKey == null) return
        openKey = null
        strip.put(StripHost.Slot.KEY, null)
        updateBack()
    }

    /** The open strip again, after something it shows changed. */
    private fun refreshKey() { openKey?.let { strip.put(StripHost.Slot.KEY, keyStrip(it)) }; markKeys() }

    /** Red on the keys that are active: the pen's mode, an open strip, an open task. Nothing else is red. */
    private fun markKeys() {
        if (!::tray.isInitialized) return
        val shown = if (strip.showing == StripHost.Slot.KEY) openKey else null
        for (id in keyIds) tray.setActive(id, when (id) {
            "ink" -> mode == Mode.PEN || mode == Mode.SELECT || shown == id
            "draw" -> mode == Mode.DOODLE || shown == id
            "type" -> typeBar != null
            "snap" -> prefs.snapping
            "tags" -> tagsDrawer.openness > 0.5f
            "look" -> findOpen || outline.visibility == View.VISIBLE || shown == id
            "table" -> tableBar != null || shown == id
            "more" -> confPage != null || shown == id
            else -> shown == id
        })
    }

    private fun key(label: String, active: Boolean = false, act: () -> Unit) =
        Ui.button(this, label) { act() }.also { if (active) Ui.setActive(it, true) }

    private fun iconKey(icon: String, name: String, act: () -> Unit) = Icons.button(this, icon, name) { act() }

    /** The paragraphs a shape key acts on: the selection's, or else the cursor's (or the last). */
    private fun shapeTarget(): Set<Long> {
        val sel = selectedItems().mapTo(LinkedHashSet()) { it.id }
        if (sel.isNotEmpty()) return sel
        val p = cursorParagraph() ?: return emptySet()
        return doc.paragraphs[p].items.mapTo(LinkedHashSet()) { it.id }
    }

    /** What a key's strip holds. Each starts with the key's word, so you can see which one is open. */
    private fun keyStrip(id: String): View {
        val c = this
        fun lines(vararg rows: List<View>) = StripHost.lines(c, id, *rows)
        return when (id) {
            "ink" -> lines(
                listOf(
                    key("write", mode == Mode.PEN) { setMode(Mode.PEN); refreshKey() },
                    key("select", mode == Mode.SELECT) { setMode(Mode.SELECT); refreshKey() },
                    key("select all") { selectAll() },
                    key("few words", writeStrip != null) { toggleStrip(); refreshKey() },
                    Ui.dot(c),
                    key("read now") { requestRead(manual = true) },
                    key(if (replay == null) "replay" else "stop replay", replay != null) { toggleReplay(); refreshKey() },
                ),
                // how the ink shows: each is red while on
                listOf(
                    key("clean", showClean) { toggleClean(); refreshKey() },
                    peekKey(),
                    key("words", wordLayer.showText) { wordLayer.showText = !wordLayer.showText; wordLayer.invalidate(); refreshKey() },
                    key("letters", wordLayer.showLetters) { toggleLetters(); refreshKey() },
                ),
            )
            "draw" -> lines(
                INK_COLOURS.map { (col, name) ->
                    key(if (col == null) "theme" else "●", prefs.drawInk == col) {
                        prefs.drawInk = col
                        canvas?.color = penColour(mode)
                        apparatus.inkColour = penColour(Mode.DOODLE)
                        refreshKey()
                    }.apply { if (col != null) setTextColor(HexColor.withAlpha(col, 0xff)); contentDescription = "Draw in ${name.lowercase()}" }
                } + listOf(Ui.dot(c), key("picture…") { closeKey(); pickPicture() }, key("tidy stray dots") { tidyMarks() },
                    Ui.dot(c), key("layers…") { closeKey(); showLayers() }),
                // controls: tap one to put it at the cursor, or drag it up onto the page
                listOf<View>(Ui.muted(c, "place", 13f).apply { setPadding(0, 0, Ui.dpi(c, 8f), 0) }) +
                    ControlKit.pieces(c, { kind -> closeKey(); placeControl(kind, null, null) }, { kind, x, y, done, cancelled -> carryControl(kind, x, y, done, cancelled) }),
            )
            "head" -> {
                val ids = shapeTarget()
                val paras = doc.paragraphsOf(ids)
                val levels = paras.map { p -> doc.headingMark(p)?.level ?: 0 }.toSet()
                val quoted = paras.isNotEmpty() && paras.all { p -> p.items.filterIsInstance<DocWord>().all { it.style.quote } }
                lines(listOf(1 to "h1", 2 to "h2", 3 to "h3", 0 to "text").map { (level, label) ->
                    key(label, paras.isNotEmpty() && levels == setOf(level)) {
                        if (ids.isEmpty()) return@key status("Nothing to shape yet: write something, or put the cursor in a paragraph")
                        Perf.input("format", "what" to "heading$level")
                        edit { for (p in doc.paragraphsOf(ids)) doc = doc.withHeading(p, level) }
                        refreshKey(); refillMenu()
                    }
                } + listOf(Ui.dot(c), key("quote", quoted) {
                    val all = doc.paragraphsOf(ids).flatMap { p -> p.items.filterIsInstance<DocWord>().map { it.id } }.toSet()
                    if (all.isEmpty()) return@key
                    edit { doc = doc.styled(all) { it.copy(quote = !quoted) } }
                    refreshKey(); refillMenu()
                }, Ui.dot(c), key("outline", outline.visibility == View.VISIBLE) { toggleOutline(); refreshKey() }))
            }
            "list" -> {
                val ids = shapeTarget()
                val kinds = doc.paragraphsOf(ids).map { Lists.markerOf(it)?.second?.kind }.toSet()
                fun indent(by: Int) {
                    val ps = ids.mapNotNull { doc.position(it)?.first }.toSet()
                    if (ps.isEmpty()) return
                    edit { for (i in ps) doc = doc.withIndent(i, by) }
                    refillMenu()
                }
                lines(listOf(
                    key("• bullets", kinds == setOf(Lists.Kind.BULLET)) { setList(ids, Lists.Kind.BULLET); handler.postDelayed({ refreshKey() }, 400) },
                    key("1. numbers", kinds == setOf(Lists.Kind.NUMBER)) { setList(ids, Lists.Kind.NUMBER); handler.postDelayed({ refreshKey() }, 400) },
                    Ui.dot(c),
                    iconKey("tabout", "Indent less") { indent(-1) },
                    iconKey("tabin", "Indent more") { indent(+1) },
                ))
            }
            "table" -> lines(listOf(
                key("grid", prefs.gridMode) { setGrid(!prefs.gridMode); refreshKey() },
            ) + (doc.tables.firstNotNullOfOrNull { t -> caretCell(t.id)?.let { t.id to it } }?.let { (id, cell) ->
                listOf(key("this table…") { closeKey(); showTableMenu(id, cell); display() })
            } ?: emptyList()) + listOf(
                Ui.muted(c, "draw a table's lines; it glows: tap it to make it a table", 13f).apply { setPadding(Ui.dpi(c, 10f), 0, Ui.dpi(c, 10f), 0) },
            ))
            "look" -> lines(listOf(
                key("documents…") { closeKey(); searchDocs() },
                key("in this page") { closeKey(); openFind() },
                key("outline", outline.visibility == View.VISIBLE) { toggleOutline(); refreshKey() },
            ))
            "link" -> {
                val words = selectedItems().filterIsInstance<DocWord>()
                lines(listOf(
                    iconKey("home", "The index") { closeKey(); goHome() },
                    key("back") { closeKey(); if (trail.isEmpty()) status("Nowhere to go back to") else followBack() }.also { Ui.enable(it, trail.isNotEmpty()) },
                    key("links here…") { closeKey(); showBacklinks() },
                ) + (if (words.isNotEmpty()) listOf(Ui.dot(c), key("link the selection…") { closeKey(); askLink(words.mapTo(LinkedHashSet()) { it.id }) }) else emptyList()))
            }
            "page" -> {
                updatePageLabel()
                lines(
                    listOf(
                        iconKey("prev", "Previous document") { switchDoc(-1); refreshKey() },
                        pageLabel,
                        iconKey("next", "Next document") { switchDoc(+1); refreshKey() },
                        key("new") { closeKey(); newDoc() },
                        Ui.dot(c),
                        key("details…") { closeKey(); showDetails() },
                        key("history…") { closeKey(); showHistory() },
                        key(doc.meta.page?.let { "paper: ${it.size}…" } ?: "paper…") { closeKey(); showPageSetup() },
                        key("export…") { closeKey(); exportDoc() },
                    ),
                    listOfNotNull(
                        inkClip?.let { clip -> key("paste ${clip.words} word${if (clip.words == 1) "" else "s"}") { closeKey(); pasteInk() } },
                        key("pinned", doc.id in prefs.pinned) { prefs.pinned = if (doc.id in prefs.pinned) prefs.pinned - doc.id else prefs.pinned + doc.id; refreshKey() },
                        key("the index", prefs.rootDoc == doc.id) { prefs.rootDoc = doc.id; status("The app now opens on this document"); refreshKey() },
                        key("delete…") {
                            closeKey()
                            confirm("Delete this document?", "It goes for good once you leave it; Undo can't bring it back after that.", "Delete") { deleteDoc() }
                        },
                    ),
                )
            }
            "more" -> lines(
                listOfNotNull(
                    closedTutorial()?.let { slug -> key("show the tutorial") { closeKey(); prefs.tutorialClosed -= slug; showTutorial() } },
                    key("settings") { openConf("hone") },
                    key("theme") { openConf("theme") },
                    key("night", Ui.theme.dark) { toggleNight(); refreshKey() },
                    key("zoom…") { closeKey(); askZoom() },
                ),
                listOf(
                    key("write samples") { closeKey(); openSamples() },
                    key("your letters") { closeKey(); openLibrary() },
                    key("ink analysis") { closeKey(); openGestures() },
                    key("hone notes") { closeKey(); openNotes() },
                    key("models") { downloadModels() },
                    Ui.muted(c, "${libraryCounts.first} letter samples, ${libraryCounts.second} words", 13f).apply { setPadding(Ui.dpi(c, 10f), 0, 0, 0) },
                ),
                listOf(
                    key("export letters") { exportGlyphs() },
                    key("forget letters…") { closeKey(); clearLibrary() },
                    key("forget history…") { closeKey(); clearHistory() },
                    key("mark: that was slow") { Perf.mark(); status("Marked in the timing log") },
                    key("delete timing logs…") { closeKey(); clearTimingLogs() },
                ),
            )
            else -> lines(emptyList())
        }
    }

    /** Raw ink while held, like the old peek key. */
    private fun peekKey(): View = Ui.button(this, "raw (hold)") {}.apply {
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { peeking = true; Ui.setActive(v, true); display() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { peeking = false; Ui.setActive(v, false); display() }
            }
            true
        }
    }

    /** Grid mode on or off: words on an even grid; letters in even cells too, unless you'd set how much. */
    private fun setGrid(on: Boolean) {
        prefs.gridMode = on
        val t = prefs.tuning
        if (on && t.cleanup.monospace == 0.0) prefs.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 1.0))
        if (!on) prefs.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 0.0))
        tuningChanged()
        docChanged()
        status(if (on) "Grid mode: words on an even grid" else "Grid mode off")
    }

    /** Between the Bauhaus theme and its night (your grain kept). */
    private fun toggleNight() {
        val next = (if (Ui.theme.dark) Theme.BAUHAUS else Theme.BAUHAUS_NIGHT).copy(grain = Ui.theme.grain)
        Ui.theme = next; prefs.theme = next
        themeChanged()
    }

    // ---------- the cursor's strip ----------

    private var sizeLabel: TextView? = null

    /** While there's a cursor, its keys are in the strip: a word back or on, indent, delete, return, letter size. */
    private fun syncCursorStrip() {
        if (!::strip.isInitialized) return
        if (caret != null && !strip.has(StripHost.Slot.CURSOR)) strip.put(StripHost.Slot.CURSOR, cursorStrip())
        else if (caret == null && strip.has(StripHost.Slot.CURSOR)) { strip.put(StripHost.Slot.CURSOR, null); sizeLabel = null }
    }

    private fun cursorStrip(): View {
        val c = this
        sizeLabel = Ui.mono(c, sizeText(), 13f).apply { setPadding(Ui.dpi(c, 6f), 0, Ui.dpi(c, 6f), 0) }
        return StripHost.lines(c, "cursor", listOfNotNull(
            key("◂ word") { putInWriting(); nudgeCaret(-1) },
            key("word ▸") { putInWriting(); nudgeCaret(+1) },
            Ui.dot(c),
            iconKey("tabout", "Tab out: one level less") { tab(-1) },
            iconKey("tabin", "Tab in: one level more") { tab(+1) },
            iconKey("delback", "Delete behind the cursor") { deleteAtCaret(behind = true) },
            iconKey("delfwd", "Delete ahead of the cursor") { deleteAtCaret(behind = false) },
            iconKey("return", "Return: new line") { putInWriting(); paragraphBreak() },
            Ui.dot(c),
            key("−") { letterSize(prefs.docXhDp - 1f) }.apply { contentDescription = "Smaller letters" },
            sizeLabel,
            key("+") { letterSize(prefs.docXhDp + 1f) }.apply { contentDescription = "Bigger letters" },
            Ui.dot(c),
            inkClip?.let { clip -> key("paste ${clip.words}") { pasteInk() } },
            key("type here") { typeButton() },
            iconKey("close", "Remove the cursor") { putInWriting(); caret = null; returns = 0; status(""); updateBack(); display() },
        ))
    }

    private fun sizeText() = if (doc.meta.page != null) "paper" else String.format(java.util.Locale.ROOT, "%.0f dp", prefs.docXhDp)

    /** The letter size, live: the page and the cursor (whose height is the text's) follow. */
    private fun letterSize(dp: Float) {
        if (doc.meta.page != null) return status("On paper, the paper sets the letter size (page ▸ layout)")
        val v = (Math.round(dp * 2f) / 2f).coerceIn(4f, 48f)
        if (v == prefs.docXhDp) return
        prefs.docXhDp = v
        sizeLabel?.text = sizeText()
        display()
    }

    /** The cursor stretched taller or shorter by [ratio] of its height when the stretch began. */
    private var stretchFrom: Float? = null
    private fun stretchCursor(ratio: Float, done: Boolean) {
        val from = stretchFrom ?: prefs.docXhDp.also { stretchFrom = it }
        letterSize(from * ratio)
        // on paper nothing changed (letterSize said why): don't say a size was set
        if (done) { stretchFrom = null; if (doc.meta.page == null) status("Letter size ${sizeText()}") }
    }

    // ---------- settings files, opened as a page ----------

    /** [which] (hone, theme, pages) as a page of plain text over the document; save applies it. */
    private fun openConf(which: String) {
        closeKey()
        if (confPage != null) closeConf()
        commitPending()
        val (name, text) = when (which) {
            "hone" -> { HoneConf.seedControls(filesDir, prefs); HoneConf.NAME to HoneConf.text(filesDir, prefs) }
            "theme" -> "theme.conf" to Ui.theme.toConf()
            else -> {
                PageSheet.loadSizes(filesDir)
                "pages.conf" to runCatching { PageSheet.sizesFile(filesDir).readText() }.getOrDefault("")
            }
        }
        val c = this
        val field = Ui.field(c, text, monospace = true).apply {
            setSingleLine(false)
            textSize = prefs.confTextSp
            setHorizontallyScrolling(true)
            gravity = Gravity.TOP or Gravity.START
            background = null
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        val confControls = if (which == "hone") ControlLayer(c) else null
        val page = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(HexColor.withAlpha(Ui.theme.page, 0xff))
            isClickable = true
            val p = Ui.dpi(c, 24f)
            setPadding(p, p, p, 0)
            addView(Ui.title(c, name, 26f).apply { (tag as? Ui.Role)?.keepCase = true; Ui.style(this) })
            addView(Ui.mono(c, java.io.File(filesDir, name).absolutePath, 11f).apply { setPadding(0, 0, 0, Ui.dpi(c, 10f)) })
            addView(Ui.rule(c, heavy = true))
            // hone.conf: a line can ask for a control ("# [slider] ..."): it sits in room made under the line
            addView(if (confControls == null) field else FrameLayout(c).apply {
                addView(field, FrameLayout.LayoutParams(-1, -1))
                addView(confControls, FrameLayout.LayoutParams(-1, -1))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        content.addView(page, content.indexOfChild(strip), FrameLayout.LayoutParams(-1, -1))
        confPage = page
        confField = field
        // the cursor comes out of the tray to the top of the file (tap the text for the keyboard)
        field.post { if (confField === field) { field.requestFocus(); field.setSelection(0) } }
        val bar = StripHost.lines(c, name, listOf(
            key("save") { saveConf(which, field.text.toString()) },
            key("copy") {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(name, field.text.toString()))
                status("Copied $name")
            },
            key("close") { closeConf() },
        ), *(if (confControls == null) emptyArray() else arrayOf(
            // a control for a setting: tap one for the cursor's line, or drag it up onto a line
            listOf<View>(Ui.muted(c, "place", 13f).apply { setPadding(0, 0, Ui.dpi(c, 8f), 0) }) +
                ControlKit.pieces(c, { kind -> confMark(field, field.layout?.getLineForOffset(maxOf(0, field.selectionStart)), kind) },
                    { kind, x, y, done, cancelled -> confCarry(field, confControls, kind, x, y, done, cancelled) }),
        )))
        confBar = bar
        confControls?.let { confControlsOn(field, it) }
        strip.put(StripHost.Slot.TASK, bar)
        Perf.input("conf_open", "file" to name)
        updateBack()
    }

    /** The settings page's controls: one under each line that asks for one, live. */
    private fun confControlsOn(field: EditText, layer: ControlLayer) {
        val gap = Ui.dpi(this, ControlLayer.HEIGHT_DP + 10f)
        fun refresh() {
            val lay = field.layout ?: return
            val left = field.totalPaddingLeft.toFloat()
            val w = minOf(field.width - field.totalPaddingLeft - field.totalPaddingRight, Ui.dpi(this, 460f)).toFloat()
            if (w <= 0f) return
            layer.controls = ControlKit.confSpots(field.text).mapNotNull { sp ->
                if (sp.line >= lay.lineCount) return@mapNotNull null
                val top = field.totalPaddingTop + lay.getLineBottom(sp.line) - gap - field.scrollY + Ui.dp(this, 4f)
                val spec = ControlKit.confSpec(sp.key)
                val ctl = DocControl(sp.key.hashCode().toLong(), sp.kind, Binding.ConfLine(sp.key), 0.0, 0.0, 0.0)
                ControlLayer.Shown(ctl, RectF(left, top, left + w, top + Ui.dp(this, ControlLayer.HEIGHT_DP)), spec,
                    if (HoneConf.setting(sp.key) == null) null else sp.value, sp.key, movable = false)
            }
        }
        ControlKit.gaps(field.text, gap)
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable) { ControlKit.gaps(e, gap); field.post { refresh() } }
        })
        field.setOnScrollChangeListener { _, _, _, _, _ -> refresh() }
        field.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> field.post { refresh() } }
        layer.onSet = { s, v, done ->
            val key = (s.control.bind as Binding.ConfLine).key
            ControlKit.confSpots(field.text).firstOrNull { it.key == key }?.let { sp ->
                ControlKit.changeLine(field, sp.line) { Conf.update(it + "\n", listOf(key to v)).removeSuffix("\n") }
            }
            val r = HoneConf.setLive(filesDir, prefs, key, v, write = done)
            val fx = HoneConf.setting(key)?.let { setOf(it.effect) }.orEmpty()
            confApplied(fx, final = done)
            if (done) { if (HoneConf.Effect.LAYOUT in fx || HoneConf.Effect.CLEANUP in fx) docChanged() }
            if (r.problems.isNotEmpty()) status(r.problems.joinToString("; "))
        }
        layer.onUnbound = { s -> status("${s.title}: no such setting") }
        layer.onPick = { s ->
            if (s == null) { if (strip.get(StripHost.Slot.TASK) !== confBar) strip.put(StripHost.Slot.TASK, confBar) }
            else {
                val setting = (s.control.bind as Binding.ConfLine).key
                val spec = ControlKit.confSpec(setting)
                val line = ControlKit.confSpots(field.text).firstOrNull { it.key == setting }?.line
                strip.put(StripHost.Slot.TASK, StripHost.lines(this, s.kind.word, ControlKit.kinds.filter { spec.fits(it) }.map { k ->
                    key(k.word, k == s.kind) { confMark(field, line, k); layer.selected = null; strip.put(StripHost.Slot.TASK, confBar) }
                } + listOf(Ui.dot(this),
                    key("remove") { confMark(field, line, null); layer.selected = null; strip.put(StripHost.Slot.TASK, confBar) },
                    key("done") { layer.selected = null; strip.put(StripHost.Slot.TASK, confBar) },
                )))
            }
        }
        field.post { refresh() }
    }

    /** Line [line] of the settings page asks for a control of [kind] (null: no control); written to the file now too. */
    private fun confMark(field: EditText, line: Int?, kind: ControlKind?) {
        val text = field.text ?: return
        val r = line?.let { ControlKit.lineRange(text, it) }
        val l = r?.let { text.substring(it.first, it.last + 1) }
        val key = l?.let { Conf.keyOf(it) }
        if (key == null) return status("Put the text cursor on a setting's line first (or drag the piece onto one)")
        val setting = HoneConf.setting(key) ?: return status("hone.conf has no setting called $key")
        // a kind that can't show this setting becomes one that can
        val k = kind?.let { if (setting.spec.fits(it)) it else setting.spec.bestKind() }
        if (kind != null && k != kind) status("$key takes ${ControlMath.describe(setting.spec).ifEmpty { "any text" }}: a ${k!!.word} suits it")
        ControlKit.changeLine(field, line) { Conf.withMarker(it, k) }
        HoneConf.markLive(filesDir, prefs, key, k).firstOrNull()?.let { status(it) }
        Perf.input("control_conf", "kind" to (k?.word ?: "none"))
    }

    /** A piece carried in from the strip over the settings page: it lands on the line you let go on. */
    private fun confCarry(field: EditText, layer: ControlLayer, kind: ControlKind, rawX: Float, rawY: Float, done: Boolean, cancelled: Boolean) {
        val loc = IntArray(2); layer.getLocationOnScreen(loc)
        val x = rawX - loc[0]; val y = rawY - loc[1]
        val inside = !cancelled && y >= 0 && y <= layer.height && x >= 0 && x <= layer.width
        val line = if (inside) ControlKit.lineAt(field, y) else null
        val lay = field.layout
        if (!done) {
            layer.ghost = if (line != null && lay != null) {
                val top = (field.totalPaddingTop + lay.getLineBottom(line) - field.scrollY).toFloat()
                kind to RectF(field.totalPaddingLeft.toFloat(), top, field.totalPaddingLeft + Ui.dp(this, 220f), top + Ui.dp(this, ControlLayer.HEIGHT_DP))
            } else null
            return
        }
        layer.ghost = null
        if (line != null) confMark(field, line, kind)
    }

    private fun closeConf() {
        val page = confPage ?: return
        getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(page.windowToken, 0)
        // the page's caret is back in reach before the field goes, so the cursor goes back to it (or home)
        confPage = null
        confField = null
        content.removeView(page)
        if (strip.get(StripHost.Slot.TASK) === confBar) strip.put(StripHost.Slot.TASK, null)
        confBar = null
        updateBack()
    }

    /** Saves [text] as the file and applies it; a mistake is named by its line, and the rest still apply. */
    private fun saveConf(which: String, text: String) {
        Perf.input("conf_save", "file" to which)
        when (which) {
            "hone" -> {
                val r = HoneConf.apply(filesDir, prefs, text)
                confApplied(r.effects, final = true)
                docChanged()
                val what = if (r.changed.isEmpty()) "nothing changed" else "${r.changed.size} changed: " + r.changed.joinToString(", ") { it.key }
                status(if (r.problems.isEmpty()) "Saved, $what" else "Saved, $what. Skipped " + r.problems.take(3).joinToString("; ") +
                    (if (r.problems.size > 3) " (and ${r.problems.size - 3} more)" else ""), ms = 12000)
            }
            "theme" -> {
                val t = Theme.fromConf(text, Ui.theme)
                Ui.theme = t; prefs.theme = t
                themeChanged()
                status("Saved theme.conf")
            }
            else -> {
                runCatching { PageSheet.sizesFile(filesDir).writeText(text) }
                    .onSuccess { status("Saved pages.conf: page ▸ layout picks from them") }
                    .onFailure { status("Couldn't save pages.conf") }
            }
        }
    }

    // ======================================================================
    // controls placed on the page: sliders, switches, checkboxes, choices, readouts
    // ======================================================================

    /** After hone.conf settings changed (saved, or set by a control): what they touch follows. [final]: the heavy parts too. */
    private fun confApplied(fx: Set<HoneConf.Effect>, final: Boolean) {
        if (final) {
            if (HoneConf.Effect.CLEANUP in fx) tuningChanged()
            if (HoneConf.Effect.PALM in fx) {
                pageGuard.guarding = prefs.palmGuard
                pageGuard.palmMm = prefs.palmMm
                wordLayer.pageMoves = PageMoves.of(prefs.pageMoves) ?: PageMoves.FREE
            }
            if (HoneConf.Effect.RENDERER in fx) makeCanvas(prefs.backend)
            if (HoneConf.Effect.TIMING in fx) Perf.enabled = prefs.perfLog
            if (HoneConf.Effect.CACHE in fx) engine.cacheSettingsChanged()
        }
        if (HoneConf.Effect.CLEANUP in fx) gridCellCache = null
        apparatus.inkColour = penColour(Mode.DOODLE)
        apparatus.inkWidth = Ui.dp(this, prefs.strokeWidthDp)
        apparatus.engine.wallReleasePull = prefs.wallPullDp
        apparatus.engine.caliperSnap = prefs.caliperSnapDp
        showSnapping()
        apparatus.cursorMinDp = prefs.cursorMinDp
        apparatus.blink = prefs.cursorBlink
        apparatus.engine.flickHomeSpeed = prefs.flickHomeSpeed
        if (::pivots.isInitialized) { pivots.inkColour = apparatus.inkColour; pivots.inkWidth = apparatus.inkWidth }
        feel?.let { it.volume = prefs.soundVolume / 100f; it.haptics = prefs.haptics }
        canvas?.color = penColour(mode)
        sizeLabel?.text = sizeText()
        if (HoneConf.Effect.LAYOUT in fx) applyScrollbar()
    }

    private fun pageControls() = ControlLayer(this).apply {
        onSet = { s, v, done -> setControl(s.control, v, done) }
        onPick = { s -> if (s == null) dropControl(fromLayer = true) else pickControl(s.id) }
        onMove = { s, dx, dy, done -> moveControlBy(s.id, dx, dy, done) }
        onStretch = { s, dw, done -> stretchControl(s.id, dw, done) }
        onUnbound = { s -> askBind(s.id) }
    }

    /** What a control's value can be: its setting's, or for a page value its own (or the usual for its kind). */
    private fun controlSpec(c: DocControl): ValueSpec = when (val b = c.bind) {
        is Binding.ConfLine -> ControlKit.confSpec(b.key)
        is Binding.PageValue -> c.spec ?: DocControl.defaultSpec(c.kind)
        else -> c.spec ?: ValueSpec.Text
    }

    /** A control's value now, as written; null when it isn't bound to anything it can read. */
    private fun controlRaw(c: DocControl, spec: ValueSpec): String? = when (val b = c.bind) {
        is Binding.ConfLine -> HoneConf.value(prefs, b.key)
        is Binding.PageValue -> draggedValues[b.name] ?: doc.value(b.name) ?: ControlMath.fitted(spec, null)
        else -> null
    }

    /** Where a control is on screen (the word layer's px) in layout [l]: like a free block, from the margin or its page's corner. */
    private fun controlRect(c: DocControl, l: Laid): RectF {
        val X = l.settings.xHeight
        val pg = l.pages
        val left = if (pg != null) pg.sheetLeft + c.x * X else l.settings.originX + l.settings.margin * X + c.x * X
        val top = if (pg != null) pg.breaks.pageTop(c.page) + c.y * X else l.settings.originY + l.settings.top + c.y * X
        val w = maxOf(c.width * X, Ui.dp(this, ControlLayer.minWidthDp(c.kind)).toDouble())
        val t = (top - scroll).toFloat()
        return RectF(left.toFloat(), t, (left + w).toFloat(), t + Ui.dp(this, ControlLayer.HEIGHT_DP))
    }

    /** A spot on screen (the word layer's px) as where a control's top-left corner goes: (page, letters across, letters down). */
    private fun controlSpot(x: Float, y: Float, l: Laid): Triple<Int, Double, Double> {
        val X = l.settings.xHeight
        l.pages?.let { pg -> return pg.onPage(x.toDouble(), (y + scroll).toDouble()) }
        return Triple(0, (x - l.settings.originX - l.settings.margin * X) / X, (y + scroll - l.settings.originY - l.settings.top) / X)
    }

    /** The controls as they are now, where the layout [l] puts them. */
    private fun refreshControls(l: Laid? = laid) {
        if (!::controlLayer.isInitialized || l == null) return
        val shown = doc.shownControls()
        controlLayer.controls = shown.map { c ->
            val spec = controlSpec(c)
            ControlLayer.Shown(c, controlRect(c, l), spec, controlRaw(c, spec), c.title(), doc.controlMovable(c.id))
        }
        val sel = controlLayer.selected
        if (sel != null && shown.none { it.id == sel }) dropControl()
        else if (sel != null && controlBar != null && strip.get(StripHost.Slot.TASK) !== controlBar) dropControl()
    }

    /** A control set by hand to [v]; [done] when the finger lifts. */
    private fun setControl(c: DocControl, v: String, done: Boolean) {
        when (val b = c.bind) {
            is Binding.ConfLine -> {
                // the setting changes now; the file is written once, when you let go
                val r = HoneConf.setLive(filesDir, prefs, b.key, v, write = done)
                val fx = HoneConf.setting(b.key)?.let { setOf(it.effect) }.orEmpty()
                confApplied(fx, final = done)
                if (r.problems.isNotEmpty()) status(r.problems.joinToString("; "))
                else if (done) status("${b.key} = ${HoneConf.value(prefs, b.key)}   (hone.conf)", ms = 2500)
                if (HoneConf.Effect.LAYOUT in fx || HoneConf.Effect.CLEANUP in fx) display() else refreshControls()
            }
            is Binding.PageValue -> {
                draggedValues[b.name] = v
                if (done) {
                    draggedValues.clear()
                    if (doc.value(b.name) != v) edit { doc = doc.withValue(b.name, v) }
                    status("${b.name} = $v", ms = 2500)
                }
                refreshControls()
            }
            else -> Unit
        }
    }

    /** Picks a control up: framed, its strip open (what it sets, its name, kind, layer, delete). */
    private fun pickControl(id: Long) {
        val c = doc.control(id) ?: return
        commitPending()
        wordLayer.selected = emptySet()
        controlLayer.selected = id
        val bar = controlStrip(c)
        controlBar = bar
        strip.put(StripHost.Slot.TASK, bar)
        updateBack()
    }

    /** Puts the picked-up control down. */
    private fun dropControl(fromLayer: Boolean = false) {
        if (!fromLayer && ::controlLayer.isInitialized) controlLayer.selected = null
        if (controlBar != null && strip.get(StripHost.Slot.TASK) === controlBar) strip.put(StripHost.Slot.TASK, null)
        controlBar = null
        updateBack()
    }

    private fun controlStrip(c: DocControl): View {
        val x = this
        val spec = controlSpec(c)
        val movable = doc.controlMovable(c.id)
        val page = c.bind is Binding.PageValue
        val kinds = ControlKit.kinds.filter { spec.fits(it) || c.bind == Binding.None }
        return StripHost.lines(x, c.kind.word, listOfNotNull(
            key("sets…") { askBind(c.id) },
            key("name…") { askControlName(c.id) },
            if (page) key("range…") { askControlRange(c.id) } else null,
            Ui.dot(x),
            key("layer…") { askControlLayer(c.id) }.also { Ui.enable(it, movable) },
            key("delete") { dropControl(); edit { doc = doc.removeControl(c.id) } }.also { Ui.enable(it, movable) },
            key("done") { dropControl() },
        ), kinds.map { k ->
            key(k.word, k == c.kind) {
                if (k == c.kind || !movable) return@key
                edit { doc = doc.updateControl(c.id) { it.copy(kind = k, width = maxOf(it.width, DocControl.defaultWidth(k) * 0.6)) } }
                pickControl(c.id)
            }
        } + listOfNotNull(if (!movable) Ui.muted(x, "on a locked layer: it works, but stays put", 13f) else null))
    }

    /** A new control of [kind]: at (x, y) on screen (word layer px), or by the cursor, or a third of the way down. */
    private fun placeControl(kind: ControlKind, x: Float?, y: Float?) {
        val l = laid ?: return
        commitPending()
        val X = l.settings.xHeight.toFloat()
        val px = x ?: wordLayer.caret?.left ?: (l.settings.margin * X).toFloat()
        val py = y ?: wordLayer.caret?.let { it.bottom + Ui.dp(this, 8f) } ?: (wordLayer.height / 3f)
        val (page, cx, cy) = controlSpot(px, py, l)
        val c = DocControl(Doc.newId(), kind, Binding.None, maxOf(-l.settings.margin, cx), cy, DocControl.defaultWidth(kind), page)
        val before = doc
        edit { doc = doc.withControl(c, newBlockLayer()) }
        if (doc === before || doc.control(c.id) == null) return
        Perf.input("control_place", "kind" to kind.word)
        pickControl(c.id)
        askBind(c.id)
    }

    /** A piece being carried in from the strip (screen px): its outline follows, and it lands where you let go. */
    private fun carryControl(kind: ControlKind, rawX: Float, rawY: Float, done: Boolean, cancelled: Boolean) {
        val loc = IntArray(2); controlLayer.getLocationOnScreen(loc)
        val x = rawX - loc[0]; val y = rawY - loc[1]
        val X = laid?.settings?.xHeight?.toFloat() ?: Ui.dp(this, 14f)
        val w = maxOf(DocControl.defaultWidth(kind).toFloat() * X, Ui.dp(this, ControlLayer.minWidthDp(kind)))
        val h = Ui.dp(this, ControlLayer.HEIGHT_DP)
        // held by its middle, so it lands where the finger is
        val r = RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        if (!done) { controlLayer.ghost = kind to r; return }
        controlLayer.ghost = null
        // the key's strip stays up while its piece is carried (taking it away would end the drag)
        if (openKey != null) closeKey()
        if (cancelled || y < 0 || y > controlLayer.height || x < 0 || x > controlLayer.width) return
        placeControl(kind, r.left, r.top)
    }

    /** Moves control [id] by (dx, dy) px from where it was when the drag began. */
    private fun moveControlBy(id: Long, dx: Float, dy: Float, done: Boolean) {
        val l = laid ?: return
        val base = controlBefore ?: doc.also { controlBefore = it }
        val c = base.control(id) ?: return
        val r = controlRect(c, l)
        val (page, x, y) = controlSpot(r.left + dx, r.top + dy, l)
        doc = base.moveControl(id, page, maxOf(-l.settings.margin, x), y)
        refreshControls(l)
        if (done) finishControlChange()
    }

    /** Stretches control [id] wider or narrower by dw px. */
    private fun stretchControl(id: Long, dw: Float, done: Boolean) {
        val l = laid ?: return
        val base = controlBefore ?: doc.also { controlBefore = it }
        val c = base.control(id) ?: return
        val X = l.settings.xHeight
        val minW = Ui.dp(this, ControlLayer.minWidthDp(c.kind)) / X
        doc = base.updateControl(id) { it.copy(width = maxOf(minW, it.width + dw / X)) }
        refreshControls(l)
        if (done) finishControlChange()
    }

    /** A move or stretch let go: one step of Undo, and saved. */
    private fun finishControlChange() {
        val before = controlBefore ?: return
        controlBefore = null
        if (before === doc) return
        val after = doc
        doc = before
        edit { doc = after }
    }

    /** What control [id] sets: a value on this page, or a line of hone.conf. */
    private fun askBind(id: Long) {
        val c = doc.control(id) ?: return
        if (!doc.controlMovable(id)) return status("That control is on a locked layer. Unlock it to change what it sets.")
        val names = (doc.meta.values.keys + doc.controls.mapNotNull { (it.bind as? Binding.PageValue)?.name }).distinct().sorted()
        var close: (() -> Unit)? = null
        val list = ControlKit.bindList(this, c.kind, names, PageValues.freshName(doc), c.bind,
            first = listOf("letter-size", "line-spacing", "stroke-width", "ruled-lines", "grid")) { b ->
            close?.invoke()
            edit {
                doc = doc.updateControl(id) { old ->
                    val spec = when (b) { is Binding.ConfLine -> ControlKit.confSpec(b.key); else -> old.spec ?: DocControl.defaultSpec(old.kind) }
                    // a kind that can't show it becomes one that can
                    val kind = if (spec.fits(old.kind)) old.kind else spec.bestKind()
                    old.copy(bind = b, kind = kind, spec = if (b is Binding.PageValue) (old.spec ?: DocControl.defaultSpec(kind)) else old.spec)
                }
            }
            pickControl(id)
        }
        close = cards.sheet("what this ${c.kind.word} sets", list, listOf(CardLayer.Action("cancel")))
    }

    private fun askControlName(id: Long) {
        val c = doc.control(id) ?: return
        val field = Ui.field(this, c.label ?: "").apply { hint = c.title(); setSingleLine(true) }
        val page = c.bind as? Binding.PageValue
        cards.sheet("name", LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(field)
            addView(Ui.muted(context, if (page != null) "a page value's name is what it's called on the page (and, later, in your functions). Empty: ${page.name}"
                else "what the control shows above itself. Empty: the setting's name", 13f))
        }, listOf(
            CardLayer.Action("cancel"),
            CardLayer.Action("set", primary = true) {
                val text = field.text.toString().trim()
                edit {
                    if (page != null && text.isNotEmpty()) {
                        // renaming the value renames it for every control that shows it
                        val name = PageValues.cleanName(text).ifEmpty { page.name }
                        val v = doc.value(page.name)
                        val vals = LinkedHashMap<String, String>()
                        for ((k, x) in doc.meta.values) vals[if (k == page.name) name else k] = x
                        if (v == null) vals.remove(name)
                        doc = doc.copy(meta = doc.meta.copy(values = vals), controls = doc.controls.map { o ->
                            if ((o.bind as? Binding.PageValue)?.name == page.name) o.copy(bind = Binding.PageValue(name), label = null) else o
                        })
                    } else doc = doc.updateControl(id) { it.copy(label = text.ifEmpty { null }) }
                }
                pickControl(id); true
            },
        ))
    }

    private fun askControlRange(id: Long) {
        val c = doc.control(id) ?: return
        val spec = controlSpec(c)
        val field = Ui.field(this, ControlMath.describe(spec)).apply { setSingleLine(true) }
        cards.sheet("range", LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(field)
            addView(Ui.muted(context, "\"0 to 10\", \"0 to 1 by 0.05\", \"on | off\", or choices: \"sine | square | saw\"", 13f))
        }, listOf(
            CardLayer.Action("cancel"),
            CardLayer.Action("set", primary = true) {
                val s = ControlMath.parseSpec(field.text.toString())
                if (s == null) { status("A range like 0 to 10, or choices like a | b | c"); return@Action false }
                edit {
                    doc = doc.updateControl(id) { it.copy(spec = s, kind = if (s.fits(it.kind)) it.kind else s.bestKind()) }
                    // the value moves into the new range
                    (c.bind as? Binding.PageValue)?.let { b -> doc = doc.withValue(b.name, ControlMath.fitted(s, doc.value(b.name))) }
                }
                pickControl(id); true
            },
        ))
    }

    private fun askControlLayer(id: Long) {
        val c = doc.control(id) ?: return
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var close: (() -> Unit)? = null
        val now = doc.layerOfControl(c)
        for (l in doc.layers.reversed()) {
            col.addView(Ui.button(this, l.name + (if (l.locked) "  (locked)" else "") + (if (!l.visible) "  (hidden)" else "")) {
                close?.invoke()
                if (l.id == now) return@button
                edit { doc = doc.updateControl(id) { it.copy(layer = l.id, z = (doc.controls.filter { o -> doc.layerOfControl(o) == l.id }.maxOfOrNull { o -> o.z } ?: 0) + 1) } }
                if (doc.control(id)?.layer == l.id && (l.locked || !l.visible)) dropControl() else pickControl(id)
            }.apply { if (l.id == now) Ui.setActive(this, true) })
        }
        close = cards.sheet("move to layer", col, listOf(CardLayer.Action("cancel")))
    }

    /** The apparatus follows the caret: when there is one it's the cursor, when it goes the apparatus goes home. */
    private fun syncTray() {
        if (::apparatus.isInitialized) apparatus.caretChanged(caret != null)
    }

    /** Where [v] is inside the apparatus layer, px. */
    private fun rectIn(v: View): RectF {
        val a = IntArray(2); v.getLocationInWindow(a)
        val b = IntArray(2); apparatus.getLocationInWindow(b)
        val l = (a[0] - b[0]).toFloat(); val t = (a[1] - b[1]).toFloat()
        return RectF(l, t, l + v.width, t + v.height)
    }

    /** The words and drawings the selection's ends can go to, in reading order. */
    private fun inReadingOrder() = wordLayer.words.filter { it.key !in wordLayer.passThrough }
        .sortedWith(compareBy<ShownWord>({ it.line }, { it.box.left }))

    /** The two ends of the selected text on the page, for the cursor's two halves; null when none is selected. */
    private fun selectionEnds(): ApparatusLayer.SelectionEnds? {
        val keys = wordLayer.selected
        if (keys.isEmpty() || rewriting != null || dragOffset != null || cards.isOpen) return null
        // text only: a drawing picked on its own has its own menu, not a text selection
        if (keys.none { doc.wordByKey(it) != null }) return null
        val picked = inReadingOrder().filter { it.key in keys }
        val first = picked.firstOrNull() ?: return null
        val last = picked.last()
        val page = rectIn(wordLayer)
        val flow = lastFlow ?: return null
        fun end(w: ShownWord, x: Float): RectF? {
            val l = flow.placed.firstOrNull { it.key == w.key }?.let { textLine(flow, it).first } ?: return null
            if (l.bottom < 0f || l.top > wordLayer.height) return null
            return RectF(page.left + x, page.top + l.top, page.left + x, page.top + l.bottom)
        }
        val typed = picked.firstNotNullOfOrNull { doc.wordByKey(it.key) }?.let { TypedText.isTypeface(it) } == true
        return ApparatusLayer.SelectionEnds(end(first, first.box.left - 6f), end(last, last.box.right + 6f), typed)
    }

    /** While a half of the cursor is dragged: the word at the other end of the selection, which stays. */
    private var selectionAnchor: String? = null

    /** A half of the cursor dragged to [p] (the page's px): the selection runs from there to the other end. */
    private fun dragSelectionEnd(start: Boolean, p: android.graphics.PointF, done: Boolean) {
        val order = inReadingOrder()
        val picked = order.filter { it.key in wordLayer.selected }
        val anchor = selectionAnchor ?: (if (start) picked.lastOrNull() else picked.firstOrNull())?.key
        selectionAnchor = if (done) null else anchor
        val j = order.indexOfFirst { it.key == anchor }
        // the line counts for more than the distance along it
        val i = order.indices.minByOrNull { k ->
            val b = order[k].box
            val dx = maxOf(b.left - p.x, 0f, p.x - b.right)
            val dy = maxOf(b.top - p.y, 0f, p.y - b.bottom)
            dx + 4f * dy
        } ?: return
        if (j < 0) return
        val next = order.subList(minOf(i, j), maxOf(i, j) + 1).mapTo(HashSet()) { it.key }
        if (next != wordLayer.selected) wordLayer.selected = next
    }

    /** From the apparatus layer's px to the page's (the word layer's). */
    private fun toPage(p: android.graphics.PointF): android.graphics.PointF {
        val r = rectIn(wordLayer)
        return android.graphics.PointF(p.x - r.left, p.y - r.top)
    }

    private fun apparatusLayer() = ApparatusLayer(this).apply {
        wordLayer.showCaret = false
        pageRect = { if (wordLayer.width > 0) rectIn(wordLayer) else null }
        trayRect = { tray.slot.takeIf { it.width > 0 }?.let { rectIn(it) } }
        // while a settings file covers the page, the page's caret is out of reach
        caretRect = {
            if (confPage != null) null else caretLine?.let { c ->
                val r = rectIn(wordLayer)
                RectF(c.box.left + r.left, c.box.top + r.top, c.box.left + r.left, c.box.bottom + r.top)
            }
        }
        caretTall = { caretLine?.tall ?: 0f }
        caretTyped = { caretLine?.typed == true }
        onCursorOn = { at ->
            Perf.input("tap", "button" to "apparatus_cursor")
            val p = toPage(at)
            if (caret == null) {
                if (p.y >= 0 && p.y <= wordLayer.height) dropCaret(p.x, p.y, true) else caretAtEnd()
            }
            if (caret == null) status("Nothing to put the cursor in yet: write something first")
        }
        onCursorOff = {
            Perf.input("tap", "button" to "apparatus_back")
            putInWriting(); caret = null; returns = 0; status(""); updateBack(); display()
        }
        onCursorHome = { putInWriting(); caret = null; returns = 0; status(""); updateBack(); display() }
        onCursorDrag = { at, done -> val p = toPage(at); if (p.y >= 0 || done) dropCaret(p.x, p.y, done) }
        onCursorHold = { at -> val p = toPage(at); caretMenu(p.x, p.y) }
        onCursorStretch = { ratio, done -> stretchCursor(ratio, done) }
        pageSelection = { selectionEnds() }
        onSelectionDrag = { start, at, done -> dragSelectionEnd(start, toPage(at), done) }
        // the red dot's tap goes into the settings file while one is open, not the page under it
        hostCursor = { confPage == null }
        onFieldTextSize = { f, px ->
            if (f === confField) {
                prefs.confTextSp = TypedValueCompat.pxToSp(px, resources.displayMetrics)
                status(String.format(java.util.Locale.ROOT, "Text size %.0f", prefs.confTextSp))
            }
        }
        onInk = { pts -> apparatusStroke(pts) }
        snapLines = { at, r -> compassSnap(at, r) }
        engine.pagePoints = { aimPoints() }
        engine.snapping = prefs.snapping
        engine.caliperTargets = { caliperTargets() }
        // voidfemme (12/20, 12/21): the calipers read tip to tip (the red tips under the legs), in px, cm and inches;
        // tap the reading (or the folded apparatus) to type a width; hold the red dot for its menu
        outerJaws = true
        measure = { a, b -> Calipers.reading(kotlin.math.hypot(b.x - a.x, b.y - a.y).toDouble(), mmPerPx()) }
        onReadoutTap = { askCaliperWidth() }
        onFoldedTap = { askCaliperWidth() }
        onApparatusHold = { at -> apparatusMenu(at) }
        inkColour = penColour(Mode.DOODLE)
        inkWidth = Ui.dp(this@DocActivity, prefs.strokeWidthDp)
    }

    /**
     * Chained pivots (voidfemme, 12/20): pieces from the tray's well; the pen on their rails draws one
     * smooth compound curve, handed from rail to rail at the meetings. Its lines go into the
     * document the same way as the apparatus's.
     */
    private fun pivotLayer() = PivotLayer(this).apply {
        pageRect = { if (wordLayer.width > 0) rectIn(wordLayer) else null }
        wellRect = { tray.pivotWell.takeIf { it.width > 0 }?.let { rectIn(it) } }
        trayRect = { tray.takeIf { it.width > 0 }?.let { rectIn(it) } }
        onInk = { pts -> apparatusStroke(pts) }
        onSay = { s -> status(s) }
        // the apparatus is one more pivot (voidfemme, 12/20): on a wall, between walls, or as a compass
        hostRail = { apparatus.engine.chainRail() }
        hostDot = { apparatus.engine.pinDot() }
        hostTurned = { apparatus.engine.dragTarget == dev.voidfemme.hone.core.apparatus.DragTarget.TRIANGLE }
        // the pen on the circle of an apparatus that leads gears turns them, rather than its own arrow
        apparatus.penIsPivots = { at -> leadsUnder(at) }
        onLines = { parts -> apparatusLines(parts) }
        onNumberTap = { p -> askSpeed(p) }
        feel = Feel(this@DocActivity, this).also { it.volume = prefs.soundVolume / 100f; it.haptics = prefs.haptics }
        onCue = { c -> feel?.cue(c) }
        onRing = { n -> feel?.hum(n) }
        apparatus.onCue = { c -> feel?.cue(c) }
        hostShowsRail = { apparatus.engine.visualMode == dev.voidfemme.hone.core.apparatus.Mode.B && apparatus.engine.compass }
        apparatus.onFrame = { apparatusMoved(); tutorial?.poll() }
        chain.ringClicks = prefs.snapping
        onRide = { path -> tutorial?.note(dev.voidfemme.hone.core.apparatus.tutorial.Event.Ride(path)) }
        onChanged = { tutorial?.poll() }
        inkColour = penColour(Mode.DOODLE)
        inkWidth = Ui.dp(this@DocActivity, prefs.strokeWidthDp)
    }

    /** The apparatus's and the pivots' sounds and vibration. */
    private var feel: Feel? = null

    /** Type a linked pivot's speed: a fraction or a decimal, exactly as typed. */
    private fun askSpeed(p: dev.voidfemme.hone.core.apparatus.ChainPivot) {
        val field = Ui.field(this, p.speed.label).apply {
            hint = "3/2, 1.618, -2…"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minWidth = Ui.dpi(context, 160f)
            selectAll()
        }
        // the apparatus may be leading these pivots: it stays where it is while you type
        ApparatusLayer.keepOwnCursor(field)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(Ui.muted(this@DocActivity, "Turns for each turn of the first pivot. A minus sign turns it the other way.", 12f))
        }
        var close: () -> Unit = {}
        fun set(): Boolean {
            val t = dev.voidfemme.hone.core.apparatus.Speed.parse(field.text.toString())
            if (t == null) { status("That isn't a speed: try 5/3, 1.618 or -2 (from 0.01 to 100)"); return false }
            hideKeyboard(field)
            pivots.typeSpeed(p, t)
            return true
        }
        field.setOnEditorActionListener { _, _, _ -> if (set()) close(); true }
        close = cards.sheet("Pivot speed", body, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Set", primary = true) { set() },
        ))
        field.requestFocus()
    }

    // ---------- the calipers: reading, typed width, a picture under the legs ----------

    /** The unit a bare typed number is in; the last one used. */
    private var caliperUnit = LengthUnit.CM

    /**
     * How long one screen pixel is, mm: on paper (page layout), in the paper's own millimetres;
     * otherwise on the screen itself (its real size, from the display's dots per inch).
     */
    private fun mmPerPx(): Double {
        val setup = doc.meta.page
        val k = pageScale()
        if (setup != null && k != null && k > 0) return setup.letterMm / k
        val dm = resources.displayMetrics
        val dpi = ((dm.xdpi + dm.ydpi) / 2f).takeIf { it in 60f..1200f } ?: dm.densityDpi.toFloat()
        return 25.4 / dpi
    }

    /** Type the calipers' width: "5 cm", "2 in", "300 px", or a number in the last unit used. */
    private fun askCaliperWidth() {
        val now = apparatus.caliperWidth()
        val field = Ui.field(this, now?.let { Calipers.format(it.toDouble(), caliperUnit, mmPerPx()) } ?: "").apply {
            hint = "5 cm, 2 in, 300 px…"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minWidth = Ui.dpi(context, 160f)
            selectAll()
        }
        // the apparatus stays out as the calipers while you type their width
        ApparatusLayer.keepOwnCursor(field)
        val note = Ui.muted(this, if (doc.meta.page != null) "Measured on the paper." else "Measured on the screen.", 12f)
        fun unitKey(u: LengthUnit) = Ui.button(this, u.label) {
            val l = Calipers.parse(field.text.toString(), caliperUnit)
            caliperUnit = u
            // the number already there, said again in the new unit
            if (l != null) field.setText(Calipers.format(Calipers.toPx(l, mmPerPx()), u, mmPerPx()))
            field.setSelection(field.length())
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(Ui.row(context, unitKey(LengthUnit.PX), unitKey(LengthUnit.MM), unitKey(LengthUnit.CM), unitKey(LengthUnit.IN)))
            addView(note)
        }
        var close: () -> Unit = {}
        fun set(): Boolean {
            val l = Calipers.parse(field.text.toString(), caliperUnit)
            if (l == null) { status("That isn't a length: try 5 cm, 2 in or 300 px"); return false }
            caliperUnit = l.unit
            val want = Calipers.toPx(l, mmPerPx()).toFloat()
            val got = apparatus.setCaliperWidth(want)
            tutorial?.note(dev.voidfemme.hone.core.apparatus.tutorial.Event.WidthTyped(got / resources.displayMetrics.density))
            hideKeyboard(field)
            when {
                got < want - 1f && got > 0f -> status("Only " + Calipers.format(got.toDouble(), l.unit, mmPerPx()) + " fits here")
                got > want + 1f -> status("The calipers are " + Calipers.format(got.toDouble(), l.unit, mmPerPx()) + " wide closed")
            }
            return true
        }
        field.setOnEditorActionListener { _, _, _ -> if (set()) close(); true }
        close = cards.sheet("Calipers width", body, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Set", primary = true) { set() },
        ))
        field.requestFocus()
    }

    private fun hideKeyboard(v: View) {
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(v.windowToken, 0)
    }

    /** Whether the clipboard holds a picture. Only its description, so the system's "pasted" notice doesn't show for just looking. */
    private fun clipboardHasPicture(): Boolean =
        getSystemService(android.content.ClipboardManager::class.java)?.primaryClipDescription?.hasMimeType("image/*") == true

    /** The first picture on the clipboard, or null. */
    private fun clipboardPicture(): android.net.Uri? {
        val clip = getSystemService(android.content.ClipboardManager::class.java)?.primaryClip ?: return null
        for (k in 0 until clip.itemCount) {
            val uri = clip.getItemAt(k).uri ?: continue
            val type = runCatching { contentResolver.getType(uri) }.getOrNull() ?: clip.description.takeIf { it.mimeTypeCount > 0 }?.getMimeType(0)
            if (type?.startsWith("image/") == true) return uri
        }
        return null
    }

    /** Where a picture picked from the menu goes: just under the calipers' legs (apparatus px), or null. */
    private var pictureUnder: RectF? = null

    /** The red dot held still: the apparatus's menu, beside it. */
    private fun apparatusMenu(at: android.graphics.PointF) {
        val legs = apparatus.underLegs()
        val clip = legs != null && clipboardHasPicture()
        var close: () -> Unit = {}
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun item(label: String, act: () -> Unit) = col.addView(Ui.button(this, label) { close(); act() }, LinearLayout.LayoutParams(-1, -2))
        if (legs != null) {
            if (clip) item("Paste picture under the legs") {
                clipboardPicture()?.let { addPicture(it, legs) } ?: status("There's no picture to paste")
            }
            item("Picture under the legs…") { pictureUnder = legs; pickPicture() }
        }
        item("Set the width…") { askCaliperWidth() }
        item("Fold away") { apparatus.foldAway() }
        if (legs == null) col.addView(Ui.muted(this, "Open the calipers (a bar out, nothing on a wall) to put a picture under them.", 12f).apply {
            maxWidth = Ui.dpi(context, 240f)
        })
        val r = rectIn(cards)
        close = cards.popup(col, at.x - r.left + Ui.dp(this, 24f), at.y - r.top - Ui.dp(this, 24f))
    }

    /**
     * A picture under the calipers' legs: as wide as they read (outer face to outer face), its
     * top edge at the bars' feet and its sides flush with their outer faces. It's a block that
     * stays where it was put, like a drawing, and text goes round it.
     */
    private fun placePictureUnder(fig: DocFigure, legs: RectF, heightPx: Double) {
        val r = rectIn(penFrame)
        val box = Box((legs.left - r.left).toDouble(), (legs.top - r.top).toDouble(), (legs.right - r.left).toDouble(), (legs.top - r.top).toDouble() + heightPx)
        val X = docXf().toDouble()
        val pg = laid?.pages
        edit {
            if (pg != null && doc.meta.page != null) {
                val (p, x, _) = pg.onPage(box.minX, box.minY + scroll)
                // a free block's first line sits 2 letters below its top: its bottom edge goes where the picture's does
                val y = (box.maxY + scroll - pg.breaks.pageTop(p)) / X - 2.0
                doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), x, y, box.width / X + 1.0, layer = newBlockLayer())
                doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y)
            } else {
                val st = flowSettings(0.0)
                val spot = DocWrite.figureSpot(box.copy(minY = box.minY + scroll, maxY = box.maxY + scroll), st.margin * X, st.top, X)
                doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), spot.x, spot.y, spot.width, wrapText = true, layer = newBlockLayer())
            }
        }
    }

    // ---------- compass mode: the red ring settles on drawn lines ----------

    /**
     * The page's drawn lines as the apparatus and the chapters read them: [snapper] and [drawing]
     * in the page's own px, and [points], the places worth aiming at (crossings, loose ends and
     * the middles of circles).
     */
    private class PageLines(val ink: List<InkStroke>) {
        private val xy = ink.map { s -> FloatArray(s.points.size * 2).also { a -> s.points.forEachIndexed { i, p -> a[2 * i] = p.x; a[2 * i + 1] = p.y } } }
        val snapper = dev.voidfemme.hone.core.apparatus.LineSnapper(xy)
        val drawing by lazy(LazyThreadSafetyMode.NONE) { dev.voidfemme.hone.core.apparatus.tutorial.Drawing.read(xy) }
        val points by lazy(LazyThreadSafetyMode.NONE) { snapper.places + drawing.middles }
    }

    private var pageLines: PageLines? = null
    /** What [pageLines] was last checked against: the layout, and the lines still waiting to join it. */
    private var pageLinesFor: Laid? = null
    private var pageLinesWaiting: List<InkStroke> = emptyList()

    /**
     * Drawings and table lines, not handwriting or pictures. A line just drawn waits a moment
     * before it joins the document; it counts from the start, so the ring can go straight to it.
     */
    private fun pageLines(): PageLines? {
        val l = laid ?: return null
        val waiting = if (pending.isEmpty() && awaiting.isEmpty()) emptyList() else (awaiting + pending).filter { it.points.size >= 2 && it.tags[Tags.KIND] == Tags.DOODLE }
        val same = waiting.size == pageLinesWaiting.size && waiting.indices.all { waiting[it] === pageLinesWaiting[it] }
        pageLines?.let { if (pageLinesFor === l && same) return it }
        pageLinesFor = l
        pageLinesWaiting = waiting
        val ink = ArrayList<InkStroke>()
        for (s in l.strokes) {
            val kind = s.tags[Tags.KIND]
            if (s.points.size >= 2 && (kind == Tags.DOODLE || kind == Tags.TABLE)) ink += s
        }
        if (waiting.isNotEmpty()) {
            val there = ink.mapTo(HashSet()) { it.id }
            // where it was drawn on the screen, on the page as it is scrolled now
            val from = rectIn(penFrame); val to = rectIn(docInk)
            for (s in waiting) if (s.id !in there) ink += s.withPoints(s.points.map { it.copy(x = it.x + from.left - to.left, y = it.y + from.top - to.top + scroll) }, s.tags)
        }
        // writing a word makes a new layout but leaves the drawings where they were: the same lines still do
        val was = pageLines
        if (was != null && waiting.isEmpty() && ink.size == was.ink.size && ink.indices.all { ink[it].points === was.ink[it].points }) return was
        return PageLines(ink).also { pageLines = it }
    }

    /**
     * Where the ring (its centre at [at], reaching [r], the apparatus layer's px) settles on the
     * page's drawn lines. A crossing wins, then a line's end, then a circle's middle.
     */
    private fun compassSnap(at: android.graphics.PointF, r: Float): dev.voidfemme.hone.core.apparatus.LineSnapper.Snap? {
        // a selected circle's centre first (voidfemme, 12/22): that is where a compass goes
        selectedCentre(at, r)?.let { return it }
        val lines = pageLines() ?: return null
        // the ink is drawn at its page position less the scroll
        val o = rectIn(docInk)
        val x = at.x - o.left; val y = at.y - o.top + scroll
        val s = lines.drawing.settle(dev.voidfemme.hone.core.apparatus.Vec2(x, y), r, lines.snapper.snap(x, y, r)) ?: return null
        return dev.voidfemme.hone.core.apparatus.LineSnapper.Snap(s.x + o.left, s.y - scroll + o.top, s.kind)
    }

    private var aimPoints: List<dev.voidfemme.hone.core.apparatus.Vec2> = emptyList()
    private var aimFrom: List<dev.voidfemme.hone.core.apparatus.Vec2>? = null
    private var aimAt = android.graphics.PointF(Float.NaN, Float.NaN)

    /** The places on the page worth aiming at, where they are on the screen now, in the apparatus's dp. */
    private fun aimPoints(): List<dev.voidfemme.hone.core.apparatus.Vec2> {
        val from = pageLines()?.points ?: return emptyList()
        val o = rectIn(docInk)
        val dy = o.top - scroll
        if (from !== aimFrom || aimAt.x != o.left || aimAt.y != dy) {
            val d = resources.displayMetrics.density
            aimPoints = from.map { dev.voidfemme.hone.core.apparatus.Vec2((it.x + o.left) / d, (it.y + dy) / d) }
            aimFrom = from
            aimAt = android.graphics.PointF(o.left, dy)
        }
        return aimPoints
    }

    private var chapterDrawing = dev.voidfemme.hone.core.apparatus.tutorial.Drawing.NONE
    private var chapterFrom: List<InkStroke>? = null
    private var chapterAt = android.graphics.PointF(Float.NaN, Float.NaN)

    /** The circles and lines on this page for the chapters' goals, in the apparatus's dp; without those in [ignore]. */
    private fun chapterDrawing(ignore: Set<Long>): dev.voidfemme.hone.core.apparatus.tutorial.Drawing {
        val lines = pageLines() ?: return chapterDrawing
        val o = rectIn(docInk)
        val dy = o.top - scroll
        if (lines.ink !== chapterFrom || chapterAt.x != o.left || chapterAt.y != dy) {
            val page = if (ignore.isEmpty()) lines.drawing else PageLines(lines.ink.filter { it.id !in ignore }).drawing
            chapterDrawing = page.moved(o.left, dy, 1f / resources.displayMetrics.density)
            chapterFrom = lines.ink
            chapterAt = android.graphics.PointF(o.left, dy)
        }
        return chapterDrawing
    }

    /** Lines already on a chapter's page when it was started over: they no longer count. */
    private var chapterBefore: Set<Long> = emptySet()
    private var wordsFrom: List<InkStroke>? = null
    private var wordsPage: dev.voidfemme.hone.core.apparatus.WorkspaceBounds? = null
    /** Where the page was scrolled to when the words first came: their story keeps to the room there was then. */
    private var wordsScroll: Float? = null

    /** Euclid's words on a chapter's drawing, worked out again only when the drawing or the page's size changes. */
    private fun showFigureWords() {
        // the words stay on the figure when the finished band is put away
        val chapter = HoneNotes.chapterOf(doc.id)
        val bounds = if (::apparatus.isInitialized) apparatus.engine.bounds else null
        if (chapter == null || bounds == null || loading != null) { wordsFrom = null; wordsScroll = null; figureWords.clear(); return }
        figureWords.scroll = scroll
        val lines = pageLines() ?: return
        if (lines.ink === wordsFrom && bounds == wordsPage) return
        if (bounds != wordsPage) wordsScroll = null
        wordsFrom = lines.ink
        wordsPage = bounds
        val d = resources.displayMetrics.density
        val drawn = (if (chapterBefore.isEmpty()) lines.drawing else PageLines(lines.ink.filter { it.id !in chapterBefore }).drawing).moved(0f, 0f, 1f / d)
        val left = rectIn(docInk).left / d
        val page = bounds.copy(left = bounds.left - left, right = bounds.right - left)
        val passages = dev.voidfemme.hone.core.apparatus.tutorial.Passages.on(chapter, drawn, page)
        if (passages.isEmpty()) wordsScroll = null
        val from = wordsScroll ?: scroll.also { if (passages.isNotEmpty()) wordsScroll = it }
        // clear of the page's title, or whatever is written over the figure
        val over = drawn.lines.minOfOrNull { minOf(it.a.y, it.b.y) } ?: 0f
        val written = laid?.strokes.orEmpty().filter { it.tags[Tags.KIND].let { k -> k != Tags.DOODLE && k != Tags.TABLE } && it.points.isNotEmpty() }
            .map { s -> s.points.maxOf { it.y } / d }.filter { it < over }.maxOrNull() ?: 0f
        val clear = page.copy(top = maxOf(from / d, written), bottom = (from + docInk.height) / d)
        figureWords.show(passages, clear, prefs.animate)
    }

    // ---------- calipers: the red tips settle on lines, edges and a selected curve's guides ----------

    private var caliperLinesFor: Laid? = null
    private var caliperPicked: Set<String> = emptySet()
    private var caliperLines: dev.voidfemme.hone.core.apparatus.LineSnapper? = null
    private var caliperCurves: List<dev.voidfemme.hone.core.apparatus.CurveGuide> = emptyList()

    /**
     * What the calipers can settle on: drawings, table lines and pictures' edges, and whatever is
     * selected (handwriting too), with the guides of its curves. Read again only when the layout
     * or the selection changes; while a selection is being dragged there is nothing to settle on.
     */
    private fun caliperTargets(): dev.voidfemme.hone.core.apparatus.CaliperTargets? {
        val l = laid ?: return null
        if (dragOffset != null) return null
        val picked = wordLayer.selected
        if (caliperLinesFor !== l || caliperPicked != picked) {
            caliperLinesFor = l
            caliperPicked = picked.toSet()
            val ids = if (picked.isEmpty()) emptySet() else selectedStrokeIds()
            val lines = ArrayList<FloatArray>()
            val curves = ArrayList<FloatArray>()
            for (s in l.strokes) {
                if (s.points.size < 2) continue
                val kind = s.tags[Tags.KIND]
                val mine = s.id in ids
                if (!mine && kind != Tags.DOODLE && kind != Tags.TABLE && kind != Tags.PICTURE) continue
                val xy = FloatArray(s.points.size * 2)
                s.points.forEachIndexed { i, p -> xy[2 * i] = p.x; xy[2 * i + 1] = p.y }
                // a picture's four edges are lines of their own, so its corners count as crossings
                if (kind == Tags.PICTURE) for (k in 0 until s.points.size - 1) lines += xy.copyOfRange(2 * k, 2 * k + 4) else lines += xy
                if (mine) curves += xy
            }
            caliperLines = dev.voidfemme.hone.core.apparatus.LineSnapper(lines)
            caliperCurves = dev.voidfemme.hone.core.apparatus.CurveGuide.of(curves)
        }
        val lines = caliperLines ?: return null
        val o = rectIn(docInk)
        return dev.voidfemme.hone.core.apparatus.CaliperTargets(lines, caliperCurves, o.left, o.top - scroll, resources.displayMetrics.density)
    }

    /** The centre of a selected circle or closed shape within [r] of [at] (the apparatus layer's px), for the ring to settle on. */
    private fun selectedCentre(at: android.graphics.PointF, r: Float): dev.voidfemme.hone.core.apparatus.LineSnapper.Snap? {
        if (wordLayer.selected.isEmpty()) return null
        val d = resources.displayMetrics.density
        val near = caliperTargets()?.centreNear(dev.voidfemme.hone.core.apparatus.Vec2(at.x / d, at.y / d), r / d) ?: return null
        return dev.voidfemme.hone.core.apparatus.LineSnapper.Snap(near.x * d, near.y * d, dev.voidfemme.hone.core.apparatus.LineSnapper.SnapKind.CROSSING)
    }

    /** A line of linked pivots, in the parts of it that are on the page: they go in as one drawing, one undo. */
    private fun apparatusLines(parts: List<List<android.graphics.PointF>>) {
        if (parts.isNotEmpty()) onStroke(apparatusInk(parts[0]), forceDoodle = true, more = parts.drop(1).map { apparatusInk(it) })
    }

    /** A line drawn with the apparatus: it joins the document as a drawing, like a line drawn in Draw. */
    private fun apparatusStroke(pts: List<android.graphics.PointF>) = onStroke(apparatusInk(pts), forceDoodle = true)

    private fun apparatusInk(pts: List<android.graphics.PointF>): InkStroke {
        val r = rectIn(penFrame)
        val times = apparatus.stampsFor(pts.size)
        val points = pts.mapIndexed { i, p -> dev.voidfemme.ink.InkPoint(p.x - r.left, p.y - r.top, 0.6f, 0f, 0f, times[i]) }
        return InkStroke(dev.voidfemme.hone.core.PackedPoints.of(points), penColour(Mode.DOODLE), Ui.dp(this, prefs.strokeWidthDp))
    }

    /** The paragraph the cursor is in (or the last one), or null for an empty document. */
    private fun cursorParagraph(): Int? {
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        return (c?.let { doc.position(anchorOf(it))?.first }) ?: doc.paragraphs.lastIndex.takeIf { it >= 0 }
    }

    /** Tab: the cursor's paragraph one level in ([delta] 1) or out (-1). */
    private fun tab(delta: Int) {
        putInWriting()
        Perf.input(if (delta > 0) "tab_in" else "tab_out")
        val p = cursorParagraph() ?: return status("Nothing to indent yet")
        val before = doc.paragraphs[p].indent
        val after = (before + delta).coerceIn(0, MAX_INDENT)
        if (after == before) return status(if (delta > 0) "Indented as far as it goes" else "Already at the margin")
        edit { doc = doc.withIndent(p, delta) }
        status(if (after == 0) "At the margin" else "Indented $after level${if (after == 1) "" else "s"}")
    }

    /**
     * Backspace / Delete around the cursor: the word or drawing behind or ahead of it. At the
     * start of a paragraph, behind takes away an empty line above it, or joins it onto the
     * paragraph before; at its end, ahead does the same with the next one. With no cursor,
     * behind works back from the end of the writing.
     */
    private fun deleteAtCaret(behind: Boolean) {
        putInWriting()
        Perf.input(if (behind) "delete_behind" else "delete_ahead")
        if (deleteTyped(behind)) return
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        if (c == null) {
            if (!behind) return status("Nothing ahead: the cursor is at the end")
            if (returns > 0) { returns--; status("One ↵ taken away"); updateBack(); display(); return }
            val last = doc.paragraphs.lastOrNull()?.items?.lastOrNull() ?: return status("Nothing to delete")
            edit { doc = doc.remove(setOf(last.id)) }
            return
        }
        // in a table's cell: only that cell's words (never the table itself)
        doc.tableOf(anchorOf(c))?.let { t ->
            if (c is Where.InCell) return status("The cell is empty")
            val ci = t.cellOf(anchorOf(c))
            val list = t.cells.getOrNull(ci) ?: return
            val at = list.indexOfFirst { it.id == anchorOf(c) }
            val r = (if (c is Where.Before) at else at + 1) - (if (behind) 1 else 0)
            if (r !in list.indices) return
            val left = list.getOrNull(r - 1); val right = list.getOrNull(r + 1)
            edit { doc = doc.remove(setOf(list[r].id)) }
            caret = left?.let { Where.After(it.id) } ?: right?.let { Where.Before(it.id) } ?: Where.InCell(t.id, ci)
            display()
            return
        }
        val (p, i) = doc.position(anchorOf(c)) ?: return
        val items = doc.paragraphs[p].items
        val gap = if (c is Where.Before) i else i + 1
        val r = if (behind) gap - 1 else gap
        if (r in items.indices) {
            val left = items.getOrNull(r - 1); val right = items.getOrNull(r + 1)
            val keep: Where? = left?.let { Where.After(it.id) } ?: right?.let { Where.Before(it.id) }
                ?: doc.paragraphs.getOrNull(p - 1)?.items?.lastOrNull()?.let { Where.After(it.id) }
            edit { doc = doc.remove(setOf(items[r].id)) }
            caret = keep
            updateBack(); display()
            return
        }
        // at a paragraph's edge: the line break itself
        val q = if (behind) p else p + 1
        val para = doc.paragraphs.getOrNull(q) ?: return status(if (behind) "Nothing behind: the start of the document" else "Nothing ahead: the end of the document")
        if (q == 0) return status("Nothing behind: the start of the document")
        if (para.blank > 0) edit { doc = doc.addBlank(para.items.first().id, -1) }
        else edit { doc = doc.joinWithPrevious(q) }
        status(if (para.blank > 0) "An empty line taken away" else "Joined onto the line above")
    }

    /**
     * Format ▸ list: the selected paragraphs made into a bulleted or numbered list (their
     * marker written in your hand), or, if they all are one already, taken out of it. A
     * paragraph that has the other kind of marker changes to this one.
     */
    private fun setList(ids: Set<Long>, kind: Lists.Kind) {
        val idxs = ids.mapNotNull { doc.position(it)?.first }.toSortedSet().toList()
        if (idxs.isEmpty()) return
        Perf.input("format", "what" to "list_$kind")
        val had = idxs.associateWith { Lists.markerOf(doc.paragraphs[it]) }
        val allOn = had.values.all { it?.second?.kind == kind }
        if (allOn) {
            val drop = had.values.mapNotNull { it?.first?.id }.toSet()
            edit { doc = doc.remove(drop) }
            refillMenu()
            return
        }
        // numbers carry on from a numbered item just above at the same level; each level
        // (tabbed in) counts on its own, and a sub-list starts again at 1 under each item
        val counts = HashMap<Int, Int>()
        val plan = idxs.map { i ->
            val old = had[i]
            val level = doc.paragraphs[i].indent
            counts.keys.filter { it > level }.forEach { counts.remove(it) }
            val n = counts[level] ?: (doc.listAbove(i)?.takeIf { it !in idxs }?.let { a ->
                Lists.markerOf(doc.paragraphs[a])?.second?.takeIf { it.kind == Lists.Kind.NUMBER }?.value } ?: 0)
            counts[level] = n + 1
            val text = if (kind == Lists.Kind.BULLET) "-" else "${n + 1}."
            Triple(doc.paragraphs[i].items.first().id, old?.first?.id, text)
        }
        val (xh, slant, color, width) = typeStyle()
        engine.run({ plan.map { (_, _, t) -> engine.type(t, xh, slant, color, width, mapOf(Tags.AUTO_MARKER to "1")) } }, name = "engine.list_markers") { r ->
            val made = r.getOrNull() ?: return@run
            edit {
                plan.forEachIndexed { k, (first, oldMarker, _) ->
                    val nw = made[k].words.singleOrNull() ?: return@forEachIndexed
                    val ref = doc.find(first) as? DocWord
                    val sized = nw.copy(size = (doc.find(oldMarker ?: first) as? DocWord)?.size ?: ref?.size ?: nw.size)
                    doc = if (oldMarker != null) doc.replace(setOf(oldMarker), listOf(sized)) else doc.insert(Where.Before(first), listOf(sized))
                }
            }
            idxs.lastOrNull()?.let { renumberFrom(it) }
            refillMenu()
        }
    }

    private fun makeCanvas(index: Int) {
        canvas?.release()
        penFrame.removeAllViews()
        val c = InkCanvas.backends[index.coerceIn(0, InkCanvas.backends.lastIndex)].second(this)
        c.view.setBackgroundColor(Color.TRANSPARENT)   // the paper shows through
        c.color = penColour(mode)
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
            is DocTable -> item.lines.forEach { out[it.id] = it }
        }
        return out
    }

    /** One letter (x-height) of the document on screen, px: your letter size, or on paper, the paper's scale. */
    private fun docXf(): Float = pageScale()?.toFloat() ?: Ui.dp(this, prefs.docXhDp)

    /** Page layout: px a letter, so the paper fits the screen's width with a strip of desk either side; null when it flows. */
    private fun pageScale(width: Double? = canvas?.view?.width?.toDouble()): Double? {
        val p = doc.meta.page ?: return null
        val w = width?.takeIf { it > 0 } ?: return Ui.dp(this, prefs.docXhDp).toDouble()
        return maxOf(1.0, (w - 2 * deskPx()) / p.widthXh)
    }
    private fun deskPx() = Ui.dp(this, 10f).toDouble()

    private fun flowSettings(width: Double) = FlowSettings(
        // a fixed text width: lines wrap at it, whatever the screen's width
        width = if (doc.meta.page != null) width else prefs.docColumn.takeIf { it > 0f }?.let { minOf(width, (it + 2 * prefs.docMargin) * docXf().toDouble()) } ?: width,
        xHeight = (pageScale(width.takeIf { it > 0 } ?: canvas?.view?.width?.toDouble()) ?: Ui.dp(this, prefs.docXhDp).toDouble()),
        lineSpacing = prefs.docLineSpacing.toDouble(),
        margin = prefs.docMargin.toDouble(),
        paragraphGap = prefs.docParagraphGap.toDouble(),
        indent = prefs.docIndent.toDouble(),
        grid = if (prefs.gridMode) gridCell() else null,
    )

    /** Grid mode's cell width (x-heights), read from the settings once until they change. */
    private var gridCellCache: Double? = null
    private fun gridCell(): Double {
        val width = gridCellCache ?: prefs.tuning.cleanup.cellWidth.also { gridCellCache = it }
        // square, like a grid notebook's: a whole number of squares from one line of writing to the next
        val line = prefs.docLineSpacing.toDouble()
        return line / maxOf(1, Math.round(line / width).toInt())
    }

    /** The size your writing is measured at, which maps to the document's letter size. */
    private fun sourceXHeight(): Double = cleaned?.target?.xHeight
        ?: doc.words.map { it.metrics.xHeight }.sorted().let { if (it.isEmpty()) docXf().toDouble() else it[it.size / 2] }

    /**
     * The document laid out from its top (no scroll), kept until something it depends on
     * changes. Scrolling and dragging only move ink; writing only adds the new stroke.
     */
    /**
     * Words to glide into place for a new layout: ones just written, from where your pen
     * left them, and ones the change moved (a word put in before them, a line rewrapped),
     * from where they were. Nothing for a new document, a resize or a change of letter
     * size, when animations are off (here or in Android's settings), or when so much
     * moved that it would be a blur.
     */
    private fun movesFor(old: Laid?, new: Laid, shift: Float = 0f): List<DocInkView.Move> {
        // words just typed settle in from just above where they land (once: later layouts leave them be)
        val typedNow = HashSet(arriving)
        arriving.clear()
        if (old == null || !prefs.animate || !android.animation.ValueAnimator.areAnimatorsEnabled()) return emptyList()
        if (old.doc.id != new.doc.id || old.settings != new.settings || old.useClean != new.useClean || old.doc === new.doc) return emptyList()
        // [shift]: how far the page scrolled to hold the writing still, so words that kept their place don't glide
        val sh = shift.toDouble()
        val was = old.flow.placed.associate { it.key to if (sh == 0.0) it.box else it.box.copy(minY = it.box.minY + sh, maxY = it.box.maxY + sh) }
        val byId = HashMap<Long, InkStroke>(new.strokes.size * 2)
        for (s in new.strokes) byId[s.id] = s
        // where ink just written was (on screen then; the document's own coordinates now)
        val written = HashMap<Long, Box>()
        for (s in awaiting) boxOf(s)?.let { b -> written[s.id] = b.copy(minY = b.minY + scroll, maxY = b.maxY + scroll) }
        val out = ArrayList<DocInkView.Move>()
        var strokes = 0
        for (p in new.flow.placed) {
            val w = doc.wordByKey(p.key)
            val ids = w?.group?.strokes?.map { it.id } ?: continue
            val laid = ids.mapNotNull { byId[it] }
            if (laid.isEmpty()) continue
            val to = p.box
            if (w.id in typedNow && was[p.key] == null) {
                val X = docXf().toDouble()
                val from = Box(to.minX + 0.05 * to.width, to.minY - 0.8 * X, to.maxX - 0.05 * to.width, to.maxY - 0.8 * X - 0.1 * to.height)
                out.add(DocInkView.Move(laid, from, to, soft = true))
                strokes += laid.size
                continue
            }
            val from = was[p.key] ?: ids.mapNotNull { written[it] }.reduceOrNull { a, b -> a.union(b) } ?: continue
            if (kotlin.math.abs(from.minX - to.minX) < 1.5 && kotlin.math.abs(from.minY - to.minY) < 1.5 && kotlin.math.abs(from.width - to.width) < 1.5) continue
            out.add(DocInkView.Move(laid, from, to))
            strokes += laid.size
            if (strokes > 900) return emptyList()
        }
        return out
    }

    /** The scroll and document last put on screen (what ink still waiting on screen lines up with). */
    private var shownScroll = 0f
    private var shownDoc: String? = null

    /**
     * How far to scroll so a new layout doesn't move what you're looking at: the nearest
     * word above where you're working (ink still waiting, else the caret, else a third of
     * the way down) stays where it was on screen. After a pinch, the word above where the
     * fingers were stays at the spot the magnified page showed it. 0 when nothing on
     * screen above that point is in both layouts, or when the page is jumping anyway.
     */
    private fun anchorShift(old: Laid, new: Laid, h: Float): Float {
        val pinch = pinchSettle
        if (pinch == null && kotlin.math.abs(scroll - shownScroll) > h / 2) return 0f
        val ref = pinch?.first ?: waitingTop() ?: wordLayer.caret?.top ?: (h / 3f)
        val refDoc = (ref + shownScroll).toDouble()
        val top = shownScroll.toDouble()
        val cands = old.flow.placed.filter { it.box.maxY <= refDoc + 1.0 && it.box.maxY >= top && it.box.height > 0.0 }
            .sortedByDescending { it.box.maxY }.take(24)
        if (cands.isEmpty()) return 0f
        val now = HashMap<String, Box>(cands.size * 2)
        val want = cands.mapTo(HashSet()) { it.key }
        for (p in new.flow.placed) if (p.key in want) now[p.key] = p.box
        for (p in cands) {
            val q = now[p.key] ?: continue
            val wasOnScreen = (p.box.minY - top).toFloat()
            // where it should be on screen now: where it was, or where the magnified page showed it
            val target = if (pinch == null) wasOnScreen else pinch.first + (wasOnScreen - pinch.first) * pinch.second
            return (q.minY.toFloat() - target) - shownScroll
        }
        return 0f
    }

    /** The top of ink still waiting on screen (being written, held, or just put in); null if none. */
    private fun waitingTop(): Float? {
        var top = Float.POSITIVE_INFINITY
        fun look(ss: List<InkStroke>) { for (st in ss) for (pt in st.points) if (pt.y < top) top = pt.y }
        look(pending); for (h in held) look(h); look(awaiting)
        return top.takeIf { it.isFinite() }
    }

    /** The page scrolled by [d] px: ink still waiting on screen goes with it (up the screen for a positive [d]). */
    private fun slideWaitingInk(d: Float) {
        if (d == 0f) return
        if (pending.isEmpty() && held.isEmpty() && awaiting.isEmpty()) return
        val moved = shiftedInk(pending, -d); pending.clear(); pending.addAll(moved)
        for (i in held.indices) { val m = shiftedInk(held[i], -d); held[i].clear(); held[i].addAll(m) }
        awaiting = shiftedInk(awaiting, -d)
    }

    private class Laid(
        val doc: Doc, val cleaned: Engine.CleanResult?, val useClean: Boolean, val settings: FlowSettings,
        val faded: Set<Long>, val theme: Theme, val letters: Boolean,
        val flow: FlowResult, val strokes: List<InkStroke>, val tops: FloatArray, val bottoms: FloatArray,
        val words: List<ShownWord>,
        /** Headings, and where each is from the document's top (px). */
        val headings: List<Pair<Float, dev.voidfemme.hone.core.Heading>>,
        /** Page layout: the pages, and each box of text's room; null when it flows. */
        val pages: PagedResult? = null,
        val sheets: List<RectF> = emptyList(),
    )
    private var laid: Laid? = null
    /** A document waiting for the place to save its PDF. */
    private var pdfToSave: Doc? = null
    /** The document's ink on the canvas now (without ink still waiting to join). */
    /** The document's ink, painted once and slid on scroll (the canvas only has ink in motion). */
    private lateinit var docInk: DocInkView
    /** Euclid's words, on a construction chapter's drawing. */
    private lateinit var figureWords: FigureWords
    private var laidOnLayer: Laid? = null
    /** The layout the ruled lines were last worked out for. */
    private var ruledFor: Laid? = null
    /** Ink just added to the document, kept on the canvas where you wrote it until the layer shows it. */
    private var awaiting: List<InkStroke> = emptyList()
    private var awaitingUntil = 0
    /** A selection being dragged, drawn on the canvas where the finger has it. */
    private var dragging: List<InkStroke> = emptyList()
    private var displayPosted = false
    /** The scroll the apparatus last saw, so the cursor jumps (not slides) when the page scrolls. */
    private var apparatusScroll = 0f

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
        Perf.span("draw_pending", burst = true) { canvas?.setStrokes(awaiting + dragging + heldInk() + pending + extraOnScreen()) }
    }

    private fun displayNow(span: Perf.Span?) {
        val c = canvas ?: return
        val width = c.view.width.takeIf { it > 0 }?.toDouble() ?: return
        val r = cleaned
        val useClean = showClean && !peeking && r != null
        val settings = flowSettings(width)
        val faded = rewriting?.let { ids -> doc.words.filter { it.id in ids }.flatMapTo(HashSet()) { w -> w.group.strokes.map { it.id } } }.orEmpty()
        val prevLaid = laid
        var l = laid
        if (l == null || l.doc !== doc || l.cleaned !== r || l.useClean != useClean || l.settings != settings ||
            l.faded != faded || l.theme !== Ui.theme || l.letters != wordLayer.showLetters) {
            l = Perf.part("layout") { layOut(settings, r, useClean, faded) }
            laid = l
            span?.put("relayout", 1)
            // undone, erased or moved: the chapters read what is on the page now
            if (tutorial?.chapter != null) handler.post { tutorial?.poll() }
        }
        // a cursor carried across from the last document lands once this one is in (not its empty stand-in while it loads)
        if (loading == null) cursorAcross?.let { at -> cursorAcross = null; handler.post { landCursorAcross(at) } }
        // a drawing or picture that lands in the flow (old documents, pasted, pictures) is pinned where it is shown,
        // every time the page is shown, so it never moves or resizes with the text; only "In the line" ones stay in it
        if (loading == null && l.doc === doc && doc.meta.page == null) {
            val figs = doc.flowFigures().filter { it.wrap != Wrap.INLINE }
            if (figs.isNotEmpty()) {
                val X = l.settings.xHeight
                val spots = HashMap<Long, dev.voidfemme.hone.core.FigureSpot>()
                for (f in figs) l.flow.placed.firstOrNull { it.key == Flow.figureKey(f.strokes) }?.let { p ->
                    spots[f.id] = DocWrite.figureSpot(p.box, l.settings.margin * X, l.settings.top, X)
                }
                if (spots.isNotEmpty()) { doc = doc.pinFigures(spots); changed(); display(); return }
            }
        }
        docHeight = l.flow.height.toFloat()
        val h = c.view.height.toFloat()
        // opened by a link to a spot: that spot a third of the way down, from the layout you will see
        var jumped = false
        revealWord?.let { id ->
            val ready = loading == null && l.doc === doc && (revealForce || !showClean || peeking || cleanedFor === doc)
            if (ready) {
                revealWord = null; revealForce = false
                val w = doc.find(id) as? DocWord
                val p = w?.let { ww -> l.flow.placed.firstOrNull { it.key == ww.group.key } }
                if (p != null) { scroll = maxOf(0f, p.box.minY.toFloat() - h / 3f); jumped = true } else if (w == null) toast("That spot isn't there any more")
            }
        }
        // only a finger pulling at the top draws the tags drawer out (see userScroll); a jump
        // to something near the top, or a swipe coasting up, just stops at the top.
        // The page never moves by itself. A new layout (a word going in, the tidy-up arriving,
        // a new letter size) keeps the writing above where you're working where it was on
        // screen, and the end of the document can't pull the page up: only you move it.
        val sameDoc = prevLaid != null && prevLaid.doc.id == l.doc.id && shownDoc == l.doc.id
        val anchor = if (sameDoc && !jumped && prevLaid !== l) anchorShift(prevLaid!!, l, h) else 0f
        pinchSettle = null
        scroll += anchor
        val shown = shownScroll + anchor
        scroll = scroll.coerceIn(0f, maxOf(0f, docHeight - h * 0.5f, minOf(scroll, shown)))
        // ink still waiting on screen moves with the page when you scroll, so it goes in where you wrote it
        if (sameDoc) slideWaitingInk(scroll - shown)
        shownScroll = scroll
        shownDoc = l.doc.id
        paper.scroll = scroll
        if (tagsShown !== doc.meta) { tagsShown = doc.meta; refreshTags() }

        // the document's ink is a painted layer: a new layout paints it again, a scroll just slides it
        val drag = dragOffset
        val dragged = if (drag != null) (movingTable?.let { tableStrokeIds(it) } ?: selectedStrokeIds()) else emptySet()
        if (laidOnLayer !== l) {
            val before = laidOnLayer
            laidOnLayer = l
            val moves = Perf.part("motion") { movesFor(before, l, anchor) }
            if (moves.isNotEmpty()) span?.put("gliding", moves.size)
            val g = docInk.setContent(l.strokes, l.tops, l.bottoms, l.faded, dragged, moves)
            if (awaitingUntil == Int.MAX_VALUE) awaitingUntil = g
        } else {
            docInk.setHidden(dragged)
            // nothing new to wait for
            if (awaitingUntil == Int.MAX_VALUE) { awaiting = emptyList(); awaitingUntil = 0 }
        }
        docInk.setScroll(scroll)
        showFigureWords()
        refreshTableGlow(l)
        // where margin gestures (↑ ↓ for an empty line) go: away from the scrollbar
        docInk.sheets = l.sheets
        docInk.frameMark = l.pages?.let { pg ->
            val at = caret?.let { anchorOf(it) } ?: selectedItems().firstOrNull()?.id
            at?.let { doc.frameOf(it) }?.let { pg.frames[it.id] }?.let { b -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) }
        }
        docInk.gestureMargin = if (prefs.showMargin && l.pages == null) {
            val w = docInk.width.toFloat()
            val edge = (l.settings.margin * l.settings.xHeight).toFloat()
            if (prefs.scrollbar == "left") (w - edge) to true else edge to false
        } else null
        val squares = l.settings.grid != null && prefs.gridSquares
        if ((prefs.ruled || squares) && l.pages == null) {
            if (ruledFor !== l) {
                ruledFor = l
                val g = l.settings.grid.takeIf { squares }
                docInk.ruled = DocInkView.RuledLines(l.flow.baselines.map { it.toFloat() }, l.flow.lineHeight.toFloat(),
                    cell = ((g ?: 0.0) * l.settings.xHeight).toFloat(), left = (l.settings.margin * l.settings.xHeight).toFloat())
            }
        } else { ruledFor = null; docInk.ruled = null }
        val dy = -scroll
        dragging = if (drag == null) emptyList() else l.strokes.filter { it.id in dragged }.map { s ->
            s.withPoints(s.points.map { it.copy(x = it.x + drag.first, y = it.y + dy + drag.second) })
        }
        Perf.part("draw") { c.setStrokes(awaiting + dragging + heldInk() + pending + extraOnScreen()) }
        span?.put("strokes", l.strokes.size)

        if (findOpen) Perf.part("find") { refreshFind() }
        // where things are on screen, for writing, dragging and selecting
        val ddy = dy.toDouble()
        lastFlow = FlowResult(emptyList(), l.flow.placed.map { Placed(it.key, it.line, it.box.copy(minY = it.box.minY + ddy, maxY = it.box.maxY + ddy), it.anchorY + ddy) },
            l.flow.height, l.flow.boxes.mapValues { (_, b) -> b.copy(minY = b.minY + ddy, maxY = b.maxY + ddy) },
            l.flow.nextBaseline + ddy, l.flow.nextLeft, l.flow.lineHeight, emptyList(),
            l.flow.tables.mapValues { (_, g) -> TableGrid(g.cols, g.rows.map { it + ddy }) })
        // what the pen and fingers can touch: nothing on a locked (or hidden) layer
        if (untouchableFor !== doc) { untouchableFor = doc; untouchable = doc.untouchableKeys() }
        touchFlow = lastFlow?.touchable(untouchable)
        wordLayer.passThrough = untouchable
        wordLayer.words = Perf.part("overlay") { if (dy == 0f) l.words else l.words.map { it.shifted(dy) } }
        rail.update(docHeight, h, scroll, l.headings)
        if (outline.visibility == View.VISIBLE && outlineFor !== l) fillOutline()
        wordLayer.caret = lastFlow?.let { caretRect(it) }
        caretLine = lastFlow?.let { f -> wordLayer.caret?.let { caretLineAt(f, it) } }
        syncTypeField()
        if (::apparatus.isInitialized) {
            apparatus.caretChanged(caret != null)   // however the caret came or went
            // the calipers' guides lie on the selected ink, so they go where it goes
            if (wordLayer.selected.isNotEmpty() && (scroll != apparatusScroll || prevLaid !== l)) apparatus.invalidate()
            if (scroll != apparatusScroll) { apparatusScroll = scroll; apparatus.pageScrolled() }
        }
        wordLayer.pilcrow = lastFlow?.let { pilcrowAt(it) }
        // to-do boxes, ticked or not, and the words of ticked items
        lastFlow?.let { f ->
            val at = f.placed.associateBy { it.key }
            fun rect(w: DocWord) = at[w.group.key]?.box?.let { b -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) }
            // ticks and faint lines are part of the drawn page now
            wordLayer.todos = emptyList()
            wordLayer.struck = emptyList()
        }
        if (caret != null && doc.find(anchorOf(caret!!)) == null) { caret = null; updateBack() }
        refreshControls(l)
    }

    private fun layOut(settings: FlowSettings, r: Engine.CleanResult?, useClean: Boolean, faded: Set<Long>): Laid {
        // cleaned ink where there is some (words unchanged since the last cleanup), as written elsewhere
        val shown = HashMap(rawStrokes(doc))
        val frames = HashMap(doc.rawFrames())
        if (useClean) {
            for (s in r!!.strokes) if (shown.containsKey(s.id) && Tags.FONT !in s.tags) shown[s.id] = s
            frames.putAll(r.frames)
        }
        // on paper: centred on the screen, a strip of desk above the first page
        // hidden layers aren't laid out: not drawn, not in the way, nothing to tap
        val vd = shownDoc()
        val pages = vd.meta.page?.let { p ->
            PageFlow.place(vd, shown, frames, settings, maxOf(0.0, (settings.width - p.widthXh * settings.xHeight) / 2), deskPx(),
                sourceXHeight(), r?.target?.wordGap ?: 1.2, flowCache)
        }
        val laidOut = pages?.flow ?: Flow.place(vd.toFlow(), shown, frames, settings, sourceXHeight(), r?.target?.wordGap ?: 1.2, 0.0, vd.toBoxes(), flowCache)
        // drawn back to front, layer by layer
        val flow = vd.inDrawOrder(laidOut.strokes).let { st -> if (st === laidOut.strokes) laidOut else
            FlowResult(st, laidOut.placed, laidOut.height, laidOut.boxes, laidOut.nextBaseline, laidOut.nextLeft, laidOut.lineHeight, laidOut.baselines, laidOut.tables) }
        Perf.current()?.put("moved", flowCache.made)?.put("reused", flowCache.reused)
        // themed strokes and their heights, kept per stroke: a word that didn't move keeps them
        val t = Ui.theme
        val next = HashMap<Long, Themed>(flow.strokes.size * 2)
        val strokes = ArrayList<InkStroke>(flow.strokes.size)
        val tops = FloatArray(flow.strokes.size)
        val bottoms = FloatArray(flow.strokes.size)
        flow.strokes.forEachIndexed { i, s ->
            var col = if (s.tags[Tags.KIND] == Tags.DOODLE) t.doodleInk else t.ink
            if (s.id in faded) col = HexColor.withAlpha(col, 0x38)
            val c = themedCache[s.id]
            val e = if (c != null && c.src === s && c.color == col) c else {
                val (a, b) = dev.voidfemme.hone.core.MovedPoints.yRange(s.points)
                Themed(s, col, if (s.color == col) s else InkStroke(s.points, col, s.width, s.id, s.tags), a, b)
            }
            next[s.id] = e
            strokes.add(e.out); tops[i] = e.top; bottoms[i] = e.bottom
        }
        themedCache = next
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
        return Laid(doc, r, useClean, settings, faded, Ui.theme, letters, flow, strokes, tops, bottoms, words, headings,
            pages, pages?.sheets?.map { b -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) }.orEmpty())
    }

    /** Layout's moved strokes, reused by the next layout where nothing about a word changed. */
    private val flowCache = FlowCache()
    /** A stroke as shown: in the theme's colour, with its top and bottom (for painting only what's on screen). */
    private class Themed(val src: InkStroke, val color: Int, val out: InkStroke, val top: Float, val bottom: Float)
    private var themedCache = HashMap<Long, Themed>()

    /** Ink in the theme's colours (strokes keep their own colour on disk); [faded] drawn faint. */
    private fun themed(strokes: List<InkStroke>, faded: Set<Long> = emptySet()): List<InkStroke> {
        val t = Ui.theme
        return strokes.map { s ->
            var col = if (s.tags[Tags.KIND] == Tags.DOODLE) t.doodleInk else t.ink
            if (s.id in faded) col = HexColor.withAlpha(col, 0x38)
            if (s.color == col) s else InkStroke(s.points, col, s.width, s.id, s.tags)
        }
    }

    /**
     * One finger scrolling the page by [dy] (down is positive). Already at the top, pulling
     * further down draws the tags drawer out, but only past a dead zone and at half the
     * finger's speed, so an ordinary scroll up to the top never opens it. A swipe coasting
     * on stops at the top. Scrolling down the page closes an open drawer.
     */
    private fun userScroll(dy: Float) {
        if (wordLayer.isFlinging) {
            scroll -= dy
            if (scroll <= 0f) { scroll = 0f; wordLayer.stopFling() }
            display(); return
        }
        if ((scroll <= 0f && dy > 0f) || tagPull > 0f) {
            tagPull = (tagPull + dy).coerceAtLeast(0f)
            if (!tagsDrawer.isOpen) tagsDrawer.pullTo(((tagPull - Ui.dp(this, TAG_PULL_DEAD_DP)) * 0.5f).coerceAtLeast(0f))
            if (tagPull > 0f) { scroll = 0f; display(); return }
        }
        scroll -= dy
        if (scroll > 0f && tagsDrawer.openness > 0f) { tagsDrawer.close(); handler.postDelayed({ markKeys() }, 250) }
        display()
    }

    /** The finger let go: a drawer pulled more than halfway stays open, else it goes back. */
    private fun endTagPull() {
        if (tagPull <= 0f) return
        tagPull = 0f
        if (!tagsDrawer.isOpen) tagsDrawer.settle()
        handler.postDelayed({ markKeys() }, 250)
    }

    /** Where the page was when the latest finger touch began, to put back if the touch is called off. */
    private var touchStartScroll = 0f
    /** A pinch in progress: how much bigger the writing will be (1: no pinch), and the point it grows from. */
    private var pinchScale = 1f
    private var pinchX = 0f
    private var pinchY = 0f
    /** A pinch just let go: the next layout keeps the writing under [pinchY] where the pinch left it. */
    private var pinchSettle: Pair<Float, Float>? = null

    /**
     * Two fingers: pinch resizes the writing, dragging scrolls. While the fingers are down
     * the page is only magnified (cheap: a long document took up to 2 s to lay out again for
     * every step of a pinch); the writing is laid out at its new size once, when they lift.
     */
    private fun twoFinger(scale: Float, dy: Float, fx: Float, fy: Float) {
        Perf.input(if (scale != 1f) "pinch" else "scroll", mergeMs = 500)
        // on paper the paper sets the letter size (Page layout… changes it)
        if (scale != 1f && doc.meta.page == null) {
            if (pinchScale == 1f) { pinchX = fx; pinchY = fy }
            val now = prefs.docXhDp
            pinchScale = (pinchScale * scale).coerceIn(4f / now, 48f / now)
            showPinch()
        }
        // a drag while magnified moves the page as far as the fingers went on the glass
        scroll -= dy / pinchScale
        display()
    }

    /** The page's layers magnified by [pinchScale] around where the pinch started. */
    private fun showPinch() {
        for (v in listOf(paper, docInk, penFrame, wordLayer, controlLayer)) {
            v.pivotX = pinchX; v.pivotY = pinchY
            v.scaleX = pinchScale; v.scaleY = pinchScale
        }
    }

    /** The fingers lifted: a pinch becomes the new letter size, laid out once. */
    private fun pinchDone() {
        val s = pinchScale
        if (s == 1f) return
        pinchScale = 1f
        showPinch()
        if (kotlin.math.abs(s - 1f) < 0.02f) return
        // ink waiting on screen goes in at the size it was written, before the page changes size
        commitPending()
        pinchSettle = pinchY to s
        prefs.docXhDp = (prefs.docXhDp * s).coerceIn(4f, 48f)
        display()
    }

    /**
     * A touch was called off (the pen came near, so it was a hand; or Android called it a palm):
     * the page goes back to where it was when that touch began, and a pinch is dropped.
     */
    private fun touchCalledOff() {
        Perf.input("touch_called_off", "moved" to (scroll - touchStartScroll), "pinch" to pinchScale)
        if (pinchScale != 1f) { pinchScale = 1f; showPinch() }
        // a hand that pulled the tags drawer out lets it go back
        if (tagPull > 0f) { tagPull = 0f; if (!tagsDrawer.isOpen) tagsDrawer.pullTo(0f) }
        scroll = touchStartScroll
        display()
    }

    // ======================================================================
    // writing: ink waits where you wrote it, then joins the document
    // ======================================================================

    /** [more]: the other parts of the same line (a drawing): they wait and go in with it, however far off they are. */
    private fun onStroke(s: InkStroke, forceDoodle: Boolean = false, more: List<InkStroke> = emptyList()) {
        tutorial?.note(dev.voidfemme.hone.core.apparatus.tutorial.Event.PageStroke)
        val byButton = prefs.buttonDoodles && penFrame.buttonAtDown
        val doodle = forceDoodle || mode == Mode.DOODLE || byButton
        Perf.input("stroke", "mode" to if (rewriting != null) "rewrite" else if (doodle) "draw" else "write",
            // why it's a drawing (the timing log is how "my writing became a drawing" gets traced)
            "why" to when { !doodle -> "-"; forceDoodle -> "apparatus"; mode == Mode.DOODLE -> "draw-key"; else -> "side-button" },
            "pts" to s.points.size, "dur_ms" to s.durationMs, "waiting" to pending.size, "held" to held.size)
        // a drawing keeps the colour it was drawn in (unless that's the theme's, which follows the theme)
        val drawInk = prefs.drawInk
        fun drawing(d: InkStroke) = d.withPoints(d.points, d.tags + (Tags.KIND to Tags.DOODLE) +
            (if (drawInk != null) mapOf(Tags.INK to drawInk.toString()) else emptyMap()))
        val tagged = if (doodle) drawing(s) else s
        val next = HeldWords.next(writeStrip != null, rewriting != null, doodle, prefs.holdWords)
        // writing in the writing strip: everything waits, together, until Put in
        if (next == HeldWords.Next.PUT_IN) {
            pending.add(tagged); more.mapTo(pending) { drawing(it) }; drawPending(); handler.removeCallbacks(commitTask)
            return
        }
        val holding = next == HeldWords.Next.HOLD
        // a quote written just after the last word waits to see which word it goes with: the
        // next writing settles it (closing the word before, or opening what's written now)
        if (holding && !doodle && HeldWords.placeWaitingQuote(held, pending, tagged, writtenXh())) {
            Perf.input("quote_settled", "held" to held.size, "waiting" to pending.size)
        }
        if (holding && held.isNotEmpty()) {
            // a dot or cross on a word still held on screen goes with that word
            val i = HeldWords.pieceFor(held, pending, tagged, writtenXh())
            if (i != null) {
                Perf.input("mark_to_held", "piece" to i, "held" to held.size)
                held[i].add(tagged)
                drawPending()
                restartHoldPause()
                return
            }
            // a line under words held on screen: they go in underlined
            if (pending.isEmpty() && underlineHeld(tagged)) return
        }
        // a line drawn under words already in the document underlines them
        if (rewriting == null && !doodle && (pending.isEmpty() || farFromPending(tagged)) && lateUnderline(tagged)) return
        // a dot, cross or punctuation drawn onto a word (not part of something being written) joins that word
        // (but the second tick of a quote stays with the first, which waits for its word)
        if (rewriting == null && !doodle && !HeldWords.quoteWith(pending, tagged, writtenXh()) &&
            (pending.isEmpty() || farFromPending(tagged) || lateCross(tagged) || offPending(tagged)) && attachToWord(tagged)) return
        // somewhere else (another line, well to one side, a drawing): what's waiting goes in first
        if (rewriting == null && (pending.isNotEmpty() || held.isNotEmpty()) && farFromPending(tagged) && !joinsTable(tagged)) commitPending()
        pending.add(tagged)
        more.mapTo(pending) { drawing(it) }
        drawPending()
        handler.removeCallbacks(commitTask)
        handler.removeCallbacks(settleTask)
        // a rewrite waits for Done; ordinary writing joins the document after a short pause, or
        // (holding words) waits on screen after it, until more words or a longer pause push it in
        if (rewriting == null) {
            if (holding) handler.postDelayed(settleTask, 900L + tableWait())
            else handler.postDelayed(commitTask, (if (doodle) 1400L else 900L + markWait()) + tableWait())
        }
        if (HoneNotes.chapterOf(doc.id) != null) { tutorial?.poll(); showFigureWords() }
    }

    /**
     * Words held on screen are where you wrote them on the screen as it is now: before the
     * page moves under them they go in (else they'd go in where the page has moved to).
     */

    /**
     * Before anything other than writing (a tray key, a tap that moves the cursor, a
     * selection, undo, a cursor key): words held on screen, and the word being written, go
     * in first, where they were written. Else they'd go in later at wherever the cursor had
     * moved to, or after a ↵ or delete meant to come after them. The writing strip keeps
     * its ink until Put in, and a rewrite until Done, as before.
     */
    private fun putInWriting() {
        if (held.isEmpty() && pending.isEmpty()) return
        if (writeStrip != null || rewriting != null) return
        commitPending()
    }

    /** A dot or cross that isn't on the word being written (so it may be a word's already in). */
    private fun offPending(s: InkStroke): Boolean {
        val xh = writtenXh()
        return pending.isNotEmpty() && HeldWords.isMark(s, xh) && !HeldWords.nearPending(pending, s, xh)
    }

    /** Your letters' size as written (px on screen): what nearness to waiting ink is measured in. */
    private fun writtenXh(): Double = maxOf(sourceXHeight(), docXf().toDouble())

    /**
     * After a short pause: the piece just written waits on screen with the others, and the
     * oldest goes in once too many wait. Drawings, table lines and gestures (↵, ↑ ↓ in the
     * margin) go in at once, with everything before them.
     */
    private fun settlePending() {
        handler.removeCallbacks(settleTask)
        if (pending.isEmpty() || loading != null) return
        if (HeldWords.next(writeStrip != null, rewriting != null, false, prefs.holdWords) == HeldWords.Next.PUT_IN) return
        if (rewriting != null) return
        val hold = prefs.holdWords
        val xh = writtenXh()
        val piece = ArrayList(pending)
        val special = hold <= 0 || tableEdit != null ||
            piece.any { it.tags[Tags.KIND] == Tags.DOODLE || Tables.lineLike(it, xh) } ||
            (1..minOf(3, piece.size)).any { n -> Gestures.isReturn(piece.takeLast(n), xh, engine.learnedReturns) } ||
            (piece.size <= 3 && Gestures.lineArrow(piece, xh) != 0) ||
            returnBeforeDash(piece, xh) != null
        if (special) return commitPending()
        pending.clear()
        held.add(piece)
        while (held.size > hold) {
            val oldest = held.removeAt(0)
            Perf.span("commit") { span -> span?.put("strokes", oldest.size)?.put("held", held.size); commitNow(oldest) }
        }
        drawPending()
        restartHoldPause()
    }

    /** Everything held on screen goes in after a longer pause (any other action puts it in sooner). */
    private fun restartHoldPause() {
        handler.removeCallbacks(commitTask)
        handler.postDelayed(commitTask, prefs.holdPauseMs.toLong())
    }

    /**
     * A line drawn under words held on screen: the pieces it's under become one, with the
     * line last, so they go in underlined ([commitNow] reads the line as an underline).
     */
    private fun underlineHeld(s: InkStroke): Boolean {
        val b = boxOf(s) ?: return false
        val xh = writtenXh()
        if (!Underlines.looksLike(s, b, xh)) return false
        val under = held.indices.filter { i ->
            val r = Box.of(held[i].flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } })
            r != null && minOf(r.maxX, b.maxX) - maxOf(r.minX, b.minX) > 0
        }
        if (under.isEmpty()) return false
        val first = under.first()
        val last = under.last()
        val merged = ArrayList<InkStroke>()
        for (i in first..last) merged.addAll(held[i])
        if (!underlineUnder(s, merged, xh)) return false
        merged.add(s)
        for (i in last downTo first) held.removeAt(i)
        held.add(first, merged)
        Perf.input("underline_by_hand", "held" to true)
        drawPending()
        restartHoldPause()
        return true
    }

    /**
     * Extra time before the waiting ink joins the document when it looks like an i or a t
     * still waiting for its dot or cross, so the mark goes in (and is read) with its word.
     */
    private fun markWait(): Long {
        val extra = prefs.markWaitMs
        if (extra <= 0 || pending.isEmpty()) return 0L
        val owes = Perf.part("mark_wait") { dev.voidfemme.hone.core.MarkWait.owesMark(pending, sourceXHeight()) }
        return if (owes) extra.toLong() else 0L
    }

    /**
     * A t's cross written late, after you'd started the next word: a thin, level bar
     * lying across a word already in the document, and not across the ink still
     * waiting to join. It goes to that word now; before, it joined the new word's ink
     * and showed up as a stray dash.
     */
    private fun lateCross(s: InkStroke): Boolean {
        val b = boxOf(s) ?: return false
        val X = docXf().toDouble()
        if (b.height > 0.35 * X || b.width < 0.3 * X || b.width > 3.2 * X) return false
        // across the waiting ink: that word's own cross
        val w = Box.of(pending.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } })
        if (w != null && minOf(w.maxX, b.maxX) - maxOf(w.minX, b.minX) > 0.3 * b.width && b.centerY in (w.minY - 0.5 * X)..(w.maxY + 0.5 * X)) return false
        val placed = touchFlow?.placed ?: return false
        return placed.any { p -> b.centerX in p.box.minX..p.box.maxX && b.centerY in (p.box.minY - 0.4 * X)..(p.box.maxY + 0.4 * X) }
    }

    /**
     * Whether a line drawn last looks like it's under the waiting ink [rest]: low on the
     * letters above it, not off to one side (a dash after a word) or high up (a t's
     * cross). Which words it underlines is settled once they're found ([placeInk]).
     */
    private fun underlineUnder(line: InkStroke, rest: List<InkStroke>, xh: Double): Boolean {
        val b = boxOf(line) ?: return false
        // the ink it's under, near it: the bottom of those letters (descenders can cross it)
        val near = rest.filter { s -> boxOf(s)?.let { it.maxX > b.minX && it.minX < b.maxX } == true }
        val r = Box.of(near.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return false
        // the waiting ink is as big as you wrote it: your usual letter size
        if (!Underlines.looksLike(line, b, xh)) return false
        if (b.centerY < r.minY + 0.6 * r.height || b.centerY < r.maxY - 1.1 * xh || b.centerY > r.maxY + 1.0 * xh) return false
        val overlap = minOf(b.maxX, r.maxX) - maxOf(b.minX, r.minX)
        return overlap >= 0.6 * b.width
    }

    /** A line drawn under words already in the document: they're underlined (true), and the line isn't kept. */
    private fun lateUnderline(s: InkStroke): Boolean {
        val b = boxOf(s) ?: return false
        val X = docXf().toDouble()
        if (!Underlines.looksLike(s, b, X)) return false
        val placed = touchFlow?.placed ?: return false
        val under = placed.filter { p ->
            val w = doc.wordByKey(p.key) ?: return@filter false
            val wx = X * w.size
            // just below the line the word sits on, and across most of it
            b.centerY in (p.anchorY - 0.15 * wx)..(p.anchorY + 0.75 * wx) && Underlines.covers(b, p.box)
        }
        if (under.isEmpty()) return false
        val ids = under.mapNotNull { doc.wordByKey(it.key)?.id }.toSet()
        Perf.input("underline_by_hand", "late" to true, "words" to ids.size)
        edit { doc = doc.styled(ids) { it.copy(underline = true) } }
        return true
    }

    // ---------- links ----------

    /** A tap on a linked word: where it goes, and Open, Edit or Remove. False if it isn't a link. */
    private fun tapLink(key: String): Boolean {
        // a linked drawing: tap it
        if (key.startsWith("f:")) {
            val fig = doc.figureByKey(key) ?: return false
            val l = fig.link ?: return false
            Perf.input("tap_link", "kind" to dev.voidfemme.hone.core.Links.kind(l).name, "drawing" to true)
            val tgt = WordStyle.linkedDoc(l)
            val b = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.label(context, dev.voidfemme.hone.core.Links.describe(l), 13f))
                addView(Ui.label(context, if (tgt != null) "…" else l, 17f).also { t ->
                    t.typeface = Ui.serif
                    if (tgt != null) DocIo.run({ DocIo.load(engine.store, tgt).title() }) { r ->
                        t.text = r.getOrNull()?.takeIf { tgt in docIds() } ?: "(not there any more)"
                    }
                })
            }
            cards.sheet("Link", b, listOf(
                CardLayer.Action("Remove") { edit { doc = doc.linked(setOf(fig.id), null) }; true },
                CardLayer.Action("Edit") { askLink(setOf(fig.id)); true },
                CardLayer.Action("Open", primary = true) { openLink(l); true },
            ))
            return true
        }
        val w = doc.wordByKey(key) ?: return false
        val link = w.style.link ?: return false
        Perf.input("tap_link", "kind" to dev.voidfemme.hone.core.Links.kind(link).name)
        // the whole run of words with this link
        val run = linkRun(w)
        val target = WordStyle.linkedDoc(link)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.label(context, dev.voidfemme.hone.core.Links.describe(link), 13f))
            addView(Ui.label(context, if (target != null) "…" else link, 17f).also { t ->
                t.typeface = Ui.serif
                if (target != null) DocIo.run({ DocIo.load(engine.store, target).title() }) { r ->
                    t.text = r.getOrNull()?.takeIf { target in docIds() } ?: "(not there any more)"
                }
            })
        }
        cards.sheet("Link", body, listOf(
            CardLayer.Action("Remove") { edit { doc = doc.linked(run, null) }; true },
            CardLayer.Action("Edit") { askLink(run); true },
            CardLayer.Action("Open", primary = true) { openLink(link); true },
        ))
        return true
    }

    /** [w] and the words either side of it with the same link. */
    private fun linkRun(w: DocWord): Set<Long> {
        val flat = doc.words
        val i = flat.indexOfFirst { it.id == w.id }
        if (i < 0) return setOf(w.id)
        var a = i; var b = i
        while (a > 0 && flat[a - 1].style.link == w.style.link) a--
        while (b < flat.lastIndex && flat[b + 1].style.link == w.style.link) b++
        return flat.subList(a, b + 1).mapTo(LinkedHashSet()) { it.id }
    }

    /** Documents you followed links from, newest last, for Back to return to (and where you were in each). */
    private val trail = ArrayList<Pair<String, Float>>()
    /** A word to bring into view once the document opening now has loaded. */
    private var jumpTo: Long? = null
    /** The word to put a third of the way down once the final layout is there (see displayNow). */
    private var revealWord: Long? = null
    private val revealGiveUp = Runnable { if (revealWord != null) { revealForce = true; display() } }
    private var revealForce = false

    private fun openLink(link: String) {
        val target = WordStyle.linkedDoc(link)
        if (target != null) {
            if (target !in docIds()) return toast("That document isn't there any more")
            val word = WordStyle.linkedWord(link)
            if (target == doc.id) return word?.let { showWord(it) } ?: Unit
            trail.add(doc.id to scroll)
            jumpTo = word
            updateBack()
            return openDoc(target)
        }
        val kind = dev.voidfemme.hone.core.Links.kind(link)
        val uri = android.net.Uri.parse(dev.voidfemme.hone.core.Links.address(link))
        val intent = Intent(Intent.ACTION_VIEW, uri)
        if (kind == dev.voidfemme.hone.core.Links.Kind.FILE) {
            // a file you picked: whatever app opens its kind, allowed to read it
            intent.setDataAndType(uri, contentResolver.getType(uri) ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val readable = runCatching { contentResolver.openInputStream(uri)?.close() }.isSuccess
            if (!readable) return toast("That file can't be opened any more (moved, deleted, or the permission was taken back)")
        }
        // any app that takes the address: a browser, mail, maps, another app's link
        runCatching { startActivity(intent) }.onFailure { toast("No app here opens that kind of link") }
    }

    /** Scrolls so word [id] is in view, a third of the way down. */
    private fun showWord(id: Long) {
        val w = doc.find(id) as? DocWord ?: return toast("That spot isn't there any more")
        val p = lastFlow?.placed?.firstOrNull { it.key == w.group.key } ?: return
        val h = canvas?.view?.height ?: return
        scroll += p.box.minY.toFloat() - h / 3f
        display()
    }

    /** Back after following a link: the document you came from, where you were. */
    private fun followBack(): Boolean {
        val (id, at) = trail.removeLastOrNull() ?: return false
        if (id !in docIds()) return followBack()
        Perf.input("link_back")
        openDoc(id)
        handler.post { scroll = at; display() }
        updateBack()
        return true
    }

    /**
     * Where [ids] link to: any address (web, mail, tel:, geo:, another app's link), a file
     * you pick, one of your documents, or a heading in one.
     */
    private fun askLink(ids: Set<Long>) {
        val current = doc.words.firstOrNull { it.id in ids }?.style?.link ?: doc.allFigures().firstOrNull { it.id in ids }?.link
        val field = Ui.field(this, current?.takeIf { WordStyle.linkedDoc(it) == null } ?: "").apply {
            hint = "An address: https://…, mailto:…, geo:…"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val kindLabel = Ui.muted(this, "", 12f).apply { setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 2f), 0, 0) }
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) {
                val t = e?.toString()?.trim().orEmpty()
                kindLabel.text = if (t.isEmpty()) "" else dev.voidfemme.hone.core.Links.describe(t)
            }
        })
        var close: () -> Unit = {}
        fun set(link: String) { edit { doc = doc.linked(ids, link) }; close() }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(kindLabel)
            addView(Ui.row(context, Ui.button(context, "Pick a file…") {
                linkFileFor = ids
                close()
                runCatching {
                    pickLinkFile.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))
                }.onFailure { toast("No app here offers files") }
            }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(context, 6f) })
            // a link to a document that doesn't exist yet: made now, empty, named for the linking words (or what's typed)
            addView(Ui.row(context, Ui.button(context, "New document…") {
                val typed = field.text.toString().trim().takeIf { it.isNotEmpty() && !it.contains(':') }
                val said = doc.words.filter { it.id in ids }.joinToString(" ") { it.text?.text ?: "" }.trim().takeIf { it.isNotEmpty() && it != "…" }
                val id = makeDoc(typed ?: said ?: "")
                set(WordStyle.docLink(id))
                toast("Made a new document; tap the link to open it")
            }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(context, 6f) })
            addView(Ui.label(context, "Or one of your documents (▸ for its headings)", 13f).apply { setPadding(0, Ui.dpi(context, 12f), 0, Ui.dpi(context, 4f)) })
            addView(android.widget.ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(-1, Ui.dpi(context, 240f)))
        }
        list.addView(Ui.muted(this, "Looking…"))
        val here = doc.id
        DocIo.run({ DocBriefs.all(engine.store, cacheDir, docIds()).map { (id, b) -> Triple(id, b.title, b.heads) } }) { r ->
            list.removeAllViews()
            val docs = r.getOrNull().orEmpty()
            for ((id, title, heads) in docs) {
                val label = if (id == here) "$title (this one)" else title
                val sub = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(Ui.dpi(context, 24f), 0, 0, 0) }
                for ((wid, text) in heads) sub.addView(Ui.button(this, "§ $text") { set(WordStyle.docLink(id, wid)) }.also {
                    Ui.setActive(it, current == WordStyle.docLink(id, wid))
                })
                val row = Ui.row(this,
                    Ui.button(this, label) { set(WordStyle.docLink(id)) }.also { Ui.setActive(it, current == WordStyle.docLink(id)) },
                    *(if (heads.isNotEmpty()) arrayOf(Ui.button(this, "▸ ${heads.size}") { b ->
                        sub.visibility = if (sub.visibility == View.GONE) View.VISIBLE else View.GONE
                        (b as? TextView)?.text = (if (sub.visibility == View.VISIBLE) "▾ " else "▸ ") + heads.size
                    }) else emptyArray()))
                list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dpi(this@DocActivity, 4f) })
                list.addView(sub)
            }
        }
        close = cards.sheet("Link to…", body, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Link", primary = true) {
                val t = field.text.toString().trim()
                if (t.isEmpty()) { toast("Type an address, pick a file, or pick a document"); false } else { set(t); true }
            },
        ))
    }

    /** The words a file link is being picked for. */
    private var linkFileFor: Set<Long>? = null

    /** Documents linking here: where, and what the linking words say. A tap opens it at them. */
    private fun showBacklinks() {
        val here = doc.id
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(Ui.muted(this, "Looking through your documents…"))
        var close: () -> Unit = {}
        DocIo.run<List<Triple<String, String, List<DocBriefs.Link>>>>({
            DocBriefs.all(engine.store, cacheDir, docIds()).mapNotNull { (id, b) ->
                val ws = b.links.filter { it.target == here }
                if (id == here || ws.isEmpty()) null else Triple(id, b.title, ws)
            }
        }) { r ->
            list.removeAllViews()
            val found = r.getOrNull().orEmpty()
            if (found.isEmpty()) list.addView(Ui.muted(this, "No other document links here yet."))
            for ((id, title, ws) in found) {
                val said = ws.joinToString(" ") { it.said }.take(80)
                list.addView(Ui.button(this, "$title  ·  “$said”") {
                    close()
                    trail.add(doc.id to scroll); jumpTo = ws.first().word; updateBack()
                    openDoc(id)
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dpi(this@DocActivity, 4f) })
            }
        }
        Perf.input("backlinks")
        close = cards.sheet("Linking here", android.widget.ScrollView(this).apply { addView(list) }, listOf(CardLayer.Action("Close")))
    }

    // ---------- formatting ----------

    private fun refillMenu() { selectionShown = emptySet(); updateSelectionMenu() }

    /** Bold, italic, colours, headings, quotes, links and wrapping, for the selected words. */
    private fun fillFormatMenu(words: List<DocWord>) {
        val menu = selectionMenu
        val ids = words.mapTo(LinkedHashSet()) { it.id }
        // the words as they are now (the selection keeps its keys through style changes)
        fun now() = doc.words.filter { it.id in ids }
        fun restyle(f: (WordStyle) -> WordStyle) { edit { doc = doc.styled(ids, f) }; refillMenu() }
        fun toggle(label: String, on: (WordStyle) -> Boolean, set: (WordStyle, Boolean) -> WordStyle, look: (TextView) -> Unit) =
            Ui.button(this, label) { val all = now().all { on(it.style) }; Perf.input("format", "what" to label); restyle { set(it, !all) } }.also {
                look(it); Ui.setActive(it, now().all { w -> on(w.style) })
            }
        val row1 = Ui.row(this,
            toggle("B", { it.bold }, { s, v -> s.copy(bold = v) }) { it.typeface = android.graphics.Typeface.create(Ui.serif, android.graphics.Typeface.BOLD) },
            toggle("I", { it.italic }, { s, v -> s.copy(italic = v) }) { it.typeface = android.graphics.Typeface.create(Ui.serif, android.graphics.Typeface.ITALIC) },
            toggle("U", { it.underline }, { s, v -> s.copy(underline = v) }) { it.paintFlags = it.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG },
            toggle("S", { it.strike }, { s, v -> s.copy(strike = v) }) { it.paintFlags = it.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG },
            Ui.dot(this),
            Ui.button(this, if (words.any { it.style.link != null }) "Link ✓" else "Link…") { askLink(ids) },
            // everything but links: marks, colours, quotes, and the paragraphs back to plain text
            Ui.button(this, "Clear formatting") {
                Perf.input("format", "what" to "clear")
                edit {
                    for (p in doc.paragraphsOf(ids)) doc = doc.withHeading(p, 0)
                    doc = doc.styled(ids) { it.copy(bold = false, italic = false, underline = false, strike = false, ink = null, highlight = null, quote = false) }
                }
                refillMenu()
            },
            Ui.button(this, "◂ Back") { formatOpen = false; refillMenu() },
        )
        menu.addView(row1)
        // colours: ink and highlight
        fun swatch(c: Int?, label: String, active: Boolean, apply: () -> Unit) = Ui.button(this, label) { apply() }.also { b ->
            if (c != null) b.setTextColor(HexColor.withAlpha(c, 0xff))
            Ui.setActive(b, active)
        }
        val cur = now()
        val row2 = Ui.row(this, Ui.label(this, "Ink", 13f).apply { setPadding(Ui.dpi(context, 8f), 0, Ui.dpi(context, 4f), 0) })
        for ((c, name) in INK_COLOURS) row2.addView(swatch(c, if (c == null) "Aa" else "●", cur.all { it.style.ink == c }) { restyle { it.copy(ink = c) } }.apply { contentDescription = "$name ink" })
        menu.addView(row2)
        val row2b = Ui.row(this, Ui.label(this, "Highlight", 13f).apply { setPadding(Ui.dpi(context, 8f), 0, Ui.dpi(context, 4f), 0) })
        for ((c, name) in HIGHLIGHTS) row2b.addView(swatch(c, if (c == null) "∅" else "■", cur.all { it.style.highlight == c }) { restyle { it.copy(highlight = c) } }.apply { contentDescription = if (c == null) "No highlight" else "$name highlight" })
        menu.addView(row2b)
        // whole paragraphs: headings and quotes
        val paras = doc.paragraphsOf(ids)
        val levels = paras.map { p -> doc.headingMark(p)?.level ?: 0 }.toSet()
        val row3 = Ui.row(this)
        for ((level, label) in listOf(1 to "H1", 2 to "H2", 3 to "H3", 0 to "Text")) row3.addView(Ui.button(this, label) {
            Perf.input("format", "what" to "heading$level")
            edit { for (p in doc.paragraphsOf(ids)) doc = doc.withHeading(p, level) }
            refillMenu()
        }.also { Ui.setActive(it, levels == setOf(level)) })
        row3.addView(Ui.dot(this))
        val quoted = paras.isNotEmpty() && paras.all { p -> p.items.filterIsInstance<DocWord>().all { it.style.quote } }
        row3.addView(Ui.button(this, "❝ Quote") {
            val all = doc.paragraphsOf(ids).flatMap { p -> p.items.filterIsInstance<DocWord>().map { it.id } }.toSet()
            edit { doc = doc.styled(all) { it.copy(quote = !quoted) } }
            refillMenu()
        }.also { Ui.setActive(it, quoted) })
        menu.addView(row3)
        // lists and indent: the paragraphs' markers written in your hand
        val kinds = paras.map { Lists.markerOf(it)?.second?.kind }.toSet()
        val row3b = Ui.row(this,
            Ui.button(this, "• List") { setList(ids, Lists.Kind.BULLET) }.also { Ui.setActive(it, kinds == setOf(Lists.Kind.BULLET)) },
            Ui.button(this, "1. List") { setList(ids, Lists.Kind.NUMBER) }.also { Ui.setActive(it, kinds == setOf(Lists.Kind.NUMBER)) },
            Ui.dot(this),
            Ui.button(this, "⇤") { edit { for (i in ids.mapNotNull { doc.position(it)?.first }.toSet()) doc = doc.withIndent(i, -1) }; refillMenu() }.apply { contentDescription = "Indent less" },
            Ui.button(this, "⇥") { edit { for (i in ids.mapNotNull { doc.position(it)?.first }.toSet()) doc = doc.withIndent(i, +1) }; refillMenu() }.apply { contentDescription = "Indent more" },
        )
        menu.addView(row3b)
        // wrapping in marks, drawn in your hand where the library has them
        val row4 = Ui.row(this, Ui.label(this, "Wrap", 13f).apply { setPadding(Ui.dpi(context, 8f), 0, Ui.dpi(context, 4f), 0) })
        for ((open, close) in WRAPS) row4.addView(Ui.button(this, "$open…$close") { wrapSelection(now(), open, close) })
        if (words.any { w -> w.minor.any { it.tags.containsKey(NoteTags.WRAP) } }) row4.addView(Ui.button(this, "Unwrap") { unwrapSelection(now()) })
        menu.addView(row4)
    }

    /** The first and last of [words] get [open] before and [close] after. */
    private fun wrapSelection(words: List<DocWord>, open: String, close: String) {
        val order = doc.words.map { it.id }
        val sorted = words.sortedBy { order.indexOf(it.id) }
        val first = sorted.firstOrNull() ?: return
        val last = sorted.last()
        Perf.input("format", "what" to "wrap", "mark" to open)
        busy.run(engine, "Wrapping…", { engine.wrap(first, last, open, close) }, name = "engine.wrap") { r ->
            val (a, b) = r.getOrNull() ?: return@run toast("Couldn't draw that mark")
            edit {
                doc = doc.update(a.id) { a }
                if (b.id != a.id) doc = doc.update(b.id) { b }
            }
            refillMenu()
        }
    }

    /** Takes off marks Wrap added, and the same marks from the text. */
    private fun unwrapSelection(words: List<DocWord>) {
        edit {
            for (w in words) {
                val marks = w.minor.filter { it.tags.containsKey(NoteTags.WRAP) }
                if (marks.isEmpty()) continue
                // the box without the marks: one left of it opened, one right of it closed
                val keep = w.minor - marks.toSet()
                val core = Box.of((w.main + keep).flatMap { s -> s.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } })
                var t = w.text?.text
                for (m in marks.distinctBy { it.tags[NoteTags.WRAP] to (boxOf(it)?.centerX ?: 0.0) }) {
                    val ch = m.tags[NoteTags.WRAP] ?: continue
                    val before = core != null && (boxOf(m)?.centerX ?: 0.0) < core.centerX
                    if (t != null) t = if (before && t.startsWith(ch)) t.removePrefix(ch) else if (!before && t.endsWith(ch)) t.removeSuffix(ch) else t
                }
                doc = doc.update(w.id) { (it as DocWord).copy(minor = keep, text = it.text?.let { x -> if (t != null) x.copy(text = t) else x }) }
            }
        }
        refillMenu()
    }

    /**
     * A stroke well away from the waiting ink (or, with none being written, from the last
     * word held on screen) starts a new piece: what's waiting goes in first. Measured at
     * the size you write, not the document's letter size: a dot above a tall word used to
     * count as far from it, and pushed the word in on its own.
     */
    private fun farFromPending(s: InkStroke): Boolean {
        val ref = if (pending.isNotEmpty()) pending else held.lastOrNull() ?: return false
        return HeldWords.far(ref, s, writtenXh())
    }

    /** Everything waiting (held words, oldest first, then what's being written) joins the document where it was written, sized to fit. */
    private fun commitPending() {
        handler.removeCallbacks(commitTask)
        handler.removeCallbacks(settleTask)
        if ((pending.isEmpty() && held.isEmpty()) || rewriting != null || loading != null) return
        // a quote still waiting for a word after it closes the word before it
        HeldWords.closeWaitingQuote(held, pending, writtenXh())
        Perf.span("commit") { span ->
            span?.put("strokes", pending.size + held.sumOf { it.size })?.put("pieces", held.size + (if (pending.isEmpty()) 0 else 1))
            while (held.isNotEmpty()) commitNow(held.removeAt(0))
            if (pending.isNotEmpty()) {
                val ink = ArrayList(pending)
                pending.clear()
                commitNow(ink)
            }
        }
    }

    /** One piece of writing joins the document. */
    private fun commitNow(ink: List<InkStroke>) {
        // lines added to a table being edited: kept with it, not written into the text
        if (tableEdit != null) {
            tableExtra.addAll(shiftedInk(ink, scroll))
            display()
            return
        }
        awaiting = awaiting + ink
        awaitingUntil = Int.MAX_VALUE
        val xh = sourceXHeight()
        // a table drawn with the pen: its lines become a drawing (which glows: tap it to make
        // cells), whatever was written with them goes in as usual
        if (ink.count { Tables.lineLike(it, xh) } >= 2) {
            val found = Perf.part("table") { Tables.detect(ink, xh) }
            if (found != null) {
                Perf.input("table_drawn", "cols" to found.grid.columns, "rows" to found.grid.rowCount)
                placeDrawing(found.lines)
                if (found.rest.isNotEmpty()) placeInk(found.rest)
                return
            }
        }
        // ↑ or ↓ in the margin away from the scrollbar (the left, unless the scrollbar's
        // there): an empty line above or below the line beside it
        if (ink.size <= 3 && ink.none { it.tags[Tags.KIND] == Tags.DOODLE } && doc.meta.page == null) {
            val width = canvas?.view?.width?.toDouble() ?: 1000.0
            val edge = flowSettings(width).let { it.margin * it.xHeight }
            val right = prefs.scrollbar == "left"
            if (ink.all { st -> st.points.all { if (right) it.x > width - edge - 0.25 * xh else it.x < edge + 0.25 * xh } }) {
                val dir = Perf.part("gesture") { Gestures.lineArrow(ink, xh) }
                if (dir != 0) {
                    val ys = ink.flatMap { st -> st.points.map { it.y } }
                    emptyLineAt((ys.min() + ys.max()) / 2, below = dir < 0)
                    return
                }
            }
        }
        // a line drawn last, under what was just written: those words are underlined
        if (ink.size >= 2 && ink.none { it.tags[Tags.KIND] == Tags.DOODLE }) {
            val line = ink.last()
            val rest = ink.dropLast(1)
            if (underlineUnder(line, rest, xh)) { placeInk(rest, underline = line); return }
        }
        // ↵ then a dash (a new bullet's own dash) in the same piece: the ↵ is still a ↵
        returnBeforeDash(ink, xh)?.let { (at, n) ->
            val before = ink.take(at)
            if (before.isNotEmpty()) placeInk(before)
            paragraphBreak()
            placeInk(ink.drop(at + n))
            return
        }
        // ↵ at the end of what was written: the strokes before it (if any) go in first
        for (n in 1..minOf(3, ink.size)) {
            val tail = ink.takeLast(n)
            if (tail.any { it.tags[Tags.KIND] == Tags.DOODLE }) break
            if (Perf.part("gesture") { Gestures.isReturn(tail, xh, engine.learnedReturns) }) {
                val rest = ink.dropLast(n)
                if (rest.isNotEmpty()) placeInk(rest)
                paragraphBreak()
                return
            }
        }
        placeInk(ink)
    }

    /**
     * Where a ↵ sits in [ink] when only a dash follows it (written within the same pause):
     * its first stroke and how many strokes it takes. Without this the ↵ went in as text
     * beside the dash. Null if there is no such ↵.
     */
    private fun returnBeforeDash(ink: List<InkStroke>, xh: Double): Pair<Int, Int>? {
        for (at in 0 until ink.size - 1) for (n in 1..3) {
            val end = at + n
            if (end >= ink.size) break
            val rest = ink.drop(end)
            if (rest.size > 2 || ink.subList(at, end).any { it.tags[Tags.KIND] == Tags.DOODLE }) continue
            if (Dashes.isDash(listOf(rest[0]), emptyList(), xh) && Gestures.isReturn(ink.subList(at, end), xh, engine.learnedReturns)) return at to n
        }
        return null
    }

    /** New ink joins the document: words after the last word (or at the caret), drawings where you drew them. */
    private fun placeInk(ink: List<InkStroke>, underline: InkStroke? = null) {
        val box = Box.of(ink.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return display()
        val placed = lastFlow?.placed.orEmpty()
        val X = docXf().toDouble()
        val width = canvas?.view?.width?.toDouble() ?: 1000.0
        val wrap = DocWrite.wrapFor(placed, box, width)
        // keep the screen position, so the document's coordinates stay meaningful
        // only small marks (a period or a comma written after a pause): they follow a word
        val xh = sourceXHeight()
        val textOk = doc.textWritable()
        // quotation marks on their own (written late, before or after a word already in): on
        // that side of that word, not after whatever word the cursor is at
        if (textOk && doc.words.isNotEmpty() && underline == null && ink.size <= 4 && ink.all { QuoteMarks.tick(it, writtenXh()) } && attachQuote(ink)) return
        if (textOk && doc.words.isNotEmpty() && ink.all { it.tags[Tags.KIND] != Tags.DOODLE && sizeOf(it) <= 0.6 * xh }) {
            if (!attachWhereWritten(ink)) attachAfter(ink)
            return
        }
        var items = Perf.part("capture") { Doc.capture(shiftedInk(ink, scroll), wrap, params = dev.voidfemme.hone.core.LayoutParams(minUnit = 0.9 * writtenXh())) }
        if (underline != null) {
            // underlined by hand: the words the line runs under most of (where they were written)
            val line = shiftedInk(listOf(underline), scroll).firstOrNull()?.let { boxOf(it) }
            val under = items.filter { it is DocWord && line != null && Underlines.covers(line, it.group.box) }.map { it.id }.toSet()
            // under no word after all (a bar of the last letter): it's ink like any other
            if (under.isEmpty()) return placeInk(ink + underline)
            Perf.input("underline_by_hand", "late" to false, "words" to under.size)
            items = items.map { if (it is DocWord && it.id in under) it.copy(style = it.style.copy(underline = true)) else it }
        }
        Perf.current()?.put("items", items.size)
        if (items.isEmpty()) return display()
        // small marks the layout found no line for (a comma or quote a little off its word,
        // a dot in a piece with a big letter), not drawn as a drawing: they go on a word like
        // a late dot, instead of becoming a drawing pinned on their own
        if (textOk && (doc.words.isNotEmpty() || items.any { it is DocWord })) {
            val strays = items.filterIsInstance<DocFigure>().flatMap { it.strokes }
                .filter { it.tags[Tags.KIND] != Tags.DOODLE && sizeOf(it) <= 0.9 * xh }.mapTo(HashSet()) { it.id }
            if (strays.isNotEmpty()) {
                val marks = ink.filter { it.id in strays }
                Perf.input("strays_to_words", "n" to marks.size)
                val rest = ink.filter { it.id !in strays }
                if (rest.isNotEmpty()) placeInk(rest, underline)
                if (doc.words.isNotEmpty() && !(marks.size <= 4 && marks.all { QuoteMarks.tick(it, writtenXh()) } && attachQuote(marks)) &&
                    !attachWhereWritten(marks)) attachAfter(marks)
                return
            }
        }
        // drawings never go into the text, even when words were written with them: each stays where it was drawn
        val drawn = items.filterIsInstance<DocFigure>()
        if (drawn.isNotEmpty()) {
            placeFiguresFree(drawn)
            items = items.filter { it !is DocFigure }
            if (items.isEmpty()) {
                if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
                return
            }
        }
        // written inside a table's cell: it goes in that cell
        val cell = if (items.all { it is DocWord }) cellAtScreen(box.centerX, box.centerY) else null
        if (cell != null && (caret == null || doc.tableOf(anchorOf(caret!!))?.id != cell.first)) {
            edit { doc = doc.addToCell(cell.first, cell.second, items); caret = null }
            if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
            return
        }
        // on paper: where it was written
        val pg = laid?.pages
        if (pg != null && doc.meta.page != null) {
            placeOnPage(items, box.copy(minY = box.minY + scroll, maxY = box.maxY + scroll), pg)
            if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
            return
        }
        if (items.any { it is DocWord } && textOk) {
            val c = caret?.takeIf { doc.find(anchorOf(it)) != null && doc.isEditable(anchorOf(it)) }
            edit {
                doc = when {
                    c != null -> doc.insert(c, items)
                    returns > 0 -> doc.appendParagraph(items, returns - 1)
                    else -> doc.insert(Where.End, items)
                }
                if (returns > 0 && c != null) doc = doc.breakBefore(items.first().id, returns - 1)
                returns = 0
                if (c != null) caret = Where.After(items.last().id)   // keep writing on from there
            }
        } else {
            // a drawing goes where you drew it, and stays there: a free block at that spot (text goes around it);
            // so do words while Text is locked or hidden: a block of their own, on a layer that takes them
            val s = flowSettings(0.0)
            val spot = DocWrite.figureSpot(box.copy(minY = box.minY + scroll, maxY = box.maxY + scroll), s.margin * X, s.top, X)
            val ids = items.mapTo(HashSet()) { it.id }
            // on a chapter's page the figure takes all its room: the title stays put rather than dodge every circle
            edit { doc = doc.insert(Where.End, items).place(ids, spot.x, spot.y, spot.width, wrapText = HoneNotes.chapterOf(doc.id) == null, layer = newBlockLayer()) }
            if (!textOk && items.any { it is DocWord }) status("Text is locked or hidden: this went into a block of its own.")
        }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
    }

    /**
     * Drawings ([figs], their ink in document px) as free blocks exactly where they were drawn, at the size they were
     * drawn, whether the document is a flowing one or paper.
     */
    private fun placeFiguresFree(figs: List<DocFigure>) {
        val pg = laid?.pages
        val X = docXf().toDouble()
        edit {
            for (fig in figs) {
                val ink = Box.of(fig.strokes.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: continue
                if (pg != null && doc.meta.page != null) {
                    val Xp = pg.xHeight
                    val (page, x, _) = pg.onPage(ink.minX, ink.minY)
                    val y = (ink.maxY - pg.breaks.pageTop(page)) / Xp - 2.0
                    doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), x, y, ink.width / Xp + 1.0, layer = newBlockLayer())
                    doc = doc.moveBoxTo(doc.boxes.last().id, page, x, y)
                } else {
                    val s = flowSettings(0.0)
                    val spot = DocWrite.figureSpot(ink, s.margin * X, s.top, X)
                    doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), spot.x, spot.y, spot.width, wrapText = HoneNotes.chapterOf(doc.id) == null, layer = newBlockLayer())
                }
            }
        }
    }

    /**
     * Page layout: new ink ([ink], document px) goes where it was written. Words at the cursor
     * go there; written in a box of text, or just under it, they go on at its end; anywhere
     * else on the paper they start a new box of text there. A drawing stays where it was drawn.
     */
    private fun placeOnPage(items: List<DocItem>, ink: Box, pg: PagedResult) {
        val setup = doc.meta.page ?: return
        val X = pg.xHeight
        if (items.none { it is DocWord }) {
            val (page, x, _) = pg.onPage(ink.minX, ink.minY)
            // its bottom edge where it is: a free block's first line sits 2 letters below its top
            val y = (ink.maxY - pg.breaks.pageTop(page)) / X - 2.0
            val ids = items.mapTo(HashSet()) { it.id }
            edit {
                doc = doc.insert(Where.End, items).place(ids, x, y, ink.width / X + 1.0, layer = newBlockLayer())
                doc = doc.moveBoxTo(doc.boxes.last().id, page, x, y)
            }
            return
        }
        // nothing goes into a box of text on a locked or hidden layer
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null && doc.isEditable(anchorOf(it)) }
        edit {
            if (c != null) {
                doc = doc.insert(c, items)
                if (returns > 0) doc = doc.breakBefore(items.first().id, returns - 1)
                caret = Where.After(items.last().id)
            } else {
                val inFrame = pg.frameAt(ink.minX, ink.centerY, 2.5 * prefs.docLineSpacing * X)?.takeIf { doc.isEditable(it) }
                val last = inFrame?.let { doc.frameItems(it).lastOrNull() }
                if (last != null) {
                    doc = doc.insert(Where.After(last.id), items)
                    if (returns > 0) doc = doc.breakBefore(items.first().id, returns - 1)
                } else {
                    val w = items.first { it is DocWord } as DocWord
                    val baseline = w.metrics.baseline.y(w.group.box.centerX)
                    // a new box of text goes in Text; while Text is locked or hidden, on a layer that takes it
                    var into = Layers.TEXT
                    if (!doc.textWritable()) doc.withDrawingLayer(activeLayer).let { (d, l) -> doc = d; into = l }
                    doc = doc.addFrame(PageFlow.frameFor(pg, setup, ink.minX, baseline).copy(layer = into), items)
                    Perf.input("page_new_box")
                }
            }
            returns = 0
        }
    }

    /**
     * Page layout: a selection dropped [dx], [dy] px away. A whole box of text, or a placed
     * block, moves (onto another page if dropped there); some of a box's words start a new
     * box of text where they're dropped; drawings become a placed block there.
     */
    private fun dropOnPage(items: List<DocItem>, ids: Set<Long>, rect: RectF, dx: Float, dy: Float, pg: PagedResult) {
        val X = pg.xHeight
        val setup = doc.meta.page ?: return
        val box = doc.boxOf(items.first().id)
        val frame = doc.frameOf(items.first().id)
        edit {
            when {
                box != null && box.items.map { it.id }.toSet() == ids -> {
                    val (p, x, y) = pg.onPage(pg.sheetLeft + box.x * X + dx, pg.breaks.pageTop(box.page) + box.y * X + dy)
                    doc = doc.moveBoxTo(box.id, p, x, y)
                }
                frame != null && doc.frameItems(frame.id).all { it.id in ids || it is DocTable } -> {
                    val (p, x, y) = pg.onPage(pg.sheetLeft + frame.x * X + dx, pg.breaks.pageTop(frame.page) + frame.y * X + dy)
                    doc = doc.moveFrame(frame.id, p, x, maxOf(0.0, y))
                }
                items.all { it is DocFigure } -> {
                    val (p, x, _) = pg.onPage(rect.left + dx.toDouble(), rect.top + dy + scroll.toDouble())
                    val y = (rect.bottom + dy + scroll - pg.breaks.pageTop(p)) / X - 2.0
                    doc = doc.place(ids, x, y, rect.width() / X + 1.0)
                    doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y)
                }
                else -> {
                    // tall letters reach about 1.6 letters above the line, a box's first line is 2 below its top
                    val (p, x, y) = pg.onPage(rect.left + dx.toDouble(), rect.top + dy + scroll.toDouble())
                    val width = (rect.width() / X + 1.0).coerceIn(8.0, maxOf(8.0, setup.widthXh - x))
                    doc = doc.toNewFrame(ids, DocFrame(Doc.newId(), p, x, maxOf(0.0, y - 0.4), width))
                }
            }
        }
    }

    /** Selects everything in box of text [frame] (to drag it, or change it all). */
    private fun selectFrame(frame: Long) {
        val keys = HashSet<String>()
        for (item in doc.frameItems(frame)) when (item) {
            is DocWord -> keys.add(item.group.key)
            is DocFigure -> keys.add(Flow.figureKey(item.strokes))
            else -> Unit
        }
        wordLayer.selected = keys
        selectionShown = emptySet()
        display()
    }

    /** Page layout: the document's paper, or flowing again. */
    private fun showPageSetup() {
        commitPending()
        val current = doc.meta.page
        // first time on paper: the letter size that keeps your writing the size it is on screen
        val width = canvas?.view?.width?.toDouble() ?: 1000.0
        val sizes = PageSheet.loadSizes(filesDir)
        val first = sizes.firstOrNull() ?: dev.voidfemme.hone.core.PageSizes.A4
        val keep = (Ui.dp(this, prefs.docXhDp) * first.widthMm / (width - 2 * deskPx())).coerceIn(2.0, 8.0)
        val body = PageSheet.body(this, current, sizes, keep) { editSizesFile() }
        cards.sheet("Paper", body.view, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Use this", primary = true) {
                val next = body.result()
                if (next != current) {
                    Perf.input("page_layout", "on" to (next != null))
                    edit { doc = if (next == null) doc.toFlowing() else doc.toPageLayout(next) }
                    wordLayer.selected = emptySet()
                    status(if (next == null) "The document flows again" else "Now on ${next.describe()}")
                }
                true
            },
        ))
    }

    /** pages.conf as text: your paper sizes, opened as a page (the page layout sheet gives way). */
    private fun editSizesFile() {
        cards.closeTop()
        openConf("pages")
    }

    // ---------- strokes added to words ----------

    private fun boxOf(s: InkStroke) = Box.of(s.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) })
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
        val flow = touchFlow ?: return false
        val b = boxOf(s) ?: return false
        val X = docXf().toDouble()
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

    /**
     * Quotation marks ([ink], on screen) that go in on their own: written late beside a word
     * already in, or after a pause with no word after them. They join the word they're
     * beside, on that side (before its first letter, or after its last), as part of its ink.
     * First by where you wrote that word (a word written in the last two minutes, or one
     * that shows near the marks); else by where the page shows it. Returns whether they
     * found a word.
     */
    private fun attachQuote(ink: List<InkStroke>): Boolean {
        val wxh = writtenXh()
        val raw = shiftedInk(ink, scroll)
        val rb = Box.of(raw.flatMap { it.points.vecs() }) ?: return false
        val flow = touchFlow
        val X = docXf().toDouble()
        val t0 = ink.minOf { it.points.first().timeMs }
        var best: Pair<DocWord, QuoteMarks.Side>? = null
        var bestD = Double.MAX_VALUE
        for (w in recentWords()) {
            val letters = w.main.filter { it.points.isNotEmpty() && it.tags[Tags.SYNTHETIC] != "1" }
            if (letters.isEmpty()) continue
            val lately = kotlin.math.abs(t0 - letters.maxOf { it.points.last().timeMs }) <= 120_000
            val shownNear = flow?.placed?.firstOrNull { it.key == w.group.key }?.box?.let { p ->
                val reach = 1.5 * X * w.size
                rb.maxX > p.minX - reach && rb.minX < p.maxX + reach && rb.maxY - scroll > p.minY - reach && rb.minY - scroll < p.maxY + reach
            } == true
            if (!lately && !shownNear) continue
            if (!QuoteMarks.high(raw, letters, wxh)) continue
            val wb = Box.of(letters.flatMap { it.points.vecs() }) ?: continue
            val side = QuoteMarks.side(rb, wb, wxh) ?: continue
            val d = if (side == QuoteMarks.Side.BEFORE) wb.minX - rb.centerX else rb.centerX - wb.maxX
            if (d < bestD) { bestD = d; best = w to side }
        }
        val stamp = System.currentTimeMillis().toString()
        best?.let { (w, side) ->
            Perf.input("quote_onto_word", "by" to "where_written", "side" to side.name)
            edit { doc = doc.attachMarks(w.id, raw.map { it.withPoints(it.points, it.tags + (NoteTags.ADDED to stamp)) }) }
            if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
            return true
        }
        // beside a word as the page shows it: moved into that word's ink, at its size
        val b = Box.of(ink.flatMap { it.points.vecs() }) ?: return false
        var shown: Pair<DocWord, QuoteMarks.Side>? = null
        bestD = Double.MAX_VALUE
        for (p in flow?.placed.orEmpty()) {
            val w = doc.wordByKey(p.key) ?: continue
            val wx = X * w.size
            // up at the top: the marks' bottom above the middle of its small letters
            if (b.maxY > p.anchorY - 0.4 * wx) continue
            val side = QuoteMarks.side(b, p.box, maxOf(wx, 0.5 * wxh)) ?: continue
            val d = if (side == QuoteMarks.Side.BEFORE) p.box.minX - b.centerX else b.centerX - p.box.maxX
            if (d < bestD) { bestD = d; shown = w to side }
        }
        val (w, side) = shown ?: return false
        val letters = w.written.main.filter { it.points.isNotEmpty() }.ifEmpty { w.written.strokes }
        val wb = Box.of(letters.flatMap { it.points.vecs() }) ?: return false
        val fitted = QuoteMarks.fitTo(ink, wb, w.metrics.baseline, w.metrics.xHeight, side, wxh)
        Perf.input("quote_onto_word", "by" to "where_shown", "side" to side.name)
        edit { doc = doc.attachMarks(w.id, fitted.map { it.withPoints(it.points, it.tags + (NoteTags.ADDED to stamp)) }) }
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
        // only words that show near the marks now: where a word was written isn't where it
        // shows once the text has flowed, and a dot shouldn't join a word across the page
        val flow = touchFlow ?: return false
        val b = Box.of(ink.flatMap { s -> s.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return false
        val X = docXf().toDouble()
        val shownNear = flow.placed.filter { p ->
            val reach = 1.5 * X * (doc.wordByKey(p.key)?.size ?: 1.0)
            b.maxX > p.box.minX - reach && b.minX < p.box.maxX + reach && b.maxY > p.box.minY - reach && b.minY < p.box.maxY + reach
        }.mapTo(HashSet()) { it.key }
        val owner = Marks.ownerOf(raw, recentWords().filter { it.group.key in shownNear }) ?: return false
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
        val flow = touchFlow ?: return display()
        val b = Box.of(ink.flatMap { s -> s.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return display()
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        val lastWord = doc.paragraphs.flatMap { it.items }.lastOrNull { it is DocWord && it.group.key !in untouchable } as? DocWord ?: doc.words.last()
        val anchor: DocWord = when (c) {
            is Where.After -> doc.find(c.id) as? DocWord
            is Where.Before -> doc.position(c.id)?.let { (p, i) -> doc.paragraphs[p].items.take(i).lastOrNull { it is DocWord } as? DocWord }
            else -> null
        } ?: run {
            // no caret: the word just left of the marks on the line they were written beside
            // (written in the middle of the text, they aren't the last word's period)
            val X = docXf().toDouble()
            val (key, before) = DocWrite.where(flow.placed, b, prefs.docLineSpacing * X)
            val left = key?.takeIf { !before }?.let { doc.wordByKey(it) }
            val leftBox = left?.let { w -> flow.placed.firstOrNull { it.key == w.group.key }?.box }
            when {
                // below the text: after the last word, as before
                key == null && !before -> lastWord
                left != null && leftBox != null && b.minX - leftBox.maxX <= 2.5 * X * left.size -> left
                // not beside any word: its own item, where it was written
                else -> return placeMarksWhereWritten(ink, b, key, before)
            }
        }
        val at = flow.placed.firstOrNull { it.key == anchor.group.key } ?: return display()
        val shown = at.box
        // its height above (or below) the baseline of the line it was written beside, kept
        // on the word's own baseline (by tops, a tall word beside a short one put it a line off)
        val near = flow.placed.filter { it.line >= 0 }.minByOrNull { p -> maxOf(0.0, p.box.minY - b.centerY, b.centerY - p.box.maxY) } ?: at
        val dy = at.anchorY - near.anchorY
        // and it goes just after the word
        val X = docXf().toDouble() * anchor.size
        val dx = shown.maxX + 0.25 * X - b.minX
        val moved = ink.map { s -> s.withPoints(s.points.map { it.copy(x = (it.x + dx).toFloat(), y = (it.y + dy).toFloat()) }) }
        val added = moved.map { intoWord(it, anchor, shown) }
        edit { doc = doc.update(anchor.id) { withAdded(it as DocWord, added) } }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
    }

    /** Small marks away from every word: they go into the text where they were written, as their own item. */
    private fun placeMarksWhereWritten(ink: List<InkStroke>, b: Box, key: String?, before: Boolean) {
        val items = Doc.capture(shiftedInk(ink, scroll))
        if (items.isEmpty()) return display()
        val anchor = key?.let { doc.wordByKey(it)?.id }
        val where = when {
            anchor == null && before -> Where.EndNewParagraph
            anchor == null -> Where.End
            before -> Where.Before(anchor)
            else -> Where.After(anchor)
        }
        Perf.input("marks_where_written", "w" to b.width.toInt())
        edit { doc = doc.insert(where, items) }
        if (prefs.autoRead) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, 1500) }
    }

    private fun anchorOf(w: Where): Long = when (w) { is Where.Before -> w.id; is Where.After -> w.id; is Where.InCell -> w.table; else -> -1L }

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
            // already the start of a paragraph: one more empty line above it
            val atStart = doc.position(next)?.second == 0
            edit { doc = if (atStart) doc.addBlank(next, 1) else doc.breakBefore(next) }
            // and the writing goes on at the new paragraph's start
            if (caret != null) caret = Where.Before(next)
            status(if (atStart) "↵  An empty line" else "↵  New paragraph")
            // split a list item: the new one gets the next number
            if (!atStart) doc.position(next)?.first?.let { listReturn(it - 1, Where.Before(next)) }
        } else {
            // at the end of a list item: the next item's number, written in for you
            if (returns == 0) {
                val at = c?.let { doc.position(anchorOf(it))?.first }
                val para = at ?: doc.paragraphs.lastIndex
                val after = if (at != null && at < doc.paragraphs.lastIndex) doc.paragraphs[at].items.lastOrNull()?.id else null
                if (para >= 0 && listReturn(para, null, after)) return
            }
            returns++
            status(if (returns == 1) "↵  The next words start a new paragraph"
                else "↵  The next words start a new paragraph, ${returns - 1} empty line${if (returns > 2) "s" else ""} down")
            display()
        }
    }

    /**
     * An empty line above or below the line of writing nearest [y] (on screen). Mid-paragraph,
     * the paragraph breaks there, so what you see is what you get at this zoom.
     */
    private fun emptyLineAt(y: Float, below: Boolean) {
        Perf.input(if (below) "line_below" else "line_above")
        val rows = touchFlow?.placed.orEmpty().filter { it.line >= 0 && itemIdForKey(it.key) != null }.groupBy { it.line }.values
        val row = rows.minByOrNull { r ->
            val top = r.minOf { it.box.minY }; val bottom = r.maxOf { it.box.maxY }
            if (y in top..bottom) 0.0 else minOf(kotlin.math.abs(y - top), kotlin.math.abs(y - bottom))
        } ?: return status("Nothing to add a line to yet")
        val sorted = row.sortedBy { it.box.minX }
        if (!below) {
            val first = itemIdForKey(sorted.first().key) ?: return
            edit { doc = if (doc.position(first)?.second == 0) doc.addBlank(first, 1) else doc.breakBefore(first, 1) }
            return status("↑  An empty line above")
        }
        val last = itemIdForKey(sorted.last().key) ?: return
        val (p, i) = doc.position(last) ?: return
        val inPara = doc.paragraphs[p].items.getOrNull(i + 1)
        val nextPara = doc.paragraphs.getOrNull(p + 1)?.items?.firstOrNull()
        when {
            inPara != null -> edit { doc = doc.breakBefore(inPara.id, 1) }
            nextPara != null -> edit { doc = doc.addBlank(nextPara.id, 1) }
            else -> { returns = maxOf(returns, 1) + 1; display() }   // at the end: the next words start after an empty line
        }
        status("↓  An empty line below")
    }

    /**
     * One empty line fewer above or below the line of writing nearest [y] (on screen), the
     * reverse of [emptyLineAt]. Empty lines sit between paragraphs, so a line inside a
     * paragraph has none to take away.
     */
    private fun removeEmptyLineAt(y: Float, below: Boolean) {
        Perf.input(if (below) "remove_line_below" else "remove_line_above")
        val rows = touchFlow?.placed.orEmpty().filter { it.line >= 0 && itemIdForKey(it.key) != null }.groupBy { it.line }.values
        val row = rows.minByOrNull { r ->
            val top = r.minOf { it.box.minY }; val bottom = r.maxOf { it.box.maxY }
            if (y in top..bottom) 0.0 else minOf(kotlin.math.abs(y - top), kotlin.math.abs(y - bottom))
        }?.sortedBy { it.box.minX } ?: return
        val none = { status(if (below) "No empty line below" else "No empty line above") }
        if (!below) {
            val first = itemIdForKey(row.first().key) ?: return
            val (p, i) = doc.position(first) ?: return none()
            if (i != 0 || doc.paragraphs[p].blank == 0) return none()
            edit { doc = doc.addBlank(first, -1) }
        } else {
            val last = itemIdForKey(row.last().key) ?: return
            val (p, i) = doc.position(last) ?: return none()
            if (i != doc.paragraphs[p].items.lastIndex) return none()
            val next = doc.paragraphs.getOrNull(p + 1)
            when {
                next != null && next.blank > 0 -> edit { doc = doc.addBlank(next.items.first().id, -1) }
                // at the end: the empty lines waiting for the next words
                next == null && returns > 1 -> { returns--; display() }
                else -> return none()
            }
        }
        selectionShown = emptySet(); updateSelectionMenu()
        status(if (below) "An empty line below taken away" else "An empty line above taken away")
    }

    /**
     * The caret, dragged (from the toolbar or by its drop): it follows the finger from gap
     * to gap, and stays where it's let go. Let go away from the text, it goes to the end.
     */
    private fun dropCaret(x: Float, y: Float, done: Boolean) {
        putInWriting()
        // over a table's cell: the caret goes in it, after what's written there (an empty cell takes it too)
        cellAtScreen(x.toDouble(), y.toDouble())?.let { (id, cell) ->
            val t = doc.tables.firstOrNull { it.id == id }
            if (t != null) {
                caret = t.cells.getOrNull(cell)?.lastOrNull()?.let { Where.After(it.id) } ?: Where.InCell(id, cell)
                returns = 0
                if (tableOpen?.first == id) showTableMenu(id, cell)
                updateBack(); display()
                if (done) Perf.input("caret_drop")
                return
            }
        }
        val placed = touchFlow?.placed.orEmpty().filter { it.line >= 0 }
        if (placed.isEmpty()) return
        val X = docXf()
        val near = placed.any { y > it.box.minY - 1.5 * X && y < it.box.maxY + 1.5 * X }
        if (near) placeCaret(x, y, onlyIfMoved = !done)
        else if (done) caretAtEnd()
        if (done) Perf.input("caret_drop")
    }

    /** A tap or a hold on the cursor: its keys are in the strip; a key's strip you'd left open gives way to them. */
    private fun caretMenu(x: Float, y: Float) {
        closeKey()
        syncCursorStrip()
    }

    // ---------- typed text: edited a character at a time, like any editor ----------

    /** The character the cursor is at, good only while [caret] is the very place it was set with. */
    private var textAt: Pair<Where, TypedText.Spot>? = null
    private var lastTyped: Doc? = null

    /** Where the cursor is in typed text, or null (handwriting, a drawing, no cursor). */
    private fun textSpot(): TypedText.Spot? {
        val c = caret ?: return null
        textAt?.let { (w, spot) -> if (w === c && TypedText.word(doc, spot.word)?.let { TypedText.isTypeface(it) } == true) return spot }
        val w = when (c) { is Where.Before -> TypedText.word(doc, c.id); is Where.After -> TypedText.word(doc, c.id); else -> null }
        if (w == null || !TypedText.isTypeface(w)) return null
        return TypedText.Spot(w.id, if (c is Where.Before) 0 else w.text!!.text!!.length)
    }

    private fun setSpot(spot: TypedText.Spot) {
        val c = if (spot.index == 0 && !spot.spaced) Where.Before(spot.word) else Where.After(spot.word)
        caret = c
        textAt = c to spot
    }

    /** Keys go in one at a time: in typed text, or when new words are to be set in a typeface. */
    private fun liveTyping() = textSpot() != null || prefs.typeFont != "hand"

    /** A change made by a key; a run of them undoes in one go, up to the last space. */
    private fun keyEdit(change: () -> Unit) {
        val run = lastTyped === doc
        val before = doc
        edit(change)
        if (run && doc !== before) undo.removeLastOrNull()
        lastTyped = doc
    }

    private fun typeKey(ch: Char) {
        if (ch == '\r') return
        val spot = textSpot()?.takeIf { returns == 0 }
        if (ch == '\n') return typeReturn(spot)
        if (ch.isWhitespace()) {
            lastTyped = null
            if (spot == null) return
            val (d, s) = TypedText.space(doc, spot) { FontGlyphs.source(it) }
            if (d !== doc) keyEdit { doc = d }
            setSpot(s)
            return display()
        }
        if (spot != null) {
            val (d, s) = TypedText.type(doc, spot, ch) { FontGlyphs.source(it) } ?: return
            keyEdit { doc = d; setSpot(s) }
        } else {
            val (xh, slant, color, width0) = typeStyle()
            val font = prefs.typeFont.takeIf { it != "hand" } ?: "sans"
            val face = FontGlyphs.source(font)
            val baseY = -1.0e6 + (doc.words.size % 2000) * xh * 6
            val word = dev.voidfemme.hone.core.Typing.words(ch.toString(), emptyLetters, null, xh, slant, color, maxOf(0.5f, width0 * prefs.typeWeight),
                baseY, { null }, mapOf(Tags.FONT to font), glyphs = face, fontOnly = true).words.singleOrNull() ?: return
            keyEdit {
                val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
                doc = when {
                    c != null -> doc.insert(c, listOf(word))
                    returns > 0 -> doc.appendParagraph(listOf(word), returns - 1)
                    else -> doc.insert(Where.End, listOf(word))
                }
                if (returns > 0 && c != null) doc = doc.breakBefore(word.id, returns - 1)
                returns = 0
                setSpot(TypedText.Spot(word.id, 1))
            }
        }
        updateBack(); display()
    }

    private fun typeReturn(spot: TypedText.Spot?) {
        lastTyped = null
        if (spot != null) {
            val w = TypedText.word(doc, spot.word) ?: return
            val n = w.text!!.text!!.length
            if (!spot.spaced && spot.index in 1 until n) {
                val (d, right) = TypedText.space(doc, spot) { FontGlyphs.source(it) }
                edit { doc = d.breakBefore(right.word) }
                setSpot(right)
                return display()
            }
            caret = if (spot.index == 0) Where.Before(w.id) else Where.After(w.id)
        }
        paragraphBreak()
    }

    /** Backspace or Delete inside typed text. False: nothing typed to take there, so it goes as for writing. */
    private fun deleteTyped(behind: Boolean): Boolean {
        if (returns > 0) {
            // ↵ not written after yet: Backspace takes it back
            if (!behind || !liveTyping()) return false
            returns--; status("One ↵ taken away"); updateBack(); display()
            return true
        }
        var spot = textSpot()
        if (spot == null && caret == null && behind) {
            val last = doc.paragraphs.lastOrNull()?.items?.lastOrNull() as? DocWord
            if (last != null && TypedText.isTypeface(last)) spot = TypedText.Spot(last.id, last.text!!.text!!.length)
        }
        if (spot == null) return false
        val (d, s) = TypedText.delete(doc, spot, behind) { FontGlyphs.source(it) } ?: return false
        val (p, i) = doc.position(spot.word) ?: (null to null)
        if (d !== doc) keyEdit { doc = d }
        if (s != null) setSpot(s) else {
            // the word went and there's no typed word beside it: the cursor stays in its place
            val items = p?.let { doc.paragraphs.getOrNull(it)?.items }.orEmpty()
            caret = items.getOrNull((i ?: 0) - 1)?.let { Where.After(it.id) } ?: items.getOrNull(i ?: 0)?.let { Where.Before(it.id) }
        }
        updateBack(); display()
        return true
    }

    /** One character left or right. False at the edge of the typed text. */
    private fun nudgeTyped(by: Int): Boolean {
        val spot = textSpot() ?: return false
        val n = TypedText.word(doc, spot.word)?.text?.text?.length ?: return false
        val to = if (spot.spaced) (if (by < 0) spot.copy(spaced = false) else null)
            else (spot.index + by).takeIf { it in 0..n }?.let { spot.copy(index = it) }
        val next = to ?: TypedText.neighbour(doc, spot.word, by)?.let { TypedText.Spot(it.id, if (by < 0) it.text!!.text!!.length else 0) } ?: return false
        setSpot(next)
        returns = 0
        lastTyped = null
        display()
        return true
    }

    /** A keyboard with no field open types straight into typed text at the cursor. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (currentFocus !is EditText && !event.isCtrlPressed && !event.isMetaPressed && !cards.isOpen && textSpot() != null) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_DEL -> { deleteAtCaret(behind = true); return true }
                android.view.KeyEvent.KEYCODE_FORWARD_DEL -> { deleteAtCaret(behind = false); return true }
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { nudgeCaret(-1); return true }
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { nudgeCaret(1); return true }
                android.view.KeyEvent.KEYCODE_ENTER -> { typeKey('\n'); return true }
            }
            val c = event.unicodeChar
            if (c in 32..0xffff) { typeKey(c.toChar()); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    /** The caret moved one word back or on (one character in typed text), staying in the document. */
    private fun nudgeCaret(by: Int) {
        if (nudgeTyped(by)) return
        val c = caret ?: return
        val flat = doc.paragraphs.flatMap { it.items }
        if (flat.isEmpty()) return
        // where it is as a gap number: 0 before the first item, k after the k-th
        val i = flat.indexOfFirst { it.id == anchorOf(c) }
        if (i < 0) return
        val gap = (if (c is Where.Before) i else i + 1) + by
        caret = if (gap <= 0) Where.Before(flat.first().id) else Where.After(flat[(gap - 1).coerceAtMost(flat.lastIndex)].id)
        returns = 0
        Perf.input("caret_nudge", "by" to by)
        display()
    }

    /** The caret after the last word: new words go on from there. */
    private fun caretAtEnd() {
        putInWriting()
        val last = doc.paragraphs.lastOrNull()?.items?.lastOrNull() ?: return
        caret = Where.After(last.id); returns = 0
        status("Writing goes in at the caret. Tap below the text, or Back, to stop.")
        updateBack(); display()
    }

    /** A tap on a typed word puts the cursor between its characters (hold it to select it). */
    private fun tapTypedText(key: String): Boolean {
        if (doc.wordByKey(key)?.let { TypedText.isTypeface(it) } != true) return false
        if (!tapTable(wordLayer.tapX, wordLayer.tapY) || caret != null) placeCaret(wordLayer.tapX, wordLayer.tapY)
        apparatus.pageTookCaret()
        return true
    }

    /** Puts the caret in the gap nearest a tap in the text; a tap away from the text removes it. */
    private fun placeCaret(x: Float, y: Float, onlyIfMoved: Boolean = false) {
        val was = Triple(caret, textSpot(), returns)
        val rows = touchFlow?.placed.orEmpty().filter { it.line >= 0 && itemIdForKey(it.key) != null }.groupBy { it.line }.values
        val X = docXf()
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
            caret = null; returns = 0
        } else {
            val sorted = row!!.sortedBy { it.box.minX }
            val next = sorted.firstOrNull { it.box.centerX > x }
            caret = if (next != null) Where.Before(itemIdForKey(next.key)!!) else Where.After(itemIdForKey(sorted.last().key)!!)
            returns = 0
            // inside a typed word: between its characters
            sorted.firstOrNull { x >= it.box.minX - 0.3 * X && x <= it.box.maxX + 0.3 * X }?.let { p ->
                val w = doc.wordByKey(p.key)?.takeIf { TypedText.isTypeface(it) } ?: return@let
                val text = w.text!!.text!!
                val face = FontGlyphs.source(TypedText.faceOf(w))
                val at = ((x - p.box.minX) / maxOf(p.box.width, 1.0)).toFloat()
                val i = (0..text.length).minByOrNull { kotlin.math.abs(face.fraction(text, it) - at) } ?: 0
                val old = was.first
                setSpot(TypedText.Spot(w.id, i))
                // the same place as before: not a move
                if (textAt?.second == was.second && old != null) caret = old.also { textAt = it to textAt!!.second }
            }
            status("Writing goes in at the caret. Tap below the text, or Back, to stop.")
        }
        updateBack()
        // carrying the cursor asks for the caret on every move ([onlyIfMoved]): the page only needs
        // drawing again when the caret lands somewhere new
        if (!onlyIfMoved || Triple(caret, textSpot(), returns) != was) display()
    }

    /** The word or drawing the flow calls [key]. */
    private fun itemIdForKey(key: String): Long? = doc.wordByKey(key)?.id
        ?: doc.items.firstOrNull { it is DocFigure && Flow.figureKey(it.strokes) == key }?.id

    /** Where the caret is on screen (an I-beam beside its word), or null. */
    private fun caretRect(flow: FlowResult): RectF? {
        val c = caret ?: return null
        // in an empty cell: at its left, in the middle of its row
        if (c is Where.InCell) {
            val g = flow.tables[c.table] ?: return null
            if (c.cell !in 0 until g.cellCount) return null
            val b = g.cellBox(c.cell)
            val X = docXf()
            val col = c.cell % g.columns
            val al = doc.tables.firstOrNull { it.id == c.table }?.alignOf(col) ?: CellAlign.AUTO
            val x = when (al) {
                CellAlign.CENTER -> b.centerX
                CellAlign.RIGHT -> b.maxX - 0.5 * X
                else -> b.minX + 0.5 * X
            }.toFloat()
            val mid = b.centerY.toFloat()
            return RectF(x, mid - 1.1f * X, x, mid + 0.5f * X)
        }
        val item = doc.find(anchorOf(c)) ?: return null
        val key = when (item) { is DocWord -> item.group.key; is DocFigure -> Flow.figureKey(item.strokes); else -> return null }
        val p = flow.placed.firstOrNull { it.key == key } ?: return null
        val row = flow.placed.filter { it.line == p.line }
        val top = row.minOf { it.box.minY }.toFloat()
        val bottom = row.maxOf { it.box.maxY }.toFloat()
        val X = docXf()
        var x = if (c is Where.Before) p.box.minX.toFloat() - 0.35f * X else p.box.maxX.toFloat() + 0.35f * X
        val spot = textSpot()
        if (spot != null && item is DocWord && spot.word == item.id) {
            val text = item.text!!.text!!
            x = if (spot.spaced) p.box.maxX.toFloat() + 0.55f * X
                else p.box.minX.toFloat() + p.box.width.toFloat() * FontGlyphs.source(TypedText.faceOf(item)).fraction(text, spot.index)
        }
        return RectF(x, top, x, bottom)
    }

    /** The caret's line for the cursor: [box] as tall as the text (left = right = the caret), [tall] px to the top of a drawing right beside it (0: none), [typed] or handwriting. */
    private class CaretLine(val box: RectF, val tall: Float, val typed: Boolean)
    private var caretLine: CaretLine? = null

    /**
     * [p]'s line as text, px: from its ascenders to under its descenders, whatever is written there.
     * A drawing isn't on a line (they all share line -1, which once made the cursor beside one as
     * tall as every drawing on the page together: voidfemme, 12/22), so it takes the line of the nearest
     * word beside it, or its own foot. And whether it is typed text.
     */
    private fun textLine(flow: FlowResult, p: Placed): Pair<RectF, Boolean> {
        val near = p.takeIf { doc.wordByKey(it.key) != null } ?: flow.placed
            .filter { it.anchorY >= p.box.minY && it.anchorY <= p.box.maxY + docXf() && doc.wordByKey(it.key) != null }
            .minByOrNull { maxOf(it.box.minX - p.box.maxX, p.box.minX - it.box.maxX) }
        val word = near?.let { doc.wordByKey(it.key) }
        val X = docXf() * (word?.size ?: 1.0).toFloat()
        val typed = word != null && TypedText.isTypeface(word)
        return lineRound((near?.anchorY ?: p.box.maxY).toFloat(), X, typed) to typed
    }

    /** Text standing on [base] with letters [X] tall. */
    private fun lineRound(base: Float, X: Float, typed: Boolean) =
        if (typed) RectF(0f, base - 1.7f * X, 0f, base + 0.5f * X) else RectF(0f, base - 1.95f * X, 0f, base + 0.65f * X)

    private fun caretLineAt(flow: FlowResult, at: RectF): CaretLine? {
        val c = caret ?: return null
        val x = at.left
        if (c is Where.InCell) return CaretLine(lineRound(at.bottom, docXf(), false).apply { left = x; right = x }, 0f, false)
        val item = doc.find(anchorOf(c)) ?: return null
        val key = when (item) { is DocWord -> item.group.key; is DocFigure -> Flow.figureKey(item.strokes); else -> return null }
        val p = flow.placed.firstOrNull { it.key == key } ?: return null
        val (box, typed) = textLine(flow, p)
        box.left = x; box.right = x
        // a drawing within a letter or so of the caret, on this line
        val reach = 1.2f * docXf()
        val top = flow.placed.filter { it.key.startsWith("f:") && it.box.minY < box.top && it.box.maxY > box.top && x > it.box.minX - reach && x < it.box.maxX + reach }
            .minOfOrNull { it.box.minY }?.toFloat()
        return CaretLine(box, if (top != null) box.bottom - top else 0f, typed)
    }

    /** Where the ¶ watermark goes: where the next paragraph will start, if that's what comes next. */
    private fun pilcrowAt(f: FlowResult): Triple<Float, Float, Float>? {
        val X = docXf()
        val size = 2.4f * X
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        // returns at the end (or after the caret's last word): the new paragraph's first line
        if (returns > 0 && (c == null || (c is Where.After && doc.items.lastOrNull()?.id == c.id)))
            return Triple(f.nextLeft.toFloat(), (f.nextBaseline + (returns - 1) * f.lineHeight).toFloat(), size)
        // the caret at the very start of a paragraph
        if (c is Where.Before && doc.position(c.id)?.second == 0) caretRect(f)?.let { r -> return Triple(r.left - 1.4f * X, r.bottom, size) }
        return null
    }

    private fun shiftedInk(ink: List<InkStroke>, dy: Float) = ink.map { s -> s.withPoints(s.points.map { it.copy(y = it.y + dy) }) }

    // ======================================================================
    // editing
    // ======================================================================

    /** Wraps a change to the document so it can be undone and everything downstream refreshes. */
    private fun edit(block: () -> Unit) {
        if (loading != null) return
        pushUndo()
        val before = doc
        block()
        // items taken out of a list, put in, or moved: your numbers shift down the list with them
        val shift = if (prefs.autoNumber) doc.shiftListNumbers(before) else null
        shift?.let { doc = it.doc }
        // nothing on a locked layer changes, whatever asked for it (changing the layers themselves is fine)
        if (before.changesLocked(doc)) {
            doc = before
            undo.removeLastOrNull()
            Perf.input("locked_refused")
            status("That's on a locked layer. Unlock it to change it.")
            display()
            return
        }
        changed()
        display()
        shift?.toWrite?.takeIf { it.isNotEmpty() }?.let { writeListNumbers(it) }
    }

    /**
     * The list numbers [Doc.shiftListNumbers] had none of yours for (the end of a list that
     * grew), written in for you. Part of the edit that needed them: undo takes them back with it.
     */
    private fun writeListNumbers(plan: List<Pair<Long, String>>) {
        val (xh, slant, color, width) = typeStyle()
        engine.run({ plan.map { (id, t) -> id to engine.type(t, xh, slant, color, width, mapOf(Tags.AUTO_MARKER to "1")) } }, name = "engine.list_shift") { r ->
            val made = r.getOrNull() ?: return@run
            if (loading != null) return@run
            val was = doc
            for ((id, res) in made) {
                val nw = res.words.singleOrNull() ?: continue
                val old = doc.find(id) as? DocWord ?: continue
                doc = doc.replace(setOf(id), listOf(nw.copy(size = old.size, style = old.style)))
            }
            if (doc !== was) { changed(); display() }
        }
    }

    private fun changed() {
        // new words measured their letter height from their own ink: agree with the rest
        doc = doc.steadyMetrics()
        // a list number the app added, then written by you as well: the added one goes
        doc = doc.dropDoubledMarkers()
        // on paper: new paragraphs stay in the box of text they were made in
        doc = doc.fixFrames()
        handler.removeCallbacks(saveTask); handler.postDelayed(saveTask, 1000)
        if (prefs.autoClean || cleaned == null) { handler.removeCallbacks(cleanTask); handler.postDelayed(cleanTask, 300) }
    }

    private fun pushUndo() {
        undo.addLast(doc)
        while (undo.size > 100) undo.removeFirst()
    }

    private fun undoLast() {
        // words still held on screen go in first, so undo takes back the last of them
        putInWriting()
        doc = undo.removeLastOrNull() ?: return toast("Nothing to undo")
        changed()
        display()
    }

    private fun setMode(m: Mode) {
        // Draw tapped again while drawing: pick the drawing ink's colour
        mode = m
        wordLayer.penSelects = m == Mode.SELECT
        markKeys()
        canvas?.color = penColour(m)
        if (::apparatus.isInitialized) apparatus.inkColour = penColour(Mode.DOODLE)
        if (::pivots.isInitialized) pivots.inkColour = penColour(Mode.DOODLE)
    }

    /** What the pen draws in: your chosen drawing colour (or the theme's) for drawings, the theme's ink for writing. */
    private fun penColour(m: Mode): Int =
        if (m == Mode.DOODLE) prefs.drawInk?.let { HexColor.withAlpha(it, 0xff) } ?: Ui.theme.doodleInk else Ui.theme.ink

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
            // val r = res.getOrNull() ?: return@run status("Cleanup failed: ${res.exceptionOrNull()?.message}")
            val error = res.exceptionOrNull()
            if (error != null) {
                android.util.Log.e("HONE_CLEANUP", "Cleanup failed", error)
                return@run status("Cleanup failed: ${error.message}")
            }
            val r = res.getOrThrow()
            if (gen != cleanGen) return@run
            cleaned = r
            cleanedFor = d
            recent.remove(d.id); recent[d.id] = d to r
            // each entry holds a whole cleaned copy of its ink, so long documents don't stay: the one open, and short ones
            var held = recent.values.sumOf { e -> e.second.strokes.sumOf { it.points.size } }
            while (recent.size > 1 && (recent.size > 4 || held > RECENT_POINTS)) {
                held -= recent.remove(recent.keys.first())!!.second.strokes.sumOf { it.points.size }
            }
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
        val done = { res: Result<Engine.ReadResult> -> reading = false; onRead(res, d) }
        if (manual) {
            if (!busy.run(engine, "Reading words…", work, name = "engine.read", done = done)) return
        } else {
            background(+1)
            engine.run(work, name = "engine.read.auto") { res -> background(-1); done(res) }
        }
        reading = true
        status("Reading…")
    }

    private fun onRead(res: Result<Engine.ReadResult>, read: Doc) {
        val r = res.getOrNull() ?: return status("Reading failed: ${res.exceptionOrNull()?.message}")
        if (read.id != doc.id || loading != null) return
        if (engine.mlKit && engine.modelStatus.values.none { it == "ready" }) {
            modelStatus = engine.modelStatus
            return status("Recognition models aren't ready: ${engine.modelStatus}")
        }
        var d = doc
        // only words still there, unconfirmed, and with the ink that was read: a dot or cross
        // added while it was reading (held words make that common) would otherwise get the
        // reading of the word without it, and keep it, since a word with text isn't read again
        var stale = 0
        fun sameInk(id: Long): Boolean {
            val was = read.find(id) as? DocWord ?: return false
            val now = d.find(id) as? DocWord ?: return false
            return (now.main.map { it.id } == was.main.map { it.id } && now.minor.map { it.id } == was.minor.map { it.id }).also { if (!it) stale++ }
        }
        for ((id, t) in r.texts) if (sameInk(id)) d = d.update(id) { item -> if (item is DocWord && item.text?.confirmed != true) item.copy(text = t) else item }
        for ((id, parts) in r.splits) if (d.find(id) != null && sameInk(id)) d = d.replace(setOf(id), parts)
        // list items read into one paragraph ("1. this 2. that") each start their own
        doc = d.splitLists()
        status("Read ${r.read} word(s)" + (if (r.unsure > 0) ", ${r.unsure} unsure (marked ?)" else "") + ", ${r.handsOff} left alone, learned ${r.learned} sample(s)" +
            (if (r.splits.isNotEmpty()) ", split ${r.splits.size} joined word(s)" else ""))
        modelStatus = engine.modelStatus
        refreshLibrary()
        changed()
        display()
        if (r.splits.isNotEmpty() || r.partial || (stale > 0 && prefs.autoRead)) { handler.removeCallbacks(readTask); handler.postDelayed(readTask, if (r.partial) 1500 else 300) }
    }

    /** Counts automatic jobs; the small spinner shows while any are running. */
    private fun background(delta: Int) {
        bgJobs = maxOf(0, bgJobs + delta)
        if (::tray.isInitialized) tray.working.visibility = if (bgJobs > 0) View.VISIBLE else View.INVISIBLE
    }

    private fun toggleClean() {
        showClean = !showClean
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
            is DocBox, is DocTable -> Unit
        }
        return doc.items.filter { item -> keys.any { byKey[it] === item } }
    }

    /** Selects every word and drawing on the document (all pages), but nothing on a locked or hidden layer. */
    private fun selectAll() {
        val keys = SelectAll.keys(wordLayer.words.map { it.key }, wordLayer.passThrough)
        if (keys.isEmpty()) return status("Nothing to select")
        Perf.input("select_all", "n" to keys.size)
        wordLayer.selected = keys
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
        if (layerPickOpen) return fillLayerPick(items)
        if (items.size == 1 && items[0] is DocFigure) return fillFigureMenu(items[0] as DocFigure)
        val words = items.filterIsInstance<DocWord>()
        menu.orientation = LinearLayout.VERTICAL
        if (formatOpen && words.isNotEmpty()) return fillFormatMenu(words)
        val row1 = Ui.row(this)
        if (words.isNotEmpty()) row1.addView(Ui.button(this, "Fix text") { askText(inTapOrder(words)) }.also { Ui.setActive(it, true) })
        // a word the recognizer cut in two: glue it back
        if (words.size >= 2) row1.addView(Ui.button(this, "Join") { joinSelection(words) })
        // several drawings made one: moved, resized and recoloured together
        val drawings = items.filterIsInstance<DocFigure>()
        if (JoinDrawings.canJoin(drawings)) row1.addView(Ui.button(this, "Join drawings") { joinDrawings(drawings) })
        row1.addView(Ui.button(this, "All") { selectAll() })
        // only words are rewritten (a drawing alone: the new words went in at the end and the drawing stayed)
        if (words.isNotEmpty()) row1.addView(Ui.button(this, "Rewrite") { startRewrite(words) })
        row1.addView(Ui.button(this, "Copy") { copySelection() })
        row1.addView(Ui.button(this, "Cut") { copySelection(); deleteSelection() })
        if (words.isNotEmpty()) row1.addView(Ui.button(this, "Format ▸") { formatOpen = true; refillMenu() })
        row1.addView(Ui.dot(this))
        row1.addView(Ui.button(this, "Smaller") { resize(items, 1 / 1.2) })
        row1.addView(Ui.button(this, "Larger") { resize(items, 1.2) })
        row1.addView(Icons.button(this, "delete", "Delete") { deleteSelection() })
        row1.addView(Icons.button(this, "close", "Done") { wordLayer.selected = emptySet() })
        menu.addView(row1)
        val row2 = Ui.row(this)
        // an empty line above the first selected line or below the last (as ↑ / ↓ drawn in the margin do)
        val shown = wordLayer.words.filter { it.key in wordLayer.selected }
        if (shown.isNotEmpty()) {
            row2.addView(Ui.button(this, "Line above") { emptyLineAt(shown.minOf { it.box.centerY() }, below = false) })
            row2.addView(Ui.button(this, "Line below") { emptyLineAt(shown.maxOf { it.box.centerY() }, below = true) })
            // and taking one away again
            row2.addView(Ui.button(this, "− Line above") { removeEmptyLineAt(shown.minOf { it.box.centerY() }, below = false) })
            row2.addView(Ui.button(this, "− Line below") { removeEmptyLineAt(shown.maxOf { it.box.centerY() }, below = true) })
            row2.addView(Ui.dot(this))
        }
        // typed words are a typeface's; turn them into your handwriting (or back) when you want that
        val typedSel = selectedTypedWords()
        if (typedSel.isNotEmpty()) {
            val ids = typedSel.map { it.id }.toSet()
            val text = typedSel.joinToString(" ") { it.text!!.text!! }
            val faces = typedSel.map { w -> w.main.firstOrNull()?.tags?.get(Tags.FONT) ?: "hand" }.toSet()
            row2.addView(fontRow({ faces.singleOrNull() }) { id -> typeIn(text, ids, how = id); refreshKey() })
            row2.addView(Ui.dot(this))
        }
        // a shortcut to the word's form in the Words page: its samples, to check or fix
        words.singleOrNull()?.text?.text?.takeIf { it.isNotBlank() }?.let { t ->
            row2.addView(Ui.button(this, "Word form") { startActivity(Intent(this, LibraryActivity::class.java).putExtra(LibraryActivity.EXTRA_WORD, t)) })
        }
        row2.addView(Ui.button(this, "Repair") { repairSelection(rebuild = false) })
        row2.addView(Ui.button(this, "Rebuild") { repairSelection(rebuild = true) })
        if (words.any { it.repaired != null }) row2.addView(Ui.button(this, "Undo repair") { undoRepair() })
        row2.addView(Ui.dot(this))
        val first = items.first()
        val box = doc.boxOf(first.id)
        // on paper: the box of text it's in, as a whole
        val frame = if (doc.meta.page != null) doc.frameOf(first.id) else null
        if (frame != null) {
            val step = 2.0
            row2.addView(Ui.button(this, "Whole box") { selectFrame(frame.id) })
            row2.addView(Ui.button(this, "Narrower") { edit { doc = doc.resizeFrame(frame.id, frame.width - step) }; selectionShown = emptySet() })
            row2.addView(Ui.button(this, "Wider") { edit { doc = doc.resizeFrame(frame.id, frame.width + step) }; selectionShown = emptySet() })
            doc.meta.page?.let { p ->
                row2.addView(Ui.button(this, "To margins") {
                    edit { doc = doc.resizeFrame(frame.id, p.contentWidthXh).moveFrame(frame.id, frame.page, p.marginXh, frame.y) }
                    selectionShown = emptySet()
                })
            }
            row2.addView(Ui.dot(this))
        }
        if (box != null && doc.meta.page == null) {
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
        menu.addView(layerRow(items))
    }

    /** Front, Back and To layer: the selection's place in the stack of layers. */
    private fun layerRow(items: List<DocItem>): LinearLayout {
        val ids = items.map { it.id }
        val inBlock = ids.any { id -> doc.holderOf(id).let { it is dev.voidfemme.hone.core.Layered.Box || it is dev.voidfemme.hone.core.Layered.Frame } }
        val row = Ui.row(this)
        if (inBlock) {
            row.addView(Ui.button(this, "Front") { edit { doc = doc.toFront(ids) }; selectionShown = emptySet() })
            row.addView(Ui.button(this, "Back") { edit { doc = doc.toBack(ids) }; selectionShown = emptySet() })
            row.addView(Ui.dot(this))
        }
        row.addView(Ui.button(this, "To layer ▸") { layerPickOpen = true; refillMenu() })
        return row
    }

    /** The layers to send the selection to, top of the stack first; the one it's on is marked. */
    private fun fillLayerPick(items: List<DocItem>) {
        val menu = selectionMenu
        menu.orientation = LinearLayout.VERTICAL
        val ids = items.map { it.id }
        val here = ids.map { doc.layerOf(it) }.distinct().singleOrNull()
        menu.addView(Ui.row(this, *(
            doc.layers.reversed().map { l ->
                Ui.button(this, l.name) { moveSelectionToLayer(items, l.id) }.also { Ui.setActive(it, l.id == here) }
            } + listOf(Ui.dot(this), Ui.button(this, "◂ Back") { layerPickOpen = false; refillMenu() })
        ).toTypedArray()))
    }

    /** Sends the selection to [layer]: words still in the text become a free block there first. */
    private fun moveSelectionToLayer(items: List<DocItem>, layer: Int) {
        layerPickOpen = false
        val ids = items.map { it.id }
        val flowing = items.filter { doc.holderOf(it.id).let { h -> h == null || h is dev.voidfemme.hone.core.Layered.Flow } }
        if (flowing.isNotEmpty() && doc.meta.page != null) { toast("Writing on paper is in boxes: select the box"); refillMenu(); return }
        val sel = wordLayer.words.filter { it.key in wordLayer.selected }
        edit {
            if (flowing.isNotEmpty() && sel.isNotEmpty()) {
                val rect = RectF(sel[0].box); for (w in sel) { rect.union(w.box.left, w.box.top); rect.union(w.box.right, w.box.bottom) }
                val X = docXf().toDouble()
                val x = (rect.left - prefs.docMargin * X) / X
                val onlyDrawings = flowing.all { it is DocFigure }
                val y = if (onlyDrawings) ((rect.bottom + scroll) - flowSettings(0.0).top - 2.0 * X) / X
                else ((rect.top + scroll) + 1.6 * X - flowSettings(0.0).top - 2.0 * X) / X
                doc = doc.place(flowing.mapTo(HashSet()) { it.id }, x, y, rect.width() / X + 1.0, layer = layer)
            }
            doc = doc.toLayer(ids, layer)
        }
        status("Moved to ${doc.layer(layer)?.name ?: "the layer"}")
        selectionShown = emptySet()
    }

    // ---------- the layer panel ----------

    private fun showLayers() {
        commitPending()
        var panel: LayerPanel? = null
        fun refresh() {
            if (doc.layer(activeLayer) == null) activeLayer = doc.newItemLayer(null) ?: dev.voidfemme.hone.core.Layers.TEXT
            panel?.show(doc.layers, activeLayer, doc.stack().groupingBy { it.layer }.eachCount())
        }
        fun change(f: () -> Unit) { edit(f); refresh() }
        panel = LayerPanel(this, object : LayerPanel.Actions {
            override fun select(id: Int) { activeLayer = id; refresh() }
            override fun add() {
                change { val (d, id) = doc.addLayer(doc.newLayerName(), above = activeLayer); doc = d; activeLayer = id }
            }
            override fun rename(id: Int) = askLayerName(id) { refresh() }
            override fun shift(id: Int, by: Int) = change { doc = doc.shiftLayer(id, by) }
            override fun setVisible(id: Int, visible: Boolean) {
                change { doc = doc.setLayerVisible(id, visible) }
                if (!visible) wordLayer.selected = emptySet()
            }
            override fun setLocked(id: Int, locked: Boolean) {
                change { doc = doc.setLayerLocked(id, locked) }
                if (locked) wordLayer.selected = emptySet()
            }
            override fun mergeDown(id: Int) {
                val below = doc.layers.getOrNull(doc.layerIndex(id) - 1) ?: return
                change { doc = doc.mergeDown(id); activeLayer = below.id }
                status("Merged into ${below.name}")
            }
            override fun remove(id: Int) {
                val name = doc.layer(id)?.name ?: return
                change { doc = doc.removeLayer(id) }
                wordLayer.selected = emptySet()
                status("Removed $name and what was on it. Undo brings it back")
            }
        })
        refresh()
        cards.sheet("Layers", panel, listOf(CardLayer.Action("Done", primary = true)))
    }

    private fun askLayerName(id: Int, then: () -> Unit) {
        val field = Ui.field(this, doc.layer(id)?.name ?: "")
        cards.sheet("Rename layer", field, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Rename", primary = true) {
                val n = field.text.toString().trim()
                if (n.isNotEmpty()) { edit { doc = doc.renameLayer(id, n) }; then() }
                true
            },
        ))
    }

    /** A drawing: how words flow around it, its size, and where it lives. */
    private fun fillFigureMenu(fig: DocFigure) {
        val menu = selectionMenu
        menu.orientation = LinearLayout.VERTICAL
        fun change(f: (DocFigure) -> DocFigure) { edit { doc = doc.update(fig.id) { f(it as DocFigure) } }; selectionShown = emptySet() }
        val box = doc.boxOf(fig.id)
        // a drawing stays where it was put: free (the default) or, when you ask, in the line like a big word
        menu.addView(Ui.row(this,
            Ui.button(this, "Stays put") {
                if (box != null) { selectionShown = emptySet() } else change { it.copy(wrap = Wrap.BLOCK) }
            }.also { Ui.setActive(it, box != null) },
            Ui.button(this, "In the line") { if (box != null) unbox(box) else change { it.copy(wrap = Wrap.INLINE) } }.also { Ui.setActive(it, box == null) },
            *(if (box != null) arrayOf(Ui.button(this, if (box.wrapText) "Text around" else "Over text") {
                edit { doc = doc.update(box.id) { (it as DocBox).copy(wrapText = !box.wrapText) } }
                selectionShown = emptySet()
            }) else emptyArray()),
            Ui.button(this, if (fig.link != null) "Link ✓" else "Link…") { askLink(setOf(fig.id)) },
        ))
        // turning: the ink itself (a picture's frame, with the picture drawn into it)
        menu.addView(Ui.row(this,
            Ui.label(this, "Turn", 14f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 10f), 0, Ui.dpi(context, 6f), 0) },
            Ui.button(this, "↺ 90°") { rotateFigure(fig, -90.0) },
            Ui.button(this, "↻ 90°") { rotateFigure(fig, 90.0) },
            Ui.button(this, "↺ 5°") { rotateFigure(fig, -5.0) },
            Ui.button(this, "↻ 5°") { rotateFigure(fig, 5.0) },
        ))
        // the drawing's colour: every stroke of it at once (a picture's frame is left alone)
        val current = fig.strokes.filter { it.tags[Tags.KIND] != Tags.PICTURE }.map { it.tags[Tags.INK]?.toIntOrNull() }.distinct()
        if (fig.imageFile == null) menu.addView(Ui.row(this, *INK_COLOURS.map { (c, name) ->
            Ui.button(this, if (c == null) "Aa" else "●") {
                change { f -> f.copy(strokes = f.strokes.map { st ->
                    if (st.tags[Tags.KIND] == Tags.PICTURE) st
                    else st.withPoints(st.points, if (c == null) st.tags - Tags.INK else st.tags + (Tags.INK to c.toString()))
                }) }
            }.apply {
                if (c != null) setTextColor(HexColor.withAlpha(c, 0xff))
                Ui.setActive(this, current == listOf(c))
                contentDescription = "$name ink"
            }
        }.toTypedArray()))
        menu.addView(layerRow(listOf(fig)))
        menu.addView(Ui.row(this,
            Ui.label(this, "Size  ${(fig.scale * 100).toInt()}%", 14f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 10f), 0, Ui.dpi(context, 6f), 0) },
            Ui.button(this, "Smaller") { change { it.copy(scale = (it.scale / 1.25).coerceAtLeast(0.2)) } },
            Ui.button(this, "Larger") { change { it.copy(scale = (it.scale * 1.25).coerceAtMost(5.0)) } },
            Ui.button(this, "Reset") { change { it.copy(scale = 1.0) } },
            Ui.dot(this),
            // a joined drawing: back into the drawings it was joined from
            *(if (JoinDrawings.canSplit(fig)) arrayOf(Ui.button(this, "Split") { splitDrawing(fig) }) else emptyArray()),
            Icons.button(this, "delete", "Delete") { deleteSelection() },
            Icons.button(this, "close", "Done") { wordLayer.selected = emptySet() },
        ))
    }

    /**
     * [fig] turned [degrees] clockwise about its middle. In a free block the block is moved so the middle stays
     * where it was (a block is placed by its left edge and its bottom).
     */
    private fun rotateFigure(fig: DocFigure, degrees: Double) {
        fun bounds(f: DocFigure) = Box.of(f.strokes.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } })
        val before = bounds(fig) ?: return
        val turned = dev.voidfemme.hone.core.FigureRotate.rotated(fig, degrees)
        val after = bounds(turned) ?: return
        val box = doc.boxOf(fig.id)
        val X = docXf().toDouble()
        Perf.input("rotate_drawing", "degrees" to degrees.toInt())
        edit {
            doc = doc.update(fig.id) { turned }
            if (box != null && box.items.size == 1) {
                val dx = (before.width - after.width) / 2 * fig.scale / X
                val dy = (after.height - before.height) / 2 * fig.scale / X
                doc = doc.update(box.id) { (it as DocBox).copy(x = it.x + dx, y = it.y + dy, width = maxOf(it.width, after.width * fig.scale / X + 1.0)) }
            }
        }
        selectionShown = emptySet()
    }

    /** The selection's actions, in the strip above the tray (not floating over the page). */
    private fun updateSelectionMenu() {
        // the calipers' guides are for what's selected
        if (::apparatus.isInitialized) apparatus.invalidate()
        if (!::strip.isInitialized) return
        val sel = wordLayer.words.filter { it.key in wordLayer.selected }
        if (sel.isEmpty() || rewriting != null || dragOffset != null) {
            strip.put(StripHost.Slot.SELECTION, null)
            if (sel.isEmpty()) { selectionShown = emptySet(); formatOpen = false; layerPickOpen = false }
            return
        }
        if (selectionShown != wordLayer.selected) { fillSelectionMenu(); selectionShown = wordLayer.selected.toSet() }
        // head, list and link act on the selection, so their strip stays (and follows it); any other gives way
        if (openKey in setOf("head", "list", "link")) refreshKey()
        else if (openKey != null && strip.get(StripHost.Slot.SELECTION) == null) closeKey()
        strip.put(StripHost.Slot.SELECTION, selectionStrip)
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
        if (!done) { Perf.input("drag", mergeMs = 500); dragOffset = dx to dy; strip.put(StripHost.Slot.SELECTION, null); display(); return }
        Perf.input("drop")
        dragOffset = null
        val items = selectedItems()
        val sel = wordLayer.words.filter { it.key in wordLayer.selected }
        if (items.isEmpty() || sel.isEmpty() || (dx == 0f && dy == 0f)) { display(); updateSelectionMenu(); return }
        val rect = RectF(sel[0].box); for (w in sel) { rect.union(w.box.left, w.box.top); rect.union(w.box.right, w.box.bottom) }
        val X = docXf().toDouble()
        val left = prefs.docMargin * X
        val ids = items.mapTo(HashSet()) { it.id }
        val pg = laid?.pages
        if (pg != null && doc.meta.page != null) { dropOnPage(items, ids, rect, dx, dy, pg); selectionShown = emptySet(); return }
        val box = doc.boxOf(items.first().id)
        edit {
            doc = if (box != null && box.items.map { it.id }.toSet() == ids) doc.moveBox(box.id, box.x + dx / X, box.y + dy / X)
            else {
                // a block's first baseline sits 2 x-heights below its y; tall letters reach ~1.6 above it
                val x = ((rect.left + dx) - left) / X
                // a drawing sits on its bottom edge, words on their baseline (tall letters reach ~1.6 above it)
                val onlyDrawings = items.all { it is DocFigure }
                val y = if (onlyDrawings) ((rect.bottom + dy + scroll) - flowSettings(0.0).top - 2.0 * X) / X
                else ((rect.top + dy + scroll) + 1.6 * X - flowSettings(0.0).top - 2.0 * X) / X
                doc.place(ids, x, y, rect.width() / X + 1.0)
            }
        }
        selectionShown = emptySet()
    }

    private fun unbox(box: DocBox) {
        val placed = lastFlow?.placed.orEmpty().filter { p -> box.items.none { item -> item is DocWord && item.group.key == p.key } }
        val r = lastFlow?.boxes?.get(box.id)
        val X = docXf().toDouble()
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
        val items = selectedItems()
        val words = items.filterIsInstance<DocWord>()
        // the ink itself, by paragraph, for More ▸ Paste (in any of your documents)
        val ids = items.mapTo(HashSet()) { it.id }
        val paras = doc.paragraphs.map { p -> p.items.filter { it.id in ids } }.filter { it.isNotEmpty() }
        if (paras.isNotEmpty()) {
            val starts = doc.paragraphs.firstOrNull { p -> p.items.any { it.id in ids } }?.items?.firstOrNull()?.id == paras.first().first().id
            inkClip = InkClip(paras, starts, words.size)
        }
        // and the text, for other apps: a line per paragraph, empty lines kept between them
        fun said(ws: List<DocWord>) = ws.joinToString(" ") { it.text?.text ?: "…" }
        val chosen = doc.paragraphs.filter { p -> p.items.any { it.id in ids } }
        val inParas = chosen.flatMapTo(HashSet()) { p -> p.items.map { it.id } }
        val lines = chosen.mapIndexed { k, p ->
            (if (k > 0) "\n".repeat(p.blank) else "") + said(p.items.filter { it.id in ids }.filterIsInstance<DocWord>())
        } + listOfNotNull(words.filter { it.id !in inParas }.takeIf { it.isNotEmpty() }?.let { said(it) })   // words in boxes
        val text = lines.filter { it.isNotBlank() || it.contains('\n') }.joinToString("\n")
        if (words.none { it.text?.text != null }) return toast(if (paras.isNotEmpty()) "Copied the ink (it hasn't been read, so no text)" else "Nothing to copy")
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Hone", text))
        toast("Copied: $text")
    }

    /**
     * The copied ink goes in at the caret (or the end). Copied from the start of a
     * paragraph, it starts one here too; a numbered list it lands in or after carries on
     * counting through it, the numbers that change rewritten in your hand.
     */
    private fun pasteInk() {
        val clip = inkClip ?: return
        commitPending()
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        val where = c ?: if (returns > 0 || clip.startsParagraph) Where.EndNewParagraph else Where.End
        val before = doc.items.mapTo(HashSet()) { it.id }
        var at = -1
        var last: Long? = null
        edit {
            var (d, p) = doc.paste(clip.paragraphs, where)
            if (p >= 0) {
                // copied from a paragraph's start, landing mid-paragraph: a paragraph of its own
                val i = d.paragraphs[p].items.indexOfFirst { it.id !in before }
                if (clip.startsParagraph && i > 0) { d = d.breakBefore(d.paragraphs[p].items[i].id); p++ }
            }
            returns = 0
            doc = d
            at = p
            last = d.items.lastOrNull { it.id !in before }?.id
        }
        // keep writing on after what was pasted
        last?.let { if (c != null) caret = Where.After(it) }
        Perf.input("paste", "words" to clip.words)
        if (at >= 0) renumberFrom(at)
    }

    /** The list around paragraph [p] counted straight through: wrong numbers rewritten in your hand. */
    private fun renumberFrom(p: Int) {
        val plan = doc.renumberPlan(p)
        if (plan.isEmpty()) return
        val (xh, slant, color, width) = typeStyle()
        engine.run({ plan.map { (w, t) -> w to engine.type(t, xh, slant, color, width, mapOf(Tags.AUTO_MARKER to "1")) } }, name = "engine.renumber") { r ->
            val made = r.getOrNull() ?: return@run
            edit {
                for ((old, res) in made) {
                    val nw = res.words.singleOrNull() ?: continue
                    if (doc.find(old.id) == null) continue
                    doc = doc.replace(setOf(old.id), listOf(nw.copy(size = old.size, style = old.style)))
                }
            }
            status("Renumbered ${made.size} list item${if (made.size == 1) "" else "s"}")
        }
    }

    // ---------- the writing strip ----------

    /** The writing strip, while it's on. */
    private var writeStrip: View? = null

    /**
     * A strip along the bottom to write a few words in at a time: nothing goes into the
     * document until Put in, so a word and its dots, crosses and punctuation go in
     * together, at the cursor (or the end). The strip doesn't take the pen: you can write
     * anywhere, it's a guide and a place for the buttons.
     */
    private fun toggleStrip() {
        writeStrip?.let { content.removeView(it); writeStrip = null; status(""); Perf.input("strip", "on" to false); return }
        commitPending()
        val h = Ui.dpi(this, 170f)
        val band = object : FrameLayout(this) {
            private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE; strokeWidth = Ui.dp(context, 1.2f)
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 8f), 0f)
            }
            init { setWillNotDraw(false) }
            // the pen and fingers go through to the page; only the buttons take taps
            override fun onTouchEvent(e: android.view.MotionEvent) = false
            override fun onDraw(c: android.graphics.Canvas) {
                c.drawColor(HexColor.withAlpha(Ui.theme.accent, 0x14))
                line.color = HexColor.withAlpha(Ui.theme.accent, 0x70)
                // where the letters sit, and how tall the small ones go
                val base = height * 0.68f
                c.drawLine(Ui.dp(context, 16f), base, width - Ui.dp(context, 16f), base, line)
                line.color = HexColor.withAlpha(Ui.theme.accent, 0x30)
                val xh = this@DocActivity.docXf() * 1.6f
                c.drawLine(Ui.dp(context, 16f), base - xh, width - Ui.dp(context, 16f), base - xh, line)
            }
        }
        val buttons = Ui.row(this,
            Ui.button(this, "Clear") { pending.clear(); drawPending() },
            Ui.button(this, "Put in ⏎") { Perf.input("strip_put"); commitPending() }.also { Ui.setActive(it, true) },
            Icons.button(this, "close", "Stop writing in the strip") { toggleStrip() },
        )
        band.addView(buttons, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.TOP).apply { setMargins(0, Ui.dpi(this@DocActivity, 6f), Ui.dpi(this@DocActivity, 10f), 0) })
        content.addView(band, content.indexOfChild(pageGuard) + 1, FrameLayout.LayoutParams(-1, h, Gravity.BOTTOM))
        writeStrip = band
        Perf.input("strip", "on" to true)
        status("Write a few words on the line, then Put in. They go in at the cursor (or the end).")
    }

    // ---------- pictures ----------

    /** Choose a picture (any app that offers images: files, a gallery); it goes in at the cursor, or at the end. */
    private fun pickPicture() {
        commitPending()
        runCatching {
            pickPictureFile.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"))
        }.onFailure { toast("No app here offers pictures") }
    }

    // Registered as the screen is made, always in this order: that is how a result finds its way back if Android remade the screen meanwhile.
    private val pickPictureFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val under = pictureUnder
        pictureUnder = null
        chosen(r)?.let { addPicture(it, under) }
    }

    private val pickLinkFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val ids = linkFileFor
        linkFileFor = null
        val uri = chosen(r)
        if (ids != null && uri != null) {
            // kept: the link still opens it after a restart
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            Perf.input("link_file")
            edit { doc = doc.linked(ids, uri.toString()) }
        }
    }

    private val savePdfFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = pdfToSave
        pdfToSave = null
        val uri = chosen(r)
        if (d != null && uri != null) {
            runCatching { contentResolver.openOutputStream(uri)?.use { PageSheet.writePdf(d, it, engine.store.imageFile("x").parentFile) } ?: error("no stream") }
                .onSuccess { status("Saved the PDF") }.onFailure { toast("Couldn't write the PDF") }
        }
    }

    /** The file chosen, or null if the chooser was closed without one. */
    private fun chosen(r: ActivityResult): android.net.Uri? = r.data?.data?.takeIf { r.resultCode == RESULT_OK }

    /**
     * Adds the picture at [uri] (copied in with your documents). With [under] (apparatus px, from
     * [ApparatusLayer.underLegs]) it goes just under the calipers' legs, as wide as they read;
     * otherwise in at the cursor, or at the end.
     */
    private fun addPicture(uri: android.net.Uri, under: RectF? = null) {
        val mime = contentResolver.getType(uri) ?: "image/jpeg"
        val ext = when { "png" in mime -> "png"; "webp" in mime -> "webp"; "gif" in mime -> "gif"; else -> "jpg" }
        val xh = sourceXHeight()
        busy.run(engine, "Adding the picture…", {
            // a copy kept with your documents, so the picture stays if the original moves
            val name = contentResolver.openInputStream(uri)!!.use { engine.store.addImage(it, ext) }
            val b = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(engine.store.imageFile(name).path, b)
            if (b.outWidth <= 0 || b.outHeight <= 0) error("not a picture")
            // about two dozen letters wide to start with (resize it like any drawing); under the calipers, as wide as they read
            val w = under?.width()?.toDouble()?.takeIf { it > 1.0 } ?: (26.0 * xh)
            DocFigure.picture(name, w, w * b.outHeight / b.outWidth)
        }, name = "picture.add") { r ->
            val fig = r.getOrNull() ?: return@run toast("Couldn't add that picture")
            Perf.input("picture_add")
            if (under != null) {
                val frame = fig.strokes.first().points
                placePictureUnder(fig, under, (frame.maxOf { it.y } - frame.minOf { it.y }).toDouble())
                return@run
            }
            edit {
                val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
                // at the cursor it sits in the line, about two lines tall (Larger / Smaller in its menu); with no cursor it is
                // pinned where it lands, like any drawing
                val h = fig.strokes.firstOrNull()?.points?.let { p -> (p.maxOf { it.y } - p.minOf { it.y }).toDouble() } ?: xh
                val inLine = fig.copy(wrap = Wrap.INLINE, scale = minOf(1.0, 2.5 * xh / maxOf(h, 1.0)))
                doc = if (c != null) doc.insert(c, listOf(inLine)) else doc.insert(Where.EndNewParagraph, listOf(fig))
                if (c != null) caret = Where.After(fig.id)
                returns = 0
            }
        }
    }

    // ---------- checkpoints ----------

    /**
     * Saved copies of this document to go back to: made when you ask, once a day when you
     * open it, and before a restore (so a restore can be undone). Open one as its own
     * document, or put the document back the way it was.
     */
    private fun showHistory() {
        save()
        val id = doc.id
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var close: () -> Unit = {}
        val df = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
        fun fill() {
            list.removeAllViews()
            list.addView(Ui.muted(this, "Looking…"))
            DocIo.run({ engine.store.checkpoints(id) }) { r ->
                list.removeAllViews()
                val cps = r.getOrNull().orEmpty()
                if (cps.isEmpty()) list.addView(Ui.muted(this, "No checkpoints yet."))
                for (c in cps) {
                    val label = df.format(java.util.Date(c.at)) + if (c.note.isNotEmpty()) "  · ${c.note}" else ""
                    list.addView(Ui.row(this,
                        Ui.label(this, label, 15f).apply { typeface = Ui.serif; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) },
                        Ui.button(this, "Open a copy") { close(); openCheckpointCopy(c) },
                        Ui.button(this, "Restore") { close(); restoreCheckpoint(c) },
                    ), LinearLayout.LayoutParams(-1, -2))
                }
            }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(android.widget.ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(-1, Ui.dpi(context, 320f)))
        }
        fill()
        close = cards.sheet("History of “${doc.title()}”", body, listOf(
            CardLayer.Action("Close"),
            CardLayer.Action("Save a checkpoint now", primary = true) {
                DocIo.run({ engine.store.saveCheckpoint(id, "saved by hand") }) { r ->
                    toast(if (r.getOrNull() != null) "Checkpoint saved" else "Nothing saved yet to keep")
                    fill()
                }
                false
            },
        ))
    }

    /** The checkpoint as a new document of its own; this one stays as it is. */
    private fun openCheckpointCopy(c: PageStore.Checkpoint) {
        save()
        DocIo.run({
            val nid = DocIo.newId(engine.store)
            val d = engine.store.loadCheckpoint(c, nid)
            val df = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
            d.copy(created = System.currentTimeMillis(), meta = d.meta.copy(title = d.title() + " (from " + df.format(java.util.Date(c.at)) + ")"))
        }) { r ->
            val d = r.getOrNull() ?: return@run toast("Couldn't open that checkpoint")
            DocIo.save(engine.store, d)
            Perf.input("checkpoint_copy")
            openDoc(d.id)
        }
    }

    /** The document put back as the checkpoint has it; how it is now saved as a checkpoint first. */
    private fun restoreCheckpoint(c: PageStore.Checkpoint) {
        save()
        val id = doc.id
        DocIo.run({
            engine.store.saveCheckpoint(id, "before restoring")
            engine.store.loadCheckpoint(c, id)
        }) { r ->
            val d = r.getOrNull() ?: return@run toast("Couldn't restore that checkpoint")
            Perf.input("checkpoint_restore")
            edit { doc = d }
            status("Restored. How it was just before is a checkpoint too.")
        }
    }

    /** Once a day, opening a document keeps a checkpoint of it (when it's changed since the last). */
    private fun dailyCheckpoint(id: String) {
        DocIo.run({
            val last = engine.store.checkpoints(id).firstOrNull()
            val f = java.io.File(java.io.File(filesDir, "docs"), "$id.json")
            if (f.isFile && (last == null || (System.currentTimeMillis() - last.at > 20 * 3600_000L && f.lastModified() > last.at)))
                engine.store.saveCheckpoint(id, "daily")
        }) {}
    }

    // ---------- zoom ----------

    /** Zoom: a slider and a box to type a percentage in, both the same setting (pinching changes it too). */
    private fun askZoom() {
        val base = 14f
        fun pct() = prefs.docXhDp / base * 100f
        val field = Ui.field(this, "%.0f".format(java.util.Locale.ROOT, pct())).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            minWidth = Ui.dpi(context, 90f)
        }
        var setting = false
        val (row, setSlider) = Ui.slider(this, "Zoom", 0.3, 3.4, pct() / 100.0) { v ->
            if (setting) return@slider
            prefs.docXhDp = (base * v).toFloat().coerceIn(4f, 48f)
            setting = true; field.setText("%.0f".format(java.util.Locale.ROOT, v * 100)); setting = false
            display()
        }
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (setting) return
                val v = s?.toString()?.toFloatOrNull() ?: return
                if (v < 30f || v > 340f) return
                prefs.docXhDp = (base * v / 100f).coerceIn(4f, 48f)
                setting = true; setSlider(v / 100.0); setting = false
                display()
            }
        })
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(row)
            addView(Ui.row(context, field, Ui.label(context, "%", 15f),
                Ui.button(context, "100%") { field.setText("100") }))
        }
        cards.sheet("Zoom", body, listOf(CardLayer.Action("Done", primary = true)))
    }

    // ---------- find and replace ----------

    /** The page area: paper, ink, the word layer, panels and cards. */
    private lateinit var content: FrameLayout

    private var findOpen = false
    private var closeFindCard: (() -> Unit)? = null
    private var findQuery = ""
    private var findCase = false
    private var findMatches: List<dev.voidfemme.hone.core.Find.Match> = emptyList()
    private var findIndex = 0
    private var findFor: Doc? = null
    private var findCount: TextView? = null

    /**
     * A bar to find words by what they say (whole words, a few in a row) and replace them:
     * with what you type, written in your hand, or with handwriting you copied.
     */
    private fun openFind() {
        if (findOpen) return
        commitPending()
        findOpen = true
        val ime = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        val find = Ui.field(this, findQuery).apply { hint = "Find words"; minWidth = Ui.dpi(context, 200f); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH }
        val repl = Ui.field(this, "").apply { hint = "Replace with"; minWidth = Ui.dpi(context, 200f) }
        val count = Ui.label(this, "", 13f).apply { setPadding(Ui.dpi(context, 8f), 0, Ui.dpi(context, 8f), 0) }
        findCount = count
        var useInk = false
        val caseButton = Ui.button(this, "Aa") { b -> findCase = !findCase; Ui.setActive(b, findCase); findFor = null; refreshFind(scrollTo = true) }.apply { contentDescription = "Match capitals" }
        val inkButton = Ui.button(this, "Use copied ink") { b -> useInk = !useInk; Ui.setActive(b, useInk); repl.isEnabled = !useInk }
        val row1 = Ui.row(this, find, count,
            Ui.button(this, "◂") { stepFind(-1) }, Ui.button(this, "▸") { stepFind(+1) }, caseButton,
            Icons.button(this, "close", "Close") { closeFind() })
        val row2 = Ui.row(this, repl,
            Ui.button(this, "Replace") { replaceFound(repl.text.toString(), useInk, all = false) },
            Ui.button(this, "All") { replaceFound(repl.text.toString(), useInk, all = true) })
        if (inkClip != null) row2.addView(inkButton)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dpi(context, 8f)
            setPadding(p, Ui.dpi(context, 4f), p, Ui.dpi(context, 4f))
            addView(row1); addView(row2)
        }
        find.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { findQuery = s?.toString() ?: ""; findFor = null; findIndex = 0; refreshFind(scrollTo = true) }
        })
        find.setOnEditorActionListener { _, action, _ -> if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) { stepFind(+1); true } else false }
        strip.put(StripHost.Slot.TASK, bar)
        closeFindCard = { if (strip.get(StripHost.Slot.TASK) === bar) strip.put(StripHost.Slot.TASK, null) }
        find.post { find.requestFocus(); ime.showSoftInput(find, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
        Perf.input("find_open")
        refreshFind(scrollTo = true)
        updateBack()
    }

    private fun closeFind() {
        findOpen = false
        closeFindCard?.invoke(); closeFindCard = null
        getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(window.decorView.windowToken, 0)
        wordLayer.found = emptyList(); wordLayer.foundCurrent = -1
        findFor = null
        updateBack()
    }

    /** Matches worked out again when the document or the query changed; their boxes on screen always. */
    private fun refreshFind(scrollTo: Boolean = false) {
        if (!findOpen) return
        if (findFor !== doc) {
            // hidden layers aren't searched
            findMatches = dev.voidfemme.hone.core.Find.all(shownDoc(), findQuery, findCase)
            findFor = doc
            findIndex = findIndex.coerceIn(0, maxOf(0, findMatches.size - 1))
        }
        val f = lastFlow
        val byKey = f?.placed?.associateBy { it.key }.orEmpty()
        val rects = findMatches.map { m ->
            val boxes = m.ids.mapNotNull { id -> (doc.find(id) as? DocWord)?.group?.key?.let { byKey[it]?.box } }
            boxes.reduceOrNull { a, b -> a.union(b) }?.let { b -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) } ?: RectF()
        }
        wordLayer.found = rects
        wordLayer.foundCurrent = if (findMatches.isEmpty()) -1 else findIndex
        findCount?.text = when {
            findQuery.isBlank() -> ""
            findMatches.isEmpty() -> "none"
            else -> "${findIndex + 1} of ${findMatches.size}"
        }
        if (scrollTo && findMatches.isNotEmpty()) {
            val r = rects[findIndex]
            val h = canvas?.view?.height ?: return
            // to the third of the screen below the bar, if it's not on screen already
            if (r.top < Ui.dp(this, 120f) || r.bottom > h * 0.8f) { scroll += r.centerY() - h / 3f; display() }
        }
    }

    private fun stepFind(by: Int) {
        if (findMatches.isEmpty()) return
        findIndex = (findIndex + by + findMatches.size) % findMatches.size
        refreshFind(scrollTo = true)
    }

    /**
     * The current match (or [all] of them) replaced: by [text] written in your hand, keeping
     * the punctuation around each match, or by the handwriting you copied ([useInk]).
     */
    private fun replaceFound(text: String, useInk: Boolean, all: Boolean) {
        // found on a locked layer: shown, but not replaced
        val targets = (if (all) findMatches else listOfNotNull(findMatches.getOrNull(findIndex))).filter { m -> m.ids.all { doc.isEditable(it) } }
        if (targets.isEmpty()) return status("Nothing to replace: that's on a locked layer")
        val clip = inkClip
        Perf.input("replace", "all" to all, "n" to targets.size, "ink" to useInk)
        if (useInk && clip != null) {
            edit {
                for (m in targets) {
                    if (m.ids.none { doc.find(it) != null }) continue
                    val (d, _) = doc.paste(clip.paragraphs.take(1), Where.Before(m.ids.first()))
                    doc = d.remove(m.ids.toSet())
                }
            }
            findFor = null
            return status("Replaced ${targets.size} with the copied ink")
        }
        if (text.isBlank()) return toast("Type what goes in their place (or pick Use copied ink)")
        val (xh, slant, color, width) = typeStyle()
        busy.run(engine, "Writing…", {
            targets.map { m -> m to engine.type(dev.voidfemme.hone.core.Find.replaced(m, text), xh, slant, color, width) }
        }, name = "engine.replace") { r ->
            val made = r.getOrNull() ?: return@run
            made.firstOrNull { it.second.missing.isNotEmpty() }?.let { return@run missingLetters(it.second.missing) }
            edit {
                for ((m, res) in made) {
                    val first = doc.find(m.ids.first()) as? DocWord ?: continue
                    val words = res.words.map { it.copy(size = first.size, style = first.style) }
                    doc = doc.replace(m.ids.toSet(), words)
                }
            }
            findFor = null
            status("Replaced ${made.size}")
        }
    }

    // ---------- typing in your hand ----------

    /** Letter size, lean, colour and pen width for words made to sit among yours. */
    private fun typeStyle(): TypeStyle {
        val ws = doc.words.filter { !it.isMade() }
        val slant = ws.map { it.metrics.slant }.sorted().let { if (it.isEmpty()) 0.2 else it[it.size / 2] }
        val strokes = ws.flatMap { it.main }
        val width = strokes.map { it.width }.sorted().let { if (it.isEmpty()) Ui.dp(this, prefs.strokeWidthDp) else it[it.size / 2] }
        val color = strokes.firstOrNull()?.color ?: Ui.theme.ink
        return TypeStyle(sourceXHeight(), slant, color, width)
    }

    private data class TypeStyle(val xh: Double, val slant: Double, val color: Int, val width: Float)

    /** Type words; they go in at the caret (or the end) written in your hand. */
    private fun askType(replace: Set<Long>? = null, start: String = "") {
        commitPending()
        val field = Ui.field(this, start).apply {
            textSize = 22f
            typeface = Ui.serif
            hint = "Type here"
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(typeFontRow())
            addView(Ui.muted(context, "Written with your letters; ones you haven't written yet come out in a plain font. Pick a typeface to set it in that instead.")
                .apply { setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 8f), 0, 0) })
        }
        val ime = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        fun go(): Boolean {
            val text = field.text.toString().trim()
            if (text.isEmpty()) return true
            ime.hideSoftInputFromWindow(field.windowToken, 0)
            typeIn(text, replace)
            return true
        }
        val close = cards.sheet(if (replace != null) "Retype" else "Type", body, listOf(
            CardLayer.Action("Cancel") { ime.hideSoftInputFromWindow(field.windowToken, 0); true },
            CardLayer.Action("Write it", primary = true) { go() },
        ), onCancel = { ime.hideSoftInputFromWindow(field.windowToken, 0) })
        field.setOnEditorActionListener { _, action, _ ->
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { go(); close(); true } else false
        }
        field.post { field.requestFocus(); field.setSelection(field.text.length); ime.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
    }

    /** The toolbar's Type: in place of the words being rewritten, if any (their text to start from), or at the caret. */
    private fun typeButton() {
        val ids = rewriting ?: return openTypeBar()
        val known = doc.words.filter { it.id in ids }.mapNotNull { it.text?.text }.joinToString(" ")
        askType(replace = ids, start = known)
    }

    /** Words just typed, which land with the soft settle the next time the page is laid out. */
    private val arriving = HashSet<Long>()

    /**
     * [text] written in your hand (or set in a typeface, if that's what you chose or the words
     * replaced were): in place of [replace], or at the caret, or at the end. [quiet]: without
     * the busy cover (typing straight onto the page). [done] runs once the words are in.
     */
    private fun typeIn(text: String, replace: Set<Long>?, quiet: Boolean = false, how: String? = null, done: () -> Unit = {}) {
        val (xh, slant, color, width0) = typeStyle()
        // typed words are a typeface's, plain, unless you choose your hand; retyping keeps how they were set
        val font = when {
            how != null -> how.takeIf { it != "hand" }
            replace != null -> doc.words.filter { it.id in replace }.firstNotNullOfOrNull { it.main.firstOrNull()?.tags?.get(Tags.FONT) }
            else -> prefs.typeFont.takeIf { it != "hand" }
        }
        // a typeface's words are painted filled; this width only adds weight to them (hone.conf type-weight)
        val width = if (font != null) maxOf(0.5f, width0 * prefs.typeWeight) else width0
        Perf.input("type", "chars" to text.length)
        fun finish(r: Result<dev.voidfemme.hone.core.Typing.Result>) {
            val res = r.getOrNull()
            if (res == null) return done()
            if (res.missing.isNotEmpty()) {
                if (quiet) status("Couldn't write: ${res.missing.joinToString(" ")}") else missingLetters(res.missing)
                return done()
            }
            val words: List<DocItem> = res.words
            if (words.isEmpty()) return done()
            arriving.addAll(words.map { it.id })
            edit {
                val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
                doc = when {
                    replace != null && replace.any { doc.find(it) != null } -> doc.replace(replace, doc.styledLike(replace, words))
                    c != null -> doc.insert(c, words)
                    returns > 0 -> doc.appendParagraph(words, returns - 1)
                    else -> doc.insert(Where.End, words)
                }
                if (replace == null && returns > 0 && c != null) doc = doc.breakBefore(words.first().id, returns - 1)
                if (replace == null) returns = 0
                if (c != null || replace != null) caret = Where.After(words.last().id)
            }
            // typed in place of the words being rewritten: that rewrite is done
            if (replace != null && replace == rewriting) cancelRewrite()
            wordLayer.selected = emptySet()
            done()
        }
        if (quiet) engine.run({ engine.type(text, xh, slant, color, width, font = font) }, name = "engine.type_live") { finish(it) }
        else busy.run(engine, "Writing…", { engine.type(text, xh, slant, color, width, font = font) }, name = "engine.type") { finish(it) }
    }


    // ---------- tables drawn by hand ----------

    /** A drawing that looks like a table (it glows until you make it one), and its grid as laid out. */
    private class TableCand(val figure: Long, val grid: TableGrid)
    private var tableCands: List<TableCand> = emptyList()
    private var tableCandsFor: Laid? = null
    /** The glowing drawing you tapped: lines drawn now join it, until Make cells. */
    private var tableEdit: TableCand? = null
    /** A made table you're adding lines to. */
    private var tableAdding: Long? = null
    /** A made table whose bar is open, and the cell you tapped (rows and columns are added or removed there). */
    private var tableOpen: Pair<Long, Int>? = null
    /** Lines drawn for [tableEdit] or [tableAdding], where they're shown (no scroll). */
    private val tableExtra = ArrayList<InkStroke>()
    private var tableBar: View? = null
    /** The table being dragged up or down the page. */
    private var movingTable: Long? = null

    private fun extraOnScreen(): List<InkStroke> =
        if (tableExtra.isEmpty()) emptyList() else tableExtra.map { st -> st.withPoints(st.points.map { it.copy(y = it.y - scroll) }) }

    private fun findTables(l: Laid): List<TableCand> {
        val byId = l.strokes.associateBy { it.id }
        // drawings in the text, and drawings that stay where they were drawn (free blocks): a table
        // drawn in two goes, or left unmade and pinned when the document was opened again, still glows
        val figures = doc.paragraphs.flatMap { it.items } + doc.boxes.flatMap { it.items }
        return figures.filterIsInstance<DocFigure>().filter { it.strokes.size >= 2 && it.imageFile == null && Flow.figureKey(it.strokes) !in untouchable }.mapNotNull { f ->
            Tables.detect(f.strokes.mapNotNull { byId[it.id] }, l.settings.xHeight)?.let { TableCand(f.id, it.grid) }
        }
    }

    private fun rectOf(b: Box, dy: Float) = RectF(b.minX.toFloat(), b.minY.toFloat() + dy, b.maxX.toFloat(), b.maxY.toFloat() + dy)

    /** Drawings that look like tables glow; so does a made table while its bar is open. */
    private fun refreshTableGlow(l: Laid) {
        // what's locked or hidden, for this document (display() asks again later; it's kept per document)
        if (untouchableFor !== doc) { untouchableFor = doc; untouchable = doc.untouchableKeys() }
        if (tableCandsFor !== l) {
            tableCandsFor = l
            tableCands = Perf.part("find_tables") { findTables(l) }
            if (tableEdit != null && tableCands.none { it.figure == tableEdit?.figure }) endTableEdit()
        }
        val open = tableOpen?.first ?: tableAdding
        if (open != null && doc.tables.none { it.id == open }) { endTableEdit(); return }
        wordLayer.tablesActive = tableEdit != null || open != null
        val dy = -scroll
        val openRect = open?.let { id -> l.flow.tables[id]?.box?.let { rectOf(it, dy) } }
        wordLayer.tables = when {
            openRect != null -> listOf(openRect)
            tableEdit != null -> tableCands.filter { it.figure == tableEdit?.figure }.map { rectOf(it.grid.box, dy) }
            else -> tableCands.map { rectOf(it.grid.box, dy) }
        }
        // each made table has a handle at its top-left corner: tap for its options, drag to move it
        val hs = Ui.dp(this, 18f); val gap = Ui.dp(this, 4f)
        // none on a locked or hidden layer: the pen passes through those
        wordLayer.tableHandles = if (tableEdit != null || tableAdding != null) emptyList() else l.flow.tables.filterKeys { FlowResult.tableKey(it) !in untouchable }.map { (id, g) ->
            val b = g.box
            val x = (b.minX.toFloat() - hs - gap).coerceAtLeast(gap)
            val y = b.minY.toFloat() + dy - hs - gap
            id to RectF(x, y, x + hs, y + hs)
        }
        wordLayer.tableHandleActive = tableOpen?.first
    }

    /** Every stroke of table [id] (its lines and what's written in it), for dragging it. */
    private fun tableStrokeIds(id: Long): Set<Long> {
        val t = doc.tables.firstOrNull { it.id == id } ?: return emptySet()
        val out = HashSet<Long>()
        t.lines.forEach { out.add(it.id) }
        for (item in t.contents) when (item) {
            is DocWord -> item.group.strokes.forEach { out.add(it.id) }
            is DocFigure -> item.strokes.forEach { out.add(it.id) }
            else -> Unit
        }
        return out
    }

    /**
     * A tap on a table. In a made table's cell: the caret goes there (an empty cell takes it
     * too) and the table's bar opens. On a glowing drawing: it opens for lines it missed.
     * True if the tap was for a table.
     */
    private fun tapTable(x: Float, y: Float): Boolean {
        // drawing lines for a table: taps don't move anything
        if (tableEdit != null || tableAdding != null) return true
        val f = touchFlow ?: return false
        for ((id, g) in f.tables) {
            val cell = g.cellAt(x.toDouble(), y.toDouble()) ?: continue
            val t = doc.tables.firstOrNull { it.id == id } ?: continue
            Perf.input("table_tap")
            caret = t.cells.getOrNull(cell)?.lastOrNull()?.let { Where.After(it.id) } ?: Where.InCell(id, cell)
            returns = 0
            // the options follow the caret if they're open for this table; otherwise just the cursor moves
            if (tableOpen?.first == id) showTableMenu(id, cell) else if (tableOpen != null) endTableEdit()
            updateBack()
            display()
            return true
        }
        if (tableOpen != null) { endTableEdit(); return false }
        val X = docXf().toDouble()
        val hit = tableCands.firstOrNull { it.grid.box.expand(0.5 * X).contains(dev.voidfemme.hone.core.Vec(x.toDouble(), y.toDouble() + scroll)) } ?: return false
        Perf.input("table_open")
        tableEdit = hit
        tableExtra.clear()
        showBar("A table. Draw any line it missed, then make cells.",
            "Undo line" to { undoTableLine() }, "Cancel" to { endTableEdit() }, "Make cells" to { makeTable() })
        display()
        return true
    }

    private fun undoTableLine() {
        if (tableExtra.isEmpty()) return
        tableExtra.removeAt(tableExtra.size - 1)
        drawPending()
    }

    /** A bar at the top of the page: a note and some buttons (the last one stands out). */
    private fun showBar(note: String, vararg buttons: Pair<String, () -> Unit>) {
        closeKey()
        tableBar?.let { if (strip.get(StripHost.Slot.TASK) === it) strip.put(StripHost.Slot.TASK, null) }
        val c = this
        val bar = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dpi(context, 8f)
            setPadding(p, Ui.dpi(context, 4f), p, Ui.dpi(context, 4f))
            isClickable = true
            addView(Ui.muted(context, note).apply { setPadding(0, 0, Ui.dpi(context, 10f), 0) })
            buttons.forEachIndexed { i, (label, act) ->
                addView(Ui.button(context, label) { act() }.also { if (i == buttons.lastIndex) Ui.setActive(it, true) })
            }
        }
        bar.setPadding(Ui.dpi(c, 14f), Ui.dpi(c, 4f), Ui.dpi(c, 8f), Ui.dpi(c, 4f))
        val scroller = HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(bar) }
        strip.put(StripHost.Slot.TASK, scroller)
        tableBar = scroller
        updateBack()
    }

    /** A made table's bar: rows and columns at the cell you tapped, more lines, back to a drawing. */
    private fun showTableMenu(id: Long, cell: Int) {
        val t = doc.tables.firstOrNull { it.id == id } ?: return
        tableOpen = id to cell
        val row = cell / t.grid.columns; val col = cell % t.grid.columns
        fun change(f: (DocTable) -> DocTable, cellAfter: (DocTable) -> Int) {
            var next = cell
            edit {
                doc = doc.update(id) { item -> f(item as DocTable).also { next = cellAfter(it) } }
                // the caret stays in the tapped cell (which may have moved)
                val nt = doc.tables.firstOrNull { it.id == id }
                if (nt != null) caret = nt.cells.getOrNull(next)?.lastOrNull()?.let { Where.After(it.id) } ?: Where.InCell(id, next.coerceIn(0, nt.grid.cellCount - 1))
            }
            showTableMenu(id, next)
        }
        val al = t.alignOf(col)
        fun align(a: Int) = { edit { doc = doc.update(id) { (it as DocTable).withAlign(col, if (al == a) CellAlign.AUTO else a) } }; showTableMenu(id, cell) }
        val float = doc.floatOf(id)
        fun floatEdit(f: (DocBox) -> DocBox) { float?.let { b -> edit { doc = doc.update(b.id) { f(it as DocBox) } }; showTableMenu(id, cell) } }
        showBar("Row ${row + 1}, column ${col + 1}. Drag the handle to move the table" + (if (float != null) " anywhere." else ", sideways to float it beside the text."),
            (if (float == null) "Float beside text" else "In the text") to {
                if (float == null) { val g = lastFlow?.tables?.get(id); if (g != null) floatTableAt(id, g.box.minX, g.box.minY + scroll) }
                else { val at = paragraphBelow(lastFlow?.tables?.get(id)?.box?.minY?.plus(scroll), id); edit { doc = doc.sinkTable(id, at) } }
                showTableMenu(id, cell)
            },
            *(if (float == null) emptyArray() else arrayOf(
                (if (float.wrapText) "■ Text wraps" else "Text wraps") to { floatEdit { it.copy(wrapText = !it.wrapText) } },
                "Narrower" to { floatEdit { it.copy(width = maxOf(4.0, it.width * 0.85)) } },
                "Wider" to { floatEdit { it.copy(width = it.width * 1.18) } },
            )),
            (if (al == CellAlign.LEFT) "■ Left" else "Left") to align(CellAlign.LEFT),
            (if (al == CellAlign.CENTER) "■ Center" else "Center") to align(CellAlign.CENTER),
            (if (al == CellAlign.RIGHT) "■ Right" else "Right") to align(CellAlign.RIGHT),
            "+ Row" to { change({ it.withAdded(row) }) { nt -> row * nt.grid.columns + col } },
            "+ Column" to { change({ it.withAdded(col, column = true) }) { nt -> row * nt.grid.columns + col } },
            "− Row" to { if (t.grid.rowCount > 1) change({ it.without(row) }) { nt -> minOf(row, nt.grid.rowCount - 1) * nt.grid.columns + col } },
            "− Column" to { if (t.grid.columns > 1) change({ it.without(col, column = true) }) { nt -> row * nt.grid.columns + minOf(col, nt.grid.columns - 1) } },
            "Add lines" to { startAddingLines(id) },
            "Back to a drawing" to { endTableEdit(); caret = null; edit { doc = doc.sinkTable(id).unmakeTable(id) } },
            "Done" to { endTableEdit() },
        )
    }

    private fun startAddingLines(id: Long) {
        tableOpen = null
        tableAdding = id
        tableExtra.clear()
        caret = null
        showBar("Draw the lines it missed.", "Undo line" to { undoTableLine() }, "Cancel" to { endTableEdit() }, "Done" to { finishAddingLines() })
        display()
    }

    /** Lines drawn on a made table join it: from where it's shown back to where it was drawn. */
    private fun finishAddingLines() {
        val id = tableAdding ?: return endTableEdit()
        val shown = laid?.flow?.tables?.get(id)
        val t = doc.tables.firstOrNull { it.id == id }
        if (shown != null && t != null && tableExtra.isNotEmpty()) {
            val k = (t.grid.cols.last() - t.grid.cols.first()) / maxOf(shown.cols.last() - shown.cols.first(), 1e-6)
            val back = Tables.warp(tableExtra, shown, t.grid, k).map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TABLE)) }
            edit { doc = doc.update(id) { (it as DocTable).withLines(back) } }
        }
        endTableEdit()
    }

    private fun endTableEdit() {
        tableEdit = null
        tableAdding = null
        tableOpen = null
        movingTable = null
        tableExtra.clear()
        tableBar?.let { if (strip.get(StripHost.Slot.TASK) === it) strip.put(StripHost.Slot.TASK, null) }
        tableBar = null
        updateBack()
        display()
    }

    /**
     * The glowing drawing (and any lines added) becomes a table: your lines stay yours and
     * stretch with the cells, each cell wraps its own words and grows taller for them, and
     * words already sitting inside a cell move into it.
     */
    private fun makeTable() {
        val cand = tableEdit ?: return
        val l = laid ?: return
        val fig = doc.find(cand.figure) as? DocFigure ?: return endTableEdit()
        val shown = l.flow.placed.firstOrNull { it.key == Flow.figureKey(fig.strokes) }?.box ?: return endTableEdit()
        val raw = inkBox(fig.strokes) ?: return endTableEdit()
        // from where the drawing is shown back to where it was drawn
        val k = if (shown.width > 1) raw.width / shown.width else 1.0
        fun backX(x: Double) = raw.minX + (x - shown.minX) * k
        fun backY(y: Double) = raw.minY + (y - shown.minY) * k
        val added = tableExtra.map { s -> s.withPoints(s.points.map { it.copy(x = backX(it.x.toDouble()).toFloat(), y = backY(it.y.toDouble()).toFloat()) }) }
        val xh = sourceXHeight()
        val found = Tables.detect(fig.strokes + added, xh) ?: return toast("That still doesn't look like a table. Draw the missing lines.")
        // everything you added belongs to the table, even marks that aren't lines
        val lines = (found.lines + added.filter { a -> found.lines.none { it.id == a.id } }).map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TABLE)) }
        val rest = fig.strokes.filter { s -> lines.none { it.id == s.id } }
        val table = DocTable.of(lines, found.grid, xh)
        // words written inside a cell move into it, in reading order
        val inCell = HashMap<Int, MutableList<Triple<Int, Double, DocItem>>>()
        for (p in l.flow.placed) {
            val w = doc.wordByKey(p.key) ?: continue
            if (doc.position(w.id) == null) continue
            val c = found.grid.cellAt(backX(p.box.centerX), backY(p.box.centerY)) ?: continue
            inCell.getOrPut(c) { ArrayList() }.add(Triple(p.line, p.box.minX, w))
        }
        val moving = inCell.values.flatten().map { it.third.id }.toSet()
        edit {
            var d = doc.remove(moving)
            d = d.replace(setOf(fig.id), listOf(table) + (if (rest.isEmpty()) emptyList() else listOf(fig.copy(id = Doc.newId(), strokes = rest))))
            for ((c, ws) in inCell) d = d.addToCell(table.id, c, ws.sortedWith(compareBy({ it.first }, { it.second })).map { it.third })
            doc = d
        }
        tableEdit = null
        tableExtra.clear()
        endTableEdit()
        status("A table: ${found.grid.columns} × ${found.grid.rowCount}. Write in a cell; tap one for rows, columns and moving it.")
    }

    /** The table cell under a point on screen (table id and cell), for ink written there. */
    private fun cellAtScreen(x: Double, y: Double): Pair<Long, Int>? {
        val f = touchFlow ?: return null
        for ((id, g) in f.tables) g.cellAt(x, y)?.let { return id to it }
        return null
    }

    /** A tap on a table's handle: its options open (or close, if they were open), at the caret's cell if it's in this table. */
    private fun tapHandle(id: Long) {
        if (tableOpen?.first == id) return endTableEdit()
        Perf.input("table_handle")
        showTableMenu(id, caretCell(id) ?: 0)
        display()
    }

    /** The cell of table [id] the caret is in, or null. */
    private fun caretCell(id: Long): Int? {
        val c = caret ?: return null
        if (c is Where.InCell) return c.cell.takeIf { c.table == id }
        val t = doc.tables.firstOrNull { it.id == id } ?: return null
        val a = anchorOf(c)
        return t.cells.indexOfFirst { cell -> cell.any { it.id == a } }.takeIf { it >= 0 }
    }

    /** Dragging a table by its handle: it follows the finger, and drops between the paragraphs nearest to where it's let go. */
    private fun dragTable(id: Long, dx: Float, dy: Float, done: Boolean) {
        if (!done) {
            if (movingTable == null) Perf.input("table_drag")
            movingTable = id; dragOffset = dx to dy; display(); return
        }
        dragOffset = null
        movingTable = null
        val f = lastFlow ?: return display()
        val own = f.placed.firstOrNull { it.key == FlowResult.tableKey(id) }?.box ?: return display()
        // a table beside the text goes where it's let go; one in the text, pulled sideways, floats there
        val sideways = kotlin.math.abs(dx) > 1.5f * docXf()
        if (doc.floatOf(id) != null || sideways) {
            if (kotlin.math.abs(dx) < Ui.dp(this, 4f) && kotlin.math.abs(dy) < Ui.dp(this, 4f)) return display()
            floatTableAt(id, own.minX + dx, own.minY + dy + scroll)
            tableOpen?.let { (tid, c) -> showTableMenu(tid, c) }
            return
        }
        if (kotlin.math.abs(dy) < Ui.dp(this, 8f)) return display()
        val at = paragraphBelow(own.minY + dy, id)
        edit { doc = doc.moveBlock(id, at) }
        tableOpen?.let { (tid, c) -> showTableMenu(tid, c) }
    }

    /** The first item of the first paragraph (not table [except]'s own) that starts below [top] (document px), or null for the end. */
    private fun paragraphBelow(top: Double?, except: Long): Long? {
        val f = lastFlow ?: return null
        if (top == null) return null
        val at = f.placed.associateBy { it.key }
        fun keyOf(item: DocItem) = when (item) {
            is DocWord -> item.group.key; is DocFigure -> Flow.figureKey(item.strokes); is DocTable -> FlowResult.tableKey(item.id); else -> null
        }
        return doc.paragraphs.filter { p -> p.items.none { it.id == except } }.firstOrNull { p ->
            val t = p.items.mapNotNull { keyOf(it)?.let { k -> at[k]?.box?.minY } }.minOrNull() ?: return@firstOrNull false
            t > top
        }?.items?.firstOrNull()?.id
    }

    /**
     * Table [id] floating with its top-left corner at ([x], [y]) px (unscrolled), like a box of
     * text: the lines beside it make room. On paper it sits on the page under that spot.
     */
    private fun floatTableAt(id: Long, x: Double, y: Double) {
        val f = lastFlow ?: return
        val g = f.tables[id] ?: return
        val X = docXf().toDouble()
        val width = doc.floatOf(id)?.width ?: (g.box.width / X)
        val pg = laid?.pages
        edit {
            if (pg != null && doc.meta.page != null) {
                val (p, px, py) = pg.onPage(x, y)
                doc = doc.floatTable(id, maxOf(0.0, px), maxOf(0.0, py), width, layer = newBlockLayer())
                doc.floatOf(id)?.let { doc = doc.moveBoxTo(it.id, p, maxOf(0.0, px), maxOf(0.0, py)) }
            } else {
                val s = flowSettings(0.0)
                doc = doc.floatTable(id, maxOf(0.0, (x - (s.originX + s.margin * X)) / X), maxOf(0.0, (y - (s.originY + s.top)) / X), width, layer = newBlockLayer())
            }
        }
    }

    /** A table's lines (in the coordinates of the page as written) as a drawing where you drew it; it glows. */
    private fun placeDrawing(lines: List<InkStroke>) {
        val box = Box.of(lines.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return
        val X = docXf().toDouble()
        val fig = DocFigure(Doc.newId(), shiftedInk(lines, scroll).map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TABLE)) }, Wrap.BLOCK)
        // on paper, away from any box of text: a box of its own, where it was drawn
        val pg = laid?.pages
        // Text locked or hidden: the table's lines stay a drawing of their own, where they were drawn
        if (!doc.textWritable()) {
            val s = flowSettings(0.0)
            val spot = DocWrite.figureSpot(box.copy(minY = box.minY + scroll, maxY = box.maxY + scroll), s.margin * X, s.top, X)
            if (pg != null && doc.meta.page != null) {
                val (p, x, _) = pg.onPage(box.minX, box.minY + scroll)
                val y = (box.maxY + scroll - pg.breaks.pageTop(p)) / X - 2.0
                edit { doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), x, y, box.width / X + 1.0, layer = newBlockLayer()); doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y) }
            } else edit { doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), spot.x, spot.y, spot.width, wrapText = true, layer = newBlockLayer()) }
            return
        }
        if (pg != null && doc.meta.page != null && pg.frameAt(box.minX, box.minY + scroll, 2.0 * X) == null) {
            val (p, x, y) = pg.onPage(box.minX, box.minY + scroll)
            edit { doc = doc.addFrame(DocFrame(Doc.newId(), p, x, maxOf(0.0, y), maxOf(8.0, box.width / X + 1.0)), listOf(fig)) }
            return
        }
        val (key, before) = DocWrite.where(touchFlow?.placed.orEmpty(), box, prefs.docLineSpacing * X)
        val anchor = key?.let { k -> doc.wordByKey(k)?.id }
        val where = when {
            anchor == null && before -> Where.EndNewParagraph
            anchor == null -> Where.EndNewParagraph
            before -> Where.Before(anchor)
            else -> Where.After(anchor)
        }
        edit { doc = doc.insert(where, listOf(fig)).let { d -> if (anchor != null && !before) d.breakBefore(fig.id) else d } }
    }

    /** A line of a table being drawn: it waits with the other lines instead of going in alone. */
    private fun joinsTable(s: InkStroke): Boolean {
        val xh = sourceXHeight()
        if (!Tables.lineLike(s, xh)) return false
        val lines = pending.filter { Tables.lineLike(it, xh) }
        val a = inkBox(lines)?.expand(1.5 * xh) ?: return false
        val b = boxOf(s) ?: return false
        return a.minX <= b.maxX && b.minX <= a.maxX && a.minY <= b.maxY && b.minY <= a.maxY
    }

    /** More time while what's waiting has table lines in it: tables take a while to draw. */
    private fun tableWait(): Long = if (pending.count { Tables.lineLike(it, sourceXHeight()) } >= 1) 700L else 0L

    // ---------- typing straight onto the page ----------

    private var typeBar: View? = null
    private var typeField: EditText? = null
    /** Words typed and waiting to be written (text, then a return after it), in order. */
    private val typeQueue = java.util.ArrayDeque<Pair<String, Boolean>>()
    private var typeBusy = false
    private var typeSplitting = false
    private val SENTINEL = "\u200B"
    private val emptyLetters by lazy { dev.voidfemme.hone.core.LetterLibrary() }

    private val fontNames = listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono", "cursive" to "Cursive", "hand" to "In my hand")
    /** The face a font key is drawn in, so each key shows what it makes. */
    private fun fontFace(id: String): android.graphics.Typeface = when (id) {
        "serif" -> android.graphics.Typeface.SERIF
        "mono" -> android.graphics.Typeface.MONOSPACE
        "cursive" -> android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL)
        "hand" -> Ui.letter
        else -> android.graphics.Typeface.SANS_SERIF
    }

    /**
     * One key for each way of setting typed words, each drawn in its own face; the current one is
     * marked. One tap picks it ([current] says which is picked, [pick] what to do).
     */
    private fun fontRow(current: () -> String?, pick: (String) -> Unit): LinearLayout {
        val keys = ArrayList<Pair<String, TextView>>()
        val row = Ui.row(this)
        fun mark() { for ((id, v) in keys) Ui.setActive(v, id == current()) }
        for ((id, name) in fontNames) {
            val v = Ui.button(this, name) { pick(id); mark() }
            v.typeface = fontFace(id)
            v.setPadding(Ui.dpi(this, 8f), v.paddingTop, Ui.dpi(this, 8f), v.paddingBottom)
            v.contentDescription = if (id == "hand") "Typed words in your hand" else "Typed words in $name"
            keys.add(id to v); row.addView(v)
        }
        mark()
        return row
    }

    /** The font keys beside the type field: they set the default for new words, and turn any typed words selected. */
    private fun typeFontRow(): LinearLayout = fontRow({ prefs.typeFont }) { id ->
        prefs.typeFont = id
        val sel = selectedTypedWords()
        if (sel.isNotEmpty()) typeIn(sel.joinToString(" ") { it.text!!.text!! }, sel.map { it.id }.toSet(), how = id)
    }

    /** The selected words, if they are all typed ones. */
    private fun selectedTypedWords(): List<DocWord> {
        val ids = selectedItems().filterIsInstance<DocWord>().map { it.id }.toSet()
        val sel = doc.words.filter { it.id in ids }
        return if (sel.isNotEmpty() && sel.all { w -> w.main.any { it.tags[Tags.TYPED] == "1" } && w.text?.text != null }) sel else emptyList()
    }

    /**
     * Typing with the keyboard straight into the page, as if writing: each word is written in
     * as soon as you press space (↵ starts a new paragraph), landing where the cursor is, and
     * backspace on an empty field takes away the word before it.
     */
    private fun openTypeBar() {
        if (typeBar != null) return
        commitPending()
        val c = this
        val field = Ui.field(c, "").apply {
            textSize = 20f
            typeface = Ui.serif
            hint = "Type: a word is written when you press space"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            maxLines = 2
        }
        // its words land at the page's caret, where the apparatus already is: this field keeps no cursor of its own
        ApparatusLayer.leaveAlone(field)
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable) {
                if (typeSplitting) return
                var t = e.toString()
                // typed text and typefaces: the field holds one unseen character, so a backspace shows
                if (liveTyping() || t.startsWith(SENTINEL)) {
                    if (t.isEmpty()) { deleteAtCaret(behind = true); syncTypeField(); return }
                    if (liveTyping()) {
                        val keys = t.replace(SENTINEL, "")
                        if (keys.isEmpty()) return
                        typeSplitting = true
                        e.replace(0, e.length, SENTINEL)
                        typeSplitting = false
                        keys.forEach { typeKey(it) }
                        return
                    }
                    t = t.replace(SENTINEL, "")
                    typeSplitting = true
                    e.replace(0, e.length, t)
                    typeSplitting = false
                }
                val cut = t.indexOfLast { it.isWhitespace() }
                if (cut < 0) return
                typeSplitting = true
                e.replace(0, e.length, t.substring(cut + 1))
                typeSplitting = false
                enqueueTyped(t.substring(0, cut + 1))
            }
        })
        // backspace with nothing typed waiting: what's before the cursor goes; Delete and arrows move in typed text
        field.setOnKeyListener { _, code, ev ->
            if (ev.action != android.view.KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            val idle = field.text.toString().replace(SENTINEL, "").isEmpty()
            when {
                code == android.view.KeyEvent.KEYCODE_DEL && idle -> { deleteAtCaret(behind = true); true }
                !idle -> false
                code == android.view.KeyEvent.KEYCODE_FORWARD_DEL -> { deleteAtCaret(behind = false); true }
                code == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { nudgeCaret(-1); true }
                code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { nudgeCaret(1); true }
                else -> false
            }
        }
        val bar = Ui.bar(c).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 4f))
            addView(field, LinearLayout.LayoutParams(0, -2, 1f))
            addView(typeFontRow())
            addView(Ui.button(c, "Done") { closeTypeBar() })
        }
        strip.put(StripHost.Slot.TASK, bar)
        typeBar = bar; typeField = field
        syncTypeField()
        updateBack()
        val ime = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        field.post { field.requestFocus(); ime.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
    }

    /** The type field set up for how its keys go in: one by one, or a word at each space. */
    private fun syncTypeField() {
        val field = typeField ?: return
        val live = liveTyping()
        val t = field.text.toString()
        // (a keyboard set this way commits each key as it's pressed, rather than holding a word back)
        val type = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            (if (live) android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else 0)
        if (field.inputType != type) { field.inputType = type; field.typeface = Ui.serif }
        val want = if (live) SENTINEL else if (t == SENTINEL) "" else return
        if (t == want) return
        if (live && t.replace(SENTINEL, "").isNotBlank()) enqueueTyped("${t.replace(SENTINEL, "")} ")
        typeSplitting = true
        field.setText(want)
        field.setSelection(want.length)
        typeSplitting = false
    }

    private fun closeTypeBar() {
        val bar = typeBar ?: return
        val field = typeField
        // what's still in the field is a word too
        field?.text?.toString()?.replace(SENTINEL, "")?.takeIf { it.isNotBlank() }?.let { enqueueTyped("$it ") }
        getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(field?.windowToken, 0)
        if (strip.get(StripHost.Slot.TASK) === bar) strip.put(StripHost.Slot.TASK, null)
        typeBar = null; typeField = null
        updateBack()
    }

    /** Typed text up to a space or return, queued so words land in the order typed. */
    private fun enqueueTyped(chunk: String) {
        val lines = chunk.split('\n')
        lines.forEachIndexed { i, line ->
            val text = line.trim()
            val ret = i < lines.lastIndex
            if (text.isNotEmpty() || ret) typeQueue.add(text to ret)
        }
        pumpTyped()
    }

    private fun pumpTyped() {
        if (typeBusy) return
        val (text, ret) = typeQueue.poll() ?: return
        typeBusy = true
        val next = { typeBusy = false; pumpTyped() }
        if (text.isEmpty()) { paragraphBreak(); return next() }
        typeIn(text, null, quiet = true) {
            if (ret) paragraphBreak()
            next()
        }
    }

    /** Some letters can't be written yet: which, and a way to teach them. */
    private fun missingLetters(missing: Set<Char>) {
        val list = missing.joinToString("  ")
        cards.sheet("Not in your letters yet", Ui.label(this, "Hone hasn't seen you write: $list\n\nWrite them on the Samples page (or a few words with them), and typing can use them.", 15f), listOf(
            CardLayer.Action("OK"),
            CardLayer.Action("Write samples", primary = true) { openSamples(); true },
        ))
    }

    // ---------- lists: the next number as you start an item ----------

    /**
     * After ↵ at the end of a list item, the next item's number (or bullet) written in
     * for you. On an item with nothing but that number, ↵ ends the list instead.
     * Returns true if it handled the ↵.
     */
    private fun listReturn(para: Int, insertAt: Where?, after: Long? = null): Boolean {
        if (!prefs.autoNumber) return false
        val p = doc.paragraphs.getOrNull(para) ?: return false
        val (w, m) = Lists.markerOf(p) ?: return false
        // just the number the app added: you're done with the list
        if (p.items.size == 1 && Lists.placedByApp(w)) {
            edit { doc = doc.remove(setOf(w.id)) }
            returns = 1
            status("↵  End of the list")
            return true
        }
        val (xh, slant, color, width) = typeStyle()
        val text = Lists.following(m)
        engine.run({ engine.type(text, xh, slant, color, width, mapOf(Tags.AUTO_MARKER to "1")) }, name = "engine.list_number") { r ->
            val nw = r.getOrNull()?.words?.singleOrNull()?.copy(size = w.size) ?: return@run
            edit {
                if (insertAt != null && doc.find(anchorOf(insertAt)) != null) {
                    // a new item in the middle of the list: before the words that now start it
                    doc = doc.insert(insertAt, listOf(nw))
                } else if (after != null && doc.find(after) != null) {
                    // after an item further up: a new paragraph there, and the writing goes on in it
                    doc = doc.insert(Where.After(after), listOf(nw)).breakBefore(nw.id)
                    caret = Where.After(nw.id)
                } else {
                    // the next item at the list's own level (a sub-list item stays tabbed in)
                    doc = doc.appendParagraph(listOf(nw), 0)
                    if (p.indent > 0) doc = doc.withIndent(doc.paragraphs.lastIndex, p.indent)
                    returns = 0
                }
            }
            // the items after it count on: edit() shifts your numbers down past it
        }
        return true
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
        closeKey()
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
        strip.put(StripHost.Slot.TASK, bar)
        closeRewriteCard = { if (strip.get(StripHost.Slot.TASK) === bar) strip.put(StripHost.Slot.TASK, null) }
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
        // the new words keep the old ones' link, marks and heading
        val items = doc.styledLike(ids, Doc.capture(shiftedInk(ink, scroll)).map { if (it is DocWord) it.copy(size = size) else it })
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
            outline.animate().translationY(shift).alpha(0f).setDuration(160).withEndAction { outline.visibility = View.GONE; updateBack(); updateSelectionMenu() }.start()
        } else {
            fillOutline()
            outline.translationY = shift; outline.alpha = 0f
            outline.visibility = View.VISIBLE
            outline.animate().translationY(0f).alpha(1f).setDuration(200).start()
            updateBack(); updateSelectionMenu()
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

    // ======================================================================
    // the tags section: a drawer at the top of the page
    // ======================================================================

    private fun refreshTags() {
        val m = doc.meta
        val chips = m.tags.map { DocTags.clean(it) }.filter { it.isNotEmpty() }.map { TagsDrawer.Chip(it, null) } +
            m.head.mapNotNull { w -> DocTags.of(w)?.let { TagsDrawer.Chip(it, w.id) } }
        tagsDrawer.show(chips, m.head)
    }

    /** Pen strokes written in the drawer: new words in the tags section, read like any writing. */
    private fun writeTags(strokes: List<InkStroke>) {
        val words = Doc.capture(strokes).filterIsInstance<DocWord>()
        if (words.isEmpty()) return
        edit { doc = doc.copy(meta = doc.meta.copy(head = doc.meta.head + words)) }
        readTags()
    }

    /** Reads the written tags that aren't read yet (they're not part of the page, so apart from it). */
    private fun readTags() {
        val d = doc
        if (d.meta.head.none { it.text == null }) return
        val temp = Doc.empty(d.id).copy(paragraphs = listOf(Paragraph(d.meta.head)))
        val area = tagsDrawer.width.takeIf { it > 0 }?.let { it.toFloat() to tagsDrawer.height.toFloat() }
        background(+1)
        engine.run({ engine.read(temp, area, learn = false) }, name = "engine.read.tags") { res ->
            background(-1)
            val r = res.getOrNull() ?: return@run status("Reading tags failed: ${res.exceptionOrNull()?.message}")
            if (doc.id != d.id) return@run
            val head = doc.meta.head.map { w -> r.texts[w.id]?.takeIf { w.text?.confirmed != true }?.let { w.copy(text = it) } ?: w }
                .flatMap { w -> r.splits[w.id] ?: listOf(w) }
            doc = doc.copy(meta = doc.meta.copy(head = head))
            changed(); display()
        }
    }

    /** A tag chip tapped: change what it says, or take it away. */
    private fun editTag(chip: TagsDrawer.Chip) {
        val field = Ui.field(this, chip.label).apply { textSize = 20f; typeface = Ui.serif; setSelectAllOnFocus(true); setSingleLine(true) }
        cards.sheet("Tag", field, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Remove") {
                edit {
                    val m = doc.meta
                    doc = doc.copy(meta = if (chip.word != null) m.copy(head = m.head.filter { it.id != chip.word })
                    else m.copy(tags = m.tags.filter { DocTags.clean(it) != chip.label }))
                }
                true
            },
            CardLayer.Action("Save", primary = true) {
                val t = DocTags.clean(field.text.toString())
                if (t.isNotEmpty() && t != chip.label) edit {
                    val m = doc.meta
                    doc = doc.copy(meta = if (chip.word != null) m.copy(head = m.head.map { w ->
                        if (w.id == chip.word) w.copy(text = WordText(t, w.text?.language, 1.0, confirmed = true)) else w
                    }) else m.copy(tags = m.tags.map { if (DocTags.clean(it) == chip.label) t else it }))
                }
                true
            },
        ))
    }

    /** Typing tags instead of writing them: commas or # between several. */
    private fun typeTag() {
        val field = Ui.field(this, "").apply { hint = "tags, separated, by commas"; textSize = 18f; setSingleLine(true) }
        cards.sheet("Type tags", field, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Add", primary = true) {
                val added = DocTags.split(field.text.toString())
                if (added.isNotEmpty()) edit { doc = doc.copy(meta = doc.meta.copy(tags = (doc.meta.tags + added).distinctBy { it.lowercase() })) }
                true
            },
        ))
    }

    /** Sends this document out as Markdown (with its tags as front matter), plain text, or the handwriting as SVG. */
    private fun exportDoc() {
        save()
        // on paper: text reads box by box, top to bottom; hidden layers stay out
        val d = doc.withoutHidden().inReadingOrder()
        val name = (d.title().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(50).ifEmpty { d.id })
        fun send(text: String, mime: String, ext: String) {
            val dir = (getExternalFilesDir("export") ?: filesDir).apply { mkdirs() }
            val f = java.io.File(dir, "$name.$ext")
            f.writeText(text)
            runCatching {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime)
                    .putExtra(Intent.EXTRA_SUBJECT, d.title()).putExtra(Intent.EXTRA_TEXT, text), "Send ${d.title()}"))
            }
            status("Saved a copy at ${f.path}")
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val tags = d.allTags()
            addView(Ui.muted(context, if (tags.isEmpty()) "No tags: nothing to add at the top." else "Tags go with it: " + tags.joinToString(", ") { "#$it" }, 13f)
                .apply { setPadding(Ui.dpi(context, 2f), 0, 0, Ui.dpi(context, 8f)) })
            fun opt(label: String, go: () -> Unit) = addView(Ui.button(context, label) { go() }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL },
                LinearLayout.LayoutParams(-1, -2))
            opt("Markdown (tags as front matter)") { send(d.toMarkdown(html = true, frontMatter = true), "text/markdown", "md") }
            opt("Plain text (a Tags line first)") { send(d.toPlainTextWithTags(), "text/plain", "txt") }
            opt(if (d.meta.page != null) "Handwriting as SVG (the pages, at their size)" else "Handwriting as SVG") { send(d.toSvg(), "image/svg+xml", "svg") }
            if (d.meta.page != null) opt("PDF (the pages, at their size, to print)") {
                pdfToSave = d
                runCatching {
                    savePdfFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
                        .putExtra(Intent.EXTRA_TITLE, "$name.pdf"))
                }.onFailure {
                    // nowhere to choose: into the app's export folder
                    val dir = (getExternalFilesDir("export") ?: filesDir).apply { mkdirs() }
                    val f = java.io.File(dir, "$name.pdf")
                    runCatching { f.outputStream().use { PageSheet.writePdf(d, it, engine.store.imageFile("x").parentFile) } }
                        .onSuccess { status("Saved the PDF at ${f.path}") }.onFailure { toast("Couldn't write the PDF") }
                }
            }
        }
        cards.sheet("Export", body, listOf(CardLayer.Action("Close")))
    }

    /** The title, tags and notes of this document (the title is what search and links show). */
    private fun showDetails() {
        val d = doc
        val title = Ui.field(this, d.meta.title.orEmpty()).apply { hint = d.title(); textSize = 18f; typeface = Ui.letter }
        val tags = Ui.field(this, d.meta.tags.joinToString(", ")).apply { hint = "tags, separated, by commas" }
        val notes = Ui.field(this, d.meta.notes).apply {
            hint = "Notes about this document"
            setSingleLine(false); minLines = 3; maxLines = 6; gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        fun label(s: String) = Ui.muted(this, s, 12f).apply { setPadding(Ui.dpi(context, 2f), Ui.dpi(context, 10f), 0, Ui.dpi(context, 2f)) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label("Title (empty: from its first heading or words)")); addView(title)
            addView(label("Tags")); addView(tags)
            addView(label("Notes")); addView(notes)
        }
        cards.sheet("Details", body, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Save", primary = true) {
                val t = tags.text.toString().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                edit { doc = doc.copy(meta = doc.meta.copy(title = title.text.toString().trim().ifEmpty { null }, tags = t, notes = notes.text.toString().trim())) }
                true
            },
        ))
    }

    /** The root document: the page the app opens on, which links to the rest. Made (as "Index") the first time. */
    private fun rootId(ids: List<String>): String {
        val saved = prefs.rootDoc
        if (saved != null && (saved in ids)) return saved
        val id = newDocId()
        DocIo.save(engine.store, Doc.empty(id).copy(meta = DocMeta(title = "Index")))
        prefs.rootDoc = id
        return id
    }

    /** The Hone notes' first page, Back returns here. */
    private fun openNotes() {
        val id = HoneNotes.id(HoneNotes.HUB)
        if (id !in docIds()) return toast("The Hone notes were deleted")
        if (id == doc.id) return
        trail.add(doc.id to scroll); updateBack()
        openDoc(id)
    }

    /** To the root document, remembering where you were so Back returns. */
    private fun goHome() {
        val root = rootId(docIds())
        if (root == doc.id) return toast("This is the index")
        trail.add(doc.id to scroll); updateBack()
        openDoc(root)
    }

    private fun searchDocs() {
        save()
        DocSearch(this, cards, engine, prefs, { doc }, { id -> trail.add(doc.id to scroll); updateBack(); openDoc(id) },
            { title -> openNew(title, followFrom = true) }).show()
    }

    /** A new document called [title] (if any), opened; Back returns here. Returns its id. */
    private fun openNew(title: String, followFrom: Boolean): String {
        val id = makeDoc(title)
        if (followFrom) { trail.add(doc.id to scroll); updateBack() }
        openDoc(id)
        return id
    }

    /** Makes and saves an empty document, called [title] unless that is blank. */
    private fun makeDoc(title: String): String {
        val id = newDocId()
        DocIo.save(engine.store, Doc.empty(id).copy(meta = DocMeta(title = title.trim().ifEmpty { null })))
        return id
    }

    /** A tap on a to-do item's box ticks it (or unticks it). Returns whether [key] was a box. */
    private fun toggleTodo(key: String): Boolean {
        // a tap anywhere on the drawn "- [ ]" (it may be read as two or three pieces)
        val t = doc.todos().firstOrNull { t ->
            t.box.group.key == key || doc.position(t.box.id)?.let { (p, i) -> doc.paragraphs[p].items.take(i + 1).any { (it as? DocWord)?.group?.key == key } } == true
        } ?: return false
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
    /**
     * Several drawings made one: every part stays where it is and as big as it is, and from
     * now on they move, resize, recolour and delete together. Undo takes them apart again.
     */
    private fun joinDrawings(figs: List<DocFigure>) {
        val placed = lastFlow?.placed.orEmpty().associateBy { it.key }
        val shown = HashMap<Long, dev.voidfemme.hone.core.Box>()
        for (f in figs) shown[f.id] = placed[Flow.figureKey(f.strokes)]?.box ?: return toast("Can't join those yet: wait for the page to show them")
        // the joined drawing goes in the first part's layer (if that was a placed block's)
        val into = doc.boxOf(figs[0].id)?.let { doc.layerOf(it.id) } ?: newBlockLayer()
        val (rest, joined) = doc.withJoined(figs.map { it.id }, shown) ?: return toast("Those can't be joined (pictures stay as they are)")
        // on screen to the document's coordinates (the page may be scrolled)
        val u = JoinDrawings.union(shown.values.toList()).let { it.copy(minY = it.minY + scroll, maxY = it.maxY + scroll) }
        val pg = laid?.pages
        edit {
            if (pg != null && doc.meta.page != null) {
                val X = pg.xHeight
                val (p, x, _) = pg.onPage(u.minX, u.minY)
                val y = (u.maxY - pg.breaks.pageTop(p)) / X - 2.0
                doc = rest.insert(Where.End, listOf(joined)).place(setOf(joined.id), x, y, u.width / X + 1.0, layer = into)
                doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y)
            } else {
                val s = flowSettings(0.0)
                val spot = DocWrite.figureSpot(u, s.margin * docXf().toDouble(), s.top, docXf().toDouble())
                doc = rest.insert(Where.End, listOf(joined)).place(setOf(joined.id), spot.x, spot.y, spot.width, wrapText = true, layer = into)
            }
        }
        wordLayer.selected = setOf(Flow.figureKey(joined.strokes))
        selectionShown = emptySet()
        status("Joined ${figs.size} drawings into one. Undo takes them apart.")
    }

    /**
     * A joined drawing back into the drawings it was last joined from: each part stays where
     * it is and as big as it is, in the joined drawing's layer, with its wrap. They come out
     * selected. Undo joins them again.
     */
    private fun splitDrawing(fig: DocFigure) {
        val shown = lastFlow?.placed?.firstOrNull { it.key == Flow.figureKey(fig.strokes) }?.box
            ?: return toast("Can't split that yet: wait for the page to show it")
        val (rest, parts) = doc.withSplit(fig.id, shown) ?: return toast("That drawing wasn't joined from parts")
        val old = doc.boxOf(fig.id)
        val into = old?.let { doc.layerOf(it.id) }
        val wrapText = old?.wrapText ?: true
        val pg = laid?.pages
        Perf.input("split_drawing", "parts" to parts.size)
        edit {
            var d = rest
            for ((part, b) in parts) {
                d = d.insert(Where.End, listOf(part))
                if (pg != null && d.meta.page != null) {
                    val X = pg.xHeight
                    val (p, x, _) = pg.onPage(b.minX, b.minY + scroll)
                    val y = (b.maxY + scroll - pg.breaks.pageTop(p)) / X - 2.0
                    d = d.place(setOf(part.id), x, y, b.width / X + 1.0, wrapText, layer = into)
                    d = d.moveBoxTo(d.boxes.last().id, p, x, y)
                } else {
                    val s = flowSettings(0.0)
                    val X = docXf().toDouble()
                    val spot = DocWrite.figureSpot(b.copy(minY = b.minY + scroll, maxY = b.maxY + scroll), s.margin * X, s.top, X)
                    d = d.place(setOf(part.id), spot.x, spot.y, spot.width, wrapText, layer = into)
                }
            }
            doc = d
        }
        wordLayer.selected = parts.mapTo(HashSet()) { Flow.figureKey(it.first.strokes) }
        selectionShown = emptySet()
        status("Split into ${parts.size} drawings. Undo joins them again.")
    }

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
    /**
     * The pen's changes from Fix text: [removed] strokes taken out of whichever word has
     * them, [added] ones given to the word they're nearest (small ones as marks, like a
     * dot). A word left with no ink goes.
     */
    private fun editWordInk(ws: List<DocWord>, removed: Set<Long>, added: List<InkStroke>) {
        Perf.input("fix_ink", "removed" to removed.size, "added" to added.size)
        edit {
            val adds = HashMap<Long, MutableList<InkStroke>>()
            for (s in added) {
                val b = boxOf(s) ?: continue
                val owner = ws.minByOrNull { w -> w.group.box.let { wb -> kotlin.math.hypot(wb.centerX - b.centerX, wb.centerY - b.centerY) } } ?: continue
                adds.getOrPut(owner.id) { ArrayList() }.add(s)
            }
            val gone = HashSet<Long>()
            for (w0 in ws) {
                val w = doc.find(w0.id) as? DocWord ?: continue
                val xh = w.metrics.xHeight
                val more = adds[w.id].orEmpty()
                val (marks, main) = more.partition { s -> boxOf(s)?.let { it.width < 0.6 * xh && it.height < 0.6 * xh } == true }
                val nw = w.copy(main = w.main.filter { it.id !in removed } + main, minor = w.minor.filter { it.id !in removed } + marks,
                    repaired = null)
                if (nw.main.isEmpty() && nw.minor.isEmpty()) gone.add(w.id) else doc = doc.update(w.id) { nw }
            }
            if (gone.isNotEmpty()) doc = doc.remove(gone)
        }
    }

    /** [words] in the order you tapped them (the selection keeps that order). */
    private fun inTapOrder(words: List<DocWord>): List<DocWord> {
        val order = wordLayer.selected.withIndex().associate { (i, k) -> k to i }
        return words.sortedBy { order[it.group.key] ?: Int.MAX_VALUE }
    }

    /**
     * [ids] put in the order given, from where the first of them is: words you tapped out
     * of order (one the layout put on the wrong line) end up the way you read them.
     */
    private fun inOrder(d: Doc, ids: List<Long>): Doc {
        var out = d
        for (k in 1 until ids.size) out = out.move(setOf(ids[k]), Where.After(ids[k - 1]))
        return out
    }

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
        // the ink itself, to change with the pen: tap a stroke to take it out, write to add
        val inkEdit = InkEditView(this, ink).apply { background = Ui.rounded(context, HexColor.withAlpha(Ui.theme.text, 0x0c)) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(inkEdit, LinearLayout.LayoutParams(-1, Ui.dpi(context, 170f)).apply { bottomMargin = Ui.dpi(context, 4f) })
            addView(Ui.muted(context, "Pen: tap a stroke to take it out (again to keep it), write to add one; the eraser end takes out what it crosses.", 12f)
                .apply { setPadding(Ui.dpi(context, 4f), 0, 0, Ui.dpi(context, 10f)) })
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
            addView(Ui.muted(this@DocActivity,
                if (ws.size > 1) "In the order you tapped them. One typed word per word: each gets its own (and they move into that order). Otherwise they're joined, in that order, and cut where you lifted the pen."
                else "Typing several words splits it where you lifted the pen.").apply { setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 8f), 0, 0) })
        }
        val ime = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        fun hideKeyboard() = ime.hideSoftInputFromWindow(field.windowToken, 0)
        // where this word is, to find the next "?" after it once this one is saved
        val position = doc.words.indexOfFirst { it.id == w.id }
        /** [next]: then the next word the reader left alone ("?"), for doing a run of them. */
        fun save(next: Boolean = false): Boolean {
            val typed = field.text.toString().trim()
            if (typed.isEmpty()) { toast("Type what it says"); return false }
            // formatting typed as tags ("<u>not</u>"): the words get it, the text doesn't keep the tags
            val tokens = Styling.parse(typed.split(Regex("\\s+")).filter { it.isNotEmpty() })
            val text = tokens.joinToString(" ") { it.text }.trim().ifEmpty { typed }
            if (!next) hideKeyboard()
            // ink changed with the pen: the words' strokes first, then the text as usual
            if (inkEdit.changed) {
                editWordInk(ws, inkEdit.removed.toSet(), inkEdit.added.toList())
                inkEdit.removed.clear(); inkEdit.added.clear()
            }
            // typed words: written again from the new text, rather than read differently
            if (ws.all { it.isMade() && it.main.any { s -> s.tags[Tags.TYPED] == "1" } }) {
                hideKeyboard()
                typeIn(text, ids)
                return true
            }
            // as many typed words as tapped ones: each gets its own, in the order tapped
            val order = ws.map { it.id }
            val sorted = doc.words.map { it.id }.filter { it in ids }
            val reorder = order != sorted
            if (ws.size > 1 && tokens.size == ws.size) {
                busy.run(engine, "Saving…", { ws.indices.map { k -> engine.correct(doc, ws[k].id, tokens[k].text, prefs.learn) } }, name = "engine.fix_text_each") { res ->
                    val rs = res.getOrNull() ?: return@run
                    rs.firstNotNullOfOrNull { it.problem }?.let { return@run toast(it) }
                    wordLayer.selected = emptySet()
                    edit {
                        if (reorder) doc = inOrder(doc, order)
                        rs.forEachIndexed { k, r ->
                            for ((id, t) in r.texts) doc = doc.update(id) { (it as? DocWord)?.corrected(t) ?: it }
                            for ((id, parts) in r.splits) doc = doc.replace(setOf(id), parts)
                            if (tokens[k].flags.isNotEmpty()) doc = doc.styled(setOf(ws[k].id)) { s -> Styling.apply(s, tokens[k].flags) }
                        }
                        doc = doc.splitLists()
                    }
                    refreshLibrary()
                    if (next) fixNextUnknown(position) else hideKeyboard()
                }
                return true
            }
            // several words: put in the order tapped, joined into the first, then fixed as one
            val d = if (ids.size > 1) (if (reorder) inOrder(doc, order) else doc).join(ids) else doc
            busy.run(engine, "Saving…", { engine.correct(d, w.id, text, prefs.learn) }, name = "engine.fix_text") { res ->
                val r = res.getOrNull() ?: return@run
                if (d.id != doc.id) return@run
                r.problem?.let { return@run toast(it) }
                wordLayer.selected = emptySet()
                edit {
                    if (ids.size > 1) doc = (if (reorder) inOrder(doc, order) else doc).join(ids)
                    for ((id, t) in r.texts) doc = doc.update(id) { (it as? DocWord)?.corrected(t) ?: it }
                    for ((id, parts) in r.splits) doc = doc.replace(setOf(id), parts)
                    if (tokens.any { it.flags.isNotEmpty() }) {
                        val made = r.splits[w.id]?.map { it.id } ?: listOf(w.id)
                        // a word per typed word: each its own; otherwise all of them get all of it
                        if (made.size == tokens.size) made.forEachIndexed { k, id -> doc = doc.styled(setOf(id)) { s -> Styling.apply(s, tokens[k].flags) } }
                        else { val all = tokens.flatMap { it.flags }.toSet(); doc = doc.styled(made.toSet()) { s -> Styling.apply(s, all) } }
                    }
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
        DocIo.open = id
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
                // and formatting typed as tags ("<u>NOT</u>") made into real formatting
                doc = d.steadyMetrics().tagsToStyles()
                dailyCheckpoint(id)
                if (doc !== d) { handler.removeCallbacks(saveTask); handler.postDelayed(saveTask, 1500) }
            }
            resetForDoc()
            // opened by a link to a spot in it: that spot in view once it's laid out
            // (placed in displayNow once the layout it will be shown in is ready, so cleanup reflowing the page can't leave it elsewhere)
            jumpTo?.let { w -> jumpTo = null; revealWord = w; handler.removeCallbacks(revealGiveUp); handler.postDelayed(revealGiveUp, 2500) }
            requestClean()
            // anything written while it was opening
            if (pending.isNotEmpty()) { handler.removeCallbacks(commitTask); handler.postDelayed(commitTask, 50) }
        }
    }

    private fun openDoc(id: String) {
        commitPending()
        save(); recordHistory()
        // voidfemme (12/20): another document doesn't put the apparatus away. Out on the page it simply stays
        // (so do the pivots); as the page's cursor it stays out and lands in the new document, at the same spot
        if (::apparatus.isInitialized) {
            cursorAcross = apparatus.pageCursorAt()
            apparatus.holdCursor = cursorAcross != null
        }
        loadDoc(id)
    }

    /** Where the cursor was (apparatus px) when the switch to another document began, while it waits to land there. */
    private var cursorAcross: android.graphics.PointF? = null

    /** The new document is laid out: the cursor that came across lands in it (at its end if nothing is under it). */
    private fun landCursorAcross(at: android.graphics.PointF) {
        apparatus.holdCursor = false
        val p = toPage(at)
        if (p.y >= 0 && p.y <= wordLayer.height) dropCaret(p.x, p.y, true)
        if (caret == null) caretAtEnd()
        // nothing written here yet: it opens back into the apparatus, folded on the page, not in the tray
        if (caret == null) apparatus.engine.leaveCursorMode()
        apparatus.wake()
    }

    private fun resetForDoc() {
        laid = null
        undo.clear()
        caret = null
        returns = 0
        cleaned = null
        cleanedFor = null
        scroll = 0f
        wordLayer.selected = emptySet()
        tagsDrawer.close()
        if (loading == null) updatePageLabel()
        chapterFrom = null
        chapterBefore = emptySet()
        wordsFrom = null
        figureWords.clear()
        showTutorial()
        display()
    }

    /**
     * The tutorial's band (voidfemme, 12/21) sits above the practice page, pushing the page down so
     * it covers nothing; on any other page it is gone. It only watches the apparatus.
     */
    private fun showTutorial() {
        if (!::root.isInitialized) return
        val practice = doc.id == HoneNotes.id(HoneNotes.PRACTICE)
        val chapter = HoneNotes.chapterOf(doc.id)
        // over the practice page and the chapters until it is finished and put away; over any other page while this build has steps you haven't met or skipped
        val closed = prefs.tutorialClosed
        val want = when {
            chapter != null -> chapter !in closed
            practice -> HoneNotes.PRACTICE !in closed
            else -> !tutorialAway && TutorialStrip.hasNew(prefs)
        }
        val t0 = tutorial
        if (t0 != null && (!want || t0.practice != practice || t0.chapter != chapter)) {
            root.removeViewAt(1)
            root.removeView(t0)
            tutorial = null
        }
        if (!want || tutorial != null) return
        val t = TutorialStrip(this, prefs, practice, chapter, onDone = {
            tutorialAway = true
            showTutorial()
        }, onClose = {
            prefs.tutorialClosed += chapter ?: HoneNotes.PRACTICE
            tutorialAway = true
            showTutorial()
            status("The tutorial is put away. The more key in the tray brings it back.")
        }).apply {
            engine = { if (::apparatus.isInitialized) apparatus.engine else null }
            chain = { if (::pivots.isInitialized) pivots.chain else null }
            mmPerUnit = { mmPerPx() * resources.displayMetrics.density }
            if (chapter != null) {
                drawing = { chapterDrawing(chapterBefore) }
                onStartOver = { chapterBefore = pageLines()?.ink?.mapTo(HashSet()) { it.id }.orEmpty(); chapterFrom = null; wordsFrom = null; showFigureWords() }
                onChapter = { id -> openLink(WordStyle.docLink(HoneNotes.id(id))) }
            }
        }
        tutorial = t
        root.addView(t, 0, LinearLayout.LayoutParams(-1, -2))
        root.addView(Ui.rule(this, heavy = false), 1)
        fitTutorial()
    }

    private var keyboardUp = false

    /**
     * With the keyboard up there may not be room for the band, the page and the tray: the band
     * would push what is typed in down behind the keys (voidfemme, 12/22). It steps aside until the
     * keyboard goes. Where there is room (an upright tablet) it stays, so the page doesn't move.
     */
    private fun fitTutorial() {
        val t = tutorial ?: return
        val band = t.height.takeIf { it > 0 } ?: Ui.dpi(this, 150f)
        val free = root.height - root.paddingTop - root.paddingBottom - tray.height - band
        val show = if (keyboardUp && free < Ui.dpi(this, TYPING_ROOM)) View.GONE else View.VISIBLE
        t.visibility = show
        root.getChildAt(1).visibility = show
    }

    /** The slug of this page's tutorial, if its band was put away. */
    private fun closedTutorial(): String? =
        (HoneNotes.chapterOf(doc.id) ?: HoneNotes.PRACTICE.takeIf { doc.id == HoneNotes.id(it) })?.takeIf { it in prefs.tutorialClosed }

    /** Skipped, or its new steps all met: the band stays off other pages until the next start. */
    private var tutorialAway = false

    private fun switchDoc(step: Int) {
        val ids = docIds().ifEmpty { listOf(doc.id) }
        val i = ids.indexOf(doc.id).let { if (it < 0) ids.size else it } + step
        if (i !in ids.indices) return toast(if (step < 0) "First document" else "Last document (+ makes a new one)")
        slidePages(step)
        openDoc(ids[i])
    }

    /**
     * The page turning: a picture of this document slides off one way while the next
     * slides in from the other, as with a swipe through photos. Off with animations off.
     */
    private fun slidePages(step: Int) {
        if (!prefs.animate || !android.animation.ValueAnimator.areAnimatorsEnabled()) return
        val w = content.width
        val h = content.height
        if (w <= 0 || h <= 0) return
        val shot = runCatching {
            android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
                val c = android.graphics.Canvas(b)
                paper.draw(c); docInk.draw(c); wordLayer.draw(c)
            }
        }.getOrNull() ?: return
        val view = android.widget.ImageView(this).apply { setImageBitmap(shot) }
        content.addView(view, content.indexOfChild(pageGuard) + 1, FrameLayout.LayoutParams(-1, -1))
        val dx = (if (step > 0) -1 else 1) * w.toFloat()
        val ms = 280L
        val ease = android.view.animation.DecelerateInterpolator(1.6f)
        view.animate().translationX(dx).alpha(0.4f).setDuration(ms).setInterpolator(ease)
            .withEndAction { content.removeView(view); shot.recycle() }.start()
        for (v in listOf(paper, docInk, wordLayer)) {
            v.translationX = -dx
            v.animate().translationX(0f).setDuration(ms).setInterpolator(ease).start()
        }
        Perf.input("page_turn", "step" to step)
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

    private fun docChanged() { laid = null; applyScrollbar(); display() }

    /** The scrollbar where the settings put it (or none). */
    private fun applyScrollbar() {
        val where = prefs.scrollbar
        rail.visibility = if (where == "off") View.GONE else View.VISIBLE
        rail.onLeft = where == "left"
    }

    private fun themeChanged() {
        laid = null
        rail.applyTheme()
        docInk.applyTheme()
        val t = Ui.theme
        paper.applyTheme(t)
        wordLayer.applyTheme(t)
        cover.applyTheme()
        Ui.restyle(root)
        strip.invalidate()
        openKey?.let { refreshKey() }
        canvas?.color = penColour(mode)
        display()
    }

    private fun clearTimingLogs() = confirm("Delete the timing logs?", "This session's log starts over empty.", "Delete") { Perf.clear() }

    private fun openGestures() {
        startActivity(Intent(this, GestureActivity::class.java))
    }

    private fun tuningChanged() {
        gridCellCache = null
        recent.clear()
        handler.removeCallbacks(cleanTask)
        handler.postDelayed(cleanTask, 120)
    }

    private fun downloadModels() {
        busy.run(engine, "Checking recognition models…\n(the first download is about 20 MB per language)", { engine.prepareModelsNow(download = true) }) { res ->
            val st = res.getOrDefault(mapOf("error" to (res.exceptionOrNull()?.message ?: "?")))
            modelStatus = st
            status("Models: " + st.entries.joinToString { "${it.key} ${it.value}" })
        }
    }

    private fun exportGlyphs() {
        val dir = getExternalFilesDir(null) ?: filesDir
        busy.run(engine, "Exporting…", { engine.exportGlyphs(dir) }) { res ->
            res.getOrNull()?.let { status("Exported to ${it.parent} (glyphs.svg, library.tsv, words.tsv)") }
        }
    }

    private fun clearLibrary() = confirm("Forget every letter and word sample?", "Your averages start over from nothing. Documents aren't touched.", "Forget them") {
        busy.run(engine, "Clearing…", { engine.clearLibrary() }) { refreshLibrary() }
    }

    private fun clearHistory() = confirm("Forget your style history?", "Cleanup will pull toward this document alone until history builds up again.", "Forget it") {
        busy.run(engine, "Clearing…", { engine.clearHistory() }) { recent.clear(); requestClean() }
    }

    private fun openSamples() {
        save()
        startActivity(Intent(this, SamplesActivity::class.java))
    }

    private fun openLibrary() {
        startActivity(Intent(this, LibraryActivity::class.java))
    }

    /** How many letter samples and whole words you've written (for the notes on the more strip). */
    private var libraryCounts = 0 to 0

    private fun refreshLibrary() {
        engine.run({ engine.libraryStats() to engine.wordStats() }, name = "engine.library_stats") { res ->
            res.getOrNull()?.let { (l, w) -> libraryCounts = l.values.sum() to w.size }
        }
    }

    // ======================================================================

    /** The pen hovering over the screen: the palm guard needs to know, wherever it hovers. */
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (::pageGuard.isInitialized) pageGuard.onHover(ev)
        return super.dispatchGenericMotionEvent(ev)
    }

    /** The screen is only the "setting up the Hone notes" message; the rest isn't built yet. */
    private var makingNotes = false

    /**
     * Brought back to the front with a document (and maybe a word) to show: from the Letters
     * page's "Open in document". Goes there like a link does, so Back returns.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val id = intent.getStringExtra(DOC) ?: return
        val word = intent.getLongExtra(WORD, -1L).takeIf { it >= 0 }
        openLink(WordStyle.docLink(id, word))
    }

    override fun onResume() {
        super.onResume()
        if (makingNotes) return
        Perf.resumed()
        refreshLibrary()
    }

    override fun onPause() {
        super.onPause()
        if (makingNotes) return
        commitPending()
        handler.removeCallbacks(saveTask)
        if (doc.id.isNotEmpty()) save()
        recordHistory()
        engine.flush()   // learned letters waiting to be written
        Perf.paused()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // out of sight, or in the background (since Android 14 the only times it calls): other documents' cleaned copies can be made again
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) { recent.clear(); if (::docInk.isInitialized) docInk.trim() }
    }

    override fun onDestroy() {
        if (makingNotes) return super.onDestroy()
        if (DocIo.open == doc.id) DocIo.open = null
        replay?.let { handler.removeCallbacks(it) }
        docInk.release()
        canvas?.release()
        feel?.release(); feel = null
        super.onDestroy()
    }

    /** A note on what just happened, along the top of the strip for a few seconds. */
    private fun status(s: String, ms: Long = 6000) {
        if (::strip.isInitialized) strip.status(s, ms)
    }

    internal companion object {
        /** Copied ink: kept while the app runs, so it pastes into any of your documents. */
        private var inkClip: InkClip? = null
        /** Most ink points kept in [recent] for documents other than the one just cleaned. */
        const val RECENT_POINTS = 300_000
        /** Room over the tray for the type bar and a few lines of the page, dp. */
        private const val TYPING_ROOM = 200f
        val INK_COLOURS = listOf(null to "Theme", 0xffd84343.toInt() to "Red", 0xffe08a1e.toInt() to "Orange",
            0xff3f9b4f.toInt() to "Green", 0xff3d7bd9.toInt() to "Blue", 0xff9a5bd6.toInt() to "Purple")
        val HIGHLIGHTS = listOf(null to "None", 0x66ffd54f to "Yellow", 0x5581e07a to "Green", 0x55ff8fb6 to "Pink", 0x5576b8ff to "Blue")
        val WRAPS = listOf("(" to ")", "[" to "]", "“" to "”", "‘" to "’", "«" to "»")
        /** How far a finger must pull down past the top of the page before the tags drawer starts to come out. */
        const val TAG_PULL_DEAD_DP = 72f
        /** Intent extra: the document to open (otherwise the root document). */
        const val DOC = "doc"
        /** Intent extra, with [DOC]: the word (its id) to bring into view there. */
        const val WORD = "word"
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun confirm(question: String, detail: String? = null, yes: String = "Yes", action: () -> Unit) {
        cards.sheet(question, detail?.let { Ui.muted(this, it, 14f) }, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action(yes, primary = true) { action(); true },
        ))
    }
}
