package dev.voidfemme.hone.core

/**
 * Colours as hex text, alpha last like CSS and Hyprland: #RRGGBBAA.
 * Also takes #RGB, #RGBA and #RRGGBB (opaque), with or without the #.
 * Colours come back as Android's packed ARGB ints.
 */
object HexColor {

    fun parse(text: String): Int? {
        val h = text.trim().removePrefix("#")
        if (h.isEmpty() || h.any { it.digitToIntOrNull(16) == null }) return null
        val full = when (h.length) {
            3 -> h.map { "$it$it" }.joinToString("") + "ff"
            4 -> h.map { "$it$it" }.joinToString("")
            6 -> h + "ff"
            8 -> h
            else -> return null
        }
        val v = full.toLong(16)
        val r = (v shr 24) and 0xff
        val g = (v shr 16) and 0xff
        val b = (v shr 8) and 0xff
        val a = v and 0xff
        return ((a shl 24) or (r shl 16) or (g shl 8) or b).toInt()
    }

    /** #RRGGBB when fully opaque, otherwise #RRGGBBAA. */
    fun format(argb: Int): String {
        val a = (argb ushr 24) and 0xff
        val rgb = String.format("#%02x%02x%02x", (argb shr 16) and 0xff, (argb shr 8) and 0xff, argb and 0xff)
        return if (a == 0xff) rgb else rgb + String.format("%02x", a)
    }

    fun alpha(argb: Int) = (argb ushr 24) and 0xff

    /** Perceived brightness 0..1, for choosing readable text on a colour. */
    fun luminance(argb: Int): Double {
        val r = ((argb shr 16) and 0xff) / 255.0
        val g = ((argb shr 8) and 0xff) / 255.0
        val b = (argb and 0xff) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** [argb] with its alpha replaced. */
    fun withAlpha(argb: Int, a: Int) = (argb and 0x00ffffff) or (a.coerceIn(0, 255) shl 24)

    /** Straight blend of two colours (alpha included), t = 0 gives [a]. */
    fun mix(a: Int, b: Int, t: Double): Int {
        fun ch(shift: Int) = ((((a ushr shift) and 0xff) * (1 - t) + ((b ushr shift) and 0xff) * t).toInt().coerceIn(0, 255)) shl shift
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    /** Hue 0..360, saturation and lightness 0..1. */
    fun toHsl(argb: Int): Triple<Double, Double, Double> {
        val r = ((argb shr 16) and 0xff) / 255.0
        val g = ((argb shr 8) and 0xff) / 255.0
        val b = (argb and 0xff) / 255.0
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
        val l = (mx + mn) / 2
        if (mx - mn < 1e-9) return Triple(0.0, 0.0, l)
        val d = mx - mn
        val s = if (l > 0.5) d / (2 - mx - mn) else d / (mx + mn)
        val h = when (mx) {
            r -> ((g - b) / d + (if (g < b) 6 else 0))
            g -> ((b - r) / d + 2)
            else -> ((r - g) / d + 4)
        } * 60
        return Triple(h, s, l)
    }

    fun fromHsl(h: Double, s: Double, l: Double, alpha: Int = 255): Int {
        val ss = s.coerceIn(0.0, 1.0); val ll = l.coerceIn(0.0, 1.0)
        val c = (1 - kotlin.math.abs(2 * ll - 1)) * ss
        val hh = ((h % 360) + 360) % 360 / 60
        val x = c * (1 - kotlin.math.abs(hh % 2 - 1))
        val (r1, g1, b1) = when (hh.toInt()) {
            0 -> Triple(c, x, 0.0); 1 -> Triple(x, c, 0.0); 2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c); 4 -> Triple(x, 0.0, c); else -> Triple(c, 0.0, x)
        }
        val m = ll - c / 2
        fun ch(v: Double) = ((v + m) * 255).toInt().coerceIn(0, 255)
        return (alpha.coerceIn(0, 255) shl 24) or (ch(r1) shl 16) or (ch(g1) shl 8) or ch(b1)
    }
}
