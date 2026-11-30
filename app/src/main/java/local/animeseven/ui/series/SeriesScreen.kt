package local.animeseven.ui.series

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import local.animeseven.container
import local.animeseven.data.Episode
import local.animeseven.data.SeriesDetail
import local.animeseven.download.DownloadBudget
import local.animeseven.download.Downloads
import local.animeseven.download.EpState
import local.animeseven.download.EpStatus
import local.animeseven.download.PrefetchPlanner
import local.animeseven.download.SeriesRef
import local.animeseven.player.YouTubePlayer
import local.animeseven.player.ui.PlayerActivity
import local.animeseven.sync.resumeTarget
import local.animeseven.sync.skipFor
import local.animeseven.ui.components.AppButton
import local.animeseven.ui.components.AppChip
import local.animeseven.ui.components.AppProgressBar
import local.animeseven.ui.components.ButtonStyle
import local.animeseven.ui.components.InlineError
import local.animeseven.ui.components.RoundIconButton
import local.animeseven.ui.components.SkeletonBox
import local.animeseven.ui.components.Tag
import local.animeseven.ui.fmtTime
import local.animeseven.ui.splitTitle
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.bg
import local.animeseven.ui.theme.ed
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.edSoft
import local.animeseven.ui.theme.op
import local.animeseven.ui.theme.opSoft
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.util.Locale

/** Series page. [inline] = the right-hand pane of the unfolded two-pane home (mockup 5a). */
@Composable
fun SeriesPane(
    seriesId: Int,
    inline: Boolean,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Opens the downloads screen (offered when the download tray says "พื้นที่ไม่พอ"); null = not offered. */
    onOpenDownloads: (() -> Unit)? = null,
) {
    val c = LocalContext.current.container
    val vm: SeriesViewModel = viewModel(key = "series-$seriesId") { SeriesViewModel(c, seriesId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    Box(modifier.fillMaxSize().background(bg)) {
        when (val s = ui) {
            is SeriesViewModel.Ui.Ready -> SeriesContent(s.detail, inline, onBack, onOpenDownloads)
            is SeriesViewModel.Ui.Loading -> {
                Column(Modifier.fillMaxSize()) {
                    SkeletonBox(Modifier.fillMaxWidth().height(if (inline) 220.dp else 330.dp), RoundedCornerShape(0.dp))
                    SkeletonBox(Modifier.padding(20.dp).fillMaxWidth(0.6f).height(18.dp))
                    SkeletonBox(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(48.dp), RoundedCornerShape(8.dp))
                }
                if (onBack != null) BackButton(onBack, Modifier.align(Alignment.TopStart))
            }
            is SeriesViewModel.Ui.Error -> {
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), verticalArrangement = Arrangement.Center) {
                    InlineError(s.message, vm::load)
                }
                if (onBack != null) BackButton(onBack, Modifier.align(Alignment.TopStart))
            }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    RoundIconButton(
        Icons.AutoMirrored.Outlined.ArrowBack, "กลับ", onBack,
        modifier.statusBarsPadding().padding(4.dp), container = Color.Black.copy(alpha = 0.35f),
    )
}

private class EpTab(val label: String, val eps: List<Episode>)

private fun buildTabs(d: SeriesDetail): List<EpTab> {
    if (d.seasons.isNotEmpty()) return d.seasons.mapIndexed { i, se -> EpTab(se.name, d.episodes.filter { it.season == i + 1 }) }
    val eps = d.episodes

    if (eps.size <= 50) return listOf(EpTab("ทั้งหมด", eps))
    val chunks = eps.chunked(50).map { EpTab("${it.first().ep}–${it.last().ep}", it) }
    return chunks + EpTab("ล่าสุด", eps.takeLast(20))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesContent(detail: SeriesDetail, inline: Boolean, onBack: (() -> Unit)?, onOpenDownloads: (() -> Unit)?) {
    val c = LocalContext.current.container
    val ctx = LocalContext.current
    val history by c.history.history.collectAsStateWithLifecycle()
    val speed by c.prefs.playbackRate.collectAsStateWithLifecycle()
    val dlAll by c.prefetchStatus.statuses.collectAsStateWithLifecycle()
    val pendingDel by Downloads.pendingDeletes.collectAsStateWithLifecycle()
    val meteredPref by c.prefs.downloadMetered.collectAsStateWithLifecycle()
    val cacheGb by c.prefs.cacheLimitGb.collectAsStateWithLifecycle()
    val totalBytes by c.prefetchStatus.totalBytes.collectAsStateWithLifecycle()
    // an episode whose delete is waiting out the undo window already looks gone
    val dl = remember(dlAll, pendingDel) { if (pendingDel.isEmpty()) dlAll else dlAll - pendingDel }
    val slug = detail.slug
    val raw = history[slug]
    val record = raw?.takeIf { !it.deleted }
    val skip = skipFor(slug, raw)
    val rt = record?.let { resumeTarget(it) }
    val watched = remember(record) { record?.watched?.toSet().orEmpty() }
    val eps = detail.episodes
    val cols = if (inline || LocalConfiguration.current.screenWidthDp >= 600) 6 else 5
    val tabs = remember(detail) { buildTabs(detail) }
    val yt = detail.seasons.isNotEmpty()
    var sel by rememberSaveable(detail.id) { mutableIntStateOf(-1) }
    val resumeSeason = (rt?.ep ?: eps.firstOrNull()?.ep)?.let { n -> eps.firstOrNull { it.ep == n }?.season }
    val tabIdx = if (sel in tabs.indices) sel else if (yt) ((resumeSeason ?: 1) - 1).coerceIn(tabs.indices) else tabs.lastIndex
    var showSkip by remember { mutableStateOf(false) }

    // --- manual downloads -------------------------------------------------------------------
    val downloadable = !detail.youtube && slug.isNotEmpty() && eps.isNotEmpty()
    val online = rememberOnline()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selecting by remember(detail.id) { mutableStateOf(false) }
    var selected by remember(detail.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var sheetEp by remember(detail.id) { mutableStateOf<Int?>(null) }
    var askMetered by remember(detail.id) { mutableStateOf(false) }
    fun statusOf(ep: Int): EpStatus? = if (downloadable) dl[PrefetchPlanner.key(slug, ep)] else null
    val seriesDone = remember(dl, slug) {
        dl.filter { (k, v) -> v.state == EpState.Done && PrefetchPlanner.parseKey(k)?.first == slug }
    }
    var onlyDl by remember(detail.id) { mutableStateOf(!online) }
    LaunchedEffect(online) { if (!online) onlyDl = true }
    val filterOn = downloadable && onlyDl && seriesDone.isNotEmpty()
    // ticks of episodes that started downloading meanwhile drop out
    val ticks = remember(selected, dl) { DownloadSelection.prune(selected) { statusOf(it) } }
    fun exitSelect() { selecting = false; selected = emptySet() }
    BackHandler(enabled = selecting) { exitSelect() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !c.prefs.notificationAsked &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            c.prefs.notificationAsked = true
            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun startDownload(allowMetered: Boolean) {
        val chosen = eps.filter { it.ep in ticks }
        if (chosen.isEmpty()) return
        askNotificationPermission()
        Downloads.enqueue(ctx, SeriesRef(detail.id, slug, splitTitle(detail.title).first, detail.posterUrl), chosen, allowMetered)
        exitSelect()
    }
    fun epName(ep: Int): String = eps.firstOrNull { it.ep == ep }?.let { e ->
        if (detail.fairy) Regex("""\d+""").find(e.label)?.value else null
    } ?: ep.toString()

    val canPlay = slug.isNotEmpty() && eps.isNotEmpty()
    fun play(ep: Int) {
        if (slug.isNotEmpty()) ctx.startActivity(PlayerActivity.intent(ctx, slug, detail.id, ep))
    }
    /** Offline, only downloaded episodes can start. */
    fun playChecked(ep: Int) {
        if (downloadable && !online && statusOf(ep)?.state != EpState.Done) {
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar("ตอน ${epName(ep)} ยังไม่ได้โหลด · ต้องต่อเน็ตก่อน")
            }
        } else play(ep)
    }
    val resumeEp = rt?.ep ?: eps.firstOrNull()?.ep ?: 1
    val resumePos = rt?.pos ?: 0.0
    val resumeName = eps.firstOrNull { it.ep == resumeEp }?.label?.takeIf { it.isNotEmpty() } ?: "ตอน $resumeEp"
    val resumeLabel =
        if (rt != null) "ดูต่อ $resumeName" + (if (rt.pos > 0) " · ${fmtTime(rt.pos)}" else "")
        else "เริ่มดู $resumeName"

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                if (selecting) SelectBar(
                    ticks.size, onClose = ::exitSelect,
                    onAll = { selected = DownloadSelection.toggleAll(ticks, DownloadSelection.page(tabs[tabIdx].eps.map { it.ep }) { statusOf(it) }) },
                )
                else if (inline) InlineHeader(detail, resumeLabel, record?.let { progressOf(it.pos, it.dur, it.done) } ?: 0f, canPlay) { playChecked(resumeEp) }
                else BlurHeader(detail, onBack, record != null, onSkip = { showSkip = true }, onDelete = { c.history.delete(slug) })
            }
            if (selecting) {
                // select mode keeps only the bar, the quick chips, the tabs and the grid
            } else if (inline) {
                item {
                    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
                        val (en, th) = splitTitle(detail.title)
                        Text(
                            buildAnnotatedString {
                                append(en)
                                if (th.isNotEmpty()) withStyle(SpanStyle(color = text2, fontSize = 15.sp, fontWeight = FontWeight.Medium)) { append("  $th") }
                            },
                            color = text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        )
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Tags(detail) }
                    }
                }
            } else if (detail.description.isNotEmpty()) {
                item {
                    Text(
                        detail.description, color = text2, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                    )
                }
            }
            item {
                FlowRow(
                    Modifier.padding(start = if (inline) 18.dp else 20.dp, end = 20.dp, top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selecting) {
                        val all = eps.map { it.ep }
                        AppChip(
                            "5 ตอนถัดไป", container = Color.Transparent,
                            onClick = { selected = ticks + DownloadSelection.nextEpisodes(all, curEpOf(rt?.ep), 5) { statusOf(it) } },
                        )
                        AppChip(
                            "ที่ยังไม่ดูทั้งหมด", container = Color.Transparent,
                            onClick = { selected = ticks + DownloadSelection.unwatched(all, watched) { statusOf(it) } },
                        )
                        AppChip("ล้าง", container = Color.Transparent, onClick = { selected = emptySet() })
                    } else {
                    if (downloadable && seriesDone.isNotEmpty()) AppChip(
                        "เฉพาะที่โหลดไว้", icon = Icons.Filled.DownloadDone,
                        container = if (filterOn) accentSoft else surface2, content = if (filterOn) accent else text2,
                        border = if (filterOn) accent else line,
                        onClick = { onlyDl = !onlyDl },
                    )
                    AppChip(
                        if (skip.introEnd > 0) "ข้าม OP ถึง ${fmtTime(skip.introEnd)}" else "ข้าม OP: ปิด",
                        icon = Icons.Outlined.ContentCut, container = opSoft, content = op, border = null,
                        onClick = { showSkip = true },
                    )
                    AppChip(
                        if (skip.outroSkip > 0) "ED: ไปต่อ ${fmtTime(skip.outroSkip)} ก่อนจบ" else "ED: ปิด",
                        icon = Icons.Outlined.ContentCut, container = edSoft, content = Color(0xFFC4B5FD), border = null,
                        onClick = { showSkip = true },
                    )
                    AppChip(fmtSpeed(speed), icon = Icons.Outlined.Speed)
                    if (downloadable) AppChip(
                        "เลือกตอนโหลด", icon = Icons.Outlined.Download,
                        onClick = { selecting = true; selected = emptySet() },
                    )
                    }
                }
            }
            if (tabs.size > 1) {
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(start = if (inline) 18.dp else 20.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tabs.forEachIndexed { i, t ->
                            val on = i == tabIdx
                            Box(
                                Modifier.height(48.dp).clickable { sel = i },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier.height(34.dp).clip(RoundedCornerShape(17.dp))
                                        .background(if (on) text else surface2).padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        t.label,
                                        color = if (on) Color.Black else text2,
                                        fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                item { Spacer(Modifier.height(8.dp)) }
            }
            val curEp = rt?.ep
            val lastEp = eps.lastOrNull()?.ep
            val tabEps = tabs[tabIdx].eps
            if (yt && detail.seasons[tabIdx].compilation) {
                item {
                    Text(
                        "ภาคนี้ ${detail.channel} ลงเป็นคลิปเดียวยาว — แอปจำนาทีที่ดูไว้ให้ แต่ไม่มีตารางตอน / ไม่ข้าม OP เอง ใช้ปุ่ม +85 วิ แทน",
                        color = text3, fontSize = 12.5.sp, lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = if (inline) 18.dp else 20.dp, vertical = 6.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp)).border(1.dp, text3.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    )
                }
                items(tabEps, key = { it.ep }) { e ->
                    val cur = e.ep == curEp
                    CompilationCard(
                        e, watched = e.ep in watched, current = cur,
                        durSec = if (cur) record.dur else 0.0,
                        progress = if (cur) progressOf(record.pos, record.dur, record.done) else 0f,
                        modifier = Modifier.padding(start = if (inline) 18.dp else 20.dp, end = if (inline) 18.dp else 20.dp, bottom = 12.dp),
                        onClick = { play(e.ep) },
                    )
                }
            } else {
                if (downloadable && (selecting || filterOn || seriesDone.isNotEmpty())) item {
                    val tabKeys = tabEps.map { PrefetchPlanner.key(slug, it.ep) }
                    val left: String
                    val right: String
                    when {
                        selecting -> {
                            left = tabRange(tabEps, tabs[tabIdx].label)
                            right = "ช่องจางคือโหลดไว้แล้ว"
                        }
                        filterOn -> {
                            left = if (!online) "ไม่มีเน็ต · โชว์เฉพาะตอนที่เล่นได้" else "โชว์เฉพาะตอนที่โหลดไว้"
                            right = "${tabKeys.count { dl[it]?.state == EpState.Done }} ตอน"
                        }
                        else -> {
                            left = tabRange(tabEps, tabs[tabIdx].label)
                            right = "โหลดไว้ ${seriesDone.size} ตอน · ${DownloadBudget.format(seriesDone.values.sumOf { it.bytes })}"
                        }
                    }
                    SectRow(left, right, Modifier.padding(start = if (inline) 18.dp else 20.dp, end = if (inline) 18.dp else 20.dp, top = 4.dp, bottom = 8.dp))
                }
            }
            if (!(yt && detail.seasons[tabIdx].compilation)) items((if (filterOn) tabEps.filter { statusOf(it.ep)?.state == EpState.Done } else tabEps).chunked(cols)) { row ->
                Row(
                    Modifier.fillMaxWidth().padding(start = if (inline) 18.dp else 20.dp, end = if (inline) 18.dp else 20.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (e in row) {
                        EpisodeCell(
                            ep = if (yt) tabEps.indexOf(e) + 1 else e.ep,
                            // FairyAnime catalogs can skip numbers: show the number from the episode's own label
                            label = if (detail.fairy) Regex("""\d+""").find(e.label)?.value else null,
                            watched = e.ep in watched,
                            current = e.ep == curEp,
                            isNew = !yt && e.ep == lastEp && e.ep !in watched && e.ep != curEp,
                            progress = if (e.ep == curEp && !record.done) progressOf(record.pos, record.dur, false) else 0f,
                            download = statusOf(e.ep),
                            selecting = selecting,
                            selected = e.ep in ticks,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (selecting) {
                                    if (DownloadSelection.selectable(statusOf(e.ep))) selected = DownloadSelection.toggle(ticks, e.ep)
                                } else playChecked(e.ep)
                            },
                            onLongClick = if (!downloadable) null else {
                                {
                                    val st = statusOf(e.ep)
                                    if (selecting) {
                                        if (DownloadSelection.selectable(st)) selected = DownloadSelection.toggle(ticks, e.ep)
                                    } else if (st == null) {
                                        selecting = true; selected = setOf(e.ep)
                                    } else sheetEp = e.ep
                                }
                            },
                        )
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            item { Spacer(Modifier.height(if (selecting) 200.dp else if (inline) 24.dp else 112.dp)) }
        }

        if (selecting) {
            val manualHeld = Downloads.manualBytes(c)
            val limit = Downloads.cacheLimitBytes(c)
            val perEp = DownloadBudget.perEp(slug, dl)
            val estimate = DownloadBudget.estimate(ticks.size, perEp)
            val free = Downloads.freeDiskBytes(ctx)
            SelectionTray(
                count = ticks.size, estimate = estimate, freeDisk = free, manualHeld = manualHeld,
                autoBytes = (totalBytes - DownloadBudget.doneBytes(dl.values, manual = true)).coerceAtLeast(0L),
                limit = limit,
                fits = DownloadBudget.fits(manualHeld, ticks.size, limit, free, perEp),
                onDownload = { if (Downloads.isMetered(ctx) && !meteredPref) askMetered = true else startDownload(false) },
                onOpenDownloads = onOpenDownloads,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        } else if (!inline && canPlay) {
            AppButton(
                resumeLabel, onClick = { playChecked(resumeEp) }, icon = Icons.Filled.PlayArrow,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
            )
        }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = if (selecting) 170.dp else if (!inline && canPlay) 84.dp else 16.dp),
        ) { data ->
            Snackbar(
                data, shape = RoundedCornerShape(10.dp), containerColor = surface3, contentColor = text,
                actionColor = Color(0xFFFDA4AF),
            )
        }
    }

    if (askMetered && selecting) {
        MeteredSheet(
            ticks.size, DownloadBudget.estimate(ticks.size, DownloadBudget.perEp(slug, dl)),
            onDismiss = { askMetered = false },
            onConfirm = { mobile -> askMetered = false; startDownload(mobile) },
        )
    }
    sheetEp?.let { ep ->
        val st = statusOf(ep)
        if (st == null) sheetEp = null
        else EpisodeDownloadSheet(
            title = "ตอน ${epName(ep)}", st = st, estimate = DownloadBudget.perEp(slug, dl),
            onDismiss = { sheetEp = null },
            onPlay = { sheetEp = null; playChecked(ep) },
            onMakeAuto = { sheetEp = null; Downloads.makeAuto(ctx, slug, ep) },
            onDelete = {
                sheetEp = null
                Downloads.deleteLater(ctx, slug, ep)
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    // shown for the whole undo window, then the files are really removed
                    val timer = launch { kotlinx.coroutines.delay(Downloads.UNDO_MS); snackbar.currentSnackbarData?.dismiss() }
                    val r = snackbar.showSnackbar("ลบตอน ${epName(ep)} แล้ว", actionLabel = "เลิกทำ", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                    timer.cancel()
                    if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) Downloads.undoDelete(slug, ep)
                }
            },
            onPause = { sheetEp = null; Downloads.pause(ctx, slug, ep) },
            onResume = { sheetEp = null; Downloads.resume(ctx, slug, ep) },
            onCancel = { sheetEp = null; Downloads.cancel(ctx, slug, ep) },
            onRetry = { sheetEp = null; Downloads.retry(ctx, slug, ep) },
        )
    }

    if (showSkip && slug.isNotEmpty()) {
        SkipSheet(slug, record?.dur ?: 0.0) { showSkip = false }
    }
}

private fun curEpOf(ep: Int?): Int = ep ?: 0

private fun tabRange(tabEps: List<Episode>, fallback: String): String =
    if (tabEps.isEmpty()) fallback else "ตอน ${tabEps.first().ep}–${tabEps.last().ep}"

private fun progressOf(pos: Double, dur: Double, done: Boolean): Float =
    if (done) 1f else if (dur > 0) (pos / dur).toFloat().coerceIn(0f, 1f) else 0f

private fun fmtSpeed(v: Float): String = DecimalFormat("0.##", java.text.DecimalFormatSymbols(Locale.US)).format(v) + "×"

@Composable
private fun Tags(d: SeriesDetail) {
    if (d.fairy) {
        Tag("พากย์ไทย")
        Tag("${d.episodes.size} ตอน")
        Tag("จาก FairyAnime")
        return
    }
    if (d.fourHd) {
        Tag("พากย์ไทย")
        if (d.seasons.isNotEmpty()) Tag("${d.seasons.size} ซีซั่น")
        Tag("จาก 4hd.me")
        return
    }
    if (d.youtube) {
        Tag("พากย์ไทย")
        Tag("${d.channel} · YouTube")
        Tag("${d.seasons.size} ภาค")
        return
    }
    if (d.dub) Tag("พากย์ไทย") else if (d.sub) Tag("ซับไทย")
    Tag(if (d.finished) "จบแล้ว" else "ยังไม่จบ")
    if (d.episodes.isNotEmpty()) Tag("${d.episodes.size} ตอน")
}

@Composable
private fun BlurHeader(
    d: SeriesDetail,
    onBack: (() -> Unit)?,
    hasRecord: Boolean,
    onSkip: () -> Unit,
    onDelete: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(330.dp)) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp))) {
            AsyncImage(
                model = d.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, -0.6f),
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.2f; scaleY = 1.2f }.blur(18.dp),
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), bg))))
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (onBack != null) {
                RoundIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "กลับ", onBack, container = Color.Black.copy(alpha = 0.35f))
            } else Spacer(Modifier.size(48.dp))
            var menu by remember { mutableStateOf(false) }
            Box {
                RoundIconButton(Icons.Outlined.MoreVert, "เมนู", { menu = true }, container = Color.Black.copy(alpha = 0.35f))
                DropdownMenu(menu, { menu = false }, containerColor = surface3) {
                    DropdownMenuItem(
                        text = { Text("ตั้งเวลาข้าม OP/ED", color = text) },
                        onClick = { menu = false; onSkip() },
                    )
                    if (hasRecord) DropdownMenuItem(
                        text = { Text("ลบจากประวัติ", color = text) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            AsyncImage(
                model = d.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 118.dp, height = 177.dp)
                    .shadow(16.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(surface2),
            )
            val (en, th) = splitTitle(d.title)
            Column(Modifier.weight(1f)) {
                Text(en, color = text, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (th.isNotEmpty()) Text(th, color = text2, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                else Spacer(Modifier.height(8.dp))
                FlowRowTags(d)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowTags(d: SeriesDetail) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Tags(d) }
}

@Composable
private fun InlineHeader(d: SeriesDetail, label: String, progress: Float, canPlay: Boolean, onPlay: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(surface2)) {
        AsyncImage(
            model = d.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.4f), modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.75f)))))
        if (canPlay) {
            Box(
                Modifier.align(Alignment.Center).size(64.dp).shadow(12.dp, CircleShape, ambientColor = accent, spotColor = accent)
                    .clip(CircleShape).background(accent).clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PlayArrow, "เล่น", Modifier.size(32.dp), tint = Color.White) }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
            Text(label, color = text2, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
            AppProgressBar(progress)
        }
    }
}

@Composable
private fun CompilationCard(
    e: Episode,
    watched: Boolean,
    current: Boolean,
    durSec: Double,
    progress: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(if (current) accentSoft else surface2)
            .then(if (current) Modifier.border(1.dp, accent, shape) else Modifier)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = "https://i.ytimg.com/vi/${YouTubePlayer.videoIdOf(e.url).orEmpty()}/hqdefault.jpg",
            contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(surface3),
        )
        if (progress > 0f) AppProgressBar(progress, height = 3.dp)
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                e.label, color = if (watched && !current) text3 else text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (durSec > 0) Text(fmtTime(durSec), color = text2, fontSize = 12.5.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeCell(
    ep: Int,
    label: String? = null,
    watched: Boolean,
    current: Boolean,
    isNew: Boolean,
    progress: Float,
    download: EpStatus?,
    selecting: Boolean = false,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val bgc = when {
        selected -> accentSoft
        current -> accentSoft
        watched -> surface
        else -> surface2
    }
    val dim = selecting && DownloadSelection.disabled(download)
    Box(
        modifier.height(48.dp).alpha(if (dim) 0.45f else 1f).clip(shape).background(bgc)
            .then(if (current || selected) Modifier.border(1.dp, accent, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label ?: ep.toString(),
            color = if (watched && !current) text3 else if (current) Color.White else text,
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
        if (current) {
            AppProgressBar(
                progress, Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = 6.dp), height = 3.dp,
            )
        } else if (watched) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
                    .fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(text3.copy(alpha = 0.5f)),
            )
        }
        DlBadge(download, Modifier.align(Alignment.TopStart).padding(4.dp))
        if (selecting) {
            SelectCheck(selected, Modifier.align(Alignment.TopEnd).padding(4.dp))
        } else if (isNew) {
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(6.dp).clip(CircleShape).background(accent))
        }
    }
}
