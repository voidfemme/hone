package dev.voidfemme.hone.core.apparatus

/**
 * voidfemme's 12/21 list:
 *  23. after Fix text the apparatus folded up a third of the way up the page instead of going
 *      back to the tray: the keyboard had pushed the tray up, it set off for the tray where the
 *      tray was then, and stayed there when the keyboard went down.
 *  24. a flick of the apparatus toward the tray sends it home, only when it's fast enough.
 */
class FlickAndKeyboardTest {
    private lateinit var e: ApparatusEngine

    // the app's layout: the page above, the tray below it; the keyboard pushes both up
    private val normal = WorkspaceBounds(0f, 0f, 1000f, 700f, 20f, 720f, 80f)
    private val keyboard = WorkspaceBounds(0f, 0f, 1000f, 420f, 20f, 440f, 80f)

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(normal)
    }

    private fun settle(frames: Int = 200) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, steps: Int = 40, velocity: Vec2? = null): Boolean {
        assertTrue(e.pointerDown(from, InputDevice.TOUCH))
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        val flung = e.pointerUp(velocity)
        settle()
        return flung
    }

    private fun deploy() = drag(e.pivot.value, Vec2(600f, 300f))

    private fun inTray() = e.mode == Mode.A && !e.parked && e.pivot.value.distanceTo(e.home!!) < 0.5f

    private fun towardHome(speed: Float): Vec2 = (e.home!! - e.pivot.value).normalized() * speed

    // ---------- 23: the keyboard and the tray ----------

    @org.junit.Test fun backToTheTrayWhenTheKeyboardGoesDownAfterTheFieldLetsGo() {
        assertTrue(inTray())
        val p = e.place()
        e.setWorkspace(keyboard)          // Fix text opens: the keyboard comes up
        e.enterCursorMode()               // its field takes the cursor
        e.moveCursorTo(Vec2(300f, 200f), snap = false)
        settle()
        e.returnTo(p)                     // Save: the field lets it go, on its way to the tray (keyboard still up)
        settle(10)
        e.setWorkspace(normal)            // ...and the keyboard goes down
        settle(300)
        assertTrue(inTray(), "mode ${e.mode} at ${e.pivot.value}, tray at ${e.home}")
    }

    @org.junit.Test fun backToTheTrayWhenTheKeyboardGoesDownFirst() {
        val p = e.place()
        e.setWorkspace(keyboard)
        e.enterCursorMode()
        e.moveCursorTo(Vec2(300f, 200f), snap = false)
        settle()
        e.setWorkspace(normal)
        settle(5)
        e.returnTo(p)
        settle(300)
        assertTrue(inTray(), "mode ${e.mode} at ${e.pivot.value}")
    }

    @org.junit.Test fun putAwayFollowsTheTrayWhenItMoves() {
        deploy()
        e.goHome()
        settle(3)
        e.setWorkspace(keyboard)
        settle(300)
        assertTrue(inTray(), "mode ${e.mode} at ${e.pivot.value}, tray at ${e.home}")
    }

    @org.junit.Test fun aParkedSpotStaysPutWhenTheKeyboardGoesDown() {
        // folded on the page (not in the tray): the page's own spot, keyboard or not
        deploy()
        val spot = Vec2(600f, 300f)
        e.setWorkspace(keyboard)
        val p = e.place()
        e.enterCursorMode()
        settle()
        e.returnTo(p)
        settle(10)
        e.setWorkspace(normal)
        settle(300)
        assertTrue(!inTray())
        assertTrue(e.pivot.value.distanceTo(spot) < 2f, "at ${e.pivot.value}")
    }

    // ---------- 24: flick home ----------

    @org.junit.Test fun aFastFlickTowardTheTraySendsItHome() {
        deploy()
        val from = e.pivot.value
        val flung = drag(from, from + (e.home!! - from).normalized() * 40f, steps = 4, velocity = towardHome(2000f))
        assertTrue(flung)
        settle(300)
        assertTrue(inTray(), "mode ${e.mode} at ${e.pivot.value}")
        assertEquals(1L, e.homeFlicks)
    }

    @org.junit.Test fun aSlowDragTowardTheTrayDoesNot() {
        deploy()
        val from = e.pivot.value
        val to = from + (e.home!! - from).normalized() * 40f
        assertFalse(drag(from, to, steps = 20, velocity = towardHome(400f)))
        assertTrue(e.mode != Mode.A)
        assertTrue(e.pivot.value.distanceTo(to) < 2f)
        assertEquals(0L, e.homeFlicks)
    }

    @org.junit.Test fun aFastFlickTheOtherWayDoesNot() {
        deploy()
        val from = e.pivot.value
        val away = (from - e.home!!).normalized()
        assertFalse(drag(from, from + away * 40f, steps = 4, velocity = away * 3000f))
        assertTrue(!inTray())
        // well off to the side (more than the cone) doesn't either
        val side = (e.home!! - e.pivot.value).normalized().perpendicular()
        val p = e.pivot.value
        assertFalse(drag(p, p + side * 40f, steps = 4, velocity = side * 3000f))
        assertTrue(!inTray())
    }

    @org.junit.Test fun nearlyTowardTheTrayIsEnough() {
        deploy()
        val way = (e.home!! - e.pivot.value).normalized()
        val angled = Vec2.fromAngle(way.angle() + Math.toRadians(25.0).toFloat()) * 2000f
        val from = e.pivot.value
        assertTrue(drag(from, from + angled.normalized() * 40f, steps = 4, velocity = angled))
        settle(300)
        assertTrue(inTray())
    }

    @org.junit.Test fun zeroTurnsFlickingOff() {
        e.flickHomeSpeed = 0f
        deploy()
        val from = e.pivot.value
        assertFalse(drag(from, from + (e.home!! - from).normalized() * 40f, steps = 4, velocity = towardHome(5000f)))
        assertTrue(!inTray())
    }

    @org.junit.Test fun theSettingMovesTheThreshold() {
        e.flickHomeSpeed = 3000f
        deploy()
        val from = e.pivot.value
        assertFalse(drag(from, from + (e.home!! - from).normalized() * 40f, steps = 4, velocity = towardHome(2000f)))
        e.flickHomeSpeed = 800f
        val p = e.pivot.value
        assertTrue(drag(p, p + (e.home!! - p).normalized() * 40f, steps = 4, velocity = towardHome(1000f)))
    }

    @org.junit.Test fun aTapIsNeverAFlick() {
        deploy()
        val at = e.pivot.value
        assertTrue(e.pointerDown(at, InputDevice.TOUCH))
        assertFalse(e.pointerUp(towardHome(4000f)))
        assertEquals(0L, e.homeFlicks)
    }

    @org.junit.Test fun theCursorCanBeFlickedHomeToo() {
        deploy()
        e.enterCursorMode()
        settle()
        assertEquals(Mode.CURSOR, e.mode)
        val from = e.pivot.value
        assertTrue(drag(from, from + (e.home!! - from).normalized() * 40f, steps = 4, velocity = towardHome(2000f)))
        settle(300)
        assertTrue(inTray(), "mode ${e.mode} at ${e.pivot.value}")
    }

    @org.junit.Test fun notWithALegOnAWall() {
        deploy()
        // pull leg 1 out to the page's edge: State C
        val poly = e.barPolygon(1)
        val g = poly.reduce { a, b -> a + b } / poly.size.toFloat()
        drag(g, g + (g - e.pivot.value).normalized() * 1200f)
        assertTrue(e.mode == Mode.C || e.mode == Mode.D, "mode ${e.mode}")
        val from = e.pivot.value
        drag(from, from + (e.home!! - from).normalized() * 30f, steps = 4, velocity = towardHome(3000f))
        assertTrue(e.mode != Mode.A)
        assertEquals(0L, e.homeFlicks)
    }

    @org.junit.Test fun withoutAVelocityNothingChanges() {
        deploy()
        val from = e.pivot.value
        assertFalse(drag(from, from + (e.home!! - from).normalized() * 40f, steps = 4))
        assertTrue(!inTray())
    }
}
