package local.animeseven.ui.search

import local.animeseven.tv.requestWhenReady
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.clickable
import local.animeseven.tv.isTv
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import local.animeseven.container
import local.animeseven.data.SeriesCard
import local.animeseven.data.Thumbs
import local.animeseven.sync.Record
import local.animeseven.ui.components.FeedChip
import local.animeseven.ui.components.InlineError
import local.animeseven.ui.components.SkeletonBox
import local.animeseven.ui.components.VideoRow
import local.animeseven.ui.components.cardSubtitle
import local.animeseven.ui.home.FeedSource
import local.animeseven.ui.home.feedSourceOf
import local.animeseven.ui.home.historySeriesId
import local.animeseven.ui.home.joinParts
import local.animeseven.ui.home.latestEpBadge
import local.animeseven.ui.home.sourceName
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

@Composable
fun SearchScreen(onOpenSeries: (Int) -> Unit, onBack: () -> Unit = {}) {
    val c = LocalContext.current.container
    val vm: SearchViewModel = viewModel { SearchViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val idle by vm.idleCards.collectAsStateWithLifecycle()
    val history by c.history.history.collectAsStateWithLifecycle()
    val thumbs by c.epThumbs.urls.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    // TV: the box is a button, OK opens the keyboard. A text field that takes the focus by itself would open it while passing by.
    val tv = LocalContext.current.isTv
    var typing by remember { mutableStateOf(!tv) }
    val box = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    if (tv) {
        val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        var opened by remember { mutableStateOf(false) }
        LaunchedEffect(typing) { if (typing) field.requestWhenReady() }
        LaunchedEffect(ime) {
            if (opened && !ime && typing) {
                box.requestWhenReady()
                typing = false
            }
            opened = ime
        }
    }

    // history by series id: a series that was watched gets a red line and "ดูถึงตอน N"
    val bySeries = remember(history) {
        buildMap<Int, Pair<String, Record>> {
            for ((slug, r) in history) if (!r.deleted) historySeriesId(slug, r.seriesUrl)?.let { putIfAbsent(it, slug to r) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!LocalContext.current.isTv) IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "กลับหน้าแรก", tint = text) }
            Row(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(surface3)
                    .then(if (tv) Modifier.focusRequester(box).clickable(onClickLabel = "พิมพ์คำค้น") { typing = true } else Modifier)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (vm.query.isEmpty()) Text("ค้นหาเรื่องที่อยากดู", color = text3, fontSize = 14.sp)
                    BasicTextField(
                        value = vm.query,
                        onValueChange = { vm.query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = text, fontSize = 14.sp),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { vm.logSearch(); if (tv) box.requestFocus() else focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(field).focusProperties { canFocus = typing },
                    )
                }
                if (vm.query.isNotEmpty()) {
                    IconButton({ vm.query = "" }, Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.Close, "ล้างคำค้น", Modifier.size(18.dp), tint = text2)
                    }
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(SearchFilter.entries.toList(), key = { it.name }) { f ->
                FeedChip(f.label, selected = f == vm.filter, onClick = { vm.filter = f })
            }
        }

        val s = state
        val shown = when (s) {
            is SearchState.Done -> s.cards
            is SearchState.Idle -> (idle as? IdleCards.Ready)?.cards.orEmpty()
            else -> emptyList()
        }.filter { vm.filter.accepts(it) }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            when {
                s is SearchState.Loading || (s is SearchState.Idle && idle is IdleCards.Loading) ->
                    items(6, key = { "skeleton-$it" }) { SkeletonRow() }
                s is SearchState.Failed -> item(key = "error") {
                    InlineError(s.message, vm::retry, Modifier.padding(16.dp))
                }
                s is SearchState.Idle && idle is IdleCards.Failed -> item(key = "error-idle") {
                    InlineError((idle as IdleCards.Failed).message, vm::retryIdle, Modifier.padding(16.dp))
                }
                shown.isEmpty() -> item(key = "none") {
                    Text(
                        "ไม่เจอเรื่องนี้ ลองคำอื่น",
                        color = text2, fontSize = 14.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                    )
                }
                else -> {
                    item(key = "header") {
                        if (s is SearchState.Idle) {
                            Text("อัปเดตล่าสุดในเว็บ", color = text, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 8.dp))
                        } else {
                            Text("เจอ ${shown.size} เรื่อง", color = text3, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 8.dp))
                        }
                    }
                    items(shown, key = { it.id }) { card ->
                        SearchRow(card, bySeries[card.id], thumbs, Modifier.animateItem()) { vm.logSearch(); onOpenSeries(card.id) }
                    }
                }
            }
        }
    }
}

/** Result row: 16:9 picture (+ latest episode badge), name, "<source> · dub/sub · range"; watched series show a red line. */
@Composable
private fun SearchRow(card: SeriesCard, watched: Pair<String, Record>?, thumbs: Map<String, String>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val rec = watched?.second
    val progress = rec?.let { if (it.done) 1f else if (it.dur > 0) (it.pos / it.dur).toFloat().coerceIn(0f, 1f) else 0f } ?: 0f
    val lang = if (card.dub) "พากย์ไทย" else if (card.sub) "ซับไทย" else ""
    val src = feedSourceOf(card.id)
    VideoRow(
        modifier = modifier,
        thumb = Thumbs.spec(null, watched?.let { thumbs[Thumbs.key(it.first, it.second.ep)] }, card.posterUrl),
        title = card.title,
        subtitle = joinParts(
            sourceName(src), lang,
            if (rec != null) "ดูถึงตอน ${rec.ep}" else cardSubtitle(card).takeIf { it.isNotEmpty() },
        ),
        badge = latestEpBadge(card.episodeRangeText),
        progress = progress,
        onClick = onClick,
    )
}

@Composable
private fun SkeletonRow() {
    Row(Modifier.padding(start = 14.dp, end = 12.dp, top = 5.dp, bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SkeletonBox(Modifier.width(136.dp).height(76.5.dp), RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            SkeletonBox(Modifier.fillMaxWidth(0.8f).height(12.dp))
            SkeletonBox(Modifier.padding(top = 8.dp).fillMaxWidth(0.5f).height(10.dp))
        }
    }
}
