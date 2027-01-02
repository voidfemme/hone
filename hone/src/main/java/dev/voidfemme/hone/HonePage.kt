package dev.voidfemme.hone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.CellAlign
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.ControlMath
import dev.voidfemme.hone.core.Dashes
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocBox
import dev.voidfemme.hone.core.DocControl
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocFrame
import dev.voidfemme.hone.core.DocItem
import dev.voidfemme.hone.core.DocMeta
import dev.voidfemme.hone.core.DocTable
import dev.voidfemme.hone.core.DocTags
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.DocWrite
import dev.voidfemme.hone.core.FigurePlace
import dev.voidfemme.hone.core.Follow
import dev.voidfemme.hone.core.Following
import dev.voidfemme.hone.core.Live
import dev.voidfemme.hone.core.Dial
import dev.voidfemme.hone.core.inkOf
import dev.voidfemme.hone.core.rebound
import dev.voidfemme.hone.core.withLive
import dev.voidfemme.hone.core.Flow
import dev.voidfemme.hone.core.Pose
import dev.voidfemme.hone.core.FlipBook
import dev.voidfemme.hone.core.Play
import dev.voidfemme.hone.core.Turning
import dev.voidfemme.hone.core.liveFigures
import dev.voidfemme.hone.core.redrawn
import dev.voidfemme.hone.core.FlowCache
import dev.voidfemme.hone.core.FlowResult
import dev.voidfemme.hone.core.FlowSettings
import dev.voidfemme.hone.core.Gestures
import dev.voidfemme.hone.core.Heading
import dev.voidfemme.hone.core.HeldWords
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Damage
import dev.voidfemme.hone.core.Detailing
import dev.voidfemme.hone.core.Fills
import dev.voidfemme.hone.core.JoinDrawings
import dev.voidfemme.hone.core.Layered
import dev.voidfemme.hone.core.Layers
import dev.voidfemme.hone.core.Links
import dev.voidfemme.hone.core.Lists
import dev.voidfemme.hone.core.MAX_INDENT
import dev.voidfemme.hone.core.Marks
import dev.voidfemme.hone.core.PageFlow
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.PenFirst
import dev.voidfemme.hone.core.PageValues
import dev.voidfemme.hone.core.PagedResult
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.Placed
import dev.voidfemme.hone.core.QuoteMarks
import dev.voidfemme.hone.core.Styling
import dev.voidfemme.hone.core.TableGrid
import dev.voidfemme.hone.core.Tables
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.TypedText
import dev.voidfemme.hone.core.Typing
import dev.voidfemme.hone.core.Underlines
import dev.voidfemme.hone.core.ValueSpec
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.Where
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.WordText
import dev.voidfemme.hone.core.Wrap
import dev.voidfemme.hone.core.addFrame
import dev.voidfemme.hone.core.addLayer
import dev.voidfemme.hone.core.apparatus.Calipers
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.LengthUnit
import dev.voidfemme.hone.core.KeptLine
import dev.voidfemme.hone.core.fitted
import dev.voidfemme.hone.core.Loci
import dev.voidfemme.hone.core.Locus
import dev.voidfemme.hone.core.apparatus.LineSnapper
import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.tutorial.Drawing
import dev.voidfemme.hone.core.attachMarks
import dev.voidfemme.hone.core.changesLocked
import dev.voidfemme.hone.core.Rubbing
import dev.voidfemme.hone.core.rubbed
import dev.voidfemme.hone.core.control
import dev.voidfemme.hone.core.controlMovable
import dev.voidfemme.hone.core.corrected
import dev.voidfemme.hone.core.fixFrames
import dev.voidfemme.hone.core.frameItems
import dev.voidfemme.hone.core.frameOf
import dev.voidfemme.hone.core.headings
import dev.voidfemme.hone.core.holderOf
import dev.voidfemme.hone.core.inDrawOrder
import dev.voidfemme.hone.core.inReadingOrder
import dev.voidfemme.hone.core.inkBox
import dev.voidfemme.hone.core.isEditable
import dev.voidfemme.hone.core.isMade
import dev.voidfemme.hone.core.layer
import dev.voidfemme.hone.core.layerIndex
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.hone.core.layerOfControl
import dev.voidfemme.hone.core.layers
import dev.voidfemme.hone.core.mergeDown
import dev.voidfemme.hone.core.moveBoxTo
import dev.voidfemme.hone.core.moveControl
import dev.voidfemme.hone.core.moveFrame
import dev.voidfemme.hone.core.newItemLayer
import dev.voidfemme.hone.core.newLayerName
import dev.voidfemme.hone.core.removeControl
import dev.voidfemme.hone.core.removeLayer
import dev.voidfemme.hone.core.renameLayer
import dev.voidfemme.hone.core.resizeFrame
import dev.voidfemme.hone.core.setLayerLocked
import dev.voidfemme.hone.core.setLayerVisible
import dev.voidfemme.hone.core.shiftLayer
import dev.voidfemme.hone.core.shownControls
import dev.voidfemme.hone.core.stack
import dev.voidfemme.hone.core.steadyMetrics
import dev.voidfemme.hone.core.tagsToStyles
import dev.voidfemme.hone.core.textWritable
import dev.voidfemme.hone.core.tidyStrayMarks
import dev.voidfemme.hone.core.title
import dev.voidfemme.hone.core.toBack
import dev.voidfemme.hone.core.toFlowing
import dev.voidfemme.hone.core.toFront
import dev.voidfemme.hone.core.toLayer
import dev.voidfemme.hone.core.toMarkdown
import dev.voidfemme.hone.core.toNewFrame
import dev.voidfemme.hone.core.toPageLayout
import dev.voidfemme.hone.core.toPlainTextWithTags
import dev.voidfemme.hone.core.toSvg
import dev.voidfemme.hone.core.todos
import dev.voidfemme.hone.core.Gather
import dev.voidfemme.hone.core.GatherList
import dev.voidfemme.hone.core.GatherSpec
import dev.voidfemme.hone.core.Todo
import dev.voidfemme.hone.core.allTags
import dev.voidfemme.hone.core.BoxState
import dev.voidfemme.hone.core.withBox
import dev.voidfemme.hone.core.withBoxes
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.gathers
import dev.voidfemme.hone.core.gathersApart
import dev.voidfemme.hone.core.withGather
import dev.voidfemme.hone.core.touchable
import dev.voidfemme.hone.core.untouchableKeys
import dev.voidfemme.hone.core.updateControl
import dev.voidfemme.hone.core.value
import dev.voidfemme.hone.core.vecs
import dev.voidfemme.hone.core.withControl
import dev.voidfemme.hone.core.withDrawingLayer
import dev.voidfemme.hone.core.withJoined
import dev.voidfemme.hone.core.withSplit
import dev.voidfemme.hone.core.withValue
import dev.voidfemme.hone.core.withoutHidden
import dev.voidfemme.hone.core.MarginMarks
import dev.voidfemme.hone.core.marked
import dev.voidfemme.hone.core.remarked
import dev.voidfemme.hone.core.WrittenLines
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkListener
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/** A mark drawn with the pen that a host may take as something other than ink. */
enum class InkMark { RETURN, UP, DOWN }

/**
 * One document on screen, with nothing around it: the page and everything that can be done to
 * it. A word processor for your handwriting. Each document is paragraphs of your words, flowing
 * to the screen's width; write anywhere and the ink joins the flow where you wrote it. Your ink
 * is kept as you wrote it; cleanup, sizes and repairs are views over it you can change or turn off.
 *
 * It has no interface of its own. Three views are put on screen by whoever makes it: [surface]
 * (the page: paper, ink, words, placed controls), and over it, both as large as the window,
 * [pivots] and then [apparatus]. The pen writes on [surface]; the apparatus and the pivots
 * handle their own touches. Everything else is an operation here, for a [Host] to offer in
 * whatever way it likes: nothing in this class decides how a person asks for it.
 *
 * Call [open] once, after the views are in a window, then [resumed], [paused], [lowMemory] and
 * [closed] from the activity. Make it in the activity's onCreate (it registers for results).
 */
class HonePage(val activity: ComponentActivity, val host: Host) {

    /** What the page asks of, and tells, whatever is around it. Everything has a default. */
    interface Host {
        /** A short sentence about what just happened, or why nothing did. */
        fun say(text: String) {}
        /** Something asked for that isn't done: why, where, and what would make it work. */
        fun refuse(r: Refusal) { say(r.why) }
        /** The view in whose bounds the folded apparatus is kept; null while there is none. */
        fun storage(): View? = null
        /** The same for the second apparatus ([Trial.TWO]). */
        fun secondStorage(): View? = null
        /** The view that folded chains kept on the rail are taken from; null while there is none. */
        fun shelf(): View? = null
        /** A folded chain's name tapped: its keys are wanted. Null: the ones on the rail. */
        fun machineTapped(p: ChainPivot?) {}
        /** The view that new pivots are taken from; null while there is none. */
        fun supply(): View? = null
        /** The view a pivot is put away over; null while there is none. */
        fun pivotReturn(): View? = null
        /** Something the host may show changed: the document, mode, caret, selection, table, a rewrite. */
        fun changed() {}
        /** The page was drawn again: scrolled, laid out, or a word went in. */
        fun shown() {}
        /** A job that was asked for is running ([label] says what), or over (null). Input to the page should wait. */
        fun busy(label: String?) {}
        /** Quiet background work (cleanup, reading) is running, or not. */
        fun working(on: Boolean) {}
        /** Whether the stroke just drawn is a drawing although the mode is writing. [penButton]: the pen's button was down. */
        fun drawsNow(penButton: Boolean): Boolean = false
        /** The pen finished a stroke of its own on the page (not on the instrument), and it has been taken in. */
        fun strokeDone() {}
        /** Whether [mark] is looked for at all in what is written. */
        fun wantsMark(mark: InkMark): Boolean = false
        /** [mark] was drawn at [at] (the page's px). True: it's dealt with. False: it goes in as ink. */
        fun drew(mark: InkMark, at: RectF): Boolean = false
        /** Letters that can't be written yet, because no sample of them has been. */
        fun lettersMissing(letters: Set<Char>) { needs(Spot.LETTERS, "Not in your letters yet: " + letters.joinToString(" ")) }
        /** The apparatus's red dot held still at [at] ([HonePage.apparatus]'s px). */
        fun apparatusHeld(at: PointF) {}
        /** The folded apparatus tapped. */
        fun foldedTapped() {}
        /** The calipers' reading tapped. */
        fun readingTapped() {}
        /** The number of a linked pivot tapped ([HonePage.setSpeed] sets it). */
        fun speedTapped(p: ChainPivot) {}
        /** The cursor in a text field pulled taller by its foot: the field's new text size, px. */
        fun fieldTextSize(field: EditText, px: Float) {}
        /** Whether the page may show its cursor now (not while something covers the page). */
        fun cursorAllowed(): Boolean = true
        /** A placed control that isn't bound to anything was tapped. */
        fun unboundTapped(control: Long) {}
        /** The construction chapter ([HonePage.chapter]) began, ended, went on a step, or has something new to say. */
        fun chapterChanged() {}
        /** A text to hand on (export): offered to other apps, or whatever fits. */
        fun send(title: String, text: String, mime: String) {}
    }

    // ======================================================================
    // state
    // ======================================================================

    private var doc: Doc = Doc.empty("doc-000001")
    /** The document being opened (read on the documents' thread): until it arrives nothing is saved, edited or added. */
    private var loading: String? = null
    /** A document whose file couldn't be read: never written over. */
    private var unreadable: String? = null
    private var canvas: InkCanvas? = null
    private lateinit var penFrame: PenFrame
    private lateinit var paper: PaperView
    private lateinit var wordLayer: WordLayer
    /** Sliders, switches and the like placed on the page (over the words). */
    private lateinit var controlLayer: ControlLayer
    /** While a control is used or moved: the document before, for Undo once it's let go. */
    private var controlBefore: Doc? = null
    /** Page values set by a slider still being dragged (they go into the document when it's let go). */
    private val draggedValues = HashMap<String, String>()

    /**
     * The layer new drawings (and words written while Text is locked) go in, when it can
     * take them; otherwise the top layer that can ([newItemLayer]). Kept while the app runs,
     * not in the document.
     */
    var activeLayer = dev.voidfemme.hone.core.Layers.DRAWINGS
        set(v) { field = v; layerChosenIn = doc.id }
    /** The document a layer was chosen in, to draw on that one and no other. */
    private var layerChosenIn: String? = null

    /** Ink copied (by paragraph), for pasting; whether it began at a paragraph's start; how many words. */
    private class InkClip(val paragraphs: List<List<DocItem>>, val startsParagraph: Boolean, val words: Int)

    enum class Mode { PEN, DOODLE }

    /** What the pen does: write, or draw. */
    var mode = Mode.PEN
        private set
    /** The tidied page, or your ink as written. */
    var showClean = true
        private set
    private var peeking = false
    private var composing = false
    /** How far the document is scrolled, and how tall it is, px. */
    private var scroll = 0f
    /** How far the page is moved sideways: the sheet's px at the view's left edge. Below 0 while the sheet is narrower than the view. */
    private var across = 0f
    /** How near the sheet is: 1 fits the view's width. It changes nothing on the page. */
    var zoom = 1f
        private set
    private var docHeight = 0f
    /** The layout on screen now: where every word and drawing landed. */
    private var lastFlow: FlowResult? = null
    /** [lastFlow] without what's on locked or hidden layers: where the pen looks for words, lines and cells to write into. */
    private var touchFlow: FlowResult? = null
    private var untouchable: Set<String> = emptySet()
    private var untouchableFor: Doc? = null
    private var shownDocCache: Doc? = null
    private var shownDocFor: Doc? = null

    /** What neither pen nor finger works on: locked and hidden layers, and what a list gathered (its ink belongs to other pages). */
    private fun offLimits(l: Laid) {
        if (untouchableFor === doc && gathered === l.gathered) return
        untouchableFor = doc; gathered = l.gathered
        untouchable = doc.untouchableKeys().let { if (gathered.isEmpty()) it else it + gathered.keys }
    }

    /** Where something new goes now: [activeLayer] if it's usable, else the top usable layer (null: place() adds one). */
    private fun newBlockLayer(): Int? = doc.newItemLayer(activeLayer)

    /** The document as shown: without its hidden layers (the same document when none is hidden). */
    private fun shownDoc(): Doc {
        if (shownDocFor !== doc) { shownDocFor = doc; shownDocCache = doc.withoutHidden() }
        return shownDocCache ?: doc
    }

    // ---------- gathered lists (Gathering.kt, core Gather.kt) ----------

    private val gathering by lazy { Gathering(this, engine) { display() } }
    /** What the things in the lists on screen do, by layout key. */
    private var gathered: Map<String, Gathering.Spot> = emptyMap()
    /** The list whose sentence was tapped, by its [dev.voidfemme.hone.core.GatherList.id]: its choices are out. */
    var openGather: Long? = null
        set(v) { if (v != field) { field = v; stateChanged() } }
    fun gatherList(): GatherList? = openGather?.let { id -> doc.gathers().firstOrNull { it.id == id } }

    /** Whether ([x], [y]) is on a gathered list, and if so that done: a box ticked, or its page opened there. */
    fun tapGathered(x: Float, y: Float): Boolean {
        val near = Ui.dp(activity, 6f)
        val p = lastFlow?.placed?.filter { it.key in gathered && x > it.box.minX - near && x < it.box.maxX + near && y > it.box.minY - near && y < it.box.maxY + near }
            ?.minByOrNull { kotlin.math.hypot(it.box.centerX - x, it.box.centerY - y) } ?: return false
        openGather = null
        when (val s = gathered.getValue(p.key)) {
            is Gathering.Spot.Box -> tickGathered(s)
            is Gathering.Spot.Go -> if (s.doc != null) openAt(s.doc, s.word) else s.word?.let { showWord(it) }
            Gathering.Spot.Rest -> Unit
        }
        return true
    }

    private fun tickGathered(s: Gathering.Spot.Box, to: BoxState = if (s.checked) BoxState.OPEN else BoxState.DONE) {
        Perf.input("todo", "state" to to.name, "gathered" to 1)
        if (s.doc == null) return edit { doc = doc.withBox(s.box, to) }
        // the page itself doesn't change, so what undo keeps for it is what to put back on the other one
        pushUndo()
        val was = Gathering.Was()
        elsewhere[doc] = Away(s.doc, s.box, s.state, was)
        doc = doc.copy()
        stateChanged()
        gathering.set(s.doc, s.box, to, was) { it.withBox(s.box, to) }
    }
    /** Boxes on another page: going back to this state of the open one puts them there as they [was]; [box], the one that was touched, as [state]. */
    private class Away(val doc: String, val box: Long, val state: BoxState, val was: Gathering.Was)
    private val elsewhere = java.util.IdentityHashMap<Doc, Away>()
    /** Undo or redo goes to [to] from [from]. */
    private fun crossed(from: Doc, to: Doc) = elsewhere.remove(to)?.let { a ->
        val now = Gathering.Was()
        elsewhere[from] = Away(a.doc, a.box, if (a.state == BoxState.DONE) BoxState.OPEN else BoxState.DONE, now)
        gathering.set(a.doc, a.box, a.state, now) { it.withBoxes(a.was.states ?: mapOf(a.box to a.state)) }
    }

    /** A list of everything like the to-do selected, under it or ([apart]) on a new page. */
    fun gatherLike(apart: Boolean) { val o = gatherOffers().firstOrNull { it.ways[0].spec.what.boxes } ?: return; val w = o.ways[if (apart) 1 else 0]; gather(w.spec, o.near, w.apart) }

    /** What the selection is an example of. Asked for often, so kept for as long as it is the same. */
    fun gatherOffers(): List<GatherOffer> {
        if (selection.isEmpty()) return emptyList()
        if (DocBriefs.tagsInUse == null && !tagsAsked) { tagsAsked = true; briefs { stateChanged() } }
        val from = listOf<Any?>(doc, selection, DocBriefs.tagsInUse)
        if (offersFor.size != 3 || offersFor[0] !== doc || offersFor != from) {
            offersFor = from
            offers = GatherOffers.of(doc, selectedItems().filterIsInstance<DocWord>(), DocBriefs.tagsInUse.orEmpty())
        }
        return offers
    }
    private var offers: List<GatherOffer> = emptyList()
    private var offersFor: List<Any?> = emptyList()
    private var tagsAsked = false

    /** What a list was just asked for from, until it is filled: see [listHeld]. */
    private var gatherNear: Long? = null

    /** A list asking for [spec]: after the paragraph of [near], or on a new page called [apart]. */
    fun gather(spec: GatherSpec, near: Long?, apart: String? = null) {
        selection = emptySet()
        Perf.input("gather", "what" to spec.what.name, "apart" to (apart != null))
        if (apart == null) { gatherNear = near; return sentence(spec) { ws -> edit { doc = doc.withGather(ws, near) } } }
        openNew(apart)
        afterLoad = { sentence(spec) { ws -> edit { doc = doc.withGather(ws, null) } } }
    }
    /** A list asking for [spec], after the paragraph the cursor is in, and brought into view: it was asked for from a drawer. */
    fun gatherHere(spec: GatherSpec) {
        val near = cursorParagraph()?.let { doc.paragraphs[it].items.firstOrNull()?.id }
        selection = emptySet()
        Perf.input("gather", "what" to spec.what.name)
        sentence(spec) { ws ->
            edit { doc = doc.withGather(ws, near) }
            displayNow(null)
            val b = keyOf(ws.first().id)?.let { k -> lastFlow?.placed?.firstOrNull { it.key == k }?.box }
            if (b == null || b.minY < 0 || b.maxY > (canvas?.view?.height ?: 0) * 0.8) showWord(ws.first().id)
        }
    }

    /** The open list asks for [spec] from now on. */
    fun setGather(spec: GatherSpec) {
        val l = gatherList() ?: return
        if (spec == l.spec && spec.target == null) return
        sentence(spec, l) { ws -> val now = doc.gathers().firstOrNull { it.id == l.id } ?: return@sentence; edit { doc = doc.replace(now.ids, ws).rebound(Binding.Count(l.id), Binding.Count(ws.first().id)) }; openGather = ws.first().id }
    }

    /** The list's sentence, and so the list, taken off. What it gathered stays where it is. */
    fun removeGather() { val l = gatherList() ?: return; openGather = null; edit { doc = doc.remove(l.ids) } }

    /** Every tag in use, for choosing the pages a list gathers from. */
    fun allTags(done: (List<String>) -> Unit) = briefs { all -> done((all.flatMap { it.second.tags } + doc.allTags()).distinctBy { it.lowercase() }.sortedBy { it.lowercase() }) }

    /**
     * [spec] said in a typeface, the parts of it that can be changed underlined. [was]: the list that says it
     * now; nothing is done when it would say the same.
     */
    private fun sentence(spec: GatherSpec, was: GatherList? = null, put: (List<DocWord>) -> Unit) {
        val here = doc.id
        fun say(title: String?) {
            if (doc.id != here || loading != null || was != null && was.spec == spec && was.said == title) return
            val (xh, slant, color, width) = typeStyle(); val font = prefs.typeFont.takeIf { it != "hand" } ?: "sans"
            val mark = mapOf(Gather.TAG to spec.write()) + (if (title != null) mapOf(Gather.SAID to title) else emptyMap())
            engine.run({
                val said = spec.pieces(title).flatMap { (t, can) -> t.split(Regex("\\s+")).map { it to can } }
                fun type(ws: List<Pair<String, Boolean>>) = engine.type(ws.joinToString(" ") { it.first }, xh, slant, color, maxOf(0.5f, width * prefs.typeWeight), mark, font)
                val all = said.filter { it.first.isNotEmpty() }; val r = type(all)
                // signs the typeface hasn't got, in a page's name or a tag, are left out of the sentence
                if (r.missing.isEmpty()) r to all else all.map { (t, can) -> t.filter { it !in r.missing } to can }.filter { it.first.isNotEmpty() }.let { type(it) to it }
            }, name = "engine.gather_sentence") { r ->
                val (res, said) = r.getOrNull() ?: return@run
                if (doc.id != here || loading != null) return@run
                if (res.missing.isNotEmpty()) return@run host.lettersMissing(res.missing)
                if (res.words.isNotEmpty()) put(res.words.mapIndexed { i, w -> if (said.getOrNull(i)?.second == true) w.copy(style = WordStyle(underline = true)) else w })
            }
        }
        if (spec.target == null) return say(null)
        if (spec.target == here) return say(Gathering.short(doc.title()))
        briefs { all -> say(all.firstOrNull { it.first == spec.target }?.let { Gathering.short(it.second.title) }) }
    }

    /** Where new words go in, if the caret has been put somewhere; otherwise after the last word. */
    private var caret: Where? = null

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

    /** While re-writing a selection: the words being replaced. */
    var rewriting: Set<Long>? = null
        private set

    /** Dragging a selection: how far it has moved. */
    private var dragOffset: Pair<Float, Float>? = null
    private var cleaned: Engine.CleanResult? = null
    private var cleanedFor: Doc? = null
    private var cleanGen = 0
    private var reading = false
    /** Recently cleaned documents (the exact version), so switching back needs no waiting. */
    private val recent = LinkedHashMap<String, Pair<Doc, Engine.CleanResult>>()
    private var bgJobs = 0
    private val handler = Handler(Looper.getMainLooper())
    private val undo = ArrayDeque<Doc>()
    /** What undo took back, latest last; any new change clears it. */
    private val redo = ArrayDeque<Doc>()
    private var replay: Runnable? = null
    private val saveTask = Runnable { save(); Wiki.now?.link?.tell() }
    /** What can wait waits for the pen: see [PenFirst]. */
    val penFirst = PenFirst(SystemClock::uptimeMillis) { ms, go -> handler.postDelayed(go, ms) }
    /** Something done after a pause. If the pen is drawing when it is due, it is done when the pen lifts: [atLift], before the new line goes in. */
    private inner class Pause(private val atLift: Boolean, private val go: () -> Unit) {
        private val due = Runnable { if (atLift) penFirst.before(this, go) else penFirst.run(this, go) }
        fun start(ms: Long) { stop(); handler.postDelayed(due, ms) }
        fun stop() { handler.removeCallbacks(due); penFirst.cancel(this) }
    }
    private val cleanTask = Pause(false) { requestClean() }
    private val readTask = Pause(false) { requestRead(manual = false) }
    private val commitTask = Pause(true) {
        // the pen came back before the pause was over: the words kept on screen are still being written on
        if (penLifting && held.isNotEmpty()) restartHoldPause() else { commitPending(); layOutAtLift() }
    }
    private val settleTask = Pause(true) { settlePending(); layOutAtLift() }
    private val prefs = Prefs(activity)
    private val engine: Engine
    /** Runs one job at a time; the host hears of it. */
    private val busy = Busy { host.busy(it) }
    /** The page: paper, ink, words and placed controls. Views added on top of its children sit over the page. */
    val surface: PalmGuard
    /** The Hone apparatus: folded in storage, or the instrument on the page. As large as the window. */
    lateinit var apparatus: ApparatusLayer
        private set
    /** The second one (an experiment: [Trial.TWO]), just under it: gone from the screen while its switch is off. */
    lateinit var second: ApparatusLayer
        private set
    /** The chained pivots. As large as the window, just under the apparatus. */
    lateinit var pivots: PivotLayer
        private set

    val settings: Prefs get() = prefs
    val library: Engine get() = engine
    /** The document as it is now. */
    val document: Doc get() = doc
    /** Ink written that isn't in the document yet. */
    val waiting: Boolean get() = pending.isNotEmpty() || held.isNotEmpty()

    /** Opens document [id], or the root document. With [word], that word is brought into view. */
    fun open(id: String? = null, word: Long? = null) {
        val first = id ?: rootId(docIds())
        jumpTo = word
        penFrame.post { loadDoc(first) }
    }

    private fun say(s: String) = host.say(s)

    /** Something shown outside the page may have changed. */
    private fun stateChanged() {
        for (t in tools) t.invalidate()   // the calipers' guides are for what's selected
        host.changed()
    }

    // ======================================================================
    // letter size, settings, controls
    // ======================================================================

    /** Grid mode on or off: words on an even grid; letters in even cells too, unless you'd set how much. */
    fun setGrid(on: Boolean) {
        prefs.gridMode = on
        val t = prefs.tuning
        if (on && t.cleanup.monospace == 0.0) prefs.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 1.0))
        if (!on) prefs.tuning = t.copy(cleanup = t.cleanup.copy(monospace = 0.0))
        tuningChanged()
        docChanged()
        say(if (on) "Grid mode: words on an even grid" else "Grid mode off")
    }

    /** The letter size, live: the page and the cursor (whose height is the text's) follow. */
    fun letterSize(dp: Float) {
        if (doc.meta.page != null) return host.needs(Spot.PAPER, "On paper, the paper sets the letter size", at = Spot.cursor(this))
        val v = (Math.round(dp * 2f) / 2f).coerceIn(4f, 48f)
        if (v == prefs.docXhDp) return
        prefs.docXhDp = v
        display()
    }

    /** The cursor stretched taller or shorter by [ratio] of its height when the stretch began. */
    private var stretchFrom: Float? = null

    internal fun stretchCursor(ratio: Float, done: Boolean) {
        val from = stretchFrom ?: prefs.docXhDp.also { stretchFrom = it }
        letterSize(from * ratio)
        // on paper nothing changed (letterSize said why): don't say a size was set
        if (done) { stretchFrom = null; if (doc.meta.page == null) say("Letter size ${String.format(java.util.Locale.ROOT, "%.0f dp", prefs.docXhDp)}") }
    }

    /** After settings changed (saved, or set by a control): what they touch follows. [final]: the heavy parts too. */
    private fun settingsApplied(fx: Set<Settings.Effect>, final: Boolean) {
        if (final) {
            // in grid mode the squares follow the room between lines, and digits stand in them
            if (Settings.Effect.CLEANUP in fx || Settings.Effect.LAYOUT in fx && prefs.gridMode) tuningChanged()
            if (Settings.Effect.PALM in fx) {
                surface.guarding = prefs.palmGuard
                surface.palmMm = prefs.palmMm
            }
            if (Settings.Effect.RENDERER in fx) makeCanvas(prefs.backend)
            if (Settings.Effect.TIMING in fx) Perf.enabled = prefs.perfLog
            if (Settings.Effect.CACHE in fx) engine.cacheSettingsChanged()
        }
        if (Settings.Effect.CLEANUP in fx) gridCellCache = null
        for (t in listOf(apparatus, second)) {
            t.inkColour = penColour(Mode.DOODLE)
            t.inkWidth = Ui.dp(activity, prefs.strokeWidthDp)
            t.engine.wallReleasePull = prefs.wallPullDp
            t.engine.caliperSnap = prefs.caliperSnapDp
            t.engine.snapping = prefs.snapping
            t.wake()   // the red points it goes through come or go
            t.engine.flickHomeSpeed = prefs.flickHomeSpeed
        }
        if (::pivots.isInitialized) { pivots.inkColour = apparatus.inkColour; pivots.inkWidth = apparatus.inkWidth; pivots.flickHomeSpeed = prefs.flickHomeSpeed; pivots.chain.ringClicks = prefs.snapping; trials.apply() }
        feel?.let { it.volume = prefs.soundVolume / 100f; it.haptics = prefs.haptics }
        canvas?.color = penColour(mode)
        if (Settings.Effect.LAYOUT in fx) docChanged()
    }

    /** One setting set to [value]; [done] false while it is still being changed (a slider moving). Null, or what was wrong. */
    fun set(key: String, value: String, done: Boolean = true): String? {
        Settings.set(prefs, key, value)?.let { return it }
        val fx = Settings.setting(key)?.let { setOf(it.effect) }.orEmpty()
        settingsApplied(fx, final = done)
        display()
        return null
    }

    /** What setting [key] is now, as written. */
    fun get(key: String): String? = Settings.value(prefs, key)

    /** The theme's colours and measures, set and kept. */
    fun setTheme(t: Theme) {
        Ui.theme = t; prefs.theme = t
        Wiki.now?.link?.tell()
        themeChanged()
    }

    /** The day or the night theme. */
    fun setNight(on: Boolean) = setTheme((if (on) Theme.BAUHAUS_NIGHT else Theme.BAUHAUS).inYourFont())

    private fun pageControls() = ControlLayer(activity).apply {
        onSet = { s, v, done -> setControl(s.control, v, done) }
        onUnbound = { s -> host.unboundTapped(s.id) }
        onHold = { s -> selectedControl = s.id }
    }

    /** What a setting's value can be. */
    private fun settingSpec(key: String): ValueSpec = Settings.setting(key)?.spec ?: ValueSpec.Text

    /** What a control's value can be: its setting's, or for a page value its own (or the usual for its kind). */
    private fun controlSpec(c: DocControl): ValueSpec = when (val b = c.bind) {
        is Binding.Setting -> settingSpec(b.key)
        is Binding.PageValue -> c.spec ?: DocControl.defaultSpec(c.kind)
        is Binding.Time, is Binding.Count -> ValueSpec.Text
        else -> c.spec ?: ValueSpec.Text
    }

    /** A control's value now, as written; null when it isn't bound to anything it can read. */
    private fun controlRaw(c: DocControl, spec: ValueSpec): String? = when (val b = c.bind) {
        is Binding.Setting -> Settings.value(prefs, b.key)
        is Binding.PageValue -> draggedValues[b.name] ?: doc.value(b.name) ?: ControlMath.fitted(spec, null)
        is Binding.Time, is Binding.Count -> said(b)
        else -> null
    }

    /** Where a control is on screen (the word layer's px) in layout [l]: like a free block, from the margin or its page's corner. */
    private fun controlRect(c: DocControl, l: Laid): RectF {
        val X = l.settings.xHeight
        val pg = l.pages
        val left = if (pg != null) pg.sheetLeft + c.x * X else l.settings.originX + l.settings.margin * X + c.x * X
        val top = if (pg != null) pg.breaks.pageTop(c.page) + c.y * X else l.settings.originY + l.settings.top + c.y * X
        val w = maxOf(c.width * X, Ui.dp(activity, ControlLayer.minWidthDp(c.kind)).toDouble())
        val t = (top - scroll).toFloat()
        val s = (left - across).toFloat()
        return RectF(s, t, s + w.toFloat(), t + Ui.dp(activity, ControlLayer.HEIGHT_DP))
    }

    /** A spot on screen (the word layer's px) as where a control's top-left corner goes: (page, letters across, letters down). */
    private fun controlSpot(x: Float, y: Float, l: Laid): Triple<Int, Double, Double> {
        val X = l.settings.xHeight
        l.pages?.let { pg -> return pg.onPage((x + across).toDouble(), (y + scroll).toDouble()) }
        return Triple(0, (x + across - l.settings.originX - l.settings.margin * X) / X, (y + scroll - l.settings.originY - l.settings.top) / X)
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
        if (sel != null && shown.none { it.id == sel }) controlLayer.selected = null
    }

    /** A control set by hand to [v]; [done] when it is let go. */
    private fun setControl(c: DocControl, v: String, done: Boolean) {
        when (val b = c.bind) {
            is Binding.Setting -> {
                val wrong = Settings.set(prefs, b.key, v)
                val fx = Settings.setting(b.key)?.let { setOf(it.effect) }.orEmpty()
                settingsApplied(fx, final = done)
                if (wrong != null) say(wrong)
                else if (done) say("${b.key} = ${Settings.value(prefs, b.key)}")
                if (Settings.Effect.LAYOUT in fx || Settings.Effect.CLEANUP in fx) display() else refreshControls()
            }
            is Binding.PageValue -> {
                draggedValues[b.name] = v
                valueMoves(b)
                if (done) {
                    draggedValues.clear()
                    if (doc.value(b.name) != v) edit { doc = doc.withValue(b.name, v) }
                    say("${b.name} = $v")
                }
                refreshControls()
            }
            else -> Unit
        }
    }

    /** A new control of [kind]: at (x, y) on screen (word layer px), or by the cursor, or a third of the way down. */
    fun placeControl(kind: ControlKind, x: Float? = null, y: Float? = null): Long? {
        val l = laid ?: return null
        commitPending()
        val X = l.settings.xHeight.toFloat()
        val px = x ?: wordLayer.caret?.left ?: ((l.settings.margin * X).toFloat() - across).coerceAtLeast(0f)
        val py = y ?: wordLayer.caret?.let { it.bottom + Ui.dp(activity, 8f) } ?: (wordLayer.height / 3f)
        val (page, cx, cy) = controlSpot(px, py, l)
        val c = DocControl(Doc.newId(), kind, Binding.None, maxOf(-l.settings.margin, cx), cy, DocControl.defaultWidth(kind), page)
        val before = doc
        edit { doc = doc.withControl(c, newBlockLayer()) }
        if (doc === before || doc.control(c.id) == null) return null
        Perf.input("control_place", "kind" to kind.word)
        return c.id
    }

    /** Moves control [id] by (dx, dy) px from where it was when the drag began. */
    fun moveControlBy(id: Long, dx: Float, dy: Float, done: Boolean) {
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
    fun stretchControl(id: Long, dw: Float, done: Boolean) {
        val l = laid ?: return
        val base = controlBefore ?: doc.also { controlBefore = it }
        val c = base.control(id) ?: return
        val X = l.settings.xHeight
        val minW = Ui.dp(activity, ControlLayer.minWidthDp(c.kind)) / X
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

    /** The control marked as the one being worked on (framed), if any. */
    var selectedControl: Long?
        get() = controlLayer.selected
        set(v) { controlLayer.selected = v; stateChanged() }

    /** The control under ([x], [y]) on the page, or null. */
    fun controlAt(x: Float, y: Float): Long? = controlLayer.at(x, y)?.id
    /** Where control [id] is on the page, px, and the control itself; null while it isn't shown. */
    fun controlRect(id: Long): RectF? = controlLayer.controls.firstOrNull { it.id == id }?.rect
    fun control(id: Long): DocControl? = doc.control(id)

    /** Names a control can be bound to on this page (values already there), and a fresh one. */
    fun pageValueNames(): List<String> = (doc.meta.values.keys + doc.controls.mapNotNull { (it.bind as? Binding.PageValue)?.name }).distinct().sorted()
    fun freshValueName(): String? = PageValues.freshName(doc)

    /** What control [id] sets: a value on this page, or a setting. */
    fun bindControl(id: Long, b: Binding) {
        if (doc.control(id) == null) return
        if (!doc.controlMovable(id)) return host.needs(Spot.LAYERS, "That control is on a locked layer. Unlock it to change what it sets.", at = Spot.page(this) { controlRect(id) })
        edit {
            doc = doc.updateControl(id) { old ->
                val spec = when (b) { is Binding.Setting -> settingSpec(b.key); is Binding.Time, is Binding.Count -> ValueSpec.Text; else -> old.spec ?: DocControl.defaultSpec(old.kind) }
                // a kind that can't show it becomes one that can
                val kind = if (spec.fits(old.kind)) old.kind else spec.bestKind()
                old.copy(bind = b, kind = kind, spec = if (b is Binding.PageValue) (old.spec ?: DocControl.defaultSpec(kind)) else old.spec)
            }
        }
    }

    /** The kinds control [id] can be, for what it sets. */
    fun controlKinds(id: Long): List<ControlKind> {
        val c = doc.control(id) ?: return emptyList()
        val spec = controlSpec(c)
        return ControlKind.entries.filter { spec.fits(it) || c.bind == Binding.None }
    }

    fun setControlKind(id: Long, k: ControlKind) = edit {
        doc = doc.updateControl(id) { it.copy(kind = k, width = maxOf(it.width, DocControl.defaultWidth(k) * 0.6)) }
    }

    /** Control [id] called [name]. Renaming a page value renames it for every control that shows it. Empty: the usual name. */
    fun nameControl(id: Long, name: String) {
        val c = doc.control(id) ?: return
        val page = c.bind as? Binding.PageValue
        val text = name.trim()
        edit {
            if (page != null && text.isNotEmpty()) {
                val to = PageValues.cleanName(text).ifEmpty { page.name }
                val v = doc.value(page.name)
                val vals = LinkedHashMap<String, String>()
                for ((k, x) in doc.meta.values) vals[if (k == page.name) to else k] = x
                if (v == null) vals.remove(to)
                doc = doc.copy(meta = doc.meta.copy(values = vals), controls = doc.controls.map { o ->
                    if ((o.bind as? Binding.PageValue)?.name == page.name) o.copy(bind = Binding.PageValue(to), label = null) else o
                }).rebound(page, Binding.PageValue(to))
            } else doc = doc.updateControl(id) { it.copy(label = text.ifEmpty { null }) }
        }
    }

    /** A page value's range or choices as text: "0 to 10", "0 to 1 by 0.05", "on | off", "sine | square | saw". */
    fun controlRange(id: Long): String = doc.control(id)?.let { ControlMath.describe(controlSpec(it)) } ?: ""

    /** Sets what [controlRange] reads. False if [text] isn't a range or choices. */
    fun setControlRange(id: Long, text: String): Boolean {
        val c = doc.control(id) ?: return false
        val s = ControlMath.parseSpec(text) ?: return false
        edit {
            doc = doc.updateControl(id) { it.copy(spec = s, kind = if (s.fits(it.kind)) it.kind else s.bestKind()) }
            // the value moves into the new range
            (c.bind as? Binding.PageValue)?.let { b -> doc = doc.withValue(b.name, ControlMath.fitted(s, doc.value(b.name))) }
        }
        return true
    }

    fun setControlLayer(id: Long, layer: Int) {
        val c = doc.control(id) ?: return
        if (doc.layerOfControl(c) == layer) return
        edit { doc = doc.updateControl(id) { it.copy(layer = layer, z = (doc.controls.filter { o -> doc.layerOfControl(o) == layer }.maxOfOrNull { o -> o.z } ?: 0) + 1) } }
    }

    fun deleteControl(id: Long) = edit { doc = doc.removeControl(id) }

    // ======================================================================
    // the apparatus and the pivots on the page
    // ======================================================================

    /** Where [v] is inside the apparatus layer, px. */
    private fun rectIn(v: View): RectF {
        val a = IntArray(2); v.getLocationInWindow(a)
        val b = IntArray(2); apparatus.getLocationInWindow(b)
        val l = (a[0] - b[0]).toFloat(); val t = (a[1] - b[1]).toFloat()
        return RectF(l, t, l + v.width, t + v.height)
    }

    /** The words the selection's ends can go to, in reading order. Drawings stand in no row: they are chosen by where they are. */
    private fun inReadingOrder() = wordLayer.words.filter { it.key !in wordLayer.passThrough && !it.drawing }
        .sortedWith(compareBy<ShownWord>({ it.line }, { it.box.left }))

    /** The two ends of the selected text on the page, for the cursor's two halves; null when none is selected. */
    private fun selectionEnds(): ApparatusLayer.SelectionEnds? {
        val keys = wordLayer.selected
        if (keys.isEmpty() || rewriting != null || dragOffset != null) return null
        // text only: a drawing picked on its own is not a text selection
        if (keys.none { doc.wordByKey(it) != null }) return null
        val picked = inReadingOrder().filter { it.key in keys }
        val first = picked.firstOrNull() ?: return null
        val last = picked.last()
        val page = rectIn(wordLayer)
        fun end(w: ShownWord, x: Float): RectF? {
            val row = wordLayer.words.filter { it.line == w.line }
            val top = row.minOf { it.box.top }
            val bottom = row.maxOf { it.box.bottom }
            if (bottom < 0f || top > wordLayer.height) return null
            return RectF(page.left + x, page.top + top, page.left + x, page.top + bottom)
        }
        return ApparatusLayer.SelectionEnds(end(first, first.box.left - 6f), end(last, last.box.right + 6f))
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
        wordLayer.words.filter { it.drawing && it.key in wordLayer.selected }.mapTo(next) { it.key }   // drawings chosen with it stay chosen
        if (next != wordLayer.selected) wordLayer.selected = next
    }

    // ---------- the cursor, which is never the apparatus ([LooseCursor] draws it) ----------

    /** The caret's line for the cursor, the page's px: [box] as tall as the text (left = right = the caret), [tall] to the top of a drawing right beside it (0: none), [typed] or handwriting. */
    class CaretLine(val box: RectF, val tall: Float, val typed: Boolean) { override fun equals(other: Any?) = other is CaretLine && other.box == box && other.tall == tall && other.typed == typed; override fun hashCode() = box.hashCode() }
    /** The two ends of the selected text, each the height of its line; an end out of sight is null. */
    data class LooseEnds(val start: RectF?, val end: RectF?, val typed: Boolean)

    internal fun looseLine(): CaretLine? {
        if (!host.cursorAllowed()) return null
        val at = wordLayer.caret ?: return null; val flow = lastFlow ?: return null
        return caretLineAt(flow, at) ?: CaretLine(lineRound(at.bottom, docXf(), textSpot() != null).apply { left = at.left; right = at.left }, 0f, textSpot() != null)
    }
    /** All the room the cursor takes on its line, for what must stand clear of it. */
    internal fun looseCaret(): RectF? = looseLine()?.let { l -> RectF(l.box).apply { top = minOf(top, bottom - l.tall) } }

    /**
     * [p]'s line as text, px: from its ascenders to under its descenders, whatever is written there.
     * A drawing isn't on a line, so it takes the line of the nearest word beside it, or its own foot. And whether it is typed text.
     */
    private fun textLine(flow: FlowResult, p: Placed): Pair<RectF, Boolean> {
        val near = p.takeIf { doc.wordByKey(it.key) != null } ?: flow.placed
            .filter { it.anchorY >= p.box.minY && it.anchorY <= p.box.maxY + docXf() && doc.wordByKey(it.key) != null }
            .minByOrNull { maxOf(it.box.minX - p.box.maxX, p.box.minX - it.box.maxX) }
        val word = near?.let { doc.wordByKey(it.key) }
        val x = docXf() * (word?.size ?: 1.0).toFloat()
        val typed = word != null && TypedText.isTypeface(word)
        return lineRound((near?.anchorY ?: p.box.maxY).toFloat(), x, typed) to typed
    }
    /** Text standing on [base] with letters [x] tall. */
    private fun lineRound(base: Float, x: Float, typed: Boolean) = if (typed) RectF(0f, base - 1.7f * x, 0f, base + 0.5f * x) else RectF(0f, base - 1.95f * x, 0f, base + 0.65f * x)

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

    internal fun looseEnds(): LooseEnds? {
        if (selectionEnds() == null) return null
        val flow = lastFlow ?: return null
        val picked = inReadingOrder().filter { it.key in wordLayer.selected }
        fun end(w: ShownWord, x: Float): RectF? {
            val l = flow.placed.firstOrNull { it.key == w.key }?.let { textLine(flow, it).first } ?: return null
            return if (l.bottom < 0f || l.top > wordLayer.height) null else RectF(x, l.top, x, l.bottom)
        }
        val typed = picked.firstNotNullOfOrNull { doc.wordByKey(it.key) }?.let { TypedText.isTypeface(it) } == true
        return LooseEnds(end(picked.first(), picked.first().box.left - 6f), end(picked.last(), picked.last().box.right + 6f), typed)
    }
    internal fun pullSelection(start: Boolean, at: android.graphics.PointF, done: Boolean) = dragSelectionEnd(start, at, done)

    /** Every apparatus there is; [apparatus] is the first. */
    internal val tools: List<ApparatusLayer> get() = if (!::apparatus.isInitialized) emptyList() else if (::second.isInitialized && prefs.tries(Trial.TWO)) listOf(apparatus, second) else listOf(apparatus)

    private var touched: ApparatusLayer? = null
    /** The apparatus last taken hold of: the one that is measured with, and has the keys. */
    val active: ApparatusLayer get() = touched?.takeIf { it in tools } ?: apparatus

    private var hosting: ApparatusLayer? = null
    /** The apparatus the pivots join. With pieces on one it stays that one; else the one in hand, else one with a foot on a wall, else the one last touched. */
    internal val hostTool: ApparatusLayer get() {
        val all = tools
        if (all.size < 2) return apparatus
        fun ready(t: ApparatusLayer) = t.engine.chainRail() != null && !guests.takes(t)
        fun walled(t: ApparatusLayer) = ready(t) && (t.engine.mode == dev.voidfemme.hone.core.apparatus.Mode.C || t.engine.mode == dev.voidfemme.hone.core.apparatus.Mode.D)
        hosting?.let { if (::pivots.isInitialized && (pivots.chain.hostJoined || pivots.chain.hostNext != null) && it in all && ready(it)) return it }
        val order = listOf(active) + all.filter { it !== active }
        return (order.firstOrNull { it.engine.isHeld && ready(it) } ?: order.firstOrNull(::walled) ?: order.firstOrNull(::ready) ?: active).also { hosting = it }
    }

    /** Whether [t] is the one the pivots joined last. */
    internal fun hosts(t: ApparatusLayer) = tools.size < 2 || hosting === t
    /** An apparatus as one of the pivots (an experiment: [Trial.GUEST]). */
    internal val guests by lazy { Guests(this) }
    /** Gestures that do something else than they came with. */
    internal val hands by lazy { Hands(this) }

    /** [second] comes, or is put away and goes, with its switch; and what is one hand's of a two-handed touch. */
    internal fun secondApplied() {
        val on = prefs.tries(Trial.TWO)
        if (!on && second.visibility == View.VISIBLE) second.foldAway()
        if (on != (second.visibility == View.VISIBLE)) { second.visibility = if (on) View.VISIBLE else View.GONE; if (on) second.wake() }
        fun hits(t: ApparatusLayer, x: Float, y: Float) = t.engine.bounds != null && Vec2(x / density, y / density).let { t.engine.hitTest(it) != null || t.engine.hitFolded(it) }
        val hands = if (on) TwoHands(apparatus, second, { true }, { x, y -> hits(apparatus, x, y) }, { x, y -> hits(second, x, y) }) else null
        apparatus.share = hands?.let { h -> { e -> h.takes(e) } }
        apparatus.beneath = if (on) { x, y -> hits(second, x, y) } else null
    }

    // ---------- where the page lies under the instruments (an experiment: [Trial.PIN]) ----------

    internal val pins by lazy { Pins(this) }
    /** The page's part of the window, the instruments' px, also while two fingers magnify what is on it. */
    internal fun viewRect(): RectF? {
        if (wordLayer.width <= 0) return null
        val o = rectIn(surface); val l = o.left + wordLayer.left; val t = o.top + wordLayer.top
        return RectF(l, t, l + wordLayer.width, t + wordLayer.height)
    }
    /** Where the page is shown, in the instruments' dp: a place on it is the ink's px at the page's own size. Null before it is laid out. */
    internal fun pageLie(): dev.voidfemme.hone.core.apparatus.PageLie? {
        val v = viewRect() ?: return null; val k = zoomScale
        return dev.voidfemme.hone.core.apparatus.PageLie(Vec2(v.left + zoomX * (1 - k) + zoomDx - shownAcross * k, v.top + zoomY * (1 - k) + zoomDy - shownScroll * k) / density, shownZoom * k)
    }
    private var shownZoom = 1f

    // the page going along while the pen draws ([Alongside]): laying anything out waits for the pen, so the ink and the
    // paper slide at once, and what lies over them is carried along as it stands until the page is next shown

    internal val follows by lazy { Alongside(this) }
    /** No fingers hold the page larger or smaller. */
    internal val still get() = zoomScale == 1f && zoomDx == 0f && zoomDy == 0f && rub == null
    /** The least and the most the page can slide from here, dp. Down there is no end to it. */
    internal fun slideRoom(): Box { val (a, b) = sidewaysReach; val d = density.toDouble(); return Box(minOf(0f, a - across) / d, -scroll / d, maxOf(0f, b - across) / d, 1e6) }
    internal fun slide(by: Vec2) {
        if (by == Vec2.Zero) return
        scroll = (scroll + by.y * density).coerceAtLeast(0f); across += by.x * density; slidTo = scroll
        paper.scroll = scroll; paper.across = across; docInk.setScroll(scroll, across); liveLayer.setScroll(scroll, across)
        carryOver()
        pivots.invalidate(); tools.forEach { it.invalidate() }
    }
    /** How far down the pen has taken it: the end of the document doesn't pull it back. */
    private var slidTo = 0f
    private var carriedOver = false
    private fun carryOver() {
        val x = shownAcross - across; val y = shownScroll - scroll
        if (x == 0f && y == 0f && !carriedOver) return
        carriedOver = x != 0f || y != 0f
        for (v in listOf(penFrame, wordLayer, controlLayer) + (0 until surface.childCount).map { surface.getChildAt(it) }.filterIsInstance<LooseCursor>()) { v.translationX = x; v.translationY = y }
    }
    /** The pen lifted: everything is where the page has gone to. */
    internal fun slid(show: Boolean = true) {
        slideWaitingInk(scroll - shownScroll, across - shownAcross)
        shownScroll = scroll; shownAcross = across; carryOver()
        if (show) { pins.follow(); displayNow(null) }
    }
    /** The open document has been read. */
    internal val opened get() = loading == null
    /** The ink's px to one of the instruments' dp, as it is seen now. */
    internal val inkDensity get() = if (pins.on) density / zoomScale else density
    /** Everything a line of the instruments can be drawn on: the view and the whole sheet, down as far as it goes. The instruments' px. */
    private fun paperRect(): RectF? {
        val v = viewRect() ?: return null
        if (!pins.on) return v
        val at = pins.lie.at * density; val wide = laid?.extent(v.width() * zoom) ?: v.width()
        return RectF(minOf(v.left, at.x), minOf(v.top, at.y), maxOf(v.right, at.x + wide), v.bottom + 4000 * density)
    }

    private fun apparatusLayer(storage: () -> View?) = ApparatusLayer(activity).apply {
        pageRect = { viewRect() }
        storageRect = { storage()?.takeIf { it.width > 0 }?.let { rectIn(it) } }
        instrumentOnly = true
        engine.staysOpen = true
        hostCursor = { false }
        onInk = { pts -> apparatusStroke(pts) }
        snapLines = { at, r -> compassSnap(at, r) }
        engine.caliperTargets = { caliperTargets() }
        engine.pagePoints = { aimPoints() }
        engine.snapping = prefs.snapping
        // the calipers read tip to tip (the red tips under the legs), in px, cm and inches
        outerJaws = true
        measure = { a, b -> Calipers.reading(kotlin.math.hypot(b.x - a.x, b.y - a.y).toDouble(), mmPerPx()) }
        onReadoutTap = { host.readingTapped() }
        onFoldedTap = { host.foldedTapped() }
        onApparatusHold = { at -> host.apparatusHeld(at) }
        inkColour = penColour(Mode.DOODLE)
        inkWidth = Ui.dp(activity, prefs.strokeWidthDp)
    }

    /**
     * Chained pivots: the pen on their rails draws one smooth compound curve, handed from rail
     * to rail at the meetings. Its lines go into the document the same way as the apparatus's.
     */
    private fun pivotLayer() = PivotLayer(activity).apply {
        pageRect = { viewRect() }
        paperRect = { this@HonePage.paperRect() }
        supplyRect = { host.supply()?.takeIf { it.width > 0 }?.let { rectIn(it) } }
        storageArea = { host.pivotReturn()?.takeIf { it.width > 0 }?.let { rectIn(it) } }
        onInk = { pts -> apparatusStroke(pts) }
        onSay = { s -> say(s) }
        onRefuse = { p, why -> host.wrong(why, at = tipOf(p), cure = meetingBy(p)) }
        // the apparatus is one more pivot: on a wall, between walls, or as a compass
        hostRail = { hostTool.let { if (guests.takes(it)) null else it.engine.chainRail() } }
        hostDot = { hostTool.let { if (guests.takes(it)) null else it.engine.pinDot() } }
        together = { if (::pivots.isInitialized) guests.sync() }
        hostTurned = { hostTool.engine.let { e -> e.dragTarget == dev.voidfemme.hone.core.apparatus.DragTarget.TRIANGLE ||
            pivots.chain.racks && e.mode == dev.voidfemme.hone.core.apparatus.Mode.D && e.isHeld } }
        // the pen on the circle of an apparatus that leads gears turns them, rather than its own arrow
        // the pen is the pivots' there, or, on the cursor, the word's it stands by
        for (t in listOf(apparatus, second)) t.penIsPivots = { at -> leadsUnder(at) || guests.penRides(t, Vec2(at.x / density, at.y / density)) }
        onLines = { parts -> apparatusLines(parts) }
        onNumberTap = { p -> host.speedTapped(p) }
        flickHomeSpeed = prefs.flickHomeSpeed
        onRide = { path -> practice?.note(dev.voidfemme.hone.core.apparatus.tutorial.Event.Ride(path)); followChapter() }
        onChanged = { trials.note(); val at = practice?.at; followChapter(); practice?.let { if (it.at == at && it.letGo(active.engine, chain)) host.chapterChanged() } }
        feel = Feel(activity, this).also { it.volume = prefs.soundVolume / 100f; it.haptics = prefs.haptics }
        onCue = { c -> feel?.cue(c) }
        onRing = { n -> feel?.hum(n) }
        for (t in listOf(apparatus, second)) t.onCue = { c -> feel?.cue(c) }
        hostShowsRail = { hostTool.engine.let { it.visualMode == dev.voidfemme.hone.core.apparatus.Mode.B && it.compass } }
        for (t in listOf(apparatus, second)) t.onFrame = { apparatusMoved(); trials.frame(); followChapter() }
        chain.ringClicks = prefs.snapping
        inkColour = penColour(Mode.DOODLE)
        inkWidth = Ui.dp(activity, prefs.strokeWidthDp)
    }

    /** The apparatus's and the pivots' sounds and vibration. */
    var feel: Feel? = null
        private set

    /** Where the folded chains are kept on the rail, the instruments' px. */
    fun shelfRect(): RectF? = host.shelf()?.takeIf { it.width > 0 && it.visibility == View.VISIBLE }?.let { rectIn(it) }

    /** The selected drawings' lines, where they are on the screen now, in the instruments' dp. */
    fun selectedLines(): List<List<Vec2>> {
        val l = laid ?: return emptyList(); val ids = selectedStrokeIds()
        val o = rectIn(docInk); val d = activity.resources.displayMetrics.density
        return l.strokes.filter { it.id in ids && it.points.size >= 2 && !it.filled }.map { s -> s.points.map { Vec2((it.x + o.left - across) / d, (it.y + o.top - scroll) / d) } }
    }

    /** The experiments with the instruments that are turned on, connected to them. */
    val trials by lazy { Trials(this) }

    /** A linked pivot's speed as typed: a fraction or a decimal (5/3, 1.618, -2), 0.01 to 100. False if it isn't one. */
    fun setSpeed(p: ChainPivot, text: String): Boolean {
        val t = Speed.parse(text) ?: return false
        pivots.typeSpeed(p, t)
        return true
    }

    // ---------- the calipers: reading, exact width, a picture under the legs ----------

    /** The unit a bare typed number is in; the last one used. */
    var caliperUnit = LengthUnit.CM

    /**
     * How long one screen pixel is, mm: on paper (page layout), in the paper's own millimetres;
     * otherwise on the screen itself (its real size, from the display's dots per inch). Always the sheet's own
     * millimetres: zoomed, a line still measures what it did.
     */
    fun mmPerPx(): Double {
        val setup = doc.meta.page
        val k = pageScale()
        if (setup != null && k != null && k > 0) return setup.letterMm / k / zoom
        val dm = activity.resources.displayMetrics
        val dpi = ((dm.xdpi + dm.ydpi) / 2f).takeIf { it in 60f..1200f } ?: dm.densityDpi.toFloat()
        return 25.4 / dpi / zoom
    }

    /** Whether the clipboard holds a picture. Only its description, so the system's "pasted" notice doesn't show for just looking. */
    fun clipboardHasPicture(): Boolean =
        activity.getSystemService(android.content.ClipboardManager::class.java)?.primaryClipDescription?.hasMimeType("image/*") == true

    /** The first picture on the clipboard, or null. */
    private fun clipboardPicture(): android.net.Uri? {
        val clip = activity.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip ?: return null
        for (k in 0 until clip.itemCount) {
            val uri = clip.getItemAt(k).uri ?: continue
            val type = runCatching { activity.contentResolver.getType(uri) }.getOrNull() ?: clip.description.takeIf { it.mimeTypeCount > 0 }?.getMimeType(0)
            if (type?.startsWith("image/") == true) return uri
        }
        return null
    }

    /** Where the picture being chosen goes: just under the calipers' legs (apparatus px), or null. */
    private var pictureUnder: RectF? = null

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
                val (p, x, _) = pg.onPage(box.minX + across, box.minY + scroll)
                // a free block's first line sits 2 letters below its top: its bottom edge goes where the picture's does
                val y = (box.maxY + scroll - pg.breaks.pageTop(p)) / X - 2.0
                doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), x, y, box.width / X + 1.0, layer = newBlockLayer())
                doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y)
            } else {
                val st = flowSettings(0.0)
                val spot = DocWrite.figureSpot(onSheet(box), st.margin * X, st.top, X)
                doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), spot.x, spot.y, spot.width, wrapText = true, layer = newBlockLayer())
            }
        }
    }

    /**
     * The page's drawn lines as the apparatus and the chapters read them: [snapper] and [drawing]
     * in the page's own px, and [points], the places worth aiming at (crossings, loose ends and
     * the middles of circles).
     */
    private class PageLines(val ink: List<InkStroke>, kept: List<Locus> = emptyList()) {
        private val xy by lazy(LazyThreadSafetyMode.NONE) { ink.map { s -> FloatArray(s.points.size * 2).also { a -> s.points.forEachIndexed { i, p -> a[2 * i] = p.x; a[2 * i + 1] = p.y } } } }
        /** Every line in a grid: a while to make on a page with much drawn on it, so only once something is to settle on them, not at each touch of the pen. */
        val snapper by lazy(LazyThreadSafetyMode.NONE) { LineSnapper(xy + kept.map { it.xy() }) }
        val drawing by lazy(LazyThreadSafetyMode.NONE) { Drawing.read(xy) }
        /** As [drawing], with the kept lines: what the ring settles on. The chapters count only ink. */
        val aims by lazy(LazyThreadSafetyMode.NONE) { if (kept.isEmpty()) drawing else Drawing(drawing.circles + kept.filterIsInstance<Locus.Circle>().map { Drawing.Circle(it.c, it.r, 1f) }, drawing.lines, drawing.count) }
        val points by lazy(LazyThreadSafetyMode.NONE) { snapper.places + aims.middles }
    }

    private var pageLines: PageLines? = null
    /** What [pageLines] was last checked against: the layout, and the lines still waiting to join it. */
    private var pageLinesFor: Laid? = null
    private var pageLinesKept: List<KeptLine> = emptyList()
    private var pageLinesMarks: List<dev.voidfemme.hone.core.apparatus.PageMark> = emptyList()
    private var pageLinesWaiting: List<InkStroke> = emptyList()

    /**
     * Drawings and table lines, not handwriting or pictures. A line just drawn waits a moment
     * before it joins the document; it counts from the start, so the ring can go straight to it.
     */
    private fun pageLines(): PageLines? {
        val l = laid ?: return null
        val waiting = if (pending.isEmpty() && awaiting.isEmpty()) emptyList() else (awaiting + pending).filter { it.points.size >= 2 && it.tags[Tags.KIND] == Tags.DOODLE }
        val same = waiting.size == pageLinesWaiting.size && waiting.indices.all { waiting[it] === pageLinesWaiting[it] }
        val kept = keptShown; val pricked = marks.shown; val sameKept = kept === pageLinesKept && pricked == pageLinesMarks
        val before = pageLinesFor
        pageLines?.let { if (before === l && same && sameKept) return it }
        pageLinesFor = l; pageLinesKept = kept; pageLinesMarks = pricked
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
            for (s in waiting) if (s.id !in there) ink += s.withPoints(s.points.map { it.copy(x = it.x + from.left - to.left + across, y = it.y + from.top - to.top + scroll) }, s.tags)
        }
        // writing a word makes a new layout but leaves the drawings where they were: the same lines still do
        val was = pageLines
        if (was != null && kept.isEmpty() && pricked.isEmpty() && sameKept && waiting.isEmpty() && ink.size == was.ink.size && ink.indices.all { ink[it].points === was.ink[it].points }) return was
        return PageLines(ink, kept.map { onPaper(it, l) } + marks.crosses(pricked) { markOnPaper(it, l) }).also { pageLines = it }
    }

    /**
     * Where the ring (its centre at [at], reaching [r], the apparatus layer's px) settles on the
     * page's drawn lines. A crossing wins, then a line's end, then a circle's middle.
     */
    private fun compassSnap(at: android.graphics.PointF, r: Float): LineSnapper.Snap? {
        // a selected circle's centre first: that is where a compass goes
        selectedCentre(at, r)?.let { return it }
        val lines = pageLines() ?: return null
        // the ink is drawn at its page position less the scroll
        val o = rectIn(docInk)
        val x = at.x - o.left + across; val y = at.y - o.top + scroll
        val s = lines.aims.settle(Vec2(x, y), r, lines.snapper.snap(x, y, r)) ?: return null
        return LineSnapper.Snap(s.x - across + o.left, s.y - scroll + o.top, s.kind)
    }

    private var aimPoints: List<Vec2> = emptyList()
    private var aimFrom: List<Vec2>? = null
    private var aimAt = android.graphics.PointF(Float.NaN, Float.NaN)

    /** The places on the page worth aiming at, where they are on the screen now, in the apparatus's dp. */
    private fun aimPoints(): List<Vec2> {
        val from = pageLines()?.points ?: return emptyList()
        val o = rectIn(docInk)
        val dx = o.left - across; val dy = o.top - scroll
        if (from !== aimFrom || aimAt.x != dx || aimAt.y != dy) {
            val d = activity.resources.displayMetrics.density
            aimPoints = from.map { Vec2((it.x + dx) / d, (it.y + dy) / d) }
            aimFrom = from
            aimAt = android.graphics.PointF(dx, dy)
        }
        return aimPoints
    }

    /**
     * The one switch for everything that settles or steps by itself: the ring, the dot, the thin
     * line, the opening and the red tips on what is drawn, the arrow's steps as a finger turns
     * it, and the clicks of a pivot's speed ring. The setting "snapping", kept.
     */
    var snapping: Boolean
        get() = prefs.snapping
        set(on) { set("snapping", if (on) "on" else "off"); host.changed() }

    // ---------- drawn lines as rails (an experiment: [Trial.CURVES]) ----------

    internal val density get() = activity.resources.displayMetrics.density
    internal val inkView get() = docInk
    /** The drawings that move, over it. */
    internal val liveView get() = liveLayer
    internal val zoomNow get() = zoom.toFloat()
    /** Where the ink's own (0, 0) is, in the instruments' dp. */
    internal fun inkCorner(): Vec2 { if (pins.on) return pins.lie.at; val o = rectIn(docInk); return Vec2(o.left - across, o.top - scroll) / density }
    private var strokesOf: PageLines? = null
    private var strokesById: Map<Long, InkStroke> = emptyMap()
    /** Where each heading's band starts and ends, in the ink's px. */
    internal fun headingBands(): List<Pair<Float, Float>> = laid?.strokes.orEmpty().filter { it.tags[Tags.DECO] == dev.voidfemme.hone.core.Deco.BAND }.map { it.points.first().x to it.points.last().x }
    /** The drawings' and tables' lines, by id, in the ink's px. */
    internal fun drawnStrokes(): Map<Long, InkStroke> {
        val l = pageLines() ?: return emptyMap()
        if (l !== strokesOf) { strokesOf = l; strokesById = l.ink.associateBy { it.id } }
        return strokesById
    }
    private var keptAs: Pair<List<KeptLine>, Laid>? = null
    private var keptById: Map<Long, Locus> = emptyMap()
    /** The construction lines shown, by id, in dp from the ink's corner. */
    internal fun keptLines(): Map<Long, Locus> {
        val l = laid ?: return emptyMap(); val k = keptShown
        if (keptAs?.first !== k || keptAs?.second !== l) { keptAs = k to l; keptById = k.associate { it.id to onPaper(it, l).placed(Vec2.Zero, 1 / density) } }
        return keptById
    }

    // ---------- marks pricked with the calipers (an experiment: [Trial.MARKS]) ----------

    internal val marks by lazy { Marks(this) }
    private fun markOnPaper(m: dev.voidfemme.hone.core.apparatus.PageMark, l: Laid): Vec2 = keptCorner(m.page, l) + m.at * l.settings.xHeight.toFloat()
    /** Where [m] is on the page now, the page's px; null while there is no layout. */
    internal fun markPlace(m: dev.voidfemme.hone.core.apparatus.PageMark): Vec2? = laid?.let { markOnPaper(m, it) - Vec2(across, scroll) }
    /** The page's px as the instruments' dp. */
    internal fun onTools(p: Vec2): Vec2 { val o = rectIn(docInk); return Vec2(p.x + o.left, p.y + o.top) / density }
    /** The instruments' dp as a sheet and a place on it, as marks keep it. */
    internal fun offTools(p: Vec2): Pair<Int, Vec2>? {
        val l = laid ?: return null; val o = rectIn(docInk); val q = p * density + Vec2(across - o.left, scroll - o.top)
        val sheet = l.pages?.onPage(q.x.toDouble(), q.y.toDouble())?.first ?: 0
        return sheet to (q - keptCorner(sheet, l)) / l.settings.xHeight.toFloat()
    }
    internal fun changeMarks(to: (List<dev.voidfemme.hone.core.apparatus.PageMark>) -> List<dev.voidfemme.hone.core.apparatus.PageMark>) { val now = to(doc.marks); if (now != doc.marks) edit { doc = doc.copy(marks = now) } }

    // ---------- reading and keeping construction (an experiment: the setting "read-construction") ----------

    /** The kept lines, while the experiment is on and they are shown. */
    val keptShown: List<KeptLine> get() = if (prefs.readConstruction && prefs.showConstruction) doc.kept else emptyList()

    /** The corner kept lines on sheet [page] are placed from, in the document's px. */
    private fun keptCorner(page: Int, l: Laid): Vec2 = l.pages?.let { Vec2(it.sheetLeft.toFloat(), it.breaks.pageTop(page).toFloat()) }
        ?: l.settings.let { Vec2((it.originX + it.margin * it.xHeight).toFloat(), (it.originY + it.top).toFloat()) }

    private fun onPaper(k: KeptLine, l: Laid): Locus { val x = l.settings.xHeight.toFloat(); return k.locus.placed(keptCorner(k.page, l) / x, x) }

    /** A kept line's scale, px to a letter height, and where its corner is on the page now, the page's px. Null while there is no layout. */
    fun keptPlace(k: KeptLine): Pair<Float, Vec2>? { val l = laid ?: return null; return l.settings.xHeight.toFloat() to keptCorner(k.page, l) - Vec2(across, scroll) }

    /** Every line of construction there is to read, where it is now, in the apparatus's dp: the instruments' own, then the kept ones. */
    fun construction(): List<Loci.Found> {
        if (!prefs.readConstruction) return emptyList()
        val host = hostTool; val out = ArrayList<Loci.Found>()
        for (t in tools) for (f in Loci.of(t.engine, if (t === host) pivots.chain else dev.voidfemme.hone.core.apparatus.PivotChain()))
            out += if (t === second && (f.key == "legs" || f.key == "apparatus")) f.copy(key = "second ${f.key}", name = "${f.name}, second apparatus") else f
        val l = laid ?: return out
        val o = rectIn(docInk); val d = activity.resources.displayMetrics.density
        for (k in keptShown) out += Loci.Found("kept ${k.id}", "construction line", onPaper(k, l).placed(Vec2(o.left - across, o.top - scroll), 1 / d))
        return out
    }

    /** The line being read ([Loci.Found.key]), or null. */
    var readKey: String? = null
        set(v) { if (v != field) { field = v; stateChanged() } }
    /** The line being read, as it is now; null when none is, or it has gone. */
    fun read(): Loci.Found? = readKey?.let { k -> construction().firstOrNull { it.key == k } }
    /** The kept line being read, if that is what it is. */
    fun readKept(): KeptLine? = readKey?.removePrefix("kept ")?.toLongOrNull()?.let { id -> doc.kept.firstOrNull { it.id == id } }

    /** The line of construction nearest ([x], [y]), the page's px, within [reach] dp of it. */
    fun constructionAt(x: Float, y: Float, reach: Float = 14f): Loci.Found? {
        val o = rectIn(wordLayer); val d = activity.resources.displayMetrics.density; val p = Vec2((x + o.left) / d, (y + o.top) / d)
        return construction().map { it to it.locus.distance(p) }.filter { it.second <= reach }.minByOrNull { it.second }?.first
    }

    /** What is read stays with the page as a line of construction: nothing is drawn. */
    fun keepRead() {
        val f = read() ?: return
        val l = laid ?: return
        if (f.key.startsWith("kept ")) return
        val o = rectIn(docInk); val d = activity.resources.displayMetrics.density; val x = l.settings.xHeight.toFloat()
        val px = f.locus.placed(Vec2((across - o.left) / d, (scroll - o.top) / d), d)
        val page = l.pages?.onPage(px.anchor.x.toDouble(), px.anchor.y.toDouble())?.first ?: 0
        val k = KeptLine(Doc.newId(), page, px.placed(keptCorner(page, l) * -1f, 1 / x))
        val before = doc
        edit { doc = doc.copy(kept = doc.kept + k) }
        if (doc === before) return
        if (!prefs.showConstruction) set("show-construction", "on")
        readKey = "kept ${k.id}"
    }

    /** What is read, drawn in ink exactly, as far as the page goes. One undo takes it back. */
    fun inkRead() {
        val f = read() ?: return
        val r = rectIn(penFrame); val d = activity.resources.displayMetrics.density
        val parts = dev.voidfemme.hone.core.apparatus.PageCut.cut(f.locus.points(1.5f, 0.02), r.left / d, r.top / d, r.right / d, r.bottom / d, PivotLayer.PIECE)
        if (parts.isEmpty()) return host.wrong("None of it is on the page as it stands.")
        apparatusLines(parts.map { p -> p.map { android.graphics.PointF(it.x * d, it.y * d) } })
    }

    /** The kept circle being read given another radius, or the line another length (from the end it began at). False when [text] isn't a length, or it has neither. */
    fun resizeRead(text: String): Boolean {
        val k = readKept() ?: return false
        val l = laid ?: return false
        val v = (Calipers.toPx(Calipers.parse(text, caliperUnit) ?: return false, mmPerPx()) / l.settings.xHeight).toFloat()
        val now = when (val s = k.locus) {
            is Locus.Circle -> s.copy(r = v)
            is Locus.Line -> s.copy(b = s.a + (s.b - s.a).normalized() * v)
            else -> return false
        }
        edit { doc = doc.copy(kept = doc.kept.map { if (it.id == k.id) it.copy(locus = now) else it }) }
        return true
    }

    fun removeRead() { val k = readKept() ?: return; edit { doc = doc.copy(kept = doc.kept.filter { it.id != k.id }) }; readKey = null }
    fun removeAllKept() { if (doc.kept.isNotEmpty()) edit { doc = doc.copy(kept = emptyList()) } }

    // ---------- construction chapters ----------

    /** The construction being followed on this document ([startChapter]), or null. */
    var chapter: Construction? = null
        private set

    /**
     * Begins construction [id] (one of [Construction.all] or [Construction.reckoning]) on the document that is open, or picks
     * it up where it was left if it was last done on this document. Begun fresh, what is already
     * drawn here is set aside: only new lines count. Ends when another document opens.
     */
    fun startChapter(id: String): Construction? {
        if (loading != null) return null
        val lesson = (Construction.all + Construction.reckoning).firstOrNull { it.id == id } ?: return null
        practice = null
        chapter = Construction(this, prefs, lesson, doc.id)
        followChapter()
        host.chapterChanged()
        return chapter
    }

    fun endChapter() {
        if (chapter == null) return
        chapter = null
        host.chapterChanged()
    }

    private fun followChapter() {
        practice?.let { if (it.poll(active.engine, pivots.chain)) host.chapterChanged() }
        val c = chapter ?: return
        if (loading == null && c.poll(active.engine, pivots.chain)) host.chapterChanged()
    }

    /** The practice lesson with the instruments that is on ([startPractice]), or null. */
    var practice: LessonRun? = null
        private set

    /** Begins practice lesson [id] (one of [LessonRun.all]) at its first step not done yet. */
    fun startPractice(id: String): LessonRun? {
        val lesson = LessonRun.all.firstOrNull { it.id == id } ?: return null
        chapter = null
        practice = LessonRun(this, prefs, lesson)
        host.chapterChanged()
        return practice
    }

    fun endPractice() { if (practice != null) { practice = null; host.chapterChanged() } }

    /** The lines drawn on the page, by id; null while it is being laid out. */
    internal fun drawnIds(): Set<Long>? = pageLines()?.ink?.mapTo(HashSet()) { it.id }

    private var drawnShapes = Drawing.NONE
    private var drawnFrom: List<InkStroke>? = null
    private var drawnWithout: Set<Long> = emptySet()
    private var drawnAt = android.graphics.PointF(Float.NaN, Float.NaN)

    /** The circles and straight lines on the page, where they are on the screen now, in the apparatus's dp; without the lines in [aside]. Null while it is being laid out. */
    internal fun drawnShapes(aside: Set<Long>): Drawing? {
        val lines = pageLines() ?: return null
        val o = rectIn(docInk)
        val dx = o.left - across; val dy = o.top - scroll
        if (lines.ink !== drawnFrom || aside != drawnWithout || drawnAt.x != dx || drawnAt.y != dy) {
            val page = if (aside.isEmpty()) lines.drawing else PageLines(lines.ink.filter { it.id !in aside }).drawing
            drawnShapes = page.moved(dx, dy, 1f / activity.resources.displayMetrics.density)
            drawnFrom = lines.ink
            drawnWithout = aside
            drawnAt = android.graphics.PointF(dx, dy)
        }
        return drawnShapes
    }

    private var caliperLinesFor: Laid? = null
    private var caliperKept: List<KeptLine> = emptyList()
    private var caliperMarks: List<dev.voidfemme.hone.core.apparatus.PageMark> = emptyList()
    private var caliperPicked: Set<String> = emptySet()
    private var caliperLines: dev.voidfemme.hone.core.apparatus.LineSnapper? = null
    private var caliperCurves: List<dev.voidfemme.hone.core.apparatus.CurveGuide> = emptyList()

    /**
     * What the calipers can settle on: drawings, table lines and pictures' edges, and whatever is
     * selected (handwriting too), with the guides of its curves. Read again only when the layout
     * or the selection changes; while a selection is being dragged there is nothing to settle on.
     */
    fun caliperTargets(): dev.voidfemme.hone.core.apparatus.CaliperTargets? {
        val l = laid ?: return null
        if (dragOffset != null) return null
        val picked = wordLayer.selected
        val kept = keptShown; val pricked = marks.shown
        if (caliperMarks != pricked || caliperLinesFor !== l || caliperPicked != picked || caliperKept !== kept) {
            caliperKept = kept; caliperMarks = pricked
            caliperLinesFor = l
            caliperPicked = picked.toSet()
            val ids = if (picked.isEmpty()) emptySet() else selectedStrokeIds()
            val lines = ArrayList<FloatArray>()
            val curves = ArrayList<FloatArray>()
            for (s in l.strokes) {
                if (s.points.size < 2 || s.filled) continue
                val kind = s.tags[Tags.KIND]
                val mine = s.id in ids
                if (!mine && kind != Tags.DOODLE && kind != Tags.TABLE && kind != Tags.PICTURE) continue
                val xy = FloatArray(s.points.size * 2)
                s.points.forEachIndexed { i, p -> xy[2 * i] = p.x; xy[2 * i + 1] = p.y }
                // a picture's four edges are lines of their own, so its corners count as crossings
                if (kind == Tags.PICTURE) for (k in 0 until s.points.size - 1) lines += xy.copyOfRange(2 * k, 2 * k + 4) else lines += xy
                if (mine) curves += xy
            }
            kept.mapTo(lines) { onPaper(it, l).xy() }
            marks.crosses(pricked) { markOnPaper(it, l) }.mapTo(lines) { it.xy() }
            caliperLines = dev.voidfemme.hone.core.apparatus.LineSnapper(lines)
            caliperCurves = dev.voidfemme.hone.core.apparatus.CurveGuide.of(curves)
        }
        val lines = caliperLines ?: return null
        val o = rectIn(docInk)
        return dev.voidfemme.hone.core.apparatus.CaliperTargets(lines, caliperCurves, o.left - across, o.top - scroll, activity.resources.displayMetrics.density)
    }

    /** The centre of a selected circle or closed shape within [r] of [at] (the apparatus layer's px), for the ring to settle on. */
    private fun selectedCentre(at: android.graphics.PointF, r: Float): dev.voidfemme.hone.core.apparatus.LineSnapper.Snap? {
        if (wordLayer.selected.isEmpty()) return null
        val d = activity.resources.displayMetrics.density
        val near = caliperTargets()?.centreNear(dev.voidfemme.hone.core.apparatus.Vec2(at.x / d, at.y / d), r / d) ?: return null
        return dev.voidfemme.hone.core.apparatus.LineSnapper.Snap(near.x * d, near.y * d, dev.voidfemme.hone.core.apparatus.LineSnapper.SnapKind.CROSSING)
    }

    /** A line of linked pivots, in the parts of it that are on the page: they go in as one drawing, one undo. */
    private fun apparatusLines(parts: List<List<android.graphics.PointF>>) {
        if (parts.isNotEmpty()) onStroke(apparatusInk(parts[0]), forceDoodle = true, more = parts.drop(1).map { apparatusInk(it) })
        trials.drew = true
    }

    /** A line drawn with the apparatus: it joins the document as a drawing. */
    private fun apparatusStroke(pts: List<android.graphics.PointF>) { onStroke(apparatusInk(pts), forceDoodle = true); trials.drew = true }

    private fun apparatusInk(pts: List<android.graphics.PointF>): InkStroke {
        val r = rectIn(penFrame)
        val times = apparatus.stampsFor(pts.size)
        val points = pts.mapIndexed { i, p -> dev.voidfemme.ink.InkPoint(p.x - r.left, p.y - r.top, 0.6f, 0f, 0f, times[i]) }
        return InkStroke(dev.voidfemme.hone.core.PackedPoints.of(points), penColour(Mode.DOODLE), Ui.dp(activity, prefs.strokeWidthDp))
    }

    /** The calipers' width now, in the last unit used ([caliperUnit]); empty while they are not open. */
    fun caliperWidth(): String = active.caliperWidth()?.let { Calipers.format(it.toDouble(), caliperUnit, mmPerPx()) } ?: ""
    fun caliperLength(px: Float): String = Calipers.format(px.toDouble(), caliperUnit, mmPerPx())

    /** Sets the calipers' width: "5 cm", "2 in", "300 px", or a number in the last unit used. False if it isn't a length. */
    fun setCaliperWidth(text: String): Boolean {
        val l = Calipers.parse(text, caliperUnit) ?: return false
        caliperUnit = l.unit
        openCalipers(l)
        return true
    }
    private fun openCalipers(l: Calipers.Length) {
        val want = Calipers.toPx(l, mmPerPx()).toFloat()
        val got = active.setCaliperWidth(want)
        when {
            got < want - 1f && got > 0f -> say("Only " + Calipers.format(got.toDouble(), l.unit, mmPerPx()) + " fits here")
            got > want + 1f -> say("The calipers are " + Calipers.format(got.toDouble(), l.unit, mmPerPx()) + " wide closed")
        }
        practice?.note(dev.voidfemme.hone.core.apparatus.tutorial.Event.WidthTyped(got / activity.resources.displayMetrics.density))
    }

    /** Whether the calipers are open with nothing on a wall, so a picture can go under them. */
    fun canPutUnderLegs(): Boolean = active.underLegs() != null

    /** The clipboard's picture under the calipers' legs. */
    fun pasteUnderLegs() {
        val legs = active.underLegs() ?: return
        clipboardPicture()?.let { addPicture(it, legs) } ?: host.end("There's no picture to paste")
    }

    /** Choose a picture to go under the calipers' legs. */
    fun pickUnderLegs() { pictureUnder = active.underLegs() ?: return; pickPicture() }

    /** The apparatus last touched folded away, wherever it is. */
    fun foldAway() = active.foldAway()

    // ======================================================================
    // what's on screen
    // ======================================================================

    /** The paragraph the cursor is in (or the last one), or null for an empty document. */
    private fun cursorParagraph(): Int? {
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        return (c?.let { doc.position(anchorOf(it))?.first }) ?: doc.paragraphs.lastIndex.takeIf { it >= 0 }
    }

    /** The cursor's paragraph one level in ([delta] 1) or out (-1). */
    fun indentParagraph(delta: Int) {
        putInWriting()
        Perf.input("indent", "by" to delta)
        val p = cursorParagraph() ?: return host.end("Nothing to indent yet")
        val before = doc.paragraphs[p].indent
        val after = (before + delta).coerceIn(0, MAX_INDENT)
        if (after == before) return host.end(if (delta > 0) "Indented as far as it goes" else "Already at the margin", delta)
        edit { doc = doc.withIndent(p, delta) }
        say(if (after == 0) "At the margin" else "Indented $after level${if (after == 1) "" else "s"}")
    }

    /**
     * Backspace / Delete around the cursor: the word or drawing behind or ahead of it. At the
     * start of a paragraph, behind takes away an empty line above it, or joins it onto the
     * paragraph before; at its end, ahead does the same with the next one. With no cursor,
     * behind works back from the end of the writing.
     */
    fun deleteAtCaret(behind: Boolean) {
        putInWriting()
        Perf.input(if (behind) "delete_behind" else "delete_ahead")
        if (deleteTyped(behind)) return
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
        if (c == null) {
            if (!behind) return host.end("Nothing ahead: the cursor is at the end", 1, Spot.cursor(this))
            if (returns > 0) { returns--; say("One ↵ taken away"); stateChanged(); display(); return }
            val last = doc.paragraphs.lastOrNull()?.items?.lastOrNull() ?: return host.end("Nothing to delete", -1, Spot.cursor(this))
            edit { doc = doc.remove(setOf(last.id)) }
            return
        }
        // in a table's cell: only that cell's words (never the table itself)
        doc.tableOf(anchorOf(c))?.let { t ->
            if (c is Where.InCell) return host.end("The cell is empty", if (behind) -1 else 1, Spot.cursor(this))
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
            stateChanged(); display()
            return
        }
        // at a paragraph's edge: the line break itself
        val q = if (behind) p else p + 1
        val para = doc.paragraphs.getOrNull(q) ?: return host.end(if (behind) "Nothing behind: the start of the document" else "Nothing ahead: the end of the document", if (behind) -1 else 1, Spot.cursor(this))
        if (q == 0) return host.end("Nothing behind: the start of the document", -1, Spot.cursor(this))
        if (para.blank > 0) edit { doc = doc.addBlank(para.items.first().id, -1) }
        else edit { doc = doc.joinWithPrevious(q) }
        say(if (para.blank > 0) "An empty line taken away" else "Joined onto the line above")
    }

    /**
     * The paragraphs of [ids] made into a bulleted or numbered list (their
     * marker written in your hand), or, if they all are one already, taken out of it. A
     * paragraph that has the other kind of marker changes to this one.
     */
    fun setList(ids: Set<Long>, kind: Lists.Kind) {
        val idxs = ids.mapNotNull { doc.position(it)?.first }.toSortedSet().toList()
        if (idxs.isEmpty()) return
        Perf.input("format", "what" to "list_$kind")
        val had = idxs.associateWith { Lists.markerOf(doc.paragraphs[it]) }
        val allOn = had.values.all { it?.second?.kind == kind }
        if (allOn) {
            val drop = had.values.mapNotNull { it?.first?.id }.toSet()
            edit { doc = doc.remove(drop) }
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
        }
    }

    /** The box that begins paragraph [p], in all its pieces; empty when it isn't a check box item. */
    private fun checkOf(p: Paragraph): List<DocItem> = doc.todos().firstOrNull { t -> p.items.any { it.id == t.box.id } }
        ?.let { t -> p.items.take(p.items.indexOfFirst { it.id == t.box.id } + 1) }.orEmpty()
    fun hasChecks(ids: Set<Long>): Boolean { val ps = doc.paragraphsOf(ids); return ps.isNotEmpty() && ps.all { checkOf(it).isNotEmpty() } }

    /** The paragraphs of [ids] begin with a box to tick, or, when all of them do, no longer do. With none, an item begins at the cursor. */
    fun setChecks(ids: Set<Long>) {
        if (ids.isEmpty()) { typeIn("[]", null, quiet = true); return }
        val ps = doc.paragraphsOf(ids)
        if (hasChecks(ids)) { val drop = ps.flatMap { checkOf(it) }.mapTo(HashSet()) { it.id }; return edit { doc = doc.remove(drop) } }
        val plan = ps.filter { checkOf(it).isEmpty() && it.items.isNotEmpty() }.map { it.items.first().id to Lists.markerOf(it)?.first?.id }
        val (xh, slant, color, width) = typeStyle()
        engine.run({ plan.map { engine.type("[]", xh, slant, color, width) } }, name = "engine.check_boxes") { r ->
            val made = r.getOrNull() ?: return@run
            made.firstOrNull { it.missing.isNotEmpty() }?.let { return@run host.lettersMissing(it.missing) }
            edit {
                plan.forEachIndexed { k, (first, marker) ->
                    val size = (doc.find(first) as? DocWord)?.size ?: 1.0
                    val box = made[k].words.map { it.copy(size = size) }
                    doc = if (marker != null) doc.replace(setOf(marker), box) else doc.insert(Where.Before(first), box)
                }
            }
        }
    }

    private fun makeCanvas(index: Int) {
        canvas?.release()
        penFrame.removeAllViews()
        val c = InkCanvas.backends[index.coerceIn(0, InkCanvas.backends.lastIndex)].second(activity)
        c.view.setBackgroundColor(Color.TRANSPARENT)   // the paper shows through
        c.color = penColour(mode)
        c.strokeWidth = Ui.dp(activity, prefs.strokeWidthDp)
        c.drawWithFinger = false
        c.listener = InkListener { s -> onStroke(s); practice?.note(dev.voidfemme.hone.core.apparatus.tutorial.Event.PageStroke); followChapter(); host.strokeDone() }
        penFrame.addView(c.view, FrameLayout.LayoutParams(-1, -1))
        canvas = c
        // the tablet turned: the page is laid out for its new width at once
        c.view.addOnLayoutChangeListener { _, l, _, r, _, wasL, _, wasR, _ -> if (wasR > wasL && r - l != wasR - wasL) display() }
        c.view.post { display() }
    }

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
    /** One letter of the page's writing on screen, px. */
    val letterPx: Float get() = docXf()
    private fun docXf(): Float = (pageScale() ?: Ui.dp(activity, prefs.docXhDp).toDouble()).toFloat() * zoom
    /** The drawings as they are at this zoom and this size of writing ([fitted]). */
    private fun fit(d: Doc): Doc = d.fitted(docXf().toDouble(), d.meta.page?.letterMm ?: Ui.dp(activity, prefs.docXhDp).toDouble(), prefs.docMargin.toDouble(), prefs.docMargin + FlowSettings(0.0).topExtra)

    /** Page layout: px a letter, so the paper fits the screen's width with a strip of desk either side; null when it flows. */
    private fun pageScale(width: Double? = canvas?.view?.width?.toDouble()): Double? {
        val p = doc.meta.page ?: return null
        val w = width?.takeIf { it > 0 } ?: return Ui.dp(activity, prefs.docXhDp).toDouble()
        return maxOf(1.0, (w - 2 * deskPx()) / p.widthXh)
    }

    private fun deskPx() = Ui.dp(activity, 10f).toDouble()

    /** The margin for marks is on this page. Paper has none: there a sign stands where it was written. */
    private val marginShown get() = prefs.marksMargin && doc.meta.page == null

    private fun flowSettings(width: Double) = FlowSettings(
        // a fixed text width: lines wrap at it, whatever the screen's width
        width = if (doc.meta.page != null) width * zoom else prefs.docColumn.takeIf { it > 0f }?.let { minOf(width * zoom, (it + 2 * prefs.docMargin + if (marginShown) MarginMarks.STRIP else 0.0) * docXf().toDouble()) } ?: (width * zoom),
        xHeight = (pageScale(width.takeIf { it > 0 } ?: canvas?.view?.width?.toDouble()) ?: Ui.dp(activity, prefs.docXhDp).toDouble()) * zoom,
        lineSpacing = prefs.docLineSpacing.toDouble(),
        margin = prefs.docMargin.toDouble(),
        paragraphGap = prefs.docParagraphGap.toDouble(),
        indent = prefs.docIndent.toDouble(),
        grid = if (prefs.gridMode) gridCell() else null,
        strip = if (marginShown) MarginMarks.STRIP else 0.0,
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
        for (s in awaiting) boxOf(s)?.let { b -> written[s.id] = onSheet(b) }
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
    private var shownAcross = 0f
    private var shownDoc: String? = null

    /**
     * How far to scroll so a new layout doesn't move what you're looking at: the nearest
     * word above where you're working (ink still waiting, else the caret, else a third of
     * the way down) stays where it was on screen. 0 when nothing on
     * screen above that point is in both layouts, or when the page is jumping anyway. What a list
     * gathered comes and goes by itself, so nothing is held to it.
     */
    private fun anchorShift(old: Laid, new: Laid, h: Float): Float {
        if (kotlin.math.abs(scroll - shownScroll) > h / 2) return 0f
        val ref = listHeld(old, new, h) ?: waitingTop() ?: wordLayer.caret?.top ?: (h / 3f)
        val refDoc = (ref + shownScroll).toDouble()
        val top = shownScroll.toDouble()
        val cands = old.flow.placed.filter { it.key !in old.gathered && it.box.maxY <= refDoc + 1.0 && it.box.maxY >= top && it.box.height > 0.0 }
            .sortedByDescending { it.box.maxY }.take(24)
        if (cands.isEmpty()) return 0f
        val now = HashMap<String, Box>(cands.size * 2)
        val want = cands.mapTo(HashSet()) { it.key }
        for (p in new.flow.placed) if (p.key in want) now[p.key] = p.box
        for (p in cands) {
            val q = now[p.key] ?: continue
            val wasOnScreen = (p.box.minY - top).toFloat()
            return (q.minY.toFloat() - wasOnScreen) - shownScroll
        }
        return 0f
    }

    /**
     * What stays put for a gathered list, down to where it is on screen: while one is being made or its choices are
     * out, what you pointed at, wherever the caret is; when one fills by itself, its sentence. Null: neither is so.
     */
    private fun listHeld(old: Laid, new: Laid, h: Float): Float? {
        fun low(id: Long): Float? {
            val key = (old.doc.find(id) as? DocWord)?.group?.key ?: return null
            val b = old.flow.placed.firstOrNull { it.key == key }?.box ?: return null
            return (b.maxY - shownScroll).toFloat().takeIf { it > 0f && b.minY - shownScroll < h }
        }
        (openGather ?: gatherNear)?.let(::low)?.let { return it }
        return if (old.doc !== new.doc || old.gatheredAt == new.gatheredAt || waitingTop() != null) null else new.doc.gathers().firstNotNullOfOrNull { low(it.id) }
    }
    /** A page with lists was just opened: where it is to be once they are filled, and where it is till then ([openedShown]). A scroll of yours ends it. */
    private var openedTo: Float? = null
    private var openedShown: Float? = null

    /** The top of ink still waiting on screen (being written, held, or just put in); null if none. */
    private fun waitingTop(): Float? {
        var top = Float.POSITIVE_INFINITY
        fun look(ss: List<InkStroke>) { for (st in ss) for (pt in st.points) if (pt.y < top) top = pt.y }
        look(pending); for (h in held) look(h); look(awaiting)
        return top.takeIf { it.isFinite() }
    }

    /** The page scrolled by [d] px: ink still waiting on screen goes with it (up the screen for a positive [d]). */
    private fun slideWaitingInk(d: Float, dx: Float) {
        if (d == 0f && dx == 0f) return
        if (pending.isEmpty() && held.isEmpty() && awaiting.isEmpty()) return
        val moved = shiftedInk(pending, -d, -dx); pending.clear(); pending.addAll(moved)
        for (i in held.indices) { val m = shiftedInk(held[i], -d, -dx); held[i].clear(); held[i].addAll(m) }
        awaiting = shiftedInk(awaiting, -d, -dx)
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
        /** What the gathered lists' things do, and which finding they were filled from. */
        val gathered: Map<String, Gathering.Spot> = emptyMap(), val gatheredAt: Int = 0,
        /** Boxes ticked (or, false, dropped) in tables and free blocks, whose ticks aren't in the ink. */
        val ticks: List<Pair<RectF, Boolean>> = emptyList(),
        /** The strokes that are drawings. */
        val drawn: Set<Long> = emptySet(),
        /** Its live drawings and what lies over them, for [liveLayer], and the strokes that takes out of the painted ink. */
        val live: List<LiveLayer.Entry> = emptyList(), val liveInk: Set<Long> = emptySet(),
    ) {
        /** How far right anything on the page reaches, px. */
        val right: Float by lazy { (flow.placed.maxOfOrNull { it.box.maxX } ?: 0.0).toFloat() }
        /** How wide the page is with all that is on it, for a sheet [sheet] px wide: the sheet, or past it to the furthest drawing and a little room. */
        fun extent(sheet: Float): Float = if (right <= sheet + 1f) sheet else right + (0.6 * settings.xHeight).toFloat()
    }

    private var laid: Laid? = null
    /** A document waiting for the place to save its PDF. */
    private var pdfToSave: Doc? = null
    private var pdfPoses: (DocFigure, Live) -> Pose = { _, _ -> Pose() }
    /** The document's ink, painted once and slid on scroll (the canvas only has ink in motion). */
    private lateinit var docInk: DocInkView
    private lateinit var liveLayer: LiveLayer
    private var laidOnLayer: Laid? = null
    /** The layout the ruled lines were last worked out for. */
    private var ruledFor: Laid? = null
    /** Ink just added to the document, kept on the canvas where you wrote it until the layer shows it. */
    private var awaiting: List<InkStroke> = emptyList()
    private var awaitingUntil = 0
    /** A selection being dragged, drawn on the canvas where it is now. */
    private var dragging: List<InkStroke> = emptyList()
    private var displayPosted = false
    /** The scroll the apparatus last saw, so its guides go along when the page scrolls. */
    private var apparatusScroll = 0f
    private var apparatusAcross = 0f

    private fun display() {
        if (displayPosted) return
        // laying the page out can take longer than a frame: not in the middle of a line
        if (penFirst.busy) return penFirst.run(DISPLAY) { display() }
        displayPosted = true
        penFrame.postOnAnimation {
            displayPosted = false
            if (penFirst.busy) return@postOnAnimation display()
            Perf.span("display", burst = true) { span -> displayNow(span) }
        }
    }

    /** Words went in as the pen lifted: the line it drew is sorted by where they are now, so that has to be known first. */
    private fun layOutAtLift() { if (penLifting && laid?.doc !== doc) displayNow(null) }
    private var penLifting = false

    /** Every touch, from the window, before anything gets it, and [penSaw] after: whether the pen is drawing. */
    fun penSees(e: MotionEvent) {
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) heldBefore = tools.filter { it.inHand }
        val pen = (0 until e.pointerCount).firstOrNull { PalmGuard.isPen(e, it) } ?: return
        val now = SystemClock.uptimeMillis()
        Perf.penTouch(now - e.eventTime)
        penFirst.moved()
        val a = e.actionMasked
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL || a == MotionEvent.ACTION_POINTER_UP && e.actionIndex == pen) {
            Perf.penUp()
            penLifting = true
            try { penFirst.up() } finally { penLifting = false }
        }
    }
    private var heldBefore: List<ApparatusLayer> = emptyList()
    fun penSaw(e: MotionEvent) {
        val a = e.actionMasked
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) tools.firstOrNull { it.inHand && it !in heldBefore }?.let { touched = it }
        if (a != MotionEvent.ACTION_DOWN && a != MotionEvent.ACTION_POINTER_DOWN || !PalmGuard.isPen(e, e.actionIndex)) return
        gatherNear = null
        // writing, drawing, rubbing out, or holding an instrument. Dragging words or the cursor is laid out as it goes
        if (penFrame.inking || rub != null || tools.any { it.inHand } || pivots.inHand) { penFirst.down(); Perf.penDown() }
    }

    /** Just the ink waiting to join, on top of what's shown: no layout. */
    private fun drawPending() {
        Perf.span("draw_pending", burst = true) { canvas?.setStrokes(awaiting + dragging + heldInk() + pending + extraOnScreen()) }
    }

    private fun displayNow(span: Perf.Span?) {
        // the page holds still under the eraser
        if (rub != null) return
        if (pivots.chain.tracks != null && !pins.on) pivots.tracksMoved()
        val c = canvas ?: return
        val width = c.view.width.takeIf { it > 0 }?.toDouble() ?: return
        // the tablet turned: a page that fitted the width fits the new one
        val turned = laidWidth > 0f && laidWidth != width.toFloat() && zoomScale == 1f && laid?.let { kotlin.math.abs(zoom / fitting(it, laidWidth) - 1f) < 0.005f } == true
        laidWidth = width.toFloat()
        val r = cleaned
        val useClean = showClean && !peeking && r != null
        val settings = flowSettings(width)
        if (loading == null) doc = fit(doc)   // zoomed, the drawings go with the sheet; when the writing changes size, they stay
        val faded = rewriting?.let { ids -> doc.words.filter { it.id in ids }.flatMapTo(HashSet()) { w -> w.group.strokes.map { it.id } } }.orEmpty()
        val prevLaid = laid
        var l = laid
        if (l == null || l.doc !== doc || l.cleaned !== r || l.useClean != useClean || l.settings != settings ||
            l.faded != faded || l.gatheredAt != gathering.version || l.theme !== Ui.theme || l.letters != wordLayer.showLetters) {
            l = Perf.part("layout") { layOut(settings, r, useClean, faded) }
            laid = l
            span?.put("relayout", 1)
            // undone, erased or moved: a chapter reads what is on the page now
            if (chapter != null) handler.post { followChapter() }
        }
        // a drawing or picture that lands in the flow (old documents, pasted, pictures) is pinned where it is shown,
        // every time the page is shown, so it never moves with the text; only "In the line" ones stay in it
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
        // just opened: before it is first shown, as near as takes in the whole width, and where you were if you came back to it
        if (opening && loading == null && l.doc === doc) {
            opening = false
            val fit = fitting
            backTo?.let { scroll = it * fit }; backTo = null
            openedTo = scroll.takeIf { doc.gathers().isNotEmpty() }; openedShown = null
            if (fit != zoom) { zoom = fit; zoomJust = true; display(); return }
        } else if (turned) {
            val fit = fitting
            if (kotlin.math.abs(fit / zoom - 1f) > 0.001f) { scroll *= fit / zoom; across = 0f; zoom = fit; zoomJust = true; display(); return }
        }
        docHeight = l.flow.height.toFloat()
        val h = c.view.height.toFloat()
        // opened by a link to a spot: that spot a third of the way down, from the layout you will see
        var jumped = false
        revealWord?.let { id ->
            val ready = loading == null && l.doc === doc && (revealForce || !showClean || peeking || cleanedFor === doc)
            if (ready) {
                revealWord = null; revealForce = false
                val w = keyOf(id)
                val p = w?.let { k -> l.flow.placed.firstOrNull { it.key == k } }
                if (p != null) { scroll = maxOf(0f, p.box.minY.toFloat() - h / 3f); inSight(p.box.minX.toFloat() - across, p.box.maxX.toFloat() - across); jumped = true } else if (w == null) host.failed("That spot isn't there any more")
            }
        }
        // The page never moves by itself. A new layout (a word going in, the tidy-up arriving,
        // a new size of writing) keeps the writing above where you're working where it was on
        // screen, and the end of the document can't pull the page up: only you move it.
        val sameDoc = prevLaid != null && prevLaid.doc.id == l.doc.id && shownDoc == l.doc.id
        val zoomed = zoomJust; zoomJust = false
        val open = openedTo.takeIf { sameDoc && !jumped && (openedShown == null || openedShown == scroll) }
        if (open == null && sameDoc) openedTo = null
        val filled = open != null && l.gathered.isNotEmpty()
        val anchor = if (filled) { openedTo = null; open!! - scroll } else if (sameDoc && !jumped && !zoomed && prevLaid !== l) anchorShift(prevLaid!!, l, h) else 0f
        scroll += anchor
        if (sameDoc && prevLaid?.gatheredAt != l.gatheredAt) gatherNear = null   // the list just made is filled
        val shown = if (zoomed) scroll else shownScroll + anchor
        scroll = scroll.coerceIn(0f, maxOf(0f, docHeight - h * 0.5f, minOf(scroll, maxOf(shown, slidTo)))); slidTo = 0f
        // ink still waiting on screen moves with the page when it scrolls, so it goes in where you wrote it
        val (least, most) = sideways(l, width.toFloat())
        across = across.coerceIn(least, most)
        if (sameDoc) slideWaitingInk(scroll - shown, if (zoomed) 0f else across - shownAcross)
        shownScroll = scroll; shownAcross = across; shownZoom = zoom; carryOver()
        openedShown = scroll
        shownDoc = l.doc.id
        paper.scroll = scroll; paper.across = across

        // the document's ink is a painted layer: a new layout paints it again, a scroll just slides it
        val drag = dragOffset
        val dragged = if (drag != null) (movingTable?.let { tableStrokeIds(it) } ?: selectedStrokeIds()) else emptySet()
        if (laidOnLayer !== l) {
            val before = laidOnLayer
            laidOnLayer = l
            val moves = Perf.part("motion") { movesFor(before, l, anchor) }
            if (moves.isNotEmpty()) span?.put("gliding", moves.size)
            liveLayer.bloom(docInk.waiting, l.live, zoom)
            val g = docInk.setContent(l.strokes, l.tops, l.bottoms, l.faded, dragged + l.liveInk, moves, zoom = zoom, across = l.extent(width.toFloat() * zoom), drawn = l.drawn)
            if (awaitingUntil == Int.MAX_VALUE) awaitingUntil = g
        } else {
            docInk.setHidden(dragged + l.liveInk)
            docInk.setGone(emptyMap())   // a rub that came to nothing
            // nothing new to wait for
            if (awaitingUntil == Int.MAX_VALUE) { awaiting = emptyList(); awaitingUntil = 0 }
        }
        docInk.setScroll(scroll, across)
        liveLayer.entries = l.live; liveLayer.hidden = dragged; liveLayer.gone = emptyMap(); liveLayer.cut = emptyMap(); liveLayer.setScroll(scroll, across)
        pins.follow()
        if (pins.on && prevLaid !== l) pivots.tracksMoved()   // the lines on it may be others
        refreshTables(l)
        docInk.sheets = l.sheets
        docInk.frameMark = l.pages?.let { pg ->
            val at = caret?.let { anchorOf(it) } ?: selectedItems().firstOrNull()?.id
            at?.let { doc.frameOf(it) }?.let { pg.frames[it.id] }?.let { b -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) }
        }
        docInk.marginRule = if (l.settings.strip > 0) l.settings.rule.toFloat() else null
        val squares = l.settings.grid != null && prefs.gridSquares
        if ((prefs.ruled || squares) && l.pages == null) {
            if (ruledFor !== l) {
                ruledFor = l
                val g = l.settings.grid.takeIf { squares }
                docInk.ruled = DocInkView.RuledLines(l.flow.baselines.map { it.toFloat() }, l.flow.lineHeight.toFloat(),
                    cell = ((g ?: 0.0) * l.settings.xHeight).toFloat(), left = l.settings.start.toFloat())
            }
        } else { ruledFor = null; docInk.ruled = null }
        val dx = -across; val dy = -scroll
        dragging = if (drag == null) emptyList() else l.strokes.filter { it.id in dragged }.map { s ->
            InkStroke(s.points.map { it.copy(x = it.x + dx + drag.first, y = it.y + dy + drag.second) }, s.tags[Tags.INK]?.toIntOrNull()?.let { HexColor.withAlpha(it, 0xff) } ?: s.color, s.width, s.id, s.tags)
        }
        Perf.part("draw") { c.setStrokes(awaiting + dragging + heldInk() + pending + extraOnScreen()) }
        span?.put("strokes", l.strokes.size)

        if (findOpen) Perf.part("find") { refreshFind() }
        // where things are on screen, for writing, dragging and selecting
        val ddx = dx.toDouble(); val ddy = dy.toDouble()
        lastFlow = FlowResult(emptyList(), l.flow.placed.map { Placed(it.key, it.line, Box(it.box.minX + ddx, it.box.minY + ddy, it.box.maxX + ddx, it.box.maxY + ddy), it.anchorY + ddy) },
            l.flow.height, l.flow.boxes.mapValues { (_, b) -> Box(b.minX + ddx, b.minY + ddy, b.maxX + ddx, b.maxY + ddy) },
            l.flow.nextBaseline + ddy, l.flow.nextLeft + ddx, l.flow.lineHeight, emptyList(),
            l.flow.tables.mapValues { (_, g) -> TableGrid(g.cols.map { it + ddx }, g.rows.map { it + ddy }) })
        // what can be touched: nothing on a locked (or hidden) layer
        offLimits(l)
        touchFlow = lastFlow?.touchable(untouchable)
        wordLayer.passThrough = untouchable
        wordLayer.words = Perf.part("overlay") { if (dx == 0f && dy == 0f) l.words else l.words.map { it.shifted(dx, dy) } }
        if (l.ticks.isNotEmpty() || wordLayer.todos.isNotEmpty()) wordLayer.todos = l.ticks.map { (b, on) -> RectF(b).apply { offset(dx, dy) } to on }
        wordLayer.caret = lastFlow?.let { caretRect(it) }
        if (::apparatus.isInitialized) {
            // the calipers' guides lie on the selected ink, so they go where it goes
            if (wordLayer.selected.isNotEmpty() && (scroll != apparatusScroll || across != apparatusAcross || prevLaid !== l)) tools.forEach { it.invalidate() }
            if (scroll != apparatusScroll || across != apparatusAcross) { apparatusScroll = scroll; apparatusAcross = across; tools.forEach { it.pageScrolled() } }
        }
        wordLayer.pilcrow = lastFlow?.let { pilcrowAt(it) }
        if (caret != null && doc.find(anchorOf(caret!!)) == null) { caret = null; stateChanged() }
        refreshControls(l)
        ticker.every = needsTime(l)
        host.shown()
    }

    private fun layOut(settings: FlowSettings, r: Engine.CleanResult?, useClean: Boolean, faded: Set<Long>): Laid {
        // cleaned ink where there is some (words unchanged since the last cleanup), as written elsewhere
        // hidden layers aren't laid out: not drawn, not in the way, nothing to tap; gathered lists are filled only here
        val lists = gathering.fill(shownDoc(), r.takeIf { useClean }, sourceXHeight())
        val vd = lists.doc
        val shown = HashMap(rawStrokes(vd))
        val frames = HashMap(vd.rawFrames())
        shown.putAll(lists.ink); frames.putAll(lists.frames)
        if (useClean) {
            // a drawing is never tidied, and may have been turned or coloured since
            val drawn = doc.allFigures().flatMapTo(HashSet()) { f -> f.strokes.map { it.id } }
            for (s in r!!.strokes) if (shown.containsKey(s.id) && Tags.FONT !in s.tags && s.id !in drawn) shown[s.id] = s
            frames.putAll(r.frames)
        }
        // on paper: centred on the screen, a strip of desk above the first page
        val pages = vd.meta.page?.let { p ->
            PageFlow.place(vd, shown, frames, settings, maxOf(0.0, (settings.width - p.widthXh * settings.xHeight) / 2), deskPx() * zoom,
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
            var col = if (s.tags[Tags.KIND] == Tags.DOODLE || s.filled) t.doodleInk else t.ink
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
        val ticks = doc.todos().filter { !it.line && (it.box.checked == true && !Lists.ticked(it.box.text?.text) || it.box.box == BoxState.DROPPED) }.mapNotNull { t -> at[t.box.group.key]?.box?.let { it to t.checked } }
            .map { (b, on) -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) to on }
        return Laid(doc, r, useClean, settings, faded, Ui.theme, letters, flow, strokes, tops, bottoms, words, headings,
            pages, pages?.sheets?.map { b -> RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()) }.orEmpty(),
            lists.spots, gathering.version, ticks, vd.allFigures().flatMapTo(HashSet()) { f -> f.strokes.map { it.id } }).let { l ->
                val live = liveOf(vd, l.strokes, l.drawn)
                if (live.isEmpty()) l else Laid(doc, r, useClean, settings, faded, l.theme, letters, flow, strokes, tops, bottoms, words, headings, l.pages, l.sheets, l.gathered, l.gatheredAt, ticks, l.drawn,
                    live, live.flatMapTo(HashSet()) { it.ids })
            }
    }

    // ---------- live drawings (Live.kt, LiveLayer.kt) ----------

    /** The live parts among [strokes] (all of the page's, as laid out and in order), and the drawings that lie over them. */
    private fun liveOf(d: Doc, strokes: List<InkStroke>, drawn: Set<Long>): List<LiveLayer.Entry> {
        val figs = d.liveFigures()
        if (figs.isEmpty()) return emptyList()
        val byId = strokes.associateBy { it.id }
        val first = HashMap<Long, LiveShown>()
        for (f in figs) {
            val laid = f.strokes.mapNotNull { byId[it.id] }
            if (laid.size != f.strokes.size) continue
            val place = FigurePlace.between(f.strokes, laid) ?: continue
            for (l in f.live) {
                val own = f.inkOf(l)
                if (own.isEmpty()) continue
                val shown = LiveShown(f, Flow.figureKey(f.strokes), l, place, own.map { byId.getValue(it.id) }, framesAt(f.id, l, place))
                for (s in own) first[s.id] = shown
            }
        }
        val out = ArrayList<LiveLayer.Entry>(); val seen = HashSet<LiveShown>()
        val over = ArrayList<Box>()
        val filled = first.values.any { l -> l.base.any { it.filled } || l.frames.any { f -> f.ink.any { it.filled } } }
        for (s in strokes) {
            val l = first[s.id]
            if (l != null) { if (seen.add(l)) { out.add(LiveLayer.Entry(l, l.base.mapTo(HashSet()) { it.id }, l.base)); l.reach?.let(over::add) }; continue }
            if (over.isEmpty() || s.id !in drawn || s.tags[Tags.KIND] == Tags.PICTURE) continue
            val e = s.extent
            if (over.any { b -> e[2] >= b.minX && e[0] <= b.maxX && e[3] >= b.minY && e[1] <= b.maxY }) out.add(LiveLayer.Entry(null, setOf(s.id), listOf(s)))
        }
        // writing goes over what is filled, a whole word at a time: a letter's hole is a stroke of its own
        if (filled) {
            val on = strokes.filterTo(HashSet()) { s -> s.id !in drawn && s.points.isNotEmpty() && s.extent.let { e -> over.any { b -> e[2] >= b.minX && e[0] <= b.maxX && e[3] >= b.minY && e[1] <= b.maxY } } }.mapTo(HashSet()) { it.id }
            for (w in d.words) if (w.group.strokes.any { it.id in on }) w.group.strokes.mapTo(on) { it.id }
            if (on.isNotEmpty()) out.add(LiveLayer.Entry(null, on, strokes.filter { it.id in on }))
        }
        return out
    }

    /** How [l] looks now. What is selected lies as it was drawn, so that what you do to it is done where you see it. */
    private fun poseOf(l: LiveShown): Pose = framePose(l) ?: if (l.key in wordLayer.selected || rub != null) Pose() else livePose(l)
    private fun livePose(l: LiveShown): Pose = followed(l).let { p -> if (p.frame == 0) p.copy(frame = playing(l)) else p }

    // what a live drawing follows (Follow.kt)
    private fun followed(l: LiveShown): Pose = l.following?.let { it.at(reading(it.follow.bind)) } ?: Pose()

    /** The time, ms, as the device has it. */
    var now: () -> Long = System::currentTimeMillis
    private val ticker by lazy { Ticker(activity, handler, { now() }) { penFirst.run(TICK) { ticked() } } }
    private fun local() = java.time.Instant.ofEpochMilli(now()).atZone(java.time.ZoneId.systemDefault())

    /** How often what is shown in [l] looks different by the time alone; null: never. */
    private fun needsTime(l: Laid): Ticker.Every? {
        val hands = l.live.mapNotNull { (it.live?.live?.follow?.bind as? Binding.Time)?.of }
        return if (Binding.Time.Of.SECOND in hands) Ticker.Every.SECOND
            else if (hands.isNotEmpty() || controlLayer.controls.any { it.control.bind is Binding.Time }) Ticker.Every.MINUTE else null
    }
    /** The time moved on: the hands and the readouts are drawn again, and nothing else. */
    private fun ticked() {
        liveLayer.invalidate()
        if (controlLayer.controls.any { it.control.bind is Binding.Time && it.raw != said(it.control.bind) }) refreshControls()
    }

    /** Where what a drawing follows is now; null when that can't be known, or isn't there any more. */
    private fun reading(b: Binding): Dial? = when (b) {
        is Binding.Time -> Dial.hand(b.of, local().toLocalTime())
        // along the range of the control that sets it, a slider before any other
        is Binding.PageValue -> doc.controls.filter { it.bind == b && it.kind != ControlKind.READOUT }.let { cs -> cs.firstOrNull { it.kind == ControlKind.SLIDER } ?: cs.firstOrNull() }
            ?.let { c -> val spec = controlSpec(c); Dial.value(spec, controlRaw(c, spec)) }
        is Binding.Count -> gathering.count(doc, b.list)?.let { (n, all) -> Dial.count(n, all) }
        else -> null
    }
    /** What a readout of the time, the date or a list's ticks says. */
    private fun said(b: Binding): String? = when (b) {
        is Binding.Time -> java.util.Date(now()).let { when (b.of) {
            Binding.Time.Of.DATE -> android.text.format.DateFormat.getMediumDateFormat(activity).format(it)
            Binding.Time.Of.NOW -> android.text.format.DateFormat.getTimeFormat(activity).format(it)
            else -> null
        } }
        is Binding.Count -> gathering.count(doc, b.list)?.let { (n, all) -> "$n of $all" }
        else -> null
    }
    /** A control is moving value [b]: what follows it goes along, and isn't held as it was drawn by being selected. */
    private fun valueMoves(b: Binding.PageValue) {
        val on = laid?.live.orEmpty().mapNotNull { it.live }.filter { it.live.follow?.bind == b }
        if (on.isEmpty()) return
        if (on.any { it.key in wordLayer.selected }) wordLayer.selected = emptySet()
        liveLayer.invalidate()
    }

    /** What the whole of drawing [f] follows, if anything. */
    fun followOf(f: DocFigure): Follow? = f.live.firstOrNull { it.part == null }?.follow
    /** The whole of drawing [f] follows what [to] says, or (null) nothing. Its frames, and what moves parts of it, are left alone. */
    fun setFollow(f: DocFigure, to: Follow?) {
        val old = f.live.firstOrNull { it.part == null }
        if (old?.follow == to) return
        Perf.input("follow", "how" to (to?.how?.name ?: "none"))
        edit { doc = doc.withLive(f.id, null, (old ?: Live()).copy(follow = to)) }
    }
    /** Whether [f] can: there is its ink to turn, and not a picture. */
    fun canFollow(f: DocFigure) = f.strokes.isNotEmpty() && f.strokes.none { it.tags[Tags.KIND] == Tags.PICTURE }
    /** The page values that a control on this page sets. */
    fun setNames(): List<String> = doc.controls.filter { it.kind != ControlKind.READOUT }.mapNotNull { (it.bind as? Binding.PageValue)?.name }.distinct().sorted()
    fun gatherLists(): List<GatherList> = doc.gathers()

    /** From drawing [f]'s own ink to the page's px. */
    fun placeOf(f: DocFigure): FigurePlace? = FigurePlace.between(f.strokes, inkOf(Flow.figureKey(f.strokes)))?.let { FigurePlace(it.k, it.dx - across, it.dy - scroll) }
    /** Where the other drawings are, the page's px, front first: the dials a hand may stand on. */
    private fun othersThan(f: DocFigure): List<Box> { val key = Flow.figureKey(f.strokes)
        return shownWords.filter { it.drawing && it.key != key }.asReversed().map { Box(it.box.left.toDouble(), it.box.top.toDouble(), it.box.right.toDouble(), it.box.bottom.toDouble()) } }
    /** Where [f] would turn if nobody said, in its own ink's coordinates. */
    fun turnsAbout(f: DocFigure): Vec? { val p = placeOf(f) ?: return null
        return Following.turnsAbout(f.strokes.map(p::of), othersThan(f))?.let(p::back) }
    /** The middle of a round drawing under ([x], [y]), the page's px, when that is within [most]; null when there is none. */
    fun dialAt(f: DocFigure, x: Float, y: Float, most: Float): Vec? = othersThan(f).filter(Following::round).map { Vec(it.centerX, it.centerY) }
        .filter { kotlin.math.hypot(it.x - x, it.y - y) <= most }.minByOrNull { kotlin.math.hypot(it.x - x, it.y - y) }

    /** The live drawing whose ink is within [most] of ([x], [y]), the page's px, as it looks now and not as it was drawn: turned, stretched, or in another frame. The nearest; of those as near, the one in front. */
    fun liveAt(x: Float, y: Float, most: Float = Ui.dp(activity, 10f)): ShownWord? {
        var best: LiveShown? = null; var least = most
        val at = floatArrayOf(0f, 0f); val back = android.graphics.Matrix()
        for (e in laid?.live.orEmpty()) {
            val l = e.live ?: continue
            if (l.key in untouchable) continue
            val p = poseOf(l); if (!l.matrix(p).invert(back)) continue
            at[0] = x + across; at[1] = y + scroll; back.mapPoints(at)
            val ink = l.ink(p.frame)
            if (p.fill < 1.0 && inkBox(ink)?.let { at[1] < it.maxY - it.height * p.fill - most } == true) continue
            val far = Detailing.nearest(Vec(at[0].toDouble(), at[1].toDouble()), ink, most.toDouble()).toFloat()
            if (far <= least) { least = far; best = l }
        }
        return best?.let { l -> shownWords.firstOrNull { it.key == l.key } }
    }
    /** Drawing [key], all of it, is shown somewhere else than it was drawn. */
    private fun movedAway(key: String): Boolean = laid?.live.orEmpty().any { e -> e.live?.let { l -> l.key == key && l.live.part == null && poseOf(l).let { it.turn != 0.0 || it.frame != 0 } } == true }

    /** How every live drawing looks at this moment, for a copy to take elsewhere, whenever that is written. */
    private fun posesNow(): (DocFigure, Live) -> Pose {
        val shown = laid?.live.orEmpty().mapNotNull { it.live }
        val all = HashMap<Pair<Long, String?>, Pose>()
        for (f in doc.liveFigures()) for (l in f.live) all[f.id to l.part] = shown.firstOrNull { it.live === l }?.let(::livePose)
            ?: l.follow?.let { Following(it, f.inkOf(l), l.frames.size).at(reading(it.bind)) } ?: Pose()
        return { f, l -> all[f.id to l.part] ?: Pose() }
    }

    // ---------- flip books (core FlipBook.kt): their frames, and playing them ----------

    /** The drawing whose frames are open, which part of it (null: all), and the frame the pen draws in, 0 its own ink. [how]: how it plays, until it has a frame to keep that with. */
    class Frames internal constructor(val id: Long, val part: String?, internal var how: Turning) {
        var at = 0
            internal set
        /** Where it was as they were opened, document px at no zoom: the keys stay there. */
        internal var box = RectF()
    }
    /** Whose frames are open; null when none are. While they are, the pen draws in the frame that shows, wherever it draws. */
    var frames: Frames? = null
        private set
    private fun book(f: Frames? = frames): FlipBook? = f?.let { (doc.find(it.id) as? DocFigure)?.let { d -> FlipBook(d, it.part) } }
    val frameCount: Int get() = book()?.count ?: 1
    val turning: Turning get() = book()?.takeIf { it.count > 1 }?.live?.turning ?: frames?.how ?: Turning()
    /** Where the open frames' drawing was on the page as they were opened, the page's px. */
    fun framesRect(): RectF? = frames?.let { it.box.let { b -> RectF(b.left * zoom, b.top * zoom, b.right * zoom, b.bottom * zoom) }.apply { offset(-across, -scroll) } }

    /** The frames of [fig] open: of its one part that has some, or, with none yet, of all of it. */
    fun openFrames(fig: DocFigure) {
        val parts = FlipBook.parts(fig)
        if (fig.imageFile != null) return host.wrong("A picture has no frames. Draw one.")
        if (parts.size > 1) return host.needs(Spot.named("split"), "More than one part of this drawing has frames. Split it to open one.")
        putInWriting()
        val part = parts.firstOrNull()
        val at = shownWords.firstOrNull { it.key == Flow.figureKey(fig.strokes) }?.box
        Perf.input("frames_open", "frames" to FlipBook(fig, part).count)
        selection = emptySet(); stopPlaying(); openGather = null; readKey = null
        frames = Frames(fig.id, part, Turning()).also { f -> if (at != null) f.box = RectF((at.left + across) / zoom, (at.top + scroll) / zoom, (at.right + across) / zoom, (at.bottom + scroll) / zoom) }
        canvas?.color = penColour(mode)
        stateChanged(); display()
    }

    /** Done with the frames; all of them are kept. */
    fun closeFrames() {
        if (frames == null) return
        putInWriting()
        stopPlaying(); frames = null
        canvas?.color = penColour(mode)
        stateChanged(); display()
    }

    /** The frame [by] further on (or back) shows. */
    fun stepFrame(by: Int) {
        val f = frames ?: return
        putInWriting(); stopPlaying()
        f.at = (f.at + by).coerceIn(0, frameCount - 1)
        stateChanged(); liveLayer.invalidate()
    }

    /** A new frame after the one that shows, empty or a [copy] of it; it shows. */
    fun addFrame(copy: Boolean) = changeFrames({ f, b -> b.added(f.at, copy).also { f.at++ } }) { FlipBook(it, frames?.part).plays(turning) }
    /** The frame that shows is taken out. */
    fun takeFrame() {
        val n = frameCount
        if (n < 2) return host.end("This is the only frame.")
        if (!changeFrames({ f, b -> b.taken(f.at)?.also { f.at = f.at.coerceAtMost(n - 2) } })) host.needs(Spot.named("the next frame"), "The next frame is empty. Draw in it first, and it can be the first.")
    }
    /** The frame that shows goes [by] places on (or back), and still shows. */
    fun moveFrame(by: Int) {
        val f = frames ?: return
        if (f.at + by !in 0 until frameCount) return host.end(if (by < 0) "This is the first frame." else "This is the last frame.", by)
        if (!changeFrames({ _, b -> b.moved(f.at, by)?.also { f.at += by } })) host.wrong("An empty frame can't be the first.")
    }
    /** How it plays; kept with the drawing once it has a second frame. */
    fun setTurning(how: Turning) {
        val f = frames ?: return
        if (how == turning) return
        f.how = how
        if (frameCount > 1) changeFrames({ _, b -> b.plays(how) }) else stateChanged()
    }

    /** One change to the open frames, undone in one step. [then]: a last touch. False: it can't be done. */
    private fun changeFrames(change: (Frames, FlipBook) -> DocFigure?, then: (DocFigure) -> DocFigure = { it }): Boolean {
        val f = frames ?: return false
        putInWriting(); stopPlaying()
        if (!doc.isEditable(f.id)) { host.needs(Spot.LAYERS, "That's on a locked layer. Unlock it to change it.", at = Spot.page(this) { framesRect() }); return true }
        val made = change(f, book() ?: return false)?.let(then) ?: return false
        edit { doc = doc.redrawn(f.id, made, letterOnPage()) }
        stateChanged()
        return true
    }
    private fun letterOnPage(): Double = laid?.pages?.takeIf { doc.meta.page != null }?.xHeight ?: docXf().toDouble()

    /** Lines drawn while frames are open go into the one that shows, each a change of its own. [ink] is in the view's px. False: there is no frame for them. */
    private fun inkFrame(ink: List<InkStroke>): Boolean {
        val f = frames ?: return false
        val fig = doc.find(f.id) as? DocFigure ?: return false
        if (!doc.isEditable(f.id)) { host.needs(Spot.LAYERS, "That's on a locked layer. Unlock it to change it.", at = Spot.page(this) { framesRect() }); display(); return true }
        val place = sheetPlace(fig) ?: return false
        val own = onSheet(ink).map { s -> InkStroke(s.points.map { p -> place.back(dev.voidfemme.hone.core.Vec(p.x.toDouble(), p.y.toDouble())).let { p.copy(x = it.x.toFloat(), y = it.y.toFloat()) } }, s.color, (s.width / place.k).toFloat(), s.id, s.tags) }
        stopPlaying()
        awaiting = awaiting + ink; awaitingUntil = Int.MAX_VALUE
        Perf.input("frame_ink", "frame" to f.at, "strokes" to ink.size)
        // all but the last only leave a step for undo: the page is told once
        for ((i, s) in own.withIndex()) {
            val go = { book(f)?.let { doc = doc.redrawn(f.id, it.inked(f.at, listOf(s)), letterOnPage()) }; Unit }
            if (i < own.lastIndex) { doc = fit(doc); pushUndo(); go() } else edit(go)
        }
        return true
    }
    /** Where [fig]'s own ink lies on the page: worked out from the document when it stands by itself, so it is right before the page is laid out again. */
    private fun sheetPlace(fig: DocFigure): FigurePlace? {
        lying(laid?.pages).firstOrNull { (_, l) -> l.fig.id == fig.id }?.let { (_, l) -> val b = inkBox(fig.strokes) ?: return null; return FigurePlace(l.k, l.left - b.minX * l.k, l.bottom - b.maxY * l.k) }
        if (laid?.doc !== doc) displayNow(null)
        val byId = laid?.strokes.orEmpty().associateBy { it.id }
        return FigurePlace.between(fig.strokes, fig.strokes.mapNotNull { byId[it.id] }.takeIf { it.size == fig.strokes.size } ?: return null)
    }

    /** The ink of the open frame as laid out, for the eraser; null when no frames are open. */
    private fun frameInk(l: Laid): List<InkStroke>? {
        val f = frames ?: return null; val b = book() ?: return null
        if (!doc.isEditable(f.id)) return emptyList()
        if (f.at > 0) return l.live.firstNotNullOfOrNull { e -> e.live?.takeIf { it.isOf(f) } }?.ink(f.at).orEmpty()
        val own = b.ink(0).mapTo(HashSet()) { it.id }
        return l.strokes.filter { it.id in own }
    }
    /** The open frame without what the eraser took. Inside an edit. */
    private fun rubFrame(f: Frames, gone: Map<Long, List<ClosedRange<Double>>>, cut: Map<Long, InkStroke?>) {
        val b = book(f) ?: return
        val left = b.rubbed(f.at, gone, cut)
        doc = if (left == null) doc.remove(setOf(f.id)) else doc.redrawn(f.id, left, letterOnPage())
    }

    /** The document changed: the frame that shows is one there is, and frames whose drawing is gone are closed. After undo or redo, [from] what it was, the one that changed shows. */
    private fun checkFrames(from: Doc? = null) {
        val f = frames ?: return
        val b = book(f)
        if (b == null || b.ink(0).isEmpty()) { stopPlaying(); frames = null; canvas?.color = penColour(mode); return }
        fun all(x: FlipBook) = (0 until x.count).map { x.ink(it) }
        if (from != null) (from.find(f.id) as? DocFigure)?.let { was -> FlipBook.changed(all(FlipBook(was, f.part)), all(b))?.let { f.at = it; stopPlaying() } }
        f.at = f.at.coerceIn(0, b.count - 1)
    }

    private fun LiveShown.isOf(f: Frames?) = f != null && figure.id == f.id && live.part == f.part
    /** The open frame, as it was drawn, unless it is being played. */
    private fun framePose(l: LiveShown): Pose? = if (!l.isOf(frames)) null else Pose(frame = plays[l.id]?.let { it.play.frame(SystemClock.uptimeMillis() - it.since) } ?: frames!!.at)
    private fun framesThrough(l: LiveShown): Int = if (l.isOf(frames) && l.id !in plays) prefs.framesThrough else 0

    /** Frames as laid out, by drawing and part, for the next layout: only what changed is worked out again. */
    private val framesLaid = HashMap<Pair<Long, String?>, Triple<FigurePlace, Theme, List<FrameInk>>>()
    private fun framesAt(id: Long, l: dev.voidfemme.hone.core.Live, place: FigurePlace): List<FrameInk> {
        if (l.frames.isEmpty()) return emptyList()
        val was = framesLaid[id to l.part]?.takeIf { (p, t, _) -> t === Ui.theme && kotlin.math.abs(p.k / place.k - 1) < 1e-5 && kotlin.math.abs(p.dx - place.dx) < 0.02 && kotlin.math.abs(p.dy - place.dy) < 0.02 }
        val now = l.frames.map { fr -> was?.third?.firstOrNull { it.own === fr } ?: FrameInk(fr, themed(fr.map(place::of))) }
        framesLaid[id to l.part] = Triple(was?.first ?: place, Ui.theme, now)
        return now
    }

    /** A flip book going, and when it was set going. */
    private class Going(val play: Play, val since: Long)
    private val plays = HashMap<Pair<Long, String?>, Going>()
    /** With Android's animations off a flick turns one frame on, and there it stays. */
    private val turned = HashMap<Pair<Long, String?>, Int>()
    private val LiveShown.id get() = figure.id to live.part
    /** The frame a flicked drawing has got to: worked out from the time, so nothing but drawing it depends on the screen keeping up. */
    private fun playing(l: LiveShown): Int = plays[l.id]?.let { it.play.frame(SystemClock.uptimeMillis() - it.since) } ?: turned[l.id] ?: 0
    private val turnPages = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val over = plays.entries.removeAll { it.value.play.frame(now - it.value.since) == null }
            liveLayer.invalidate()
            if (plays.isNotEmpty()) liveLayer.postOnAnimation(this)
            if (over && frames != null) stateChanged()   // its key is no longer lit
        }
    }
    private fun play(id: Pair<Long, String?>, p: Play) {
        val first = plays.isEmpty()
        plays[id] = Going(p, SystemClock.uptimeMillis())
        liveLayer.invalidate()
        if (first) { liveLayer.removeCallbacks(turnPages); liveLayer.postOnAnimation(turnPages) }
    }
    private fun stopPlaying() {
        if (plays.isEmpty() && turned.isEmpty()) return
        plays.clear(); turned.clear(); liveLayer.removeCallbacks(turnPages); liveLayer.invalidate()
    }

    /** The open frames play, twice through; or stop, if they were playing. */
    fun playFrames() {
        val f = frames ?: return
        putInWriting()
        if (playingFrames) { stopPlaying(); return stateChanged() }
        if (frameCount < 2) return host.needs(Spot.named("new frame"), "There is only one frame yet.")
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) { stepFrame(if (f.at == frameCount - 1) -f.at else 1); return }
        play(f.id to f.part, Play(frameCount, turning, rounds = 2)); stateChanged()
    }
    /** How many earlier frames show through has changed. */
    fun showFrames() = liveLayer.invalidate()
    val playingFrames: Boolean get() = frames?.let { (it.id to it.part) in plays } == true

    /** Something with frames that a finger is on. */
    class Flippable internal constructor(internal val id: Pair<Long, String?>, internal val count: Int, internal val how: Turning)
    /** What a flick from ([x], [y]) (the page's px) sets going, as it looks now: on or near its ink, or in its box with no other ink nearer. */
    fun flippableAt(x: Float, y: Float): Flippable? {
        val l = laid ?: return null
        val sx = x + across; val sy = y + scroll; val near = Ui.dp(activity, 16f)
        for (e in l.live.asReversed()) {
            val s = e.live?.takeIf { it.frames.isNotEmpty() && it.live.follow?.how != dev.voidfemme.hone.core.Follow.How.FRAME } ?: continue
            val pose = poseOf(s)
            // where the finger is on the ink as it was drawn, however it is turned just now
            val p = floatArrayOf(sx, sy); android.graphics.Matrix().let { if (s.matrix(pose).invert(it)) it.mapPoints(p) }
            val ink = s.ink(pose.frame).ifEmpty { s.base }
            val at = dev.voidfemme.hone.core.Vec(p[0].toDouble(), p[1].toDouble())
            val b = inkBox(ink) ?: continue
            if (at.x < b.minX - near || at.x > b.maxX + near || at.y < b.minY - near || at.y > b.maxY + near) continue
            val far = Detailing.nearest(at, ink, near.toDouble())
            val other = Detailing.nearest(dev.voidfemme.hone.core.Vec(sx.toDouble(), sy.toDouble()), l.strokes.filter { it.id !in e.ids }, near.toDouble())
            if (far <= near && far <= other || other > near && at.x in b.minX..b.maxX && at.y in b.minY..b.maxY) return Flippable(s.id, s.frames.size + 1, s.live.turning)
        }
        return null
    }
    /** Whether ([x], [y]) (the page's px) is on the drawing whose frames are open. */
    fun onFrames(x: Float, y: Float): Boolean = framesRect()?.contains(x, y) == true || flippableAt(x, y)?.id == frames?.let { it.id to it.part }
    /** [f] flicked at [speed] dp a second. With Android's animations off it turns one frame on instead, round to the first again. */
    fun flick(f: Flippable, speed: Double) {
        Perf.input("flick_frames", "speed" to speed.toInt())
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
            if ((f.id.first to f.id.second) == frames?.let { it.id to it.part }) return stepFrame(if (frames!!.at == frameCount - 1) -frames!!.at else 1)
            turned[f.id] = ((turned[f.id] ?: 0) + 1) % f.count; liveLayer.invalidate(); return
        }
        val p = Play.flicked(f.count, f.how, speed)
        play(f.id, plays[f.id]?.let { it.play.again(SystemClock.uptimeMillis() - it.since, p) } ?: p)
        if (frames != null) stateChanged()
    }

    // ---------- (end of flip books) ----------

    /** Layout's moved strokes, reused by the next layout where nothing about a word changed. */
    private val flowCache = FlowCache()

    /** A stroke as shown: in the theme's colour, with its top and bottom (for painting only what's on screen). */
    private class Themed(val src: InkStroke, val color: Int, val out: InkStroke, val top: Float, val bottom: Float)

    private var themedCache = HashMap<Long, Themed>()

    /** Ink in the theme's colours (strokes keep their own colour on disk); [faded] drawn faint. */
    private fun themed(strokes: List<InkStroke>, faded: Set<Long> = emptySet()): List<InkStroke> {
        val t = Ui.theme
        return strokes.map { s ->
            var col = if (s.tags[Tags.KIND] == Tags.DOODLE || s.filled) t.doodleInk else t.ink
            if (s.id in faded) col = HexColor.withAlpha(col, 0x38)
            val tint = if (Tags.INK in s.tags) null else s.tags[Tags.TINT]?.let { t.tint(it) }
            if (tint != null) InkStroke(s.points, col, s.width, s.id, s.tags + (Tags.INK to tint.toString()))
            else if (s.color == col) s else InkStroke(s.points, col, s.width, s.id, s.tags)
        }
    }

    /** How far the page is scrolled, how tall the document is, and how tall the page is, px. */
    val scrolled: Float get() = scroll
    /** The same sideways, and how far it can go: less than 0 while the page is narrower than the view and stands in its middle. */
    val scrolledAcross: Float get() = across
    val sidewaysReach: Pair<Float, Float> get() = laid?.let { sideways(it, canvas?.view?.width?.toFloat() ?: 0f) } ?: (0f to 0f)
    private fun sideways(l: Laid, w: Float): Pair<Float, Float> {
        // from the sheet in the middle to the sheet and its drawings in the middle: a drawing made past the edge doesn't move the page
        val sheet = w * zoom; val all = l.extent(sheet)
        return minOf(0f, (sheet - w) / 2) to if (all <= w + 1f) (all - w) / 2 else all - w
    }
    /** Moves the page sideways when [left] to [right] (the view's px) is out of it. Whether it did. */
    private fun inSight(left: Float, right: Float): Boolean {
        val w = canvas?.view?.width?.toFloat() ?: return false; val room = minOf(2 * docXf(), w / 6)
        val by = if (left < 0f) left - room else if (right > w) minOf(right - w + room, left - room) else return false
        across += by; return true
    }
    /** The cursor's line brought back into view, sideways. */
    fun caretInSight() { wordLayer.caret?.let { if (inSight(it.left - 2, it.right + 2)) display() } }
    val height: Float get() = docHeight
    val viewHeight: Float get() = canvas?.view?.height?.toFloat() ?: 0f

    /** The page moved so [y] (px from the document's top) is at the top of the view. */
    fun scrollTo(y: Float) { scroll = y.coerceAtLeast(0f); display() }

    /** Where the page lies: how far down, how far across, and how near. */
    class Lie internal constructor(internal val scroll: Float, internal val across: Float, internal val zoom: Float)
    var lie: Lie
        get() = Lie(scroll, across, zoom)
        set(v) {
            if (v.zoom != zoom) { zoomTo(v.zoom); zoomJust = true }
            scroll = v.scroll; across = v.across; display()
        }

    /** The page moved up the screen by [dy] px and to the left by [dx]. While magnified it moves as far as asked on the glass. */
    fun scrollBy(dy: Float, dx: Float = 0f) {
        scroll = (scroll + dy / zoomScale).coerceAtLeast(0f)
        if (dx != 0f) { val (a, b) = sidewaysReach; across = (across + dx / zoomScale).coerceIn(a, b) }
        display()
    }

    /** The headings, and where each is from the document's top, px. */
    fun headings(): List<Pair<Float, Heading>> = laid?.headings.orEmpty()

    // ---------- zoom: the sheet nearer or further, and nothing on it changed ----------

    /** While two fingers hold the page: how much larger than laid out it is shown, from which point, and how far that point has been carried. */
    private var zoomScale = 1f
    private var zoomX = 0f
    private var zoomY = 0f
    private var zoomDx = 0f
    private var zoomDy = 0f
    /** The zoom has just changed: the scroll was set with it, and the next layout leaves it alone. */
    private var zoomJust = false

    /** Shows the page [factor] times larger round ([x], [y]), the view's px, carried on by ([dx], [dy]); laid out again only now and then. */
    fun zoomBy(factor: Float, x: Float, y: Float, dx: Float = 0f, dy: Float = 0f) {
        if (zoomScale == 1f && zoomDx == 0f && zoomDy == 0f) { zoomX = x; zoomY = y }
        zoomScale = (zoomScale * factor).coerceIn(ZOOM_LEAST / zoom, ZOOM_MOST / zoom)
        zoomDx += dx; zoomDy += dy
        // far enough from what was laid out that its edges or its pixels would show
        if (zoomScale !in 0.75f..1.6f) settleZoom(zoom * zoomScale)
        showZoom()
    }

    private fun showZoom() {
        for (v in listOf(paper, docInk, liveLayer, penFrame, wordLayer, controlLayer)) {
            v.pivotX = zoomX; v.pivotY = zoomY
            v.scaleX = zoomScale; v.scaleY = zoomScale
            v.translationX = zoomDx; v.translationY = zoomDy
        }
        pins.follow()
    }

    /** Laid out at [to], with the place that was under the fingers still under them. */
    private fun settleZoom(to: Float) {
        // ink waiting on screen goes in at the size it was written, before the page changes size
        commitPending()
        val k = to / zoom
        across = (across + zoomX) * k - zoomX - zoomDx
        scroll = ((scroll + zoomY) * k - zoomY - zoomDy).coerceAtLeast(0f)
        zoom = to
        zoomX += zoomDx; zoomY += zoomDy
        zoomScale = 1f; zoomDx = 0f; zoomDy = 0f
        zoomJust = true
        Perf.span("display", burst = true) { span -> displayNow(span) }
    }

    /** The zoom at which everything on the page is in the view's width: 1, or less when a drawing lies past the sheet's edge. */
    private val fitting: Float get() {
        val w = canvas?.view?.width?.toFloat()?.takeIf { it > 0f } ?: return 1f
        return fitting(laid ?: return 1f, w)
    }
    private fun fitting(l: Laid, w: Float) = (w * zoom / l.extent(w * zoom)).coerceIn(ZOOM_LEAST, 1f)
    /** The view's width at the last layout, px. */
    private var laidWidth = 0f
    /** Whether the page is at the size that fits the width. */
    val fitsWidth: Boolean get() = kotlin.math.abs(zoom / fitting - 1f) < 0.005f

    /** The fingers let go. Near the size that fits the width, or the page's own size, it is that size. */
    fun zoomDone() {
        val to = zoom * zoomScale; val fit = fitting
        val near = listOf(fit, 1f).filter { to / it in ZOOM_FITS }.minByOrNull { kotlin.math.abs(to / it - 1f) }
        settleZoom(near ?: to)
        if (near == fit) wholeInSight()
        showZoom()
        host.changed()
    }

    /** The whole width of the page in the view, drawings and all; from its left edge when it's too wide even at the furthest. */
    fun fitWidth() {
        zoomTo(fitting)
        // ink that was waiting has joined the page, and may reach further
        if (!fitsWidth) zoomTo(fitting)
        wholeInSight()
    }
    private fun wholeInSight() { val most = minOf(sidewaysReach.second, 0f); if (across != most) { across = most; display() } }

    /** The page back as it was before the fingers' last change was laid out. */
    fun zoomCancel() { zoomScale = 1f; zoomDx = 0f; zoomDy = 0f; showZoom() }

    /** The sheet [to] times as wide as the view, about the middle of the view. */
    fun zoomTo(to: Float) { zoomX = surface.width / 2f; zoomY = surface.height / 2f; zoomScale = 1f; zoomDx = 0f; zoomDy = 0f; settleZoom(to.coerceIn(ZOOM_LEAST, ZOOM_MOST)); showZoom(); host.changed() }

    // ======================================================================
    // writing: ink waits where you wrote it, then joins the document
    // ======================================================================

    /** [more]: the other parts of the same line (a drawing): they wait and go in with it, however far off they are. */
    private fun onStroke(s: InkStroke, forceDoodle: Boolean = false, more: List<InkStroke> = emptyList()) {
        val doodle = forceDoodle || mode == Mode.DOODLE || host.drawsNow(penFrame.buttonAtDown)
        if (forceDoodle) { ruled.add(s.id); more.mapTo(ruled) { it.id } }
        Perf.input("stroke", "mode" to if (rewriting != null) "rewrite" else if (doodle) "draw" else "write",
            // why it's a drawing (the timing log is how "my writing became a drawing" gets traced)
            "why" to when { !doodle -> "-"; forceDoodle -> "apparatus"; mode == Mode.DOODLE -> "mode"; else -> "asked" },
            "pts" to s.points.size, "dur_ms" to s.durationMs, "waiting" to pending.size, "held" to held.size)
        // a drawing keeps the colour it was drawn in (unless that's the theme's, which follows the theme)
        val drawInk = prefs.drawInk
        fun drawing(d: InkStroke) = d.withPoints(d.points, d.tags + (Tags.KIND to Tags.DOODLE) +
            (if (drawInk != null) mapOf(Tags.INK to drawInk.toString()) else emptyMap()))
        val tagged = if (doodle) drawing(s) else s
        val next = HeldWords.next(composing, rewriting != null, doodle, prefs.holdWords)
        // frames are open: it goes into the one that shows, whatever the pen was doing and whatever it lies on
        if (frames != null) {
            pending.add(drawing(s)); more.mapTo(pending) { drawing(it) }
            drawPending(); settleTask.stop(); commitTask.start(700)
            return
        }
        // composing: everything waits, together, until it is all put in at once
        if (next == HeldWords.Next.COMPOSE) {
            pending.add(tagged); more.mapTo(pending) { drawing(it) }; drawPending(); commitTask.stop()
            return
        }
        val holding = next == HeldWords.Next.HOLD
        // small, and in the margin: the mark of a line, whatever it is. What was being written, or marked, is done
        // (or over a to-do's box, wherever it stands: that ticks it)
        val over = if (doodle) null else todoUnder(tagged)
        val marks = !doodle && (over != null || inMargin(tagged))
        val marking = pending.firstOrNull()?.let { it.id in marksFor } == true
        if (pending.isNotEmpty() && (marks != marking || marks && (!sameMark(tagged) || ticks[pending[0].id] != over))) { if (holding) settlePending() else commitPending() }
        if (marks) {
            if (pending.isEmpty()) { marksFor[tagged.id] = if (over != null) null else lineBeside(tagged); if (over != null) ticks[tagged.id] = over }
            Perf.input("margin_mark")
            return waits(tagged, more, holding, doodle)
        }
        // a dot or dash with nothing beside it starts a line: what was being written is done
        if (!doodle && signAtStart(tagged)) {
            if (pending.isNotEmpty()) { if (holding) settlePending() else commitPending() }
            signs.add(tagged.id)
            Perf.input("sign_starts_line")
            return waits(tagged, more, holding, doodle)
        }
        // a quote written just after the last word waits to see which word it goes with: the
        // next writing settles it (closing the word before, or opening what's written now)
        if (holding && !doodle && held.lastOrNull()?.firstOrNull()?.id !in marksFor && HeldWords.placeWaitingQuote(held, pending, tagged, writtenXh())) {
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
        waits(tagged, more.map { drawing(it) }, holding, doodle)
    }

    /** Lines drawn with the instruments, by id: each stays a line of its own, to measure from and build on. */
    private val ruled = HashSet<Long>()

    /** [s] (and [more] of it) waits on screen with what is being written. */
    private fun waits(s: InkStroke, more: List<InkStroke>, holding: Boolean, doodle: Boolean) {
        pending.add(s)
        pending.addAll(more)
        drawPending()
        commitTask.stop()
        settleTask.stop()
        // a rewrite waits until it is finished; ordinary writing joins the document after a short pause, or
        // (holding words) waits on screen after it, until more words or a longer pause push it in
        if (rewriting == null) {
            if (holding) settleTask.start(900L + tableWait())
            else commitTask.start((if (doodle) 1400L else 900L + markWait()) + tableWait())
        }
        followChapter()
    }

    /**
     * Marks waiting to go in, by their first stroke, and the line each is for: a stroke or a word at
     * its start, or null when nothing stands beside it yet and the line is still to be written.
     */
    private val marksFor = HashMap<Long, Long?>()

    /** Of those marks, the ones made over a to-do's box, and the box's key. */
    private val ticks = HashMap<Long, String>()

    /**
     * The to-do box that [s] is made over, or null. A tick starts in the box, turns at its foot and
     * runs out of it, often further than the box is wide; a cross or a scribble lies mostly in it.
     */
    private fun todoUnder(s: InkStroke): String? {
        if (rewriting != null || practice != null || chapter != null || tableEdit != null || tableAdding != null) return null
        val b = boxOf(s) ?: return null
        val flow = touchFlow ?: return null
        val keys = doc.todos().filter { doc.isEditable(it.box.id) }.flatMapTo(HashSet()) { t -> t.marker.map { it.group.key } }
        for (g in gathered) if (g.value is Gathering.Spot.Box) keys.add(g.key)
        return flow.placed.filter { it.key in keys }.sortedBy { kotlin.math.abs(it.box.centerX - b.centerX) + kotlin.math.abs(it.box.centerY - b.centerY) }
            .firstOrNull { MarginMarks.ticks(s, it.box) }?.key
    }

    /** Whether [s] is small enough, and far enough left, to be a mark in the margin. */
    private fun inMargin(s: InkStroke): Boolean {
        if (!marginShown || rewriting != null || practice != null || chapter != null || tableEdit != null || tableAdding != null || !doc.textWritable()) return false
        val b = boxOf(s) ?: return false
        val rule = laid?.settings?.rule ?: return false; val xh = writtenXh()
        return maxOf(b.width, b.height) <= MarginMarks.MOST * xh && b.centerX + across < rule && b.maxX + across < rule + 0.6 * xh
    }

    /** Whether [s] is part of the mark being made: beside its other strokes. */
    private fun sameMark(s: InkStroke): Boolean {
        val a = Box.of(pending.flatMap { it.points.vecs() }) ?: return true; val b = boxOf(s) ?: return true
        return kotlin.math.abs(a.centerY - b.centerY) < 1.5 * writtenXh()
    }

    /** What starts the line beside mark [s]: ink still waiting on screen first, then a line of the page. */
    private fun lineBeside(s: InkStroke): Long? {
        val y = boxOf(s)?.centerY ?: return null; val xh = writtenXh()
        held.filter { it.firstOrNull()?.id !in marksFor }.mapNotNull { p -> Box.of(p.flatMap { it.points.vecs() })?.let { p to it } }
            .filter { (_, b) -> y in b.minY - 0.3 * xh..b.maxY + 0.5 * xh }.minByOrNull { it.second.minX }
            ?.let { (p, _) -> return p.minBy { st -> st.points.minOf { it.x } }.id }
        val X = docXf().toDouble()
        val row = touchFlow?.placed.orEmpty().filter { it.line >= 0 }.groupBy { it.line }.values
            .filter { r -> y in r[0].anchorY - 2.0 * X..r[0].anchorY + 1.0 * X }.minByOrNull { r -> kotlin.math.abs(r[0].anchorY - 0.5 * X - y) } ?: return null
        return itemIdForKey(row.minBy { it.box.minX }.key)
    }

    /** [ink] goes to the line [at] starts, as its mark or over the one it has; or starts a line. */
    private fun placeMark(ink: List<InkStroke>, at: Long?) {
        ticks.remove(ink[0].id)?.let { key ->
            // a line through the box: it won't be done, or will be after all
            val drop = touchFlow?.placed?.firstOrNull { it.key == key }?.let { MarginMarks.drops(ink, it.box) } == true
            (gathered[key] as? Gathering.Spot.Box)?.let { return if (drop) tickGathered(it, dropping(it.state)) else tickGathered(it) }
            if (!toggleTodo(key, drop)) display()
            return
        }
        val first = at?.let { id -> (doc.find(id) ?: doc.words.firstOrNull { w -> w.main.any { it.id == id } || w.minor.any { it.id == id } })?.id }?.takeIf { doc.position(it) != null }
        val (p, i) = first?.let { doc.position(it) } ?: (-1 to -1)
        val items = doc.paragraphs.getOrNull(p)?.items
        val has = items?.takeIf { i == 0 && WrittenLines.sign(it) }?.first() as? DocWord
        if (has != null) {
            if (dev.voidfemme.hone.core.Lists.todo(items) != null) { toggleTodo(has.group.key, touchFlow?.placed?.firstOrNull { it.key == has.group.key }?.let { MarginMarks.drops(ink, it.box) } == true); return }
            val shown = touchFlow?.placed?.firstOrNull { it.key == has.group.key }?.box ?: return display()
            // over the sign as it is shown, at the size it was written
            val k = has.metrics.xHeight / (docXf() * has.size); val raw = has.group.box
            val over = ink.map { s -> s.withPoints(s.points.map { it.copy(x = (raw.centerX + (it.x - shown.centerX) * k).toFloat(), y = (raw.centerY + (it.y - shown.centerY) * k).toFloat()) }) }
            edit { doc = doc.remarked(has.id, over) }
            return
        }
        // over the box of a gathered line, it ticks it, as it does on the page the line came from
        if (first == null && gathered.isNotEmpty()) Box.of(ink.flatMap { it.points.vecs() })?.let { b ->
            lastFlow?.placed?.firstOrNull { it.key in gathered && b.centerY in it.box.minY..it.box.maxY && b.centerX in it.box.minX..it.box.maxX }
                ?.let { gathered[it.key] as? Gathering.Spot.Box }?.let { return tickGathered(it) }
        }
        val w = MarginMarks.word(onSheet(ink), writtenXh()) ?: return display()
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null && doc.isEditable(anchorOf(it)) && endsParagraph(it) }
        edit {
            if (first != null) doc = doc.marked(first, w)
            else {
                if (c != null) { doc = doc.insert(c, listOf(w)).breakBefore(w.id, maxOf(0, returns - 1)); caret = Where.After(w.id) }
                else { doc = doc.appendParagraph(listOf(w), maxOf(0, returns - 1)); caret = null }
                returns = 0
            }
        }
    }

    /** The line a row of the page has waiting for words: a mark by itself, or one being filled in since; null at the end, where words go anyway. */
    private fun waitingLine(ink: Box): Long? {
        val last = filling?.let { doc.find(it) as? DocWord }
        if (last != null && doc.position(last.id)?.let { (p, i) -> i == doc.paragraphs[p].items.lastIndex } == true) {
            val b = last.written.box; val on = onSheet(ink)
            if (on.minX > b.minX && kotlin.math.abs(on.centerY - b.centerY) < 1.5 * writtenXh()) return last.id
        }
        filling = null
        val X = docXf().toDouble()
        return doc.paragraphs.dropLast(1).firstNotNullOfOrNull { p ->
            val w = p.items.singleOrNull() as? DocWord
            w?.id?.takeIf { MarginMarks.isMark(w) && touchFlow?.placed?.firstOrNull { it.key == w.group.key }?.let { ink.centerY in it.anchorY - 2.0 * X..it.anchorY + 1.0 * X } == true }
        }
    }
    private var filling: Long? = null

    /** Dots and dashes written with nothing beside them, by id: each starts a line, unless what follows makes it part of a letter. */
    private val signs = HashSet<Long>()
    /** Words that a short line was once broken before. Taken back, it isn't done again. */
    private val broken = HashSet<Long>()

    /** Words that have gone in since the lines were last looked at. */
    private val justIn = ArrayList<Long>()

    /** Whether [s] is a dot or a dash at the start of a line ([WrittenLines.startsLine]). */
    private fun signAtStart(s: InkStroke): Boolean {
        if (!prefs.linesAsWritten || rewriting != null || practice != null || chapter != null || tableEdit != null || tableAdding != null) return false
        val xh = writtenXh()
        if (WrittenLines.mark(s, xh) == null) return false
        // in a cell it is the cell's, and beside the cursor it is the word's there
        val b = boxOf(s) ?: return false
        if (cellAtScreen(b.centerX, b.centerY) != null || caret?.let { !endsParagraph(it) } == true) return false
        val letters = { piece: List<InkStroke> -> piece.filter { it.id !in signs }.takeIf { it.isNotEmpty() }?.let { p -> Box.of(p.flatMap { it.points.vecs() }) } }
        // drawings too: a dot beside or in one is part of it
        val shown = held.mapNotNull(letters) + listOfNotNull(letters(pending)) + touchFlow?.placed.orEmpty().map { it.box }
        val lately = s.points.first().timeMs - 120_000
        val written = recentWords().filter { w -> w.main.any { it.tags[Tags.SYNTHETIC] != "1" && it.points.isNotEmpty() && it.points.last().timeMs in lately..s.points.first().timeMs } }.map { it.written.box }
        return WrittenLines.startsLine(b, shown, emptyList(), xh) && WrittenLines.startsLine(onSheet(b), emptyList(), written, xh)
    }

    private fun endsParagraph(c: Where): Boolean = c is Where.After && doc.position(c.id)?.let { (p, i) -> i == doc.paragraphs[p].items.lastIndex } == true

    /** Three short lines or more under one another, the last of them just written: each is its own. Undo joins them again. */
    private fun keepShortLines() {
        val ids = justIn.toList(); justIn.clear()
        if (!prefs.linesAsWritten) return
        val xh = writtenXh()
        val width = (canvas?.view?.width ?: return) * maxOf(1.0, zoom.toDouble())
        for (id in ids) {
            val starts = WrittenLines.column(doc, id, xh, width)
            val joined = starts.filter { (doc.position(it)?.second ?: 0) > 0 }
            if (joined.isEmpty() || joined.any { it in broken }) continue
            broken.addAll(joined)
            Perf.input("short_lines", "lines" to starts.size)
            edit { for (s in joined) doc = doc.breakBefore(s) }
            say("Kept as lines. Undo joins them.")
        }
    }

    /**
     * Before anything other than writing (moving the cursor, a selection, undo): words held on screen, and the word being written, go
     * in first, where they were written. Else they'd go in later at wherever the cursor had
     * moved to, or after a ↵ or delete meant to come after them. Composing keeps
     * its ink until it is put in, and a rewrite until it is finished.
     */
    fun putInWriting() {
        if (held.isEmpty() && pending.isEmpty()) return
        if (composing || rewriting != null) return
        commitPending()
    }

    /** A dot or cross that isn't on the word being written (so it may be a word's already in). */
    private fun offPending(s: InkStroke): Boolean {
        val xh = writtenXh()
        return pending.isNotEmpty() && HeldWords.isMark(s, xh) && !HeldWords.nearPending(pending, s, xh)
    }

    /** Your letters' size as written (px on screen): what nearness to waiting ink is measured in. */
    private fun writtenXh(): Double = maxOf(sourceXHeight(), docXf().toDouble() / maxOf(zoom, 1f))

    /**
     * After a short pause: the piece just written waits on screen with the others, and the
     * oldest goes in once too many wait. Drawings, table lines and marks (↵, ↑ ↓) go in at once, with everything before them.
     */
    private fun settlePending() {
        settleTask.stop()
        if (pending.isEmpty() || loading != null) return
        if (HeldWords.next(composing, rewriting != null, false, prefs.holdWords) == HeldWords.Next.COMPOSE) return
        if (rewriting != null) return
        val hold = prefs.holdWords
        val xh = writtenXh()
        val piece = ArrayList(pending)
        val mark = piece[0].id in marksFor
        // the mark of a line that is there goes to it at once; one for a line to come waits with its words
        if (mark && marksFor[piece[0].id] != null) return commitPending()
        val special = !mark && (hold <= 0 || tableEdit != null || tableAdding != null ||
            piece.any { it.tags[Tags.KIND] == Tags.DOODLE || Tables.lineLike(it, xh) } ||
            (1..minOf(3, piece.size)).any { n -> Gestures.isReturn(piece.takeLast(n), xh, engine.learnedReturns) } ||
            (piece.size <= 3 && Gestures.lineArrow(piece, xh) != 0) ||
            returnBeforeDash(piece, xh) != null)
        if (special || hold <= 0) return commitPending()
        pending.clear()
        held.add(piece)
        // as the pen lifts only what the new line is sorted by is done; the words that go in follow it
        if (penLifting) penFirst.later(OLDEST) { putInOldest(); drawPending() } else putInOldest()
        drawPending()
        restartHoldPause()
    }

    /** More words wait than are kept on screen: the first of them go in. */
    private fun putInOldest() {
        while (held.size > prefs.holdWords) {
            val oldest = held.removeAt(0)
            Perf.span("commit") { span -> span?.put("strokes", oldest.size)?.put("held", held.size); commitNow(oldest) }
        }
    }

    /** Everything held on screen goes in after a longer pause (any other action puts it in sooner). */
    private fun restartHoldPause() {
        commitTask.start(prefs.holdPauseMs.toLong())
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

    /** Ink drawn some other way than with the pen on the page goes in as if it had been. In the page's px. */
    fun addStroke(s: InkStroke, drawing: Boolean = false) { ruled.add(s.id); onStroke(s, forceDoodle = drawing) }

    /**
     * Composing: nothing goes into the document until [putIn], so a few words and their dots,
     * crosses and punctuation go in together, at the caret (or the end).
     */
    fun compose(on: Boolean) {
        if (on == composing) return
        commitPending()
        composing = on
        stateChanged()
    }
    val isComposing: Boolean get() = composing
    fun putIn() = commitPending()
    /** Drops the ink that isn't in the document yet. */
    fun dropWaiting() { pending.clear(); held.clear(); drawPending() }

    /** Asks the host about a drawn mark. */
    private fun taken(mark: InkMark, ink: List<InkStroke>): Boolean {
        val b = Box.of(ink.flatMap { s -> s.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return false
        return host.drew(mark, RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()))
    }

    // ======================================================================
    // links
    // ======================================================================

    /** [w] and the words either side of it with the same link. */
    fun linkRun(w: DocWord): Set<Long> {
        val flat = doc.words
        val i = flat.indexOfFirst { it.id == w.id }
        if (i < 0) return setOf(w.id)
        var a = i; var b = i
        while (a > 0 && flat[a - 1].style.link == w.style.link) a--
        while (b < flat.lastIndex && flat[b + 1].style.link == w.style.link) b++
        return flat.subList(a, b + 1).mapTo(LinkedHashSet()) { it.id }
    }

    /** Documents you followed links from, newest last, for [followBack] to return to (and where you were in each). */
    private val trail = ArrayList<Pair<String, Float>>()
    /** As much of it as is kept while the app is closed. */
    private val WAY_KEPT = 50
    /** [trail] in words, to be kept while the app is closed. */
    var way: List<String>
        get() = trail.takeLast(WAY_KEPT).map { (id, at) -> "$id $at" }
        set(v) { trail.clear(); for (s in v) s.split(' ').let { p -> p.getOrNull(1)?.toFloatOrNull()?.let { if (exists(p[0])) trail.add(p[0] to it) } }; stateChanged() }
    /** A word to bring into view once the document opening now has loaded. */
    private var jumpTo: Long? = null
    /** The word to put a third of the way down once the final layout is there (see displayNow). */
    private var revealWord: Long? = null
    private val revealGiveUp = Runnable { if (revealWord != null) { revealForce = true; display() } }
    private var revealForce = false
    /** The document has been read and not shown yet: it opens fitting the width. */
    private var opening = false
    /** How far down to be in the document opening now (px at no zoom), when you come back to it. */
    private var backTo: Float? = null

    fun openLink(link: String) {
        val target = WordStyle.linkedDoc(link)
        if (target != null) {
            if (!exists(target)) return host.failed("That document isn't there any more")
            val word = WordStyle.linkedWord(link)
            if (target == doc.id) return word?.let { showWord(it) } ?: Unit
            trail.add(doc.id to scroll / zoom)
            jumpTo = word
            stateChanged()
            return openDoc(target)
        }
        // a page of the wiki that wasn't here when the link was: it may have come since
        if (link.startsWith("wiki:")) return Wiki.of(activity).shelf.page(link.removePrefix("wiki:").trimStart('/').substringBefore('#'))?.let { openLink(WordStyle.docLink(it)) }
            ?: host.failed("The wiki has no page called ${link.removePrefix("wiki:").trimStart('/')} yet")
        val kind = dev.voidfemme.hone.core.Links.kind(link)
        val uri = android.net.Uri.parse(dev.voidfemme.hone.core.Links.address(link))
        val intent = Intent(Intent.ACTION_VIEW, uri)
        if (kind == dev.voidfemme.hone.core.Links.Kind.FILE) {
            // a file you picked: whatever app opens its kind, allowed to read it
            intent.setDataAndType(uri, activity.contentResolver.getType(uri) ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val readable = runCatching { activity.contentResolver.openInputStream(uri)?.close() }.isSuccess
            if (!readable) return host.failed("That file can't be opened any more (moved, deleted, or the permission was taken back)")
        }
        // any app that takes the address: a browser, mail, maps, another app's link
        runCatching { activity.startActivity(intent) }.onFailure { host.failed("No app here opens that kind of link") }
    }

    /** Scrolls so word [id] is in view, a third of the way down. */
    fun showWord(id: Long) {
        val key = keyOf(id) ?: return host.failed("That spot isn't there any more")
        val p = lastFlow?.placed?.firstOrNull { it.key == key } ?: return
        val h = canvas?.view?.height ?: return
        scroll += p.box.minY.toFloat() - h / 3f
        inSight(p.box.minX.toFloat(), p.box.maxX.toFloat())
        display()
    }

    private fun keyOf(id: Long): String? = when (val i = doc.find(id)) { is DocWord -> i.group.key; is DocFigure -> Flow.figureKey(i.strokes); else -> null }

    /** After following a link: the document you came from, where you were. */
    fun followBack(): Boolean {
        val (id, at) = trail.removeLastOrNull() ?: return false
        if (!exists(id) || id == doc.id) return followBack()
        Perf.input("follow_back")
        openDoc(id)
        backTo = at
        stateChanged()
        return true
    }

    /** The words a file link is being picked for. */
    private var linkFileFor: Set<Long>? = null

    /** The link on the word or drawing [key], or null. [describeLink] says what kind it is. */
    fun linkAt(key: String): String? = doc.wordByKey(key)?.style?.link ?: doc.figureByKey(key)?.link
    fun describeLink(link: String): String = Links.describe(link)
    val canFollowBack: Boolean get() = wayBack != null
    /** The document [followBack] goes to; null when there is none. */
    val wayBack: String? get() = trail.lastOrNull { it.first != doc.id }?.first
    /** The open document has been read. */
    val ready: Boolean get() = loading == null

    /** The items [ids] link to [link]: an address (web, mail, tel:, geo:, another app's), or [WordStyle.docLink]. Null: no link. */
    fun setLink(ids: Set<Long>, link: String?) = edit { doc = doc.linked(ids, link?.trim()?.ifEmpty { null }) }

    /** Links [ids] to a new, empty document, called [title] or what the words say. Returns its id. */
    fun linkToNew(ids: Set<Long>, title: String? = null): String {
        val said = doc.words.filter { it.id in ids }.joinToString(" ") { it.text?.text ?: "" }.trim().takeIf { it.isNotEmpty() && it != "…" }
        val id = makeDoc(title ?: said ?: "")
        setLink(ids, WordStyle.docLink(id))
        return id
    }

    /** Choose a file for [ids] to link to. */
    fun linkToFile(ids: Set<Long>) {
        linkFileFor = ids
        runCatching {
            pickLinkFile.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))
        }.onFailure { host.failed("No app here offers files") }
    }

    /** Every document (id, title, headings and links in it), for choosing where a link goes. */
    fun briefs(done: (List<Pair<String, DocBriefs.Brief>>) -> Unit) {
        DocIo.run({ DocBriefs.all(engine.store, activity.cacheDir, docIds()) }) { r -> done(r.getOrNull().orEmpty()) }
    }

    /** The documents that link here: id, title and the links. [openAt] goes to one. */
    fun backlinks(done: (List<Triple<String, String, List<DocBriefs.Link>>>) -> Unit) {
        val here = doc.id
        briefs { all ->
            done(all.mapNotNull { (id, b) ->
                val ws = b.links.filter { it.target == here }
                if (id == here || ws.isEmpty()) null else Triple(id, b.title, ws)
            })
        }
    }

    /** Opens document [id] at [word]; [followBack] returns here. */
    fun openAt(id: String, word: Long? = null) = openLink(WordStyle.docLink(id, word))

    // ======================================================================
    // ink into the document
    // ======================================================================

    /** The first and last of [words] get [open] before and [close] after. */
    fun wrapSelection(words: List<DocWord>, open: String, close: String) {
        val order = doc.words.map { it.id }
        val sorted = words.sortedBy { order.indexOf(it.id) }
        val first = sorted.firstOrNull() ?: return
        val last = sorted.last()
        Perf.input("format", "what" to "wrap", "mark" to open)
        busy.run(engine, "Wrapping…", { engine.wrap(first, last, open, close) }, name = "engine.wrap") { r ->
            val (a, b) = r.getOrNull() ?: return@run host.failed("Couldn't draw that mark")
            edit {
                doc = doc.update(a.id) { a }
                if (b.id != a.id) doc = doc.update(b.id) { b }
            }
        }
    }

    /** Takes off marks Wrap added, and the same marks from the text. */
    fun unwrapSelection(words: List<DocWord>) {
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
    fun commitPending() {
        commitTask.stop()
        settleTask.stop()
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
        keepShortLines()
    }

    /** One piece of writing joins the document. A drawn mark ([InkMark]) in it goes to the host first. */
    private fun commitNow(ink: List<InkStroke>) {
        if (frames != null && inkFrame(ink)) return
        // lines added to a table being edited: kept with it, not written into the text
        if (tableEdit != null || tableAdding != null) {
            tableExtra.addAll(onSheet(ink))
            display()
            return
        }
        awaiting = awaiting + ink
        awaitingUntil = Int.MAX_VALUE
        if (ink.isNotEmpty() && ink[0].id in marksFor) return placeMark(ink, marksFor.remove(ink[0].id))
        val xh = sourceXHeight()
        // lines crossing on a drawing are its shading, not a table
        val onDrawing = ink.all { it.tags[Tags.KIND] == Tags.DOODLE } && detailOf(onSheet(ink), laid?.pages) != null
        // lines drawn one at a time, all the rows and then the columns say: the loose ones it makes a table with join it
        if (!onDrawing && practice == null && chapter == null && ink.all { it.tags[Tags.KIND] == Tags.DOODLE && Tables.lineLike(it, xh) }) {
            val loose = looseLines(xh)
            val found = if (loose.isEmpty()) null else Tables.detect(ink + loose.flatMap { it.second }, xh)
            if (found != null) {
                val ids = found.lines.mapTo(HashSet()) { it.id }
                val whole = loose.filter { (_, st) -> st.all { it.id in ids } }
                val mine = ink.mapTo(HashSet()) { it.id }; for ((_, st) in whole) st.mapTo(mine) { it.id }
                if (whole.isNotEmpty() && ink.all { it.id in ids } && found.lines.all { it.id in mine }) {
                    placeDrawing(found.lines, whole.mapTo(HashSet()) { it.first })
                    return
                }
            }
        }
        // a table drawn with the pen: its lines become a drawing (see [tableCands]), whatever was written with them goes in as usual
        if (!onDrawing && ink.count { Tables.lineLike(it, xh) } >= 2) {
            val found = Perf.part("table") { Tables.detect(ink, xh) }
            if (found != null) {
                Perf.input("table_drawn", "cols" to found.grid.columns, "rows" to found.grid.rowCount)
                placeDrawing(found.lines)
                if (found.rest.isNotEmpty()) placeInk(found.rest)
                return
            }
        }
        // ↑ or ↓ on its own: the host may take it as something other than ink
        if (ink.size <= 3 && ink.none { it.tags[Tags.KIND] == Tags.DOODLE } && doc.meta.page == null) {
            val dir = Perf.part("gesture") { Gestures.lineArrow(ink, xh) }
            if (dir != 0 && host.wantsMark(if (dir < 0) InkMark.DOWN else InkMark.UP) && taken(if (dir < 0) InkMark.DOWN else InkMark.UP, ink)) return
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
            if (!taken(InkMark.RETURN, ink.subList(at, at + n))) placeInk(ink.subList(at, at + n))
            placeInk(ink.drop(at + n))
            return
        }
        // ↵ at the end of what was written: the strokes before it (if any) go in first
        for (n in 1..minOf(3, ink.size)) {
            val tail = ink.takeLast(n)
            if (tail.any { it.tags[Tags.KIND] == Tags.DOODLE }) break
            if (Perf.part("gesture") { Gestures.isReturn(tail, xh, engine.learnedReturns) } && host.wantsMark(InkMark.RETURN)) {
                val rest = ink.dropLast(n)
                if (rest.isNotEmpty()) placeInk(rest)
                if (!taken(InkMark.RETURN, tail)) placeInk(tail)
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
        if (!host.wantsMark(InkMark.RETURN)) return null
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
        val first = ink.firstOrNull()?.takeIf { signs.remove(it.id) }
        if (first != null && doc.textWritable()) {
            val at = boxOf(first); val xh = writtenXh(); val says = WrittenLines.mark(first, xh)
            if (at != null && says != null && WrittenLines.clear(at, ink.drop(1), xh)) {
                placeSign(first, says, at)
                if (ink.size > 1) placeInk(ink.drop(1), underline)
                return
            }
        }
        placeWritten(ink, underline)
    }

    /** A dot or a dash that starts a line: a word of its own that says so, in a paragraph of its own. */
    private fun placeSign(s: InkStroke, says: String, at: Box) {
        val onSheet = onSheet(at); val xh = writtenXh()
        // its line runs half a letter under it, as under a hyphen
        val w = DocWord(Doc.newId(), onSheet(listOf(s)), emptyList(), dev.voidfemme.hone.core.LineMetrics(dev.voidfemme.hone.core.Line(0.0, onSheet.centerY + 0.5 * xh), xh, 0.0, false),
            dev.voidfemme.hone.core.WordText(says, null, 1.0))
        val pg = laid?.pages
        if (pg != null && doc.meta.page != null) { if (returns == 0 && pg.frameAt(onSheet.minX, onSheet.centerY, 2.5 * prefs.docLineSpacing * pg.xHeight) != null) returns = 1; return placeOnPage(listOf(w), onSheet, pg) }
        val c = caret?.takeIf { doc.find(anchorOf(it)) != null && doc.isEditable(anchorOf(it)) }
        edit {
            if (c != null) { doc = doc.insert(c, listOf(w)).breakBefore(w.id, maxOf(0, returns - 1)); caret = Where.After(w.id) }
            else doc = doc.appendParagraph(listOf(w), maxOf(0, returns - 1))
            returns = 0
        }
    }

    private fun placeWritten(ink: List<InkStroke>, underline: InkStroke? = null) {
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
        var items = Perf.part("capture") { Doc.capture(onSheet(ink), wrap, params = dev.voidfemme.hone.core.LayoutParams(minUnit = 0.9 * writtenXh())) }
        if (underline != null) {
            // underlined by hand: the words the line runs under most of (where they were written)
            val line = onSheet(listOf(underline)).firstOrNull()?.let { boxOf(it) }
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
                if (prefs.autoRead) readTask.start(1500)
                return
            }
        }
        // written inside a table's cell: it goes in that cell
        val cell = if (items.all { it is DocWord }) cellAtScreen(box.centerX, box.centerY) else null
        if (cell != null && (caret == null || doc.tableOf(anchorOf(caret!!))?.id != cell.first)) {
            edit { doc = doc.addToCell(cell.first, cell.second, items); caret = null }
            if (prefs.autoRead) readTask.start(1500)
            return
        }
        // on paper: where it was written
        val pg = laid?.pages
        if (pg != null && doc.meta.page != null) {
            placeOnPage(items, onSheet(box), pg)
            justIn += items.map { it.id }
            if (prefs.autoRead) readTask.start(1500)
            return
        }
        if (items.any { it is DocWord } && textOk) {
            val c = caret?.takeIf { doc.find(anchorOf(it)) != null && doc.isEditable(anchorOf(it)) }
            val line = if (c == null && returns == 0) waitingLine(box) else null
            if (line != null) filling = items.last().id
            edit {
                doc = when {
                    c != null -> doc.insert(c, items)
                    line != null -> doc.insert(Where.After(line), items)
                    returns > 0 -> doc.appendParagraph(items, returns - 1)
                    else -> doc.insert(Where.End, items)
                }
                if (returns > 0 && c != null) doc = doc.breakBefore(items.first().id, returns - 1)
                returns = 0
                if (c != null) caret = Where.After(items.last().id)   // keep writing on from there
            }
            if (c == null || endsParagraph(caret!!)) justIn += items.map { it.id }
        } else {
            // a drawing goes where you drew it, and stays there: a free block at that spot (text goes around it);
            // so do words while Text is locked or hidden: a block of their own, on a layer that takes them
            val s = flowSettings(0.0)
            val spot = DocWrite.figureSpot(onSheet(box), s.margin * X, s.top, X)
            val ids = items.mapTo(HashSet()) { it.id }
            edit { doc = doc.insert(Where.End, items).place(ids, spot.x, spot.y, spot.width, wrapText = true, layer = newBlockLayer()) }
            if (!textOk && items.any { it is DocWord }) say("Text is locked or hidden: this went into a block of its own.")
        }
        if (prefs.autoRead) readTask.start(1500)
    }

    /**
     * Drawings ([figs], their ink in document px) as free blocks exactly where they were drawn, at the size they were
     * drawn, whether the document is a flowing one or paper. One drawn by hand on another drawing goes into that one ([detail]).
     */
    private fun placeFiguresFree(figs: List<DocFigure>) {
        val pg = laid?.pages
        edit {
            for (fig in figs) {
                val ink = Box.of(fig.strokes.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: continue
                if (detail(fig, pg)) continue
                standAlone(fig, ink, pg, layerOver(ink, pg))
            }
        }
    }

    /** [fig], with its ink at [ink] (document px), as a free block of its own on layer [into]. Inside an edit. */
    private fun standAlone(fig: DocFigure, ink: Box, pg: PagedResult?, into: Int?) {
        if (pg != null && doc.meta.page != null) {
            val Xp = pg.xHeight
            val (page, x, _) = pg.onPage(ink.minX, ink.minY)
            val y = (ink.maxY - pg.breaks.pageTop(page)) / Xp - 2.0
            doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), x, y, ink.width / Xp + 1.0, layer = into)
            doc = doc.moveBoxTo(doc.boxes.last().id, page, x, y)
        } else {
            val s = flowSettings(0.0); val X = docXf().toDouble()
            val spot = DocWrite.figureSpot(ink, s.margin * X, s.top, X)
            doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), spot.x, spot.y, spot.width, wrapText = true, layer = into)
        }
    }

    /** Where the drawings standing by themselves lie on the page (document px), back to front: worked out from the document, so it is right before the page is drawn again. */
    private fun lying(pg: PagedResult?): List<Pair<DocBox, Detailing.Lying>> = doc.stack().mapNotNull { e ->
        val b = (e as? dev.voidfemme.hone.core.Layered.Box)?.box ?: return@mapNotNull null
        val f = b.items.singleOrNull() as? DocFigure ?: return@mapNotNull null
        if (!doc.isEditable(b.id)) return@mapNotNull null
        b to if (pg != null && doc.meta.page != null) Detailing.Lying(f, pg.sheetLeft + b.x * pg.xHeight, pg.breaks.pageTop(b.page) + (b.y + 2.0) * pg.xHeight, f.scale)
        else { val s = flowSettings(0.0); val X = docXf().toDouble(); Detailing.Lying(f, (s.margin + b.x) * X, s.top + (b.y + 2.0) * X, f.scale) }
    }

    /** The layer chosen to draw on in this document, if it can be drawn on. */
    private fun chosenLayer(): Int? = activeLayer.takeIf { layerChosenIn == doc.id && newBlockLayer() == it }

    /** The drawing that [ink], drawn by hand (document px), is part of, and its block; null when it stands by itself. */
    private fun detailOf(ink: List<InkStroke>, pg: PagedResult?): Pair<DocBox, Detailing.Lying>? {
        if (!prefs.detailsJoin || chapter != null || practice != null || ink.any { it.id in ruled }) return null
        val on = chosenLayer()
        // one shown somewhere else than it was drawn, such as a clock's hand, has nothing under the pen where it lies
        val all = lying(pg).filter { (b, l) -> (on == null || doc.layerOf(b.id) == on) && !movedAway(Flow.figureKey(l.fig.strokes)) }
        val to = Detailing.target(ink, all.map { it.second }, writtenXh()) ?: return null
        return all.first { it.second === to }
    }

    /** [fig], just drawn by hand (document px), becomes part of the drawing it was drawn on, on top of it. False: it stands by itself. Inside an edit. */
    private fun detail(fig: DocFigure, pg: PagedResult?): Boolean {
        if (fig.imageFile != null) return false
        val (box, to) = detailOf(fig.strokes, pg) ?: return false
        val made = Detailing.added(to, fig.strokes)
        Perf.input("detail_joined", "strokes" to fig.strokes.size)
        return redrawn(box, to, made, pg)
    }

    /** The drawing lying at [to] in [box] is now [made], and what was there stays put. Inside an edit. */
    private fun redrawn(box: DocBox, to: Detailing.Lying, made: DocFigure, pg: PagedResult?): Boolean {
        val was = inkBox(to.fig.strokes) ?: return false; val now = inkBox(made.strokes) ?: return false
        val X = if (pg != null && doc.meta.page != null) pg.xHeight else docXf().toDouble()
        // a block lies by its left edge and its bottom: they move out as far as the drawing grew, so what was there stays put
        doc = doc.update(box.id) { b -> (b as DocBox).copy(items = listOf(made), x = b.x + (now.minX - was.minX) * to.k / X, y = b.y + (now.maxY - was.maxY) * to.k / X, width = now.width * to.k / X + 1.0) }
        return true
    }

    /** The layer for new ink at [at] (document px): the one chosen, or, over a drawing or picture on a layer further forward, that one's, so it doesn't go in behind. */
    private fun layerOver(at: Box, pg: PagedResult?): Int? {
        val usual = newBlockLayer() ?: return null
        if (chosenLayer() != null) return usual
        return lying(pg).filter { (_, l) -> l.box?.let { at.minX <= it.maxX && at.maxX >= it.minX && at.minY <= it.maxY && at.maxY >= it.minY } == true }
            .map { (b, _) -> doc.layerOf(b.id) }.plus(usual).maxBy { doc.layerIndex(it) }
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

    /** Whole blocks ([blocks]) and other things ([rest]) dropped together: one undo. */
    private fun dropMixed(blocks: List<DocBox>, rest: List<DocItem>, dx: Float, dy: Float, pg: PagedResult?) {
        val X = pg?.xHeight?.takeIf { doc.meta.page != null } ?: docXf().toDouble()
        val keys = rest.mapNotNullTo(HashSet()) { when (it) { is DocWord -> it.group.key; is DocFigure -> Flow.figureKey(it.strokes); else -> null } }
        val sel = wordLayer.words.filter { it.key in keys }
        val rect = RectF(); for (w in sel) if (rect.isEmpty) rect.set(w.box) else rect.union(w.box)
        val ids = rest.mapTo(HashSet()) { it.id }; val figures = rest.all { it is DocFigure }
        edit {
            for (b in blocks) doc = if (pg != null && doc.meta.page != null) {
                val (p, x, y) = pg.onPage(pg.sheetLeft + b.x * X + dx, pg.breaks.pageTop(b.page) + (b.y + 2.0) * X + dy)
                doc.moveBoxTo(b.id, p, x, y - 2.0)
            } else doc.moveBox(b.id, b.x + dx / X, b.y + dy / X)
            if (sel.isEmpty()) return@edit
            val foot = if (figures) rect.bottom + dy + scroll.toDouble() else rect.top + dy + scroll + 1.6 * X
            if (pg != null && doc.meta.page != null) {
                val (p, x, y) = pg.onPage(rect.left + dx.toDouble() + across, foot)
                if (figures) { doc = doc.place(ids, x, y - 2.0, rect.width() / X + 1.0); doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y - 2.0) }
                else doc = doc.toNewFrame(ids, DocFrame(Doc.newId(), p, x, maxOf(0.0, y - 2.0), (rect.width() / X + 1.0).coerceAtLeast(8.0)))
            } else { val s = flowSettings(0.0); doc = doc.place(ids, (rect.left + dx + across) / X - s.margin, (foot - s.top) / X - 2.0, rect.width() / X + 1.0) }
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
                    val (p, x, _) = pg.onPage(rect.left + dx.toDouble() + across, rect.top + dy + scroll.toDouble())
                    val y = (rect.bottom + dy + scroll - pg.breaks.pageTop(p)) / X - 2.0
                    doc = doc.place(ids, x, y, rect.width() / X + 1.0)
                    doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y)
                }
                else -> {
                    // tall letters reach about 1.6 letters above the line, a box's first line is 2 below its top
                    val (p, x, y) = pg.onPage(rect.left + dx.toDouble() + across, rect.top + dy + scroll.toDouble())
                    val width = (rect.width() / X + 1.0).coerceIn(8.0, maxOf(8.0, setup.widthXh - x))
                    doc = doc.toNewFrame(ids, DocFrame(Doc.newId(), p, x, maxOf(0.0, y - 0.4), width))
                }
            }
        }
    }

    /** Selects everything in box of text [frame] (to drag it, or change it all). */
    fun selectFrame(frame: Long) {
        val keys = HashSet<String>()
        for (item in doc.frameItems(frame)) when (item) {
            is DocWord -> keys.add(item.group.key)
            is DocFigure -> keys.add(Flow.figureKey(item.strokes))
            else -> Unit
        }
        wordLayer.selected = keys
        display()
    }

    // ---------- paper ----------

    /** The paper sizes on offer: the usual ones and your own. */
    fun paperSizes() = PaperFiles.loadSizes(activity.filesDir)
    /** Keeps a paper size of your own (upright, mm). */
    fun addPaperSize(name: String, widthMm: Double, heightMm: Double) = PaperFiles.addSize(activity.filesDir, name, widthMm, heightMm)

    /** The letter size (mm) that keeps your writing the size it is on screen when it first goes on paper. */
    fun letterMmFor(widthMm: Double): Double =
        (Ui.dp(activity, prefs.docXhDp) * widthMm / ((canvas?.view?.width?.toDouble() ?: 1000.0) - 2 * deskPx())).coerceIn(2.0, 8.0)

    /** The document on paper, or (null) flowing to the screen. */
    fun setPaper(next: PageSetup?) {
        commitPending()
        if (next == doc.meta.page) return
        edit { doc = if (next == null) doc.toFlowing() else doc.toPageLayout(next) }
        wordLayer.selected = emptySet()
        say(if (next == null) "The document flows again" else "Now on ${next.describe()}")
    }

    /** The box of text item [id] is in, on paper: made [by] letters wider (or narrower). */
    fun widenFrame(id: Long, by: Double) { doc.frameOf(id)?.let { f -> edit { doc = doc.resizeFrame(f.id, f.width + by) } } }

    /** The box of text item [id] is in, from margin to margin. */
    fun frameToMargins(id: Long) {
        val f = doc.frameOf(id) ?: return
        val p = doc.meta.page ?: return
        edit { doc = doc.resizeFrame(f.id, p.contentWidthXh).moveFrame(f.id, f.page, p.marginXh, f.y) }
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
        val small = HeldWords.isMark(s, writtenXh())
        var best: Pair<DocWord, Box>? = null
        var bestD = Double.MAX_VALUE
        for (p in flow.placed) {
            val w = doc.wordByKey(p.key) ?: continue
            val wx = X * w.size
            val r = p.box
            val inside = b.centerX in r.minX..r.maxX
            // a dot or cross over the word: as far up as an i's dot goes, the same as for a word still
            // waiting on screen ([HeldWords.nearPending]). A word with no tall letter ends at the tops
            // of its small ones, so its i's dot is well above it
            // (and a little past the last letter, where the dot of a leaning i falls; a quote there is taller)
            val over = small && (inside || big <= 0.3 * wx && b.centerX > r.maxX && b.centerX <= r.maxX + 0.3 * wx)
            if (b.centerY < r.minY - (if (over) 1.4 else 0.4) * wx || b.centerY > r.maxY + 0.4 * wx) continue
            val beside = b.centerX in (r.minX - 0.6 * wx)..(r.maxX + 0.9 * wx)
            // on the word: up to a letter and a half, or a thin bar (one cross over several t's)
            val bar = b.height <= 0.35 * wx && b.width <= 3.2 * wx
            val ok = (inside && (big <= 1.6 * wx || bar)) || (beside && big <= 0.6 * wx)
            if (!ok) continue
            // between two lines, a mark well under one's baseline, among its descenders, is a dot of the line below
            val under = if (over && b.centerY > p.anchorY + 0.3 * wx) wx else 0.0
            val d = maxOf(0.0, r.minX - b.centerX, b.centerX - r.maxX) + maxOf(0.0, r.minY - b.centerY, b.centerY - r.maxY) + under
            if (d < bestD) { bestD = d; best = w to r }
        }
        val (w, shown) = best ?: return attachWhereWritten(listOf(s))
        Perf.input("stroke_onto_word")
        val added = intoWord(s, w, shown)
        edit { doc = doc.update(w.id) { withAdded(it as DocWord, listOf(added)) } }
        if (prefs.autoRead) readTask.start(1500)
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
        val raw = onSheet(ink)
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
                rb.maxX - across > p.minX - reach && rb.minX - across < p.maxX + reach && rb.maxY - scroll > p.minY - reach && rb.minY - scroll < p.maxY + reach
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
            if (prefs.autoRead) readTask.start(1500)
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
        if (prefs.autoRead) readTask.start(1500)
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
        val raw = onSheet(ink)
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
        if (prefs.autoRead) readTask.start(1500)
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
        if (prefs.autoRead) readTask.start(1500)
    }

    /** Small marks away from every word: they go into the text where they were written, as their own item. */
    private fun placeMarksWhereWritten(ink: List<InkStroke>, b: Box, key: String?, before: Boolean) {
        val items = Doc.capture(onSheet(ink))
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
        if (prefs.autoRead) readTask.start(1500)
    }

    private fun anchorOf(w: Where): Long = when (w) { is Where.Before -> w.id; is Where.After -> w.id; is Where.InCell -> w.table; else -> -1L }

    // ======================================================================
    // the caret and typed text
    // ======================================================================

    /** ↵: a paragraph break at the caret, or before the next words if nothing follows. */
    fun paragraphBreak() {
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
            say(if (atStart) "↵  An empty line" else "↵  New paragraph")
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
            say(if (returns == 1) "↵  The next words start a new paragraph"
                else "↵  The next words start a new paragraph, ${returns - 1} empty line${if (returns > 2) "s" else ""} down")
            display()
        }
    }

    /**
     * An empty line above or below the line of writing nearest [y] (on screen). Mid-paragraph,
     * the paragraph breaks there, so what you see is what you get at this zoom.
     */
    fun emptyLineAt(y: Float, below: Boolean) {
        Perf.input(if (below) "line_below" else "line_above")
        val rows = touchFlow?.placed.orEmpty().filter { it.line >= 0 && itemIdForKey(it.key) != null }.groupBy { it.line }.values
        val row = rows.minByOrNull { r ->
            val top = r.minOf { it.box.minY }; val bottom = r.maxOf { it.box.maxY }
            if (y in top..bottom) 0.0 else minOf(kotlin.math.abs(y - top), kotlin.math.abs(y - bottom))
        } ?: return host.end("Nothing to add a line to yet")
        val sorted = row.sortedBy { it.box.minX }
        if (!below) {
            val first = itemIdForKey(sorted.first().key) ?: return
            edit { doc = if (doc.position(first)?.second == 0) doc.addBlank(first, 1) else doc.breakBefore(first, 1) }
            return say("↑  An empty line above")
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
        say("↓  An empty line below")
    }

    /**
     * One empty line fewer above or below the line of writing nearest [y] (on screen), the
     * reverse of [emptyLineAt]. Empty lines sit between paragraphs, so a line inside a
     * paragraph has none to take away.
     */
    fun removeEmptyLineAt(y: Float, below: Boolean) {
        Perf.input(if (below) "remove_line_below" else "remove_line_above")
        val rows = touchFlow?.placed.orEmpty().filter { it.line >= 0 && itemIdForKey(it.key) != null }.groupBy { it.line }.values
        val row = rows.minByOrNull { r ->
            val top = r.minOf { it.box.minY }; val bottom = r.maxOf { it.box.maxY }
            if (y in top..bottom) 0.0 else minOf(kotlin.math.abs(y - top), kotlin.math.abs(y - bottom))
        }?.sortedBy { it.box.minX } ?: return
        val none = { host.end(if (below) "No empty line below" else "No empty line above") }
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
        say(if (below) "An empty line below taken away" else "An empty line above taken away")
    }

    /** [dropCaret], and whether the cursor stands anywhere else for it. The page is only drawn again later, so this asks where it will be. */
    fun moveCaret(x: Float, y: Float, done: Boolean): Boolean {
        fun now() = lastFlow?.let { caretRect(it) }
        val a = now(); dropCaret(x, y, done); val b = now()
        return if (a == null || b == null) a !== b else kotlin.math.abs(a.left - b.left) >= 1f || kotlin.math.abs(a.bottom - b.bottom) >= 1f
    }

    /**
     * The caret moved to the gap in the text nearest ([x], [y]); [done] when the move is over.
     * Ended away from the text, it goes to the end.
     */
    fun dropCaret(x: Float, y: Float, done: Boolean) {
        putInWriting()
        // over a table's cell: the caret goes in it, after what's written there (an empty cell takes it too)
        cellAtScreen(x.toDouble(), y.toDouble())?.let { (id, cell) ->
            val t = doc.tables.firstOrNull { it.id == id }
            if (t != null) {
                caret = t.cells.getOrNull(cell)?.lastOrNull()?.let { Where.After(it.id) } ?: Where.InCell(id, cell)
                returns = 0
                stateChanged(); display()
                if (done) Perf.input("caret_put")
                return
            }
        }
        val placed = touchFlow?.placed.orEmpty().filter { it.line >= 0 }
        if (placed.isEmpty()) return
        val X = docXf()
        val near = placed.any { y > it.box.minY - 1.5 * X && y < it.box.maxY + 1.5 * X }
        if (near) placeCaret(x, y, onlyIfMoved = !done)
        else if (done) caretAtEnd()
        if (done) Perf.input("caret_put")
    }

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
    fun liveTyping() = textSpot() != null || prefs.typeFont != "hand"

    /** A change made by a key; a run of them undoes in one go, up to the last space. */
    private fun keyEdit(change: () -> Unit) {
        val run = lastTyped === doc
        val before = doc
        edit(change)
        if (run && doc !== before) undo.removeLastOrNull()
        lastTyped = doc
    }

    fun typeKey(ch: Char) {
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
        stateChanged(); display()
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
            returns--; say("One ↵ taken away"); stateChanged(); display()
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
        stateChanged(); display()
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

    /** The caret moved one word back or on (one character in typed text), staying in the document. */
    fun nudgeCaret(by: Int) {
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
    fun caretAtEnd() {
        putInWriting()
        val last = doc.paragraphs.lastOrNull()?.items?.lastOrNull() ?: return
        caret = Where.After(last.id); returns = 0
        say("Writing goes in at the caret.")
        stateChanged(); display()
    }

    /** Puts the caret in the gap nearest ([x], [y]); away from the text it is removed. */
    fun placeCaret(x: Float, y: Float, onlyIfMoved: Boolean = false) {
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
            if (caret != null) Unit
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
            say("Writing goes in at the caret.")
        }
        stateChanged()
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

    private fun shiftedInk(ink: List<InkStroke>, dy: Float, dx: Float = 0f) = ink.map { s -> s.withPoints(s.points.map { it.copy(x = it.x + dx, y = it.y + dy) }) }
    /** From where it is in the view to where it is on the sheet. */
    private fun onSheet(ink: List<InkStroke>) = shiftedInk(ink, scroll, across)
    private fun onSheet(b: Box) = Box(b.minX + across, b.minY + scroll, b.maxX + across, b.maxY + scroll)

    val hasCaret: Boolean get() = caret != null
    /** Where the cursor stands: its x, and its line's top and bottom (the page's px, as on screen). */
    val cursor: RectF? get() = if (caret == null) null else wordLayer.caret

    /** No caret: new writing goes after the last word again. */
    fun removeCaret() { putInWriting(); caret = null; returns = 0; stateChanged(); display() }

    /**
     * A key from a keyboard goes into typed text at the caret, one character at a time. False if
     * the caret isn't in typed text or the key isn't one that types, deletes or moves.
     */
    fun key(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (event.isCtrlPressed || event.isMetaPressed || textSpot() == null) return false
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_DEL -> { deleteAtCaret(behind = true); return true }
            android.view.KeyEvent.KEYCODE_FORWARD_DEL -> { deleteAtCaret(behind = false); return true }
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { nudgeCaret(-1); return true }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { nudgeCaret(1); return true }
            android.view.KeyEvent.KEYCODE_ENTER -> { typeKey('\n'); return true }
        }
        val c = event.unicodeChar
        if (c in 32..0xffff) { typeKey(c.toChar()); return true }
        return false
    }

    // ======================================================================
    // editing
    // ======================================================================

    /** Wraps a change to the document so it can be undone and everything downstream refreshes. */
    private fun edit(block: () -> Unit) {
        if (loading != null) return
        doc = fit(doc)
        val ahead = redo.toList()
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
            redo.addAll(ahead)   // nothing changed, so what was undone can still come back
            Perf.input("locked_refused")
            host.needs(Spot.LAYERS, "That's on a locked layer. Unlock it to change it.", at = Spot.page(this) { selectedRect() })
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
        // a gathered list's sentence keeps a line of its own; one that asks for something else looks again
        doc = doc.gathersApart()
        gathering.check(doc)
        checkFrames()
        handler.removeCallbacks(saveTask); handler.postDelayed(saveTask, 1000)
        if (prefs.autoClean || cleaned == null) { cleanTask.start(300) }
    }

    private fun pushUndo() {
        redo.forEach { elsewhere.remove(it) }
        redo.clear()
        undo.addLast(doc)
        while (undo.size > 100) elsewhere.remove(undo.removeFirst())
        trials.moves?.changed()
    }

    fun undoLast() {
        // words still held on screen go in first, so undo takes back the last of them
        putInWriting()
        if (!trials.undo(::undoDoc)) host.end("Nothing to undo", -1)
    }
    private fun undoDoc(): Boolean {
        val back = undo.removeLastOrNull() ?: return false
        redo.addLast(doc)
        crossed(doc, back)
        val was = doc
        doc = back
        checkFrames(was)
        changed()
        display()
        return true
    }

    /** What [undoLast] took back, put back. Writing still waiting is a new change, so then there is nothing to put back. */
    fun redoLast() {
        putInWriting()
        if (!trials.redo(::redoDoc)) host.end("Nothing to redo", 1)
    }
    private fun redoDoc(): Boolean {
        val on = redo.removeLastOrNull() ?: return false
        undo.addLast(doc)
        crossed(doc, on)
        val was = doc
        doc = on
        checkFrames(was)
        changed()
        display()
        return true
    }

    fun setMode(m: Mode) {
        mode = m
        canvas?.color = penColour(m)
        if (::second.isInitialized) for (t in listOf(apparatus, second)) t.inkColour = penColour(Mode.DOODLE)
        if (::pivots.isInitialized) pivots.inkColour = penColour(Mode.DOODLE)
        stateChanged()
    }

    /** What the pen draws in: your chosen drawing colour (or the theme's) for drawings, the theme's ink for writing. */
    fun penColour(m: Mode): Int =
        if (m == Mode.DOODLE || frames != null) prefs.drawInk?.let { HexColor.withAlpha(it, 0xff) } ?: Ui.theme.doodleInk else Ui.theme.ink

    // ======================================================================
    // cleanup and reading (background)
    // ======================================================================

    private val toldLeft = HashSet<Long>()
    /** A damaged file, and what was done about it, said once. */
    private fun storeNews() { while (true) host.failed(engine.store.news.poll() ?: break) }

    private fun requestClean() {
        if (loading != null) return
        val d = doc
        recent[d.id]?.let { (rd, r) -> if (rd === d) { cleaned = r; cleanedFor = d; display(); return } }
        val gen = ++cleanGen
        val tuning = prefs.tuning
        background(+1)
        // cleanup is what you're looking at, so it goes ahead of background reading
        engine.run({ engine.clean(d, tuning, wordLayer.showLetters, if (prefs.gridMode) gridCell() else null) }, urgent = true, name = "engine.clean") { res ->
            background(-1)
            storeNews()
            val error = res.exceptionOrNull()
            if (error != null) {
                android.util.Log.e("HONE_CLEANUP", "Cleanup failed", error)
                return@run host.failed("Cleanup failed: ${error.message}")
            }
            val r = res.getOrThrow()
            if (gen != cleanGen) return@run
            // said once: the same word goes wrong again at every cleanup
            val new = r.leftAlone - toldLeft
            if (new.isNotEmpty()) { toldLeft += new; host.failed("${if (new.size == 1) "1 word" else "${new.size} words"} couldn't be tidied and stayed as written.") }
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
     * Reads the document's new words. Asked for ([manual]) it runs as a [busy] job; the
     * automatic read after a pause runs quietly and steps aside for anything you start.
     */
    fun requestRead(manual: Boolean) {
        if (loading != null) { if (manual) say("Still opening…"); return }
        if (reading) {
            if (manual) say("Already reading…") else readTask.start(1500)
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
        say("Reading…")
    }

    private fun onRead(res: Result<Engine.ReadResult>, read: Doc) {
        storeNews()
        val r = res.getOrNull() ?: return host.failed("Reading failed: ${res.exceptionOrNull()?.message}")
        if (read.id != doc.id || loading != null) return
        if (engine.mlKit && engine.modelStatus.values.none { it == "ready" }) {
            return host.failed("Recognition models aren't ready: ${engine.modelStatus}")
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
        // and one read at the start of a written line does too, whatever came before it
        if (prefs.linesAsWritten) doc = WrittenLines.signs(doc, r.texts.keys + r.splits.values.mapNotNull { it.firstOrNull()?.id }, writtenXh())
        // nothing new to read is nothing to say
        if (r.read + r.unsure + r.learned + r.splits.size > 0) say("Read ${r.read} word(s)" + (if (r.unsure > 0) ", ${r.unsure} unsure (marked ?)" else "") + ", ${r.handsOff} left alone, learned ${r.learned} sample(s)" +
            (if (r.splits.isNotEmpty()) ", split ${r.splits.size} joined word(s)" else "") + (if (r.failed > 0) ", ${r.failed} went wrong and will be read again" else ""))
        refreshLibrary()
        changed()
        display()
        if (r.splits.isNotEmpty() || r.partial || (stale > 0 && prefs.autoRead)) readTask.start(if (r.partial) 1500 else 300)
    }

    /** Counts automatic jobs; the host is told while any are running. */
    private fun background(delta: Int) {
        bgJobs = maxOf(0, bgJobs + delta)
        host.working(bgJobs > 0)
    }

    fun toggleClean() {
        showClean = !showClean
        say(if (showClean) "" else "Showing your ink as written")
        display()
    }

    val showLetters: Boolean get() = wordLayer.showLetters
    fun toggleLetters() {
        wordLayer.showLetters = !wordLayer.showLetters
        recent.clear()
        requestClean()
    }

    // ======================================================================
    // selection
    // ======================================================================

    /** The document items behind selection keys. */
    fun selectedItems(): List<DocItem> {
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
    fun selectAll() {
        val keys = SelectAll.keys(wordLayer.words.map { it.key }, wordLayer.passThrough)
        if (keys.isEmpty()) return host.end("Nothing to select")
        Perf.input("select_all", "n" to keys.size)
        wordLayer.selected = keys
    }

    private fun selectedStrokeIds(): Set<Long> = selectedItems().flatMapTo(HashSet()) { item ->
        when (item) { is DocWord -> item.group.strokes.map { it.id }; is DocFigure -> item.strokes.map { it.id }; else -> emptyList() }
    }

    /** Sends the selection to [layer]: words still in the text become a free block there first. */
    fun moveSelectionToLayer(items: List<DocItem>, layer: Int) {
        val ids = items.map { it.id }
        val flowing = items.filter { doc.holderOf(it.id).let { h -> h == null || h is dev.voidfemme.hone.core.Layered.Flow } }
        if (flowing.isNotEmpty() && doc.meta.page != null) { host.needs(Spot.SELECT, "Writing on paper is in boxes: select the box"); return }
        val sel = wordLayer.words.filter { it.key in wordLayer.selected }
        edit {
            if (flowing.isNotEmpty() && sel.isNotEmpty()) {
                val rect = RectF(sel[0].box); for (w in sel) { rect.union(w.box.left, w.box.top); rect.union(w.box.right, w.box.bottom) }
                val X = docXf().toDouble()
                val x = (rect.left + across - prefs.docMargin * X) / X
                val onlyDrawings = flowing.all { it is DocFigure }
                val y = if (onlyDrawings) ((rect.bottom + scroll) - flowSettings(0.0).top - 2.0 * X) / X
                else ((rect.top + scroll) + 1.6 * X - flowSettings(0.0).top - 2.0 * X) / X
                doc = doc.place(flowing.mapTo(HashSet()) { it.id }, x, y, rect.width() / X + 1.0, layer = layer)
            }
            doc = doc.toLayer(ids, layer)
        }
        say("Moved to ${doc.layer(layer)?.name ?: "the layer"}")
    }

    /**
     * [fig] turned [degrees] clockwise about its middle. In a free block the block is moved so the middle stays
     * where it was (a block is placed by its left edge and its bottom).
     */
    fun rotateFigure(fig: DocFigure, degrees: Double) {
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
    }

    fun resize(items: List<DocItem>, by: Double) = edit {
        for (item in items) doc = doc.update(item.id) {
            when (it) {
                is DocWord -> it.copy(size = (it.size * by).coerceIn(0.3, 4.0))
                is DocFigure -> it.copy(scale = (it.scale * by).coerceIn(DRAWN_LEAST, DRAWN_MOST))
                else -> it
            }
        }
    }

    /** The selection moved by ([dx], [dy]) px so far; when [done] it becomes a free block there (or the block it is moves). */
    fun dragSelection(dx: Float, dy: Float, done: Boolean) {
        if (!done) { Perf.input("drag", mergeMs = 500); dragOffset = dx to dy; display(); return }
        Perf.input("drop")
        dragOffset = null
        val items = selectedItems()
        val sel = wordLayer.words.filter { it.key in wordLayer.selected }
        if (items.isEmpty() || sel.isEmpty() || (dx == 0f && dy == 0f)) { display(); return }
        val rect = RectF(sel[0].box); for (w in sel) { rect.union(w.box.left, w.box.top); rect.union(w.box.right, w.box.bottom) }
        val X = docXf().toDouble()
        val left = prefs.docMargin * X
        val ids = items.mapTo(HashSet()) { it.id }
        val pg = laid?.pages
        // whole blocks (each drawing is one) go each by itself, so they lie to each other as they did; only the rest is set down as one
        val whole = doc.boxes.filter { b -> b.items.isNotEmpty() && b.items.all { it.id in ids } }
        if (whole.isNotEmpty() && whole.sumOf { it.items.size } == items.size) {
            edit {
                for (b in whole) doc = if (pg != null && doc.meta.page != null) {
                    // by its bottom, which is where a drawing lies: half over the edge of a sheet it stays on it
                    val (p, x, y) = pg.onPage(pg.sheetLeft + b.x * pg.xHeight + dx, pg.breaks.pageTop(b.page) + (b.y + 2.0) * pg.xHeight + dy)
                    doc.moveBoxTo(b.id, p, x, y - 2.0)
                } else doc.moveBox(b.id, b.x + dx / X, b.y + dy / X)
            }
            return
        }
        if (whole.isNotEmpty()) {
            // words out of the text with drawings beside them: the drawings keep their places, the words become a block
            return dropMixed(whole, items.filter { i -> whole.none { b -> b.items.any { it.id == i.id } } }, dx, dy, pg)
        }
        if (pg != null && doc.meta.page != null) { dropOnPage(items, ids, rect, dx, dy, pg); return }
        val box = doc.boxOf(items.first().id)
        edit {
            doc = if (box != null && box.items.map { it.id }.toSet() == ids) doc.moveBox(box.id, box.x + dx / X, box.y + dy / X)
            else {
                // a block's first baseline sits 2 x-heights below its y; tall letters reach ~1.6 above it
                val x = ((rect.left + dx + across) - left) / X
                // a drawing sits on its bottom edge, words on their baseline (tall letters reach ~1.6 above it)
                val onlyDrawings = items.all { it is DocFigure }
                val y = if (onlyDrawings) ((rect.bottom + dy + scroll) - flowSettings(0.0).top - 2.0 * X) / X
                else ((rect.top + dy + scroll) + 1.6 * X - flowSettings(0.0).top - 2.0 * X) / X
                doc.place(ids, x, y, rect.width() / X + 1.0)
            }
        }
    }

    fun unbox(box: DocBox) {
        val placed = lastFlow?.placed.orEmpty().filter { p -> box.items.none { item -> item is DocWord && item.group.key == p.key } }
        val r = lastFlow?.boxes?.get(box.id)
        val X = docXf().toDouble()
        val (key, before) = if (r != null) DocWrite.where(placed, r, prefs.docLineSpacing * X) else (null to false)
        val anchor = key?.let { k -> doc.wordByKey(k)?.id }
        edit { doc = doc.unbox(box.id, when { anchor == null -> Where.End; before -> Where.Before(anchor); else -> Where.After(anchor) }) }
        wordLayer.selected = emptySet()
    }

    /** Dots and crosses that ended up as items of their own go back into their words. */
    fun tidyMarks() {
        val (tidy, n) = Perf.span("tidy_marks") { doc.tidyStrayMarks() }
        if (n == 0) return host.end("No stray dots or crosses found")
        wordLayer.selected = emptySet()
        edit { doc = tidy }
        say("Put $n dot(s) and cross(es) back into their words. Undo puts them back out.")
        if (prefs.autoRead) readTask.start(800)
    }

    fun copySelection() {
        val items = selectedItems()
        val words = items.filterIsInstance<DocWord>()
        // the ink itself, by paragraph, for [pasteInk] (in any of your documents)
        val ids = items.mapTo(HashSet()) { it.id }
        // what stands by itself (a drawing, words in a block) isn't in a paragraph: each goes in as one of its own
        val apart = doc.boxes.map { b -> b.items.filter { it.id in ids } }.filter { it.isNotEmpty() }
        val paras = doc.paragraphs.map { p -> p.items.filter { it.id in ids } }.filter { it.isNotEmpty() } + apart
        if (paras.isNotEmpty()) {
            val starts = paras.size == apart.size || doc.paragraphs.firstOrNull { p -> p.items.any { it.id in ids } }?.items?.firstOrNull()?.id == paras.first().first().id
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
        if (words.none { it.text?.text != null }) return say(if (paras.isNotEmpty() && words.isEmpty()) (if (items.size == 1) "Copied the drawing" else "Copied the drawings") else if (paras.isNotEmpty()) "Copied the ink (it hasn't been read, so no text)" else "Nothing to copy")
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Hone", text))
        say("Copied: $text")
    }

    /**
     * The copied ink goes in at the caret (or the end). Copied from the start of a
     * paragraph, it starts one here too; a numbered list it lands in or after carries on
     * counting through it, the numbers that change rewritten in your hand.
     */
    fun pasteInk() {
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
            say("Renumbered ${made.size} list item${if (made.size == 1) "" else "s"}")
        }
    }

    fun deleteSelection() {
        val ids = selectedItems().mapTo(HashSet()) { it.id }
        wordLayer.selected = emptySet()
        edit { doc = doc.remove(ids) }
    }

    /** The keys of the words and drawings selected, and everything on screen that can be ([ShownWord.box] is in the page's px). */
    var selection: Set<String>
        get() = wordLayer.selected
        set(v) { wordLayer.selected = v }
    val shownWords: List<ShownWord> get() = wordLayer.words
    fun wordAt(x: Float, y: Float): ShownWord? = wordLayer.wordAt(x, y)

    // ---------- where a drawing's ink is, for choosing it: its box is mostly empty ----------

    /** Drawings' strokes as laid out (document px), by key; for the layout [inkFor]. */
    private val inkOfKey = HashMap<String, List<InkStroke>>()
    private val pathOfKey = HashMap<String, android.graphics.Path>()
    private var inkFor: Laid? = null
    private fun inkOf(key: String): List<InkStroke> {
        val l = laid ?: return emptyList()
        if (inkFor !== l) {
            inkFor = l; inkOfKey.clear(); pathOfKey.clear()
            val owner = HashMap<Long, String>()
            for (f in l.doc.allFigures()) if (f.imageFile == null) { val k = Flow.figureKey(f.strokes); f.strokes.forEach { owner[it.id] = k } }
            for (s in l.strokes) owner[s.id]?.let { k -> (inkOfKey.getOrPut(k) { ArrayList() } as ArrayList).add(s) }
        }
        return inkOfKey[key].orEmpty()
    }
    /** How far (x, y) (the page's px) is from the ink of drawing [key]; a picture is ink all over. Past [most] it is only "further". */
    fun inkDistance(key: String, x: Float, y: Float, most: Float = Float.MAX_VALUE): Float {
        val ink = inkOf(key); if (ink.isEmpty()) return 0f
        return Detailing.nearest(dev.voidfemme.hone.core.Vec((x + across).toDouble(), (y + scroll).toDouble()), ink, most.toDouble()).toFloat()
    }
    /** How much of the ink of drawing [w] is where [holds] says (the page's px), 0 to 1; of a picture, whether its middle is. */
    fun inkShare(w: ShownWord, holds: (Float, Float) -> Boolean): Float {
        val ink = inkOf(w.key); if (ink.isEmpty()) return if (holds(w.box.centerX(), w.box.centerY())) 1f else 0f
        var n = 0; var got = 0
        fun look(x: Float, y: Float) { n++; if (holds(x - across, y - scroll)) got++ }
        // walked in even steps, so a straight line of two points counts for its length
        val step = Ui.dp(activity, 4f)
        for (s in ink) s.points.forEachIndexed { i, b ->
            if (i == 0 || s.filled && b.pressure <= 0f) look(b.x, b.y) else {
                val a = s.points[i - 1]; val m = (kotlin.math.hypot(b.x - a.x, b.y - a.y) / step).toInt()
                for (j in 1..m) look(a.x + (b.x - a.x) * j / m, a.y + (b.y - a.y) * j / m)
            }
        }
        return if (n == 0) 0f else got.toFloat() / n
    }
    /** The outline of drawing [key]'s ink (document px), to show it is chosen; null for a picture. */
    private fun inkPath(key: String): android.graphics.Path? {
        val ink = inkOf(key).ifEmpty { return null }
        return pathOfKey.getOrPut(key) { android.graphics.Path().also { p -> for (s in ink) { s.points.forEachIndexed { i, q -> if (i == 0 || s.filled && q.pressure <= 0f) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) }; if (s.points.size == 1) p.rLineTo(0.1f, 0f) } } }
    }
    fun selectedText(): String = wordLayer.selectedText()
    val canPaste: Boolean get() = inkClip != null
    val canUndo: Boolean get() = undo.isNotEmpty() || waiting || trials.moves?.any == true
    val canRedo: Boolean get() = (redo.isNotEmpty() || trials.moves?.canRedo == true) && !waiting
    /** The latest change undo and redo would go over, as something only itself while it is the latest. */
    internal val undoTop: Any? get() = undo.lastOrNull()
    internal val redoTop: Any? get() = redo.lastOrNull()

    /** Everything from [a] to [b] (keys), in reading order. */
    fun selectBetween(a: String, b: String) {
        val order = inReadingOrder()
        val i = order.indexOfFirst { it.key == a }; val j = order.indexOfFirst { it.key == b }
        if (i < 0 || j < 0) return
        selection = order.subList(minOf(i, j), maxOf(i, j) + 1).mapTo(HashSet()) { it.key }
    }

    /** What an operation on text acts on: the selection, or else the caret's paragraph (or the last). */
    fun target(): Set<Long> {
        val sel = selectedItems().mapTo(LinkedHashSet()) { it.id }
        if (sel.isNotEmpty()) return sel
        val p = cursorParagraph() ?: return emptySet()
        return doc.paragraphs[p].items.mapTo(LinkedHashSet()) { it.id }
    }

    // ---------- the eraser ----------

    /**
     * One rub, from touch to lift: the ink it can reach, and what has gone of it. [ink] is the page's
     * ([dx], [dy] px from where it is on the screen), [waits] what is still waiting to go in, where you wrote it.
     */
    private class Rub(val ink: List<InkStroke>, val waits: List<InkStroke>, val letters: Map<Long, List<Long>>, val dx: Float, val dy: Float) {
        /** By stroke, as [Rubbing.joined] gives it: however long you rub, it is no more than the ink there is. */
        val gone = HashMap<Long, List<ClosedRange<Double>>>()
        /** The strokes it has come near, in numbers. */
        val lines = HashMap<Long, Rubbing.Line>()
        val waiting: Set<Long> = waits.mapTo(HashSet()) { it.id }
        /** Marks it went over. */
        val marks = HashSet<Long>()
        /** What is left of the waiting ink it has touched, on the canvas. */
        val left = HashMap<Long, List<InkStroke>>()
        /** Something has gone since it was last shown: of the page's ink; of ink on the canvas. */
        var page = false; var canvas = false
        /** Filled shapes by stroke, with the eraser's way over each: x and y of both ends, piece by piece. */
        val over = HashMap<Long, ArrayList<Float>>()
        private val made = HashMap<Long, Damage.Cut>()
        fun cuts(size: Float): Map<Long, Damage.Cut> {
            for ((id, way) in over) if (made[id]?.way?.size != way.size) made[id] = Damage.Cut(way.toFloatArray(), size)
            return HashMap(made)
        }
        fun waitsLeft(): List<InkStroke> = waits.flatMap { s -> gone[s.id]?.let { g -> left.getOrPut(s.id) { Rubbing.left(s, g) } } ?: listOf(s) }
    }
    private var rub: Rub? = null

    /** The eraser's size, px. */
    val rubRadius: Float get() = Ui.dp(activity, prefs.eraserDp) / 2f

    /**
     * The eraser touches down. Until [rubDone] nothing on the page moves: words close up only
     * then. It reaches ink still waiting to go in as well, where you wrote it.
     */
    fun rubStart(): Boolean {
        if (loading != null || rewriting != null || tableEdit != null || tableAdding != null) return false
        if (frames != null) commitPending()
        // the last rub's change isn't laid out yet: it rubs on what is there now, and that is what shows
        if (laid?.doc !== doc) displayNow(null)
        val l = laid ?: return false
        commitTask.stop(); settleTask.stop()
        val own = HashSet<Long>(); val letters = HashMap<Long, List<Long>>()
        for (item in doc.items) when (item) {
            is DocWord -> if (item.group.key !in untouchable) {
                item.group.strokes.mapTo(own) { it.id }
                // a letter set in a typeface is outlines, one inside another: it goes whole
                val set = item.group.strokes.filter { FontInk.isFont(it) }
                for (s in set) letters[s.id] = set.filter { o -> minOf(s.extent[2], o.extent[2]) - maxOf(s.extent[0], o.extent[0]) > 0.5f * minOf(s.extent[2] - s.extent[0], o.extent[2] - o.extent[0]) }.map { it.id }
            }
            is DocFigure -> if (item.imageFile == null && (untouchable.isEmpty() || Flow.figureKey(item.strokes) !in untouchable)) item.strokes.mapTo(own) { it.id }
            is DocTable -> if (FlowResult.tableKey(item.id) !in untouchable) item.lines.mapTo(own) { it.id }
            is DocBox -> Unit
        }
        rub = Rub(frameInk(l) ?: l.strokes.filter { it.id in own }, heldInk() + pending, letters, shownAcross, shownScroll)
        liveLayer.invalidate()
        return true
    }

    /** The eraser goes from ([ax], [ay]) to ([bx], [by]) (the page's px). True when it took something, which shows at the next [rubShow]. */
    fun rubAlong(ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        val r = rub ?: return false
        val size = rubRadius
        var took = false
        fun over(ink: List<InkStroke>, dx: Float, dy: Float, page: Boolean) {
            val x0 = minOf(ax, bx) + dx; val x1 = maxOf(ax, bx) + dx; val y0 = minOf(ay, by) + dy; val y1 = maxOf(ay, by) + dy
            for (s in ink) {
                val reach = size + s.width / 2; val e = s.extent
                if (x1 + reach < e[0] || x0 - reach > e[2] || y1 + reach < e[1] || y0 - reach > e[3]) continue
                if (s.filled) {
                    if (Fills.meets(s, ax + dx, ay + dy, bx + dx, by + dy, size)) { r.over.getOrPut(s.id) { ArrayList() }.apply { add(ax + dx); add(ay + dy); add(bx + dx); add(by + dy) }; r.page = true; took = true }
                    continue
                }
                val hit = Rubbing.under(r.lines.getOrPut(s.id) { Rubbing.Line(s.points) }, ax + dx, ay + dy, bx + dx, by + dy, size)
                if (hit.isEmpty()) continue
                val whole = r.letters[s.id]
                if (whole != null) { for (id in whole) if (r.gone.put(id, WHOLE) !== WHOLE) took = true }
                else {
                    val was = r.gone[s.id].orEmpty()
                    if (hit.all { h -> was.any { h.start >= it.start && h.endInclusive <= it.endInclusive } }) continue
                    r.gone[s.id] = Rubbing.joined(s, was + hit); r.left.remove(s.id); took = true
                }
                if (page) r.page = true
                if (!page || awaiting.any { it.id == s.id }) r.canvas = true
            }
        }
        for (m in marks.shown) markPlace(m)?.let { p -> if (dev.voidfemme.hone.core.apparatus.distanceToSegment(p, Vec2(ax, ay), Vec2(bx, by)) <= size + 3 * density) r.marks += m.id }
        over(r.ink, r.dx, r.dy, true); over(r.waits, 0f, 0f, false)
        return took
    }

    /** Shows what has gone since the last time. The page's own ink is painted again only there, off the screen thread: ask once a frame, not for each of the pen's samples. */
    fun rubShow() {
        val r = rub ?: return
        if (r.page) { val cut = r.cuts(rubRadius); docInk.setGone(HashMap(r.gone), cut); liveLayer.gone = HashMap(r.gone); liveLayer.cut = cut }
        if (r.canvas) canvas?.setStrokes(awaiting.filter { it.id !in r.gone } + r.waitsLeft() + extraOnScreen())
        r.page = false; r.canvas = false
    }

    /** Lifted: what it took is gone, as one change; the words close up and are read again. */
    fun rubDone() {
        rubShow()
        val r = rub ?: return
        rub = null
        val cut = cutFills(r)
        if (r.gone.isEmpty() && cut.isEmpty()) {
            if (r.marks.isNotEmpty()) changeMarks { ms -> ms.filter { it.id !in r.marks } }
            if (r.waiting.isNotEmpty()) commitTask.start(prefs.holdPauseMs.toLong())
            display(); return
        }
        Perf.input("rub_out", "strokes" to r.gone.size)
        // ink that was still waiting goes in first, whole, so undo brings back all of it
        val joins = r.gone.keys.any { it in r.waiting }
        if (joins) commitPending() else if (r.waiting.isNotEmpty()) commitTask.start(prefs.holdPauseMs.toLong())
        wordLayer.selected = emptySet()
        Perf.span("rub_out") { frames.let { f -> edit { if (f != null) rubFrame(f, r.gone, cut) else doc = doc.rubbed(r.gone, docXf().toDouble(), cut); if (r.marks.isNotEmpty()) doc = doc.copy(marks = doc.marks.filter { it.id !in r.marks }) } } }
        // the page shows the rest of its own ink already, and goes on so until the change is laid out
        awaiting = awaiting.filter { it.id !in r.gone && it.id !in r.waiting } + if (joins) r.waitsLeft() else emptyList()
        awaitingUntil = Int.MAX_VALUE
        if (prefs.autoRead) readTask.start(1500)
    }

    /** What [r] leaves of each filled shape it went over, in the drawing's own ink; null when that is nothing. */
    private fun cutFills(r: Rub): Map<Long, InkStroke?> {
        if (r.over.isEmpty()) return emptyMap()
        val cuts = r.cuts(rubRadius); val shown = r.ink.filter { it.id in cuts }.associateBy { it.id }
        val out = HashMap<Long, InkStroke?>()
        for (f in doc.allFigures()) for (s in f.strokes + f.live.flatMap { it.frames.flatten() }) {
            val at = shown[s.id] ?: continue
            val a = s.extent; val b = at.extent
            // from where it lies on the page to its own ink
            val k = (if (a[2] - a[0] > a[3] - a[1]) (b[2] - b[0]) / (a[2] - a[0]) else (b[3] - b[1]) / maxOf(1e-3f, a[3] - a[1])).toDouble()
            if (k <= 0) continue
            val left = FillInk.without(at, cuts.getValue(s.id)).map { g -> g.map { v -> dev.voidfemme.hone.core.Vec(a[0] + (v.x - b[0]) / k, a[1] + (v.y - b[1]) / k) } }
            out[s.id] = if (left.isEmpty()) null else Fills.stroke(left, null, s.color, s.tags)
        }
        return out
    }

    /** Called off: everything it took is back. */
    fun rubCancel() {
        val r = rub ?: return
        rub = null
        docInk.setGone(emptyMap()); liveLayer.gone = emptyMap(); liveLayer.cut = emptyMap(); drawPending()
        if (r.waiting.isNotEmpty()) commitTask.start(prefs.holdPauseMs.toLong())
        display()
    }

    // ---------- filling a shape ----------

    /** Where the pen tapped to fill, on the sheet, waiting their turn: each is looked for on the page as the one before left it. */
    private val pours = ArrayDeque<android.graphics.PointF>()
    /** The drops of ink there, by the same places. */
    private val drops = java.util.IdentityHashMap<android.graphics.PointF, Bloom>()
    private var pouring = false

    /** Fills the shape drawn round ([x], [y]) (the page's px) in the colour drawings are made in; what is filled there already gets that colour. */
    fun fill(x: Float, y: Float) {
        if (loading != null || rewriting != null || tableEdit != null || tableAdding != null) return
        val at = android.graphics.PointF(x + across, y + scroll)
        docInk.drop(at.x, at.y, penColour(Mode.DOODLE))?.let { drops[at] = it }
        pours.addLast(at)
        if (!pouring) pour()
    }

    private fun pour(tries: Int = 0) {
        val at = pours.firstOrNull() ?: return
        // the outline just drawn counts
        commitPending()
        if (laid?.doc !== doc) displayNow(null)
        val l = laid
        if (l == null || l.doc !== doc || loading != null) { pours.clear(); drops.values.forEach(docInk::lift); drops.clear(); return }
        if (l.flow.tables.values.any { t -> t.cellAt(at.x.toDouble(), at.y.toDouble()) != null }) { host.wrong("Fill is for drawings: a table's cells can't be filled yet.", at = tapped(at)); return poured() }
        frames?.let { f -> return pourInto(l, FlipAt(f.id, f.part, f.at), at, tries, null) }
        turnedAt(l, at)?.let { (of, own) -> return pourInto(l, of, own, tries) { pourPage(l, at, tries) } }
        pourPage(l, at, tries)
    }

    /** Frame [n] of a drawing, or of a [part] of it. */
    private class FlipAt(val id: Long, val part: String?, val n: Int)
    /** The drawing that is shown at [at] (on the sheet) but was drawn elsewhere, and where in its ink as it was drawn that is. The front one. */
    private fun turnedAt(l: Laid, at: android.graphics.PointF): Pair<FlipAt, android.graphics.PointF>? {
        for (e in l.live.asReversed()) {
            val s = e.live?.takeIf { movedAway(it.key) } ?: continue
            val pose = poseOf(s); val back = android.graphics.Matrix(); if (!s.matrix(pose).invert(back)) continue
            val p = floatArrayOf(at.x, at.y); back.mapPoints(p)
            if (inkBox(s.ink(pose.frame))?.let { p[0] >= it.minX && p[0] <= it.maxX && p[1] >= it.minY && p[1] <= it.maxY } == true) return FlipAt(s.figure.id, s.live.part, pose.frame) to android.graphics.PointF(p[0], p[1])
        }
        return null
    }

    private fun pourPage(l: Laid, at: android.graphics.PointF, tries: Int) {
        // a drawing that is shown elsewhere just now isn't there
        val away = doc.liveFigures().filter { movedAway(Flow.figureKey(it.strokes)) }.flatMapTo(HashSet()) { f -> f.strokes.map { it.id } }
        val ink = l.strokes.filter { it.id in l.drawn && it.id !in away && it.points.isNotEmpty() }
        val on = chosenLayer(); val usual = newBlockLayer(); val ink0 = prefs.drawInk; val pg = l.pages
        val lies = lying(pg)
        val dp = Ui.dp(activity, 1f)
        val view = maxOf(surface.width, surface.height).toFloat()
        val gap = prefs.fillGapDp * dp
        pouring = true
        engine.run({
            FillInk.find(l.doc, ink, lies.map { it.second }, at.x, at.y, 2 * view, dp, gap, on, usual, HexColor.withAlpha(penColour(Mode.DOODLE), 0xff))
        }, urgent = true, name = "engine.fill") { r ->
            pouring = false
            // changed meanwhile (an undo, a word read): looked for again on the page as it is
            if (doc !== l.doc && tries < 3 && doc.id == l.doc.id && docXf().toDouble() == l.settings.xHeight) return@run pour(tries + 1)
            if (doc === l.doc) when (val got = r.getOrNull()) {
                is FillInk.Got.Shape -> {
                    val s = Fills.stroke(got.rings, ink0, penColour(Mode.DOODLE))
                    Perf.input("filled", "pts" to s.points.size)
                    spreads(s.id, ink0, at)
                    edit {
                        val into = got.into
                        if (into == null) inkBox(listOf(s))?.let { b -> standAlone(DocFigure(Doc.newId(), listOf(s)), b, pg, got.layer) }
                        else { val (box, lie) = lies[into]; redrawn(box, lie, Fills.into(lie, s, got.at), pg) }
                    }
                }
                is FillInk.Got.Again -> { spreads(got.stroke, ink0, at); edit { doc = doc.update(got.figure) { f -> (f as DocFigure).copy(strokes = f.strokes.map { s ->
                    if (s.id != got.stroke) s else s.withPoints(s.points, if (ink0 == null) s.tags - Tags.INK else s.tags + (Tags.INK to ink0.toString())) }) } } }
                is FillInk.Got.Nothing -> unfilled(got, at)
                null -> host.wrong("That couldn't be filled.", at = tapped(at))
            }
            poured()
        }
    }

    /** Fills in one frame of one drawing, at [at] of its ink as laid out; only its own lines close a shape off. [miss]: what else to try when they don't. */
    private fun pourInto(l: Laid, of: FlipAt, at: android.graphics.PointF, tries: Int, miss: (() -> Unit)?) {
        val fig = doc.find(of.id) as? DocFigure ?: return poured()
        if (!doc.isEditable(of.id)) { if (miss != null) return miss(); host.needs(Spot.LAYERS, "That's on a locked layer. Unlock it to change it.", at = tapped(at)); return poured() }
        val n = of.n; val b = FlipBook(fig, of.part); val place = sheetPlace(fig); val own = b.ink(n).filter { it.points.isNotEmpty() }; val box = inkBox(own)
        if (place == null || box == null) { if (miss != null) return miss(); host.wrong("Nothing is drawn in this frame yet.", at = tapped(at)); return poured() }
        if (frames != null) stopPlaying()
        // the frame as a drawing by itself, lying where it was drawn
        val alone = fig.copy(strokes = own, live = emptyList())
        val lie = Detailing.Lying(alone, box.minX * place.k + place.dx, box.maxY * place.k + place.dy, place.k)
        val seen = themed(own.map(place::of)); val byItself = doc.update(of.id) { alone }; val open = frames
        val ink0 = prefs.drawInk; val colour = penColour(Mode.DOODLE); val dp = Ui.dp(activity, 1f); val gap = prefs.fillGapDp * dp
        val view = maxOf(surface.width, surface.height).toFloat()
        pouring = true
        engine.run({ FillInk.find(byItself, seen, listOf(lie), at.x, at.y, 2 * view, dp, gap, null, null, HexColor.withAlpha(colour, 0xff)) }, urgent = true, name = "engine.fill") { r ->
            pouring = false
            if (doc !== l.doc && tries < 3 && doc.id == l.doc.id) return@run pour(tries + 1)
            if (doc === l.doc && frames === open && (open == null || open.at == n)) when (val got = r.getOrNull()) {
                is FillInk.Got.Shape -> {
                    val s = Fills.stroke(got.rings, ink0, colour)
                    Perf.input("filled", "pts" to s.points.size, "frame" to n)
                    val i = if (got.into == null) own.size else got.at
                    val mine = if (got.into == null) s.withPoints(s.points.map { p -> place.back(dev.voidfemme.hone.core.Vec(p.x.toDouble(), p.y.toDouble())).let { p.copy(x = it.x.toFloat(), y = it.y.toFloat()) } }) else Fills.into(lie, s, got.at).strokes[got.at]
                    spreads(mine.id, ink0, at)
                    edit { doc = doc.redrawn(of.id, b.put(n, mine, own.getOrNull(i - 1)?.id), letterOnPage()) }
                }
                is FillInk.Got.Again -> { spreads(got.stroke, ink0, at); edit { doc = doc.redrawn(of.id, b.repainted(n, got.stroke) { s -> s.withPoints(s.points, if (ink0 == null) s.tags - Tags.INK else s.tags + (Tags.INK to ink0.toString())) }, letterOnPage()) } }
                is FillInk.Got.Nothing -> if (got.why != null) { if (miss != null) return@run miss(); unfilled(got, at) }
                null -> host.wrong("That couldn't be filled.", at = tapped(at))
            }
            poured()
        }
    }

    /** Where the pen tapped, [at] on the sheet. */
    private fun tapped(at: android.graphics.PointF): Spot { val r = Ui.dp(activity, 12f); return Spot.page(this, round = true) { RectF(at.x - r, at.y - r, at.x + r, at.y + r).apply { offset(-across, -scroll) } } }
    /** [p]'s tip, its dot, and the red line of the meeting nearest its tip that keeps it from being linked. */
    private fun tipOf(p: ChainPivot) = instrument { if (pivots.chain.byId(p.id) === p) pivots.chain.tip(p) else null }
    internal fun dotOf(p: ChainPivot) = instrument { if (pivots.chain.byId(p.id) === p) p.centre.value else null }
    private fun meetingBy(p: ChainPivot): Spot? {
        val q = pivots.chain.pivots.filter { it !== p }.minByOrNull { it.centre.value.distanceTo(pivots.chain.tip(p)) }
        fun joint() = pivots.chain.joints().let { all -> all.firstOrNull { p.id == it.from || p.id == it.to } ?: all.firstOrNull { q != null && (q.id == it.from || q.id == it.to) } }
        return if (joint() == null) null else instrument { joint()?.at }
    }
    /** Something small on the instruments, at a place in their dp. */
    private fun instrument(at: () -> Vec2?) = Spot.screen(round = true) { at()?.let { v -> val d = activity.resources.displayMetrics.density; RectF((v.x - 16) * d, (v.y - 16) * d, (v.x + 16) * d, (v.y + 16) * d) } }

    /** What is selected, as one box, the page's px. */
    private fun selectedRect(): RectF? = wordLayer.words.filter { it.key in wordLayer.selected }.map { it.box }.takeIf { it.isNotEmpty() }?.let { b -> RectF(b[0]).apply { b.forEach { union(it) } } }

    /** Nothing was filled at [at]: why, and, when a shape is only open too wide, where. */
    private fun unfilled(got: FillInk.Got.Nothing, at: android.graphics.PointF) {
        val why = got.why ?: return
        val o = Ui.dp(activity, 10f)
        val gap = got.open?.let { g -> Spot.page(this, round = true) { RectF(g).apply { inset(-o, -o); offset(-across, -scroll) } } }
        host.wrong(why, at = tapped(at), cure = gap)
    }

    /** What the first of [pours] filled, stroke [id], is about to be laid out in [ink]: it spreads from [from], its own ink's place on the sheet. */
    private fun spreads(id: Long, ink: Int?, from: android.graphics.PointF) { pours.firstOrNull()?.let(drops::remove)?.fills(id, ink?.toString(), from.x, from.y) }

    private fun poured() { pours.removeFirstOrNull()?.let(drops::remove)?.let(docInk::lift); if (pours.isNotEmpty()) pour() }

    // ---------- styles, for the words and paragraphs of [ids] ----------

    /** Bold, italic, underline, strike, ink, highlight: any change to the words' style. */
    fun style(ids: Set<Long>, f: (WordStyle) -> WordStyle) = edit { doc = doc.styled(ids, f) }

    /** Heading level 1 to 3, or 0 for plain text. */
    fun heading(ids: Set<Long>, level: Int) = edit { for (p in doc.paragraphsOf(ids)) doc = doc.withHeading(p, level) }

    /** The paragraphs as quotes, or (if they all are) not. */
    fun quote(ids: Set<Long>) {
        val ws = doc.paragraphsOf(ids).flatMap { p -> p.items.filterIsInstance<DocWord>() }
        val on = ws.isNotEmpty() && ws.all { it.style.quote }
        edit { doc = doc.styled(ws.mapTo(HashSet()) { it.id }) { it.copy(quote = !on) } }
    }

    /** The paragraphs [by] levels further in (or out). */
    fun indent(ids: Set<Long>, by: Int) = edit { for (i in ids.mapNotNull { doc.position(it)?.first }.toSet()) doc = doc.withIndent(i, by) }

    /** Everything but links back to plain: marks, colours, quotes, headings. */
    fun clearStyle(ids: Set<Long>) = edit {
        for (p in doc.paragraphsOf(ids)) doc = doc.withHeading(p, 0)
        doc = doc.styled(ids) { it.copy(bold = false, italic = false, underline = false, strike = false, ink = null, highlight = null, quote = false) }
    }

    /** Item [id] starts a new paragraph, or its paragraph joins the one before. */
    fun startParagraph(id: Long) = edit { doc = doc.breakBefore(id) }
    fun joinParagraph(id: Long) = edit { doc = doc.joinBefore(id) }

    // ---------- drawings, free blocks and layers ----------

    /** The drawing in the line of text like a big word, or staying where it is put. */
    fun inLine(fig: DocFigure, on: Boolean) {
        val box = doc.boxOf(fig.id)
        if (on && box != null) unbox(box)
        else if (box == null) edit { doc = doc.update(fig.id) { (it as DocFigure).copy(wrap = if (on) Wrap.INLINE else Wrap.BLOCK) } }
    }

    /** Whether text makes room for free block [box], or runs under it. */
    fun wrapText(box: DocBox, on: Boolean) = edit { doc = doc.update(box.id) { (it as DocBox).copy(wrapText = on) } }

    /** The size of a drawing against how it was drawn. */
    fun scaleFigure(fig: DocFigure, scale: Double) = edit { doc = doc.update(fig.id) { (it as DocFigure).copy(scale = scale.coerceIn(DRAWN_LEAST, DRAWN_MOST)) } }

    /** A drawing [by] times as large, growing up and to the right of its lower left corner; its block grows with it. */
    fun growFigure(fig: DocFigure, by: Double) = edit {
        val to = (fig.scale * by).coerceIn(DRAWN_LEAST, DRAWN_MOST)
        doc = doc.update(fig.id) { (it as DocFigure).copy(scale = to) }
        doc.boxOf(fig.id)?.takeIf { it.items.size == 1 }?.let { b -> doc = doc.update(b.id) { (it as DocBox).copy(width = (b.width - 1.0) * to / fig.scale + 1.0) } }
    }

    /** The colour of the selected drawings is being picked: they show it as it is, without the mark over them. */
    var pickingColour: Boolean
        get() = wordLayer.showsInk
        set(on) { wordLayer.showsInk = on }
    /** Every line of a drawing in one colour, or (null) the theme's. What is filled keeps its own, unless there is nothing else. A picture's frame is left alone. */
    fun colourFigure(fig: DocFigure, c: Int?) = colourFigures(listOf(fig), c)
    /** The same for several, undone in one step. */
    fun colourFigures(figs: List<DocFigure>, c: Int?) = edit {
        for (fig in figs) doc = doc.update(fig.id) { f ->
            val lines = (f as DocFigure).strokes.any { !it.filled }
            fun inked(st: InkStroke) = if (st.tags[Tags.KIND] == Tags.PICTURE || st.filled && lines) st
                else st.withPoints(st.points, if (c == null) st.tags - Tags.INK else st.tags + (Tags.INK to c.toString()))
            f.copy(strokes = f.strokes.map(::inked), live = f.live.map { l -> l.moved(::inked) { it } })
        }
    }

    /** In front of, or behind, everything else on its layer. */
    fun toFront(ids: List<Long>) = edit { doc = doc.toFront(ids) }
    fun toBack(ids: List<Long>) = edit { doc = doc.toBack(ids) }

    fun addLayer(name: String = doc.newLayerName()): Int {
        var made = activeLayer
        edit { val (d, id) = doc.addLayer(name, above = activeLayer); doc = d; made = id }
        activeLayer = made
        return made
    }
    fun nameLayer(id: Int, name: String) { if (name.isNotBlank()) edit { doc = doc.renameLayer(id, name.trim()) } }
    /** Layer [id] moved [by] places up the stack (or down). */
    fun moveLayer(id: Int, by: Int) = edit { doc = doc.shiftLayer(id, by) }
    fun showLayer(id: Int, on: Boolean) { edit { doc = doc.setLayerVisible(id, on) }; if (!on) selection = emptySet() }
    fun lockLayer(id: Int, on: Boolean) { edit { doc = doc.setLayerLocked(id, on) }; if (on) selection = emptySet() }
    fun mergeLayerDown(id: Int) {
        val below = doc.layers.getOrNull(doc.layerIndex(id) - 1) ?: return
        edit { doc = doc.mergeDown(id) }
        activeLayer = below.id; layerChosenIn = null
    }
    /** Removes the layer and what is on it. */
    fun removeLayer(id: Int) {
        edit { doc = doc.removeLayer(id) }
        if (doc.layer(activeLayer) == null) { activeLayer = doc.newItemLayer(null) ?: Layers.TEXT; layerChosenIn = null }
        selection = emptySet()
    }
    /** How many things are on each layer. */
    fun layerCounts(): Map<Int, Int> = doc.stack().groupingBy { it.layer }.eachCount()

    // ======================================================================
    // pictures and files
    // ======================================================================

    /** Choose a picture (any app that offers images: files, a gallery); it goes in at the cursor, or at the end. */
    fun pickPicture() {
        commitPending()
        runCatching {
            pickPictureFile.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"))
        }.onFailure { host.failed("No app here offers pictures") }
    }

    /** The clipboard's picture, at the cursor or at the end. */
    fun pastePicture() { clipboardPicture()?.let { addPicture(it) } ?: host.end("There's no picture to paste") }

    // Registered as the page is made, always in this order: that is how a result finds its way back if Android remade the activity meanwhile.
    private val pickPictureFile = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val under = pictureUnder
        pictureUnder = null
        chosen(r)?.let { addPicture(it, under) }
    }

    private val pickLinkFile = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val ids = linkFileFor
        linkFileFor = null
        val uri = chosen(r)
        if (ids != null && uri != null) {
            // kept: the link still opens it after a restart
            runCatching { activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            Perf.input("link_file")
            edit { doc = doc.linked(ids, uri.toString()) }
        }
    }

    private val savePdfFile = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = pdfToSave
        pdfToSave = null
        val uri = chosen(r)
        if (d != null && uri != null) {
            runCatching { activity.contentResolver.openOutputStream(uri)?.use { PaperFiles.writePdf(d, it, engine.store.imageFile("x").parentFile, pdfPoses) } ?: error("no stream") }
                .onSuccess { say("Saved the PDF") }.onFailure { host.failed("Couldn't write the PDF") }
        }
    }

    /** The file chosen, or null if the chooser was closed without one. */
    private fun chosen(r: ActivityResult): android.net.Uri? = r.data?.data?.takeIf { r.resultCode == android.app.Activity.RESULT_OK }

    /**
     * Adds the picture at [uri] (copied in with your documents). With [under] (apparatus px, from
     * [ApparatusLayer.underLegs]) it goes just under the calipers' legs, as wide as they read;
     * otherwise in at the cursor, or at the end.
     */
    fun addPicture(uri: android.net.Uri, under: RectF? = null) {
        val mime = activity.contentResolver.getType(uri) ?: "image/jpeg"
        val ext = when { "png" in mime -> "png"; "webp" in mime -> "webp"; "gif" in mime -> "gif"; else -> "jpg" }
        val xh = sourceXHeight()
        busy.run(engine, "Adding the picture…", {
            // a copy kept with your documents, so the picture stays if the original moves
            val name = activity.contentResolver.openInputStream(uri)!!.use { engine.store.addImage(it, ext) }
            val b = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(engine.store.imageFile(name).path, b)
            if (b.outWidth <= 0 || b.outHeight <= 0) error("not a picture")
            // about two dozen letters wide to start with (resize it like any drawing); under the calipers, as wide as they read
            val w = under?.width()?.toDouble()?.takeIf { it > 1.0 } ?: (26.0 * xh)
            DocFigure.picture(name, w, w * b.outHeight / b.outWidth)
        }, name = "picture.add") { r ->
            val fig = r.getOrNull() ?: return@run host.failed("Couldn't add that picture")
            Perf.input("picture_add")
            if (under != null) {
                val frame = fig.strokes.first().points
                placePictureUnder(fig, under, (frame.maxOf { it.y } - frame.minOf { it.y }).toDouble())
                return@run
            }
            edit {
                val c = caret?.takeIf { doc.find(anchorOf(it)) != null }
                // at the cursor it sits in the line, about two lines tall; with no cursor it is
                // pinned where it lands, like any drawing
                val h = fig.strokes.firstOrNull()?.points?.let { p -> (p.maxOf { it.y } - p.minOf { it.y }).toDouble() } ?: xh
                val inLine = fig.copy(wrap = Wrap.INLINE, scale = minOf(1.0, 2.5 * xh / maxOf(h, 1.0)))
                doc = if (c != null) doc.insert(c, listOf(inLine)) else doc.insert(Where.EndNewParagraph, listOf(fig))
                if (c != null) caret = Where.After(fig.id)
                returns = 0
            }
        }
    }

    // ---------- a copy to take elsewhere ----------

    enum class Export { MARKDOWN, TEXT, SVG }

    private fun exportName(d: Doc) = d.title().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(50).ifEmpty { d.id }
    private fun exportDir() = (activity.getExternalFilesDir("export") ?: activity.filesDir).apply { mkdirs() }
    // on paper: text reads box by box, top to bottom; hidden layers stay out
    private fun forExport(): Doc { save(); return gathering.fill(doc.withoutHidden(), null, sourceXHeight()).doc.inReadingOrder() }

    /** A copy as Markdown (tags as front matter), plain text (a Tags line first) or the handwriting as SVG: saved, and handed to the host. */
    fun export(how: Export): java.io.File {
        val d = forExport()
        val (text, mime, ext) = when (how) {
            Export.MARKDOWN -> Triple(d.toMarkdown(html = true, frontMatter = true), "text/markdown", "md")
            Export.TEXT -> Triple(d.toPlainTextWithTags(), "text/plain", "txt")
            Export.SVG -> Triple(d.toSvg(pose = posesNow()), "image/svg+xml", "svg")
        }
        val f = java.io.File(exportDir(), "${exportName(d)}.$ext")
        f.writeText(text)
        host.send(d.title(), text, mime)
        say("Saved a copy at ${f.path}")
        return f
    }

    /** A copy handed to another app. */
    fun share(how: Export) {
        val f = export(how)
        val uri = androidx.core.content.FileProvider.getUriForFile(activity, activity.packageName + ".files", f)
        val mime = mimeOf(how)
        activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, f.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(null, uri) }, doc.title()))
    }
    private fun mimeOf(how: Export) = when (how) { Export.MARKDOWN -> "text/markdown"; Export.TEXT -> "text/plain"; Export.SVG -> "image/svg+xml" }

    private var copyToSave: java.io.File? = null
    private val saveCopyFile = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val f = copyToSave; copyToSave = null
        val uri = chosen(r)
        if (f != null && uri != null) runCatching { activity.contentResolver.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } } ?: error("no stream") }
            .onSuccess { say("Saved ${f.name}") }.onFailure { host.failed("Couldn't write it there") }
    }

    private val pickBringIn = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        chosen(r)?.let { uri -> bringIn({ activity.contentResolver.openInputStream(uri) ?: throw BringIn.BadFile("That file can't be opened.") }) }
    }

    /** A copy saved in a place you choose. */
    fun saveCopy(how: Export) {
        val f = export(how); copyToSave = f
        // with nowhere to choose, the copy in the app's own folder is what there is, and where that is has been said
        runCatching { saveCopyFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mimeOf(how)).putExtra(Intent.EXTRA_TITLE, f.name)) }
    }

    /** The pages at their size as a PDF, to a place you choose. Only for a document on paper. */
    fun exportPdf() {
        val d = forExport()
        if (d.meta.page == null) return host.needs(Spot.PAPER, "Only a document on paper can be a PDF")
        pdfToSave = d; pdfPoses = posesNow()
        val name = exportName(d)
        runCatching {
            savePdfFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
                .putExtra(Intent.EXTRA_TITLE, "$name.pdf"))
        }.onFailure {
            // nowhere to choose: into the app's export folder
            val f = java.io.File(exportDir(), "$name.pdf")
            runCatching { f.outputStream().use { PaperFiles.writePdf(d, it, engine.store.imageFile("x").parentFile, pdfPoses) } }
                .onSuccess { say("Saved the PDF at ${f.path}") }.onFailure { host.failed("Couldn't write the PDF") }
        }
    }

    // ======================================================================
    // checkpoints
    // ======================================================================

    /** The checkpoint as a new document of its own; this one stays as it is. */
    fun openCheckpointCopy(c: PageStore.Checkpoint) {
        save()
        DocIo.run({
            val nid = DocIo.newId(engine.store)
            val d = engine.store.loadCheckpoint(c, nid)
            val df = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
            d.copy(created = System.currentTimeMillis(), meta = d.meta.copy(title = d.title() + " (from " + df.format(java.util.Date(c.at)) + ")"))
        }) { r ->
            val d = r.getOrNull() ?: return@run host.failed("Couldn't open that checkpoint")
            DocIo.save(engine.store, d)
            Perf.input("checkpoint_copy")
            openDoc(d.id)
        }
    }

    /** The document put back as the checkpoint has it; how it is now saved as a checkpoint first. */
    fun restoreCheckpoint(c: PageStore.Checkpoint) {
        save()
        val id = doc.id
        DocIo.run({
            engine.store.saveCheckpoint(id, "before restoring")
            engine.store.loadCheckpoint(c, id)
        }) { r ->
            val d = r.getOrNull() ?: return@run host.failed("Couldn't restore that checkpoint")
            Perf.input("checkpoint_restore")
            edit { doc = d }
            say("Restored. How it was just before is a checkpoint too.")
        }
    }

    /** Once a day, opening a document keeps a checkpoint of it (when it's changed since the last). */
    private fun dailyCheckpoint(id: String) {
        DocIo.run({
            val last = engine.store.checkpoints(id).firstOrNull()
            val f = java.io.File(java.io.File(activity.filesDir, "docs"), "$id.json")
            if (f.isFile && (last == null || (System.currentTimeMillis() - last.at > 20 * 3600_000L && f.lastModified() > last.at)))
                engine.store.saveCheckpoint(id, "daily")
        }) {}
    }

    /**
     * Saved copies of this document to go back to: made when you ask, once a day when it is
     * opened, and before a restore (so a restore can be undone).
     */
    fun checkpoints(done: (List<PageStore.Checkpoint>) -> Unit) {
        save()
        val id = doc.id
        DocIo.run({ engine.store.checkpoints(id) }) { r -> done(r.getOrNull().orEmpty()) }
    }

    /** Keeps a copy now. [done]: whether there was anything saved to keep. */
    fun saveCheckpoint(done: (Boolean) -> Unit = {}) {
        save()
        val id = doc.id
        DocIo.run({ engine.store.saveCheckpoint(id, "saved by hand") }) { r -> done(r.getOrNull() != null) }
    }

    // ======================================================================
    // find and replace
    // ======================================================================

    private var findOpen = false
    private var findQuery = ""
    private var findCase = false
    var findMatches: List<dev.voidfemme.hone.core.Find.Match> = emptyList()
        private set

    var findIndex = 0
        private set

    private var findFor: Doc? = null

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
        if (scrollTo && findMatches.isNotEmpty()) {
            val r = rects[findIndex]
            val h = canvas?.view?.height ?: return
            // a third of the way down, if it's not on screen already
            val aside = inSight(r.left, r.right)
            if (r.top < 0f || r.bottom > h * 0.8f) { scroll += r.centerY() - h / 3f; display() } else if (aside) display()
        }
    }

    fun stepFind(by: Int) {
        if (findMatches.isEmpty()) return
        findIndex = (findIndex + by + findMatches.size) % findMatches.size
        refreshFind(scrollTo = true)
    }

    /**
     * The current match (or [all] of them) replaced: by [text] written in your hand, keeping
     * the punctuation around each match, or by the handwriting you copied ([useInk]).
     */
    fun replaceFound(text: String, useInk: Boolean, all: Boolean) {
        // found on a locked layer: shown, but not replaced
        val targets = (if (all) findMatches else listOfNotNull(findMatches.getOrNull(findIndex))).filter { m -> m.ids.all { doc.isEditable(it) } }
        if (targets.isEmpty()) return host.needs(Spot.LAYERS, "Nothing to replace: that's on a locked layer")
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
            return say("Replaced ${targets.size} with the copied ink")
        }
        if (text.isBlank()) return host.needs(Spot.named("put in its place"), "Type what goes in their place")
        val (xh, slant, color, width) = typeStyle()
        busy.run(engine, "Writing…", {
            targets.map { m -> m to engine.type(dev.voidfemme.hone.core.Find.replaced(m, text), xh, slant, color, width) }
        }, name = "engine.replace") { r ->
            val made = r.getOrNull() ?: return@run
            made.firstOrNull { it.second.missing.isNotEmpty() }?.let { return@run host.lettersMissing(it.second.missing) }
            edit {
                for ((m, res) in made) {
                    val first = doc.find(m.ids.first()) as? DocWord ?: continue
                    val words = res.words.map { it.copy(size = first.size, style = first.style) }
                    doc = doc.replace(m.ids.toSet(), words)
                }
            }
            findFor = null
            say("Replaced ${made.size}")
        }
    }

    /** Finds words by what they say (whole words, a few in a row); [found] and [foundAt] say how it went. */
    fun find(query: String, matchCase: Boolean = false) {
        if (!findOpen) commitPending()
        findOpen = true
        findQuery = query; findCase = matchCase
        findFor = null; findIndex = 0
        refreshFind(scrollTo = true)
    }
    val found: Int get() = findMatches.size
    val foundAt: Int get() = if (findMatches.isEmpty()) -1 else findIndex

    fun endFind() {
        findOpen = false
        wordLayer.found = emptyList(); wordLayer.foundCurrent = -1
        findFor = null
        stateChanged()
    }

    // ======================================================================
    // typing in your hand, or in a typeface
    // ======================================================================

    /** Letter size, lean, colour and pen width for words made to sit among yours. */
    fun typeStyle(): TypeStyle {
        val ws = doc.words.filter { !it.isMade() }
        val slant = ws.map { it.metrics.slant }.sorted().let { if (it.isEmpty()) 0.2 else it[it.size / 2] }
        val strokes = ws.flatMap { it.main }
        val width = strokes.map { it.width }.sorted().let { if (it.isEmpty()) Ui.dp(activity, prefs.strokeWidthDp) else it[it.size / 2] }
        val color = strokes.firstOrNull()?.color ?: Ui.theme.ink
        return TypeStyle(sourceXHeight(), slant, color, width)
    }

    data class TypeStyle(val xh: Double, val slant: Double, val color: Int, val width: Float)

    /** Words just typed, which land with the soft settle the next time the page is laid out. */
    private val arriving = HashSet<Long>()

    /**
     * [text] written in your hand (or set in a typeface, if that's what you chose or the words
     * replaced were): in place of [replace], or at the caret, or at the end. [quiet]: not
     * as a [busy] job (typing straight onto the page). [done] runs once the words are in.
     */
    fun typeIn(text: String, replace: Set<Long>?, quiet: Boolean = false, how: String? = null, done: () -> Unit = {}) {
        val (xh, slant, color, width0) = typeStyle()
        // typed words are a typeface's, plain, unless you choose your hand; retyping keeps how they were set
        val font = when {
            how != null -> how.takeIf { it != "hand" }
            replace != null -> doc.words.filter { it.id in replace }.firstNotNullOfOrNull { it.main.firstOrNull()?.tags?.get(Tags.FONT) }
            else -> prefs.typeFont.takeIf { it != "hand" }
        }
        // a typeface's words are painted filled; this width only adds weight to them (the setting type-weight)
        val width = if (font != null) maxOf(0.5f, width0 * prefs.typeWeight) else width0
        Perf.input("type", "chars" to text.length)
        fun finish(r: Result<dev.voidfemme.hone.core.Typing.Result>) {
            val res = r.getOrNull()
            if (res == null) return done()
            if (res.missing.isNotEmpty()) {
                if (quiet) say("Couldn't write: ${res.missing.joinToString(" ")}") else host.lettersMissing(res.missing)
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

    /** Words typed and waiting to be written (text, then a return after it), in order. */
    private val typeQueue = java.util.ArrayDeque<Pair<String, Boolean>>()
    private var typeBusy = false
    private val emptyLetters by lazy { dev.voidfemme.hone.core.LetterLibrary() }

    /** The selected words, if they are all typed ones. */
    fun selectedTypedWords(): List<DocWord> {
        val ids = selectedItems().filterIsInstance<DocWord>().map { it.id }.toSet()
        val sel = doc.words.filter { it.id in ids }
        return if (sel.isNotEmpty() && sel.all { w -> w.main.any { it.tags[Tags.TYPED] == "1" } && w.text?.text != null }) sel else emptyList()
    }

    /** Typed text up to a space or return, queued so words land in the order typed. */
    fun enqueueTyped(chunk: String) {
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
            say("↵  End of the list")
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

    /** The typefaces typed words can be set in: id and name. "hand" writes them with your letters. */
    val fonts get() = listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono", "cursive" to "Cursive", "hand" to "In my hand") + Fonts.all.map { it.id to it.name }
    fun fontFace(id: String): android.graphics.Typeface = when (id) {
        "serif" -> android.graphics.Typeface.SERIF
        "mono" -> android.graphics.Typeface.MONOSPACE
        "cursive" -> android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL)
        "hand" -> Ui.letter
        else -> Fonts.typeface(id) ?: android.graphics.Typeface.SANS_SERIF
    }

    /** The typeface for new typed words. */
    var typeFont: String
        get() = prefs.typeFont
        set(v) { prefs.typeFont = v; stateChanged() }

    /** Typed words [words] set in typeface [font] instead (or in your hand). */
    fun refont(words: List<DocWord>, font: String) {
        if (words.isNotEmpty()) typeIn(words.joinToString(" ") { it.text?.text ?: "" }, words.map { it.id }.toSet(), how = font)
    }

    // ======================================================================
    // tables
    // ======================================================================

    /** A drawing that looks like a table (it is marked until it is made one), and its grid as laid out. */
    class TableCand(val figure: Long, val grid: TableGrid)

    /** Drawings on the page that look like tables. */
    var tableCands: List<TableCand> = emptyList()
        private set

    private var tableCandsFor: Laid? = null
    /** The drawing being made into a table ([openTable]): lines drawn now join it, until [makeTable]. */
    var tableEdit: TableCand? = null
        private set

    /** A made table you're adding lines to. */
    var tableAdding: Long? = null
        private set

    /** The made table being worked on, and the cell in it that rows and columns are added at or removed from. */
    var tableOpen: Pair<Long, Int>? = null
    /** Lines drawn for [tableEdit] or [tableAdding], where they're shown (no scroll). */
    private val tableExtra = ArrayList<InkStroke>()
    /** The table being dragged up or down the page. */
    private var movingTable: Long? = null

    private fun extraOnScreen(): List<InkStroke> =
        if (tableExtra.isEmpty()) emptyList() else tableExtra.map { st -> st.withPoints(st.points.map { it.copy(x = it.x - across, y = it.y - scroll) }) }

    /** Each drawn line's straight pieces, for [findTables]: a layout hands back the same points for ink that hasn't moved, and what they are doesn't change. */
    private var rulesOf = java.util.IdentityHashMap<List<InkPoint>, List<dev.voidfemme.hone.core.Rule>>()
    private var rulesAt = 0.0

    private fun findTables(l: Laid): List<TableCand> {
        val was = rulesOf.takeIf { rulesAt == l.settings.xHeight }
        val now = java.util.IdentityHashMap<List<InkPoint>, List<dev.voidfemme.hone.core.Rule>>()
        fun pieces(s: InkStroke, xh: Double) = (was?.get(s.points) ?: Tables.pieces(s, xh).orEmpty()).also { now[s.points] = it }
        val byId = l.strokes.associateBy { it.id }
        // drawings in the text, and drawings that stay where they were drawn (free blocks): a table
        // drawn in two goes, or left unmade and pinned when the document was opened again, is still found
        val figures = doc.paragraphs.flatMap { it.items } + doc.boxes.flatMap { it.items }
        return figures.filterIsInstance<DocFigure>().filter { it.strokes.size >= 2 && it.imageFile == null && it.strokes.none { s -> s.filled } && !Detailing.shaded(it, l.settings.xHeight) && Flow.figureKey(it.strokes) !in untouchable }.mapNotNull { f ->
            Tables.detect(f.strokes.mapNotNull { byId[it.id] }, l.settings.xHeight, ::pieces)?.let { TableCand(f.id, it.grid) }
        }.also { rulesOf = now; rulesAt = l.settings.xHeight }
    }

    private fun rectOf(b: Box, dy: Float) = RectF(b.minX.toFloat() - across, b.minY.toFloat() + dy, b.maxX.toFloat() - across, b.maxY.toFloat() + dy)

    /** Drawings that look like tables are marked; so is a made table while it is being worked on. */
    private fun refreshTables(l: Laid) {
        // what's locked or hidden, for this document (display() asks again later; it's kept per document)
        offLimits(l)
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

    fun undoTableLine() {
        if (tableExtra.isEmpty()) return
        tableExtra.removeAt(tableExtra.size - 1)
        drawPending()
    }

    /** Lines drawn on a made table join it: from where it's shown back to where it was drawn. */
    fun finishAddingLines() {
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

    fun endTableEdit() {
        tableEdit = null
        tableAdding = null
        tableOpen = null
        movingTable = null
        tableExtra.clear()
        stateChanged()
        display()
    }

    /**
     * The drawing being worked on ([tableEdit], and any lines added) becomes a table: your lines stay yours and
     * stretch with the cells, each cell wraps its own words and grows taller for them, and
     * words already sitting inside a cell move into it.
     */
    fun makeTable() {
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
        val found = Tables.detect(fig.strokes + added, xh) ?: return host.wrong("That still doesn't look like a table. Draw the missing lines.", at = Spot.page(this) { shownWords.firstOrNull { it.key == Flow.figureKey(fig.strokes) }?.box })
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
        say("A table: ${found.grid.columns} × ${found.grid.rowCount}. Write in a cell.")
    }

    /** The table cell under a point on screen (table id and cell), for ink written there. */
    fun cellAtScreen(x: Double, y: Double): Pair<Long, Int>? {
        val f = touchFlow ?: return null
        for ((id, g) in f.tables) g.cellAt(x, y)?.let { return id to it }
        return null
    }

    /** The cell of table [id] the caret is in, or null. */
    fun caretCell(id: Long): Int? {
        val c = caret ?: return null
        if (c is Where.InCell) return c.cell.takeIf { c.table == id }
        val t = doc.tables.firstOrNull { it.id == id } ?: return null
        val a = anchorOf(c)
        return t.cells.indexOfFirst { cell -> cell.any { it.id == a } }.takeIf { it >= 0 }
    }

    /** Table [id] moved by ([dx], [dy]) px so far; when [done] it goes between the paragraphs nearest to where it is. */
    fun dragTable(id: Long, dx: Float, dy: Float, done: Boolean) {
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
            if (kotlin.math.abs(dx) < Ui.dp(activity, 4f) && kotlin.math.abs(dy) < Ui.dp(activity, 4f)) return display()
            floatTableAt(id, own.minX + dx + across, own.minY + dy + scroll)
            return
        }
        if (kotlin.math.abs(dy) < Ui.dp(activity, 8f)) return display()
        val at = paragraphBelow(own.minY + dy, id)
        edit { doc = doc.moveBlock(id, at) }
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
    fun floatTableAt(id: Long, x: Double, y: Double) {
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

    /** A table's lines (in the coordinates of the page as written) as a drawing where you drew it (see [tableCands]). */
    private fun placeDrawing(lines: List<InkStroke>, instead: Set<Long> = emptySet()) {
        fun put(f: () -> Unit) = edit { if (instead.isNotEmpty()) doc = doc.remove(instead); f() }
        val box = Box.of(lines.flatMap { p -> p.points.map { dev.voidfemme.hone.core.Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return
        val X = docXf().toDouble()
        val fig = DocFigure(Doc.newId(), onSheet(lines).map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TABLE)) }, Wrap.BLOCK)
        // on paper, away from any box of text: a box of its own, where it was drawn
        val pg = laid?.pages
        // drawn while drawing, or with the text locked or hidden: the lines stay a drawing of their own, where they were drawn
        if (!doc.textWritable() || lines.any { it.tags[Tags.KIND] == Tags.DOODLE }) {
            val s = flowSettings(0.0)
            val spot = DocWrite.figureSpot(onSheet(box), s.margin * X, s.top, X)
            if (pg != null && doc.meta.page != null) {
                val (p, x, _) = pg.onPage(box.minX + across, box.minY + scroll)
                val y = (box.maxY + scroll - pg.breaks.pageTop(p)) / X - 2.0
                put { doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), x, y, box.width / X + 1.0, layer = newBlockLayer()); doc = doc.moveBoxTo(doc.boxes.last().id, p, x, y) }
            } else put { doc = doc.insert(Where.End, listOf(fig)).place(setOf(fig.id), spot.x, spot.y, spot.width, wrapText = true, layer = newBlockLayer()) }
            return
        }
        if (pg != null && doc.meta.page != null && pg.frameAt(box.minX + across, box.minY + scroll, 2.0 * X) == null) {
            val (p, x, y) = pg.onPage(box.minX + across, box.minY + scroll)
            put { doc = doc.addFrame(DocFrame(Doc.newId(), p, x, maxOf(0.0, y), maxOf(8.0, box.width / X + 1.0)), listOf(fig)) }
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
        put { doc = doc.insert(where, listOf(fig)).let { d -> if (anchor != null && !before) d.breakBefore(fig.id) else d } }
    }

    /** Drawings on the page that are nothing but straight level or upright lines, and their ink where it is on screen. */
    private fun looseLines(xh: Double): List<Pair<Long, List<InkStroke>>> {
        val l = laid ?: return emptyList()
        if (l.doc !== doc) return emptyList()
        val byId = l.strokes.associateBy { it.id }
        return doc.boxes.flatMap { it.items }.filterIsInstance<DocFigure>().filter { it.imageFile == null && doc.isEditable(it.id) }.mapNotNull { f ->
            val st = f.strokes.mapNotNull { byId[it.id] }
            if (st.size == f.strokes.size && st.all { Tables.lineLike(it, xh) }) f.id to st.map { q -> q.withPoints(q.points.map { it.copy(x = it.x - across, y = it.y - scroll) }) } else null
        }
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

    /** The table under ([x], [y]) on the page, and its cell; or the drawing there that looks like one. */
    fun tableAt(x: Float, y: Float): Pair<Long, Int>? = cellAtScreen(x.toDouble(), y.toDouble())
    fun candidateAt(x: Float, y: Float): TableCand? {
        val X = docXf().toDouble()
        return tableCands.firstOrNull { it.grid.box.expand(0.5 * X).contains(dev.voidfemme.hone.core.Vec(x.toDouble() + across, y.toDouble() + scroll)) }
    }
    /** Where drawing [c], which looks like a table, is on the page, px. */
    fun candidateRect(c: TableCand): RectF = rectOf(c.grid.box, -scroll)
    /** The made table the cursor is in, and its cell. */
    fun caretTable(): Pair<Long, Int>? = doc.tables.firstNotNullOfOrNull { t -> caretCell(t.id)?.let { t.id to it } }
    /** A made table's box on screen (the page's px). */
    fun tableRect(id: Long): RectF? = laid?.flow?.tables?.get(id)?.box?.let { rectOf(it, -scroll) }

    /** The caret into [cell] of table [id], after what's written there (an empty cell takes it too). */
    fun caretInCell(id: Long, cell: Int) {
        putInWriting()
        val t = doc.tables.firstOrNull { it.id == id } ?: return
        caret = t.cells.getOrNull(cell)?.lastOrNull()?.let { Where.After(it.id) } ?: Where.InCell(id, cell)
        returns = 0
        stateChanged(); display()
    }

    /** Works on a drawing that looks like a table: lines drawn now join it, until [makeTable] or [endTableEdit]. */
    fun openTable(c: TableCand) { putInWriting(); tableEdit = c; tableExtra.clear(); stateChanged(); display() }

    /** Works on a made table: lines drawn now join it, until [finishAddingLines] or [endTableEdit]. */
    fun addTableLines(id: Long) { tableOpen = null; tableAdding = id; tableExtra.clear(); caret = null; stateChanged(); display() }

    /** A change to table [id] that keeps the caret in [cell], which [cellAfter] says the new place of. */
    private fun changeTable(id: Long, cell: Int, f: (DocTable) -> DocTable, cellAfter: (DocTable) -> Int) {
        var next = cell
        edit {
            doc = doc.update(id) { item -> f(item as DocTable).also { next = cellAfter(it) } }
            val nt = doc.tables.firstOrNull { it.id == id }
            if (nt != null) caret = nt.cells.getOrNull(next)?.lastOrNull()?.let { Where.After(it.id) } ?: Where.InCell(id, next.coerceIn(0, nt.grid.cellCount - 1))
        }
        if (tableOpen?.first == id) tableOpen = id to next
        stateChanged()
    }

    /** A row after [cell]'s, or a column after it; and the row or column of [cell] taken away (not the last one). */
    fun addRow(id: Long, cell: Int) { val t = table(id) ?: return; val c = t.grid.columns; changeTable(id, cell, { it.withAdded(cell / c) }) { nt -> cell / c * nt.grid.columns + cell % c } }
    fun addColumn(id: Long, cell: Int) { val t = table(id) ?: return; val c = t.grid.columns; changeTable(id, cell, { it.withAdded(cell % c, column = true) }) { nt -> cell / c * nt.grid.columns + cell % c } }
    fun removeRow(id: Long, cell: Int) {
        val t = table(id) ?: return; val c = t.grid.columns
        if (t.grid.rowCount > 1) changeTable(id, cell, { it.without(cell / c) }) { nt -> minOf(cell / c, nt.grid.rowCount - 1) * nt.grid.columns + cell % c }
    }
    fun removeColumn(id: Long, cell: Int) {
        val t = table(id) ?: return; val c = t.grid.columns
        if (c > 1) changeTable(id, cell, { it.without(cell % c, column = true) }) { nt -> cell / c * nt.grid.columns + minOf(cell % c, nt.grid.columns - 1) }
    }
    fun table(id: Long): DocTable? = doc.tables.firstOrNull { it.id == id }

    /** Column [col] aligned ([CellAlign]). */
    fun alignColumn(id: Long, col: Int, align: Int) = edit { doc = doc.update(id) { (it as DocTable).withAlign(col, align) } }

    /** The table beside the text where it is now, or back in the text. */
    fun floatTable(id: Long, on: Boolean) {
        val g = lastFlow?.tables?.get(id)
        if (on) { if (g != null) floatTableAt(id, g.box.minX + across, g.box.minY + scroll) }
        else { val at = paragraphBelow(g?.box?.minY?.plus(scroll), id); edit { doc = doc.sinkTable(id, at) } }
    }

    /** The floating block a table is in ([wrapText] sets how text meets it), or null in the text. */
    fun floatOf(id: Long): DocBox? = doc.floatOf(id)

    /** A floating table [by] times as wide. */
    fun widenTable(id: Long, by: Double) { doc.floatOf(id)?.let { b -> edit { doc = doc.update(b.id) { (it as DocBox).copy(width = maxOf(4.0, it.width * by)) } } } }

    /** Back to a drawing and the words that were in it. */
    fun unmakeTable(id: Long) { endTableEdit(); caret = null; edit { doc = doc.sinkTable(id).unmakeTable(id) } }

    // ======================================================================
    // re-writing a selection
    // ======================================================================

    /** Fades [words]; what is written next (anywhere) replaces them at [finishRewrite]. */
    fun startRewrite(words: List<DocWord>) {
        commitPending()
        rewriting = words.mapTo(HashSet()) { it.id }
        wordLayer.selected = emptySet()
        stateChanged()
        display()
    }

    fun finishRewrite() {
        val ids = rewriting ?: return
        val ink = ArrayList(pending)
        pending.clear()
        rewriting = null
        stateChanged()
        if (ink.isEmpty()) return display()
        val size = (doc.find(ids.firstOrNull { doc.find(it) != null } ?: 0L) as? DocWord)?.size ?: 1.0
        // the new words keep the old ones' link, marks and heading
        val items = doc.styledLike(ids, Doc.capture(onSheet(ink)).map { if (it is DocWord) it.copy(size = size) else it })
        edit { doc = doc.replace(ids, items) }
        if (prefs.autoRead) readTask.start(1200)
    }

    fun cancelRewrite() {
        pending.clear()
        rewriting = null
        stateChanged()
        display()
    }

    // ======================================================================
    // tags and details
    // ======================================================================

    /** Pen strokes as handwritten tags: new words in the document's tags, read like any writing. */
    fun writeTags(strokes: List<InkStroke>) {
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
        val area: Pair<Float, Float>? = null
        background(+1)
        engine.run({ engine.read(temp, area, learn = false) }, name = "engine.read.tags") { res ->
            background(-1)
            val r = res.getOrNull() ?: return@run host.failed("Reading tags failed: ${res.exceptionOrNull()?.message}")
            if (doc.id != d.id) return@run
            val head = doc.meta.head.map { w -> r.texts[w.id]?.takeIf { w.text?.confirmed != true }?.let { w.copy(text = it) } ?: w }
                .flatMap { w -> r.splits[w.id] ?: listOf(w) }
            doc = doc.copy(meta = doc.meta.copy(head = head))
            changed(); display()
        }
    }

    /** A tag as shown: its text, and the handwritten word it is (null for a typed one). */
    class Tag(val label: String, val word: Long?)
    fun tags(): List<Tag> = doc.meta.tags.map { DocTags.clean(it) }.filter { it.isNotEmpty() }.map { Tag(it, null) } +
        doc.meta.head.mapNotNull { w -> DocTags.of(w)?.let { Tag(it, w.id) } }

    /** Typed tags: commas or # between several. */
    fun addTags(text: String) {
        val added = DocTags.split(text)
        if (added.isNotEmpty()) edit { doc = doc.copy(meta = doc.meta.copy(tags = (doc.meta.tags + added).distinctBy { it.lowercase() })) }
    }

    fun removeTag(tag: Tag) = edit {
        val m = doc.meta
        doc = doc.copy(meta = if (tag.word != null) m.copy(head = m.head.filter { it.id != tag.word })
        else m.copy(tags = m.tags.filter { DocTags.clean(it) != tag.label }))
    }

    fun renameTag(tag: Tag, to: String) {
        val t = DocTags.clean(to)
        if (t.isEmpty() || t == tag.label) return
        edit {
            val m = doc.meta
            doc = doc.copy(meta = if (tag.word != null) m.copy(head = m.head.map { w ->
                if (w.id == tag.word) w.copy(text = WordText(t, w.text?.language, 1.0, confirmed = true)) else w
            }) else m.copy(tags = m.tags.map { if (DocTags.clean(it) == tag.label) t else it }))
        }
    }

    /** The document's title (null or empty: from its first heading or words) and notes. */
    fun setDetails(title: String?, notes: String) = edit { doc = doc.copy(meta = doc.meta.copy(title = title?.trim()?.ifEmpty { null }, notes = notes.trim())) }
    fun title(): String = doc.title()
    /** It has no name, and nothing on it to take one from. */
    val untitled: Boolean get() = doc.meta.title.isNullOrBlank() && doc.title() == "Untitled"

    /** Document [id], open or not, is called [title] from now on (empty: after its first heading or words). */
    fun rename(id: String, title: String, done: () -> Unit) {
        if (id == doc.id) { if (loading == null) { setDetails(title, doc.meta.notes); save() }; return done() }
        DocIo.run({ DocIo.load(engine.store, id) }) { r ->
            r.getOrNull()?.let { d -> DocIo.save(engine.store, d.copy(meta = d.meta.copy(title = title.trim().ifEmpty { null }))) { e -> host.failed("Couldn't save yet: ${e.message}. It is kept and tried again.") } } ?: host.failed("Couldn't open that page: ${r.exceptionOrNull()?.message}")
            gathering.again(doc); done()
        }
    }

    // ======================================================================
    // words: what they say, repairs, drawings joined and split
    // ======================================================================

    private fun dropping(s: BoxState) = if (s == BoxState.DROPPED) BoxState.OPEN else BoxState.DROPPED

    /**
     * Ticks (or unticks) the to-do item whose box is the word [key], and everything under it; with [drop] it won't be
     * done, or will be after all. Returns whether [key] was a box.
     */
    fun toggleTodo(key: String, drop: Boolean = false): Boolean {
        // anywhere on the drawn "- [ ]" (it may be read as two or three pieces)
        val t = doc.todos().firstOrNull { t ->
            t.marker.any { it.group.key == key }
        } ?: return false
        val to = if (drop) dropping(t.state) else if (t.checked) BoxState.OPEN else BoxState.DONE
        Perf.input("todo", "state" to to.name)
        edit { doc = doc.withBox(t.box.id, to) }
        return true
    }

    /**
     * Several drawings made one: every part stays where it is and as big as it is, and from
     * now on they move, resize, recolour and delete together. Undo takes them apart again.
     */
    fun joinDrawings(figs: List<DocFigure>) {
        val placed = lastFlow?.placed.orEmpty().associateBy { it.key }
        val shown = HashMap<Long, dev.voidfemme.hone.core.Box>()
        for (f in figs) shown[f.id] = placed[Flow.figureKey(f.strokes)]?.box ?: return host.wrong("Can't join those yet: wait for the page to show them")
        // the joined drawing goes in the first part's layer (if that was a placed block's)
        val into = doc.boxOf(figs[0].id)?.let { doc.layerOf(it.id) } ?: newBlockLayer()
        val (rest, joined) = doc.withJoined(figs.map { it.id }, shown) ?: return host.wrong("Those can't be joined (pictures stay as they are)")
        // on screen to the document's coordinates (the page may be scrolled)
        val u = JoinDrawings.union(shown.values.toList()).let { onSheet(it) }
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
        say("Joined ${figs.size} drawings into one. Undo takes them apart.")
    }

    /**
     * A joined drawing back into the drawings it was last joined from: each part stays where
     * it is and as big as it is, in the joined drawing's layer, with its wrap. They come out
     * selected. Undo joins them again.
     */
    fun splitDrawing(fig: DocFigure) {
        val shown = lastFlow?.placed?.firstOrNull { it.key == Flow.figureKey(fig.strokes) }?.box
            ?: return host.wrong("Can't split that yet: wait for the page to show it")
        val (rest, parts) = doc.withSplit(fig.id, shown) ?: return host.wrong("That drawing wasn't joined from parts")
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
                    val (p, x, _) = pg.onPage(b.minX + across, b.minY + scroll)
                    val y = (b.maxY + scroll - pg.breaks.pageTop(p)) / X - 2.0
                    d = d.place(setOf(part.id), x, y, b.width / X + 1.0, wrapText, layer = into)
                    d = d.moveBoxTo(d.boxes.last().id, p, x, y)
                } else {
                    val s = flowSettings(0.0)
                    val X = docXf().toDouble()
                    val spot = DocWrite.figureSpot(onSheet(b), s.margin * X, s.top, X)
                    d = d.place(setOf(part.id), spot.x, spot.y, spot.width, wrapText, layer = into)
                }
            }
            doc = d
        }
        wordLayer.selected = parts.mapTo(HashSet()) { Flow.figureKey(it.first.strokes) }
        say("Split into ${parts.size} drawings. Undo joins them again.")
    }

    /** Glues the words into one (it's read again). */
    fun joinSelection(words: List<DocWord>) {
        wordLayer.selected = emptySet()
        edit { doc = doc.join(words.mapTo(HashSet()) { it.id }) }
        say("Joined ${words.size} words into one; reading it again")
        readTask.start(400)
    }

    /**
     * Changes to the ink of [ws]: [removed] strokes taken out of whichever word has
     * them, [added] ones given to the word they're nearest (small ones as marks, like a
     * dot). A word left with no ink goes.
     */
    fun editWordInk(ws: List<DocWord>, removed: Set<Long>, added: List<InkStroke>) {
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

    /**
     * [ids] put in the order given, from where the first of them is: words picked out
     * of order (one the layout put on the wrong line) end up the way you read them.
     */
    private fun inOrder(d: Doc, ids: List<Long>): Doc {
        var out = d
        for (k in 1 until ids.size) out = out.move(setOf(ids[k]), Where.After(ids[k - 1]))
        return out
    }

    fun repairSelection(rebuild: Boolean) {
        val jobs = selectedItems().filterIsInstance<DocWord>().mapNotNull { w -> w.text?.text?.let { w to it } }
        if (jobs.isEmpty()) return host.needs(Spot.SELECT, "Select words that have been read (or fix their text) first")
        busy.run(engine, if (rebuild) "Rebuilding…" else "Repairing…", { jobs.mapNotNull { (w, t) -> if (rebuild) engine.rebuild(w, t) else engine.repair(w, t) } },
            name = if (rebuild) "engine.rebuild" else "engine.repair") { res ->
            val done = res.getOrNull().orEmpty()
            if (done.isEmpty()) return@run host.needs(Spot.LETTERS, if (rebuild) "Couldn't rebuild: some letters aren't in your library yet" else "Nothing to repair (or the letters needed aren't in your library yet)")
            edit { for (w in done) doc = doc.update(w.id) { w } }
            wordLayer.selected = emptySet()
            say("${if (rebuild) "Rebuilt" else "Repaired"} ${done.size} word(s). What you wrote is kept.")
        }
    }

    /** Keeps the ink of [ws], which say emoji, as how you draw them ([Engine.keepEmoji]). */
    fun keepEmoji(ws: List<DocWord>, done: () -> Unit = {}) {
        val usual = dev.voidfemme.hone.core.median(doc.words.map { it.metrics.xHeight })
        busy.run(engine, "Saving…", { engine.keepEmoji(doc.id, ws, usual) }, name = "engine.keep_emoji") { res ->
            val kept = res.getOrNull() ?: return@run host.failed("Couldn't keep that.")
            if (kept.isEmpty()) host.wrong("That drawing is kept already, or isn't your own ink.")
            else { refreshLibrary(); say("Kept ${kept.joinToString(" ")}. You'll find ${if (kept.size == 1) "it" else "them"} among your words.") }
            done()
        }
    }

    fun undoRepair() {
        val ids = selectedItems().filterIsInstance<DocWord>().filter { it.repaired != null }.map { it.id }
        if (ids.isEmpty()) return host.needs(Spot.SELECT, "No repaired words selected")
        edit { for (id in ids) doc = doc.update(id) { (it as DocWord).copy(repaired = null) } }
        wordLayer.selected = emptySet()
    }

    /** The next word that isn't read, or read without a clear fit, after word number [after] (from the top if there is none), brought into view and selected. */
    fun nextUnread(after: Int = -1): DocWord? {
        val ws = doc.words
        fun unknown(w: DocWord) = w.text?.needsLook == true
        val next = ws.drop(after + 1).firstOrNull { unknown(it) } ?: ws.take(maxOf(0, after + 1)).firstOrNull { unknown(it) } ?: return null
        lastFlow?.placed?.firstOrNull { it.key == next.group.key }?.let { p ->
            val h = canvas?.view?.height ?: 0
            if (inSight(p.box.minX.toFloat(), p.box.maxX.toFloat())) display()
            if (p.box.minY < 0 || p.box.maxY > h * 0.8) { scroll += (p.box.minY - h / 3.0).toFloat(); display() }
        }
        wordLayer.selected = setOf(next.group.key)
        return next
    }

    /** What else a word might say, as the reader offered it. */
    fun alternates(w: DocWord): List<String> = w.text?.alts.orEmpty().map { it.text.trim() }.filter { it.isNotEmpty() && it != w.text?.text }.distinct()

    /** A word's strokes as shown now (tidied if they are). */
    fun shownInk(ws: List<DocWord>): List<InkStroke> {
        val all = ws.flatMap { it.group.strokes }
        return cleaned?.strokes?.associateBy { it.id }?.let { byId -> all.map { byId[it.id] ?: it } } ?: all
    }

    /**
     * Says what [ws] really say, in the order given. As many typed words as words: each gets its
     * own (and they move into that order). Otherwise they are joined, in that order, and cut
     * where the pen was lifted, so this fixes a wrong split either way. Formatting written as
     * tags ("<u>not</u>") goes on the words. Typed words are written again. [removed] strokes are
     * taken out and [added] ones put in first (in the ink's own coordinates). [done]: null when it
     * worked, or what was wrong.
     */
    fun correct(ws: List<DocWord>, typed: String, removed: Set<Long> = emptySet(), added: List<InkStroke> = emptyList(), done: (String?) -> Unit = {}) {
        val w = ws.firstOrNull() ?: return
        val ids = ws.mapTo(LinkedHashSet()) { it.id }
        if (typed.isBlank()) return done("Type what it says")
        val tokens = Styling.parse(typed.trim().split(Regex("\\s+")).filter { it.isNotEmpty() })
        val text = tokens.joinToString(" ") { it.text }.trim().ifEmpty { typed.trim() }
        // changed ink first: the words' strokes, then the text as usual
        if (removed.isNotEmpty() || added.isNotEmpty()) editWordInk(ws, removed, added)
        // typed words: written again from the new text, rather than read differently
        if (ws.all { it.isMade() && it.main.any { s -> s.tags[Tags.TYPED] == "1" } }) return typeIn(text, ids) { done(null) }
        // as many typed words as words given: each gets its own, in that order
        val order = ws.map { it.id }
        val sorted = doc.words.map { it.id }.filter { it in ids }
        val reorder = order != sorted
        if (ws.size > 1 && tokens.size == ws.size) {
            busy.run(engine, "Saving…", { ws.indices.map { k -> engine.correct(doc, ws[k].id, tokens[k].text, prefs.learn) } }, name = "engine.fix_text_each") { res ->
                val rs = res.getOrNull() ?: return@run done("Couldn't save that")
                rs.firstNotNullOfOrNull { it.problem }?.let { return@run done(it) }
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
                done(null)
            }
            return
        }
        // several words: put in the order given, joined into the first, then fixed as one
        val d = if (ids.size > 1) (if (reorder) inOrder(doc, order) else doc).join(ids) else doc
        busy.run(engine, "Saving…", { engine.correct(d, w.id, text, prefs.learn) }, name = "engine.fix_text") { res ->
            val r = res.getOrNull() ?: return@run done("Couldn't save that")
            if (d.id != doc.id) return@run
            r.problem?.let { return@run done(it) }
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
            done(null)
        }
    }

    /** Your ink as written, for as long as [on]. */
    fun peek(on: Boolean) { peeking = on; display() }

    var showText: Boolean
        get() = wordLayer.showText
        set(v) { wordLayer.showText = v; wordLayer.invalidate() }

    // ======================================================================
    // documents
    // ======================================================================

    /** The root document: the one that links to the rest. Made (as "Index") the first time. */
    private fun rootId(ids: List<String>): String {
        val saved = prefs.rootDoc
        if (saved != null && exists(saved)) return saved
        val id = newDocId()
        DocIo.save(engine.store, Doc.empty(id).copy(meta = DocMeta(title = "Index")))
        prefs.rootDoc = id
        return id
    }

    /** A new document called [title] (if any), opened; [followBack] returns here. Returns its id. */
    fun openNew(title: String, followFrom: Boolean = true): String {
        val id = makeDoc(title)
        if (followFrom) { trail.add(doc.id to scroll / zoom); stateChanged() }
        openDoc(id)
        return id
    }

    /** Makes and saves an empty document, called [title] unless that is blank. */
    fun makeDoc(title: String): String {
        val id = newDocId()
        DocIo.save(engine.store, Doc.empty(id).copy(meta = DocMeta(title = title.trim().ifEmpty { null })))
        return id
    }

    /** Written on the documents' own thread ([DocIo]), so saving never holds up the screen. */
    fun save() {
        val d = doc
        if (d.id.isEmpty() || loading != null || d.id == unreadable) return
        prefs.lastPage = d.id
        DocIo.save(engine.store, d) { e -> host.failed("Couldn't save yet: ${e.message}. It is kept and tried again.") }
    }

    // ---------- a wiki on a computer (Wiki.kt) ----------

    private var settled: Doc? = null
    /** What is on the page is on its way to its file, if it wasn't there. */
    fun settle() { putInWriting(); if (doc !== settled && loading == null) { handler.removeCallbacks(saveTask); save(); settled = doc } }
    /** The page as it is on the screen now, when it is [id] and nothing is being written on it. */
    fun liveDoc(id: String): Doc? = doc.takeIf { it.id == id && loading == null && id != unreadable }
    /** [now] in place of [was], as one step; no when the page isn't [was] any more or the pen is on it. */
    fun fromWiki(was: Doc, now: Doc): Boolean {
        if (doc !== was || loading != null || pending.isNotEmpty() || held.isNotEmpty() || penFrame.inking || rewriting != null || composing) return false
        pushUndo(); doc = now
        if (selection.isNotEmpty()) { val there = doc.words.mapTo(HashSet()) { it.group.key }; if (selection.any { it !in there && doc.figureByKey(it) == null }) selection = emptySet() }
        changed(); display(); stateChanged()
        return true
    }
    /** Page [id] shown because the computer asked; no when Hone isn't in front or you are writing. */
    fun showFromWiki(id: String): Boolean {
        if (!ticker.awake || penFrame.inking || !exists(id)) return false
        if (doc.id != id) openAt(id)
        return true
    }
    /** Other pages were changed, not from here. */
    fun elsewhereChanged() { gathering.again(doc); stateChanged() }

    fun docIds(): List<String> = DocIo.ids(engine.store)
    /** [id] is one of them. */
    fun exists(id: String): Boolean = DocIo.exists(engine.store, id)

    // ---------- everything, in one file ----------

    /** A backup is being made now. */
    var backing = false
        private set

    private val pickBackup = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        chosen(r)?.let { uri ->
            val to = activity.contentResolver
            backUp({ to.openOutputStream(uri, "wt") ?: error("that place can't be written to") }, { to.openInputStream(uri) ?: error("it can't be read back") })
        }
    }

    /** Asks where the backup goes, and makes it. */
    fun chooseBackup() {
        if (backing || bringing) return
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, Backup.name())
        runCatching { pickBackup.launch(i) }.onFailure { host.failed("No app here can keep files") }
    }

    /**
     * Everything here in one file ([Backup]), written with [write] and read back with [read]. It is
     * made in the app's own cache first, between saves, so the page can be written on meanwhile.
     */
    fun backUp(write: () -> java.io.OutputStream, read: () -> java.io.InputStream, done: (Result<Backup.Told>) -> Unit = {}) {
        if (backing || bringing) return
        backing = true; say("Backing up. This can take a minute."); commitPending(); save(); host.changed()
        val f = java.io.File(activity.cacheDir, "backup/hone.zip"); val root = activity.filesDir; val settings = prefs.sp.all
        fun over(r: Result<Backup.Told>) {
            backing = false
            r.fold({ say(it.say()) }, { host.failed("The backup wasn't made: ${it.message}. Don't rely on the file it left.") })
            host.changed(); done(r)
        }
        engine.run({ engine.writeOut() }, urgent = true, name = "engine.backup") { e ->
            e.onFailure { over(Result.failure(it)); return@run }
            DocIo.run({ Backup.write(root, settings, f) }) { r ->
                val told = r.getOrElse { f.delete(); over(Result.failure(it)); return@run }
                DocIo.background({ try { Backup.put(f, write, read) } finally { f.delete() } }) { p -> over(p.map { told }) }
            }
        }
    }

    // ---------- fonts of your own ----------

    private val pickFonts = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val some = r.data?.clipData?.takeIf { r.resultCode == android.app.Activity.RESULT_OK }
        val uris = if (some != null) (0 until some.itemCount).mapNotNull { some.getItemAt(it).uri } else listOfNotNull(chosen(r))
        if (uris.isNotEmpty()) addFonts(uris.map { uri -> { activity.contentResolver.openInputStream(uri) ?: error("it can't be opened") } })
    }

    /** Asks for font files, one or several. Any file can be picked: few apps know a font's kind, and would grey it out. */
    fun chooseFonts() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        runCatching { pickFonts.launch(i) }.onFailure { host.failed("No app here offers files") }
    }

    /** The fonts in the files that [from] open, brought in off the screen's thread ([Fonts.add]). */
    fun addFonts(from: List<() -> java.io.InputStream>, done: (Result<Fonts.Told>) -> Unit = {}) {
        val cache = activity.cacheDir
        DocIo.run({ Fonts.add(from, cache) }) { r ->
            r.fold({ if (it.added.isEmpty() && it.here.isEmpty()) host.failed(it.say()) else say(it.say()) }, { host.failed("The font couldn't be kept: ${it.message}") })
            // the theme may have named it before it was here
            if (r.getOrNull()?.added?.isNotEmpty() == true && Fonts.has(Ui.theme.font)) setTheme(Ui.theme)
            stateChanged(); host.changed(); done(r)
        }
    }

    /** Font [id] taken out. Words set in it stay as they are; what was to be set in it next goes back to Hone's own. */
    fun removeFont(id: String) {
        val name = Fonts.get(id)?.name ?: return
        val typed = prefs.typeFont == id
        Fonts.remove(id)
        if (typed) prefs.typeFont = "sans"
        if (Ui.theme.font == id) setTheme(Ui.theme.copy(font = Theme.DEFAULT.font))
        say("$name is out. Words set in it stay as they are."); stateChanged(); host.changed()
    }

    // ---------- another Hone's documents, letters and words ----------

    /** Something is being brought in now. */
    var bringing = false
        private set

    /** Asks for the copy of another Hone's files, and brings in what it holds. */
    fun chooseBringIn() {
        if (bringing || backing) return
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        runCatching { pickBringIn.launch(i) }.onFailure { host.failed("No app here offers files") }
    }

    /**
     * Brings in the documents, letters and words in the copy that [open] reads ([BringIn]), off the
     * screen's thread. The page can be written on meanwhile. [done] is told once all of it is here.
     */
    fun bringIn(open: () -> java.io.InputStream, done: (Result<BringIn.Told>) -> Unit = {}) {
        if (bringing || backing) return
        bringing = true; say("Bringing it in. This can take a minute."); save()
        val store = engine.store; val root = activity.filesDir; val staging = java.io.File(activity.cacheDir, "bring-in")
        fun over(r: Result<BringIn.Told>) {
            bringing = false; DocIo.background({ staging.deleteRecursively() }) {}
            r.fold({ say(it.say()) }, { host.failed(if (it is BringIn.BadFile) it.message!! else "It couldn't be brought in: ${it.message}. Nothing you have was changed.") })
            gathering.again(doc)   // it may have brought in to-dos
            stateChanged(); host.changed(); done(r)
        }
        DocIo.background({ open().use { BringIn.unpack(it, staging) } }) { u ->
            val got = u.getOrElse { over(Result.failure(it)); return@background }
            DocIo.run({ BringIn.docs(got.files, root, store, DocIo.waiting() + setOfNotNull(DocIo.open)) }) { r ->
                val docs = r.getOrElse { over(Result.failure(it)); return@run }
                Fonts.reload()
                engine.run({ engine.bringIn(got.files, docs.ids) }, urgent = true, name = "engine.bring_in") { l ->
                    val (letters, words) = l.getOrElse { over(Result.failure(it)); return@run }
                    DocIo.run({ val theme = BringIn.rest(got.files, root, store, docs.ids); adopt(got.prefs, docs, got.backup) to theme }) { a ->
                        a.getOrNull()?.let { (_, theme) -> if (theme) setTheme(prefs.theme); settingsApplied(setOf(Settings.Effect.CLEANUP, Settings.Effect.PALM, Settings.Effect.CACHE, Settings.Effect.LAYOUT), final = true); display() }
                        refreshLibrary(); a.getOrNull()?.first?.let(::startFrom)
                        over(Result.success(BringIn.Told(docs.added, docs.updated, docs.beside, docs.same, letters, words, docs.unreadable))) }
                }
            }
        }
    }

    /** The other Hone's opening page and its pins, and how its pages looked where nothing was chosen here. An index of your own stays the opening page. The empty one it took the place of, if it did. */
    private fun adopt(from: Map<String, Any>, docs: BringIn.Docs, backup: Boolean): String? {
        val sp = prefs.sp
        (from["pinnedDocs"] as? Set<*>)?.mapNotNull { docs.ids[it] }?.let { if (it.isNotEmpty()) prefs.pinned = prefs.pinned + it }
        val e = sp.edit()
        for (k in if (backup) from.keys - BringIn.OWN else BringIn.LOOKS) if (!sp.contains(k)) when (val v = from[k]) {
            is String -> e.putString(k, v); is Int -> e.putInt(k, v); is Long -> e.putLong(k, v); is Float -> e.putFloat(k, v); is Boolean -> e.putBoolean(k, v)
        }
        if (backup) {
            (from["machines"] as? String)?.let { got -> e.putString("machines", (sp.getString("machines", "").orEmpty().lines() + got.lines()).filter { it.isNotBlank() }.distinct().joinToString("\n")) }
            if (prefs.changesDoc == null) docs.ids[from["changesDoc"]]?.let { e.putString("changesDoc", it); (from["changesTold"] as? Int)?.let { n -> e.putInt("changesTold", n) } }
        }
        e.apply()
        val theirs = docs.ids[from["rootDoc"]] ?: return null
        val mine = prefs.rootDoc
        if (mine == theirs || mine != null && runCatching { DocIo.load(engine.store, mine) }.getOrNull()?.let(::blank) != true) return null
        prefs.rootDoc = theirs
        return mine
    }

    private fun blank(d: Doc) = d.items.isEmpty() && d.boxes.isEmpty() && d.controls.isEmpty()

    /** The index brought in takes the place of the empty one ([empty]) this Hone made when it was new, if that is still empty. */
    private fun startFrom(empty: String) {
        if (doc.id == empty) { if (loading != null || !blank(doc) || pending.isNotEmpty()) return; openDoc(prefs.rootDoc!!) }
        DocIo.delete(engine.store, empty)
    }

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
        opening = false; backTo = null
        if (id != prefs.changesDoc) afterLoad = null
        DocIo.open = id
        doc = Doc.empty(id)
        endChapter()
        resetForDoc()
        val cause = Perf.lastInput
        DocIo.run({
            Perf.span("load_doc", cause) { span -> DocIo.open(engine.store, id).also { span?.put("words", it.words.size) } }
        }) { res ->
            if (loading != id || activity.isFinishing) return@run   // another document asked for meanwhile
            loading = null
            storeNews()
            val d = res.getOrNull()
            if (d == null) {
                unreadable = id
                host.failed("Couldn't open this document: ${res.exceptionOrNull()?.message}")
            } else {
                // letter heights each word guessed from itself, made to agree (saved soon if any changed)
                // and formatting typed as tags ("<u>NOT</u>") made into real formatting
                doc = d.steadyMetrics().tagsToStyles()
                dailyCheckpoint(id)
                if (doc !== d) { handler.removeCallbacks(saveTask); handler.postDelayed(saveTask, 1500) }
            }
            resetForDoc()
            opening = d != null
            // opened by a link to a spot in it: that spot in view once it's laid out
            // (placed in displayNow once the layout it will be shown in is ready, so cleanup reflowing the page can't leave it elsewhere)
            jumpTo?.let { w -> jumpTo = null; revealWord = w; handler.removeCallbacks(revealGiveUp); handler.postDelayed(revealGiveUp, 2500) }
            requestClean()
            afterLoad?.let { afterLoad = null; if (d != null) it() }
            // anything written while it was opening
            if (pending.isNotEmpty()) { commitTask.start(50) }
        }
    }

    fun openDoc(id: String) {
        commitPending()
        save(); recordHistory()
        loadDoc(id)
    }

    private fun resetForDoc() {
        laid = null
        undo.clear()
        redo.clear()
        elsewhere.clear()
        openGather = null
        frames = null; framesLaid.clear(); stopPlaying()
        gathering.opened()
        if (loading == null) gathering.check(doc)
        caret = null
        returns = 0
        cleaned = null
        cleanedFor = null
        scroll = 0f; across = 0f; zoom = 1f
        wordLayer.selected = emptySet()
        stateChanged()
        display()
    }

    fun newDoc() {
        save()
        openDoc(newDocId())
        save()
    }

    /** [id] is taken away and kept for [KEPT_DAYS] days ([deletedDocs]). When it is the open one, you go back to where you came from, or to the opening document. */
    fun deleteDoc(id: String = doc.id) {
        if (id != doc.id) { trail.removeAll { it.first == id }; DocIo.delete(engine.store, id); gathering.again(doc); return stateChanged() }
        if (loading != null) return
        commitPending(); save()
        DocIo.delete(engine.store, id)
        doc = Doc.empty("")   // don't save the deleted one back
        trail.removeAll { it.first == id }
        if (!followBack()) openDoc(rootId(docIds()))
    }

    /** A deleted document, and the days it is still kept. */
    class DeletedDoc(val id: String, val title: String, val days: Int)
    fun deletedDocs(done: (List<DeletedDoc>) -> Unit) = DocIo.run({
        engine.store.forgetOld(KEPT_DAYS)
        val now = System.currentTimeMillis()
        engine.store.discarded().map { g -> DeletedDoc(g.id, runCatching { engine.store.loadGone(g).title() }.getOrDefault("Untitled"), (KEPT_DAYS - (now - g.at) / 86_400_000L).toInt()) }
    }) { done(it.getOrDefault(emptyList())) }
    fun restoreDoc(id: String, done: () -> Unit = {}) = DocIo.restore(engine.store, id) { gathering.again(doc); done() }
    fun forgetDoc(id: String, done: () -> Unit = {}) = DocIo.run({ engine.store.forgetDoc(id) }) { done() }

    /** What every page is called, by its id. */
    fun pageTitles(done: (Map<String, String>) -> Unit) {
        val cache = activity.cacheDir; val store = engine.store
        DocIo.run({ DocBriefs.all(store, cache, DocIo.ids(store)).associate { (id, b) -> id to b.title } }) { r -> r.getOrNull()?.let(done) }
    }

    /** Every document, its links, and where each lies on the map. New ones are given a place and keep it. */
    fun graph(done: (Graph) -> Unit) {
        save()
        val root = prefs.rootDoc; val cache = activity.cacheDir; val store = engine.store
        DocIo.run({
            val all = DocBriefs.all(store, cache, DocIo.ids(store))
            val kept = store.loadPlaces()
            val at = dev.voidfemme.hone.core.MapPlaces.place(all.map { it.first }, all.associate { (id, b) -> id to b.links.map { it.target } }, kept, root)
            // a deleted document's place is kept for as long as it is
            val still = store.discarded().mapTo(HashSet()) { it.id }
            val next = kept.filterKeys { it in still && it !in at } + at
            if (next != kept) store.savePlaces(next)
            Graph(all.toMap(), at)
        }) { r -> r.getOrNull()?.let(done) ?: host.failed("The map can't be drawn: ${r.exceptionOrNull()?.message}") }
    }

    /** Document [id] moved to [to] on the map, or beside what is there. */
    fun placeOnMap(id: String, to: dev.voidfemme.hone.core.MapPlaces.Cell, done: () -> Unit) =
        DocIo.run({ engine.store.savePlaces(dev.voidfemme.hone.core.MapPlaces.moved(engine.store.loadPlaces(), id, to)) }) { done() }

    /** The one before or after this, in the order they were made. False when there is none. */
    fun stepDoc(by: Int): Boolean {
        val ids = docIds(); val to = ids.getOrNull(ids.indexOf(doc.id) + by)
        if (to == null || to == doc.id) return false
        openAt(to); return true
    }

    fun isRoot(id: String = doc.id) = id == prefs.rootDoc
    /** The document the app opens on, and **index** goes to. */
    fun setRoot(id: String) { prefs.rootDoc = id; stateChanged() }

    /** The notes about what changed in Hone: a document like any other, with what is new since last time written at its end. */
    fun openChanges() {
        val old = prefs.changesDoc?.takeIf { exists(it) }
        val news = Changes.all.drop(if (old == null) 0 else prefs.changesTold)
        prefs.changesTold = Changes.all.size
        if (old == null) prefs.changesDoc = openNew("What changed in Hone") else if (old != doc.id) openAt(old)
        val lines = news.flatten(); if (lines.isEmpty()) return
        fun write(i: Int) {
            if (doc.id != prefs.changesDoc || i > lines.lastIndex) return
            typeIn(lines[i], null, quiet = true, how = "sans") { if (i < lines.lastIndex) paragraphBreak(); write(i + 1) }
        }
        val begin = { if (doc.words.isNotEmpty()) { caretAtEnd(); paragraphBreak() }; write(0) }
        if (loading == null) begin() else afterLoad = begin
    }
    /** Done once the document opening now has been read. */
    private var afterLoad: (() -> Unit)? = null

    /** Redraws the document in the order (and roughly the rhythm) you wrote it, at triple speed. */
    fun toggleReplay() {
        replay?.let { handler.removeCallbacks(it); replay = null; docInk.visibility = View.VISIBLE; liveLayer.visibility = View.VISIBLE; display(); return }
        val dy = -scroll
        val strokes = laid?.strokes.orEmpty().filter { it.points.isNotEmpty() }.sortedBy { it.points.first().timeMs }
            .map { s -> s.withPoints(s.points.map { it.copy(x = it.x - across, y = it.y + dy) }) }
        docInk.visibility = View.INVISIBLE; liveLayer.visibility = View.INVISIBLE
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
                if (now < clock) handler.postDelayed(this, 16) else { replay = null; handler.postDelayed({ docInk.visibility = View.VISIBLE; liveLayer.visibility = View.VISIBLE; display() }, 600) }
            }
        }
        replay = r
        wordLayer.words = emptyList()
        handler.post(r)
    }

    private fun docChanged() { laid = null; display() }

    private fun themeChanged() {
        laid = null
        docInk.applyTheme()
        val t = Ui.theme
        paper.applyTheme(t)
        wordLayer.applyTheme(t)
        canvas?.color = penColour(mode)
        display()
    }

    /** The document that links to the rest; [followBack] returns here. */
    fun openRoot() {
        val root = rootId(docIds())
        if (root == doc.id) return
        trail.add(doc.id to scroll / zoom)
        openDoc(root)
    }

    /** The documents, found by [query] in their titles, tags and words (all of them when it is empty). */
    fun search(query: String, done: (hits: List<DocSearch.Hit>, complete: Boolean) -> Unit) { save(); DocSearch.find(engine.store, activity.cacheDir, doc, prefs.pinned, query, done) }

    /** A pinned document comes first in [search]. */
    fun pin(id: String, on: Boolean) { prefs.pinned = if (on) prefs.pinned + id else prefs.pinned - id }

    // ======================================================================
    // recognition and the letter library
    // ======================================================================

    private fun tuningChanged() {
        gridCellCache = null
        recent.clear()
        cleanTask.start(120)
    }

    fun downloadModels() {
        busy.run(engine, "Checking recognition models…\n(the first download is about 20 MB per language)", { engine.prepareModelsNow(download = true) }) { res ->
            val st = res.getOrDefault(mapOf("error" to (res.exceptionOrNull()?.message ?: "?")))
            say("Models: " + st.entries.joinToString { "${it.key} ${it.value}" })
        }
    }

    fun exportGlyphs() {
        val dir = activity.getExternalFilesDir(null) ?: activity.filesDir
        busy.run(engine, "Exporting…", { engine.exportGlyphs(dir) }) { res ->
            res.getOrNull()?.let { say("Exported to ${it.parent} (glyphs.svg, library.tsv, words.tsv)") }
        }
    }

    /** Forgets every letter and word sample. Documents aren't touched. */
    fun clearLibrary() { busy.run(engine, "Clearing…", { engine.clearLibrary() }) { refreshLibrary() } }

    /** Forgets the style history: cleanup pulls toward this document alone until it builds up again. */
    fun clearHistory() { busy.run(engine, "Clearing…", { engine.clearHistory() }) { recent.clear(); requestClean() } }

    /** Deletes the timing logs, and marks a moment in them. */
    fun clearTimingLogs() = Perf.clear()
    fun markSlow() = Perf.mark()

    /** How many letter samples and whole words you've written. */
    private var libraryCounts = 0 to 0

    private fun refreshLibrary() {
        engine.run({ engine.libraryStats() to engine.wordStats() }, name = "engine.library_stats") { res ->
            res.getOrNull()?.let { (l, w) -> libraryCounts = l.values.sum() to w.size }
        }
    }

    // ======================================================================
    // the activity's life
    // ======================================================================

    /** The pen hovering over the window: the palm guard needs to know, wherever it hovers. Call it for every generic motion event. */
    fun hover(ev: android.view.MotionEvent) = surface.onHover(ev)

    fun resumed() { Perf.resumed(); Wiki.shows(this); if (prefs.wikiOn && Wiki.of(activity).link == null) WikiService.start(activity); refreshLibrary(); ticker.awake = true; ticked() }

    fun paused() {
        ticker.awake = false
        penFirst.flush()   // the pen's lift may never come
        commitPending()
        stopPlaying()
        handler.removeCallbacks(saveTask)
        if (doc.id.isNotEmpty()) save()
        recordHistory()
        engine.flush()   // learned letters waiting to be written
        Perf.paused()
    }

    /** Other documents' cleaned copies can be made again. */
    fun lowMemory() = recent.clear()

    fun closed() {
        if (DocIo.open == doc.id) DocIo.open = null
        ticker.awake = false
        penFirst.flush()
        engine.whenReady = null
        handler.removeCallbacksAndMessages(null)
        docInk.release()
        canvas?.release()
        feel?.release(); feel = null
    }

    // last, so that everything above is there when it runs
    init {
        runCatching { activity.display?.refreshRate }.getOrNull()?.let { Perf.refreshRate(it) }
        Perf.start(activity, prefs.perfLog)
        engine = Engine.get(activity)
        // what the worker has found waits for the pen too: showing it changes the page
        engine.whenReady = { show -> penFirst.run(go = show) }
        // the return marks you drew as samples, for telling your returns apart
        engine.run({ engine.loadReturns() }, name = "engine.returns") {}
        Ui.theme = prefs.theme
        Ui.prepare(activity)
        Perf.part("convert_pages") { engine.store.convertPages() }
        // files still in the other form (see compress-files) change over a little later
        handler.postDelayed({ DocIo.repack(engine.store) }, 8000)
        paper = PaperView(activity)
        penFrame = PenFrame(activity)
        wordLayer = WordLayer(activity).apply {
            inkPath = { inkPath(it) }
            inkDistance = { k, x, y -> this@HonePage.inkDistance(k, x, y) }
            inkAt = { android.graphics.PointF(-across + (dragOffset?.first ?: 0f), -scroll + (dragOffset?.second ?: 0f)) }
            away = { movedAway(it) }
            onSelection = { liveLayer.invalidate(); if (selected.isNotEmpty()) { putInWriting(); if (frames != null) closeFrames() }; stateChanged() }
            applyTheme(Ui.theme)
        }
        controlLayer = pageControls()
        liveLayer = LiveLayer(activity, ::poseOf, ::framesThrough)
        docInk = DocInkView(activity).apply {
            imagesDir = engine.store.imageFile("x").parentFile
            onShown = { g -> if (awaiting.isNotEmpty() && g >= awaitingUntil) { awaiting = emptyList(); awaitingUntil = 0; drawPending() } }
        }
        surface = PalmGuard(activity).apply {
            guarding = prefs.palmGuard
            palmMm = prefs.palmMm
            // a hand on the apparatus: another finger landing on the page doesn't reach it
            holdFingers = { tools.any { it.inHand } || (::pivots.isInitialized && pivots.inHand) }
            for (v in listOf(paper, docInk, liveLayer, penFrame, wordLayer, controlLayer)) addView(v, FrameLayout.LayoutParams(-1, -1))
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> pins.follow() }
        }
        apparatus = apparatusLayer { host.storage() }
        second = apparatusLayer { host.secondStorage() }.apply { visibility = View.GONE }
        pivots = pivotLayer()
        trials.apply()
        makeCanvas(prefs.backend)
        setMode(Mode.PEN)
        engine.prepareModels(download = false) {}
        refreshLibrary()
    }

    companion object {
        /** [display], waiting for the pen: once is enough. */
        private const val DISPLAY = "display"
        /** [putInOldest], after the pen's line. */
        private const val OLDEST = "oldest"
        /** [ticked]: once is enough. */
        private const val TICK = "tick"
        /** Copied ink: kept while the app runs, so it pastes into any of your documents. */
        private var inkClip: InkClip? = null
        /** A deleted document is kept this long. */
        const val KEPT_DAYS = 30
        /** The zoom's ends, and how near to a size the page clicks to (fitting the width, or its own) is taken for it. */
        const val ZOOM_LEAST = 0.4f
        const val ZOOM_MOST = 6f
        private val ZOOM_FITS = 0.93f..1.08f
        /** Most ink points kept in [recent] for documents other than the one just cleaned. */
        private const val RECENT_POINTS = 300_000
        /** All of a stroke rubbed out, however many points it has. */
        private val WHOLE = listOf(0.0..1e9)
        /** The inks and highlights on offer (null: the theme's ink, no highlight), and the marks words can be wrapped in. */
        val INKS = listOf(null to "Theme", 0xffd84343.toInt() to "Red", 0xffe08a1e.toInt() to "Orange",
            0xff3f9b4f.toInt() to "Green", 0xff3d7bd9.toInt() to "Blue", 0xff9a5bd6.toInt() to "Purple")
        val HIGHLIGHTS = listOf(null to "None", 0x66ffd54f to "Yellow", 0x5581e07a to "Green", 0x55ff8fb6 to "Pink", 0x5576b8ff to "Blue")
        val WRAPS = listOf("(" to ")", "[" to "]", "“" to "”", "‘" to "’", "«" to "»")
    }
}
