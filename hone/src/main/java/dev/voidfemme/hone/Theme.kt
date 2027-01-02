package dev.voidfemme.hone

import dev.voidfemme.hone.core.Conf
import dev.voidfemme.hone.core.HexColor
import java.io.File
import java.util.Locale

/**
 * Every colour the app uses, plus the paper texture. Colours are ARGB ints, written
 * as #RRGGBBAA in theme text (alpha last).
 *
 * Start from a seed colour and light or dark (the whole palette is generated from
 * it, Material You style), then override any single colour you like.
 */
data class Theme(
    val seed: Int,
    val dark: Boolean,
    /** The page behind your writing. */
    val page: Int,
    val ink: Int,
    val doodleInk: Int,
    /** A surface beside the page. */
    val chrome: Int,
    /** A surface over the page. */
    val surface: Int,
    val text: Int,
    /** What is active. */
    val accent: Int,
    /** Recognized words shown over your ink. */
    val labels: Int,
    val selection: Int,
    /** Paper texture: 0 off, 1 strongest. */
    val paper: Double = 0.55,
    /** Paper grain size: 0.5 fine .. 3 coarse. */
    val grain: Double = 1.0,
    /** Corner rounding, dp. */
    val radius: Double = 18.0,
    /** Links in your documents: a way to somewhere else. */
    val link: Int = 0xff1e4fa3.toInt(),
    /** The weight of structural lines (frames, rules), dp. Heavy lines are twice this. */
    val rule: Double = 1.0,
    /** The interface's typeface: "jost" (geometric, bundled), "system", or the id of a font of yours ([Fonts]). */
    val font: String = "system",
    /** Labels in lowercase (kleinschreibung). */
    val lowercase: Boolean = false,
) {
    /**
     * A stronger version of the accent. An opaque
     * accent is already at full strength, so it is used as it is.
     */
    val strong: Int get() = if (accent ushr 24 == 0xff) accent
        else HexColor.mix(HexColor.withAlpha(accent, 255), HexColor.withAlpha(text, 255), if (dark) 0.25 else 0.45)
    val muted: Int get() = HexColor.withAlpha(text, 0xa0)
    /** The accent as a solid field (what is active, the apparatus's pivot). */
    val signal: Int get() = HexColor.withAlpha(strong, 0xff)
    /** What reads on a [signal] field: the page or the text colour, whichever contrasts more. */
    val onSignal: Int get() = if (contrast(signal, page) >= contrast(signal, text)) HexColor.withAlpha(page, 0xff) else HexColor.withAlpha(text, 0xff)

    /** What a drawer or a blade is painted in, as it is seen. */
    val drawer: Int get() = HexColor.withAlpha(HexColor.mix(HexColor.withAlpha(page, 0xff), HexColor.withAlpha(surface, 0xff), HexColor.alpha(surface) / 255.0), 0xff)

    /**
     * The outline a field of colour [c] needs to be seen in a drawer, or null when it stands out by itself.
     * 3 to 1 is what the web's accessibility rules (WCAG 1.4.11) ask of a shape against what is round it.
     */
    fun edgeFor(c: Int): Int? {
        val on = drawer
        if (contrast(HexColor.withAlpha(HexColor.mix(on, HexColor.withAlpha(c, 0xff), HexColor.alpha(c) / 255.0), 0xff), on) >= SEEN) return null
        val own = HexColor.withAlpha(text, 0xff)
        // a theme whose own words are faint: black or white, whichever is further from the drawer
        return if (contrast(own, on) >= SEEN) own else listOf(0xff000000.toInt(), -1).maxBy { contrast(it, on) }
    }

    /** A ring round colour [c]: the words' colour, or the page's when that would be lost against it. */
    fun ringFor(c: Int): Int = HexColor.withAlpha(if (contrast(text, c) >= SEEN || contrast(text, c) >= contrast(page, c)) text else page, 0xff)

    /** In the font of yours the interface is set in now, if it is in one: another theme's colours don't take it off. */
    fun inYourFont(): Theme = if (Fonts.has(Ui.theme.font)) copy(font = Ui.theme.font) else this

    /** The colours by their keys. */
    fun colors(): List<Pair<String, Int>> = listOf(
        "page" to page, "ink" to ink, "doodle" to doodleInk, "chrome" to chrome, "surface" to surface,
        "text" to text, "accent" to accent, "labels" to labels, "selection" to selection, "link" to link,
    )

    /** The colour called [name] in the theme, for ink that takes it ([dev.voidfemme.hone.core.Tags.TINT]). */
    fun tint(name: String): Int? = colors().firstOrNull { it.first == name }?.second?.let { HexColor.withAlpha(HexColor.mix(HexColor.withAlpha(page, 0xff), HexColor.withAlpha(it, 0xff), HexColor.alpha(it) / 255.0), 0xff) }

    fun with(key: String, c: Int): Theme = when (key) {
        "page" -> copy(page = c); "ink" -> copy(ink = c); "doodle" -> copy(doodleInk = c)
        "chrome" -> copy(chrome = c); "surface" -> copy(surface = c); "text" -> copy(text = c)
        "accent" -> copy(accent = c); "labels" -> copy(labels = c); "selection" -> copy(selection = c)
        "link" -> copy(link = c)
        "seed" -> fromSeed(c, dark, this)
        else -> this
    }

    fun toConf(): String = Conf.format(
        listOf("seed" to HexColor.format(seed), "mode" to if (dark) "dark" else "light") +
            colors().map { (k, v) -> k to HexColor.format(v) } +
            listOf(
                "paper" to String.format(Locale.ROOT, "%.2f", paper),
                "grain" to String.format(Locale.ROOT, "%.2f", grain),
                "radius" to String.format(Locale.ROOT, "%.0f", radius),
                "rule" to String.format(Locale.ROOT, "%.1f", rule),
                "font" to font,
                "lowercase" to if (lowercase) "yes" else "no",
            ),
        header = listOf(
            "Hone theme. Colours are #RRGGBBAA (alpha last) or #RRGGBB.",
            "paper = texture strength 0..1, grain = 0.5 (fine) .. 3 (coarse), radius = corner rounding in dp.",
            "rule = line weight in dp, font = jost, system or one you added to Hone, lowercase = yes or no.",
        ),
    )

    companion object {
        /** A whole palette from one colour, light or dark. Keeps [keep]'s paper, grain, radius, rule and type. */
        fun fromSeed(seed: Int, dark: Boolean, keep: Theme? = null): Theme {
            val (h, s0, _) = HexColor.toHsl(seed)
            val s = s0.coerceIn(0.0, 1.0)
            fun c(sat: Double, l: Double, a: Int = 255) = HexColor.fromHsl(h, sat, l, a)
            val t = if (!dark) Theme(
                seed = seed, dark = false,
                page = c(s * 0.35, 0.955), ink = c(0.25, 0.12), doodleInk = c(minOf(s, 0.65), 0.38),
                chrome = c(s * 0.25, 0.975), surface = c(s * 0.25, 0.985, 0xe8), text = c(0.18, 0.14),
                accent = c(minOf(s, 0.75), 0.86), labels = c(0.15, 0.48), selection = c(0.8, 0.55, 0x40),
                link = HexColor.fromHsl(218.0, 0.6, 0.38, 255),
            ) else Theme(
                seed = seed, dark = true,
                page = c(s * 0.25, 0.115), ink = c(0.25, 0.90), doodleInk = c(minOf(s, 0.75), 0.74),
                chrome = c(s * 0.25, 0.085), surface = c(s * 0.25, 0.14, 0xe8), text = c(0.15, 0.91),
                accent = c(minOf(s, 0.55), 0.32), labels = c(0.15, 0.64), selection = c(0.8, 0.66, 0x50),
                link = HexColor.fromHsl(214.0, 0.7, 0.68, 255),
            )
            return if (keep == null) t else t.copy(paper = keep.paper, grain = keep.grain, radius = keep.radius,
                rule = keep.rule, font = keep.font, lowercase = keep.lowercase)
        }

        /**
         * Cream paper, near-black ink, one signal red. Square corners. The red marks
         * what is active or yours to act on; it is never the only sign of anything.
         */
        val HONE = Theme(
            seed = 0xffb8382a.toInt(), dark = false,
            page = 0xfff3eee3.toInt(),        // #f3eee3 paper
            ink = 0xff1b1a17.toInt(),         // #1b1a17
            doodleInk = 0xffb8382a.toInt(),   // #b8382a signal red
            chrome = 0xffe9e2d3.toInt(),      // #e9e2d3
            surface = 0xecf7f3ea.toInt(),     // #f7f3eaec
            text = 0xff1b1a17.toInt(),        // #1b1a17
            accent = 0x55b8382a,              // #b8382a55
            labels = 0xff6b655a.toInt(),      // #6b655a graphite
            selection = 0x501f5f6b,           // #1f5f6b50 teal
            paper = 0.4,
            radius = 2.0,
        )

        /** The same at night, lamp-lit. */
        val HONE_NIGHT = Theme(
            seed = 0xffe0604f.toInt(), dark = true,
            page = 0xff1a1917.toInt(),        // #1a1917
            ink = 0xffece6da.toInt(),         // #ece6da
            doodleInk = 0xffe0604f.toInt(),   // #e0604f
            chrome = 0xff121110.toInt(),      // #121110
            surface = 0xe8262420.toInt(),     // #262420e8
            text = 0xffece6da.toInt(),        // #ece6da
            accent = 0x66e0604f,              // #e0604f66
            labels = 0xff9c9586.toInt(),      // #9c9586
            selection = 0x5052a3b0,           // #52a3b050
            link = 0xff7fa8e8.toInt(),
            paper = 0.3,
            radius = 2.0,
        )

        /** Monokai: the classic editor palette, on paper. */
        val MONOKAI = Theme(
            seed = 0xfff92672.toInt(), dark = true,
            page = 0xff272822.toInt(),        // #272822
            ink = 0xfff8f8f2.toInt(),         // #f8f8f2
            doodleInk = 0xff66d9ef.toInt(),   // #66d9ef cyan
            chrome = 0xff1e1f1c.toInt(),      // #1e1f1c
            surface = 0xe83e3d32.toInt(),     // #3e3d32e8, the line-highlight colour
            text = 0xfff8f8f2.toInt(),        // #f8f8f2
            accent = 0x66f92672,              // #f9267266 pink
            labels = 0xffa59f85.toInt(),      // #a59f85, comment grey lifted a little
            selection = 0x50ae81ff,           // #ae81ff50 purple
            link = 0xff66d9ef.toInt(),
            paper = 0.35,
        )

        /** Bubblegum: petal pink paper, plum ink, hot pink doodles, everything a little rounder. */
        val BUBBLEGUM = Theme(
            seed = 0xffff4fa3.toInt(), dark = false,
            page = 0xfffff0f6.toInt(),        // #fff0f6 petal
            ink = 0xff5a1846.toInt(),         // #5a1846 plum
            doodleInk = 0xffff4fa3.toInt(),   // #ff4fa3 hot pink
            chrome = 0xffffe3f0.toInt(),      // #ffe3f0
            surface = 0xecfff7fb.toInt(),     // #fff7fbec
            text = 0xff4a1238.toInt(),        // #4a1238
            accent = 0xffffb8dc.toInt(),      // #ffb8dc candy
            labels = 0xffc2649a.toInt(),      // #c2649a
            selection = 0x50ff7ac6,           // #ff7ac650
            paper = 0.45,
            radius = 24.0,
        )

        /**
         * Bauhaus: printed matter from Dessau. Off-white ground, black for structure and
         * writing, and the primaries each doing one job: red is what's active, blue is a
         * way to somewhere else, yellow is what you've marked. Flat, square, no texture,
         * lowercase Jost (a Futura revival).
         */
        val BAUHAUS = Theme(
            seed = 0xffd4281c.toInt(), dark = false,
            page = 0xfff3f0e7.toInt(),        // #f3f0e7 ground
            ink = 0xff141414.toInt(),         // #141414
            doodleInk = 0xff141414.toInt(),   // drawings in the same black (pick a colour per drawing)
            chrome = 0xfff3f0e7.toInt(),      // the same sheet as the page
            surface = 0xfffaf8f2.toInt(),     // #faf8f2 opaque
            text = 0xff141414.toInt(),        // #141414
            accent = 0xffd4281c.toInt(),      // #d4281c red: active
            labels = 0xff6e6a60.toInt(),      // #6e6a60
            selection = 0x73f5c518,           // #f5c51873 yellow: marked
            link = 0xff1e4fa3.toInt(),        // #1e4fa3 blue: elsewhere
            paper = 0.0,
            radius = 0.0,
            rule = 2.0,
            font = "jost",
            lowercase = true,
        )

        /** Bauhaus at night: the same print, inverted onto black. */
        val BAUHAUS_NIGHT = BAUHAUS.copy(
            seed = 0xffe8412f.toInt(), dark = true,
            page = 0xff121212.toInt(),
            ink = 0xffeeeae0.toInt(),
            doodleInk = 0xffeeeae0.toInt(),
            chrome = 0xff121212.toInt(),
            surface = 0xff1c1c1b.toInt(),
            text = 0xffeeeae0.toInt(),
            accent = 0xffe8412f.toInt(),
            labels = 0xff9a958a.toInt(),
            selection = 0x66f5c518,
            link = 0xff6f9be8.toInt(),
        )

        val presets: List<Pair<String, Theme>> = listOf(
            "Bauhaus" to BAUHAUS,
            "Bauhaus Night" to BAUHAUS_NIGHT,
            "Hone" to HONE,
            "Hone Night" to HONE_NIGHT,
            "Monokai" to MONOKAI,
            "Bubblegum" to BUBBLEGUM,
            "Paper" to fromSeed(0xffb08a4a.toInt(), false),
            "Mist" to fromSeed(0xff5b7bd6.toInt(), false),
            "Night" to fromSeed(0xff5b7bd6.toInt(), true),
            "Violet" to fromSeed(0xff9a6bd8.toInt(), true),
        )

        val DEFAULT = BAUHAUS
        private const val SEEN = 3.0

        /** WCAG-style contrast ratio between two colours (alpha ignored). */
        fun contrast(a: Int, b: Int): Double {
            fun lum(c: Int): Double {
                fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
                return 0.2126 * ch((c shr 16) and 0xff) + 0.7152 * ch((c shr 8) and 0xff) + 0.0722 * ch(c and 0xff)
            }
            val la = lum(a); val lb = lum(b)
            return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
        }

        /**
         * Reads theme text text. Seed and mode build the base palette; any colour or
         * number given overrides it; anything missing or unreadable keeps [base]'s.
         */
        fun fromConf(text: String, base: Theme = DEFAULT): Theme {
            val c = Conf.parse(text)
            val seed = c["seed"]?.let { HexColor.parse(it) } ?: base.seed
            val dark = when (c["mode"]?.lowercase()) { "dark" -> true; "light" -> false; else -> base.dark }
            var t = if (seed != base.seed || dark != base.dark) fromSeed(seed, dark, base) else base
            for ((k, _) in t.colors()) c[k]?.let { HexColor.parse(it) }?.let { t = t.with(k, it) }
            c["paper"]?.toDoubleOrNull()?.let { t = t.copy(paper = it.coerceIn(0.0, 1.0)) }
            c["grain"]?.toDoubleOrNull()?.let { t = t.copy(grain = it.coerceIn(0.5, 3.0)) }
            c["radius"]?.toDoubleOrNull()?.let { t = t.copy(radius = it.coerceIn(0.0, 32.0)) }
            c["rule"]?.toDoubleOrNull()?.let { t = t.copy(rule = it.coerceIn(0.5, 6.0)) }
            c["font"]?.lowercase()?.let { if (it in FONTS || Fonts.isId(it)) t = t.copy(font = it) }
            when (c["lowercase"]?.lowercase()) { "yes", "true", "on" -> t = t.copy(lowercase = true); "no", "false", "off" -> t = t.copy(lowercase = false) }
            return t
        }

        fun file(filesDir: File) = File(filesDir, "theme.txt")

        /** The interface typefaces every Hone has. */
        val FONTS = listOf("jost", "system")

        fun load(filesDir: File): Theme {
            val f = file(filesDir)
            return if (f.exists()) runCatching { fromConf(f.readText()) }.getOrDefault(DEFAULT) else DEFAULT
        }

        fun save(filesDir: File, t: Theme) = dev.voidfemme.hone.core.SafeFile.write(file(filesDir), t.toConf())
    }
}
