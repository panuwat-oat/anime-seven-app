package local.animeseven.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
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

    private var checkedThisStart = false
    private val json = Json { ignoreUnknownKeys = true }
    private val prefs get() = appContext.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val dir get() = File(appContext.cacheDir, "updates")

    init {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }

    var dismissedVersion: String?
        get() = prefs.getString("dismissed", null)
        set(v) { prefs.edit().putString("dismissed", v).apply() }

    /** Checks GitHub. [force] = ignore the once-per-start guard (Settings button). Any failure -> null. */
    suspend fun check(force: Boolean = false): UpdateInfo? {
        if (!force && checkedThisStart) return _info.value
        if (_state.value is UpdateState.Downloading) return _info.value
        checkedThisStart = true
        val found = withContext(Dispatchers.IO) { runCatching { fetchLatest() }.getOrNull() }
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
            if (!resp.isSuccessful) return null
            val rel = json.decodeFromString<GhRelease>(resp.body?.string() ?: return null)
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

/** Row for Settings ("อัปเดตแอป" group). Renders a full row. */
@Composable
fun UpdateSettingsRow() {
    val ctx = LocalContext.current
    val checker = remember { UpdateChecker.of(ctx) }
    val info by checker.info.collectAsState()
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    val latest = info

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            if (latest != null) {
                Text("มีเวอร์ชันใหม่ ${latest.version}", color = text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("ตอนนี้ ${BuildConfig.VERSION_NAME} · เช็คเองทุกครั้งที่เปิดแอป", color = text3, fontSize = 12.5.sp)
            } else {
                Text("เวอร์ชัน ${BuildConfig.VERSION_NAME}", color = text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("ล่าสุดแล้ว", color = text3, fontSize = 12.5.sp)
            }
        }
        if (latest != null) {
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(accentSoft)
                    .clickable { checker.requestSheet(true) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) { Text("อัปเดต", color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        } else {
            TextButton(
                enabled = !checking,
                onClick = {
                    scope.launch {
                        checking = true
                        checker.check(force = true)
                        checking = false
                    }
                },
            ) { Text(if (checking) "กำลังเช็ค…" else "เช็คอัปเดต", color = accent) }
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

    LaunchedEffect(Unit) { checker.check() }

    val shown = info ?: return
    val autoShow = !autoDismissed && checker.dismissedVersion != shown.version
    if (!(autoShow || requested)) return

    fun dismiss() {
        checker.dismissedVersion = shown.version
        autoDismissed = true
        checker.requestSheet(false)
    }

    ModalBottomSheet(onDismissRequest = { dismiss() }, containerColor = surface2) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(accent),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.PlayArrow, null, tint = text) }
                Column {
                    Text("มีเวอร์ชันใหม่ ${shown.version}", color = text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "ตอนนี้ ${BuildConfig.VERSION_NAME} · ${mb(shown.sizeBytes)} MB · ออก ${thaiDate(shown.publishedAt)}",
                        color = text3, fontSize = 12.5.sp,
                    )
                }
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
