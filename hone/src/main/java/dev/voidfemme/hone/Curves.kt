package dev.voidfemme.hone

import dev.voidfemme.ink.InkStroke
import dev.voidfemme.hone.core.Loci
import dev.voidfemme.hone.core.Locus
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.StringRails
import dev.voidfemme.hone.core.apparatus.Track
import dev.voidfemme.hone.core.apparatus.Tracks
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.Way

/** The lines on the page as rails for the pivots: drawings in ink, construction lines, the curves chains are about to draw ([lines]), and the ellipses of strings ([ovals]). */
class Curves(private val page: HonePage) : Tracks {
    private val chain get() = page.pivots.chain
    var lines = false
    var ovals = false
    private val strings by lazy { StringRails(chain) { idOf("string $it") } }
    override fun loop(lead: Int): Track? = if (ovals) strings.track(lead) else null
    override fun lead(id: Int): Int? = keys[id]?.takeIf { it.startsWith("string ") }?.substringAfter(' ')?.toInt()
    private val ids = HashMap<String, Int>()
    private val keys = HashMap<Int, String>()
    private class Made(val of: Any, val scale: Float, val way: Way)
    private val made = HashMap<String, Made>()

    private fun idOf(key: String) = ids.getOrPut(key) { (PivotChain.HOST - 1 - ids.size).also { keys[it] = key } }
    /** The way of [key], worked out again only when what it comes from is another. */
    private fun way(key: String, of: Any, scale: Float, points: () -> List<Vec2>): Way =
        made[key]?.takeIf { (it.of === of || it.of == of) && it.scale == scale }?.way ?: Way(points()).also { made[key] = Made(of, scale, it) }

    private fun ink(s: InkStroke, at: Vec2, d: Float): Track { val key = "ink ${s.id}"; return Track(idOf(key), way(key, s.points, d) { s.points.map { Vec2(it.x.toFloat() / d, it.y.toFloat() / d) } }, at, false) }
    private fun chainCurve(lead: Int): Track? {
        val p = chain.byId(lead) ?: return null; val key = "chain $lead"
        val l: Locus.Chain = Loci.chain(chain, p) ?: return null
        // the same curve elsewhere on the page is the same way
        return Track(idOf(key), way(key, l.arms to l.turns, 1f) { l.copy(c = Vec2.Zero).points(Way.GAP) }, l.c, false)
    }

    override fun track(id: Int): Track? {
        val (kind, n) = (keys[id] ?: return null).split(' '); val d = page.inkDensity
        if (kind == "string") return loop(n.toInt())
        if (!lines) return null
        return when (kind) {
            "ink" -> page.drawnStrokes()[n.toLong()]?.let { ink(it, page.inkCorner(), d) }
            "kept" -> page.keptLines()[n.toLong()]?.let { kept(n.toLong(), it) }
            else -> chainCurve(n.toInt())
        }
    }
    private fun kept(id: Long, l: Locus): Track { val key = "kept $id"; return Track(idOf(key), way(key, l, 1f) { l.points(Way.GAP) }, page.inkCorner(), true) }

    override fun near(at: Vec2, reach: Float): List<Track> {
        val d = page.density; val o = page.inkCorner(); val p = (at - o) * d; val r = reach * d
        val out = ArrayList<Track>()
        if (ovals) out += strings.near(at, reach)
        if (!lines) return out
        for (s in page.drawnStrokes().values) if (s.extent.let { e -> p.x >= e[0] - r && p.x <= e[2] + r && p.y >= e[1] - r && p.y <= e[3] + r }) out += ink(s, o, d)
        for ((id, l) in page.keptLines()) out += kept(id, l)
        for (l in chain.leads()) if (!chain.isString(l)) chainCurve(l.id)?.let { out += it }
        return out.filter { it.distance(at) <= reach && it.way.long > 8f }
    }
}
