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
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { if (drawer.shows != null) drawer.close() else page.selection = emptySet() }
    }

    /** What the pen does. */
    private enum class Pen { WRITE, DRAW, SELECT, ERASE }
    private var pen = Pen.WRITE
    /** What it goes back to when a held key is let go. */
    private var before = Pen.WRITE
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
    private lateinit var undo: StepKey
    private lateinit var redo: StepKey
    private lateinit var map: Pulls

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = HonePage(this, Around())
        page.showText = false   // the page is your writing; what it was read as shows when asked for
        shell = Shell(this, page)
        feel = Feel(this, shell)
        fingers = PageFingers(this, page)
        page.surface.addView(fingers, FrameLayout.LayoutParams(-1, -1))

        write = ModeKey(this, Sign.WRITE, "write", { use(Pen.WRITE) }, ::useBefore)
        draw = ModeKey(this, Sign.DRAW, "draw", { use(Pen.DRAW) }, ::useBefore, again = { once = true; shell.strip.say("Draws once, then writes again."); refresh() })
        select = ModeKey(this, Sign.SELECT, "select", { use(Pen.SELECT) }, ::useBefore)
        erase = ModeKey(this, Sign.ERASE, "erase", { use(Pen.ERASE) }, ::useBefore)
        val out = { if (shell.mirrored) -1 else 1 }
        undo = StepKey(this, Sign.UNDO, "undo", out, ::step, ::tick)
        redo = StepKey(this, Sign.REDO, "redo", out, { on -> step(!on) }, ::tick)
        drawer = Drawer(this, ::tick, ::refresh)
        // the rows, for good: tools, text, insert, page, map, hand, settings
        map = MapDrawer(page, { drawer }, ::refresh).pulls
        val names = listOf(null, null, null, null, map, null, SettingsDrawer(page, ::refresh).pulls).map { p -> p?.let { NameKey(this, it, drawer, out) } }
        shell.assemble(listOf(write, draw, select, erase, undo, redo), names, drawer)
        // Android's back: the drawer goes in, then the selection goes, then the app
        onBackPressedDispatcher.addCallback(this, back)

        shell.setOnApplyWindowInsetsListener { _, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            shell.setInsets(i.left, i.top, i.right, i.bottom)
            shell.keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
            WindowInsets.CONSUMED
        }
        setContentView(shell)
        refresh()
        last = page.settings.lastDoc?.takeIf { it in page.docIds() && !page.settings.startOnIndex }
        shell.post { opened = true; page.open(last) }
    }

    private fun use(p: Pen) {
        before = pen; once = false
        pen = p
        fingers.penSelects = p == Pen.SELECT; fingers.penErases = p == Pen.ERASE
        val m = if (p == Pen.DRAW) HonePage.Mode.DOODLE else HonePage.Mode.PEN
        if (page.mode != m) page.setMode(m) else refresh()
    }

    private fun useBefore() = use(before)

    /** One change back, or on again. False when there is none. */
    private fun step(back: Boolean): Boolean {
        val can = if (back) page.canUndo else page.canRedo
        if (back) page.undoLast() else page.redoLast()
        return can
    }

    private fun tick() { feel?.cue(Cue(CueKind.SPIN)) }

    /** Everything around the page says what is so now. */
    private fun refresh() {
        if (!::drawer.isInitialized) return
        write.on = pen == Pen.WRITE; draw.on = pen == Pen.DRAW; select.on = pen == Pen.SELECT; erase.on = pen == Pen.ERASE
        draw.label = if (once) "once" else "draw"
        draw.contentDescription = if (once) "draw, once" else "draw"
        shell.mirrored = page.settings.leftHanded
        feel?.let { it.volume = page.settings.soundVolume / 100f; it.haptics = page.settings.haptics }
        val light = !Ui.theme.dark
        if (light != lightBars) window.decorView.windowInsetsController?.let { c ->
            lightBars = light
            val bars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            c.setSystemBarsAppearance(if (light) bars else 0, bars)
        }
        back.isEnabled = drawer.shows != null || page.selection.isNotEmpty()
        shell.refresh()
        moved()
    }

    /** The page was drawn again: the few things that follow it, each redrawn only when it changed. */
    private fun moved() {
        if (!::drawer.isInitialized) return
        undo.quiet = !page.canUndo; redo.quiet = !page.canRedo
        if (titled !== page.document) { titled = page.document; shell.strip.title.text = page.title() }
        shell.invalidate()
    }

    private inner class Around : HonePage.Host {
        override fun say(text: String) { if (::shell.isInitialized) shell.strip.say(text) }
        override fun storage(): View? = if (::shell.isInitialized) shell.home else null
        override fun supply(): View? = if (::shell.isInitialized) shell.supply else null
        override fun pivotReturn(): View? = supply()
        override fun changed() {
            if (opened && page.document.id.isNotEmpty() && page.document.id != last) { last = page.document.id; page.settings.lastDoc = last }
            refresh()
        }
        override fun shown() = moved()
        override fun busy(label: String?) { say(label ?: "") }
        override fun strokeDone() { if (once) use(Pen.WRITE) }
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (e.isCtrlPressed) when (code) {
            KeyEvent.KEYCODE_Z -> { step(!e.isShiftPressed); return true }
            KeyEvent.KEYCODE_Y -> { step(false); return true }
            KeyEvent.KEYCODE_A -> { page.selectAll(); return true }
            KeyEvent.KEYCODE_O -> { drawer.show(map, 2); return true }
            KeyEvent.KEYCODE_PAGE_UP -> { page.stepDoc(-1); return true }
            KeyEvent.KEYCODE_PAGE_DOWN -> { page.stepDoc(1); return true }
        }
        when (code) {
            KeyEvent.KEYCODE_PAGE_UP -> { page.scrollBy(-0.85f * page.viewHeight); return true }
            KeyEvent.KEYCODE_PAGE_DOWN -> { page.scrollBy(0.85f * page.viewHeight); return true }
        }
        return page.key(code, e) || super.onKeyDown(code, e)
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
    override fun onPause() { page.paused(); super.onPause() }
    override fun onLowMemory() { super.onLowMemory(); page.lowMemory() }
    override fun onDestroy() { feel?.release(); feel = null; page.closed(); super.onDestroy() }
}
