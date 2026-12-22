package mihon.data.book

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.model.BookFeed
import mihon.domain.book.repository.BookCatalogRepository
import mihon.domain.book.service.bookAuthorization
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getAndSet
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val MAX_FEED_BYTES = 5L * 1024 * 1024
private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class BookCatalogRepositoryImpl(
    context: Context,
    private val network: NetworkHelper,
    private val preferenceStore: PreferenceStore,
    private val json: Json,
) : BookCatalogRepository {

    private val ocean by lazy {
        OceanOfPdfSource(network.client.oceanClient(context)) { url, fresh ->
            readOceanPage(context, url, fresh)
        }
    }

    // Private because some servers put a key in the address
    private val addedCatalogs = catalogs(Preference.privateKey("book_catalogs"))

    init {
        // Where they were before, and where a backup from then puts them
        val exposed = catalogs("book_catalogs")
        if (exposed.isSet()) {
            addedCatalogs.getAndSet { current -> (current + exposed.get()).distinctBy { it.id } }
            exposed.delete()
        }
    }

    private fun catalogs(key: String): Preference<List<BookCatalog>> = preferenceStore.getObjectFromString(
        key = key,
        defaultValue = emptyList(),
        serializer = { json.encodeToString(it) },
        deserializer = { json.decodeFromString<List<BookCatalog>>(it) },
    )

    // Entry ids only mean something on this device, so they stay out of backups
    private val downloadedBooks: Preference<Map<String, Long>> = preferenceStore.getObjectFromString(
        key = Preference.appStateKey("downloaded_books"),
        defaultValue = emptyMap(),
        serializer = { json.encodeToString(it) },
        deserializer = { json.decodeFromString<Map<String, Long>>(it) },
    )

    // Kept as app state, which no backup includes, not even one with sensitive settings
    private fun password(catalogId: String) = preferenceStore.getString(
        Preference.appStateKey("book_catalog_password_$catalogId"),
    )

    override fun getCatalogs(): Flow<List<BookCatalog>> {
        return addedCatalogs.changes().map { BookCatalog.BuiltIn + it }
    }

    override fun getCatalog(id: String): BookCatalog? {
        return (BookCatalog.BuiltIn + addedCatalogs.get()).firstOrNull { it.id == id }
    }

    override fun getPassword(catalogId: String): String? {
        return password(catalogId).get().ifEmpty { null }
    }

    override fun saveCatalog(catalog: BookCatalog, password: String?) {
        if (password.isNullOrEmpty()) {
            password(catalog.id).delete()
        } else {
            password(catalog.id).set(password)
        }
        addedCatalogs.getAndSet { catalogs ->
            if (catalogs.any { it.id == catalog.id }) {
                catalogs.map { if (it.id == catalog.id) catalog else it }
            } else {
                catalogs + catalog
            }
        }
    }

    override fun removeCatalog(catalogId: String) {
        password(catalogId).delete()
        addedCatalogs.getAndSet { catalogs -> catalogs.filterNot { it.id == catalogId } }
    }

    override suspend fun getFeed(
        catalog: BookCatalog,
        url: String,
        password: String?,
        fresh: Boolean,
    ): BookFeed = withContext(Dispatchers.IO) {
        if (catalog == BookCatalog.OceanOfPdf) {
            reportingErrors { ocean.feed(url, fresh) }
        } else {
            fetch(catalog, url, password, fresh) { content, finalUrl -> parseBookFeed(content, finalUrl) }
        }
    }

    override suspend fun getSearchTemplate(catalog: BookCatalog, url: String, password: String?): String? {
        return withContext(Dispatchers.IO) {
            fetch(catalog, url, password, fresh = false) { content, finalUrl ->
                parseSearchDescription(content, finalUrl)
            }
        }
    }

    override suspend fun download(
        catalog: BookCatalog,
        url: String,
        target: File,
        onProgress: (Long, Long?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        reportingErrors {
            if (catalog == BookCatalog.OceanOfPdf) {
                ocean.download(url) { call, response, limit ->
                    saveBook(call, response, target, onProgress, limit)
                }
            } else {
                val client = client(catalog, getPassword(catalog.id), callTimeout = Duration.ZERO)
                val request = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()
                val call = client.newCall(request)
                call.await().use { response ->
                    response.requireSuccess()
                    saveBook(call, response, target, onProgress, Long.MAX_VALUE)
                }
            }
        }
    }

    private suspend fun saveBook(
        call: Call,
        response: Response,
        target: File,
        onProgress: (Long, Long?) -> Unit,
        limit: Long,
    ) {
        val total = response.body.contentLength().takeIf { it > 0 }
        if (total != null && total > limit) throw BookCatalogException(BookCatalogError.TooLarge)
        coroutineScope {
            // Reading blocks, so cancelling has to close the connection under it
            val canceller = launch {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
            var received = 0L
            response.body.byteStream().use { input ->
                target.outputStream().use { output ->
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (received + count > limit) throw BookCatalogException(BookCatalogError.TooLarge)
                        try {
                            output.write(buffer, 0, count)
                        } catch (e: IOException) {
                            throw BookCatalogException(BookCatalogError.Storage, e)
                        }
                        received += count
                        onProgress(received, total)
                    }
                }
            }
            canceller.cancel()
        }
    }

    override fun getDownloadedBooks(): Flow<Map<String, Long>> = downloadedBooks.changes()

    override fun setDownloadedBook(bookKey: String, mangaId: Long) {
        downloadedBooks.getAndSet { it + (bookKey to mangaId) }
    }

    private fun client(catalog: BookCatalog, password: String?, callTimeout: Duration): OkHttpClient {
        return network.client.newBuilder()
            .callTimeout(callTimeout)
            // Runs for every redirect too, so the login never follows one to another host
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                if (catalog.username == null) return@addNetworkInterceptor chain.proceed(request)
                val authorization = bookAuthorization(catalog, password, request.url.toString())
                val builder = request.newBuilder().removeHeader("Authorization")
                if (authorization != null) builder.header("Authorization", authorization)
                chain.proceed(builder.build())
            }
            .build()
    }

    private suspend fun <T> fetch(
        catalog: BookCatalog,
        url: String,
        password: String?,
        fresh: Boolean,
        parse: (ByteArray, String) -> T,
    ): T = reportingErrors {
        val cacheControl = if (fresh) {
            CacheControl.FORCE_NETWORK
        } else {
            CacheControl.Builder().maxAge(10.minutes).build()
        }
        val request = Request.Builder().url(url).cacheControl(cacheControl).build()
        client(catalog, password, callTimeout = 1.minutes).newCall(request).await().use { response ->
            response.requireSuccess()
            val source = response.body.source()
            if (source.request(MAX_FEED_BYTES + 1)) throw BookCatalogException(BookCatalogError.TooLarge)
            // Relative links are relative to where redirects ended up
            parse(source.buffer.readByteArray(), response.request.url.toString())
        }
    }

    private fun Response.requireSuccess() {
        if (isSuccessful) return
        val error = when (code) {
            401, 403 -> BookCatalogError.Login
            404, 410 -> BookCatalogError.NotFound
            else -> BookCatalogError.Server
        }
        throw BookCatalogException(error)
    }

    private inline fun <T> reportingErrors(block: () -> T): T {
        return try {
            block()
        } catch (e: IOException) {
            val causes = generateSequence<Throwable>(e) { it.cause }
            val error = causes.firstNotNullOfOrNull { cause ->
                when (cause) {
                    is SSLException -> BookCatalogError.Insecure
                    is UnknownHostException, is ConnectException -> BookCatalogError.Unreachable
                    is InterruptedIOException -> BookCatalogError.Timeout
                    is SocketException -> BookCatalogError.Unreachable
                    else -> null
                }
            } ?: BookCatalogError.Unreachable
            throw BookCatalogException(error, e)
        } catch (e: IllegalArgumentException) {
            // An address OkHttp can't request
            throw BookCatalogException(BookCatalogError.NotACatalog, e)
        }
    }
}
