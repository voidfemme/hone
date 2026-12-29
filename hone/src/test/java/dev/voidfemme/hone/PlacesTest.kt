package dev.voidfemme.hone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The line over the page: back, the opening page and the nearest hub, by touch. */
class PlacesTest : Drawers() {
    private val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
    private fun ready(id: String) { wait("document $id") { loading.get(page) == null && page.document.id == id }; idle(300) }
    private fun places() = views().filterIsInstance<PlaceKey>()
    private fun says(name: String) = wait("$name; there are ${places().map { it.contentDescription }}") { find(name) != null }
    private fun androidBack() { screen.get().onBackPressedDispatcher.onBackPressed(); idle(300) }

    /** The opening page leads to garden and to do; garden leads to three plants. Attic: no links. */
    private lateinit var root: String; private lateinit var garden: String; private lateinit var todo: String; private lateinit var rose: String; private lateinit var attic: String
    private fun notebook() {
        root = page.document.id
        given("Garden chores here")
        garden = page.linkToNew(setOf(words[0].id)); todo = page.linkToNew(setOf(words[1].id))
        page.openAt(garden); ready(garden)
        given("Rose Fern Moss"); rose = page.linkToNew(setOf(words[0].id)); for (w in words.drop(1)) page.linkToNew(setOf(w.id))
        attic = page.makeDoc("Attic")
        page.followBack(); ready(root)
    }

    @Test fun eachGoesWhereItSays() {
        says("back to: nowhere yet"); says("opening page: you are here"); says("nearest hub: none near")
        press("back to: nowhere yet"); press("opening page: you are here"); press("nearest hub: none near")
        notebook()
        says("nearest hub: Garden"); picture("places-opening")
        press("nearest hub: Garden"); ready(garden)
        says("back to: Index"); says("opening page: Index"); says("nearest hub: none near")
        page.openAt(rose); ready(rose); says("back to: Garden"); says("nearest hub: Garden"); picture("places")
        press("opening page: Index"); ready(root); says("back to: Rose")
        press("back to: Rose"); ready(rose); says("back to: Garden")
        press("back to: Garden"); ready(garden); press("back to: Index"); ready(root); says("back to: nowhere yet")
        // no links lead there
        page.openAt(attic); ready(attic); says("nearest hub: none near")
    }

    @Test fun linksJustMadeCount() {
        root = page.document.id; given("one two three"); val one = page.linkToNew(setOf(words[0].id))
        val other = page.makeDoc("Other"); page.openAt(other); ready(other); given("alpha beta gamma")
        says("nearest hub: none near")
        page.setLink(setOf(words[0].id), dev.voidfemme.hone.core.WordStyle.docLink(one)); for (w in words.drop(1)) page.linkToNew(setOf(w.id))
        page.openAt(one); ready(one); says("nearest hub: Other")
    }

    @Test fun androidsBackPutsAwayThenGoesBackThenLeaves() {
        notebook(); page.openAt(garden); ready(garden)
        press("map"); idle(300); androidBack(); assertNull(drawer); assertEquals(garden, page.document.id)
        page.selectAll(); idle(300); androidBack(); assertTrue(page.selection.isEmpty()); assertEquals(garden, page.document.id)
        // Escape puts away too, but never leaves the page
        screen.get().onKeyDown(android.view.KeyEvent.KEYCODE_ESCAPE, android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_ESCAPE)); idle(300); assertEquals(garden, page.document.id)
        androidBack(); ready(root); assertFalse(screen.get().isFinishing)
        androidBack(); assertTrue(screen.get().isFinishing)
    }

    @Test fun theDrawerGoesInWhenYouGo() {
        notebook(); press("map"); idle(300); press("nearest hub: Garden"); ready(garden); assertNull(drawer)
    }

    @Test fun aDeletedPageIsNoWayBack() {
        notebook(); page.openAt(todo); ready(todo); page.openAt(attic); ready(attic); says("back to: chores")
        page.deleteDoc(todo); idle(300); says("back to: Index")
        press("back to: Index"); ready(root); says("back to: nowhere yet")
    }

    private fun type(text: String) { (key("name of this page") as FieldRow).setText(text) }

    @Test fun pressingItsNameRenamesThePage() {
        notebook(); page.openAt(garden); ready(garden)
        press("rename this page: Garden"); val f = key("name of this page") as FieldRow
        assertTrue(f.isFocused); assertEquals("Garden", f.text.toString()); assertEquals("all of it is chosen", 6, f.selectionEnd - f.selectionStart)
        assertNull(find("back to: Index")); picture("places-rename")
        type("Orchard"); f.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); idle(300)
        assertEquals("Orchard", page.title()); says("rename this page: Orchard"); says("back to: Index")
        // elsewhere it has its new name too
        page.openAt(rose); ready(rose); says("back to: Orchard"); says("nearest hub: Orchard")
        press("rename this page: Rose"); type("Tulip"); press("keep the name it had"); assertEquals("Rose", page.title()); says("rename this page: Rose")
        press("rename this page: Rose"); type("Tulip"); androidBack(); assertEquals("Rose", page.title()); assertEquals(rose, page.document.id)
        press("rename this page: Rose"); type("Tulip"); press("keep this name"); assertEquals("Tulip", page.title())
        // writing goes on, and the name goes in
        press("rename this page: Tulip"); type("Lily"); ink(onPage(200f, 400f), onPage(230f, 430f), onPage(260f, 400f)); idle(300); assertEquals("Lily", page.title())
        closeAndOpen(); ready(rose); assertEquals("Lily", page.title())
    }

    @Test fun aNewPageAsksForAName() {
        notebook(); pull("map", 3); wait("the new page") { page.ready && page.document.id != root }; says("name this page: Untitled")
        press("name this page: Untitled"); assertEquals("", (key("name of this page") as FieldRow).text.toString()); press("keep this name"); assertNull(page.document.meta.title)
        press("name this page: Untitled"); type("Pond"); press("keep this name"); says("rename this page: Pond")
    }

    private fun closeAndOpen() { screen.pause().stop().destroy(); open() }

    @Test fun theWayBackIsKeptWhenHoneIsClosed() {
        notebook(); page.openAt(garden); ready(garden); page.openAt(rose); ready(rose)
        closeAndOpen(); ready(rose); says("back to: Garden")
        press("back to: Garden"); ready(garden); closeAndOpen(); ready(garden); says("back to: Index")
    }

    @Test fun startingOnTheOpeningPageLeadsBackToWhereYouWere() {
        notebook(); page.openAt(garden); ready(garden); page.settings.startOnIndex = true
        closeAndOpen(); ready(root); says("back to: Garden"); press("back to: Garden"); ready(garden)
    }

    @Test fun aHandRestingThereWhileThePenIsDownGoesNowhere() {
        notebook(); says("nearest hub: Garden")
        PalmGuard.Pen.down = true; press("nearest hub: Garden"); PalmGuard.Pen.down = false; idle(300)
        assertEquals(root, page.document.id)
    }

    private fun large() {
        val shell = views().filterIsInstance<Shell>().single()
        for (k in places()) assertTrue("${k.contentDescription}", k.width >= 48 * d && k.height >= 46 * d)
        assertEquals("the page begins under it", at(places()[0], 0f, 1f).second, onPage(0f, 0f).second, 3 * d)
        assertNotNull(shell)
    }
    @Config(qualifiers = SIDEWAYS) @Test fun sideways() { notebook(); page.openAt(rose); ready(rose); says("nearest hub: Garden"); large(); picture("places-sideways"); press("map"); idle(400); picture("places-sideways-map") }
    @Config(fontScale = 2f) @Test fun largeTextLeftHandedAtNight() { notebook(); page.settings.leftHanded = true; page.setNight(true); page.openAt(rose); ready(rose); says("nearest hub: Garden"); large(); picture("places-large") }
}
