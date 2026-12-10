package app.pinnace.android.ui.remote

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class KeyedBlobsTest {

    @Test
    fun `updateFrom updates added and replaced keys and clears removed ones`() {
        val blobs = KeyedBlobs<String>()
        assertNull(blobs["/Applications/Notes.app"])

        val notesIcon = byteArrayOf(1, 2, 3)
        val mailIcon = byteArrayOf(4, 5, 6)
        blobs.updateFrom(mapOf("/Applications/Notes.app" to notesIcon, "/Applications/Mail.app" to mailIcon))

        assertSame(notesIcon, blobs["/Applications/Notes.app"])
        assertSame(mailIcon, blobs["/Applications/Mail.app"])
        assertNull(blobs["/Applications/Safari.app"])

        val updatedMailIcon = byteArrayOf(7, 8, 9)
        blobs.updateFrom(mapOf("/Applications/Mail.app" to updatedMailIcon))

        assertNull(blobs["/Applications/Notes.app"])
        assertSame(updatedMailIcon, blobs["/Applications/Mail.app"])
    }
}
