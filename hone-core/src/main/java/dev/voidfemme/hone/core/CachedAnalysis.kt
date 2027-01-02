package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Keys and codecs for analysis results kept in an [AnalysisCache], other than the letter
 * and word libraries' own (see [LetterLibrary.store], [WordLibrary.store]).
 */
object CachedAnalysis {

    /** Bumped whenever [Aligner.align] changes what it gives for the same inputs. */
    const val ALIGN_FORMAT = 1

    /**
     * Everything [Aligner.align] reads for [word] on [metrics] said as [text]: every point of
     * the ink (all of a point's fields, to be safe), the line, the text, the settings, and,
     * for each letter of the text, the forms it is compared with ([LetterLibrary.shapesSignature]).
     * So a kept alignment is used again exactly when aligning afresh would give the same.
     */
    fun alignKey(word: WordGroup, metrics: LineMetrics, text: String, library: LetterLibrary?, params: AlignParams = AlignParams()): String {
        val h = AnalysisCache.Hasher("align", ALIGN_FORMAT)
        strokes(h, word.main); strokes(h, word.minor)
        h.double(metrics.baseline.slope).double(metrics.baseline.intercept).double(metrics.xHeight).double(metrics.slant).bool(metrics.confident)
        h.str(text).str(params.toString())
        h.bool(library != null)
        if (library != null) {
            h.bool(library.size == 0)
            forms(h, text, library)
        }
        return h.key()
    }

    private fun forms(h: AnalysisCache.Hasher, text: String, library: LetterLibrary) {
        for (c in text.filter { !it.isWhitespace() }.toSortedSet()) { h.str(c.toString()); h.bytes(library.shapesSignature(c.toString())) }
    }

    /** What [alignKey] says of the letters alone. The same for the same word on the same line: so is its alignment, and its ink needn't be gone over to know. */
    fun formsKey(text: String, library: LetterLibrary): String =
        AnalysisCache.Hasher("forms", ALIGN_FORMAT).bool(library.size == 0).also { forms(it, text, library) }.key()

    private fun strokes(h: AnalysisCache.Hasher, ss: List<InkStroke>) {
        h.int(ss.size)
        for (s in ss) {
            h.int(s.points.size)
            for (p in s.points) { h.float(p.x); h.float(p.y); h.float(p.pressure); h.float(p.tilt); h.float(p.orientation); h.long(p.timeMs) }
        }
    }

    object AlignmentCodec : AnalysisCache.Codec<WordAlignment> {
        override fun write(v: WordAlignment, out: DataOutputStream) {
            out.writeUTF(v.text)
            out.writeInt(v.letters.size)
            for (l in v.letters) {
                out.writeChar(l.char.code); out.writeInt(l.textIndex); out.writeInt(l.start); out.writeInt(l.end); out.writeDouble(l.cost)
                out.writeBoolean(l.shapeDistance != null); out.writeDouble(l.shapeDistance ?: 0.0); out.writeInt(l.status.ordinal)
            }
            out.writeInt(v.extras.size)
            for (r in v.extras) { out.writeInt(r.first); out.writeInt(r.last) }
            out.writeDouble(v.cost)
        }

        override fun read(inp: DataInputStream): WordAlignment {
            val text = inp.readUTF()
            val letters = List(inp.readInt().also { require(it in 0..100_000) }) {
                val c = inp.readChar(); val ti = inp.readInt(); val a = inp.readInt(); val b = inp.readInt(); val cost = inp.readDouble()
                val has = inp.readBoolean(); val sd = inp.readDouble()
                LetterMatch(c, ti, a, b, cost, if (has) sd else null, LetterStatus.entries[inp.readInt()])
            }
            val extras = List(inp.readInt().also { require(it in 0..100_000) }) { inp.readInt()..inp.readInt() }
            return WordAlignment(text, letters, extras, inp.readDouble())
        }
    }

    object IntCodec : AnalysisCache.Codec<Int> {
        override fun write(v: Int, out: DataOutputStream) = out.writeInt(v)
        override fun read(inp: DataInputStream) = inp.readInt()
    }
}
