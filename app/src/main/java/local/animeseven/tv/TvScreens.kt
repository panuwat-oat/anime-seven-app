package local.animeseven.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.animeseven.data.ThumbSpec
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.RoundIconButton
import local.animeseven.ui.components.VideoThumb
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.bg
import local.animeseven.ui.theme.pressClickable
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

/** Menu along the top: [tabs] = route to label. */
@Composable
fun TvTopBar(tabs: List<Pair<String, String>>, selected: String, onTab: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Anime Seven", color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, end = 16.dp))
        tabs.forEach { (route, label) ->
            val on = route == selected
            Box(
                Modifier.height(36.dp).clip(RoundedCornerShape(12.dp)).background(if (on) surface3 else Color.Transparent)
                    .semantics { this.selected = on }
                    .clickable(role = Role.Tab) { onTab(route) }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) text else text2, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** What the top of the home screen says about the focused card. */
data class TvHero(val title: String, val line: String, val thumb: ThumbSpec)

/** [keys] = one per card, unique over all rows. */
class TvRow(val title: String, val keys: List<String>)

/** Name and episode of the focused card on top, rows of big cards below. Opens with the first card focused, comes back to the last one. */
@Composable
fun TvHome(rows: List<TvRow>, card: @Composable (key: String, modifier: Modifier, onFocus: (TvHero) -> Unit) -> Unit) {
    var hero by remember { mutableStateOf<TvHero?>(null) }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = rows.filter { it.keys.isNotEmpty() }
    val requester = remember { FocusRequester() }
    val target = remember { focusedKey?.takeIf { k -> shown.any { k in it.keys } } ?: shown.first().keys.first() }
    LaunchedEffect(Unit) { requester.requestWhenReady() }
    // moving to another row brings its title along, not only the card
    val list = rememberLazyListState()
    LaunchedEffect(focusedKey) {
        val i = shown.indexOfFirst { focusedKey in it.keys }
        if (i >= 0) list.animateScrollToItem(i)
    }

    Box(Modifier.fillMaxSize()) {
        hero?.let { h ->
            Box(Modifier.align(Alignment.TopEnd).width(360.dp).aspectRatio(16f / 9f)) {
                VideoThumb(h.thumb, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(bg, bg.copy(alpha = 0.3f)))))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 0.8f to bg)))
            }
        }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.height(104.dp).fillMaxWidth(0.68f).padding(start = 8.dp), verticalArrangement = Arrangement.Center) {
                Text(hero?.title.orEmpty(), color = text, fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(hero?.line.orEmpty(), color = text2, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 16.dp)) {
                items(shown, key = { it.title }) { row ->
                    Text(row.title, color = text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, top = 8.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(row.keys, key = { it }) { key ->
                            card(key, if (key == target) Modifier.focusRequester(requester) else Modifier) {
                                hero = it
                                focusedKey = key
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Big 16:9 card: OK = [onClick], long OK = [onMenu]. */
@Composable
fun TvCard(
    hero: TvHero,
    onFocus: (TvHero) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    badge: (@Composable BoxScope.() -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
) {
    Column(Modifier.width(228.dp)) {
        Box(
            modifier.onFocusChanged { if (it.isFocused) onFocus(hero) }
                .semantics { contentDescription = hero.title }
                .pressClickable(shape = RoundedCornerShape(12.dp), onLongClickLabel = "เมนู", onLongClick = onMenu, onClick = onClick)
                .fillMaxWidth().aspectRatio(16f / 9f),
        ) {
            VideoThumb(hero.thumb, Modifier.fillMaxSize())
            if (badge != null) badge()
            if (progress > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.28f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(accent))
                }
            }
        }
        Text(hero.title, color = text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 2.dp))
    }
}

/** Series page header: text and buttons on the left, picture on the right, "เล่นต่อ" focused when the page opens. */
@Composable
fun TvSeriesHeader(
    title: String,
    description: String,
    subline: String,
    thumb: ThumbSpec,
    playLabel: String,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onDownload: (() -> Unit)?,
    onSkip: (() -> Unit)?,
) {
    val play = remember { FocusRequester() }
    // nothing to the right of the last button: without this the focus jumps down into the episodes
    val last = Modifier.focusProperties { right = FocusRequester.Cancel }
    // once per page: scrolling back up to the header must not pull the focus
    var done by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(canPlay) {
        if (canPlay && !done) {
            done = true
            play.requestWhenReady()
        }
    }
    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = text, fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subline.isNotEmpty()) Text(subline, color = text3, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppButton(playLabel, onPlay, Modifier.weight(1f, fill = false).focusRequester(play), icon = Icons.Filled.PlayArrow, enabled = canPlay)
                if (onDownload != null) RoundIconButton(Icons.Outlined.Download, "เลือกตอนโหลด", onDownload, if (onSkip == null) last else Modifier)
                if (onSkip != null) RoundIconButton(Icons.Outlined.ContentCut, "ตั้งเวลาข้าม OP/ED", onSkip, last)
            }
            Text(description, color = text2, fontSize = 13.5.sp, lineHeight = 21.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        VideoThumb(thumb, Modifier.width(330.dp).aspectRatio(16f / 9f), RoundedCornerShape(12.dp))
    }
}
