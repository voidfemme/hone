package dev.voidfemme.hone

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind

/** Hone on a tablet: one page, the instruments, and the rail beside it. */
class MainActivity : ComponentActivity() {
    private lateinit var page: HonePage
    private lateinit var shell: Shell
    private lateinit var fingers: PageFingers
    private lateinit var drawer: Drawer
    private var feel: Feel? = null
    private val keys by lazy { TextKeys(page, ::refresh) }
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { if (somethingOut) putAway() else page.followBack() }
    }
    /** Something is out or chosen that Android's back puts away before it leaves the page. */
    private val somethingOut get() = places.naming || drawer.shows != null || page.selection.isNotEmpty() || page.rewriting != null || lows.any { it.isOpen } || page.tableEdit != null || page.tableAdding != null || page.selectedControl != null || page.openGather != null || page.readKey != null || page.frames != null || ::blades.isInitialized && blades.cursorOut
    private fun putAway() { if (places.naming) places.endNaming(false) else if (drawer.shows != null) drawer.close() else if (page.rewriting != null) page.cancelRewrite() else if (lows.any { it.isOpen }) lows.forEach { it.close() } else if (page.tableEdit != null || page.tableAdding != null) page.endTableEdit() else if (page.selectedControl != null) page.selectedControl = null else if (page.openGather != null) page.openGather = null else if (page.readKey != null) page.readKey = null else if (page.frames != null) page.closeFrames() else if (page.selection.isNotEmpty()) page.selection = emptySet() else blades.cursorLeft() }

    /** What the pen does. */
    private enum class Pen { WRITE, DRAW, SELECT, ERASE, FILL }
    private var pen = Pen.WRITE
    /** What it goes back to when a held key is let go. */
    private var before = Pen.WRITE
    /** What it did before frames were opened; null while none are. */
    private var beforeFrames: Pen? = null
    /** Drawing for one stroke only. */
    private var once = false

    /** The document open now, so the app comes back to it. */
    private var last: String? = null
    private var opened = false
    /** The document [Shell.Strip.title] was last made from. */
    private var titled: dev.voidfemme.hone.core.Doc? = null
    private var lightBars: Boolean? = null

    private lateinit var write: ModeKey
    private lateinit var draw: ModeKey
    private lateinit var select: ModeKey
    private lateinit var erase: ModeKey
    private lateinit var fill: ModeKey
    private lateinit var undo: StepKey
    private lateinit var redo: StepKey
    private lateinit var map: Pulls
    private lateinit var text: Pulls
    private lateinit var blade: Blade
    private lateinit var blades: Blades
    private lateinit var typist: Typist
    private lateinit var places: PlacesRow
    private lateinit var guide: Guide
    private lateinit var words: FigureWords
    private lateinit var handles: Handles
    private lateinit var turnDot: TurnDot
    private lateinit var reading: ReadLayer
    private lateinit var frame: ControlFrame
    private lateinit var large: WriteLarge
    private lateinit var finder: FindBar
    private lateinit var practice: PracticeCard
    private lateinit var graphs: AnalysisCard
    private lateinit var hand: HandDrawer
    private lateinit var trying: TryCard
    private val lows get() = listOf(large, finder, practice, graphs, trying)
    private var wordsAt: dev.voidfemme.hone.core.apparatus.Vec2? = null
    private lateinit var cursor: LooseCursor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = HonePage(this, Around())
        page.showText = false   // the page is your writing; what it was read as shows when asked for
        shell = Shell(this, page)
        feel = Feel(this, shell)
        fingers = PageFingers(this, page)
        page.surface.onPen = { fingers.stopFling() }
        reading = ReadLayer(this, page) { if (::blades.isInitialized) { blades.moved(); blade.follow() } }
        page.surface.addView(reading, FrameLayout.LayoutParams(-1, -1))
        page.surface.addView(fingers, FrameLayout.LayoutParams(-1, -1))
        cursor = LooseCursor(this, page.settings, PageSpot(page, { blades.cursorLeft() }, { blades.cursorTapped() })).apply { penTakes = { pen == Pen.WRITE } }
        handles = Handles(this, page) { shell.strip.say(it) }
        page.surface.addView(cursor, FrameLayout.LayoutParams(-1, -1))
        page.surface.addView(handles, FrameLayout.LayoutParams(-1, -1))
        turnDot = TurnDot(this, page) { shell.strip.say(it) }
        page.surface.addView(turnDot, FrameLayout.LayoutParams(-1, -1))
        frame = ControlFrame(this, page)
        page.surface.addView(frame, FrameLayout.LayoutParams(-1, -1))

        write = ModeKey(this, Sign.WRITE, "write", { use(Pen.WRITE) }, ::useBefore)
        draw = ModeKey(this, Sign.DRAW, "draw", { use(Pen.DRAW) }, ::useBefore, again = { once = true; shell.strip.say("Draws once, then writes again."); refresh() })
        select = ModeKey(this, Sign.SELECT, "select", { use(Pen.SELECT) }, ::useBefore)
        erase = ModeKey(this, Sign.ERASE, "erase", { use(Pen.ERASE) }, ::useBefore)
        fill = ModeKey(this, Sign.FILL, "fill", { use(Pen.FILL) }, ::useBefore)
        val out = { if (shell.mirrored) -1 else 1 }
        undo = StepKey(this, Sign.UNDO, "undo", out, ::step, ::tick)
        redo = StepKey(this, Sign.REDO, "redo", out, { on -> step(!on) }, ::tick)
        drawer = Drawer(this, ::tick, ::refresh)
        // the rows, for good: tools, text, insert, page, map, hand, settings
        map = MapDrawer(page, { drawer }, ::refresh).pulls
        typist = Typist(this, page) { blades.cursorAsked = false; keepInView(); refresh() }
        blade = Blade(this, ::refresh) { blades.putAway() }
        blades = Blades(page, blade, fingers, { drawer.shows != null }, ::type, ::tick, { letter, name -> hand.look(letter, name) }, ::refresh)
        guide = Guide(this, page, ::refresh)
        words = FigureWords(this, page).apply { area = ::pageArea; covered = ::overPage }
        large = WriteLarge(this, page, ::refresh)
        finder = FindBar(this, page, ::refresh)
        val about = PageDrawer(page, { drawer }, ::find, ::refresh).pulls
        practice = PracticeCard(this, page, ::refresh); graphs = AnalysisCard(this, page, ::refresh); trying = TryCard(this, page, ::refresh)
        hand = HandDrawer(page, { drawer }, { k -> lows.forEach { it.close() }; practice.open(k) }, { alone(graphs) }, ::refresh)
        val insert = InsertDrawer(page, { drawer }, { use(Pen.DRAW) }, { alone(large) }, ::refresh).pulls
        val tools = ToolsDrawer(page, { drawer }, ::refresh).pulls
        fingers.settled = { blades.askedNoMore(); blades.update(); moved() }
        fingers.cursorPut = { blades.cursorLeft() }
        text = TextDrawer(page, ::type, ::refresh).pulls
        places = PlacesRow(this, page, { drawer.close() }, ::refresh)
        shell.strip.title.setOnClickListener { drawer.close(); places.rename() }
        val names = listOf(tools, text, insert, about, map, hand.pulls, SettingsDrawer(page, { drawer.close(); alone(trying) }, ::refresh).pulls).map { p -> p?.let { NameKey(this, it, drawer, out) } }
        shell.assemble(listOf(write, draw, select, erase, undo, redo, fill, null), names, drawer, blade, typist, guide, words, lows, LooseCursor(this, page.settings, FieldSpot(page.host::fieldTextSize)), places,
            Refusals(this, page, { r -> shell.strip.say(r.why, long = r.kind == Refusal.Kind.FAILED) }) { feel?.refused(it) })
        // Android's back: the drawer goes in, then the selection goes, then the page before this one comes, then the app goes
        onBackPressedDispatcher.addCallback(this, back)

        shell.setOnApplyWindowInsetsListener { _, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            shell.setInsets(i.left, i.top, i.right, i.bottom)
            shell.keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
            shell.post(::keepInView)
            WindowInsets.CONSUMED
        }
        setContentView(shell)
        refresh()
        last = page.settings.lastDoc?.takeIf { page.exists(it) && !page.settings.startOnIndex }
        page.way = savedInstanceState?.getStringArrayList(WAY) ?: page.settings.way
        // it opens on the opening page: the page you were on is the way back
        if (savedInstanceState == null && page.settings.startOnIndex) page.settings.lastDoc?.takeIf { !page.isRoot(it) }?.let { page.way = page.way + "$it 0" }
        shell.post { opened = true; page.open(last) }
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putStringArrayList(WAY, ArrayList(page.way)) }

    private fun use(p: Pen) {
        // to write is to be done with a drawing's frames
        if (p == Pen.WRITE && page.frames != null) page.closeFrames()
        before = pen; once = false
        pen = p
        fingers.penSelects = p == Pen.SELECT; fingers.penErases = p == Pen.ERASE; fingers.penFills = p == Pen.FILL
        val m = if (p == Pen.DRAW) HonePage.Mode.DOODLE else HonePage.Mode.PEN
        if (page.mode != m) page.setMode(m) else refresh()
    }

    /** One of the cards at the page's foot, in place of any other. */
    private fun alone(x: Low) { for (o in lows) if (o !== x) o.close(); x.open() }
    private fun find() { drawer.close(); alone(finder) }

    private fun useBefore() = use(before)

    /** The keyboard comes up and types where the cursor is, or at the end. */
    private fun type() { drawer.close(); page.selection = emptySet(); typist.begin(); if (!page.hasCaret) page.caretAtEnd(); refresh(); shell.post(::keepInView) }

    /** While typing, the cursor's line stays above the keyboard. */
    private fun keepInView() {
        if (!typist.isFocused) return
        val c = page.cursor ?: return
        val low = page.viewHeight - drawer.covered - c.height()
        if (c.bottom > low) page.scrollBy(c.bottom - low) else if (c.top < 0) page.scrollBy(c.top - c.height())
        page.caretInSight()
    }

    /** One change back, or on again. False when there is none. */
    private fun step(back: Boolean): Boolean {
        val can = if (back) page.canUndo else page.canRedo
        if (!can) Refusals.asked(if (back) undo else redo)
        if (back) page.undoLast() else page.redoLast()
        // what is open about it (a drawing's colour) shows it as it is again
        refresh()
        return can
    }

    private fun tick() { feel?.cue(Cue(CueKind.SPIN)) }

    /** Everything around the page says what is so now. */
    private fun refresh() {
        if (!::drawer.isInitialized) return
        // frames are open: the pen draws in them; done, it does what it did
        if ((page.frames != null) != (beforeFrames != null)) { val was = beforeFrames; beforeFrames = if (was == null) pen else null; return if (was == null) use(Pen.DRAW) else if (pen == Pen.DRAW) use(was) else refresh() }
        write.on = pen == Pen.WRITE; draw.on = pen == Pen.DRAW; select.on = pen == Pen.SELECT; erase.on = pen == Pen.ERASE; fill.on = pen == Pen.FILL
        draw.label = if (once) "once" else "draw"
        draw.contentDescription = if (once) "draw, once" else "draw"
        shell.mirrored = page.settings.leftHanded
        shell.made = page.trials.shelfShown
        shell.shelf.contentDescription = page.trials.machines.shelf.firstOrNull()?.let { "folded pivots: ${it.name}" }
        feel?.let { it.volume = page.settings.soundVolume / 100f; it.haptics = page.settings.haptics }
        val light = !Ui.theme.dark
        if (light != lightBars) window.decorView.windowInsetsController?.let { c ->
            lightBars = light
            val bars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            c.setSystemBarsAppearance(if (light) bars else 0, bars)
        }
        back.isEnabled = somethingOut || page.canFollowBack
        shell.refresh()
        places.update(drawer.shows === map)
        blades.update()
        fingers.still = page.chapter != null
        guide.update(); lows.forEach { it.follow() }
        moved()
    }

    private fun pageArea() = page.surface.let { s -> android.graphics.RectF(s.left.toFloat(), s.top.toFloat(), s.right.toFloat(), s.bottom.toFloat()) }

    /** What lies over the page now: the lesson's card, and the instruments. */
    private fun overPage(): List<android.graphics.RectF> {
        val d = resources.displayMetrics.density; val out = ArrayList<android.graphics.RectF>()
        guide.covers.takeIf { !it.isEmpty }?.let { out.add(it.apply { offset(guide.left.toFloat(), guide.top.toFloat()) }) }
        fun round(v: List<dev.voidfemme.hone.core.apparatus.Vec2>) = android.graphics.RectF(v.minOf { it.x } * d, v.minOf { it.y } * d, v.maxOf { it.x } * d, v.maxOf { it.y } * d)
        for (e in page.tools.map { it.engine }) if (page.pins.sees(e.pivot.value) || page.pins.sees(e.kin.tip(e.currentPose()))) {
            for (i in 0..1) out.add(round(e.barPolygon(i)))
            out.add(round(listOf(e.pivot.value, e.kin.tip(e.currentPose()))).apply { inset(-12 * d, -12 * d) })
        }
        for (p in page.pivots.chain.pivots) if (page.pins.sees(p.centre.value) || page.pins.sees(page.pivots.chain.tip(p))) out.add(round(listOf(p.centre.value, page.pivots.chain.tip(p))).apply { inset(-12 * d, -12 * d) })
        return out
    }

    /** The one drawing that is selected has its handles, while nothing else is going on. */
    private fun handle() {
        val f = page.selection.singleOrNull()?.takeIf { drawer.shows == null && !fingers.choosing }?.let { page.document.figureByKey(it) }
        // while it is said what the drawing follows, the point it turns about is on it, and the handles are not
        val dot = turnDot.put(f?.takeIf { blade.openPart == "motion" })
        handles.put(f.takeIf { !dot }, f?.let { g -> page.shownWords.firstOrNull { it.key in page.selection }?.box })
    }

    /** The page was drawn again: the few things that follow it, each redrawn only when it changed. */
    private fun moved() {
        if (!::drawer.isInitialized) return
        undo.quiet = !page.canUndo; redo.quiet = !page.canRedo
        if (titled !== page.document) { titled = page.document; shell.strip.title.text = page.title() }
        places.changed()
        page.trials.note(); reading.update(); blades.moved(); handle(); frame.put(page.selectedControl?.takeIf { drawer.shows == null })
        if (page.chapter != null && wordsAt != page.inkCorner()) { wordsAt = page.inkCorner(); words.update() }
        shell.invalidate()
    }

    private inner class Around : HonePage.Host {
        override fun say(text: String) { if (::shell.isInitialized) shell.strip.say(text) }
        override fun refuse(r: Refusal) { if (::shell.isInitialized && ::drawer.isInitialized) shell.refusals.refuse(r) else say(r.why) }
        override fun storage(): View? = if (::shell.isInitialized) shell.home else null
        override fun secondStorage(): View? = if (::shell.isInitialized) shell.second else null
        override fun supply(): View? = if (::shell.isInitialized) shell.supply else null
        override fun pivotReturn(): View? = supply()
        override fun shelf(): View? = if (::shell.isInitialized) shell.shelf else null
        override fun machineTapped(p: dev.voidfemme.hone.core.apparatus.ChainPivot?) { drawer.close(); blades.askMachine(p) }
        override fun changed() {
            if (opened && page.document.id.isNotEmpty() && page.document.id != last) { last = page.document.id; page.settings.lastDoc = last; page.settings.way = page.way }
            refresh()
        }
        override fun shown() = moved()
        override fun busy(label: String?) { say(label ?: "") }
        override fun chapterChanged() { if (::words.isInitialized) { refresh(); words.update() } }
        override fun readingTapped() { drawer.close(); blades.askWidth() }
        override fun speedTapped(p: dev.voidfemme.hone.core.apparatus.ChainPivot) { drawer.close(); blades.askSpeed(p) }
        override fun unboundTapped(control: Long) { page.selectedControl = control; blade.open("sets") }
        override fun wantsMark(mark: InkMark) = mark == InkMark.RETURN && page.settings.linesAsWritten
        override fun drew(mark: InkMark, at: android.graphics.RectF): Boolean { page.paragraphBreak(); return true }
        override fun foldedTapped() { say("Drag the apparatus onto the page.") }
        override fun strokeDone() { places.endNaming(true); page.selectedControl?.let { page.selectedControl = null }; page.openGather = null; page.readKey = null; blades.askedNoMore(); blades.cursorAsked = false; blades.update(); if (once) use(Pen.WRITE) }
    }

    /** A key that nothing on screen used. */
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        // one that a text field had no use for (backspace once it is empty) was still meant for the field: the page keeps its words
        if (window.decorView.findFocus() is android.widget.EditText && (code in EDITS || !e.isCtrlPressed && code != KeyEvent.KEYCODE_ESCAPE)) return super.onKeyDown(code, e)
        if (e.isCtrlPressed) when (code) {
            KeyEvent.KEYCODE_Z -> { step(!e.isShiftPressed); return true }
            KeyEvent.KEYCODE_Y -> { step(false); return true }
            KeyEvent.KEYCODE_A -> { page.selectAll(); return true }
            KeyEvent.KEYCODE_C -> { page.copySelection(); return true }
            KeyEvent.KEYCODE_X -> { page.copySelection(); page.deleteSelection(); return true }
            KeyEvent.KEYCODE_V -> { blades.paste(); return true }
            KeyEvent.KEYCODE_B -> { keys.setBold(); return true }
            KeyEvent.KEYCODE_I -> { keys.setItalic(); return true }
            KeyEvent.KEYCODE_U -> { keys.setUnderline(); return true }
            KeyEvent.KEYCODE_F -> { find(); return true }
            KeyEvent.KEYCODE_O -> { drawer.show(map, 2); return true }
            KeyEvent.KEYCODE_0 -> { page.fitWidth(); return true }
            KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS -> { page.zoomTo(page.zoom * 1.25f); return true }
            KeyEvent.KEYCODE_MINUS -> { page.zoomTo(page.zoom / 1.25f); return true }
            KeyEvent.KEYCODE_PAGE_UP -> { page.stepDoc(-1); return true }
            KeyEvent.KEYCODE_PAGE_DOWN -> { page.stepDoc(1); return true }
        }
        when (code) {
            KeyEvent.KEYCODE_PAGE_UP -> { page.scrollBy(-0.85f * page.viewHeight); return true }
            KeyEvent.KEYCODE_PAGE_DOWN -> { page.scrollBy(0.85f * page.viewHeight); return true }
        }
        if (code == KeyEvent.KEYCODE_ESCAPE && somethingOut) { putAway(); return true }
        if (page.selection.isNotEmpty() && (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL)) { page.deleteSelection(); return true }
        return typist.key(code, e) || super.onKeyDown(code, e)
    }

    /** Samsung's pen gives touches made with its button held numbers of its own (211 down, 212 up, 213 move, 214 cancel). */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val plain = when (ev.actionMasked) { 211 -> MotionEvent.ACTION_DOWN; 212 -> MotionEvent.ACTION_UP; 213 -> MotionEvent.ACTION_MOVE; 214 -> MotionEvent.ACTION_CANCEL; else -> return super.dispatchTouchEvent(ev) }
        if (plain == MotionEvent.ACTION_DOWN) fingers.buttonHeld = true
        val e = MotionEvent.obtain(ev); e.action = plain
        return super.dispatchTouchEvent(e).also { e.recycle() }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean { page.hover(ev); return super.dispatchGenericMotionEvent(ev) }
    override fun onResume() { super.onResume(); page.resumed() }
    private companion object {
        const val WAY = "way"
        /** With Ctrl or without, these change words: the field's while one is typed in. */
        val EDITS = setOf(KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_V,
            KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_U, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL)
    }
    override fun onPause() { page.paused(); super.onPause() }
    override fun onLowMemory() { super.onLowMemory(); page.lowMemory() }
    override fun onDestroy() { feel?.release(); feel = null; page.closed(); super.onDestroy() }
}
