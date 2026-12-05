package local.animeseven.player.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import local.animeseven.ui.theme.Motion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import local.animeseven.container
import local.animeseven.data.Episode
import local.animeseven.data.Thumbs
import local.animeseven.data.ThumbSpec
import local.animeseven.download.DownloadBudget
import local.animeseven.download.Downloads
import local.animeseven.download.EpState
import local.animeseven.download.PrefetchPlanner
import local.animeseven.download.SeriesRef
import local.animeseven.player.YouTubePlayer
import local.animeseven.ui.components.Poster
import local.animeseven.ui.components.VideoThumb
import local.animeseven.ui.series.MeteredSheet
import local.animeseven.ui.settings.AppSwitch
import local.animeseven.ui.splitTitle
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.bg
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

// ------------------------------------------------------------------ video overlay (portrait)

/**
 * Controls on the 16:9 video of the portrait page: tap shows them (back, -10 / play / +10, speed + quality, time,
 * full screen); a thin red seek line sits on the bottom edge and can always be dragged.
 */
@Composable
internal fun BoxScope.WatchOverlay(
    ui: UiState,
    vm: PlayerViewModel,
    visible: Boolean,
    onBack: () -> Unit,
    onFullscreen: () -> Unit,
    rateMenu: Boolean,
    onRateMenu: (Boolean) -> Unit,
    qualityMenu: Boolean,
    onQualityMenu: (Boolean) -> Unit,
    onTouch: () -> Unit,
    onHide: () -> Unit,
) {
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val shownPos = dragFrac?.let { it * ui.durSec } ?: ui.posSec
    EdgeSeekBar(
        pos = ui.posSec, dur = ui.durSec, dragFrac = dragFrac, showThumb = visible || dragFrac != null,
        onDrag = { dragFrac = it; onTouch() },
        onSeek = { vm.seekTo(it); dragFrac = null; onTouch() },
        modifier = Modifier.align(Alignment.BottomCenter),
    )
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200, easing = Motion.Enter)),
        exit = fadeOut(tween(Motion.Fast, easing = Motion.Exit)),
        modifier = Modifier.matchParentSize(),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
            Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                IconBtn(Icons.Rounded.Replay10, "ย้อน 10 วิ", size = 52.dp, onClick = { vm.seekBy(-10.0); onTouch() })
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .clickable(role = Role.Button) {
                            val resuming = !ui.playing
                            vm.togglePlay()
                            if (resuming) onHide() else onTouch()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseIcon(ui.playing, 32.dp)
                }
                IconBtn(Icons.Rounded.Forward10, "ข้าม 10 วิ", size = 52.dp, onClick = { vm.seekBy(10.0); onTouch() })
            }
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = 4.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "กลับ", onClick = onBack)
                Box(Modifier.weight(1f))
                RateButton(ui, vm, rateMenu, onRateMenu, onTouch)
                QualityButton(ui, vm, qualityMenu, onQualityMenu, onTouch)
            }
            Text(
                "${formatTime(shownPos)} / ${formatTime(ui.durSec)}", color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 14.dp),
            )
            IconBtn(
                Icons.Rounded.Fullscreen, "เต็มจอ", modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 4.dp),
                onClick = onFullscreen,
            )
        }
    }
}

/** 3dp line on the bottom edge of the video; a 40dp-high touch strip above it. Tap or drag to seek. */
@Composable
private fun EdgeSeekBar(
    pos: Double,
    dur: Double,
    dragFrac: Float?,
    showThumb: Boolean,
    onDrag: (Float) -> Unit,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val curDur by rememberUpdatedState(dur)
    val curOnDrag by rememberUpdatedState(onDrag)
    val curOnSeek by rememberUpdatedState(onSeek)
    var lastFrac by remember { mutableStateOf(0f) }
    val dragging = dragFrac != null
    val lineDp = animateDpAsState(if (dragging) 5.dp else 3.dp, tween(Motion.Fast, easing = Motion.Enter), label = "edgeLine")
    val thumbDp = animateDpAsState(if (dragging) 16.dp else if (showThumb) 12.dp else 0.dp, tween(Motion.Fast, easing = Motion.Enter), label = "edgeThumb")
    Box(
        modifier.fillMaxWidth().height(40.dp).clipToBounds()
            .semantics { contentDescription = "แถบเวลา" }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { o -> if (curDur > 0) curOnSeek((o.x / size.width).coerceIn(0f, 1f) * curDur) })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> lastFrac = (o.x / size.width).coerceIn(0f, 1f); curOnDrag(lastFrac) },
                    onDragEnd = { if (curDur > 0) curOnSeek(lastFrac * curDur) },
                    onDragCancel = { if (curDur > 0) curOnSeek(lastFrac * curDur) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        lastFrac = (change.position.x / size.width).coerceIn(0f, 1f)
                        curOnDrag(lastFrac)
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val h = lineDp.value.toPx()
            val y = size.height - h
            val f = dragFrac ?: fraction(pos, dur)
            drawRect(Color.White.copy(alpha = 0.28f), Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h))
            drawRect(accent, Offset(0f, y), androidx.compose.ui.geometry.Size(size.width * f, h))
            if (thumbDp.value > 0.5.dp) drawCircle(accent, thumbDp.value.toPx() / 2f, Offset(size.width * f, size.height - h / 2))
        }
    }
}

// ------------------------------------------------------------------ page

/** Portrait watch page: [video] (16:9, under the status bar) then title, series row, chips and the episode list. */
@Composable
internal fun WatchPage(ui: UiState, vm: PlayerViewModel, onOpenSeries: () -> Unit, wide: Boolean, video: @Composable BoxScope.() -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val history by c.history.history.collectAsState()
    val statuses by c.prefetchStatus.statuses.collectAsState()
    val thumbs by c.epThumbs.urls.collectAsState()
    val autoNext by c.prefs.autoNext.collectAsState()
    val record = history[vm.slug]?.takeIf { !it.deleted }
    val watched = remember(record) { record?.watched?.toSet().orEmpty() }
    val byEp = remember(ui.episodes) { ui.episodes.associateBy { it.ep } }
    val order = remember(ui.episodes, ui.ep) { watchEpisodes(ui.episodes.map { it.ep }, ui.ep) }
    val loaded = ui.seriesTitle.isNotBlank() || ui.episodes.isNotEmpty()

    var askMetered by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !c.prefs.notificationAsked &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            c.prefs.notificationAsked = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun enqueueCurrent(allowMetered: Boolean) {
        val episode = byEp[ui.ep] ?: return
        askNotificationPermission()
        Downloads.enqueue(
            ctx, SeriesRef(vm.seriesId, vm.slug, splitTitle(ui.fullTitle.ifBlank { ui.seriesTitle }).first, ui.seriesPoster),
            listOf(episode), allowMetered,
        )
    }

    fun thumbOf(ep: Int): ThumbSpec {
        val videoId = if (vm.isYoutube) byEp[ep]?.url?.let { YouTubePlayer.videoIdOf(it) } else null
        return Thumbs.spec(videoId, thumbs[Thumbs.key(vm.slug, ep)], ui.seriesPoster)
    }

    val videoBox: @Composable () -> Unit = {
        Box(
            Modifier.fillMaxWidth().background(Color.Black)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .consumeWindowInsets(WindowInsets.safeDrawing),
        ) { Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { video() } }
    }

    // title, series row and chips: under the video (portrait) or under it in the left column (unfolded)
    val info: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
                Text(
                    "${ui.fullTitle.ifBlank { ui.seriesTitle }} ${epName(ui)}".trim(),
                    color = text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                val sub = watchSubtitle(ui.sourceLabel, ui.langLabel, ui.videoHeight)
                if (sub.isNotEmpty()) Text(sub, color = text3, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            if (loaded) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Poster(ui.seriesPoster, Modifier.size(36.dp), shape = CircleShape, alignment = androidx.compose.ui.BiasAlignment(0f, -0.7f))
                    Column(Modifier.weight(1f)) {
                        Text(ui.seriesTitle, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${ui.episodes.size} ตอน · ดูแล้ว ${watched.size}", color = text3, fontSize = 12.sp, maxLines = 1)
                    }
                    Box(
                        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onOpenSeries),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(text).padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("หน้าเรื่อง", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!vm.isYoutube && vm.slug.isNotEmpty() && ui.episodes.isNotEmpty()) {
                        val st = statuses[PrefetchPlanner.key(vm.slug, ui.ep)]
                        when (st?.state) {
                            null -> WatchChip(Icons.Rounded.Download, "โหลดเก็บ") {
                                if (Downloads.isMetered(ctx) && !c.prefs.downloadMetered.value) askMetered = true else enqueueCurrent(false)
                            }
                            EpState.Done -> WatchChip(Icons.Rounded.CheckCircle, "โหลดไว้แล้ว", tint = ok, onClick = null)
                            EpState.Failed -> WatchChip(Icons.Rounded.Refresh, "โหลดไม่สำเร็จ · ลองใหม่") {
                                if (st.manual) Downloads.retry(ctx, vm.slug, ui.ep) else enqueueCurrent(false)
                            }
                            EpState.Downloading -> WatchChip(Icons.Rounded.Download, "กำลังโหลด ${st.percent.toInt()}%", onClick = null)
                            EpState.Queued -> WatchChip(Icons.Rounded.Download, "รอคิวโหลด", onClick = null)
                            EpState.Paused -> WatchChip(Icons.Rounded.Download, "หยุดโหลดไว้", onClick = null)
                        }
                    }
                    var rateOpen by remember { mutableStateOf(false) }
                    Box {
                        WatchChip(Icons.Rounded.Speed, formatRate(ui.rate)) { rateOpen = true }
                        DropdownMenu(rateOpen, { rateOpen = false }, containerColor = surface3) {
                            RateMenuItems(ui, vm) { rateOpen = false }
                        }
                    }
                    if (ui.hdrServers.size >= 2) {
                        var audioOpen by remember { mutableStateOf(false) }
                        Box {
                            WatchChip(Icons.Rounded.Audiotrack, ui.langLabel.ifBlank { ui.hdrServers.first() }) { audioOpen = true }
                            DropdownMenu(audioOpen, { audioOpen = false }, containerColor = surface3) {
                                HdrServerMenuItems(ui, vm) { audioOpen = false }
                            }
                        }
                    } else if (ui.audioTracks.size >= 2) {
                        var audioOpen by remember { mutableStateOf(false) }
                        val cur = ui.audioTracks.firstOrNull { it.selected }
                        Box {
                            WatchChip(Icons.Rounded.Audiotrack, "เสียง: " + (cur?.let { audioShortName(it.language, it.label) } ?: "-")) { audioOpen = true }
                            DropdownMenu(audioOpen, { audioOpen = false }, containerColor = surface3) {
                                AudioMenuItems(ui, vm) { audioOpen = false }
                            }
                        }
                    }
                }
            }
        }
    }

    // "ตอนถัดไป" header + rows (current and later, then the earlier ones)
    val episodes: LazyListScope.() -> Unit = {
        if (loaded) {
            item(key = "upnext") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("ตอนถัดไป", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("เล่นต่ออัตโนมัติ", color = text2, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        AppSwitch(autoNext) { c.prefs.setAutoNext(it) }
                    }
                }
            }
            items(order.upcoming, key = { "ep-$it" }) { ep ->
                EpisodeRow(ep, byEp[ep], ui, ep == ui.ep, ep in watched, statuses[PrefetchPlanner.key(vm.slug, ep)]?.state == EpState.Done, thumbOf(ep), wide) { vm.switchTo(ep) }
            }
            if (order.earlier.isNotEmpty()) {
                item(key = "earlier") {
                    Text(
                        "ตอนก่อนหน้า", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp),
                    )
                }
                items(order.earlier, key = { "ep-$it" }) { ep ->
                    EpisodeRow(ep, byEp[ep], ui, false, ep in watched, statuses[PrefetchPlanner.key(vm.slug, ep)]?.state == EpState.Done, thumbOf(ep), wide) { vm.switchTo(ep) }
                }
            }
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
    val list = rememberLazyListState()
    LaunchedEffect(ui.ep) { list.scrollToItem(0) }
    if (!wide) {
        Column(Modifier.fillMaxSize().background(bg)) {
            videoBox()
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list, contentPadding = PaddingValues(bottom = navBottom)) {
                item(key = "info") { info() }
                episodes()
            }
        }
    } else {
        // unfolded: video + info on the left, 300dp "ตอนถัดไป" column on the right
        Row(Modifier.fillMaxSize().background(bg)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                videoBox()
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = navBottom)) { info() }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(line))
            Column(
                Modifier.width(300.dp).fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)),
            ) {
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = navBottom)) { episodes() }
            }
        }
    }

    if (askMetered) {
        MeteredSheet(
            1, DownloadBudget.estimate(1, DownloadBudget.perEp(vm.slug, statuses)),
            onDismiss = { askMetered = false },
            onConfirm = { mobile -> askMetered = false; enqueueCurrent(mobile) },
        )
    }
}

/** Chip under the title (32dp visible, 48dp touch). [onClick] null = just a status. */
@Composable
private fun WatchChip(icon: ImageVector, label: String, tint: Color = text, onClick: (() -> Unit)?) {
    Box(
        Modifier.heightIn(min = 48.dp).let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(surface3).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, Modifier.size(15.dp), tint = tint)
            Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Episode row: 136dp 16:9 picture + name + watched state (+ "downloaded"); the current one is highlighted. */
@Composable
private fun EpisodeRow(
    ep: Int,
    episode: Episode?,
    ui: UiState,
    current: Boolean,
    watched: Boolean,
    downloaded: Boolean,
    thumb: ThumbSpec,
    narrow: Boolean,
    onClick: () -> Unit,
) {
    val name = episode?.label?.takeIf { it.isNotBlank() } ?: "ตอน $ep"
    Row(
        Modifier.fillMaxWidth().background(if (current) accentSoft else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = "เล่นตอนนี้", onClick = onClick)
            .padding(start = 14.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(if (narrow) 112.dp else 136.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) {
            VideoThumb(thumb, Modifier.fillMaxSize())
            if (current && ui.durSec > 0) {
                Text(
                    formatTime(ui.durSec), color = text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 5.dp, vertical = 1.dp),
                )
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.28f))) {
                    Box(Modifier.fillMaxWidth(fraction(ui.posSec, ui.durSec)).fillMaxSize().background(accent))
                }
            }
        }
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            Text(name, color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                episodeRowStatus(current, watched), color = if (current) accent else text3, fontSize = 11.5.sp,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(top = 3.dp),
            )
            if (downloaded) {
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(12.dp), tint = ok)
                    Text("โหลดไว้แล้ว", color = ok, fontSize = 11.5.sp)
                }
            }
        }
    }
}
