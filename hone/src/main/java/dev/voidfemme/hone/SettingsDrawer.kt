package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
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
        Quick("fit to you", section = ::fit),
        Quick("gestures", section = ::gestures, wide = true),
        Quick("theme", section = ::theme),
        Quick("machine", section = ::machine),
    ), first = 3)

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
        Parts.heading(c, "palm"), setting("palm-guard", "ignore fingers near the pen"), setting("palm-size", "size of a palm"),
        Parts.heading(c, "sound and touch"), setting("sound-volume", "sound"), setting("vibration", "vibration"), setting("show-refusals", "show what went wrong"),
        Parts.note(c, "Text size, and whether things move, follow Android's own settings."),
    )

    private val board = GestureBook()
    private fun gestures(): List<View> = listOf(Parts.heading(c, "gestures"),
        Parts.note(c, "What each gesture does. Drag a block from one square to another, or up from the ones below, or tap it and then the square. What you change on the pivot changes on the apparatus too, unless it has its own."),
        GestureBoard(page, board, changed))

    private fun put(t: Theme) { page.setTheme(t); changed() }

    private fun theme(): List<View> {
        val out = arrayListOf(Parts.heading(c, "theme"),
            Parts.keys(c, Theme.presets.map { (n, t) -> WordKey(c, n, "theme: $n", { Ui.theme == t.inYourFont() }) { put(t.inYourFont()) } }),
            Parts.heading(c, "colours"), Parts.note(c, "Press one to pick it, or type it as #rrggbb, or #rrggbbaa to let what's under show through."))
        // ones you keep in your wiki's Hone/themes
        val brought = if (page.settings.wikiOn) Wiki.of(c).themes() else emptyList()
        if (brought.isNotEmpty()) out.add(2, Parts.column(c, Parts.words(c, "from your wiki".shown()), Parts.keys(c, brought.map { (n, t) -> WordKey(c, n, "theme from your wiki: $n", { Ui.theme == t.inYourFont() }) { put(t.inYourFont()) }.exactly() })))
        val names = mapOf("page" to "page", "ink" to "writing", "doodle" to "drawings", "chrome" to "round the page", "surface" to "drawers", "text" to "words and lines",
            "accent" to "active", "labels" to "quiet words", "selection" to "selected", "link" to "links")
        for ((k, _) in Ui.theme.colors()) out.add(ColourRow(page, names[k] ?: k, { Ui.theme.colors().first { it.first == k }.second }, seeThrough = true, used = false) { v -> put(Ui.theme.with(k, v)) })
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
        out.add(Living(c, { Fonts.version }, ::typefaces))
        out.add(SwitchRow(c, "lowercase", "the interface's own words", { Ui.theme.lowercase }) { put(Ui.theme.copy(lowercase = it)) })
        return out
    }

    /** What Hone's own words are set in, and the fonts you brought in. */
    private fun typefaces(): List<View> {
        fun key(id: String, name: String) = WordKey(c, name, "typeface: $name", { Ui.theme.font == id }) { put(Ui.theme.copy(font = id)) }
        val yours = Fonts.all
        return listOf(Parts.heading(c, "typeface"), Parts.note(c, "What Hone's own words are set in. For the words you type, it is in text, typed words."),
            Parts.keys(c, Theme.FONTS.map { key(it, it) } + yours.map { key(it.id, it.name).exactly() }),
            Parts.heading(c, "your fonts"), Parts.note(c, "Files that end in .ttf or .otf, or the .zip a font came in. Out of a .zip comes the regular weight of each font in it.")) +
            yours.map { f -> Parts.column(c, Parts.words(c, f.name, 24f).apply { Fonts.typeface(f.id)?.let { typeface = it } },
                Parts.keys(c, listOf(Sure(c, "take out", "take out ${f.name}") { page.removeFont(f.id) }))) } +
            Parts.keys(c, listOf(WordKey(c, "add a font") { page.chooseFonts() }))
    }

    private fun machine() = WikiKeys(page, changed).parts() + listOf(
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
                if (on("timing-log")) { page.markSlow(); page.host.say("Marked in the timing log.") } else page.host.needs(Spot.named("keep a timing log"), "The timing log is off, so there is nothing to mark.") },
            Sure(c, "delete logs", "delete the timing logs") { page.clearTimingLogs(); page.host.say("The timing logs are deleted.") })),
        Parts.heading(c, "the recogniser"), Parts.note(c, "Google's other models, for gestures, shapes, drawings and emoji. Nothing else in Hone uses them."),
        Parts.keys(c, listOf(WordKey(c, "try it", "try the recogniser on a drawing") { trying() })),
    )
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
