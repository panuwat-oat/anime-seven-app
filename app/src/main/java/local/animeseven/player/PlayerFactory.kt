package local.animeseven.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import okhttp3.Interceptor
import okhttp3.OkHttpClient

@UnstableApi
object PlayerFactory {
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 16; MBH-N49) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/138.0.0.0 Mobile Safari/537.36"
    const val REFERER = "https://nya.animenani.com/"
    const val ORIGIN = "https://nya.animenani.com"

    /** cache -> PngStripDataSource -> OkHttp, so the cache stores already-stripped TS. */
    fun dataSourceFactory(okHttp: OkHttpClient, cache: Cache?): DataSource.Factory {
        val http = OkHttpDataSource.Factory(okHttp.newBuilder().addInterceptor(DropOriginFor24Player).build())
            .setUserAgent(USER_AGENT)
            .setDefaultRequestProperties(mapOf("Referer" to REFERER, "Origin" to ORIGIN, "Accept" to "*/*"))
        val stripped = PngStripDataSource.Factory(http)
        if (cache == null) return stripped
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(stripped)
            .setCacheKeyFactory(CacheKeys.factory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * 123-hdr: main.24playerhd.com answers 200 with an EMPTY body to a playlist request that carries the nya `Origin`
     * (verified 2026-12-05; Referer alone is fine). Every request here gets that Origin by default, so drop it for that host.
     */
    private val DropOriginFor24Player = Interceptor { chain ->
        val req = chain.request()
        chain.proceed(if (req.url.host.endsWith("24playerhd.com")) req.newBuilder().removeHeader("Origin").build() else req)
    }

    fun create(context: Context, okHttp: OkHttpClient, cache: Cache? = null): ExoPlayer {
        val hls = HlsMediaSource.Factory(dataSourceFactory(okHttp, cache))
        val audio = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        return ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(hls)
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                // always the sharpest rendition (4hd has 360p + 1080p): rather wait for buffering than drop to 360p
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setForceHighestSupportedBitrate(true)
                    .build()
            }
    }

    fun mediaItem(manifestUrl: String, title: String, playId: String): MediaItem =
        MediaItem.Builder()
            .setUri(manifestUrl)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setCustomCacheKey(playId)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
}
