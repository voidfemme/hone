package dev.voidfemme.hone.core.apparatus

/* What a changed gesture ([GestureMap]) needs of the chain and the engine that no gesture of theirs did by itself. */

/** What [p] is doing, for the map. A chain folded into one pivot is a kind of its own: null. */
fun PivotChain.stance(p: ChainPivot): Stance? = when {
    p.machine != null -> null
    inRods(p) -> Stance.RODS
    linked(p) -> if (isString(leadOf(p))) Stance.STRING else Stance.GEAR
    meets(p) || p.touch != null -> Stance.MEETING
    p.tilt != 0f -> Stance.SPIRAL
    else -> Stance.ALONE
}

/** Takes hold of [part] of [p] with a hand at [at], wherever on it that is. */
fun PivotChain.take(p: ChainPivot, part: PivotChain.Part, at: Vec2): PivotChain.Drag = Drag(p, part, at)

/** Everything joined at [p] lets go of it. Whether anything was. */
fun PivotChain.freeAll(p: ChainPivot): Boolean {
    val was = links().size + joints().size
    links().filter { it.from == p.id || it.to == p.id }.forEach { part(it) }
    joints().filter { it.from == p.id || it.to == p.id }.forEach { part(it) }
    return links().size + joints().size < was
}

/** Another like [p], [off] from it, joined to nothing. */
fun PivotChain.copyOf(p: ChainPivot, off: Vec2): ChainPivot = add(p.centre.target + off, angle(p, true), radius(p, true)).also { it.tilt = p.tilt; it.tiltShown = p.tilt; it.folded = p.folded }

/** Everything joined to a pivot growing or shrinking together round its dot. */
class Growing internal constructor(private val chain: PivotChain, private val pieces: List<ChainPivot>, private val about: Vec2) {
    private var now = 1f
    fun to(k: Float) {
        val least = pieces.filter { !it.folded }.minOfOrNull { chain.radius(it, true) } ?: return
        val f = (k.coerceIn(0.1f, 10f) / now).coerceAtLeast(PivotChain.MIN_RADIUS / least)
        now *= f; chain.scale(pieces, PageLie(about * (1f - f), f))
    }
}

/** Null: something it is joined to can't grow with it (an apparatus, or a line on the page). */
fun PivotChain.growing(p: ChainPivot): Growing? = whole(p)?.takeIf { l -> l.none { it.guest != null || it.touch != null || (it.parent ?: 0) < PivotChain.HOST } }?.let { Growing(this, it, p.centre.target) }

/** The apparatus's two legs slide in, its arrow stays. */
fun ApparatusEngine.tuckLegs() = legsIn()
/** The apparatus's piece, among the pivots, or null. */
fun PivotChain.pieceOf(e: ApparatusEngine): ChainPivot? = pivots.firstOrNull { it.guest?.engine === e }

/** [pieces] and all that is between them, carried along by [m] as the page carries them ([slide]). */
internal fun PivotChain.scale(pieces: List<ChainPivot>, m: PageLie) {
    for (p in pieces) { carry(p.centre, m); carry(p.arm.shown, m); p.freeLength *= m.k; p.spot *= m.k; p.pole = m.out(p.pole); p.loop = p.loop?.times(m.k) }
    turnThrough()
}
