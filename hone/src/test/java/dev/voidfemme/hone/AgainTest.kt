package dev.voidfemme.hone

import android.graphics.Insets
import android.os.Bundle
import android.view.WindowInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment

/** Hone closed by Android and opened again, turned round, and with the keyboard up. */
class AgainTest : Drawers() {
    /** Everything held in memory goes, as when Android ends the app; only what was stored is left. */
    private fun endAndReopen() {
        val state = Bundle(); val doc = page.document.id
        screen.pause().saveInstanceState(state).stop().destroy(); idle(300)
        var stored = false; DocIo.run({}) { stored = true }; wait("it stored") { stored }
        Engine::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        screen = Robolectric.buildActivity(MainActivity::class.java).setup(state)
        page = MainActivity::class.java.getDeclaredField("page").apply { isAccessible = true }.get(screen.get()) as HonePage
        val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
        wait("the page") { loading.get(page) == null && page.height > 0f && page.document.id == doc }; idle(400)
    }

    @Test fun endedByAndroidAndOpenedAgain() {
        given("alpha beta"); val index = page.document.id
        page.openNew("Elsewhere"); wait("the new page") { page.document.id != index && page.document.meta.title == "Elsewhere" }; idle(300)
        given("gamma delta"); page.setNight(true)
        // ink not yet gone into the page when the app is ended
        val (x, y) = onPage(300f, 700f); ink(x to y, x + 20 * d to y - 30 * d, x + 40 * d to y, x + 60 * d to y - 30 * d)
        endAndReopen()
        assertEquals("Elsewhere", page.document.meta.title); assertEquals(3, words.size); assertEquals(listOf("gamma", "delta"), words.take(2).map { it.text?.text })
        assertTrue(Ui.theme.dark); picture("again-after-ending")
        // everything still answers
        press("draw"); assertTrue(key("draw").isSelected); press("write"); press("hand"); idle(300); assertNotNull(find("tidying")); press("hand"); idle(300)
        // and the way back is still there
        press("map"); idle(400); press("back"); wait("where it came from") { page.document.id == index && words.size == 2 }
    }

    @Test fun turnedRoundWhileWorking() {
        given("alpha beta"); press("draw")
        for (way in listOf(SIDEWAYS, UPRIGHT)) {
            RuntimeEnvironment.setQualifiers(way); endAndReopen()
            assertEquals(2, words.size); picture("again-" + (if (way == SIDEWAYS) "sideways" else "upright"))
            for (n in listOf("write", "erase", "undo", "tools", "settings")) assertTrue(n, key(n).height >= 48 * d - 1)
        }
    }

    private fun keyboard(high: Float) {
        val i = WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, (high * d).toInt())).setVisible(WindowInsets.Type.ime(), high > 0).build()
        views().filterIsInstance<Shell>().single().dispatchApplyWindowInsets(i); idle(300)
    }

    @Test fun withTheKeyboardUp() {
        repeat(26) { given("alpha beta gamma"); page.caretAtEnd(); page.paragraphBreak() }
        page.caretAtEnd(); idle(300); press("text"); idle(300); pressIn("type with the keyboard"); idle(300)
        page.cursor!!.let { c -> assertTrue("in view at once: $c of ${page.viewHeight}", c.top >= 0 && c.bottom <= page.viewHeight) }; keyboard(360f)
        val screenBottom = page.activity.window.decorView.height - 360 * d
        val c = page.cursor!!; assertTrue("the cursor's line is above the keyboard: ${onPage(0f, c.bottom).second} of $screenBottom", onPage(0f, c.bottom).second <= screenBottom)
        picture("keyboard-up")
        for (n in listOf("undo", "tools", "settings")) { val v = key(n); assertTrue("$n is above it", at(v, 0f, 1f).second <= screenBottom) }
        press("settings"); idle(300); press("machine"); idle(300); picture("keyboard-up-drawer")
        val last = reach("try the recogniser on a drawing"); assertTrue("the drawer scrolls clear of it", at(last, 0f, 1f).second <= screenBottom)
        press("settings"); idle(300)
        keyboard(0f); assertNotNull(find("settings")); picture("keyboard-down-again")
    }
}
