package local.animeseven.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import local.animeseven.container
import local.animeseven.sync.ConnectResult
import local.animeseven.sync.SyncState
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.errSoft
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.okSoft
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Mockup 4b. The token is only held in this composable's state and passed to `gist.connect`; never logged. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ConnectSheet(onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ConnectResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val alreadyConnected = c.gist.state.value !is SyncState.Off

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = surface2,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).imePadding().navigationBarsPadding().padding(bottom = 18.dp)) {
            Text("เชื่อมซิงก์ประวัติ", color = text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                buildAnnotatedString {
                    append("ใช้ GitHub token (classic) ที่มีสิทธิ์ ")
                    withStyle(SpanStyle(color = text, fontWeight = FontWeight.Bold)) { append("gist") }
                    append(" อย่างเดียว · ใช้ token เดียวกับ PC ได้ แอปจะหา gist เดิมเอง")
                },
                color = text2, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            Text("Token", color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(
                Modifier.padding(top = 6.dp, bottom = 4.dp).fillMaxWidth().height(52.dp)
                    .clip(RoundedCornerShape(12.dp)).background(surface3)
                    .border(1.5.dp, accent, RoundedCornerShape(12.dp))
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.Key, null, Modifier.size(18.dp), tint = text3)
                Box(Modifier.weight(1f)) {
                    if (token.isEmpty()) Text("วาง token ที่นี่", color = text3, fontSize = 15.sp)
                    BasicTextField(
                        value = token,
                        onValueChange = { token = it.trim(); result = null; error = null },
                        singleLine = true,
                        enabled = !busy,
                        textStyle = TextStyle(color = text, fontSize = 15.sp),
                        cursorBrush = SolidColor(accent),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
                    )
                }
                TextButton(
                    onClick = {
                        scope.launch {
                            val clip = clipboard.getClipEntry()?.clipData
                            val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
                            if (!pasted.isNullOrEmpty()) {
                                token = pasted
                                result = null
                                error = null
                            }
                        }
                    },
                    enabled = !busy,
                ) { Text("วาง", color = text2, fontSize = 13.sp) }
            }
            Text(
                "เก็บในเครื่องนี้เท่านั้น (Android Keystore) · password manager กรอกช่องนี้ได้",
                color = text3, fontSize = 12.sp, modifier = Modifier.padding(bottom = 16.dp),
            )

            result?.let { r ->
                ResultRow(
                    ok = true,
                    title = if (r.found) "เจอ gist \"anime-seven-helper history\"" else "สร้าง gist ใหม่ให้แล้ว",
                    detail = buildString {
                        append("${r.seriesCount} เรื่อง")
                        if (r.lastUpdatedMs > 0) append(" · อัปเดตล่าสุด ${SimpleDateFormat("HH:mm", Locale.US).format(Date(r.lastUpdatedMs))}")
                    },
                )
            }
            error?.let { ResultRow(ok = false, title = "เชื่อมต่อไม่สำเร็จ", detail = it) }

            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (result != null) {
                    AppButton("เสร็จสิ้น", onDismiss, Modifier.weight(1f))
                } else {
                    AppButton("ยกเลิก", onDismiss, Modifier.weight(1f), style = ButtonStyle.Ghost)
                    AppButton(
                        if (busy) "กำลังเชื่อมต่อ…" else "เชื่อมต่อ",
                        onClick = {
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    result = c.gist.connect(token)
                                    token = ""
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    // connect() stored the token before failing; do not leave a half-connected state
                                    c.gist.disconnect()
                                    error = e.message ?: "เชื่อมต่อไม่สำเร็จ"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1.4f),
                        enabled = token.isNotBlank() && !busy,
                    )
                }
            }
            if (alreadyConnected && result == null) {
                TextButton(
                    onClick = {
                        c.gist.disconnect()
                        onDismiss()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                ) { Text("ตัดการเชื่อมต่อ (ลบ token ออกจากเครื่องนี้)", color = err, fontSize = 13.sp) }
            }
            if (busy) {
                CircularProgressIndicator(
                    Modifier.padding(top = 8.dp).size(20.dp).align(Alignment.CenterHorizontally),
                    color = accent, strokeWidth = 2.dp,
                )
            }
        }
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
