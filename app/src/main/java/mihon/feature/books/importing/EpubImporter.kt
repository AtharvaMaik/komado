package mihon.feature.books.importing

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.manga.interactor.ImportEpub
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.EpubConflict
import tachiyomi.source.local.EpubProblem
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// The book reader maps the whole file into memory, and even illustrated books are far smaller
private const val MAX_FILE_BYTES = 512L * 1024 * 1024
private const val MAX_FILES = 1000
private const val MAX_FOLDER_DEPTH = 6

data class EpubImportState(
    val progress: Progress? = null,
    val question: Question? = null,
    val report: Report? = null,
    val open: Open? = null,
) {
    sealed interface Progress {
        /** Reading the files, or looking through a folder for them. */
        data object Preparing : Progress

        /** [current] counts from 1. */
        data class Importing(val current: Int, val total: Int) : Progress
    }

    sealed interface Question {
        data object StorageFolder : Question
        data class Conflict(val title: String) : Question
    }

    sealed interface Report {
        data class Failed(val book: FailedEpub) : Report
        data class Finished(val summary: EpubImportSummary) : Report
    }

    /** A single book to show, in the reader when [chapterId] is given and on its entry page otherwise. */
    data class Open(val mangaId: Long, val chapterId: Long?)
}

/** Imports epubs from the device. It outlives the screens and activities that start imports. */
@Inject
@SingleIn(AppScope::class)
class EpubImporter(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val context: Context,
    private val storageManager: StorageManager,
    private val importEpub: ImportEpub,
) {

    val state: StateFlow<EpubImportState>
        field = MutableStateFlow(EpubImportState())

    private val jobs = mutableSetOf<Job>()

    // Requests are handled one after another, so there's only ever one progress and one question
    private val queue = Mutex()
    private var folderAnswer: CompletableDeferred<Boolean>? = null
    private var conflictAnswer: CompletableDeferred<EpubConflict?>? = null

    private val stagingDirectory by lazy {
        File(context.cacheDir, "epub_imports").apply {
            // Left over from a run that ended mid import
            deleteRecursively()
        }
    }

    /**
     * Imports the books at [uris]. A single one is then opened, in the reader when it came [fromOtherApp].
     */
    fun importFiles(uris: List<Uri>, fromOtherApp: Boolean) {
        if (uris.isEmpty()) return
        val files = uris.take(MAX_FILES)
        launchImport { directory ->
            // What another app shares can only be read while the activity it was sent to lives, so all of it is
            // copied before anything else
            val staged = if (fromOtherApp) {
                showPreparing()
                files.mapIndexed { index, uri -> stage(uri, File(directory, "$index")) }
            } else {
                null
            }
            suspend fun book(index: Int) = staged?.get(index) ?: stage(files[index], File(directory, "$index"))

            queue.withLock {
                showPreparing()
                if (!awaitStorageFolder()) return@withLock
                if (files.size == 1) {
                    importSingle(book(0), openInReader = fromOtherApp)
                } else {
                    importAll(files.size, ::book)
                }
            }
        }
    }

    /** Imports every epub in the folder [tree] and its subfolders. */
    fun importFolder(tree: Uri) {
        launchImport { directory ->
            queue.withLock {
                showPreparing()
                if (!awaitStorageFolder()) return@withLock
                val files = findInFolder(tree)
                if (files.isEmpty()) {
                    state.update { it.copy(report = EpubImportState.Report.Finished(EpubImportSummary())) }
                } else {
                    importAll(files.size) { stage(files[it], File(directory, "$it")) }
                }
            }
        }
    }

    /** Stops after the book being imported, and forgets the requests waiting. */
    fun cancel() {
        synchronized(jobs) { jobs.toList() }.forEach { it.cancel() }
    }

    fun answerStorageFolder(picked: Boolean) {
        folderAnswer?.complete(picked)
    }

    /** A null [choice] leaves the book out. */
    fun resolveConflict(choice: EpubConflict?) {
        conflictAnswer?.complete(choice)
    }

    fun dismissReport() {
        state.update { it.copy(report = null) }
    }

    fun onOpened() {
        state.update { it.copy(open = null) }
    }

    private fun launchImport(block: suspend CoroutineScope.(directory: File) -> Unit) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val directory = withContext(Dispatchers.IO) { File(stagingDirectory, UUID.randomUUID().toString()) }
            try {
                block(directory)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                report(FailedEpub("", EpubImportError.Failed))
            } finally {
                val _ = withContext(NonCancellable + Dispatchers.IO) { directory.deleteRecursively() }
            }
        }
        synchronized(jobs) { jobs.add(job) }
        job.invokeOnCompletion {
            val isIdle = synchronized(jobs) {
                jobs.remove(job)
                jobs.isEmpty()
            }
            if (isIdle) state.update { it.copy(progress = null, question = null) }
        }
        job.start()
    }

    private fun showPreparing() {
        state.update { if (it.progress == null) it.copy(progress = EpubImportState.Progress.Preparing) else it }
    }

    private suspend fun hasStorageFolder(): Boolean = withContext(Dispatchers.IO) {
        storageManager.getLocalSourceDirectory() != null
    }

    private suspend fun awaitStorageFolder(): Boolean {
        if (hasStorageFolder()) return true
        val answer = CompletableDeferred<Boolean>()
        folderAnswer = answer
        state.update { it.copy(progress = null, question = EpubImportState.Question.StorageFolder) }
        val picked = try {
            answer.await()
        } finally {
            state.update { it.copy(question = null) }
        }
        if (!picked) return false

        showPreparing()
        // The storage manager notices the new folder a moment after it's picked
        val isReady = withTimeoutOrNull(5.seconds) {
            while (!hasStorageFolder()) delay(100.milliseconds)
            true
        } == true
        if (!isReady) report(FailedEpub("", EpubImportError.NoFolder))
        return isReady
    }

    private suspend fun importSingle(book: StagedEpub, openInReader: Boolean) {
        val file = when (book) {
            is StagedEpub.Broken -> return report(FailedEpub(book.name, book.error))
            is StagedEpub.Ready -> book.file
        }
        state.update { it.copy(progress = EpubImportState.Progress.Importing(1, 1)) }
        var onConflict = EpubConflict.Ask
        while (true) {
            val result = try {
                importEpub(file.toUri(), onConflict)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                return report(FailedEpub(book.name, EpubImportError.Failed))
            }
            when (result) {
                is ImportEpub.Result.Imported -> {
                    val open = EpubImportState.Open(result.manga.id, result.chapterId.takeIf { openInReader })
                    state.update { it.copy(open = open) }
                    return
                }
                is ImportEpub.Result.Exists -> onConflict = askAboutConflict(result.title) ?: return
                is ImportEpub.Result.Rejected -> return report(FailedEpub(book.name, result.problem.toError()))
                ImportEpub.Result.NoFolder -> return report(FailedEpub(book.name, EpubImportError.NoFolder))
            }
        }
    }

    private suspend fun askAboutConflict(title: String): EpubConflict? {
        val answer = CompletableDeferred<EpubConflict?>()
        conflictAnswer = answer
        state.update { it.copy(progress = null, question = EpubImportState.Question.Conflict(title)) }
        return try {
            answer.await()
        } finally {
            state.update { it.copy(question = null) }
        }
    }

    private suspend fun importAll(total: Int, book: suspend (Int) -> StagedEpub) {
        var summary = EpubImportSummary()
        try {
            repeat(total) { index ->
                // Files copied beforehand leave no other point where cancelling is noticed
                currentCoroutineContext().ensureActive()
                state.update { it.copy(progress = EpubImportState.Progress.Importing(index + 1, total)) }
                val staged = book(index)
                // Keeps count of the book that was being imported when cancelled
                withContext(NonCancellable) {
                    summary = importInto(summary, staged)
                }
            }
        } finally {
            if (summary.total > 0) state.update { it.copy(report = EpubImportState.Report.Finished(summary)) }
        }
    }

    private suspend fun importInto(summary: EpubImportSummary, book: StagedEpub): EpubImportSummary {
        val file = when (book) {
            is StagedEpub.Broken -> return summary.withFailure(book.name, book.error)
            is StagedEpub.Ready -> book.file
        }
        return try {
            when (val result = importEpub(file.toUri(), EpubConflict.KeepBoth)) {
                is ImportEpub.Result.Imported -> summary.withImported(result.alreadyThere)
                is ImportEpub.Result.Rejected -> summary.withFailure(book.name, result.problem.toError())
                is ImportEpub.Result.Exists -> summary.withFailure(book.name, EpubImportError.Failed)
                ImportEpub.Result.NoFolder -> summary.withFailure(book.name, EpubImportError.NoFolder)
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            summary.withFailure(book.name, EpubImportError.Failed)
        } finally {
            val _ = withContext(Dispatchers.IO) { file.delete() }
        }
    }

    private fun report(book: FailedEpub) {
        state.update { it.copy(report = EpubImportState.Report.Failed(book)) }
    }

    private suspend fun findInFolder(tree: Uri): List<Uri> = withContext(Dispatchers.IO) {
        val root = UniFile.fromUri(context, tree) ?: error("Failed to open $tree")
        findEpubFiles(
            root = root,
            maxDepth = MAX_FOLDER_DEPTH,
            maxFiles = MAX_FILES,
            children = {
                ensureActive()
                it.listFiles().orEmpty().toList()
            },
            isDirectory = { it.isDirectory },
            name = { it.name.orEmpty() },
        )
            .map { it.uri }
    }

    /** Copies the file at [uri] into [directory], so it can be read at leisure and from any point in the file. */
    private suspend fun stage(uri: Uri, directory: File): StagedEpub = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        try {
            val input = open(uri) ?: return@withContext StagedEpub.Broken(name, EpubImportError.Unreadable)
            input.use {
                check(directory.mkdirs()) { "Failed to create $directory" }
                // The file's name stands in for the title of a book that declares none
                val baseName = name.removeSuffix(".epub").removeSuffix(".EPUB")
                val target = File(directory, "${DiskUtil.buildValidFilename(baseName, maxBytes = 200)}.epub")
                target.outputStream().use { output -> copyAtMost(it, output, MAX_FILE_BYTES) { ensureActive() } }
                StagedEpub.Ready(name, target)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TooLargeException) {
            StagedEpub.Broken(name, EpubImportError.TooLarge)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            StagedEpub.Broken(name, EpubImportError.Unreadable)
        }
    }

    /** Opens a Uri that any app may have sent, refusing those that lead to the app's own private files. */
    private fun open(uri: Uri): InputStream? {
        return when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> {
                val authority = uri.authority ?: return null
                if (isOwnAuthority(authority, context.packageName)) return null
                context.contentResolver.openInputStream(uri)
            }
            ContentResolver.SCHEME_FILE -> {
                val file = File(uri.path ?: return null).canonicalFile
                val privateDirectories = listOf(context, context.createDeviceProtectedStorageContext())
                    .map { it.dataDir.canonicalPath }
                if (isPrivatePath(file.path, privateDirectories)) null else FileInputStream(file)
            }
            else -> null
        }
    }

    private fun displayName(uri: Uri): String {
        val name = if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
                null
            }
        } else {
            null
        }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "book"
    }

    private sealed interface StagedEpub {
        val name: String

        data class Ready(override val name: String, val file: File) : StagedEpub
        data class Broken(override val name: String, val error: EpubImportError) : StagedEpub
    }
}

private fun EpubProblem.toError(): EpubImportError {
    return when (this) {
        EpubProblem.NotEpub -> EpubImportError.NotEpub
        EpubProblem.Damaged -> EpubImportError.Damaged
        EpubProblem.Protected -> EpubImportError.Protected
    }
}
