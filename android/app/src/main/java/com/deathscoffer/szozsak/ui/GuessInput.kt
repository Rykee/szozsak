package com.deathscoffer.szozsak.ui

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.deathscoffer.szozsak.game.Key
import com.deathscoffer.szozsak.game.composingKeys
import com.deathscoffer.szozsak.game.letterFromKey

/**
 * An invisible view that takes the guess from the phone's own keyboard and turns it into keys: letters, space to
 * collapse a letter pair, backspace, and the keyboard's send key. It keeps no text of its own, so the keyboard
 * always sees an empty field: every backspace arrives as a key press, and the row on the board is the only copy
 * of what was typed. It asks for a field with no suggestions, so keyboards commit each key as it is pressed.
 */
class GuessInputView(context: Context) : View(context) {
    var onKey: (Key) -> Unit = {}

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    /** Opens the phone's keyboard for this view. */
    fun showKeyboard() {
        requestFocus()
        context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, 0)
    }

    fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        return Connection()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = keyOf(event)?.let { onKey(it); true } ?: super.onKeyDown(keyCode, event)

    /** A hardware key, or a key event a keyboard sent instead of text. */
    private fun keyOf(event: KeyEvent): Key? = when (event.keyCode) {
        KeyEvent.KEYCODE_DEL -> Key.Backspace
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Key.Enter
        KeyEvent.KEYCODE_SPACE -> Key.Collapse
        else -> event.unicodeChar.takeIf { it > 0 }?.let { letterFromKey(String(Character.toChars(it))) }?.let(Key::Letter)
    }

    private inner class Connection : BaseInputConnection(this@GuessInputView, false) {
        /** What the keyboard is composing but has not committed, as it last sent it. */
        private var composing: CharSequence = ""

        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            val keys = composingKeys(composing, text)
            composing = ""
            keys.forEach(onKey)
            return true
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
            val keys = composingKeys(composing, text)
            composing = text.toString()
            keys.forEach(onKey)
            return true
        }

        override fun finishComposingText(): Boolean {
            composing = ""
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            repeat(beforeLength.coerceAtLeast(1)) { onKey(Key.Backspace) }
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) keyOf(event)?.let(onKey)
            return true
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            onKey(Key.Enter)
            return true
        }
    }
}
