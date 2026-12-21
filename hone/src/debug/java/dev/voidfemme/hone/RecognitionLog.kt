package dev.voidfemme.hone

import dev.voidfemme.hone.core.*
import dev.voidfemme.ink.InkStroke
import org.json.JSONArray
import org.json.JSONObject

/**
 * DEBUG BUILDS ONLY (this file lives in src/debug; src/release has a do-nothing twin).
 * files/corpus/recognitions.jsonl: append-only, one line per event, never rewritten, so your
 * original assignments survive any later recategorisation.
 *  - "read":  a word was recognised: the ink (compact strokes), which matcher ran, what the
 *             recognizer offered, every scored reading, and what it ended up showing.
 *  - "label": you confirmed or fixed it: [ink] ties it to the read line(s) of the same ink.
 * Join on "ink" (hash of the points). A later label line simply supersedes an earlier one.
 */
object RecognitionLog {
    const val FILE = "recognitions.jsonl"

    private fun r1(v: Float) = Math.round(v * 10f) / 10.0

    /** Stable id of this ink: the same strokes always give the same value. */
    fun inkId(strokes: List<InkStroke>): String {
        var h = 1125899906842597L
        for (s in strokes) {
            for (p in s.points) h = 31 * h + (Math.round(p.x * 10f) * 7919L + Math.round(p.y * 10f))
            h = 31 * h + 17
        }
        return java.lang.Long.toHexString(h)
    }

    private fun strokesJson(strokes: List<InkStroke>): JSONArray {
        val out = JSONArray()
        for (s in strokes) {
            val a = JSONArray()
            val t0 = s.points.firstOrNull()?.timeMs ?: 0L
            a.put(t0)
            for (p in s.points) { a.put(r1(p.x)); a.put(r1(p.y)); a.put(p.timeMs - t0) }
            out.put(a)
        }
        return out
    }

    /** [strokes] flat as [t0, x,y,dt, x,y,dt, ...] per stroke. */
    fun read(
        store: PageStore, docId: String, w: DocWord, matcher: String,
        offered: List<Reading>, scored: List<Reader.Scored>, shown: String?, unsure: Boolean,
    ) {
        runCatching {
            val strokes = w.group.strokes
            val line = JSONObject()
                .put("ev", "read").put("t", System.currentTimeMillis())
                .put("doc", docId).put("word", w.id).put("ink", inkId(strokes))
                .put("matcher", matcher)
                .put("shown", shown ?: JSONObject.NULL).put("unsure", unsure)
                .put("offered", JSONArray(offered.sortedBy { it.rank }.take(10).map { JSONArray().put(it.text).put(it.language).put(it.rank) }))
                .put("scored", JSONArray(scored.sortedByDescending { it.score }.take(10).map { JSONArray().put(it.reading.text).put(Math.round(it.score * 1000) / 1000.0) }))
                .put("strokes", strokesJson(strokes))
            store.appendCorpusFile(FILE, line.toString())
        }
    }

    fun label(store: PageStore, docId: String, w: DocWord, now: List<String>) {
        runCatching {
            val line = JSONObject()
                .put("ev", "label").put("t", System.currentTimeMillis())
                .put("doc", docId).put("word", w.id).put("ink", inkId(w.group.strokes))
                .put("firstRead", w.shownReading() ?: JSONObject.NULL)
                .put("now", JSONArray(now))
            store.appendCorpusFile(FILE, line.toString())
        }
    }
}
