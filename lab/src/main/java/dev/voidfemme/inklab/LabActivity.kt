package dev.voidfemme.inklab

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkJson
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import java.io.File

/**
 * Switch between renderers and scribble. What to look for:
 *   - does ink appear under the pen while it moves, or only when it lifts?
 *   - "Hz" in the status line is input samples per second; it should be well
 *     above 60 with the S Pen if unbuffered input is working.
 * Strokes carry over when you switch, so you can compare on the same page.
 */
class LabActivity : ComponentActivity() {

    private lateinit var host: FrameLayout
    private lateinit var status: TextView
    private val tabs = ArrayList<TextView>()
    private var canvas: InkCanvas? = null
    private var finger = true
    private var width = 4f
    private var colorIndex = 0
    private val colors = intArrayOf(Color.BLACK, Color.rgb(200, 30, 60), Color.rgb(30, 90, 200))

    private val saveFile by lazy { File(filesDir, "page.json") }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        host = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        status = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 13f
            setPadding(dp(12f).toInt(), dp(4f).toInt(), dp(12f).toInt(), dp(4f).toInt())
            text = "Pick a renderer and write. Also try Developer options → Disable HW overlays."
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            InkCanvas.backends.forEachIndexed { i, (name, _) ->
                addView(button(name) { switchTo(i) }.also { tabs.add(it) })
            }
            addView(spacer())
            addView(button("Clear") { canvas?.clear() })
            addView(button("Smooth") { smoothAll() })
            addView(button("Save") { save() })
            addView(button("Load") { load() })
            addView(spacer())
            addView(button("Finger ✓") { toggleFinger(it) })
            addView(button("Colour") { colorIndex = (colorIndex + 1) % colors.size; canvas?.color = colors[colorIndex] })
            addView(button("−") { setWidth(width - 1f) })
            addView(button("+") { setWidth(width + 1f) })
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(235, 235, 235))
            addView(HorizontalScrollView(this@LabActivity).apply { addView(bar) })
            addView(status)
            addView(host, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
        switchTo(0)
    }

    private fun switchTo(index: Int) {
        val carried = canvas?.strokes ?: emptyList()
        canvas?.release()
        host.removeAllViews()

        val c = InkCanvas.backends[index].second(this)
        c.color = colors[colorIndex]
        c.strokeWidth = dp(width)
        c.drawWithFinger = finger
        c.listener = dev.voidfemme.ink.InkListener { s -> showStats(c, s) }
        host.addView(c.view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        c.view.post { c.setStrokes(carried) }
        canvas = c

        tabs.forEachIndexed { i, t -> t.setBackgroundColor(if (i == index) Color.rgb(190, 210, 255) else 0) }
        status.text = c.backendName
    }

    private fun showStats(c: InkCanvas, s: InkStroke) {
        status.text = "%s   ·   %d pts   %.0f Hz   %d ms   ·   %d strokes".format(
            c.backendName, s.points.size, s.sampleRateHz, s.durationMs, c.strokes.size,
        )
    }

    /**
     * A stand-in for the regularizer: replaces every stroke with a smoothed copy
     * through setStrokes(), the same path real cleanup will use.
     */
    private fun smoothAll() {
        val c = canvas ?: return
        c.setStrokes(c.strokes.map { s -> s.withPoints(smooth(s.points)) })
    }

    private fun smooth(pts: List<InkPoint>, radius: Int = 3): List<InkPoint> {
        if (pts.size < 3) return pts
        return pts.indices.map { i ->
            val from = maxOf(0, i - radius)
            val to = minOf(pts.lastIndex, i + radius)
            val n = (to - from + 1).toFloat()
            var x = 0f; var y = 0f
            for (j in from..to) { x += pts[j].x; y += pts[j].y }
            pts[i].copy(x = x / n, y = y / n)
        }
    }

    private fun save() {
        val c = canvas ?: return
        saveFile.writeText(InkJson.encode(c.strokes))
        toast("Saved ${c.strokes.size} strokes to ${saveFile.absolutePath}")
    }

    private fun load() {
        if (!saveFile.isFile) { toast("Nothing saved yet"); return }
        canvas?.setStrokes(InkJson.decode(saveFile.readText()))
    }

    private fun toggleFinger(button: TextView) {
        finger = !finger
        canvas?.drawWithFinger = finger
        button.text = if (finger) "Finger ✓" else "Finger ✗"
    }

    private fun setWidth(w: Float) {
        width = w.coerceIn(1f, 30f)
        canvas?.strokeWidth = dp(width)
        toast("Width ${width.toInt()} dp")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun spacer() = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(16f).toInt(), 1) }

    private fun button(label: String, onClick: (TextView) -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(Color.rgb(30, 30, 30))
        setPadding(dp(14f).toInt(), dp(10f).toInt(), dp(14f).toInt(), dp(10f).toInt())
        setOnClickListener { onClick(this) }
    }
}
