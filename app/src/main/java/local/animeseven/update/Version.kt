package local.animeseven.update

/** Compare dotted versions ("v1.2.3", "1.2", "1.10.0-beta"). Missing parts = 0. Returns <0, 0, >0. */
fun compareVersions(a: String, b: String): Int {
    fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
            .split('.').map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val c = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return 0
}
