package local.animeseven.ui.settings

import local.animeseven.tv.isTv
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import local.animeseven.container
import local.animeseven.download.Downloads
import local.animeseven.download.EpState
import local.animeseven.download.Prefetch
import local.animeseven.download.PrefetchPlanner
import local.animeseven.sync.SyncState
import local.animeseven.ui.components.AppChip
import local.animeseven.ui.components.PageHeader
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.lineStrong
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.okSoft
import local.animeseven.ui.theme.op
import local.animeseven.ui.theme.opSoft
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import local.animeseven.sync.firebase.RELOGIN_MESSAGE
import local.animeseven.sync.syncCauseOf
import local.animeseven.update.UpdateSettingsRow
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(onOpenDownloads: () -> Unit = {}, onOpenStats: () -> Unit = {}) {
    val c = LocalContext.current.container
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val sync by c.sync.state.collectAsStateWithLifecycle()
    val history by c.history.history.collectAsStateWithLifecycle()
    val autoNext by c.prefs.autoNext.collectAsStateWithLifecycle()
    val rate by c.prefs.playbackRate.collectAsStateWithLifecycle()
    val cacheGb by c.prefs.cacheLimitGb.collectAsStateWithLifecycle()
    val used by c.prefetchStatus.totalBytes.collectAsStateWithLifecycle()
    val statuses by c.prefetchStatus.statuses.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { c.prefetchStatus.refreshTotal() }
    var showConnect by remember { mutableStateOf(false) }
    val connectRequested by c.syncAlert.connectRequested.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(connectRequested) {
        if (connectRequested) {
            showConnect = true
            c.syncAlert.connectRequested.value = false
        }
    }
    var showClearStats by remember { mutableStateOf(false) }
    val collecting by c.stats.collecting.collectAsStateWithLifecycle()

    val onFirebase = c.firebaseAuth.signedIn
    val relogin = sync.let { it is SyncState.Error && it.message == RELOGIN_MESSAGE }
    val connected = sync !is SyncState.Off || relogin
    val liveCount = history.values.count { !it.deleted }

    val autoPrefetch by c.prefs.prefetchAuto.collectAsStateWithLifecycle()
    val metered by c.prefs.downloadMetered.collectAsStateWithLifecycle()
    val alwaysFullscreen by c.prefs.alwaysFullscreen.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        PageHeader("ตั้งค่า")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            GroupTitle("ซิงก์ประวัติข้ามเครื่อง")
            Group {
                SyncRow(sync, onFirebase, relogin, liveCount, c.firebaseAuth.email, pendingMigration = onFirebase && c.secrets.token != null) { showConnect = true }
                Cell(
                    icon = Icons.Outlined.Refresh,
                    title = "ซิงก์ตอนนี้",
                    subtitle = "ปกติดึงเองตอนเปิดแอป / จบตอน",
                    enabled = connected && !relogin && sync !is SyncState.Syncing,
                    onClick = {
                        scope.launch {
                            try {
                                c.sync.syncNow()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // shown through gist.state
                            }
                        }
                    },
                )
            }

            GroupTitle("ข้อมูลของฉัน")
            Group {
                Cell(
                    icon = Icons.Outlined.Insights,
                    title = "สถิติของฉัน",
                    subtitle = "เวลาดู · แนวที่ชอบ · พฤติกรรม · คำค้นหา",
                    onClick = onOpenStats,
                    trailing = { Chevron() },
                )
                Cell(
                    icon = Icons.Outlined.BarChart,
                    title = "เก็บสถิติการดู",
                    subtitle = (if (onFirebase) "ซิงก์กับเครื่องอื่นผ่านบัญชี Google" else "ซิงก์กับเครื่องอื่นผ่าน gist") + " · เก็บแค่ในบัญชีของคุณ",
                    onClick = { c.stats.setCollecting(!collecting) },
                    trailing = { AppSwitch(collecting) { c.stats.setCollecting(it) } },
                )
                Cell(
                    icon = Icons.Outlined.Delete,
                    iconTint = err,
                    title = "ลบสถิติทั้งหมด",
                    titleColor = err,
                    subtitle = "ประวัติการดูยังอยู่ ลบแค่สถิติ",
                    onClick = { showClearStats = true },
                )
            }

            GroupTitle("การเล่น")
            Group {
                Cell(
                    icon = Icons.Outlined.SkipNext,
                    title = "เล่นตอนถัดไปอัตโนมัติ",
                    subtitle = "นับถอยหลัง 10 วิ ตอนถึง ED",
                    trailing = { AppSwitch(autoNext) { c.prefs.setAutoNext(it) } },
                    onClick = { c.prefs.setAutoNext(!autoNext) },
                )
                if (!LocalContext.current.isTv) Cell(
                    icon = Icons.Outlined.ScreenRotation,
                    title = "เปิดหน้าดูแบบเต็มจอเสมอ",
                    subtitle = "ข้ามหน้าดูแนวตั้ง หมุนเป็นแนวนอนเลย",
                    trailing = { AppSwitch(alwaysFullscreen) { c.prefs.setAlwaysFullscreen(it) } },
                    onClick = { c.prefs.setAlwaysFullscreen(!alwaysFullscreen) },
                )
                Cell(
                    icon = Icons.Outlined.Speed,
                    title = "ความเร็วเริ่มต้น",
                    subtitle = "จำค่าที่ใช้ล่าสุดเอง · ${fmtRate(rate)}",
                )
            }

            GroupTitle("โหลดเก็บ")
            Group {
                Cell(
                    icon = Icons.Outlined.Download,
                    title = "โหลดล่วงหน้าอัตโนมัติ",
                    subtitle = "ตอนถัดไป ${PrefetchPlanner.NEXT_COUNT} ตอน ของเรื่องที่ดูช่วงนี้",
                    onClick = { c.prefs.setPrefetchAuto(!autoPrefetch); if (!autoPrefetch) Prefetch.runSoon(ctx) },
                    trailing = { AppSwitch(autoPrefetch) { on -> c.prefs.setPrefetchAuto(on); if (on) Prefetch.runSoon(ctx) } },
                )
                Cell(
                    icon = Icons.Outlined.SignalCellularAlt,
                    title = "โหลดผ่านเน็ตมือถือ",
                    subtitle = "เฉพาะตอนที่เลือกเอง",
                    onClick = { c.prefs.setDownloadMetered(!metered); Downloads.refreshSchedule(ctx) },
                    trailing = { AppSwitch(metered) { on -> c.prefs.setDownloadMetered(on); Downloads.refreshSchedule(ctx) } },
                )
                Cell(
                    icon = Icons.Outlined.Storage,
                    title = "พื้นที่เก็บวิดีโอ",
                    subtitle = "ใช้ ${fmtGb(used)} · จำกัดที่ $cacheGb GB · โหลดไว้แล้ว ${statuses.values.count { it.state == EpState.Done }} ตอน",
                    onClick = onOpenDownloads,
                    trailing = { Chevron() },
                )
                Column(Modifier.fillMaxWidth().padding(start = 50.dp, end = 14.dp, bottom = 10.dp)) {
                    Text("เพดานพื้นที่ · มีผลเมื่อเปิดแอปใหม่", color = text3, fontSize = 12.sp)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 25, 50).forEach { gb ->
                            val on = gb == cacheGb
                            AppChip(
                                "$gb GB",
                                container = if (on) accentSoft else surface3,
                                content = if (on) accent else text2,
                                border = if (on) accent else null,
                                onClick = { c.prefs.setCacheLimitGb(gb) },
                            )
                        }
                    }
                }
            }

            GroupTitle("อัปเดตแอป")
            Box(Modifier.padding(horizontal = 14.dp)) { UpdateSettingsRow() }
        }
    }

    if (showConnect) ConnectSheet(onDismiss = { showConnect = false })

    if (showClearStats) {
        AlertDialog(
            onDismissRequest = { showClearStats = false },
            containerColor = surface2,
            title = { Text("ลบสถิติทั้งหมด?", color = text, fontWeight = FontWeight.Bold) },
            text = { Text("ประวัติการดูยังอยู่ ลบแค่สถิติ ทุกเครื่องที่ซิงก์", color = text2, fontSize = 14.sp) },
            confirmButton = {
                TextButton({
                    c.stats.clearAll()
                    showClearStats = false
                }) { Text("ลบ", color = err, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton({ showClearStats = false }) { Text("ยกเลิก", color = text2) } },
        )
    }
}

private fun hhmm(ms: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

private fun fmtGb(bytes: Long): String = DecimalFormat("0.0", DecimalFormatSymbols(Locale.US)).format(bytes / 1_073_741_824.0) + " GB"

private fun fmtRate(v: Float): String = DecimalFormat("0.##", DecimalFormatSymbols(Locale.US)).format(v) + "×"

/** Section label of a flat settings list (mockup `.seth`). */
@Composable
internal fun GroupTitle(title: String) {
    Text(
        title, color = text3, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** A run of flat rows: no card, no frame. */
@Composable
internal fun Group(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) { content() }
}

@Composable
internal fun Chevron() {
    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), tint = text3)
}

/** Flat row (mockup `.set`): plain icon, title + one-line subtitle, optional trailing control; 56dp minimum. */
@Composable
internal fun Cell(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconTint: Color = text2,
    titleColor: Color = text,
    subtitleColor: Color = text3,
    badge: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) iconTint else text3)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = if (enabled) titleColor else text3, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                if (badge != null) {
                    Text(
                        badge, color = op, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(opSoft).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(subtitle, color = subtitleColor, fontSize = 12.sp)
        }
        trailing()
    }
}

@Composable
internal fun AppSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        // TV: the row itself toggles, a second focus stop on the switch would only be in the way
        onCheckedChange = if (LocalContext.current.isTv) null else onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = accent,
            checkedBorderColor = accent,
            uncheckedThumbColor = text3,
            uncheckedTrackColor = surface3,
            uncheckedBorderColor = lineStrong,
        ),
    )
}

/** The top row of the sync group: off / old gist / Google account / needs a new login (book `a-settings-sync-states`). */
@Composable
private fun SyncRow(
    sync: SyncState, onFirebase: Boolean, relogin: Boolean, liveCount: Int, email: String?, pendingMigration: Boolean, onClick: () -> Unit,
) {
    val account = "บัญชี Google" + (email?.let { " · $it" } ?: "")
    val last = (sync as? SyncState.Idle)?.lastSyncMs?.takeIf { it > 0 }?.let { " · ซิงก์ล่าสุด ${hhmm(it)}" } ?: ""
    when {
        relogin -> Cell(
            Icons.Outlined.CloudOff, "ซิงก์ไม่สำเร็จ", "ต้องล็อกอินใหม่ · แตะเพื่อล็อกอินด้วย Google",
            iconTint = err, subtitleColor = err, onClick = onClick, trailing = { Chevron() },
        )
        sync is SyncState.Off -> Cell(Icons.Outlined.CloudOff, "ยังไม่เชื่อมซิงก์", "ล็อกอินด้วย Google", onClick = onClick, trailing = { Chevron() })
        sync is SyncState.Error -> Cell(
            Icons.Outlined.CloudOff, "ซิงก์ไม่สำเร็จ",
            if (onFirebase) syncCauseOf(sync.message).short else "GitHub Gist (แบบเดิม) · ${syncCauseOf(sync.message).short}",
            iconTint = err, subtitleColor = err, badge = if (onFirebase) null else "ย้ายไปบัญชี Google", onClick = onClick, trailing = { Chevron() },
        )
        onFirebase -> Cell(
            Icons.Outlined.CloudDone,
            if (sync is SyncState.Syncing) "กำลังซิงก์…" else "เชื่อมแล้ว" + last,
            account, iconTint = ok, badge = if (pendingMigration) "ย้ายประวัติเก่ายังไม่ครบ · ลองใหม่" else null,
            onClick = onClick, trailing = { Chevron() },
        )
        else -> Cell(
            Icons.Outlined.CloudDone, "เชื่อมแล้ว · $liveCount เรื่อง",
            if (sync is SyncState.Syncing) "กำลังซิงก์…" else "GitHub Gist (แบบเดิม)$last · แตะเพื่อย้ายไปบัญชี Google",
            iconTint = ok, badge = "ย้ายไปบัญชี Google", onClick = onClick, trailing = { Chevron() },
        )
    }
}
