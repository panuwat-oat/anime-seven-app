package local.animeseven.sync

import android.content.Context
import android.content.SharedPreferences

/**
 * GitHub token + gist id.
 * TODO: androidx.security:security-crypto is not in the version catalog, so this uses plain
 * MODE_PRIVATE SharedPreferences (app-private storage, not encrypted at rest). Switch to
 * EncryptedSharedPreferences if that dependency is added. Never log the token.
 */
class SecretStore(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("sync_secrets", Context.MODE_PRIVATE))

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotEmpty() }
        set(v) = prefs.edit().apply { if (v.isNullOrEmpty()) remove(KEY_TOKEN) else putString(KEY_TOKEN, v) }.apply()

    var gistId: String?
        get() = prefs.getString(KEY_GIST, null)?.takeIf { it.isNotEmpty() }
        set(v) = prefs.edit().apply { if (v.isNullOrEmpty()) remove(KEY_GIST) else putString(KEY_GIST, v) }.apply()

    /** Id of the separate secret gist that holds the raw event log (stats). Never written to project files. */
    var eventsGistId: String?
        get() = prefs.getString(KEY_EVENTS_GIST, null)?.takeIf { it.isNotEmpty() }
        set(v) = prefs.edit().apply { if (v.isNullOrEmpty()) remove(KEY_EVENTS_GIST) else putString(KEY_EVENTS_GIST, v) }.apply()

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_TOKEN = "token"
        const val KEY_GIST = "gistId"
        const val KEY_EVENTS_GIST = "eventsGistId"
    }
}
