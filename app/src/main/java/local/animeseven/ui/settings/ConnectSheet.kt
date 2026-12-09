package local.animeseven.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.animeseven.container
import local.animeseven.sync.SyncState
import local.animeseven.sync.firebase.AuthException
import local.animeseven.sync.firebase.DeviceCode
import local.animeseven.BuildConfig
import local.animeseven.sync.firebase.FirebaseConfig
import local.animeseven.sync.firebase.ConnectStart
import local.animeseven.sync.firebase.MigrateResult
import local.animeseven.sync.firebase.connectStart
import local.animeseven.sync.firebase.googleIdTokenViaCredentialManager
import local.animeseven.sync.firebase.hasPlayServices
import local.animeseven.tv.isTv
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.AppSheet
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.errSoft
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.okSoft
import local.animeseven.ui.theme.op
import local.animeseven.ui.theme.opSoft
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import local.animeseven.ui.theme.lineStrong
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface Stage {
    data object Entry : Stage

    /** [code] null = still asking Google; [problem] set = the code is dead (expired / denied / offline). */
    data class Code(val code: DeviceCode?, val problem: String? = null) : Stage
    data class Migrating(val hadGist: Boolean) : Stage
    data class Done(val migrated: Boolean, val series: Int = 0, val events: Int = 0) : Stage
    data class Partial(val reason: String) : Stage
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Google login (UI book `a-connect*`, `t-connect-code`). Phone with Play: account picker (Credential Manager), else
 * device-flow code; TV: code only. After a login the old gist is migrated, then the result is shown.
 * Tokens stay inside FirebaseAuth; nothing here logs them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val tv = ctx.isTv
    val cfg = remember { FirebaseConfig.fromBuildConfig() }
    val sync by c.sync.state.collectAsStateWithLifecycle()
    val relogin = c.firebaseAuth.needsRelogin
    var stage by remember { mutableStateOf<Stage>(
        when (connectStart(c.firebaseAuth.signedIn, relogin, c.secrets.token != null)) {
            ConnectStart.Login -> Stage.Entry
            ConnectStart.Connected -> Stage.Done(false)
            ConnectStart.Unfinished -> if (c.migration.running) Stage.Migrating(true) else Stage.Partial("ยังย้ายจาก gist ไม่เสร็จ")
        },
    ) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = c.scope // sign-in and migration finish even when the sheet is swiped away

    suspend fun migrate() {
        val hadGist = c.secrets.token != null
        stage = Stage.Migrating(hadGist)
        stage = when (val r = c.migration.run()) {
            is MigrateResult.Done -> Stage.Done(hadGist, r.series, r.events)
            is MigrateResult.Partial -> Stage.Partial(r.reason)
        }
    }

    /** From a Google ID token to a finished migration. The router switches right after the uid is stored. */
    suspend fun afterToken(idToken: String) {
        c.firebaseAuth.signInWithGoogleIdToken(idToken)
        c.sync.onSignedInChanged()
        migrate()
    }

    fun startCode() {
        job?.cancel()
        error = null
        stage = Stage.Code(null)
        job = scope.launch {
            try {
                val dc = c.firebaseAuth.startDeviceFlow()
                stage = Stage.Code(dc)
                afterToken(c.firebaseAuth.awaitDeviceFlow(dc))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                stage = Stage.Code(null, "เน็ตไม่ติด ลองขอรหัสใหม่ (${e.javaClass.simpleName})")
            } catch (e: AuthException) {
                stage = Stage.Code((stage as? Stage.Code)?.code, e.message ?: "ล็อกอินไม่สำเร็จ")
            } catch (e: Exception) {
                stage = Stage.Code((stage as? Stage.Code)?.code, e.message ?: "ล็อกอินไม่สำเร็จ")
            }
        }
    }

    fun startGoogle() {
        val activity = ctx.findActivity() ?: return
        busy = true
        error = null
        job = scope.launch {
            try {
                val token = googleIdTokenViaCredentialManager(activity, cfg.webClientId)
                if (token == null) error = "ไม่ได้เลือกบัญชี Google · ลองอีกครั้ง หรือใช้รหัสบนเครื่องอื่นแทน"
                else afterToken(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                error = "เน็ตไม่ติด ลองอีกครั้ง (${e.javaClass.simpleName}: ${e.message.orEmpty().take(60)})"
            } catch (e: Exception) {
                error = e.message ?: "ล็อกอินไม่สำเร็จ"
            } finally {
                busy = false
            }
        }
    }

    fun startEmulator() {
        busy = true
        error = null
        job = scope.launch {
            try {
                afterToken("""{"sub":"emu-user-1","email":"test@example.com","email_verified":true}""")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "ล็อกอินไม่สำเร็จ"
            } finally {
                busy = false
            }
        }
    }

    // a TV has no account picker: go straight to the code (without the TV client secret the entry view says so)
    LaunchedEffect(Unit) { if (tv && stage == Stage.Entry && cfg.hasTvSecret) startCode() }

    fun dismiss() {
        if (stage is Stage.Code) job?.cancel()
        onDismiss()
    }

    AppSheet(::dismiss, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 18.dp)) {
            when (val s = stage) {
                Stage.Entry -> EntryView(
                    tv = tv,
                    showGoogle = !tv && hasPlayServices(ctx),
                    hasSecret = cfg.hasTvSecret,
                    busy = busy,
                    error = error,
                    onGoogle = ::startGoogle,
                    onCode = ::startCode,
                    onEmulator = ::startEmulator,
                    onCancel = ::dismiss,
                )
                is Stage.Code -> CodeView(
                    tv = tv, s = s,
                    onCancel = {
                        job?.cancel()
                        if (tv) onDismiss() else stage = Stage.Entry
                    },
                    onNew = ::startCode,
                )
                is Stage.Migrating -> MigratingView(
                    s.hadGist, c.firebaseAuth.email,
                    c.history.history.collectAsStateWithLifecycle().value.values.count { !it.deleted },
                )
                is Stage.Done -> DoneView(
                    tv, s, c.firebaseAuth.email, (sync as? SyncState.Idle)?.lastSyncMs ?: 0L,
                    onFinish = ::dismiss,
                    onSignOut = {
                        c.firebaseAuth.signOut()
                        c.sync.onSignedInChanged()
                        onDismiss()
                    },
                )
                is Stage.Partial -> PartialView(
                    tv, s, c.firebaseAuth.email,
                    onLater = ::dismiss,
                    onRetry = { job = scope.launch { migrate() } },
                )
            }
        }
    }
}

@Composable
private fun Heading(heading: String, sub: String? = null) {
    Text(heading, color = text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    if (sub != null) Text(sub, color = text2, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
}

@Composable
private fun EntryView(
    tv: Boolean, showGoogle: Boolean, hasSecret: Boolean, busy: Boolean, error: String?,
    onGoogle: () -> Unit, onCode: () -> Unit, onEmulator: () -> Unit, onCancel: () -> Unit,
) {
    Heading(
        "ล็อกอินด้วย Google",
        "ประวัติการดูและสถิติจะซิงก์ข้ามมือถือ ทีวี และคอมด้วยบัญชี Google เดียวกัน · ถ้าเคยเชื่อม GitHub gist ไว้ แอปย้ายประวัติเดิมให้เอง",
    )
    error?.let { ResultRow(ok = false, title = "ล็อกอินไม่สำเร็จ", detail = it) }
    if (showGoogle) {
        Button(
            onGoogle, Modifier.fillMaxWidth().height(52.dp), enabled = !busy, shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1F1F1F), disabledContainerColor = Color.White.copy(alpha = 0.6f), disabledContentColor = Color(0xFF1F1F1F)),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color(0xFF4285F4), strokeWidth = 2.dp)
            else Text("G", color = Color(0xFF4285F4), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("ล็อกอินด้วย Google", Modifier.padding(start = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    // the code route: a link beside the Google button, the only button where there is no Google Play (car screen, TV)
    if (showGoogle) {
        Text(
            "ใช้รหัสบนเครื่องอื่นแทน",
            color = text2, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).alpha(if (hasSecret && !busy) 1f else 0.4f)
                .then(if (hasSecret && !busy) Modifier.clickable(role = Role.Button, onClick = onCode) else Modifier)
                .padding(vertical = 14.dp),
        )
    } else {
        AppButton("ล็อกอินด้วยรหัส", onCode, Modifier.fillMaxWidth(), style = ButtonStyle.Primary, enabled = hasSecret)
    }
    if (!hasSecret) {
        Text("เวอร์ชันนี้ไม่มีค่า TV client", color = text3, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
    if (BuildConfig.FIREBASE_EMULATOR_HOST.isNotEmpty()) {
        AppButton("ล็อกอินทดสอบ (emulator)", onEmulator, Modifier.fillMaxWidth().padding(top = 8.dp), style = ButtonStyle.Ghost, enabled = !busy)
    }
    if (tv) AppButton("ยกเลิก", onCancel, Modifier.fillMaxWidth().padding(top = 12.dp), style = ButtonStyle.Ghost)
    Text(
        "แอปเก็บเฉพาะอีเมลกับประวัติของคุณ · ออกจากระบบได้ทุกเมื่อ ประวัติในเครื่องไม่หาย",
        color = text3, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(Locale.US, s / 60, s % 60)
}

@Composable
private fun CodeView(tv: Boolean, s: Stage.Code, onCancel: () -> Unit, onNew: () -> Unit) {
    val dc = s.code
    val dead = s.problem != null
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val total = remember(dc) { dc?.let { (it.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(1) } ?: 1L }
    LaunchedEffect(dc) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val left = dc?.let { it.expiresAtMs - now } ?: 0L
    val cancelFocus = remember { FocusRequester() }
    val newFocus = remember { FocusRequester() }
    // TV: focus starts on "ยกเลิก"; a dead code moves it to "ขอรหัสใหม่"
    LaunchedEffect(tv, dead) { if (tv) (if (dead) newFocus else cancelFocus).requestFocus() }
    val urlText = dc?.verificationUrl?.removePrefix("https://")?.removePrefix("http://")?.removePrefix("www.") ?: "google.com/device"

    @Composable
    fun codeBox(sp: Int) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(surface3).padding(vertical = 14.dp).alpha(if (dead) 0.4f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            if (dc == null) CircularProgressIndicator(Modifier.size(sp.dp), color = accent, strokeWidth = 2.dp)
            else Text(dc.userCode, color = text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = sp.sp, letterSpacing = 3.sp, maxLines = 1)
        }
    }

    @Composable
    fun status() {
        if (s.problem != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = err)
                Text(s.problem, color = err, fontSize = 13.sp)
            }
        } else if (dc != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), color = text3, strokeWidth = 2.dp)
                Text("รอคุณยืนยันบนอีกเครื่อง… · รหัสหมดอายุใน ${mmss(left)}", color = text2, fontSize = 13.sp)
            }
        }
    }

    @Composable
    fun buttons(modifier: Modifier) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppButton("ยกเลิก", onCancel, Modifier.weight(1f).focusRequester(cancelFocus), style = ButtonStyle.Ghost)
            AppButton("ขอรหัสใหม่", onNew, Modifier.weight(1.4f).focusRequester(newFocus), icon = Icons.Outlined.Refresh, style = ButtonStyle.Secondary, enabled = dc != null || dead)
        }
    }

    if (tv) {
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("ล็อกอินด้วย Google", color = text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("1. เปิด $urlText บนมือถือ\n2. กรอกรหัสด้านล่าง\n3. เลือกบัญชี Google แล้วกด \"อนุญาต\"", color = text2, fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
                codeBox(34)
                status()
                buttons(Modifier.padding(top = 16.dp))
            }
            if (dc != null && !dead) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QrView(qrUrl(dc), 190.dp)
                Text("สแกนด้วยกล้องมือถือ", color = text3, fontSize = 12.5.sp)
            }
        }
    } else {
        Heading("ล็อกอินด้วยรหัส")
        Text("เปิด $urlText บนมือถือหรือคอมเครื่องอื่น กรอกรหัสนี้ เลือกบัญชี Google แล้วกดอนุญาต", color = text2, fontSize = 13.sp, lineHeight = 19.sp)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dc != null && !dead) QrView(qrUrl(dc), 104.dp)
            Column(Modifier.weight(1f)) {
                codeBox(21)
                if (dc != null && !dead) Text("สแกน QR หรือพิมพ์รหัสเอง", color = text3, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        if (dc != null && !dead) {
            Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("รหัสหมดอายุใน", color = text2, fontSize = 12.5.sp)
                Text(mmss(left), color = text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { (left.toFloat() / total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp), color = accent, trackColor = surface3)
        }
        status()
        buttons(Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun MigratingView(hadGist: Boolean, email: String?, series: Int) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(44.dp), color = accent, strokeWidth = 4.dp)
        Text(if (hadGist) "กำลังย้ายประวัติจาก gist…" else "กำลังเชื่อมบัญชี…", color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        if (email != null) Text("เข้าสู่ระบบแล้วในชื่อ $email", color = text2, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
    if (hadGist) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$series เรื่องในเครื่องนี้", color = text2, fontSize = 12.5.sp)
        }
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp), color = accent, trackColor = surface3)
        Text(
            "ประวัติในเครื่องนี้ไม่ถูกลบ · ถ้าเน็ตหลุดกลางทาง แอปจะบอกและให้ลองใหม่",
            color = text3, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 14.dp),
        )
    }
}

@Composable
private fun Account(email: String?, sub: String) {
    Row(Modifier.padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1A73E8)), contentAlignment = Alignment.Center) {
            Text((email?.firstOrNull() ?: 'G').uppercase(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Column {
            Text("เชื่อมแล้ว" + (email?.let { " · $it" } ?: ""), color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = text3, fontSize = 12.5.sp)
        }
    }
}

@Composable
private fun DoneView(tv: Boolean, s: Stage.Done, email: String?, lastSyncMs: Long, onFinish: () -> Unit, onSignOut: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(tv) { if (tv) focus.requestFocus() }
    if (s.migrated) ResultRow(ok = true, title = "ย้ายประวัติเดิมแล้ว", detail = "${s.series} เรื่อง · ${s.events} รายการสถิติ")
    Account(email, "บัญชี Google" + if (lastSyncMs > 0) " · ซิงก์ล่าสุด ${SimpleDateFormat("HH:mm", Locale.US).format(Date(lastSyncMs))}" else "")
    AppButton("เสร็จสิ้น", onFinish, Modifier.fillMaxWidth().padding(top = 16.dp).focusRequester(focus))
    Text(
        "ออกจากระบบ", color = err, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onSignOut).padding(top = 14.dp, bottom = 8.dp),
    )
    Text(
        "ประวัติในเครื่องนี้ยังอยู่ แต่จะไม่ซิงก์กับเครื่องอื่นจนกว่าจะล็อกอินใหม่",
        color = text3, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PartialView(tv: Boolean, s: Stage.Partial, email: String?, onLater: () -> Unit, onRetry: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(tv) { if (tv) focus.requestFocus() }
    Account(email, "ซิงก์ตามปกติแล้ว")
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).background(opSoft).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(22.dp), tint = op)
        Column {
            Text("ย้ายประวัติเก่ายังไม่ครบ", color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "ดึงประวัติจาก gist ไม่ครบ (${s.reason}) · ที่ได้แล้วอยู่ในบัญชีเรียบร้อย",
                color = text2, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppButton("ไว้ทีหลัง", onLater, Modifier.weight(1f), style = ButtonStyle.Ghost)
        AppButton("ลองใหม่", onRetry, Modifier.weight(1.4f).focusRequester(focus), icon = Icons.Outlined.Refresh)
    }
}

@Composable
private fun ResultRow(ok: Boolean, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp))
            .background(if (ok) okSoft else errSoft).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null,
            Modifier.size(18.dp), tint = if (ok) local.animeseven.ui.theme.ok else err,
        )
        Column(Modifier.weight(1f)) {
            Text(title, color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = text2, fontSize = 12.sp)
        }
    }
}

/** QR target with the code in it: Google's device page then only asks to confirm the code instead of typing it. */
internal fun qrUrl(dc: DeviceCode): String =
    dc.verificationUrl + (if ('?' in dc.verificationUrl) "&" else "?") + "user_code=" + java.net.URLEncoder.encode(dc.userCode, "UTF-8")
