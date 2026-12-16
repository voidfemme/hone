package dev.voidfemme.hone

import dev.voidfemme.hone.core.Conf
import dev.voidfemme.hone.core.HexColor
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
            "Hone theme. Colours are #RRGGBBAA (alpha last) or #RRGGBB.",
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

        /**
         * Hone: cream paper, near-black ink, one signal red. Square corners. The red marks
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

        /** Hone at night: the same parts, lamp-lit. */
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
            "Hone" to HONE,
            "Hone Night" to HONE_NIGHT,
            "Monokai" to MONOKAI,
            "Bubblegum" to BUBBLEGUM,
            "Paper" to fromSeed(0xffb08a4a.toInt(), false),
            "Mist" to fromSeed(0xff5b7bd6.toInt(), false),
            "Night" to fromSeed(0xff5b7bd6.toInt(), true),
            "Violet" to fromSeed(0xff9a6bd8.toInt(), true),
        )

        val DEFAULT = HONE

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
            moveToHone(filesDir)
            return if (f.exists()) runCatching { fromConf(f.readText()) }.getOrDefault(DEFAULT) else DEFAULT
        }

        /**
         * Once, when the redesign arrives: the theme you had is kept as
         * theme.conf.before-hone and Hone takes its place. Your old theme is a preset
         * tap away in Settings, or copy that file back over theme.conf.
         */
        private fun moveToHone(filesDir: File) {
            val mark = File(filesDir, "theme.hone")
            if (mark.exists()) return
            runCatching {
                val f = file(filesDir)
                if (f.exists()) f.copyTo(File(filesDir, "theme.conf.before-hone"), overwrite = true)
                save(filesDir, HONE)
                mark.writeText("Switched to the Hone theme once. Delete this file to switch again.\n")
            }
        }

        fun save(filesDir: File, t: Theme) = file(filesDir).writeText(t.toConf())
    }
}
