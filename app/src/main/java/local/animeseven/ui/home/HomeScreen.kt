package local.animeseven.ui.home

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import local.animeseven.container
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.player.ui.PlayerActivity
import local.animeseven.sync.SyncState
import local.animeseven.sync.resumeTarget
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.AppChip
import local.animeseven.ui.components.AppProgressBar
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.components.InlineError
import local.animeseven.ui.components.PosterCard
import local.animeseven.ui.components.Poster
import local.animeseven.ui.components.RoundIconButton
import local.animeseven.ui.components.SectionHeader
import local.animeseven.ui.components.SeriesItemRow
import local.animeseven.ui.components.SkeletonBox
import local.animeseven.ui.components.SkeletonPosterCard
import local.animeseven.ui.components.TopBar
import local.animeseven.ui.fmtTime
import local.animeseven.ui.series.SeriesPane
import local.animeseven.ui.series.SkipSheet
import local.animeseven.ui.SeriesCache
import local.animeseven.ui.splitTitle
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.errSoft
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.lineStrong
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.okSoft
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

@Composable
fun HomeScreen(
    wide: Boolean,
    onOpenSeries: (Int) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val c = LocalContext.current.container
    val ctx = LocalContext.current
    val vm: HomeViewModel = viewModel { HomeViewModel(c) }
    val entries by vm.entries.collectAsStateWithLifecycle()
    val sync by c.gist.state.collectAsStateWithLifecycle()
    val web by vm.web.collectAsStateWithLifecycle()
    val details by vm.details.collectAsStateWithLifecycle()
    var skipTarget by remember { mutableStateOf<Entry?>(null) }
    var selectedSlug by rememberSaveable { mutableStateOf<String?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    val cards = (web as? WebState.Ready)?.cards.orEmpty().associateBy { it.id }
    fun labelOf(e: Entry): String? =
        e.seriesId?.takeIf { YtCatalog.isYt(it) || FourHdCatalog.isFourHd(it) || FairyCatalog.isFairy(it) }?.let { id -> details[id]?.episodes?.firstOrNull { it.ep == e.record.ep }?.label }
    fun posterOf(e: Entry): String? = e.seriesId?.let { details[it]?.posterUrl ?: cards[it]?.posterUrl }

    val syncChip: @Composable () -> Unit = {
        SyncChip(sync, onClick = {
            when (sync) {
                is SyncState.Off -> onOpenSettings()
                else -> vm.pull()
            }
        })
    }
    val onSkip: (Entry) -> Unit = { skipTarget = it }
    val onDelete: (Entry) -> Unit = { c.history.delete(it.slug) }

    Box(Modifier.fillMaxSize()) {
        if (wide && entries.isNotEmpty()) {
            val selected = entries.firstOrNull { it.slug == selectedSlug } ?: entries.first()
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(330.dp).fillMaxHeight().background(bgPane)) {
                    TopBar("ดูต่อ") { syncChip() }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        items(entries, key = { it.slug }) { e ->
                            EntryRow(e, posterOf(e), labelOf(e), selected = e.slug == selected.slug, onClick = { selectedSlug = e.slug }, onSkip = onSkip, onDelete = onDelete)
                        }
                        if (YtCatalog.all().isNotEmpty()) item { YoutubeRow(onOpenSeries) }
                        if (FairyCatalog.all().isNotEmpty()) item { FairyRow(onOpenSeries) }
                        if (FourHdCatalog.all().isNotEmpty()) item { FourHdRow(onOpenSeries) }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(line))
                val id = selected.seriesId
                if (id != null) {
                    androidx.compose.runtime.key(id) {
                        SeriesPane(id, inline = true, onBack = null, modifier = Modifier.weight(1f))
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                TopBar("ดูต่อ") { syncChip() }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (entries.isEmpty()) {
                        if (sync is SyncState.Syncing) {
                            item(span = { GridItemSpan(maxLineSpan) }) { SkeletonHero() }
                            item(span = { GridItemSpan(maxLineSpan) }) { SkeletonRow() }
                        } else {
                            item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(onOpenSearch, onOpenSettings) }
                        }
                    } else {
                        val hero = entries.first()
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Hero(hero, posterOf(hero), labelOf(hero), details[hero.seriesId]?.dub == true, details[hero.seriesId]?.sub == true, ctx, onOpenSeries)
                        }
                        val rest = entries.drop(1)
                        if (rest.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("กำลังดู", trailing = "ทั้งหมด ${entries.size}") }
                            items(rest, key = { it.slug }, span = { GridItemSpan(maxLineSpan) }) { e ->
                                EntryRow(
                                    e, posterOf(e), labelOf(e), selected = false,
                                    onClick = { e.seriesId?.let(onOpenSeries) },
                                    onSkip = onSkip, onDelete = onDelete,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        } else if (sync is SyncState.Syncing) {
                            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("กำลังดู") }
                            item(span = { GridItemSpan(maxLineSpan) }) { SkeletonRow() }
                        }
                    }

                    if (YtCatalog.all().isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { YoutubeRow(onOpenSeries) }
                    }
                    if (FairyCatalog.all().isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { FairyRow(onOpenSeries) }
                    }
                    if (FourHdCatalog.all().isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { FourHdRow(onOpenSeries) }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("อัปเดตล่าสุดในเว็บ") }
                    when (val w = web) {
                        is WebState.Loading -> items(6) { i ->
                            SkeletonPosterCard(Modifier.padding(start = if (i % 3 == 0) 16.dp else 0.dp, end = if (i % 3 == 2) 16.dp else 0.dp))
                        }
                        is WebState.Error -> item(span = { GridItemSpan(maxLineSpan) }) {
                            InlineError(w.message, vm::loadWeb, Modifier.padding(horizontal = 16.dp))
                        }
                        is WebState.Ready -> items(w.cards, key = { it.id }) { card ->
                            PosterCard(card, onClick = { onOpenSeries(card.id) })
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = sync is SyncState.Error,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            SyncToast(onRetry = vm::pull, modifier = Modifier.padding(16.dp))
        }
    }

    skipTarget?.let { e ->
        SkipSheet(e.slug, e.record.dur) { skipTarget = null }
    }
}

private val bgPane = local.animeseven.ui.theme.bg

private fun play(ctx: Context, e: Entry, ep: Int) {
    val id = e.seriesId ?: return
    ctx.startActivity(PlayerActivity.intent(ctx, e.slug, id, ep))
}

@Composable
private fun SyncChip(state: SyncState, onClick: () -> Unit) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    when (state) {
        is SyncState.Idle -> {
            val label = if (state.lastSyncMs <= 0) "ซิงก์แล้ว" else {
                val min = ((now - state.lastSyncMs) / 60_000).coerceAtLeast(0)
                if (min < 1) "ซิงก์แล้ว · เมื่อครู่" else "ซิงก์แล้ว · $min นาทีก่อน"
            }
            AppChip(label, icon = Icons.Outlined.CloudDone, container = okSoft, content = ok, border = null, onClick = onClick)
        }
        is SyncState.Syncing -> AppChip("กำลังซิงก์…", icon = Icons.Outlined.CloudSync, onClick = onClick)
        is SyncState.Off -> AppChip("ยังไม่ซิงก์", icon = Icons.Outlined.CloudOff, onClick = onClick)
        is SyncState.Error -> AppChip(
            "ซิงก์ไม่สำเร็จ", icon = Icons.Outlined.CloudOff,
            container = errSoft, content = Color(0xFFFCA5A5), border = null, onClick = onClick,
        )
    }
}

@Composable
private fun SyncToast(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(surface2.copy(alpha = 0.96f))
            .border(1.dp, err.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = err)
        Text("ดึงประวัติไม่ได้ — ใช้ข้อมูลในเครื่องไปก่อน", color = text, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
        AppButton("ลองใหม่", onRetry, Modifier.height(36.dp), style = ButtonStyle.Secondary)
    }
}

/** Source shown next to catalog entries (those that have an episode label). */
private fun sourceLabel(id: Int?): String = when {
    id == null -> "YouTube"
    FairyCatalog.isFairy(id) -> "FairyAnime"
    FourHdCatalog.isFourHd(id) -> "4hd.me"
    else -> "YouTube"
}

@Composable
private fun Hero(
    e: Entry,
    poster: String?,
    epLabel: String?,
    dub: Boolean,
    sub: Boolean,
    ctx: Context,
    onOpenSeries: (Int) -> Unit,
) {
    val r = e.record
    val rt = resumeTarget(r)
    val (en, th) = splitTitle(r.title ?: e.slug)
    val lang = if (dub) " · พากย์ไทย" else if (sub) " · ซับไทย" else ""
    val epName = if (!epLabel.isNullOrEmpty()) epLabel else "ตอนที่ ${r.ep}"
    val subtitle = (if (th.isNotEmpty()) "$th · " else "") + epName + lang
    val progress = if (r.done) 1f else if (r.dur > 0) (r.pos / r.dur).toFloat().coerceIn(0f, 1f) else 0f
    Box(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp).fillMaxWidth().height(300.dp)
            .clip(RoundedCornerShape(24.dp)).background(surface),
    ) {
        Poster(poster, Modifier.fillMaxSize(), shape = RoundedCornerShape(0.dp), alignment = BiasAlignment(0f, -0.56f))
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.18f to Color.Transparent,
                    0.48f to Color.Black.copy(alpha = 0.7f),
                    0.92f to Color.Black,
                ),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp)) {
            Text("ดูล่าสุด", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp)
            Text(en, color = text, fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
            Text(subtitle, color = text2, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp, bottom = if (epLabel != null) 6.dp else 12.dp))
            if (epLabel != null) {
                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppChip("พากย์ไทย", container = okSoft, content = ok, border = null)
                    AppChip(sourceLabel(e.seriesId))
                }
            }
            Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppProgressBar(progress, Modifier.weight(1f))
                Text(
                    if (r.done) "ดูจบแล้ว" else if (r.dur > 0) "${fmtTime(r.pos)} / ${fmtTime(r.dur)}" else fmtTime(r.pos),
                    color = text2, fontSize = 12.5.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton(
                    if (epLabel != null) "ดูต่อ $epLabel"
                    else if (r.done && r.nextUrl != null) "ดูตอน ${rt.ep}" else "ดูต่อ ตอน ${rt.ep}",
                    onClick = { play(ctx, e, rt.ep) },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.PlayArrow,
                    enabled = e.seriesId != null,
                )
                RoundIconButton(
                    Icons.AutoMirrored.Outlined.FormatListBulleted, "รวมตอน",
                    onClick = { e.seriesId?.let(onOpenSeries) },
                )
            }
        }
    }
}

@Composable
private fun EntryRow(
    e: Entry,
    poster: String?,
    epLabel: String?,
    selected: Boolean,
    onClick: () -> Unit,
    onSkip: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val r = e.record
    val status = when {
        epLabel != null -> when {
            r.done -> "ดูจบ $epLabel"
            r.dur > 0 -> "$epLabel · ${fmtTime(r.pos)} / ${fmtTime(r.dur)} · พากย์ไทย · ${sourceLabel(e.seriesId)}"
            else -> "$epLabel · พากย์ไทย · ${sourceLabel(e.seriesId)}"
        }
        r.done -> "ดูจบตอน ${r.ep} → ตอน ${r.ep + 1}"
        r.dur > 0 -> "ตอน ${r.ep} · เหลือ ${kotlin.math.ceil((r.dur - r.pos).coerceAtLeast(0.0) / 60).toInt()} นาที"
        else -> "ตอน ${r.ep}"
    }
    val progress = if (r.done || r.dur <= 0) 0f else (r.pos / r.dur).toFloat()
    var menu by remember { mutableStateOf(false) }
    SeriesItemRow(
        title = r.title ?: e.slug,
        status = status,
        progress = progress,
        posterUrl = poster,
        modifier = modifier,
        selected = selected,
        onClick = onClick,
        trailing = {
            Box {
                IconButton({ menu = true }, Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.MoreVert, "เมนู", tint = text3)
                }
                DropdownMenu(menu, { menu = false }, containerColor = surface3) {
                    DropdownMenuItem(text = { Text("ตั้งเวลาข้าม", color = text) }, onClick = { menu = false; onSkip(e) })
                    DropdownMenuItem(text = { Text("ลบจากประวัติ", color = text) }, onClick = { menu = false; onDelete(e) })
                }
            }
        },
    )
}

@Composable
private fun YoutubeRow(onOpenSeries: (Int) -> Unit) {
    Column {
        SectionHeader("พากย์ไทยจาก YouTube", trailing = "Ani-One Thailand")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(YtCatalog.all(), key = { it.id }) { d ->
                Column(Modifier.width(220.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpenSeries(d.id) }) {
                    Poster(d.posterUrl, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = RoundedCornerShape(12.dp))
                    Text(
                        d.title, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                    )
                    Text("${d.seasons.size} ภาค · พากย์ไทย", color = text3, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun FairyRow(onOpenSeries: (Int) -> Unit) {
    Column {
        SectionHeader("พากย์ไทยจาก FairyAnime", trailing = "fairyanime.net")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(FairyCatalog.all(), key = { it.id }) { d ->
                Column(Modifier.width(220.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpenSeries(d.id) }) {
                    Poster(d.posterUrl, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = RoundedCornerShape(12.dp))
                    Text(
                        d.title, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                    )
                    Text("${d.episodes.size} ตอน · พากย์ไทย", color = text3, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun FourHdRow(onOpenSeries: (Int) -> Unit) {
    Column {
        SectionHeader("ซีรีส์ฝรั่ง พากย์ไทย", trailing = "4hd.me")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(FourHdCatalog.all(), key = { it.id }) { d ->
                val seasons = SeriesCache.peek(d.id)?.seasons?.size?.takeIf { it > 0 } ?: FourHdCatalog.seasonCount(d)
                Column(Modifier.width(120.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpenSeries(d.id) }) {
                    Poster(d.posterUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f), shape = RoundedCornerShape(12.dp))
                    Text(
                        splitTitle(d.title).first, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(if (seasons > 0) "$seasons ซีซั่น · พากย์ไทย" else "พากย์ไทย", color = text3, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onSearch: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(88.dp).clip(RoundedCornerShape(44.dp)).background(surface2), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.LiveTv, null, Modifier.size(40.dp), tint = text3)
        }
        Text("ยังไม่มีเรื่องที่ดูอยู่", color = text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            "ค้นหาเรื่องที่อยากดู หรือเชื่อมซิงก์เพื่อดึงประวัติจาก PC / เครื่องอื่น",
            color = text2, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        AppButton("ค้นหาเรื่อง", onSearch, Modifier.fillMaxWidth().padding(top = 12.dp), icon = Icons.Outlined.Search)
        AppButton("เชื่อมซิงก์ประวัติ", onSettings, Modifier.fillMaxWidth(), icon = Icons.Outlined.CloudDone, style = ButtonStyle.Ghost)
    }
}

@Composable
private fun SkeletonHero() {
    SkeletonBox(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp).fillMaxWidth().height(300.dp),
        RoundedCornerShape(24.dp),
    )
}

@Composable
private fun SkeletonRow() {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        SkeletonBox(Modifier.size(width = 64.dp, height = 90.dp), RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f).padding(top = 8.dp)) {
            SkeletonBox(Modifier.fillMaxWidth(0.7f).height(12.dp))
            SkeletonBox(Modifier.padding(top = 10.dp).fillMaxWidth(0.4f).height(10.dp))
        }
    }
}
