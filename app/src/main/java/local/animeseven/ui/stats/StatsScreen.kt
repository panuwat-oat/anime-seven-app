package local.animeseven.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import local.animeseven.container
import local.animeseven.stats.StatsBar
import local.animeseven.stats.StatsRange
import local.animeseven.stats.StatsResult
import local.animeseven.stats.hm
import local.animeseven.stats.hmCompact
import local.animeseven.stats.thaiFullDate
import local.animeseven.stats.thaiShortDate
import local.animeseven.ui.SeriesCache
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.AppChip
import local.animeseven.ui.components.Poster
import local.animeseven.ui.home.feedSourceOf
import local.animeseven.ui.home.historySeriesId
import local.animeseven.ui.home.sourceName
import local.animeseven.ui.splitTitle
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.lineStrong
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.op
import local.animeseven.ui.theme.opSoft
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import kotlin.math.roundToInt

private val RANGES = listOf(StatsRange.D7 to "7 วัน", StatsRange.D30 to "30 วัน", StatsRange.ALL to "ทั้งหมด")

/** "สถิติของฉัน" (mockup a-stats / a-stats-empty). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(onBack: () -> Unit, onOpenSeries: (Int) -> Unit) {
    val c = LocalContext.current.container
    val vm: StatsViewModel = viewModel { StatsViewModel(c) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val history by c.history.history.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    var showExport by remember { mutableStateOf(false) }
    var genreFor by remember { mutableStateOf<String?>(null) }
    val r = ui.result

    Column(Modifier.fillMaxSize().background(local.animeseven.ui.theme.bg)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "กลับ", tint = text) }
            Text("สถิติของฉัน", color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 4.dp))
            if (r != null && r.contentEvents > 0) {
                IconButton({ showExport = true }, Modifier.size(48.dp)) { Icon(Icons.Outlined.FileDownload, "ส่งออก", tint = text) }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RANGES.forEach { (rg, label) ->
                val on = rg == ui.range
                AppChip(
                    label,
                    container = if (on) accentSoft else surface3,
                    content = if (on) accent else text2,
                    border = if (on) accent else null,
                    onClick = { vm.setRange(rg) },
                )
            }
        }
        when {
            r == null -> Box(Modifier.fillMaxSize())
            r.contentEvents == 0 -> EmptyState(collecting = ui.collecting, onEnable = { c.stats.setCollecting(true) })
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                val titleOf = { slug: String -> splitTitle(r.seriesTitles[slug] ?: slug).first.ifEmpty { slug } }
                Section { Tiles(r, ui.range) }
                Section(Icons.Outlined.BarChart, barsTitle(ui.range), barsRange(r, ui.range)) { Bars(r.bars, ui.range, r, titleOf) }
                Section(Icons.Outlined.Schedule, "ช่วงเวลาที่ดู") { TimeOfDayBlock(r) }
                if (r.genres.isNotEmpty() || r.unknownGenreSeries.isNotEmpty()) {
                    Section(Icons.Outlined.Sell, "แนวที่ดูเยอะ", "นับเวลาดู · แนวจาก AniList") {
                        GenreBlock(r, titleOf, onPick = { genreFor = it })
                    }
                }
                if (r.topSeries.isNotEmpty()) {
                    Section(Icons.Outlined.LiveTv, "เรื่องที่ดูเยอะ") {
                        val max = r.topSeries.first().sec.coerceAtLeast(1)
                        r.topSeries.forEach { s ->
                            val rec = history[s.slug]?.takeIf { !it.deleted }
                            val id = historySeriesId(s.slug, rec?.seriesUrl)
                            val pic = (rec?.let { c.epThumbs.get(s.slug, it.ep) }) ?: id?.let { SeriesCache.peek(it)?.posterUrl }
                            TopSeriesRow(titleOf(s.slug), "${s.eps} ตอน" + (id?.let { " · " + sourceName(feedSourceOf(it)) } ?: ""), s.sec, s.sec.toFloat() / max, pic, id, onOpenSeries)
                        }
                    }
                }
                Section(Icons.Outlined.Insights, "พฤติกรรม") { Behaviour(r, titleOf) }
                if (r.searches.total > 0) {
                    Section(Icons.Outlined.Search, "คำที่ค้นหา", "${r.searches.total} ครั้ง") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            r.searches.top.forEach { QueryChip(it.q, it.count) }
                        }
                    }
                }
                Section {
                    Text(
                        "รวมข้อมูลจากมือถือและคอม (ซิงก์ผ่าน GitHub gist แยกจากประวัติ)" +
                            (r.firstEventDay?.let { " · เริ่มเก็บ ${thaiFullDate(it)}" } ?: "") +
                            if (!ui.collecting) " · ตอนนี้ปิดการเก็บอยู่" else "",
                        color = text3, fontSize = 12.sp, lineHeight = 18.sp,
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    if (showExport) {
        ExportSheet(range = ui.range, firstDay = r?.firstEventDay, onDismiss = { showExport = false })
    }
    genreFor?.let { slug ->
        val rec = history[slug]?.takeIf { !it.deleted }
        val id = historySeriesId(slug, rec?.seriesUrl)
        val pic = (rec?.let { c.epThumbs.get(slug, it.ep) }) ?: id?.let { SeriesCache.peek(it)?.posterUrl }
        GenreSheet(
            title = r?.seriesTitles?.get(slug) ?: slug,
            posterUrl = pic,
            onDismiss = { genreFor = null },
            onSave = { genres ->
                c.stats.setGenres(slug, genres)
                genreFor = null
                vm.refresh()
            },
        )
    }
}

private fun barsTitle(r: StatsRange) = when (r) {
    StatsRange.D7 -> "เวลาดูรายวัน"
    StatsRange.D30 -> "เวลาดูรายสัปดาห์"
    StatsRange.ALL -> "เวลาดูรายเดือน"
}

private fun barsRange(r: StatsResult, range: StatsRange): String =
    if (range == StatsRange.ALL && r.bars.isEmpty()) "" else "${thaiShortDate(r.rangeStartDayNum)} – ${thaiShortDate(r.todayNum)}"

@Composable
private fun Section(icon: ImageVector? = null, title: String = "", small: String = "", content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
        if (icon != null) {
            Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(18.dp), tint = text2)
                Text(title, color = text2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (small.isNotEmpty()) {
                    Text(small, color = text3, fontSize = 12.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
        content()
    }
}

@Composable
private fun EmptyState(collecting: Boolean, onEnable: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp).padding(top = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(surface2), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Insights, null, Modifier.size(40.dp), tint = text3)
        }
        Text(if (collecting) "ยังไม่มีสถิติ" else "ปิดการเก็บสถิติอยู่", color = text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            if (collecting) "เริ่มเก็บตั้งแต่เวอร์ชันนี้ ดูไปสักตอนแล้วกลับมาดูได้เลย" else "เปิดการเก็บแล้วดูไปสักตอน สถิติจะขึ้นที่นี่",
            color = text3, fontSize = 14.sp, lineHeight = 21.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (!collecting) AppButton("เปิดการเก็บ", onEnable)
    }
}

// ---------------------------------------------------------------- tiles

@Composable
private fun Tiles(r: StatsResult, range: StatsRange) {
    val trend: Pair<String, Boolean?> = when {
        r.prevTotalSec == null -> "ตั้งแต่ ${thaiFullDate(r.firstEventDay ?: r.todayNum)}" to null
        r.totalSec > r.prevTotalSec -> "เพิ่ม ${hm(r.totalSec - r.prevTotalSec)}" to true
        r.totalSec < r.prevTotalSec -> "ลดลง ${hm(r.prevTotalSec - r.totalSec)}" to false
        else -> "เท่ากับช่วงก่อน" to null
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("เวลาดูทั้งหมด", hm(r.totalSec), trend.first, up = trend.second, modifier = Modifier.weight(1f))
            Tile("เฉลี่ยต่อวัน", hm(r.avgPerDaySec), "ดู ${r.activeDays} จาก ${r.daysInRange} วัน", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("ตอนที่ดู", "${r.episodes} ตอน", "ดูจบตอน ${r.finishedEps}", modifier = Modifier.weight(1f))
            Tile("เรื่องที่ดู", "${r.series} เรื่อง", "เริ่มเรื่องใหม่ ${r.newSeries}", modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(label: String, value: String, sub: String, modifier: Modifier = Modifier, up: Boolean? = null) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(surface2).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, color = text3, fontSize = 12.sp)
        Text(value, color = text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (up != null) Icon(if (up) Icons.Outlined.TrendingUp else Icons.Outlined.TrendingDown, null, Modifier.size(14.dp), tint = if (up) ok else text3)
            Text(sub, color = if (up == true) ok else text3, fontSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------- bars

@Composable
private fun Bars(bars: List<StatsBar>, range: StatsRange, r: StatsResult, titleOf: (String) -> String) {
    val max = (bars.maxOfOrNull { it.sec } ?: 0L).coerceAtLeast(1)
    var sel by remember(range, bars) { mutableStateOf<Int?>(null) }
    val desc = "${barsTitle(range)}: " + bars.joinToString(", ") { "${it.label} ${if (it.sec > 0) hm(it.sec) else "ไม่ได้ดู"}" }
    Row(
        Modifier.fillMaxWidth().height(150.dp).padding(top = 18.dp).semantics { contentDescription = desc },
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEachIndexed { i, b ->
            val last = i == bars.lastIndex
            Column(
                Modifier.weight(1f).fillMaxSize().clickable(enabled = b.sec > 0) { sel = if (sel == i) null else i },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom,
            ) {
                Text(if (b.sec > 0) hmCompact(b.sec) else "–", color = text2, fontSize = 11.sp, maxLines = 1, softWrap = false)
                Box(
                    Modifier.padding(top = 4.dp).width(34.dp)
                        .height(if (b.sec > 0) (b.sec.toFloat() / max * 72).coerceAtLeast(4f).dp else 2.dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                        .background(if (b.sec == 0L) line else if (last) accent else lineStrong),
                )
                Text(
                    b.label, color = if (last) text else text3, fontSize = 12.sp,
                    fontWeight = if (last) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(top = 4.dp), maxLines = 1,
                )
            }
        }
    }
    sel?.let { i ->
        val b = bars[i]
        val parts = b.bySeries.entries.sortedByDescending { it.value }.joinToString(" · ") { "${titleOf(it.key)} ${hm(it.value)}" }
        Text("${b.label}: ${hm(b.sec)}" + if (parts.isNotEmpty()) " · $parts" else "", color = text2, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

// ---------------------------------------------------------------- time of day

private data class TodSeg(val name: String, val range: String, val sec: Long, val color: Color)

@Composable
private fun TimeOfDayBlock(r: StatsResult) {
    val t = r.timeOfDay
    val total = t.total
    if (total <= 0) {
        Text("ยังไม่มีข้อมูลในช่วงนี้", color = text3, fontSize = 13.sp)
        return
    }
    val segs = listOf(
        TodSeg("เช้า", "6–12", t.morning, Color(0xFF3A3A42)),
        TodSeg("บ่าย", "12–18", t.afternoon, Color(0xFF5B6170)),
        TodSeg("เย็น", "18–22", t.evening, Color(0xFF9F1239)),
        TodSeg("ดึก", "22–6", t.night, Color(0xFFE11D48)),
    )
    fun pct(s: Long) = (s.toDouble() / total * 100).roundToInt()
    val desc = "ช่วงเวลาที่ดู: " + segs.joinToString(", ") { "${it.name} ${pct(it.sec)}%" }
    Row(
        Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(8.dp)).semantics { contentDescription = desc },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segs.filter { it.sec > 0 }.forEach { s ->
            Box(Modifier.weight(s.sec.toFloat()).fillMaxSize().background(s.color), contentAlignment = Alignment.Center) {
                if (pct(s.sec) >= 10) Text("${pct(s.sec)}%", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        segs.forEach { s ->
            Column(Modifier.weight(1f)) {
                Text(s.name, color = text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("${s.range} น. · ${pct(s.sec)}%", color = text3, fontSize = 11.5.sp, lineHeight = 15.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- genres

@Composable
private fun GenreBlock(r: StatsResult, titleOf: (String) -> String, onPick: (String) -> Unit) {
    val top = r.genres.take(5)
    if (top.isNotEmpty()) {
        val max = top.first().sec.coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            top.forEachIndexed { i, g ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(g.genre, color = text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(104.dp))
                    Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(surface3)) {
                        Box(Modifier.fillMaxWidth((g.sec.toFloat() / max).coerceIn(0.02f, 1f)).fillMaxSize().clip(RoundedCornerShape(5.dp)).background(if (i == 0) accent else text2))
                    }
                    Text(hm(g.sec), color = text2, fontSize = 12.sp, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(80.dp))
                }
            }
        }
        Text("เรื่องเดียวมีหลายแนว เวลาเลยนับซ้ำได้", color = text3, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }
    if (r.unknownGenreSeries.isNotEmpty()) {
        val names = r.unknownGenreSeries.take(2).joinToString(", ") { titleOf(it) } + if (r.unknownGenreSeries.size > 2) "…" else ""
        Row(
            Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(opSoft)
                .clickable { onPick(r.unknownGenreSeries.first()) }.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = op)
            Text("ไม่รู้แนว ${r.unknownGenreSeries.size} เรื่อง ($names)", color = op, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
            Text("เลือกแนวเอง", color = text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------------------------------------------------------- top series

@Composable
private fun TopSeriesRow(title: String, sub: String, sec: Long, frac: Float, pic: String?, seriesId: Int?, onOpen: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (seriesId != null) Modifier.clickable { onOpen(seriesId) } else Modifier).heightIn(min = 48.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Poster(pic, Modifier.width(72.dp).aspectRatio(16f / 9f), RoundedCornerShape(6.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(surface3)) {
                Box(Modifier.fillMaxWidth(frac.coerceIn(0.02f, 1f)).fillMaxSize().background(accent))
            }
        }
        Text(hm(sec), color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(84.dp))
    }
}

// ---------------------------------------------------------------- behaviour

@Composable
private fun Behaviour(r: StatsResult, titleOf: (String) -> String) {
    val skipPct = if (r.skipOp.of > 0) "${(r.skipOp.skipped * 100.0 / r.skipOp.of).roundToInt()}%" else "–"
    BehRow(Icons.Outlined.ContentCut, "ข้าม OP", "${r.skipOp.skipped} จาก ${r.skipOp.of} ตอน", skipPct, first = true)
    val sp = r.speed
    BehRow(
        Icons.Outlined.Speed, "ความเร็วที่ใช้บ่อย",
        if (sp == null) "ยังไม่มีข้อมูล" else "${sp.sharePct}% ของเวลาดู" + (sp.otherRate?.let { " · ที่เหลือ ${rateText(it)}" } ?: ""),
        sp?.let { rateText(it.rate) } ?: "–",
    )
    val fin = r.finishedEps.coerceAtMost(r.episodes)
    BehRow(Icons.Outlined.DoneAll, "ดูจบตอน (เกิน 90%)", "อีก ${r.episodes - fin} ตอนดูค้างไว้", "${r.finishedEps} / ${r.episodes}")
    val ab = r.abandoned
    BehRow(
        Icons.Outlined.History, "เปิดแล้วเลิกดู",
        if (ab.isEmpty()) "ดูไม่ถึง 5 นาทีแล้วไม่กลับมา · ไม่มี"
        else "ดูไม่ถึง 5 นาทีแล้วไม่กลับมา · " + ab.joinToString(", ") { "${titleOf(it.slug)} (${(it.sec / 60.0).roundToInt()} นาที)" },
        "${ab.size} เรื่อง",
    )
}

private fun rateText(v: Double): String = java.text.DecimalFormat("0.##", java.text.DecimalFormatSymbols(java.util.Locale.US)).format(v) + "×"

@Composable
private fun BehRow(icon: ImageVector, title: String, sub: String, value: String, first: Boolean = false) {
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(22.dp), tint = text2)
            Column(Modifier.weight(1f)) {
                Text(title, color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(sub, color = text3, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Text(value, color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun QueryChip(q: String, count: Int) {
    Row(
        Modifier.height(32.dp).clip(RoundedCornerShape(8.dp)).background(surface3).padding(start = 12.dp, end = if (count > 1) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(q, color = text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        if (count > 1) {
            Text("×$count", color = text2, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(surface).padding(horizontal = 6.dp, vertical = 1.dp))
        }
    }
}

