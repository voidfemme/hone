package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.ValueSpec

/** What **settings** pulls out: what fits the app to a person first, then colours, then the machine. */
class SettingsDrawer(private val page: HonePage, private val trying: () -> Unit, private val changed: () -> Unit) {
    private val c = page.activity
    private fun setting(key: String, name: String) = Parts.setting(page, key, name, changed)
    private fun on(key: String) = page.get(key) == "on"
    private fun flip(key: String) { page.set(key, if (on(key)) "off" else "on"); changed() }

    val pulls = Pulls("settings", listOf(
        Quick("write with", Halves("left", "right") { !on("left-handed") }) { flip("left-handed") },
        Quick("colours", Halves("day", "night") { Ui.theme.dark }) { page.setNight(!Ui.theme.dark); changed() },
        Quick("hold page", Halves.onOff { on("hold-page") }) { flip("hold-page") },
        Quick("palm", section = ::palm),
        Quick("fit to you", section = ::fit),
        Quick("theme", section = ::theme),
        Quick("machine", section = ::machine),
    ), first = 4)

    private fun palm() = listOf(Parts.heading(c, "palm"), setting("palm-guard", "ignore fingers near the pen"), setting("palm-size", "size of a palm"))

    private fun fit() = listOf(
        Parts.heading(c, "fit to you"),
        Parts.column(c, Parts.words(c, "you write with".shown()), Parts.keys(c, listOf(
            WordKey(c, "left hand", "write with the left hand", { on("left-handed") }) { page.set("left-handed", "on"); changed() },
            WordKey(c, "right hand", "write with the right hand", { !on("left-handed") }) { page.set("left-handed", "off"); changed() }))),
        Parts.column(c, Parts.words(c, "colours".shown()), Parts.keys(c, listOf(
            WordKey(c, "day", "day colours", { !Ui.theme.dark }) { page.setNight(false); changed() },
            WordKey(c, "night", "night colours", { Ui.theme.dark }) { page.setNight(true); changed() }))),
        setting("hold-page", "hold the page still"), setting("glide", "words glide into place"),
        setting("letter-size", "text size"),
        Parts.heading(c, "sound and touch"), setting("sound-volume", "sound"), setting("vibration", "vibration"),
        Parts.note(c, "Text size, and whether things move, follow Android's own settings."),
    )

    private fun put(t: Theme) { page.setTheme(t); changed() }

    private fun theme(): List<View> {
        val out = arrayListOf(Parts.heading(c, "theme"),
            Parts.keys(c, Theme.presets.map { (n, t) -> WordKey(c, n, "theme: $n", { Ui.theme == t }) { put(t) } }),
            Parts.heading(c, "colours"), Parts.note(c, "Typed as #rrggbb, or #rrggbbaa to let what's under show through."))
        val names = mapOf("page" to "page", "ink" to "writing", "doodle" to "drawings", "chrome" to "round the page", "surface" to "drawers", "text" to "words and lines",
            "accent" to "active", "labels" to "quiet words", "selection" to "selected", "link" to "links")
        for ((k, _) in Ui.theme.colors()) out.add(ColourRow(c, names[k] ?: k, { Ui.theme.colors().first { it.first == k }.second }) { v -> put(Ui.theme.with(k, v)) })
        out.add(Parts.heading(c, "paper and lines"))
        fun range(name: String, about: String, min: Double, max: Double, get: () -> Double, set: (Double) -> Theme): View {
            val spec = ValueSpec.Number(min, max)
            return RangeRow(c, name, about, spec, { dev.voidfemme.hone.core.ControlMath.format(spec, get()) }, { v, _ ->
                val n = v.toDoubleOrNull()
                if (n == null || n !in min..max) "a number from $min to $max".also { page.host.say("$name wants $it") } else { put(set(n)); null }
            })
        }
        out.add(range("paper texture", "0 is smooth", 0.0, 1.0, { Ui.theme.paper }) { Ui.theme.copy(paper = it) })
        out.add(range("grain", "fine to coarse", 0.5, 3.0, { Ui.theme.grain }) { Ui.theme.copy(grain = it) })
        out.add(range("line weight", "of the lines that hold things together", 0.5, 6.0, { Ui.theme.rule }) { Ui.theme.copy(rule = it) })
        out.add(Parts.column(c, Parts.words(c, "typeface".shown()), Parts.keys(c, Theme.FONTS.map { f -> WordKey(c, f, "typeface: $f", { Ui.theme.font == f }) { put(Ui.theme.copy(font = f)) } })))
        out.add(SwitchRow(c, "lowercase", "the interface's own words", { Ui.theme.lowercase }) { put(Ui.theme.copy(lowercase = it)) })
        return out
    }

    private fun machine() = listOf(
        Parts.heading(c, "back up"),
        Parts.note(c, "Everything in one file, kept where you choose: pages, pictures, checkpoints, letters, words and settings. Uninstalling Hone deletes what is in it, so keep a backup outside it."),
        Parts.keys(c, listOf(WordKey(c, "back up", "back up everything", { page.backing }) { page.chooseBackup() })),
        Parts.heading(c, "bring in"),
        Parts.note(c, "A backup, or a copy of another Hone's files. The file isn't changed, and nothing here is replaced."),
        Parts.keys(c, listOf(WordKey(c, "bring in", "bring in another Hone's documents, letters and words", { page.bringing }) { page.chooseBringIn() })),
        Parts.heading(c, "ink"), setting("renderer", "how ink is drawn"),
        Parts.heading(c, "storage"), setting("analysis-cache", "keep worked-out letters"), setting("analysis-cache-ram-mb", "in memory"), setting("analysis-cache-disk-mb", "in storage"),
        setting("compress-files", "compress files"), setting("thin-checkpoints", "thin out old checkpoints"),
        Parts.heading(c, "speed"), setting("timing-log", "keep a timing log"),
        Parts.keys(c, listOf(
            WordKey(c, "mark as slow", "mark this moment as slow") {
                if (on("timing-log")) { page.markSlow(); page.host.say("Marked in the timing log.") } else page.host.say("The timing log is off, so there is nothing to mark.") },
            Sure(c, "delete logs", "delete the timing logs") { page.clearTimingLogs(); page.host.say("The timing logs are deleted.") })),
        Parts.heading(c, "the recogniser"), Parts.note(c, "Google's other models, for gestures, shapes, drawings and emoji. Nothing else in Hone uses them."),
        Parts.keys(c, listOf(WordKey(c, "try it", "try the recogniser on a drawing") { trying() })),
    )
}

/** A colour: a square of it, its name, and its figures to type. */
@SuppressLint("ViewConstructor")
class ColourRow(context: Context, name: String, private val get: () -> Int, private val set: (Int) -> Unit) : LinearLayout(context), Follows {
    private val swatch = object : View(context) {
        val p = Paint()
        override fun onDraw(c: Canvas) {
            val r = Ui.rule(context).toFloat(); val s = Ui.dp(context, 24f); val t = (height - s) / 2
            p.style = Paint.Style.FILL; p.color = get(); c.drawRect(0f, t, s, t + s, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = r; p.color = Ui.theme.text; c.drawRect(r / 2, t, s, t + s, p)
        }
    }
    private val field = FieldRow(context, "$name colour", { HexColor.format(get()) }, { v -> HexColor.parse(v)?.let { set(it); null } ?: "a colour" })

    init {
        gravity = android.view.Gravity.CENTER_VERTICAL
        addView(swatch, LayoutParams(Parts.px(context, 36f), Parts.px(context, 48f)))
        addView(Parts.words(context, name.shown()), LayoutParams(0, -2, 1f))
        addView(field, LayoutParams(Parts.px(context, 112f), -2))
    }
    override fun follow() { field.follow(); swatch.invalidate() }
}

/** Something that can't be taken back: the first press asks, a second one within a few seconds does it. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class Sure(context: Context, private val word: String, name: String, private val act: () -> Unit) : android.widget.TextView(context) {
    private var asked = false
    private val forget = Runnable { asked = false; show() }

    init {
        contentDescription = name; isClickable = true; isFocusable = true
        gravity = android.view.Gravity.CENTER_VERTICAL
        textSize = 15f; minHeight = Parts.px(context, 48f); setPadding(Parts.px(context, 12f), 0, Parts.px(context, 12f), 0)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        setOnClickListener {
            removeCallbacks(forget)
            if (asked) { asked = false; act() } else { asked = true; postDelayed(forget, 4000) }
            show()
        }
        show()
    }
    private fun show() {
        val t = Ui.theme
        text = (if (asked) "$word: press again" else word).shown(); typeface = Ui.sansMedium
        setBackgroundColor(if (asked) HexColor.withAlpha(t.text, 0xff) else 0); setTextColor(if (asked) HexColor.withAlpha(t.page, 0xff) else t.text)
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(forget) }
}
