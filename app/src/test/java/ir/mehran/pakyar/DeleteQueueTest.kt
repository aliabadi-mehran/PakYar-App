package ir.mehran.pakyar

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DeleteQueueTest {
    private fun files(n: Int) = List(n) {
        CleanFile("$it", "content://media/external/images/media/$it", "$it.jpg", "image/jpeg",
            8, 1000, "Pictures", FileSource.OTHER, FileKind.IMAGE)
    }
    @Test fun boundedRequests() = runBlocking {
        for (n in listOf(1,10,100,500,1000,2000)) {
            val requests = mutableListOf<Int>()
            val result = runDeletion(files(n).asSequence(), {}, { true }, { Attempt.PROTECTED },
                { requests.add(it.size); true }, { true })
            assertEquals(n, result.size)
            assertEquals(files(n).chunked(1000).map { it.size }, requests)
        }
    }
    @Test fun rejectionStopsAllLaterWork() = runBlocking {
        var attempts = 0
        var approvals = 0
        val removed = runDeletion(files(2000).asSequence(), {}, { true },
            { attempts++; Attempt.PROTECTED }, { approvals++; false }, { true })
        assertTrue(removed.isEmpty())
        assertEquals(1, approvals)
        assertEquals(1000, attempts)
    }
    @Test fun mixedPartialAndRescanned() = runBlocking {
        var checks = 0
        val data = files(7).map { if (it.key in listOf("0","1")) it.copy(saf = true) else it }
        val selection = FileSelection(data).apply { selectAll(); toggle("6") }
        val removed = runDeletion(selection.deletionPlan().resolveBatches(data).flatten(), {},
            { it.key != "4" && (it.key != "5" || ++checks == 1) },
            { if (it.saf) Attempt.ACCEPTED else Attempt.PROTECTED },
            { assertEquals(listOf("2","3"), it.map { f -> f.key }); true },
            { it.key in listOf("0","2") })
        assertEquals(setOf("0","2"), removed)
    }
    @Test fun legacyDenialStopsDirectAttempts() = runBlocking {
        var calls = 0
        val result = runDeletion(files(10).asSequence(), {}, { true },
            { calls++; Attempt.STOP }, { error("unexpected bulk") }, { true })
        assertEquals(1,calls)
        assertTrue(result.isEmpty())
    }
    @Test(expected = java.util.concurrent.CancellationException::class)
    fun cancellationBeforeRequest() {
        runBlocking {
            var cancelled = false
            runDeletion(files(10).asSequence(), { if (cancelled) throw java.util.concurrent.CancellationException() },
                { true }, { cancelled = true; Attempt.PROTECTED }, { error("unexpected launch") }, { true })
        }
    }
}
