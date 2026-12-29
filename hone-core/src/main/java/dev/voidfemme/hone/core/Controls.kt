package dev.voidfemme.hone.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Controls you place on a page: sliders, switches, checkboxes, choice rows and readouts.
 *
 * A control shows one value and sets it, live. The value lives somewhere else, never in
 * the control: a setting ("conf:letter-size") or a value kept with the page
 * ("page:x"). Two controls bound to the same value move together. Later bindings
 * ("fn:...", a graph drawn from a function of page values) fit in the same place:
 * [Binding.Other] keeps any binding this version doesn't know, untouched.
 *
 * A control sits on a layer like a free block: hidden with it, and on a locked layer it
 * can still be used but not moved or deleted.
 */

/** What a control looks like. */
enum class ControlKind(val word: String) {
    SLIDER("slider"), SWITCH("switch"), CHECK("check"), CHOICE("choice"), READOUT("readout");

    companion object {
        fun of(word: String): ControlKind? = entries.firstOrNull { it.word.equals(word.trim(), ignoreCase = true) }
    }
}

/** The values a control can take. */
sealed class ValueSpec {
    /** From [min] to [max]; [step] 0 means pick one that suits the range ([stepOf]); [whole]: whole numbers only. */
    data class Number(val min: Double, val max: Double, val step: Double = 0.0, val whole: Boolean = false) : ValueSpec()
    /** on or off. */
    object OnOff : ValueSpec() { override fun toString() = "OnOff" }
    /** One of [options]; each is written as its [Option.value] and shown as its [Option.label]. */
    data class Choice(val options: List<Option>) : ValueSpec()
    /** Anything: only a readout can show it. */
    object Text : ValueSpec() { override fun toString() = "Text" }

    data class Option(val value: String, val label: String = value)

    /** Whether a control of [kind] can show and set values like these. */
    fun fits(kind: ControlKind): Boolean = when (kind) {
        ControlKind.READOUT -> true
        ControlKind.SLIDER -> this is Number || (this is Choice && options.size >= 2)
        ControlKind.SWITCH, ControlKind.CHECK -> this is OnOff
        ControlKind.CHOICE -> this is Choice || this is OnOff || (this is Number && whole && max - min in 1.0..7.0)
    }

    /** The kind of control that suits these values best. */
    fun bestKind(): ControlKind = when (this) {
        is Number -> ControlKind.SLIDER
        OnOff -> ControlKind.SWITCH
        is Choice -> if (options.size <= 5) ControlKind.CHOICE else ControlKind.SLIDER
        Text -> ControlKind.READOUT
    }

    companion object {
        private val range = Regex("""(-?\d+(?:\.\d+)?)\s+to\s+(-?\d+(?:\.\d+)?)""")
        private val numbered = Regex("""^(\S+)\s+(.+)$""")

        /**
         * What a setting comment says the values are, from its last bracket:
         * "(on | off)", "(4 to 48)", "(0, or 8 to 90)", "(right | left | off)", "(0 Front | 1 Views)".
         * Anything else is [Text].
         */
        fun fromDescription(comment: String): ValueSpec {
            val open = comment.lastIndexOf('(')
            val close = comment.lastIndexOf(')')
            if (open < 0 || close < open) return Text
            val inside = comment.substring(open + 1, close).trim()
            range.find(inside)?.let { m ->
                val a = m.groupValues[1].toDouble(); val b = m.groupValues[2].toDouble()
                // "0, or 8 to 90": the slider runs from the lower of them
                val lead = Regex("""^(-?\d+(?:\.\d+)?)\s*,""").find(inside)?.groupValues?.get(1)?.toDoubleOrNull()
                return Number(minOf(a, lead ?: a), b)
            }
            if ('|' in inside) {
                val parts = inside.split('|').map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.map { it.lowercase() }.toSet() == setOf("on", "off")) return OnOff
                // "0 Front buffer | 1 Views": written as the number, shown as the name
                val all = parts.map { p -> numbered.find(p)?.takeIf { it.groupValues[1].toIntOrNull() != null } }
                return Choice(if (all.all { it != null }) all.map { Option(it!!.groupValues[1], it.groupValues[2]) } else parts.map { Option(it) })
            }
            return Text
        }
    }
}

/** Where a control's value lives. */
sealed class Binding {
    /** A setting, by its key. */
    data class Setting(val key: String) : Binding()
    /** A value kept with the page, by name ([DocMeta.values]). */
    data class PageValue(val name: String) : Binding()
    /** The time where you are: a hand's place on a dial, or for a readout the time of day or the date. */
    data class Time(val of: Of) : Binding() {
        enum class Of(val word: String) { HOUR("hour"), MINUTE("minute"), SECOND("second"), NOW("now"), DATE("date") }
    }
    /** How many boxes on the pages of gathered list [list] ([GatherList.id]) are ticked, out of all of them. The list may be gone. */
    data class Count(val list: Long) : Binding()
    /** Not bound yet. */
    object None : Binding() { override fun toString() = "None" }
    /** A binding this version doesn't know (a later one's, say): kept as written. */
    data class Other(val raw: String) : Binding()

    fun encode(): String = when (this) {
        is Setting -> "conf:$key"
        is PageValue -> "page:$name"
        is Time -> "time:${of.word}"
        is Count -> "count:$list"
        None -> ""
        is Other -> raw
    }

    companion object {
        fun parse(s: String?): Binding {
            val t = s?.trim().orEmpty()
            if (t.isEmpty()) return None
            val colon = t.indexOf(':')
            if (colon <= 0) return Other(t)
            val rest = t.substring(colon + 1).trim()
            return when (t.substring(0, colon).lowercase()) {
                "conf" -> if (rest.isEmpty()) None else Setting(rest.lowercase())
                "page" -> if (rest.isEmpty()) None else PageValue(PageValues.cleanName(rest))
                "time" -> Time.Of.entries.firstOrNull { it.word == rest.lowercase() }?.let { Time(it) } ?: Other(t)
                "count" -> rest.toLongOrNull()?.let { Count(it) } ?: Other(t)
                else -> Other(t)
            }
        }
    }
}

/**
 * A control placed on a page. Like a free block ([DocBox]): [x], [y] and [width] are in
 * x-heights from the top-left margin (on paper, from page [page]'s top-left corner), and it
 * sits on [layer], [z] being its place among that layer's controls. [spec] is its own range
 * or choices, used when the value it binds to doesn't say ([Binding.PageValue]); [label]
 * null shows the binding's name.
 */
data class DocControl(
    val id: Long,
    val kind: ControlKind,
    val bind: Binding,
    val x: Double,
    val y: Double,
    val width: Double,
    val page: Int = 0,
    val layer: Int = Layers.DRAWINGS,
    val z: Int = 0,
    val label: String? = null,
    val spec: ValueSpec? = null,
) {
    /** What it's called on the page. */
    fun title(): String = label?.takeIf { it.isNotBlank() } ?: when (val b = bind) {
        is Binding.Setting -> b.key
        is Binding.PageValue -> b.name
        is Binding.Time -> if (b.of == Binding.Time.Of.NOW) "time" else b.of.word
        is Binding.Count -> "ticked"
        Binding.None -> "not bound"
        is Binding.Other -> b.raw
    }

    companion object {
        /** A new control's width, in x-heights, by kind. */
        fun defaultWidth(kind: ControlKind): Double = when (kind) {
            ControlKind.SLIDER -> 16.0
            ControlKind.SWITCH, ControlKind.CHECK -> 9.0
            ControlKind.CHOICE -> 18.0
            ControlKind.READOUT -> 10.0
        }

        /** A page value's range when nothing says otherwise. */
        fun defaultSpec(kind: ControlKind): ValueSpec = when (kind) {
            ControlKind.SLIDER, ControlKind.READOUT -> ValueSpec.Number(0.0, 10.0)
            ControlKind.SWITCH, ControlKind.CHECK -> ValueSpec.OnOff
            ControlKind.CHOICE -> ValueSpec.Choice(listOf("a", "b", "c").map { ValueSpec.Option(it) })
        }
    }
}

/** Reading, snapping and writing values the way controls show them. */
object ControlMath {

    /** A tidy step for a range: about a hundredth of it, as 1, 2 or 5 times a power of ten. */
    fun stepOf(n: ValueSpec.Number): Double {
        if (n.step > 0) return n.step
        if (n.whole) return 1.0
        val span = abs(n.max - n.min).takeIf { it > 0 } ?: return 1.0
        val raw = span / 100.0
        val p = 10.0.pow(floor(log10(raw)))
        val m = raw / p
        return p * when { m <= 1.0 -> 1.0; m <= 2.0 -> 2.0; m <= 5.0 -> 5.0; else -> 10.0 }
    }

    /**
     * [v] on the range's grid of steps (counted from the low end), inside it. The grid starts at
     * [ValueSpec.Number.min], so a range like 0.5 to 12 by 0.2 gives 0.5, 0.7, 0.9... and both ends
     * can be reached. (It used to round to multiples of the step instead, so 0.5 became 0.6, and a
     * range like "0.5 to 1.7 by 0.4" gave 0.4, under its own low end.)
     */
    fun snap(n: ValueSpec.Number, v: Double): Double {
        val s = stepOf(n)
        val lo = minOf(n.min, n.max); val hi = maxOf(n.min, n.max)
        val k = ((v - lo) / s).roundToInt()
        val out = (lo + k * s).coerceIn(lo, hi)
        // no 0.30000000000000004: as many places as the step and the low end use
        val places = maxOf(decimals(s), decimals(lo))
        return java.math.BigDecimal(out).setScale(places, java.math.RoundingMode.HALF_UP).toDouble().coerceIn(lo, hi)
    }

    /** Decimal places [v] needs (up to 6). */
    private fun decimals(v: Double): Int {
        for (p in 0..6) if (abs(v * 10.0.pow(p) - (v * 10.0.pow(p)).roundToInt()) < 1e-6) return p
        return 6
    }

    /** Where [v] sits along the range, 0 to 1. */
    fun fraction(n: ValueSpec.Number, v: Double): Double =
        if (n.max == n.min) 0.0 else ((v - n.min) / (n.max - n.min)).coerceIn(0.0, 1.0)

    /** The value at [f] (0 to 1) along the range, snapped. */
    fun at(n: ValueSpec.Number, f: Double): Double = snap(n, n.min + f.coerceIn(0.0, 1.0) * (n.max - n.min))

    /** As a setting's value is written: no trailing zeros, no more places than the step has. */
    fun format(n: ValueSpec.Number, v: Double): String {
        if (n.whole) return v.roundToInt().toString()
        val s = stepOf(n)
        val places = maxOf(if (s >= 1) 0 else (-floor(log10(s) + 1e-9)).toInt().coerceIn(0, 6), decimals(minOf(n.min, n.max)))
        val t = String.format(Locale.ROOT, "%.${places}f", v)
        return if ('.' in t) t.trimEnd('0').trimEnd('.') else t
    }

    /** The number in [raw] (a value as written), or the range's low end. */
    fun number(n: ValueSpec.Number, raw: String?): Double = raw?.trim()?.toDoubleOrNull() ?: n.min

    fun bool(raw: String?): Boolean = when (raw?.trim()?.lowercase()) { "on", "yes", "true", "1" -> true; else -> false }
    fun onOff(b: Boolean) = if (b) "on" else "off"

    /** Which option [raw] is, or -1. */
    fun option(c: ValueSpec.Choice, raw: String?): Int = c.options.indexOfFirst { it.value.equals(raw?.trim(), ignoreCase = true) }

    /** A choice row's cells: its options, or for on/off and small whole ranges, those. */
    fun cells(spec: ValueSpec): List<ValueSpec.Option> = when (spec) {
        is ValueSpec.Choice -> spec.options
        ValueSpec.OnOff -> listOf(ValueSpec.Option("off"), ValueSpec.Option("on"))
        is ValueSpec.Number -> (spec.min.roundToInt()..spec.max.roundToInt()).map { ValueSpec.Option(it.toString()) }
        ValueSpec.Text -> emptyList()
    }

    /** The value at fraction [f] along a slider over [spec] (a number, or a choice taken in steps). */
    fun slide(spec: ValueSpec, f: Double): String? = when (spec) {
        is ValueSpec.Number -> format(spec, at(spec, f))
        is ValueSpec.Choice -> spec.options.getOrNull((f.coerceIn(0.0, 1.0) * (spec.options.size - 1)).roundToInt())?.value
        else -> null
    }

    /** Where a slider over [spec] showing [raw] has its handle, 0 to 1. */
    fun slidFraction(spec: ValueSpec, raw: String?): Double = when (spec) {
        is ValueSpec.Number -> fraction(spec, number(spec, raw))
        is ValueSpec.Choice -> option(spec, raw).coerceAtLeast(0).toDouble() / maxOf(1, spec.options.size - 1)
        else -> 0.0
    }

    /** How [raw] reads on a control: a choice by its label. */
    fun shown(spec: ValueSpec, raw: String?): String = when (spec) {
        is ValueSpec.Choice -> spec.options.getOrNull(option(spec, raw))?.label ?: raw.orEmpty()
        else -> raw.orEmpty()
    }

    /** [raw] as [spec] would accept it (a number snapped into range, a known option), or a value that fits. */
    fun fitted(spec: ValueSpec, raw: String?): String = when (spec) {
        is ValueSpec.Number -> format(spec, snap(spec, number(spec, raw)))
        ValueSpec.OnOff -> onOff(bool(raw))
        is ValueSpec.Choice -> spec.options.getOrNull(option(spec, raw).coerceAtLeast(0))?.value ?: raw.orEmpty()
        ValueSpec.Text -> raw.orEmpty()
    }

    // ---- a control's own range or choices, as you type them ----

    /** A range or choices as typed: "0 to 10", "0 to 1 by 0.05", "a | b | c", "on | off". */
    fun parseSpec(s: String): ValueSpec? {
        val t = s.trim()
        Regex("""^(-?\d+(?:\.\d+)?)\s+to\s+(-?\d+(?:\.\d+)?)(?:\s+by\s+(\d+(?:\.\d+)?))?$""").find(t)?.let { m ->
            val a = m.groupValues[1].toDouble(); val b = m.groupValues[2].toDouble()
            if (a == b) return null
            val step = m.groupValues[3].toDoubleOrNull() ?: 0.0
            return ValueSpec.Number(minOf(a, b), maxOf(a, b), step, whole = step >= 1.0 && step % 1.0 == 0.0 && a % 1.0 == 0.0)
        }
        if ('|' in t) {
            val parts = t.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size < 2) return null
            if (parts.map { it.lowercase() }.toSet() == setOf("on", "off")) return ValueSpec.OnOff
            return ValueSpec.Choice(parts.distinct().map { ValueSpec.Option(it) })
        }
        return null
    }

    /** How [parseSpec] would read it back. */
    fun describe(spec: ValueSpec): String = when (spec) {
        is ValueSpec.Number -> "${fmt(spec.min)} to ${fmt(spec.max)}" + (if (spec.step > 0) " by ${fmt(spec.step)}" else "")
        ValueSpec.OnOff -> "on | off"
        is ValueSpec.Choice -> spec.options.joinToString(" | ") { it.value }
        ValueSpec.Text -> ""
    }

    private fun fmt(v: Double) = String.format(Locale.ROOT, "%.4f", v).trimEnd('0').trimEnd('.')
}

/** Values kept with a page, by name: what page controls set, and later what functions read. */
object PageValues {
    /** A name as a value goes by: letters, digits, - and _, no spaces. */
    fun cleanName(s: String): String = s.trim().lowercase().replace(Regex("""\s+"""), "-").filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }.take(32)

    /** Short names first, the way you'd name variables: x, y, z, t, then a, b, c... */
    private val names = listOf("x", "y", "z", "t", "u", "v", "w", "a", "b", "c", "d", "k", "n", "p", "q", "r", "s")

    /** A name no value or control on [doc] uses yet. */
    fun freshName(doc: Doc): String {
        val used = doc.meta.values.keys + doc.controls.mapNotNull { (it.bind as? Binding.PageValue)?.name }
        return names.firstOrNull { it !in used } ?: generateSequence(1) { it + 1 }.map { "v$it" }.first { it !in used }
    }

    fun encode(values: Map<String, String>): String = values.entries.joinToString("\n") { (k, v) -> "$k = ${v.replace('\n', ' ')}" }
    fun decode(s: String?): Map<String, String> = if (s.isNullOrBlank()) emptyMap() else Conf.parse(s)
}

/** Controls in a document's file: one a line, tab-separated, so a later version's fields can follow. */
object ControlCodec {
    private fun esc(s: String) = s.replace('\t', ' ').replace('\n', ' ')
    private fun d(v: Double) = String.format(Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.')

    fun encodeSpec(s: ValueSpec?): String = when (s) {
        null -> ""
        is ValueSpec.Number -> "n ${d(s.min)} ${d(s.max)} ${d(s.step)}" + if (s.whole) " whole" else ""
        ValueSpec.OnOff -> "b"
        is ValueSpec.Choice -> "c " + s.options.joinToString("|") { o -> esc(o.value).replace("|", "/") + if (o.label != o.value) "=" + esc(o.label).replace("|", "/").replace("=", "-") else "" }
        ValueSpec.Text -> "t"
    }

    fun decodeSpec(s: String): ValueSpec? {
        val t = s.trim()
        if (t.isEmpty()) return null
        val parts = t.split(' ')
        return when (parts[0]) {
            "n" -> {
                val a = parts.getOrNull(1)?.toDoubleOrNull() ?: return null
                val b = parts.getOrNull(2)?.toDoubleOrNull() ?: return null
                ValueSpec.Number(a, b, parts.getOrNull(3)?.toDoubleOrNull() ?: 0.0, parts.getOrNull(4) == "whole")
            }
            "b" -> ValueSpec.OnOff
            "t" -> ValueSpec.Text
            "c" -> ValueSpec.Choice(t.substring(1).trim().split('|').filter { it.isNotEmpty() }.map { o ->
                val eq = o.indexOf('=')
                if (eq > 0) ValueSpec.Option(o.substring(0, eq), o.substring(eq + 1)) else ValueSpec.Option(o)
            }).takeIf { it.options.isNotEmpty() }
            else -> null
        }
    }

    fun encode(controls: List<DocControl>): String = controls.joinToString("\n") { c ->
        listOf(c.id.toString(), c.kind.word, d(c.x), d(c.y), d(c.width), c.page.toString(), c.layer.toString(), c.z.toString(),
            esc(c.bind.encode()), esc(c.label.orEmpty()), encodeSpec(c.spec)).joinToString("\t")
    }

    fun decode(s: String?): List<DocControl> {
        if (s.isNullOrBlank()) return emptyList()
        return s.lines().mapNotNull { line ->
            val f = line.split('\t')
            if (f.size < 9) return@mapNotNull null
            DocControl(
                id = f[0].toLongOrNull() ?: return@mapNotNull null,
                kind = ControlKind.of(f[1]) ?: return@mapNotNull null,
                bind = Binding.parse(f[8]),
                x = f[2].toDoubleOrNull() ?: 0.0, y = f[3].toDoubleOrNull() ?: 0.0,
                width = f[4].toDoubleOrNull() ?: DocControl.defaultWidth(ControlKind.SLIDER),
                page = f[5].toIntOrNull() ?: 0, layer = f[6].toIntOrNull() ?: Layers.DRAWINGS, z = f[7].toIntOrNull() ?: 0,
                label = f.getOrNull(9)?.takeIf { it.isNotBlank() },
                spec = f.getOrNull(10)?.let { decodeSpec(it) },
            )
        }
    }
}

// ---- a document's controls ----

/** The layer a control is on: its own if that exists, else Drawings, else the top layer. */
fun Doc.layerOfControl(c: DocControl): Int {
    val ls = layers
    if (ls.any { it.id == c.layer }) return c.layer
    return ls.firstOrNull { it.id == Layers.DRAWINGS }?.id ?: ls.last().id
}

fun Doc.control(id: Long): DocControl? = controls.firstOrNull { it.id == id }

/** The top z among [layer]'s controls. */
fun Doc.topControlZ(layer: Int): Int = controls.filter { layerOfControl(it) == layer }.maxOfOrNull { it.z } ?: 0

/** Adds [c] on top of its layer (or the layer new things go in, if its own can't take it). */
fun Doc.withControl(c: DocControl, layer: Int? = null): Doc {
    val into = layer?.takeIf { l -> layers.any { it.id == l } } ?: newItemLayer(c.layer) ?: layerOfControl(c)
    return copy(controls = controls + c.copy(layer = into, z = topControlZ(into) + 1))
}

fun Doc.updateControl(id: Long, change: (DocControl) -> DocControl): Doc =
    copy(controls = controls.map { if (it.id == id) change(it) else it })

fun Doc.moveControl(id: Long, page: Int, x: Double, y: Double): Doc = updateControl(id) { it.copy(page = maxOf(0, page), x = x, y = y) }

fun Doc.removeControl(id: Long): Doc = copy(controls = controls.filter { it.id != id })

/** Controls you can see, back to front: by their layer's place, then [DocControl.z]. */
fun Doc.shownControls(): List<DocControl> {
    val ls = layers
    val order = ls.withIndex().associate { (i, l) -> l.id to i }
    val hidden = ls.filter { !it.visible }.mapTo(HashSet()) { it.id }
    return controls.withIndex()
        .filter { (_, c) -> layerOfControl(c) !in hidden }
        .sortedWith(compareBy({ order[layerOfControl(it.value)] ?: 0 }, { it.value.z }, { it.index }))
        .map { it.value }
}

/** Whether control [id] can be moved, resized or deleted (its layer isn't locked). Using it is always fine. */
fun Doc.controlMovable(id: Long): Boolean = control(id)?.let { c -> layer(layerOfControl(c))?.locked != true } ?: false

/** A page value, by name. */
fun Doc.value(name: String): String? = meta.values[name]

/** Page value [name] set to [v] (the same document if it already was). */
fun Doc.withValue(name: String, v: String): Doc =
    if (meta.values[name] == v) this else copy(meta = meta.copy(values = LinkedHashMap(meta.values).apply { put(name, v) }))
