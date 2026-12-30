package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.ViewTreeObserver
import dev.voidfemme.hone.core.GuideColour
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.Vec2
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * The instruments' thin lines in colours that stand out from what is behind them ([GuideColour]). A small picture of the
 * page is taken while nothing moves and the pen is away, its colours are worked out on a thread of their own, and
 * the lines are painted through the result. Until there is one, they stand out from the bare page.
 */
class Guides(private val page: HonePage) {
    /** How far the layers draw everything aside, dp: while the page goes along with the pen, before anything has its new place. */
    var aside = Vec2.Zero

    /** What the picture was taken of. */
    private data class Seen(val gen: Int, val corner: Vec2, val zoom: Float, val w: Int, val h: Int, val theme: Theme)
    private var seen: Seen? = null
    private var shader: BitmapShader? = null
    /** Where the picture's corner is, from the page's ink's ([HonePage.inkCorner]), dp. */
    private var off = Vec2.Zero
    private var colour = GuideColour(Ui.theme.page)
    private var bare = Ui.theme.page to colour.against(Ui.theme.page)
    private var small: Bitmap? = null
    private val matrix = Matrix()
    private val density = page.activity.resources.displayMetrics.density

    /**
     * [p] paints a guide that was [alpha] strong in the words' colour. It is stronger here: the colour itself is the quiet part.
     * [fade]: how much of the instrument shows.
     */
    fun dress(p: Paint, alpha: Int, fade: Float = 1f) {
        val t = Ui.theme
        val s = shader?.takeIf { seen?.theme == t && seen?.zoom == page.zoomNow }
        if (s != null) {
            val o = page.inkCorner() + off + aside
            matrix.setScale(CELL / density, CELL / density); matrix.postTranslate(o.x, o.y)
            s.setLocalMatrix(matrix)
            p.isFilterBitmap = true
        } else {
            if (bare.first != t.page) { colour = GuideColour(t.page); bare = t.page to colour.against(t.page) }
            p.color = bare.second
        }
        p.shader = s
        p.alpha = ((FAINTEST + alpha * MORE).coerceAtMost(255f) * fade).roundToInt()
    }

    // ---------- the picture ----------

    private var watching: ViewTreeObserver? = null
    private var due = false
    private var working = false
    private var last: Seen? = null
    /** How often in a row it was put off. */
    private var put = 0
    private var failed = 0
    private var wrong: Throwable? = null
    private val frame = ViewTreeObserver.OnPreDrawListener { look(); true }
    private val take = Runnable { due = false; page.penFirst.run(this) { shoot() } }

    /** Before every frame, and when the hands are off: a piece just put down is not always followed by a frame. */
    fun look() { if (watching != null && wanted() && now() != seen) plan() }

    /** Watches the page from now on. */
    fun open() { if (watching == null) watching = page.inkView.viewTreeObserver.also { it.addOnPreDrawListener(frame) } }
    fun close() {
        val v = page.inkView
        for (o in listOfNotNull(watching, v.viewTreeObserver)) if (o.isAlive) o.removeOnPreDrawListener(frame)
        watching = null; v.removeCallbacks(take); due = false; page.penFirst.cancel(this); shader = null; seen = null
    }

    /** There are guides to paint. */
    private fun wanted() = page.pivots.chain.pivots.isNotEmpty() || page.tools.any { it.engine.compass }
    private fun now() = Seen(page.inkView.shownGen, page.inkCorner(), page.zoomNow, page.inkView.width, page.inkView.height, Ui.theme)
    private fun plan() { if (due || working || failed >= PATIENCE) return; due = true; last = now(); page.inkView.postDelayed(take, REST) }

    private fun shoot() {
        val v = page.inkView; val at = now()
        if (watching == null || working || at == seen || at.w <= 0 || at.h <= 0 || !wanted()) return
        // still moving: when it has come to rest, but not for ever
        if ((at != last || v.moving) && ++put < PATIENCE) return plan()
        put = 0
        val room = page.pivots.pageRect() ?: return
        // a little more than what is seen, for when the page slides under the pen
        val mw = (at.w * ROUND / CELL).toInt(); val mh = (at.h * ROUND / CELL).toInt()
        val w = at.w / CELL + 2 * mw + 1; val h = at.h / CELL + 2 * mh + 1
        val b = small?.takeIf { it.width == 2 * w && it.height == 2 * h } ?: Bitmap.createBitmap(2 * w, 2 * h, Bitmap.Config.ARGB_8888).also { small = it }
        b.eraseColor(HexColor.withAlpha(at.theme.page, 0xff))
        val c = Canvas(b)
        c.scale(2f / CELL, 2f / CELL); c.translate(mw * CELL.toFloat(), mh * CELL.toFloat())
        // the page's own ink is in there already painted: this takes as long for any drawing
        Perf.span("guides", cause = null) { v.draw(c); if (page.liveView.entries.isNotEmpty()) page.liveView.draw(c) }
        val g = if (bare.first == at.theme.page) colour else GuideColour(at.theme.page)
        val o = Vec2(room.left - mw * CELL, room.top - mh * CELL) / density - at.corner
        working = true
        worker.execute {
            val made = runCatching { val p = IntArray(4 * w * h); b.getPixels(p, 0, 2 * w, 0, 0, 2 * w, 2 * h); Bitmap.createBitmap(g.over(GuideColour.half(p, 2 * w, 2 * h), w, h), w, h, Bitmap.Config.ARGB_8888) }; val done = made.getOrNull()
            v.post {
                working = false
                if (watching == null) return@post
                // no room for it, say: another try with the next frame, but not for ever
                if (done == null) { wrong = made.exceptionOrNull(); android.util.Log.w("Hone", "no colours for the guides", wrong); if (++failed < PATIENCE) page.pivots.invalidate(); return@post }
                failed = 0
                seen = at; off = o
                shader = BitmapShader(done, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                page.pivots.invalidate(); for (t in page.tools) t.invalidate()
            }
        }
    }

    internal val ready get() = !due && !working && shader != null && seen == now()
    /** What it is waiting for, for the tests. */
    internal fun state() = "due $due, working $working, seen ${seen?.gen} ${seen?.corner}, now ${now().gen} ${now().corner}, moving ${page.inkView.moving}, pen ${page.penFirst.busy} ${page.penFirst.waiting}, wanted ${wanted()}, watching ${watching?.isAlive}, put $put, failed $failed, room ${page.pivots.pageRect()}, wrong ${wrong?.stackTraceToString()?.take(1500)}"
    /** The colour a guide has at [at], dp, for the tests. */
    internal fun colourAt(at: Vec2): Int {
        val b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); val p = Paint(); dress(p, 255)
        Canvas(b).apply { translate(-at.x, -at.y) }.drawRect(at.x - 2, at.y - 2, at.x + 2, at.y + 2, p)
        return b.getPixel(0, 0)
    }

    private companion object {
        /** The picture's pixels, the screen's px. */
        const val CELL = 8
        /** How much of the page on each side of what is seen is in it. */
        const val ROUND = 0.2f
        /** Nothing has moved for this long, ms. */
        const val REST = 120L
        const val PATIENCE = 8
        const val FAINTEST = 144f; const val MORE = 0.9f
        val worker by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "guides").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }
    }
}
