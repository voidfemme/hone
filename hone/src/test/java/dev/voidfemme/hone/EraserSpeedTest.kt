package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocBox
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.Layers
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.Wrap
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/**
 * The eraser on a drawing with as many lines as a portrait. It used to paint everything it had touched
 * again at each of the pen's samples, on the screen thread: four seconds of rubbing took this test
 * 37 seconds of work, or 41 with the lines as drawings of their own, and Android said Hone wasn't responding.
 */
class EraserSpeedTest : OnScreen() {
    private fun lines(n: Int): List<InkStroke> {
        val r = Random(7)
        return List(n) {
            var x = 150 + r.nextFloat() * 600; var y = 150 + r.nextFloat() * 800; var way = r.nextFloat() * 6.3f
            val step = (60 + r.nextFloat() * 160) / 80; val bend = (r.nextFloat() * 2 - 1) / 40
            InkStroke(List(80) { k -> x += cos(way) * step; y += sin(way) * step; way += bend; InkPoint(x, y, 0.3f + 0.4f * sin(k / 25f), 0f, 0f, k * 4L) },
                0xff000000.toInt(), 3f, tags = mapOf(Tags.KIND to Tags.DOODLE))
        }
    }

    private fun drawing(i: Int, ink: List<InkStroke>): DocBox {
        val xh = page.letterPx.toDouble()
        return DocBox(900_000L + i, listOf(DocFigure(800_000L + i, ink, Wrap.BLOCK)), ink.minOf { it.extent[0] } / xh, ink.maxOf { it.extent[3] } / xh - 5.5, 1.0, layer = Layers.DRAWINGS)
    }

    /** The page with [boxes] on it: drawing hundreds of lines by touch would take minutes. */
    private fun put(boxes: List<DocBox>) {
        val doc = HonePage::class.java.getDeclaredField("doc").apply { isAccessible = true }
        doc.set(page, (doc.get(page) as Doc).copy(boxes = boxes))
        for (m in listOf("changed", "display")) HonePage::class.java.getDeclaredMethod(m).apply { isAccessible = true }.invoke(page)
        idle(1000); shown(); idle(500)
    }

    private val inkView get() = views(page.surface).filterIsInstance<DocInkView>().single()
    private fun shown() {
        val busy = DocInkView::class.java.getDeclaredField("painting").apply { isAccessible = true }
        wait("the ink to be painted") { !busy.getBoolean(inkView) }; idle()
    }
    /** The page's own ink as it is on screen now. */
    private fun ink(): Bitmap { shown(); return Bitmap.createBitmap(inkView.width, inkView.height, Bitmap.Config.ARGB_8888).also { inkView.draw(Canvas(it)) } }
    private fun differ(a: Bitmap, b: Bitmap): Int {
        fun px(m: Bitmap) = IntArray(m.width * m.height).also { m.getPixels(it, 0, m.width, 0, 0, m.width, m.height) }
        val p = px(a); val q = px(b)
        return p.indices.count { kotlin.math.abs((p[it] ushr 24) - (q[it] ushr 24)) > 40 }
    }

    /** The pen as the tablet gives it: four samples to a frame, [frames] of them, then what [last] says. Ms on the screen thread. */
    private fun rub(frames: Int, last: Int): Double {
        val root = screen.get().findViewById<ViewGroup>(android.R.id.content)
        val t0 = SystemClock.uptimeMillis(); var spent = 0L
        fun send(action: Int, at: List<Pair<Float, Float>>) {
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = PEN })
            fun xy(p: Pair<Float, Float>) = arrayOf(MotionEvent.PointerCoords().apply { x = p.first; y = p.second; pressure = 0.5f })
            val now = SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(t0, now, action, 1, props, xy(at[0]), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            for (p in at.drop(1)) e.addBatch(now, xy(p), 0)
            val a = System.nanoTime(); root.dispatchTouchEvent(e); spent += System.nanoTime() - a
            e.recycle(); idle(16)
        }
        fun at(i: Int) = onPage(200f + 500f * i / (4 * frames), 550f + 300f * sin(i / 12f))
        send(MotionEvent.ACTION_DOWN, listOf(at(0)))
        for (f in 0 until frames) send(MotionEvent.ACTION_MOVE, List(4) { at(4 * f + it) })
        if (last != MotionEvent.ACTION_MOVE) send(last, listOf(at(4 * frames - 1)))
        lastAt = at(4 * frames - 1)
        return spent / 1e6
    }

    private var lastAt = 0f to 0f
    private fun canvasInk() = (HonePage::class.java.getDeclaredField("canvas").apply { isAccessible = true }.get(page) as InkCanvas).strokes

    private fun keepsUp(name: String, boxes: List<DocBox>) {
        put(boxes); press("erase")
        val ms = rub(240, MotionEvent.ACTION_MOVE)
        println("$name: ${ms.toInt()} ms on the screen thread for 4 s of rubbing")
        // the time itself depends on the machine: this is far more than it takes, and far less than it took
        assertTrue("$ms ms", ms < 8000)
        assertEquals("nothing of the page's is painted on the screen thread", 0, canvasInk().size)
        val now = ink()
        send(MotionEvent.ACTION_UP); idle(1000)
        // what showed under the pen is what stays; each piece's weight is its own from then on
        val off = differ(now, ink())
        assertTrue("$off px", off < 0.01 * now.width * now.height)
        assertTrue(figures.sumOf { it.strokes.size } > 1000)
    }
    private fun send(action: Int) {
        val (x, y) = lastAt; val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, action, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = PEN }),
            arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 0.5f }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        screen.get().findViewById<View>(android.R.id.content).dispatchTouchEvent(e); e.recycle(); idle(16)
    }

    @Test fun oneDrawingOfManyLines() = keepsUp("joined", listOf(drawing(0, lines(800))))
    @Test fun manyDrawings() = keepsUp("apart", lines(800).mapIndexed { i, s -> drawing(i, listOf(s)) })

    @Test fun itShowsUnderThePenAndCalledOffItIsAllBack() {
        put(listOf(drawing(0, lines(200)))); press("erase")
        val before = ink()
        rub(60, MotionEvent.ACTION_MOVE)
        assertTrue("gone while the pen is still down", differ(before, ink()) > 2000)
        send(MotionEvent.ACTION_CANCEL); idle(500)
        // but for a few soft pixels at the edges of what was painted again
        assertTrue("as it was", differ(before, ink()) < 20)
        assertEquals(200, figures.single().strokes.size)
    }

    @Test fun rubbedAgainAtOnce() {
        put(listOf(drawing(0, lines(200)))); press("erase")
        rub(60, MotionEvent.ACTION_UP); rub(60, MotionEvent.ACTION_UP); idle(500)
        val twice = figures.single().strokes.size
        press("undo"); press("undo"); idle(500)
        assertEquals(200, figures.single().strokes.size); assertTrue(twice > 200)
    }
}
