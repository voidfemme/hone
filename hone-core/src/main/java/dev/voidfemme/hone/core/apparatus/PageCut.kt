package dev.voidfemme.hone.core.apparatus

/** Cuts a line to the page. */
object PageCut {
    /**
     * The parts of the line through [pts] inside the box, each cut exactly at the edge. A part with
     * more than [piece] points is split into several, each starting at the point the last one ended on.
     */
    fun cut(pts: List<Vec2>, left: Float, top: Float, right: Float, bottom: Float, piece: Int): List<List<Vec2>> {
        val out = ArrayList<ArrayList<Vec2>>()
        var part: ArrayList<Vec2>? = null
        fun add(p: Vec2) {
            val on = part ?: ArrayList<Vec2>().also { part = it; out += it }
            if (on.isNotEmpty() && on.last() == p) return
            on += p
            if (on.size >= piece) part = arrayListOf(p).also { out += it }
        }
        for (k in 1 until pts.size) {
            val a = pts[k - 1]; val b = pts[k]
            // how much of a to b is inside: from t0 to t1 of the way along
            var t0 = 0f; var t1 = 1f; var inside = true
            fun side(d: Float, room: Float) {
                // d: how fast it heads out over this edge, room: how far inside it a is
                if (d == 0f) { if (room < 0f) inside = false; return }
                val t = room / d
                if (d > 0f) t1 = minOf(t1, t) else t0 = maxOf(t0, t)
            }
            val d = b - a
            side(-d.x, a.x - left); side(d.x, right - a.x); side(-d.y, a.y - top); side(d.y, bottom - a.y)
            if (!inside || t0 > t1) { part = null; continue }
            if (t0 > 0f) part = null
            add(if (t0 > 0f) a.lerp(b, t0) else a)
            add(if (t1 < 1f) a.lerp(b, t1) else b)
            if (t1 < 1f) part = null
        }
        return out.filter { it.size >= 2 }
    }
}
