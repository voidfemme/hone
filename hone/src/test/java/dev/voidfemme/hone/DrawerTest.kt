package dev.voidfemme.hone

import android.view.View
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The drawer, by presses and by pulls, and everything **settings** holds. */
abstract class Drawers : OnScreen() {
    protected val drawer get() = views().filterIsInstance<Drawer>().firstOrNull()
    /** The drawer scrolled, as a finger would, until [name] can be touched. */
    protected fun reach(name: String): View {
        val v = key(name)
        v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), true); idle()
        return v
    }
    protected fun pressIn(name: String) { tap(at(reach(name))); idle(200) }
    protected fun typeInto(name: String, text: String) {
        pressIn(name)
        val f = key(name) as EditText
        assertTrue("$name has the cursor", f.isFocused)
        f.setText(text); f.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); idle(200)
        assertFalse(f.isFocused)
    }
    /** The pull: from a name, out, to the row of key [row], and let go there. */
    protected fun pull(name: String, row: Int, out: Float = 90f, letGo: Boolean = true): Touch {
        val n = key(name); val (x, y) = at(n)
        val d0 = views().filterIsInstance<Drawer>().firstOrNull() ?: n.let { (it.parent as android.view.ViewGroup).let { g -> (0 until g.childCount).map { i -> g.getChildAt(i) } }.filterIsInstance<Drawer>().first() }
        val ty = at(d0, 0f, 0f).second + d0.rowTop + (row + 0.5f) * d0.rowHeight
        val side = if (page.settings.leftHanded) -1 else 1
        val f = finger().down(x to y).to(x + side * out * d to y, 6).to(x + side * out * d to ty, 6)
        if (letGo) { f.up(); idle(300) }
        return f
    }
}

class DrawerTest : Drawers() {
    @Test fun aPressOpensAndClosesIt() {
        assertNull(drawer)
        press("settings"); idle(200)
        assertTrue(drawer!!.open)
        picture("drawer-settings")
        press("settings"); idle(300)
        assertNull(drawer)
    }

    @Test fun aPullLandsOnAKey() {
        pull("settings", 1); assertTrue(Ui.theme.dark); assertNull("it goes in by itself", drawer)
        pull("settings", 1); assertFalse(Ui.theme.dark)
        pull("settings", 5); assertTrue(drawer!!.open)
        assertTrue("theme shows", find("theme: Monokai") != null)
        picture("drawer-theme")
    }

    @Test fun aPullShowsWhereItIsAndGoesBack() {
        val f = pull("settings", 2, letGo = false)
        assertTrue((key("hold page") as WordKey).aimed)
        picture("drawer-pulled")
        f.to(at(key("settings"))).up(); idle(300)
        assertNull(drawer); assertEquals("off", page.get("hold-page"))
        pull("settings", 2, letGo = false).cancel(); idle(300)
        assertNull(drawer); assertEquals("off", page.get("hold-page"))
    }

    @Test fun itCanBeCaughtOnItsWay() {
        press("settings"); idle(48)
        press("settings"); idle(400)
        assertNull(drawer)
    }

    @Test fun backClosesTheDrawerThenTheSelection() {
        given("alpha beta")
        finger().down(onWord("alpha")).also { idle(500) }.up(); idle(200)
        press("settings"); idle(200)
        screen.get().onBackPressedDispatcher.onBackPressed(); idle(300)
        assertNull(drawer); assertTrue(page.selection.isNotEmpty())
        screen.get().onBackPressedDispatcher.onBackPressed(); idle()
        assertTrue(page.selection.isEmpty())
    }

    @Test fun theDrawerCoversAnInstrumentLeftUnderIt() {
        val dot = page.apparatus.engine.currentPose().pivot.let { it.x * d to it.y * d }
        press("settings"); idle(200)
        val under = at(drawer!!, 0.6f, 0.5f)
        press("settings"); idle(300)
        finger().down(dot).to(under, 20).up(); idle(500)
        val was = page.apparatus.engine.currentPose().pivot
        press("settings"); idle(200)
        finger().down(under).to(under.first + 100f to under.second).up(); idle(200)
        assertEquals(was.x, page.apparatus.engine.currentPose().pivot.x, 1f)
    }

    @Config(qualifiers = SIDEWAYS) @Test fun sidewaysItIsAllThere() {
        press("settings"); idle(200); picture("drawer-sideways")
        assertTrue(at(key("settings"), 1f, 1f).second < 800 * d)
        assertTrue(at(key("machine"), 1f, 1f).second < 800 * d)
    }

    @Config(fontScale = 2f) @Test fun largeText() { press("settings"); idle(200); picture("drawer-large-text"); pressIn("vibration") }

    @Test fun theKeyboardLeavesRoomForTheField() {
        press("settings"); idle(200)
        val shell = page.surface.parent as Shell
        shell.keyboard = (400 * d).toInt(); idle()
        assertTrue(at(reach("sound, typed"), 1f, 1f).second < shell.height - 400 * d + 1)
        picture("drawer-keyboard")
    }
}

class SettingsDrawerTest : Drawers() {
    @Test fun theHandMovesTheRail() {
        val was = at(key("write")).first
        pull("settings", 0); idle(200)
        assertEquals("on", page.get("left-handed"))
        assertTrue(at(key("write")).first > was + 300 * d)
        press("settings"); idle(200); picture("drawer-left-hand")
        pressIn("write with the right hand")
        assertEquals(was, at(key("write")).first, 1f)
    }

    @Test fun switchesRangesAndFigures() {
        press("settings"); idle(200)
        pressIn("words glide into place"); assertEquals("off", page.get("glide"))
        pressIn("words glide into place"); assertEquals("on", page.get("glide"))
        pressIn("vibration"); assertEquals("off", page.get("vibration"))
        val t = reach("sound")
        finger().down(at(t, 0.4f)).to(at(t, 1f)).up(); idle()
        assertEquals("100", page.get("sound-volume"))
        finger().down(at(t, 0.9f)).to(at(t, 0.3f)).cancel(); idle()
        assertEquals("a cancelled slide goes back", "100", page.get("sound-volume"))
        typeInto("sound, typed", "35"); assertEquals("35", page.get("sound-volume"))
        typeInto("sound, typed", "9000"); assertEquals("35", page.get("sound-volume"))
        assertEquals("35", (key("sound, typed") as EditText).text.toString())
    }

    @Test fun palmAndHoldingThePage() {
        pull("settings", 2); assertEquals("on", page.get("hold-page"))
        pull("settings", 3)
        pressIn("ignore fingers near the pen"); assertFalse(page.surface.guarding)
        typeInto("size of a palm, typed", "25"); assertEquals(25f, page.surface.palmMm, 0.01f)
    }

    @Test fun everyPartOfTheThemeCanBeSet() {
        pull("settings", 5)
        for ((n, t) in Theme.presets) { pressIn("theme: $n"); assertEquals(n, t, Ui.theme) }
        pressIn("theme: Bauhaus")
        for ((k, name) in listOf("page" to "page", "ink" to "writing", "doodle" to "drawings", "chrome" to "round the page", "surface" to "drawers", "text" to "words and lines",
            "accent" to "active", "labels" to "quiet words", "selection" to "selected", "link" to "links")) {
            typeInto("$name colour", "#3d7bd9")
            assertEquals(k, 0xff3d7bd9.toInt(), Ui.theme.colors().first { it.first == k }.second)
        }
        pressIn("theme: Bauhaus")
        typeInto("page colour", "nonsense"); assertEquals(Theme.BAUHAUS.page, Ui.theme.page)
        typeInto("paper texture, typed", "0.5"); assertEquals(0.5, Ui.theme.paper, 0.001)
        typeInto("grain, typed", "2"); assertEquals(2.0, Ui.theme.grain, 0.001)
        typeInto("line weight, typed", "3"); assertEquals(3.0, Ui.theme.rule, 0.001)
        pressIn("typeface: system"); assertEquals("system", Ui.theme.font)
        pressIn("lowercase"); assertFalse(Ui.theme.lowercase)
        assertEquals("kept", Ui.theme, page.settings.theme)
    }

    @Test fun theMachine() {
        pull("settings", 6); picture("drawer-machine")
        pressIn("how ink is drawn: Plain"); assertEquals("0", page.get("renderer"))
        for ((name, key) in listOf("keep worked-out letters" to "analysis-cache", "compress files" to "compress-files", "thin out old checkpoints" to "thin-checkpoints", "keep a timing log" to "timing-log")) {
            val was = page.get(key); pressIn(name); assertNotEquals(name, was, page.get(key))
        }
        page.set("timing-log", "on")
        typeInto("in memory, typed", "12"); assertEquals("12", page.get("analysis-cache-ram-mb"))
        typeInto("in storage, typed", "64"); assertEquals("64", page.get("analysis-cache-disk-mb"))
        fun logs() = Perf.file!!.parentFile!!.listFiles().orEmpty().sumOf { it.length() }
        fun marks() = Perf.file!!.parentFile!!.listFiles().orEmpty().sumOf { f -> f.readLines().count { "mark" in it && "slow" in it } }
        pressIn("mark this moment as slow"); page.paused(); wait("the mark") { marks() == 1 }
        pressIn("delete the timing logs"); assertTrue("asks first", logs() > 0)
        pressIn("delete the timing logs"); page.paused(); wait("the logs to go") { marks() == 0 }
    }
}
