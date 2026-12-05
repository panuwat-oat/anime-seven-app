package local.animeseven.ui.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import local.animeseven.container
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.HdrCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.download.DownloadBudget
import local.animeseven.download.Downloads
import local.animeseven.download.EpState
import local.animeseven.download.EpStatus
import local.animeseven.download.EST_BYTES_PER_EP
import local.animeseven.download.ManualQueue
import local.animeseven.download.Prefetch
import local.animeseven.download.PrefetchPlanner
import local.animeseven.sync.Record
import local.animeseven.data.Thumbs
import local.animeseven.ui.SeriesCache
import local.animeseven.ui.components.PageHeader
import local.animeseven.ui.components.VideoRow
import local.animeseven.ui.home.joinParts
import androidx.compose.ui.graphics.Color
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.seriesIdOf
import local.animeseven.ui.settings.AppSwitch
import local.animeseven.ui.settings.Cell
import local.animeseven.ui.settings.Group
import local.animeseven.ui.settings.GroupTitle
import local.animeseven.ui.series.SpaceMeter
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

/** One series' finished downloads (manual and automatic) for the "เก็บไว้" list. */
private class Held(
    val slug: String, val title: String, val poster: String, val seriesId: Int?, val count: Int, val manual: Int, val bytes: Long,
    /** Episode whose saved picture stands for the series (first finished one that has one). */
    val thumbEp: Int?,
)

/** "ที่โหลดไว้": storage card, running downloads, what is kept per series, download settings (mockup 5). */
@Composable
fun DownloadsScreen(onOpenSeries: (Int) -> Unit, onBack: (() -> Unit)? = null, onOpenSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    val c = ctx.container
    val scope = rememberCoroutineScope()
    val statuses by c.prefetchStatus.statuses.collectAsStateWithLifecycle()
    val totalBytes by c.prefetchStatus.totalBytes.collectAsStateWithLifecycle()
    val history by c.history.history.collectAsStateWithLifecycle()
    val cacheGb by c.prefs.cacheLimitGb.collectAsStateWithLifecycle()
    val thumbs by c.epThumbs.urls.collectAsStateWithLifecycle()
    val metered by c.prefs.downloadMetered.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { c.prefetchStatus.refreshTotal() }
    // keep the total fresh while something is downloading
    val running = statuses.values.count { it.state == EpState.Downloading }
    LaunchedEffect(running, statuses.values.count { it.state == EpState.Done }) { c.prefetchStatus.refreshTotal() }

    val limit = cacheGb * 1024L * 1024L * 1024L
    val manualDone = DownloadBudget.doneBytes(statuses.values, manual = true)
    val autoBytes = (totalBytes - manualDone).coerceAtLeast(0L)
    val free = Downloads.freeDiskBytes(ctx)
    val onMobile = Downloads.isMetered(ctx)

    val activeRows = statuses.entries
        .filter { (_, v) -> v.manual && v.state != EpState.Done }
        .mapNotNull { (k, v) -> PrefetchPlanner.parseKey(k)?.let { Triple(it.first, it.second, v) } }
        .sortedWith(compareBy({ it.third.state != EpState.Downloading }, { it.third.updatedMs }))

    val held: List<Held> = remember(statuses, history, thumbs) {
        statuses.entries
            .filter { (_, v) -> v.state == EpState.Done }
            .mapNotNull { (k, v) -> PrefetchPlanner.parseKey(k)?.let { (slug, ep) -> Triple(slug, ep, v) } }
            .groupBy { it.first }
            .map { (slug, list) ->
                val rec: Record? = history[slug]?.takeIf { !it.deleted }
                val all = list.map { it.third }
                val seriesId = all.firstOrNull { it.seriesId > 0 }?.seriesId ?: seriesIdOf(rec?.seriesUrl)
                    ?: YtCatalog.idForSlug(slug) ?: FourHdCatalog.idForSlug(slug) ?: HdrCatalog.idForSlug(slug) ?: FairyCatalog.idForSlug(slug)
                // automatic downloads carry no poster: take it from the catalog / the cached series page
                val poster = all.firstOrNull { it.poster.isNotEmpty() }?.poster
                    ?: seriesId?.let { id -> (YtCatalog.detail(id) ?: FairyCatalog.detail(id) ?: FourHdCatalog.detail(id) ?: HdrCatalog.detail(id) ?: SeriesCache.peek(id))?.posterUrl }.orEmpty()
                Held(
                    slug = slug,
                    title = all.firstOrNull { it.seriesTitle.isNotEmpty() }?.seriesTitle ?: rec?.title ?: slug,
                    poster = poster,
                    seriesId = seriesId,
                    count = list.size,
                    manual = all.count { it.manual },
                    bytes = all.sumOf { it.bytes },
                    thumbEp = list.map { it.second }.sorted().firstOrNull { thumbs.containsKey(Thumbs.key(slug, it)) },
                )
            }
            .sortedByDescending { it.bytes }
    }
    var confirm by remember { mutableStateOf<Held?>(null) }

    Column(Modifier.fillMaxSize()) {
        PageHeader("ที่โหลดไว้") {
            IconButton(onOpenSettings, Modifier.size(48.dp)) { Icon(Icons.Outlined.Settings, "ตั้งค่าการโหลด", tint = text2) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "storage") {
                val shape = RoundedCornerShape(12.dp)
                Column(
                    Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth().clip(shape).background(surface2).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                        Text(DownloadBudget.formatGb(totalBytes), color = text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    SpaceMeter(manualDone, 0L, autoBytes, limit)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Legend(accent, "เลือกเอง ${DownloadBudget.formatGb(manualDone)}")
                        Legend(text3, "อัตโนมัติ ${DownloadBudget.formatGb(autoBytes)}")
                    }
                    Text("จากเพดาน $cacheGb GB · เครื่องว่าง ${DownloadBudget.formatGb(free)}", color = text3, fontSize = 11.5.sp)
                }
            }

            if (activeRows.isNotEmpty()) {
                item(key = "active-title") { SectionTitle("กำลังโหลด · ${activeRows.size}") }
                items(activeRows, key = { (slug, ep, _) -> "a:$slug#$ep" }) { (slug, ep, st) ->
                    val title = "${st.seriesTitle.ifEmpty { history[slug]?.title ?: slug }} ตอน $ep"
                    val sub = when (st.state) {
                        EpState.Downloading -> {
                            val total = if (st.percent > 1f && st.bytes > 0) (st.bytes * 100f / st.percent).toLong() else EST_BYTES_PER_EP
                            "${DownloadBudget.format(st.bytes)} / ${DownloadBudget.format(total)} · ${st.percent.toInt()}%"
                        }
                        EpState.Queued ->
                            if (onMobile && !ManualQueue.eligible(st, true, metered)) "รอ Wi-Fi" else "รอคิว"
                        EpState.Paused -> "หยุดไว้"
                        else -> st.error.ifEmpty { "โหลดไม่สำเร็จ" }
                    }
                    VideoRow(
                        modifier = Modifier.animateItem(),
                        thumb = Thumbs.spec(null, thumbs[Thumbs.key(slug, ep)], st.poster.ifEmpty { null }),
                        title = title,
                        subtitle = sub,
                        badge = "ตอน $ep",
                        onClick = st.seriesId.takeIf { it > 0 }?.let { id -> { onOpenSeries(id) } },
                        extra = {
                            if (st.state == EpState.Downloading || st.state == EpState.Paused) {
                                Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(surface3)) {
                                    Box(Modifier.fillMaxWidth((st.percent / 100f).coerceIn(0f, 1f)).fillMaxSize().background(text))
                                }
                            }
                        },
                        trailing = {
                            Row {
                                when (st.state) {
                                    EpState.Downloading, EpState.Queued ->
                                        RowButton(Icons.Filled.Pause, "หยุดชั่วคราว") { Downloads.pause(ctx, slug, ep) }
                                    EpState.Paused -> RowButton(Icons.Filled.PlayArrow, "โหลดต่อ") { Downloads.resume(ctx, slug, ep) }
                                    else -> RowButton(Icons.Outlined.Refresh, "ลองใหม่") { Downloads.retry(ctx, slug, ep) }
                                }
                                RowButton(Icons.Outlined.Close, "ยกเลิกการโหลด") { Downloads.cancel(ctx, slug, ep) }
                            }
                        },
                    )
                }
            }

            item(key = "held-title") { SectionTitle("โหลดเสร็จแล้ว") }
            if (held.isEmpty()) {
                item(key = "held-empty") {
                    Text("ยังไม่มีตอนที่โหลดไว้", color = text3, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            items(held, key = { "h:${it.slug}" }) { h ->
                var menu by remember { mutableStateOf(false) }
                VideoRow(
                    modifier = Modifier.animateItem(),
                    thumb = Thumbs.spec(null, h.thumbEp?.let { thumbs[Thumbs.key(h.slug, it)] }, h.poster.ifEmpty { null }),
                    title = h.title,
                    subtitle = joinParts(
                        if (h.manual > 0 && h.count - h.manual > 0) "อัตโนมัติ ${h.count - h.manual} · เลือกเอง ${h.manual}"
                        else if (h.manual > 0) "เลือกเอง ${h.manual}" else "อัตโนมัติ ${h.count}",
                        DownloadBudget.formatGb(h.bytes),
                    ),
                    badge = "${h.count} ตอน",
                    onClick = h.seriesId?.let { id -> { onOpenSeries(id) } },
                    trailing = {
                        Box {
                            RowButton(Icons.Outlined.MoreVert, "เมนูของ ${h.title}") { menu = true }
                            DropdownMenu(menu, { menu = false }, containerColor = surface3) {
                                DropdownMenuItem(
                                    text = { Text("ลบทุกตอนของเรื่องนี้", color = Color(0xFFFCA5A5)) },
                                    onClick = { menu = false; confirm = h },
                                )
                            }
                        }
                    },
                )
            }
        }
    }

    confirm?.let { h ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = surface2,
            title = { Text("ลบทุกตอนของเรื่องนี้?", color = text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "ลบ ${h.count} ตอน (${DownloadBudget.format(h.bytes)}) ของ ${h.title} ออกจากเครื่อง · ลบแล้วเลิกทำไม่ได้",
                    color = text2, fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton({
                    confirm = null
                    scope.launch { Downloads.deleteSeries(ctx, h.slug) }
                }) { Text("ลบ", color = err, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton({ confirm = null }) { Text("ยกเลิก", color = text2) } },
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        title, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun Legend(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(label, color = text2, fontSize = 11.5.sp)
    }
}

@Composable
private fun RowButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, description, Modifier.size(20.dp), tint = text2) }
}
