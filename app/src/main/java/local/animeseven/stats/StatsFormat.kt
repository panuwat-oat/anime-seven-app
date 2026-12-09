package local.animeseven.stats

import local.animeseven.BuildConfig
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToLong

/** "N น." under 60 minutes, else "H ชม. M น." (" 0 น." dropped). Minutes are rounded first. */
fun hm(sec: Long): String {
    val m = (sec / 60.0).roundToLong().coerceAtLeast(0)
    if (m < 60) return "$m น."
    val h = m / 60
    val r = m % 60
    return if (r == 0L) "$h ชม." else "$h ชม. $r น."
}

/** Compact form for the bar labels: "2ช. 40น.", "45น.". */
fun hmCompact(sec: Long): String = hm(sec).replace(" ชม.", "ช.").replace(" น.", "น.")

val THAI_WEEKDAY_SHORT = listOf("อา", "จ", "อ", "พ", "พฤ", "ศ", "ส")
val THAI_MONTH_SHORT = listOf("ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค.")

/** Days since 1970-01-01 -> "6 พ.ย.". */
fun thaiShortDate(day: Long): String = LocalDate.ofEpochDay(day).let { "${it.dayOfMonth} ${THAI_MONTH_SHORT[it.monthValue - 1]}" }

/** Days since 1970-01-01 -> "5 ธ.ค. 2569" (Buddhist year). */
fun thaiFullDate(day: Long): String = LocalDate.ofEpochDay(day).let { "${it.dayOfMonth} ${THAI_MONTH_SHORT[it.monthValue - 1]} ${it.year + 543}" }

fun isoDay(day: Long): String = LocalDate.ofEpochDay(day).toString()

fun compactDate(day: Long): String = LocalDate.ofEpochDay(day).let { String.format(Locale.ROOT, "%04d%02d%02d", it.year, it.monthValue, it.dayOfMonth) }

/**
 * Search title for AniList: drops "ตอนที่ …", text in () [] （）【】, and every Thai character (U+0E00–U+0E7F),
 * then collapses whitespace. Empty = unknown (AniList must not be called).
 */
fun cleanTitleForAniList(title: String): String {
    var s = title
    s = s.replace(Regex("ตอนที่.*$"), " ")
    s = s.replace(Regex("""\([^)]*\)|\[[^\]]*]|（[^）]*）|【[^】]*】"""), " ")
    s = s.filterNot { it in '฀'..'๿' }
    return s.replace(Regex("\\s+"), " ").trim()
}

private fun csvField(s: String): String =
    if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

/** UTF-8 BOM first so Excel shows Thai; CRLF rows; fields with , " or newlines are quoted. */
fun csvOf(header: List<String>, rows: List<List<String>>): String {
    val sb = StringBuilder("﻿")
    sb.append(header.joinToString(",") { csvField(it) }).append("\r\n")
    for (r in rows) sb.append(r.joinToString(",") { csvField(it) }).append("\r\n")
    return sb.toString()
}

/**
 * The "คัดลอกคำสั่งให้ Claude สรุป" text. [fbUid] set = the log lives in Firebase (read with firebase-tools);
 * else [gistId] null = events gist unknown (sync off): points at the exported JSON.
 */
fun claudePrompt(gistId: String?, fbUid: String? = null, projectId: String = BuildConfig.FIREBASE_PROJECT_ID): String {
    val second = "อยากรู้: แนวที่ชอบจริง (ดูนาน/ดูจบ ไม่ใช่แค่เปิด), เรื่องที่ติดงอมแงม, ช่วงเวลาที่ดู, พฤติกรรม (ข้าม OP, ความเร็ว, ดูจบไหม, เปิดแล้วเลิก), คำที่ค้นบ่อย และแนะนำเรื่องที่น่าจะชอบต่อ"
    val first = when {
        fbUid != null ->
            "สรุปรสนิยมการดูอนิเมะของฉันจาก log ดิบใน Firebase Realtime Database (อ่านด้วย `npx -y firebase-tools database:get /users/$fbUid/events --project $projectId`; แต่ละ event มี id, t = epoch ms, dev, type เช่น play/watch/skip_op/ep_end/search ส่วน event type clear ให้ข้ามของที่เก่ากว่า)"
        gistId != null ->
            "สรุปรสนิยมการดูอนิเมะของฉันจาก log ดิบใน GitHub gist $gistId (ไฟล์ anime-seven-events-*.jsonl, อ่านด้วย `gh api gists/$gistId`; รูปแบบอยู่ใน anime-seven-events-README.md)"
        else -> "สรุปรสนิยมการดูอนิเมะของฉันจากไฟล์ JSON ที่แนบ (ส่งออก \"ข้อมูลดิบทั้งหมด\" จากแอป Anime Seven)"
    }
    return first + "\n" + second
}

/** README stored next to the month files in the events gist (spec §3.1). */
const val EVENTS_README = """# anime-seven events
Raw viewing log from the Anime Seven apps (Android + desktop), one JSON event per line,
files split by UTC month: anime-seven-events-YYYY-MM.jsonl.
Fields: id, t (epoch ms), dev (a-* Android, d-* desktop), type, plus per type:
play{slug,ep,title,pos} watch{slug,ep,sec,rate} pause{slug,ep,pos} seek{slug,ep,from,to}
skip_op/skip_ed{slug,ep,from,to,auto} speed{slug,ep,rate} ep_end{slug,ep,pct}
open_series{slug,title} search{q,results} finish_series{slug,on} genre_set{slug,genres}
config{collect} clear{} (ignore events before the latest clear).
Watch time = sum of watch.sec (wall-clock seconds).
"""
