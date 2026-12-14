package dev.voidfemme.ink

import org.json.JSONArray
import org.json.JSONObject

/**
 * Plain JSON for strokes, using Android's built-in org.json (no extra dependency).
 * Points are stored as flat arrays [x, y, pressure, tilt, orientation, t] to stay compact,
 * with t relative to the stroke's first point.
 *
 * Readable by anything (Python, a desktop tool, the regularizer's training scripts).
 */
object InkJson {
    const val VERSION = 1

    fun encode(strokes: List<InkStroke>): String {
        val arr = JSONArray()
        for (s in strokes) {
            val t0 = s.points.firstOrNull()?.timeMs ?: 0L
            val pts = JSONArray()
            for (p in s.points) {
                pts.put(JSONArray().apply {
                    put(p.x.toDouble()); put(p.y.toDouble()); put(p.pressure.toDouble())
                    put(p.tilt.toDouble()); put(p.orientation.toDouble()); put(p.timeMs - t0)
                })
            }
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("color", s.color)
                put("width", s.width.toDouble())
                put("t0", t0)
                put("tags", JSONObject(s.tags))
                put("points", pts)
            })
        }
        return JSONObject().put("version", VERSION).put("strokes", arr).toString()
    }

    fun decode(json: String): List<InkStroke> {
        val root = JSONObject(json)
        val arr = root.getJSONArray("strokes")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val t0 = o.optLong("t0")
            val pts = o.getJSONArray("points")
            val points = (0 until pts.length()).map { j ->
                val p = pts.getJSONArray(j)
                InkPoint(
                    p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getDouble(2).toFloat(),
                    p.getDouble(3).toFloat(), p.getDouble(4).toFloat(), t0 + p.getLong(5),
                )
            }
            val tagsObj = o.optJSONObject("tags")
            val tags = tagsObj?.keys()?.asSequence()?.associateWith { tagsObj.getString(it) } ?: emptyMap()
            InkStroke(points, o.getInt("color"), o.getDouble("width").toFloat(), o.getLong("id"), tags)
        }
    }
}
