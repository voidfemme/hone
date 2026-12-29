package dev.voidfemme.hone

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pages made one straight after another, while the ones before are still being written. */
class NewPagesTest : OnScreen() {
    @Test fun eachHasAnIdOfItsOwn() {
        val made = List(1500) { page.makeDoc("Page $it") }
        assertEquals("two pages with one id: the second takes the place of the first", made.size, made.toSet().size)
        wait("them to be written") { DocIo.waiting().isEmpty() }
        val store = Engine.get(page.activity).store
        for (k in made.indices step 97) assertEquals("Page $k", store.loadDoc(made[k]).meta.title)
    }
}
