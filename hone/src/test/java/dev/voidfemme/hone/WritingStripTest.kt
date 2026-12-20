package dev.voidfemme.hone

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * `strip` is the tray's band of keys and is always there; the writing strip (Put in) is
 * `writeStrip`. Checking `strip` for null meant "the writing strip is open" before the
 * tray came in, and after it, every stroke waited for Put in and nothing went into the
 * document until the app was paused. No check of `strip` against null may come back.
 */
class WritingStripTest {
    @Test fun theTrayStripIsNeverTakenForTheWritingStrip() {
        val src = File("src/main/java/dev/voidfemme/hone/DocActivity.kt").readText()
        val bad = Regex("""(?<![A-Za-z_.])strip\s*[!=]=\s*null""").findAll(src).map { m ->
            src.substring(0, m.range.first).count { it == '\n' } + 1
        }.toList()
        assertTrue("strip (the tray's) checked against null at DocActivity.kt lines $bad", bad.isEmpty())
    }
}
