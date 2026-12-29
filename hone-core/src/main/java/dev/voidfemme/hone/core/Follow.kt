package dev.voidfemme.hone.core

/** What a live drawing follows ([bind]) and what that does to it ([how]). [about] is in the drawing's own ink's coordinates. */
data class Follow(val bind: Binding, val how: How, val about: Vec? = null) {
    enum class How { TURN, STRETCH, FILL, FRAME }

    fun write(): String = listOf(how.name, about?.let { "${it.x},${it.y}" }.orEmpty(), bind.encode()).joinToString("|")

    companion object {
        fun read(s: String?): Follow? {
            val p = s?.split("|", limit = 3)?.takeIf { it.size == 3 } ?: return null
            val at = p[1].split(",").mapNotNull { it.toDoubleOrNull() }
            return Follow(Binding.parse(p[2]), How.entries.firstOrNull { it.name == p[0] } ?: return null, if (at.size == 2) Vec(at[0], at[1]) else null)
        }
    }
}
