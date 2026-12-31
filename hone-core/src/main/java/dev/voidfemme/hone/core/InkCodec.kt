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
    /** The tags read last. Strokes beside each other mostly have the same ones, and a map to each was more than all their points. */
    @Volatile private var last: Map<String, String> = emptyMap()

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
            // words set in a typeface share their points with each other: those are worked out once
            val even = s.points as? EvenPoints
            val had = even?.packed?.get()
            if (had != null) { out.raw(had); continue }
            val o = if (even != null) Out(16 + s.points.size * 4) else out
            points(o, s.points)
            if (even != null) o.bytes().let { even.packed = java.lang.ref.SoftReference(it); out.raw(it) }
        }
        return out.bytes()
    }

    private fun points(out: Out, points: List<InkPoint>) {
        var px = 0L; var py = 0L; var pp = 0L; var pt = 0L; var po = 0L; var pm = 0L
        for (p in points) {
            // by position, as the point's constructor takes them
            val (x, y, pressure, tilt, orientation, time) = p
            val qx = (x * 10.0).roundToLong(); val qy = (y * 10.0).roundToLong()
            val qp = (pressure * 1000.0).roundToLong(); val qt = (tilt * 1000.0).roundToLong()
            val qo = (orientation * 1000.0).roundToLong()
            out.svar(qx - px); out.svar(qy - py); out.svar(qp - pp); out.svar(qt - pt); out.svar(qo - po); out.svar(time - pm)
            px = qx; py = qy; pp = qp; pt = qt; po = qo; pm = time
        }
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
            val tags = if (nt == 0) emptyMap() else LinkedHashMap<String, String>(nt * 2).also { m -> repeat(nt) { m[r.text()] = r.text() } }.let { m -> last.takeIf { it == m } ?: m.also { last = it } }
            val np = r.uvar().toInt()
            // straight into arrays (see PackedPoints): one object a point was most of a long document's memory
            val f = FloatArray(np * 5)
            val t = IntArray(np)
            var t0 = 0L
            var wide: MutableList<InkPoint>? = null
            var px = 0L; var py = 0L; var pp = 0L; var pt = 0L; var po = 0L; var pm = 0L
            for (k in 0 until np) {
                px += r.svar(); py += r.svar(); pp += r.svar(); pt += r.svar(); po += r.svar(); pm += r.svar()
                val i = k * 5
                f[i] = px / 10f; f[i + 1] = py / 10f; f[i + 2] = pp / 1000f; f[i + 3] = pt / 1000f; f[i + 4] = po / 1000f
                if (k == 0) t0 = pm
                val d = pm - t0
                // 24 days or more into one stroke: not from a pen, but kept exactly, one object a point
                if (wide == null && (d < Int.MIN_VALUE || d > Int.MAX_VALUE)) { val packed = PackedPoints(f, t, t0); wide = MutableList(k) { packed[it] } }
                if (wide == null) t[k] = d.toInt() else wide.add(InkPoint(f[i], f[i + 1], f[i + 2], f[i + 3], f[i + 4], pm))
            }
            strokes.add(InkStroke(wide ?: PackedPoints.of(f, t, t0), color, width, id, tags))
        }
        return strokes
    }

    private class Out(size: Int) {
        private val o = ByteArrayOutputStream(size)
        fun byte(v: Int) = o.write(v)
        fun raw(b: ByteArray) = o.write(b, 0, b.size)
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
