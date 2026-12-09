package app.pinnace.android.data

import android.content.Context
import app.pinnace.wireguard.WireGuardTunnel
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Stores each tunnel's full configuration — including its private key and any
 * preshared keys — sealed with a non-exportable Android Keystore AES-GCM key in
 * app-private storage. The plaintext never enters DataStore, logs, caches or a
 * diagnostics report.
 *
 * The tunnel list's display metadata lives in [WireGuardRepository]; this class
 * only holds the secret-bearing document.
 */
class WireGuardConfigStore(context: Context) {

    private val directory = File(context.filesDir, "wireguard")
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun save(tunnel: WireGuardTunnel) = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.mkdirs()
            val encrypted = KeystoreAesGcm.encrypt(
                ALIAS,
                json.encodeToString(WireGuardTunnel.serializer(), tunnel).toByteArray(Charsets.UTF_8),
            )
            val file = fileFor(tunnel.id)
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeBytes(encrypted)
            if (!temporary.renameTo(file)) {
                file.writeBytes(encrypted)
                temporary.delete()
            }
        }
    }

    /**
     * Reads one tunnel, or null when it is gone or can no longer be decrypted
     * (as after a Keystore reset). An unreadable file is deleted so the list does
     * not keep offering a dead configuration.
     */
    suspend fun load(id: String): WireGuardTunnel? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = fileFor(id)
            if (!file.exists()) return@withLock null
            try {
                json.decodeFromString<WireGuardTunnel>(
                    String(KeystoreAesGcm.decrypt(ALIAS, file.readBytes()), Charsets.UTF_8),
                )
            } catch (_: Exception) {
                file.delete()
                null
            }
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock { fileFor(id).delete() }
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.deleteRecursively()
            KeystoreAesGcm.deleteKey(ALIAS)
        }
    }

    private fun fileFor(id: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$digest.bin")
    }

    private companion object {
        const val ALIAS = "pinnace.wireguard.config.v1"
    }
}
