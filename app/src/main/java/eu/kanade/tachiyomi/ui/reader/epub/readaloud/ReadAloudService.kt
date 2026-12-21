package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import mihon.app.di.appGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

/**
 * The foreground part of reading aloud: the notification, the media session and buttons, and giving way to other
 * sound. It lives as long as [ReadAloudPlayer] has a book.
 */
class ReadAloudService : Service() {

    private val scope = MainScope()
    private val player by lazy { appGraph.readAloudPlayer }
    private val audioManager by lazy { getSystemService<AudioManager>()!! }
    private lateinit var mediaSession: MediaSession
    private var wakeLock: PowerManager.WakeLock? = null

    /** Whether sound was taken away for a moment, such as by a call, so reading resumes once it's back. */
    private var resumeOnFocus = false
    private var playing = false

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(::onFocusChange)
            .build()
    }

    /** Headphones being unplugged would otherwise move the voice to the speaker. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            resumeOnFocus = false
            player.pause()
        }
    }

    override fun onCreate() {
        super.onCreate()
        wakeLock = getSystemService<PowerManager>()
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:readAloud")
            ?.apply { setReferenceCounted(false) }
        mediaSession = MediaSession(this, "ReadAloud").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = player.play()
                    override fun onPause() {
                        resumeOnFocus = false
                        player.pause()
                    }
                    override fun onSkipToNext() = player.next()
                    override fun onSkipToPrevious() = player.previous()
                    override fun onStop() = player.stop()
                },
            )
            isActive = true
        }
        ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start by the system has to be followed by this, even one that only passes on a button
        startInForeground(player.state.value)
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                resumeOnFocus = false
                player.toggle()
            }
            ACTION_NEXT -> player.next()
            ACTION_PREVIOUS -> player.previous()
            ACTION_CLOSE -> player.stop()
            else -> observePlayer()
        }
        if (player.state.value == null) end()
        return START_NOT_STICKY
    }

    private var observing = false

    private fun observePlayer() {
        if (observing) return
        observing = true
        player.state
            // The sentence changes all the time and isn't shown here
            .map { it?.copy(sentence = null, sleepMinutesLeft = null) }
            .distinctUntilChanged()
            .onEach { state ->
                if (state == null) {
                    end()
                } else {
                    onPlayingChange(state.playing)
                    updateSession(state)
                    // Updates it too, and unlike notify needs no notification permission
                    startInForeground(state)
                }
            }
            .launchIn(scope)
    }

    private fun end() {
        resumeOnFocus = false
        onPlayingChange(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (player.state.value?.playing != true) player.stop()
    }

    override fun onDestroy() {
        scope.cancel()
        unregisterReceiver(noisyReceiver)
        audioManager.abandonAudioFocusRequest(focusRequest)
        wakeLock?.release()
        mediaSession.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun onPlayingChange(nowPlaying: Boolean) {
        if (nowPlaying == playing) return
        playing = nowPlaying
        if (nowPlaying) {
            resumeOnFocus = false
            if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                player.pause()
                return
            }
            wakeLock?.acquire(WAKE_LOCK_LIMIT_MS)
            claimMediaButtons()
        } else {
            wakeLock?.release()
            // Focus is kept through a short interruption, to hear when it's over
            if (!resumeOnFocus) audioManager.abandonAudioFocusRequest(focusRequest)
        }
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnFocus) {
                resumeOnFocus = false
                player.play()
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocus = false
                player.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (player.state.value?.playing == true) {
                    resumeOnFocus = true
                    player.pause()
                }
            }
        }
    }

    /**
     * Headset buttons go to the app that last played sound, and the speech is played by the engine's app, so a moment
     * of silence of our own brings them here.
     */
    private fun claimMediaButtons() {
        val samples = ShortArray(SILENCE_SAMPLES)
        val track = AudioTrack.Builder()
            .setAudioAttributes(audioAttributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
            .build()
        track.write(samples, 0, samples.size)
        track.setNotificationMarkerPosition(samples.size)
        track.setPlaybackPositionUpdateListener(
            object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(finished: AudioTrack) = finished.release()
                override fun onPeriodicNotification(current: AudioTrack) = Unit
            },
        )
        track.play()
    }

    private fun updateSession(state: ReadAloudState) {
        mediaSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title(state))
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle(state))
                .build(),
        )
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_STOP
        val playback = if (state.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(playback, PlaybackState.PLAYBACK_POSITION_UNKNOWN, state.speed)
                // Newer versions draw the notification's buttons from here
                .addCustomAction(ACTION_CLOSE, stringResource(MR.strings.action_close), R.drawable.ic_close_24dp)
                .build(),
        )
    }

    private fun startInForeground(state: ReadAloudState?) {
        val notification = notification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                Notifications.ID_READ_ALOUD,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(Notifications.ID_READ_ALOUD, notification)
        }
    }

    // What's read in incognito mode stays off the lock screen
    private fun title(state: ReadAloudState): String {
        return state.title.takeUnless { state.incognito || it.isEmpty() }
            ?: stringResource(MR.strings.book_read_aloud)
    }

    private fun subtitle(state: ReadAloudState): String = state.chapterTitle.takeUnless { state.incognito }.orEmpty()

    private fun notification(state: ReadAloudState?): Notification {
        val builder = Notification.Builder(this, Notifications.CHANNEL_READ_ALOUD)
            .setSmallIcon(R.drawable.ic_mihon)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (state == null) return builder.build()

        val playIcon = if (state.playing) R.drawable.ic_pause_24dp else R.drawable.ic_play_arrow_24dp
        val playTitle = if (state.playing) MR.strings.action_pause else MR.strings.action_resume
        val open = EpubReaderActivity.newIntent(this, state.mangaId, state.chapterId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return builder
            .setContentTitle(title(state))
            .setContentText(subtitle(state))
            .setOngoing(state.playing)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PENDING_FLAGS))
            .setDeleteIntent(button(ACTION_CLOSE))
            .addAction(action(R.drawable.ic_skip_previous_24dp, MR.strings.book_previous_sentence, ACTION_PREVIOUS))
            .addAction(action(playIcon, playTitle, ACTION_PLAY_PAUSE))
            .addAction(action(R.drawable.ic_skip_next_24dp, MR.strings.book_next_sentence, ACTION_NEXT))
            .addAction(action(R.drawable.ic_close_24dp, MR.strings.action_close, ACTION_CLOSE))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun action(
        icon: Int,
        title: dev.icerock.moko.resources.StringResource,
        name: String,
    ): Notification.Action {
        return Notification.Action.Builder(Icon.createWithResource(this, icon), stringResource(title), button(name))
            .build()
    }

    private fun button(name: String): PendingIntent {
        val intent = Intent(this, ReadAloudService::class.java).setAction(name)
        return PendingIntent.getService(this, 0, intent, PENDING_FLAGS)
    }

    private companion object {
        const val ACTION_PLAY_PAUSE = "readAloud.PLAY_PAUSE"
        const val ACTION_NEXT = "readAloud.NEXT"
        const val ACTION_PREVIOUS = "readAloud.PREVIOUS"
        const val ACTION_CLOSE = "readAloud.CLOSE"
        const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        const val SAMPLE_RATE = 8000
        const val SILENCE_SAMPLES = 800

        /** A backstop, in case a release is ever missed. */
        const val WAKE_LOCK_LIMIT_MS = 4 * 60 * 60 * 1000L
    }
}
