package dev.voidfemme.hone

import dev.voidfemme.hone.core.WordStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** **map**: the notebook walked, searched and tidied, by touch. */
class MapTest : Drawers() {
    private val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
    private fun ready(id: String? = null) { wait("document $id") { loading.get(page) == null && (id == null || page.document.id == id) }; idle(400) }
    private val map get() = views().filterIsInstance<MapView>().single()
    private fun mapShown() { wait("the map") { views().filterIsInstance<MapView>().singleOrNull()?.graph?.pages?.isNotEmpty() == true }; idle(300) }
    private fun spot(id: String): Pair<Float, Float> { val (x, y) = map.spot(id)!!; val (l, t) = at(map, 0f, 0f); return l + x to t + y }
    private fun title(id: String) = map.graph.title(id)

    /** The opening page leads to plants and stones; plants leads on to moss. A page nothing links to: attic. */
    private lateinit var root: String; private lateinit var plants: String; private lateinit var stones: String; private lateinit var moss: String; private lateinit var attic: String
    private fun notebook() {
        root = page.document.id
        given("Plants stones here")
        plants = page.linkToNew(setOf(words[0].id)); stones = page.linkToNew(setOf(words[1].id))
        page.openAt(plants); ready(plants)
        given("green moss"); moss = page.linkToNew(setOf(words[1].id))
        attic = page.makeDoc("Attic")
        page.followBack(); ready(root)
    }

    @Test fun youWalkIt() {
        notebook()
        press("map"); mapShown()
        assertEquals(root, map.middle); assertEquals("Plants", title(plants))
        assertNotNull(map.spot(moss)); assertTrue(map.spot(plants)!!.first > map.spot(root)!!.first)
        for (id in listOf(plants, stones)) assertTrue("whole", map.spot(id)!!.first + 40 * d < map.width)
        picture("map-here")
        val way = map.spot(plants)!!.let { it.first - map.spot(root)!!.first }
        tap(spot(plants)); idle(300)
        assertEquals(plants, map.middle); assertEquals("still here", root, page.document.id)
        assertEquals("the same way round", way, map.spot(plants)!!.first - map.spot(root)!!.first, 1f)
        wait("what links here") { find("links here: Index") != null && find("leads to: moss") != null }
        picture("map-walked")
        pressIn("leads to: moss"); assertEquals(moss, map.middle)
        tap(spot(moss)); ready(moss); idle(300); assertNull(drawer)
        pull("map", 1); ready(root); assertNull(drawer)
        pull("map", 1); assertEquals("nothing left to go back to", root, page.document.id)
    }

    @Test fun findNewAndIndex() {
        notebook()
        pull("map", 2); assertTrue(drawer!!.open)
        val f = key("find a page") as FieldRow
        tap(at(f)); f.setText("green"); idle(300); wait("the finding") { find("found: Plants") != null && find("found: Attic") == null }
        idle(2500); picture("map-find")
        pressIn("found: Plants"); ready(plants); idle(300)
        pull("map", 4); ready(root)
        val had = page.docIds().size
        pull("map", 3); ready(); assertEquals(had + 1, page.docIds().size); assertEquals(0, words.size)
        pull("map", 1); ready(root)
        pull("map", 2); val g = key("find a page") as FieldRow
        tap(at(g)); g.setText("no such thing"); idle(300); wait("no finding") { views().any { (it as? android.widget.TextView)?.text?.startsWith("Nothing has that") == true } }
    }

    @Test fun theWholeOfItAndMovingAPage() {
        notebook()
        pull("map", 5); mapShown()
        assertTrue(map.width > 0.7f * page.surface.width)
        for (id in listOf(root, plants, stones, moss, attic)) assertTrue(map.spot(id)!!.let { it.first in 0f..map.width.toFloat() && it.second in 0f..map.height.toFloat() })
        picture("map-whole")
        val was = map.graph.at.getValue(attic); val (x, y) = spot(attic)
        val t = finger().down(x to y); idle(700); t.to(x to y - 0.12f * map.height).up(); idle(200); wait("the move") { map.graph.at[attic] != was }
        val now = map.graph.at.getValue(attic); assertTrue(now.row < was.row)
        press("map"); idle(300); pull("map", 5); mapShown(); assertEquals("it stays", now, map.graph.at[attic])
        // two fingers bring it nearer
        val gap = map.spot(moss)!!.first - map.spot(root)!!.first; val (l, tp) = at(map, 0.5f, 0.8f)
        val z = Touch(FINGER, FINGER).down(l - 30 to tp).down(l + 30 to tp, 1)
        for (i in 1..8) z.move(0 to (l - 30 - 10 * i to tp), 1 to (l + 30 + 10 * i to tp)); z.up(1).up()
        assertTrue(map.spot(moss)!!.first - map.spot(root)!!.first > gap * 1.3f)
        tap(spot(root)); idle(300); assertNull("the one in the middle opens", drawer)
    }

    @Test fun pinAndTheOpeningPage() {
        notebook()
        press("map"); mapShown(); tap(spot(plants)); idle(300)
        pressIn("pin Plants"); assertTrue(key("pin Plants").isSelected); assertEquals(setOf(plants), page.settings.pinned)
        pressIn("make Plants the opening page"); assertTrue(page.isRoot(plants))
        pressIn("start on the opening page"); assertEquals("on", page.get("start-on-index"))
        pull("map", 4); ready(plants)
        press("map"); mapShown(); pressIn("previous page"); ready(root)
        press("map"); mapShown(); pressIn("next page"); ready(plants)
    }

    @Test fun deletedAndPutBack() {
        notebook()
        press("map"); mapShown(); tap(spot(plants)); idle(300)
        pressIn("delete Plants"); assertTrue("it asks first", plants in page.docIds())
        pressIn("delete Plants"); assertFalse(plants in page.docIds()); mapShown()
        pull("map", 6); wait("the deleted") { find("put back Plants") != null }
        assertNotNull(find("loose: Attic")); assertNotNull("nothing links there now", find("loose: moss"))
        picture("map-loose")
        pressIn("put back Plants"); wait("it back") { plants in page.docIds() && find("put back Plants") == null }
        press("map"); idle(300); page.openAt(plants); ready(plants); assertEquals("green", words[0].text!!.text)
        // the one that is open, with what was just written on it
        given("last words"); press("map"); mapShown(); pressIn("delete Plants"); pressIn("delete Plants"); ready(root)
        pull("map", 6); wait("the deleted") { find("put back Plants") != null }
        pressIn("delete Plants for good"); pressIn("delete Plants for good"); wait("it gone") { find("put back Plants") == null }
        assertNotEquals("its name isn't given again", plants, page.makeDoc("other"))
    }

    @Test fun anyPageIsRenamed() {
        notebook(); press("map"); mapShown(); tap(spot(plants)); idle(300)
        fun name(old: String, to: String) { pressIn("rename $old"); val f = key("name of $old") as FieldRow; assertTrue(f.isFocused); if (to == "Trees") picture("map-rename"); f.setText(to); f.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); wait("$to on the map") { views().filterIsInstance<MapView>().singleOrNull()?.graph?.pages?.values?.any { it.title == to } == true }; idle(300) }
        name("Plants", "Trees"); assertEquals(plants, map.middle); assertNotNull("its links are as they were", map.graph.out[plants]!!.single { it == moss })
        tap(spot(root)); idle(300); if (drawer == null) { press("map"); mapShown() }
        name("Index", "Start"); assertEquals("Start", page.title())
        page.openAt(plants); ready(plants); assertEquals("Trees", page.title()); assertEquals("green", words[0].text!!.text)
    }

    @Test fun aDrawingsLinkCounts() {
        press("draw"); ink(*(0..20).map { onPage(200f + it * 10f, 500f) }.toTypedArray()); page.putInWriting(); idle(500); penAway()
        val here = page.document.id; val to = page.makeDoc("Sketches")
        page.setLink(setOf(figures.single().id), WordStyle.docLink(to)); idle(300)
        press("map"); mapShown(); assertEquals(listOf(here), map.graph.into[to])
        press("map"); idle(300)
        tap(onPage(300f, 500f)); ready(to)
        press("map"); mapShown(); assertNotNull(find("links here: Index"))
    }

    @Test fun whatChanged() {
        press("map"); mapShown(); pressIn("what changed in hone"); ready()
        assertEquals("What changed in Hone", page.title())
        wait("the notes") { page.document.paragraphs.size >= Changes.all.flatten().size }
        val n = words.size; assertTrue(n > 60); picture("map-changes")
        pull("map", 1); ready(); press("map"); mapShown(); pressIn("what changed in hone"); ready(page.settings.changesDoc); idle(1000)
        assertEquals("told once", n, words.size)
    }

    @Test @Config(qualifiers = SIDEWAYS, fontScale = 1.5f) fun sidewaysInLargeTextAtNight() {
        notebook(); page.setNight(true); press("map"); mapShown(); picture("map-large"); pull("map", 5); mapShown(); picture("map-large-whole")
    }

    @Test fun keysOnAKeyboard() {
        notebook()
        fun k(code: Int, ctrl: Boolean = true) { screen.get().onKeyDown(code, android.view.KeyEvent(0, 0, 0, code, 0, if (ctrl) android.view.KeyEvent.META_CTRL_ON else 0)); idle(300) }
        k(android.view.KeyEvent.KEYCODE_PAGE_DOWN); ready(plants); k(android.view.KeyEvent.KEYCODE_PAGE_UP); ready(root)
        k(android.view.KeyEvent.KEYCODE_O); assertNotNull(find("find a page"))
    }
}
