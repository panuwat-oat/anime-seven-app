package local.animeseven.ui.home

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Device-local (never synced) new-episode bookkeeping per history slug, kept in SharedPreferences as one JSON string. */
class NewEpisodeStore(private val sp: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("new_episodes", Context.MODE_PRIVATE))

    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Map<String, NewEpState>> = _state.asStateFlow()

    /** A fresh fetch of [slug]'s series page found [latest] as its last episode. */
    fun fetched(slug: String, latest: Int) = change { it + (slug to afterFetch(it[slug], latest)) }

    /** The user opened the series page: everything up to [latest] counts as seen. */
    fun acknowledge(slugs: Collection<String>, latest: Int) = change { m ->
        m + slugs.associateWith { acknowledged(m[it], latest) }
    }

    /** The toast announced these series: remember the latest episode so it is not announced again. */
    fun markToasted(slugs: Collection<String>) = change { m ->
        m + slugs.mapNotNull { s -> m[s]?.let { s to it.copy(toasted = it.latest) } }
    }

    private fun change(f: (Map<String, NewEpState>) -> Map<String, NewEpState>) {
        synchronized(lock) {
            val next = f(_state.value)
            if (next == _state.value) return
            _state.value = next
            sp.edit().putString(KEY, encode(next)).apply()
        }
    }

    private fun load(): Map<String, NewEpState> = try {
        (Json.parseToJsonElement(sp.getString(KEY, null) ?: "{}") as? JsonObject).orEmpty().mapNotNull { (k, v) ->
            val a = (v as? JsonArray)?.map { it.jsonPrimitive.intOrNull ?: 0 } ?: return@mapNotNull null
            if (a.size < 3) null else k to NewEpState(a[0], a[1], a[2])
        }.toMap()
    } catch (_: Exception) {
        emptyMap()
    }

    private fun encode(m: Map<String, NewEpState>): String =
        JsonObject(m.mapValues { (_, s) -> JsonArray(listOf(JsonPrimitive(s.baseline), JsonPrimitive(s.latest), JsonPrimitive(s.toasted))) }).toString()

    private companion object {
        const val KEY = "data"
    }
}

private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())
