package local.animeseven.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.animeseven.stats.STT_GENRES
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.components.Poster
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text3

/** "เลือกแนวเอง" (mockup a-stats-genre): multi-select of the 14 genres, 36 dp chips with 8 dp gaps. Saved as a `genre_set` event. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GenreSheet(title: String, posterUrl: String?, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var picked by remember { mutableStateOf(emptySet<String>()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = surface2,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Poster(posterUrl, Modifier.width(96.dp).aspectRatio(16f / 9f), RoundedCornerShape(6.dp))
                Column {
                    Text(title, color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    Text("ไม่เจอใน AniList · เลือกแนวเอง", color = text3, fontSize = 12.sp)
                }
            }
            FlowRow(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                STT_GENRES.forEach { g ->
                    val on = g in picked
                    val shape = RoundedCornerShape(18.dp)
                    Row(
                        Modifier.height(36.dp).clip(shape)
                            .background(if (on) accentSoft else surface3)
                            .then(if (on) Modifier.border(1.dp, accent, shape) else Modifier)
                            .toggleable(on, role = Role.Checkbox) { picked = if (it) picked + g else picked - g }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (on) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = text)
                        Text(g, color = text, fontSize = 13.5.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("ยกเลิก", onDismiss, Modifier.weight(1f), style = ButtonStyle.Ghost)
                AppButton("บันทึก", { onSave(STT_GENRES.filter { it in picked }) }, Modifier.weight(1f), enabled = picked.isNotEmpty())
            }
        }
    }
}
