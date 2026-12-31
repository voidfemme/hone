package dev.voidfemme.hone.core.link

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** vimwiki-hone in a real Neovim, over the network, with Hone's own end. Left out where there is no Neovim or curl (or say where: HONE_NVIM). */
class PluginTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun thePluginAndTheTabletAgree() {
        val nvim = System.getenv("HONE_NVIM") ?: "nvim"
        fun runs(vararg c: String) = runCatching { ProcessBuilder(*c, "--version").redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor() == 0 }.getOrDefault(false)
        assumeTrue("no Neovim", runs(nvim)); assumeTrue("no curl", runs("curl"))
        val plugin = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "vimwiki-hone") }.first { it.isDirectory }
        val p = ProcessBuilder(nvim, "--clean", "--headless", "-l", File(plugin, "test/all.lua").path).redirectErrorStream(true)
        p.environment().let {
            it["HONE_TABLET"] = listOf(File(System.getProperty("java.home"), "bin/java").path, "-cp", System.getProperty("java.class.path"), TabletForTests::class.java.name).joinToString("\n")
            it["HONE_TMP"] = tmp.root.path; it["XDG_DATA_HOME"] = File(tmp.root, "data").path; it["XDG_STATE_HOME"] = File(tmp.root, "state").path
        }
        val r = p.start(); val said = r.inputStream.bufferedReader().readText()
        println(said); assertEquals(said, 0, r.waitFor())
    }
}
