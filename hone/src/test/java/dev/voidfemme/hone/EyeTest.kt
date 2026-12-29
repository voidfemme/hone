package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import dev.voidfemme.hone.core.MovedPoints
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** An eye with its lashes: what is drawn last is on top, and a drawing with much in it takes one more line as easily as an empty page. */
class EyeTest : Drawers() {
    private fun p(x: Double, y: Double) = onPage((x * d).toFloat(), (y * d).toFloat())
    private fun draw(vararg at: Pair<Double, Double>) { press("draw"); ink(*at.map { p(it.first, it.second) }.toTypedArray()); wait("the drawing") { !page.waiting }; penAway(); idle(300) }
    private fun colourAt(x: Double, y: Double): Int {
        picture("eye"); val v = page.surface; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        return b.getPixel((x * d).toInt(), (y * d).toInt()).also { b.recycle() }
    }
    private fun near(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) < 60

    @Test fun lashesAreOnTopOfTheSkinDrawnBeforeThem() {
        val skin = 0xffeab6a6.toInt(); val dark = 0xff1e0c07.toInt()
        page.set("stroke-width", "3"); page.set("draw-ink", "#592515")
        draw(*(0..40).map { val a = 2 * PI * it / 40; 300 + 100 * cos(a) to 450 + 100 * sin(a) }.toTypedArray())
        // the skin, drawn with an instrument, so that it is a drawing of its own
        page.set("draw-ink", "#eab6a6")
        page.addStroke(InkStroke((0..40).map { InkPoint(((200 + 5 * it) * d).toFloat(), (390 * d).toFloat(), 0.5f, 0f, 0f, it * 8L) }, skin, 24 * d), drawing = true); page.putInWriting(); idle(400)
        assertEquals(2, figures.size); assertTrue(near(skin, colourAt(280.0, 390.0)))
        page.set("draw-ink", "#1e0c07"); draw(*(0..12).map { 280 + 6 * sin(it * 0.5) to 450.0 - 7.5 * it }.toTypedArray())
        val lash = figures.flatMap { it.strokes }.last { it.tags[Tags.INK]?.toInt() == dark }
        val x = 280 + 6 * sin(8 * 0.5)
        assertTrue("the lash is on top of the skin", near(dark, colourAt(x, 390.0)))
        assertSame("with the drawing it lies on", figures.last(), figures.first { f -> f.strokes.any { it.id == lash.id } })
        press("undo"); idle(400); assertTrue(near(skin, colourAt(x, 390.0)))
    }

    @Test fun aDrawingThatGrowsToTheLeftKeepsTheLinesItHad() {
        fun shown(): List<InkStroke> { val l = HonePage::class.java.getDeclaredField("laid").apply { isAccessible = true }.get(page)
            @Suppress("UNCHECKED_CAST") return l.javaClass.getDeclaredField("strokes").apply { isAccessible = true }.get(l) as List<InkStroke> }
        draw(*(0..40).map { val a = 2 * PI * it / 40; 300 + 90 * cos(a) to 450 + 90 * sin(a) }.toTypedArray())
        draw(*(0..12).map { 280.0 + 3 * it to 450 + 8 * sin(it * 0.9) }.toTypedArray())
        val was = shown().associateBy { it.id }; assertEquals(2, was.size); assertTrue(was.values.first().points is MovedPoints)
        // out of its lower left side: the drawing lies by another corner now, and nothing in it has moved
        draw(*(0..12).map { 236.0 - 5 * it to 514 + 5 * it + 3 * sin(it * 0.9) }.toTypedArray())
        assertEquals(1, figures.size); assertEquals(3, figures[0].strokes.size)
        for ((id, s) in was) assertSame("nothing to paint again", s.points, shown().first { it.id == id }.points)
    }

    @Test fun paintedOnlyWhereALineWasAddedItLooksAsIfPaintedWhole() {
        fun line(id: Long, w: Float, color: Int, pts: List<Pair<Double, Double>>) = InkStroke(pts.mapIndexed { i, (x, y) -> InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, i * 4L) }, color, w, id, mapOf(Tags.KIND to Tags.DOODLE, Tags.INK to "$color"))
        // shading that goes to and fro all over, in one line, and a lash across a corner of it
        val eye = listOf(line(1, 9f, 0xfff8f6e1.toInt(), (0..3000).map { 100 + it * 0.2 to 400 + 200 * sin(it * 0.11) }),
            line(2, 14f, 0xff592515.toInt(), (0..2000).map { 400 + it * 0.07 * cos(it * 0.13) to 400 + it * 0.07 * sin(it * 0.13) }))
        val lash = line(3, 4f, 0xff1e0c07.toInt(), (0..60).map { 300.0 + it to 330.0 - it * 1.5 })
        fun content(gen: Int, s: List<InkStroke>) = PageInk.Content(gen, s, FloatArray(s.size) { s[it].extent[1] }, FloatArray(s.size) { s[it].extent[3] }, emptySet(), emptySet(), 1f, 1f, 800f, s.mapTo(HashSet()) { it.id })
        fun px(q: PageInk.Painted) = q.colour!!.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }
        val ink = PageInk(); ink.paint(content(1, eye), 0f, 0f, 800, 900, Ui.theme)
        val part = ink.paint(content(2, eye + lash), 0f, 0f, 800, 900, Ui.theme); val whole = PageInk().paint(content(2, eye + lash), 0f, 0f, 800, 900, Ui.theme)
        assertTrue("${part.share}", part.share < 0.1f)
        val a = px(part); val b = px(whole)
        val off = a.indices.count { i -> (0..3).any { c -> abs((a[i] ushr 8 * c and 255) - (b[i] ushr 8 * c and 255)) > 24 } }
        assertTrue("$off px differ", off < 30)
    }
}
