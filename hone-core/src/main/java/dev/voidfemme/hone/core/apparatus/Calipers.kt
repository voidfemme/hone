package dev.voidfemme.hone.core.apparatus

import java.util.Locale

/** Units the calipers read and take a typed width in. [mm]: millimetres in one, null for screen pixels. */
enum class LengthUnit(val label: String, val mm: Double?) {
    PX("px", null), MM("mm", 1.0), CM("cm", 10.0), IN("in", 25.4);
}

/**
 * The calipers' reading and the widths typed for them. Lengths come in screen pixels; [mmPerPx]
 * says how long a pixel is: on paper (page layout), the paper's own millimetres; otherwise the
 * screen's real size.
 */
object Calipers {
    data class Length(val value: Double, val unit: LengthUnit)

    private val number = Regex("""^\s*(\d+(?:[.,]\d*)?|[.,]\d+)\s*([a-zA-Z"”″']*)\s*$""")

    /** "5 cm", "50mm", "2in", "2\"", "300 px", or a bare number in [default]. Null if it isn't a length. */
    fun parse(text: String, default: LengthUnit): Length? {
        val m = number.find(text) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val unit = when (m.groupValues[2].lowercase(Locale.ROOT)) {
            "" -> default
            "px", "pixel", "pixels" -> LengthUnit.PX
            "mm" -> LengthUnit.MM
            "cm" -> LengthUnit.CM
            "in", "inch", "inches", "\"", "”", "″" -> LengthUnit.IN
            else -> return null
        }
        return if (v > 0.0) Length(v, unit) else null
    }

    fun toPx(l: Length, mmPerPx: Double): Double = l.unit.mm?.let { l.value * it / mmPerPx } ?: l.value

    fun fromPx(px: Double, unit: LengthUnit, mmPerPx: Double): Double = unit.mm?.let { px * mmPerPx / it } ?: px

    /** One length in one unit: "412 px", "10.9 cm", "4.29 in", "109 mm". */
    fun format(px: Double, unit: LengthUnit, mmPerPx: Double): String {
        val v = fromPx(px, unit, mmPerPx)
        return when (unit) {
            LengthUnit.PX, LengthUnit.MM -> String.format(Locale.ROOT, "%.0f %s", v, unit.label)
            LengthUnit.CM -> String.format(Locale.ROOT, "%.1f %s", v, unit.label)
            LengthUnit.IN -> String.format(Locale.ROOT, "%.2f %s", v, unit.label)
        }
    }

    /** The calipers' reading on the document: "412 px · 10.9 cm · 4.29 in". */
    fun reading(px: Double, mmPerPx: Double): String =
        listOf(LengthUnit.PX, LengthUnit.CM, LengthUnit.IN).joinToString(" · ") { format(px, it, mmPerPx) }
}
