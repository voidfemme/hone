package dev.voidfemme.hone.core.apparatus

/**
 * Storage that moves while the apparatus is on its way there is followed, and a flick of the
 * apparatus toward its storage sends it home, only when it's fast enough.
 * Where the storage square is here is arbitrary.
 */
class FlickHomeTest {
    private lateinit var e: ApparatusEngine

    // the workspace, and the workspace made smaller with its storage moved
    private val normal = WorkspaceBounds(0f, 0f, 1000f, 700f, 1020f, 300f, 80f)
    private val smaller = WorkspaceBounds(0f, 0f, 1000f, 420f, 1020f, 120f, 80f)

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

    private fun inStorage() = e.mode == Mode.A && !e.parked && e.pivot.value.distanceTo(e.home!!) < 0.5f

    private fun towardHome(speed: Float): Vec2 = (e.home!! - e.pivot.value).normalized() * speed

    // ---------- storage that moves ----------

    @org.junit.Test fun homeWhenStorageMovesAfterTheFieldLetsGo() {
        assertTrue(inStorage())
        val p = e.place()
        e.setWorkspace(smaller)
        e.enterCursorMode()               // a text field takes the cursor
        e.moveCursorTo(Vec2(300f, 200f), snap = false)
        settle()
        e.returnTo(p)                     // the field lets it go, on its way home
        settle(10)
        e.setWorkspace(normal)            // ...and the workspace is back as it was
        settle(300)
        assertTrue(inStorage(), "mode ${e.mode} at ${e.pivot.value}, storage at ${e.home}")
    }

    @org.junit.Test fun homeWhenStorageMovesFirst() {
        val p = e.place()
        e.setWorkspace(smaller)
        e.enterCursorMode()
        e.moveCursorTo(Vec2(300f, 200f), snap = false)
        settle()
        e.setWorkspace(normal)
        settle(5)
        e.returnTo(p)
        settle(300)
        assertTrue(inStorage(), "mode ${e.mode} at ${e.pivot.value}")
    }

    @org.junit.Test fun putAwayFollowsStorageWhenItMoves() {
        deploy()
        e.goHome()
        settle(3)
        e.setWorkspace(smaller)
        settle(300)
        assertTrue(inStorage(), "mode ${e.mode} at ${e.pivot.value}, storage at ${e.home}")
    }

    @org.junit.Test fun aParkedSpotStaysPutWhenStorageMoves() {
        // folded on the page (not in storage): the page's own spot, whatever the workspace does
        deploy()
        val spot = Vec2(600f, 300f)
        e.setWorkspace(smaller)
        val p = e.place()
        e.enterCursorMode()
        settle()
        e.returnTo(p)
        settle(10)
        e.setWorkspace(normal)
        settle(300)
        assertTrue(!inStorage())
        assertTrue(e.pivot.value.distanceTo(spot) < 2f, "at ${e.pivot.value}")
    }

    // ---------- flick home ----------

    @org.junit.Test fun aFastFlickTowardStorageSendsItHome() {
        deploy()
        val from = e.pivot.value
        val flung = drag(from, from + (e.home!! - from).normalized() * 40f, steps = 4, velocity = towardHome(2000f))
        assertTrue(flung)
        settle(300)
        assertTrue(inStorage(), "mode ${e.mode} at ${e.pivot.value}")
        assertEquals(1L, e.homeFlicks)
    }

    @org.junit.Test fun aSlowDragTowardStorageDoesNot() {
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
        assertTrue(!inStorage())
        // well off to the side (more than the cone) doesn't either
        val side = (e.home!! - e.pivot.value).normalized().perpendicular()
        val p = e.pivot.value
        assertFalse(drag(p, p + side * 40f, steps = 4, velocity = side * 3000f))
        assertTrue(!inStorage())
    }

    @org.junit.Test fun nearlyTowardStorageIsEnough() {
        deploy()
        val way = (e.home!! - e.pivot.value).normalized()
        val angled = Vec2.fromAngle(way.angle() + Math.toRadians(25.0).toFloat()) * 2000f
        val from = e.pivot.value
        assertTrue(drag(from, from + angled.normalized() * 40f, steps = 4, velocity = angled))
        settle(300)
        assertTrue(inStorage())
    }

    @org.junit.Test fun zeroTurnsFlickingOff() {
        e.flickHomeSpeed = 0f
        deploy()
        val from = e.pivot.value
        assertFalse(drag(from, from + (e.home!! - from).normalized() * 40f, steps = 4, velocity = towardHome(5000f)))
        assertTrue(!inStorage())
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
        assertTrue(inStorage(), "mode ${e.mode} at ${e.pivot.value}")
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
        assertTrue(!inStorage())
    }
}
