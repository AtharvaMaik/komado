package mihon.feature.books.book

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.kanade.tachiyomi.util.system.WebViewUtil
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.system.toast
import mihon.data.book.catalogHost
import mihon.data.book.matchesOceanFile
import mihon.data.book.resourceHost
import mihon.domain.book.model.BookFile
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.Buffer
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun OceanDownloadDialog(file: BookFile, finish: (String?) -> Unit) {
    val currentContext = LocalContext.current
    if (!WebViewUtil.supportsWebView(currentContext)) {
        LaunchedEffect(Unit) {
            currentContext.toast(MR.strings.information_webview_required)
            finish(null)
        }
        return
    }
    Dialog(onDismissRequest = { finish(null) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Text(stringResource(MR.strings.book_ocean_download), Modifier.padding(16.dp))
                AndroidView(
                    modifier = Modifier.weight(1f),
                    factory = { context ->
                        WebView(context).apply {
                            setDefaultSettings()
                            settings.setSupportMultipleWindows(false)
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun onRenderProcessGone(
                                    view: WebView,
                                    detail: RenderProcessGoneDetail,
                                ): Boolean {
                                    context.toast(MR.strings.information_webview_crashed)
                                    finish(null)
                                    return true
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): Boolean {
                                    if (!request.isForMainFrame) return false
                                    val target = request.url.toString().toHttpUrlOrNull() ?: return true
                                    if (!target.resourceHost()) return true
                                    // Keep catalog links from switching books during verification.
                                    return target.catalogHost() && request.hasGesture() &&
                                        target.encodedPath.endsWith("/")
                                }
                            }
                            setDownloadListener { url, _, disposition, mime, _ ->
                                val address = url?.toHttpUrlOrNull()
                                val expected = file.form.getValue("filename")
                                if (address?.matchesOceanFile(expected, disposition, mime) == true) {
                                    finish(url)
                                } else {
                                    context.toast(MR.strings.book_error_not_epub)
                                }
                            }
                            val body = FormBody.Builder().apply {
                                file.form.forEach { (key, value) -> add(key, value) }
                            }.build()
                            val buffer = Buffer()
                            body.writeTo(buffer)
                            postUrl(file.url, buffer.readByteArray())
                        }
                    },
                    onRelease = { it.destroy() },
                )
                TextButton(onClick = { finish(null) }) { Text(stringResource(MR.strings.action_cancel)) }
            }
        }
    }
}
