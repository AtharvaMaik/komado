package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.tachiyomi.ui.reader.epub.BookChapter
import eu.kanade.tachiyomi.ui.reader.epub.BookProgressSaver
import eu.kanade.tachiyomi.ui.reader.epub.EpubPublicationOpener
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import eu.kanade.tachiyomi.ui.reader.epub.bookChapters
import eu.kanade.tachiyomi.ui.reader.epub.chapterAt
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.Content
import org.readium.r2.shared.publication.services.content.TextContentTokenizer
import org.readium.r2.shared.publication.services.content.content
import org.readium.r2.shared.publication.services.positionsByReadingOrder
import org.readium.r2.shared.util.Language
import org.readium.r2.shared.util.tokenizer.TextUnit
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.i18n.MR
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** A voice of the phone's text-to-speech engine that works offline. */
@Immutable
data class VoiceOption(val name: String, val label: String)

/** What is being read aloud. */
@Immutable
data class ReadAloudState(
    val mangaId: Long,
    val chapterId: Long,
    val title: String = "",
    val chapterTitle: String = "",
    val incognito: Boolean = false,
    val playing: Boolean = true,
    /** Where the sentence being read is, once one is. */
    val sentence: Locator? = null,
    val speed: Float = 1f,
    val voices: List<VoiceOption> = emptyList(),
    val voice: String? = null,
    val sleep: SleepOption = SleepOption.Off,
    val sleepMinutesLeft: Int? = null,
)

private class Sentence(val text: String, val locator: Locator, val resource: Int)

/**
 * Reads a book aloud with the phone's text-to-speech engine, a sentence at a time, saving the position as it goes. It
 * opens the book itself, so it keeps going after the reader closes. [ReadAloudService] keeps the app alive for it and
 * ends with it. Call it on the main thread.
 */
@OptIn(ExperimentalReadiumApi::class)
@Inject
@SingleIn(AppScope::class)
class ReadAloudPlayer(
    private val context: Context,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getManga: GetManga,
    private val getChapter: GetChapter,
    private val localSource: LocalSource,
    private val publicationOpener: EpubPublicationOpener,
    private val saver: BookProgressSaver,
    private val preferences: EpubReaderPreferences,
    private val getIncognitoState: GetIncognitoState,
    basePreferences: BasePreferences,
) {
    private val mutableState = MutableStateFlow<ReadAloudState?>(null)
    val state = mutableState.asStateFlow()

    private var session: Session? = null

    init {
        // As the reader does, don't carry what was opened in incognito mode past it
        appScope.launch(Dispatchers.Main) {
            basePreferences.incognitoMode.changes()
                .drop(1)
                .collect { if (!it && state.value?.incognito == true) stop() }
        }
    }

    /**
     * Reads the book from [from]. Sentences [isBehind] says are before the page are skipped at the start.
     */
    fun start(mangaId: Long, chapterId: Long, from: Locator, isBehind: suspend (Locator) -> Boolean) {
        stop()
        val speed = preferences.readAloudSpeed.get() / 100f
        mutableState.value = ReadAloudState(mangaId, chapterId, speed = speed)
        session = Session(mangaId, chapterId).also { it.open(from, isBehind) }
        ContextCompat.startForegroundService(context, Intent(context, ReadAloudService::class.java))
    }

    fun toggle() {
        if (state.value?.playing == true) pause() else play()
    }

    fun play() {
        if (state.value?.playing != false) return
        mutableState.update { it?.copy(playing = true) }
        session?.restart()
    }

    fun pause() {
        if (state.value?.playing != true) return
        mutableState.update { it?.copy(playing = false) }
        session?.restart()
    }

    /** Carries on from [from] instead, such as after jumping elsewhere in the book. */
    fun seek(from: Locator, isBehind: suspend (Locator) -> Boolean) {
        if (session == null) return
        mutableState.update { it?.copy(playing = true) }
        session?.seek(from, isBehind)
    }

    fun next() {
        session?.restart { queue -> queue.next() }
    }

    fun previous() {
        session?.restart { queue -> queue.previous() }
    }

    fun setSpeed(speed: Float) {
        preferences.readAloudSpeed.set((speed * 100).roundToInt())
        mutableState.update { it?.copy(speed = speed) }
        sayAgain()
    }

    fun setVoice(name: String) {
        preferences.readAloudVoice.set(name)
        mutableState.update { it?.copy(voice = name) }
        sayAgain()
    }

    /** Paused, a change waits for play, so it can't move the saved position back. */
    private fun sayAgain() {
        if (state.value?.playing == true) session?.restart()
    }

    fun setSleepTimer(option: SleepOption) {
        session?.setSleepTimer(option)
    }

    fun stop() {
        val stopped = session ?: return
        session = null
        mutableState.value = null
        stopped.close()
    }

    /** One book being read, from opening it to closing it. */
    private inner class Session(private val mangaId: Long, private val chapterId: Long) {
        private var job: Job? = null

        /** Held by the one job that may use the book and the engine, as a cancelled one can take a moment to end. */
        private val reading = Mutex()

        /** Moves still to be made, kept when the job that was to make them is replaced, as by tapping next twice. */
        private val moves = ArrayDeque<suspend (SentenceQueue<Sentence>) -> Unit>()
        private var timerJob: Job? = null
        private var engine: TextToSpeech? = null
        private var publication: Publication? = null
        private var queue: SentenceQueue<Sentence>? = null
        private var queueLanguage: Language? = null
        private var chapters: List<BookChapter> = emptyList()
        private var places: List<List<BookPlace>> = emptyList()
        private var incognito = false
        private var playingSince: Duration? = null
        private var utterance: CompletableDeferred<Boolean>? = null
        private var utteranceId = 0

        /** Whether there was anything to read, without which reaching the end doesn't mean the book was read. */
        private var foundText = false
        private val timer = SleepTimer(::now)

        /** Held only until the start is found, as it keeps the reader's page alive. */
        private var behind: (suspend (Locator) -> Boolean)? = null

        fun open(from: Locator, isBehind: suspend (Locator) -> Boolean) {
            behind = isBehind
            job = appScope.launch(Dispatchers.Main) {
                reading.withLock {
                    try {
                        if (!prepare(from)) return@launch end()
                        skipBehind()
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        logcat(LogPriority.ERROR, e)
                        context.toast(MR.strings.book_tts_failed)
                        return@launch end()
                    }
                    readOn()
                }
            }
        }

        /** Stops what's being said, applies [move] and carries on from there. */
        fun restart(move: suspend (SentenceQueue<Sentence>) -> Unit = {}) {
            // Still opening, which reads the state once it's done
            if (queue == null) return
            moves += move
            job?.cancel()
            job = appScope.launch(Dispatchers.Main) {
                reading.withLock { readOn() }
            }
        }

        fun seek(from: Locator, isBehind: suspend (Locator) -> Boolean) {
            behind = isBehind
            restart {
                val book = publication ?: return@restart
                val language = queueLanguage ?: return@restart
                queue = sentences(book, from, language) ?: return@restart
                skipBehind()
                // The end of the chapter jumped to, not of the one left behind
                if (timer.option == SleepOption.EndOfChapter) {
                    timer.set(SleepOption.EndOfChapter, chapterOf(queue?.current()?.resource ?: 0))
                }
            }
        }

        fun setSleepTimer(option: SleepOption) {
            timer.set(option, chapterOf(state.value?.sentence))
            mutableState.update { it?.copy(sleep = option, sleepMinutesLeft = minutesLeft()) }
            timerJob?.cancel()
            if (option !is SleepOption.After) return
            timerJob = appScope.launch(Dispatchers.Main) {
                while (true) {
                    val left = timer.remaining() ?: return@launch
                    if (left == Duration.ZERO) break
                    mutableState.update { it?.copy(sleepMinutesLeft = minutesLeft()) }
                    delay(left.coerceAtMost(TIMER_TICK))
                }
                stop()
            }
        }

        fun close() {
            timerJob?.cancel()
            job?.cancel()
            appScope.launch(Dispatchers.Main) {
                reading.withLock {
                    engine?.stop()
                    engine?.shutdown()
                    publication?.close()
                    recordListening()
                }
            }
        }

        private fun end() {
            if (session === this) stop()
        }

        private suspend fun prepare(from: Locator): Boolean {
            val manga = getManga.await(mangaId) ?: return false
            val chapter = getChapter.await(chapterId) ?: return false
            incognito = getIncognitoState.await(manga.source)
            mutableState.update { it?.copy(title = manga.title, incognito = incognito) }

            // Kept as it's opened, so stopping meanwhile still closes it
            withContext(NonCancellable + Dispatchers.IO) {
                val format = localSource.getFormat(chapter.toSChapter())
                val file = (format as? Format.Epub)?.file ?: error("${chapter.url} is not an epub")
                publication = publicationOpener.open(file)
            }
            val book = publication ?: return false
            val positions = withContext(Dispatchers.IO) { book.positionsByReadingOrder() }
            chapters = bookChapters(book, positions)
            places = positions.map { resource ->
                resource.map {
                    BookPlace(it.locations.position ?: 1, it.locations.totalProgression ?: 0.0)
                }
            }

            val language = book.metadata.languages.firstOrNull()
                ?.let(Locale::forLanguageTag)
                ?.takeIf { it.language.isNotEmpty() && it.language != "und" }
                ?: Locale.getDefault()
            if (!prepareEngine(language)) return false

            val spoken = Language(language)
            queueLanguage = spoken
            queue = sentences(book, from, spoken) ?: run {
                context.toast(MR.strings.book_nothing_to_read)
                return false
            }
            return true
        }

        private suspend fun prepareEngine(language: Locale): Boolean {
            val ready = CompletableDeferred<Int>()
            val speech = TextToSpeech(context) { ready.complete(it) }
            engine = speech
            if (ready.await() != TextToSpeech.SUCCESS) {
                context.toast(MR.strings.book_tts_failed)
                return false
            }
            if (speech.setLanguage(language) < TextToSpeech.LANG_AVAILABLE) {
                context.toast(context.stringResource(MR.strings.book_no_voice, language.displayLanguage))
                return false
            }
            speech.setOnUtteranceProgressListener(utteranceListener)

            // Voices that need the internet would send the book to a server
            val offline = installedVoices(speech, language)
            if (offline.isEmpty() && speech.voice?.isNetworkConnectionRequired == true) {
                context.toast(context.stringResource(MR.strings.book_no_voice, language.displayLanguage))
                return false
            }
            val voices = offline.mapIndexed { index, voice ->
                val label = context.stringResource(MR.strings.book_voice_named, voice.locale.displayName, index + 1)
                VoiceOption(voice.name, label)
            }
            val saved = preferences.readAloudVoice.get()
            val current = offline.find { it.name == saved }
                ?: offline.find { it.name == speech.voice?.name }
                ?: offline.firstOrNull()
            mutableState.update { it?.copy(voices = voices, voice = current?.name) }
            return true
        }

        private fun installedVoices(speech: TextToSpeech, language: Locale): List<Voice> {
            // Some engines throw instead of returning no voices
            val all = runCatching { speech.voices }.getOrNull().orEmpty()
            return all
                .filter {
                    it.locale.language == language.language &&
                        !it.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                }
                .sortedWith(compareBy({ it.locale.displayName }, { it.name }))
        }

        private fun sentences(book: Publication, from: Locator, language: Language): SentenceQueue<Sentence>? {
            val forward = book.content(from)?.iterator() ?: return null
            val backward = book.content(from)?.iterator() ?: return null
            val tokenizer = TextContentTokenizer(language, TextUnit.Sentence, overrideContentLanguage = false)
            val resources = book.readingOrder.map { it.href.toString() }

            fun sentencesOf(element: Content.Element): List<Sentence> {
                val texts = tokenizer.tokenize(element).filterIsInstance<Content.TextElement>()
                return texts.flatMap { it.segments }
                    .filter { segment -> segment.text.any(Char::isLetterOrDigit) }
                    .map { segment ->
                        val resource = resources.indexOf(segment.locator.href.toString())
                        Sentence(segment.text, segment.locator, resource)
                    }
            }
            return SentenceQueue(
                forward = {
                    withContext(Dispatchers.IO) { if (forward.hasNext()) sentencesOf(forward.next()) else null }
                },
                backward = {
                    withContext(Dispatchers.IO) {
                        if (backward.hasPrevious()) sentencesOf(backward.previous()) else null
                    }
                },
            )
        }

        /** The first element of a page often starts on the one before, so its first sentences aren't wanted. */
        private suspend fun skipBehind() {
            val sentences = queue ?: return
            val isBehind = behind ?: return
            behind = null
            repeat(MAX_SKIPPED) {
                val sentence = sentences.current() ?: return
                if (!isBehind(sentence.locator)) return
                sentences.next()
            }
        }

        /** Reads from the current sentence while playing, or shows where it is while paused. */
        private suspend fun readOn() {
            var failures = 0
            try {
                while (true) {
                    val move = moves.removeFirstOrNull() ?: break
                    queue?.let { move(it) }
                }
                // A move can replace it
                val sentences = queue ?: return end()
                while (true) {
                    val playing = state.value?.playing == true
                    if (!playing) recordListening()
                    val sentence = sentences.current()
                    // Loading sentences isn't cut short, and another book may be on by now
                    currentCoroutineContext().ensureActive()
                    if (sentence == null) {
                        if (foundText) finishBook() else context.toast(MR.strings.book_nothing_to_read)
                        return end()
                    }
                    if (playing && timer.isOver(chapterOf(sentence.resource))) return end()
                    foundText = true
                    show(sentence)
                    if (!playing) return
                    if (playingSince == null) playingSince = now()

                    if (speak(sentence.text)) {
                        failures = 0
                    } else if (++failures == MAX_FAILURES) {
                        context.toast(MR.strings.book_tts_failed)
                        return end()
                    }
                    sentences.next()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
                context.toast(MR.strings.book_tts_failed)
                end()
            }
        }

        private suspend fun show(sentence: Sentence) {
            val progression = sentence.locator.locations.progression ?: 0.0
            val place = placeInBook(places, sentence.resource, progression)
            val locator = sentence.locator.copyWithLocations(
                progression = progression,
                position = place?.position,
                totalProgression = place?.totalProgression,
            )
            val chapterTitle = chapters.getOrNull(chapterOf(sentence.resource))?.title.orEmpty()
            mutableState.update { it?.copy(sentence = locator, chapterTitle = chapterTitle) }
            if (incognito || place == null) return
            preferences.locator(chapterId).set(locator.toJSON().toString())
            val atEnd = place.position >= places.sumOf { it.size }
            saver.save(mangaId, chapterId, place.totalProgression, atEnd)
        }

        private suspend fun finishBook() {
            if (!incognito) saver.save(mangaId, chapterId, 1.0, atEnd = true)
        }

        private suspend fun recordListening() {
            val since = playingSince ?: return
            playingSince = null
            if (!incognito) saver.recordHistory(chapterId, now() - since)
        }

        private suspend fun speak(text: String): Boolean {
            val speech = engine ?: return false
            val current = state.value ?: return false
            speech.setSpeechRate(current.speed)
            if (current.voice != speech.voice?.name) {
                speech.voices?.find { it.name == current.voice }?.let { speech.voice = it }
            }
            for (part in splitForSpeech(text, TextToSpeech.getMaxSpeechInputLength() - 1)) {
                val done = CompletableDeferred<Boolean>()
                utterance = done
                utteranceId++
                val queued = speech.speak(part, TextToSpeech.QUEUE_FLUSH, null, utteranceId.toString())
                if (queued != TextToSpeech.SUCCESS) return false
                try {
                    if (!done.await()) return false
                } catch (e: CancellationException) {
                    speech.stop()
                    throw e
                }
            }
            return true
        }

        /** Called on the engine's own threads. */
        private val utteranceListener = object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit

            override fun onDone(utteranceId: String) = finished(utteranceId, true)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = finished(utteranceId, false)

            override fun onError(utteranceId: String, errorCode: Int) = finished(utteranceId, false)

            private fun finished(id: String, spoken: Boolean) {
                appScope.launch(Dispatchers.Main) {
                    if (id == this@Session.utteranceId.toString()) utterance?.complete(spoken)
                }
            }
        }

        private fun chapterOf(resource: Int): Int {
            val position = places.getOrNull(resource)?.firstOrNull()?.position ?: return 0
            return chapterAt(chapters, position, places.sumOf { it.size }).index
        }

        private fun chapterOf(locator: Locator?): Int {
            val href = locator?.href?.toString() ?: return 0
            val resource = publication?.readingOrder?.indexOfFirst { it.href.toString() == href } ?: return 0
            return chapterOf(resource)
        }

        private fun minutesLeft(): Int? {
            val left = timer.remaining() ?: return null
            return ((left + 1.minutes - 1.milliseconds).inWholeMinutes).toInt()
        }

        private fun now(): Duration = SystemClock.elapsedRealtime().milliseconds
    }

    private companion object {
        const val MAX_SKIPPED = 300
        const val MAX_FAILURES = 3
        val TIMER_TICK = 10.seconds
    }
}
