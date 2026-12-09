package local.animeseven.sync.firebase

private const val SPECIAL = ".$#[]/%"

/** RTDB keys forbid `. $ # [ ] /`; percent-encode those (and `%` itself) so keys round-trip. */
fun encodeSlugKey(slug: String): String = buildString {
    for (c in slug) if (c in SPECIAL) append('%').append("%02X".format(c.code)) else append(c)
}

fun decodeSlugKey(key: String): String = buildString {
    var i = 0
    while (i < key.length) {
        val code = if (key[i] == '%' && i + 2 < key.length) key.substring(i + 1, i + 3).toIntOrNull(16) else null
        if (code != null) { append(code.toChar()); i += 3 } else { append(key[i]); i++ }
    }
}
