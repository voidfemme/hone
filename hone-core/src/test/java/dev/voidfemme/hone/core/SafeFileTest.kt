package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** A file is as it was or as it was going to be, whatever happens on the way. */
class SafeFileTest {
    @get:Rule val dir = TemporaryFolder()
    private val f get() = File(dir.root, "page.json")

    @Test fun aSaveThatStopsHalfwayLeavesThePageAsItWas() {
        SafeFile.write(f, "what you wrote")
        val why = runCatching { SafeFile.write(f) { it.write(ByteArray(100_000)); throw IOException("no room left") } }.exceptionOrNull()
        assertEquals("no room left", why?.message)
        assertEquals("what you wrote", f.readText())
        assertEquals("nothing left lying about", listOf("page.json"), dir.root.list()!!.toList())
    }

    @Test fun aFileThatCannotBeReplacedIsNotDeletedToMakeRoom() {
        // something in the way that no file can take the place of
        f.mkdirs(); File(f, "kept").writeText("x")
        assertTrue(runCatching { Packed.write(f, "new", true) }.isFailure)
        assertEquals("x", File(f, "kept").readText())
        assertEquals(1, dir.root.list()!!.size)
    }

    @Test fun twoAtOnceNeverMix() {
        val texts = List(4) { k -> "$k".repeat(40_000 + 9_000 * k) }
        SafeFile.write(f, texts[0])
        val stop = AtomicBoolean(); val wrong = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val look = Thread { while (!stop.get()) { val t = Packed.read(f); if (t !in texts) wrong.add("${t.length} long") } }.apply { start() }
        texts.map { t -> Thread { repeat(40) { runCatching { Packed.write(f, t, it % 2 == 0) }.onFailure { e -> wrong.add(e.toString()) } } }.apply { start() } }.forEach { it.join() }
        stop.set(true); look.join()
        assertEquals(emptyList<String>(), wrong.toList())
        assertEquals(1, dir.root.list()!!.size)
    }

    @Test fun whatNeverFinishedIsSweptUpLater() {
        SafeFile.write(f, "here")
        val old = File(dir.root, "page.json.1-1.part").apply { writeText("h"); setLastModified(System.currentTimeMillis() - 7_200_000L) }
        val now = File(dir.root, "page.json.2-2.part").apply { writeText("h") }
        SafeFile.sweep(dir.root)
        assertFalse(old.exists()); assertTrue("one being written now", now.exists()); assertEquals("here", f.readText())
    }
}
