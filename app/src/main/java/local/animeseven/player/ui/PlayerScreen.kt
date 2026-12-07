package local.animeseven.player.ui

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.SideEffect
import android.view.KeyEvent
import local.animeseven.tv.seekStep
import local.animeseven.tv.requestWhenReady
import local.animeseven.tv.remoteBack
import local.animeseven.tv.remoteAction
import local.animeseven.tv.RemoteBack
import local.animeseven.tv.RemoteAction
import local.animeseven.tv.isTv
import local.animeseven.container
import local.animeseven.sync.SyncPill
import local.animeseven.sync.rememberSyncPillMode
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.launch
import local.animeseven.ui.theme.Motion
import local.animeseven.ui.theme.rememberReducedMotion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import local.animeseven.ui.components.AppSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import local.animeseven.player.YouTubePlayer
import local.animeseven.ui.theme.accent
import kotlin.math.abs
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.ed
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.errSoft
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.lineStrong
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.op
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import kotlin.math.ceil

internal val Chrome = Color.Black.copy(alpha = 0.55f)
private val LoadingBg = Color(0xFF050506)

@Composable
fun PlayerScreen(
    vm: PlayerViewModel,
    multiWindow: () -> Boolean,
    onBack: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onFullscreen: () -> Unit,
    onOpenSeries: () -> Unit,
    onConnectSync: () -> Unit,
    fullscreenForced: Boolean = false,
    /** TV only: takes the handler that gets the remote's keys first. */
    onRemote: (((KeyEvent) -> Boolean) -> Unit)? = null,
) {
    val ui by vm.ui.collectAsState()
    val ad by vm.adShowing.collectAsState()
    val cfg = LocalConfiguration.current // changes on rotation and split-screen enter/leave/resize (Activity is not recreated)
    val multi = multiWindow()
    val layout = if (multi) playerLayoutFor(cfg.screenWidthDp, cfg.screenHeightDp) else PlayerLayout.Overlay
    val panel = layout == PlayerLayout.Panel
    // portrait / unfolded window, not split screen and not forced to full screen: video + info + episode list
    val watchLayout = watchLayoutFor(cfg.screenWidthDp, cfg.screenHeightDp, multi, fullscreenForced)
    val watch = watchLayout != WatchLayout.Full

    var overlay by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var touch by remember { mutableIntStateOf(0) }
    var showEpisodes by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf<Flash?>(null) }
    val reduced = rememberReducedMotion()
    val slidePx = with(LocalDensity.current) { 24.dp.roundToPx() }
    var rateMenu by remember { mutableStateOf(false) }
    var audioMenu by remember { mutableStateOf(false) }
    var qualityMenu by remember { mutableStateOf(false) }

    // locked: back only reveals the unlock button instead of leaving the player
    BackHandler(enabled = locked) { overlay = true; touch++ }

    // TV remote: arrows seek and OK plays / pauses until Up moves into the control bar ([inBar])
    var inBar by remember { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Double?>(null) }
    val barFocus = remember { FocusRequester() }
    if (onRemote != null) {
        val focus = LocalFocusManager.current
        val offered = ui.upNext != null || ui.pill?.action != null
        LaunchedEffect(overlay, offered) { if (!overlay || offered) inBar = false }
        LaunchedEffect(inBar) { if (inBar) barFocus.requestWhenReady() else focus.clearFocus(true) }
        // holding an arrow only moves the bar; the player jumps once, when the key rests
        LaunchedEffect(scrub) {
            scrub?.let {
                delay(400)
                vm.seekTo(it)
                scrub = null
            }
        }
        LaunchedEffect(ui.ep) { scrub = null }
        // the ad is YouTube's own page: its "skip" button gets the remote; otherwise the page would show a focus box of its own
        LaunchedEffect(ad, ui.phase) {
            (vm.player as? YouTubePlayer)?.webView?.let {
                it.isFocusable = ad
                if (ad) it.requestFocus()
            }
        }
        val back = if (ui.phase == Phase.Ready && !ad) remoteBack(overlay, ui.upNext != null, ui.pill?.action) else null
        BackHandler(enabled = back != null) {
            when (back) {
                RemoteBack.CancelUpNext -> vm.cancelUpNext()
                RemoteBack.KeepIntro -> ui.pill?.let(vm::onPillAction)
                RemoteBack.HideBar -> overlay = false
                null -> Unit
            }
        }
        SideEffect {
            onRemote { e ->
                val now = vm.ui.value
                val pill = now.pill?.takeIf { it.action != null }
                touch++
                val action = if (now.phase != Phase.Ready || ad) null else remoteAction(e.keyCode, inBar, now.upNext != null, pill?.action)
                when (action) {
                    null -> Unit
                    RemoteAction.SeekBack, RemoteAction.SeekForward -> {
                        val step = seekStep(e.repeatCount) * if (action == RemoteAction.SeekForward) 1 else -1
                        if (now.durSec > 0 && step != 0) scrub = ((scrub ?: now.posSec) + step).coerceIn(0.0, now.durSec)
                        overlay = true
                    }
                    else -> if (e.repeatCount == 0) when (action) {
                        RemoteAction.PlayNext -> vm.playUpNextNow()
                        RemoteAction.SkipIntro -> { overlay = false; pill?.let(vm::skipIntroFromPill) }
                        RemoteAction.OpenBar -> { overlay = true; inBar = true }
                        RemoteAction.OpenEpisodes -> showEpisodes = true
                        else -> { overlay = now.playing; vm.togglePlay() }
                    }
                }
                action != null
            }
        }
    }

    // auto-hide 2 s after the last touch while playing; stay visible while paused
    LaunchedEffect(overlay, ui.playing, touch, locked, inBar, rateMenu, audioMenu, qualityMenu) {
        if (overlay && ui.playing && !rateMenu && !audioMenu && !qualityMenu) {
            delay(if (inBar) 6000 else 2000)
            overlay = false
        }
    }
    // a different episode (picked, next / previous, auto-next): the controls get out of the way at once
    var lastEp by remember { mutableIntStateOf(ui.ep) }
    LaunchedEffect(ui.ep) {
        if (ui.ep != lastEp) {
            if (lastEp != 0) overlay = false
            lastEp = ui.ep
        }
    }
    // double-tap seek feedback stays up 650 ms after the last tap
    LaunchedEffect(flash?.id) {
        if (flash != null) {
            delay(650)
            flash = null
        }
    }
    val hideControls = { overlay = false }
    val syncAlert = LocalContext.current.container.syncAlert
    val syncPill = rememberSyncPillMode(syncAlert)

    val video: @Composable BoxScope.() -> Unit = {
        val yt = vm.player as? YouTubePlayer
        if (yt != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                // one WebView lives as long as the player; a layout switch just re-parents it
                factory = { yt.webView.also { w -> (w.parent as? ViewGroup)?.removeView(w); w.keepScreenOn = true } },
            )
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        keepScreenOn = true
                        player = vm.player
                    }
                },
                // layout switch builds a new PlayerView; detach the old one (clears only its own surface)
                onRelease = { it.player = null },
            )
        }

        // YouTube ad: no overlay may cover the WebView, the user taps YouTube's own "skip ad"
        if (ad) AdOverlay(onBack) else when (ui.phase) {
            Phase.Loading -> LoadingState(ui, onBack, compact = watch)
            Phase.Error -> ErrorState(ui, onBack, onRetry = vm::retry, onWeb = { onOpenWeb(ui.pageUrl) }, compact = watch)
            Phase.Ready -> {
                // gesture layer
                Box(
                    Modifier.fillMaxSize().pointerInput(locked) {
                        detectTapGestures(
                            onTap = {
                                overlay = !overlay
                                touch++
                            },
                            onDoubleTap = { o ->
                                if (locked) return@detectTapGestures
                                val third = o.x / size.width
                                when {
                                    third < 1f / 3f -> { vm.seekBy(-10.0); flash = nextFlash(flash, false) }
                                    third > 2f / 3f -> { vm.seekBy(10.0); flash = nextFlash(flash, true) }
                                    else -> vm.togglePlay()
                                }
                            },
                        )
                    },
                )

                if (ui.buffering) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.Center).size(48.dp),
                        color = Color.White, strokeWidth = 3.dp,
                    )
                }

                flash?.let { SeekFlash(it, reduced) }

                // thin progress line when overlay hidden
                if (!watch && (panel || !(overlay && !locked))) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                            .background(Color.White.copy(alpha = 0.15f)),
                    ) {
                        Box(
                            Modifier.fillMaxWidth(fraction(ui.posSec, ui.durSec)).fillMaxHeight().background(accent),
                        )
                    }
                }

                AnimatedVisibility(
                    visible = overlay && !locked && !panel && !watch,
                    enter = fadeIn(tween(200, easing = Motion.Enter)),
                    exit = fadeOut(tween(Motion.Fast, easing = Motion.Exit)),
                ) {
                    Controls(
                        ui = ui, vm = vm, onBack = onBack,
                        compact = layout == PlayerLayout.OverlayCompact,
                        onLock = { locked = true; overlay = true; touch++ },
                        onEpisodes = { showEpisodes = true },
                        rateMenu = rateMenu,
                        onRateMenu = { rateMenu = it },
                        audioMenu = audioMenu,
                        onAudioMenu = { audioMenu = it },
                        qualityMenu = qualityMenu,
                        onQualityMenu = { qualityMenu = it },
                        onTouch = { touch++ },
                        onHide = hideControls,
                        tvFocus = barFocus.takeIf { onRemote != null },
                        scrub = scrub,
                    )
                }

                if (watch) {
                    WatchOverlay(
                        ui = ui, vm = vm, visible = overlay,
                        onBack = onBack, onFullscreen = onFullscreen,
                        rateMenu = rateMenu, onRateMenu = { rateMenu = it },
                        qualityMenu = qualityMenu, onQualityMenu = { qualityMenu = it },
                        onTouch = { touch++ },
                        onHide = hideControls,
                    )
                }

                if (locked) {
                    AnimatedVisibility(
                        visible = overlay,
                        modifier = Modifier.align(Alignment.CenterStart),
                        enter = fadeIn(tween(200, easing = Motion.Enter)), exit = fadeOut(tween(Motion.Fast, easing = Motion.Exit)),
                    ) {
                        Box(
                            Modifier.padding(safeInsets(start = 16.dp)).size(56.dp).clip(CircleShape)
                                .background(Chrome).border(1.dp, lineStrong, CircleShape)
                                .clickable { locked = false; touch++ },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.LockOpen, "ปลดล็อก", tint = text, modifier = Modifier.size(26.dp)) }
                    }
                }

                // slide in from the right + fade 250 ms; the last message stays drawn while it fades out
                var shownPill by remember { mutableStateOf<Pill?>(null) }
                ui.pill?.let { shownPill = it }
                AnimatedVisibility(
                    visible = ui.pill != null,
                    modifier = Modifier.align(Alignment.TopCenter),
                    enter = fadeIn(tween(Motion.Medium, easing = Motion.Enter)) +
                        slideInHorizontally(tween(Motion.Medium, easing = Motion.Enter)) { if (reduced) 0 else slidePx },
                    exit = fadeOut(tween(Motion.Fast, easing = Motion.Exit)),
                ) {
                    shownPill?.let { p ->
                        SkipPill(
                            p, Modifier,
                            onAction = {
                                if (p.action == PillAction.SkipIntro) overlay = false
                                vm.onPillAction(p)
                            },
                            onSkipNow = {
                                overlay = false
                                vm.skipIntroFromPill(p)
                            },
                            compact = watch,
                        )
                    }
                }

                // sync does not work: bottom left, clear of the skip pill, the up-next card and the control bar
                val smallVideo = watch || layout != PlayerLayout.Overlay
                val bar = overlay && !locked && !panel
                if (!(smallVideo && ui.upNext != null)) {
                    SyncPill(
                        syncAlert, syncPill,
                        Modifier.align(Alignment.BottomStart).padding(
                            if (smallVideo) PaddingValues(start = 10.dp, end = 10.dp, bottom = if (bar) 60.dp else 12.dp)
                            else safeInsets(start = 20.dp, bottom = if (bar) 124.dp else 76.dp),
                        ),
                        interactive = onRemote == null && !locked,
                        small = smallVideo && bar,
                        onConnect = onConnectSync,
                    )
                }

                var shownUpNext by remember { mutableStateOf<UpNext?>(null) }
                ui.upNext?.let { shownUpNext = it }
                AnimatedVisibility(
                    visible = ui.upNext != null,
                    modifier = Modifier.align(Alignment.BottomEnd),
                    enter = fadeIn(tween(Motion.Medium, easing = Motion.Enter)) +
                        slideInHorizontally(tween(Motion.Medium, easing = Motion.Enter)) { if (reduced) 0 else slidePx },
                    exit = fadeOut(tween(Motion.Fast, easing = Motion.Exit)),
                ) {
                    shownUpNext?.let { u ->
                        UpNextCard(
                            u, Modifier,
                            onCredits = vm::cancelUpNext, onPlayNow = vm::playUpNextNow, compact = watch,
                        )
                    }
                }

                if (showEpisodes && !panel && !watch) {
                    EpisodeSheet(
                        ui = ui,
                        onDismiss = { showEpisodes = false },
                        onPick = { showEpisodes = false; vm.switchTo(it) },
                    )
                }
            }
        }
    }

    if (panel) {
        // split screen, tall window: video on top (16:9), always-visible controls panel below
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) { video() }
            if (ui.phase == Phase.Ready) {
                ControlsPanel(
                    ui, vm, rateMenu, { rateMenu = it }, audioMenu, { audioMenu = it }, qualityMenu, { qualityMenu = it },
                    Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    } else if (watch) {
        WatchPage(ui, vm, onOpenSeries, wide = watchLayout == WatchLayout.Wide, video = video)
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black)) { video() }
    }
}

@Composable
internal fun safeInsets(
    start: androidx.compose.ui.unit.Dp = 0.dp,
    top: androidx.compose.ui.unit.Dp = 0.dp,
    end: androidx.compose.ui.unit.Dp = 0.dp,
    bottom: androidx.compose.ui.unit.Dp = 0.dp,
): PaddingValues {
    val sd = WindowInsets.safeDrawing.asPaddingValues()
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    return PaddingValues(
        start = sd.calculateStartPadding(dir) + start,
        top = sd.calculateTopPadding() + top,
        end = sd.calculateEndPadding(dir) + end,
        bottom = sd.calculateBottomPadding() + bottom,
    )
}

// ------------------------------------------------------------------ controls overlay (3a)

internal fun epName(ui: UiState) = ui.epLabel.ifBlank { "ตอนที่ ${ui.ep}" }

@Composable
private fun SourceChip(label: String) {
    Text(
        label, color = text2, fontSize = 11.sp, maxLines = 1,
        modifier = Modifier.padding(end = 4.dp).clip(RoundedCornerShape(10.dp)).background(Chrome)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** Mockup 9b: only a back button and a pill; everything else is YouTube's own UI. */
@Composable
private fun AdOverlay(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(safeInsets(start = 8.dp, top = 4.dp, end = 8.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!LocalContext.current.isTv) IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "กลับ", onClick = onBack)
            Spacer(Modifier.weight(1f))
            Text(
                "โฆษณาของ YouTube", color = text, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Chrome).padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.size(48.dp))
        }
    }
}

/** Double-tap seek feedback: [seconds] = what the repeated taps add up to (10, 20, 30...), [id] changes on every tap. */
private data class Flash(val forward: Boolean, val seconds: Int, val id: Long)

private fun nextFlash(prev: Flash?, forward: Boolean) =
    Flash(forward, if (prev != null && prev.forward == forward) prev.seconds + 10 else 10, System.nanoTime())

/** Rounded only on the inner side (half ellipse), like YouTube's double-tap highlight. */
private fun sideShape(forward: Boolean) = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val bounds = Rect(0f, 0f, w, h)
    if (forward) {
        // flat on the right edge of the screen, curved on the left
        moveTo(w, 0f); lineTo(w / 2, 0f)
        arcTo(bounds, 270f, -90f, false); arcTo(bounds, 180f, -90f, false)
        lineTo(w, h); close()
    } else {
        moveTo(0f, 0f); lineTo(w / 2, 0f)
        arcTo(bounds, 270f, 90f, false); arcTo(bounds, 0f, 90f, false)
        lineTo(0f, h); close()
    }
}

@Composable
private fun Controls(
    ui: UiState,
    vm: PlayerViewModel,
    onBack: () -> Unit,
    compact: Boolean,
    onLock: () -> Unit,
    onEpisodes: () -> Unit,
    rateMenu: Boolean,
    onRateMenu: (Boolean) -> Unit,
    audioMenu: Boolean,
    onAudioMenu: (Boolean) -> Unit,
    qualityMenu: Boolean,
    onQualityMenu: (Boolean) -> Unit,
    onTouch: () -> Unit,
    onHide: () -> Unit,
    /** TV: focus target of the play button; the touch-only buttons (back, lock) are left out. */
    tvFocus: FocusRequester? = null,
    /** TV: position being picked with the arrow keys. */
    scrub: Double? = null,
) {
    val tv = tvFocus != null
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(110.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))),
        )

        // top bar
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(safeInsets(start = 8.dp, top = 4.dp, end = 8.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!tv) IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "กลับ", onClick = onBack)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    "${ui.seriesTitle} · ${epName(ui)}",
                    color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (ui.subtitle.isNotBlank()) {
                    Text(ui.subtitle, color = text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (vm.isYoutube) SourceChip("เล่นผ่าน YouTube") else if (vm.isFairy) SourceChip("FairyAnime")
            QualityButton(ui, vm, qualityMenu, onQualityMenu, onTouch)
            AudioButton(ui, vm, audioMenu, onAudioMenu, onTouch)
            RateButton(ui, vm, rateMenu, onRateMenu, onTouch)
            if (!tv) IconBtn(Icons.Rounded.Lock, "ล็อกจอ", onClick = onLock)
            IconBtn(Icons.Rounded.VideoLibrary, "รายการตอน", onClick = { onEpisodes(); onTouch() })
        }

        // centre
        Row(
            Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val side = if (compact) 44.dp else 52.dp
            IconBtn(Icons.Rounded.SkipPrevious, "ตอนก่อน", size = side, enabled = ui.prevEp != null,
                onClick = { vm.prev() })
            if (!compact) IconBtn(Icons.Rounded.Replay10, "ย้อน 10 วิ", size = side, onClick = { vm.seekBy(-10.0); onTouch() })
            Box(
                (if (tvFocus != null) Modifier.focusRequester(tvFocus) else Modifier).size(if (compact) 60.dp else 72.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                    .clickable {
                        val resuming = !ui.playing
                        vm.togglePlay()
                        // resuming from pause: controls leave at once; pausing keeps them up
                        if (resuming) onHide() else onTouch()
                    },
                contentAlignment = Alignment.Center,
            ) {
                PlayPauseIcon(ui.playing, 40.dp)
            }
            if (!compact) IconBtn(Icons.Rounded.Forward10, "ข้าม 10 วิ", size = side, onClick = { vm.seekBy(10.0); onTouch() })
            IconBtn(Icons.Rounded.SkipNext, "ตอนถัดไป", size = side, enabled = ui.nextEp != null,
                onClick = { vm.next() })
        }

        // bottom
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(safeInsets(start = 20.dp, end = 20.dp, bottom = 6.dp)),
        ) {
            val shownPos = dragFrac?.let { it * ui.durSec } ?: scrub ?: ui.posSec
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(shownPos), color = text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(formatRemaining(shownPos, ui.durSec), color = text2, fontSize = 12.sp)
            }
            SeekBar(
                pos = ui.posSec, dur = ui.durSec, buffered = ui.bufferedSec,
                segments = seekSegments(ui.durSec, ui.introEnd, ui.outroSkip, ui.introStart),
                dragFrac = dragFrac ?: scrub?.let { fraction(it, ui.durSec) },
                onDrag = { dragFrac = it; onTouch() },
                onSeek = { vm.seekTo(it); dragFrac = null; onTouch() },
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(Modifier.weight(1f))
                Pillbtn("ตอนถัดไป", Icons.Rounded.SkipNext, enabled = ui.nextEp != null, onClick = { vm.next() })
            }
        }
    }
}

@Composable
internal fun RateButton(ui: UiState, vm: PlayerViewModel, rateMenu: Boolean, onRateMenu: (Boolean) -> Unit, onTouch: () -> Unit) {
    Box {
        Pillbtn(formatRate(ui.rate), Icons.Rounded.Speed, onClick = { onRateMenu(true); onTouch() })
        DropdownMenu(rateMenu, { onRateMenu(false); onTouch() }, containerColor = surface3) {
            RateMenuItems(ui, vm) { onRateMenu(false); onTouch() }
        }
    }
}

/** Speed choices; [onDone] runs after one is picked. */
@Composable
internal fun RateMenuItems(ui: UiState, vm: PlayerViewModel, onDone: () -> Unit) {
    PLAYBACK_RATES.forEach { r ->
        val sel = abs(r - ui.rate) < 0.01f
        DropdownMenuItem(
            text = { Text(formatRate(r), color = if (sel) accent else text, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal) },
            onClick = { vm.setRate(r); onDone() },
        )
    }
}

/** Audio choices; [onDone] runs after one is picked. */
@Composable
internal fun AudioMenuItems(ui: UiState, vm: PlayerViewModel, onDone: () -> Unit) {
    ui.audioTracks.forEachIndexed { i, a ->
        DropdownMenuItem(
            text = { Text(a.label, color = if (a.selected) accent else text, fontWeight = if (a.selected) FontWeight.SemiBold else FontWeight.Normal) },
            onClick = { vm.setAudio(i); onDone() },
        )
    }
}

/** Video quality choice ("1080p" / "อัตโนมัติ · 360p"); only shown when the stream has more than one video rendition. */
@Composable
internal fun QualityButton(ui: UiState, vm: PlayerViewModel, open: Boolean, onOpen: (Boolean) -> Unit, onTouch: () -> Unit) {
    if (vm.isYoutube || !hasQualityChoice(ui.videoHeights)) return
    val cur = currentHeightOf(ui.videoHeight, ui.quality, ui.videoHeights)
    Box {
        Pillbtn(qualityPillLabel(ui.quality, ui.videoHeights, cur), Icons.Rounded.Hd, onClick = { onOpen(true); onTouch() })
        DropdownMenu(open, { onOpen(false); onTouch() }, containerColor = surface3) {
            qualityMenuItems(ui.videoHeights, ui.quality, cur).forEach { q ->
                DropdownMenuItem(
                    text = {
                        Text(
                            q.label, color = if (q.selected) accent else text,
                            fontWeight = if (q.selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = if (q.hint.isEmpty()) null else {
                        { Text(q.hint, color = text2, fontSize = 12.sp) }
                    },
                    onClick = { vm.setQuality(q.choice); onOpen(false); onTouch() },
                )
            }
        }
    }
}

/** 123-hdr dub / sub rows: the playing one in accent with a check; the sub row notes that its subtitles are burned in. */
@Composable
internal fun HdrServerMenuItems(ui: UiState, vm: PlayerViewModel, onDone: () -> Unit) {
    ui.hdrServers.forEach { label ->
        val sel = label == ui.langLabel
        DropdownMenuItem(
            text = {
                Column {
                    Text(label, color = if (sel) accent else text, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                    if (label.contains("ซับ")) Text("เสียงอังกฤษ ซับฝังในภาพ", color = text2, fontSize = 12.sp)
                }
            },
            trailingIcon = if (sel) { { Icon(Icons.Rounded.Check, null, tint = accent) } } else null,
            onClick = { vm.setHdrServer(label); onDone() },
        )
    }
}

/** Audio language choice ("เสียง: ไทย"); only shown when the stream has more than one audio rendition. 123-hdr: the dub / sub switch. */
@Composable
private fun AudioButton(ui: UiState, vm: PlayerViewModel, open: Boolean, onOpen: (Boolean) -> Unit, onTouch: () -> Unit) {
    if (ui.hdrServers.size >= 2) {
        Box {
            Pillbtn(ui.langLabel.ifBlank { ui.hdrServers.first() }, Icons.Rounded.Audiotrack, onClick = { onOpen(true); onTouch() })
            DropdownMenu(open, { onOpen(false); onTouch() }, containerColor = surface3) {
                HdrServerMenuItems(ui, vm) { onOpen(false); onTouch() }
            }
        }
        return
    }
    if (ui.audioTracks.size < 2) return
    val cur = ui.audioTracks.firstOrNull { it.selected }
    Box {
        Pillbtn(
            "เสียง: " + (cur?.let { audioShortName(it.language, it.label) } ?: "-"),
            Icons.Rounded.Audiotrack, onClick = { onOpen(true); onTouch() },
        )
        DropdownMenu(open, { onOpen(false); onTouch() }, containerColor = surface3) {
            AudioMenuItems(ui, vm) { onOpen(false); onTouch() }
        }
    }
}

/** Split-screen panel (7a/7b): title, seek, transport, then (if tall enough) chips, up-next row and episode grid. */
@Composable
private fun ControlsPanel(
    ui: UiState, vm: PlayerViewModel, rateMenu: Boolean, onRateMenu: (Boolean) -> Unit,
    audioMenu: Boolean, onAudioMenu: (Boolean) -> Unit,
    qualityMenu: Boolean, onQualityMenu: (Boolean) -> Unit, modifier: Modifier,
) {
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val shownPos = dragFrac?.let { it * ui.durSec } ?: ui.posSec
    val noop = {}
    BoxWithConstraints(modifier.background(surface2)) {
        val roomy = maxHeight >= 300.dp // below this only title / seek / transport fit
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${ui.seriesTitle} · ${epName(ui)}", color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatTime(shownPos)} / ${formatTime(ui.durSec)}", color = text2, fontSize = 12.sp, maxLines = 1)
                        }
                        QualityButton(ui, vm, qualityMenu, onQualityMenu, noop)
                        AudioButton(ui, vm, audioMenu, onAudioMenu, noop)
                        RateButton(ui, vm, rateMenu, onRateMenu, noop)
                    }
                    SeekBar(
                        pos = ui.posSec, dur = ui.durSec, buffered = ui.bufferedSec,
                        segments = seekSegments(ui.durSec, ui.introEnd, ui.outroSkip, ui.introStart),
                        dragFrac = dragFrac,
                        onDrag = { dragFrac = it },
                        onSeek = { vm.seekTo(it); dragFrac = null },
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                        IconBtn(Icons.Rounded.SkipPrevious, "ตอนก่อน", enabled = ui.prevEp != null, onClick = { vm.prev() })
                        IconBtn(Icons.Rounded.Replay10, "ย้อน 10 วิ", onClick = { vm.seekBy(-10.0) })
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(accent).clickable { vm.togglePlay() },
                            contentAlignment = Alignment.Center,
                        ) {
                            PlayPauseIcon(ui.playing, 30.dp)
                        }
                        IconBtn(Icons.Rounded.Forward10, "ข้าม 10 วิ", onClick = { vm.seekBy(10.0) })
                        IconBtn(Icons.Rounded.SkipNext, "ตอนถัดไป", enabled = ui.nextEp != null, onClick = { vm.next() })
                    }
                }
            }
            if (roomy) {
                ui.nextEp?.let { n ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(surface3)
                                .clickable { vm.next() }.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("ถัดไป", color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("ตอนที่ $n", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.SkipNext, null, tint = text2, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("ตอนทั้งหมด", color = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                gridItems(ui.episodes, key = { it.ep }) { e ->
                    val cur = e.ep == ui.ep
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (cur) accentSoft else surface3)
                            .border(1.dp, if (cur) accent else line, RoundedCornerShape(10.dp))
                            .clickable { vm.switchTo(e.ep) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${e.ep}", color = if (cur) accent else text, fontSize = 14.sp,
                            fontWeight = if (cur) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable
internal fun IconBtn(
    icon: ImageVector,
    desc: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(size).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = if (enabled) Color.White else Color.White.copy(alpha = 0.3f), modifier = Modifier.size(26.dp))
    }
}

/** Visible pill is 36dp tall inside a 48dp touch box. */
@Composable
private fun Pillbtn(
    label: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    bg: Color = Color.White.copy(alpha = 0.14f),
    fg: Color = Color.White,
    border: Color = Color.White.copy(alpha = 0.18f),
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (enabled) bg else bg.copy(alpha = 0.06f))
                .border(1.dp, if (enabled) border else Color.Transparent, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Icon(icon, null, tint = if (enabled) fg else fg.copy(alpha = 0.35f), modifier = Modifier.size(16.dp))
            Text(label, color = if (enabled) fg else fg.copy(alpha = 0.35f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ seek bar

@Composable
private fun SeekBar(
    pos: Double,
    dur: Double,
    buffered: Double,
    segments: SeekSegments,
    dragFrac: Float?,
    onDrag: (Float) -> Unit,
    onSeek: (Double) -> Unit,
) {
    val density = LocalDensity.current
    val padPx = with(density) { 10.dp.toPx() }
    val curDur by rememberUpdatedState(dur)
    val curOnDrag by rememberUpdatedState(onDrag)
    val curOnSeek by rememberUpdatedState(onSeek)
    var lastFrac by remember { mutableStateOf(0f) }
    // while dragging: rail 3 -> 5dp and a 16dp thumb grows in (150 ms)
    val dragging = dragFrac != null
    val railDp = animateDpAsState(if (dragging) 5.dp else 3.dp, tween(Motion.Fast, easing = Motion.Enter), label = "rail")
    val thumbDp = animateDpAsState(if (dragging) 16.dp else 0.dp, tween(Motion.Fast, easing = Motion.Enter), label = "thumb")

    Box(
        Modifier.fillMaxWidth().height(48.dp)
            .pointerInput(Unit) {
                fun fracAt(x: Float): Float {
                    val w = (size.width - 2 * padPx).coerceAtLeast(1f)
                    return ((x - padPx) / w).coerceIn(0f, 1f)
                }
                detectTapGestures(onTap = { o -> if (curDur > 0) curOnSeek(fracAt(o.x) * curDur) })
            }
            .pointerInput(Unit) {
                fun fracAt(x: Float): Float {
                    val w = (size.width - 2 * padPx).coerceAtLeast(1f)
                    return ((x - padPx) / w).coerceIn(0f, 1f)
                }
                detectHorizontalDragGestures(
                    onDragStart = { o -> lastFrac = fracAt(o.x); curOnDrag(lastFrac) },
                    onDragEnd = { if (curDur > 0) curOnSeek(lastFrac * curDur) },
                    onDragCancel = { if (curDur > 0) curOnSeek(lastFrac * curDur) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        lastFrac = fracAt(change.position.x)
                        curOnDrag(lastFrac)
                    },
                )
            },
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val w = size.width - 2 * padPx
            val cy = size.height / 2f - 4.dp.toPx()
            val railH = railDp.value.toPx()
            val r = railH / 2
            fun x(f: Float) = padPx + w * f
            // rail
            drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(padPx, cy - r), Size(w, railH), androidx.compose.ui.geometry.CornerRadius(r))
            // buffered
            val bf = fraction(buffered, dur)
            if (bf > 0f) drawRoundRect(Color.White.copy(alpha = 0.4f), Offset(padPx, cy - r), Size(w * bf, railH), androidx.compose.ui.geometry.CornerRadius(r))
            // progress
            val pf = dragFrac ?: fraction(pos, dur)
            drawRoundRect(accent, Offset(padPx, cy - r), Size(w * pf, railH), androidx.compose.ui.geometry.CornerRadius(r))
            // OP / ED segments under the line
            val segY = cy + r + 5.dp.toPx()
            val segH = 3.dp.toPx()
            segments.op?.let {
                drawRoundRect(op, Offset(x(it.start), segY), Size(w * (it.end - it.start), segH), androidx.compose.ui.geometry.CornerRadius(segH / 2))
            }
            segments.ed?.let {
                drawRoundRect(ed, Offset(x(it.start), segY), Size(w * (it.end - it.start), segH), androidx.compose.ui.geometry.CornerRadius(segH / 2))
            }
            // thumb
            val tr = thumbDp.value.toPx() / 2f
            if (tr > 0.5f) drawCircle(accent, tr, Offset(x(pf), cy))
        }
    }
}

// ------------------------------------------------------------------ pills / flash / up-next

@Composable
private fun BoxScope.SeekFlash(f: Flash, reduced: Boolean) {
    val bg = remember { Animatable(0f) }
    val arrows = remember { List(3) { Animatable(0.25f) } }
    LaunchedEffect(f.id) {
        // highlight fades in fast, holds, fades out (650 ms in all); chevrons light up one after another, 90 ms apart
        arrows.forEachIndexed { i, a ->
            launch {
                if (!reduced) kotlinx.coroutines.delay(i * 90L)
                a.animateTo(1f, tween(100, easing = LinearEasing))
                a.animateTo(0.25f, tween(250, easing = LinearEasing))
            }
        }
        bg.animateTo(1f, tween(100, easing = Motion.Enter))
        delay(350)
        bg.animateTo(0f, tween(200, easing = Motion.Exit))
    }
    Box(
        Modifier.align(if (f.forward) Alignment.CenterEnd else Alignment.CenterStart)
            .fillMaxHeight().fillMaxWidth(0.46f)
            .graphicsLayer { alpha = bg.value }
            .clip(sideShape(f.forward)).background(Color.White.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                repeat(3) { i ->
                    val k = if (f.forward) i else 2 - i
                    Icon(
                        if (f.forward) Icons.Rounded.ChevronRight else Icons.Rounded.ChevronLeft, null, tint = Color.White,
                        modifier = Modifier.size(20.dp).graphicsLayer { alpha = arrows[k].value },
                    )
                }
            }
            Text("${f.seconds} วินาที", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Centre play / pause icon: the old one shrinks, turns and fades out while the new one grows in (150 ms). */
@Composable
internal fun PlayPauseIcon(playing: Boolean, size: androidx.compose.ui.unit.Dp) {
    AnimatedContent(
        targetState = playing,
        transitionSpec = {
            (fadeIn(tween(Motion.Fast, easing = Motion.Enter)) + scaleIn(tween(Motion.Fast, easing = Motion.Enter), initialScale = 0.5f)) togetherWith
                (fadeOut(tween(Motion.Fast, easing = Motion.Exit)) + scaleOut(tween(Motion.Fast, easing = Motion.Exit), targetScale = 0.5f))
        },
        label = "playPause",
    ) { isPlaying ->
        val turn by transition.animateFloat(transitionSpec = { tween(Motion.Fast, easing = Motion.Enter) }, label = "turn") { st ->
            when (st) {
                EnterExitState.PreEnter -> -90f
                EnterExitState.Visible -> 0f
                EnterExitState.PostExit -> 90f
            }
        }
        Icon(
            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (isPlaying) "หยุด" else "เล่น", tint = Color.White,
            modifier = Modifier.size(size).graphicsLayer { rotationZ = turn },
        )
    }
}

@Composable
private fun SkipPill(p: Pill, modifier: Modifier, onAction: () -> Unit, onSkipNow: () -> Unit = {}, compact: Boolean = false) {
    // the skip-OP countdown fills the pill left to right over its 5 s (linear), instead of only the number dropping
    val fill = remember(p.id) { Animatable(0f) }
    val counting = p.action == PillAction.KeepIntro
    LaunchedEffect(p.id, counting) {
        if (counting) fill.animateTo(1f, tween(PlayerViewModel.INTRO_COUNTDOWN_S * 1000, easing = LinearEasing))
    }
    Row(
        modifier.padding(safeInsets(top = if (compact) 6.dp else 14.dp)).clip(RoundedCornerShape(28.dp))
            .background(Color(0xE60C0C0D))
            .drawBehind { if (counting) drawRect(Color.White.copy(alpha = 0.16f), size = Size(size.width * fill.value, size.height)) }
            .border(1.dp, lineStrong, RoundedCornerShape(28.dp))
            .padding(start = 16.dp, end = if (p.action != null) 6.dp else 16.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.ContentCut, null, tint = op, modifier = Modifier.size(18.dp))
        Text(p.text, color = text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (p.action != null) {
            Row(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onAction)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { TvKey(if (counting) "Back" else "OK"); Text(p.actionLabel.orEmpty(), color = if (counting) text3 else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
        // OP countdown: "ข้ามเลย" skips right away (white button, 36dp inside a 48dp touch box)
        if (counting) {
            Box(Modifier.heightIn(min = 48.dp).clickable(onClick = onSkipNow), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TvKey("OK", Color.Black)
                    Text("ข้ามเลย", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Rounded.SkipNext, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun UpNextCard(u: UpNext, modifier: Modifier, onCredits: () -> Unit, onPlayNow: () -> Unit, compact: Boolean = false) {
    val secs = ceil((1f - u.progress) * (PlayerViewModel.UP_NEXT_MS / 1000f)).toInt().coerceAtLeast(1)
    val manual = u.manual
    Row(
        modifier.padding(safeInsets(end = if (compact) 10.dp else 20.dp, bottom = if (compact) 10.dp else 28.dp)).widthIn(max = 380.dp)
            .clip(RoundedCornerShape(16.dp)).background(Color(0xF00C0C0D))
            .border(1.dp, lineStrong, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!manual) Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val sw = 3.dp.toPx()
                val inset = sw / 2
                val s = Size(size.width - sw, size.height - sw)
                drawArc(Color.White.copy(alpha = 0.25f), 0f, 360f, false, Offset(inset, inset), s, style = Stroke(sw))
                drawArc(Color.White, -90f, 360f * (1f - u.progress), false, Offset(inset, inset), s,
                    style = Stroke(sw, cap = StrokeCap.Round))
            }
            Text("$secs", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text(if (manual) "ถึงช่วง ED แล้ว" else "ตอนถัดไปใน $secs วิ", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("ตอนที่ ${u.ep}", color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (!compact) Text("ข้าม ED + ตัวอย่างตอนหน้า", color = text3, fontSize = 12.sp)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BtnLabel(if (manual) "ดูต่อ" else "ดูเครดิต", null, filled = false, tvKey = "Back", onClick = onCredits)
                BtnLabel(if (manual) "ตอนถัดไป" else "เล่นเลย", Icons.Rounded.PlayArrow, filled = true, fill = if (manual) null else u.progress, tvKey = "OK", onClick = onPlayNow)
            }
        }
    }
}

@Composable
private fun BtnLabel(label: String, icon: ImageVector?, filled: Boolean, fill: Float? = null, tvKey: String, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .background(if (filled) accent else surface3)
            // countdown: a light band fills the button left to right over the 10 s
            .drawBehind { if (fill != null) drawRect(Color.White.copy(alpha = 0.28f), size = Size(size.width * fill.coerceIn(0f, 1f), size.height)) }
            .border(1.dp, if (filled) accent else lineStrong, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TvKey(tvKey)
        if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** TV only: which remote key presses this button. */
@Composable
private fun TvKey(key: String, color: Color = Color.White) {
    if (!LocalContext.current.isTv) return
    Text(
        key, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(end = 6.dp).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp),
    )
}

// ------------------------------------------------------------------ episode list

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpisodeSheet(ui: UiState, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val eps = ui.episodes
    val list = rememberLazyListState()
    val tv = LocalContext.current.isTv
    val current = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        val i = eps.indexOfFirst { it.ep == ui.ep }
        if (i > 0) list.scrollToItem((i - 2).coerceAtLeast(0))
        if (tv) current.requestWhenReady()
    }
    AppSheet(onDismiss) {
        Text(
            "รายการตอน · ${ui.seriesTitle}", color = text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp), state = list) {
            items(eps, key = { it.ep }) { e ->
                val cur = e.ep == ui.ep
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (cur) Modifier.focusRequester(current) else Modifier).clickable { onPick(e.ep) }
                        .background(if (cur) accentSoft else Color.Transparent).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        e.label.ifBlank { "ตอนที่ ${e.ep}" }, color = if (cur) accent else text, fontSize = 15.sp,
                        fontWeight = if (cur) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f),
                    )
                    if (cur) Icon(Icons.Rounded.PlayArrow, "กำลังเล่น", tint = accent, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ loading (3d) / error (3e)

@Composable
private fun TopBackBar(ui: UiState, onBack: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier.fillMaxWidth().padding(safeInsets(start = 8.dp, top = 4.dp, end = 8.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!LocalContext.current.isTv) IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "กลับ", onClick = onBack)
        // on the portrait page the title is right under the video
        if (!compact) Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            if (ui.seriesTitle.isNotBlank()) {
                Text("${ui.seriesTitle} · ${epName(ui)}", color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (ui.subtitle.isNotBlank()) Text(ui.subtitle, color = text2, fontSize = 12.sp, maxLines = 1)
            } else {
                Text("ตอนที่ ${ui.ep}", color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun LoadingState(ui: UiState, onBack: () -> Unit, compact: Boolean = false) {
    Box(Modifier.fillMaxSize().background(LoadingBg).pointerInput(Unit) {}) {
        TopBackBar(ui, onBack, Modifier.align(Alignment.TopCenter), compact)
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 14.dp),
        ) {
            CircularProgressIndicator(color = accent, strokeWidth = 3.dp, modifier = Modifier.size(if (compact) 28.dp else 40.dp))
            Text("กำลังเตรียมตอนที่ ${ui.ep}…", color = text, fontSize = if (compact) 13.sp else 15.sp, fontWeight = FontWeight.SemiBold)
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 8.dp)) {
                Step("เปิดหน้าตอน", ui.loadStep, 0)
                Step("หาลิงก์วิดีโอจากตัวเล่นที่ 1", ui.loadStep, 1)
                Step(ui.startLabel.ifBlank { "เริ่มเล่น" }, ui.loadStep, 2)
            }
        }
    }
}

/** State: index < current = done, == current = in progress, > current = waiting. */
@Composable
private fun Step(label: String, current: Int, index: Int) {
    val done = current > index
    val now = current == index
    val color = when {
        done -> ok
        now -> text
        else -> text3
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            when {
                done -> Icon(Icons.Rounded.Check, null, tint = ok, modifier = Modifier.size(18.dp))
                now -> CircularProgressIndicator(color = text, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                else -> Box(Modifier.size(6.dp).clip(CircleShape).background(line))
            }
        }
        Text(label, color = color, fontSize = 13.sp)
    }
}

@Composable
private fun ErrorState(ui: UiState, onBack: () -> Unit, onRetry: () -> Unit, onWeb: () -> Unit, compact: Boolean = false) {
    Box(Modifier.fillMaxSize().background(LoadingBg).pointerInput(Unit) {}) {
        TopBackBar(ui, onBack, Modifier.align(Alignment.TopCenter), compact)
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = if (compact) 16.dp else 32.dp).padding(top = if (compact) 36.dp else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp),
        ) {
            if (compact) {
                Icon(Icons.Rounded.ErrorOutline, null, tint = err, modifier = Modifier.size(26.dp))
            } else {
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(errSoft),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.ErrorOutline, null, tint = err, modifier = Modifier.size(28.dp)) }
            }
            Text("เล่นตอนนี้ไม่ได้", color = text, fontSize = if (compact) 14.sp else 16.sp, fontWeight = FontWeight.SemiBold)
            Text(ui.errorText, color = text2, fontSize = if (compact) 12.sp else 13.sp, modifier = Modifier.widthIn(max = 420.dp),
                maxLines = if (compact) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Row(Modifier.padding(top = if (compact) 2.dp else 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val retry = remember { FocusRequester() }
                if (LocalContext.current.isTv) LaunchedEffect(Unit) { retry.requestWhenReady() }
                ErrBtn("ลองใหม่", Icons.Rounded.Refresh, filled = true, modifier = Modifier.focusRequester(retry), onClick = onRetry)
                if (!LocalContext.current.isTv) ErrBtn("เปิดในหน้าเว็บ", Icons.Rounded.Public, filled = false, onClick = onWeb)
            }
        }
    }
}

@Composable
private fun ErrBtn(label: String, icon: ImageVector, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .background(if (filled) accent else Color.Transparent)
            .border(1.dp, if (filled) accent else lineStrong, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
