package app.pinnace.android.data

import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LauncherIconCacheTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun cache(maxAgeMillis: Long = Long.MAX_VALUE) =
        LauncherIconCache(File(folder.root, "icons"), maxAgeMillis)

    private val notes = "/Applications/Notes.app"
    private val mail = "/Applications/Mail.app"

    @Test
    fun `stored icons come back for the same profile only`() = runBlocking {
        val cache = cache()
        cache.store("host-a", mapOf(notes to byteArrayOf(1, 2, 3)))

        assertArrayEquals(byteArrayOf(1, 2, 3), cache.load("host-a")[notes])
        assertTrue("another host starts empty", cache.load("host-b").isEmpty())
    }

    @Test
    fun `storing a path again replaces its picture`() = runBlocking {
        val cache = cache()
        cache.store("host-a", mapOf(notes to byteArrayOf(1)))
        cache.store("host-a", mapOf(notes to byteArrayOf(2, 3)))

        assertEquals(1, cache.load("host-a").size)
        assertArrayEquals(byteArrayOf(2, 3), cache.load("host-a")[notes])
    }

    @Test
    fun `pruning drops icons the host no longer lists`() = runBlocking {
        val cache = cache()
        cache.store("host-a", mapOf(notes to byteArrayOf(1), mail to byteArrayOf(2)))

        cache.prune("host-a", keep = setOf(notes))

        assertEquals(setOf(notes), cache.load("host-a").keys)
    }

    @Test
    fun `an entry older than its age is dropped and fetched again`() = runBlocking {
        val cache = cache(maxAgeMillis = 60_000)
        cache.store("host-a", mapOf(notes to byteArrayOf(1)))
        val profileDir = File(folder.root, "icons").listFiles()!!.single()
        val icon = profileDir.listFiles()!!.single()
        icon.setLastModified(System.currentTimeMillis() - 61_000)

        assertTrue(cache.load("host-a").isEmpty())
    }

    @Test
    fun `a half-written temp file is ignored`() = runBlocking {
        val cache = cache()
        cache.store("host-a", mapOf(notes to byteArrayOf(1)))
        val dir = folder.root.resolve("icons").listFiles()!!.single()
        File(dir, "leftover.bin.tmp").writeBytes(byteArrayOf(9, 9))

        assertEquals(setOf(notes), cache.load("host-a").keys)
    }

    @Test
    fun `pruning drops an icon whose picture bytes are missing`() = runBlocking {
        val cache = cache()
        cache.store("host-a", mapOf(notes to byteArrayOf(1)))
        val dir = folder.root.resolve("icons").listFiles()!!.single()
        val icon = dir.listFiles()!!.single { it.name.endsWith(".bin") }
        val pathBytes = notes.toByteArray(Charsets.UTF_8)
        icon.writeBytes(ByteBuffer.allocate(4).putInt(pathBytes.size).array() + pathBytes)

        cache.prune("host-a", keep = setOf(notes))

        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".bin") })
    }
}
