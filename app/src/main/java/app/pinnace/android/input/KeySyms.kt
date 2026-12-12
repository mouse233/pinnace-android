package app.pinnace.android.input

import android.view.KeyEvent

/**
 * Android hardware key codes to X11 keysyms (protocol v1, section 8). Printable characters use the
 * character itself when it is Latin-1, which keeps the mapping independent of the Mac's layout for
 * punctuation; anything outside Latin-1 must go through the text input instead, so it returns null
 * rather than guessing a keysym.
 */
object KeySyms {

    fun keysymFor(keyCode: Int, unicodeChar: Int): UInt? {
        SPECIAL[keyCode]?.let { return it }
        if (unicodeChar in 0x20..0x7E || unicodeChar in 0xA0..0xFF) return unicodeChar.toUInt()
        if (keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) {
            return ('a'.code + (keyCode - KeyEvent.KEYCODE_A)).toUInt()
        }
        if (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
            return ('0'.code + (keyCode - KeyEvent.KEYCODE_0)).toUInt()
        }
        return null
    }

    private val SPECIAL: Map<Int, UInt> = buildMap {
        put(KeyEvent.KEYCODE_ENTER, 0xFF0Du)
        put(KeyEvent.KEYCODE_NUMPAD_ENTER, 0xFF0Du)
        put(KeyEvent.KEYCODE_SPACE, 0x0020u)
        put(KeyEvent.KEYCODE_TAB, 0xFF09u)
        put(KeyEvent.KEYCODE_ESCAPE, 0xFF1Bu)
        put(KeyEvent.KEYCODE_DEL, 0xFF08u) // Backspace
        put(KeyEvent.KEYCODE_FORWARD_DEL, 0xFFFFu)
        put(KeyEvent.KEYCODE_INSERT, 0xFF63u)
        put(KeyEvent.KEYCODE_MOVE_HOME, 0xFF50u)
        put(KeyEvent.KEYCODE_MOVE_END, 0xFF57u)
        put(KeyEvent.KEYCODE_PAGE_UP, 0xFF55u)
        put(KeyEvent.KEYCODE_PAGE_DOWN, 0xFF56u)
        put(KeyEvent.KEYCODE_DPAD_LEFT, 0xFF51u)
        put(KeyEvent.KEYCODE_DPAD_UP, 0xFF52u)
        put(KeyEvent.KEYCODE_DPAD_RIGHT, 0xFF53u)
        put(KeyEvent.KEYCODE_DPAD_DOWN, 0xFF54u)
        put(KeyEvent.KEYCODE_SHIFT_LEFT, 0xFFE1u)
        put(KeyEvent.KEYCODE_SHIFT_RIGHT, 0xFFE2u)
        put(KeyEvent.KEYCODE_CTRL_LEFT, 0xFFE3u)
        put(KeyEvent.KEYCODE_CTRL_RIGHT, 0xFFE4u)
        put(KeyEvent.KEYCODE_ALT_LEFT, 0xFFE9u)
        put(KeyEvent.KEYCODE_ALT_RIGHT, 0xFFEAu)
        put(KeyEvent.KEYCODE_META_LEFT, 0xFFE7u)
        put(KeyEvent.KEYCODE_META_RIGHT, 0xFFE8u)
        put(KeyEvent.KEYCODE_CAPS_LOCK, 0xFFE5u)
        put(KeyEvent.KEYCODE_NUM_LOCK, 0xFF7Fu)
        put(KeyEvent.KEYCODE_SYSRQ, 0xFF15u)
        put(KeyEvent.KEYCODE_BREAK, 0xFF13u)
        for (index in 0 until 12) {
            put(KeyEvent.KEYCODE_F1 + index, (0xFFBEu + index.toUInt()))
        }
    }
}
