package local.animeseven.ui.series

import androidx.compose.ui.platform.LocalContext
import local.animeseven.tv.TvSeriesHeader
import local.animeseven.tv.isTv
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.animeseven.data.ThumbSpec
import local.animeseven.ui.components.VideoThumb
import local.animeseven.ui.theme.bg
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

/**
 * Series page header (mockup 15): 16:9 banner (last watched episode's picture, else the poster cropped) fading into
 * black with a round back button, then the title, one subtitle line, the white "เล่นต่อ" button with round download /
 * skip buttons, and a 2-line description that expands. [onBack] null = no back button (the unfolded right pane).
 */
@Composable
internal fun SeriesHeader(
    title: String,
    description: String,
    subline: String,
    thumb: ThumbSpec,
    playLabel: String,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onBack: (() -> Unit)?,
    onDownload: (() -> Unit)?,
    onSkip: (() -> Unit)?,
    onDeleteHistory: (() -> Unit)?,
) {
    if (LocalContext.current.isTv) {
        TvSeriesHeader(title, description, subline, thumb, playLabel, canPlay, onPlay, onDownload, onSkip)
        return
    }
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            VideoThumb(thumb, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to bg)))
            if (onBack != null) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(4.dp).size(48.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f)).clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "กลับ", tint = text) }
            }
            if (onDeleteHistory != null) {
                var menu by remember { mutableStateOf(false) }
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                            .clickable(role = Role.Button) { menu = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.MoreVert, "เมนู", tint = text) }
                    DropdownMenu(menu, { menu = false }, containerColor = surface3) {
                        DropdownMenuItem(text = { Text("ลบจากประวัติ", color = text) }, onClick = { menu = false; onDeleteHistory() })
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 14.dp)) {
            Text(title, color = text, fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (subline.isNotEmpty()) Text(subline, color = text3, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .then(if (canPlay) Modifier.clickable(role = Role.Button, onClick = onPlay) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(20.dp))
                        .background(if (canPlay) text else text.copy(alpha = 0.4f)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = Color.Black)
                    Text("  $playLabel", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            if (onDownload != null) RoundAction(Icons.Outlined.Download, "เลือกตอนโหลด", onDownload)
            if (onSkip != null) RoundAction(Icons.Outlined.ContentCut, "ตั้งเวลาข้าม OP/ED", onSkip)
        }
        if (description.isNotEmpty()) {
            var open by rememberSaveable(title) { mutableStateOf(false) }
            Column(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) "ย่อเรื่องย่อ" else "ดูเรื่องย่อทั้งหมด") { open = !open }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    description, color = text2, fontSize = 12.5.sp, lineHeight = 20.sp,
                    maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                )
                Text(if (open) "น้อยลง" else "เพิ่มเติม", color = text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(surface3), contentAlignment = Alignment.Center) {
            Icon(icon, description, Modifier.size(20.dp), tint = text)
        }
    }
}
