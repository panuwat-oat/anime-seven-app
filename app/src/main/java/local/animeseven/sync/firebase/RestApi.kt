package local.animeseven.sync.firebase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class RestResponse(val code: Int, val body: String)

class RestHttpException(val code: Int, val body: String) : Exception("HTTP $code")

/** Plain HTTP for Firebase; an interface so tests fake it. `send` returns any status; IOException propagates. */
interface RestApi {
    suspend fun send(method: String, url: String, body: String? = null, contentType: String = "application/json"): RestResponse

    /** SSE stream; completes when the server closes it, throws [RestHttpException] on a non-200 start. */
    fun stream(url: String): Flow<SseEvent>
}

class OkHttpRestApi(private val okHttp: OkHttpClient) : RestApi {
    // The shared client carries the WebView cookie jar (Cloudflare cookies for the anime sites); Firebase needs none,
    // and a big WebView cookie header made Google's servers drop the sign-in call on a long-used phone.
    // IPv4 first: OkHttp 4 tries addresses in DNS order with no happy-eyeballs, and on a phone whose IPv6 route is dead
    // each AAAA address burns the 10 s connect timeout, so googleapis calls hit the 15 s call timeout (api.github.com has no AAAA).
    private val base = okHttp.newBuilder().cookieJar(CookieJar.NO_COOKIES).dns(object : Dns { override fun lookup(hostname: String) = ipv4First(Dns.SYSTEM.lookup(hostname)) }).build()
    // Normal calls: 10 s connect / 15 s call. Streams: no call timeout, 90 s read (RTDB keep-alive is every 30 s).
    private val calls = base.newBuilder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS).build()
    private val streams = base.newBuilder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS).build()

    override suspend fun send(method: String, url: String, body: String?, contentType: String): RestResponse = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).method(method, body?.toRequestBody(contentType.toMediaType())).build()
        calls.newCall(req).execute().use { RestResponse(it.code, it.body?.string().orEmpty()) }
    }

    override fun stream(url: String): Flow<SseEvent> = callbackFlow {
        val call = streams.newCall(Request.Builder().url(url).header("Accept", "text/event-stream").build())
        launch(Dispatchers.IO) {
            try {
                call.execute().use { resp ->
                    if (resp.code != 200) throw RestHttpException(resp.code, resp.body?.string().orEmpty())
                    val source = resp.body!!.source()
                    // Blocking send = backpressure on the IO thread; a closed channel (collector cancelled) ends the loop.
                    for (e in parseSse(generateSequence { source.readUtf8Line() })) if (trySendBlocking(e).isFailure) break
                }
                close()
            } catch (e: Throwable) {
                close(e)
            }
        }
        awaitClose { call.cancel() }
    }
}

internal fun ipv4First(addrs: List<InetAddress>): List<InetAddress> = addrs.sortedBy { it is Inet6Address }
