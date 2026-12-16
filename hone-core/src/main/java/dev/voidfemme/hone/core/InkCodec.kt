package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Ink, packed small: the document files kept every point as a JSON object with its six
 * field names spelled out, so a page of writing ran to megabytes and took seconds to read.
 * Here a list of strokes is bytes, then base64 (so it sits in the document's JSON as one
 * string):
 *
 *   'K' 1                                   magic and format version
 *   strokes                                 varint
 *   per stroke:
 *     id                                    zigzag varint (64 bit)
 *     colour                                4 bytes, big-endian ARGB
 *     width                                 float, 4 bytes
 *     tags                                  varint, then key and value as (varint length, UTF-8)
 *     points                                varint
 *     per point, each a change from the point before (from 0 for the first):
 *       x, y                                tenths of a pixel, zigzag varint
 *       pressure                            thousandths, zigzag varint
 *       tilt, orientation                   thousandths of a radian, zigzag varint
 *       time                                ms, zigzag varint (64 bit)
 *
 * Rounding to those steps is far finer than a pen tip, and packing what was unpacked gives
 * the same bytes again, so saving a document over and over doesn't drift.
 */
object InkCodec {
    private const val MAGIC = 'K'.code
    private const val VERSION = 1

    fun encode(strokes: List<InkStroke>): String = Base64.getEncoder().encodeToString(pack(strokes))

    fun decode(text: String): List<InkStroke> = unpack(Base64.getDecoder().decode(text))

    fun pack(strokes: List<InkStroke>): ByteArray {
        val out = Out(16 + strokes.sumOf { 16 + it.points.size * 9 })
        out.byte(MAGIC); out.byte(VERSION)
        out.uvar(strokes.size.toLong())
        for (s in strokes) {
            out.svar(s.id)
            out.int(s.color)
            out.int(java.lang.Float.floatToRawIntBits(s.width))
            out.uvar(s.tags.size.toLong())
            for ((k, v) in s.tags) { out.text(k); out.text(v) }
            out.uvar(s.points.size.toLong())
            var px = 0L; var py = 0L; var pp = 0L; var pt = 0L; var po = 0L; var pm = 0L
            for (p in s.points) {
                // by position, as the point's constructor takes them
                val (x, y, pressure, tilt, orientation, time) = p
                val qx = (x * 10.0).roundToLong(); val qy = (y * 10.0).roundToLong()
                val qp = (pressure * 1000.0).roundToLong(); val qt = (tilt * 1000.0).roundToLong()
                val qo = (orientation * 1000.0).roundToLong()
                out.svar(qx - px); out.svar(qy - py); out.svar(qp - pp); out.svar(qt - pt); out.svar(qo - po); out.svar(time - pm)
                px = qx; py = qy; pp = qp; pt = qt; po = qo; pm = time
            }
        }
        return out.bytes()
    }

    fun unpack(b: ByteArray): List<InkStroke> {
        val r = In(b)
        require(r.byte() == MAGIC) { "not packed ink" }
        val version = r.byte()
        require(version == VERSION) { "packed ink version $version is newer than this app" }
        val n = r.uvar().toInt()
        val strokes = ArrayList<InkStroke>(n)
        repeat(n) {
            val id = r.svar()
            val color = r.int()
            val width = java.lang.Float.intBitsToFloat(r.int())
            val nt = r.uvar().toInt()
            val tags = if (nt == 0) emptyMap() else LinkedHashMap<String, String>(nt * 2).also { m -> repeat(nt) { m[r.text()] = r.text() } }
            val np = r.uvar().toInt()
            val points = ArrayList<InkPoint>(np)
            var px = 0L; var py = 0L; var pp = 0L; var pt = 0L; var po = 0L; var pm = 0L
            repeat(np) {
                px += r.svar(); py += r.svar(); pp += r.svar(); pt += r.svar(); po += r.svar(); pm += r.svar()
                points.add(InkPoint(px / 10f, py / 10f, pp / 1000f, pt / 1000f, po / 1000f, pm))
            }
            strokes.add(InkStroke(points, color, width, id, tags))
        }
        return strokes
    }

    private class Out(size: Int) {
        private val o = ByteArrayOutputStream(size)
        fun byte(v: Int) = o.write(v)
        fun int(v: Int) { o.write(v ushr 24); o.write(v ushr 16); o.write(v ushr 8); o.write(v) }
        fun uvar(v: Long) {
            var x = v
            while (x and 0x7fL.inv() != 0L) { o.write(((x and 0x7f) or 0x80).toInt()); x = x ushr 7 }
            o.write(x.toInt())
        }
        fun svar(v: Long) = uvar((v shl 1) xor (v shr 63))
        fun text(s: String) { val u = s.toByteArray(Charsets.UTF_8); uvar(u.size.toLong()); o.write(u) }
        fun bytes(): ByteArray = o.toByteArray()
    }

    private class In(private val b: ByteArray) {
        private var i = 0
        fun byte(): Int = b[i++].toInt() and 0xff
        fun int(): Int = (byte() shl 24) or (byte() shl 16) or (byte() shl 8) or byte()
        fun uvar(): Long {
            var shift = 0
            var v = 0L
            while (true) {
                val c = byte()
                v = v or ((c and 0x7f).toLong() shl shift)
                if (c and 0x80 == 0) return v
                shift += 7
                require(shift < 64) { "bad packed ink" }
            }
        }
        fun svar(): Long { val u = uvar(); return (u ushr 1) xor -(u and 1) }
        fun text(): String { val n = uvar().toInt(); val s = String(b, i, n, Charsets.UTF_8); i += n; return s }
    }
}
