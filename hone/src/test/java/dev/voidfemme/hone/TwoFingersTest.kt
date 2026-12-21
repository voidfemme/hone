package dev.voidfemme.hone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Two fingers on the page, fed touch sequences shaped like real ones on a Tab S6 Lite
 * (1.5 px per dp, the touch screen reporting about every 8 ms, a little jitter, fingers
 * that never land or lift at quite the same moment, and a gap that drifts as a hand moves).
 */
class TwoFingersTest {
    private val density = 1.5f

    // ---------- the rule ----------

    @Test fun aScrollWithTheUsualDriftInSpreadStaysAScroll() {
        assertEquals(false, TwoFingers.decide(4f, 20f))
        assertEquals(false, TwoFingers.decide(-6f, 15f))
    }

    @Test fun fingersSpreadingApartInPlaceArePinching() {
        assertEquals(true, TwoFingers.decide(20f, 3f))
        assertEquals(true, TwoFingers.decide(-16f, 6f))
    }

    @Test fun oneFingerStillWhileTheOtherMovesIsAPinch() {
        // the moving finger goes 16 dp straight away: the gap grows 16, the middle moves 8
        assertEquals(true, TwoFingers.decide(16f, 8f))
    }

    @Test fun smallMovesAreNotDecidedYet() {
        assertNull(TwoFingers.decide(3f, 5f))
    }

    // ---------- recorded-like touches ----------

    /** A finger's path: where it is (dp) [ms] after the touch began, from [downMs] to [upMs] (a finger landing late lands where the hand has got to). */
    private class Finger(val id: Int, val downMs: Int, val upMs: Int, val at: (Int) -> Pair<Float, Float>)

    private class Result(val steps: List<TwoFingerGesture.Step>, val g: TwoFingerGesture, val coast: Float) {
        val scale get() = steps.fold(1f) { s, st -> s * st.scale }
        val dy get() = steps.sumOf { it.dy.toDouble() }.toFloat()
    }

    /** Plays [fingers] through the gesture the way OverlayView feeds it. */
    private fun play(vararg fingers: Finger, seed: Int = 1, everyMs: Int = 8): Result {
        val rnd = Random(seed)
        val g = TwoFingerGesture(density)
        val steps = ArrayList<TwoFingerGesture.Step>()
        val end = fingers.maxOf { it.upMs }
        val start = fingers.minOf { it.downMs }
        var multi = false
        var down = emptySet<Int>()
        var coast = 0f
        fun where(f: Finger, ms: Int): Touch {
            val (x, y) = f.at(ms)
            // touch screens report to about a third of a px
            return Touch(f.id, x * density + rnd.nextFloat() * 0.6f - 0.3f, y * density + rnd.nextFloat() * 0.6f - 0.3f)
        }
        var ms = start
        while (ms <= end) {
            val now = fingers.filter { ms >= it.downMs && ms < it.upMs }
            val ids = now.map { it.id }.toSet()
            val pts = now.map { where(it, ms) }
            if ((ids - down).isNotEmpty()) {
                // a finger landing (Android reports each one; one call is enough here)
                if (!multi && ids.size >= 2) { g.begin(pts, ms.toLong()); multi = true }
                else if (multi) g.added(pts, ms.toLong())
            }
            for (id in down - ids) {
                if (!multi) continue
                if (ids.isEmpty()) { coast = g.end(ms.toLong()); multi = false } else g.lifted(id, pts, ms.toLong())
            }
            if (multi && ids == down && ids.isNotEmpty()) g.moved(pts, ms.toLong())?.let { steps.add(it) }
            down = ids
            ms += everyMs
        }
        if (multi) coast = g.end(end.toLong())
        return Result(steps, g, coast)
    }

    /** Straight line from ([x0], [y0]) to ([x1], [y1]) dp over [ms], easing in and out like a hand. */
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, ms: Int, still: Int = 0): (Int) -> Pair<Float, Float> = { t ->
        val u = ((t - still).toFloat() / ms).coerceIn(0f, 1f)
        val e = u * u * (3 - 2 * u)
        (x0 + (x1 - x0) * e) to (y0 + (y1 - y0) * e)
    }

    @Test fun aTwoFingerScrollUpScrollsAndNeverResizes() {
        // fingers 45 mm apart (265 dp), the second landing 40 ms after the first, moving up 300 dp
        // in 350 ms; the gap drifts 8% as the wrist turns; lifting 30 ms apart
        val r = play(
            Finger(0, 0, 420, line(300f, 900f, 290f, 600f, 350, still = 20)),
            Finger(1, 40, 450, line(565f, 905f, 575f + 21f, 600f, 350, still = 0)),
        )
        assertEquals(TwoFingerGesture.Kind.SCROLL, r.g.kind)
        assertEquals(1f, r.scale, 0f)
        // nearly all of the 300 dp travel moves the page (450 px), none lost to deciding
        assertTrue("moved ${r.dy}", r.dy < -400f)
    }

    @Test fun aScrollWithLotsOfGapDriftStillDoesNotResize() {
        // a sloppy scroll: the gap changes 20% (53 dp) over a 400 dp travel
        val r = play(
            Finger(0, 0, 500, line(300f, 1000f, 320f, 600f, 450)),
            Finger(1, 15, 510, line(565f, 1000f, 638f, 610f, 450)),
        )
        assertEquals(TwoFingerGesture.Kind.SCROLL, r.g.kind)
        assertEquals(1f, r.scale, 0f)
    }

    @Test fun pinchingWithOneFingerStillIsAPinch() {
        // the thumb stays put, the index finger moves straight down away from it, 150 dp.
        // The old rule (spread an eighth before the middle moved 18 dp) read this as a scroll.
        val r = play(
            Finger(0, 0, 600, { _ -> 400f to 700f }),
            Finger(1, 30, 600, line(420f, 900f, 430f, 1050f, 400)),
        )
        assertEquals(TwoFingerGesture.Kind.PINCH, r.g.kind)
        assertTrue("scale ${r.scale}", r.scale > 1.5f)
    }

    @Test fun pinchingInBothWaysIsAPinch() {
        val r = play(
            Finger(0, 0, 500, line(250f, 600f, 330f, 680f, 350)),
            Finger(1, 20, 520, line(550f, 900f, 470f, 820f, 350)),
        )
        assertEquals(TwoFingerGesture.Kind.PINCH, r.g.kind)
        assertTrue("scale ${r.scale}", r.scale < 0.7f)
    }

    @Test fun aPinchGrowsFromWhereItIsDecidedWithoutAJump() {
        val r = play(
            Finger(0, 0, 500, line(400f, 600f, 350f, 550f, 400)),
            Finger(1, 0, 500, line(500f, 700f, 550f, 750f, 400)),
        )
        // no single moment resizes by more than a few percent
        assertTrue(r.steps.all { abs(it.scale - 1f) < 0.06f })
    }

    @Test fun nothingMovesUntilItIsDecided() {
        // fingers settling as they land: 3 dp of wobble, then held still
        val r = play(
            Finger(0, 0, 300, { t -> (300f + 3f * sin(t / 30f)) to 700f }),
            Finger(1, 10, 300, { t -> 560f to (700f + 3f * cos(t / 25f)) }),
        )
        assertEquals(TwoFingerGesture.Kind.UNDECIDED, r.g.kind)
        assertTrue(r.steps.isEmpty())
    }

    @Test fun aThirdFingerDuringAScrollChangesNothing() {
        // the side of the other hand touches down mid-scroll, and lifts again
        val r = play(
            Finger(0, 0, 400, line(300f, 900f, 300f, 600f, 350)),
            Finger(1, 0, 400, line(560f, 900f, 560f, 600f, 350)),
            Finger(2, 150, 260, { _ -> 100f to 1200f }),
        )
        assertEquals(TwoFingerGesture.Kind.SCROLL, r.g.kind)
        assertEquals(1, r.g.thirdFingers)
        // the page followed the two fingers only: no jump when the third came or went
        assertTrue(r.steps.all { abs(it.dy) < 40f })
        assertEquals(-450f, r.dy, 25f)
    }

    @Test fun theFirstFingerLiftingWhileAThirdIsDownDoesNotJump() {
        // pointer 0 lifts while 1 and 2 stay: Android renumbers the pointers, the gesture follows ids
        val r = play(
            Finger(0, 0, 200, line(300f, 900f, 300f, 800f, 190)),
            Finger(1, 0, 400, line(560f, 900f, 560f, 700f, 390)),
            Finger(2, 120, 400, { _ -> 900f to 300f }),
        )
        assertTrue(r.steps.all { abs(it.dy) < 30f })
    }

    @Test fun aScrollGoesOnWithTheFingerLeft() {
        // one finger lifts halfway; the other carries on another 150 dp
        val r = play(
            Finger(0, 0, 220, line(300f, 900f, 300f, 750f, 200)),
            Finger(1, 0, 520, line(560f, 900f, 560f, 600f, 500)),
        )
        assertEquals(TwoFingerGesture.Kind.SCROLL, r.g.kind)
        assertTrue("moved ${r.dy}", r.dy < -400f)
    }

    @Test fun afterAPinchTheFingerLeftMovesThePageWithoutResizing() {
        // as in other apps: lift one finger of a pinch and the other pans
        val r = play(
            Finger(0, 0, 300, line(400f, 600f, 350f, 550f, 280)),
            Finger(1, 0, 600, line(500f, 700f, 550f, 900f, 580)),
        )
        assertEquals(TwoFingerGesture.Kind.PINCH, r.g.kind)
        val afterLift = r.steps.filter { it.scale == 1f && it.dy != 0f }
        assertTrue(afterLift.sumOf { it.dy.toDouble() } > 100.0)
        // a pinch doesn't coast
        assertEquals(0f, r.coast, 0f)
    }

    @Test fun aQuickScrollCoastsAndASlowOneStops() {
        val quick = play(
            Finger(0, 0, 150, line(300f, 900f, 300f, 600f, 150)),
            Finger(1, 0, 150, line(560f, 900f, 560f, 600f, 150)),
        )
        // moving up: a negative speed, in px/s
        assertTrue("coast ${quick.coast}", quick.coast < -1000f)
        val stopped = play(
            Finger(0, 0, 500, line(300f, 900f, 300f, 600f, 300)),
            Finger(1, 0, 500, line(560f, 900f, 560f, 600f, 300)),
        )
        // the fingers' tremor while held still is far below a swipe (Android's least fling is 50 dp/s, 75 px/s here)
        assertTrue("coast ${stopped.coast}", abs(stopped.coast) < 20f)
        val pinch = play(
            Finger(0, 0, 200, line(400f, 600f, 300f, 500f, 200)),
            Finger(1, 0, 200, line(500f, 700f, 600f, 800f, 200)),
        )
        assertEquals(0f, pinch.coast, 0f)
    }

    @Test fun manyRandomScrollsNeverResize() {
        // 200 scrolls of every speed, angle, gap and drift a hand makes
        repeat(200) { n ->
            val rnd = Random(n)
            val gap = 150f + rnd.nextFloat() * 250f
            val travel = (80f + rnd.nextFloat() * 500f) * (if (rnd.nextBoolean()) 1 else -1)
            val drift = gap * (rnd.nextFloat() * 0.24f - 0.12f)
            val side = rnd.nextFloat() * 60f - 30f
            val ms = 120 + rnd.nextInt(500)
            val lag = rnd.nextInt(80)
            val ang = rnd.nextFloat() * 0.8f - 0.4f
            val x0 = 200f; val y0 = 800f
            val bx = x0 + gap * cos(ang); val by = y0 + gap * sin(ang)
            val r = play(
                Finger(0, 0, ms + 40, line(x0, y0, x0 + side, y0 + travel, ms)),
                Finger(1, lag, ms + 40 + rnd.nextInt(60), line(bx, by, bx + side + drift * cos(ang), by + travel + drift * sin(ang), ms)),
                seed = n,
            )
            assertEquals("scroll $n", TwoFingerGesture.Kind.SCROLL, r.g.kind)
        }
    }

    @Test fun manyRandomPinchesArePinches() {
        // 200 pinches: symmetric, one finger still, or a bit of each, in and out, at any angle
        repeat(200) { n ->
            val rnd = Random(1000 + n)
            val gap = 120f + rnd.nextFloat() * 250f
            val change = (60f + rnd.nextFloat() * 200f) * (if (rnd.nextBoolean()) 1 else -1)
            val share = rnd.nextFloat() // how much of the change the first finger does
            val pan = rnd.nextFloat() * 0.4f * abs(change) // a pinch drifts a little too
            val ang = rnd.nextFloat() * 6.28f
            val ux = cos(ang); val uy = sin(ang)
            val ms = 200 + rnd.nextInt(400)
            val x0 = 400f; val y0 = 800f
            val bx = x0 + gap * ux; val by = y0 + gap * uy
            val c = change.coerceAtLeast(-gap + 40f)
            val r = play(
                Finger(0, 0, ms + 40, line(x0, y0, x0 - c * share * ux, y0 - c * share * uy + pan, ms)),
                Finger(1, rnd.nextInt(60), ms + 40, line(bx, by, bx + c * (1 - share) * ux, by + c * (1 - share) * uy + pan, ms)),
                seed = n,
            )
            assertEquals("pinch $n", TwoFingerGesture.Kind.PINCH, r.g.kind)
        }
    }
}

class PalmRulesTest {
    @Test fun aThumbPressedFlatInAPinchIsNotAHand() {
        // a flat thumb is about 20 mm across: a hand alone, but not with another finger going
        assertTrue(20f > PalmRules.limitMm(18f, 1))
        assertTrue(20f < PalmRules.limitMm(18f, 2))
    }

    @Test fun twoFingertipsJustAfterThePenGoThrough() {
        assertTrue(PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = false, newIsPalm = false, apparatusHeld = false))
    }

    @Test fun twoFingertipsLandingTogetherGoThroughWhileThePenHovers() {
        // the other hand scrolling while the pen hand hovers, as in other note apps
        assertTrue(PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = true, penDown = false, newIsPalm = false, apparatusHeld = false,
            bothFingertips = true, apartMs = 90))
        // but not a wide touch, or one that lands long after the first (a hand settling)
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = true, penDown = false, newIsPalm = false, apparatusHeld = false,
            bothFingertips = false, apartMs = 90))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = true, penDown = false, newIsPalm = false, apparatusHeld = false,
            bothFingertips = true, apartMs = 600))
    }

    @Test fun notWhileThePenTouchesOrForAHand() {
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = true, newIsPalm = false, apparatusHeld = false))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = false, newIsPalm = true, apparatusHeld = false))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 1, 0, penHovering = false, penDown = false, newIsPalm = false, apparatusHeld = false))
        assertTrue(!PalmRules.releaseOnSecondFinger(1, 0, 0, penHovering = false, penDown = false, newIsPalm = false, apparatusHeld = true))
    }
}
