package dev.voidfemme.hone

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import dev.voidfemme.hone.core.Synth
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.Winding

/**
 * The device's typefaces, and your own ([Fonts]), as pen paths: each outline walked round, a small letter's height 1.
 * Outlines are sampled finely and then simplified, so corners stay corners without a long
 * page carrying a point every pixel.
 */
object FontGlyphs {
    private val sources = HashMap<String, Pair<Typeface?, Face>>()

    fun source(name: String): Face {
        // asked for before the lock here is taken: Fonts has one of its own. Another font than last time, or none now, is another face
        val yours = if (Fonts.isId(name)) Fonts.typeface(name) else null
        return synchronized(this) {
            sources[name]?.takeIf { it.first === yours }?.second ?: (if (yours != null) Face(yours, whole = true) else Face(device(name))).also { sources[name] = yours to it }
        }
    }

    private fun device(name: String) = Typeface.create(when (name) { "sans" -> "sans-serif"; "mono" -> "monospace"; "cursive" -> "cursive"; else -> if (Fonts.isId(name)) "sans-serif" else "serif" }, Typeface.NORMAL)

    /** [whole]: words are shaped as one, as the font's maker meant, and where its outlines lie over each other they are joined: a word filled even-odd, as in a PDF, would have holes there. Each runs the way the page needs ([Winding]). */
    class Face(face: Typeface, private val whole: Boolean = false) : Synth.GlyphSource {
        private val paint = Paint().apply { typeface = face; textSize = 100f; isAntiAlias = true; isLinearText = true; isSubpixelText = true }
        private val xh: Float = Path().let { p -> paint.getTextPath("x", 0, 1, 0f, 0f, p); RectF().also { p.computeBounds(it, true) }.height().coerceAtLeast(1f) }
        private val cache = HashMap<Char, List<List<Vec>>>()

        @Synchronized private fun contours(c: Char): List<List<Vec>> = cache.getOrPut(c) {
            trace(c.toString())
        }

        private fun trace(text: String): List<List<Vec>> {
            val path = Path()
            paint.getTextPath(text, 0, text.length, 0f, 0f, path)
            val joined = whole && Path().let { j -> j.op(path, Path(), Path.Op.UNION).also { if (it) path.set(j) } }
            val paths = ArrayList<List<Vec>>()
            val pm = PathMeasure(path, false)
            val pos = FloatArray(2)
            do {
                val len = pm.length
                if (len < 1f) continue
                val n = maxOf(8, len.toInt())
                val pts = (0..n).map { i -> pm.getPosTan(len * i / n, pos, null); Vec((pos[0] / xh).toDouble(), (pos[1] / xh).toDouble()) }
                paths.add(simplify(pts, 0.006))
            } while (pm.nextContour())
            return if (!whole) paths else if (joined) Winding.set(paths) else Winding.together(paths)
        }

        /** How far into [text] character [index] starts, in x-heights. */
        @Synchronized fun advance(text: String, index: Int): Double = (paint.measureText(text, 0, index.coerceIn(0, text.length)) / xh).toDouble()

        override fun space(): Double = advance(" ", 1)

        override operator fun invoke(c: Char): Synth.Glyph? {
            val paths = contours(c)
            return if (paths.isEmpty() && !c.isWhitespace()) null else Synth.Glyph(paths, advance(c.toString(), 1))
        }

        override fun word(token: String): Synth.Glyph? {
            if (whole) {
                if (token.any { it.isSurrogate() }) return null
                return synchronized(this) { trace(token) }.takeIf { it.isNotEmpty() }?.let { Synth.Glyph(it, advance(token, token.length)) }
            }
            val paths = ArrayList<List<Vec>>()
            var i = 0
            while (i < token.length) {
                // an emoji or other pair of chars: the letter-by-letter way
                if (token[i].isSurrogate()) return null
                val x = advance(token, i)
                for (p in contours(token[i])) paths.add(p.map { Vec(it.x + x, it.y) })
                i++
            }
            return if (paths.isEmpty()) null else Synth.Glyph(paths, advance(token, token.length))
        }

        /** Where the cursor goes before character [index], as a fraction of the width of [text]'s ink. */
        fun fraction(text: String, index: Int): Float {
            val xs = word(text)?.paths?.flatten()?.map { it.x } ?: return index.toFloat() / maxOf(1, text.length)
            val lo = xs.min(); val hi = xs.max()
            return ((advance(text, index) - lo) / maxOf(hi - lo, 1e-6)).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun simplify(pts: List<Vec>, eps: Double): List<Vec> {
        if (pts.size < 4) return pts
        val keep = BooleanArray(pts.size)
        keep[0] = true; keep[pts.lastIndex] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, pts.lastIndex))
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var far = -1; var fd = eps
            val dx = pts[b].x - pts[a].x; val dy = pts[b].y - pts[a].y
            val len = Math.hypot(dx, dy)
            for (i in a + 1 until b) {
                val d = if (len < 1e-9) Math.hypot(pts[i].x - pts[a].x, pts[i].y - pts[a].y)
                    else Math.abs(dy * (pts[i].x - pts[a].x) - dx * (pts[i].y - pts[a].y)) / len
                if (d > fd) { fd = d; far = i }
            }
            if (far >= 0) { keep[far] = true; stack.addLast(intArrayOf(a, far)); stack.addLast(intArrayOf(far, b)) }
        }
        return pts.filterIndexed { i, _ -> keep[i] }
    }
}
