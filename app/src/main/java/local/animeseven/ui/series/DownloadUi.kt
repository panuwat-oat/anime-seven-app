package local.animeseven.ui.series

import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.animeseven.download.DownloadBudget
import local.animeseven.download.Downloads
import local.animeseven.download.EpState
import local.animeseven.download.EpStatus
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

/** Live "is there a network" flag (drives the offline filter of the series page). */
@Composable
fun rememberOnline(): Boolean {
    val ctx = LocalContext.current
    var online by remember { mutableStateOf(Downloads.isOnline(ctx)) }
    DisposableEffect(ctx) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) { online = Downloads.isOnline(ctx) }
        }
        val registered = try { cm.registerDefaultNetworkCallback(cb); true } catch (e: Exception) { false }
        onDispose { if (registered) try { cm.unregisterNetworkCallback(cb) } catch (_: Exception) { } }
    }
    return online
}

/** 13dp status badge in the top-left of an episode cell (mockup `.ep .b`). */
@Composable
fun DlBadge(st: EpStatus?, modifier: Modifier = Modifier) {
    val m = Modifier.then(modifier).size(13.dp)
    when (DownloadSelection.markOf(st)) {
        CellMark.None -> {}
        CellMark.AutoDone -> Icon(Icons.Filled.DownloadDone, "โหลดแล้ว", m, tint = text3)
        CellMark.ManualDone -> Icon(Icons.Filled.Bookmark, "เลือกโหลดเอง", m, tint = ok)
        CellMark.Downloading -> ProgressRing(((st?.percent ?: 0f) / 100f).coerceIn(0f, 1f), m)
        CellMark.Queued -> Icon(Icons.Outlined.Schedule, "รอคิว", m, tint = text3)
        CellMark.Paused -> Icon(Icons.Filled.Pause, "หยุดไว้", m, tint = text3)
        CellMark.Failed -> Icon(Icons.Filled.Error, "โหลดไม่สำเร็จ", m, tint = err)
    }
}

@Composable
private fun ProgressRing(fraction: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = 2.dp.toPx()
        val inset = w / 2
        val s = Size(size.width - w, size.height - w)
        drawArc(Color.White.copy(alpha = 0.15f), 0f, 360f, false, Offset(inset, inset), s, style = Stroke(w))
        drawArc(text, -90f, 360f * fraction.coerceAtLeast(0.04f), false, Offset(inset, inset), s, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Check circle in the top-right of a cell in select mode. */
@Composable
fun SelectCheck(selected: Boolean, modifier: Modifier = Modifier) {
    val base = Modifier.then(modifier).size(16.dp).clip(CircleShape)
    if (selected) {
        Box(base.background(accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, Modifier.size(11.dp), tint = Color.White)
        }
    } else {
        Box(base.border(1.5.dp, text3, CircleShape))
    }
}

/** Replaces the page header in select mode (mockup 2). */
@Composable
fun SelectBar(count: Int, onClose: () -> Unit, onAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(surface2).statusBarsPadding().height(56.dp).padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconButton(onClose, Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "ออกจากโหมดเลือก", tint = text) }
        Text("เลือกแล้ว $count ตอน", color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Box(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onAll).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("เลือกทั้งหน้า", color = Color(0xFFFDA4AF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The row above the episode grid: left caption, right caption. */
@Composable
fun SectRow(left: String, right: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(left, color = text3, fontSize = 12.sp)
        Text(right, color = text3, fontSize = 12.sp)
    }
}

/** Bottom tray of the select mode (mockup 2): count + estimate, free space, meter, button. */
@Composable
fun SelectionTray(
    count: Int,
    estimate: Long,
    freeDisk: Long,
    manualHeld: Long,
    autoBytes: Long,
    limit: Long,
    fits: Boolean,
    onDownload: () -> Unit,
    onOpenDownloads: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().background(surface).border(1.dp, line).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text("$count ตอน · ประมาณ ${DownloadBudget.format(estimate)}", color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("ว่าง ${DownloadBudget.format(freeDisk)}", color = text3, fontSize = 12.sp)
        }
        SpaceMeter(manualHeld, estimate, autoBytes, limit)
        val noSpace = count > 0 && !fits
        if (noSpace && onOpenDownloads != null) {
            Text(
                "เพดานเต็มด้วยตอนที่เลือกโหลดเอง · ดูที่โหลดไว้", color = Color(0xFFFDA4AF), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onOpenDownloads),
            )
        }
        AppButton(
            if (noSpace) "พื้นที่ไม่พอ" else "โหลด $count ตอน", onClick = onDownload,
            modifier = Modifier.fillMaxWidth(), icon = Icons.Outlined.Download, enabled = count > 0 && fits,
        )
    }
}

/** Storage meter: green = manual downloads, red = what is being added, grey = automatic prefetch. */
@Composable
fun SpaceMeter(manual: Long, adding: Long, auto: Long, limit: Long, modifier: Modifier = Modifier, addingColor: Color = accent) {
    val cap = limit.coerceAtLeast(1L).toFloat()
    val parts = listOf(manual to ok, adding to addingColor, auto to text3).map { (b, col) -> (b / cap).coerceAtLeast(0f) to col }
    var left = 1f
    Row(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(surface3)) {
        for ((f, col) in parts) {
            val w = f.coerceAtMost(left)
            left -= w
            if (w > 0.001f) Box(Modifier.weight(w).fillMaxHeight().background(col))
        }
        if (left > 0.001f) Box(Modifier.weight(left).fillMaxHeight())
    }
}

/** Mockup 3: asked once per batch when the network is metered and mobile-data downloads are off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeteredSheet(count: Int, estimate: Long, onDismiss: () -> Unit, onConfirm: (allowMetered: Boolean) -> Unit) {
    var useMobile by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = surface2,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("ตอนนี้ใช้เน็ตมือถืออยู่", color = text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("$count ตอนใช้เน็ตประมาณ ${DownloadBudget.format(estimate)}", color = text2, fontSize = 13.sp)
            MeteredOption(!useMobile, "รอต่อ Wi-Fi แล้วค่อยโหลด", "เข้าคิวไว้ โหลดเองเมื่อต่อ Wi-Fi") { useMobile = false }
            MeteredOption(useMobile, "โหลดเลยด้วยเน็ตมือถือ", "ครั้งนี้ครั้งเดียว") { useMobile = true }
            AppButton(
                if (useMobile) "โหลดเลย $count ตอน" else "เข้าคิว $count ตอน",
                onClick = { onConfirm(useMobile) }, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MeteredOption(on: Boolean, title: String, sub: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (on) accentSoft else Color.Transparent)
            .border(1.dp, if (on) accent else line, shape).clickable(onClick = onClick).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(18.dp).clip(CircleShape).border(2.dp, if (on) accent else text3, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(accent)) }
        Column {
            Text(title, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = text3, fontSize = 12.sp)
        }
    }
}

/** Mockup 4: long-press sheet of an episode that already has a download status. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeDownloadSheet(
    title: String,
    st: EpStatus,
    estimate: Long,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onMakeAuto: () -> Unit,
    onDelete: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = surface2,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val stateText = when (st.state) {
                    EpState.Done -> if (st.manual) "โหลดแล้ว · เลือกเอง" else "โหลดแล้ว · อัตโนมัติ"
                    EpState.Downloading -> "กำลังโหลด · ${st.percent.toInt()}%"
                    EpState.Queued -> "รอคิว"
                    EpState.Paused -> "หยุดไว้"
                    EpState.Failed -> "โหลดไม่สำเร็จ"
                }
                InfoChip(stateText, if (st.state == EpState.Done && st.manual) ok else if (st.state == EpState.Failed) err else text2)
                InfoChip(
                    if (st.state == EpState.Done && st.bytes > 0) DownloadBudget.format(st.bytes)
                    else "~" + DownloadBudget.format(estimate),
                    text2,
                )
                InfoChip("1080p", text2)
            }
            val note = when {
                st.state == EpState.Done && st.manual -> "เก็บไว้จนกว่าจะลบเอง ไม่ถูกลบตอนพื้นที่เต็ม"
                st.state == EpState.Done -> "โหลดอัตโนมัติ · ถูกลบเองหลังดูจบหรือเมื่อพื้นที่เต็ม"
                st.state == EpState.Failed -> st.error.ifEmpty { "โหลดไม่สำเร็จ" }
                else -> "โหลดต่อเองได้แม้ปิดแอป"
            }
            Text(note, color = if (st.state == EpState.Failed) err else text2, fontSize = 13.sp, lineHeight = 20.sp)
            Column {
                when (st.state) {
                    EpState.Done -> {
                        SheetAction(Icons.Filled.PlayArrow, "เล่นตอนนี้", onClick = onPlay)
                        if (st.manual) SheetAction(Icons.Filled.DownloadDone, "ให้ลบเองหลังดูจบ", "เปลี่ยนเป็นแบบอัตโนมัติ", onClick = onMakeAuto)
                        SheetAction(Icons.Outlined.Delete, "ลบไฟล์ตอนนี้", color = err, onClick = onDelete)
                    }
                    EpState.Queued, EpState.Downloading -> {
                        SheetAction(Icons.Filled.Pause, "หยุดชั่วคราว", onClick = onPause)
                        SheetAction(Icons.Outlined.Close, "ยกเลิกการโหลด", color = err, onClick = onCancel)
                    }
                    EpState.Paused -> {
                        SheetAction(Icons.Filled.PlayArrow, "โหลดต่อ", onClick = onResume)
                        SheetAction(Icons.Outlined.Close, "ยกเลิกการโหลด", color = err, onClick = onCancel)
                    }
                    EpState.Failed -> {
                        SheetAction(Icons.Outlined.Refresh, "ลองใหม่", onClick = onRetry)
                        SheetAction(Icons.Outlined.Delete, "ลบออก", color = err, onClick = onCancel)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoChip(label: String, color: Color) {
    Text(
        label, color = color, fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(surface3).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, sub: String? = null, color: Color = text, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = color)
        Text(label, color = color, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (sub != null) Text(sub, color = text3, fontSize = 12.sp)
    }
}
