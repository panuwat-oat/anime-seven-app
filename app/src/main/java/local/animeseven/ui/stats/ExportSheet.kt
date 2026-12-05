package local.animeseven.ui.stats

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.animeseven.container
import local.animeseven.stats.StatsRange
import local.animeseven.stats.buildStatsCsv
import local.animeseven.stats.claudePrompt
import local.animeseven.stats.compactDate
import local.animeseven.stats.exportEventsJson
import local.animeseven.stats.thaiFullDate
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import java.util.TimeZone

/** "ส่งออกสถิติ" (mockup a-stats-export): CSV summary, raw JSON, and the text that tells Claude where the gist is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(range: StatsRange, firstDay: Long?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val scope = rememberCoroutineScope()
    val count = remember { c.stats.allEvents().size }

    fun launchExport(build: suspend () -> Unit) {
        scope.launch {
            try {
                build()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(ctx, "ส่งออกไม่สำเร็จ", Toast.LENGTH_SHORT).show()
            }
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = surface2,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp)) {
                Text("ส่งออกสถิติ", color = text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "ข้อมูลจากมือถือและคอม" + (firstDay?.let { " · เก็บตั้งแต่ ${thaiFullDate(it)}" } ?: "") +
                        " · ${NumberFormat.getIntegerInstance(Locale.US).format(count)} รายการ",
                    color = text3, fontSize = 12.sp,
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            Option(Icons.Outlined.FileDownload, "สรุปเป็น CSV", "รายวัน · รายเรื่อง · แนว · เปิดใน Sheets / Excel") {
                launchExport {
                    val now = System.currentTimeMillis()
                    val tz = TimeZone.getDefault().getOffset(now) / 60_000
                    val text = withContext(Dispatchers.Default) {
                        buildStatsCsv(c.stats.allEvents(), range, now, tz, c.genres::genresOf) { c.history.history.value[it]?.title }
                    }
                    val day = Math.floorDiv(now + tz * 60_000L, 86_400_000L)
                    share(ctx, "anime-seven-stats-${range.key}-${compactDate(day)}.csv", text, "text/csv")
                }
            }
            Option(Icons.Outlined.Description, "ข้อมูลดิบทั้งหมด (JSON)", "ทุกการกด เล่น ข้าม ค้นหา พร้อมเวลาและเครื่อง") {
                launchExport {
                    val now = System.currentTimeMillis()
                    val tz = TimeZone.getDefault().getOffset(now) / 60_000
                    val text = withContext(Dispatchers.Default) { exportEventsJson(c.stats.allEvents()) }
                    val day = Math.floorDiv(now + tz * 60_000L, 86_400_000L)
                    share(ctx, "anime-seven-events-${compactDate(day)}.json", text, "application/json")
                }
            }
            Option(Icons.Outlined.Insights, "คัดลอกคำสั่งให้ Claude สรุป", "\"สรุปรสนิยมอนิเมะของฉันจาก gist anime-seven-events\"") {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("anime-seven", claudePrompt(c.eventSync.eventsGistId)))
                Toast.makeText(ctx, "คัดลอกแล้ว วางใน Claude ได้เลย", Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        }
    }
}

@Composable
private fun Option(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(64.dp).clickable(onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = text2)
        Column {
            Text(title, color = text, fontSize = 14.sp)
            Text(sub, color = text3, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** Writes [text] to cache/stats-export/[name] and opens the Android share sheet through the app's FileProvider. */
private suspend fun share(ctx: Context, name: String, text: String, mime: String) {
    val file = withContext(Dispatchers.IO) {
        File(ctx.cacheDir, "stats-export").also { it.mkdirs() }.let { dir ->
            dir.listFiles()?.forEach { it.delete() } // only the latest export stays
            File(dir, name).also { it.writeText(text, Charsets.UTF_8) }
        }
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
