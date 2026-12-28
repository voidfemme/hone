package dev.voidfemme.hone

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test

/** The page stays where it is under a writing hand, and goes where a finger moves it. */
class StillTest : OnScreen() {
    private fun long() { given((1..220).joinToString(" ") { "word" }); page.scrollTo(300f); idle(300); penAway() }
    private fun one(action: Int, x: Float, y: Float, t0: Long, flags: Int = 0, major: Float = 0f, type: Int = FINGER): MotionEvent {
        val (l, t) = onPage(0f, 0f)
        return MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = type }),
            arrayOf(MotionEvent.PointerCoords().apply { this.x = l + x; this.y = t + y; pressure = 0.5f; touchMajor = major }), 0, 0, 1f, 1f, 0, 0, if (type == PEN) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, flags)
    }
    private fun send(e: MotionEvent) { page.activity.window.decorView.findViewById<android.view.View>(android.R.id.content).dispatchTouchEvent(e); e.recycle(); idle(16) }
    /** A finger down in the page's middle and up it by [by], still down. [slow]: over more than a second. */
    private fun drag(by: Float, slow: Boolean = false): Long {
        val t0 = SystemClock.uptimeMillis(); send(one(MotionEvent.ACTION_DOWN, 500f, 900f, t0))
        for (k in 1..8) { if (slow) idle(160); send(one(MotionEvent.ACTION_MOVE, 500f, 900f - by * k / 8, t0)) }
        return t0
    }
    private fun hover(y: Float = 900f) { val t = SystemClock.uptimeMillis(); val e = one(MotionEvent.ACTION_HOVER_MOVE, 500f, y, t, type = PEN); page.hover(e); e.recycle(); idle(16) }
    private fun penGone() { PalmGuard.Pen.hovering = false; idle(2000) }

    @Test fun aHandTheTabletTakesBackPutsThePageBack() {
        long(); val was = page.scrolled
        val t0 = drag(200f); assertTrue(page.scrolled > was + 100)
        send(one(MotionEvent.ACTION_UP, 500f, 700f, t0, flags = 0x20)); idle(500)
        assertEquals(was, page.scrolled, 0.5f)
    }

    @Test fun aTouchThatSpreadsToAPalmPutsThePageBack() {
        long(); val was = page.scrolled
        val t0 = drag(200f, slow = true); assertTrue(page.scrolled > was + 100)
        val dpi = page.activity.resources.displayMetrics.xdpi
        send(one(MotionEvent.ACTION_MOVE, 500f, 690f, t0, major = dpi)); idle(300); assertEquals(was, page.scrolled, 0.5f)
        send(one(MotionEvent.ACTION_UP, 500f, 690f, t0)); idle(300); assertEquals(was, page.scrolled, 0.5f)
    }

    @Test fun aHandComingDownWithThePenPutsThePageBackAndALongScrollStays() {
        long(); val was = page.scrolled
        var t0 = drag(200f); hover(); idle(300); assertEquals("the hand came with the pen", was, page.scrolled, 0.5f)
        send(one(MotionEvent.ACTION_UP, 500f, 700f, t0)); penGone()
        t0 = drag(200f, slow = true); val there = page.scrolled; assertTrue(there > was + 100)
        hover(); idle(300); assertEquals("moved on purpose, then the pen", there, page.scrolled, 0.5f); send(one(MotionEvent.ACTION_UP, 500f, 700f, t0))
    }

    @Test fun aCoastingPageStopsWhenThePenComesNear() {
        long(); val t0 = SystemClock.uptimeMillis(); send(one(MotionEvent.ACTION_DOWN, 500f, 900f, t0))
        for (k in 1..5) send(one(MotionEvent.ACTION_MOVE, 500f, 900f - 60f * k, t0)); send(one(MotionEvent.ACTION_UP, 500f, 600f, t0))
        val a = page.scrolled; idle(48); assertTrue("it coasts", page.scrolled > a)
        hover(); val b = page.scrolled; idle(500); assertEquals(b, page.scrolled, 0.5f)
    }

    @Test fun justAfterWritingAFingerHasToMeanIt() {
        long(); val was = page.scrolled; hover(); PalmGuard.Pen.hovering = false; idle(800)
        var t0 = drag(20f * d); assertEquals("a hand settling", was, page.scrolled, 0.5f); send(one(MotionEvent.ACTION_UP, 500f, 900f - 20f * d, t0)); idle(300)
        assertEquals(was, page.scrolled, 0.5f); hover(); PalmGuard.Pen.hovering = false; idle(800)
        t0 = drag(60f * d); assertTrue("a scroll", page.scrolled > was + 20 * d); send(one(MotionEvent.ACTION_UP, 500f, 900f - 60f * d, t0)); penGone()
        page.scrollTo(300f); idle(200); t0 = drag(20f * d); assertTrue("the pen long gone", page.scrolled > 300f + 5 * d); send(one(MotionEvent.ACTION_UP, 500f, 900f - 20f * d, t0))
    }

    @Test fun aZoomCalledOffByAHandGoesBackWhollyHoweverFarItWent() {
        long(); val was = page.scrolled; val (l, t) = onPage(0f, 0f)
        val f = Touch(FINGER, FINGER).down(l + 400f to t + 800f, 0).down(l + 600f to t + 900f, 1)
        for (k in 1..12) f.move(0 to (l + 400f - 25 * k to t + 800f - 25 * k), 1 to (l + 600f + 25 * k to t + 900f + 25 * k))
        assertTrue(page.zoom > 1.3f); f.cancel(); idle(400)
        assertEquals(1f, page.zoom, 0f); assertEquals(was, page.scrolled, 1f)
    }
}
