package local.animeseven.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Media3 [Player] backed by the official YouTube IFrame player in a [WebView] (assets/yt_player.html),
 * so PlayerViewModel drives YouTube exactly like ExoPlayer. The video id is the MediaItem's mediaId.
 * Show [webView] where the video should appear. Ads are YouTube's own: while one seems to run
 * ([adShowing]) we report BUFFERING and the UI must let touches through to the WebView.
 */
@UnstableApi
class YouTubePlayer(context: Context) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val main = Handler(Looper.getMainLooper())

    private var items: List<MediaItem> = emptyList()
    private var playWhenReady = false
    private var prepared = false
    private var ytState = -1
    private var posMs = 0L
    private var durMs = C.TIME_UNSET
    private var bufMs = 0L
    private var speed = 1f
    /** Rate the embed itself reports (0 = unknown yet); read by the speed watchdog in PlayerViewModel. */
    var actualRate = 0f
        private set
    private var error: PlaybackException? = null
    private var ended = false

    // ad heuristic: YouTube says "playing" but the content clock does not move
    private var lastT = -1.0
    private var stillSince = 0L
    private var loadAt = 0L
    private val _ad = MutableStateFlow(false)
    val adShowing: StateFlow<Boolean> = _ad.asStateFlow()

    @SuppressLint("SetJavaScriptEnabled")
    val webView: WebView = WebView(context).apply {
        setBackgroundColor(Color.BLACK)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        // personal app: lets us inspect the embed over adb (chrome://inspect) when YouTube misbehaves
        WebView.setWebContentsDebuggingEnabled(true)
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                Log.d(TAG, "console ${m.messageLevel()} ${m.message()} @${m.sourceId()}:${m.lineNumber()}")
                return true
            }
        }
        addJavascriptInterface(Bridge(), "A")
        // lock the embed to its sharpest quality (YouTube's own pick follows the small view size)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val q = context.assets.open("yt_quality.js").bufferedReader().use { it.readText() }
            WebViewCompat.addDocumentStartJavaScript(
                this, q, setOf("https://www.youtube.com", "https://www.youtube-nocookie.com"),
            )
        }
        val html = context.assets.open("yt_player.html").bufferedReader().use { it.readText() }
        // YouTube requires embeds to identify themselves by Referer; WebView apps use https://<package>.
        loadDataWithBaseURL(ORIGIN, html, "text/html", "utf-8", null)
    }

    // loadDataWithBaseURL is async: until the page has defined ytLoad & co. (it calls A.onBoot),
    // evaluateJavascript would throw "ytLoad is not defined" and the first load would be lost.
    private var pageReady = false
    private val pendingJs = mutableListOf<String>()

    private fun js(code: String) {
        if (pageReady) webView.evaluateJavascript(code, null) else pendingJs += code
    }

    override fun getState(): State {
        val playlist = items.map {
            MediaItemData.Builder(it.mediaId)
                .setMediaItem(it)
                .setDurationUs(if (durMs == C.TIME_UNSET) C.TIME_UNSET else durMs * 1000)
                .build()
        }
        val state = when {
            items.isEmpty() || !prepared -> STATE_IDLE
            error != null -> STATE_IDLE
            ended -> STATE_ENDED
            _ad.value -> STATE_BUFFERING
            ytState == 1 || ytState == 2 || ytState == 5 -> STATE_READY
            else -> STATE_BUFFERING
        }
        return State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder().addAll(
                    COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_RELEASE,
                    COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SET_SPEED_AND_PITCH,
                    COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS,
                    COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE,
                ).build(),
            )
            .setPlaylist(playlist)
            .setPlayWhenReady(playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(state)
            .setPlayerError(error)
            .setPlaybackParameters(PlaybackParameters(speed))
            .setContentPositionMs(posMs)
            .setContentBufferedPositionMs(PositionSupplier.getConstant(bufMs))
            .build()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        items = mediaItems.toList()
        posMs = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs
        durMs = C.TIME_UNSET
        bufMs = 0L
        ended = false
        error = null
        if (prepared) loadCurrent()
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        prepared = true
        error = null
        loadCurrent()
        return Futures.immediateVoidFuture()
    }

    private fun loadCurrent() {
        val id = items.firstOrNull()?.mediaId ?: return
        ytState = -1
        lastT = -1.0
        loadAt = SystemClock.elapsedRealtime()
        _ad.value = false
        Log.d(TAG, "load $id at ${posMs / 1000.0} autoplay=$playWhenReady")
        js("ytLoad(${jsStr(id)}, ${posMs / 1000.0}, $playWhenReady)")
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        this.playWhenReady = playWhenReady
        if (prepared) js(if (playWhenReady) "ytPlay()" else "ytPause()")
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        posMs = positionMs.coerceAtLeast(0L)
        ended = false
        lastT = -1.0
        js("ytSeek(${posMs / 1000.0})")
        return Futures.immediateVoidFuture()
    }

    /** Re-send the rate even if [speed] already equals it (the page may have lost it). */
    fun forceRate(r: Float) { speed = r; js("ytRate($r)") }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        speed = playbackParameters.speed
        js("ytRate($speed)")
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        prepared = false
        ended = false
        error = null
        _ad.value = false
        js("ytStop()")
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        webView.removeJavascriptInterface("A")
        webView.destroy()
        return Futures.immediateVoidFuture()
    }

    private fun onTime(t: Double, d: Double, loaded: Double, s: Int, r: Double) {
        if (!prepared) return
        actualRate = r.toFloat()
        ytState = s
        val now = SystemClock.elapsedRealtime()
        if (d > 0) durMs = (d * 1000).toLong()
        bufMs = if (d > 0) (loaded * d * 1000).toLong() else 0L
        val moved = lastT < 0 || kotlin.math.abs(t - lastT) > 0.05
        if (moved) stillSince = now
        lastT = t
        posMs = (t * 1000).toLong()
        // YouTube says "playing" but the content clock does not move -> its ad is running
        val ad = s == 1 && now - stillSince > 1500
        _ad.value = ad
        invalidateState()
    }

    private inner class Bridge {
        // called on a WebView binder thread → hop to main
        @JavascriptInterface fun onBoot() {
            main.post {
                Log.d(TAG, "page ready, flushing ${pendingJs.size} calls")
                pageReady = true
                pendingJs.forEach { webView.evaluateJavascript(it, null) }
                pendingJs.clear()
            }
        }

        @JavascriptInterface fun onReady() { Log.d(TAG, "ready") }

        @JavascriptInterface fun onState(s: Int) {
            Log.d(TAG, "state $s")
            main.post {
                ytState = s
                // cued but we want playback (autoplay request lost or ignored) -> start it
                if (s == 5 && playWhenReady && prepared) js("ytPlay()")
                if (s == 0) ended = true
                if (s == 1) ended = false
                invalidateState()
            }
        }

        @JavascriptInterface fun onTime(t: Double, d: Double, loaded: Double, s: Int, r: Double) {
            main.post { this@YouTubePlayer.onTime(t, d, loaded, s, r) }
        }

        @JavascriptInterface fun onError(code: Int) {
            Log.w(TAG, "error $code")
            main.post {
                error = PlaybackException(describe(code), null, PlaybackException.ERROR_CODE_REMOTE_ERROR)
                invalidateState()
            }
        }
    }

    companion object {
        private const val TAG = "A7yt"
        const val ORIGIN = "https://local.animeseven"

        private fun jsStr(s: String) = "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'"

        /** YouTube IFrame API error codes → Thai. */
        fun describe(code: Int): String = when (code) {
            2 -> "YouTube: รหัสคลิปไม่ถูกต้อง"
            5 -> "YouTube: เล่นคลิปนี้ในแอปไม่ได้ (HTML5)"
            100 -> "YouTube: คลิปถูกลบหรือตั้งเป็นส่วนตัว"
            101, 150 -> "YouTube: เจ้าของคลิปไม่อนุญาตให้เล่นนอก YouTube"
            152, 153 -> "YouTube: ตัวเล่นตั้งค่าไม่ถูก (Referer) — แจ้งผู้พัฒนา"
            else -> "YouTube เล่นไม่ได้ (รหัส $code)"
        }

        fun watchUrl(id: String) = "https://www.youtube.com/watch?v=$id"

        /** "https://www.youtube.com/watch?v=ID" → ID */
        fun videoIdOf(url: String): String? = Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
    }
}
