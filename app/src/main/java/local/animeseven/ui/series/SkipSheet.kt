package local.animeseven.ui.series

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.animeseven.container
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.fmtTime
import local.animeseven.ui.theme.ed
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.lineStrong
import local.animeseven.ui.theme.op
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

private const val DEFAULT_DURATION = 1290.0
private const val STEP = 5
private const val MAX_SKIP = 900

/** Mockup 2b: OP/ED skip times for one series. Saves to history (`setSkip`) and syncs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkipSheet(slug: String, durationSec: Double, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val dur = if (durationSec > 60) durationSec else DEFAULT_DURATION
    val initial = remember(slug) { c.history.skipFor(slug) }
    var intro by remember { mutableIntStateOf(initial.introEnd.toInt()) }
    var outro by remember { mutableIntStateOf(initial.outroSkip.toInt()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = surface2,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 18.dp)) {
            Text("เวลาข้าม OP / ED", color = text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                "ใช้กับทุกตอนของเรื่องนี้ · ซิงก์ไปทุกเครื่อง",
                color = text2, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            Timeline(dur, intro, outro)
            StepperField(
                tint = op,
                title = "ข้าม OP ไปที่",
                subtitle = "เริ่มเล่นแล้วกระโดดไปเวลานี้เลย",
                value = fmtTime(intro),
                onMinus = { intro = (intro - STEP).coerceAtLeast(0) },
                onPlus = { intro = (intro + STEP).coerceAtMost(MAX_SKIP) },
            )
            StepperField(
                tint = ed,
                title = "ไปตอนถัดไปเมื่อเหลือ",
                subtitle = "ข้าม ED + ตัวอย่างตอนหน้า",
                value = fmtTime(outro),
                onMinus = { outro = (outro - STEP).coerceAtLeast(0) },
                onPlus = { outro = (outro + STEP).coerceAtMost(MAX_SKIP) },
            )
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(surface3)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Outlined.Info, null, tint = text3)
                Text(
                    buildAnnotatedString {
                        append("ตั้งง่ายกว่า: ตอนดูอยู่ กดปุ่ม ")
                        withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color(0xFFFCD34D), fontWeight = FontWeight.SemiBold)) { append("OP จบ") }
                        append(" / ")
                        withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color(0xFFC4B5FD), fontWeight = FontWeight.SemiBold)) { append("ED เริ่ม") }
                        append(" บนตัวเล่นตรงจังหวะนั้นพอดี")
                    },
                    color = text2, fontSize = 12.5.sp,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton(
                    "ไม่ข้ามเลย",
                    onClick = {
                        c.history.setSkip(slug, 0.0, 0.0)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    style = ButtonStyle.Ghost,
                )
                AppButton(
                    "บันทึก",
                    onClick = {
                        c.history.setSkip(slug, intro.toDouble(), outro.toDouble())
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.4f),
                )
            }
        }
    }
}

@Composable
private fun Timeline(dur: Double, intro: Int, outro: Int) {
    val introFrac = (intro / dur).toFloat().coerceIn(0f, 1f)
    val outroFrac = (outro / dur).toFloat().coerceIn(0f, 1f - introFrac)
    BoxWithConstraints(Modifier.fillMaxWidth().height(40.dp).padding(top = 6.dp)) {
        val w = maxWidth
        val bar = RoundedCornerShape(4.dp)
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(bar).background(surface)) {
            if (introFrac > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(introFrac).background(op).align(Alignment.CenterStart))
            if (outroFrac > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(outroFrac).background(ed).align(Alignment.CenterEnd))
        }
        val labelStyle = @Composable { s: String, x: androidx.compose.ui.unit.Dp ->
            Text(s, color = text3, fontSize = 11.sp, modifier = Modifier.offset(x = x, y = 20.dp))
        }
        labelStyle("0:00", 0.dp)
        if (intro > 0) labelStyle(fmtTime(intro), (w * introFrac - 14.dp).coerceIn(30.dp, w - 90.dp))
        if (outro > 0) labelStyle(fmtTime(dur - outro), (w * (1f - outroFrac) - 14.dp).coerceIn(30.dp, w - 70.dp))
        Text(fmtTime(dur), color = text3, fontSize = 11.sp, modifier = Modifier.align(Alignment.TopEnd).offset(y = 20.dp))
    }
    Box(Modifier.height(10.dp))
}

@Composable
private fun StepperField(
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(surface3)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.ContentCut, null, tint = tint)
        Column(Modifier.weight(1f)) {
            Text(title, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = text3, fontSize = 12.sp)
        }
        Row(
            Modifier.clip(RoundedCornerShape(24.dp)).background(surface).padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onMinus, Modifier.size(44.dp)) { Icon(Icons.Outlined.Remove, "ลด 5 วินาที", Modifier.size(18.dp), tint = text) }
            Text(value, color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onPlus, Modifier.size(44.dp)) { Icon(Icons.Outlined.Add, "เพิ่ม 5 วินาที", Modifier.size(18.dp), tint = text) }
        }
    }
}
