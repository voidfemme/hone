package dev.voidfemme.hone

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Words held on screen (and the word being written) go in where they were written before
 * anything that moves the cursor or changes the text around it: a tray key, a tap on the
 * page, a cursor key, undo, a selection. Without that they went in later, at wherever the
 * cursor had moved to, or after a ↵ or a delete meant to come after them.
 */
class HeldWordsGoInFirstTest {
    private val src = File("src/main/java/dev/voidfemme/hone/DocActivity.kt").readText()

    /** The body of `fun [name]` up to the next function: it must call putInWriting(). */
    private fun callsIt(name: String): Boolean {
        val at = Regex("""fun $name\(""").find(src)?.range?.last ?: return false
        val next = Regex("""\n    (private |override )?fun """).find(src, at)?.range?.first ?: src.length
        return src.substring(at, next).contains("putInWriting()")
    }

    @Test fun actionsThatMoveTheCursorPutHeldWordsInFirst() {
        val missing = listOf("tapKey", "dropCaret", "caretAtEnd", "tab", "deleteAtCaret", "undoLast").filterNot { callsIt(it) }
        assertTrue("these don't put held words in first: $missing", missing.isEmpty())
        // the page's own taps and selection
        for (hook in listOf("onTapEmpty", "onTapWord", "onSelection"))
            assertTrue("$hook doesn't put held words in first", Regex("""$hook = \{[^\n]*putInWriting\(\)""").containsMatchIn(src))
    }
}
