package dev.voidfemme.hone.core.apparatus

import org.junit.Test
import kotlin.math.PI

/** What each further arm of a gear chain costs: per frame, for the dashed preview, and for one whole curve. Prints only. */
class ArmsBench {
    private val bean = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    private fun bytes() = bean.getThreadAllocatedBytes(Thread.currentThread().id)

    /** [arms] pieces, tip on dot, in a zigzag; the second and later turn at [speeds]. */
    private fun chain(arms: Int, speeds: List<String>): PivotChain {
        val chain = PivotChain()
        val dots = (0 until arms).map { Vec2(300f + 60f * it, 600f + if (it % 2 == 1) 25f else 0f) }
        val all = dots.map { chain.add(it, 0f, 40f) }
        chain.settleNow()
        for (k in 0 until arms - 1) {
            val d = chain.beginDrag(chain.tip(all[k]) - Vec2(3f, 0f))!!
            d.move(chain.centre(all[k + 1]) - Vec2(3f, 0f)); chain.settleNow()
            check(all[k].next == all[k + 1].id)
            chain.setSpeed(all[k + 1], Speed.parse(speeds[k])!!)
        }
        return chain
    }

    /** Best of a few runs: µs and bytes a frame of four pen samples. */
    private fun frames(make: () -> Pair<PivotChain.PenRide, (Int) -> Vec2>): Pair<Double, Long> {
        var best = Double.MAX_VALUE; var mem = 0L
        repeat(12) {
            val (ride, pen) = make()
            val b = bytes(); val t = System.nanoTime()
            for (f in 0 until 200) for (s in 0 until 4) ride.move(pen(f * 4 + s + 1))
            best = minOf(best, (System.nanoTime() - t) / 200e3); mem = (bytes() - b) / 200
        }
        return best to mem
    }

    @Test fun arms() {
        for ((name, speeds) in listOf(
            "clicked speeds" to listOf("-2", "3", "-3/2", "1/2", "-3"),
            "typed fractions" to listOf("-4/3", "7/5", "-9/7", "12/11", "-15/13"),
            "dragged by hand" to listOf("-1.714", "2.333", "-1.137", "0.871", "-2.419"),
        )) {
            println(name)
            for (arms in 2..6) {
                val c = chain(arms, speeds)
                val lead = c.leads().single()
                val g = c.gearsOf(lead)!!
                val circle = c.leadCircle(lead)!!
                val (us, mem) = frames {
                    val k = chain(arms, speeds)
                    k.startLinkedRide(circle.c + Vec2.fromAngle(g.tips(0.0)[0].minus(circle.c).angle()) * circle.r)!! to
                        { n -> circle.c + Vec2.fromAngle(g.tips(0.0)[0].minus(circle.c).angle() + n * 0.012f) * circle.r }
                }
                // the last arrow pulled along by its tip
                val (pull, pullMem) = frames { chain(arms, speeds).startLinkedRide(g.pen(0.0))!! to { n -> g.pen(n * 0.002) } }
                var best = Long.MAX_VALUE
                repeat(12) { val t = System.nanoTime(); g.curve(); best = minOf(best, System.nanoTime() - t) }
                val turns = Speed.closingTurns(g.turning.map { it.speed })
                val whole = turns!! * 2 * PI / g.step
                println("  %d arms: round the circle %6.1f us %6d B a frame | by the tip %7.1f us %7d B | preview %6.2f ms | closes in %.3g turns = %.3g points, one turn %.0f points"
                    .format(arms, us, mem, pull, pullMem, best / 1e6, turns.toDouble(), whole, 2 * PI / g.step))
            }
        }
    }
}
