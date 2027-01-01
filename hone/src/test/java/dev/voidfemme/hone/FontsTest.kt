package dev.voidfemme.hone

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.widget.TextView
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.TypedText
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Fonts of your own: brought in, used for typed words and for the interface, kept, and taken out. */
class FontsTest : Drawers() {
    private val jost get() = page.activity.assets.open("fonts/Jost.ttf").use { it.readBytes() }
    /** Jost under another name of four letters, so that there are several fonts. */
    private fun font(name: String): ByteArray {
        val b = jost; val from = "Jost".toByteArray(Charsets.UTF_16BE); val to = name.toByteArray(Charsets.UTF_16BE)
        for (i in 0..b.size - from.size) if (from.indices.all { b[i + it] == from[it] }) to.copyInto(b, i)
        return b
    }
    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }.toByteArray()
    private fun add(vararg files: ByteArray): Fonts.Told {
        var r: Result<Fonts.Told>? = null
        page.addFonts(files.map { b -> { b.inputStream() } }) { r = it }
        wait("the font") { r != null }; idle(200)
        return r!!.getOrThrow()
    }
    private val moss get() = Fonts.all.single { it.name == "Moss" }.id
    private fun fontOf(i: Int) = words[i].main[0].tags[Tags.FONT]

    @Test fun oneIsPickedAndTypedIn() {
        given("alpha beta"); press("text"); idle(300)
        pressIn("add a font")
        val asked = shadowOf(page.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.intent.action); assertTrue(asked.intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        // two at once come as a clip
        val uris = listOf("Moss", "Fern").map { n -> Uri.parse("content://files/$n.ttf").also { u -> shadowOf(page.activity.contentResolver).registerInputStream(u, font(n).inputStream()) } }
        shadowOf(page.activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().apply { clipData = ClipData.newRawUri("", uris[0]).apply { addItem(ClipData.Item(uris[1])) } })
        wait("both") { Fonts.all.size == 2 }; idle(300)
        assertEquals(listOf("Fern", "Moss"), Fonts.all.map { it.name })
        pressIn("typed words: Moss"); assertEquals(moss, page.typeFont); assertTrue(key("typed words: Moss").isSelected); picture("fonts-typed")
        press("text"); idle(300); given("gamma"); assertEquals(moss, fontOf(2)); assertEquals("sans", fontOf(0))
        // a key at a time, and what is there already
        page.caretAtEnd(); for (c in "ffi") page.typeKey(c); idle(200); assertEquals("gammaffi", words[2].text?.text); assertEquals(moss, fontOf(2))
        page.refont(listOf(words[0]), moss); wait("the other word") { fontOf(0) == moss }; assertTrue(TypedText.isTypeface(words[0])); idle(300); picture("fonts-page")
        assertEquals("Moss", (Settings.setting("type-font")!!.spec as dev.voidfemme.hone.core.ValueSpec.Choice).options.single { it.value == moss }.label)
    }

    @Test fun theInterfaceIsSetInOne() {
        add(font("Moss")); pull("settings", 5)
        assertFalse(Ui.sans === Fonts.typeface(moss))
        pressIn("typeface: Moss"); assertEquals(moss, Ui.theme.font); assertSame(Fonts.typeface(moss), Ui.sans); assertSame(Ui.sansMedium, (key("typeface: jost") as TextView).typeface)
        picture("fonts-theme"); assertEquals("kept", moss, page.settings.theme.font)
        // other colours don't take it off
        pressIn("theme: Monokai"); assertEquals(Theme.MONOKAI.copy(font = moss), Ui.theme); assertTrue(key("theme: Monokai").isSelected)
        page.setNight(false); assertEquals(moss, Ui.theme.font)
        pressIn("typeface: system"); assertEquals("system", Ui.theme.font)
    }

    @Test fun takenOutTheWordsStay() {
        add(font("Moss")); page.typeFont = moss; page.setTheme(Ui.theme.copy(font = moss)); given("alpha"); val id = moss; val ink = words[0].main
        pull("settings", 5); pressIn("take out Moss"); assertTrue("asked first", Fonts.has(id)); pressIn("take out Moss"); idle(200)
        assertEquals(emptyList<Any>(), Fonts.all); assertNull(find("typeface: Moss")); assertEquals("sans", page.typeFont); assertEquals("jost", Ui.theme.font)
        assertEquals(ink, words[0].main); assertEquals(id, fontOf(0))
        // and can still be typed in
        page.caretAtEnd(); page.typeKey('s'); idle(200); assertEquals("alphas", words[0].text?.text)
        add(font("Moss")); assertEquals("the same again", id, moss)
    }

    @Test fun whatComesOutOfAFile() {
        val moss = font("Moss")
        assertEquals(Fonts.Told(listOf("Moss"), emptyList(), emptyList()), add(zip("OFL.txt" to ByteArray(9), "__MACOSX/._Moss.ttf" to ByteArray(30), "Moss.ttf" to moss, "static/Fern.ttf" to font("Fern"), "../../Reed.ttf" to ByteArray(5))))
        assertEquals(listOf("Moss"), add(moss).here); assertEquals(1, Fonts.all.size)
        assertEquals("a folder called static is all there is", listOf("Fern"), add(zip("static/Fern.ttf" to font("Fern"))).added)
        for (bad in listOf(ByteArray(0), "hello there".toByteArray(), moss.copyOf(400), "wOF2....".toByteArray(), zip("a.txt" to ByteArray(3))))
            add(bad).let { assertEquals(0, it.added.size + it.here.size); assertEquals(1, it.bad.size) }
        assertTrue(add("wOF2....".toByteArray()).say().contains("woff"))
        assertEquals("a bad one doesn't keep a good one out", listOf("Reed"), add(ByteArray(20), font("Reed")).added)
        assertEquals(3, File(page.activity.filesDir, "fonts").list()!!.size); assertFalse(File(page.activity.cacheDir, "fonts-in").exists())
    }

    /**
     * Fonts with many weights have outlines that lie over each other, and how a page paints them (filled and
     * stroked at once) goes by which way each runs: letters came out with their bowls filled in, or hollow.
     */
    @Test fun wordsLookAsTheFontDrawsThem() {
        add(font("Moss")); val face = FontGlyphs.source(moss); val size = 120f
        val xh = Paint().run { typeface = Fonts.typeface(moss); textSize = size; val q = Path(); getTextPath("x", 0, 1, 0f, 0f, q); android.graphics.RectF().also { q.computeBounds(it, true) }.height() }
        val sans = FontGlyphs.source("sans").word("o")!!.paths
        for (text in listOf("Affix", "&Rkt4", "AVATo", "alpha", "bdpqg", "0689", "@%ROA", "BDPQ8", "ésø#$", "iÅj?!")) {
            fun shot(draw: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(600, 220, Bitmap.Config.ARGB_8888).also { b -> draw(Canvas(b), Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.typeface(moss); textSize = size; isLinearText = true; isSubpixelText = true }) }
            val real = shot { c, p -> c.drawText(text, 10f, 150f, p) }
            // as PageInk does it: one path with other fonts' words in it too (this one past the picture's edge)
            val ours = shot { c, p -> p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = 0.5f
                c.drawPath(Path().apply { fillType = Path.FillType.EVEN_ODD
                    fun put(l: List<dev.voidfemme.hone.core.Vec>, x0: Float) { l.forEachIndexed { i, v -> val x = x0 + v.x.toFloat() * xh; val y = 150 + v.y.toFloat() * xh; if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
                    for (l in sans) put(l, 700f); for (l in face.word(text)!!.paths) put(l, 10f) }, p) }
            var off = 0; var on = 0
            for (y in 0 until 220) for (x in 0 until 600) { val a = real.getPixel(x, y) ushr 24; val b = ours.getPixel(x, y) ushr 24; if (a > 128) on++; if (kotlin.math.abs(a - b) > 160) off++ }
            assertTrue("$text: $off of $on", on > 2000 && off < on / 200)
        }
    }

    @Test fun aBackupHasThem() {
        add(font("Moss")); page.typeFont = moss; val id = moss; given("alpha")
        val o = ByteArrayOutputStream(); var r: Result<Backup.Told>? = null
        page.backUp({ o }, { o.toByteArray().inputStream() }) { r = it }; wait("the backup") { r != null }; r!!.getOrThrow()
        page.removeFont(id); page.settings.sp.edit().remove("typeFont").commit()
        var b: Result<BringIn.Told>? = null; page.bringIn({ o.toByteArray().inputStream() }) { b = it }; wait("it back") { b != null }; b!!.getOrThrow()
        assertEquals(id, moss); assertEquals(id, page.typeFont)
        assertNull("only fonts", BringIn.wanted("files/fonts/../x.ttf")); assertNull(BringIn.wanted("files/fonts/notes.txt"))
    }
}
