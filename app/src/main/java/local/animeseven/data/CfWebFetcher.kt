package local.animeseven.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OkHttp cookie jar backed by the WebView's CookieManager, so Cloudflare clearance cookies are shared. */
class WebViewCookieJar : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val cm = CookieManager.getInstance()
        for (c in cookies) cm.setCookie(url.toString(), c.toString())
        cm.flush()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val header = CookieManager.getInstance().getCookie(url.toString()) ?: return emptyList()
        return header.split(";").mapNotNull { Cookie.parse(url, it.trim()) }
    }
}

/** Loads a URL in a hidden WebView, waits out the Cloudflare "Just a moment..." challenge, returns the DOM HTML. */
class CfWebFetcher(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    suspend fun fetch(url: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val webView = createWebView()
            var finished = false
            val startedAt = System.currentTimeMillis()

            fun finish(result: Result<String>) {
                if (finished) return
                finished = true
                main.removeCallbacksAndMessages(null)
                try {
                    CookieManager.getInstance().flush()
                    webView.stopLoading()
                    webView.destroy()
                } catch (_: Throwable) {
                }
                if (cont.isActive) {
                    result.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
                }
            }

            fun readHtml() {
                webView.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                    val html = decodeJsString(raw)
                    if (html.isEmpty()) {
                        finish(Result.failure(AnimeSevenException(ErrorKind.Parse, "empty document from WebView")))
                    } else {
                        finish(Result.success(html))
                    }
                }
            }

            fun poll() {
                if (finished) return
                webView.evaluateJavascript("document.title") { raw ->
                    if (finished) return@evaluateJavascript
                    val title = decodeJsString(raw)
                    val challenged = title.isEmpty() || title.startsWith("Just a moment", ignoreCase = true)
                    when {
                        !challenged -> readHtml()
                        System.currentTimeMillis() - startedAt > TIMEOUT_MS ->
                            finish(Result.failure(AnimeSevenException(ErrorKind.Blocked, "Cloudflare challenge timed out")))
                        else -> main.postDelayed({ poll() }, POLL_MS)
                    }
                }
            }

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, u: String?) {
                    if (!finished) main.post { poll() }
                }
            }
            cont.invokeOnCancellation {
                main.post {
                    if (!finished) {
                        finished = true
                        main.removeCallbacksAndMessages(null)
                        try {
                            webView.stopLoading()
                            webView.destroy()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
            // Safety net in case onPageFinished never fires.
            main.postDelayed({ poll() }, POLL_MS * 2)
            webView.loadUrl(url)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val wv = WebView(appContext)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = AnimeSevenClient.USER_AGENT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(wv, true)
        }
        return wv
    }

    companion object {
        const val TIMEOUT_MS = 20_000L
        const val POLL_MS = 500L

        /** evaluateJavascript returns a JSON value; for strings that is a quoted, escaped literal. */
        fun decodeJsString(raw: String?): String {
            if (raw == null || raw == "null") return ""
            return try {
                val el = kotlinx.serialization.json.Json.parseToJsonElement(raw)
                (el as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            } catch (_: Exception) {
                raw.trim('"')
            }
        }
    }
}
