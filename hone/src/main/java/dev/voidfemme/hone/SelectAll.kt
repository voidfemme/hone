package dev.voidfemme.hone

/** What "select all" picks: every word and drawing laid out, except those on locked or hidden layers. */
object SelectAll {
    /**
     * [shown] are the keys laid out, in page order (a page layout's pages, boxes and tables
     * included); [passThrough] are the keys on locked layers. Hidden layers aren't laid out,
     * so their keys are never in [shown].
     */
    fun keys(shown: List<String>, passThrough: Set<String>): Set<String> =
        shown.filterTo(LinkedHashSet()) { it !in passThrough }
}
