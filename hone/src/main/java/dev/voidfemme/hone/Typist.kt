package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * Typing straight onto the page: what the keyboard on the screen talks to, and where a real one's
 * keys go. Words to be written in your own hand are written one at a time, at the space after them.
 */
@SuppressLint("ViewConstructor")
class Typist(context: Context, private val page: HonePage, private val typed: () -> Unit) : View(context) {
    private var composing = ""
    /** A word on its way in your own hand. */
    private var word = StringBuilder()

    init { isFocusable = true; isFocusableInTouchMode = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false }

    /** The keyboard comes up. */
    fun begin() { requestFocus(); context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }
    fun end() { flush(); if (isFocused) { clearFocus(); context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0) } }

    fun type(ch: Char) {
        if (page.liveTyping()) page.typeKey(ch)
        else if (ch.isWhitespace()) { flush(); if (ch == '\n') page.typeKey('\n') }
        else { word.append(ch); page.host.say("$word…") }
        typed()
    }
    fun back() { if (word.isNotEmpty()) { word.setLength(word.length - 1); page.host.say(if (word.isEmpty()) "" else "$word…") } else page.deleteAtCaret(behind = true); typed() }
    fun ahead() { flush(); page.deleteAtCaret(behind = false); typed() }
    private fun flush() { if (word.isNotEmpty()) { page.enqueueTyped(word.toString()); word.setLength(0) } }

    /** A key of a real keyboard. False: not one for typing. */
    fun key(code: Int, e: KeyEvent): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DEL -> back()
            KeyEvent.KEYCODE_FORWARD_DEL -> ahead()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> type('\n')
            KeyEvent.KEYCODE_DPAD_LEFT -> { flush(); page.nudgeCaret(-1); typed() }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { flush(); page.nudgeCaret(1); typed() }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                val c = page.cursor ?: return false
                flush()
                // the nearest line of words that way
                val up = code == KeyEvent.KEYCODE_DPAD_UP; val mine = c.centerY()
                val rows = page.shownWords.filter { it.line >= 0 }.groupBy { it.line }.values.map { r -> (r.minOf { it.box.top } + r.maxOf { it.box.bottom }) / 2 }
                val y = if (up) rows.filter { it < c.top }.maxOrNull() else rows.filter { it > c.bottom }.minOrNull()
                if (y != null && y != mine) { page.dropCaret(c.centerX(), y, true); typed() }
            }
            else -> { val u = e.unicodeChar; if (e.isCtrlPressed || e.isMetaPressed || u !in 32..0xffff) return false; type(u.toChar()) }
        }
        return true
    }

    override fun onCheckIsTextEditor() = true
    override fun onCreateInputConnection(out: EditorInfo): InputConnection {
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        out.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_ENTER_ACTION
        composing = ""
        return object : BaseInputConnection(this, false) {
            /** What was being composed becomes [t]: only what differs is taken back and typed. */
            private fun put(t: String) {
                val same = t.commonPrefixWith(composing).length
                repeat(composing.length - same) { back() }
                for (ch in t.substring(same)) type(ch)
            }
            override fun commitText(t: CharSequence, cursor: Int): Boolean { put(t.toString()); composing = ""; return true }
            override fun setComposingText(t: CharSequence, cursor: Int): Boolean { put(t.toString()); composing = t.toString(); return true }
            override fun finishComposingText(): Boolean { composing = ""; return true }
            override fun deleteSurroundingText(before: Int, after: Int): Boolean { composing = ""; repeat(before) { back() }; repeat(after) { ahead() }; return true }
            override fun sendKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_DOWN) key(e.keyCode, e); return true }
            override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence = composing.takeLast(n)
            override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = ""
        }
    }
}
