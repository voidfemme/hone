package dev.voidfemme.hone.core.apparatus

/*
 * What every gesture on a pivot and on the apparatus does, as a map that can be changed (an experiment; voidfemme,
 * 12/29: "a fully mapped out diagram I can physically manipulate in order to edit and adjust the behavior"). The
 * apparatus is a pivot with more to it: what is changed on the pivot changes on it too, unless it has its own; what is
 * changed on the apparatus stays there.
 */

/** What a hand does. The pen is one gesture: whatever it does there. */
enum class Gesture(val word: String) { TAP("tap"), HOLD("hold"), DRAG("drag"), FLICK("flick"), TWO("two fingers"), PEN("pen") }

/** What it does it to. */
enum class GesturePart(val word: String, val apparatusOnly: Boolean = false) {
    DOT("red dot"), ARROW("arrow"), ARM("arm"), MARK("red mark"), RING("speed ring"), CURVE("its line"), LEGS("legs", true), LINE("measuring line", true), TIPS("red tips", true)
}

/** What the instrument is doing. */
enum class Stance(val word: String, val apparatusOnly: Boolean = false) {
    EVERY("every state"), ALONE("alone"), SPIRAL("spiral"), MEETING("meeting"), GEAR("gear"), STRING("string"), RODS("rods"),
    CALIPERS("calipers", true), SWING("swing", true), TRACK("track", true);

    fun parts(apparatus: Boolean): List<GesturePart> = GesturePart.entries.filter { p ->
        (apparatus || !p.apparatusOnly) && when (this) {
            EVERY -> true
            ALONE, SPIRAL -> p != GesturePart.ARM && p != GesturePart.MARK && p != GesturePart.RING && p != GesturePart.LINE && p != GesturePart.TIPS && !(p == GesturePart.CURVE && apparatus)
            MEETING, STRING -> p != GesturePart.RING && p != GesturePart.LINE && p != GesturePart.TIPS
            GEAR -> p != GesturePart.LINE && p != GesturePart.TIPS
            RODS -> p != GesturePart.RING && p != GesturePart.CURVE && p != GesturePart.LINE && p != GesturePart.TIPS
            CALIPERS -> p == GesturePart.DOT || p == GesturePart.ARROW || p.apparatusOnly
            SWING, TRACK -> p == GesturePart.DOT || p == GesturePart.ARROW || p.apparatusOnly
        }
    }

    companion object {
        val joined = setOf(MEETING, GEAR, STRING, RODS)
        fun of(apparatus: Boolean) = entries.filter { it != EVERY && if (apparatus) it != SPIRAL else !it.apparatusOnly }
    }
}

private val T = Gesture.TAP; private val H = Gesture.HOLD; private val D = Gesture.DRAG; private val F = Gesture.FLICK; private val TW = Gesture.TWO; private val P = Gesture.PEN
private val FREE = setOf(Stance.ALONE, Stance.SPIRAL); private val J = Stance.joined
private val WALL = setOf(Stance.SWING, Stance.TRACK); private val LONE = setOf(Stance.ALONE); private val OPEN = setOf(Stance.CALIPERS)

/** Something a gesture can do: the gestures it can come from, and in which states a pivot and the apparatus can do it. */
enum class GestureAct(val word: String, val kind: Kind, val by: Set<Gesture>, val pivot: Set<Stance>, val apparatus: Set<Stance>, val leads: Map<Stance, Set<Stance>> = emptyMap(), val fresh: Boolean = false) {
    CARRY("carry it", Kind.PLACE, setOf(D, P), FREE + J, LONE + J + OPEN),
    HOME("send it home", Kind.SEND, setOf(F, T, H), FREE + J, LONE + J + OPEN + WALL),
    AIM("swing and stretch", Kind.PLACE, setOf(D, P), FREE + J, LONE + J + OPEN + Stance.TRACK,
        mapOf(Stance.ALONE to setOf(Stance.MEETING, Stance.GEAR, Stance.STRING), Stance.GEAR to setOf(Stance.RODS, Stance.STRING, Stance.MEETING), Stance.STRING to setOf(Stance.GEAR))),
    DRAW("draw its line", Kind.DRAW, setOf(P, D), FREE + J, LONE + J + Stance.TRACK),
    TIP("tip it into a spiral", Kind.BECOME, setOf(H, D, T), FREE, emptySet(), mapOf(Stance.ALONE to setOf(Stance.SPIRAL), Stance.SPIRAL to setOf(Stance.ALONE))),
    WHOLE("carry the whole chain", Kind.PLACE, setOf(D, P), J, J),
    PART("take the joint apart", Kind.FLIP, setOf(T, H, F), J, J, mapOf(Stance.MEETING to setOf(Stance.ALONE), Stance.GEAR to setOf(Stance.ALONE), Stance.STRING to setOf(Stance.ALONE), Stance.RODS to setOf(Stance.GEAR))),
    TURN("turn the other way", Kind.FLIP, setOf(T, H, F), setOf(Stance.GEAR), setOf(Stance.GEAR)),
    ROD("change what the rod holds", Kind.FLIP, setOf(T, H), setOf(Stance.RODS), setOf(Stance.RODS)),
    SPEED("set the speed", Kind.PLACE, setOf(D), setOf(Stance.GEAR), setOf(Stance.GEAR)),
    TYPE("type the speed", Kind.FLIP, setOf(T, H), setOf(Stance.GEAR), setOf(Stance.GEAR)),
    LOOSE("loosen the string", Kind.FLIP, setOf(T, H), setOf(Stance.STRING), setOf(Stance.STRING)),
    FOLD("fold the chain into one pivot", Kind.BECOME, setOf(H, T), setOf(Stance.GEAR), emptySet(), mapOf(Stance.GEAR to setOf(Stance.ALONE))),
    TUCK("back as it came out", Kind.FLIP, setOf(T, H), FREE, LONE + OPEN + WALL + Stance.STRING,
        mapOf(Stance.SPIRAL to setOf(Stance.ALONE), Stance.CALIPERS to setOf(Stance.ALONE), Stance.SWING to setOf(Stance.ALONE), Stance.TRACK to setOf(Stance.ALONE))),
    LEGS_IN("only the legs in", Kind.FLIP, setOf(T, H), emptySet(), J + OPEN + WALL, mapOf(Stance.CALIPERS to setOf(Stance.ALONE), Stance.SWING to setOf(Stance.ALONE), Stance.TRACK to setOf(Stance.ALONE))),
    MENU("a picture under it", Kind.BECOME, setOf(H, T), emptySet(), LONE + J + OPEN + WALL),
    SIZE("make it larger or smaller", Kind.PLACE, setOf(TW, D), emptySet(), LONE + J + OPEN),
    LEG("slide a leg", Kind.PLACE, setOf(D), emptySet(), LONE + J + OPEN + WALL,
        mapOf(Stance.ALONE to setOf(Stance.CALIPERS), Stance.CALIPERS to setOf(Stance.ALONE, Stance.SWING), Stance.SWING to setOf(Stance.TRACK, Stance.CALIPERS), Stance.TRACK to setOf(Stance.SWING))),
    WIDTH("type the width", Kind.FLIP, setOf(T, H), emptySet(), OPEN),
    COPIES("draw two lines at once", Kind.DRAW, setOf(P, D), emptySet(), LONE),
    ALONG("slide between the legs", Kind.PLACE, setOf(D), emptySet(), OPEN),
    SWING("swing round the foot", Kind.PLACE, setOf(D), emptySet(), setOf(Stance.SWING)),
    ARC("draw an arc round the foot", Kind.DRAW, setOf(P, D), emptySet(), setOf(Stance.SWING)),
    TRACK("slide along the track", Kind.PLACE, setOf(D), emptySet(), setOf(Stance.TRACK)),
    RULE("rule a straight line", Kind.DRAW, setOf(P, D), emptySet(), OPEN + Stance.TRACK),
    PRICK("mark the page", Kind.FLIP, setOf(P, T, H), emptySet(), OPEN + WALL),
    LOCK("lock it in place", Kind.FLIP, setOf(T, H), FREE + J, emptySet(), fresh = true),
    COPY("make a copy", Kind.BECOME, setOf(H, T), FREE, emptySet(), fresh = true),
    NUMBERS("show its measurements", Kind.FLIP, setOf(T, H), FREE + J, emptySet(), fresh = true),
    GROW("make the whole chain larger or smaller", Kind.PLACE, setOf(TW, D), J, emptySet(), fresh = true);

    /** What sort of thing it is, and the sign it bears. */
    enum class Kind(val word: String) { PLACE("puts it somewhere"), DRAW("draws with it"), FLIP("changes it in place"), BECOME("turns it into something else"), SEND("sends it away") }

    /** It follows the hand, rather than being done once. */
    val runs get() = kind == Kind.PLACE || kind == Kind.DRAW
    fun works(apparatus: Boolean, s: Stance) = (if (apparatus) this.apparatus else pivot).let { if (s == Stance.EVERY) it.isNotEmpty() else s in it }
}

/** A square of the map: whose, in which state, which part, which gesture. */
data class GestureSpot(val apparatus: Boolean, val stance: Stance, val part: GesturePart, val by: Gesture)

/**
 * The map: what the instruments do as they come, and [own], what was changed (null: nothing, on purpose). A state's own
 * rule goes before every state's, and the apparatus's before the pivot's.
 */
class GestureMap(val own: Map<GestureSpot, GestureAct?> = emptyMap()) {
    private fun at(s: GestureSpot): Pair<Boolean, GestureAct?> = if (s in own) true to own[s] else TODAY[s]?.let { true to it } ?: (false to null)

    /** Where [s] gets what it does from, itself first. */
    fun under(s: GestureSpot): List<GestureSpot> = listOfNotNull(s, s.copy(apparatus = false).takeIf { s.apparatus && !s.stance.apparatusOnly && !s.part.apparatusOnly },
        s.copy(stance = Stance.EVERY).takeIf { s.stance != Stance.EVERY }, s.copy(apparatus = false, stance = Stance.EVERY).takeIf { s.apparatus && s.stance != Stance.EVERY && !s.part.apparatusOnly })

    /** The rule that holds for [s], or null. */
    fun rule(s: GestureSpot): GestureSpot? = under(s).firstOrNull { at(it).first }
    /** What happens at [s]; null: nothing. A rule from underneath that the instrument can't follow there does nothing. */
    fun act(s: GestureSpot): GestureAct? = rule(s)?.let { at(it).second }?.takeIf { it.works(s.apparatus, s.stance) }
    /** Whether [s] says so itself, rather than following. */
    fun says(s: GestureSpot) = at(s).first
    fun changed(s: GestureSpot) = act(s) != START.act(s)

    /** Whether [a] can be put at [s]. */
    fun fits(a: GestureAct, s: GestureSpot) = s.by in a.by && a.works(s.apparatus, s.stance)
    fun with(s: GestureSpot, a: GestureAct?) = without(s).let { if (it.act(s) == a) it else GestureMap(own + (s to a)) }
    /** [s] is as it came again: what it has always done, or what is underneath. */
    fun without(s: GestureSpot) = GestureMap(own - s)

    /** Which states lead to which, by some gesture. */
    fun ways(apparatus: Boolean): Set<Pair<Stance, Stance>> {
        val all = Stance.of(apparatus); val out = LinkedHashSet<Pair<Stance, Stance>>()
        for (s in all) for (p in s.parts(apparatus)) for (g in Gesture.entries) act(GestureSpot(apparatus, s, p, g))?.leads?.get(s)?.forEach { if (it in all) out += s to it }
        return out
    }

    fun encode(): String = own.entries.joinToString(";") { (s, a) -> listOf(if (s.apparatus) "apparatus" else "pivot", s.stance.name, s.part.name, s.by.name).joinToString(".") + "=" + (a?.name ?: "") }
    override fun equals(other: Any?) = other is GestureMap && own == other.own
    override fun hashCode() = own.hashCode()

    companion object {
        private val TODAY: Map<GestureSpot, GestureAct> = HashMap<GestureSpot, GestureAct>().apply {
            fun put(apparatus: Boolean, s: Stance, vararg l: Triple<GesturePart, Gesture, GestureAct>) { for ((p, g, a) in l) put(GestureSpot(apparatus, s, p, g), a) }
            infix fun Pair<GesturePart, Gesture>.does(a: GestureAct) = Triple(first, second, a)
            val dot = GesturePart.DOT; val arrow = GesturePart.ARROW; val mark = GesturePart.MARK; val ring = GesturePart.RING; val legs = GesturePart.LEGS; val line = GesturePart.LINE
            put(false, Stance.EVERY, dot to D does GestureAct.CARRY, dot to F does GestureAct.HOME, dot to T does GestureAct.TUCK, arrow to D does GestureAct.AIM, arrow to P does GestureAct.DRAW,
                arrow to H does GestureAct.TIP, GesturePart.ARM to D does GestureAct.WHOLE, mark to T does GestureAct.PART, mark to D does GestureAct.WHOLE, ring to D does GestureAct.SPEED, ring to T does GestureAct.TYPE,
                GesturePart.CURVE to P does GestureAct.DRAW)
            put(false, Stance.GEAR, dot to T does GestureAct.TURN)
            put(false, Stance.MEETING, arrow to T does GestureAct.PART)
            put(false, Stance.STRING, GesturePart.CURVE to T does GestureAct.LOOSE)
            put(false, Stance.RODS, dot to T does GestureAct.ROD)
            put(true, Stance.EVERY, dot to TW does GestureAct.SIZE, arrow to TW does GestureAct.SIZE, legs to TW does GestureAct.SIZE, legs to D does GestureAct.LEG, line to D does GestureAct.LEG, line to T does GestureAct.WIDTH,
                dot to H does GestureAct.MENU, GesturePart.TIPS to P does GestureAct.PRICK)
            put(true, Stance.ALONE, dot to P does GestureAct.COPIES)
            put(true, Stance.MEETING, dot to T does GestureAct.LEGS_IN)
            put(true, Stance.CALIPERS, dot to D does GestureAct.ALONG, dot to P does GestureAct.RULE, arrow to P does GestureAct.RULE)
            put(true, Stance.SWING, dot to D does GestureAct.SWING, dot to P does GestureAct.ARC)
            put(true, Stance.TRACK, dot to D does GestureAct.TRACK, dot to P does GestureAct.RULE)
        }
        /** As they come. */
        val START = GestureMap()

        /** Back from [encode]; what makes no sense (any more) is left out. */
        fun decode(s: String): GestureMap = GestureMap(s.split(';').mapNotNull { x ->
            val (k, a) = x.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null; val w = k.split('.').takeIf { it.size == 4 } ?: return@mapNotNull null
            val spot = GestureSpot(when (w[0]) { "apparatus" -> true; "pivot" -> false; else -> return@mapNotNull null },
                Stance.entries.firstOrNull { it.name == w[1] } ?: return@mapNotNull null, GesturePart.entries.firstOrNull { it.name == w[2] } ?: return@mapNotNull null, Gesture.entries.firstOrNull { it.name == w[3] } ?: return@mapNotNull null)
            val act = if (a.isEmpty()) null else GestureAct.entries.firstOrNull { it.name == a } ?: return@mapNotNull null
            if (act != null && !START.fits(act, spot)) null else spot to act
        }.toMap())
    }
}
