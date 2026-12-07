package local.animeseven.player.ui

import local.animeseven.ui.home.shouldClearFinished
import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.container
import local.animeseven.data.AnimeSevenException
import local.animeseven.data.Episode
import local.animeseven.data.ErrorKind
import local.animeseven.data.SeriesDetail
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.HdrCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.player.YouTubePlayer
import android.util.Log
import androidx.media3.common.PlaybackParameters
import local.animeseven.data.VideoSource
import local.animeseven.player.PlayerFactory
import local.animeseven.player.SkipController
import local.animeseven.sync.SkipTimes
import local.animeseven.sync.num
import local.animeseven.ui.home.feedSourceOf
import local.animeseven.ui.home.sourceName
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import local.animeseven.stats.WatchAccumulator

enum class Phase { Loading, Ready, Error }

/** SkipIntro = jump past the OP; KeepIntro = cancel the OP countdown and keep watching. */
enum class PillAction { SkipIntro, KeepIntro }

/** Top-center transient message (skip-OP toast, "saved" confirmations). */
data class Pill(
    val id: Long,
    val text: String,
    val action: PillAction? = null,
    val actionLabel: String? = null,
    /** End of the OP (sec): seek target for [PillAction.SkipIntro], kept for [PillAction.KeepIntro]. */
    val target: Double = 0.0,
)

/** Up-next card: [progress] = elapsed fraction (0..1) of the countdown; [manual] = ED reached with auto-next off, no countdown. */
data class UpNext(val ep: Int, val progress: Float, val manual: Boolean = false)

data class UiState(
    val phase: Phase = Phase.Loading,
    /** 0 = opening page, 1 = finding video link, 2 = starting playback. */
    val loadStep: Int = 0,
    val seriesTitle: String = "",
    val subtitle: String = "",
    /** Full series title ("Swallowed Star มหาศึกล้างพิภพ") for the watch page; [seriesTitle] may be the short form. */
    val fullTitle: String = "",
    val seriesPoster: String = "",
    /** "พากย์ไทย" / "ซับไทย" / "". */
    val langLabel: String = "",
    /** "anime-seven" / "YouTube · <channel>" / "FairyAnime" / "4hd.me". */
    val sourceLabel: String = "",
    val ep: Int = 0,
    /** Name of the current episode ("ภาค 1 ตอน 3"); empty = "ตอนที่ <ep>". */
    val epLabel: String = "",
    val episodes: List<Episode> = emptyList(),
    val prevEp: Int? = null,
    val nextEp: Int? = null,
    val startLabel: String = "",
    val pageUrl: String = "",
    val errorText: String = "",
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val posSec: Double = 0.0,
    val durSec: Double = 0.0,
    val bufferedSec: Double = 0.0,
    val rate: Float = 1f,
    val introStart: Double = 0.0,
    val introEnd: Double = 0.0,
    val outroSkip: Double = 0.0,
    val pill: Pill? = null,
    val upNext: UpNext? = null,
    /** 123-hdr: server labels of the episode (dub / sub); the switch is offered with 2 or more. The playing one is [langLabel]. */
    val hdrServers: List<String> = emptyList(),
    /** Audio renditions of the current stream; the player only offers a choice when there is more than one. */
    val audioTracks: List<AudioOption> = emptyList(),
    /** Distinct video heights of the current stream, highest first; the quality picker needs more than one. */
    val videoHeights: List<Int> = emptyList(),
    /** Quality for the current episode only (reset to [QualityChoice.Best] on every load). */
    val quality: QualityChoice = QualityChoice.Best,
    /** Height of the picture on screen now (0 = unknown). */
    val videoHeight: Int = 0,
)

@UnstableApi
class PlayerViewModel(
    app: Application,
    val slug: String,
    val seriesId: Int,
    startEp: Int,
) : AndroidViewModel(app) {
    private val container = app.container
    private val history = container.history
    private val prefs = container.prefs
    private val client = container.client
    private val stats = container.stats

    /** Stats: wall-clock playing time -> `watch` events (every 60 s, and flushed on pause / episode change / leave). */
    private val watchTime = WatchAccumulator(sink = { sec, rate ->
        stats.emitEp("watch", slug, _ui.value.ep, mapOf("sec" to JsonPrimitive(sec), "rate" to JsonPrimitive(rate.toDouble())))
    })
    private var playLogged = false
    private var endLogged = false

    val isYoutube = YtCatalog.isYt(seriesId)
    val isFourHd = FourHdCatalog.isFourHd(seriesId)
    val isHdr = HdrCatalog.isHdr(seriesId)
    val isFairy = FairyCatalog.isFairy(seriesId)
    /** 4hd / 123-hdr segments are cached by path (see [local.animeseven.player.CacheKeys]), so prefetched episodes play from disk too. */
    val player: Player = when {
        isYoutube -> YouTubePlayer(app)
        else -> PlayerFactory.create(app, container.okHttp, container.mediaCache)
    }
    val adShowing: StateFlow<Boolean> = (player as? YouTubePlayer)?.adShowing ?: MutableStateFlow(false)

    private val _ui = MutableStateFlow(UiState(ep = startEp, rate = prefs.playbackRate.value))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val skip = SkipController(0.0, 0.0, 0.0, 0.0)
    private var series: SeriesDetail? = null
    private var eps: List<Episode> = emptyList()

    private var loadJob: Job? = null
    private var upNextJob: Job? = null
    private var pillJob: Job? = null
    private var introJob: Job? = null
    private var pillSeq = 0L
    private var lastSaveAt = 0L
    private var lastRateCheckAt = 0L
    private var rateMisses = 0

    /** Elapsed-realtime when the current continuous buffering began (0 = not buffering). */
    private var bufferingSince = 0L
    private var slowHintShown = false
    private var slowHintPillId = 0L

    /** Position to continue at after a 123-hdr dub / sub switch (consumed by the next [load]). */
    private var forceStartSec: Double? = null

    private var prefetchEp: Int? = null
    private var prefetchJob: Deferred<VideoSource?>? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_READY -> {
                    bufferingSince = 0L
                    if (slowHintPillId != 0L) dismissPill(slowHintPillId)
                    slowHintPillId = 0L
                    _ui.update { it.copy(buffering = false, phase = if (it.phase == Phase.Loading) Phase.Ready else it.phase) }
                    prefetchNext()
                }
                Player.STATE_BUFFERING -> {
                    if (bufferingSince == 0L) bufferingSince = SystemClock.elapsedRealtime()
                    _ui.update { it.copy(buffering = true) }
                }
                Player.STATE_ENDED -> {
                    bufferingSince = 0L
                    onEnded()
                }
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _ui.update { it.copy(playing = isPlaying) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val audio = audioOptionsOf(tracks)
            val heights = videoHeightsOf(videoTracksOf(tracks).map { it.third })
            _ui.update {
                if (it.audioTracks == audio && it.videoHeights == heights) it
                else it.copy(audioTracks = audio, videoHeights = heights)
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _ui.update { if (it.videoHeight == videoSize.height) it else it.copy(videoHeight = videoSize.height) }
        }

        override fun onPlayerError(error: PlaybackException) {
            saveProgress(false)
            fail(describePlayerError(error, fairy = isFairy))
        }
    }

    init {
        player.setPlaybackSpeed(prefs.playbackRate.value)
        player.addListener(listener)
        viewModelScope.launch {
            while (isActive) {
                delay(500)
                tick()
            }
        }
        load(startEp)
    }

    // ---------------------------------------------------------------- loading

    private fun load(ep: Int) {
        watchTime.flush()
        watchTime.resetTicks()
        playLogged = false
        endLogged = false
        lastSaved = null
        loadJob?.cancel()
        cancelUpNext()
        introJob?.cancel()
        player.stop()
        _ui.update {
            it.copy(
                phase = Phase.Loading, loadStep = 0, ep = ep, errorText = "", pill = null,
                posSec = 0.0, durSec = 0.0, bufferedSec = 0.0, playing = false, buffering = false,
                startLabel = "", quality = QualityChoice.Best, videoHeights = emptyList(), videoHeight = 0, hdrServers = emptyList(),
            )
        }
        resetQuality()
        loadJob = viewModelScope.launch {
            try {
                val s = series ?: client.series(seriesId).also {
                    series = it
                    eps = it.episodes.sortedBy { e -> e.ep }
                }
                val episode = eps.firstOrNull { it.ep == ep }
                    ?: throw AnimeSevenException(ErrorKind.NotFound, "ไม่พบตอนที่ $ep")
                val sortedNums = eps.map { it.ep }
                val prevN = neighbourEp(sortedNums, ep, false)
                val nextN = neighbourEp(sortedNums, ep, true)
                val nextEpisode = eps.firstOrNull { it.ep == nextN }

                // resume / skip values (userscript startEp)
                val prev = history.history.value[slug]?.takeIf { !it.deleted }
                val sameEp = prev != null && prev.ep == ep
                val resume = forceStartSec.also { forceStartSec = null } ?: if (sameEp && !prev.done) prev.pos else 0.0
                // a compilation is one long clip: nothing to auto-skip
                val st = skipTimesOf(episode)
                val introStart = introStartOf(episode)
                history.update(
                    slug,
                    buildMap<String, kotlinx.serialization.json.JsonElement> {
                        // a new episode beyond everything seen re-opens a series marked "ดูจบทั้งเรื่อง"
                        if (shouldClearFinished(prev, ep)) put("finished", JsonPrimitive(false))
                        putAll(mapOf(
                        "title" to JsonPrimitive(s.title),
                        "seriesUrl" to JsonPrimitive(
                            when {
                                isYoutube -> s.episodes.first().url
                                isFourHd || isHdr -> s.pageUrl
                                isFairy -> s.episodes.first().url
                                else -> "https://www.anime-seven.com/${s.id}/"
                            },
                        ),
                        "ep" to num(ep),
                        "url" to JsonPrimitive(episode.url),
                        "pos" to num(floor(resume)),
                        "dur" to num(if (sameEp) prev.dur else 0.0),
                        "done" to JsonPrimitive(false),
                        "nextUrl" to (nextEpisode?.url?.let { JsonPrimitive(it) } ?: JsonNull),
                        ))
                    },
                )
                val titleParts = splitTitle(s.title)
                val subtitle = listOf(
                    if (isYoutube || isFourHd || isHdr || isFairy) episode.label else titleParts.second,
                    // 123-hdr: dub or sub is known only once a server is resolved (added below)
                    if (isHdr) "" else if (s.dub) "พากย์ไทย" else if (s.sub) "ซับไทย" else "",
                ).filter { it.isNotBlank() }.joinToString(" · ")
                val startSec = if (resume > st.introEnd) resume else 0.0
                val label = when {
                    startSec > 0 -> "เริ่มเล่นที่ ${formatTime(startSec)}"
                    st.introEnd > 0 && introStart > 0 -> "เริ่มเล่น (ข้าม OP ${formatTime(introStart)}–${formatTime(st.introEnd)})"
                    st.introEnd > 0 -> "เริ่มเล่นที่ ${formatTime(st.introEnd)} (ข้าม OP)"
                    else -> "เริ่มเล่น"
                }
                _ui.update {
                    it.copy(
                        loadStep = 1, epLabel = episode.label, seriesTitle = if (isYoutube || isFairy) s.title else titleParts.first, subtitle = subtitle, episodes = eps, prevEp = prevN, nextEp = nextN,
                        fullTitle = s.title, seriesPoster = s.posterUrl,
                        langLabel = if (isHdr) "" else if (s.dub) "พากย์ไทย" else if (s.sub) "ซับไทย" else "",
                        sourceLabel = sourceName(feedSourceOf(seriesId), s.channel.takeIf { c -> c.isNotBlank() }),
                        pageUrl = episode.url, introStart = introStart, introEnd = st.introEnd, outroSkip = st.outroSkip, startLabel = label,
                    )
                }

                val src = when {
                    isYoutube -> null
                    else -> takePrefetch(ep) ?: sourceFor(ep, episode)
                }
                _ui.update { it.copy(loadStep = 2) }
                // 123-hdr: the server that was resolved decides dub / sub
                src?.audioLabel?.takeIf { it.isNotBlank() }?.let { lang ->
                    _ui.update { it.copy(subtitle = listOf(it.subtitle, lang).filter { p -> p.isNotBlank() }.joinToString(" · "), langLabel = lang) }
                }
                if (isHdr && src != null) _ui.update { it.copy(hdrServers = src.serverLabels) }
                // the picture that came with the video link becomes this episode's card picture (local only)
                src?.posterUrl?.takeIf { it.isNotBlank() }?.let { container.epThumbs.put(slug, ep, it) }

                skip.reset(introStart, st.introEnd, st.outroSkip, resume)
                lastSaveAt = SystemClock.elapsedRealtime()
                val item = if (src == null) {
                    MediaItem.Builder().setMediaId(YouTubePlayer.videoIdOf(episode.url).orEmpty()).setUri(episode.url).build()
                } else {
                    // 4hd: key can never collide with an anime-seven play id
                    // fairy: playId is always 0, so key on the episode url too
                    val key = when {
                        isFourHd -> "4hd-" + episode.url
                        isHdr -> "hdr-" + episode.url
                        isFairy -> "fa-" + episode.url
                        else -> episode.playId.toString()
                    }
                    PlayerFactory.mediaItem(src.manifestUrl, "${s.title} · ${episode.label.ifEmpty { "ตอนที่ $ep" }}", key)
                }
                player.setMediaItem(item, (startSec * 1000).toLong())
                player.setPlaybackSpeed(prefs.playbackRate.value)
                player.prepare()
                player.playWhenReady = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: AnimeSevenException) {
                fail(
                    if (isFairy && e.kind != ErrorKind.Network) {
                        FAIRY_GONE
                    } else if (isHdr && (e.kind == ErrorKind.NotFound || e.kind == ErrorKind.Parse)) {
                        "หาลิงก์ตัวเล่นจาก 123-HD ไม่เจอ (เว็บอาจเปลี่ยน)"
                    } else if (isFourHd && (e.kind == ErrorKind.NotFound || e.kind == ErrorKind.Parse)) {
                        "หาลิงก์ตัวเล่นจาก 4hd.me ไม่เจอ (เว็บอาจเปลี่ยน หรือตอนนี้ยังไม่มีพากย์ไทย)"
                    } else when (e.kind) {
                        ErrorKind.Network -> "ไม่มีเน็ต หรือเว็บไม่ตอบ"
                        ErrorKind.Blocked -> "เว็บโดน Cloudflare บล็อก หรือลิงก์โดนปฏิเสธ"
                        ErrorKind.NotFound -> "หาลิงก์วิดีโอจากตัวเล่นที่ 1 ไม่เจอ (เว็บอาจเปลี่ยน หรือโดน Cloudflare บล็อก)"
                        ErrorKind.Parse -> "อ่านหน้าเว็บไม่ได้ (เว็บอาจเปลี่ยนโครงหน้า)"
                    },
                )
            } catch (e: Exception) {
                fail(e.message ?: "เกิดข้อผิดพลาดที่ไม่คาดคิด")
            }
        }
    }

    /** Effective OP/ED times of [episode]: per-episode (catalog, from the audio) beat the series-wide value; a compilation skips nothing. */
    private fun skipTimesOf(episode: Episode): SkipTimes =
        history.skipFor(slug).let { if (episode.compilation) SkipTimes(0.0, 0.0) else it }.let {
            SkipTimes(episode.opEnd?.toDouble() ?: it.introEnd, episode.edBeforeEnd?.toDouble() ?: it.outroSkip)
        }

    private fun introStartOf(episode: Episode): Double = if (episode.opEnd != null) (episode.opStart ?: 0).toDouble() else 0.0

    /** The skip times were edited (skip sheet): use them for the episode that is playing now. */
    fun reloadSkipTimes() {
        val episode = eps.firstOrNull { it.ep == _ui.value.ep } ?: return
        val st = skipTimesOf(episode)
        val start = introStartOf(episode)
        _ui.update { it.copy(introStart = start, introEnd = st.introEnd, outroSkip = st.outroSkip) }
        skip.reset(start, st.introEnd, st.outroSkip, posSec())
    }

    private fun fail(text: String) {
        _ui.update { it.copy(phase = Phase.Error, errorText = text, playing = false, buffering = false, upNext = null) }
    }

    /** Resolve ep+1's video link in the background so switching is instant. */
    private fun prefetchNext() {
        if (isYoutube) return
        val n = _ui.value.nextEp ?: return
        if (prefetchEp == n) return
        val episode = eps.firstOrNull { it.ep == n } ?: return
        prefetchEp = n
        prefetchJob = viewModelScope.async {
            try {
                resolveSource(episode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    /**
     * Downloaded episode (auto or manual) with a saved playlist URL: with no network, play it straight
     * from the cache; online, resolve as usual and fall back to the saved URL if that fails.
     */
    private suspend fun sourceFor(ep: Int, episode: Episode): VideoSource {
        val saved = container.prefetchStatus.statusFor(slug, ep)
            ?.takeIf { it.state == local.animeseven.download.EpState.Done && it.offlineUri.isNotEmpty() }
            ?.let { VideoSource(it.offlineUri, null, null, null) }
        if (saved != null && !local.animeseven.download.Downloads.isOnline(container.app)) return saved
        return try {
            resolveSource(episode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            saved ?: throw e
        }
    }

    /** anime-seven: nya player by play id. 4hd: resolve the episode page (fresh token every time). */
    private suspend fun resolveSource(episode: Episode): VideoSource =
        when {
            isFourHd -> client.fourHd.resolve(episode.url)
            isHdr -> client.hdr.resolve(episode.url, container.hdrServer.get(slug))
            isFairy -> client.fairy.resolve(episode.url)
            else -> client.videoSource(episode.playId)
        }

    private fun audioOptionsOf(tracks: Tracks): List<AudioOption> =
        tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }.mapIndexed { i, g ->
            val f = g.getTrackFormat(0)
            AudioOption(audioMenuLabel(f.label, f.language, i), f.language, g.isSelected)
        }

    /** 123-hdr dub / sub switch: remember [label] for the series, re-resolve this episode on it and continue at the same position. */
    fun setHdrServer(label: String) {
        if (!isHdr || label == _ui.value.langLabel) return
        container.hdrServer.set(slug, label)
        prefetchJob?.cancel()
        prefetchEp = null
        prefetchJob = null
        val at = posSec()
        forceStartSec = if (at > 1.0) at else null
        load(_ui.value.ep)
    }

    /** Pick the [index]-th audio rendition; its language is kept as the preference for the next episodes. */
    fun setAudio(index: Int) {
        val groups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
        val g = groups.getOrNull(index) ?: return
        val lang = g.getTrackFormat(0).language?.takeIf { it.isNotBlank() && it != "und" }
        val b = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0))
        if (lang != null) b.setPreferredAudioLanguage(lang)
        player.trackSelectionParameters = b.build()
    }

    /** (group, track index, height) of every supported video rendition. */
    private fun videoTracksOf(tracks: Tracks): List<Triple<Tracks.Group, Int, Int>> =
        tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { g ->
            (0 until g.length).filter { g.isTrackSupported(it) }.map { Triple(g, it, g.getTrackFormat(it).height) }
        }

    /** New episode / new player: sharpest rendition, no fixed video track. Audio overrides are left alone. */
    private fun resetQuality() {
        slowHintShown = false
        slowHintPillId = 0L
        bufferingSince = 0L
        if (isYoutube) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setForceHighestSupportedBitrate(true)
            .build()
    }

    /** Quality picker: [QualityChoice.Best] = sharpest, [QualityChoice.Fixed] = that height, [QualityChoice.Auto] = adaptive. */
    fun setQuality(choice: QualityChoice) {
        if (isYoutube) return
        val b = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        when (choice) {
            QualityChoice.Best -> b.setForceHighestSupportedBitrate(true)
            QualityChoice.Auto -> b.setForceHighestSupportedBitrate(false)
            is QualityChoice.Fixed -> {
                val t = videoTracksOf(player.currentTracks).filter { it.third == choice.height }
                    .maxByOrNull { it.first.getTrackFormat(it.second).bitrate } ?: return
                b.setForceHighestSupportedBitrate(false)
                    .setOverrideForType(TrackSelectionOverride(t.first.mediaTrackGroup, t.second))
            }
        }
        player.trackSelectionParameters = b.build()
        _ui.update { it.copy(quality = choice) }
    }

    private suspend fun takePrefetch(ep: Int): VideoSource? {
        if (prefetchEp != ep) return null
        val job = prefetchJob
        prefetchEp = null
        prefetchJob = null
        return job?.await()
    }

    fun retry() {
        load(_ui.value.ep)
    }

    // ---------------------------------------------------------------- ticking

    private fun posSec(): Double = player.currentPosition.coerceAtLeast(0L) / 1000.0

    private fun durSec(): Double {
        val d = player.duration
        return if (d == C.TIME_UNSET || d <= 0) 0.0 else d / 1000.0
    }

    private fun tick() {
        watchTime.tick(
            SystemClock.elapsedRealtime(),
            _ui.value.phase == Phase.Ready && player.isPlaying && !_ui.value.buffering && !adShowing.value,
            _ui.value.rate,
        )
        if (_ui.value.phase != Phase.Ready) return
        val pos = posSec()
        val dur = durSec()
        val playing = player.isPlaying
        if (playing && !playLogged && !adShowing.value) {
            playLogged = true
            stats.emitEp("play", slug, _ui.value.ep, mapOf("title" to JsonPrimitive(_ui.value.fullTitle), "pos" to JsonPrimitive(floor(pos).toLong())))
        }
        _ui.update {
            it.copy(
                posSec = pos, durSec = dur, playing = playing,
                bufferedSec = player.bufferedPosition.coerceAtLeast(0L) / 1000.0,
            )
        }
        when (val a = skip.onTick(pos, dur, playing)) {
            SkipController.Action.None -> Unit
            is SkipController.Action.SeekTo -> player.seekTo((a.sec * 1000).toLong())
            is SkipController.Action.OfferSkipIntro -> offerSkipIntro(a.toSec, pos)
            SkipController.Action.OfferNext -> onEdOffered()
            SkipController.Action.NextEpisode -> onNextReached()
        }
        val now = SystemClock.elapsedRealtime()
        checkSlowNet(now)
        if (playing && now - lastRateCheckAt >= RATE_CHECK_MS) {
            lastRateCheckAt = now
            checkRate()
        }
        if (now - lastSaveAt >= 5000) {
            lastSaveAt = now
            saveProgress(false)
        }
    }

    /**
     * Speed watchdog (every [RATE_CHECK_MS] while playing): the engine's real rate drifted from the chosen one
     * (YouTube resets to 1x on its own) -> re-apply; still wrong at the next check -> reload the episode here.
     */
    private fun checkRate() {
        val want = prefs.playbackRate.value
        val yt = player as? YouTubePlayer
        if (yt != null && adShowing.value) return
        val actual = yt?.actualRate ?: player.playbackParameters.speed
        if (actual <= 0f) return
        if (rateMatches(actual, want)) { rateMisses = 0; return }
        rateMisses++
        Log.w("A7rate", "rate $actual != $want (miss $rateMisses)")
        if (rateMisses >= 2) {
            rateMisses = 0
            saveProgress(false)
            load(_ui.value.ep)
            return
        }
        if (yt != null) yt.forceRate(want) else player.playbackParameters = PlaybackParameters(want)
        showPill("ความเร็วตกเป็น ${formatRate(actual)} → ตั้งกลับเป็น ${formatRate(want)}", null, 3000)
    }

    /** Buffering > 4 s on a sharp choice: suggest the lowest rendition (once per episode); [onPlaybackStateChanged] hides it. */
    private fun checkSlowNet(now: Long) {
        if (bufferingSince == 0L) return
        val u = _ui.value
        val cur = currentHeightOf(u.videoHeight, u.quality, u.videoHeights)
        if (!shouldHintSlowNet(u.quality, u.videoHeights, cur, now - bufferingSince, slowHintShown)) return
        slowHintShown = true
        showPill(slowNetHint(cur, u.videoHeights.last()), null, 12000)
        slowHintPillId = pillSeq
    }

    /** (ep, pos, dur) of the last save; a paused player must not re-save it over newer progress pulled from another device. */
    private var lastSaved: Triple<Int, Double, Double>? = null

    /** ep + url + nextUrl of the episode on screen: the stored record may meanwhile be another device's episode. */
    private fun episodePatch(): Map<String, JsonElement> {
        val ep = _ui.value.ep
        val cur = eps.firstOrNull { it.ep == ep } ?: return emptyMap()
        val nextN = neighbourEp(eps.map { it.ep }, ep, true)
        return mapOf(
            "ep" to num(ep),
            "url" to JsonPrimitive(cur.url),
            "nextUrl" to (eps.firstOrNull { it.ep == nextN }?.url?.let { JsonPrimitive(it) } ?: JsonNull),
        )
    }

    /** Write pos/dur (and done+watched past 90%). No-op until playback has a real position. */
    fun saveProgress(pushNow: Boolean) {
        if (_ui.value.phase != Phase.Ready) return
        val pos = posSec()
        val dur = durSec()
        if (pos <= 0.0 || dur <= 0.0) return
        val key = Triple(_ui.value.ep, floor(pos), floor(dur))
        if (key == lastSaved) {
            if (pushNow) history.requestPush()
            return
        }
        lastSaved = key
        val patch = HashMap<String, JsonElement>(episodePatch())
        // the record moved to another device's episode: its "done" is not ours
        if (history.history.value[slug]?.ep != _ui.value.ep) patch["done"] = JsonPrimitive(false)
        patch["pos"] = num(floor(pos))
        patch["dur"] = num(floor(dur))
        if (pos / dur > 0.9) {
            patch["done"] = JsonPrimitive(true)
            history.markWatched(slug, _ui.value.ep)
            if (!adShowing.value) logEpEnd((pos / dur * 100).roundToInt())
        }
        history.update(slug, patch, pushNow)
    }

    /** `ep_end`: once per play, the moment the episode crosses 90 % (same moment it is marked watched) or ends. */
    private fun logEpEnd(pct: Int) {
        if (endLogged) return
        endLogged = true
        stats.emitEp("ep_end", slug, _ui.value.ep, mapOf("pct" to JsonPrimitive(pct.coerceIn(0, 100))))
    }

    private fun onEnded() {
        watchTime.flush()
        logEpEnd(100)
        val ep = _ui.value.ep
        history.markWatched(slug, ep)
        history.update(slug, episodePatch() + ("done" to JsonPrimitive(true)), pushNow = true)
        if (skip.onEnded() == SkipController.Action.NextEpisode) onNextReached()
    }

    // ---------------------------------------------------------------- next episode

    /** ED threshold: 10 s countdown to the next episode while the ED keeps playing (auto-next off: a card to confirm). */
    private fun onEdOffered() {
        val n = _ui.value.nextEp ?: return
        if (_ui.value.upNext != null) return
        if (prefs.autoNext.value) startCountdown(n) else _ui.update { it.copy(upNext = UpNext(n, 0f, manual = true)) }
    }

    private fun onNextReached() {
        val n = _ui.value.nextEp
        if (n == null) {
            showPill("ตอนล่าสุดแล้ว", null, 3000)
            return
        }
        if (!prefs.autoNext.value) return
        startCountdown(n)
    }

    private fun startCountdown(n: Int) {
        upNextJob?.cancel()
        upNextJob = viewModelScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            while (true) {
                val f = ((SystemClock.elapsedRealtime() - t0) / UP_NEXT_MS.toFloat()).coerceAtMost(1f)
                _ui.update { it.copy(upNext = UpNext(n, f)) }
                if (f >= 1f) break
                delay(50)
            }
            logEdSkip(auto = true)
            switchTo(n, auto = true)
        }
    }

    /** `skip_ed`: leaving for the next episode while the ED / credits still had time left (not the real end). */
    private fun logEdSkip(auto: Boolean) {
        val pos = posSec()
        val dur = durSec()
        if (dur <= 0.0 || dur - pos <= 3.0) return
        stats.emitEp(
            "skip_ed", slug, _ui.value.ep,
            mapOf("from" to JsonPrimitive(floor(pos).toLong()), "to" to JsonPrimitive(floor(dur).toLong()), "auto" to JsonPrimitive(auto)),
        )
    }

    /** "ดูเครดิต": drop the countdown and keep playing to the end. */
    fun cancelUpNext() {
        upNextJob?.cancel()
        upNextJob = null
        _ui.update { it.copy(upNext = null) }
    }

    /** "เล่นเลย" */
    fun playUpNextNow() {
        val n = _ui.value.upNext?.ep ?: return
        logEdSkip(auto = false)
        switchTo(n, auto = true)
    }

    fun switchTo(ep: Int, auto: Boolean = false) {
        if (_ui.value.phase == Phase.Ready) {
            if (auto) history.markWatched(slug, _ui.value.ep)
            saveProgress(true)
        }
        load(ep)
    }

    fun next() {
        _ui.value.nextEp?.let { switchTo(it) }
    }

    fun prev() {
        _ui.value.prevEp?.let { switchTo(it) }
    }

    // ---------------------------------------------------------------- controls

    fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        if (player.isPlaying) {
            watchTime.flush()
            if (_ui.value.phase == Phase.Ready) {
                stats.emitEp("pause", slug, _ui.value.ep, mapOf("pos" to JsonPrimitive(floor(posSec()).toLong())))
            }
            player.pause()
        } else player.play()
        _ui.update { it.copy(playing = player.playWhenReady) }
    }

    /** User seek (scrub, +-10 s, double tap): logged as `seek` when it jumps more than 5 s. */
    fun seekTo(sec: Double) {
        val from = posSec()
        val to = seekInternal(sec)
        if (abs(to - from) > 5.0 && _ui.value.phase == Phase.Ready) {
            stats.emitEp("seek", slug, _ui.value.ep, mapOf("from" to JsonPrimitive(floor(from).toLong()), "to" to JsonPrimitive(floor(to).toLong())))
        }
    }

    private fun seekInternal(sec: Double): Double {
        val dur = durSec()
        val t = if (dur > 0) sec.coerceIn(0.0, dur) else sec.coerceAtLeast(0.0)
        player.seekTo((t * 1000).toLong())
        _ui.update { it.copy(posSec = t) }
        return t
    }

    fun seekBy(deltaSec: Double) = seekTo(posSec() + deltaSec)

    fun setRate(r: Float) {
        if (r != _ui.value.rate) {
            watchTime.flush() // the span so far keeps the old rate
            stats.emitEp("speed", slug, _ui.value.ep, mapOf("rate" to JsonPrimitive(r.toDouble())))
        }
        prefs.setPlaybackRate(r)
        player.setPlaybackSpeed(r)
        _ui.update { it.copy(rate = r) }
    }

    fun onPillAction(p: Pill) {
        dismissPill(p.id)
        when (p.action) {
            PillAction.SkipIntro -> skipIntroNow(p.target, auto = false)
            // "ดู OP": stop the countdown, leave a skip button up until the OP ends
            PillAction.KeepIntro -> {
                introJob?.cancel()
                showIntroButton(p.target, posSec())
            }
            null -> Unit
        }
    }

    /** "ข้ามเลย" during the OP countdown: skip now instead of waiting for it to run out. */
    fun skipIntroFromPill(p: Pill) {
        introJob?.cancel()
        dismissPill(p.id)
        skipIntroNow(p.target, auto = false)
    }

    /** OP reached: count down 5 s (the OP keeps playing), then skip it. "ดู OP" cancels. */
    private fun offerSkipIntro(toSec: Double, pos: Double) {
        introJob?.cancel()
        val rate = _ui.value.rate.toDouble().coerceAtLeast(0.25)
        if ((toSec - pos) / rate <= INTRO_COUNTDOWN_S) {
            showIntroButton(toSec, pos) // OP ends before the countdown would
            return
        }
        showPill("ข้าม OP ใน $INTRO_COUNTDOWN_S วิ", PillAction.KeepIntro, (INTRO_COUNTDOWN_S + 1) * 1000L, "ดู OP", toSec)
        val id = pillSeq
        introJob = viewModelScope.launch {
            for (left in INTRO_COUNTDOWN_S - 1 downTo 1) {
                delay(1000)
                // replaced by another message: leave the OP alone
                if (_ui.value.pill?.id != id) return@launch
                _ui.update { if (it.pill?.id == id) it.copy(pill = it.pill.copy(text = "ข้าม OP ใน $left วิ")) else it }
            }
            delay(1000)
            if (_ui.value.pill?.id == id) skipIntroNow(toSec, auto = true)
        }
    }

    /** Jump past the OP (countdown ran out / button). No jump if playback already left the OP. */
    private fun skipIntroNow(toSec: Double, auto: Boolean) {
        val from = posSec()
        if (from >= toSec - 1) {
            _ui.update { if (it.pill?.action != null) it.copy(pill = null) else it }
            return
        }
        stats.emitEp(
            "skip_op", slug, _ui.value.ep,
            mapOf("from" to JsonPrimitive(floor(from).toLong()), "to" to JsonPrimitive(floor(toSec).toLong()), "auto" to JsonPrimitive(auto)),
        )
        seekInternal(toSec)
        showPill("ข้าม OP → ${formatTime(toSec)}", null, 2000)
    }

    /** A skip button until the OP ends (no auto seek). */
    private fun showIntroButton(toSec: Double, pos: Double) {
        val rate = _ui.value.rate.toDouble().coerceAtLeast(0.25)
        val ms = (((toSec - pos) / rate) * 1000).toLong().coerceIn(3000L, 120000L)
        showPill("กำลังเล่น OP", PillAction.SkipIntro, ms, "ข้าม OP", toSec)
    }

    private fun showPill(text: String, action: PillAction?, ms: Long, actionLabel: String? = null, target: Double = 0.0) {
        val id = ++pillSeq
        _ui.update { it.copy(pill = Pill(id, text, action, actionLabel, target)) }
        pillJob?.cancel()
        pillJob = viewModelScope.launch {
            delay(ms)
            dismissPill(id)
        }
    }

    private fun dismissPill(id: Long) {
        _ui.update { if (it.pill?.id == id) it.copy(pill = null) else it }
    }

    /** Activity left the foreground / back pressed: persist now and stop playback. */
    fun onLeave() {
        watchTime.flush()
        saveProgress(true)
        player.pause()
    }

    override fun onCleared() {
        watchTime.flush()
        saveProgress(true)
        prefetchJob?.cancel()
        player.removeListener(listener)
        player.release()
    }

    companion object {
        const val UP_NEXT_MS = 10000L

        /** OP reached: seconds counted down before the player skips it by itself. */
        const val INTRO_COUNTDOWN_S = 5

        /** How often the speed watchdog compares the engine's real rate with the chosen one. */
        const val RATE_CHECK_MS = 10_000L
    }
}

internal const val FAIRY_GONE = "ไฟล์วิดีโอตอนนี้หายจากต้นทางแล้ว"

/** Map an ExoPlayer failure to a user-facing Thai reason. [fairy]: an HTTP 404/410 means the source file is gone. */
internal fun describePlayerError(e: PlaybackException, fairy: Boolean = false): String {
    if (e.errorCode == PlaybackException.ERROR_CODE_REMOTE_ERROR) e.message?.let { return it }
    var c: Throwable? = e
    while (c != null) {
        if (c is HttpDataSource.InvalidResponseCodeException) {
            if (fairy && (c.responseCode == 404 || c.responseCode == 410)) return FAIRY_GONE
            return if (c.responseCode == 403 || c.responseCode == 404 || c.responseCode == 410) {
                "ลิงก์วิดีโอหมดอายุหรือโดนบล็อก (HTTP ${c.responseCode})"
            } else {
                "เซิร์ฟเวอร์วิดีโอตอบ HTTP ${c.responseCode}"
            }
        }
        c = c.cause
    }
    return when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        -> "ไม่มีเน็ต"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "ลิงก์วิดีโอหมดอายุหรือโดนบล็อก"
        else -> "เล่นไม่ได้ (${e.errorCodeName})"
    }
}
