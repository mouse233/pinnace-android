package app.pinnace.android.remote

import android.content.Context
import app.pinnace.android.data.KeystoreAesGcm
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One small secret-bearing file, sealed with a non-exportable Android Keystore AES-GCM key.
 *
 * Used for the Tailnet state (which contains the node's private keys) and the Cloudflare OAuth
 * tokens. The plaintext never enters DataStore, logs or a diagnostics report. A file that can no
 * longer be decrypted, as after a Keystore reset, is deleted and reported as absent.
 */
internal class SecretStore(
    context: Context,
    fileName: String,
    private val alias: String,
) {
    private val directory = File(context.filesDir, "remote")
    private val file = File(directory, fileName)
    private val mutex = Mutex()

    suspend fun read(): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) return@withLock null
            try {
                String(KeystoreAesGcm.decrypt(alias, file.readBytes()), Charsets.UTF_8)
            } catch (_: Exception) {
                file.delete()
                null
            }
        }
    }

    suspend fun write(value: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.mkdirs()
            val encrypted = KeystoreAesGcm.encrypt(alias, value.toByteArray(Charsets.UTF_8))
            val temporary = File(directory, "${file.name}.tmp")
            temporary.writeBytes(encrypted)
            if (!temporary.renameTo(file)) {
                file.writeBytes(encrypted)
                temporary.delete()
            }
        }
    }

    suspend fun delete() = withContext(Dispatchers.IO) {
        mutex.withLock { file.delete() }
    }

    /** Deletes the file and its Keystore key, so the next write starts with a fresh key. */
    suspend fun reset() = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.delete()
            try {
                KeystoreAesGcm.deleteKey(alias)
            } catch (_: Exception) {
                // A key that cannot even be deleted is replaced on the next write or stays unusable.
            }
        }
    }
}
