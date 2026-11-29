package local.animeseven.ui

import local.animeseven.data.AnimeSevenException
import local.animeseven.data.ErrorKind
import java.util.Locale

/** m:ss (or h:mm:ss). Always ASCII digits, regardless of device locale. */
fun fmtTime(sec: Double): String {
    val s = sec.toLong().coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val ss = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, ss) else String.format(Locale.US, "%d:%02d", m, ss)
}

fun fmtTime(sec: Int): String = fmtTime(sec.toDouble())

/** "Swallowed Star มหาศึกล้างพิภพ" -> ("Swallowed Star", "มหาศึกล้างพิภพ"). No Thai part -> second is "". */
fun splitTitle(title: String): Pair<String, String> {
    val i = title.indexOfFirst { it in '฀'..'๿' }
    return if (i > 0) title.substring(0, i).trim() to title.substring(i).trim() else title.trim() to ""
}

private val seriesIdRe = Regex("""anime-seven\.com/(\d+)""")

/** `https://www.anime-seven.com/3113/` -> 3113. */
fun seriesIdOf(seriesUrl: String?): Int? = seriesUrl?.let { seriesIdRe.find(it)?.groupValues?.get(1)?.toIntOrNull() }

fun errorText(t: Throwable): String = when ((t as? AnimeSevenException)?.kind) {
    ErrorKind.Blocked -> "เว็บกันการโหลดอยู่ ลองใหม่อีกครั้ง"
    ErrorKind.Network -> "ต่อเว็บไม่ได้ ตรวจเน็ตแล้วลองใหม่"
    ErrorKind.NotFound -> "ไม่เจอหน้านี้"
    ErrorKind.Parse -> "อ่านข้อมูลจากเว็บไม่ได้"
    null -> "โหลดไม่สำเร็จ ลองใหม่อีกครั้ง"
}
