package dev.voidfemme.hone

import android.content.Context
import android.graphics.Typeface
import android.view.MotionEvent
import android.widget.FrameLayout

/** Measures, colours and type, for everything that draws. */
object Ui {
    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density
    fun dpi(c: Context, v: Float) = dp(c, v).toInt()
    /** Text sizes: follows the system's text size setting, on the same curve text views use (big sizes grow less). */
    fun sp(c: Context, v: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, c.resources.displayMetrics)

    /** The theme everything draws with. */
    var theme: Theme = Theme.DEFAULT

    private val sysSans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val sysMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val sysCondensed: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    private val sysLetter: Typeface = Typeface.create("serif", Typeface.NORMAL)
    private val sysDisplay: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private var assets: android.content.res.AssetManager? = null
    private val jost = HashMap<Int, Typeface>()

    /** Lets the typeface be loaded. Call it first thing in an activity. */
    fun prepare(c: Context) { if (assets == null) assets = c.applicationContext.assets }

    /** The theme's typeface at weight [w]: a font of yours, or Jost. Null: the system's. One of yours that isn't here is Jost. */
    private fun own(w: Int): Typeface? = if (theme.font == "system") null else (if (theme.font == "jost") null else Fonts.typeface(theme.font, w)) ?: jost(w)

    /** Jost (a Futura revival, SIL OFL, in assets/fonts) at weight [w], or null if it can't load. */
    private fun jost(w: Int): Typeface? {
        jost[w]?.let { return it }
        val a = assets ?: return null
        val f = runCatching { Typeface.Builder(a, "fonts/Jost.ttf").setFontVariationSettings("'wght' $w").setWeight(w).build() }.getOrNull() ?: return null
        jost[w] = f
        return f
    }

    /** Weight 400. */
    val sans: Typeface get() = own(400) ?: sysSans
    /** Weight 500. */
    val sansMedium: Typeface get() = own(500) ?: sysMedium
    /** Weight 500, for what is written over the page (condensed when the typeface is the system's). */
    val serif: Typeface get() = own(500) ?: sysCondensed
    /** The documents' own voice, for their titles. */
    val letter: Typeface get() = own(400) ?: sysLetter
    /** Weight 700. */
    val display: Typeface get() = own(700) ?: sysDisplay

    /** The weight of a structural line, px (the theme's rule, in dp). */
    fun rule(c: Context): Int = maxOf(1, dpi(c, theme.rule.toFloat()))
    /** A heavy line: twice the rule. */
    fun heavy(c: Context): Int = 2 * rule(c)
    /** Corner rounding, px. */
    fun radius(c: Context): Float = dp(c, theme.radius.toFloat())
}

/**
 * Holds the ink canvas and notes whether the pen's own button was held when a stroke began,
 * without taking any touches away from the canvas.
 */
class PenFrame(context: Context) : FrameLayout(context) {
    /** True if the pen's button was down at the start of the latest stroke. */
    var buttonAtDown = false
        private set

    /** The pen is drawing a line on the canvas. */
    var inking = false
        private set

    /** Sees every touch on its way to the canvas without taking it (for live analysis). */
    var onMotion: ((MotionEvent) -> Unit)? = null

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            buttonAtDown = (e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY)) != 0
        }
        onMotion?.invoke(e)
        val taken = super.dispatchTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> inking = taken && PalmGuard.isPen(e, 0)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> inking = false
        }
        return taken
    }
}

/**
 * Runs one asked-for job at a time on the engine's thread. [notify] hears what is running (a
 * short label) and, with null, that it's over: until then nothing else asked for is started.
 */
class Busy(private val notify: (String?) -> Unit) {
    var active = false
        private set

    /** Starts [work] on the engine unless something is already running; returns false if it didn't start. */
    fun <T> run(engine: Engine, label: String, work: () -> T, name: String = "busy." + label.substringBefore('\n').trimEnd('…', '.', ' ').lowercase().replace(' ', '_'), done: (Result<T>) -> Unit): Boolean {
        if (active) return false
        active = true
        notify(label)
        engine.run(work, urgent = true, name = name) { r ->   // what you asked for goes ahead of background reading
            active = false
            notify(null)
            done(r)
        }
        return true
    }
}
