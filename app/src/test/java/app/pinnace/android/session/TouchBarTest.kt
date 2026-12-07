package app.pinnace.android.session

import app.pinnace.core.ffi.TouchBarButton
import app.pinnace.core.ffi.TouchBarItem
import app.pinnace.core.ffi.TouchBarSlider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchBarTest {

    @Test
    fun `an app without a touch bar maps to no entries`() {
        assertTrue(emptyList<TouchBarItem>().toTouchBarEntries().isEmpty())
    }

    @Test
    fun `buttons keep their path, labels and state`() {
        val button = TouchBarButton(
            path = listOf(1L, 2L),
            title = "Back",
            symbol = "chevron.left",
            color = null,
            isEnabled = true,
            isSelected = false,
        )
        val entries = listOf<TouchBarItem>(TouchBarItem.Buttons(listOf(button)))
            .toTouchBarEntries()
        val mapped = (entries.single() as TouchBarEntry.Buttons).buttons.single()
        assertEquals(listOf(1, 2), mapped.path)
        assertEquals("Back", mapped.title)
        assertEquals("chevron.left", mapped.symbol)
        assertNull(mapped.color)
        assertTrue(mapped.enabled)
        assertEquals(false, mapped.selected)
    }

    @Test
    fun `a scrubber keeps its id and its buttons`() {
        val tab = TouchBarButton(
            path = listOf(4L),
            title = "Tab",
            color = 0x00FF00u,
            isSelected = true,
        )
        val entries = listOf<TouchBarItem>(
            TouchBarItem.Scrubber(id = listOf(2L, 3L), items = listOf(tab)),
        ).toTouchBarEntries()
        val mapped = entries.single() as TouchBarEntry.Scrubber
        assertEquals(listOf(2, 3), mapped.id)
        assertEquals("Tab", mapped.items.single().title)
        assertEquals(0x00FF00L, mapped.items.single().color)
        assertEquals(true, mapped.items.single().selected)
    }

    @Test
    fun `a slider value is clamped to the protocol range`() {
        val slider = TouchBarSlider(
            path = listOf(3L),
            title = "Volume",
            value = 1.4,
            color = 0xFF0000u,
        )
        val entries = listOf<TouchBarItem>(TouchBarItem.Slider(slider)).toTouchBarEntries()
        val mapped = (entries.single() as TouchBarEntry.Slider).slider
        assertEquals(listOf(3), mapped.path)
        assertEquals("Volume", mapped.title)
        assertEquals(1.0, mapped.value, 0.0)
        assertEquals(0xFF0000L, mapped.color)
    }
}
