package dev.voidfemme.hone

import android.widget.EditText
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.Flow
import dev.voidfemme.hone.core.Follow
import dev.voidfemme.hone.core.Pose
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.gathers
import dev.voidfemme.hone.core.liveFigures
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A drawing that follows something: a clock drawn by hand, a gauge, a jar. All by touch; places in dp of the page. */
class FollowPageTest : Drawers() {
    private fun p(x: Double, y: Double) = onPage((x * d).toFloat(), (y * d).toFloat())
    private fun draw(vararg at: Pair<Double, Double>) { val n = figures.size; press("draw"); ink(*at.map { p(it.first, it.second) }.toTypedArray()); wait("the drawing") { !page.waiting && figures.size > n }; press("write"); penAway(); idle(300) }
    private fun line(x: Double, y: Double, u: Double, v: Double) = draw(*(0..12).map { x + (u - x) * it / 12 to y + (v - y) * it / 12 }.toTypedArray())
    private fun ring(cx: Double, cy: Double, r: Double) = draw(*(0..60).map { val a = 2 * PI * it / 60; cx + r * sin(a) to cy - r * cos(a) }.toTypedArray())
    private fun key(f: DocFigure) = Flow.figureKey(f.strokes)
    private fun fig(id: Long) = page.document.allFigures().first { it.id == id }
    private fun hold(x: Double, y: Double) { finger().down(p(x, y)).also { idle(600) }.up(); idle(400) }
    private fun off() { press("close"); idle(400) }

    private inline fun <reified T> hidden(name: String): T = HonePage::class.java.getDeclaredField(name).apply { isAccessible = true }.get(page) as T
    private val layer get() = views().filterIsInstance<LiveLayer>().single()
    private val laid get() = hidden<Any>("laid")
    private val undo get() = hidden<ArrayDeque<*>>("undo")
    private val ticker get() = HonePage::class.java.getDeclaredMethod("getTicker").apply { isAccessible = true }.invoke(page) as Ticker
    private fun pose(id: Long): Pose { val l = layer.entries.mapNotNull { it.live }.first { it.figure.id == id }
        return HonePage::class.java.getDeclaredMethod("poseOf", LiveShown::class.java).apply { isAccessible = true }.invoke(page, l) as Pose }
    /** Where the far end of a hand is, in degrees from straight up round ([cx], [cy]), and how far out, dp. */
    private fun points(id: Long, cx: Double, cy: Double): Pair<Double, Double> {
        val place = page.placeOf(fig(id))!!; val po = pose(id)
        val tip = fig(id).strokes.flatMap { it.points }.map { place.of(po.of(Vec(it.x.toDouble(), it.y.toDouble()))) }.map { Vec(it.x / d - cx, it.y / d - cy) }.maxBy { hypot(it.x, it.y) }
        return (Math.toDegrees(kotlin.math.atan2(tip.x, -tip.y)) + 360) % 360 to hypot(tip.x, tip.y)
    }
    private fun pointsAt(id: Long, degrees: Double, cx: Double = 300.0, cy: Double = 400.0) { val a = points(id, cx, cy).first; assertTrue("$a, not $degrees", abs(((a - degrees) % 360 + 540) % 360 - 180) < 3) }

    /** Waits until what is read and tidied beside the screen thread is in: that goes by real time, however busy the machine is. */
    private fun settled() { var same = 0; wait("the page to settle") { val l = laid; Thread.sleep(30); idle(100); if (l === laid) same++ else same = 0; same >= 8 } }

    private val zone = TimeZone.getDefault()
    @After fun home() = TimeZone.setDefault(zone)
    /** The page's clock starts at [t] and goes with the test's. */
    private fun setClock(t: LocalDateTime) { val from = android.os.SystemClock.uptimeMillis(); val at = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); page.now = { at + android.os.SystemClock.uptimeMillis() - from } }

    private var face = 0L; private var hour = 0L; private var minute = 0L; private var second = 0L
    /** A face and its hands, all drawn; each hand is held, and told what it is. */
    private fun clock(seconds: Boolean = false, picture: Boolean = false) {
        page.set("details-join", "off")
        ring(300.0, 400.0, 130.0); face = figures.single().id
        // none of them drawn at the time, nor quite from the middle
        line(303.0, 404.0, 370.0, 400.0); hour = figures.last().id; hold(350.0, 401.0)
        assertEquals(setOf(key(fig(hour))), page.selection)
        press("motion"); idle(300); if (picture) picture("follow-nothing-yet"); pressIn("follows the hour"); idle(400); off()
        line(296.0, 396.0, 300.0, 285.0); minute = figures.last().id; hold(299.0, 310.0); press("motion"); idle(300); pressIn("follows the minute"); idle(400); if (picture) picture("follow-part"); off()
        if (seconds) { line(300.0, 402.0, 215.0, 470.0); second = figures.last().id; hold(232.0, 456.0); press("motion"); idle(300); pressIn("follows the second"); idle(400); off() }
    }

    @Test fun aDrawnClockSaysTheTime() {
        setClock(LocalDateTime.of(2026, 3, 4, 10, 10, 5)); clock(picture = true)
        pointsAt(hour, 305.0); pointsAt(minute, 60.0)
        val f = page.followOf(fig(minute))!!; assertEquals(Follow.How.TURN, f.how); assertEquals(Binding.Time(Binding.Time.Of.MINUTE), f.bind)
        val o = page.placeOf(fig(minute))!!.of(f.about!!); assertEquals("in the middle of the face", 300.0, o.x / d, 1.5); assertEquals(400.0, o.y / d, 1.5)
        picture("clock-day"); page.setNight(true); page.host.changed(); idle(400); picture("clock-night"); page.setNight(false); page.host.changed(); idle(300)
        // the second hand isn't there: once a minute will do
        assertEquals(Ticker.Every.MINUTE, ticker.every); assertTrue(ticker.going)

        // it goes on: drawn again, and nothing laid out, nothing to undo, nothing to save
        settled(); val was = laid; val doc = page.document; val n = undo.size; page.paused(); page.resumed(); settled()
        wait("the page to be written") { java.io.File(page.activity.filesDir, "docs").walk().none { it.name.endsWith(".tmp") } }
        val file = java.io.File(page.activity.filesDir, "docs").walk().filter { it.isFile }.associate { it.path to it.lastModified() to it.length() }
        idle(61_000); assertSame(was, laid); assertSame(doc, page.document); assertEquals(n, undo.size)
        assertEquals(file, java.io.File(page.activity.filesDir, "docs").walk().filter { it.isFile }.associate { it.path to it.lastModified() to it.length() })
        pointsAt(minute, 66.0); pointsAt(hour, 305.5)

        // put away it rests, and comes back at the time it is then
        page.paused(); assertFalse(ticker.going); setClock(LocalDateTime.of(2026, 3, 4, 15, 45)); page.resumed(); idle(100)
        assertTrue(ticker.going); pointsAt(minute, 270.0); pointsAt(hour, 112.5)
        // in another time zone it is another time
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.ofOffset("", java.time.ZoneOffset.ofTotalSeconds(zone.getOffset(page.now()) / 1000 + 7200))))
        pointsAt(hour, 172.5); TimeZone.setDefault(zone)
    }

    @Test fun theSecondHandTicksAndThePenComesFirst() {
        setClock(LocalDateTime.of(2026, 3, 4, 10, 10, 5)); clock(seconds = true); assertEquals(Ticker.Every.SECOND, ticker.every)
        setClock(LocalDateTime.of(2026, 3, 4, 10, 10, 35).plusNanos(300_000_000)); pointsAt(second, 210.0); picture("clock-seconds")
        var ticks = 0; val real = page.now; var last = -1.0
        // whenever it is asked, it is at a whole second
        repeat(20) { idle(160); val a = points(second, 300.0, 400.0).first; if (abs(a - last) > 1) { ticks++; last = a }; pointsAt(second, Math.round(a / 6) * 6.0) }
        assertTrue("$ticks", ticks in 3..5); assertTrue(real() > 0)
        // while the pen draws nothing is drawn again but its line; afterwards the hands are where they belong
        press("draw"); val penFirst = hidden<dev.voidfemme.hone.core.PenFirst>("penFirst"); val pen = pen().down(p(100.0, 700.0)); val held = penFirst.waiting
        repeat(80) { pen.move(0 to p(100.0 + it * 2, 700.0)) }; assertTrue("the tick waits", penFirst.waiting > held)
        pen.up(); wait("the line") { !page.waiting }; idle(300); assertEquals(0, penFirst.waiting)
        // taken off, the clock goes back to once a minute, and with no hands left to nothing at all
        for (h in listOf(second, minute, hour)) { press("write"); penAway(); page.selection = setOf(key(fig(h))); page.host.changed(); idle(300); press("motion"); idle(300); pressIn("stop following"); idle(400); off()
            assertNull(page.followOf(fig(h))); assertEquals(if (h == hour) null else Ticker.Every.MINUTE, ticker.every) }
        assertFalse(ticker.going); assertTrue(layer.entries.isEmpty())
    }

    @Test fun aHandIsFoundWhereItIs() {
        setClock(LocalDateTime.of(2026, 3, 4, 9, 30)); clock()
        // the minute hand was drawn up, and hangs down now
        assertEquals(key(fig(minute)), page.liveAt((300 * d).toFloat(), (480 * d).toFloat())!!.key); assertNull(page.liveAt((300 * d).toFloat(), (300 * d).toFloat()))
        hold(300.0, 310.0); assertEquals("where it was drawn there is only the face", setOf(key(fig(face))), page.selection); page.selection = emptySet(); idle(300)
        hold(300.0, 490.0); assertEquals(setOf(key(fig(minute))), page.selection)
        assertTrue("selected, it lies as it was drawn", pose(minute).still); page.selection = emptySet(); idle(300); assertFalse(pose(minute).still)
        // a number written on the face where the hand was drawn belongs to the face, not to the hand
        page.set("details-join", "on"); press("draw"); val hands = fig(minute).strokes.size
        ink(*(0..8).map { p(304.0 + 2 * sin(it.toDouble()), 296.0 + it * 2) }.toTypedArray()); wait("the detail") { !page.waiting }; penAway(); idle(300)
        assertEquals(hands, fig(minute).strokes.size); assertEquals(2, fig(face).strokes.size)
    }

    @Test fun theDotIsDraggedAndUndoTakesItBack() {
        setClock(LocalDateTime.of(2026, 3, 4, 9, 30)); clock()
        hold(300.0, 490.0); press("motion"); idle(300)
        val dot = views().filterIsInstance<TurnDot>().single(); val (x, y) = dot.at!!
        assertTrue("no handles meanwhile", views().filterIsInstance<Handles>().isEmpty())
        val before = page.followOf(fig(minute))!!.about!!
        finger().down(onPage(x, y)).to(onPage(x - 60 * d, y - 40 * d)).up(); idle(400); picture("follow-dot")
        val moved = page.followOf(fig(minute))!!.about!!; assertTrue(hypot(moved.x - before.x, moved.y - before.y) > 5)
        // near the middle of the face it goes there
        val (x2, y2) = dot.at!!; finger().down(onPage(x2, y2)).to(onPage(300 * d + 8 * d, 400 * d - 6 * d)).up(); idle(400)
        assertEquals(300f, dot.at!!.first / d, 1.5f); assertEquals(400f, dot.at!!.second / d, 1.5f)
        press("undo"); idle(400); assertEquals(moved, page.followOf(fig(minute))!!.about); press("undo"); idle(400); assertEquals(before, page.followOf(fig(minute))!!.about)
        press("undo"); idle(400); assertNull("it follows nothing", page.followOf(fig(minute))); press("redo"); idle(400); assertNotNull(page.followOf(fig(minute)))
        off(); assertTrue(views().filterIsInstance<TurnDot>().isEmpty())
    }

    @Test fun keptAndCopiedAsItStands() {
        setClock(LocalDateTime.of(2026, 3, 4, 9, 30)); clock(); page.save()
        val home = page.document.id; val follows = page.document.liveFigures().map { it.live }
        val was = page.export(HonePage.Export.SVG).readText(); setClock(LocalDateTime.of(2026, 3, 4, 9, 45)); val now = page.export(HonePage.Export.SVG).readText()
        assertTrue("the copy has the hands as they stand", was != now)
        fun ends(svg: String) = Regex("d=\"([^\"]*)\"").findAll(svg).last().groupValues[1].split(Regex("[ML ,]+")).mapNotNull { it.toDoubleOrNull() }.let { n -> n[0] to n[1] to (n[n.size - 2] to n[n.size - 1]) }
        ends(was).let { (a, b) -> assertTrue("half past: down", b.second - a.second > 5 * abs(b.first - a.first)) }
        ends(now).let { (a, b) -> assertTrue("a quarter to: left", a.first - b.first > 5 * abs(b.second - a.second)) }
        val id = page.makeDoc("Other"); val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
        page.openAt(id); wait("the other page") { page.document.id == id && loading.get(page) == null }; idle(400); assertFalse("nothing here needs the time", ticker.going)
        page.followBack(); wait("the clock") { page.document.id == home && loading.get(page) == null }; idle(400)
        assertEquals(follows, page.document.liveFigures().map { it.live }); assertTrue(ticker.going); pointsAt(minute, 270.0)
    }

    @Test fun aSliderTurnsADrawing() {
        page.set("details-join", "off"); line(300.0, 500.0, 300.0, 420.0); val needle = figures.single().id
        val c = page.placeControl(ControlKind.SLIDER, 200 * d, 700 * d)!!; page.bindControl(c, Binding.PageValue("x")); page.selectedControl = null; idle(400)
        hold(300.0, 450.0); press("motion"); idle(300); pressIn("follows the value: x"); idle(400); picture("follow-value")
        val to = reach("turned to, degrees") as EditText; to.requestFocus(); to.setText("180"); to.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); idle(300)
        assertEquals(180.0, page.followOf(fig(needle))!!.to, 0.0)
        // moved while the needle is still selected: it is let go, and goes along, with nothing laid out until the slider is
        settled(); val r = page.controlRect(c)!!; val was = laid; val n = undo.size
        val f = finger().down(onPage(r.left + 9 * d, r.bottom - 17 * d)).to(onPage(r.centerX(), r.bottom - 17 * d)); assertTrue(page.selection.isEmpty())
        assertSame(was, laid); assertEquals(n, undo.size); assertEquals(90.0, pose(needle).turn, 4.0); pointsAt(needle, 90.0, 300.0, 500.0)
        f.up(); idle(400); assertEquals(n + 1, undo.size); assertEquals(90.0, pose(needle).turn, 4.0); picture("follow-slider")
        // the value called something else is still followed; without the slider it is as it was drawn
        page.nameControl(c, "speed"); idle(300); assertEquals(Binding.PageValue("speed"), page.followOf(fig(needle))!!.bind); assertEquals(90.0, pose(needle).turn, 4.0)
        page.deleteControl(c); idle(300); assertTrue(pose(needle).still); assertNull("nothing here goes by the time", ticker.every)
    }

    /** A flip book that goes by a slider: made with the keys alone, and a flick leaves it to the slider. */
    @Test fun aSliderPicksTheFrame() {
        page.set("details-join", "off"); line(300.0, 500.0, 300.0, 420.0); val f = figures.single().id
        val c = page.placeControl(ControlKind.SLIDER, 200 * d, 700 * d)!!; page.bindControl(c, Binding.PageValue("x")); page.selectedControl = null; idle(400)
        hold(300.0, 450.0); press("motion"); idle(300); assertNull("one drawing changes to nothing", find("it changes frame")); pressIn("its frames"); idle(300)
        for (x in listOf(340.0, 380.0)) { press("new frame"); idle(200); ink(*(0..12).map { p(300 + (x - 300) * it / 12, 500.0 - 75 * it / 12) }.toTypedArray()); wait("the frame") { !page.waiting }; idle(200) }
        press("done with the frames"); idle(400); assertEquals(2, fig(f).live.single().frames.size)
        press("write"); hold(300.0, 450.0); press("motion"); idle(300); pressIn("follows the value: x"); idle(300); pressIn("it changes frame"); idle(300); picture("follow-frames"); off()
        val ways = fig(f).live.single(); assertEquals(Follow.How.FRAME, ways.follow!!.how); assertEquals(2, ways.frames.size)
        idle(1500); val r = page.controlRect(c)!!
        finger().down(onPage(r.left + 9 * d, r.bottom - 17 * d)).to(onPage(r.centerX(), r.bottom - 17 * d)).up(); idle(400); assertEquals(1, pose(f).frame)
        val e = page.controlRect(c)!!; finger().down(onPage(e.centerX(), e.bottom - 17 * d)).to(onPage(e.right - 9 * d, e.bottom - 17 * d)).up(); idle(400); assertEquals(2, pose(f).frame)
        finger().down(onPage(370 * d, 440 * d)).to(onPage(470 * d, 440 * d), 3).up(); idle(200); assertEquals("not flicked", 2, pose(f).frame)
        // its frames opened again: the pen's, whatever the slider says
        hold(370.0, 440.0); assertEquals(setOf(key(fig(f))), page.selection); press("motion"); idle(200); pressIn("its frames"); idle(300); assertEquals(0, pose(f).frame)
        press("done with the frames"); idle(300); assertEquals(2, pose(f).frame)
    }

    @Test fun aJarFillsAsBoxesAreTicked() {
        page.set("details-join", "off")
        given("[] one [] two [x] three [] four"); finger().down(onWord("one")).also { idle(600) }.up(); idle(200); press("gather"); idle(200); pressIn("gather them here"); wait("the list") { page.document.gathers().isNotEmpty() }; idle(1000)
        idle(4000)   // the list is settled, and the page with it
        draw(395.0 to 680.0, 395.0 to 700.0, 392.0 to 910.0, 518.0 to 910.0, 515.0 to 700.0, 515.0 to 680.0)
        idle(3000)   // the page moves up a little after this one
        val foot = page.shownWords.first { it.key == key(figures.last()) }.box.bottom / d - 10.0
        // what is in the jar: a zigzag from its foot to its neck
        draw(*(0..40).map { (if (it / 2 % 2 == 0) 410.0 else 500.0) to foot - it * 5 }.toTypedArray()); val jam = figures.last().id
        hold(455.0, foot - 97.5); assertEquals(setOf(key(fig(jam))), page.selection); press("motion"); idle(300)
        val name = views().mapNotNull { it.contentDescription?.toString() }.first { it.startsWith("follows ticked boxes") }; pressIn(name); idle(400); picture("follow-list"); off()
        assertEquals(Follow.How.FILL, page.followOf(fig(jam))!!.how); assertEquals("one of four", 0.25, pose(jam).fill, 1e-9)
        val c = page.placeControl(ControlKind.READOUT, 60 * d, 700 * d)!!; page.selectedControl = c; idle(300); press("sets"); idle(300); picture("readout-sets")
        pressIn(views().mapNotNull { it.contentDescription?.toString() }.first { it.startsWith("shows ticked boxes") }); idle(300); off()
        val said = { views().filterIsInstance<ControlLayer>().single().controls.first { it.id == c }.raw }; assertEquals("1 of 4", said())
        val two = page.document.everyTodo().first { t -> t.words.any { it.text?.text == "two" } }.box
        // in the list, where it can be seen
        val spots = hidden<Map<String, Gathering.Spot>>("gathered")
        tap(page.shownWords.first { (spots[it.key] as? Gathering.Spot.Box)?.box == two.id }.box.let { onPage(it.centerX(), it.centerY()) }); idle(600); assertTrue(page.document.everyTodo().first { it.box.id == two.id }.checked)
        assertEquals(0.5, pose(jam).fill, 1e-9); assertEquals("2 of 4", said()); picture("jar")
        // asked for something else, it is still the same list
        val old = page.document.gathers().single().id; page.openGather = old; page.setGather(page.gatherList()!!.spec.copy(what = dev.voidfemme.hone.core.GatherSpec.What.ALL))
        // its sentence is set beside the screen thread: until it is in, the old list is still there, and still counted
        wait("the new list") { page.document.gathers().singleOrNull()?.id.let { it != null && it != old } }; page.openGather = null; wait("the new list counted") { said() != null }; idle(300)
        assertEquals(0.5, pose(jam).fill, 1e-9); assertEquals("2 of 4", said())
        page.openGather = page.document.gathers().single().id; page.removeGather(); idle(500); assertTrue("the list gone, it is as it was drawn", pose(jam).still); assertNull(said())
    }

    @Test fun aReadoutSaysTheTime() {
        setClock(LocalDateTime.of(2026, 3, 4, 10, 10, 30))
        val c = page.placeControl(ControlKind.READOUT, 200 * d, 200 * d)!!; page.selectedControl = c; idle(300)
        press("sets"); idle(300); pressIn("shows the time"); idle(300)
        val shown = { views().filterIsInstance<ControlLayer>().single().controls.single { it.id == c } }
        assertTrue(shown().live); assertTrue("${shown().raw}", shown().raw!!.startsWith("10:10")); assertEquals(Ticker.Every.MINUTE, ticker.every); picture("readout-time")
        settled(); val was = laid; val n = undo.size; idle(31_000); assertTrue(shown().raw!!.startsWith("10:11")); assertSame(was, laid); assertEquals(n, undo.size)
        pressIn("shows the date"); idle(300); assertTrue("${shown().raw}", "2026" in shown().raw!!); pressIn("sets a new value"); idle(300); assertNull(ticker.every)
    }

    /** With **details join their drawing** on, as it is to begin with, a hand drawn on a face is part of it: the way out is where it is looked for. */
    @Test fun aHandThatJoinedItsFaceIsSplitOff() {
        setClock(LocalDateTime.of(2026, 3, 4, 10, 15)); press("draw")
        fun stroke(vararg at: Pair<Double, Double>) { press("draw"); ink(*at.map { p(it.first, it.second) }.toTypedArray()); wait("the drawing") { !page.waiting }; press("write"); penAway(); idle(300) }
        fun hand(x: Double, y: Double) = stroke(*(0..12).map { 300 + (x - 300) * it / 12 to 400 + (y - 400) * it / 12 }.toTypedArray())
        stroke(*(0..60).map { val a = 2 * PI * it / 60; 300 + 130 * sin(a) to 400 - 130 * cos(a) }.toTypedArray())
        for ((name, x, y) in listOf(Triple("hour", 300.0, 340.0), Triple("minute", 320.0, 290.0))) {
            val had = figures.size; hand(x, y); if (name == "hour") assertEquals("part of the face", had, figures.size)
            hold(300 + (x - 300) * 0.8, 400 + (y - 400) * 0.8); press("motion"); idle(300); if (name == "hour") picture("follow-joined")
            // the second crosses the first, and may stand by itself at once
            if (figures.size == had) { pressIn("split it into its drawings"); idle(500) }; assertEquals(had + 1, figures.size); page.selection = emptySet(); idle(300)
            hold(300 + (x - 300) * 0.8, 400 + (y - 400) * 0.8); assertEquals(1, page.selection.size); press("motion"); idle(300); pressIn("follows the $name"); idle(400); off()
        }
        picture("clock-joined")
        assertEquals(3, figures.size); assertEquals(2, page.document.liveFigures().size)
        pointsAt(page.document.liveFigures().first { page.followOf(it)!!.bind == Binding.Time(Binding.Time.Of.MINUTE) }.id, 90.0)
        pointsAt(page.document.liveFigures().first { page.followOf(it)!!.bind == Binding.Time(Binding.Time.Of.HOUR) }.id, 307.5)
    }
}
