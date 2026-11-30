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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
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
import local.animeseven.ui.components.AppProgressBar
import local.animeseven.ui.components.Poster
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
private class Held(val slug: String, val title: String, val poster: String, val seriesId: Int?, val count: Int, val bytes: Long)

/** "ที่โหลดไว้": storage card, running downloads, what is kept per series, download settings (mockup 5). */
@Composable
fun DownloadsScreen(onOpenSeries: (Int) -> Unit, onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val c = ctx.container
    val scope = rememberCoroutineScope()
    val statuses by c.prefetchStatus.statuses.collectAsStateWithLifecycle()
    val totalBytes by c.prefetchStatus.totalBytes.collectAsStateWithLifecycle()
    val history by c.history.history.collectAsStateWithLifecycle()
    val cacheGb by c.prefs.cacheLimitGb.collectAsStateWithLifecycle()
    val auto by c.prefs.prefetchAuto.collectAsStateWithLifecycle()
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

    val held: List<Held> = remember(statuses, history) {
        statuses.entries
            .filter { (_, v) -> v.state == EpState.Done }
            .mapNotNull { (k, v) -> PrefetchPlanner.parseKey(k)?.let { (slug, _) -> slug to v } }
            .groupBy({ it.first }, { it.second })
            .map { (slug, list) ->
                val rec: Record? = history[slug]?.takeIf { !it.deleted }
                Held(
                    slug = slug,
                    title = list.firstOrNull { it.seriesTitle.isNotEmpty() }?.seriesTitle ?: rec?.title ?: slug,
                    poster = list.firstOrNull { it.poster.isNotEmpty() }?.poster.orEmpty(),
                    seriesId = list.firstOrNull { it.seriesId > 0 }?.seriesId ?: seriesIdOf(rec?.seriesUrl)
                        ?: YtCatalog.idForSlug(slug) ?: FourHdCatalog.idForSlug(slug) ?: FairyCatalog.idForSlug(slug),
                    count = list.size,
                    bytes = list.sumOf { it.bytes },
                )
            }
            .sortedByDescending { it.bytes }
    }
    var confirm by remember { mutableStateOf<Held?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(start = if (onBack == null) 16.dp else 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // a bottom-bar tab now: no back arrow unless a caller wants one
            if (onBack != null) IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "กลับ", tint = text) }
            Text("ที่โหลดไว้", color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            // storage card
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(shape).background(surface).border(1.dp, line, shape).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Text(DownloadBudget.formatGb(totalBytes), color = text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("จากเพดาน $cacheGb GB · เครื่องว่าง ${DownloadBudget.formatGb(free)}", color = text3, fontSize = 12.sp)
                }
                SpaceMeter(manualDone, 0L, autoBytes, limit)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Legend(ok, "เลือกเอง ${DownloadBudget.formatGb(manualDone)}")
                    Legend(text3, "อัตโนมัติ ${DownloadBudget.formatGb(autoBytes)}")
                }
            }

            if (activeRows.isNotEmpty()) {
                SectionTitle("กำลังโหลด · ${activeRows.size}")
                for ((slug, ep, st) in activeRows) {
                    val title = "${st.seriesTitle.ifEmpty { history[slug]?.title ?: slug }} · ตอน $ep"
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
                    DlRow(
                        poster = st.poster, title = title, sub = sub, subColor = if (st.state == EpState.Failed) err else text3,
                        progress = if (st.state == EpState.Downloading || st.state == EpState.Paused) st.percent / 100f else null,
                        onClick = st.seriesId.takeIf { it > 0 }?.let { id -> { onOpenSeries(id) } },
                    ) {
                        when (st.state) {
                            EpState.Downloading, EpState.Queued ->
                                RowButton(Icons.Filled.Pause, "หยุดชั่วคราว") { Downloads.pause(ctx, slug, ep) }
                            EpState.Paused -> RowButton(Icons.Filled.PlayArrow, "โหลดต่อ") { Downloads.resume(ctx, slug, ep) }
                            else -> RowButton(Icons.Outlined.Refresh, "ลองใหม่") { Downloads.retry(ctx, slug, ep) }
                        }
                        RowButton(Icons.Outlined.Close, "ยกเลิกการโหลด") { Downloads.cancel(ctx, slug, ep) }
                    }
                }
            }

            SectionTitle("เก็บไว้")
            if (held.isEmpty()) {
                Text("ยังไม่มีตอนที่โหลดไว้", color = text3, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            for (h in held) {
                DlRow(
                    poster = h.poster, title = h.title, sub = "${h.count} ตอน · ${DownloadBudget.format(h.bytes)}",
                    onClick = h.seriesId?.let { id -> { onOpenSeries(id) } },
                ) {
                    RowButton(Icons.Outlined.Delete, "ลบทุกตอนของเรื่องนี้") { confirm = h }
                }
            }

            SectionTitle("ตั้งค่า")
            Group {
                Cell(
                    icon = Icons.Outlined.Download,
                    title = "โหลดล่วงหน้าอัตโนมัติ",
                    subtitle = "ตอนถัดไป ${PrefetchPlanner.NEXT_COUNT} ตอน ของเรื่องที่ดูช่วงนี้",
                    onClick = { c.prefs.setPrefetchAuto(!auto); if (!auto) Prefetch.runSoon(ctx) },
                    trailing = { AppSwitch(auto) { on -> c.prefs.setPrefetchAuto(on); if (on) Prefetch.runSoon(ctx) } },
                )
                Cell(
                    icon = Icons.Outlined.SignalCellularAlt,
                    title = "โหลดผ่านเน็ตมือถือ",
                    subtitle = "เฉพาะตอนที่เลือกเอง",
                    last = true,
                    onClick = { c.prefs.setDownloadMetered(!metered); Downloads.refreshSchedule(ctx) },
                    trailing = { AppSwitch(metered) { on -> c.prefs.setDownloadMetered(on); Downloads.refreshSchedule(ctx) } },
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
        title, color = text3, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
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
    IconButton(onClick, Modifier.size(40.dp)) { Icon(icon, description, Modifier.size(20.dp), tint = text2) }
}

/** Row of the downloads screen: 44dp thumb, title, sub line, optional progress bar, trailing buttons. */
@Composable
private fun DlRow(
    poster: String,
    title: String,
    sub: String,
    subColor: androidx.compose.ui.graphics.Color = text3,
    progress: Float? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Poster(poster.ifEmpty { null }, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = subColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (progress != null) AppProgressBar(progress, Modifier.padding(top = 6.dp), height = 3.dp)
        }
        trailing()
    }
}
