package dev.voidfemme.hone

import dev.voidfemme.hone.core.*

/** Release builds: the recognition log does not exist. See src/debug for the real one. */
object RecognitionLog {
    @Suppress("UNUSED_PARAMETER")
    fun read(store: PageStore, docId: String, w: DocWord, matcher: String, offered: List<Reading>, scored: List<Reader.Scored>, shown: String?, unsure: Boolean) {}
    @Suppress("UNUSED_PARAMETER")
    fun label(store: PageStore, docId: String, w: DocWord, now: List<String>) {}
}
