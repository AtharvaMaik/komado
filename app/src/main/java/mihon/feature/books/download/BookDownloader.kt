package mihon.feature.books.download

import android.content.Context
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.archive.epubReader
import mihon.core.metro.AppCoroutineScope
import mihon.domain.book.interactor.DownloadBookFile
import mihon.domain.book.interactor.SetDownloadedBook
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.service.LibraryBooks
import mihon.domain.book.service.chooseBookFile
import mihon.domain.manga.interactor.ImportEpub
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.EpubConflict
import java.io.File
import java.util.UUID

private const val MAX_PARALLEL_DOWNLOADS = 3

sealed interface BookDownload {
    data object Queued : BookDownload

    /** [progress] is from 0 to 1, or null while the size isn't known. */
    data class Downloading(val progress: Float?) : BookDownload

    data object Importing : BookDownload

    /** Waiting to hear what to do with the book already in the library under [title]. */
    data class Conflict(val title: String) : BookDownload

    data class Failed(val error: BookDownloadError) : BookDownload
}

sealed interface BookDownloadError {
    data class Catalog(val error: BookCatalogError) : BookDownloadError
    data object NotABook : BookDownloadError
    data object NoFolder : BookDownloadError
    data object Import : BookDownloadError
}

/** Downloads books into the library. It outlives the screens that start downloads. */
@Inject
@SingleIn(AppScope::class)
class BookDownloader(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val context: Context,
    private val storageManager: StorageManager,
    private val downloadBookFile: DownloadBookFile,
    private val setDownloadedBook: SetDownloadedBook,
    private val importEpub: ImportEpub,
) {

    /** Downloads under way or in need of attention, by [LibraryBooks.libraryKey]. */
    val downloads: StateFlow<Map<String, BookDownload>>
        field = MutableStateFlow<Map<String, BookDownload>>(emptyMap())

    private val lock = Any()
    private val jobs = HashMap<String, Job>()
    private val conflictingFiles = HashMap<String, File>()
    private val permits = Semaphore(MAX_PARALLEL_DOWNLOADS)

    // Imports pick a free folder name, so two at once could pick the same one
    private val importing = Mutex()

    private val directory by lazy {
        File(context.cacheDir, "book_downloads").apply {
            // Left over from a run that ended mid download
            deleteRecursively()
        }
    }

    suspend fun hasLibraryFolder(): Boolean = withContext(Dispatchers.IO) {
        storageManager.getLocalSourceDirectory() != null
    }

    fun start(catalog: BookCatalog, book: Book) {
        val bookFile = chooseBookFile(book.downloads) ?: return
        val key = LibraryBooks.libraryKey(catalog.id, book)
        launchFor(key, BookDownload.Queued) {
            // The name stands in for the title of a book that declares none
            val target = withContext(Dispatchers.IO) {
                val folder = File(directory, UUID.randomUUID().toString()).apply { mkdirs() }
                File(folder, "${DiskUtil.buildValidFilename(book.title)}.epub")
            }
            val job = currentCoroutineContext().job
            var isKept = false
            try {
                permits.withPermit {
                    setState(key, BookDownload.Downloading(null))
                    var lastPercent = -1
                    downloadBookFile.await(catalog, bookFile.url, target) { received, total ->
                        val size = total ?: bookFile.length ?: return@await
                        val percent = (received * 100 / size).toInt().coerceIn(0, 99)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            setState(key, BookDownload.Downloading(percent / 100f), job)
                        }
                    }
                }
                if (!isEpub(target)) {
                    fail(key, BookDownloadError.NotABook)
                } else {
                    isKept = import(key, target, EpubConflict.Ask)
                }
            } finally {
                if (!isKept) delete(target)
            }
        }
    }

    /** Stops the download of [key], or forgets its failure. */
    fun cancel(key: String) {
        synchronized(lock) {
            jobs.remove(key)?.cancel()
            conflictingFiles.remove(key)?.let { file -> scope.launch { delete(file) } }
            downloads.update { it - key }
        }
    }

    fun resolveConflict(key: String, onConflict: EpubConflict) {
        val file = synchronized(lock) { conflictingFiles.remove(key) } ?: return
        launchFor(key, BookDownload.Importing) {
            var isKept = false
            try {
                isKept = import(key, file, onConflict)
            } finally {
                if (!isKept) delete(file)
            }
        }
    }

    private fun launchFor(key: String, initial: BookDownload, block: suspend () -> Unit) {
        synchronized(lock) {
            if (jobs[key]?.isActive == true || key in conflictingFiles) return
            downloads.update { it + (key to initial) }
            jobs[key] = scope.launch {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BookCatalogException) {
                    logcat(LogPriority.ERROR, e)
                    fail(key, BookDownloadError.Catalog(e.error))
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                    fail(key, BookDownloadError.Import)
                }
            }
        }
    }

    /** Returns whether [file] is still needed, to import once the conflict is settled. */
    private suspend fun import(key: String, file: File, onConflict: EpubConflict): Boolean {
        currentCoroutineContext().ensureActive()
        setState(key, BookDownload.Importing)
        // Half an import would leave a broken entry behind, so it isn't cancelled
        val result = withContext(NonCancellable) {
            importing.withLock { importEpub(file.toUri(), onConflict) }
        }
        return when (result) {
            is ImportEpub.Result.Imported -> {
                setDownloadedBook.await(key, result.manga.id)
                downloads.update { it - key }
                false
            }
            is ImportEpub.Result.Exists -> synchronized(lock) {
                conflictingFiles[key] = file
                downloads.update { it + (key to BookDownload.Conflict(result.title)) }
                true
            }
            ImportEpub.Result.NoFolder -> {
                fail(key, BookDownloadError.NoFolder)
                false
            }
        }
    }

    private suspend fun fail(key: String, error: BookDownloadError) {
        setState(key, BookDownload.Failed(error))
    }

    /** Sets the state of a download unless it has been cancelled. */
    private suspend fun setState(key: String, state: BookDownload) {
        setState(key, state, currentCoroutineContext().job)
    }

    private fun setState(key: String, state: BookDownload, job: Job?) {
        synchronized(lock) {
            if (job?.isActive == true && jobs[key] === job) downloads.update { it + (key to state) }
        }
    }

    private suspend fun isEpub(file: File): Boolean = withContext(Dispatchers.IO) {
        try {
            UniFile.fromFile(file)!!.epubReader(context).use { epub ->
                epub.packageDocument.select("*|item").isNotEmpty()
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.WARN, e)
            false
        }
    }

    /** Deletes a downloaded file along with the folder made for it. */
    private suspend fun delete(file: File) {
        val _ = withContext(NonCancellable + Dispatchers.IO) { file.parentFile?.deleteRecursively() }
    }
}
