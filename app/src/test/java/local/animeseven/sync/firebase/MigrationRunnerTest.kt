package local.animeseven.sync.firebase

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationRunnerTest {
    @Test fun startDecision() {
        assertEquals(ConnectStart.Login, connectStart(false, false, true))
        assertEquals(ConnectStart.Login, connectStart(true, true, true))
        assertEquals(ConnectStart.Unfinished, connectStart(true, false, true))
        assertEquals(ConnectStart.Connected, connectStart(true, false, false))
    }

    @Test fun runsNeverOverlap() = runBlocking {
        var active = 0
        var maxActive = 0
        val gate = CompletableDeferred<Unit>()
        val r = MigrationRunner {
            active++; maxActive = maxOf(maxActive, active)
            gate.await()
            active--
            MigrateResult.Done(1, 1)
        }
        val a = async { r.run() }
        yield()
        assertTrue(r.running)
        val b = async { r.run() }
        yield()
        gate.complete(Unit)
        a.await(); b.await()
        assertEquals(1, maxActive)
        assertFalse(r.running)
    }
}
