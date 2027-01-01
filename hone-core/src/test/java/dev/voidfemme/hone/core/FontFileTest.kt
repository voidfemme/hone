package dev.voidfemme.hone.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class FontFileTest {
    private fun names(vararg n: Triple<Int, Int, String>): ByteArray {   // platform, id, text
        val o = ByteArrayOutputStream(); val d = DataOutputStream(o); val b = n.map { it.third.toByteArray(if (it.first == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE) }
        d.writeShort(0); d.writeShort(n.size); d.writeShort(6 + 12 * n.size); var at = 0
        n.forEachIndexed { i, (p, id, _) -> for (v in listOf(p, 1, if (p == 3) 0x409 else 0, id, b[i].size, at)) d.writeShort(v); at += b[i].size }
        b.forEach(d::write); return o.toByteArray()
    }
    private fun os2(weight: Int, italic: Boolean) = ByteArray(96).also { it[4] = (weight shr 8).toByte(); it[5] = weight.toByte(); it[63] = if (italic) 1 else 0 }
    private fun file(kind: Int, tables: Map<String, ByteArray>): File {
        val o = ByteArrayOutputStream(); val d = DataOutputStream(o); d.writeInt(kind); d.writeShort(tables.size); d.write(ByteArray(6)); var at = 12 + 16 * tables.size
        for ((t, b) in tables) { d.writeBytes(t); d.writeInt(0); d.writeInt(at); d.writeInt(b.size); at += b.size }
        tables.values.forEach(d::write)
        return File.createTempFile("font", null).apply { deleteOnExit(); writeBytes(o.toByteArray()) }
    }
    private val drawn = mapOf("cmap" to ByteArray(4), "glyf" to ByteArray(4))

    @Test fun itSaysWhatItIs() {
        val plain = FontFile.read(file(0x00010000, drawn + ("name" to names(Triple(1, 1, "Mac"), Triple(3, 1, "Moss"), Triple(3, 2, "Regular"))) + ("OS/2" to os2(400, false))))!!
        assertEquals(FontFile("Moss", "Regular", 400, false, false, "ttf"), plain); assertEquals("Moss", plain.name)
        // the family it belongs to, over the one it was given for old programs
        val light = FontFile.read(file(0x4F54544F, mapOf("cmap" to ByteArray(4), "CFF " to ByteArray(4), "fvar" to ByteArray(4),
            "name" to names(Triple(3, 1, "Moss Light"), Triple(3, 2, "Italic"), Triple(3, 16, "Moss"), Triple(3, 17, "Light Italic")), "OS/2" to os2(300, true))))!!
        assertEquals(FontFile("Moss", "Light Italic", 300, true, true, "otf"), light); assertEquals("Moss Light Italic", light.name)
        assertEquals("only a Mac's name", "Mac", FontFile.read(file(0x00010000, drawn + ("name" to names(Triple(1, 1, "Mac")))))!!.name)
    }

    @Test fun whatIsNoFontIsNull() {
        val name = "name" to names(Triple(3, 1, "Moss"))
        assertNull(FontFile.read(file(0x12345678, drawn + name))); assertNull("nothing drawn", FontFile.read(file(0x00010000, mapOf(name)))); assertNull("no name", FontFile.read(file(0x00010000, drawn)))
        val whole = file(0x00010000, drawn + name); val b = whole.readBytes()
        for (n in b.indices) { whole.writeBytes(b.copyOf(n)); FontFile.read(whole) }   // cut anywhere, it never throws
        whole.writeBytes(b.copyOf(20)); assertNull(FontFile.read(whole)); assertNull(FontFile.read(File("nowhere")))
    }

    @Test fun thePlainestOfEachFamily() {
        fun f(family: String, weight: Int, italic: Boolean = false) = "$family$weight$italic" to FontFile(family, "", weight, italic, false, "ttf")
        assertEquals(listOf("Moss500false", "Fern300true"), FontFile.plainest(listOf(f("Moss", 400, true), f("Moss", 700), f("Moss", 500), f("Fern", 300, true))).map { it.first })
    }

    @Test fun inkRunsOneWayAndHolesTheOther() {
        fun square(x: Double, y: Double, r: Double) = listOf(Vec(x - r, y - r), Vec(x + r, y - r), Vec(x + r, y + r), Vec(x - r, y + r))
        // an O with an island in it, and a letter beside it, each either way round
        val all = listOf(square(0.0, 0.0, 4.0), square(0.0, 0.0, 3.0), square(0.0, 0.0, 1.0), square(9.0, 0.0, 2.0))
        for (k in 0 until 16) assertEquals(listOf(true, false, true, true), Winding.set(all.mapIndexed { i, p -> if (k shr i and 1 == 1) p.reversed() else p }).map { Winding.turn(it) > 0 })
        assertEquals(listOf(true, false), Winding.together(listOf(all[0].reversed(), all[1])).map { Winding.turn(it) > 0 })
    }
}
