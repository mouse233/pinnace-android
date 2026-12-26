package app.pinnace.android.remote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

class TailnetWatcherTest {
    @Test
    fun anInFlightSnapshotFinishesBeforeAccountReplacement() = runTest {
        val writing = CompletableDeferred<Unit>()
        val shutdown = CompletableDeferred<Unit>()
        val writes = mutableListOf<String>()
        val watcher = launch {
            withContext(NonCancellable) {
                writing.complete(Unit)
                shutdown.await()
                writes += "old"
            }
        }
        writing.await()
        stopTailnetWatcher(watcher) { shutdown.complete(Unit) }
        writes += "new"
        assertEquals(listOf("old", "new"), writes)
    }
}
