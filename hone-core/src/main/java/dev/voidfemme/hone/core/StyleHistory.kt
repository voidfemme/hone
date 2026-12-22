package dev.voidfemme.hone.core

import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln

/** Where cleanup gets "your average" from. */
enum class TargetSource {
    /** Only the page in front of you. Nothing carries over between pages. */
    PAGE,
    /** Your measured history across pages (recent pages count more). */
    HISTORY,
    /** A mix of the two, set by [TargetChoice.historyWeight]. */
    BLEND,
}

/**
 * How the target is chosen, kept apart from the strengths so you can try
 * the same strengths against different targets.
 * Any manual value set here wins over the measured one.
 */
data class TargetChoice(
    val source: TargetSource = TargetSource.PAGE,
    /** 0 = page only, 1 = history only. Used by BLEND. */
    val historyWeight: Double = 0.5,
    /** Pages this many days old count half as much as today's. */
    val halfLifeDays: Double = 30.0,
    val manualXHeight: Double? = null,
    val manualSlantDeg: Double? = null,
    val manualWordGap: Double? = null,
)

/**
 * One page's measured style. Measured from *raw* ink only, so the history
 * describes how you write, not how the cleanup redrew you.
 */
data class StyleSample(val timeMs: Long, val target: StyleTarget, val words: Int)

class StyleHistory(samples: List<StyleSample> = emptyList()) {
    private val list = samples.toMutableList()
    private val ids = MutableList(list.size) { "old-$it" }
    val samples: List<StyleSample> get() = list

    /**
     * Records [pageId]'s measurement, replacing that page's earlier one,
     * so rewriting a page doesn't count it twice.
     */
    fun record(pageId: String, sample: StyleSample) {
        ids.indexOf(pageId).takeIf { it >= 0 }?.let { list.removeAt(it); ids.removeAt(it) }
        list.add(sample); ids.add(pageId)
    }

    /** Weighted average, recent pages counting more. Null with no history. */
    fun average(nowMs: Long, halfLifeDays: Double): StyleTarget? {
        if (list.isEmpty()) return null
        val k = ln(2.0) / (halfLifeDays * 86_400_000.0)
        var w = 0.0; var xh = 0.0; var sl = 0.0; var gap = 0.0; var pr = 0.0
        for (s in list) {
            val age = (nowMs - s.timeMs).coerceAtLeast(0)
            val wi = exp(-k * age) * s.words.coerceAtLeast(1)
            w += wi; xh += wi * s.target.xHeight; sl += wi * s.target.slant
            gap += wi * s.target.wordGap; pr += wi * s.target.pressure
        }
        return StyleTarget(xh / w, sl / w, gap / w, pr / w)
    }

    fun toTsv(): String = buildString {
        appendLine("# page\ttime\twords\txHeight\tslantRad\twordGap\tpressure")
        list.forEachIndexed { i, s ->
            appendLine(String.format(Locale.ROOT, "%s\t%d\t%d\t%.4f\t%.6f\t%.4f\t%.4f",
                ids[i], s.timeMs, s.words, s.target.xHeight, s.target.slant, s.target.wordGap, s.target.pressure))
        }
    }

    companion object {
        fun fromTsv(text: String): StyleHistory {
            val h = StyleHistory()
            for (line in text.lineSequence()) {
                if (line.isBlank() || line.startsWith("#")) continue
                val f = line.split('\t')
                if (f.size < 7) continue
                runCatching {
                    h.record(f[0], StyleSample(f[1].toLong(), StyleTarget(f[3].toDouble(), f[4].toDouble(), f[5].toDouble(), f[6].toDouble()), f[2].toInt()))
                }
            }
            return h
        }
    }
}

object Targets {
    /**
     * The target cleanup should pull toward. Falls back to whichever of page and
     * history exists; null only when neither does.
     */
    fun resolve(page: StyleTarget?, history: StyleHistory?, choice: TargetChoice, nowMs: Long): StyleTarget? {
        val hist = history?.average(nowMs, choice.halfLifeDays)
        val base = when (choice.source) {
            TargetSource.PAGE -> page ?: hist
            TargetSource.HISTORY -> hist ?: page
            TargetSource.BLEND -> when {
                page == null -> hist
                hist == null -> page
                else -> mix(page, hist, choice.historyWeight)
            }
        } ?: return null
        return base.copy(
            xHeight = choice.manualXHeight ?: base.xHeight,
            slant = choice.manualSlantDeg?.let { Math.toRadians(it) } ?: base.slant,
            wordGap = choice.manualWordGap ?: base.wordGap,
        )
    }

    fun mix(a: StyleTarget, b: StyleTarget, t: Double) = StyleTarget(
        lerp(a.xHeight, b.xHeight, t), lerp(a.slant, b.slant, t),
        lerp(a.wordGap, b.wordGap, t), lerp(a.pressure, b.pressure, t),
    )
}
