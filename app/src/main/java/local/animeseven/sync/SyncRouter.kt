package local.animeseven.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import local.animeseven.sync.firebase.FirebaseAuth

/** What the UI and workers need from a history sync, whichever backend it is. */
interface HistorySync {
    val state: StateFlow<SyncState>
    suspend fun pull()
    suspend fun push()
    suspend fun syncNow()
    fun schedulePush(now: Boolean)

    /** Keeps this device current while the app is on screen; runs until cancelled. */
    suspend fun liveLoop()
}

/** Gist until the user signs in to Firebase, then Firebase. The only owner of `store.onChange`. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncRouter(
    private val gist: HistorySync,
    private val firebase: HistorySync,
    private val auth: FirebaseAuth,
    store: HistoryStore,
    scope: CoroutineScope,
) : HistorySync {
    /** [gen] changes on every sign-in call, so the live loop restarts even when signedIn stays true (revoked token, then a new sign-in). */
    private data class Sel(val firebase: Boolean, val gen: Int)
    private val sel = MutableStateFlow(Sel(auth.signedIn, 0))
    private val active: HistorySync get() = if (sel.value.firebase) firebase else gist

    val usingFirebase: Boolean get() = sel.value.firebase

    override val state: StateFlow<SyncState> = sel
        .flatMapLatest { if (it.firebase) firebase.state else gist.state }
        .stateIn(scope, SharingStarted.Eagerly, active.state.value)

    init {
        store.onChange = { now -> active.schedulePush(now) }
    }

    /** Call after sign-in / sign-out: switches the backend (live loop restarts on it, state follows it). */
    fun onSignedInChanged() {
        sel.value = Sel(auth.signedIn, sel.value.gen + 1)
    }

    override suspend fun pull() = active.pull()
    override suspend fun push() = active.push()
    override suspend fun syncNow() = active.syncNow()
    override fun schedulePush(now: Boolean) = active.schedulePush(now)
    override suspend fun liveLoop() = sel.collectLatest { if (it.firebase) firebase.liveLoop() else gist.liveLoop() }
}
