package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import dev.voidfemme.hone.core.Turning
import dev.voidfemme.hone.core.ValueSpec

/** The keys of an open flip book: which frame shows, making them, and how they play. */
class FrameKeys(private val page: HonePage, private val changed: () -> Unit) {
    private val c = page.activity
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(c, word, name, lit) { act(); changed() }
    private fun bar(word: String, name: String, lit: () -> Boolean = { false }, act: () -> Unit) = BladeKey(word, view = { key(word, name, lit, act) })

    fun keys(): List<BladeKey> = listOf(
        bar("back", "the frame before") { page.stepFrame(-1) },
        BladeKey("frame", view = { FrameCount(c, page) }),
        bar("next", "the next frame") { page.stepFrame(1) },
        bar("new frame", "new frame") { page.addFrame(false) },
        bar("copy this one", "a new frame like this one") { page.addFrame(true) },
        bar("take out", "take this frame out") { page.takeFrame() },
        bar("play", "play the frames", { page.playingFrames }) { page.playFrames() },
        BladeKey("more", part = ::more),
        bar("done", "done with the frames") { page.closeFrames() })

    private fun more(): List<View> {
        // while the range is dragged it shows where it is; it is set once, when let go
        var held: Double? = null
        val pace = RangeRow(c, "frames a second", "", ValueSpec.Number(Turning.SLOWEST, Turning.FASTEST, whole = true),
            { Math.round(held ?: page.turning.fps).toString() },
            { v, done -> val n = v.toDoubleOrNull()?.takeIf { it in Turning.SLOWEST..Turning.FASTEST }
                if (n == null) "a number from 1 to 30".also { page.host.say("That wants $it.") }
                else { held = if (done) null else n; if (done) { page.setTurning(page.turning.copy(fps = n)); changed() }; null } })
        return listOf(pace,
            Parts.keys(c, listOf(SplitKey(c, "plays", "plays there and back", Halves("once", "sways") { page.turning.sway }) { page.setTurning(page.turning.copy(sway = !page.turning.sway)); changed() },
                key("move earlier", "move this frame earlier") { page.moveFrame(-1) }, key("move later", "move this frame later") { page.moveFrame(1) })),
            Parts.setting(page, "frames-through", "earlier frames that show through") { page.showFrames(); changed() })
    }
}

/** Which frame shows, of how many: as wide whatever it says, so the keys beside it stay where they are. */
@SuppressLint("ViewConstructor")
private class FrameCount(context: Context, private val page: HonePage) : WordKey(context, "", "frame", act = {}) {
    init { isClickable = false; isFocusable = false; gravity = Gravity.CENTER; minWidth = Parts.px(context, 80f); setPadding(0, 0, 0, 0); follow() }
    override fun follow() {
        super.follow()
        @Suppress("UNNECESSARY_SAFE_CALL", "USELESS_ELVIS") val p = page ?: return   // the key's own making calls this before there is one
        typeface = Ui.display; text = "${(p.frames?.at ?: 0) + 1} of ${p.frameCount}"; contentDescription = "frame $text"
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.TextView" }
}
