package dev.voidfemme.hone.core.wiki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Android reads patterns with an engine of its own, which these tests don't have: what differs there is kept out. */
class RxTest {
    @Test fun whatDiffersOnAndroidIsSpelledOut() {
        assertEquals("[ \\t\\n\\x0B\\f\\r]*\\{\\{([^{}|$]+)\\}\\}a{1,2}", rx("\\s*\\{\\{([^{}|$]+)}}a{1,2}").pattern)
        assertEquals("[^a \\t\\n\\x0B\\f\\r0-9]\\\\s[^ \\t\\n\\x0B\\f\\r]", rx("[^a\\s\\d]\\\\s\\S").pattern)
        for (p in listOf("\\w", "a\\b", "[\\S]", "{a}")) assertThrows(IllegalArgumentException::class.java) { rx(p) }
    }

    /** A "}" that closes nothing ends the app there with an error, only on the tablet. */
    @Test fun noPatternInHoneHasALoneBrace() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val literal = Regex("Regex\\((?:\"\"\"(.*?)\"\"\"|\"((?:[^\"\\\\]|\\\\.)*)\")", RegexOption.DOT_MATCHES_ALL)
        var n = 0
        for (m in listOf("inkcore", "hone-core", "hone")) for (f in File(root, "$m/src/main").walk().filter { it.extension == "kt" }) for (l in literal.findAll(f.readText())) {
            n++; val p = l.groupValues[1].ifEmpty { l.groupValues[2].replace("\\\\", "\\") }
            assertTrue("${f.name}: $p", closed(p))
        }
        assertTrue("$n looked at", n > 30)
        assertTrue(closed("a{2}[}]\\}")); assertTrue(!closed("\\{a}"))
    }
    private fun closed(p: String): Boolean {
        var i = 0; var set = false; var open = false
        while (i < p.length) {
            when (p[i]) { '\\' -> i++; '[' -> set = true; ']' -> set = false; '{' -> if (!set) open = true; '}' -> if (!set) { if (!open) return false; open = false } }
            i++
        }
        return true
    }
}
