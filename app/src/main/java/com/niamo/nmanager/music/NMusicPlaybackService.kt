package com.niamo.nmanager.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class NMusicPlaybackService : Service() {

    private var player: ExoPlayer? = null
    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                player?.pause()
            }
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> player?.pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> player?.pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.volume = 0.25f
            AudioManager.AUDIOFOCUS_GAIN -> player?.volume = 1f
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        ensureNotificationChannel()
        val p = ExoPlayer.Builder(this).build().apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    syncState()
                    updateForegroundNotification()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    syncState()
                    updateForegroundNotification()
                }

                override fun onPlayerError(error: PlaybackException) {
                    _playbackState.update { it.copy(isPlaying = false, error = error.message ?: "Unable to play track") }
                    updateForegroundNotification()
                }
            })
        }
        player = p
        registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        noisyReceiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LOAD_AND_PLAY -> {
                val json = intent.getStringExtra(EXTRA_PLAYLIST_JSON)
                val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0).coerceAtLeast(0)
                val tracks = NMusicCodec.decodePlaylist(json)
                loadPlaylist(tracks, startIndex, autoPlay = true)
            }
            ACTION_TOGGLE_PLAY_PAUSE -> togglePlayPause()
            ACTION_NEXT -> playNext()
            ACTION_PREV -> playPrevious()
            ACTION_STOP -> stopPlayback()
            ACTION_CLOSE -> closePlayerAndStopService()
        }
        return START_NOT_STICKY
    }

    private fun loadPlaylist(tracks: List<NMusicTrack>, startIndex: Int, autoPlay: Boolean) {
        val p = player ?: return
        if (tracks.isEmpty()) {
            _playbackState.update { it.copy(isActive = false, isPlaying = false, playlist = emptyList(), error = "Playlist is empty") }
            return
        }
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val items = tracks.map { t ->
            MediaItem.Builder()
                .setMediaId(t.id)
                .setUri(Uri.parse(t.uriString))
                .build()
        }
        _playbackState.update {
            it.copy(
                isActive = true,
                playlist = tracks,
                currentTrackIndex = safeIndex,
                currentTrackTitle = tracks[safeIndex].title,
                error = null
            )
        }
        p.setMediaItems(items, safeIndex, 0L)
        p.prepare()
        if (autoPlay && requestAudioFocus()) {
            p.play()
        }
        startForegroundSafely(buildNotification())
        syncState()
    }

    private fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_IDLE && _playbackState.value.playlist.isNotEmpty()) {
                loadPlaylist(_playbackState.value.playlist, _playbackState.value.currentTrackIndex, true)
                return
            }
            if (requestAudioFocus()) p.play()
        }
        syncState()
        updateForegroundNotification()
    }

    private fun playNext() {
        val p = player ?: return
        if (p.hasNextMediaItem()) {
            p.seekToNextMediaItem()
        } else if (p.mediaItemCount > 0) {
            p.seekTo(0, 0L)
        }
        if (requestAudioFocus()) p.play()
        syncState()
        updateForegroundNotification()
    }

    private fun playPrevious() {
        val p = player ?: return
        if (p.currentPosition > 3000L) {
            p.seekTo(0L)
        } else if (p.hasPreviousMediaItem()) {
            p.seekToPreviousMediaItem()
        } else if (p.mediaItemCount > 0) {
            p.seekTo(p.mediaItemCount - 1, 0L)
        }
        if (requestAudioFocus()) p.play()
        syncState()
        updateForegroundNotification()
    }

    private fun stopPlayback() {
        player?.stop()
        player?.seekTo(0L)
        abandonAudioFocus()
        _playbackState.update { it.copy(isPlaying = false, positionMs = 0L) }
        updateForegroundNotification()
    }

    private fun closePlayerAndStopService() {
        abandonAudioFocus()
        player?.stop()
        player?.clearMediaItems()
        player?.release()
        player = null
        _playbackState.value = NMusicPlaybackState(isActive = false, isPlaying = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun syncState() {
        val p = player ?: return
        val list = _playbackState.value.playlist
        val idx = p.currentMediaItemIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        val title = list.getOrNull(idx)?.title ?: _playbackState.value.currentTrackTitle
        _playbackState.update {
            it.copy(
                isActive = list.isNotEmpty(),
                isPlaying = p.isPlaying,
                currentTrackIndex = idx,
                currentTrackTitle = title,
                positionMs = p.currentPosition.coerceAtLeast(0L),
                durationMs = p.duration.coerceAtLeast(0L)
            )
        }
    }

    private fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build().also { focusRequest = it }
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(CHANNEL_ID, "N Music Playback", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Media playback controls for N Manager"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, NMusicPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(): Notification {
        val st = _playbackState.value
        val openAppIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(st.currentTrackTitle.ifBlank { "N Music" })
            .setContentText(if (st.isPlaying) "Playing in N Manager" else "Paused")
            .setContentIntent(openAppIntent)
            .setOngoing(st.isPlaying)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_media_previous, "Prev", servicePendingIntent(ACTION_PREV, 1))
            .addAction(
                if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (st.isPlaying) "Pause" else "Play",
                servicePendingIntent(ACTION_TOGGLE_PLAY_PAUSE, 2)
            )
            .addAction(android.R.drawable.ic_media_next, "Next", servicePendingIntent(ACTION_NEXT, 3))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", servicePendingIntent(ACTION_CLOSE, 4))
            .build()
    }

    private fun startForegroundSafely(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun updateForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        abandonAudioFocus()
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "nmusic_playback_channel"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_LOAD_AND_PLAY = "com.niamo.nmanager.music.LOAD_PLAY"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.niamo.nmanager.music.TOGGLE"
        const val ACTION_NEXT = "com.niamo.nmanager.music.NEXT"
        const val ACTION_PREV = "com.niamo.nmanager.music.PREV"
        const val ACTION_STOP = "com.niamo.nmanager.music.STOP"
        const val ACTION_CLOSE = "com.niamo.nmanager.music.CLOSE"
        const val EXTRA_PLAYLIST_JSON = "playlist_json"
        const val EXTRA_START_INDEX = "start_index"

        private val _playbackState = MutableStateFlow(NMusicPlaybackState())
        val playbackState: StateFlow<NMusicPlaybackState> = _playbackState.asStateFlow()

        fun playTracks(context: Context, tracks: List<NMusicTrack>, startIndex: Int) {
            val intent = Intent(context, NMusicPlaybackService::class.java).apply {
                action = ACTION_LOAD_AND_PLAY
                putExtra(EXTRA_PLAYLIST_JSON, NMusicCodec.encodePlaylist(tracks))
                putExtra(EXTRA_START_INDEX, startIndex)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun sendCommand(context: Context, action: String) {
            val intent = Intent(context, NMusicPlaybackService::class.java).apply { this.action = action }
            runCatching { context.startService(intent) }
        }
    }
}
