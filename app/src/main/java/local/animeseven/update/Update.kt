package local.animeseven.update

import local.animeseven.container
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import local.animeseven.ui.components.AppSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import local.animeseven.BuildConfig
import local.animeseven.container
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.errSoft
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.okSoft
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import okhttp3.Request
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

data class UpdateInfo(
    val version: String,
    val sizeBytes: Long,
    val publishedAt: String,
    val notes: String,
    val apkUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val progress: Float, val bytes: Long) : UpdateState
    data class ReadyToInstall(val file: File) : UpdateState
    data class Error(val msg: String) : UpdateState
}

@Serializable
private data class GhAsset(val name: String = "", val size: Long = 0, val browser_download_url: String = "")

@Serializable
private data class GhRelease(
    val tag_name: String = "",
    val body: String? = null,
    val published_at: String = "",
    val assets: List<GhAsset> = emptyList(),
)

/** Self-update from GitHub Releases. Get with [UpdateChecker.of]. */
class UpdateChecker private constructor(private val appContext: Context) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Set by the Settings chip to ask [UpdatePrompt] to show the sheet. */
    private val _sheetRequested = MutableStateFlow(false)
    val sheetRequested: StateFlow<Boolean> = _sheetRequested.asStateFlow()
    fun requestSheet(show: Boolean) { _sheetRequested.value = show }

    private val _info = MutableStateFlow<UpdateInfo?>(null)
    /** Latest release found (stays set while downloading / ready). */
    val info: StateFlow<UpdateInfo?> = _info.asStateFlow()

    enum class Status { Idle, Checking, UpToDate, Failed }
    private val _status = MutableStateFlow(Status.Idle)
    /** Settings-row feedback; UpToDate/Failed only after a forced (manual) check. */
    val status: StateFlow<Status> = _status.asStateFlow()

    /** Compact "new version" pill shown once per process (see [UpdatePrompt]). */
    private val _toast = MutableStateFlow(false)
    val toast: StateFlow<Boolean> = _toast.asStateFlow()
    fun showToast(show: Boolean) { _toast.value = show }
    var toastShown = false

    val lastCheckMs: Long get() = prefs.getLong("lastCheck", 0L)

    private var checkedThisStart = false
    private val json = Json { ignoreUnknownKeys = true }
    private val prefs get() = appContext.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val dir get() = File(appContext.cacheDir, "updates")

    /**
     * Version the installer was last opened for, but this (new) process still runs an older build:
     * the update did not take (installer failed or was cancelled). Read once per process, then cleared.
     */
    val failedVersion: String?

    init {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
        val pending = prefs.getString("pendingTo", null)
        prefs.edit().remove("pendingTo").apply()
        failedVersion = pending?.takeIf { compareVersions(it, BuildConfig.VERSION_NAME) > 0 }
    }

    var dismissedVersion: String?
        get() = prefs.getString("dismissed", null)
        set(v) { prefs.edit().putString("dismissed", v).apply() }

    /** Checks GitHub. [force] = ignore the once-per-start guard (Settings button). Failure -> null, with [status] = Failed when forced. */
    suspend fun check(force: Boolean = false): UpdateInfo? {
        if (!force && checkedThisStart) return _info.value
        if (_state.value is UpdateState.Downloading) return _info.value
        checkedThisStart = true
        _status.value = Status.Checking
        val result = withContext(Dispatchers.IO) { runCatching { fetchLatest() } }
        val found = result.getOrNull()
        if (result.isSuccess) prefs.edit().putLong("lastCheck", System.currentTimeMillis()).apply()
        _status.value = when {
            !force -> Status.Idle
            result.isFailure -> Status.Failed
            found == null -> Status.UpToDate
            else -> Status.Idle
        }
        if (_state.value !is UpdateState.Downloading) {
            _info.value = found
            _state.value = if (found != null) UpdateState.Available(found) else UpdateState.Idle
        }
        return found
    }

    private fun fetchLatest(): UpdateInfo? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        appContext.container.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val rel = json.decodeFromString<GhRelease>(resp.body?.string() ?: error("empty body"))
            if (compareVersions(rel.tag_name, BuildConfig.VERSION_NAME) <= 0) return null
            val apk = rel.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) } ?: return null
            return UpdateInfo(
                version = rel.tag_name.removePrefix("v"),
                sizeBytes = apk.size,
                publishedAt = rel.published_at,
                notes = rel.body.orEmpty().trim(),
                apkUrl = apk.browser_download_url,
            )
        }
    }

    /** Release notes of the installed version, or null when they can't be fetched. */
    suspend fun currentNotes(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/tags/v${BuildConfig.VERSION_NAME}")
                .header("Accept", "application/vnd.github+json")
                .build()
            appContext.container.okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                json.decodeFromString<GhRelease>(resp.body?.string() ?: error("empty body")).body.orEmpty().trim()
            }
        }.getOrNull()
    }

    /** Download then launch installer. Safe to call again after an error. */
    suspend fun downloadAndInstall() {
        val target = _info.value ?: return
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(0f, 0L)
        val result = withContext(Dispatchers.IO) { runCatching { download(target) } }
        result.onSuccess { file ->
            _state.value = UpdateState.ReadyToInstall(file)
            launchInstaller(file)
        }.onFailure {
            _state.value = UpdateState.Error(it.message ?: "ดาวน์โหลดไม่สำเร็จ")
        }
    }

    private fun download(target: UpdateInfo): File {
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "anime-seven-${target.version}.apk")
        val req = Request.Builder().url(target.apkUrl).build()
        appContext.container.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("ดาวน์โหลดไม่สำเร็จ (${resp.code})")
            val body = resp.body ?: error("ไม่มีข้อมูล")
            val total = if (target.sizeBytes > 0) target.sizeBytes else body.contentLength()
            var done = 0L
            body.byteStream().use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        _state.value = UpdateState.Downloading(
                            if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f, done,
                        )
                    }
                }
            }
        }
        val head = ByteArray(2)
        out.inputStream().use { it.read(head) }
        if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
            out.delete(); error("ไฟล์ที่โหลดมาไม่ใช่ APK")
        }
        if (target.sizeBytes > 0 && out.length() != target.sizeBytes) {
            out.delete(); error("ขนาดไฟล์ไม่ตรง ลองใหม่อีกครั้ง")
        }
        return out
    }

    /** APK waiting for the unknown-sources permission; installed by [resumePendingInstall] on return. */
    private var pendingInstall: File? = null

    /** Call from Activity.onResume: continues the install once the user granted the permission. */
    fun resumePendingInstall() {
        val file = pendingInstall ?: return
        if (!appContext.packageManager.canRequestPackageInstalls()) return
        pendingInstall = null
        if (file.exists()) launchInstaller(file)
    }

    /** Launch the installer for a downloaded file; asks for the unknown-sources permission first if needed. */
    fun launchInstaller(file: File) {
        val ctx = appContext
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            pendingInstall = file
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        _info.value?.version?.let { prefs.edit().putString("pendingTo", it).apply() }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    companion object {
        @Volatile private var instance: UpdateChecker? = null
        fun of(context: Context): UpdateChecker =
            instance ?: synchronized(this) {
                instance ?: UpdateChecker(context.applicationContext).also { instance = it }
            }
    }
}

private fun mb(bytes: Long): String = String.format(Locale.US, "%.1f", bytes / 1_048_576.0)

private val thaiMonths = listOf("ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค.")

internal fun thaiDate(iso: String): String = runCatching {
    val d = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
    "${d.dayOfMonth} ${thaiMonths[d.monthValue - 1]} ${d.year + 543}"
}.getOrDefault("")

private val timeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
private fun hhmm(ms: Long): String =
    java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFmt)

@Composable
private fun IconBubble(icon: ImageVector, bg: Color, tint: Color) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(18.dp), tint = tint)
    }
}

/** "อัปเดตแอป" group content for Settings (mockup 6a/6b): version cell + always-visible check button + what's-new cell. */
@Composable
fun UpdateSettingsRow() {
    val ctx = LocalContext.current
    val checker = remember { UpdateChecker.of(ctx) }
    val info by checker.info.collectAsState()
    val status by checker.status.collectAsState()
    val scope = rememberCoroutineScope()
    var showNotes by remember { mutableStateOf(false) }
    val latest = info
    val last = checker.lastCheckMs
    val lastTxt = if (last > 0) "เช็คล่าสุด ${hhmm(last)} · " else ""
    val shape = RoundedCornerShape(16.dp)

    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    status == UpdateChecker.Status.Checking -> IconBubble(Icons.Outlined.Info, surface3, text2)
                    latest != null -> IconBubble(Icons.Filled.Download, accentSoft, accent)
                    status == UpdateChecker.Status.Failed -> IconBubble(Icons.Outlined.ErrorOutline, errSoft, err)
                    status == UpdateChecker.Status.UpToDate -> IconBubble(Icons.Filled.Check, okSoft, ok)
                    else -> IconBubble(Icons.Outlined.Info, surface3, text2)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (latest != null && status != UpdateChecker.Status.Checking) "มีเวอร์ชันใหม่ ${latest.version}"
                        else "Anime Seven ${BuildConfig.VERSION_NAME}",
                        color = text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    )
                    val (sub, subColor) = when {
                        status == UpdateChecker.Status.Checking -> "กำลังถาม GitHub…" to text3
                        latest != null ->
                            "ตอนนี้ ${BuildConfig.VERSION_NAME} · ${mb(latest.sizeBytes)} MB · ออก ${thaiDate(latest.publishedAt)}" to text3
                        status == UpdateChecker.Status.Failed -> "เช็คไม่ได้ — ไม่มีอินเทอร์เน็ต หรือ GitHub ไม่ตอบ" to err
                        status == UpdateChecker.Status.UpToDate -> "เป็นเวอร์ชันล่าสุดแล้ว · เช็คเมื่อ ${hhmm(last)}" to ok
                        else -> "${lastTxt}เช็คเองทุกครั้งที่เปิดแอป" to text3
                    }
                    Text(sub, color = subColor, fontSize = 12.5.sp)
                }
            }
            val busy = status == UpdateChecker.Status.Checking
            val btnMod = Modifier.fillMaxWidth().height(44.dp)
            if (latest != null && !busy) {
                Button(
                    onClick = { checker.requestSheet(true) }, modifier = btnMod,
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = text),
                ) {
                    Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("ดูรายละเอียดและติดตั้ง")
                }
            } else {
                Button(
                    enabled = !busy,
                    onClick = { scope.launch { checker.check(force = true) } }, modifier = btnMod,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = surface3, contentColor = text,
                        disabledContainerColor = surface3, disabledContentColor = text3,
                    ),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = text3, strokeWidth = 2.dp)
                    else Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            busy -> "กำลังเช็ค…"
                            status == UpdateChecker.Status.Failed -> "ลองอีกครั้ง"
                            else -> "เช็คเวอร์ชันล่าสุด"
                        },
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clickable { showNotes = true }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBubble(Icons.Outlined.Description, surface3, text2)
            Column(Modifier.weight(1f)) {
                Text("มีอะไรใหม่ในเวอร์ชันนี้", color = text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(BuildConfig.VERSION_NAME, color = text3, fontSize = 12.5.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = text3)
        }
    }
    if (showNotes) CurrentNotesSheet(checker) { showNotes = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrentNotesSheet(checker: UpdateChecker, onClose: () -> Unit) {
    var notes by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { notes = checker.currentNotes(); loading = false }
    AppSheet(onClose, skipPartiallyExpanded = false) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()
                .fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(surface3).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text("มีอะไรใหม่ใน ${BuildConfig.VERSION_NAME}", color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    loading -> "กำลังโหลด…"
                    notes == null -> "โหลดบันทึกเวอร์ชันไม่ได้ ลองใหม่ภายหลัง"
                    notes!!.isBlank() -> "ไม่มีบันทึกสำหรับเวอร์ชันนี้"
                    else -> notes!!
                },
                color = text2, fontSize = 13.sp, lineHeight = 22.sp,
            )
        }
    }
}

/** Compact pill (mockup 6c) shown once per process when the previously dismissed version is still pending. */
@Composable
fun UpdateToast() {
    val ctx = LocalContext.current
    val checker = remember { UpdateChecker.of(ctx) }
    val show by checker.toast.collectAsState()
    val info by checker.info.collectAsState()
    val v = info ?: return
    val homeBusy by local.animeseven.ui.home.HomeToasts.busy.collectAsState()
    val syncBar by ctx.container.syncAlert.bar.collectAsState()
    val reduced = local.animeseven.ui.theme.rememberReducedMotion()
    val slidePx = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.roundToPx() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        androidx.compose.animation.AnimatedVisibility(
            visible = show && !homeBusy && syncBar == null,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(250, easing = local.animeseven.ui.theme.Motion.Enter)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(250, easing = local.animeseven.ui.theme.Motion.Enter)) { if (reduced) 0 else slidePx },
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150, easing = local.animeseven.ui.theme.Motion.Exit)) +
                androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(150, easing = local.animeseven.ui.theme.Motion.Exit)) { if (reduced) 0 else slidePx },
        ) {
        Row(
            Modifier.padding(bottom = 96.dp).navigationBarsPadding().clip(RoundedCornerShape(50)).background(surface3)
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.Download, null, Modifier.size(18.dp), tint = accent)
            Text("มีเวอร์ชันใหม่ ${v.version}", color = text, fontSize = 13.sp)
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(accent)
                    .clickable { checker.showToast(false); checker.requestSheet(true) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) { Text("ดู", color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
        }
    }
}

/** Bottom sheet shown once per new version on app start (mockup 4c). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatePrompt() {
    val ctx = LocalContext.current
    val checker = remember { UpdateChecker.of(ctx) }
    val state by checker.state.collectAsState()
    val info by checker.info.collectAsState()
    val requested by checker.sheetRequested.collectAsState()
    val scope = rememberCoroutineScope()
    var autoDismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val found = checker.check()
        if (found != null && checker.dismissedVersion == found.version && !checker.toastShown) {
            checker.toastShown = true
            checker.showToast(true)
            delay(6000)
            checker.showToast(false)
        }
    }

    val shown = info ?: return
    val failed = checker.failedVersion == shown.version
    val autoShow = !autoDismissed && (checker.dismissedVersion != shown.version || failed)
    if (!(autoShow || requested)) return

    fun dismiss() {
        checker.dismissedVersion = shown.version
        autoDismissed = true
        checker.requestSheet(false)
    }

    AppSheet({ dismiss() }, skipPartiallyExpanded = false) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(accent),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.PlayArrow, null, tint = text) }
                Column {
                    Text(
                        if (failed) "อัปเดตเป็น ${shown.version} ไม่สำเร็จ" else "มีเวอร์ชันใหม่ ${shown.version}",
                        color = text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "ตอนนี้ ${BuildConfig.VERSION_NAME} · ${mb(shown.sizeBytes)} MB · ออก ${thaiDate(shown.publishedAt)}",
                        color = text3, fontSize = 12.5.sp,
                    )
                }
            }
            if (failed) {
                Text(
                    "แอปยังเป็นเวอร์ชันเดิม — ตัวติดตั้งของ Android ไม่ได้ติดตั้งให้ (ถูกยกเลิกหรือติดตั้งไม่ผ่าน) กด \"ติดตั้ง\" เพื่อลองอีกครั้ง",
                    color = err, fontSize = 12.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (shown.notes.isNotBlank()) {
                Column(
                    Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(surface3).padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text("มีอะไรใหม่", color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(shown.notes, color = text2, fontSize = 13.sp, lineHeight = 22.sp)
                }
            }
            val st = state
            if (st is UpdateState.Downloading) {
                Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("กำลังดาวน์โหลด…", color = text2, fontSize = 12.5.sp)
                    Text("${mb(st.bytes)} / ${mb(shown.sizeBytes)} MB", color = text2, fontSize = 12.5.sp)
                }
                LinearProgressIndicator(
                    progress = { st.progress },
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = accent, trackColor = surface3,
                )
            }
            if (st is UpdateState.Error) {
                Text(st.msg, color = err, fontSize = 12.5.sp, modifier = Modifier.padding(top = 12.dp))
            }
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { dismiss() }, modifier = Modifier.weight(1f)) {
                    Text("ไว้ทีหลัง", color = text)
                }
                Button(
                    enabled = st !is UpdateState.Downloading,
                    onClick = {
                        if (st is UpdateState.ReadyToInstall) checker.launchInstaller(st.file)
                        else scope.launch { checker.downloadAndInstall() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = text),
                    modifier = Modifier.weight(1.4f),
                ) { Text("ติดตั้ง") }
            }
            Text(
                "โหลดเสร็จ Android จะถามยืนยัน \"ติดตั้งอัปเดต\" อีกครั้ง · ครั้งแรกต้องอนุญาต \"ติดตั้งแอปที่ไม่รู้จัก\" ให้แอปนี้ · ประวัติ/ค่าตั้งต่าง ๆ ไม่หาย",
                color = text3, fontSize = 11.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}
