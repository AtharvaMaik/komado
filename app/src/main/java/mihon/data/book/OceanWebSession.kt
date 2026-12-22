package mihon.data.book

import android.content.Context
import android.util.Base64
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import eu.kanade.tachiyomi.util.system.WebViewUtil
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val readers = Semaphore(2)

// Keep page requests in the browser session that the user verified. Do not run page
// scripts or follow links while reading a catalog document.
internal suspend fun readOceanPage(context: Context, url: String, fresh: Boolean, cover: Boolean = false): String {
    if (url.toHttpUrlOrNull()?.catalogHost() != true) throw BookCatalogException(BookCatalogError.Insecure)
    val result = readers.withPermit {
        withContext(Dispatchers.Main) {
            if (!WebViewUtil.supportsWebView(context)) throw BookCatalogException(BookCatalogError.Unreachable)
            val view = WebView(context)
            val answer = CompletableDeferred<String>()
            fun fail(reason: BookCatalogError) {
                answer.completeExceptionally(BookCatalogException(reason))
            }
            try {
                view.settings.apply {
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkImage = !cover
                    if (fresh) cacheMode = WebSettings.LOAD_NO_CACHE
                }
                view.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        return !request.isForMainFrame ||
                            request.url.toString().toHttpUrlOrNull()?.catalogHost() != true
                    }

                    override fun onReceivedHttpError(
                        view: WebView,
                        request: WebResourceRequest,
                        errorResponse: WebResourceResponse,
                    ) {
                        if (!request.isForMainFrame) return
                        val challenge = errorResponse.responseHeaders.orEmpty().any { (key, value) ->
                            key.equals("cf-mitigated", true) && value.equals("challenge", true)
                        }
                        fail(oceanPageError(url, errorResponse.statusCode, challenge))
                    }

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) fail(BookCatalogError.Unreachable)
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        fail(BookCatalogError.Unreachable)
                        return true
                    }

                    override fun onPageFinished(view: WebView, finished: String) {
                        if (answer.isCompleted || finished.toHttpUrlOrNull()?.catalogHost() != true) return
                        view.setDefaultSettings()
                        val script = if (cover) COVER_SCRIPT else PAGE_SCRIPT
                        view.evaluateJavascript(script) { encoded ->
                            if (encoded == null || encoded == "null") {
                                fail(BookCatalogError.SourceChanged)
                            } else {
                                answer.complete(encoded)
                            }
                        }
                    }
                }
                view.loadUrl(url)
                withTimeoutOrNull(30000) { answer.await() } ?: throw BookCatalogException(BookCatalogError.Timeout)
            } finally {
                view.destroy()
            }
        }
    }
    return Json.decodeFromString<String>(result)
}

internal suspend fun oceanCover(context: Context, url: String): ByteArray = withContext(Dispatchers.IO) {
    val image = readOceanPage(context, url, fresh = false, cover = true)
    Base64.decode(image.substringAfter(','), Base64.DEFAULT)
}

private const val PAGE_SCRIPT = """
    (() => {
        const html = document.documentElement.outerHTML;
        return html.length <= 5242880 ? html : null;
    })()
"""

private const val COVER_SCRIPT = """
    (() => {
        const image = document.images[0];
        if (!image || !image.naturalWidth || image.naturalWidth * image.naturalHeight > 8000000) return null;
        const canvas = document.createElement('canvas');
        canvas.width = image.naturalWidth;
        canvas.height = image.naturalHeight;
        canvas.getContext('2d').drawImage(image, 0, 0);
        return canvas.toDataURL('image/jpeg', 0.94);
    })()
"""
