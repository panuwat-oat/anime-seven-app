package local.animeseven.sync.firebase

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only one migration at a time (sheet retry, badge tap, a run that survived a swiped-away sheet); each run is idempotent. */
class MigrationRunner(private val run: suspend () -> MigrateResult) {
    private val lock = Mutex()
    val running: Boolean get() = lock.isLocked
    suspend fun run(): MigrateResult = lock.withLock { run.invoke() }
}

enum class ConnectStart { Login, Connected, Unfinished }

/** Where the connect sheet opens: a signed-in device that still holds the GitHub token has not finished moving the gist. */
fun connectStart(signedIn: Boolean, relogin: Boolean, hasGistToken: Boolean): ConnectStart = when {
    !signedIn || relogin -> ConnectStart.Login
    hasGistToken -> ConnectStart.Unfinished
    else -> ConnectStart.Connected
}
