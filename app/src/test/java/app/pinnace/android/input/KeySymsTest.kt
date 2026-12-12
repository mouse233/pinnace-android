package app.pinnace.android.input

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeySymsTest {

    @Test
    fun lettersUseTheirAsciiKeysym() {
        assertEquals(0x61u, KeySyms.keysymFor(KeyEvent.KEYCODE_A, 0x61))
        assertEquals(0x7Au, KeySyms.keysymFor(KeyEvent.KEYCODE_Z, 0x7A))
    }

    @Test
    fun digitsAndPunctuationUseTheTypedCharacter() {
        assertEquals(0x35u, KeySyms.keysymFor(KeyEvent.KEYCODE_5, 0x35))
        assertEquals(0x2Eu, KeySyms.keysymFor(KeyEvent.KEYCODE_PERIOD, 0x2E))
        assertEquals(0x3Eu, KeySyms.keysymFor(KeyEvent.KEYCODE_PERIOD, 0x3E))
    }

    @Test
    fun nonPrintableKeysUseX11Keysyms() {
        assertEquals(0xFF0Du, KeySyms.keysymFor(KeyEvent.KEYCODE_ENTER, '\n'.code))
        assertEquals(0x0020u, KeySyms.keysymFor(KeyEvent.KEYCODE_SPACE, 0))
        assertEquals(0xFF08u, KeySyms.keysymFor(KeyEvent.KEYCODE_DEL, 0))
        assertEquals(0xFF51u, KeySyms.keysymFor(KeyEvent.KEYCODE_DPAD_LEFT, 0))
        assertEquals(0xFFE1u, KeySyms.keysymFor(KeyEvent.KEYCODE_SHIFT_LEFT, 0))
        assertEquals(0xFFC2u, KeySyms.keysymFor(KeyEvent.KEYCODE_F5, 0))
    }

    @Test
    fun charactersOutsideLatin1NeedTheTextPath() {
        assertNull(KeySyms.keysymFor(KeyEvent.KEYCODE_UNKNOWN, 0x4E2D))
    }
}
