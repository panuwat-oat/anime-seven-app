package local.animeseven.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.sync.firebase.FirebaseAuth
import local.animeseven.sync.firebase.FirebaseConfig
import local.animeseven.sync.firebase.RestApi
import local.animeseven.sync.firebase.RestResponse
import local.animeseven.sync.firebase.SseEvent
import local.animeseven.sync.firebase.memPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SyncRouterTest {
    private lateinit var root: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before fun setUp() { root = Files.createTempDirectory("router").toFile() }
    @After fun tearDown() { scope.cancel(); root.deleteRecursively() }

    private class FakeSync(initial: SyncState) : HistorySync {
        override val state = MutableStateFlow(initial)
        val pushes = mutableListOf<Boolean>()
        @Volatile var live = 0
        override suspend fun pull() {}
        override suspend fun push() {}
        override suspend fun syncNow() {}
        override fun schedulePush(now: Boolean) { pushes += now }
        override suspend fun liveLoop() { live++; delay(Long.MAX_VALUE) }
    }

    private val noApi = object : RestApi {
        override suspend fun send(method: String, url: String, body: String?, contentType: String) = RestResponse(500, "")
        override fun stream(url: String): kotlinx.coroutines.flow.Flow<SseEvent> = error("unused")
    }
    private val secrets = SecretStore(memPrefs())
    private val auth = FirebaseAuth(noApi, FirebaseConfig("p", "k", "d", "w", "t", "s"), secrets)
    private val store get() = HistoryStore(File(root, "h.json"))

    @Test fun router_onlyActiveSyncReceivesChanges() {
        val gist = FakeSync(SyncState.Idle(1)); val fb = FakeSync(SyncState.Idle(2))
        val s = store
        val r = SyncRouter(gist, fb, auth, s, scope)
        s.update("a", mapOf("ep" to JsonPrimitive(1)))
        assertEquals(1, gist.pushes.size); assertEquals(0, fb.pushes.size)
        secrets.fbUid = "u1"
        r.onSignedInChanged()
        s.update("a", mapOf("ep" to JsonPrimitive(2)))
        assertEquals(1, gist.pushes.size); assertEquals(1, fb.pushes.size)
    }

    @Test fun router_liveLoopAndStateSwitchWhenSigningInOnScreen() = runBlocking {
        val gist = FakeSync(SyncState.Idle(1)); val fb = FakeSync(SyncState.Error("x"))
        val r = SyncRouter(gist, fb, auth, store, scope)
        val job = scope.launch { r.liveLoop() }
        until { gist.live == 1 }
        assertEquals(SyncState.Idle(1), r.state.value)
        secrets.fbUid = "u1"
        r.onSignedInChanged()
        until { fb.live == 1 && r.state.value == SyncState.Error("x") }
        assertEquals(1, gist.live)
        job.cancel()
    }

    @Test fun router_restartsLiveLoopOnSignInWhileAlreadySignedIn() = runBlocking {
        secrets.fbUid = "u1" // signedIn stays true after a revoked token
        val gist = FakeSync(SyncState.Idle(1)); val fb = FakeSync(SyncState.Idle(2))
        val r = SyncRouter(gist, fb, auth, store, scope)
        val job = scope.launch { r.liveLoop() }
        until { fb.live == 1 }
        r.onSignedInChanged() // new sign-in, same flag value
        until { fb.live == 2 }
        job.cancel()
    }

    private suspend fun until(ok: () -> Boolean) {
        repeat(200) { if (ok()) return; delay(25) }
        throw AssertionError("timed out")
    }
}
