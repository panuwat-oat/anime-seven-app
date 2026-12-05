package local.animeseven.data

import android.content.Context

/**
 * 123-hdr.com: which server label (dub / sub) the viewer picked for each series, device-local, never synced.
 * [read] / [write] are the storage (SharedPreferences in the app, a map in tests).
 */
class HdrServerChoice(private val read: (String) -> String?, private val write: (String, String) -> Unit) {
    constructor(context: Context) : this(
        context.getSharedPreferences("hdr_server", Context.MODE_PRIVATE).let { sp ->
            { k: String -> sp.getString(k, null) }
        },
        context.getSharedPreferences("hdr_server", Context.MODE_PRIVATE).let { sp ->
            { k: String, v: String -> sp.edit().putString(k, v).apply() }
        },
    )

    /** The stored label of [slug], or null (= default: dub). */
    fun get(slug: String): String? = read(slug)?.takeIf { it.isNotBlank() }

    fun set(slug: String, label: String) {
        if (label.isNotBlank()) write(slug, label)
    }
}
