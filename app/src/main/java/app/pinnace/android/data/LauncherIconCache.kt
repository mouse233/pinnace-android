package app.pinnace.android.data

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The app icons the host has sent, kept on disk between sessions.
 *
 * A launcher request carries the paths of the icons the client already has, so a session that
 * remembers them makes the host send only the missing ones instead of the whole app library. A
 * cold start used to spend seconds on encoding and sending 150+ icons before the first window
 * preview arrived; this cache removes that wait.
 *
 * Icons are UI resources, not screen content: unlike host previews they are safe to keep on disk,
 * in app-private storage (the app is excluded from backup). The protocol has no icon revision, so
 * an entry older than [maxAgeMillis] is dropped and fetched again on the next request, and paths
 * the host no longer lists are removed by [prune].
 */
class LauncherIconCache(
    private val root: File,
    private val maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Every icon kept for [profileId], keyed by bundle path, skipping entries past their age. */
    suspend fun load(profileId: String): Map<String, ByteArray> = withContext(Dispatchers.IO) {
        val files = profileDir(profileId).listFiles() ?: return@withContext emptyMap()
        val now = clock()
        val icons = HashMap<String, ByteArray>(files.size)
        for (file in files) {
            if (!file.isFile || !file.name.endsWith(FILE_SUFFIX)) continue
            val entry = read(file)
            if (entry == null || now - file.lastModified() > maxAgeMillis) {
                file.delete()
                continue
            }
            icons[entry.first] = entry.second
        }
        icons
    }

    /** Keeps [icons] for [profileId]; each write refreshes its age. */
    suspend fun store(profileId: String, icons: Map<String, ByteArray>) {
        if (icons.isEmpty()) return
        withContext(Dispatchers.IO) {
            val dir = profileDir(profileId)
            if (!dir.isDirectory && !dir.mkdirs()) return@withContext
            for ((path, png) in icons) write(dir, path, png)
        }
    }

    /**
     * Drops every kept icon whose path is not in [keep]. Called with the app list from a complete
     * launcher snapshot, so icons of apps the Mac no longer has do not sit on disk forever.
     */
    suspend fun prune(profileId: String, keep: Set<String>) {
        withContext(Dispatchers.IO) {
            val files = profileDir(profileId).listFiles() ?: return@withContext
            for (file in files) {
                if (!file.isFile || !file.name.endsWith(FILE_SUFFIX)) continue
                // Only the path header is needed; the picture bytes stay on disk unread.
                val path = readPath(file)
                if (path == null || path !in keep) file.delete()
            }
        }
    }

    private fun profileDir(profileId: String) = File(root, digest(profileId))

    private fun write(dir: File, path: String, png: ByteArray) {
        val name = digest(path)
        val temp = File(dir, name + TEMP_SUFFIX)
        val target = File(dir, name + FILE_SUFFIX)
        try {
            temp.outputStream().use { output ->
                val encodedPath = path.toByteArray(Charsets.UTF_8)
                output.write(ByteBuffer.allocate(4).putInt(encodedPath.size).array())
                output.write(encodedPath)
                output.write(png)
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } catch (_: IOException) {
            temp.delete()
        }
    }

    private fun read(file: File): Pair<String, ByteArray>? = try {
        file.inputStream().use { input ->
            val path = readPath(input) ?: return null
            val png = input.readBytes()
            if (png.isEmpty()) null else path to png
        }
    } catch (_: IOException) {
        null
    }

    /** The bundle path in a stored icon's header, without reading the picture that follows. */
    private fun readPath(file: File): String? = try {
        file.inputStream().use { input ->
            val path = readPath(input)
            if (path == null || input.read() < 0) null else path
        }
    } catch (_: IOException) {
        null
    }

    private fun readPath(input: java.io.InputStream): String? {
        val header = ByteArray(4)
        if (input.read(header) != 4) return null
        val length = ByteBuffer.wrap(header).int
        if (length <= 0 || length > MAX_PATH_BYTES) return null
        val path = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(path, offset, length - offset)
            if (read <= 0) return null
            offset += read
        }
        return String(path, Charsets.UTF_8)
    }

    private fun digest(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private companion object {
        const val FILE_SUFFIX = ".bin"
        const val TEMP_SUFFIX = ".tmp"
        const val MAX_PATH_BYTES = 4096

        /** The protocol carries no icon revision, so entries are refreshed after this long. */
        const val DEFAULT_MAX_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}
