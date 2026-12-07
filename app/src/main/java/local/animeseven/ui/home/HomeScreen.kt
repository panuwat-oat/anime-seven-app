package local.animeseven.ui.home

import local.animeseven.tv.TvHero
import local.animeseven.tv.TvCard
import local.animeseven.tv.TvRow
import local.animeseven.tv.TvHome
import local.animeseven.tv.isTv
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.itemsIndexed
import local.animeseven.ui.theme.Motion
import local.animeseven.ui.theme.enterRise
import local.animeseven.ui.theme.pressClickable
import local.animeseven.ui.theme.rememberReducedMotion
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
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
import local.animeseven.data.SeriesCard
import local.animeseven.data.SeriesDetail
import local.animeseven.data.Thumbs
import local.animeseven.download.EpState
import local.animeseven.download.EpStatus
import local.animeseven.download.PrefetchPlanner
import local.animeseven.player.YouTubePlayer
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.HdrCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.player.ui.PlayerActivity
import local.animeseven.sync.SyncState
import local.animeseven.sync.resumeTarget
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.AppChip
import local.animeseven.ui.components.AppProgressBar
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.components.InlineError
import local.animeseven.ui.components.CardMenuOption
import local.animeseven.ui.components.CardMenuSheet
import local.animeseven.ui.components.FeedChip
import local.animeseven.ui.components.VideoRow
import local.animeseven.ui.downloads.rememberDownloadStarter
import local.animeseven.download.SeriesRef
import local.animeseven.data.Episode
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.ui.components.CardBadge
import local.animeseven.ui.theme.FinishedText
import local.animeseven.ui.theme.NewBadge
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import local.animeseven.ui.components.Poster
import local.animeseven.ui.components.SkeletonVideoCard
import local.animeseven.ui.components.VideoCard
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
    val statuses by c.prefetchStatus.statuses.collectAsStateWithLifecycle()
    val thumbs by c.epThumbs.urls.collectAsStateWithLifecycle()
    var skipTarget by remember { mutableStateOf<Entry?>(null) }
    var selectedSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var filterName by rememberSaveable { mutableStateOf(HomeFilter.Continue.name) }
    val startDownload = rememberDownloadStarter()
    val filter = HomeFilter.of(filterName)
    val newState by vm.newEps.collectAsStateWithLifecycle()
    val newToast by vm.toast.collectAsStateWithLifecycle()
    var finishUndo by remember { mutableStateOf<Pair<String, String>?>(null) }
    fun newCountOf(e: Entry) = newCount(e.record, newState[e.slug])

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    val cards = (web as? WebState.Ready)?.cards.orEmpty().associateBy { it.id }
    fun labelOf(e: Entry): String? =
        e.seriesId?.takeIf { YtCatalog.isYt(it) || FourHdCatalog.isFourHd(it) || HdrCatalog.isHdr(it) || FairyCatalog.isFairy(it) }?.let { id -> details[id]?.episodes?.firstOrNull { it.ep == e.record.ep }?.label }
    fun posterOf(e: Entry): String? = e.seriesId?.let { id -> detailOf(id, details)?.posterUrl?.takeIf { it.isNotEmpty() } ?: cards[id]?.posterUrl }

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
    val onToggleFinished: (Entry) -> Unit = { e ->
        val to = !e.record.finished
        c.history.update(e.slug, mapOf("finished" to JsonPrimitive(to)))
        c.stats.finishSeries(e.slug, to)
        finishUndo = if (to) e.slug to splitTitle(e.record.title ?: e.slug).first else null
    }
    LaunchedEffect(finishUndo) {
        if (finishUndo != null) {
            delay(4_000)
            finishUndo = null
        }
    }
    LaunchedEffect(newToast) {
        if (newToast != null) {
            delay(8_000)
            vm.dismissToast()
        }
    }

    val reduced = rememberReducedMotion()
    val toastPx = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.roundToPx() }
    Box(Modifier.fillMaxSize()) {
        if (ctx.isTv && entries.isNotEmpty()) {
            val now = remember(entries) { System.currentTimeMillis() }
            val seenIds = entries.mapNotNull { it.seriesId }.toSet()
            TvHome(
                rows = listOf(
                    TvRow("ดูต่อ", entries.filter { !it.record.finished }.map { it.slug }),
                    TvRow("ดูจบแล้ว", entries.filter { it.record.finished }.map { it.slug }),
                    TvRow(
                        "เรื่องที่ยังไม่ดู",
                        (YtCatalog.all() + FairyCatalog.all() + FourHdCatalog.all() + HdrCatalog.all()).filter { it.id !in seenIds }.map { "${it.id}" },
                    ),
                ),
            ) { key, modifier, onFocus ->
                val e = entries.firstOrNull { it.slug == key }
                if (e != null) {
                    HistoryCard(
                        e, feedSourceOf(e.seriesId), detailOf(e.seriesId, details), posterOf(e), thumbs, statuses, now, newCountOf(e), newState[e.slug]?.latest ?: 0,
                        onSkip, onToggleFinished, onDelete, ctx, onOpenSeries, startDownload, modifier, onFocus,
                    )
                } else detailOf(key.toIntOrNull(), details)?.let { d ->
                    TvCard(
                        TvHero(splitTitle(d.title).first.ifEmpty { d.title }, joinParts(sourceName(feedSourceOf(d.id), d.channel), "ยังไม่ดู"), Thumbs.spec(null, null, d.posterUrl)),
                        onFocus, onClick = { onOpenSeries(d.id) }, modifier = modifier,
                    )
                }
            }
        } else if (wide && entries.isNotEmpty()) {
            val selected = entries.firstOrNull { it.slug == selectedSlug } ?: entries.first()
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(330.dp).fillMaxHeight().background(bgPane)) {
                    TopBar("ดูต่อ") { syncChip() }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        // same order as the phone feed: new episodes first, finished last under their own header
                        val wideList = entries.filter { !it.record.finished }.let { act -> act.filter { newCountOf(it) > 0 } + act.filter { newCountOf(it) <= 0 } } +
                            entries.filter { it.record.finished }
                        val finCount = entries.count { it.record.finished }
                        itemsIndexed(wideList, key = { _, e -> e.slug }) { i, e ->
                            if (e.record.finished && (i == 0 || !wideList[i - 1].record.finished)) {
                                SectionHeader("ดูจบแล้ว", trailing = "$finCount เรื่อง")
                            }
                            val n = newCountOf(e)
                            val st = cardStateOf(e.record, n)
                            WideRow(
                                e, st, posterOf(e), thumbs, labelOf(e), selected = e.slug == selected.slug,
                                newCount = n, latestEp = newState[e.slug]?.latest ?: 0,
                                onClick = { selectedSlug = e.slug }, onSkip = onSkip, onToggleFinished = onToggleFinished, onDelete = onDelete,
                            )
                        }
                        if (YtCatalog.all().isNotEmpty()) item { YoutubeRow(onOpenSeries) }
                        if (FairyCatalog.all().isNotEmpty()) item { FairyRow(onOpenSeries) }
                        if (FourHdCatalog.all().isNotEmpty() || HdrCatalog.all().isNotEmpty()) item { FourHdRow(onOpenSeries) }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(line))
                val id = selected.seriesId
                if (id != null) {
                    androidx.compose.runtime.key(id) {
                        SeriesPane(id, inline = true, onBack = null, modifier = Modifier.weight(1f), acknowledge = selectedSlug == selected.slug)
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            val downloads = remember(statuses) { downloadIndex(statuses) }
            val catalogs = YtCatalog.all() + FairyCatalog.all() + FourHdCatalog.all() + HdrCatalog.all()
            val catalogKey = System.identityHashCode(YtCatalog.all()) + 31 * System.identityHashCode(FairyCatalog.all()) +
                961 * System.identityHashCode(FourHdCatalog.all()) + 29791 * System.identityHashCode(HdrCatalog.all())
            val webIds = (web as? WebState.Ready)?.cards?.map { it.id }.orEmpty()
            val feed = remember(filter, entries, newState, webIds, downloads, catalogKey) {
                buildFeed(
                    filter,
                    entries.map { HistoryRef(it.slug, it.seriesId, it.record.finished, newCount(it.record, newState[it.slug])) },
                    catalogs.map { CatalogRef(it.id, it.slug) },
                    webIds,
                    downloads,
                )
            }
            val entryBySlug = remember(entries) { entries.associateBy { it.slug } }
            val now = remember(entries) { System.currentTimeMillis() }
            val listState = rememberLazyListState()
            val seen = remember(filter) { HashSet<String>() }
            Column(Modifier.fillMaxSize()) {
                HomeTopBar(sync, onSync = { if (sync is SyncState.Off) onOpenSettings() else vm.pull() }, onSearch = onOpenSearch)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(HomeFilter.entries.toList(), key = { it.name }) { f ->
                        FeedChip(f.label, selected = f == filter, onClick = { filterName = f.name })
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
                    if ((filter == HomeFilter.All || filter == HomeFilter.Continue) && entries.isEmpty()) {
                        if (sync is SyncState.Syncing) {
                            items(3, key = { "skeleton-$it" }) { SkeletonVideoCard() }
                        } else {
                            item(key = "empty") { EmptyState(onOpenSearch, onOpenSettings) }
                        }
                    }
                    itemsIndexed(feed, key = { _, r -> r.key }) { index, ref ->
                        // items of the current filter that are new to the list rise in one after another
                        val play = remember { index < Motion.StaggerCap && seen.add(ref.key) }
                        Box(Modifier.animateItem(fadeInSpec = null).enterRise(play, index)) {
                        Column {
                        if (ref.finished && (index == 0 || !feed[index - 1].finished)) {
                            SectionHeader("ดูจบแล้ว", trailing = "${feed.count { it.finished }} เรื่อง")
                        }
                        when (ref.kind) {
                            FeedKind.History -> entryBySlug[ref.slug]?.let { e ->
                                val n = newCountOf(e)
                                HistoryCard(
                                    e, ref.source, detailOf(e.seriesId, details), posterOf(e), thumbs, statuses, now, n, newState[e.slug]?.latest ?: 0,
                                    onSkip, onToggleFinished, onDelete, ctx, onOpenSeries, startDownload,
                                )
                            }
                            FeedKind.Catalog -> ref.seriesId?.let { id -> detailOf(id, details) }?.let { d ->
                                CatalogCard(d, ref.source, downloads, filter == HomeFilter.Downloaded, onOpenSeries)
                            }
                            FeedKind.Web -> ref.seriesId?.let { id -> cards[id] }?.let { card ->
                                WebCard(card, downloads, filter == HomeFilter.Downloaded, onOpenSeries)
                            }
                        }
                        }
                        }
                    }
                    if (filter == HomeFilter.All) {
                        when (val w = web) {
                            is WebState.Loading -> items(2, key = { "web-skeleton-$it" }) { SkeletonVideoCard() }
                            is WebState.Error -> item(key = "web-error") {
                                InlineError(w.message, vm::loadWeb, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            }
                            is WebState.Ready -> Unit
                        }
                    } else if (feed.isEmpty() && !(filter == HomeFilter.Continue && entries.isEmpty())) {
                        item(key = "empty-filter") { EmptyFilter(filter) }
                    }
                }
            }
        }

        // floating pills above the tab bar: sync error, "moved to finished" (undo), new episodes
        val lastToast = remember { mutableStateOf<NewEpToast?>(null) }
        if (newToast != null) lastToast.value = newToast
        val lastUndo = remember { mutableStateOf<Pair<String, String>?>(null) }
        if (finishUndo != null) lastUndo.value = finishUndo
        val enter = fadeIn(tween(Motion.Medium, easing = Motion.Enter)) + slideInVertically(tween(Motion.Medium, easing = Motion.Enter)) { if (reduced) 0 else toastPx }
        val exit = fadeOut(tween(Motion.Fast, easing = Motion.Exit)) + slideOutVertically(tween(Motion.Fast, easing = Motion.Exit)) { if (reduced) 0 else toastPx }
        val busy = sync is SyncState.Error || finishUndo != null || newToast != null
        androidx.compose.runtime.SideEffect { HomeToasts.busy.value = busy }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HomeToasts.busy.value = false } }
        Column(Modifier.align(Alignment.BottomCenter)) {
            AnimatedVisibility(visible = sync is SyncState.Error, enter = enter, exit = exit) {
                SyncToast(onRetry = vm::pull, modifier = Modifier.padding(16.dp))
            }
            AnimatedVisibility(visible = finishUndo != null, enter = enter, exit = exit) {
                lastUndo.value?.let { (slug, title) ->
                    FinishedToast(title, onUndo = {
                        c.history.update(slug, mapOf("finished" to JsonPrimitive(false)))
                        c.stats.finishSeries(slug, false)
                        finishUndo = null
                    }, modifier = Modifier.padding(16.dp))
                }
            }
            AnimatedVisibility(visible = newToast != null, enter = enter, exit = exit) {
                lastToast.value?.let { t ->
                    NewEpToastView(
                        t,
                        onGo = {
                            vm.dismissToast()
                            val e = if (t.single) entries.firstOrNull { it.slug == t.slugs[0] } else null
                            if (e != null) play(ctx, e, cardStateOf(e.record, newCountOf(e)).ep) else filterName = HomeFilter.Continue.name
                        },
                        onClose = vm::dismissToast,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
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

/** Wall clock that ticks every 30 s (sync labels say "N นาทีก่อน"). */
@Composable
private fun rememberNowTicker(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

private fun syncLabel(state: SyncState, now: Long): String = when (state) {
    is SyncState.Idle ->
        if (state.lastSyncMs <= 0) "ซิงก์แล้ว" else {
            val min = ((now - state.lastSyncMs) / 60_000).coerceAtLeast(0)
            if (min < 1) "ซิงก์แล้ว · เมื่อครู่" else "ซิงก์แล้ว · $min นาทีก่อน"
        }
    is SyncState.Syncing -> "กำลังซิงก์…"
    is SyncState.Off -> "ยังไม่ซิงก์"
    is SyncState.Error -> "ซิงก์ไม่สำเร็จ"
}

@Composable
private fun SyncChip(state: SyncState, onClick: () -> Unit) {
    val label = syncLabel(state, rememberNowTicker())
    when (state) {
        is SyncState.Idle -> AppChip(label, icon = Icons.Outlined.CloudDone, container = okSoft, content = ok, border = null, onClick = onClick)
        is SyncState.Syncing -> AppChip(label, icon = Icons.Outlined.CloudSync, onClick = onClick)
        is SyncState.Off -> AppChip(label, icon = Icons.Outlined.CloudOff, onClick = onClick)
        is SyncState.Error -> AppChip(
            label, icon = Icons.Outlined.CloudOff,
            container = errSoft, content = Color(0xFFFCA5A5), border = null, onClick = onClick,
        )
    }
}

/** Phone home header: small mark + name, sync status icon (tap = same as the chip), search icon. */
@Composable
private fun HomeTopBar(sync: SyncState, onSync: () -> Unit, onSearch: () -> Unit) {
    val now = rememberNowTicker()
    val (icon, tint, dot) = when (sync) {
        is SyncState.Idle -> Triple(Icons.Outlined.CloudDone, text, ok)
        is SyncState.Syncing -> Triple(Icons.Outlined.CloudSync, text, null)
        is SyncState.Off -> Triple(Icons.Outlined.CloudOff, text3, null)
        is SyncState.Error -> Triple(Icons.Outlined.CloudOff, err, err)
    }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(15.dp), tint = Color.White)
            }
            Text("Anime Seven", color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Box(contentAlignment = Alignment.Center) {
            IconButton(onSync, Modifier.size(48.dp)) { Icon(icon, syncLabel(sync, now), tint = tint) }
            if (dot != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 11.dp).size(9.dp)
                        .clip(CircleShape).background(dot).border(2.dp, bgPane, CircleShape),
                )
            }
        }
        IconButton(onSearch, Modifier.size(48.dp)) { Icon(Icons.Outlined.Search, "ค้นหา", tint = text) }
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

/** "ย้าย <title> ไปดูจบแล้ว" with an undo button (4 s). */
@Composable
private fun FinishedToast(title: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(surface2.copy(alpha = 0.97f))
            .border(1.dp, lineStrong, RoundedCornerShape(24.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.DoneAll, null, Modifier.size(20.dp), tint = FinishedText)
        Text("ย้าย $title ไปดูจบแล้ว", color = text, fontSize = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        AppButton("เลิกทำ", onUndo, Modifier.height(36.dp), style = ButtonStyle.Secondary)
    }
}

/** New-episode pill (mockup `.ntoast`): title, "ตอน a–b · source", "ดูเลย" and a 48 dp close button. */
@Composable
private fun NewEpToastView(t: NewEpToast, onGo: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(surface2.copy(alpha = 0.97f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Filled.NewReleases, null, Modifier.size(20.dp), tint = accent)
        Column(Modifier.weight(1f)) {
            Text(t.title, color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.line, color = text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AppButton("ดูเลย", onGo, Modifier.height(40.dp))
        IconButton(onClose, Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "ปิด", tint = text2) }
    }
}

/** Source shown next to catalog entries (those that have an episode label). */
private fun sourceLabel(id: Int?): String = when {
    id == null -> "YouTube"
    FairyCatalog.isFairy(id) -> "FairyAnime"
    FourHdCatalog.isFourHd(id) -> "4hd.me"
    HdrCatalog.isHdr(id) -> "123-HD"
    else -> "YouTube"
}

/** Series page for [id]: the fetched one, else the catalog's own (YouTube / FairyAnime / 4hd work offline from the catalog). */
private fun detailOf(id: Int?, fetched: Map<Int, SeriesDetail>): SeriesDetail? =
    id?.let { fetched[it] ?: YtCatalog.detail(it) ?: FairyCatalog.detail(it) ?: FourHdCatalog.detail(it) ?: HdrCatalog.detail(it) }

/** Card of a series in the watch history: tap the picture = resume, tap the name = series page. */
@Composable
private fun HistoryCard(
    e: Entry,
    source: FeedSource,
    detail: SeriesDetail?,
    poster: String?,
    thumbs: Map<String, String>,
    statuses: Map<String, EpStatus>,
    now: Long,
    newCount: Int,
    latestEp: Int,
    onSkip: (Entry) -> Unit,
    onToggleFinished: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    ctx: Context,
    onOpenSeries: (Int) -> Unit,
    startDownload: (SeriesRef, List<Episode>) -> Unit,
    modifier: Modifier = Modifier,
    /** Set on a TV: draws a [TvCard] (OK = series page, long OK = menu) instead of the phone card. */
    onTvFocus: ((TvHero) -> Unit)? = null,
) {
    val r = e.record
    val st = remember(r, newCount) { cardStateOf(r, newCount) }
    var sheet by remember { mutableStateOf(false) }
    val epObj = detail?.episodes?.firstOrNull { it.ep == st.ep }
    val epName = epObj?.label?.takeIf { it.isNotBlank() } ?: "ตอน ${st.ep}"
    val title = "${r.title ?: e.slug} $epName"
    val videoId = if (source == FeedSource.YouTube) (epObj?.url ?: r.url?.takeIf { st.ep == r.ep })?.let { YouTubePlayer.videoIdOf(it) } else null
    val key = PrefetchPlanner.key(e.slug, st.ep)
    val thumb = Thumbs.spec(videoId, thumbs[Thumbs.key(e.slug, st.ep)], poster)
    val dlState = statuses[key]?.state
    val badge: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = when {
        r.finished -> { { CardBadge("ดูจบทั้งเรื่อง", Icons.Outlined.DoneAll, "ดูจบทั้งเรื่องแล้ว", Color.Black.copy(alpha = 0.82f), FinishedText, bold = false) } }
        newCount > 0 -> { { CardBadge("ตอนใหม่ $newCount", Icons.Filled.NewReleases, "มีตอนใหม่ $newCount ตอน", NewBadge, Color.White, bold = true) } }
        else -> null
    }
    if (onTvFocus != null) TvCard(
        TvHero(
            splitTitle(r.title ?: e.slug).first.ifEmpty { r.title ?: e.slug },
            joinParts(epName, st.timeLabel ?: st.status, newEpPrefix(newCount, latestEp), sourceName(source, detail?.channel)), thumb,
        ),
        onTvFocus, onClick = { e.seriesId?.let(onOpenSeries) }, modifier = modifier,
        progress = st.progress, badge = badge, onMenu = { sheet = true },
    ) else VideoCard(
        thumb = thumb,
        avatarUrl = poster,
        title = title,
        subtitle = joinParts(sourceName(source, detail?.channel), st.status, relativeDay(r.updated, now)),
        timeLabel = st.timeLabel,
        progress = st.progress,
        downloaded = dlState == EpState.Done,
        playLabel = "เล่นต่อ",
        onPlay = { if (e.seriesId != null) play(ctx, e, st.ep) },
        onOpenSeries = { e.seriesId?.let(onOpenSeries) },
        onMenu = { sheet = true },
        subtitleAccent = newEpPrefix(newCount, latestEp),
        dimmed = r.finished,
        badge = badge,
    )
    if (sheet) {
        val actions = cardActions(source, canResolveEpisode = e.seriesId != null && epObj != null, download = dlState)
        CardMenuSheet(
            thumb = thumb,
            title = title,
            status = if (st.timeLabel != null) "${st.status.substringBefore(" เหลือ")} ${st.timeLabel}" else st.status,
            options = actions.map { a ->
                when (a) {
                    CardAction.OpenSeries -> CardMenuOption(Icons.Outlined.LiveTv, "ไปหน้าเรื่อง") { sheet = false; e.seriesId?.let(onOpenSeries) }
                    CardAction.DownloadNow -> CardMenuOption(Icons.Outlined.Download, "โหลดตอนนี้เก็บไว้") {
                        sheet = false
                        val id = e.seriesId
                        if (id != null && epObj != null) {
                            startDownload(SeriesRef(id, e.slug, splitTitle(detail?.title ?: r.title ?: e.slug).first, poster.orEmpty()), listOf(epObj))
                        }
                    }
                    CardAction.Skip -> CardMenuOption(Icons.Outlined.ContentCut, "ตั้งเวลาข้าม OP/ED") { sheet = false; onSkip(e) }
                    CardAction.Finish -> CardMenuOption(Icons.Outlined.DoneAll, if (r.finished) "ยกเลิก ดูจบทั้งเรื่อง" else "ดูจบทั้งเรื่องแล้ว") { sheet = false; onToggleFinished(e) }
                    CardAction.Delete -> CardMenuOption(Icons.Outlined.Delete, "ลบออกจากประวัติ", danger = true) { sheet = false; onDelete(e) }
                }
            },
            onDismiss = { sheet = false },
        )
    }
}

/** Wide-window list row: 104dp 16:9 picture with a red line, name and status; the ⋮ menu is the old one. */
@Composable
private fun WideRow(
    e: Entry,
    st: CardState,
    poster: String?,
    thumbs: Map<String, String>,
    epLabel: String?,
    selected: Boolean,
    newCount: Int,
    latestEp: Int,
    onClick: () -> Unit,
    onSkip: (Entry) -> Unit,
    onToggleFinished: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val r = e.record
    VideoRow(
        thumb = Thumbs.spec(null, thumbs[Thumbs.key(e.slug, st.ep)], poster),
        title = r.title ?: e.slug,
        subtitle = joinParts(epLabel ?: "ตอน ${st.ep}", st.timeLabel ?: st.status),
        subtitleAccent = newEpPrefix(newCount, latestEp),
        dimmed = r.finished,
        // 104 dp is narrow: the badge keeps 12 sp text but drops its icon
        cornerBadge = when {
            r.finished -> { { CardBadge("ดูจบทั้งเรื่อง", Icons.Outlined.DoneAll, "ดูจบทั้งเรื่องแล้ว", Color.Black.copy(alpha = 0.82f), FinishedText, bold = false, showIcon = false, inset = 4.dp) } }
            newCount > 0 -> { { CardBadge("ตอนใหม่ $newCount", Icons.Filled.NewReleases, "มีตอนใหม่ $newCount ตอน", NewBadge, Color.White, bold = true, showIcon = false, inset = 4.dp) } }
            else -> null
        },
        thumbWidth = 104.dp,
        progress = st.progress,
        selected = selected,
        onClick = onClick,
        trailing = {
            Box {
                IconButton({ menu = true }, Modifier.size(48.dp)) { Icon(Icons.Outlined.MoreVert, "เมนู", tint = text3) }
                DropdownMenu(menu, { menu = false }, containerColor = surface3) {
                    DropdownMenuItem(text = { Text("ตั้งเวลาข้าม", color = text) }, onClick = { menu = false; onSkip(e) })
                    DropdownMenuItem(
                        text = { Text(if (r.finished) "ยกเลิก ดูจบทั้งเรื่อง" else "ดูจบทั้งเรื่องแล้ว", color = text) },
                        leadingIcon = { Icon(Icons.Outlined.DoneAll, null, tint = text2) },
                        onClick = { menu = false; onToggleFinished(e) },
                    )
                    DropdownMenuItem(text = { Text("ลบจากประวัติ", color = text) }, onClick = { menu = false; onDelete(e) })
                }
            }
        },
    )
}

/** Catalog series never watched: the whole card opens its series page. */
@Composable
private fun CatalogCard(d: SeriesDetail, source: FeedSource, downloads: DownloadIndex, showDownloads: Boolean, onOpenSeries: (Int) -> Unit) {
    val n = downloads.countFor(d.slug, d.id)
    VideoCard(
        thumb = Thumbs.spec(null, null, d.posterUrl),
        avatarUrl = d.posterUrl,
        title = splitTitle(d.title).first.ifEmpty { d.title },
        subtitle = joinParts(sourceName(source, d.channel), if (showDownloads && n > 0) "โหลดไว้ $n ตอน" else "ยังไม่ดู"),
        playLabel = "เปิดหน้าเรื่อง",
        onPlay = { onOpenSeries(d.id) },
        onOpenSeries = { onOpenSeries(d.id) },
    )
}

/** Latest-on-the-web series never watched. */
@Composable
private fun WebCard(card: SeriesCard, downloads: DownloadIndex, showDownloads: Boolean, onOpenSeries: (Int) -> Unit) {
    val n = downloads.countFor(null, card.id)
    VideoCard(
        thumb = Thumbs.spec(null, null, card.posterUrl),
        avatarUrl = card.posterUrl,
        title = joinParts(card.title, card.episodeRangeText).replace(" · ", " "),
        subtitle = joinParts(sourceName(FeedSource.AnimeSeven), if (showDownloads && n > 0) "โหลดไว้ $n ตอน" else "ใหม่ในเว็บ"),
        playLabel = "เปิดหน้าเรื่อง",
        onPlay = { onOpenSeries(card.id) },
        onOpenSeries = { onOpenSeries(card.id) },
    )
}

@Composable
private fun EmptyFilter(filter: HomeFilter) {
    val msg = when (filter) {
        HomeFilter.Downloaded -> "ยังไม่มีเรื่องที่โหลดไว้ · เลือกตอนโหลดได้ที่หน้าเรื่อง"
        HomeFilter.Continue -> "ยังไม่มีเรื่องที่ดูอยู่"
        else -> "ยังไม่มีรายการในหมวดนี้"
    }
    Text(
        msg, color = text3, fontSize = 14.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
    )
}

@Composable
private fun YoutubeRow(onOpenSeries: (Int) -> Unit) {
    Column {
        SectionHeader("พากย์ไทยจาก YouTube", trailing = "Ani-One Thailand")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(YtCatalog.all(), key = { it.id }) { d ->
                Column(Modifier.width(220.dp).pressClickable(role = null, shape = RoundedCornerShape(12.dp)) { onOpenSeries(d.id) }) {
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
                Column(Modifier.width(220.dp).pressClickable(role = null, shape = RoundedCornerShape(12.dp)) { onOpenSeries(d.id) }) {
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
        SectionHeader("ซีรีส์ฝรั่ง", trailing = if (HdrCatalog.all().isEmpty()) "4hd.me" else "4hd.me · 123-HD")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(FourHdCatalog.all() + HdrCatalog.all(), key = { it.id }) { d ->
                val seasons = SeriesCache.peek(d.id)?.seasons?.size?.takeIf { it > 0 } ?: FourHdCatalog.seasonCount(d)
                Column(Modifier.width(120.dp).pressClickable(role = null, shape = RoundedCornerShape(12.dp)) { onOpenSeries(d.id) }) {
                    Poster(d.posterUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f), shape = RoundedCornerShape(12.dp))
                    Text(
                        splitTitle(d.title).first, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(
                        if (d.hdr) "123-HD · พากย์ / ซับ" else if (seasons > 0) "$seasons ซีซั่น · พากย์ไทย" else "พากย์ไทย",
                        color = text3, fontSize = 12.sp,
                    )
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

/** True while the home screen shows one of its own floating pills, so the app-wide update pill stays out of the way. */
object HomeToasts {
    val busy = kotlinx.coroutines.flow.MutableStateFlow(false)
}
