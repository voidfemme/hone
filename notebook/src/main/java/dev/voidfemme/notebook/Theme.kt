package dev.voidfemme.notebook

import dev.voidfemme.hand.Conf
import dev.voidfemme.hand.HexColor
import java.io.File
import java.util.Locale

/**
 * Every colour the app uses, plus the paper texture. Colours are ARGB ints, written
 * as #RRGGBBAA in theme.conf (alpha last).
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
    /** Toolbars. */
    val chrome: Int,
    /** Panels and cards floating over the page (translucent by default). */
    val surface: Int,
    val text: Int,
    /** Active buttons, slider tracks. */
    val accent: Int,
    /** Recognized words shown over your ink. */
    val labels: Int,
    val selection: Int,
    /** Paper texture: 0 off, 1 strongest. */
    val paper: Double = 0.55,
    /** Paper grain size: 0.5 fine .. 3 coarse. */
    val grain: Double = 1.0,
    /** Corner rounding of buttons and panels, dp. */
    val radius: Double = 18.0,
) {
    /** A stronger version of the accent, for slider thumbs and section titles. */
    val strong: Int get() = HexColor.mix(HexColor.withAlpha(accent, 255), HexColor.withAlpha(text, 255), if (dark) 0.25 else 0.45)
    val muted: Int get() = HexColor.withAlpha(text, 0xa0)

    /** The colours by their theme.conf keys, in the order shown in settings. */
    fun colors(): List<Pair<String, Int>> = listOf(
        "page" to page, "ink" to ink, "doodle" to doodleInk, "chrome" to chrome, "surface" to surface,
        "text" to text, "accent" to accent, "labels" to labels, "selection" to selection,
    )

    fun with(key: String, c: Int): Theme = when (key) {
        "page" -> copy(page = c); "ink" -> copy(ink = c); "doodle" -> copy(doodleInk = c)
        "chrome" -> copy(chrome = c); "surface" -> copy(surface = c); "text" -> copy(text = c)
        "accent" -> copy(accent = c); "labels" -> copy(labels = c); "selection" -> copy(selection = c)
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
            ),
        header = listOf(
            "Handwriting notebook theme. Colours are #RRGGBBAA (alpha last) or #RRGGBB.",
            "Change seed or mode and leave the rest out to regenerate the palette from it.",
            "paper = texture strength 0..1, grain = 0.5 (fine) .. 3 (coarse), radius = corner rounding in dp.",
        ),
    )

    companion object {
        /** A whole palette from one colour, light or dark. Keeps [keep]'s paper, grain and radius. */
        fun fromSeed(seed: Int, dark: Boolean, keep: Theme? = null): Theme {
            val (h, s0, _) = HexColor.toHsl(seed)
            val s = s0.coerceIn(0.0, 1.0)
            fun c(sat: Double, l: Double, a: Int = 255) = HexColor.fromHsl(h, sat, l, a)
            val t = if (!dark) Theme(
                seed = seed, dark = false,
                page = c(s * 0.35, 0.955), ink = c(0.25, 0.12), doodleInk = c(minOf(s, 0.65), 0.38),
                chrome = c(s * 0.25, 0.975), surface = c(s * 0.25, 0.985, 0xe8), text = c(0.18, 0.14),
                accent = c(minOf(s, 0.75), 0.86), labels = c(0.15, 0.48), selection = c(0.8, 0.55, 0x40),
            ) else Theme(
                seed = seed, dark = true,
                page = c(s * 0.25, 0.115), ink = c(0.25, 0.90), doodleInk = c(minOf(s, 0.75), 0.74),
                chrome = c(s * 0.25, 0.085), surface = c(s * 0.25, 0.14, 0xe8), text = c(0.15, 0.91),
                accent = c(minOf(s, 0.55), 0.32), labels = c(0.15, 0.64), selection = c(0.8, 0.66, 0x50),
            )
            return if (keep == null) t else t.copy(paper = keep.paper, grain = keep.grain, radius = keep.radius)
        }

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

        val presets: List<Pair<String, Theme>> = listOf(
            "Monokai" to MONOKAI,
            "Bubblegum" to BUBBLEGUM,
            "Paper" to fromSeed(0xffb08a4a.toInt(), false),
            "Mist" to fromSeed(0xff5b7bd6.toInt(), false),
            "Night" to fromSeed(0xff5b7bd6.toInt(), true),
            "Violet" to fromSeed(0xff9a6bd8.toInt(), true),
        )

        val DEFAULT = MONOKAI

        /**
         * Reads theme.conf text. Seed and mode build the base palette; any colour or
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
            return t
        }

        fun file(filesDir: File) = File(filesDir, "theme.conf")

        fun load(filesDir: File): Theme {
            val f = file(filesDir)
            return if (f.exists()) runCatching { fromConf(f.readText()) }.getOrDefault(DEFAULT) else DEFAULT
        }

        fun save(filesDir: File, t: Theme) = file(filesDir).writeText(t.toConf())
    }
}
