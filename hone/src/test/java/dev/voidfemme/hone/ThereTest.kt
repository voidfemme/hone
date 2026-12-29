package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A document that is there is never taken for gone, even in the moment its file is being replaced. */
class ThereTest : OnScreen() {
    @Test fun aPageBeingSavedIsStillThere() {
        val store = page.library.store; val ids = (1..40).map { page.makeDoc("page $it") }
        var stored = false; DocIo.run({}) { stored = true }; wait("them stored") { stored }
        val stop = java.util.concurrent.atomic.AtomicBoolean()
        val saving = Thread { while (!stop.get()) for (id in ids) store.saveDoc(Doc.empty(id)) }.apply { start() }
        var missed = 0; var listMissed = 0
        try { val end = System.nanoTime() + 2_000_000_000L; while (System.nanoTime() < end) { for (id in ids) if (!DocIo.exists(store, id)) missed++; listMissed += ids.size - store.docIds().count { it in ids } } } finally { stop.set(true); saving.join() }
        println("a list of the folder missed $listMissed")
        assertEquals(0, missed)
        page.deleteDoc(ids[0]); assertFalse(DocIo.exists(store, ids[0])); assertTrue(DocIo.exists(store, ids[1])); assertFalse(DocIo.exists(store, "doc-999999"))
    }
}
