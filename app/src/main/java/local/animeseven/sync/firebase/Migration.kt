package local.animeseven.sync.firebase

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.sync.EventsSync
import local.animeseven.sync.HistorySync
import local.animeseven.sync.SecretStore

sealed interface MigrateResult {
    data class Done(val series: Int, val events: Int) : MigrateResult

    /** Something failed; the GitHub token is kept so the user can retry. */
    data class Partial(val reason: String) : MigrateResult
}

/**
 * First Firebase sign-in: read Firebase, pull the old gist(s) once (merging into the local stores with the existing
 * rules), send what Firebase lacks, note where it came from, then drop the GitHub token. Any failure before the last
 * step keeps the token; running again is safe because every merge is idempotent.
 */
class Migration(
    private val secrets: SecretStore,
    private val gistHistory: HistorySync,
    private val gistEvents: EventsSync,
    private val fbHistory: FirebaseSync,
    private val fbEvents: FirebaseEvents,
    private val auth: FirebaseAuth,
    private val api: RestApi,
    private val dbUrl: String,
    private val seriesCount: () -> Int,
    private val eventCount: () -> Int,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun run(): MigrateResult {
        val uid = auth.uid ?: return MigrateResult.Partial("ยังไม่ได้ล็อกอิน")
        try {
            fbHistory.pull()
            if (!fbEvents.pull()) return MigrateResult.Partial(fbEvents.lastError ?: "ดึงสถิติจาก Firebase ไม่ได้")
            val hadToken = secrets.token != null
            var gistFailure: String? = null
            if (hadToken) {
                try {
                    gistHistory.pull()
                    if (!gistEvents.pull()) gistFailure = "ดึงสถิติเก่าจาก gist ไม่ได้"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    gistFailure = e.message ?: e.javaClass.simpleName
                }
            }
            // local data goes up even when the gist could not be read; the token stays so the user can retry
            fbHistory.pushAll()
            fbEvents.pushAll()
            if (gistFailure != null) return MigrateResult.Partial(gistFailure)
            if (hadToken) {
                val body = JsonObject(
                    mapOf(
                        "gistId" to (secrets.gistId?.let(::JsonPrimitive) ?: JsonNull),
                        "eventsGistId" to (secrets.eventsGistId?.let(::JsonPrimitive) ?: JsonNull),
                        "at" to JsonPrimitive(now()),
                    ),
                ).toString()
                val r = api.send("PATCH", FirebaseUrls.rtdb(dbUrl, "users/$uid/meta/migratedFrom", auth.idToken()), body)
                if (r.code !in 200..299) return MigrateResult.Partial("เขียนบันทึกการย้ายไม่สำเร็จ (${r.code})")
                secrets.clearGist()
            }
            return MigrateResult.Done(seriesCount(), eventCount())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return MigrateResult.Partial(e.message ?: e.javaClass.simpleName)
        }
    }
}
