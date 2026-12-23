package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds
import dev.voidfemme.hone.core.apparatus.tutorial.Passage
import dev.voidfemme.hone.core.apparatus.tutorial.Passages
import dev.voidfemme.hone.core.apparatus.tutorial.Place
import kotlin.math.PI
import kotlin.math.max

/**
 * Euclid's words on a chapter's drawing (voidfemme, 12/22): paraphrased Euclid that fades in on the
 * figure as it is drawn, set round its circles, along its lines and beside it, with his letters
 * at its corners. It is laid over the page, not written on it: nothing here is ink, can be
 * touched, or is saved. A piece whose line is undone fades out again.
 *
 * Coordinates are the page's own, in dp; [scroll] (px) slides them with the ink.
 */
class FigureWords(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    /** Type follows the system's text size, up to where the rings of words would grow into each other. */
    private fun size(sp: Float) = Ui.sp(context, sp).coerceAtMost(sp * d * 1.3f)

    private val plain = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val name = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    /** One word where it goes: on a [curve], or at [x], [y] turned by [angle] degrees about ([ox], [oy]). */
    private class Word(val text: String, val named: Boolean, val x: Float, val y: Float, val angle: Float = 0f, val ox: Float = 0f, val oy: Float = 0f, val curve: Path? = null)

    private class Piece(var passage: Passage, val born: Long) {
        var words: List<Word> = emptyList()
        var leaving = 0L
    }

    private val pieces = LinkedHashMap<String, Piece>()

    var scroll = 0f
        set(v) { if (v != field) { field = v; invalidate() } }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable = false
    }

    /** Nothing to say, at once: another page. */
    fun clear() {
        if (pieces.isEmpty()) return
        pieces.clear()
        contentDescription = null
        invalidate()
    }

    /** What the figure calls for now. New pieces fade in one after another; missing ones fade out. [clear]: the page's free room, for the story. */
    fun show(passages: List<Passage>, clear: WorkspaceBounds, animate: Boolean) {
        val now = SystemClock.uptimeMillis()
        val moving = animate && ValueAnimator.areAnimatorsEnabled()
        style()
        // a page opened again shows all it had together
        val opening = pieces.isEmpty() && passages.size > MOST_AT_ONCE
        val ids = passages.mapTo(HashSet()) { it.id }
        pieces.values.removeAll { it.passage.id !in ids && !moving }
        for (p in pieces.values) if (p.passage.id !in ids && p.leaving == 0L) p.leaving = now
        // after whatever is still coming in
        var next = max(now, pieces.values.filter { it.leaving == 0L }.maxOfOrNull { it.born + it.words.size * WORD_MS } ?: 0L)
        for (p in passages) {
            val had = pieces[p.id]?.takeIf { it.leaving == 0L && it.passage.text == p.text }
            val piece = had ?: Piece(p, if (!moving) 0L else if (opening) now else next).also { pieces.remove(p.id); pieces[p.id] = it }
            piece.passage = p
            piece.words = lay(p, clear)
            if (had == null && moving && !opening) next += piece.words.size * WORD_MS + PAUSE_MS
        }
        contentDescription = passages.filter { it.place !is Place.Letter }.joinToString(" ") { it.text }.ifEmpty { null }
        invalidate()
    }

    private fun style() {
        plain.typeface = Ui.sans; plain.textSize = size(14f); plain.color = Ui.theme.text
        name.typeface = Ui.sansMedium; name.textSize = plain.textSize; name.color = Ui.theme.signal
        letter.typeface = Ui.display; letter.textSize = size(18f); letter.color = Ui.theme.signal
    }

    // ---------- laying out ----------

    private class Token(val text: String, val named: Boolean, val w: Float)

    private fun tokens(t: String): List<Token> {
        val w = t.split(' ')
        return w.mapIndexed { i, s -> Passages.names(s, w.getOrNull(i + 1)).let { n -> Token(s, n, if (n) name.measureText(letters(s)) + plain.measureText(marks(s)) else plain.measureText(s)) } }
    }

    /** A point's name without the comma or full stop after it, and the comma or full stop. */
    private fun letters(s: String) = s.trimEnd('.', ',', ':')
    private fun marks(s: String) = s.substring(letters(s).length)

    private val space get() = plain.measureText(" ")
    private val lineHeight get() = plain.textSize * 1.36f
    private fun List<Token>.width() = sumOf { it.w.toDouble() }.toFloat() + space * (size - 1).coerceAtLeast(0)

    /** Breaks [t] into lines; [room] gives each line's width. */
    private fun wrap(t: List<Token>, room: (Int) -> Float): List<List<Token>> {
        val out = ArrayList<MutableList<Token>>()
        for (k in t) {
            val last = out.lastOrNull()
            if (last != null && last.width() + space + k.w <= room(out.size - 1)) last += k else out += mutableListOf(k)
        }
        return out
    }

    /** As [wrap], in no more lines, but with the lines near the same length. */
    private fun even(t: List<Token>, room: (Int) -> Float): List<List<Token>> {
        var best = wrap(t, room)
        val n = best.size
        for (f in 19 downTo 8) { val w = wrap(t) { room(it) * f / 20f }; if (w.size > n) break; best = w }
        return best
    }

    private fun lay(p: Passage, clear: WorkspaceBounds): List<Word> = when (val at = p.place) {
        is Place.Letter -> {
            val c = at.at * d + at.away * (LETTER_OFF * d)
            listOf(Word(p.text, true, c.x, c.y - (letter.ascent() + letter.descent()) / 2f))
        }
        is Place.Round -> round(tokens(p.text), at)
        is Place.Along -> along(tokens(p.text), at)
        is Place.Story -> story(p, at, clear)
    }

    private fun round(t: List<Token>, at: Place.Round): List<Word> {
        val c = at.c * d
        val inner = at.r * d + GAP * d + if (at.under) -plain.ascent() else plain.descent()
        // the first line is the outermost over the circle, the innermost under it
        fun radius(line: Int, of: Int) = inner + lineHeight * (if (at.under) line else of - 1 - line).coerceAtLeast(0)
        var lines: List<List<Token>> = emptyList()
        for (n in 1..MOST_LINES) {
            lines = even(t) { 2f * at.half * radius(it, n) }
            if (lines.size <= n) break
        }
        val out = ArrayList<Word>()
        lines.forEachIndexed { i, line ->
            val r = radius(i, lines.size)
            val way = if (at.under) -1f else 1f
            var a = at.middle - way * line.width() / 2f / r
            for (k in line) {
                val path = Path().apply {
                    addArc(c.x - r, c.y - r, c.x + r, c.y + r, a * DEG, way * (k.w + space) / r * DEG)
                }
                out += Word(k.text, k.named, 0f, 0f, curve = path)
                a += way * (k.w + space) / r
            }
        }
        return out
    }

    private fun along(t: List<Token>, at: Place.Along): List<Word> {
        val m = (at.a + at.b) * (0.5f * d)
        val lines = even(t) { (at.b - at.a).length() * d * 0.94f }
        val angle = (at.b - at.a).angle() * DEG
        return lines.flatMapIndexed { i, line ->
            var x = m.x - line.width() / 2f
            val y = m.y - GAP * d - plain.descent() - (lines.size - 1 - i) * lineHeight
            line.map { k -> Word(k.text, k.named, x, y, angle, m.x, m.y).also { x += k.w + space } }
        }
    }

    private var storyOf: List<String>? = null
    private var storyTokens: List<List<Token>> = emptyList()

    private fun story(p: Passage, at: Place.Story, clear: WorkspaceBounds): List<Word> {
        if (storyOf != at.whole) { storyOf = at.whole; storyTokens = at.whole.map { tokens(it) } }
        // one word left over on the last line: the lines share it out
        fun lines(i: Int, w: Float) = wrap(storyTokens[i]) { w * d }.let { l -> if (l.size > 1 && l.last().size == 1) even(storyTokens[i]) { w * d } else l }
        val spot = at.figure.spots(clear) { w -> at.whole.indices.map { (lines(it, w).size * lineHeight + PARAGRAPH * d) / d } }[at.index]
        return lines(at.index, spot.width).flatMapIndexed { i, line ->
            var x = spot.left * d
            val y = spot.top * d - plain.ascent() + i * lineHeight
            line.map { k -> Word(k.text, k.named, x, y).also { x += k.w + space } }
        }
    }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        if (pieces.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        var more = false
        canvas.save()
        canvas.translate(0f, -scroll)
        val gone = ArrayList<String>()
        for (p in pieces.values) {
            val out = if (p.leaving == 0L) 1f else 1f - (now - p.leaving) / FADE_OUT_MS
            if (out <= 0f) { gone += p.passage.id; continue }
            if (out < 1f) more = true
            p.words.forEachIndexed { i, w ->
                val t = ((now - p.born - i * WORD_MS) / FADE_IN_MS).coerceIn(0f, 1f)
                if (t < 1f) more = true
                val alpha = (t * t * (3f - 2f * t) * out * 255f).toInt()
                if (alpha <= 0) return@forEachIndexed
                when {
                    p.passage.place is Place.Letter -> put(canvas, w, w.text, 0f, letter, alpha)
                    w.named -> {
                        val head = letters(w.text)
                        put(canvas, w, head, 0f, name, alpha)
                        if (head.length < w.text.length) put(canvas, w, marks(w.text), name.measureText(head), plain, alpha)
                    }
                    else -> put(canvas, w, w.text, 0f, plain, alpha)
                }
            }
        }
        canvas.restore()
        gone.forEach { pieces.remove(it) }
        if (more) postInvalidateOnAnimation()
    }

    /** Part of a word, [on] px along it. */
    private fun put(canvas: Canvas, w: Word, text: String, on: Float, paint: Paint, alpha: Int) {
        val full = paint.alpha
        paint.alpha = full * alpha / 255
        when {
            w.curve != null -> canvas.drawTextOnPath(text, w.curve, on, 0f, paint)
            w.angle != 0f -> { canvas.save(); canvas.rotate(w.angle, w.ox, w.oy); canvas.drawText(text, w.x + on, w.y, paint); canvas.restore() }
            else -> canvas.drawText(text, w.x + on, w.y, paint)
        }
        paint.alpha = full
    }

    private companion object {
        const val DEG = (180.0 / PI).toFloat()
        /** dp from the ink to the words, and from a point to the middle of its letter. */
        const val GAP = 7f
        const val LETTER_OFF = 23f
        const val PARAGRAPH = 7f
        const val MOST_LINES = 5
        /** Words come in one after another, each fading in slowly: about the speed of being read to. */
        const val WORD_MS = 70L
        const val FADE_IN_MS = 700f
        const val PAUSE_MS = 250L
        const val FADE_OUT_MS = 350f
        const val MOST_AT_ONCE = 5
    }
}
