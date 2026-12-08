package app.pinnace.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class IdentityArchiveTest {

    private val payload = ByteArray(64) { (it * 7).toByte() }

    @Test
    fun sealsAndOpensWithThePassphrase() {
        val archive = IdentityArchive.seal(payload, "correct horse".toCharArray(), rounds = 1_000)
        assertArrayEquals(payload, IdentityArchive.open(archive, "correct horse".toCharArray()))
    }

    @Test
    fun aDifferentPassphraseCannotOpenIt() {
        val archive = IdentityArchive.seal(payload, "correct horse".toCharArray(), rounds = 1_000)
        assertThrows(IdentityArchive.InvalidArchiveException::class.java) {
            IdentityArchive.open(archive, "wrong horse".toCharArray())
        }
    }

    @Test
    fun tamperingIsDetected() {
        val archive = IdentityArchive.seal(payload, "correct horse".toCharArray(), rounds = 1_000)
        archive[archive.lastIndex] = (archive.last().toInt() xor 1).toByte()
        assertThrows(IdentityArchive.InvalidArchiveException::class.java) {
            IdentityArchive.open(archive, "correct horse".toCharArray())
        }
    }

    @Test
    fun rejectsAnotherFileAndAMissingHeader() {
        assertThrows(IdentityArchive.InvalidArchiveException::class.java) {
            IdentityArchive.open(ByteArray(64) { 1 }, "correct horse".toCharArray())
        }
        assertThrows(IdentityArchive.InvalidArchiveException::class.java) {
            IdentityArchive.open(byteArrayOf(1, 2, 3), "correct horse".toCharArray())
        }
    }

    @Test
    fun rejectsAnUnknownVersion() {
        val archive = IdentityArchive.seal(payload, "correct horse".toCharArray(), rounds = 1_000)
        archive[5] = 2
        assertThrows(IdentityArchive.InvalidArchiveException::class.java) {
            IdentityArchive.open(archive, "correct horse".toCharArray())
        }
    }

    @Test
    fun eachExportIsDifferentEvenForTheSamePayload() {
        val first = IdentityArchive.seal(payload, "correct horse".toCharArray(), rounds = 1_000)
        val second = IdentityArchive.seal(payload, "correct horse".toCharArray(), rounds = 1_000)
        assert(first.contentEquals(second).not()) { "salt or IV were reused" }
    }
}
