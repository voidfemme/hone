package dev.voidfemme.hone

import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.Follow
import dev.voidfemme.hone.core.Live
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.liveFigures
import dev.voidfemme.hone.core.withLive
import org.junit.Assert.assertEquals
import org.junit.Test

/** A live drawing is saved with its frames, and shown by its own layer. */
class LiveLayerTest : Drawers() {
    @Test fun savedAndShown() {
        press("draw"); ink(onPage(300f, 300f), onPage(400f, 300f), onPage(400f, 400f), onPage(300f, 400f), onPage(300f, 300f)); idle(3000)
        val f = page.document.allFigures().single()
        val live = Live(follow = Follow(Binding.PageValue("x"), Follow.How.TURN, Vec(1.5, 2.0)), frames = listOf(f.strokes.map { it.withPoints(it.points.map { p -> p.copy(x = p.x + 40f) }, it.tags) }))
        val edit = HonePage::class.java.getDeclaredMethod("edit", kotlin.jvm.functions.Function0::class.java).apply { isAccessible = true }
        val doc = HonePage::class.java.getDeclaredField("doc").apply { isAccessible = true }
        edit.invoke(page, { doc.set(page, page.document.withLive(f.id, null, live)) }); idle(500)
        val layer = views().filterIsInstance<LiveLayer>().single()
        assertEquals(f.id, layer.entries.single().live!!.figure.id); picture("live-layer")
        val store = Engine.get(page.activity).store
        store.saveDoc(page.document); val back = store.loadDoc(page.document.id).liveFigures().single()
        assertEquals(live.follow, back.live[0].follow); assertEquals(f.strokes[0].points.size, back.live[0].frames[0][0].points.size)
    }
}
